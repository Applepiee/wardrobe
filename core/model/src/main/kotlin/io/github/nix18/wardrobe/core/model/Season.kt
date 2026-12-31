package io.github.nix18.wardrobe.core.model

import java.time.LocalDate
import java.time.ZoneId

/** The seasons clothes are tagged with; [key] is the value of the tag */
enum class Season(val key: String, val label: String) {
    SPRING("spring", "Spring"),
    SUMMER("summer", "Summer"),
    AUTUMN("autumn", "Autumn"),
    WINTER("winter", "Winter"),
    ;

    /** This one and the ones after it, for lists that start with today */
    fun andNext(): List<Season> = entries.drop(ordinal) + entries.take(ordinal)

    /** What people wear in this season when it is [band] outside. A cold day in March still asks for winter clothes, but a mild day in January doesn't make summer clothes right. */
    fun wornWhen(band: Weather?): Set<Season> = when {
        this == SPRING && band == Weather.COLD -> setOf(SPRING, WINTER)
        this == SPRING && band == Weather.HOT -> setOf(SPRING, SUMMER)
        this == SUMMER && (band == Weather.COOL || band == Weather.COLD) -> setOf(SUMMER, SPRING, AUTUMN)
        this == AUTUMN && band == Weather.COLD -> setOf(AUTUMN, WINTER)
        this == AUTUMN && (band == Weather.HOT || band == Weather.WARM) -> setOf(AUTUMN, SUMMER)
        else -> setOf(this)
    }

    /** A piece of an outfit; [seasons] is empty when nobody said when it is worn, which means always */
    data class Piece(val slot: TryOnSlot?, val seasons: Set<Season>)

    companion object {
        private val ALL = Regex("\\b(all|every|any|four|4)[ -]?(year|season)|\\byear[ -]?round\\b", RegexOption.IGNORE_CASE)

        /** From the values of [TagDimension.SEASON], also those the user typed */
        fun of(tags: Collection<String>): Set<Season> =
            if (tags.any { ALL.containsMatchIn(it) }) entries.toSet() else tags.flatMapTo(LinkedHashSet(), ::named).sorted().toSet()

        /** The seasons a text is about, such as "a summer wedding" */
        fun named(text: String): Set<Season> {
            val words = text.lowercase().split(Regex("[^a-z]+"))
            return entries.filterTo(LinkedHashSet()) { it.key in words || it == AUTUMN && "fall" in words }
        }

        /** By month; the time zone tells on which side of the equator the phone is, so no location is needed */
        fun on(date: LocalDate, zone: ZoneId): Season = when ((date.monthValue + if (SOUTH.any { zone.id.startsWith(it) }) 6 else 0) % 12) {
            0, 1, 2 -> WINTER
            3, 4, 5 -> SPRING
            6, 7, 8 -> SUMMER
            else -> AUTUMN
        }

        /**
         * The seasons an outfit is right for: those that all of its pieces are worn in. A T-shirt under a sweater of the
         * season doesn't count. Empty when the pieces belong to different seasons. [pieces] go from inner to outer.
         */
        fun shared(pieces: List<Piece>): Set<Season> = entries.filterTo(LinkedHashSet()) { season ->
            pieces.withIndex().all { (i, piece) ->
                piece.wornIn(season) || piece.slot == TryOnSlot.TOP && pieces.drop(i + 1).any { it.slot == TryOnSlot.TOP && it.wornIn(season) }
            }
        }

        private fun Piece.wornIn(season: Season) = seasons.isEmpty() || season in seasons

        private val SOUTH = listOf(
            "Australia/", "Antarctica/", "America/Argentina", "America/Buenos_Aires", "America/Sao_Paulo", "America/Santiago", "America/Punta_Arenas",
            "America/Montevideo", "America/Asuncion", "America/Campo_Grande", "America/Cuiaba", "America/La_Paz", "America/Lima", "Africa/Johannesburg",
            "Africa/Harare", "Africa/Maputo", "Africa/Windhoek", "Africa/Gaborone", "Africa/Maseru", "Africa/Mbabane", "Africa/Lusaka",
            "Pacific/Auckland", "Pacific/Chatham", "Pacific/Fiji", "Pacific/Noumea", "Indian/Antananarivo", "Indian/Mauritius", "Indian/Reunion", "Atlantic/Stanley",
        )
    }
}
