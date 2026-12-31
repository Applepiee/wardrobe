package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.Weather
import kotlin.math.abs

/** Finds outfits by occasion, weather and free text */
object OutfitFinder {

    /** Every word of [query] has to appear somewhere: in the title, the description, the tags or the names of the pieces */
    fun find(outfits: List<Outfit>, query: String = "", occasion: Occasion? = null, weather: Weather? = null): List<Outfit> {
        val words = query.lowercase().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        return outfits.filter { outfit ->
            (occasion == null || outfit.tags?.fits(occasion) == true) &&
                (weather == null || outfit.tags?.fits(weather) == true) &&
                (words.isEmpty() || textOf(outfit).let { text -> words.all { it in text } })
        }
    }

    /** How an outfit suits a day: [steps] below 0 means that it is too light and needs a layer, above 0 that it is warm for the day */
    data class DayFit(val outfit: Outfit, val steps: Int, val rainproof: Boolean)

    /**
     * Which of [outfits] suit a day of [band], the best first. One that is too light for the street stays, because it can
     * go under a coat and most of the day is spent inside; one that is much too warm doesn't.
     */
    fun forDay(outfits: List<Outfit>, band: Weather, rain: Boolean): List<DayFit> {
        val today = Weather.BANDS.indexOf(band)
        return outfits.mapNotNull { outfit ->
            val steps = Weather.BANDS.indices.filter { outfit.tags?.fits(Weather.BANDS[it]) == true }.map { it - today }.minByOrNull { abs(it) }
            // Not described yet, so only its season is known
            if (steps == null) DayFit(outfit, 0, false) to true
            else if (steps !in -MAX_LIGHTER..MAX_WARMER) null
            else DayFit(outfit, steps, outfit.tags?.fits(Weather.RAIN) == true) to false
        }.sortedWith(compareBy({ (fit, unknown) -> if (unknown) 1 else abs(fit.steps) }, { (fit, _) -> rain && !fit.rainproof })).map { it.first }
    }

    private const val MAX_LIGHTER = 2
    private const val MAX_WARMER = 1

    private fun textOf(outfit: Outfit): String = buildList {
        add(outfit.name)
        add(outfit.note)
        outfit.tags?.let { add(it.searchText) }
        outfit.garmentSelection.forEach { worn -> worn.snapshot?.let { add(it.name); add(it.description) } }
    }.joinToString("\n").lowercase()
}
