package io.github.nix18.wardrobe.core.ai.image

import io.github.nix18.wardrobe.core.ai.AiPricing
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ApiFormat

/**
 * Speed and quality of a kind of image. Thumbnails can be fast and cheap while try-on needs a better model, so with the
 * official OpenAI address the model is chosen per task. Other services keep the model set in the service itself.
 */
enum class ImagePreset(val model: String?, val quality: ImageQuality?) {
    FAST("gpt-image-2.5-flare", ImageQuality.LOW),
    BALANCED("gpt-image-2.6-sunburst", ImageQuality.MEDIUM),
    BEST("gpt-image-2.6-sunburst", ImageQuality.HIGH),

    /** The model of the AI service, with its own default quality */
    SERVICE(null, null),
    ;

    /** [config] with the model of this preset, and the quality to request */
    fun apply(config: AiProviderConfig): ImageService =
        if (model == null || !supports(config)) ImageService(config, null) else ImageService(config.copy(model = model), quality)

    companion object {
        fun supports(config: AiProviderConfig): Boolean =
            config.apiFormat == ApiFormat.OPENAI_IMAGES && AiPricing.isOpenAi(config.baseUrl)

        fun recommended(task: AiTask): ImagePreset = when (task) {
            AiTask.CATALOG -> FAST
            AiTask.TRY_ON -> BALANCED
            // Drawn once and then used by every try-on
            else -> BEST
        }

        fun aspectOf(task: AiTask): ImageAspect = when (task) {
            AiTask.CATALOG -> ImageAspect.SQUARE
            AiTask.TRY_ON -> ImageAspect.PORTRAIT
            else -> ImageAspect.SHEET
        }
    }
}

/** The service to call for one image task, with the quality to ask for (null leaves it to the service) */
class ImageService(val config: AiProviderConfig, val quality: ImageQuality?) {
    /** List price of drawing one image for [task], without the input photos; null when unknown */
    fun outputCost(task: AiTask): Double? {
        if (quality == null || !AiPricing.isOpenAi(config.baseUrl)) return null
        return AiPricing.imageOutputCost(config.model, quality, ImagePreset.aspectOf(task))
    }
}
