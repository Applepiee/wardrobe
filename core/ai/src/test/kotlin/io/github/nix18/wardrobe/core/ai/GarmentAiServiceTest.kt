package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.prompt.DefaultPrompts
import io.github.nix18.wardrobe.core.ai.prompt.PromptOverrides
import io.github.nix18.wardrobe.core.ai.prompt.PromptResolver
import io.github.nix18.wardrobe.core.ai.prompt.PromptVariables
import io.github.nix18.wardrobe.core.ai.prompt.StyleGuide
import io.github.nix18.wardrobe.core.ai.prompt.TaxonomyContext
import io.github.nix18.wardrobe.core.ai.prompt.TemplateRenderer
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BuyTip
import io.github.nix18.wardrobe.core.model.ModelFamily
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.PromptTemplate
import io.github.nix18.wardrobe.core.model.TagDimension
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GarmentAiServiceTest {

    private lateinit var server: MockWebServer
    private val context = TaxonomyContext(categories = listOf("上衣", "外套", "裤装"), styles = listOf("休闲", "通勤"))
    private val image = ImagePayload(byteArrayOf(9, 9, 9), width = 1000, height = 1000)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun config(model: String = "qwen-vl-max", vision: Boolean = true) = AiProviderConfig(
        id = "p",
        name = "Test",
        apiFormat = ApiFormat.CHAT_COMPLETIONS,
        baseUrl = server.url("/v1").toString(),
        apiKey = "k",
        model = model,
        supportsVision = vision,
    )

    /** 构造一个 Chat Completions 响应，content 为给定文本 */
    private fun reply(content: String): MockResponse {
        val body = buildJsonObject {
            put("choices", buildJsonArray {
                add(buildJsonObject { putJsonObject("message") { put("content", content) } })
            })
        }
        return MockResponse.Builder().code(200).body(body.toString()).build()
    }

    private fun service(overrides: PromptOverrides = PromptOverrides.NONE) =
        GarmentAiService(OkHttpClient(), PromptResolver(overrides))

    @Test
    fun lookAtPhoto_tellsCloseUpsFromOtherPhotos() = runTest {
        server.enqueue(reply("""{"close_up": true, "texture": "  Fine\n herringbone, brushed. "}"""))
        assertEquals(PhotoLook(true, "Fine herringbone, brushed."), service().lookAtPhoto(config(), image, image, "Coat"))
        val sent = server.takeRequest().body!!.utf8()
        assertTrue("Photo A shows the item “Coat”" in sent)
        assertEquals(2, Regex("data:image/").findAll(sent).count())

        server.enqueue(reply("""{"close_up": false, "texture": "the back of a coat"}"""))
        assertEquals(PhotoLook(false, ""), service().lookAtPhoto(config(), image, image, "Coat"))

        assertFailsWith<AiException> { service().lookAtPhoto(config(vision = false), image, image, "Coat") }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun describeOutfit_keepsOnlyKnownOccasionsAndWeather() = runTest {
        server.enqueue(reply("""{"title": "Camel coat over cream knit.", "description": "A long\n camel coat.", "occasions": ["Formal", "work", "opera"], "weather": "cold", "styles": ["classic", "classic"]}"""))
        val tags = service().describeOutfit(config(), image, listOf(OutfitPiece("Camel coat; material: wool"), OutfitPiece("Cream knit")))
        assertEquals(OutfitTags("Camel coat over cream knit", "A long camel coat.", listOf("work", "formal"), listOf("cold"), listOf("classic")), tags)
        val sent = server.takeRequest().body!!.utf8()
        assertTrue("1. Camel coat; material: wool" in sent)
        assertTrue("vacation (holiday, beach, sightseeing)" in sent && "hot (25" in sent)
        assertEquals(1, Regex("data:image/").findAll(sent).count())

        // A service that can't see pictures works from the names of the pieces
        server.enqueue(reply("""{"title": "Coat", "occasions": ["work"]}"""))
        assertEquals(listOf("work"), service().describeOutfit(config(vision = false), image, coat).occasions)
        server.takeRequest().body!!.utf8().let { assertTrue("data:image/" !in it && "rate the outfit" !in it) }

        server.enqueue(reply("""{"title": "Coat"}"""))
        assertFailsWith<AiException> { service().describeOutfit(config(), image, coat) }
    }

    private val coat = listOf(OutfitPiece("Coat"))

    @Test
    fun describeOutfit_looksInTheWardrobeBeforeTheShops() = runTest {
        fun item(id: String, name: String, category: String, color: String) = ClosetStylistItem(id, name, "ACCESSORY", listOf(category), listOf(color), materials = listOf("Leather"))
        val wardrobe = listOf(
            item("coat", "Coat", "Outerwear", "Black"), item("worn", "Brown belt", "Belts", "Brown"),
            item("black", "Black belt", "Belts", "Black"), item("bag", "Weekender", "Bags", "Tan"),
        )
        server.enqueue(
            reply(
                """{"title": "Coat", "description": "A coat.", "score": 70,
                "wear": [{"id": "g2", "replaces": 0, "reason": "Adds warmth"}, {"id": "g9"}],
                "buy": [{"title": "Black leather belt", "replaces": 2, "reason": "Sharper"}, {"title": "Brown leather belt"}, {"title": "Leather gloves", "replaces": 7}]}""",
            ),
        )
        val tags = service().describeOutfit(config(), image, listOf(OutfitPiece("Coat", "coat"), OutfitPiece("Brown belt", "worn")), BodyGender.MALE, wardrobe)
        // The belt the user has isn't sent to a shop, and the one that is worn already isn't mentioned again
        assertEquals(
            listOf(
                BuyTip("Weekender", "Adds warmth", owned = "bag"),
                BuyTip("Black belt", "Sharper", owned = "black", replaces = "worn"),
                BuyTip("Leather gloves", search = "men's Leather gloves"),
            ),
            tags.buys,
        )
        val sent = server.takeRequest().body!!.utf8()
        assertTrue("g1: Black belt (Belts, Leather)" in sent && "g2: Weekender (Bags, Tan, Leather)" in sent && "g3:" !in sent, sent)
    }

    @Test
    fun describeOutfit_agreesWithTheStylistWhoMadeIt() = runTest {
        val wardrobe = listOf(
            ClosetStylistItem("shirt", "White shirt", "TOP"), ClosetStylistItem("jeans", "Jeans", "BOTTOM"), ClosetStylistItem("sneakers", "Sneakers", "SHOES"),
            ClosetStylistItem("tee", "Tee", "TOP"), ClosetStylistItem("boots", "Boots", "SHOES"), ClosetStylistItem("watch", "Watch", "ACCESSORY"), ClosetStylistItem("belt", "Tan belt", "ACCESSORY"),
        )
        val pieces = listOf(OutfitPiece("White shirt", "shirt"), OutfitPiece("Jeans", "jeans"), OutfitPiece("Sneakers", "sneakers"))
        // g1 Tee, g2 Boots, g3 Watch, g4 Tan belt; without a brief the belt is there as well
        val answer = """{"title": "Shirt", "description": "A shirt.", "socks": "white, ankle socks", "score": 80,
            "wear": [{"id": "g1", "replaces": 1, "score_with": 95}, {"id": "g2", "replaces": 3, "score_with": 84}, {"id": "g3", "replaces": 0, "score_with": 88}, {"id": "g2", "replaces": 3, "score_with": 90}],
            "buy": [{"title": "Tan belt", "score_with": 90}, {"title": "Grey blazer", "score_with": 82}, {"title": "Leather bag", "score_with": 87}]}"""
        fun ideas(tags: OutfitTags) = tags.buys.map { it.title }

        // The user made it: another top is a fair tip, but a few points more are a matter of taste
        server.enqueue(reply(answer))
        val own = service().describeOutfit(config(), image, pieces, BodyGender.MALE, wardrobe)
        assertEquals(listOf("Tee", "Watch", "Leather bag"), ideas(own))
        assertEquals("white, ankle", own.socks)
        server.takeRequest().body!!.utf8().let { assertTrue("A stylist put this outfit together" !in it && OutfitStandard.TEXT in it, it) }

        // The stylist made it around the sneakers, and the user took the belt out
        server.enqueue(reply(answer))
        val brief = StylistBrief("Chic Work", "Crisp and calm.", chosen = setOf("sneakers"), leftOut = setOf("belt"))
        assertEquals(listOf("Watch", "Leather bag"), ideas(service().describeOutfit(config(), image, pieces, BodyGender.MALE, wardrobe, brief)))
        val sent = server.takeRequest().body!!.utf8()
        assertTrue("for: Chic Work. The idea behind it: Crisp and calm." in sent && "around piece 3: never replace that" in sent && "Tan belt" !in sent, sent)
    }

    @Test
    fun describeOutfit_ratesWhatItSees() = runTest {
        fun answer(rating: String) = reply("""{"title": "Coat", "description": "A coat.", $rating}""")
        server.enqueue(answer(""""score": "82/100", "verdict": "Good\n colors.", "buy": [{"title": "Leather gloves", "search": "women's gloves"}, {"title": "Wool scarf"}, {"title": "Hat"}, {"title": "Boots"}]"""))
        val tags = service().describeOutfit(config(), image, coat, BodyGender.FEMALE)
        assertEquals(82, tags.score)
        assertEquals("Good colors.", tags.verdict)
        assertEquals(listOf("women's gloves", "women's Wool scarf", "women's Hat"), tags.buys.map { it.search })
        assertTrue("(nothing else)" in server.takeRequest().body!!.utf8())

        server.enqueue(answer(""""score": 140"""))
        assertEquals(100, service().describeOutfit(config(), image, coat).score)
        // Tips without a score, or a score from a service that saw nothing, are left out
        server.enqueue(answer(""""buy": [{"title": "Hat"}]"""))
        assertEquals(OutfitTags("Coat", "A coat."), service().describeOutfit(config(), image, coat))
        server.enqueue(answer(""""score": 90"""))
        assertEquals(null, service().describeOutfit(config(vision = false), image, coat).score)
    }

    @Test
    fun analyze_mapsCategoryAndStylesToUserOptions() = runTest {
        server.enqueue(
            reply(
                """```json
                {"name":"灰色连帽卫衣","category":"上衣类","styles":["休闲风","街头"],"garment_type":"TOP",
                 "tags":{"color":["灰色"],"neckline":["连帽"]},"description":"胸前白色字母印花"}
                ```""",
            ),
        )
        val analysis = service().analyze(config(), image, context)
        assertEquals("灰色连帽卫衣", analysis.name)
        assertEquals(listOf("上衣"), analysis.categories)
        assertEquals(listOf("休闲"), analysis.styles)
        assertEquals(listOf("连帽"), analysis.tags[TagDimension.NECKLINE])
        assertEquals("qwen-vl-max", analysis.model)

        // 中文家族模板 + 用户类别写进了提示词
        val body = LenientJson.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val userText = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(userText.contains("上衣, 外套, 裤装"))
        assertTrue(userText.contains("relative coordinates"), "Qwen 家族应附带 bbox 坐标说明")
    }

    @Test
    fun analyze_dropsStylesThatContradictTheModelsOwnStyleJudgement() = runTest {
        server.enqueue(
            reply(
                """{"name":"黑色不对称解构外套","category":"外套","styles":["Vintage"],"garment_type":"OUTERWEAR",
                 "tags":{"style":["avant-garde","deconstructed"]},"description":"左右不对称下摆"}""",
            ),
        )
        val styles = listOf("Casual", "Vintage", "Avant-garde", "Streetwear")
        val analysis = service().analyze(config(), image, context.copy(styles = styles))
        assertEquals(listOf("Avant-garde"), analysis.styles)

        // 提示词带有风格说明，并把复古与前卫区分开
        val body = LenientJson.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val userText = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(userText.contains("do not make something vintage"))
        assertTrue(userText.contains("Avant-garde: "))
    }

    @Test
    fun analyze_keepsAllMatchingCategories() = runTest {
        server.enqueue(reply("""{"name":"白色牛津纺衬衫","categories":["上衣","衬衫","不存在的类别"],"tags":{}}"""))
        val analysis = service().analyze(config(), image, context.copy(categories = listOf("上衣", "衬衫", "外套")))
        assertEquals(listOf("上衣", "衬衫"), analysis.categories)
    }

    @Test
    fun resolveStyles() {
        val user = listOf("休闲", "简约", "复古", "前卫", "我的通勤风")
        // 与 tags.style 不符的选择被去掉，tags.style 中能对应上的补上
        assertEquals(listOf("前卫"), GarmentAiService.resolveStyles(listOf("复古"), listOf("先锋设计"), user))
        assertEquals(listOf("复古", "休闲"), GarmentAiService.resolveStyles(listOf("复古"), listOf("vintage", "日常休闲"), user))
        // 同义词：极简 → 简约
        assertEquals(listOf("简约"), GarmentAiService.resolveStyles(listOf("简约"), listOf("极简"), user))
        // tags.style 为空（自定义旧模板）时只做名称对应
        assertEquals(listOf("休闲", "复古"), GarmentAiService.resolveStyles(listOf("休闲风", "复古", "不存在"), emptyList(), user))
        // 用户自定义的风格名也能对应
        assertEquals(listOf("我的通勤风"), GarmentAiService.resolveStyles(listOf("我的通勤风"), listOf("我的通勤风"), user))
        // 都对应不上时输出空，而不是硬凑
        assertEquals(emptyList(), GarmentAiService.resolveStyles(listOf("复古"), listOf("暗黑"), user))
        // 最多 3 个
        assertEquals(3, GarmentAiService.resolveStyles(emptyList(), listOf("休闲", "简约", "复古", "前卫"), user).size)
    }

    @Test
    fun styleGuideListsUserStylesWithDefinitions() {
        val block = StyleGuide.promptBlock(listOf("Vintage", "My own style"))
        assertTrue(block.lines().any { it.contains("Vintage: ") })
        assertTrue(block.lines().any { it.trim() == "- My own style" })
        assertTrue(block.contains("avant-garde: ", ignoreCase = true), "常用风格词也带定义，便于模型判断")
    }

    @Test
    fun analyze_invalidJson_sendsCorrectionRound() = runTest {
        server.enqueue(reply("这是一件灰色卫衣。"))
        server.enqueue(reply("""{"name":"灰色卫衣","tags":{"color":["灰色"]}}"""))
        val analysis = service().analyze(config(), image, context)
        assertEquals("灰色卫衣", analysis.name)
        assertEquals(2, server.requestCount)

        server.takeRequest()
        val second = LenientJson.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val messages = second["messages"]!!.jsonArray
        assertEquals("assistant", messages[2].jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test
    fun analyze_withoutVision_fails() = runTest {
        val error = assertFailsWith<AiException> { service().analyze(config(vision = false), image, context) }
        assertEquals(AiException.Kind.UNSUPPORTED, error.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun compare_sendsBothImagesInOrder() = runTest {
        server.enqueue(reply("""{"same":true,"confidence":0.9,"reason":"图案位置一致"}"""))
        val verdict = service().compare(
            config(),
            CompareSubject(image, "名称：A"),
            CompareSubject(ImagePayload(byteArrayOf(7)), "名称：B"),
        )
        assertTrue(verdict.same)
        val body = LenientJson.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val parts = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertEquals(5, parts.size)
        assertTrue(parts[0].jsonObject["text"]!!.jsonPrimitive.content.contains("名称：A"))
        assertEquals("image_url", parts[2].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("image_url", parts[4].jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun compare_textOnly_capsConfidence() = runTest {
        server.enqueue(reply("""{"same":true,"confidence":0.99}"""))
        val verdict = service().compare(config(vision = false), CompareSubject(image, "A"), CompareSubject(image, "B"))
        assertTrue(verdict.same)
        assertEquals(0.6f, verdict.confidence, 1e-4f)
    }

    @Test
    fun userOverride_isUsed() = runTest {
        server.enqueue(reply("""{"category":"外套","tags":{"season":["冬"]}}"""))
        val overrides = PromptOverrides { family, task ->
            if (family == ModelFamily.DEEPSEEK && task == AiTask.PARSE_QUERY) PromptTemplate("SYS", "Q={{query}}") else null
        }
        val q = service(overrides).parseQuery(config(model = "deepseek-v4-flash"), "冬天的外套", context)
        assertEquals("外套", q.category)
        val body = LenientJson.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val messages = body["messages"]!!.jsonArray
        assertEquals("SYS", messages[0].jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals("Q=冬天的外套", messages[1].jsonObject["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun defaultTemplates_haveNoUnknownVariables() {
        ModelFamily.entries.forEach { family ->
            AiTask.entries.forEach { task ->
                val template = DefaultPrompts.get(family, task)
                val known = PromptVariables.documentation.getValue(task).map { it.first }.toSet()
                val used = TemplateRenderer.placeholders(template.system) + TemplateRenderer.placeholders(template.user)
                assertTrue(known.containsAll(used), "$family/$task 使用了未登记的变量：${used - known}")
                // DeepSeek / 通义的 JSON 模式要求提示词包含 json 字样（图像任务不输出 JSON）
                if (!task.generatesImage) assertTrue((template.system + template.user).contains("json", ignoreCase = true))
            }
        }
    }

    @Test
    fun matchOption() {
        assertEquals("上衣", GarmentAiService.matchOption("上衣", listOf("上衣", "外套")))
        assertEquals("外套", GarmentAiService.matchOption("羽绒外套", listOf("上衣", "外套")))
        assertEquals(null, GarmentAiService.matchOption("帽子", listOf("上衣", "外套")))
        assertFalse(GarmentAiService.matchOption(null, listOf("上衣")) != null)
    }
}
