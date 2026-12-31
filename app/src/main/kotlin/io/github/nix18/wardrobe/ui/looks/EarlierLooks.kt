package io.github.nix18.wardrobe.ui.looks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.data.ai.EarlierLook
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.ui.components.formatDate

/** Every look the app remembers, so that nothing is out of reach only because it isn't suggested again */
@Composable
internal fun EarlierLooks(looks: List<EarlierLook>, pieceByKey: Map<String, StylistDeckPiece>, onRemove: (EarlierLook) -> Unit) {
    val shown = remember(looks, pieceByKey) {
        latestFirst(looks).mapNotNull { earlier ->
            // Without one of its pieces it isn't that look anymore
            earlier.look.garmentIds.mapNotNull(pieceByKey::get).takeIf { it.isNotEmpty() && it.size == earlier.look.garmentIds.size }?.let { earlier to it }
        }
    }
    var limit by rememberSaveable { mutableIntStateOf(PAGE) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(if (shown.isEmpty()) R.string.earlier_none else R.string.earlier_about),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        var last: String? = null
        shown.take(limit).forEach { (earlier, pieces) ->
            val heading = headingOf(earlier)
            if (heading != last) Text(heading, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
            last = heading
            key(earlier.pieces) {
                val look = earlier.look
                LookCard(
                    if (look.title.isBlank()) look.copy(title = pieces.joinToString(" + ") { it.name }) else look,
                    pieces,
                    Modifier.fillMaxWidth(),
                    occasion = earlier.wish,
                    onRemove = { onRemove(earlier) },
                )
            }
        }
        if (shown.size > limit) {
            OutlinedButton(onClick = { limit += PAGE }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.earlier_more, shown.size - limit)) }
        }
    }
}

/** The latest round first, and the looks of a round in their own order */
internal fun latestFirst(looks: List<EarlierLook>): List<EarlierLook> {
    val (dated, old) = looks.partition { it.at > 0 }
    return dated.sortedByDescending { it.at } + old.asReversed()
}

@Composable
private fun headingOf(earlier: EarlierLook): String =
    if (earlier.at == 0L) stringResource(R.string.earlier_undated) else {
        listOf(formatDate(earlier.at), if (earlier.daily) stringResource(R.string.daily_title) else "", earlier.wish).filter { it.isNotBlank() }.joinToString(" · ")
    }

private const val PAGE = 10
