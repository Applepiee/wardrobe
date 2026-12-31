package io.github.nix18.wardrobe.core.model

import kotlinx.serialization.Serializable

/** 一件衣物（领域模型），图片单独建表，这里聚合在 [images] 中，按 sortOrder 排序，第一张为封面。 */
@Serializable
data class Garment(
    override val id: String,
    val name: String = "",
    /** 所属类别，可多选（如同时是“上衣”和“衬衫”）；按选择顺序，第一个为主类别 */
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
    val images: List<GarmentImage> = emptyList(),
    /**
     * Catalog-style picture drawn by AI from the photos, shown on the wardrobe cards. Only for looking at:
     * try-on and recognition always use the real photos in [images].
     */
    val catalogImage: String? = null,
    /** AI 识别状态（批量导入时为 PENDING，由后台任务依次处理） */
    val aiStatus: AnalysisStatus = AnalysisStatus.NONE,
    val aiError: String? = null,
    /** 最近一次 AI 识别所用模型（便于追溯） */
    val analyzedBy: String? = null,
    val analyzedAt: Long? = null,
    val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
) : SyncEntity {
    val coverImage: GarmentImage? get() = images.minByOrNull { it.sortOrder }

    fun imageFor(part: TryOnPart): GarmentImage? =
        if (part.imageId == null) coverImage else images.firstOrNull { it.id == part.imageId }

    /**
     * A piece stays linked to its photo when that is removed. It is then looked for on the cover photo, and where it was
     * on the old one says nothing about that. Without this the item couldn't be worn anymore until it was recognized again.
     */
    fun withPiecesOnPhotos(): Garment {
        val cover = coverImage ?: return this
        val ids = images.mapTo(HashSet()) { it.id }
        fun lost(part: TryOnPart) = part.imageId != null && part.imageId !in ids
        if (tryOn.detected.none(::lost)) return this
        return copy(tryOn = tryOn.copy(detected = tryOn.detected.map { if (lost(it)) it.copy(imageId = cover.id, bbox = null) else it }))
    }

    /**
     * Photos that show the fabric from close by; they are sent along with the photo of the whole item when AI draws it.
     * A photo nobody has looked at yet ([GarmentImage.closeUp] is null) counts too, unless a piece was recognized in it.
     */
    val detailPhotos: List<GarmentImage>
        get() {
            val cover = coverImage?.id
            val recognized = tryOn.detected.mapNotNullTo(HashSet()) { it.imageId }
            return images.filter { it.id != cover && (it.closeUp == true || it.closeUp == null && it.id !in recognized) }
                .sortedBy { it.sortOrder }
        }

    /** Whether one fit describes the whole item. In a photo of an outfit, every piece has its own. */
    val hasOneFit: Boolean
        get() = tryOn.identifiedParts.filter { it.enabled }.let { it.isEmpty() || it.size == 1 && it.single().type.slot.hasFit }

    /** How [part] fits when worn, for example "loose"; null when nobody said */
    fun fitOf(part: TryOnPart): String? {
        val tags = if (tryOn.identifiedParts.count { it.enabled } <= 1) tags else part.tags
        return tags[TagDimension.FIT].firstOrNull()?.takeIf { part.type.slot.hasFit }
    }

    /**
     * What [part] is tagged with. The tags of the whole item are the ones the user sees and corrects, so they come first
     * when it is one piece; in a photo of an outfit they are about all pieces together.
     */
    fun tagsOf(part: TryOnPart?, dimension: TagDimension): List<String> {
        val own = part?.tags?.get(dimension).orEmpty()
        return if (tryOn.identifiedParts.count { it.enabled } <= 1) tags[dimension].ifEmpty { own } else own.ifEmpty { tags[dimension] }
    }

    /** The piece an outfit wears as it is now, or as it was then when it isn't there anymore */
    fun pieceOf(worn: WornGarment): TryOnPart? = tryOn.identifiedParts.firstOrNull { it.id == worn.partId } ?: worn.snapshot

    /** The photo an outfit was made with, in the colors it has now; null when that photo was removed */
    fun photoOf(worn: WornGarment): GarmentImage? = images.firstOrNull { it.id == worn.snapshot?.imageId || worn.sourceFile in it.files }

    fun stateOf(worn: WornGarment): PieceState {
        val part = pieceOf(worn)
        return PieceState(
            photo = (photoOf(worn) ?: part?.let(::imageFor) ?: coverImage)?.fileName.orEmpty(),
            fit = part?.let(::fitOf).orEmpty(),
            facts = LOOK_DIMENSIONS.mapNotNull { d -> tagsOf(part, d).takeIf { it.isNotEmpty() }?.let { "${d.key}: ${it.map(String::lowercase).sorted().joinToString(", ")}" } },
        )
    }

    /** What changed about a piece since the outfit was made with it */
    fun changesSince(worn: WornGarment): Set<PieceChange> {
        val now = stateOf(worn)
        // Outfits from before 0.2.134 only know the photo
        val then = worn.state ?: PieceState(worn.sourceFile ?: return emptySet(), now.fit, now.facts)
        return buildSet {
            if (now.photo.isNotEmpty() && then.photo.isNotEmpty() && now.photo != then.photo) add(if (photoOf(worn) != null) PieceChange.COLORS else PieceChange.PHOTO)
            if (now.fit != then.fit) add(PieceChange.FIT)
            if (now.facts != then.facts) add(PieceChange.DETAILS)
        }
    }

    val primaryCategoryId: String? get() = categoryIds.firstOrNull()

    val displayName: String
        get() = name.ifBlank {
            listOfNotNull(tags[TagDimension.COLOR].firstOrNull(), tags[TagDimension.CATEGORY].firstOrNull()).joinToString(" ")
        }.ifBlank { "Unnamed item" }
}

