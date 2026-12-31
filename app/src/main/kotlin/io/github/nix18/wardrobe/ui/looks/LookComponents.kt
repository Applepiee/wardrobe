package io.github.nix18.wardrobe.ui.looks

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.ai.Tuck
import io.github.nix18.wardrobe.core.model.TryOnSlot
import io.github.nix18.wardrobe.data.ai.StylistDeckPiece
import io.github.nix18.wardrobe.data.repo.of
import io.github.nix18.wardrobe.data.tryon.QueueProblem
import io.github.nix18.wardrobe.data.tryon.wears
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.GarmentPartImage
import io.github.nix18.wardrobe.ui.components.atelier.TactilePreset
import io.github.nix18.wardrobe.ui.components.atelier.tactileClickable
import io.github.nix18.wardrobe.ui.theme.extraColors

/** Opens Style Me; in the header of the main pages */
@Composable
fun StyleMeButton(modifier: Modifier = Modifier) {
    val tools = LocalLookTools.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.extraColors.brand,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier.tactileClickable(preset = TactilePreset.PetalPill, role = Role.Button, clipShape = CircleShape, onClick = tools.onStyleMe),
    ) {
        Row(Modifier.heightIn(min = 34.dp).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_sparkle, null, size = 14.dp)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.style_me), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Thumbs up and down for a combination of clothes; a second tap takes the rating back. [occasion] is what it was meant for. */
@Composable
fun RateButtons(pieces: List<String>, modifier: Modifier = Modifier, occasion: String = "", onRated: (Boolean?) -> Unit = {}) {
    if (pieces.isEmpty()) return
    val tools = LocalLookTools.current
    val rated = tools.ratings.of(pieces)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        listOf(
            Triple(true, R.drawable.ic_thumb_up, R.string.look_like),
            Triple(false, R.drawable.ic_thumb_down, R.string.look_dislike),
        ).forEach { (liked, icon, label) ->
            val on = rated == liked
            IconToggleButton(checked = on, onCheckedChange = { tools.onRate(pieces, liked.takeIf { !on }, occasion); onRated(liked.takeIf { !on }) }, modifier = Modifier.size(38.dp)) {
                Surface(
                    shape = CircleShape,
                    color = if (on) MaterialTheme.extraColors.brand else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    AppIcon(icon, stringResource(label), Modifier.padding(7.dp), size = 16.dp)
                }
            }
        }
    }
}

/** Puts a look in the queue and then shows how far it is; [onSee] opens the finished picture when there is one */
@Composable
fun QueueButton(
    request: QueueRequest,
    modifier: Modifier = Modifier,
    @StringRes label: Int = R.string.queue_add,
    primary: Boolean = false,
    onSee: (() -> Unit)? = LocalLookTools.current.let { tools -> tools.made[request.pieces.toSet()]?.let { id -> { tools.onOpenOutfit(id) } } },
) {
    val tools = LocalLookTools.current
    var problem by remember(request.pieces) { mutableStateOf<QueueProblem?>(null) }
    val job = tools.jobs.firstOrNull { it.wears(request.pieces) && it.storeItemId == request.storeItemId && (it.running || it.error != null) }
    val busy = job != null && job.error == null
    val text = when {
        job?.error != null -> R.string.queue_failed
        job?.queued == true -> R.string.queue_waiting
        busy -> R.string.queue_running
        onSee != null -> R.string.queue_see
        else -> label
    }
    val add = {
        problem = null
        tools.onQueue(request) { problem = it }
    }
    val content: @Composable () -> Unit = {
        when {
            busy && !job.queued -> CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
            busy -> AppIcon(R.drawable.ic_check, null, size = 16.dp)
            job == null && onSee != null -> AppIcon(R.drawable.ic_outfit, null, size = 16.dp)
            else -> AppIcon(R.drawable.ic_plus_bold, null, size = 14.dp)
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(text), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val onClick = if (job == null && onSee != null) onSee else add
    val size = Modifier.fillMaxWidth().heightIn(min = 44.dp)
    val padding = PaddingValues(horizontal = 12.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (primary) {
            Button(onClick, size, enabled = !busy && request.worn.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand), contentPadding = padding) { content() }
        } else {
            OutlinedButton(onClick, size, enabled = !busy && request.worn.isNotEmpty(), contentPadding = padding) { content() }
        }
        job?.error?.let { ProblemText(it) }
        problem?.let { QueueProblemText(it) }
    }
}

/** Why nothing was put in the queue, and what to do about it */
@Composable
internal fun QueueProblemText(problem: QueueProblem) {
    val tools = LocalLookTools.current
    when (problem) {
        QueueProblem.NO_MODEL -> ProblemText(stringResource(R.string.queue_no_model))
        QueueProblem.NO_SERVICE -> Row(verticalAlignment = Alignment.CenterVertically) {
            ProblemText(stringResource(R.string.queue_no_service), Modifier.weight(1f))
            TextButton(onClick = tools.onOpenAiSettings) { Text(stringResource(R.string.tasks_setup_ai)) }
        }
    }
}

@Composable
internal fun ProblemText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 4, overflow = TextOverflow.Ellipsis)

