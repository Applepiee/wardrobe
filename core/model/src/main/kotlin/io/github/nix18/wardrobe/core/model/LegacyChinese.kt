package io.github.nix18.wardrobe.core.model

/**
 * English names for the Chinese vocabulary of earlier versions.
 *
 * The app used to store tags and built-in categories in Chinese. Data from those versions (backups, synced devices)
 * is converted while reading, so it shows, searches and matches in English. Text the user wrote is left alone.
 */
object LegacyChinese {

    private val tagLabels = mapOf(
        "品类" to "category", "颜色" to "color", "图案" to "pattern", "材质" to "material", "风格" to "style", "季节" to "season",
        "场合" to "occasion", "版型" to "fit", "衣长" to "length", "领型" to "neckline", "袖长" to "sleeve", "厚度" to "thickness",
        "细节" to "details", "品牌" to "brand", "关键词" to "keywords",
    )

    /** Words whose translation depends on the dimension */
    private val byDimension: Map<TagDimension, Map<String, String>> = mapOf(
        TagDimension.MATERIAL to mapOf("牛仔" to "denim", "针织" to "knit", "羽绒" to "down"),
        TagDimension.OCCASION to mapOf("运动" to "sport", "通勤" to "work", "商务" to "business"),
        TagDimension.LENGTH to mapOf("常规" to "regular", "短款" to "cropped", "中长款" to "mid-length", "长款" to "long", "中长" to "mid-length"),
        TagDimension.PATTERN to mapOf("字母" to "lettering"),
        TagDimension.CATEGORY to mapOf("背心" to "tank top"),
    )

