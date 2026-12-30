package io.github.nix18.wardrobe.core.ai.prompt

import io.github.nix18.wardrobe.core.model.BodyGender

/** Tells the stylists whose clothes they are choosing, so that a man isn't sent to the women's department */
object WearerPrompts {
    /** For everything that ends in something to buy */
    fun shopping(wearer: BodyGender): String = when (wearer) {
        BodyGender.MALE -> "The clothes are for a man. Suggest only what is sold as menswear, in men's cuts and sizes, whatever else is in the closet or was suggested before. " +
            "No women's handbags, purses or clutches, skirts, dresses, heels, blouses or women's jewelry. A bag only when it is a men's type, such as a backpack, messenger bag, briefcase or weekender."
        BodyGender.FEMALE -> "The clothes are for a woman. Suggest womenswear or unisex pieces, in women's cuts and sizes."
        BodyGender.NEUTRAL -> "Nobody said who the clothes are for. Go by what is in the closet, don't assume a woman, and prefer pieces that anyone can wear."
    }

    /** For looks made of clothes the user has; empty when nobody said who wears them */
    fun styling(wearer: BodyGender): String = when (wearer) {
        BodyGender.MALE -> "The looks are for a man: style them the way a menswear stylist would."
        BodyGender.FEMALE -> "The looks are for a woman."
        BodyGender.NEUTRAL -> ""
    }

    /** Shops show women's clothes first, so the department belongs in the search */
    fun search(words: String, wearer: BodyGender): String {
        val department = when (wearer) {
            BodyGender.MALE -> "men's"
            BodyGender.FEMALE -> "women's"
            BodyGender.NEUTRAL -> return words
        }
        return if (DEPARTMENT.containsMatchIn(words)) words else "$department $words"
    }

    private val DEPARTMENT = Regex("""\b(men|man|women|woman|unisex|ladies|male|female)('?s|’s)?\b""", RegexOption.IGNORE_CASE)
}
