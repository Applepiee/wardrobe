package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.image.ImagePreset
import io.github.nix18.wardrobe.core.ai.image.ImageQuality
import io.github.nix18.wardrobe.core.ai.image.TryOnAiService
import io.github.nix18.wardrobe.core.ai.prompt.ImagePrompts
import io.github.nix18.wardrobe.core.ai.prompt.LookPrompts
import io.github.nix18.wardrobe.core.ai.prompt.PromptOverrides
import io.github.nix18.wardrobe.core.ai.prompt.PromptResolver
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.AiTask
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.Expression
import io.github.nix18.wardrobe.core.model.LookDetail
import io.github.nix18.wardrobe.core.model.LookOverride
import io.github.nix18.wardrobe.core.model.Makeup
import io.github.nix18.wardrobe.core.model.ModelLook
import io.github.nix18.wardrobe.core.model.PhotoStyle
import io.github.nix18.wardrobe.core.model.PromptTemplate
import io.github.nix18.wardrobe.core.model.Retouch
import io.github.nix18.wardrobe.core.model.TryOnSlot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Base64
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TryOnAiServiceTest {

    private lateinit var server: MockWebServer
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3, 4)
    private val profile = BodyProfile(
        id = "b", name = "Model", gender = BodyGender.FEMALE, heightCm = 165f, weightKg = 52f, bustCm = 84f, waistCm = 66f,
        hipCm = 90f, shoulderCm = 38.5f, inseamCm = 75f, createdAt = 0, updatedAt = 0,
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun config(model: String = "doubao-seedream-4-5-251128") = AiProviderConfig(
        id = "p", name = "Seedream", apiFormat = ApiFormat.ARK_IMAGES, baseUrl = server.url("/api/v3").toString(), apiKey = "k", model = model,
    )

    private fun service(overrides: PromptOverrides = PromptOverrides.NONE, usage: UsageSink = UsageSink.NONE) =
        TryOnAiService(OkHttpClient(), PromptResolver(overrides), usage = usage)

    private fun image(id: Int) = ImagePayload(byteArrayOf(id.toByte()))

    private fun garment(slot: TryOnSlot, text: String) = TryOnAiService.GarmentReference(image(9), listOf(ImagePrompts.GarmentInfo(slot, text)))

    private fun one(item: ImagePrompts.GarmentInfo) = ImagePrompts.GarmentImage(listOf(item))

    private fun okImage() = MockResponse.Builder().code(200).body("""{"data":[{"b64_json":"${Base64.getEncoder().encodeToString(png)}"}]}""").build()

    private fun takeBody() = LenientJson.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject

    private fun JsonObject.images() = get("image").let { it as? JsonArray ?: listOfNotNull(it) }.map { Base64.getDecoder().decode(it.jsonPrimitive.content.substringAfter(','))[0].toInt() }

    private fun JsonObject.prompt() = getValue("prompt").jsonPrimitive.content

    /** One call per try-on: front view only, with the user's garment photos between the model and the face close-up */
    @Test
    fun tryOn_makesOneFrontViewAndOrdersTheImages() = runTest {
        server.enqueue(okImage())
        service().tryOn(
            config = config(),
            base = image(1),
            garments = listOf(
                TryOnAiService.GarmentReference(image(4), listOf(ImagePrompts.GarmentInfo(TryOnSlot.TOP, "white cropped jacket"))),
                TryOnAiService.GarmentReference(image(5), listOf(ImagePrompts.GarmentInfo(TryOnSlot.BOTTOM, "blue jeans"))),
            ),
            note = "wear the jacket open",
            pose = TryOnAiService.PoseInput(image(2), "right hand on the hip"),
            identity = image(6),
            background = TryOnAiService.BackgroundInput(image(3), "stone wall"),
        )
        assertEquals(1, server.requestCount)
        val body = takeBody()
        assertEquals(listOf(1, 2, 3, 4, 5, 6), body.images())
        assertEquals("1728x2304", body["size"]!!.jsonPrimitive.content)
        val prompt = body.prompt()
        assertContains(prompt, "Produce one full-body front photo")
        assertContains(prompt, "Image 1: the model base image (front view, full body)")
        assertContains(prompt, "Image 2: pose skeleton")
        assertContains(prompt, "Image 3: empty background reference")
        assertContains(prompt, "Image 4: top — white cropped jacket")
        assertContains(prompt, "Image 5: bottoms — blue jeans")
        assertContains(prompt, "Image 6: a head-and-shoulders close-up of the same model")
        assertContains(prompt, "Additional requirements: wear the jacket open")
        assertFalse(prompt.contains("{{"))
        listOf("side view", "back view", "three views", "columns").forEach { assertFalse(prompt.contains(it), it) }
        assertFalse(prompt.any { it in '\u4e00'..'\u9fff' }, "no Chinese in the prompt")
    }

    /** Close-ups come after the garments, name the item they belong to, and never count as clothes */
    @Test
    fun tryOn_closeUpsShowTheFabricOfAnItemThatIsAlreadyThere() = runTest {
        server.enqueue(okImage())
        service().tryOn(
            config = config(),
            base = image(1),
            garments = listOf(TryOnAiService.GarmentReference(image(2), listOf(ImagePrompts.GarmentInfo(TryOnSlot.TOP, "grey jumper")))),
            identity = image(5),
            closeUps = listOf(
                TryOnAiService.CloseUpReference(image(3), listOf(ImagePrompts.CloseUpInfo("“grey jumper”", "Chunky cable knit."))),
                TryOnAiService.CloseUpReference(image(4), listOf(ImagePrompts.CloseUpInfo("“jeans”", sure = false), ImagePrompts.CloseUpInfo("“coat”", "Boiled wool."))),
            ),
            unsentCloseUps = listOf(ImagePrompts.CloseUpInfo("“scarf”", "Fine rib."), ImagePrompts.CloseUpInfo("“hat”")),
        )
        val body = takeBody()
        assertEquals(listOf(1, 2, 3, 4, 5), body.images())
        val prompt = body.prompt()
        assertContains(prompt, "Image 3: close-up of the fabric of “grey jumper”: the same item as above, not an extra garment. It shows: Chunky cable knit.")
        assertContains(prompt, "Image 4: a collage of 2 fabric close-ups")
        assertContains(prompt, "1. another photo of “jeans”, probably a close-up of its fabric")
        assertContains(prompt, "2. close-up of the fabric of “coat”")
        assertContains(prompt, "Image 5: a head-and-shoulders close-up of the same model")
        assertContains(prompt, "they are magnified")
        assertContains(prompt, "Fabric of “scarf”, seen from nearby: Fine rib.")
        assertFalse(prompt.contains("“hat”"), "nothing to say about it")
        assertContains(prompt, "exactly 1 separate item")
    }

    @Test
    fun theFitTagIsSpelledOut() {
        val worn = listOf(
            one(ImagePrompts.GarmentInfo(TryOnSlot.TOP, "white tee", fit = "Loose")),
            one(ImagePrompts.GarmentInfo(TryOnSlot.BOTTOM, "jeans", fit = "boxy")),
            one(ImagePrompts.GarmentInfo(TryOnSlot.SHOES, "sneakers")),
        )
        val images = ImagePrompts.forTryOn(worn, "").getValue(ImagePrompts.IMAGES)
        assertContains(images, "top — white tee. Fit: loose — hangs away from the body")
        assertContains(images, "bottoms — jeans. Fit: boxy")
        assertContains(images, "Where a fit is given")
        assertFalse(ImagePrompts.forTryOn(worn.takeLast(1), "").getValue(ImagePrompts.IMAGES).contains("Fit", ignoreCase = false))
        assertContains(ImagePrompts.forCatalog("Tee", "", fit = "tight").getValue(ImagePrompts.ITEM), "Fit when worn: tight — skin-tight")
    }

    @Test
    fun catalogPhoto_sendsTheCloseUpAlong() = runTest {
        repeat(2) { server.enqueue(okImage()) }
        val closeUp = TryOnAiService.CloseUpReference(image(8), listOf(ImagePrompts.CloseUpInfo("the item", "Chunky cable knit.")))
        service().catalogPhoto(config(), image(9), "Jumper", closeUps = listOf(closeUp))
        val with = takeBody()
        assertEquals(listOf(9, 8), with.images())
        assertContains(with.prompt(), "Image 1: the whole item")
        assertContains(with.prompt(), "Image 2: close-up of the fabric of the item")
        assertContains(with.prompt(), "Show the item once, as a whole")
        service().catalogPhoto(config(), image(9), "Jumper")
        val without = takeBody()
        assertEquals(listOf(9), without.images())
        assertFalse(without.prompt().contains("close-up"), "an item with one photo is drawn as before")
    }

    @Test
    fun tryOn_withoutPoseKeepsTheModelsPose() = runTest {
        server.enqueue(okImage())
        service().tryOn(config(), image(1), listOf(garment(TryOnSlot.TOP, "white tee")))
        val prompt = takeBody().prompt()
        assertContains(prompt, "2. Keep the pose of Image 1 and only change the clothes.")
        assertContains(prompt, "appearance and body and pose")
        assertContains(prompt, "hairstyle and hair length")
        assertFalse(prompt.contains("skeleton"))
        assertFalse(prompt.contains("Additional requirements"))
    }

    @Test
    fun tryOn_posePhotoReplacesTheSkeleton() = runTest {
        server.enqueue(okImage())
        service().tryOn(config(), image(1), listOf(garment(TryOnSlot.TOP, "shirt")), pose = TryOnAiService.PoseInput(image(2), "", photo = image(7)))
        val body = takeBody()
        assertEquals(listOf(1, 7, 9), body.images())
        val prompt = body.prompt()
        assertContains(prompt, "pose source photo")
        assertContains(prompt, "the bend and relative height of EACH knee")
        assertContains(prompt, "Ignore the source person's identity")
        assertFalse(prompt.contains("skeleton"))
    }

    @Test
    fun tryOn_skeletonPoseSaysWhichSideIsMeant() {
        val vars = ImagePrompts.forTryOn(
            listOf(one(ImagePrompts.GarmentInfo(TryOnSlot.TOP, "shirt"))), "",
            pose = ImagePrompts.PoseHint(hasImage = true, description = "the hand on the left side of the image rests on the hip"),
        )
        val rule = vars.getValue(ImagePrompts.POSE_RULE)
        assertContains(rule, "skeleton in Image 2 (the hand on the left side of the image rests on the hip)")
        assertContains(rule, "do not mirror the pose")
        assertContains(rule, "no skeleton lines, coloured dots or black background may appear")
        val textOnly = ImagePrompts.poseRule(ImagePrompts.PoseHint(hasImage = false, description = "hands on hips"), null)
        assertContains(textOnly, "Pose: hands on hips.")
    }

    @Test
    fun sceneReplacesThePlainBackdrop() {
        val scene = ImagePrompts.forTryOn(emptyList(), "", scene = "window studio")
        assertContains(scene.getValue(ImagePrompts.SCENE), "use the empty environment in Image 2. window studio")
        assertFalse(scene.getValue(ImagePrompts.LIGHTING).contains("neutral light grey"))
        assertContains(scene.getValue(ImagePrompts.LIGHTING), "clothing keeps its true colours")
        assertContains(ImagePrompts.forTryOn(emptyList(), "").getValue(ImagePrompts.LIGHTING), "neutral light grey")
    }

    /** The references don't show what goes under a jacket or which clothes stay, so the prompt spells it out */
    @Test
    fun stylingSaysWhatStaysOnTheModel() {
        val outer = ImagePrompts.stylingRule(setOf(TryOnSlot.OUTER))
        assertContains(outer, "Keep the model's own top, bottoms, shoes from the model base image unchanged; the top under the outerwear is the model's own top")
        assertContains(outer, "outerwear opening, buttons, ties")
        assertFalse(outer.contains("hem length"))
        val shirt = ImagePrompts.stylingRule(setOf(TryOnSlot.TOP, TryOnSlot.BOTTOM), followNote = true)
        assertContains(shirt, "Keep each top's hem length")
        assertContains(shirt, "follow them instead")
        assertContains(shirt, "Keep the model's own shoes from")
        val dress = ImagePrompts.stylingRule(setOf(TryOnSlot.DRESS, TryOnSlot.TOP))
        assertFalse(dress.contains("hem length"))
        assertContains(ImagePrompts.template(AiTask.TRY_ON).user, "do not put anything else the person in the reference is wearing")
    }

    @Test
    fun wardrobeCountsEveryPieceAndNumbersLayersInsideOut() {
        val vars = ImagePrompts.forTryOn(
            listOf(
                one(ImagePrompts.GarmentInfo(TryOnSlot.TOP, "white T-shirt", layer = 1, layers = 2)),
                one(ImagePrompts.GarmentInfo(TryOnSlot.TOP, "plaid shirt", layer = 2, layers = 2)),
                ImagePrompts.GarmentImage(listOf(ImagePrompts.GarmentInfo(TryOnSlot.SHOES, "sneakers"), ImagePrompts.GarmentInfo(TryOnSlot.HAT, "cap"))),
            ),
            "",
        )
        assertContains(vars.getValue(ImagePrompts.WARDROBE), "exactly 4 separate items")
        val images = vars.getValue(ImagePrompts.IMAGES)
        assertContains(images, "Image 2: top (layer 1 of 2, inside to outside) — white T-shirt")
        assertContains(images, "Image 3: top (layer 2 of 2, inside to outside) — plaid shirt")
        assertContains(images, "Image 4: a collage of 2 items")
        assertContains(images, "1. shoes — sneakers")
    }

    @Test
    fun lookOverrideKeepsTheSamePerson() {
        val look = ModelLook(makeup = Makeup.REFINED, expression = Expression.COOL, style = PhotoStyle.EDITORIAL)
        val changed = ImagePrompts.forTryOn(emptyList(), "", look = look, lookChanged = true)
        assertContains(changed.getValue(ImagePrompts.LOOK), "the face itself stays the same person. Makeup: polished makeup")
        assertContains(changed.getValue(ImagePrompts.LIGHTING), "fashion editorial lighting")
        assertTrue(ImagePrompts.forTryOn(emptyList(), "", look = look).getValue(ImagePrompts.LOOK).startsWith("Makeup: polished makeup"))
    }

    @Test
    fun everyReferenceCountsTowardsTheLimit() = runTest {
        val qwen = config(model = "qwen-image-edit-plus").copy(apiFormat = ApiFormat.DASHSCOPE_IMAGE)
        val two = listOf(garment(TryOnSlot.TOP, "a"), garment(TryOnSlot.BOTTOM, "b"))
        val tooMany: List<suspend () -> Unit> = listOf(
            { service().tryOn(qwen, image(1), two, identity = image(3)) },
            { service().tryOn(qwen, image(1), two, pose = TryOnAiService.PoseInput(image(7), "wave")) },
            { service().tryOn(qwen, image(1), two + garment(TryOnSlot.SHOES, "c")) },
        )
        tooMany.forEach { call -> assertEquals(AiException.Kind.UNSUPPORTED, assertFailsWith<AiException> { call() }.kind) }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun createSheet_asksForACloseUpAndAFrontView() = runTest {
        server.enqueue(okImage())
        service().createSheet(config(), profile.copy(appearance = "short hair, glasses", look = ModelLook(makeup = Makeup.GLOW)))
        val body = takeBody()
        assertTrue(body["image"] == null, "text to image has no reference")
        val (width, height) = body["size"]!!.jsonPrimitive.content.split('x').map { it.toInt() }
        assertTrue(width > height, "landscape sheet")
        val prompt = body.prompt()
        assertTrue(prompt.startsWith("Create a model reference sheet for virtual try-on."))
        assertContains(prompt, "3:2 format with two equal-width columns")
        assertContains(prompt, "(right) the full body, front view")
        assertContains(prompt, "female model, short hair, glasses")
        assertContains(prompt, "height 165cm, weight 52kg")
        assertContains(prompt, "shoulder width 38.5cm, average, well-proportioned build")
        assertContains(prompt, "Korean fresh makeup")
        assertFalse(prompt.contains("{{"))
    }

    @Test
    fun cleanupSheet_sendsThePhoto() = runTest {
        server.enqueue(okImage())
        service().cleanupSheet(config(), image(4), profile)
        val body = takeBody()
        assertEquals(listOf(4), body.images())
        assertContains(body.prompt(), "Turn the person in Image 1 into a model reference sheet")
        assertContains(body.prompt(), "it must clearly be the same person")
    }

    /** A thumbnail is one square picture made from only the garment photo, booked under its own feature */
    @Test
    fun catalogPhoto_isSquareAndCountsAsAThumbnail() = runTest {
        server.enqueue(okImage())
        val calls = mutableListOf<ApiUsage>()
        service(usage = calls::add).catalogPhoto(config(), image(9), "White Shirt", "Cotton, button-down collar")
        val body = takeBody()
        assertEquals(listOf(9), body.images())
        val (width, height) = body["size"]!!.jsonPrimitive.content.split('x').map { it.toInt() }
        assertEquals(width, height)
        assertContains(body.prompt(), "Item: White Shirt. Cotton, button-down collar")
        assertContains(body.prompt(), "Keep it the SAME garment")
        assertEquals(listOf(AiFeature.THUMBNAIL to 1), calls.map { it.feature to it.images })
        assertContains(ImagePrompts.forCatalog("Set", "", listOf("jacket", "skirt")).getValue(ImagePrompts.ITEM), "arrange all 2 neatly together as one outfit): jacket; skirt")
    }

    /** With OpenAI, the preset decides the model and quality of each request, whatever model the service was set up with */
    @Test
    fun openAiRequestsUseThePresetModel() = runTest {
        val openAi = AiProviderConfig("o", "OpenAI", apiFormat = ApiFormat.OPENAI_IMAGES, baseUrl = "https://api.openai.com/v1", apiKey = "k", model = "gpt-image-2")
        val thumbnail = ImagePreset.recommended(AiTask.CATALOG).apply(openAi)
        val tryOn = ImagePreset.recommended(AiTask.TRY_ON).apply(openAi)
        assertEquals("gpt-image-2.5-flare" to ImageQuality.LOW, thumbnail.config.model to thumbnail.quality)
        assertEquals("gpt-image-2.6-sunburst" to ImageQuality.MEDIUM, tryOn.config.model to tryOn.quality)

        server.enqueue(okImage())
        val local = thumbnail.config.copy(baseUrl = server.url("/v1").toString())
        service().catalogPhoto(local, image(9), "Shirt", quality = thumbnail.quality)
        val request = server.takeRequest()
        assertEquals("/v1/images/edits", request.url.encodedPath)
        val form = request.body!!.utf8()
        assertContains(form, "gpt-image-2.5-flare")
        assertTrue(Regex("name=\"quality\"[\\s\\S]*?\r\n\r\nlow\r\n").containsMatchIn(form), "quality")
        assertTrue(Regex("name=\"size\"[\\s\\S]*?\r\n\r\n1024x1024\r\n").containsMatchIn(form), "size")
    }

    /** Other services keep their own model: the preset models only exist at OpenAI */
    @Test
    fun presetsLeaveOtherServicesAlone() {
        val other = config()
        ImagePreset.entries.forEach { preset ->
            val result = preset.apply(other)
            assertEquals(other.model, result.config.model)
            assertEquals(null, result.quality)
            assertEquals(null, result.outputCost(AiTask.TRY_ON))
        }
    }

    @Test
    fun legacyCustomTemplateGetsMissingRulesAppended() = runTest {
        repeat(2) { server.enqueue(okImage()) }
        val service = service(PromptOverrides { _, task -> if (task == AiTask.TRY_ON) PromptTemplate("", "Dress: {{images}}") else null })
        service.tryOn(config(), image(1), listOf(garment(TryOnSlot.TOP, "white tee")), pose = TryOnAiService.PoseInput(image(7), "waving"))
        val posed = takeBody().prompt()
        assertTrue(posed.startsWith("Dress: Image 1:"))
        listOf("Pose: change the model's pose", "Styling: ", "Makeup: ", "Selected wardrobe: exactly 1 separate item").forEach { assertContains(posed, it) }

        service.tryOn(config(), image(1), listOf(garment(TryOnSlot.TOP, "white tee")))
        assertFalse(takeBody().prompt().contains("Keep the pose of Image 1"))
    }

    @Test
    fun legacyModelTemplateGetsTheLayoutAppended() {
        val prompt = service(PromptOverrides { _, task -> if (task == AiTask.MODEL_CREATE) PromptTemplate("", "Draw a {{person}}") else null })
            .prompt(config(), AiTask.MODEL_CREATE, ImagePrompts.forModel(profile, ""))
        val lines = prompt.lines()
        assertTrue(lines[0].startsWith("Draw a female model"))
        assertTrue(lines[1].startsWith("Layout: one landscape reference sheet"))
        assertTrue(lines[2].startsWith("Makeup: "))
    }

    @Test
    fun userSystemPromptIsPrepended() {
        val service = service(PromptOverrides { _, task -> if (task == AiTask.CATALOG) PromptTemplate("Style: magazine", "Draw {{item}}") else null })
        assertEquals("Style: magazine\n\nDraw a shirt", service.prompt(config(), AiTask.CATALOG, mapOf(ImagePrompts.ITEM to "a shirt")))
    }

    /** Light and look come before the requirements, because image models weigh the start of a prompt more */
    @Test
    fun imagePrompts_useDirectionalPortraitLighting() {
        for (task in listOf(AiTask.TRY_ON, AiTask.MODEL_CREATE, AiTask.MODEL_CLEANUP)) {
            val user = ImagePrompts.template(task).user
            val requirements = user.indexOf("Requirements:")
            assertTrue(user.indexOf("{{lighting}}") in 0 until requirements, "$task lighting")
            assertTrue(user.indexOf("{{look}}") in 0 until requirements, "$task look")
        }
        assertContains(LookPrompts.lighting(PhotoStyle.CATALOG), "catchlights")
    }

    /** Words such as "flawless" pull faces towards a plastic average, "glowing" adds oily shine, "window" draws window panes */
    @Test
    fun lookPrompts_avoidWordsThatSpoilFaces() {
        for (gender in BodyGender.entries) for (makeup in Makeup.entries) for (retouch in Retouch.entries) for (expression in Expression.entries) {
            val text = LookPrompts.look(ModelLook(makeup, retouch, expression), gender).lowercase()
            assertContains(text, "matte")
            listOf("beautiful", "flawless", "perfect", "glow", "luminous", "dewy", "glossy", "grin", "crescent", "teeth", "laugh")
                .forEach { assertFalse(text.contains(it), "$makeup $retouch $expression $gender: $it") }
        }
        for (style in PhotoStyle.entries) {
            val text = LookPrompts.lighting(style)
            listOf("beautiful", "flawless", "perfect", "glow", "luminous", "window", "colour grading").forEach { assertFalse(text.lowercase().contains(it), "$style: $it") }
            assertContains(text, "apply only to the skin, face and hair. The clothing keeps its true colours")
            assertTrue(text.endsWith("no colour cast, no haze and no soft focus."), "$style")
        }
        assertTrue(LookPrompts.look(ModelLook(makeup = Makeup.GLOW), BodyGender.MALE).startsWith("Grooming:"))

        // What the user wrote about the model; an empty row says nothing
        val own = ModelLook(details = listOf(LookDetail("Hair color", "copper red"), LookDetail("Beard", " "), LookDetail("", "small scar on the chin")))
        assertTrue("these count: Hair color: copper red; small scar on the chin" in LookPrompts.look(own, BodyGender.FEMALE), LookPrompts.look(own, BodyGender.FEMALE))
        assertEquals(own.details, own.with(LookOverride(makeup = Makeup.GLOW)).details, "other makeup for one try-on doesn't change the hair")
        assertEquals(PhotoStyle.DREAMY, ModelLook().style)
    }

    @Test
    fun groupGarments() {
        assertEquals(listOf(listOf(0), listOf(1)), TryOnAiService.groupGarments(2, 9))
        assertEquals(listOf(listOf(0, 1, 2)), TryOnAiService.groupGarments(3, 1))
        assertEquals(listOf(listOf(0), listOf(1, 2, 3)), TryOnAiService.groupGarments(4, 2))
    }

    @Test
    fun inputLimits() {
        assertEquals(3, TryOnAiService.maxInputImages(config("qwen-image-edit-plus")))
        assertEquals(3, TryOnAiService.maxInputImages(config("gemini-2.5-flash-image")))
        assertEquals(10, TryOnAiService.maxInputImages(config("doubao-seedream-4-0-250828")))
        assertEquals(10, TryOnAiService.maxInputImages(config("ep-20250101-xxxx")))
    }
}
