package io.github.nix18.wardrobe.ui.components

import androidx.annotation.DrawableRes
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.TaxonomyItem

/**
 * 类别对应的线性图标（信息流卡片左下角、类别管理）：优先按类别的试穿版型，
 * 版型未设置时按名称里的关键字猜（包、鞋、帽…），都不匹配时用衣架。
 */
@DrawableRes
fun categoryIcon(category: TaxonomyItem?): Int {
    if (category == null) return R.drawable.ic_hanger
    iconOf(category.garmentType)?.let { return it }
    val name = category.name
    return NAME_RULES.firstOrNull { (keys, _) -> keys.any { name.contains(it, ignoreCase = true) } }?.second ?: R.drawable.ic_hanger
}

@DrawableRes
private fun iconOf(type: GarmentType): Int? = when (type) {
    GarmentType.TOP -> R.drawable.ic_cat_top
    GarmentType.OUTERWEAR -> R.drawable.ic_cat_outer
    GarmentType.DRESS -> R.drawable.ic_cat_dress
    GarmentType.SKIRT -> R.drawable.ic_cat_skirt
    GarmentType.PANTS -> R.drawable.ic_cat_pants
    GarmentType.SHORTS -> R.drawable.ic_cat_shorts
    GarmentType.SHOES -> R.drawable.ic_cat_shoes
    GarmentType.HAT -> R.drawable.ic_cat_hat
    GarmentType.ACCESSORY -> R.drawable.ic_cat_accessory
    GarmentType.AUTO, GarmentType.NONE -> null
}

/** More specific words come first ("dress shoes" before "dress"). Chinese words are for categories made in earlier versions. */
private val NAME_RULES: List<Pair<List<String>, Int>> = listOf(
    listOf("bag", "backpack", "purse", "wallet", "包", "袋") to R.drawable.ic_cat_bag,
    listOf("shoe", "boot", "sneaker", "sandal", "heel", "loafer", "鞋", "靴") to R.drawable.ic_cat_shoes,
    listOf("hat", "cap", "beanie", "帽") to R.drawable.ic_cat_hat,
    listOf("dress shirt") to R.drawable.ic_cat_top,
    listOf("dress pants", "dress trousers") to R.drawable.ic_cat_pants,
    listOf("dress", "gown", "jumpsuit", "连衣裙", "长裙") to R.drawable.ic_cat_dress,
    listOf("skirt", "裙") to R.drawable.ic_cat_skirt,
    listOf("shorts", "短裤") to R.drawable.ic_cat_shorts,
    listOf("pants", "trousers", "jeans", "leggings", "裤") to R.drawable.ic_cat_pants,
    listOf("jacket", "coat", "blazer", "parka", "outerwear", "suit", "外套", "大衣", "夹克", "羽绒", "风衣", "西装") to R.drawable.ic_cat_outer,
    listOf("top", "shirt", "sweater", "hoodie", "blouse", "knit", "vest", "上衣", "衬衫", "T恤", "卫衣", "毛衣", "针织", "背心") to R.drawable.ic_cat_top,
    listOf("accessor", "jewel", "glasses", "scarf", "belt", "watch", "配饰", "饰品", "首饰", "眼镜", "围巾", "腰带", "手表") to R.drawable.ic_cat_accessory,
)