private val LOOK_DIMENSIONS = listOf(TagDimension.COLOR, TagDimension.PATTERN, TagDimension.MATERIAL, TagDimension.THICKNESS, TagDimension.SLEEVE, TagDimension.LENGTH)

/**
 * 衣物图片。文件存放在应用私有目录，[fileName] / [thumbName] 是相对路径（如 images/xxx.jpg），
 * 同步时也作为远端 blob 名称使用，因此不能包含设备相关的绝对路径。
 */
@Serializable
data class GarmentImage(
    override val id: String,
    val garmentId: String,
    val fileName: String,
    val thumbName: String,
    val width: Int,
    val height: Int,
    val sortOrder: Int = 0,
    val signature: ImageSignature? = null,
    /** The photo as it was taken, when [fileName] is a copy with corrected colors; it is never changed or replaced */
    val originalFile: String? = null,
    /** How [fileName] was made from [originalFile] */
    val adjust: ColorAdjust? = null,
    /** Shows the fabric from close by instead of the whole item; null while nobody has looked */
    val closeUp: Boolean? = null,
    /** What a close-up shows, in words for the image model */
    val texture: String = "",
    val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
) : SyncEntity {
    val files: List<String> get() = listOfNotNull(fileName, originalFile)
}

/** Color correction of a photo: white balance, brightness, saturation and hue. Every value runs from -1 to 1, and 0 leaves the photo as it is. */
@Serializable
data class ColorAdjust(
    /** Cooler (bluer) to warmer (yellower) */
    val warmth: Float = 0f,
    /** Greener to pinker */
    val tint: Float = 0f,
    /** Turns all colors around the color wheel */
    val hue: Float = 0f,
    /** Grey to vivid */
    val saturation: Float = 0f,
    /** Darker to lighter */
    val brightness: Float = 0f,
) {
    val isNeutral: Boolean get() = listOf(warmth, tint, hue, saturation, brightness).all { it == 0f }
}

/**
 * 轻量的图像指纹：
 * - [dHash]：64 位差值哈希，判断“几乎同一张照片”；
 * - [colorHistogram]：中心区域 4x4x4 RGB 直方图（64 维，和为 1），粗略衡量颜色相似度。
 * 它们只是查重的辅助信号，最终一致性由多模态模型成对比对确定。
 */
