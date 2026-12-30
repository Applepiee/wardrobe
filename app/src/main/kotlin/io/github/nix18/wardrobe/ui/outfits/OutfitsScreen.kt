package io.github.nix18.wardrobe.ui.outfits

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.domain.OutfitFinder
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.ai.OutfitTagger
import io.github.nix18.wardrobe.data.ai.OutfitTaggerState
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.components.EmptyState
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.atelier.AtelierBackdrop
import io.github.nix18.wardrobe.ui.theme.extraColors
import io.github.nix18.wardrobe.ui.tryon.HistoryTile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class OutfitFilter(val query: String = "", val occasion: Occasion? = null, val weather: Weather? = null) {
    val active: Boolean get() = query.isNotBlank() || occasion != null || weather != null
}

data class OutfitsUiState(
    val loading: Boolean = true,
    val all: List<Outfit> = emptyList(),
    val filter: OutfitFilter = OutfitFilter(),
    val tagger: OutfitTaggerState = OutfitTaggerState(),
    val hasChatProvider: Boolean = true,
) {
    val shown: List<Outfit> = OutfitFinder.find(all, filter.query, filter.occasion, filter.weather)

    /** Outfits with a picture that nobody described yet */
    val open: List<String> = all.filter { it.tags == null && it.frontImage != null && it.id !in tagger.running }.map { it.id }
}

@HiltViewModel
class OutfitsViewModel @Inject constructor(
    outfits: OutfitRepository,
    providers: AiProviderRepository,
    private val tagger: OutfitTagger,
) : ViewModel() {
    private val filter = MutableStateFlow(OutfitFilter())

    val state: StateFlow<OutfitsUiState> = combine(outfits.outfits, filter, tagger.state, providers.providers) { list, filter, tagger, services ->
        OutfitsUiState(false, list, filter, tagger, services.any { !it.apiFormat.generatesImages })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OutfitsUiState())

    fun setQuery(query: String) = filter.update { it.copy(query = query) }

    /** A second tap on the same one clears it */
    fun setOccasion(occasion: Occasion) = filter.update { it.copy(occasion = occasion.takeIf { o -> o != it.occasion }) }

    fun setWeather(weather: Weather) = filter.update { it.copy(weather = weather.takeIf { w -> w != it.weather }) }

    fun clear() = filter.update { OutfitFilter() }

    fun describeOpen() = tagger.describe(state.value.open)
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
    OutfitsContent(
        state,
        OutfitsActions(
            onOpenOutfit, onOpenTryOn, onOpenAiSettings,
            onQuery = viewModel::setQuery,
            onOccasion = viewModel::setOccasion,
            onWeather = viewModel::setWeather,
            onClear = viewModel::clear,
            onDescribe = viewModel::describeOpen,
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
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                )
            }
        },
    ) { padding ->
        when {
            state.loading -> LoadingBox(Modifier.padding(padding))
            state.all.isEmpty() -> EmptyState(
                icon = R.drawable.ic_outfit,
                title = stringResource(R.string.outfits_empty_title),
                message = stringResource(R.string.outfits_empty_message),
                modifier = Modifier.padding(padding),
            ) {
                Button(onClick = actions.onOpenTryOn, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand)) {
                    Text(stringResource(R.string.outfits_open_try_on))
                }
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                wide("filters") { Filters(state.filter, actions) }
                wide("status") { Status(state, actions) }
                itemsIndexed(state.shown, key = { _, outfit -> outfit.id }) { index, outfit ->
                    HistoryTile(outfit, onClick = { actions.onOpenOutfit(outfit.id) }, colIdx = index % 2)
                }
            }
        }
    }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Filters(filter: OutfitFilter, actions: OutfitsActions) {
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
