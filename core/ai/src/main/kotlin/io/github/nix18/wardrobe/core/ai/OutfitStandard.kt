package io.github.nix18.wardrobe.core.ai

/** What makes an outfit good. The stylist who puts it together and the one who rates the picture get the same words, so that they agree. */
internal object OutfitStandard {
    const val TEXT = "the colours go together; the fit and the proportions work; the pieces share a style and a level of formality that suit the occasion; " +
        "fabrics, weights and colours belong to the same season, also for indoors and for formal wear; " +
        "and the look is finished: shoes that belong to it, a belt in the tone of the shoes when the waistband shows, and a layer where it needs one"
}

/**
 * What the stylist had in mind with an outfit that is rated now, so that it is judged for the same occasion.
 * [chosen] and [leftOut] are ids of [ClosetStylistItem]s.
 */
data class StylistBrief(
    val wish: String = "",
    val reason: String = "",
    /** The pieces the user wanted the outfit to be built around */
    val chosen: Set<String> = emptySet(),
    /** What the stylist put in and the user took out or replaced */
    val leftOut: Set<String> = emptySet(),
)

/** "Dark navy socks." and "dark navy" are the same: the app writes the word socks itself */
internal fun socksIn(raw: String?): String = raw.orEmpty()
    .replace(Regex("\\bsocks?\\b", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("\\s+"), " ").replace(" ,", ",").trim(' ', ',', '.')
    .take(60)
