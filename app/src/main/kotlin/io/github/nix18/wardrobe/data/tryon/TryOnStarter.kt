package io.github.nix18.wardrobe.data.tryon

import io.github.nix18.wardrobe.core.model.LookOverride
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** What is chosen on the try-on page */
data class TryOnSetup(
    val modelId: String? = null,
    val poseId: String? = null,
    val backgroundId: String? = null,
    val look: LookOverride = LookOverride(),
)

/** Why a try-on couldn't be put in the queue */
enum class QueueProblem { NO_SERVICE, NO_MODEL }

/** Puts a look in the queue from any page, with the model, pose and background of the try-on page */
@Singleton
class TryOnStarter @Inject constructor(
    private val generator: TryOnGenerator,
    private val bodies: BodyProfileRepository,
    private val providers: AiProviderRepository,
) {
    /** Kept up to date by the try-on page; as long as that wasn't opened, the default model is used */
    @Volatile
    var setup = TryOnSetup()

    /**
     * Null when it is in the queue. A look that is already there isn't added again, and one that failed gets another try.
     * [like] is used instead of what is chosen on the try-on page; [replaces] is the outfit that gets the picture.
     */
    suspend fun queue(worn: List<WornGarment>, title: String, note: String = "", storeItemId: String? = null, like: TryOnSetup? = null, replaces: String? = null): QueueProblem? {
        if (providers.getAll().none { it.apiFormat.generatesImages }) return QueueProblem.NO_SERVICE
        val chosen = like ?: setup
        val models = bodies.profiles.first()
        val model = models.firstOrNull { it.id == chosen.modelId } ?: models.firstOrNull { it.isDefault } ?: models.firstOrNull()
        if (model?.frontImage == null) return QueueProblem.NO_MODEL
        val same = generator.jobs.value.firstOrNull { it.storeItemId == storeItemId && it.replaces == replaces && it.wears(worn.map { w -> w.key }) }
        when {
            same == null -> generator.start(model.id, worn, note, chosen.poseId, title, chosen.look.relativeTo(model.look), chosen.backgroundId, storeItemId, replaces)
            // The clothes may have changed again since that attempt
            same.error != null && replaces != null -> {
                generator.dismiss(same.id)
                generator.start(model.id, worn, note, chosen.poseId, title, chosen.look.relativeTo(model.look), chosen.backgroundId, storeItemId, replaces)
            }
            same.error != null -> generator.retry(same.id)
        }
        return null
    }
}

/** Whether these are the clothes of this try-on */
fun TryOnJob.wears(pieces: Collection<String>): Boolean = worn.mapTo(HashSet()) { it.key } == pieces.toSet()
