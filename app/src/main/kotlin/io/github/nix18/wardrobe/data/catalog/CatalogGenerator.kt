package io.github.nix18.wardrobe.data.catalog

import android.util.Log
import io.github.nix18.wardrobe.core.ai.AiException
import io.github.nix18.wardrobe.core.ai.image.GeneratedImage
import io.github.nix18.wardrobe.core.ai.image.TryOnAiService
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.AnalysisStatus
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.GarmentImage
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.data.ai.AiService
import io.github.nix18.wardrobe.data.ai.CloseUpReader
import io.github.nix18.wardrobe.data.ai.MAX_CLOSE_UPS
import io.github.nix18.wardrobe.data.ai.closeUpInfo
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.tasks.ImageTaskRunner
import io.github.nix18.wardrobe.data.tryon.ImageProgress
import io.github.nix18.wardrobe.data.tryon.StepState
import io.github.nix18.wardrobe.data.tryon.toUserMessage
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** A thumbnail being drawn; finished ones leave the list, failed ones stay until they are retried or dismissed */
data class CatalogJob(
    val garmentId: String,
    val name: String,
    /** Thumbnail of the photo */
    val photo: String?,
    override val step: StepState = StepState.Pending,
) : ImageProgress

/**
 * Draws a shop-catalog picture of an item from its cover photo, together with close-ups of the fabric if there are any,
 * and shows it on the wardrobe cards.
 * The photo itself stays untouched, and it is the photo that try-ons use.
 */
