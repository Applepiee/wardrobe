package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.image.ImageAspect
import io.github.nix18.wardrobe.core.ai.image.ImageQuality

/** US dollars per million tokens */
data class ModelPrice(
    val input: Double,
    val output: Double,
    val cachedInput: Double = input,
    val imageInput: Double = input,
)

/**
 * OpenAI list prices, used to turn reported tokens into dollars.
 * Source: https://developers.openai.com/api/docs/pricing. Update [AS_OF] together with the numbers.
 *
 * Only the official OpenAI address is priced: other platforms sell the same models at their own prices.
 */
object AiPricing {
    const val AS_OF = "2026-12-30"

    private val image = ModelPrice(input = 5.0, output = 30.0, imageInput = 8.0)

    /** By model name; dated versions such as "gpt-6-luna-2026-10-01" match on the longest prefix */
    private val prices = mapOf(
        "gpt-image-2" to image,
        "gpt-image-2.5" to image,
        "gpt-image-2.6" to image,
        "gpt-6-luna" to ModelPrice(0.10, 0.50, 0.01),
        "gpt-6.2-sol" to ModelPrice(2.0, 10.0),
        "gpt-6.3-astra" to ModelPrice(8.0, 40.0),
        "gpt-5.6-luna" to ModelPrice(0.20, 1.20, 0.02),
        "gpt-5.4-mini" to ModelPrice(0.75, 4.50, 0.075),
        "gpt-5.4-nano" to ModelPrice(0.20, 1.25, 0.02),
        "gpt-4.1-mini" to ModelPrice(0.40, 1.60, 0.10),
        "gpt-4o-mini" to ModelPrice(0.15, 0.60, 0.075),
    )

    fun isOpenAi(baseUrl: String): Boolean =
        baseUrl.trim().substringAfter("://").substringBefore('/').substringBefore(':').equals("api.openai.com", ignoreCase = true)

    fun priceOf(model: String): ModelPrice? {
        val name = model.trim().lowercase()
        return prices.entries
            .filter { (key, _) -> name == key || name.startsWith("$key-") }
            .maxByOrNull { it.key.length }?.value
    }

    /** Cost in dollars, or null when the price or the token count is unknown */
    fun cost(usage: ApiUsage): Double? {
        if (!isOpenAi(usage.baseUrl)) return null
        val price = priceOf(usage.model) ?: return null
        val tokens = usage.tokens ?: return null
        val input = tokens.inputTokens ?: return null
        val output = tokens.outputTokens ?: 0
        val images = (tokens.imageInputTokens ?: 0).coerceIn(0, input)
        val cached = (tokens.cachedInputTokens ?: 0).coerceIn(0, input - images)
        val text = input - images - cached
        return (text * price.input + cached * price.cachedInput + images * price.imageInput + output * price.output) / 1_000_000
    }

    /** Output tokens of one image by model generation and quality: square, then portrait or landscape */
    private val imageTokens = mapOf(
        "gpt-image-2" to mapOf(ImageQuality.LOW to (196 to 158), ImageQuality.MEDIUM to (1756 to 1372), ImageQuality.HIGH to (7024 to 5488)),
        "gpt-image-2.5" to mapOf(ImageQuality.LOW to (196 to 158), ImageQuality.MEDIUM to (439 to 343), ImageQuality.HIGH to (1756 to 1372)),
        "gpt-image-2.6" to mapOf(ImageQuality.LOW to (824 to 664), ImageQuality.MEDIUM to (1449 to 1132), ImageQuality.HIGH to (1756 to 1372)),
    )

    /** List price of drawing one image, without the prompt and reference photos (these add input tokens that vary) */
    fun imageOutputCost(model: String, quality: ImageQuality, aspect: ImageAspect): Double? {
        val name = model.trim().lowercase()
        val tokens = imageTokens.entries.filter { (key, _) -> name == key || name.startsWith("$key-") }
            .maxByOrNull { it.key.length }?.value?.get(quality) ?: return null
        return (if (aspect == ImageAspect.SQUARE) tokens.first else tokens.second) * (priceOf(model) ?: return null).output / 1_000_000
    }
}
