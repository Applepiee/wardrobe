package io.github.nix18.wardrobe.data.tryon

import android.util.Log
import io.github.nix18.wardrobe.data.background.BackgroundRepository
import io.github.nix18.wardrobe.data.background.BackgroundRenderer
import io.github.nix18.wardrobe.core.ai.image.ReferenceBudget
import io.github.nix18.wardrobe.core.ai.image.TryOnAiService
import io.github.nix18.wardrobe.core.ai.prompt.ImagePrompts
import io.github.nix18.wardrobe.core.domain.TryOnResolver
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.Ids
import io.github.nix18.wardrobe.core.model.LookOverride
import io.github.nix18.wardrobe.core.model.NormalizedRect
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.TryOnSlot
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.core.model.referenceDescription
import io.github.nix18.wardrobe.data.ai.AiService
import io.github.nix18.wardrobe.data.ai.CloseUpReader
import io.github.nix18.wardrobe.data.ai.MAX_CLOSE_UPS
import io.github.nix18.wardrobe.data.ai.OutfitTagger
import io.github.nix18.wardrobe.data.ai.closeUpInfo
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.pose.PoseRenderer
import io.github.nix18.wardrobe.data.pose.PoseRepository
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.store.StoreRepository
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

/** An AI try-on in the queue; [outfitId] appears once the image is saved */
data class TryOnJob(
    val id: String,
    val modelId: String,
    /** What is worn, from inner to outer layer; a photo with several garments can contribute just one of them */
    val worn: List<WornGarment>,
    override val step: StepState = StepState.Pending,
    val note: String = "",
    val outfitId: String? = null,
    /** The chosen pose (a preset or the user's template); null keeps the pose of the model image */
    val poseId: String? = null,
    val backgroundId: String? = null,
    /** Name shown in lists: the selected garments */
    val title: String = "",
    /** One-off changes to the model's look for this try-on; kept when retrying */
    val look: LookOverride = LookOverride(),
    /** Still waiting in the queue */
    val queued: Boolean = true,
    /** Set when it is worn with something from a store: the picture is kept there and not with the outfits */
    val storeItemId: String? = null,
    /** Set when the picture takes the place of the one this outfit has */
    val replaces: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) : ImageProgress {
    val garmentIds: List<String> get() = worn.map { it.garmentId }.distinct()
}

/**
 * AI try-on: sends the model image and the user's own garment photos to the image model and saves the front view as an outfit.
 *
 * The garment references are always the original photos. Catalogue thumbnails are drawn by AI and may differ in detail,
 * so they are only for looking at.
 *
 * Reference order: the model's front view, the pose photo or skeleton, the optional background, the garments, close-ups of
 * their fabric, and last the model's head close-up as likeness reference. ReferenceBudget divides the places: pose and
 * background are kept, garments and fabric close-ups that don't fit are combined into collages, and the head close-up is
 * only added when a place is left.
 * Tasks share one queue with model images through [ImageTaskRunner] and run one after another.
 */
