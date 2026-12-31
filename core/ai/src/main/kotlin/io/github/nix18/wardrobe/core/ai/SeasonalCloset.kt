package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.TryOnSlot

/** When new outfits are for. An empty [seasons] means any time of the year; [weather] says in words how it is outside. */
data class Time(val seasons: Set<Season> = emptySet(), val weather: String = "")

val ClosetStylistItem.wornIn: Set<Season> get() = Season.of(seasons)

/** Clothes nobody tagged with a season are for the whole year */
fun ClosetStylistItem.suits(time: Set<Season>): Boolean = time.isEmpty() || wornIn.let { own -> own.isEmpty() || own.any { it in time } }

/** The seasons these pieces, from inner to outer, have in common */
fun List<ClosetStylistItem>.sharedSeasons(): Set<Season> =
    Season.shared(map { item -> Season.Piece(TryOnSlot.entries.firstOrNull { it.name == item.slot }, item.wornIn) })

object SeasonalCloset {
    /** Without one of each there is no outfit */
    private val NEEDED = listOf(setOf("TOP", "DRESS"), setOf("BOTTOM", "DRESS"), setOf("SHOES"))

    /**
     * Leaves out what belongs to another season, so that no stylist can come up with it. [keep] are ids the user asked for.
     * When there would be nothing for the legs or the feet, the seasons next to it help out, and then whatever there is.
     */
    fun of(items: List<ClosetStylistItem>, seasons: Set<Season>, keep: Collection<String> = emptyList()): List<ClosetStylistItem> {
        if (seasons.isEmpty()) return items
        val chosen = items.filterTo(LinkedHashSet()) { it.id in keep || it.suits(seasons) }
        val near = Season.entries.filterTo(HashSet()) { s -> seasons.any { (it.ordinal - s.ordinal).mod(2) == 1 || it == s } }
        for (slots in NEEDED) {
            if (chosen.any { it.slot in slots }) continue
            val own = items.filter { it.slot in slots }
            chosen += own.filter { it.suits(near) }.ifEmpty { own }
        }
        return items.filter { it in chosen }
    }
}
