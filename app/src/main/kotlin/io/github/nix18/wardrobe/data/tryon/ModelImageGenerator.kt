package io.github.nix18.wardrobe.data.tryon

import android.net.Uri
import android.util.Log
import io.github.nix18.wardrobe.core.domain.ModelSheet
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.Ids
import io.github.nix18.wardrobe.data.ai.AiService
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.tasks.ImageTaskRunner
import io.github.nix18.wardrobe.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Progress of one model's images */
data class ModelJob(
    val id: String,
    val modelId: String,
    override val step: StepState = StepState.Pending,
    /** Still waiting in the queue */
    val queued: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
) : ImageProgress

/**
 * Creates a model: one image model call draws a reference sheet (head close-up and front view, see [ModelSheet]) that is cut
 * into two images on the device. Try-on uses the front view as its base and the close-up as likeness reference.
 * - With a photo of the user, the sheet is drawn from the photo; otherwise from the measurements, appearance and look.
 * - A photo can also be the front view as it is, without AI.
 * - When the model doesn't draw two columns (image editors that keep the format of the photo), a portrait result becomes the front view.
 *
 * Tasks run in an app-level coroutine, because images are billed even when the page is left, and share the queue of
 * [ImageTaskRunner] with try-ons. Finished tasks leave the list; failed ones stay so they can be retried.
 */
@Singleton
class ModelImageGenerator @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val bodies: BodyProfileRepository,
    private val imageStore: ImageStore,
    private val runner: ImageTaskRunner,
) {
    private val _jobs = MutableStateFlow<Map<String, ModelJob>>(emptyMap())
    val jobs: StateFlow<Map<String, ModelJob>> = _jobs.asStateFlow()
    private val running = ConcurrentHashMap<String, Job>()

    fun isRunning(modelId: String): Boolean = running[modelId]?.isActive == true

    /** Draws the close-up and the front view */
    fun generate(modelId: String, note: String = ""): Boolean = launch(modelId) { run(modelId, note) }

    /** Draws the model from a photo, which is kept as the source photo */
    fun generateFromPhoto(modelId: String, photo: Uri, note: String = ""): Boolean = launch(
        modelId,
        // Save the photo before queueing: the permission to read it can expire while waiting
        prepare = {
            val stored = imageStore.import(photo)
            bodies.update(modelId) { it.copy(sourceImage = stored.fileName) } ?: throw IllegalStateException(MODEL_GONE)
        },
    ) { run(modelId, note) }

    /** Draws a failed model again; false when it did not fail or is still running */
    fun retryFailed(modelId: String, note: String = ""): Boolean {
        if (_jobs.value[modelId]?.error == null) return false
        return generate(modelId, note)
    }

    /** Uses a photo as the front view, without AI. The close-up shows another person then, so it is removed */
    suspend fun setFrontPhoto(modelId: String, photo: Uri) {
        val stored = imageStore.import(photo)
        bodies.update(modelId) { it.copy(sourceImage = stored.fileName, frontImage = stored.fileName, headImage = null) }
    }

    suspend fun clearFront(modelId: String) {
        bodies.update(modelId) { it.copy(frontImage = null, headImage = null) }
    }

    fun cancel(modelId: String) {
        running.remove(modelId)?.cancel()
        _jobs.update { it - modelId }
    }

    /** 关闭已结束任务的进度提示 */
    fun dismiss(modelId: String) {
        if (!isRunning(modelId)) _jobs.update { it - modelId }
    }

    private fun launch(modelId: String, prepare: suspend () -> Unit = {}, block: suspend () -> Unit): Boolean {
        if (isRunning(modelId)) return false
        val job = ModelJob(Ids.newId(), modelId)
        _jobs.update { it + (modelId to job) }
        running[modelId] = scope.launch {
            try {
                prepare()
                runner.run(job.id, onStart = { update(modelId) { it.copy(queued = false, step = StepState.Running) } }) { block() }
                if (_jobs.value[modelId]?.id == job.id) _jobs.update { it - modelId }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "model generation failed", e)
                update(modelId) { it.copy(step = StepState.Failed(e.toUserMessage()), queued = false) }
            } finally {
                running.remove(modelId)
            }
        }
        return true
    }

    private fun update(modelId: String, transform: (ModelJob) -> ModelJob) = _jobs.update { jobs ->
        jobs[modelId]?.let { jobs + (modelId to transform(it)) } ?: jobs
    }

    private suspend fun run(modelId: String, note: String) {
        val profile = bodies.get(modelId) ?: throw IllegalStateException(MODEL_GONE)
        val service = ai.tryOnService()
        val source = profile.sourceImage?.takeIf { imageStore.exists(it) }
        val image = ai.imageServiceFor(if (source != null) AiTask.MODEL_CLEANUP else AiTask.MODEL_CREATE)
        val sheet = if (source != null) {
            service.cleanupSheet(image.config, imageStore.readForAi(source, PHOTO_SIDE), profile, note, image.quality)
        } else {
            service.createSheet(image.config, profile, note, image.quality)
        }
        val pixels = imageStore.decodeSheet(sheet.bytes)
        val split = withContext(Dispatchers.Default) { ModelSheet.split(pixels) }
        val (head, front) = when {
            split != null -> imageStore.saveGenerated(split.head) to imageStore.saveGenerated(split.front)
            // A single portrait image is still a usable front view
            pixels.width <= pixels.height -> null to imageStore.saveGenerated(pixels)
            else -> throw IllegalStateException("The model didn't draw a close-up and a front view side by side. Try again or choose another image model")
        }
        bodies.update(modelId) { it.copy(headImage = head, frontImage = front, sideImage = null, backImage = null) }
    }

    private companion object {
        const val TAG = "ModelImageGenerator"

        /** Longest side of the photo sent to the model */
        const val PHOTO_SIDE = 1536
        const val MODEL_GONE = "This model no longer exists"
    }
}