@Singleton
class TryOnGenerator @Inject constructor(
    @param:ApplicationScope private val scope: CoroutineScope,
    private val ai: AiService,
    private val imageStore: ImageStore,
    private val bodies: BodyProfileRepository,
    private val outfits: OutfitRepository,
    private val garments: GarmentRepository,
    private val store: StoreRepository,
    private val taxonomy: TaxonomyRepository,
    private val poses: PoseRepository,
    private val backgrounds: BackgroundRepository,
    private val runner: ImageTaskRunner,
    private val closeUps: CloseUpReader,
    private val tagger: OutfitTagger,
) {
    /** 排队中、进行中与失败的任务（按提交顺序）；全部成功的任务完成后移出列表 */
    private val _jobs = MutableStateFlow<List<TryOnJob>>(emptyList())
    val jobs: StateFlow<List<TryOnJob>> = _jobs.asStateFlow()

    /** 最近一次全部成功的任务，供试穿页显示“查看结果”，关闭后清除 */
    private val _lastSucceeded = MutableStateFlow<TryOnJob?>(null)
    val lastSucceeded: StateFlow<TryOnJob?> = _lastSucceeded.asStateFlow()

    private val running = ConcurrentHashMap<String, Job>()

    fun isActive(jobId: String): Boolean = running[jobId]?.isActive == true

    /** Queues a try-on and returns its id, or null when nothing is worn */
    fun start(
        modelId: String,
        worn: List<WornGarment>,
        note: String,
        poseId: String? = null,
        title: String = "",
        look: LookOverride = LookOverride(),
        backgroundId: String? = null,
        storeItemId: String? = null,
        replaces: String? = null,
    ): String? {
        if (worn.isEmpty()) return null
        val job = TryOnJob(
            id = Ids.newId(),
            modelId = modelId,
            worn = worn,
            note = note.trim(),
            poseId = poseId,
            backgroundId = backgroundId,
            title = title,
            look = look,
            storeItemId = storeItemId,
            replaces = replaces,
        )
        _jobs.update { it + job }
        launch(job)
        return job.id
    }

    /** Queues a failed try-on again; false when it did not fail or is still running */
    fun retry(jobId: String): Boolean {
        val job = _jobs.value.firstOrNull { it.id == jobId } ?: return false
        if (isActive(jobId) || job.error == null) return false
        val retry = job.copy(step = StepState.Pending, queued = true)
        replace(retry)
        launch(retry)
        return true
    }

    private fun launch(job: TryOnJob) {
        running[job.id] = scope.launch {
            try {
                val frozen = if (job.worn.all { it.snapshot != null }) job else {
                    val catalog = taxonomy.current()
                    val records = recordsOf(job).associateBy { it.id }
                    job.copy(worn = job.worn.flatMap { selection ->
                        val g = records[selection.garmentId] ?: error("A selected item was deleted")
                        val parts = TryOnResolver.resolveParts(g.tryOn, catalog.garmentTypesOf(g.categoryIds), g.tags)
                        TryOnResolver.selectedParts(parts, selection).map { part ->
                            val photo = g.imageFor(part)
                            WornGarment(g.id, part.type, part.id, part.copy(imageId = photo?.id ?: part.imageId), photo?.fileName)
                        }
                    }).also { replace(it) }
                }
                val outfit = runner.run(job.id, onStart = { update(job.id) { it.copy(queued = false, step = StepState.Running) } }) { run(frozen) }
                val outfitId = keep(job, outfit)
                // Finished tasks leave the list; the try-on page shows the result
                val finished = _jobs.value.firstOrNull { it.id == job.id }
                if (finished != null) {
                    _jobs.update { list -> list.filterNot { it.id == job.id } }
                    if (outfitId != null) _lastSucceeded.value = finished.copy(step = StepState.Done, outfitId = outfitId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "try-on failed", e)
                update(job.id) { it.copy(step = StepState.Failed(e.toUserMessage()), queued = false) }
            } finally {
                running.remove(job.id)
            }
        }
    }

    /** 取消排队中或进行中的任务 */
    fun cancel(jobId: String) {
        running.remove(jobId)?.cancel()
        _jobs.update { list -> list.filterNot { it.id == jobId } }
    }

    /** 移除已结束（失败）的任务，或关闭试穿页上的“完成”卡片 */
    fun dismiss(jobId: String) {
        if (isActive(jobId)) return
        _jobs.update { list -> list.filterNot { it.id == jobId } }
        _lastSucceeded.update { if (it?.id == jobId) null else it }
    }

    private fun replace(job: TryOnJob) = _jobs.update { list -> list.map { if (it.id == job.id) job else it } }

    private fun update(jobId: String, transform: (TryOnJob) -> TryOnJob) =
        _jobs.update { list -> list.map { if (it.id == jobId) transform(it) else it } }

    /** The clothes of a try-on, also those that are still in a store */
    private suspend fun recordsOf(job: TryOnJob): List<Garment> =
        garments.getMany(job.garmentIds) + if (job.storeItemId == null) emptyList() else store.garments(job.garmentIds)

    /** Saves the result; the id of the outfit, or null when it stays with an item in a store */
    private suspend fun keep(job: TryOnJob, outfit: Outfit): String? {
        if (job.storeItemId != null) {
            if (store.addTryOn(job.storeItemId, outfit)) return null
            // It isn't there anymore: either it was bought in the meantime, or it was deleted
            if (garments.get(job.storeItemId) == null) {
                imageStore.deleteWithThumbs(outfit.imageFiles)
                return null
            }
        }
        if (job.replaces != null) {
            val updated = outfits.update(job.replaces) {
                it.copy(
                    frontImage = outfit.frontImage, sideImage = null, backImage = null, garmentIds = outfit.garmentIds, garmentParts = outfit.garmentParts,
                    garmentSelection = outfit.garmentSelection, bodyProfileId = outfit.bodyProfileId, generatedBy = outfit.generatedBy,
                )
            }
            if (updated != null) return updated.id.also(tagger::onPictureReplaced)
            // The outfit was deleted in the meantime, but the picture is paid for: keep it as a new one
        }
        return outfits.save(outfit).id.also(tagger::onOutfitReady)
    }

    /** Generates the image and returns the outfit, which isn't saved yet */
    private suspend fun run(job: TryOnJob): Outfit {
        val image = ai.imageServiceFor(AiTask.TRY_ON)
        val provider = image.config
        val model = bodies.get(job.modelId) ?: throw IllegalStateException("This model no longer exists")
        val frontBase = model.frontImage?.takeIf { imageStore.exists(it) }
            ?: throw IllegalStateException("“${model.name}” has no image yet. Generate one on the model page first")

        val snapshot = taxonomy.current()
        // From inner to outer; several garments in one place are numbered as layers
        val records = recordsOf(job).map { if (it.id == job.storeItemId) it else closeUps.prepare(it) }.associateBy { it.id }
        val worn = job.worn.map {
            val file = currentPhoto(it, records[it.garmentId]) ?: error("The photo of a selected item was removed")
            val chosen = it.copy(sourceFile = file)
            val state = records[it.garmentId]?.stateOf(chosen)
            // A new picture on request is up to date by definition: it must never be asked for again before something changes
            chosen.copy(state = if (job.replaces != null) state else state?.copy(photo = file))
        }
        val items = numberLayers(worn.map { selection ->
            val part = requireNotNull(selection.snapshot)
            val file = requireNotNull(selection.sourceFile)
            Item(part.name, file, part.bbox, ImagePrompts.GarmentInfo(part.type.slot,
                part.referenceDescription(snapshot.catalog.name(part.categoryId)), sourceBox = part.bbox,
                fit = records[selection.garmentId].let { if (it != null) it.fitOf(part) else part.tags[TagDimension.FIT].firstOrNull() }))
        })
        if (items.isEmpty()) throw IllegalStateException("The selected items have no photos, so they can't be tried on")

        val limit = TryOnAiService.maxInputImages(provider)
        if (limit < 2) throw IllegalStateException("“${provider.model}” accepts only one reference image, so it can't do try-ons. Choose a model that accepts several")
        val background = job.backgroundId?.let { id ->
            val template = backgrounds.get(id) ?: error("The selected background was deleted. Choose another one")
            val scene = if (template.isPreset) BackgroundRenderer.forAi(template) else {
                check(imageStore.exists(template.image)) { "The background image is missing. Finish syncing or import it again" }
                imageStore.readForAi(template.image, 1280)
            }
            TryOnAiService.BackgroundInput(scene, template.description)
        }
        // A photo pose uses the photo itself; presets and older templates use the drawn skeleton
        val pose = poses.guide(job.poseId)
        check(job.poseId == null || pose != null) { "The selected pose was deleted. Choose another one" }
        val posePhoto = pose?.sourceImage?.let { source ->
            check(imageStore.exists(source)) { "The pose photo is missing. Finish syncing or create the pose again from its photo" }
            imageStore.readPoseForAi(source, pose.sourceMirrored)
        }
        val skeleton = pose?.takeIf { posePhoto == null }?.let { withContext(Dispatchers.Default) { PoseRenderer.renderForAi(it.skeleton) } }
        val look = model.look.with(job.look)
        val head = model.headImage?.takeIf { imageStore.exists(it) }

        val sent = items.mapTo(HashSet()) { it.file }
        val details = worn.groupBy { it.garmentId }.flatMap { (id, pieces) ->
            val names = pieces.mapNotNull { it.snapshot?.name?.ifBlank { null } }.distinct().joinToString(" / ") { "“$it”" }
            records[id]?.detailPhotos.orEmpty().filter { it.fileName !in sent && imageStore.exists(it.fileName) }.take(MAX_CLOSE_UPS)
                .map { it.fileName to it.closeUpInfo(names.ifEmpty { "“${records[id]?.displayName}”" }) }
        }
        val plan = ReferenceBudget.plan(limit, 1, pose != null, background != null, referenceGroups(items).size, head != null, details.size)
            ?: error("This model can't use the model image, clothes, pose and background together. Remove the pose or background, or choose a service that accepts more reference images")
        val result = ai.tryOnService().tryOn(
            config = provider,
            base = imageStore.readForAi(frontBase, BASE_SIDE),
            garments = references(items, plan.garmentImages),
            note = job.note,
            pose = pose?.let { TryOnAiService.PoseInput(skeleton, it.promptText, photo = posePhoto) },
            look = TryOnAiService.LookInput(look, model.gender, changed = look != model.look),
            identity = head?.takeIf { plan.identity }?.let { imageStore.readForAi(it, HEAD_SIDE) },
            background = background,
            quality = image.quality,
            closeUps = closeUpReferences(details, plan.closeUpImages),
            unsentCloseUps = if (plan.closeUpImages == 0) details.map { it.second } else emptyList(),
        )
        return Outfit(
            id = "",
            name = items.joinToString(" + ") { it.name }.take(NAME_LENGTH),
            bodyProfileId = job.modelId,
            garmentIds = job.garmentIds,
            garmentParts = job.worn.filter { it.type != null }.groupBy({ it.garmentId }, { it.type!! }),
            garmentSelection = worn,
            note = job.note,
            frontImage = imageStore.saveGenerated(result.bytes),
            generatedBy = "${provider.name} · ${provider.model}",
            poseId = pose?.id,
            backgroundId = job.backgroundId,
            createdAt = 0,
            updatedAt = 0,
        )
    }

    /**
     * The photo a piece was chosen from, with the colors it has now: they may have been corrected since the try-on was
     * queued, or since the outfit that is being tried on again was made. Falls back to the saved file when the item or the photo is gone.
     */
    private fun currentPhoto(selection: WornGarment, garment: Garment?): String? {
        val part = selection.snapshot
        val current = garment?.photoOf(selection)?.fileName
        return listOfNotNull(current, selection.sourceFile, part?.let { garment?.imageFor(it) }?.fileName).firstOrNull { imageStore.exists(it) }
    }

    /** 参与试穿的一件衣物：封面照片、AI 识别的衣物位置、提示词中的描述 */
    private class Item(val name: String, val file: String, val bbox: NormalizedRect?, val info: ImagePrompts.GarmentInfo)

    /** 同一位置有多件时，按出现顺序标上由内到外的层次（第 1 层最贴身） */
    private fun numberLayers(items: List<Item>): List<Item> {
        val counts = items.groupingBy { it.info.slot }.eachCount()
        val seen = mutableMapOf<TryOnSlot, Int>()
        return items.map { item ->
            val slot = item.info.slot
            val layer = (seen[slot] ?: 0) + 1
            seen[slot] = layer
            Item(item.name, item.file, item.bbox, ImagePrompts.GarmentInfo(slot, item.info.description, layer, if (slot == TryOnSlot.ACCESSORY) 1 else counts.getValue(slot), item.info.sourceBox, item.info.fit))
        }
    }

    /** 配饰单独裁剪以保留小物细节，其余同源衣物保留叠穿上下文。 */
    private fun referenceGroups(items: List<Item>): List<List<Item>> =
        items.filter { it.info.slot != TryOnSlot.ACCESSORY && it.info.slot != TryOnSlot.HAT }.groupBy { it.file }.values.toList() +
            items.filter { it.info.slot == TryOnSlot.ACCESSORY || it.info.slot == TryOnSlot.HAT }.map { listOf(it) }

    private suspend fun references(items: List<Item>, budget: Int): List<TryOnAiService.GarmentReference> {
        val sources = referenceGroups(items)
        // 同源叠穿保留完整照片与相互遮挡关系。只选一件才裁剪，不让重叠裁剪被误读为备选服装。
        if (sources.size <= budget) return sources.map { members ->
            val shared = members.size > 1
            val image = imageStore.readGarmentForAi(members.first().file, if (shared) null else members.first().bbox, GARMENT_SIDE)
            TryOnAiService.GarmentReference(image, members.map { it.info }, sharedPhoto = shared)
        }
        return TryOnAiService.groupGarments(items.size, budget).map { group ->
            val members = group.map { items[it] }
            val image = if (members.size == 1) imageStore.readGarmentForAi(members[0].file, members[0].bbox, GARMENT_SIDE)
            else imageStore.garmentCollageForAi(members.map { it.file to it.bbox }, BASE_SIDE)
            TryOnAiService.GarmentReference(image, members.map { it.info })
        }
    }

    private suspend fun closeUpReferences(details: List<Pair<String, ImagePrompts.CloseUpInfo>>, budget: Int): List<TryOnAiService.CloseUpReference> {
        if (details.isEmpty() || budget == 0) return emptyList()
        return TryOnAiService.groupGarments(details.size, budget).map { group ->
            val members = group.map { details[it] }
            val image = if (members.size == 1) imageStore.readGarmentForAi(members[0].first, null, CLOSE_UP_SIDE)
            else imageStore.garmentCollageForAi(members.map { it.first to null }, GARMENT_SIDE)
            TryOnAiService.CloseUpReference(image, members.map { it.second })
        }
    }

    private companion object {
        const val TAG = "TryOnGenerator"
        const val BASE_SIDE = 1536
        const val GARMENT_SIDE = 1024
        const val CLOSE_UP_SIDE = 768
        const val NAME_LENGTH = 60

        /** 头肩特写的最长边：脸占画面大部分，1024 足够看清五官 */
        const val HEAD_SIDE = 1024
    }
}
