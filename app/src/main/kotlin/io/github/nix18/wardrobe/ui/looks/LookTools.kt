package io.github.nix18.wardrobe.ui.looks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.repo.Ratings
import io.github.nix18.wardrobe.data.tryon.QueueProblem
import io.github.nix18.wardrobe.data.tryon.TryOnJob
import io.github.nix18.wardrobe.data.tryon.TryOnSetup

/** A look to be made into a try-on image; [setup] is only given when it shouldn't be that of the try-on page */
data class QueueRequest(
    val worn: List<WornGarment>,
    val title: String,
    val note: String = "",
    val storeItemId: String? = null,
    val setup: TryOnSetup? = null,
) {
    val pieces: List<String> = worn.map { it.key }.distinct()
}

/**
 * What can be done with a combination of clothes wherever one is shown: rate it, put it in the queue, take it to the
 * try-on page. [LooksHost] fills it in for the whole app; without that nothing happens, which suits previews and screenshots.
 */
class LookTools(
    val ratings: Ratings = emptyMap(),
    /** Try-ons that are waiting, being made or failed */
    val jobs: List<TryOnJob> = emptyList(),
    /** The latest outfit that was made of these pieces */
    val made: Map<Set<String>, String> = emptyMap(),
    /** The rating, or null to take it back, and what the outfit is for */
    val onRate: (pieces: List<String>, liked: Boolean?, occasion: String) -> Unit = { _, _, _ -> },
    val onQueue: (QueueRequest, onProblem: (QueueProblem) -> Unit) -> Unit = { _, _ -> },
    val onTryOn: (List<WornGarment>, wearNote: String) -> Unit = { _, _ -> },
    /** New pictures for outfits whose clothes changed, by the ids of the outfits */
    val onMakeAgain: (List<String>, onProblem: (QueueProblem) -> Unit) -> Unit = { _, _ -> },
    val onOpenOutfit: (String) -> Unit = {},
    val onOpenPiece: (garmentId: String, partId: String?) -> Unit = { _, _ -> },
    val onOpenAiSettings: () -> Unit = {},
    val onStyleMe: () -> Unit = {},
    /** Opens Style Me with looks around one piece */
    val onStyleAround: (pieceKey: String) -> Unit = {},
)

val LocalLookTools = compositionLocalOf { LookTools() }

/** The language the AI should answer in */
@Composable
fun currentLanguageTag(): String = LocalConfiguration.current.locales[0]?.toLanguageTag().orEmpty().ifBlank { "en" }
