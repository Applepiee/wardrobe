package io.github.nix18.wardrobe.core.model

import kotlinx.serialization.Serializable

/** What an outfit looks like and when to wear it. Written by AI after a try-on; the user can change the occasions and the weather. */
@Serializable
data class OutfitTags(
    val title: String = "",
    val description: String = "",
    /** Keys of [Occasion]; plain text, so that a value of a newer version does no harm */
    val occasions: List<String> = emptyList(),
    /** Keys of [Weather] */
    val weather: List<String> = emptyList(),
    val styles: List<String> = emptyList(),
    /** Color and length of the socks to wear with it, without the word socks */
    val socks: String = "",
    /** How good the outfit looks, from 0 to 100; null when nobody who can see pictures judged it */
    val score: Int? = null,
    /** Why it got that score */
    val verdict: String = "",
    /** What would make it better, the most useful first */
    val buys: List<BuyTip> = emptyList(),
    /** Keys of [Season] when the user chose them; null follows the tags of the clothes */
    val seasons: List<String>? = null,
) {
    /** Everything a search looks through */
    val searchText: String get() = (listOf(title, description) + styles + occasions + weather).joinToString(" ")

    /** The occasions in words, leaving out keys of a newer version */
    val occasionLabels: List<String> get() = Occasion.entries.filter(::fits).map { it.label }

    fun fits(occasion: Occasion): Boolean = occasion.key in occasions
    fun fits(weather: Weather): Boolean = weather.key in this.weather

    fun toggle(occasion: Occasion): OutfitTags =
        copy(occasions = Occasion.entries.filter { (it == occasion) != fits(it) }.map { it.key })

    fun toggle(weather: Weather): OutfitTags =
        copy(weather = Weather.entries.filter { (it == weather) != fits(it) }.map { it.key })

    /** [now] is what the outfit counted as until this tap */
    fun toggle(season: Season, now: Set<Season>): OutfitTags =
        copy(seasons = Season.entries.filter { (it == season) != (it in now) }.map { it.key })

    /** Looked at again after its clothes changed: when to wear it stays, because the user may have changed that */
    fun seenAgain(other: OutfitTags): OutfitTags =
        other.copy(occasions = occasions.ifEmpty { other.occasions }, weather = weather.ifEmpty { other.weather }, socks = other.socks.ifBlank { socks }, seasons = seasons)

    /** The same description with the judgement of [other], and its socks when none were named yet */
    fun ratedLike(other: OutfitTags): OutfitTags =
        copy(score = other.score, verdict = other.verdict, buys = other.buys, socks = socks.ifBlank { other.socks })
}

/** Something that would improve one outfit: a piece the user has, or something to buy */
@Serializable
data class BuyTip(
    val title: String,
    val reason: String = "",
    /** What to type into a shop's search box */
    val search: String = "",
    /** The [WornGarment.key] of the piece in the wardrobe; null for something to buy */
    val owned: String? = null,
    /** The [WornGarment.key] of the worn piece it takes the place of; null when it is added */
    val replaces: String? = null,
)

/** The occasions outfits are sorted by; [meaning] explains them to the AI */
enum class Occasion(val key: String, val label: String, val meaning: String) {
    EVERYDAY("everyday", "Everyday", "errands, school, seeing friends"),
    WORK("work", "Work", "office, business casual"),
    FORMAL("formal", "Formal", "wedding, ceremony, job interview"),
    DATE("date", "Date", "dinner, a night out for two"),
    PARTY("party", "Party", "party, club, concert"),
    SPORT("sport", "Sport", "gym, running, hiking"),
    HOME("home", "Home", "relaxing at home"),
    VACATION("vacation", "Vacation", "holiday, beach, sightseeing"),
}

enum class Weather(val key: String, val label: String, val meaning: String) {
    HOT("hot", "Hot", "25 °C and more"),
    WARM("warm", "Warm", "18 to 25 °C"),
    COOL("cool", "Cool", "10 to 18 °C"),
    COLD("cold", "Cold", "below 10 °C"),
    RAIN("rain", "Rain", "wet weather: only when the outer layer and the shoes can take it"),
    ;

    companion object {
        /** From warm to cold */
        val BANDS = listOf(HOT, WARM, COOL, COLD)

        fun at(celsius: Int): Weather = when {
            celsius >= 25 -> HOT
            celsius >= 18 -> WARM
            celsius >= 10 -> COOL
            else -> COLD
        }
    }
}
