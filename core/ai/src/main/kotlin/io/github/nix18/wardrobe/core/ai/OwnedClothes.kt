package io.github.nix18.wardrobe.core.ai

/**
 * Finds what a tip names among the clothes the user has. The AI gets a list of them, but it doesn't always look,
 * and nothing is more useless than being sent to a shop for the belt in one's own closet.
 */
object OwnedClothes {
    /** What a name says about a piece; "Slim black leather belt" is a belt, black, leather and slim */
    private class Words(val kind: String?, val colors: Set<String>, val materials: Set<String>, val others: Set<String>)

    /** The same kind of thing in the same color and fabric, or null */
    fun find(title: String, items: List<ClosetStylistItem>): ClosetStylistItem? {
        val wanted = read(title)
        if (wanted.kind == null) return null
        val all = words(title).toSet()
        return items.filter { fits(wanted, all, it) }.maxByOrNull { item -> words(textOf(item)).toSet().count { it in all } }
    }

    fun sameKind(title: String, item: ClosetStylistItem): Boolean = read(title).kind?.let { it in kindsOf(item) } == true

    private fun fits(wanted: Words, wantedWords: Set<String>, item: ClosetStylistItem): Boolean {
        if (wanted.kind !in kindsOf(item)) return false
        val name = read(item.name)
        val tagged = item.colors.map { color -> words(color).filterTo(HashSet()) { it in COLORS } }.filter { it.isNotEmpty() }
        val main = name.colors.ifEmpty { tagged.firstOrNull().orEmpty() }
        // A silver buckle doesn't make it another belt, but black and red checks make it another shirt
        if (wanted.colors.isNotEmpty() && main.isNotEmpty() && !(wanted.colors.containsAll(main) && (main + tagged.flatten()).containsAll(wanted.colors))) return false
        val materials = name.materials + item.materials.flatMap(::words).filter { it in MATERIALS }
        if (wanted.materials.isNotEmpty() && materials.isNotEmpty() && wanted.materials.none { it in materials }) return false
        // Chelsea boots aren't combat boots, but black boots without another word can be either
        return wanted.others.all { it in words(textOf(item)) } || name.others.all { it in wantedWords }
    }

    /** What the name ends with, and a category of one word such as "Belts" */
    private fun kindsOf(item: ClosetStylistItem): Set<String> =
        (listOfNotNull(read(item.name).kind) + item.categories.map(::words).filter { it.size == 1 }.flatten()).toSet()

    private fun textOf(item: ClosetStylistItem) =
        (listOf(item.name, item.description) + item.categories + item.colors + item.materials + item.styles + item.cut).joinToString(" ")

    private fun read(name: String): Words {
        // "with a silver buckle" and the like is about a detail
        val main = words(name.split(DETAIL).firstOrNull { it.isNotBlank() }.orEmpty())
        val rest = main.filter { it !in COLORS && it !in MATERIALS && it !in FILLERS }
        return Words(rest.lastOrNull(), main.filterTo(HashSet()) { it in COLORS }, main.filterTo(HashSet()) { it in MATERIALS }, rest.dropLast(1).toSet())
    }

    private fun words(text: String): List<String> = text.lowercase().replace(TEE, "tshirt").replace(POSSESSIVE, "").split(NO_LETTER).filter { it.isNotEmpty() }.map(::plain)

    /** The singular, and one word for words that mean the same */
    private fun plain(word: String): String {
        val one = when {
            word == "scarves" -> "scarf"
            word.length > 4 && ES.any(word::endsWith) -> word.dropLast(2)
            word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
            else -> word
        }
        return SAME[one] ?: one
    }

    private val DETAIL = Regex("""\b(with|in|for|from)\b|[,;(/–—]""", RegexOption.IGNORE_CASE)
    private val TEE = Regex("""\b(t[- ]?shirts?|tees?)\b""")
    private val POSSESSIVE = Regex("""['’]s?\b""")
    private val NO_LETTER = Regex("[^\\p{L}]+")
    private val ES = listOf("sses", "ches", "shes", "xes")

    private val SAME = mapOf(
        "gray" to "grey", "charcoal" to "grey", "ivory" to "cream", "ecru" to "cream", "cognac" to "tan", "camel" to "tan", "caramel" to "tan",
        "maroon" to "burgundy", "wine" to "burgundy", "trainer" to "sneaker", "pant" to "trouser", "slack" to "trouser", "jumper" to "sweater",
        "pullover" to "sweater", "pu" to "leather", "polyurethane" to "leather", "leatherette" to "leather",
    )
    private val COLORS = words("black white grey cream beige brown tan khaki olive green navy blue teal turquoise purple lilac pink red burgundy rust orange yellow mustard gold silver").toSet()
    private val MATERIALS = words("leather suede denim cotton linen wool cashmere silk satin velvet corduroy canvas nylon polyester fleece mesh rubber nubuck").toSet()

    /** Say nothing about which piece it is */
    private val FILLERS = words(
        "a an the and or of men man women woman male female unisex ladies simple classic plain casual smart basic minimal minimalist everyday quality genuine real faux vegan full grain off dark light blend new pair",
    ).toSet()
}
