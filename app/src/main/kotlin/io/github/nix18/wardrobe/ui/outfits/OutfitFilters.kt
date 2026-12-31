package io.github.nix18.wardrobe.ui.outfits

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.settings.OutfitSort
import io.github.nix18.wardrobe.ui.components.AppBottomSheet
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.AppTextField
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.theme.extraColors

enum class OptionGroup { SEASON, OCCASION, WEATHER, RATING, SCORE, STATE }

/** Something to filter outfits on: with several of one [group] any of them will do, and every group has to agree */
sealed interface OutfitOption {
    val group: OptionGroup
}

enum class WhenWorn(val season: Season?) : OutfitOption {
    SPRING(Season.SPRING), SUMMER(Season.SUMMER), AUTUMN(Season.AUTUMN), WINTER(Season.WINTER),

    /** Outfits whose clothes have no season in common */
    MIXED(null),
    ;

    override val group get() = OptionGroup.SEASON

    companion object {
        fun of(season: Season): WhenWorn = entries.first { it.season == season }
    }
}

data class ForOccasion(val occasion: Occasion) : OutfitOption {
    override val group get() = OptionGroup.OCCASION
}

data class ForWeather(val weather: Weather) : OutfitOption {
    override val group get() = OptionGroup.WEATHER
}

enum class OutfitMark(override val group: OptionGroup) : OutfitOption {
    LIKED(OptionGroup.RATING),

    /** Outfits with a thumbs down only show up with this one */
    DISLIKED(OptionGroup.RATING),
    GOOD(OptionGroup.SCORE),

    /** The picture shows clothes that were changed since */
    CHANGED(OptionGroup.STATE),

    /** There is a better version with something new */
    BETTER(OptionGroup.STATE),
}

data class OutfitFilter(
    val query: String = "",
    /** What suits the season and the weather of today, so it can't be combined with a season or a kind of weather */
    val today: Boolean = false,
    val options: Set<OutfitOption> = emptySet(),
) {
    val active: Boolean get() = today || options.isNotEmpty() || query.isNotBlank()

    fun toggle(option: OutfitOption): OutfitFilter =
        if (option in options) copy(options = options - option) else copy(today = today && option.group !in TIMES, options = options + option)

    fun toggleToday(): OutfitFilter = if (today) copy(today = false) else copy(today = true, options = options.filterTo(LinkedHashSet()) { it.group !in TIMES })

    /** With [option] as the only one of its group, to see how many outfits it is good for */
    fun only(option: OutfitOption): OutfitFilter = copy(today = today && option.group !in TIMES, options = options.filterTo(LinkedHashSet()) { it.group != option.group } + option)

    private companion object {
        val TIMES = setOf(OptionGroup.SEASON, OptionGroup.WEATHER)
    }
}

@get:StringRes
private val OutfitSort.short: Int
    get() = when (this) {
        OutfitSort.SEASON -> R.string.sort_season_short
        OutfitSort.NEWEST -> R.string.sort_newest_short
        OutfitSort.OLDEST -> R.string.sort_oldest_short
        OutfitSort.SCORE -> R.string.sort_score_short
        OutfitSort.LIKED -> R.string.sort_liked_short
        OutfitSort.NAME -> R.string.sort_name_short
    }

@get:StringRes
private val OutfitSort.label: Int
    get() = when (this) {
        OutfitSort.SEASON -> R.string.sort_season
        OutfitSort.NEWEST -> R.string.sort_newest
        OutfitSort.OLDEST -> R.string.sort_oldest
        OutfitSort.SCORE -> R.string.sort_score
        OutfitSort.LIKED -> R.string.sort_liked
        OutfitSort.NAME -> R.string.sort_name
    }

@Composable
private fun labelOf(option: OutfitOption, now: Season?): String = when (option) {
    is WhenWorn -> option.season?.let { seasonLabel(it, now) } ?: stringResource(R.string.season_mixed)
    is ForOccasion -> option.occasion.label
    is ForWeather -> option.weather.label
    OutfitMark.LIKED -> stringResource(R.string.outfits_liked)
    OutfitMark.DISLIKED -> stringResource(R.string.outfits_disliked)
    OutfitMark.GOOD -> stringResource(R.string.outfits_good)
    OutfitMark.CHANGED -> stringResource(R.string.changed_badge)
    OutfitMark.BETTER -> stringResource(R.string.outfits_better)
}

/** Stays above the list: the filters, the order and the shortcut to what suits today */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterBar(state: OutfitsUiState, actions: OutfitsActions, onOpenFilters: () -> Unit, modifier: Modifier = Modifier) {
    val chosen = state.filter.options.size
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TagPill(
            stringResource(R.string.outfits_filters), selected = chosen > 0, onClick = onOpenFilters, onCanvas = true, modifier = Modifier.heightIn(min = 40.dp),
            leading = { AppIcon(R.drawable.ic_tune, null, size = 16.dp) },
            trailing = if (chosen == 0) null else { { CountBadge(chosen) } },
        )
        SortPill(state.sort, actions.onSort)
        if (state.today != null) {
            TagPill(
                stringResource(R.string.season_today), selected = state.filter.today, onClick = actions.onToday, onCanvas = true, modifier = Modifier.heightIn(min = 40.dp),
                leading = { AppIcon(R.drawable.ic_cloud, null, size = 16.dp) },
            )
        }
    }
}

