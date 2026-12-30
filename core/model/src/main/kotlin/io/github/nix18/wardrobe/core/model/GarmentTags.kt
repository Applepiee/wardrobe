package io.github.nix18.wardrobe.core.model

import kotlinx.serialization.Serializable

/**
 * 衣物的多维标签。
 *
 * 用 “维度 key -> 取值列表” 的 Map 存储，便于：
 * - AI 输出直接映射（JSON 对象）；
 * - 后续增加新维度时无需改表结构；
 * - 向量化时按维度加权。
 */
@Serializable
data class GarmentTags(
    val values: Map<String, List<String>> = emptyMap(),
    /** 一句话外观描述，帮助区分相似单品（也参与检索） */
    val description: String = "",
) {
    operator fun get(dimension: TagDimension): List<String> = values[dimension.key].orEmpty()

    fun with(dimension: TagDimension, list: List<String>): GarmentTags =
        copy(values = values + (dimension.key to list)).normalized()

    fun isEmpty(): Boolean = values.values.all { it.isEmpty() } && description.isBlank()

    /** 所有标签取值（去重），用于展示和关键词匹配 */
    fun allValues(): List<String> = values.values.flatten().distinct()

    /** 清洗：去空白、去重、限制每个维度的数量，丢弃空维度 */
    fun normalized(maxPerDimension: Int = 8): GarmentTags {
        val cleaned = values.mapNotNull { (key, list) ->
            val items = list.asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(maxPerDimension)
                .toList()
            if (items.isEmpty()) null else key.trim() to items
        }.toMap()
        return GarmentTags(cleaned, description.trim())
    }

    /** 合并另一组标签：other 中非空的维度覆盖当前维度 */
    fun mergedWith(other: GarmentTags): GarmentTags {
        val merged = values.toMutableMap()
        other.values.forEach { (k, v) -> if (v.isNotEmpty()) merged[k] = v }
        return GarmentTags(merged, other.description.ifBlank { description }).normalized()
    }

    companion object {
        fun of(vararg pairs: Pair<TagDimension, List<String>>): GarmentTags =
            GarmentTags(pairs.associate { it.first.key to it.second }).normalized()
    }
}

/**
 * 标签维度定义。[weight] 用于向量化与检索时的加权，[examples] 会写进提示词，引导模型输出规范取值。
 */
enum class TagDimension(
    val key: String,
    val label: String,
    val weight: Float,
    val multiValue: Boolean,
    val examples: List<String>,
) {
    CATEGORY(
        "category", "Category", 3.0f, false,
        listOf("T-shirt", "shirt", "sweatshirt", "sweater", "cardigan", "tank top", "jacket", "blazer", "trench coat", "coat", "down jacket",
            "jeans", "casual trousers", "sweatpants", "shorts", "skirt", "dress", "sneakers", "leather shoes", "boots", "sandals", "bag", "hat"),
    ),
    COLOR(
        "color", "Color", 2.5f, true,
        listOf("white", "black", "gray", "beige", "khaki", "brown", "red", "pink", "orange", "yellow", "green",
            "blue", "navy", "purple", "denim blue", "multicolor"),
    ),
    PATTERN("pattern", "Pattern", 1.5f, true, listOf("solid", "stripes", "plaid", "print", "polka dots", "color block", "lettering", "embroidery", "camouflage", "small floral")),
    MATERIAL(
        "material", "Material", 1.5f, true,
        listOf("cotton", "linen", "silk", "wool", "cashmere", "denim", "leather", "knit", "chiffon", "polyester", "corduroy", "down", "fleece"),
    ),
    STYLE(
        "style", "Style", 1.2f, true,
        listOf("casual", "workwear", "minimalist", "sporty", "streetwear", "vintage", "avant-garde", "elegant", "sweet", "preppy", "business",
            "gender-neutral", "Japanese-inspired", "French-inspired", "utility", "techwear", "dark"),
    ),
    SEASON("season", "Season", 1.0f, true, listOf("spring", "summer", "autumn", "winter")),
    OCCASION("occasion", "Occasion", 1.0f, true, listOf("everyday", "work", "sport", "date", "formal", "home", "vacation", "party")),
    FIT("fit", "Fit", 1.0f, false, listOf("tight", "slim", "regular", "loose", "oversized")),
    LENGTH("length", "Length", 1.0f, false, listOf("cropped", "regular", "mid-length", "long")),
    NECKLINE("neckline", "Neckline", 0.8f, false, listOf("crew neck", "V-neck", "lapel collar", "stand collar", "turtleneck", "hooded", "off-shoulder", "square neck", "collarless")),
    SLEEVE("sleeve", "Sleeve length", 0.8f, false, listOf("sleeveless", "short sleeve", "elbow-length sleeve", "three-quarter sleeve", "long sleeve")),
    THICKNESS("thickness", "Thickness", 0.6f, false, listOf("light", "medium", "thick")),
    DETAILS("details", "Details", 0.6f, true, listOf("pockets", "buttons", "zip", "drawstring", "pleats", "ripped", "embroidery", "lace", "logo")),
    BRAND("brand", "Brand", 0.8f, false, emptyList()),
    KEYWORDS("keywords", "Keywords", 0.8f, true, emptyList()),
    ;

    companion object {
        private val byKey = entries.associateBy { it.key }

        fun fromKey(key: String): TagDimension? = byKey[key.trim().lowercase()]

        /** Also accepts the label, or the Chinese label of earlier versions */
        fun fromKeyOrLabel(raw: String): TagDimension? {
            val k = raw.trim()
            return fromKey(k) ?: entries.firstOrNull { it.label.equals(k, ignoreCase = true) } ?: LegacyChinese.dimensionKey(k)?.let(::fromKey)
        }
    }
}
