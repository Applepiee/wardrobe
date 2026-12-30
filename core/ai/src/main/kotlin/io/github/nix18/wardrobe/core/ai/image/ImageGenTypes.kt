package io.github.nix18.wardrobe.core.ai.image

import io.github.nix18.wardrobe.core.ai.ImagePayload
import io.github.nix18.wardrobe.core.ai.TokenUsage

/**
 * 与具体接口无关的图像生成请求。
 * [images] are the reference images, in the order the prompt calls them "Image 1, Image 2…"; empty means text to image.
 * [quality] is only sent to OpenAI image models, which use it to trade cost and speed for detail.
 */
class ImageGenRequest(
    val prompt: String,
    val images: List<ImagePayload> = emptyList(),
    val aspect: ImageAspect = ImageAspect.PORTRAIT,
    val quality: ImageQuality? = null,
)

/** 期望的画面形状，各接口的具体尺寸见 [ImageSizes]（不支持指定尺寸的接口靠提示词描述） */
enum class ImageAspect {
    /** 竖版全身照（3:4） */
    PORTRAIT,
    SQUARE,
    /** Landscape model reference sheet: two 3:4 columns side by side (3:2) */
    SHEET,
}

/** Quality setting of the OpenAI image models: more output tokens, so slower and more expensive */
enum class ImageQuality(val wire: String) { LOW("low"), MEDIUM("medium"), HIGH("high") }

class GeneratedImage(val bytes: ByteArray, val mimeType: String) {
    override fun toString(): String = "GeneratedImage($mimeType, ${bytes.size} bytes)"
}

class ImageGenResult(
    val images: List<GeneratedImage>,
    /** 模型同时返回的文字（Gemini、Chat 接口可能附带说明） */
    val text: String?,
    val latencyMs: Long,
    val usage: TokenUsage? = null,
) {
    val first: GeneratedImage get() = images.first()
}

/** 根据文件头判断图片类型，未知时按 JPEG 处理 */
internal fun sniffImageMime(bytes: ByteArray): String = when {
    bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte() -> "image/png"
    bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
    bytes.size >= 3 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() -> "image/gif"
    else -> "image/jpeg"
}