@Composable
private fun CountBadge(count: Int) {
    Box(Modifier.clip(CircleShape).background(MaterialTheme.extraColors.brand).widthIn(min = 18.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun SortPill(sort: OutfitSort, onSort: (OutfitSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TagPill(
            stringResource(sort.short), selected = false, onClick = { open = true }, onCanvas = true, modifier = Modifier.heightIn(min = 40.dp),
            leading = { AppIcon(R.drawable.ic_sort, stringResource(R.string.outfits_sort), size = 16.dp) },
            trailing = { AppIcon(R.drawable.ic_expand_more, null, size = 14.dp) },
        )
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            OutfitSort.entries.forEach { option ->
                val selected = option == sort
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(option.label),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        open = false
                        onSort(option)
                    },
                    trailingIcon = { if (selected) AppIcon(R.drawable.ic_check, null, tint = MaterialTheme.colorScheme.primary, size = 18.dp) },
                )
            }
        }
    }
}

/** [focus] brings up the keyboard, which is for when the user just opened it and not for coming back to the page */
@Composable
internal fun SearchField(query: String, focus: Boolean, onQuery: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val requester = remember { FocusRequester() }
    AppTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.outfits_search)) },
        leadingIcon = { AppIcon(R.drawable.ic_search, null, size = 18.dp) },
        trailingIcon = { IconButton(onClick = onClose) { AppIcon(R.drawable.ic_close, stringResource(R.string.outfits_clear), size = 16.dp) } },
        modifier = modifier.fillMaxWidth().focusRequester(requester),
    )
    LaunchedEffect(Unit) { if (focus) requester.requestFocus() }
}

/** How many outfits there are with this filter, and what it consists of; a tap takes an option away */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChosenFilters(state: OutfitsUiState, actions: OutfitsActions) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.outfits_found, state.shown.size, state.shown.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (state.filter.options.isNotEmpty()) TextButton(onClick = actions.onClearOptions) { Text(stringResource(R.string.outfits_clear_filters)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.filter.options.forEach { option ->
                TagPill(
                    labelOf(option, state.today?.season), selected = true, onClick = { actions.onOption(option) }, onCanvas = true, modifier = Modifier.heightIn(min = 36.dp),
                    trailing = { AppIcon(R.drawable.ic_close, stringResource(R.string.outfits_remove_filter), size = 12.dp) },
                )
            }
        }
    }
}

@Composable
internal fun FilterSheet(state: OutfitsUiState, actions: OutfitsActions, onDismiss: () -> Unit) {
    AppBottomSheet(onDismissRequest = onDismiss, title = stringResource(R.string.outfits_filters)) { FilterOptions(state, actions, onDismiss) }
}

/** Everything there is to choose, without scrolling sideways, each with the number of outfits it leaves */
@Composable
internal fun ColumnScope.FilterOptions(state: OutfitsUiState, actions: OutfitsActions, onDone: () -> Unit) {
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val seasons = (state.today?.season?.andNext() ?: Season.entries).map(WhenWorn::of)
        OptionSection(R.string.season_label, seasons, state, actions, rare = listOf(WhenWorn.MIXED))
        OptionSection(R.string.outfits_occasion, Occasion.entries.map(::ForOccasion), state, actions)
        OptionSection(R.string.outfits_weather, Weather.entries.map(::ForWeather), state, actions)
        OptionSection(R.string.outfits_rating, listOf(OutfitMark.LIKED, OutfitMark.GOOD, OutfitMark.DISLIKED), state, actions)
        OptionSection(R.string.outfits_state, emptyList(), state, actions, rare = listOf(OutfitMark.CHANGED, OutfitMark.BETTER))
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = actions.onClearOptions, enabled = state.filter.options.isNotEmpty()) { Text(stringResource(R.string.outfits_clear_filters)) }
        Button(onClick = onDone, modifier = Modifier.weight(1f).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand)) {
            Text(
                if (state.shown.isEmpty()) stringResource(R.string.outfits_none) else pluralStringResource(R.plurals.outfits_show, state.shown.size, state.shown.size),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** What is [rare] only shows up when there are outfits for it; the other options keep their place */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionSection(@StringRes title: Int, options: List<OutfitOption>, state: OutfitsUiState, actions: OutfitsActions, rare: List<OutfitOption> = emptyList()) {
    val counts = remember(state) { (options + rare).associateWith(state::countOf) }
    val shown = options + rare.filter { counts.getValue(it) > 0 || it in state.filter.options }
    if (shown.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { option ->
                val count = counts.getValue(option)
                val selected = option in state.filter.options
                // Tapping it would only empty the list
                val pointless = count == 0 && !selected
                TagPill(
                    labelOf(option, state.today?.season),
                    selected = selected,
                    onClick = if (pointless) null else { { actions.onOption(option) } },
                    modifier = Modifier.heightIn(min = 40.dp).then(if (pointless) Modifier.alpha(0.45f).semantics { disabled() } else Modifier),
                    trailing = { Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
        }
    }
}
