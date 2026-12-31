package io.github.nix18.wardrobe.data.ai

import android.app.Application
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.weather.WeatherPlace
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class SeasonTest : WithCloset() {
    private fun worn(vararg seasons: String) = GarmentTags().with(TagDimension.SEASON, seasons.toList())
    private val city = WeatherPlace("Lyon", "France", 45.7485, 4.8467)

    @Test
    fun theWeatherIsAskedForOnceInAWhileWithARoughPosition() = runBlocking<Unit> {
        fillCloset()
        answerWith { _, _ -> emptyList() }
        assertNull(weather.current().weather)
        assertEquals(0, weatherRequests.size, "without a city nothing is sent")

        var now = 1_000_000L
        weather.clock = { now }
        forecast = forecastOf(0..7 to -3, 8..20 to 2, 21..23 to 0, rain = 14..16)
        weather.choose(city)
        val day = assertNotNull(weather.today.value.weather)
        assertEquals(listOf(-2, 3, 2), listOf(day.low, day.high, day.feels))
        assertEquals(Weather.COLD, day.band)
        assertTrue(day.rain && !day.snow)
        assertTrue("latitude=45.7&longitude=4.8" in weatherRequests.single(), weatherRequests.single())
        assertEquals("-2 to 3 °C today, feels like 2 °C (cold), rain", weather.today.value.time.weather)

        weather.current()
        assertEquals(1, weatherRequests.size)
        // Later that day without a connection the forecast of this morning is still good
        now += 3 * 60 * 60_000L
        forecast = null
        assertEquals(day, weather.current().weather)
        assertEquals(2, weatherRequests.size)
        assertTrue(!weather.today.value.failed)
        weather.day = { LocalDate.of(2027, 3, 2) }
        weather.current().let { assertTrue(it.failed && it.weather == null); assertEquals(setOf(Season.SPRING), it.seasons) }
        forecast = forecastOf(0..23 to 4)
        assertEquals(setOf(Season.SPRING, Season.WINTER), weather.current().seasons)
    }

    @Test
    fun citiesAreFoundByName() = runBlocking<Unit> {
        answerWith { _, _ -> emptyList() }
        forecast = """{"results":[{"name":"Lyon","latitude":45.7,"longitude":4.8,"admin1":"Rhône","country":"France"},{"name":"Lyon","latitude":1.0,"longitude":2.0}]}"""
        assertEquals(listOf("Rhône, France", ""), weather.search(" Lyon ").map { it.area })
        assertTrue("name=Lyon&" in weatherRequests.single())
        forecast = "{}"
        assertEquals(emptyList(), weather.search("Nowhere"))
    }

    @Test
    fun styleMeKeepsASummerBlazerOutOfTheWinter() = runBlocking<Unit> {
        fillCloset()
        addGarment("Linen blazer", GarmentType.OUTERWEAR, worn("spring", "summer"))
        addGarment("Wool blazer", GarmentType.OUTERWEAR, worn("autumn", "winter"))
        // A model that takes every blazer it gets
        answerWith { closet, _ -> listOf(1, 2, 3).map { i -> closet.filterValues { it == "Top $i" || it == "Bottom $i" || "blazer" in it }.keys.toList() } }
        val linen = pieceOf("Linen blazer")
        val wool = pieceOf("Wool blazer")
        val stylist = stylist()
        stylist.generate(wishOverride = "Formal")
        assertTrue(stylist.state.value.proposals.isNotEmpty() && stylist.state.value.proposals.all { linen !in it.garmentIds && wool in it.garmentIds })
        assertTrue("Linen blazer" !in prompts.last() && "Season: winter" in prompts.last(), prompts.last())

        // The wish says that it is for another time of the year
        stylist.generate(wishOverride = "A summer wedding")
        assertTrue("Season: summer" in prompts.last() && "Wool blazer" !in prompts.last())
        assertTrue(stylist.state.value.proposals.any { linen in it.garmentIds })

        // Or the user does
        stylist.setWish("Formal")
        stylist.setSeason(SeasonChoice.ANY)
        stylist.generate()
        assertTrue("Season:" !in prompts.last() && "Linen blazer" in prompts.last() && "Wool blazer" in prompts.last())
        stylist.setSeason(SeasonChoice.WINTER)
        assertNull(stylist.state.value.season, "today's season isn't a choice")

        // Around the summer blazer itself the looks are for the next season it is worn in
        stylist.styleAround(linen)
        assertEquals(SeasonChoice.SPRING, stylist.state.value.season)
        assertTrue("Season: spring" in prompts.last() && "Linen blazer" in prompts.last() && "Wool blazer" !in prompts.last(), prompts.last())
        assertTrue(stylist.state.value.proposals.all { linen in it.garmentIds })
    }

    @Test
    fun looksFromAnotherSeasonDontOpenAgain() = runBlocking<Unit> {
        fillCloset()
        addGarment("Linen blazer", GarmentType.OUTERWEAR, worn("spring", "summer"))
        val old = listOf(pieceOf("Top 1"), pieceOf("Bottom 1"), pieceOf("Linen blazer"))
        val good = listOf(pieceOf("Top 2"), pieceOf("Bottom 2"))
        // Settings outlive a test, so these have to be the latest looks
        val at = System.currentTimeMillis() + 1_000
        history.add(listOf(old, good).map { EarlierLook(AiOutfitProposal("Look", "", "", it), "Formal", at, at) })
        assertEquals(listOf(good), stylist().apply { restore() }.state.value.proposals.map { it.garmentIds })

        // Unless they were made for that other season
        history.add(listOf(EarlierLook(AiOutfitProposal("Look", "", "", old), "A summer wedding", at + 1, at + 1)))
        assertEquals(listOf(old), stylist().apply { restore() }.state.value.proposals.map { it.garmentIds })
    }
}
