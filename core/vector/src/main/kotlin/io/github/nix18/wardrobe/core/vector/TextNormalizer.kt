package io.github.nix18.wardrobe.core.vector

/**
 * Text normalization and synonym expansion for search.
 *
 * Brings "navy" and "blue", "jeans" and "denim trousers", or "white" and "ivory" close together. Chinese synonyms are
 * matching data only: they let older data and Chinese queries find English items.
 */
object TextNormalizer {

    /**
     * Lower case, half-width, without punctuation. Words in Latin script stay separated by one space ("Navy  blue" → "navy blue");
     * one-letter prefixes are joined ("T-shirt", "t shirt" → "tshirt", "V-neck" → "vneck"). Chinese has no spaces.
     */
    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        var gap = false
        for (ch in raw) {
            val c = when (ch) {
                '　' -> ' '
                in '！'..'～' -> (ch.code - 0xFEE0).toChar()
                else -> ch
            }
            if (c == '\'' || c == '’') continue
            if (c.isWhitespace() || isPunctuation(c)) {
                gap = true
                continue
            }
            if (gap && sb.isNotEmpty() && isWordChar(sb.last()) && isWordChar(c)) sb.append(' ')
            gap = false
            sb.append(c.lowercaseChar())
        }
        return ONE_LETTER_PREFIX.replace(sb) { it.groupValues[1] }
    }

    private val ONE_LETTER_PREFIX = Regex("(?<![a-z0-9])([tuv]) (?=shirt|neck)")

    /** Colors in Chinese lose the final "色", so "白" equals "白色" */
    fun normalizeValue(dimension: String?, raw: String): String {
        val n = normalize(raw)
        return if (dimension == "color" && n.length > 1 && n.endsWith("色")) n.dropLast(1) else n
    }

    private fun isPunctuation(c: Char): Boolean = when (Character.getType(c).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
        Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL,
        -> true
        else -> false
    }

    fun isCjk(c: Char): Boolean = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() && !isCjk(c)

    /**
     * Whether normalized [text] contains the normalized [term]. Latin words only match whole words, apart from common endings
     * ("shirt" matches "shirts" but not "sweatshirt", and "red" does not match "embroidered"); Chinese matches anywhere.
     */
    fun containsTerm(text: String, term: String): Boolean {
        if (term.isEmpty()) return false
        var from = 0
        while (true) {
            val start = text.indexOf(term, from)
            if (start < 0) return false
            val end = start + term.length
            val startsWord = start == 0 || !isWordChar(term.first()) || !isWordChar(text[start - 1])
            if (startsWord) {
                if (!isWordChar(term.last())) return true
                var stop = end
                while (stop < text.length && isWordChar(text[stop])) stop++
                if (text.substring(end, stop) in ENDINGS) return true
            }
            from = start + 1
        }
    }

    private val ENDINGS = setOf("", "s", "es", "d", "ed")

    /** Concepts in [normalized], for example "navy" → color:blue. Every dimension is tried, so free text works too. */
    fun expansions(normalized: String): List<String> {
        if (normalized.isEmpty()) return emptyList()
        val out = ArrayList<String>(4)
        for (group in synonymGroups) {
            if (group.keys.any { containsTerm(normalized, it) }) out += group.feature
        }
        if (YEAR_ROUND.any { containsTerm(normalized, it) }) {
            listOf("spring", "summer", "autumn", "winter").map { "season:$it" }.filterNot { it in out }.forEach { out += it }
        }
        return out
    }

    private class Group(val feature: String, val keys: List<String>)

    private fun group(feature: String, vararg keys: String) = Group(feature, keys.map { normalize(it) })

    private val YEAR_ROUND = listOf("all season", "year round", "四季", "全年")

    private val synonymGroups: List<Group> = listOf(
        group("season:spring", "spring", "春"),
        group("season:summer", "summer", "夏"),
        group("season:autumn", "autumn", "fall", "秋"),
        group("season:winter", "winter", "冬"),
        // Color families
        group("color:white", "white", "ivory", "off-white", "白", "象牙"),
        group("color:black", "black", "黑"),
        group("color:gray", "gray", "grey", "silver", "charcoal", "灰", "银"),
        group("color:beige", "beige", "khaki", "camel", "cream", "tan", "oatmeal", "sand", "米", "卡其", "驼", "杏", "燕麦"),
        group("color:brown", "brown", "coffee", "chocolate", "caramel", "棕", "咖啡", "咖色", "巧克力", "焦糖"),
        group("color:red", "red", "burgundy", "wine", "maroon", "红"),
        group("color:pink", "pink", "rose", "blush", "粉", "玫红"),
        group("color:orange", "orange", "coral", "peach", "橙", "橘"),
        group("color:yellow", "yellow", "mustard", "黄", "芥末"),
        group("color:green", "green", "olive", "mint", "sage", "绿", "橄榄", "薄荷"),
        group("color:blue", "blue", "navy", "denim", "indigo", "蓝", "藏青", "海军", "靛", "天青"),
        group("color:purple", "purple", "violet", "lavender", "lilac", "紫", "薰衣草", "香芋"),
        group("color:metal", "gold", "metallic", "金色", "银色", "金属"),
        // Kinds of garment
        group("cat:tshirt", "t-shirt", "tee", "t恤", "短袖衫", "体恤"),
        group("cat:shirt", "shirt", "blouse", "衬衫", "衬衣"),
        group("cat:hoodie", "hoodie", "sweatshirt", "hooded", "卫衣", "连帽衫"),
        group("cat:sweater", "sweater", "knit", "knitted", "knitwear", "cardigan", "pullover", "jumper", "毛衣", "针织", "开衫"),
        group(
            "cat:outerwear", "jacket", "coat", "trench", "down jacket", "blazer", "parka", "outerwear",
            "外套", "夹克", "大衣", "风衣", "羽绒", "西装", "西服", "冲锋衣",
        ),
        group("cat:trousers", "trousers", "pants", "jeans", "leggings", "sweatpants", "chinos", "裤"),
        group("cat:denim", "denim", "jeans", "牛仔", "丹宁"),
        group("cat:skirt", "skirt", "dress", "裙"),
        group("cat:shoes", "shoe", "footwear", "boot", "sneaker", "sandal", "heel", "loafer", "鞋", "靴"),
        group("cat:bag", "bag", "handbag", "tote", "backpack", "purse", "包袋", "手提包", "背包", "斜挎包", "单肩包", "钱包"),
        group("cat:hat", "hat", "cap", "beanie", "beret", "帽子", "棒球帽", "渔夫帽", "毛线帽", "贝雷帽"),
        // Materials
        group("mat:cotton", "cotton", "棉"),
        group("mat:linen", "linen", "麻"),
        group("mat:silk", "silk", "satin", "真丝", "桑蚕丝", "丝绸", "缎"),
        group("mat:wool", "wool", "cashmere", "羊毛", "羊绒", "毛呢"),
        group("mat:leather", "leather", "皮革", "真皮", "pu皮"),
        // Patterns
        group("pat:stripes", "stripe", "striped", "条纹"),
        group("pat:plaid", "plaid", "tartan", "checked", "houndstooth", "格纹", "格子", "千鸟格", "苏格兰格"),
        group("pat:print", "print", "floral", "印花", "碎花"),
        group("pat:solid", "solid", "plain", "纯色", "素色"),
        // Occasions
        group("occ:formal", "formal", "business", "office", "wedding", "interview", "正式", "商务", "婚礼", "面试"),
        group("occ:sport", "sport", "sporty", "gym", "running", "yoga", "workout", "运动", "健身", "跑步", "瑜伽"),
        group("occ:date", "date", "约会"),
        group("occ:home", "home", "loungewear", "pajama", "pyjama", "居家", "睡衣", "家居服"),
    )
}
