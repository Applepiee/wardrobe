package io.github.nix18.wardrobe.core.ai.image

/**
 * The size requested from each API, by format and model name. "Extra parameters" are merged last and can override it.
 *
 * - gpt-image: the standard sizes. They have a published price per image, are the fastest, and are large enough here;
 *   newer models accept bigger custom sizes, which cost more.
 * - Seedream 4.x / 5.x: width x height, at least 3.69 MP from 4.5 and at most about 4.6 MP for 5.0 Pro; older models use "2K".
 * - Gemini: aspectRatio, and imageSize (1K/2K/4K) for the 3 series.
 * - Alibaba Cloud: the size only applies to text to image; edits follow the input image.
 */
internal object ImageSizes {

    fun openAi(aspect: ImageAspect): String = when (aspect) {
        ImageAspect.PORTRAIT -> "1024x1536"
        ImageAspect.SQUARE -> "1024x1024"
        ImageAspect.SHEET -> "1536x1024"
    }

    fun ark(model: String, aspect: ImageAspect): String = if (seedreamVersion(model) >= 4) {
        when (aspect) {
            ImageAspect.PORTRAIT -> "1728x2304"
            ImageAspect.SQUARE -> "2048x2048"
            ImageAspect.SHEET -> "2400x1600"
        }
    } else {
        "2K"
    }

    fun geminiRatio(aspect: ImageAspect): String = when (aspect) {
        ImageAspect.PORTRAIT -> "3:4"
        ImageAspect.SQUARE -> "1:1"
        ImageAspect.SHEET -> "3:2"
    }

    /** 3 系列图像模型支持 imageSize；更早的模型传了会报错，不传 */
    fun geminiImageSize(model: String): String? = if (normalized(model).startsWith("gemini-3")) "2K" else null

    fun dashScope(aspect: ImageAspect): String = when (aspect) {
        ImageAspect.PORTRAIT -> "1104*1472"
        ImageAspect.SQUARE -> "1328*1328"
        ImageAspect.SHEET -> "1472*1140"
    }

    /** Seedream 的主版本号（doubao-seedream-4-0-250828、seedream-4.5 等）；不是 Seedream 或认不出时为 0 */
    private fun seedreamVersion(model: String): Int =
        Regex("""seedream[-_ ]?(\d+)""").find(normalized(model))?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** 小写并去掉中转服务常加的厂商前缀（openai/gpt-image-2） */
    private fun normalized(model: String): String = model.trim().lowercase().substringAfterLast('/')
}