    private val words: Map<String, String> = mapOf(
        // Kinds of garment
        "T恤" to "T-shirt", "t恤" to "T-shirt", "衬衫" to "shirt", "衬衣" to "shirt", "卫衣" to "sweatshirt", "连帽卫衣" to "hoodie", "毛衣" to "sweater",
        "针织衫" to "knit top", "针织开衫" to "cardigan", "开衫" to "cardigan", "背心" to "vest", "马甲" to "vest", "吊带" to "camisole", "吊带背心" to "camisole",
        "夹克" to "jacket", "外套" to "jacket", "西装" to "blazer", "西装外套" to "blazer", "风衣" to "trench coat", "大衣" to "coat", "羽绒服" to "down jacket",
        "棉服" to "padded jacket", "皮衣" to "leather jacket", "牛仔外套" to "denim jacket", "冲锋衣" to "shell jacket", "上衣" to "top", "裤子" to "trousers",
        "牛仔裤" to "jeans", "休闲裤" to "casual trousers", "运动裤" to "sweatpants", "西裤" to "dress trousers", "工装裤" to "cargo trousers", "阔腿裤" to "wide-leg trousers",
        "打底裤" to "leggings", "短裤" to "shorts", "半身裙" to "skirt", "短裙" to "mini skirt", "百褶裙" to "pleated skirt", "连衣裙" to "dress", "吊带裙" to "slip dress",
        "运动鞋" to "sneakers", "帆布鞋" to "canvas shoes", "板鞋" to "sneakers", "皮鞋" to "leather shoes", "乐福鞋" to "loafers", "高跟鞋" to "heels", "靴子" to "boots",
        "短靴" to "ankle boots", "长靴" to "knee-high boots", "凉鞋" to "sandals", "拖鞋" to "slippers", "鞋" to "shoes", "包" to "bag", "手提包" to "handbag", "单肩包" to "shoulder bag",
        "斜挎包" to "crossbody bag", "双肩包" to "backpack", "背包" to "backpack", "托特包" to "tote bag", "帽子" to "hat", "棒球帽" to "baseball cap", "渔夫帽" to "bucket hat",
        "针织帽" to "beanie", "贝雷帽" to "beret", "围巾" to "scarf", "腰带" to "belt", "皮带" to "belt", "袜子" to "socks", "腿套" to "leg warmers", "项链" to "necklace",
        "耳环" to "earrings", "手链" to "bracelet", "发箍" to "headband", "发夹" to "hair clip", "发圈" to "hair tie", "配饰" to "accessory",
        // Colors
        "白色" to "white", "米白色" to "off-white", "乳白色" to "ivory", "奶白色" to "ivory", "黑色" to "black", "灰色" to "gray", "银色" to "silver", "米色" to "beige", "杏色" to "beige",
        "卡其色" to "khaki", "驼色" to "camel", "棕色" to "brown", "咖啡色" to "coffee brown", "咖色" to "coffee brown", "巧克力色" to "chocolate brown", "焦糖色" to "caramel",
        "红色" to "red", "酒红色" to "burgundy", "粉色" to "pink", "玫红色" to "hot pink", "橙色" to "orange", "橘色" to "orange", "黄色" to "yellow", "绿色" to "green",
        "军绿色" to "army green", "橄榄绿" to "olive green", "薄荷绿" to "mint green", "墨绿色" to "dark green", "蓝色" to "blue", "天蓝色" to "sky blue", "藏青色" to "navy", "藏青" to "navy",
        "宝蓝色" to "royal blue", "紫色" to "purple", "金色" to "gold", "牛仔蓝" to "denim blue", "多色" to "multicolor", "彩色" to "multicolor",
        // Patterns, materials
        "纯色" to "solid", "条纹" to "stripes", "格纹" to "plaid", "格子" to "plaid", "印花" to "print", "波点" to "polka dots", "拼色" to "color block", "撞色" to "color block",
        "字母" to "lettering", "刺绣" to "embroidery", "迷彩" to "camouflage", "碎花" to "small floral", "花卉" to "floral", "卡通" to "cartoon", "动物纹" to "animal print", "豹纹" to "leopard print",
        "渐变" to "gradient", "提花" to "jacquard", "图案" to "graphic",
        "棉" to "cotton", "纯棉" to "cotton", "麻" to "linen", "亚麻" to "linen", "棉麻" to "cotton-linen", "真丝" to "silk", "丝绸" to "silk", "缎面" to "satin", "羊毛" to "wool", "羊绒" to "cashmere",
        "毛呢" to "wool blend", "牛仔布" to "denim", "皮革" to "leather", "真皮" to "leather", "人造革" to "faux leather", "PU" to "faux leather", "麂皮" to "suede", "雪纺" to "chiffon", "涤纶" to "polyester",
        "聚酯纤维" to "polyester", "锦纶" to "nylon", "尼龙" to "nylon", "氨纶" to "elastane", "灯芯绒" to "corduroy", "羽绒" to "down", "摇粒绒" to "fleece", "抓绒" to "fleece", "天鹅绒" to "velvet",
        "丝绒" to "velvet", "蕾丝" to "lace", "网纱" to "mesh", "帆布" to "canvas", "莫代尔" to "modal", "毛绒" to "plush", "金属" to "metal", "橡胶" to "rubber", "混纺" to "blend",
        // Styles, seasons, occasions
        "休闲" to "casual", "通勤" to "workwear", "简约" to "minimalist", "极简" to "minimalist", "运动" to "sporty", "街头" to "streetwear", "潮流" to "streetwear", "复古" to "vintage", "前卫" to "avant-garde",
        "优雅" to "elegant", "甜美" to "sweet", "可爱" to "cute", "学院" to "preppy", "商务" to "business", "中性" to "gender-neutral", "日系" to "Japanese-inspired", "韩系" to "Korean-inspired",
        "法式" to "French-inspired", "工装" to "utility", "机能" to "techwear", "暗黑" to "dark", "户外" to "outdoor", "度假" to "vacation", "朋克" to "punk", "嘻哈" to "hip-hop", "百搭" to "versatile",
        "春" to "spring", "夏" to "summer", "秋" to "autumn", "冬" to "winter", "春季" to "spring", "夏季" to "summer", "秋季" to "autumn", "冬季" to "winter", "四季" to "all seasons",
        "日常" to "everyday", "约会" to "date", "正式" to "formal", "居家" to "home", "聚会" to "party", "派对" to "party", "旅行" to "travel", "职场" to "work", "上学" to "school",
        // Fit, necklines, sleeves, details
        "修身" to "slim", "常规" to "regular", "宽松" to "loose", "直筒" to "straight", "紧身" to "tight", "合身" to "fitted", "高腰" to "high-waisted",
        "短款" to "cropped", "中长款" to "mid-length", "长款" to "long", "及膝" to "knee-length", "九分" to "ankle-length", "七分" to "three-quarter",
        "圆领" to "crew neck", "V领" to "V-neck", "翻领" to "lapel collar", "立领" to "stand collar", "高领" to "turtleneck", "半高领" to "mock neck", "连帽" to "hooded", "一字领" to "off-shoulder", "方领" to "square neck",
        "无领" to "collarless", "Polo领" to "polo collar", "POLO领" to "polo collar", "衬衫领" to "shirt collar", "西装领" to "notched lapel",
        "无袖" to "sleeveless", "短袖" to "short sleeve", "五分袖" to "elbow-length sleeve", "七分袖" to "three-quarter sleeve", "长袖" to "long sleeve", "泡泡袖" to "puff sleeve",
        "轻薄" to "light", "适中" to "medium", "厚实" to "thick", "加绒" to "fleece-lined",
        "口袋" to "pockets", "纽扣" to "buttons", "单排扣" to "single-breasted", "双排扣" to "double-breasted", "拉链" to "zip", "抽绳" to "drawstring", "褶皱" to "pleats", "破洞" to "ripped", "系带" to "ties",
        "蝴蝶结" to "bow", "荷叶边" to "ruffles", "流苏" to "fringe", "铆钉" to "studs", "开衩" to "slit", "罗纹" to "ribbed", "水洗" to "washed", "磨毛" to "brushed", "松紧腰" to "elastic waist",
        "基础款" to "basic", "无" to "none",
    )

