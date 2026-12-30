package io.github.nix18.wardrobe.ui.garment

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.data.catalog.CatalogJob
import io.github.nix18.wardrobe.ui.components.LocalImage

/** The shop-catalog picture of one item, and what can be done with it */
data class CatalogThumbnail(
    val image: String?,
    val job: CatalogJob? = null,
    /** False without an image service: an existing thumbnail can only be removed then */
    val canDraw: Boolean = true,
)

@Composable
internal fun CatalogThumbnailCard(
    thumbnail: CatalogThumbnail,
    onDraw: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drawing = thumbnail.job?.running == true
    val error = thumbnail.job?.error
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(92.dp).clip(MaterialTheme.shapes.small)
                    .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center,
            ) {
                LocalImage(thumbnail.image, stringResource(R.string.catalog_title), Modifier.fillMaxSize())
                if (drawing) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.catalog_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        drawing -> stringResource(R.string.catalog_drawing)
                        error != null -> error
                        else -> stringResource(R.string.catalog_hint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Row {
                    if (drawing) {
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                    } else {
                        if (thumbnail.canDraw) {
                            TextButton(onClick = onDraw) {
                                Text(stringResource(if (thumbnail.image == null) R.string.catalog_create else R.string.catalog_redo))
                            }
                        }
                        if (thumbnail.image != null) {
                            TextButton(onClick = onRemove) { Text(stringResource(R.string.catalog_remove)) }
                        }
                    }
                }
            }
        }
    }
}
