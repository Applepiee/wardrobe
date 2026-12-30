package io.github.nix18.wardrobe.core.model

import kotlinx.serialization.Serializable

/** 用户可编辑的分类体系：类别 / 风格 / 存放位置共用一张表 */
enum class TaxonomyKind(val label: String) {
    CATEGORY("Category"),
    STYLE("Style"),
    LOCATION("Storage location"),
}

@Serializable
data class TaxonomyItem(
    override val id: String,
    val kind: TaxonomyKind,
    val name: String,
    val note: String = "",
    /** 仅 CATEGORY 使用：该类别默认对应的试穿版型 */
    val garmentType: GarmentType = GarmentType.NONE,
    val parentId: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
) : SyncEntity

/**
 * 首次启动写入的默认分类。使用固定 id，
 * 这样多台设备各自初始化后再同步也不会产生重复项。
 */
object DefaultTaxonomy {
    private data class Seed(val id: String, val name: String, val type: GarmentType = GarmentType.NONE, val note: String = "")

    private val categories = listOf(
        Seed("cat-top", "Tops", GarmentType.TOP),
        Seed("cat-shirt", "Shirts", GarmentType.TOP),
        Seed("cat-knit", "Knitwear", GarmentType.TOP),
        Seed("cat-hoodie", "Hoodies", GarmentType.TOP),
        Seed("cat-outer", "Outerwear", GarmentType.OUTERWEAR),
        Seed("cat-pants", "Trousers", GarmentType.PANTS),
        Seed("cat-shorts", "Shorts", GarmentType.SHORTS),
        Seed("cat-skirt", "Skirts", GarmentType.SKIRT),
        Seed("cat-dress", "Dresses", GarmentType.DRESS),
        Seed("cat-shoes", "Footwear", GarmentType.SHOES),
        Seed("cat-hat", "Hats", GarmentType.HAT),
        Seed("cat-bag", "Bags", GarmentType.ACCESSORY),
        Seed("cat-accessory", "Accessories", GarmentType.ACCESSORY),
        Seed("cat-home", "Underwear and loungewear", GarmentType.NONE),
    )

    /** 后续版本新增的默认风格：新安装直接写入；已有数据的设备通过 [addedLater] 补上一次（需声明在 styles 之前） */
    private val addedStyles = listOf(
        Seed("style-avantgarde", "Avant-garde"),
        Seed("style-dark", "Dark"),
        Seed("style-techwear", "Techwear"),
        Seed("style-neutral", "Gender-neutral"),
        Seed("style-japanese", "Japanese-inspired"),
        Seed("style-french", "French-inspired"),
    )

    private val addedCategories = listOf(
        Seed("cat-headband", "Headbands", GarmentType.ACCESSORY),
        Seed("cat-hairclip", "Hair clips", GarmentType.ACCESSORY),
        Seed("cat-hairtie", "Hair ties", GarmentType.ACCESSORY),
        Seed("cat-hair", "Hair accessories", GarmentType.ACCESSORY),
        Seed("cat-socks", "Socks", GarmentType.ACCESSORY),
        Seed("cat-legwarmers", "Leg warmers", GarmentType.ACCESSORY),
        Seed("cat-necklace", "Necklaces", GarmentType.ACCESSORY),
        Seed("cat-earrings", "Earrings", GarmentType.ACCESSORY),
        Seed("cat-bracelet", "Wrist accessories", GarmentType.ACCESSORY),
        Seed("cat-belt", "Belts", GarmentType.ACCESSORY),
        Seed("cat-scarf", "Scarves", GarmentType.ACCESSORY),
        Seed("cat-unclassified", "Uncategorized"),
    )

    private val styles = listOf(
        Seed("style-casual", "Casual"),
        Seed("style-commute", "Workwear"),
        Seed("style-minimal", "Minimalist"),
        Seed("style-sport", "Sport"),
        Seed("style-street", "Streetwear"),
        Seed("style-vintage", "Vintage"),
        Seed("style-elegant", "Elegant"),
        Seed("style-sweet", "Sweet"),
        Seed("style-preppy", "Preppy"),
        Seed("style-business", "Business"),
        Seed("style-outdoor", "Outdoor"),
        Seed("style-vacation", "Vacation"),
    ) + addedStyles

    private val locations = listOf(
        Seed("loc-wardrobe-hang", "Wardrobe · Hanging section"),
        Seed("loc-wardrobe-drawer", "Wardrobe · Drawer"),
        Seed("loc-shoe-cabinet", "Shoe cabinet"),
        Seed("loc-storage-box", "Storage box"),
        Seed("loc-off-season", "Off-season storage"),
    )

    /** English name of a built-in item, or null */
    fun englishName(id: String): String? = names[id]

    private val names by lazy { all(0).associate { it.id to it.name } }

    fun all(now: Long): List<TaxonomyItem> =
        (categories + addedCategories).toItems(TaxonomyKind.CATEGORY, now) +
            styles.toItems(TaxonomyKind.STYLE, now) +
            locations.toItems(TaxonomyKind.LOCATION, now)

    /**
     * 已有数据的设备需要补充的默认项（调用方跳过 id 已存在——包括用户删过——或已有同名项的）。
     * 修改时间取一个很早的固定值：任何设备上的真实修改（包括删除）在同步合并时都会胜出，补项不会把用户删掉的项“复活”。
     */
    fun addedLater(now: Long): List<TaxonomyItem> =
        (addedStyles.toItems(TaxonomyKind.STYLE, now) + addedCategories.toItems(TaxonomyKind.CATEGORY, now)).map { it.copy(updatedAt = SEEDED_AT) }

    private const val SEEDED_AT = 1L

    private fun List<Seed>.toItems(kind: TaxonomyKind, now: Long) = mapIndexed { index, seed ->
        TaxonomyItem(
            id = seed.id,
            kind = kind,
            name = seed.name,
            note = seed.note,
            garmentType = seed.type,
            parentId = if (kind == TaxonomyKind.CATEGORY) CategoryCatalog.defaultParent(seed.id) else null,
            sortOrder = index,
            createdAt = now,
            updatedAt = now,
        )
    }
}
