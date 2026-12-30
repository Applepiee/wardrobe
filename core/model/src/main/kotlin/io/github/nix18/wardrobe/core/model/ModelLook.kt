package io.github.nix18.wardrobe.core.model

import kotlinx.serialization.Serializable

/** 妆容（选项按此顺序显示） */
enum class Makeup(val label: String) {
    SWEET("Soft glam"),
    BARE("Bare-faced"),
    NATURAL("Natural"),
    REFINED("Polished"),
    GLOW("K-beauty glow"),
    SOFT("Fresh Japanese style"),
}

/** 美颜（皮肤与五官的修饰程度） */
enum class Retouch(val label: String) {
    NONE("Natural texture"),
    LIGHT("Light retouch"),
    STRONG("Full retouch"),
}

/** 表情 */
enum class Expression(val label: String) {
    RELAXED("Relaxed"),
    SMILE("Smile"),
    SWEET("Sweet"),
    COOL("Cool"),
    PLAYFUL("Playful"),
}

/** 画面风格（光线与色调；背景始终是纯色无缝背景，试穿时各视角的底图才一致） */
enum class PhotoStyle(val label: String) {
    DREAMY("Soft portrait"),
    CATALOG("Studio catalog"),
    EDITORIAL("Fashion editorial"),
    FRESH("Fresh Japanese"),
    KOREAN("Korean portrait"),
}

/**
 * 模特的默认外观：生成模特形象时使用，也是试穿的默认值。
 * 默认是讨喜的甜美写真风格（瓷肌磨皮、腮红、柔光暖调、轻轻的微笑），用户想要电商棚拍的朴素效果可以改选。
 */
@Serializable
data class ModelLook(
    val makeup: Makeup = Makeup.SWEET,
    val retouch: Retouch = Retouch.STRONG,
    val expression: Expression = Expression.RELAXED,
    val style: PhotoStyle = PhotoStyle.DREAMY,
    /** Whatever the user wants to set beyond that, such as "Hair color: copper red" */
    val details: List<LookDetail> = emptyList(),
) {
    /** 试穿时临时调整：[override] 中为 null 的项沿用模特的设置 */
    fun with(override: LookOverride): ModelLook = copy(
        makeup = override.makeup ?: makeup,
        retouch = override.retouch ?: retouch,
        expression = override.expression ?: expression,
        style = override.style ?: style,
    )
}

/** A setting of the user's own; [name] may be empty when [value] says it all */
@Serializable
data class LookDetail(val name: String = "", val value: String = "") {
    /** Empty as long as there is nothing to tell the image model */
    val text: String
        get() = when {
            value.isBlank() -> ""
            name.isBlank() -> value.trim()
            else -> "${name.trim()}: ${value.trim()}"
        }
}

/** 试穿时对模特外观的临时调整；各项为 null 表示跟随模特 */
data class LookOverride(
    val makeup: Makeup? = null,
    val retouch: Retouch? = null,
    val expression: Expression? = null,
    val style: PhotoStyle? = null,
) {
    val isEmpty: Boolean get() = makeup == null && retouch == null && expression == null && style == null

    /** Without what is the same as in the model's own look */
    fun relativeTo(base: ModelLook) = LookOverride(
        makeup = makeup?.takeIf { it != base.makeup },
        retouch = retouch?.takeIf { it != base.retouch },
        expression = expression?.takeIf { it != base.expression },
        style = style?.takeIf { it != base.style },
    )
}
