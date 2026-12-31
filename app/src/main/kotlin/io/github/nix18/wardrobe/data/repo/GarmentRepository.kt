package io.github.nix18.wardrobe.data.repo

import androidx.room.withTransaction
import io.github.nix18.wardrobe.core.domain.SearchRanker
import io.github.nix18.wardrobe.core.domain.GarmentClassification
import io.github.nix18.wardrobe.core.model.AnalysisStatus
import io.github.nix18.wardrobe.core.model.ColorAdjust
import io.github.nix18.wardrobe.core.model.Garment
import io.github.nix18.wardrobe.core.model.GarmentAnalysis
import io.github.nix18.wardrobe.core.model.GarmentImage
import io.github.nix18.wardrobe.core.model.GarmentSummary
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.Ids
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.TaxonomyKind
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.data.db.AppDatabase
import io.github.nix18.wardrobe.data.db.GarmentDao
import io.github.nix18.wardrobe.data.db.toDomain
import io.github.nix18.wardrobe.data.db.allCategoryIds
import io.github.nix18.wardrobe.data.db.toEntity
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.image.StoredImage
import io.github.nix18.wardrobe.data.vector.VectorIndexManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** 编辑页中的一张图片：已入库的，或刚导入尚未保存的 */
sealed interface DraftImage {
    val key: String
    val fileName: String
    val thumbName: String
    val originalFile: String?
    val adjust: ColorAdjust?
    val closeUp: Boolean?
    val texture: String

    /** The photo as it was taken, whatever was done to its colors since */
    val untouchedFile: String get() = originalFile ?: fileName

    /** Shows [photo], made from [untouchedFile] with [adjust]; null goes back to the photo as it was taken */
    fun recolored(photo: StoredImage, adjust: ColorAdjust?): DraftImage

    fun seenAs(closeUp: Boolean, texture: String = ""): DraftImage

    data class Existing(val image: GarmentImage) : DraftImage {
        override val key get() = image.id
        override val fileName get() = image.fileName
        override val thumbName get() = image.thumbName
        override val originalFile get() = image.originalFile
        override val adjust get() = image.adjust
        override val closeUp get() = image.closeUp
        override val texture get() = image.texture

        override fun recolored(photo: StoredImage, adjust: ColorAdjust?) = Existing(
            image.copy(
                fileName = photo.fileName, thumbName = photo.thumbName, width = photo.width, height = photo.height,
                signature = photo.signature, originalFile = untouchedFile.takeIf { adjust != null }, adjust = adjust,
            ),
        )

        override fun seenAs(closeUp: Boolean, texture: String) = Existing(image.copy(closeUp = closeUp, texture = texture))
    }

    data class New(
        val stored: StoredImage,
        override val originalFile: String? = null,
        override val adjust: ColorAdjust? = null,
        override val closeUp: Boolean? = null,
        override val texture: String = "",
    ) : DraftImage {
        override val key get() = stored.id
        override val fileName get() = stored.fileName
        override val thumbName get() = stored.thumbName

        // The id stays: recognized pieces refer to it
        override fun recolored(photo: StoredImage, adjust: ColorAdjust?) =
            copy(stored = photo.copy(id = stored.id), originalFile = untouchedFile.takeIf { adjust != null }, adjust = adjust)

        override fun seenAs(closeUp: Boolean, texture: String) = copy(closeUp = closeUp, texture = texture)
    }
}

