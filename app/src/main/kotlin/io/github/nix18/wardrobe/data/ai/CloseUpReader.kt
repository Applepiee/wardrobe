package io.github.nix18.wardrobe.data.ai

import android.util.Log
import io.github.nix18.wardrobe.core.ai.PhotoLook
import io.github.nix18.wardrobe.core.ai.prompt.ImagePrompts
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.GarmentImage
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** Close-ups sent per item */
const val MAX_CLOSE_UPS = 2

/** [item] names the piece the photo belongs to */
fun GarmentImage.closeUpInfo(item: String) = ImagePrompts.CloseUpInfo(item, texture, sure = closeUp == true)

/**
 * Finds out which photos of an item are close-ups of its fabric and puts into words what they show, so that the image
 * model gets both the photo and a description. Each photo is looked at once; the answer is saved with it.
 */
@Singleton
class CloseUpReader @Inject constructor(
    private val ai: AiService,
    private val garments: GarmentRepository,
) {
    /** The item with every photo that will be sent looked at. Without an AI service that can see, it comes back as it is. */
    suspend fun prepare(garment: Garment): Garment {
        val cover = garment.coverImage ?: return garment
        val open = garment.detailPhotos.filter { it.closeUp == null || it.texture.isBlank() }.take(MAX_LOOKS)
        if (open.isEmpty() || !ai.isConfigured()) return garment
        open.forEach { photo ->
            look(cover.fileName, photo.fileName, garment.displayName)?.let { seen ->
                // The user's own choice counts, whatever the model thinks it sees
                val closeUp = photo.closeUp ?: seen.closeUp
                garments.setCloseUp(photo.id, closeUp, if (closeUp) seen.texture else "")
            }
        }
        return garments.get(garment.id) ?: garment
    }

    /** Null when it didn't work out: the photo is then sent without a description, which is no reason to stop */
    suspend fun look(cover: String, photo: String, name: String): PhotoLook? = try {
        ai.lookAtPhoto(cover, photo, name)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "looking at an added photo failed", e)
        null
    }

    private companion object {
        const val TAG = "CloseUpReader"
        const val MAX_LOOKS = 4
    }
}
