package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.image.ImageAspect
import io.github.nix18.wardrobe.core.ai.image.ImagePreset
import io.github.nix18.wardrobe.core.ai.image.ImageQuality
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ApiFormat
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiPricingTest {
    private val openAi = "https://api.openai.com/v1"

    private fun usage(model: String, tokens: TokenUsage?, baseUrl: String = openAi) = ApiUsage(AiFeature.TRY_ON, "OpenAI", baseUrl, model, tokens, 1)

    @Test
    fun imageCallCountsTextPhotoAndOutputTokensAtTheirOwnPrice() {
        // 500 text at $5, 1500 photo at $8 and 1132 output at $30 per million
        val cost = AiPricing.cost(usage("gpt-image-2.6-sunburst", TokenUsage(inputTokens = 2000, outputTokens = 1132, imageInputTokens = 1500)))
        assertEquals(0.0025 + 0.012 + 0.03396, assertNotNull(cost), 1e-9)
    }

    @Test
    fun cachedInputIsCheaper() {
        val cost = AiPricing.cost(usage("gpt-6-luna-2026-10-01", TokenUsage(inputTokens = 1_000_000, outputTokens = 0, cachedInputTokens = 400_000)))
        assertEquals(0.6 * 0.10 + 0.4 * 0.01, assertNotNull(cost), 1e-9)
    }

    @Test
    fun unknownPricesStayUnknownInsteadOfZero() {
        val tokens = TokenUsage(100, 100)
        assertNull(AiPricing.cost(usage("some-new-model", tokens)))
        assertNull(AiPricing.cost(usage("gpt-6-luna", null)))
        assertNull(AiPricing.cost(usage("gpt-6-luna", tokens, baseUrl = "https://proxy.example/v1")))
        assertNull(AiPricing.cost(usage("gpt-6-luna", tokens, baseUrl = "https://api.openai.com.evil.example/v1")))
    }

    @Test
    fun longestModelNameWins() {
        assertEquals(0.75, AiPricing.priceOf("gpt-5.4-mini")!!.input)
        assertEquals(0.20, AiPricing.priceOf("gpt-5.4-nano-2026-03-01")!!.input)
        assertNull(AiPricing.priceOf("gpt-6-lunatic"))
    }

    /** What the app costs by default: a fraction of a cent per thumbnail, a few cents per try-on */
    @Test
    fun defaultImagesAreCheap() {
        val config = AiProviderConfig("o", "OpenAI", apiFormat = ApiFormat.OPENAI_IMAGES, baseUrl = openAi, apiKey = "k", model = "gpt-image-2")
        fun cost(task: AiTask) = assertNotNull(ImagePreset.recommended(task).apply(config).outputCost(task))
        assertEquals(0.00588, cost(AiTask.CATALOG), 1e-9)
        assertEquals(0.03396, cost(AiTask.TRY_ON), 1e-9)
        assertEquals(0.04116, cost(AiTask.MODEL_CREATE), 1e-9)
        assertTrue(cost(AiTask.TRY_ON) < assertNotNull(AiPricing.imageOutputCost("gpt-image-2", ImageQuality.HIGH, ImageAspect.PORTRAIT)))
        assertNull(ImagePreset.SERVICE.apply(config).outputCost(AiTask.TRY_ON))
    }
}
