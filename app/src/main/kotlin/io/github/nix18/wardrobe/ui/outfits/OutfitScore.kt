package io.github.nix18.wardrobe.ui.outfits

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.data.ai.OutfitTip
import io.github.nix18.wardrobe.data.tryon.TryOnSetup
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.GarmentPartImage
import io.github.nix18.wardrobe.ui.looks.LocalLookTools
import io.github.nix18.wardrobe.ui.looks.QueueButton
import io.github.nix18.wardrobe.ui.looks.QueueRequest
import io.github.nix18.wardrobe.ui.theme.extraColors
import io.github.nix18.wardrobe.ui.tryon.OutfitDetailUiState

/** The score on the picture of an outfit, in the corner where neither the face nor the clothes are */
@Composable
internal fun ScoreBadge(score: Int, modifier: Modifier = Modifier) {
    val spoken = stringResource(R.string.score_spoken, score)
    Surface(
        shape = CircleShape,
        color = MaterialTheme.extraColors.imageLabel.copy(alpha = 0.76f),
        contentColor = Color.White,
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
    ) {
        Text(score.toString(), fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

/** What the AI thinks of the finished outfit, and what would make it better: first from the wardrobe, then from a shop */
@Composable
internal fun OutfitScoreCard(state: OutfitDetailUiState, onRate: () -> Unit, onSearchShops: (String) -> Unit) {
    val outfit = state.outfit ?: return
    val tags = outfit.tags ?: return
    val score = tags.score
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.extraColors.card,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (score == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.score_none), style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = onRate, enabled = !state.describing) {
                        if (state.describing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else AppIcon(R.drawable.ic_sparkle, null, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.score_rate))
                    }
                }
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ScoreRing(score)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(scoreLabel(score)), style = MaterialTheme.typography.titleMedium)
                    if (tags.verdict.isNotBlank()) Text(tags.verdict, style = MaterialTheme.typography.bodyMedium, color = muted)
                }
            }
            val (have, need) = state.tips.partition { it.piece != null }
            if (have.isNotEmpty()) {
                Text(stringResource(R.string.score_wear), style = MaterialTheme.typography.titleSmall)
                // Made like this one, so that the two can be compared
                have.forEach { WardrobeTip(it, TryOnSetup(outfit.bodyProfileId, outfit.poseId, outfit.backgroundId)) }
            }
            if (need.isNotEmpty()) {
                Text(stringResource(R.string.score_buy), style = MaterialTheme.typography.titleSmall)
                need.forEach { (tip) ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(tip.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (tip.reason.isNotBlank()) Text(tip.reason, style = MaterialTheme.typography.bodyMedium, color = muted)
                        OutlinedButton(onClick = { onSearchShops(tip.search.ifBlank { tip.title }) }, shape = CircleShape) {
                            AppIcon(R.drawable.ic_search, null, size = 16.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.shopping_search_shops))
                        }
                    }
                }
            }
        }
    }
}

/** A piece the user has, with a button that makes the outfit with it */
@Composable
private fun WardrobeTip(tip: OutfitTip, setup: TryOnSetup) {
    val piece = tip.piece ?: return
    val tools = LocalLookTools.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GarmentPartImage(
            piece.thumbName, piece.bbox, piece.name,
            Modifier.size(72.dp).clip(MaterialTheme.shapes.medium).clickable { tools.onOpenPiece(piece.garmentId, piece.partId) },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(piece.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (tip.tip.reason.isNotBlank()) Text(tip.tip.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (tip.look.isNotEmpty()) {
                QueueButton(
                    QueueRequest(tip.look.map { it.worn }, tip.look.joinToString(" + ") { it.name }, setup = setup),
                    Modifier.padding(top = 4.dp),
                    label = R.string.upgrade_make,
                )
            }
        }
    }
}

@Composable
private fun ScoreRing(score: Int) {
    val spoken = stringResource(R.string.score_spoken, score)
    Box(Modifier.size(72.dp).clearAndSetSemantics { contentDescription = spoken }, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { score / 100f },
            modifier = Modifier.size(72.dp),
            color = MaterialTheme.extraColors.brand,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            strokeWidth = 5.dp,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(score.toString(), fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.score_of), fontSize = 10.5.sp, lineHeight = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The steps are those the AI is told to use */
@StringRes
private fun scoreLabel(score: Int): Int = when {
    score >= 90 -> R.string.score_outstanding
    score >= GOOD_SCORE -> R.string.score_great
    score >= 60 -> R.string.score_fine
    score >= 40 -> R.string.score_off
    else -> R.string.score_bad
}

/** From here on an outfit works really well */
internal const val GOOD_SCORE = 75