@Serializable
data class ImageSignature(
    val dHash: Long,
    val colorHistogram: List<Float>,
)

enum class AnalysisStatus(val label: String) {
    NONE("Not recognized"),
    PENDING("Waiting to recognize"),
    RUNNING("Recognizing"),
    DONE("Recognized"),
    FAILED("Recognition failed"),
}

/**
 * 一套搭配：所用模特、衣物，以及 AI 试穿生成的三视图（应用私有目录下的相对路径）。
 * [generatedBy] 记录生成所用的服务与模型，便于追溯。
 */
@Serializable
data class Outfit(
    override val id: String,
    val name: String,
    val bodyProfileId: String? = null,
    val garmentIds: List<String> = emptyList(),
    val note: String = "",
    val frontImage: String? = null,
    val sideImage: String? = null,
    val backImage: String? = null,
    val generatedBy: String = "",
    /** 生成时使用的动作（内置动作或用户模板的 id）；null 表示默认姿势 */
    val poseId: String? = null,
    val backgroundId: String? = null,
    /** 只穿了照片中某几类的衣物：衣物 id → 穿的试穿类别（照片里有几类衣物时）；其余衣物整件穿上 */
    val garmentParts: Map<String, List<GarmentType>> = emptyMap(),
    /** 精确选件，保留跨照片的叠穿顺序；空列表表示沿用旧版 garmentParts。 */
    val garmentSelection: List<WornGarment> = emptyList(),
    /** Description, occasions and weather; null until somebody described it */
    val tags: OutfitTags? = null,
    val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
) : SyncEntity {
    val displayName: String get() = tags?.title?.ifBlank { null } ?: name

    /** What a rating of this outfit is about */
    val pieceKeys: List<String> get() = worn.map { it.key }

    /** 试穿时穿上的衣物（按记录的顺序） */
    val worn: List<WornGarment>
        get() = garmentSelection.ifEmpty {
            garmentIds.flatMap { id -> garmentParts[id]?.map { WornGarment(id, it) } ?: listOf(WornGarment(id)) }
        }

    /** Whether an item is in this outfit; for one piece of a photo with several, [partId] and its [type], which is all that old outfits know */
    fun wears(garmentId: String, partId: String? = null, type: GarmentType? = null): Boolean = worn.any {
        it.garmentId == garmentId && (partId == null || if (it.partId != null) it.partId == partId else it.type == null || it.type == type)
    }

    fun image(view: TryOnView): String? = when (view) {
        TryOnView.FRONT -> frontImage
        TryOnView.SIDE -> sideImage
        TryOnView.BACK -> backImage
    }

    fun withImage(view: TryOnView, path: String?): Outfit = when (view) {
        TryOnView.FRONT -> copy(frontImage = path)
        TryOnView.SIDE -> copy(sideImage = path)
        TryOnView.BACK -> copy(backImage = path)
    }

    /** 已生成的视图（按正、侧、背顺序） */
    val views: List<TryOnView> get() = TryOnView.entries.filter { image(it) != null }

    val imageFiles: List<String> get() = listOfNotNull(frontImage, sideImage, backImage)
}

/** 列表页使用的精简投影，避免加载全部字段 */
data class GarmentSummary(
    val id: String,
    val name: String,
    val categoryIds: List<String>,
    val locationId: String?,
    val thumbName: String?,
    val favorite: Boolean,
    val primaryColor: String?,
    val aiStatus: AnalysisStatus,
    val createdAt: Long,
    val updatedAt: Long,
    /** 封面图宽高比（宽 / 高），用于瀑布流按比例占位；未知时为 null */
    val coverAspect: Float? = null,
    /** 照片包含的各件衣物，列表明确显示多件而不是把整套当成一件。 */
    val parts: List<TryOnPart> = emptyList(),
    /** [thumbName] is the AI-drawn catalog picture instead of a photo */
    val catalogThumb: Boolean = false,
)
