package io.github.nix18.wardrobe.ui.usage

import io.github.nix18.wardrobe.core.ai.image.ImagePreset
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.data.settings.AppSettings
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class UsageChoicesTest {
    private fun service(format: ApiFormat, model: String, url: String = "https://api.openai.com/v1") =
        AiProviderConfig("p", "Service", apiFormat = format, baseUrl = url, apiKey = "k", model = model)

    @Test
    fun openAiOffersAPricePerChoice() {
        val costs = UsageViewModel.imageCosts(AiTask.CATALOG, service(ApiFormat.OPENAI_IMAGES, "gpt-image-2"), AppSettings())
        assertTrue(costs.selectable)
        assertEquals(ImagePreset.FAST, costs.selected)
        val fast = assertNotNull(costs.cost[ImagePreset.FAST])
        val balanced = assertNotNull(costs.cost[ImagePreset.BALANCED])
        val best = assertNotNull(costs.cost[ImagePreset.BEST])
        assertTrue(fast < balanced && balanced < best)
        assertNull(costs.cost[ImagePreset.SERVICE])
    }

    @Test
    fun otherServicesKeepTheirOwnModel() {
        val costs = UsageViewModel.imageCosts(AiTask.TRY_ON, service(ApiFormat.OPENAI_IMAGES, "their-model", "https://images.example/v1"), AppSettings())
        assertFalse(costs.selectable)
        assertEquals(ImagePreset.SERVICE, costs.selected)
        assertEquals("their-model", costs.serviceModel)
    }

    @Test
    fun suggestsACheaperTextModelOnlyWhenThereIsOne() {
        assertEquals("gpt-6-luna", UsageViewModel.cheaperModel(service(ApiFormat.CHAT_COMPLETIONS, "gpt-5.4-mini"))?.to)
        assertNull(UsageViewModel.cheaperModel(service(ApiFormat.CHAT_COMPLETIONS, "gpt-6-luna")))
        assertNull(UsageViewModel.cheaperModel(service(ApiFormat.CHAT_COMPLETIONS, "gpt-5.4-mini", "https://proxy.example/v1")))
        assertNull(UsageViewModel.cheaperModel(service(ApiFormat.OPENAI_IMAGES, "gpt-image-2")))
    }

    @Test
    fun periodsStartAtMidnight() {
        val today = LocalDate.of(2026, 12, 30)
        assertEquals(LocalDate.of(2026, 12, 30).toEpochDay() * 86_400_000, UsagePeriod.TODAY.start(today, ZoneOffset.UTC))
        assertEquals(LocalDate.of(2026, 12, 1).toEpochDay() * 86_400_000, UsagePeriod.MONTH.start(today, ZoneOffset.UTC))
        assertEquals(0, UsagePeriod.ALL.start(today, ZoneOffset.UTC))
    }
}
