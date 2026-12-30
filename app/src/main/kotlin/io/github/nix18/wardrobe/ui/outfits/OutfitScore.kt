package io.github.nix18.wardrobe.ui.outfits

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.model.BuyTip
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.theme.extraColors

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

/** What the AI thinks of the finished outfit, and what to buy to make it better */
@Composable
internal fun OutfitScoreCard(score: Int?, verdict: String, buys: List<BuyTip>, rating: Boolean, onRate: () -> Unit, onSearchShops: (String) -> Unit) {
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
                    OutlinedButton(onClick = onRate, enabled = !rating) {
                        if (rating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else AppIcon(R.drawable.ic_sparkle, null, size = 16.dp)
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
                    if (verdict.isNotBlank()) Text(verdict, style = MaterialTheme.typography.bodyMedium, color = muted)
                }
            }
            if (buys.isNotEmpty()) {
                Text(stringResource(R.string.score_buy), style = MaterialTheme.typography.titleSmall)
                buys.forEach { tip ->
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
