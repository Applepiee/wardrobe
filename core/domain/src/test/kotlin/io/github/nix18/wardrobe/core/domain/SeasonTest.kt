package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.Season.AUTUMN
import io.github.nix18.wardrobe.core.model.Season.SPRING
import io.github.nix18.wardrobe.core.model.Season.SUMMER
import io.github.nix18.wardrobe.core.model.Season.WINTER
import io.github.nix18.wardrobe.core.model.TryOnSlot
import io.github.nix18.wardrobe.core.model.Weather
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class SeasonTest {
    private fun piece(slot: TryOnSlot, vararg seasons: Season) = Season.Piece(slot, seasons.toSet())

    @Test
    fun tagsAndWishesAreUnderstood() {
        assertEquals(setOf(SPRING, SUMMER), Season.of(listOf("summer", "Spring")))
        assertEquals(setOf(AUTUMN, WINTER), Season.of(listOf("fall / winter")))
        assertEquals(Season.entries.toSet(), Season.of(listOf("all seasons")))
        assertEquals(Season.entries.toSet(), Season.of(listOf("year-round")))
        assertEquals(emptySet(), Season.of(emptyList()))
        assertEquals(setOf(SUMMER), Season.named("A summer wedding"))
        assertEquals(emptySet(), Season.named("Chic work"))
        assertEquals(SUMMER, Season.on(LocalDate.of(2026, 12, 31), ZoneId.of("Australia/Sydney")))
        assertEquals(listOf(WINTER, SPRING, SUMMER, AUTUMN), WINTER.andNext())
    }

    @Test
    fun anOutfitIsForTheSeasonsAllOfItsClothesAreFor() {
        val trousers = piece(TryOnSlot.BOTTOM, SPRING, AUTUMN, WINTER)
        val shoes = piece(TryOnSlot.SHOES)
        assertEquals(setOf(SPRING), Season.shared(listOf(trousers, piece(TryOnSlot.OUTER, SPRING, SUMMER), shoes)), "not in winter with a blazer for the summer")
        assertEquals(emptySet(), Season.shared(listOf(piece(TryOnSlot.BOTTOM, WINTER), piece(TryOnSlot.OUTER, SUMMER))))
        assertEquals(Season.entries.toSet(), Season.shared(listOf(shoes)))
        val tee = piece(TryOnSlot.TOP, SUMMER)
        assertEquals(setOf(WINTER), Season.shared(listOf(tee, piece(TryOnSlot.TOP, WINTER), trousers)), "the T-shirt is under the sweater")
        assertEquals(emptySet(), Season.shared(listOf(tee, piece(TryOnSlot.OUTER, WINTER), trousers)), "the coat comes off inside")
    }

    @Test
    fun theWeatherMovesTheSeasonOnlyWhereThatMakesSense() {
        assertEquals(setOf(SPRING, WINTER), SPRING.wornWhen(Weather.COLD))
        assertEquals(setOf(WINTER), WINTER.wornWhen(Weather.WARM))
        assertEquals(setOf(AUTUMN, SUMMER), AUTUMN.wornWhen(Weather.WARM))
        assertEquals(setOf(SUMMER), SUMMER.wornWhen(null))
        assertEquals(listOf(Weather.HOT, Weather.WARM, Weather.COOL, Weather.COLD), listOf(25, 18, 10, 9).map(Weather::at))
    }

    @Test
    fun theBestOutfitsForTheDayComeFirst() {
        fun outfit(id: String, vararg weather: String) = Outfit(id, id, createdAt = 0, updatedAt = 0, tags = OutfitTags(id, weather = weather.toList()).takeIf { weather.isNotEmpty() })
        val all = listOf(outfit("tee", "hot"), outfit("unknown"), outfit("shirt", "warm"), outfit("suit", "cool"), outfit("coat", "cold"), outfit("parka", "cold", "rain"))
        val dry = OutfitFinder.forDay(all, Weather.COLD, rain = false)
        assertEquals(listOf("coat" to 0, "parka" to 0, "unknown" to 0, "suit" to -1, "shirt" to -2), dry.map { it.outfit.id to it.steps }.sortedBy { it.second != 0 })
        assertEquals("parka", OutfitFinder.forDay(all, Weather.COLD, rain = true).first().outfit.id)
        assertEquals(listOf("tee", "shirt"), OutfitFinder.forDay(all, Weather.HOT, rain = false).map { it.outfit.id }.filter { it != "unknown" })
    }

    @Test
    fun aTapOnASeasonStartsFromWhatTheClothesSay() {
        val tags = OutfitTags().toggle(WINTER, now = setOf(SPRING, WINTER))
        assertEquals(listOf("spring"), tags.seasons)
        assertEquals(emptyList(), tags.toggle(SPRING, Season.of(tags.seasons!!)).seasons)
    }
}
