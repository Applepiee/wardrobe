package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.prompt.PromptResolver
import io.github.nix18.wardrobe.core.ai.prompt.PromptVariables
import io.github.nix18.wardrobe.core.ai.prompt.StyleGuide
import io.github.nix18.wardrobe.core.ai.prompt.TaxonomyContext
import io.github.nix18.wardrobe.core.ai.prompt.TemplateRenderer
import io.github.nix18.wardrobe.core.ai.prompt.WearerPrompts
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BuyTip
import io.github.nix18.wardrobe.core.model.ComparisonVerdict
import io.github.nix18.wardrobe.core.model.GarmentAnalysis
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.QueryInterpretation
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.Weather
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

/** 发送给模型的图片（已在应用层缩放、压缩） */
class ImagePayload(
    val bytes: ByteArray,
    val mimeType: String = "image/jpeg",
    val width: Int? = null,
    val height: Int? = null,
)

/** 参与比对的一件衣物：图片可选（无图时仅按文字比对） */
class CompareSubject(
    val image: ImagePayload?,
    val summary: String,
)

/** What an added photo of an item shows; [texture] describes the fabric when it is a close-up */
data class PhotoLook(val closeUp: Boolean, val texture: String)

data class ConnectionTestResult(val reply: String, val latencyMs: Long, val model: String?)

/**
 * 衣物相关的 AI 能力：识图打标、成对比对、搜索语句理解。
 * 只依赖 [AiProviderConfig] 与提示词模板，与具体协议无关。
 */
