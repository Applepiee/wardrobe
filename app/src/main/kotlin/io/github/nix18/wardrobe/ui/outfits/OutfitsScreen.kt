package io.github.nix18.wardrobe.ui.outfits

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.domain.OutfitFinder
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.ai.DailyOutfits
import io.github.nix18.wardrobe.data.ai.DailyState
import io.github.nix18.wardrobe.data.ai.OutfitChanges
import io.github.nix18.wardrobe.data.ai.OutfitRechecker
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.OutfitTagger
import io.github.nix18.wardrobe.data.ai.OutfitTaggerState
import io.github.nix18.wardrobe.data.ai.OutfitUpgrader
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.ai.changes
import io.github.nix18.wardrobe.data.ai.seasons
import io.github.nix18.wardrobe.data.db.OutfitUpgrade
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.Ratings
import io.github.nix18.wardrobe.data.repo.of
import io.github.nix18.wardrobe.data.tryon.QueueProblem
import io.github.nix18.wardrobe.data.tryon.TryOnGenerator
import io.github.nix18.wardrobe.data.weather.Today
import io.github.nix18.wardrobe.data.weather.WeatherPlace
import io.github.nix18.wardrobe.data.weather.WeatherRepository
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.components.ConfirmDialog
import io.github.nix18.wardrobe.ui.components.EmptyState
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.atelier.AtelierBackdrop
import io.github.nix18.wardrobe.ui.components.formatUsd
import io.github.nix18.wardrobe.ui.looks.LocalLookTools
import io.github.nix18.wardrobe.ui.looks.QueueProblemText
import io.github.nix18.wardrobe.ui.looks.RateButtons
import io.github.nix18.wardrobe.ui.looks.StyleMeButton
import io.github.nix18.wardrobe.ui.looks.currentLanguageTag
import io.github.nix18.wardrobe.ui.theme.extraColors
import io.github.nix18.wardrobe.ui.tryon.HistoryTile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import kotlinx.coroutines.launch

/** Outfits by when they are worn */
enum class WhenWorn(val season: Season?) {
    TODAY(null), SPRING(Season.SPRING), SUMMER(Season.SUMMER), AUTUMN(Season.AUTUMN), WINTER(Season.WINTER),

    /** Those whose clothes have no season in common */
    MIXED(null),
    ;

    companion object {
        fun of(season: Season): WhenWorn = entries.first { it.season == season }
    }
}

data class OutfitFilter(
    val query: String = "",
    val worn: WhenWorn? = null,
    val occasion: Occasion? = null,
    val weather: Weather? = null,
    val liked: Boolean = false,
    /** Only outfits that got a better version with something new */
    val better: Boolean = false,
    /** Only outfits with a good score, the best first */
    val good: Boolean = false,
    /** Outfits with a thumbs down only show up here */
    val disliked: Boolean = false,
    /** Only outfits whose picture shows clothes that were changed since */
    val changed: Boolean = false,
) {
    val active: Boolean get() = this != OutfitFilter(query = query.takeIf { it.isBlank() }.orEmpty())
}

/** Outfits under a title of their own; [seasons] are those of today, null is another time and empty is no season at all */
data class OutfitGroup(val seasons: Set<Season>?, val outfits: List<Outfit>)