/** 编辑中的衣物（界面状态），保存时写入数据库 */
data class GarmentDraft(
    val id: String? = null,
    val name: String = "",
    /** 可多选，按选择顺序，第一个为主类别 */
    val categoryIds: List<String> = emptyList(),
    val styleIds: List<String> = emptyList(),
    val locationId: String? = null,
    val notes: String = "",
    val tags: GarmentTags = GarmentTags(),
    val tryOn: TryOnSpec = TryOnSpec(),
    val brand: String = "",
    val size: String = "",
    val price: Double? = null,
    val favorite: Boolean = false,
    val images: List<DraftImage> = emptyList(),
    val aiStatus: AnalysisStatus = AnalysisStatus.NONE,
    val analyzedBy: String? = null,
    val analyzedAt: Long? = null,
    val createdAt: Long? = null,
) {
    companion object {
        fun from(garment: Garment) = GarmentDraft(
            id = garment.id,
            name = garment.name,
            categoryIds = garment.categoryIds,
            styleIds = garment.styleIds,
            locationId = garment.locationId,
            notes = garment.notes,
            tags = garment.tags,
            tryOn = garment.tryOn,
            brand = garment.brand,
            size = garment.size,
            price = garment.price,
            favorite = garment.favorite,
            images = garment.images.map { DraftImage.Existing(it) },
            aiStatus = garment.aiStatus,
            analyzedBy = garment.analyzedBy,
            analyzedAt = garment.analyzedAt,
            createdAt = garment.createdAt,
        )
    }
}

/**
 * 把 AI 识别结果合并进草稿。
 * [overwrite] 为 false 时只填充空字段（不覆盖用户已填写的内容）；为 true 时以识别结果为准（用户主动“重新识别”）。
 */
object AnalysisMerger {
    fun apply(
        draft: GarmentDraft,
        analysis: GarmentAnalysis,
        taxonomy: TaxonomySnapshot,
        overwrite: Boolean,
        sourceImageId: String? = draft.images.firstOrNull()?.key,
    ): GarmentDraft {
        val categories = analysis.categories.mapNotNull { taxonomy.findByName(TaxonomyKind.CATEGORY, it)?.id }.distinct()
        val styles = analysis.styles.mapNotNull { taxonomy.findByName(TaxonomyKind.STYLE, it)?.id }
        val previous = draft.tryOn.identifiedParts
        val unused = previous.toMutableList()
        val recognized = analysis.parts.map { part ->
            val classified = taxonomy.catalog.classify(part, categories)
            val match = unused.firstOrNull { it.type == classified.type && it.name == classified.name }
            if (match != null) unused.remove(match)
            classified.copy(id = match?.id ?: part.id.ifBlank { Ids.newId() }, imageId = sourceImageId)
        }
        val keepParts = draft.tryOn.partsEdited && !overwrite
        return draft.copy(
            name = if (overwrite || draft.name.isBlank()) analysis.name.ifBlank { draft.name } else draft.name,
            categoryIds = if (overwrite || draft.categoryIds.isEmpty()) categories.ifEmpty { draft.categoryIds } else draft.categoryIds,
            styleIds = if (overwrite || draft.styleIds.isEmpty()) styles.ifEmpty { draft.styleIds } else draft.styleIds,
            tags = if (overwrite || draft.tags.isEmpty()) analysis.tags else draft.tags.mergedWith(
                // 不覆盖时只补充用户没有的维度
                GarmentTags(analysis.tags.values.filterKeys { it !in draft.tags.values }, analysis.tags.description),
            ),
            tryOn = if (keepParts) draft.tryOn else draft.tryOn.copy(
                bbox = analysis.bbox ?: draft.tryOn.bbox,
                detected = recognized.ifEmpty { draft.tryOn.identifiedParts },
                partsEdited = false,
            ),
            aiStatus = AnalysisStatus.DONE,
            analyzedBy = analysis.model,
            analyzedAt = System.currentTimeMillis(),
        )
    }
}

