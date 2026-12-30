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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.ai.DailyOutfits
import io.github.nix18.wardrobe.data.ai.DailyState
import io.github.nix18.wardrobe.data.ai.OutfitStylistCoordinator
import io.github.nix18.wardrobe.data.ai.OutfitTagger
import io.github.nix18.wardrobe.data.ai.OutfitTaggerState
import io.github.nix18.wardrobe.data.ai.OutfitUpgrader
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.db.OutfitUpgrade
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.Ratings
import io.github.nix18.wardrobe.data.repo.of
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.components.EmptyState
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.atelier.AtelierBackdrop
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

data class OutfitFilter(
    val query: String = "",
    val occasion: Occasion? = null,
    val weather: Weather? = null,
    val liked: Boolean = false,
    /** Only outfits that got a better version with something new */
    val better: Boolean = false,
    /** Only outfits with a good score, the best first */
    val good: Boolean = false,
) {
    val active: Boolean get() = query.isNotBlank() || occasion != null || weather != null || liked || better || good
}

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
) {
    val hasLiked: Boolean = all.any { ratings.of(it.pieceKeys) == true }

    val hasGood: Boolean = all.any(::isGood)

    val shown: List<Outfit> = OutfitFinder.find(all, filter.query, filter.occasion, filter.weather)
        .filter { (!filter.liked || ratings.of(it.pieceKeys) == true) && (!filter.better || it.id in upgrades) && (!filter.good || isGood(it)) }
        .let { list -> if (filter.good) list.sortedByDescending { it.tags?.score } else list }

    /** Today's ideas need clothes to choose from and an AI to choose */
    val showDaily: Boolean = !daily.loading && hasChatProvider && pieces.size >= 2 && !filter.active

    /** Outfits with a picture that nobody described or rated yet */
    val open: List<String> = all.filter { it.frontImage != null && it.id !in tagger.running && (it.tags == null || canRate && it.tags?.score == null) }.map { it.id }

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
) : ViewModel() {
    private val filter = MutableStateFlow(OutfitFilter())

    private val saved = combine(outfits.outfits, ratings.ratings, upgrader.upgrades) { list, rated, upgrades ->
        OutfitsUiState(false, list, ratings = rated, upgrades = upgrades)
    }
    private val today = combine(daily.state, stylist.deckPieces) { looks, pieces -> looks to pieces.associateBy { it.key } }

    val state: StateFlow<OutfitsUiState> = combine(saved, today, filter, tagger.state, providers.providers) { saved, (looks, pieces), filter, tagger, services ->
        saved.copy(filter = filter, tagger = tagger, hasChatProvider = services.any { !it.apiFormat.generatesImages },
            canRate = services.any { !it.apiFormat.generatesImages && it.supportsVision }, daily = looks, pieces = pieces)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OutfitsUiState())

    fun setQuery(query: String) = filter.update { it.copy(query = query) }

    /** A second tap on the same one clears it */
    fun setOccasion(occasion: Occasion) = filter.update { it.copy(occasion = occasion.takeIf { o -> o != it.occasion }) }

    fun setWeather(weather: Weather) = filter.update { it.copy(weather = weather.takeIf { w -> w != it.weather }) }

    fun toggleLiked() = filter.update { it.copy(liked = !it.liked) }

    fun toggleBetter() = filter.update { it.copy(better = !it.better) }

    fun toggleGood() = filter.update { it.copy(good = !it.good) }

    fun clear() = filter.update { OutfitFilter() }

    /** Makes today's ideas when there are none yet */
    fun openDaily(languageTag: String) = daily.open(languageTag)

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
)

/** All outfits made in the try-on, to be found by occasion and weather */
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
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutfitsContent(state: OutfitsUiState, actions: OutfitsActions) {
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
                itemsIndexed(state.shown, key = { _, outfit -> outfit.id }) { index, outfit ->
                    HistoryTile(
                        outfit,
                        onClick = { actions.onOpenOutfit(outfit.id) },
                        colIdx = index % 2,
                        badge = if (outfit.id in state.upgrades) stringResource(R.string.outfits_better) else null,
                        footer = {
                            RateButtons(
                                outfit.pieceKeys,
                                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                                occasion = outfit.tags?.occasionLabels.orEmpty().joinToString(", "),
                            )
                        },
                    )
                }
            }
        }
    }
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
        if (state.hasLiked || state.hasGood || state.upgrades.isNotEmpty() || filter.liked || filter.better || filter.good) {
            PillRow(stringResource(R.string.outfits_only)) {
                if (state.upgrades.isNotEmpty() || filter.better) {
                    TagPill(
                        stringResource(R.string.outfits_better_count, state.upgrades.size), selected = filter.better, onClick = actions.onBetter, onCanvas = true,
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
            }
        }
        PillRow(stringResource(R.string.outfits_weather)) {
            Weather.entries.forEach { TagPill(it.label, selected = it == filter.weather, onClick = { actions.onWeather(it) }, onCanvas = true) }
        }
        PillRow(stringResource(R.string.outfits_occasion)) {
            Occasion.entries.forEach { TagPill(it.label, selected = it == filter.occasion, onClick = { actions.onOccasion(it) }, onCanvas = true) }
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
        }
        if (state.filter.active) {
            if (state.shown.isEmpty()) {
                NoticeCard(
                    text = stringResource(R.string.outfits_none),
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
