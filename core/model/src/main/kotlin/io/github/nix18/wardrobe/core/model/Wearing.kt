package io.github.nix18.wardrobe.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class BodySide(val label: String) { UNKNOWN("As photographed"), CENTER("Centered"), LEFT("wearer's left"), RIGHT("wearer's right"), BOTH("both sides") }

/** 只保存该单品的佩戴细节，身体部位由分类目录决定。左右以人物自身为准。 */
@Serializable
data class Wearing(
    val side: BodySide = BodySide.UNKNOWN,
    val quantity: Int? = null,
    val position: String = "",
    val coverage: String = "",
)

/** 任务和真实接口实验共用同一份单品说明。 */
fun TryOnPart.referenceDescription(categoryName: String): String = listOfNotNull(
    name, "category: $categoryName", description,
    wearing.quantity?.let { "quantity $it" },
    wearing.side.takeIf { it != BodySide.UNKNOWN }?.let { "body side: ${it.label}" },
    wearing.position, wearing.coverage,
).filter { it.isNotBlank() }.joinToString("; ")