@Singleton
class CatalogGenerator @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val images: ImageStore,
    private val garments: GarmentRepository,
    private val settings: SettingsRepository,
    private val runner: ImageTaskRunner,
    private val closeUps: CloseUpReader,
) {
    private val _jobs = MutableStateFlow<Map<String, CatalogJob>>(emptyMap())
    val jobs: StateFlow<Map<String, CatalogJob>> = _jobs.asStateFlow()
    private val running = ConcurrentHashMap<String, Job>()

    /** Shorter in tests */
    internal var rateLimitWaitMs = 20_000L

    /** Items with a photo but without a thumbnail, leaving out those still being recognized */
    val missing: Flow<List<String>> = garments.summaries.map { list ->
        list.filter { !it.catalogThumb && it.thumbName != null && it.aiStatus !in RECOGNIZING }.map { it.id }
    }

    /** Called for each new item once its details are known */
    fun onItemReady(garmentId: String) {
        scope.launch {
            if (!settings.current().autoCatalog || !ai.hasImageProvider()) return@launch
            if (garments.get(garmentId)?.catalogImage == null) generate(garmentId)
        }
    }

    fun generateAll(garmentIds: List<String>) = garmentIds.forEach(::generate)

    /** Draws the thumbnail, or draws it again; does nothing while one is already being drawn */
    fun generate(garmentId: String) {
        if (running[garmentId]?.isActive == true) return
        _jobs.update { it + (garmentId to CatalogJob(garmentId, _jobs.value[garmentId]?.name.orEmpty(), _jobs.value[garmentId]?.photo)) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var file: String? = null
            try {
                garments.get(garmentId)?.let { item -> update(garmentId) { it.copy(name = item.displayName, photo = item.coverImage?.thumbName) } }
                runner.runQuick(onStart = { update(garmentId) { it.copy(step = StepState.Running) } }) {
                    repeat(DRAWINGS) {
                        // Read again: the item may have changed while waiting
                        val garment = garments.get(garmentId)?.let { closeUps.prepare(it) } ?: return@runQuick
                        val cover = garment.coverImage ?: error("This item has no photo")
                        val picture = draw(garment, cover)
                        // The cover may have been replaced or got other colors in the meantime: draw the new one then
                        if (garments.get(garmentId)?.coverImage?.fileName != cover.fileName) return@repeat
                        withContext(NonCancellable) {
                            val saved = images.saveGenerated(picture.bytes).also { file = it }
                            if (garments.setCatalogImage(garmentId, saved)) file = null
                        }
                        return@runQuick
                    }
                }
                _jobs.update { it - garmentId }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "catalog thumbnail failed", e)
                update(garmentId) { it.copy(step = StepState.Failed(e.toUserMessage())) }
                // A wrong key or an empty balance fails for every item, so don't try the rest
                if (e is AiException && (e.outOfCredit || e.kind in STOP_KINDS)) stopWaiting(e.toUserMessage())
            } finally {
                // Only its own entry: after a cancel, a new one may already be running
                running.remove(garmentId, coroutineContext.job)
                file?.let { withContext(NonCancellable) { images.deleteWithThumbs(listOf(it)) } }
            }
        }
        running[garmentId] = job
        job.start()
    }

    private suspend fun draw(garment: Garment, cover: GarmentImage): GeneratedImage {
        val service = ai.imageServiceFor(AiTask.CATALOG)
        val photo = images.readGarmentForAi(cover.fileName, garment.tryOn.bbox.takeIf { shownParts(garment).size <= 1 }, PHOTO_SIDE)
        val details = garment.detailPhotos.filter { images.exists(it.fileName) }
            .take(minOf(MAX_CLOSE_UPS, TryOnAiService.maxInputImages(service.config) - 1))
            .map { TryOnAiService.CloseUpReference(images.readGarmentForAi(it.fileName, null, CLOSE_UP_SIDE), listOf(it.closeUpInfo("the item"))) }
        return waitingForRateLimit {
            ai.tryOnService().catalogPhoto(
                config = service.config,
                photo = photo,
                name = garment.displayName,
                description = garment.tags.description,
                parts = shownParts(garment),
                quality = service.quality,
                closeUps = details,
                fit = garment.tags[TagDimension.FIT].firstOrNull()?.takeIf { garment.hasOneFit },
            )
        }
    }

    fun cancel(garmentId: String) {
        running.remove(garmentId)?.cancel()
        _jobs.update { it - garmentId }
    }

    /** Removes the drawn thumbnail, so the card shows the photo again */
    suspend fun remove(garmentId: String) {
        cancel(garmentId)
        garments.setCatalogImage(garmentId, null)
    }

    /** New accounts may only make a few images per minute, so a long list has to wait now and then */
    private suspend fun <T> waitingForRateLimit(block: suspend () -> T): T {
        repeat(RATE_LIMIT_WAITS) {
            try {
                return block()
            } catch (e: AiException) {
                if (e.kind != AiException.Kind.RATE_LIMIT || e.outOfCredit) throw e
                delay(maxOf(e.retryAfterMs ?: 0, rateLimitWaitMs).coerceAtMost(MAX_WAIT_MS))
            }
        }
        return block()
    }

    private fun stopWaiting(message: String) {
        _jobs.value.values.filter { it.step == StepState.Pending }.forEach { waiting ->
            running.remove(waiting.garmentId)?.cancel()
            update(waiting.garmentId) { it.copy(step = StepState.Failed(message)) }
        }
    }

    private fun update(id: String, transform: (CatalogJob) -> CatalogJob) =
        _jobs.update { jobs -> jobs[id]?.let { jobs + (id to transform(it)) } ?: jobs }

    private fun shownParts(garment: Garment): List<String> =
        garment.tryOn.identifiedParts.filter { it.enabled }.map { it.name }.filter { it.isNotBlank() }

    private companion object {
        const val TAG = "CatalogGenerator"

        /** Enough detail for a small picture, and fewer input tokens than the full photo */
        const val PHOTO_SIDE = 768

        /** A close-up only has to show the fabric */
        const val CLOSE_UP_SIDE = 512

        /** Once more when the photo changed while it was drawn */
        const val DRAWINGS = 2
        val RECOGNIZING = setOf(AnalysisStatus.PENDING, AnalysisStatus.RUNNING)
        val STOP_KINDS = setOf(AiException.Kind.AUTH, AiException.Kind.CONFIG, AiException.Kind.UNSUPPORTED, AiException.Kind.NOT_FOUND)
        const val RATE_LIMIT_WAITS = 5
        const val MAX_WAIT_MS = 60_000L
    }
}