data class OutfitsUiState(
    val loading: Boolean = true,
    val all: List<Outfit> = emptyList(),
    val filter: OutfitFilter = OutfitFilter(),
    val tagger: OutfitTaggerState = OutfitTaggerState(),
    val hasChatProvider: Boolean = true,
    /** Only a service that sees pictures can give a score */
    val canRate: Boolean = true,
    val ratings: Ratings = emptyMap(),
    /** Better versions with something new, by outfit */
    val upgrades: Map<String, OutfitUpgrade> = emptyMap(),
    val daily: DailyState = DailyState(),
    /** The clothes by [StylistDeckPiece.key] */
    val pieces: Map<String, StylistDeckPiece> = emptyMap(),
    /** Null as long as that isn't known */
    val today: Today? = null,
    /** When each outfit is worn; empty when its clothes belong to different seasons */
    val seasons: Map<String, Set<Season>> = emptyMap(),
    val changes: Map<String, OutfitChanges> = emptyMap(),
    /** Outfits that are getting a new picture */
    val remaking: Set<String> = emptySet(),
    /** Why the last attempt at a new picture went wrong, by the id of the outfit */
    val remakeErrors: Map<String, String> = emptyMap(),
    /** What a new picture costs in dollars */
    val pictureCost: Double? = null,
    /** Outfits whose score may be off, because the tags of their clothes changed */
    val unsure: Set<String> = emptySet(),
) {
    private val welcome: List<Outfit> = all.filter { ratings.of(it.pieceKeys) != false }

    val disliked: Int = all.size - welcome.size

    val hasLiked: Boolean = all.any { ratings.of(it.pieceKeys) == true }

    val hasGood: Boolean = welcome.any(::isGood)

    /** Outfits that need a new picture */
    val changed: List<String> = welcome.filter { it.id !in remaking && changes[it.id]?.drawn == true }.map { it.id }

    val better: Int = welcome.count { it.id in upgrades }

    val mixed: Int = if (seasons.isEmpty()) 0 else welcome.count { seasonsOf(it).isEmpty() }

    /** How the shown outfits suit the weather, for the filter of today */
    private val fits: Map<String, OutfitFinder.DayFit>

    val shown: List<Outfit>

    init {
        val found = OutfitFinder.find(if (filter.disliked) all.filter { ratings.of(it.pieceKeys) == false } else welcome, filter.query, filter.occasion, filter.weather).filter {
            (!filter.liked || ratings.of(it.pieceKeys) == true) && (!filter.better || it.id in upgrades) && (!filter.good || isGood(it)) &&
                (!filter.changed || changes[it.id]?.drawn == true)
        }
        val weather = today?.weather
        val timely = when (filter.worn) {
            null -> found
            WhenWorn.TODAY -> found.filter { o -> today == null || seasonsOf(o).any { it in today.seasons } }
                // Among outfits that suit the day equally well, what the user likes comes first
                .sortedWith(compareBy({ ratings.of(it.pieceKeys) != true }, { -(it.tags?.score ?: 0) }))
            WhenWorn.MIXED -> found.filter { seasonsOf(it).isEmpty() }
            else -> found.filter { filter.worn.season in seasonsOf(it) }
        }
        val day = if (filter.worn == WhenWorn.TODAY && weather != null) OutfitFinder.forDay(timely, weather.band, weather.wet) else null
        fits = day.orEmpty().associateBy { it.outfit.id }
        shown = (day?.map { it.outfit } ?: timely).let { list -> if (filter.good) list.sortedByDescending { it.tags?.score } else list }
    }

    val grouped: Boolean = today != null && filter.worn == null && !filter.good && !filter.disliked

    /** The outfits for now, then the rest. Without titles when the user already chose a time, or when there is nothing to separate. */
    val groups: List<OutfitGroup> = if (!grouped) listOf(OutfitGroup(null, shown)) else {
        val (now, later) = shown.partition { o -> seasonsOf(o).any { it in today!!.seasons } }
        val (none, other) = later.partition { seasonsOf(it).isEmpty() }
        listOf(OutfitGroup(today!!.seasons, now), OutfitGroup(null, other), OutfitGroup(emptySet(), none)).filter { it.outfits.isNotEmpty() }
    }

    fun seasonsOf(outfit: Outfit): Set<Season> = seasons[outfit.id] ?: Season.entries.toSet()

    /** An outfit without a warm layer, on a day that asks for one */
    fun needsLayer(outfit: Outfit): Boolean = (fits[outfit.id]?.steps ?: 0) < 0

    /** Today's ideas need clothes to choose from and an AI to choose */
    val showDaily: Boolean = !daily.loading && hasChatProvider && pieces.size >= 2 && (!filter.active || filter == OutfitFilter(worn = WhenWorn.TODAY))

    /** Outfits with a picture that nobody described or rated yet */
    val open: List<String> = welcome.filter { it.frontImage != null && it.id !in tagger.running && (it.tags == null || canRate && it.tags?.score == null) }.map { it.id }

    private fun isGood(outfit: Outfit): Boolean = (outfit.tags?.score ?: 0) >= GOOD_SCORE
}