@get:StringRes
internal val Tuck.labelRes: Int
    get() = when (this) {
        Tuck.IN -> R.string.tuck_in
        Tuck.HALF -> R.string.tuck_half
        Tuck.OUT -> R.string.tuck_out
    }

/** For the note of the try-on, which the image model follows */
private val Tuck.noteRes: Int
    get() = when (this) {
        Tuck.IN -> R.string.tuck_in_note
        Tuck.HALF -> R.string.tuck_half_note
        Tuck.OUT -> R.string.tuck_out_note
    }

/** How [pieces] of the look are worn, for the note of the try-on */
@Composable
internal fun AiOutfitProposal.wearNote(pieces: List<StylistDeckPiece>): String {
    val tucks = pieces.mapNotNull { piece -> tuck[piece.key]?.let { stringResource(it.noteRes, piece.name.take(40)) } }
    // Without shoes in the look the model keeps their own, with the socks that are in them. Socks from the wardrobe have their own photo.
    val named = socks.isNotBlank() && pieces.any { it.slot == TryOnSlot.SHOES } && pieces.none { SOCKS.containsMatchIn(it.name) || "cat-socks" in it.categoryIds }
    return (tucks + listOfNotNull(if (named) stringResource(R.string.socks_note, socks) else null)).joinToString(" ")
}

private val SOCKS = Regex("\\bsocks?\\b|stocking", RegexOption.IGNORE_CASE)

/** Which socks to wear; nothing when the AI didn't say */
@Composable
internal fun SocksLine(socks: String, modifier: Modifier = Modifier) {
    if (socks.isBlank()) return
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(stringResource(R.string.socks_label)) }
            append(" $socks")
        },
        modifier,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** The clothes of a look next to each other; [tag] says something about a piece, such as that it is new */
@Composable
internal fun PieceRow(
    pieces: List<StylistDeckPiece>,
    modifier: Modifier = Modifier,
    tag: @Composable (StylistDeckPiece) -> String? = { null },
    canOpen: (StylistDeckPiece) -> Boolean = { true },
) {
    val tools = LocalLookTools.current
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pieces.forEach { piece ->
            Column(
                // Rounder corners would cut into the name
                Modifier.width(72.dp).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 3.dp, bottomEnd = 3.dp)).then(
                    if (canOpen(piece)) Modifier.clickable { tools.onOpenPiece(piece.garmentId, piece.partId) } else Modifier,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.BottomCenter) {
                    GarmentPartImage(piece.thumbName, piece.bbox, piece.name, Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium))
                    tag(piece)?.let {
                        Surface(shape = CircleShape, color = MaterialTheme.extraColors.brand, contentColor = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(4.dp)) {
                            Text(it, fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                }
                Text(
                    piece.name,
                    style = MaterialTheme.typography.labelSmall,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                )
            }
        }
    }
}

/** A look the AI came up with, with everything that can be done with it. [pieces] are its clothes from inner to outer. */
@Composable
internal fun LookCard(
    look: AiOutfitProposal,
    pieces: List<StylistDeckPiece>,
    modifier: Modifier = Modifier,
    occasion: String = "",
    /** Set for a look with something from a store, which can't be opened in the wardrobe or on the try-on page */
    storeItemId: String? = null,
    onSee: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val tools = LocalLookTools.current
    val worn = pieces.map { it.worn }
    val note = look.wearNote(pieces)
    val request = QueueRequest(worn, pieces.joinToString(" + ") { it.name }, note, storeItemId)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.extraColors.card,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(look.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (look.vibe.isNotBlank()) {
                        Text(look.vibe, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extraColors.brand, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // What the user thinks of clothes they don't own says little about the wardrobe
                if (storeItemId == null) RateButtons(pieces.map { it.key }, occasion = occasion)
                if (onRemove != null) IconButton(onRemove, Modifier.size(38.dp)) { AppIcon(R.drawable.ic_close, stringResource(R.string.earlier_remove), size = 16.dp) }
            }
            PieceRow(pieces, tag = { piece -> look.tuck[piece.key]?.let { stringResource(it.labelRes) } }, canOpen = { it.garmentId != storeItemId })
            SocksLine(look.socks)
            if (look.reason.isNotBlank()) {
                Text(look.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            if (storeItemId != null) {
                QueueButton(request, Modifier.fillMaxWidth(), label = R.string.store_make_image, primary = onSee == null, onSee = onSee)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { tools.onTryOn(worn, note) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.extraColors.brand),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.weight(0.8f).heightIn(min = 44.dp),
                    ) { Text(stringResource(R.string.look_try_on), maxLines = 1) }
                    QueueButton(request, Modifier.weight(1.2f))
                }
            }
        }
    }
}