@Singleton
class GarmentRepository @Inject constructor(
    private val db: AppDatabase,
    private val dao: GarmentDao,
    private val imageStore: ImageStore,
    private val taxonomy: TaxonomyRepository,
    private val vectorIndex: VectorIndexManager,
) {
    val summaries: Flow<List<GarmentSummary>> = dao.observeSummaries().map { rows -> rows.map { it.toDomain() } }

    /** Every item with everything about it, by id */
    val byId: Flow<Map<String, Garment>> = dao.observeAllWithImages().map { rows -> rows.associate { it.garment.id to it.toDomain() } }

    val count: Flow<Int> = dao.observeCount()

    /** 等待/正在进行 AI 识别的数量（批量导入时显示进度） */
    val pendingAnalysisCount: Flow<Int> =
        dao.observeCountWithStatus(listOf(AnalysisStatus.PENDING, AnalysisStatus.RUNNING))

    /** AI 识别失败的数量 */
    val failedAnalysisCount: Flow<Int> = dao.observeCountWithStatus(listOf(AnalysisStatus.FAILED))

    val allTags: Flow<List<GarmentTags>> = dao.observeAllActive().map { list -> list.map { it.tags } }

    fun observe(id: String): Flow<Garment?> = dao.observe(id).map { it?.takeIf { g -> g.garment.deletedAt == null }?.toDomain() }

    suspend fun get(id: String): Garment? = dao.get(id)?.takeIf { it.garment.deletedAt == null }?.toDomain()

    suspend fun getMany(ids: List<String>): List<Garment> {
        if (ids.isEmpty()) return emptyList()
        val byId = dao.getMany(ids).associate { it.garment.id to it.toDomain() }
        return ids.mapNotNull { byId[it] }
    }

    suspend fun getAll(): List<Garment> = dao.getAllActive().map { it.toDomain() }

    /** 保存草稿（新建或更新），返回保存后的衣物 */
    suspend fun save(draft: GarmentDraft): Garment {
        val now = System.currentTimeMillis()
        val id = draft.id ?: Ids.newId()
        val existingImages = dao.imagesOf(id).filter { it.deletedAt == null }.map { it.toDomain() }
        val savedImages = existingImages.associateBy { it.id }

        val images = draft.images.mapIndexed { index, image ->
            when (image) {
                is DraftImage.Existing -> {
                    val saved = savedImages[image.key]
                    // The photo may have been looked at while the item was open for editing
                    val seen = if (image.closeUp == null || image.closeUp == saved?.closeUp && image.texture.isBlank()) saved else null
                    val next = image.image.copy(sortOrder = index, closeUp = seen?.closeUp ?: image.closeUp, texture = seen?.texture ?: image.texture)
                    if (saved != null && next.copy(updatedAt = saved.updatedAt) == saved) saved else next.copy(updatedAt = now)
                }
                is DraftImage.New -> GarmentImage(
                    id = image.stored.id,
                    garmentId = id,
                    fileName = image.stored.fileName,
                    thumbName = image.stored.thumbName,
                    width = image.stored.width,
                    height = image.stored.height,
                    sortOrder = index,
                    signature = image.stored.signature,
                    originalFile = image.originalFile,
                    adjust = image.adjust,
                    closeUp = image.closeUp,
                    texture = image.texture,
                    createdAt = now,
                    updatedAt = now,
                )
            }
        }
        val keptIds = images.map { it.id }.toSet()
        val removed = existingImages.filter { it.id !in keptIds }.map { it.copy(deletedAt = now, updatedAt = now) }

        // The catalog picture shows the cover photo, so it goes when the cover becomes another photo or gets other colors.
        // Read from the database: it may have been drawn while the item was open for editing.
        val oldCatalog = dao.get(id)?.garment?.catalogImage
        val oldCover = existingImages.minByOrNull { it.sortOrder }?.fileName
        val catalog = oldCatalog?.takeIf { oldCover != null && oldCover == images.firstOrNull()?.fileName }

        val snapshot = taxonomy.current()
        val garment = GarmentClassification.normalize(Garment(
            id = id,
            name = draft.name.trim(),
            categoryIds = draft.categoryIds.distinct(),
            styleIds = draft.styleIds,
            locationId = draft.locationId,
            notes = draft.notes.trim(),
            tags = draft.tags.normalized(),
            tryOn = draft.tryOn,
            brand = draft.brand.trim(),
            size = draft.size.trim(),
            price = draft.price,
            favorite = draft.favorite,
            images = images,
            catalogImage = catalog,
            aiStatus = draft.aiStatus,
            analyzedBy = draft.analyzedBy,
            analyzedAt = draft.analyzedAt,
            createdAt = draft.createdAt ?: now,
            updatedAt = now,
        ), snapshot.catalog)
        db.withTransaction {
            dao.upsert(garment.toEntity(searchTextOf(garment, snapshot)))
            dao.upsertImages((images + removed).map { it.toEntity() })
        }
        // Removed photos and replaced color corrections. The originals of the photos that stay are still referenced
        deleteUnused(existingImages.flatMap { it.files } - images.flatMap { it.files }.toSet())
        if (oldCatalog != null && catalog == null) imageStore.deleteWithThumbs(listOf(oldCatalog))
        vectorIndex.index(garment, snapshot)
        return garment
    }

    /** 批量导入：每张图片创建一件衣物，标记为待识别 */
    suspend fun createFromImages(images: List<StoredImage>, pendingAnalysis: Boolean): List<Garment> =
        images.map { stored ->
            save(
                GarmentDraft(
                    images = listOf(DraftImage.New(stored)),
                    aiStatus = if (pendingAnalysis) AnalysisStatus.PENDING else AnalysisStatus.NONE,
                ),
            )
        }

    suspend fun applyAnalysis(id: String, analysis: GarmentAnalysis, overwrite: Boolean, sourceImageId: String? = null): Garment? {
        val garment = get(id) ?: return null
        check(sourceImageId == null || garment.images.any { it.id == sourceImageId }) { "The photo used for recognition was removed. Recognize the current photos again" }
        val merged = AnalysisMerger.apply(GarmentDraft.from(garment), analysis, taxonomy.current(), overwrite, sourceImageId ?: garment.coverImage?.id)
        return save(merged)
    }

    suspend fun setAiStatus(id: String, status: AnalysisStatus, error: String? = null) = dao.setAiStatus(id, status, error)

    suspend fun pendingAnalysisIds(): List<String> = dao.idsWithStatus(AnalysisStatus.PENDING)

    /** 把识别失败的衣物重新排队，返回数量 */
    suspend fun requeueFailed(): Int {
        val ids = dao.idsWithStatus(AnalysisStatus.FAILED)
        ids.forEach { dao.setAiStatus(it, AnalysisStatus.PENDING, null) }
        return ids.size
    }

    /** 把尚未识别过或识别失败的衣物一并加入后台自动贴标签队列 */
    suspend fun enqueueUnanalyzed(): Int {
        val ids = (dao.idsWithStatus(AnalysisStatus.NONE) + dao.idsWithStatus(AnalysisStatus.FAILED)).distinct()
        ids.forEach { dao.setAiStatus(it, AnalysisStatus.PENDING, null) }
        return ids.size
    }

    /** 用户取消了识别中的衣物：恢复为“未识别”（已经识别完成的不受影响） */
    suspend fun abandonAnalysis(id: String) {
        dao.changeAiStatus(id, AnalysisStatus.RUNNING, AnalysisStatus.NONE)
    }

    /** 应用被杀时可能残留 RUNNING 状态，重新排队 */
    suspend fun requeueInterrupted() {
        dao.idsWithStatus(AnalysisStatus.RUNNING).forEach { dao.setAiStatus(it, AnalysisStatus.PENDING, null) }
    }

    suspend fun setFavorite(id: String, favorite: Boolean) = dao.setFavorite(id, favorite, System.currentTimeMillis())

    /** Sets or (with null) removes the AI-drawn catalog picture; false when the item no longer exists */
    suspend fun setCatalogImage(id: String, file: String?): Boolean {
        val old = dao.get(id)?.garment?.catalogImage
        val updated = dao.setCatalogImage(id, file, System.currentTimeMillis()) > 0
        if (updated && old != null && old != file) imageStore.deleteWithThumbs(listOf(old))
        return updated
    }

    /**
     * Gives photos of a saved item other colors. [adjusts] maps photo ids to their correction; a neutral one goes back
     * to the photo as it was taken. Returns the saved item, or null when it no longer exists.
     */
    suspend fun recolor(id: String, adjusts: Map<String, ColorAdjust>): Garment? {
        val garment = get(id) ?: return null
        val draft = GarmentDraft.from(garment)
        return save(draft.copy(images = draft.images.map { image -> adjusts[image.key]?.let { recolor(image, it) } ?: image }))
    }

    /** The same for a photo in the edit page, where saving comes later */
    suspend fun recolor(image: DraftImage, adjust: ColorAdjust): DraftImage =
        if (adjust.isNeutral) image.recolored(imageStore.stored(image.untouchedFile), null)
        else image.recolored(imageStore.recolor(image.untouchedFile, adjust), adjust)

    /** Tags how the item fits when worn; null removes the tag */
    suspend fun setFit(id: String, fit: String?) {
        val draft = GarmentDraft.from(get(id) ?: return)
        save(draft.copy(tags = draft.tags.with(TagDimension.FIT, listOfNotNull(fit))))
    }

    suspend fun setCloseUp(imageId: String, closeUp: Boolean, texture: String) =
        dao.setCloseUp(imageId, closeUp, texture, System.currentTimeMillis())

    /** Applies [transform] to names, tags and parts, and refreshes everything derived from them */
    suspend fun rewriteTexts(transform: (Garment) -> Garment) {
        val snapshot = taxonomy.current()
        dao.getAllActive().map { it.toDomain() }.forEach { garment ->
            val next = transform(garment)
            if (next == garment) return@forEach
            val saved = GarmentClassification.normalize(next.copy(updatedAt = System.currentTimeMillis()), snapshot.catalog)
            dao.upsert(saved.toEntity(searchTextOf(saved, snapshot)))
            vectorIndex.index(saved, snapshot)
        }
    }

    suspend fun moveToLocation(ids: List<String>, locationId: String?) =
        dao.moveToLocation(ids, locationId, System.currentTimeMillis())

    suspend fun delete(id: String) {
        val now = System.currentTimeMillis()
        val images = dao.imagesOf(id).filter { it.deletedAt == null }.map { it.toDomain() }
        val catalog = dao.get(id)?.garment?.catalogImage
        db.withTransaction {
            dao.softDelete(id, now)
            dao.softDeleteImagesOf(id, now)
        }
        deleteUnused(images.flatMap { it.files })
        imageStore.deleteWithThumbs(listOfNotNull(catalog))
        vectorIndex.remove(id)
    }

    /** Deletes photo files, except those a saved outfit still shows */
    private suspend fun deleteUnused(files: Collection<String>) {
        if (files.isEmpty()) return
        val referenced = db.imageReferenceDao().all().toSet()
        imageStore.deleteWithThumbs(files.filterNot { it in referenced })
    }

    /** 重新计算所有衣物的检索文本（分类改名后调用） */
    suspend fun refreshSearchText() {
        val snapshot = taxonomy.current()
        val all = dao.getAllActive()
        db.withTransaction {
            all.forEach { row ->
                val garment = GarmentClassification.normalize(row.toDomain(), snapshot.catalog)
                val text = searchTextOf(garment, snapshot)
                if (text != row.garment.searchText || garment.categoryIds != row.garment.allCategoryIds || garment.tryOn != row.garment.tryOn) dao.upsert(garment.toEntity(text))
            }
        }
    }

    companion object {
        fun searchTextOf(garment: Garment, taxonomy: TaxonomySnapshot): String = SearchRanker.searchText(
            garment.name,
            garment.notes,
            garment.brand,
            garment.size,
            *garment.tryOn.identifiedParts.flatMap { listOf(it.name, it.type.label, it.description) }.toTypedArray(),
            *taxonomy.names(garment.categoryIds).toTypedArray(),
            taxonomy.name(garment.locationId),
            *taxonomy.names(garment.styleIds).toTypedArray(),
            tags = garment.tags,
        )
    }
}