class GarmentAiService(
    private val httpClient: OkHttpClient,
    private val prompts: PromptResolver,
    private val logger: AiLogger = AiLogger.NONE,
    private val usage: UsageSink = UsageSink.NONE,
) {

    fun client(config: AiProviderConfig, feature: AiFeature = AiFeature.TEST): AiClient = AiClient(config, httpClient, logger, usage = usage, feature = feature)

    suspend fun analyze(
        config: AiProviderConfig,
        image: ImagePayload,
        context: TaxonomyContext,
        hint: String? = null,
    ): GarmentAnalysis {
        if (!config.supportsVision) {
            throw AiException(
                AiException.Kind.UNSUPPORTED,
                "“${config.name}” has image input turned off. Turn it on in the service settings, or choose a model that can read images under “Task assignment”",
            )
        }
        val template = prompts.resolve(config.effectiveFamily, AiTask.ANALYZE)
        val vars = PromptVariables.forAnalyze(context, hint)
        val request = ChatRequest(
            system = TemplateRenderer.render(template.system, vars),
            messages = listOf(
                ChatMessage.user(
                    ContentPart.Text(TemplateRenderer.render(template.user, vars) + "\n\n" + PARTS_CONTRACT),
                    ContentPart.Image(image.bytes, image.mimeType),
                ),
            ),
            jsonMode = true,
        )
        val parsed = AnalysisParser.parseAnalysis(completeJson(config, request, AiFeature.TAGGING), image.width, image.height)
        return parsed.copy(
            categories = parsed.categories.mapNotNull { matchOption(it, context.categories) }.distinct(),
            styles = resolveStyles(parsed.styles, parsed.tags[TagDimension.STYLE], context.styles),
            model = config.model,
        )
    }

    /** Tells whether [photo], added to an item that [whole] shows, is a close-up, and describes the fabric in it */
    suspend fun lookAtPhoto(config: AiProviderConfig, whole: ImagePayload, photo: ImagePayload, name: String): PhotoLook {
        if (!config.supportsVision) throw AiException(AiException.Kind.UNSUPPORTED, "“${config.name}” has image input turned off")
        val request = ChatRequest(
            system = "You look at photos of clothes for a wardrobe app. Output only one json object.",
            messages = listOf(
                ChatMessage.user(
                    ContentPart.Text("Photo A shows the item “$name”:"),
                    ContentPart.Image(whole.bytes, whole.mimeType),
                    ContentPart.Text("Photo B was added to the same item:"),
                    ContentPart.Image(photo.bytes, photo.mimeType),
                    ContentPart.Text(LOOK_REQUEST),
                ),
            ),
            jsonMode = true,
        )
        val json = completeJson(config, request, AiFeature.TAGGING)
        val closeUp = json.firstOf("close_up", "closeup").asBooleanOrNull()
            ?: throw AiException(AiException.Kind.PARSE, "The model didn't say what the photo shows")
        val texture = json["texture"].asStringOrNull().orEmpty().replace(Regex("\\s+"), " ").trim()
        return PhotoLook(closeUp, if (closeUp) texture.take(MAX_TEXTURE) else "")
    }

    /**
     * Describes a finished outfit, says when to wear it, rates it and names what would improve it, from the [wardrobe] first.
     * [pieces] adds what the picture doesn't show, such as the fabric; [brief] comes with an outfit of the app's own stylist.
     * [seasons] is when the outfit is worn, so that nothing is named that belongs to another season.
     * A service that can't see pictures gives no score: the names of the clothes don't tell how they look together.
     */
    suspend fun describeOutfit(
        config: AiProviderConfig,
        picture: ImagePayload,
        pieces: List<OutfitPiece>,
        wearer: BodyGender = BodyGender.NEUTRAL,
        wardrobe: List<ClosetStylistItem> = emptyList(),
        brief: StylistBrief? = null,
        seasons: Set<Season> = emptySet(),
    ): OutfitTags {
        val worn = pieces.mapNotNullTo(HashSet()) { it.key }
        // A tip for a winter outfit is no use when it is about something for the summer
        val closet = wardrobe.filter { it.id in worn || it.suits(seasons) }
        val spare = closet.filter { it.id !in worn && it.id !in brief?.leftOut.orEmpty() }
        val offered = OutfitInspirationStylist.selectCatalogForPrompt(spare, "").withIndex().associate { (i, item) -> "g${i + 1}" to item }
        val request = ChatRequest(
            system = "You are a stylist who sorts the outfits in someone's wardrobe app. Output only one json object.",
            messages = listOf(
                ChatMessage(
                    ChatMessage.Role.USER,
                    listOfNotNull(
                        ContentPart.Text("One outfit, worn by a model. Its pieces:\n" + pieces.withIndex().joinToString("\n") { (i, piece) -> "${i + 1}. ${piece.text}" }),
                        ContentPart.Image(picture.bytes, picture.mimeType).takeIf { config.supportsVision },
                        ContentPart.Text(if (config.supportsVision) ratedOutfitRequest(wearer, offered, briefLines(brief, pieces) + seasonLine(seasons)) else OUTFIT_REQUEST),
                    ),
                ),
            ),
            jsonMode = true,
        )
        val json = completeJson(config, request, AiFeature.TAGGING)
        fun words(key: String) = json[key].asStringList().map { it.trim().lowercase() }
        val occasions = words("occasions")
        val weather = words("weather")
        val tags = OutfitTags(
            title = json["title"].asStringOrNull().orEmpty().trim().trimEnd('.').take(60),
            description = json["description"].asStringOrNull().orEmpty().replace(Regex("\\s+"), " ").trim().take(400),
            occasions = Occasion.entries.map { it.key }.filter { it in occasions },
            weather = Weather.entries.map { it.key }.filter { it in weather },
            styles = json["styles"].asStringList().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(4),
            socks = socksIn(json["socks"].asStringOrNull()),
        ).let { if (config.supportsVision) it.ratedLike(ratingIn(json, wearer, pieces, closet, offered, brief)) else it }
        if (tags.description.isEmpty() && tags.occasions.isEmpty() && tags.weather.isEmpty()) {
            throw AiException(AiException.Kind.PARSE, "The model didn't describe the outfit")
        }
        return tags
    }

    /** The score with its reason and tips; tips without a score are worth nothing */
    private fun ratingIn(
        json: JsonObject,
        wearer: BodyGender,
        pieces: List<OutfitPiece>,
        wardrobe: List<ClosetStylistItem>,
        offered: Map<String, ClosetStylistItem>,
        brief: StylistBrief?,
    ): OutfitTags {
        // Some models write "82/100"
        val score = json["score"].asIntOrNull() ?: json["score"].asStringOrNull()?.let { Regex("\\d+").find(it) }?.value?.toIntOrNull() ?: return OutfitTags()
        fun JsonObject.line(key: String, max: Int) = this[key].asStringOrNull().orEmpty().replace(Regex("\\s+"), " ").trim().take(max)
        fun entries(key: String) = (json[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        fun JsonObject.replaced() = this["replaces"].asIntOrNull()?.let { pieces.getOrNull(it - 1)?.key }
        val worn = pieces.mapNotNullTo(HashSet()) { it.key }
        val (wornItems, spare) = wardrobe.partition { it.id in worn }
        val chosen = wornItems.filter { it.id in brief?.chosen.orEmpty() }

        /** A model that doesn't say how much better it gets has the benefit of the doubt */
        fun JsonObject.helps() = (this["score_with"].asIntOrNull() ?: Int.MAX_VALUE) >= score + MIN_GAIN && chosen.none { it.id == replaced() }

        /** The stylist had the whole wardrobe to choose from and shows other tops and bottoms as looks of their own, so only finishing touches are left to say */
        fun fits(item: ClosetStylistItem) = brief == null || item.id !in brief.leftOut && item.slot !in OutfitInspirationStylist.BASE_SLOTS &&
            chosen.none { OwnedClothes.sameKind(item.name, it) || item.slot == it.slot && item.slot != "ACCESSORY" }

        fun owned(item: ClosetStylistItem, tip: JsonObject) = BuyTip(item.name, tip.line("reason", 240), owned = item.id, replaces = tip.replaced()).takeIf { fits(item) }
        val wear = entries("wear").filter { it.helps() }.mapNotNull { tip -> offered[tip.line("id", 12)]?.let { owned(it, tip) } }
        val buy = entries("buy").filter { it.helps() }.mapNotNull { tip ->
            val title = tip.line("title", 80).trimEnd('.').ifEmpty { return@mapNotNull null }
            if (OwnedClothes.find(title, wornItems) != null) return@mapNotNull null
            val mine = OwnedClothes.find(title, spare)
            if (mine != null) owned(mine, tip)
            else BuyTip(title, tip.line("reason", 240), WearerPrompts.search(tip.line("search", 80).ifEmpty { title }, wearer), replaces = tip.replaced())
        }.distinctBy { it.title.lowercase() }
        val (have, need) = (wear + buy).partition { it.owned != null }
        return OutfitTags(
            score = score.coerceIn(0, 100),
            verdict = json.line("verdict", 300),
            buys = have.distinctBy { it.owned }.take(MAX_WEAR_TIPS) + need.take(MAX_BUY_TIPS),
        )
    }

    suspend fun compare(config: AiProviderConfig, a: CompareSubject, b: CompareSubject): ComparisonVerdict {
        val template = prompts.resolve(config.effectiveFamily, AiTask.COMPARE)
        val vars = PromptVariables.forCompare(a.summary, b.summary)
        val withImages = config.supportsVision && a.image != null && b.image != null
        val parts = buildList {
            add(ContentPart.Text(TemplateRenderer.render(template.user, vars)))
            if (withImages) {
                add(ContentPart.Text("Image A:"))
                add(ContentPart.Image(a.image!!.bytes, a.image.mimeType))
                add(ContentPart.Text("Image B:"))
                add(ContentPart.Image(b.image!!.bytes, b.image.mimeType))
            } else {
                add(ContentPart.Text("(No images are attached this time. Judge from the text only and lower the confidence accordingly.)"))
            }
        }
        val request = ChatRequest(
            system = TemplateRenderer.render(template.system, vars),
            messages = listOf(ChatMessage(ChatMessage.Role.USER, parts)),
            jsonMode = true,
        )
        val verdict = AnalysisParser.parseVerdict(completeJson(config, request, AiFeature.DUPLICATE_CHECK))
        // 纯文本比对的可信度上限
        return if (withImages) verdict else verdict.copy(confidence = verdict.confidence.coerceAtMost(0.6f))
    }

    suspend fun parseQuery(config: AiProviderConfig, query: String, context: TaxonomyContext): QueryInterpretation {
        val template = prompts.resolve(config.effectiveFamily, AiTask.PARSE_QUERY)
        val vars = PromptVariables.forQuery(query, context)
        val request = ChatRequest(
            system = TemplateRenderer.render(template.system, vars),
            messages = listOf(ChatMessage.user(TemplateRenderer.render(template.user, vars))),
            jsonMode = true,
        )
        val parsed = AnalysisParser.parseQuery(completeJson(config, request, AiFeature.SEARCH))
        return parsed.copy(
            category = matchOption(parsed.category, context.categories),
            styles = parsed.styles.flatMap { StyleGuide.match(it, context.styles) }.distinct(),
        )
    }

    /**
     * AI 穿搭灵感推荐：根据用户当前衣橱单品、场合/天气心愿以及必穿固定单品，推荐可直接勾选去 AI 试穿的搭配方案。
     * [seen] holds the looks of earlier rounds, the oldest first; they don't come back.
     * Empty when the model only came up with looks the user already knows, unless [repeatsAllowed].
     * [rated] teaches it the user's taste, the latest first; what was disliked never comes back.
     * Clothes that aren't worn in the season of [time] don't take part, unless they are pinned.
     */
    suspend fun recommendOutfits(
        config: AiProviderConfig,
        items: List<ClosetStylistItem>,
        wish: String,
        pinnedIds: List<String> = emptyList(),
        languageTag: String = "en",
        seen: List<List<String>> = emptyList(),
        repeatsAllowed: Boolean = false,
        rated: List<RatedLook> = emptyList(),
        count: Int = OutfitInspirationStylist.LOOKS_PER_ROUND,
        wearer: BodyGender = BodyGender.NEUTRAL,
        time: Time = Time(),
    ): List<AiOutfitProposal> {
        val inSeason = SeasonalCloset.of(items, time.seasons, pinnedIds)
        if (inSeason.isEmpty()) return emptyList()
        // In a new order each time: models favor what comes first
        val chosen = OutfitInspirationStylist.selectCatalogForPrompt(inSeason, wish, pinnedIds.toSet(), seenCounts = OutfitInspirationStylist.seenCounts(inSeason, seen)).shuffled()
        // Real ids are up to 80 characters long. Short ones save most of the tokens, and the model can't mistype them.
        val alias = chosen.withIndex().associate { (i, item) -> item.id to "g${i + 1}" }
        val realId = alias.entries.associate { (id, short) -> short to id }
        val catalog = chosen.map { it.copy(id = alias.getValue(it.id)) }
        // A look with something that is gone or not in this list can't come back anyway
        val known = seen.takeLast(OutfitInspirationStylist.MAX_SEEN).mapNotNull { look -> look.mapNotNull(alias::get).takeIf { it.isNotEmpty() && it.size == look.size } }
        val pinned = pinnedIds.mapNotNull(alias::get)
        val taste = rated.mapNotNull { look -> look.garmentIds.mapNotNull(alias::get).takeIf { it.size == look.garmentIds.size }?.let { look.copy(garmentIds = it) } }
        val request = ChatRequest(
            system = OutfitInspirationStylist.buildSystemPrompt(languageTag, count),
            messages = listOf(
                ChatMessage.user(
                    OutfitInspirationStylist.buildUserPrompt(
                        catalog = catalog,
                        wish = wish,
                        pinnedIds = pinned,
                        seen = known,
                        rated = taste,
                        looks = count,
                        wearer = wearer,
                        time = time,
                    ),
                ),
            ),
            jsonMode = true,
        )
        val json = completeJson(config, request, AiFeature.OUTFIT_IDEAS)
        val slots = catalog.associate { it.id to it.slot }
        val answer = OutfitInspirationStylist.withoutDisliked(OutfitInspirationStylist.parseProposals(json, realId.keys, count), taste)
        val looks = OutfitInspirationStylist.withPinned(answer, pinned)
        return OutfitInspirationStylist.newLooks(looks, known, slots::get)
            .ifEmpty { if (repeatsAllowed) looks else emptyList() }
            .map { look ->
                look.copy(
                    garmentIds = look.garmentIds.map(realId::getValue),
                    tuck = look.tuck.filterKeys { slots[it] == "TOP" }.mapKeys { realId.getValue(it.key) },
                )
            }
    }

    /**
     * Which of [looks] get clearly better with one of the [added] pieces; both name pieces of [items].
     * What the user disliked before isn't suggested, and neither is something for another season than the rest.
     */
    suspend fun improveOutfits(
        config: AiProviderConfig,
        items: List<ClosetStylistItem>,
        added: List<String>,
        looks: List<SavedLook>,
        rated: List<RatedLook> = emptyList(),
    ): List<OutfitImprovement> {
        val byId = items.associateBy { it.id }
        val new = added.mapNotNull(byId::get).take(OutfitImprover.MAX_NEW)
        val candidates = looks.filter { look -> look.garmentIds.isNotEmpty() && look.garmentIds.all { it in byId } }.take(OutfitImprover.MAX_LOOKS)
        if (new.isEmpty() || candidates.isEmpty()) return emptyList()
        val others = (candidates.flatMap { it.garmentIds }.distinct() - new.map { it.id }.toSet()).map(byId::getValue)
        val alias = new.withIndex().associate { (i, item) -> item.id to "n${i + 1}" } + others.withIndex().associate { (i, item) -> item.id to "p${i + 1}" }
        val realId = alias.entries.associate { (id, short) -> short to id }
        fun short(list: List<ClosetStylistItem>) = list.map { it.copy(id = alias.getValue(it.id)) }
        val asked = candidates.mapIndexed { i, look -> look.copy(id = "o${i + 1}", garmentIds = look.garmentIds.map(alias::getValue)) }
        val taste = rated.mapNotNull { look -> look.garmentIds.mapNotNull(alias::get).takeIf { it.size == look.garmentIds.size }?.let { look.copy(garmentIds = it) } }
        val request = ChatRequest(
            system = OutfitImprover.SYSTEM_PROMPT,
            messages = listOf(
                ChatMessage.user(OutfitImprover.buildUserPrompt(short(new), short(others), asked, OutfitTaste.promptBlock(taste, short(new + others), ""))),
            ),
            jsonMode = true,
        )
        val answer = OutfitImprover.parse(completeJson(config, request, AiFeature.OUTFIT_IDEAS), asked, short(new).mapTo(HashSet()) { it.id }) { byId[realId[it]]?.slot }
        val disliked = rated.filter { !it.liked }.map { it.garmentIds.toSet() }
        fun seasonsOf(ids: List<String>) = ids.mapNotNull(byId::get).sharedSeasons()
        val before = candidates.associate { it.id to seasonsOf(it.garmentIds) }
        return answer.map { found ->
            OutfitImprovement(
                outfitId = candidates[asked.indexOfFirst { it.id == found.outfitId }].id,
                garmentIds = found.garmentIds.map(realId::getValue),
                added = found.added.map(realId::getValue),
                reason = found.reason,
            )
        }.filter { it.garmentIds.toSet() !in disliked && (before[it.outfitId].isNullOrEmpty() || seasonsOf(it.garmentIds).isNotEmpty()) }
    }

    /** Types of clothing worth buying for the [wearer] that go with what is in the closet; [avoid] lists earlier suggestions */
    suspend fun suggestPurchases(
        config: AiProviderConfig,
        items: List<ClosetStylistItem>,
        wish: String = "",
        avoid: List<String> = emptyList(),
        wearer: BodyGender = BodyGender.NEUTRAL,
        season: Season? = null,
    ): List<ShoppingSuggestion> {
        if (items.isEmpty()) return emptyList()
        val catalog = OutfitInspirationStylist.selectCatalogForPrompt(items, wish, limit = ShoppingStylist.MAX_CATALOG_ITEMS)
        val request = ChatRequest(
            system = ShoppingStylist.SYSTEM_PROMPT,
            messages = listOf(ChatMessage.user(ShoppingStylist.buildUserPrompt(catalog, wish, avoid, wearer, season))),
            jsonMode = true,
        )
        return ShoppingStylist.parse(completeJson(config, request, AiFeature.SHOPPING), catalog.mapTo(HashSet()) { it.id }, wearer)
    }

    /** Translates short wardrobe texts into English; the result has the same size and order, with null where the reply lacks one */
    suspend fun translateToEnglish(config: AiProviderConfig, texts: List<String>): List<String?> {
        if (texts.isEmpty()) return emptyList()
        val input = buildJsonObject { texts.forEachIndexed { i, text -> put("t$i", text) } }
        val request = ChatRequest(
            system = "You translate the texts of a wardrobe app into natural, concise English, the way a clothing shop would write them. " +
                "Keep brand names, sizes and numbers. Output only one json object with exactly the same keys and the translated texts as values.",
            messages = listOf(ChatMessage.user("Translate the values of this json object into English:\n$input")),
            jsonMode = true,
        )
        val reply = completeJson(config, request, AiFeature.TRANSLATION)
        return texts.indices.map { i -> reply["t$i"].asStringOrNull()?.trim()?.ifEmpty { null } }
    }

    /** 连通性测试：发送一句极短的文本 */
    suspend fun testConnection(config: AiProviderConfig): ConnectionTestResult {
        val result = client(config).chat(
            ChatRequest(
                system = null,
                messages = listOf(ChatMessage.user("Reply with just these two letters: OK")),
                jsonMode = false,
                maxTokens = config.maxTokens,
            ),
        )
        return ConnectionTestResult(
            reply = result.text.ifBlank { result.reasoning.orEmpty() }.trim().take(200),
            latencyMs = result.latencyMs,
            model = result.model,
        )
    }

    /**
     * 请求并提取 JSON；若第一次输出无法解析，追加一轮“只输出 JSON”的纠正请求。
     */
    private suspend fun completeJson(config: AiProviderConfig, request: ChatRequest, feature: AiFeature): JsonObject {
        val client = client(config, feature)
        val first = client.chat(request)
        JsonExtractor.extractObject(first.text)?.let { return it }
        JsonExtractor.extractObject(first.reasoning)?.let { return it }

        logger.log("The first reply was not JSON, asking again")
        val correction = "The reply above is not valid JSON. Follow the instructions and output exactly one JSON object and nothing else."
        val retryMessages = if (first.text.isNotBlank()) {
            request.messages + ChatMessage.assistant(first.text.take(4000)) + ChatMessage.user(correction)
        } else {
            request.messages.dropLast(1) +
                request.messages.last().let { it.copy(parts = it.parts + ContentPart.Text(correction)) }
        }
        val second = client.chat(request.copy(messages = retryMessages))
        return JsonExtractor.extractObject(second.text)
            ?: JsonExtractor.extractObject(second.reasoning)
            ?: throw AiException(
                AiException.Kind.PARSE,
                "The model didn't return valid JSON: ${second.text.take(120)}",
                responseBody = second.text.take(2000),
            )
    }

    companion object {
        private const val MAX_TEXTURE = 400

        private val OUTFIT_REQUEST = """Describe the outfit, not the person, the pose or the background. Answer in English.
- title: 2 to 5 words that tell this outfit from others in the same wardrobe, for example "Navy blazer with white jeans".
- description: 1 or 2 sentences, at most 40 words: the pieces, their colours and the overall look.
- occasions: every one it really suits, usually 1 to 3, from: ${Occasion.entries.joinToString("; ") { "${it.key} (${it.meaning})" }}
- weather: every one it is comfortable in without adding or taking off a piece, usually 1 or 2, from: ${Weather.entries.joinToString("; ") { "${it.key} (${it.meaning})" }}. Judge by layers, fabric thickness, sleeve and leg length, and shoes.
- styles: 1 to 3 style words, for example "minimalist".
- socks: which socks to wear with it: the colour first, then the length (no-show, ankle, crew or knee-high), at most 5 words and without the word socks. When socks are among the pieces, describe those; "none" for open shoes.
Use only the listed words for occasions and weather.
Return json: {"title": "...", "description": "...", "occasions": ["..."], "weather": ["..."], "styles": ["..."], "socks": "..."}"""

        /** What the rating has to know about an outfit of the app's own stylist */
        private fun briefLines(brief: StylistBrief?, pieces: List<OutfitPiece>): String {
            if (brief == null) return ""
            val chosen = pieces.withIndex().filter { it.value.key in brief.chosen }.joinToString(" and ") { "piece ${it.index + 1}" }
            return buildString {
                append("A stylist put this outfit together from the wardrobe below")
                if (brief.wish.isNotBlank()) append(", for: ${brief.wish.trim()}")
                append(".")
                if (brief.reason.isNotBlank()) append(" The idea behind it: ${brief.reason.trim()}")
                append(" Judge how well it does that. The user gets outfits with other tops, bottoms and dresses separately, so under wear name only a finishing touch the stylist overlooked: shoes, a belt, a layer or an accessory.")
                if (chosen.isNotEmpty()) append(" The user asked for an outfit around $chosen: never replace that.")
                append("\n")
            }
        }

        private fun seasonLine(seasons: Set<Season>): String =
            if (seasons.isEmpty() || seasons.size == Season.entries.size) "" else "It is worn in ${seasons.joinToString(" and ") { it.key }}. Everything you name under wear and buy has to suit that too.\n"

        /** Without steps to hold on to, models give nearly everything an 85 */
        private fun ratedOutfitRequest(wearer: BodyGender, offered: Map<String, ClosetStylistItem>, brief: String): String = OUTFIT_REQUEST.substringBefore("Return json:") + """
Then rate the outfit as it looks in the picture, like an honest and critical stylist:
$brief- verdict: 1 or 2 sentences, at most 35 words: what works, and what keeps the score down.
- score: a whole number from 0 to 100. 90 and more: outstanding, rare. 75 to 89: works really well. 60 to 74: fine, but plain or with one weak spot. 40 to 59: something clearly clashes or doesn't fit. Below 40: doesn't work. Use the whole range; most everyday outfits land between 50 and 85. In a good outfit ${OutfitStandard.TEXT}. The person, the pose, the background and drawing mistakes in the picture don't count.
- wear: up to 2 pieces from the wardrobe below that would fix a weakness you see in the picture, the best first. That something else would also go with it is no reason: name a piece only when the outfit gets clearly better, and leave the list empty otherwise, which is a good and common answer. Look here before you think of buying. For each the id from the list; the number of the piece it replaces, or 0 when it is added; score_with, the score the whole outfit would get with it, on the same scale and judged just as critically; and a reason of at most 25 words that says what it changes here.
- buy: up to 3 things to buy that would lift this very outfit and that the wardrobe doesn't have, the most useful first; an empty list when nothing would clearly improve it. Before you name something, look for the same kind of thing in a similar colour in the wardrobe; when it is there, it belongs under wear. The pieces of the outfit are worn even when the picture hides them, such as a belt under a shirt, so never name them again. For each a title with colour and material; the number of the piece it replaces, or 0; score_with, as above; a reason of at most 25 words; and the words to search for in a shop. Types of clothing, shoes or accessories only, no brands, shops or prices. ${WearerPrompts.shopping(wearer)}
The wardrobe, without what is worn here:
${if (offered.isEmpty()) "(nothing else)" else offered.entries.joinToString("\n") { (id, item) -> "$id: ${lineOf(item)}" }}
Return json: {"title": "...", "description": "...", "occasions": ["..."], "weather": ["..."], "styles": ["..."], "socks": "...", "verdict": "...", "score": 0, "wear": [{"id": "g1", "replaces": 0, "score_with": 0, "reason": "..."}], "buy": [{"title": "...", "replaces": 0, "score_with": 0, "reason": "...", "search": "..."}]}"""

        /** What tells two belts apart, and no more: the whole wardrobe goes along with every new outfit */
        private fun lineOf(item: ClosetStylistItem): String {
            val facts = (item.categories + item.colors + item.materials).distinct().filter { !item.name.contains(it, ignoreCase = true) }
            return item.name.ifBlank { "Unnamed item" } + if (facts.isEmpty()) "" else facts.joinToString(", ", " (", ")")
        }

        private const val MAX_WEAR_TIPS = 2
        private const val MAX_BUY_TIPS = 3

        /** With fewer points than this to win, another piece is a matter of taste and not a tip */
        private const val MIN_GAIN = 6

        private const val LOOK_REQUEST = """What is photo B?
- close_up: true when B was taken from nearby to show the fabric, texture, print or a small detail, so that most of the item is outside the picture. false when B shows the whole item or most of it, for example its back, or somebody wearing it.
- texture: only when close_up is true, one or two English sentences (at most 45 words) that let an artist draw this fabric without seeing it: weave or knit, surface (smooth, ribbed, brushed, fuzzy...), thickness, sheen, how fine the pattern is compared with the item, and visible stitching or hardware. Describe what you see; don't guess the fibre and don't name colours. Otherwise an empty string.
Return json: {"close_up": true, "texture": "..."}"""

        /** 数据契约也附在自定义旧模板后，避免“同类仅一件”继续丢失叠穿。 */
        private const val PARTS_CONTRACT = """Final parts contract (takes precedence over any earlier one-per-type rule):
For a full-body outfit photo, list EVERY independently wearable visible item in parts, including layered tops, outerwear, skirts/underskirts when visibly separate, socks/leg warmers, shoes and bags. Several entries may share garment_type. One pair of socks/shoes is one item. A decorative trim or sewn-on panel is part of its garment, not another garment.
Each entry needs garment_type, a distinct English name, bbox and description. Also return tags for THAT item only (colour, material, details etc.; never copy the main garment's attributes onto accessories), and wearing:{side,quantity,position,coverage}. side is anatomical LEFT/RIGHT/BOTH/CENTER/UNKNOWN; account for the source viewpoint and mirror evidence, use UNKNOWN when uncertain. quantity counts physical pieces (a pair of socks=2). position and coverage describe visible wearing position and sock/boot height in English; do not invent invisible geometry. Hair accessories supply only the objects, never the reference person's hair or hairstyle. Order overlapping garments from inner to outer. Describe actual visible colour blocks, fastening/opening, collars/cuffs, lengths, skirt tier count and contrasting hem, sock/boot heights, and asymmetric placement in the source image. Do not turn partial visibility into a plain generic garment or invent hidden construction. If only one product is presented and other items are incidental styling, list only the product.
"""

        /**
         * 识图结果中的风格：对应到用户的风格，并与模型自己在 tags.style 中的判断保持一致。
         * 模型有时会从用户列表里硬凑一个（例如前卫设计的衣服被选成“复古”），与 tags.style 不符的选择会被去掉；
         * tags.style 中能对应到用户风格的词则补上。tags.style 为空（如自定义的旧模板）时只做名称对应。
         */
        fun resolveStyles(picked: List<String>, judged: List<String>, userStyles: List<String>): List<String> {
            val chosen = picked.flatMap { StyleGuide.match(it, userStyles) }.distinct()
            if (judged.isEmpty()) return chosen.take(MAX_STYLES)
            val supported = judged.flatMap { StyleGuide.match(it, userStyles) }.distinct()
            return (chosen.filter { it in supported } + supported).distinct().take(MAX_STYLES)
        }

        private const val MAX_STYLES = 3

        /** 把模型给出的名称匹配到用户的选项（完全相同 > 忽略大小写 > 互相包含） */
        fun matchOption(value: String?, options: List<String>): String? {
            val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            options.firstOrNull { it == v }?.let { return it }
            options.firstOrNull { it.equals(v, ignoreCase = true) }?.let { return it }
            return options
                .filter { it.isNotBlank() && (v.contains(it, ignoreCase = true) || it.contains(v, ignoreCase = true)) }
                .maxByOrNull { it.length }
        }
    }
}
