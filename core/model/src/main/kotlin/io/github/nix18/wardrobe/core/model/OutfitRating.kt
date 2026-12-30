package io.github.nix18.wardrobe.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Thumbs up or down for a combination of clothes. It belongs to the pieces and not to a picture, so a look that was
 * rated as an idea keeps its rating once it is tried on.
 */
@Serializable
data class OutfitRating(
    /** Follows from [pieces], see [idOf]: two devices that rate the same look change the same record */
    override val id: String,
    /** [WornGarment.key] of every piece */
    val pieces: List<String>,
    val liked: Boolean,
    /** What the look was for, in words: occasions, or what the user had asked for */
    val occasion: String = "",
    val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
) : SyncEntity {
    companion object {
        fun idOf(pieces: Collection<String>): String =
            UUID.nameUUIDFromBytes(pieces.distinct().sorted().joinToString("\n").encodeToByteArray()).toString()
    }
}