@HiltViewModel
class OutfitsViewModel @Inject constructor(
    outfits: OutfitRepository,
    providers: AiProviderRepository,
    private val tagger: OutfitTagger,
    ratings: OutfitRatingRepository,
    upgrader: OutfitUpgrader,
    private val daily: DailyOutfits,
    stylist: OutfitStylistCoordinator,
    garments: GarmentRepository,
    private val weather: WeatherRepository,
    private val rechecker: OutfitRechecker,
    tryOns: TryOnGenerator,
) : ViewModel() {
    private val filter = MutableStateFlow(OutfitFilter())

    /** Everything about the outfits themselves */
    private data class Saved(val outfits: List<Outfit>, val seasons: Map<String, Set<Season>>, val changes: Map<String, OutfitChanges>, val ratings: Ratings, val upgrades: Map<String, OutfitUpgrade>)

    private data class Around(val daily: DailyState, val pieces: Map<String, StylistDeckPiece>, val today: Today)

    private data class Again(val remaking: Set<String>, val errors: Map<String, String>, val cost: Double?, val unsure: Set<String>)

    private val saved = combine(outfits.outfits, garments.byId, ratings.ratings, upgrader.upgrades) { list, clothes, rated, upgrades ->
        Saved(list, list.associate { it.id to it.seasons(clothes) }, buildMap { list.forEach { outfit -> outfit.changes(clothes)?.let { put(outfit.id, it) } } }, rated, upgrades)
    }
    private val around = combine(daily.state, stylist.deckPieces, weather.today) { looks, pieces, today -> Around(looks, pieces.associateBy { it.key }, today) }
    private val again = combine(tryOns.jobs, rechecker.cost, rechecker.left) { jobs, cost, left ->
        val again = jobs.filter { it.replaces != null }
        Again(again.filter { it.running }.mapTo(HashSet()) { it.replaces!! }, again.mapNotNull { job -> job.error?.let { job.replaces!! to it } }.toMap(), cost, left)
    }
    private val services = combine(tagger.state, providers.providers) { tagger, services -> tagger to services }

    val state: StateFlow<OutfitsUiState> = combine(saved, around, filter, again, services) { saved, around, filter, again, (tagger, services) ->
        OutfitsUiState(
            loading = false,
            all = saved.outfits,
            filter = filter,
            tagger = tagger,
            hasChatProvider = services.any { !it.apiFormat.generatesImages },
            canRate = services.any { !it.apiFormat.generatesImages && it.supportsVision },
            ratings = saved.ratings,
            upgrades = saved.upgrades,
            daily = around.daily,
            pieces = around.pieces,
            today = around.today,
            seasons = saved.seasons,
            changes = saved.changes,
            remaking = again.remaking,
            remakeErrors = again.errors,
            pictureCost = again.cost,
            unsure = again.unsure - tagger.running,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OutfitsUiState())

    fun setQuery(query: String) = filter.update { it.copy(query = query) }

    /** A second tap on the same one clears it */
    fun setOccasion(occasion: Occasion) = filter.update { it.copy(occasion = occasion.takeIf { o -> o != it.occasion }) }

    fun setWeather(weather: Weather) = filter.update { it.copy(weather = weather.takeIf { w -> w != it.weather }) }

    fun setWorn(worn: WhenWorn) = filter.update { it.copy(worn = worn.takeIf { w -> w != it.worn }) }

    fun toggleLiked() = filter.update { it.copy(liked = !it.liked, disliked = false) }

    fun toggleDisliked() = filter.update { it.copy(disliked = !it.disliked, liked = false) }

    fun toggleChanged() = filter.update { it.copy(changed = !it.changed) }

    fun toggleBetter() = filter.update { it.copy(better = !it.better) }

    fun toggleGood() = filter.update { it.copy(good = !it.good) }

    fun clear() = filter.update { OutfitFilter() }

    /** Makes today's ideas when there are none yet */
    fun openDaily(languageTag: String) = daily.open(languageTag)

    fun refreshWeather() = weather.refresh()

    suspend fun searchCity(name: String): List<WeatherPlace> = weather.search(name)

    fun chooseCity(place: WeatherPlace?) {
        viewModelScope.launch { weather.choose(place) }
    }

    fun rateChanged() = rechecker.lookAgainAtTheRest()

    fun chooseDaily(occasion: Occasion, languageTag: String) = daily.choose(occasion, languageTag)

    fun moreDaily(languageTag: String) = daily.more(languageTag)

    fun turnDailyOff(off: Boolean, languageTag: String) = daily.setOff(off, languageTag)

    fun describeOpen() = tagger.complete(state.value.open)
}

internal class OutfitsActions(
    val onOpenOutfit: (String) -> Unit = {},
    val onOpenTryOn: () -> Unit = {},
    val onOpenAiSettings: () -> Unit = {},
    val onQuery: (String) -> Unit = {},
    val onOccasion: (Occasion) -> Unit = {},
    val onWeather: (Weather) -> Unit = {},
    val onClear: () -> Unit = {},
    val onDescribe: () -> Unit = {},
    val onLiked: () -> Unit = {},
    val onBetter: () -> Unit = {},
    val onGood: () -> Unit = {},
    val onDailyOccasion: (Occasion) -> Unit = {},
    val onDailyMore: () -> Unit = {},
    val onDailyOff: (Boolean) -> Unit = {},
    val onWorn: (WhenWorn) -> Unit = {},
    val onDisliked: () -> Unit = {},
    val onChanged: () -> Unit = {},
    val onRateChanged: () -> Unit = {},
    val onWeatherAgain: () -> Unit = {},
    val onSearchCity: suspend (String) -> List<WeatherPlace> = { emptyList() },
    val onCity: (WeatherPlace?) -> Unit = {},
)

/** All outfits made in the try-on: those for now first, and to be found by season, occasion and weather */
@Composable
fun OutfitsScreen(
    onOpenOutfit: (String) -> Unit,
    onOpenTryOn: () -> Unit,
    onOpenAiSettings: () -> Unit,
    viewModel: OutfitsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val languageTag = currentLanguageTag()
    // Also when the app comes back the next morning with this page still open
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshWeather()
        viewModel.openDaily(languageTag)
        onPauseOrDispose {}
    }
    OutfitsContent(
        state,
        OutfitsActions(
            onOpenOutfit, onOpenTryOn, onOpenAiSettings,
            onQuery = viewModel::setQuery,
            onOccasion = viewModel::setOccasion,
            onWeather = viewModel::setWeather,
            onClear = viewModel::clear,
            onDescribe = viewModel::describeOpen,
            onLiked = viewModel::toggleLiked,
            onBetter = viewModel::toggleBetter,
            onGood = viewModel::toggleGood,
            onDailyOccasion = { viewModel.chooseDaily(it, languageTag) },
            onDailyMore = { viewModel.moreDaily(languageTag) },
            onDailyOff = { viewModel.turnDailyOff(it, languageTag) },
            onWorn = viewModel::setWorn,
            onDisliked = viewModel::toggleDisliked,
            onChanged = viewModel::toggleChanged,
            onRateChanged = viewModel::rateChanged,
            onWeatherAgain = viewModel::refreshWeather,
            onSearchCity = viewModel::searchCity,
            onCity = viewModel::chooseCity,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutfitsContent(state: OutfitsUiState, actions: OutfitsActions) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val tools = LocalLookTools.current
    val hidden = stringResource(R.string.outfits_hidden)
    val undo = stringResource(R.string.outfits_undo)
    var choosingCity by rememberSaveable { mutableStateOf(false) }

    /** It is gone from the list at once, so say where it went */
    fun onRated(outfit: Outfit, before: Boolean?, liked: Boolean?) {
        if (liked != false) return
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(hidden, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) tools.onRate(outfit.pieceKeys, before, "")
        }
    }
    if (choosingCity) CityDialog(state.today?.place, actions.onSearchCity, actions.onCity, onDismiss = { choosingCity = false })
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AtelierBackdrop(Modifier.fillMaxWidth()) {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.outfits_title)) },
                    actions = {
                        StyleMeButton()
                        Spacer(Modifier.width(8.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> LoadingBox(Modifier.padding(padding))
            state.all.isEmpty() && !state.showDaily -> EmptyState(
                icon = R.drawable.ic_outfit,
                title = stringResource(R.string.outfits_empty_title),
                message = stringResource(R.string.outfits_empty_message),
                modifier = Modifier.padding(padding),
            ) { MakeOutfitButton(actions) }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                if (state.today != null) wide("weather") { WeatherLine(state.today, onCity = { choosingCity = true }, onRetry = actions.onWeatherAgain) }
                if (state.showDaily) wide("today") { TodayCard(state.daily, state.pieces, state.ratings.size, actions) }
                if (state.all.isEmpty()) {
                    wide("empty") {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.outfits_empty_title), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.outfits_empty_message),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            MakeOutfitButton(actions)
                        }
                    }
                    return@LazyVerticalGrid
                }
                wide("filters") { Filters(state, actions) }
                wide("status") { Status(state, actions) }
                state.groups.forEach { group ->
                    if (state.grouped) wide("group ${group.seasons}") { GroupTitle(group) }
                    itemsIndexed(group.outfits, key = { _, outfit -> outfit.id }) { index, outfit ->
                        HistoryTile(
                            outfit,
                            onClick = { actions.onOpenOutfit(outfit.id) },
                            colIdx = index % 2,
                            badge = badgeOf(outfit, state),
                            footer = {
                                val rated = state.ratings.of(outfit.pieceKeys)
                                RateButtons(
                                    outfit.pieceKeys,
                                    Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                                    occasion = outfit.tags?.occasionLabels.orEmpty().joinToString(", "),
                                    onRated = { onRated(outfit, rated, it) },
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(group: OutfitGroup) {
    val seasons = group.seasons
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                seasons == null -> stringResource(R.string.season_section_other)
                seasons.isEmpty() -> stringResource(R.string.season_section_mixed)
                else -> stringResource(R.string.season_section_now, seasons.joinToString(" + ") { it.label })
            },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Text(group.outfits.size.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The one thing that matters most about an outfit in the list */
@Composable
private fun badgeOf(outfit: Outfit, state: OutfitsUiState): String? = when {
    outfit.id in state.remaking -> stringResource(R.string.changed_on_its_way)
    state.changes[outfit.id]?.drawn == true -> stringResource(R.string.changed_badge)
    state.needsLayer(outfit) -> stringResource(R.string.season_add_layer)
    outfit.id in state.upgrades -> stringResource(R.string.outfits_better)
    else -> null
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun MakeOutfitButton(actions: OutfitsActions) {
    Button(onClick = actions.onOpenTryOn, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand)) {
        Text(stringResource(R.string.outfits_open_try_on))
    }
}

@Composable
private fun Filters(state: OutfitsUiState, actions: OutfitsActions) {
    val filter = state.filter
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppTextField(
            value = filter.query,
            onValueChange = actions.onQuery,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.outfits_search)) },
            leadingIcon = { AppIcon(R.drawable.ic_search, null, size = 18.dp) },
            trailingIcon = if (filter.query.isEmpty()) null else {
                { IconButton(onClick = { actions.onQuery("") }) { AppIcon(R.drawable.ic_close, stringResource(R.string.outfits_clear), size = 16.dp) } }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.today != null) {
            PillRow(stringResource(R.string.season_title)) {
                val now = state.today.season
                TagPill(
                    stringResource(R.string.season_today), selected = filter.worn == WhenWorn.TODAY, onClick = { actions.onWorn(WhenWorn.TODAY) }, onCanvas = true,
                    leading = { AppIcon(R.drawable.ic_cloud, null, size = 13.dp) },
                )
                now.andNext().map(WhenWorn::of).forEach { TagPill(seasonLabel(it.season!!, now), selected = filter.worn == it, onClick = { actions.onWorn(it) }, onCanvas = true) }
                if (state.mixed > 0 || filter.worn == WhenWorn.MIXED) {
                    TagPill(stringResource(R.string.season_mixed), selected = filter.worn == WhenWorn.MIXED, onClick = { actions.onWorn(WhenWorn.MIXED) }, onCanvas = true)
                }
            }
        }
        PillRow(stringResource(R.string.outfits_occasion)) {
            Occasion.entries.forEach { TagPill(it.label, selected = it == filter.occasion, onClick = { actions.onOccasion(it) }, onCanvas = true) }
        }
        // Season and today say most about the weather, so the rest is one tap away
        var more by rememberSaveable { mutableStateOf(false) }
        val weather = more || filter.weather != null
        PillRow(stringResource(R.string.outfits_only)) {
            if (state.changed.isNotEmpty() || filter.changed) {
                TagPill(
                    stringResource(R.string.changed_filter, state.changed.size), selected = filter.changed, onClick = actions.onChanged, onCanvas = true,
                    leading = { AppIcon(R.drawable.ic_refresh, null, size = 13.dp) },
                )
            }
            if (state.better > 0 || filter.better) {
                TagPill(
                    stringResource(R.string.outfits_better_count, state.better), selected = filter.better, onClick = actions.onBetter, onCanvas = true,
                    leading = { AppIcon(R.drawable.ic_sparkle, null, size = 13.dp) },
                )
            }
            if (state.hasGood || filter.good) TagPill(stringResource(R.string.outfits_good), selected = filter.good, onClick = actions.onGood, onCanvas = true)
            if (state.hasLiked || filter.liked) {
                TagPill(
                    stringResource(R.string.outfits_liked), selected = filter.liked, onClick = actions.onLiked, onCanvas = true,
                    leading = { AppIcon(R.drawable.ic_thumb_up, null, size = 13.dp) },
                )
            }
            if (state.disliked > 0 || filter.disliked) {
                TagPill(
                    stringResource(R.string.outfits_disliked, state.disliked), selected = filter.disliked, onClick = actions.onDisliked, onCanvas = true,
                    leading = { AppIcon(R.drawable.ic_thumb_down, null, size = 13.dp) },
                )
            }
            if (filter.weather == null) {
                TagPill(
                    stringResource(R.string.outfits_more_filters), selected = false, onClick = { more = !more }, onCanvas = true,
                    trailing = { AppIcon(if (more) R.drawable.ic_expand_less else R.drawable.ic_expand_more, null, size = 13.dp) },
                )
            }
        }
        if (weather) {
            PillRow(stringResource(R.string.outfits_weather)) {
                Weather.entries.forEach { TagPill(it.label, selected = it == filter.weather, onClick = { actions.onWeather(it) }, onCanvas = true) }
            }
        }
    }
}

@Composable
private fun PillRow(title: String, pills: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { pills() }
    }
}

/** Outfits without tags, errors, and what the filters left over */
@Composable
private fun Status(state: OutfitsUiState, actions: OutfitsActions) {
    val running = state.tagger.running.size
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.changed.isNotEmpty()) ChangedNotice(state)
        state.tagger.failed.values.firstOrNull()?.let { NoticeCard(text = stringResource(R.string.outfits_describe_failed, it), isError = true, icon = R.drawable.ic_error, onCanvas = true) }
        when {
            running > 0 -> NoticeCard(
                text = pluralStringResource(R.plurals.outfits_describing, running, running),
                icon = R.drawable.ic_sparkle,
                onCanvas = true,
                action = { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) },
            )
            state.open.isNotEmpty() && !state.hasChatProvider -> NoticeCard(
                text = stringResource(R.string.outfits_need_ai),
                icon = R.drawable.ic_warning,
                onCanvas = true,
                action = { TextButton(onClick = actions.onOpenAiSettings) { Text(stringResource(R.string.tasks_setup_ai)) } },
            )
            state.open.isNotEmpty() -> NoticeCard(
                text = pluralStringResource(R.plurals.outfits_open, state.open.size, state.open.size),
                icon = R.drawable.ic_sparkle,
                onCanvas = true,
                action = { TextButton(onClick = actions.onDescribe) { Text(stringResource(R.string.outfits_describe)) } },
            )
            state.unsure.isNotEmpty() -> NoticeCard(
                text = pluralStringResource(R.plurals.changed_tags_notice, state.unsure.size, state.unsure.size),
                icon = R.drawable.ic_refresh,
                onCanvas = true,
                action = { TextButton(onClick = actions.onRateChanged) { Text(stringResource(R.string.changed_rate_again)) } },
            )
        }
        if (state.filter.active) {
            if (state.shown.isEmpty()) {
                NoticeCard(
                    text = stringResource(
                        when (state.filter) {
                            OutfitFilter(worn = WhenWorn.TODAY) -> R.string.season_none_today
                            OutfitFilter(worn = WhenWorn.MIXED) -> R.string.season_none_mixed
                            else -> R.string.outfits_none
                        },
                    ),
                    icon = R.drawable.ic_search,
                    onCanvas = true,
                    action = { TextButton(onClick = actions.onClear) { Text(stringResource(R.string.outfits_show_all)) } },
                )
            } else {
                Text(
                    pluralStringResource(R.plurals.outfits_found, state.shown.size, state.shown.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Clothes got other colors, another photo or another fit after pictures were made with them */
@Composable
private fun ChangedNotice(state: OutfitsUiState) {
    val tools = LocalLookTools.current
    val count = state.changed.size
    var asking by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf<QueueProblem?>(null) }
    NoticeCard(
        text = pluralStringResource(R.plurals.changed_notice, count, count),
        icon = R.drawable.ic_refresh,
        onCanvas = true,
        action = { TextButton(onClick = { asking = true }) { Text(stringResource(R.string.changed_make_all)) } },
    )
    problem?.let { QueueProblemText(it) }
    // Without this a failed picture looks as if nothing happened
    state.all.firstOrNull { it.id in state.remakeErrors && it.id in state.changed }?.let { outfit ->
        NoticeCard(
            text = stringResource(R.string.changed_failed, outfit.displayName, state.remakeErrors.getValue(outfit.id)),
            isError = true,
            icon = R.drawable.ic_error,
            onCanvas = true,
            action = { TextButton(onClick = { tools.onOpenOutfit(outfit.id) }) { Text(stringResource(R.string.changed_open)) } },
        )
    }
    if (asking) {
        ConfirmDialog(
            title = pluralStringResource(R.plurals.changed_confirm_title, count, count),
            message = listOfNotNull(
                state.pictureCost?.let { stringResource(R.string.changed_confirm_cost, formatUsd(it * count)) },
                stringResource(R.string.changed_confirm_text),
            ).joinToString(" "),
            confirmText = stringResource(R.string.changed_confirm),
            onConfirm = {
                problem = null
                tools.onMakeAgain(state.changed) { problem = it }
            },
            onDismiss = { asking = false },
        )
    }
}