    private val shades = listOf("浅" to "light ", "深" to "dark ", "暗" to "dark ", "亮" to "bright ", "淡" to "pale ")

    fun dimensionKey(label: String): String? = tagLabels[label.trim()]

    /** English for one stored tag value; unknown words are returned unchanged */
    fun tag(dimension: TagDimension?, value: String): String {
        val v = value.trim()
        if (!v.hasChinese()) return value
        dimension?.let { byDimension[it]?.get(v) }?.let { return it }
        words[v]?.let { return it }
        if (dimension == TagDimension.COLOR) {
            words[v + "色"]?.let { return it }
            shades.firstOrNull { v.startsWith(it.first) }?.let { (prefix, shade) ->
                val base = v.removePrefix(prefix)
                (words[base] ?: words[base + "色"])?.let { return shade + it }
            }
        }
        return value
    }

    fun tags(tags: GarmentTags): GarmentTags {
        if (tags.values.values.none { list -> list.any { it.hasChinese() } }) return tags
        return tags.copy(values = tags.values.mapValues { (key, list) -> list.map { tag(TagDimension.fromKey(key), it) }.distinct() })
    }

    fun tryOn(spec: TryOnSpec): TryOnSpec =
        if (spec.detected.isEmpty()) spec else spec.copy(detected = spec.detected.map { it.copy(tags = tags(it.tags)) })

    /** Built-in categories, styles and locations that still have their original Chinese name */
    fun taxonomyName(id: String, name: String): String =
        if (taxonomy[id] == name) DefaultTaxonomy.englishName(id) ?: name else name

    /** Built-in categories, and the Chinese name each one had */
    val categoryIds: Set<String> get() = taxonomy.keys.filter { it.startsWith("cat-") && it != "cat-unclassified" }.toSet()

    fun originalName(id: String): String? = taxonomy[id]

    private val taxonomy = mapOf(
        "cat-top" to "上衣", "cat-shirt" to "衬衫", "cat-knit" to "针织毛衣", "cat-hoodie" to "卫衣", "cat-outer" to "外套", "cat-pants" to "裤装", "cat-shorts" to "短裤",
        "cat-skirt" to "半身裙", "cat-dress" to "连衣裙", "cat-shoes" to "鞋履", "cat-hat" to "帽子", "cat-bag" to "包袋", "cat-accessory" to "配饰", "cat-home" to "内衣家居",
        "cat-headband" to "发箍", "cat-hairclip" to "发夹", "cat-hairtie" to "发圈", "cat-hair" to "发饰", "cat-socks" to "袜子", "cat-legwarmers" to "腿套", "cat-necklace" to "项链",
        "cat-earrings" to "耳饰", "cat-bracelet" to "手饰", "cat-belt" to "腰带", "cat-scarf" to "围巾", "cat-unclassified" to "未分类",
        "style-avantgarde" to "前卫", "style-dark" to "暗黑", "style-techwear" to "机能", "style-neutral" to "中性", "style-japanese" to "日系", "style-french" to "法式",
        "style-casual" to "休闲", "style-commute" to "通勤", "style-minimal" to "简约", "style-sport" to "运动", "style-street" to "街头", "style-vintage" to "复古", "style-elegant" to "优雅",
        "style-sweet" to "甜美", "style-preppy" to "学院", "style-business" to "商务", "style-outdoor" to "户外", "style-vacation" to "度假",
        "loc-wardrobe-hang" to "衣柜·挂衣区", "loc-wardrobe-drawer" to "衣柜·抽屉", "loc-shoe-cabinet" to "鞋柜", "loc-storage-box" to "收纳箱", "loc-off-season" to "换季收纳",
    )
}

/** True when the text contains Chinese characters */
fun String.hasChinese(): Boolean = any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
