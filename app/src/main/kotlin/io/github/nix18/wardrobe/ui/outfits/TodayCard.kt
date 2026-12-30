package io.github.nix18.wardrobe.ui.outfits

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.data.ai.DailyState
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.NoticeCard
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.looks.LookCard

/** Ideas for what to wear today; [rated] outfits taught the AI the user's taste */
@Composable
internal fun TodayCard(state: DailyState, pieces: Map<String, StylistDeckPiece>, rated: Int, actions: OutfitsActions) {
    if (state.off) {
        NoticeCard(
            text = stringResource(R.string.daily_off),
            icon = R.drawable.ic_sparkle,
            onCanvas = true,
            action = { TextButton(onClick = { actions.onDailyOff(false) }) { Text(stringResource(R.string.daily_turn_on)) } },
        )
        return
    }
    // Something in a look may have been deleted since this morning
    val looks = remember(state.looks, pieces) {
        state.looks.mapNotNull { look -> look.garmentIds.mapNotNull(pieces::get).takeIf { it.size == look.garmentIds.size }?.let { look to it } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.daily_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { actions.onDailyOff(true) }) {
                Text(stringResource(R.string.daily_turn_off), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Occasion.entries.forEach { TagPill(it.label, selected = it == state.occasion, onClick = { actions.onDailyOccasion(it) }, onCanvas = true) }
        }
        state.error?.let { NoticeCard(text = it, isError = true, icon = R.drawable.ic_error, onCanvas = true) }
        if (state.generating) {
            NoticeCard(
                text = stringResource(R.string.daily_running),
                icon = R.drawable.ic_sparkle,
                onCanvas = true,
                action = { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) },
            )
        }
        if (looks.isNotEmpty()) {
            val list = rememberLazyListState()
            // More looks go to the end, so show where they start
            var seen by remember(state.occasion) { mutableIntStateOf(looks.size) }
            LaunchedEffect(looks.size) {
                if (looks.size > seen) list.animateScrollToItem(seen)
                seen = looks.size
            }
            LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(looks, key = { i, _ -> i }) { _, (look, worn) ->
                    LookCard(look, worn, Modifier.width(300.dp), occasion = state.occasion.label)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (rated == 0) stringResource(R.string.daily_learn) else pluralStringResource(R.plurals.daily_learned, rated, rated),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = actions.onDailyMore, enabled = !state.generating) {
                AppIcon(R.drawable.ic_sparkle, null, size = 15.dp)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(if (looks.isEmpty()) R.string.daily_make else R.string.daily_more))
            }
        }
    }
}
