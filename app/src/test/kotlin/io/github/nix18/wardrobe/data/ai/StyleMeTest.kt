package io.github.nix18.wardrobe.data.ai

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.nix18.wardrobe.core.ai.LenientJson
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.data.background.BackgroundGenerator
import io.github.nix18.wardrobe.data.background.BackgroundRepository
import io.github.nix18.wardrobe.data.catalog.CatalogGenerator
import io.github.nix18.wardrobe.data.db.AppDatabase
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.pose.PoseDetector
import io.github.nix18.wardrobe.data.pose.PoseRepository
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.repo.DraftImage
import io.github.nix18.wardrobe.data.repo.GarmentDraft
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.PromptRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.security.SecretCipher
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.tasks.ImageTaskRunner
import io.github.nix18.wardrobe.data.tryon.ModelImageGenerator
import io.github.nix18.wardrobe.data.tryon.TryOnGenerator
import io.github.nix18.wardrobe.ui.tryon.TryOnRequests
import io.github.nix18.wardrobe.data.vector.VectorIndexManager
import io.github.nix18.wardrobe.ui.garment.GarmentDetailScreen
import io.github.nix18.wardrobe.ui.garment.GarmentDetailViewModel
import io.github.nix18.wardrobe.ui.theme.WardrobeTheme
import io.github.nix18.wardrobe.ui.tryon.TryOnViewModel
import io.github.nix18.wardrobe.ui.tryon.replaceWearNote
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Style Me with four tops and four bottoms, which makes 16 possible looks, and a pretended AI service */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi", application = Application::class)
class StyleMeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = MockWebServer()
    private val http = OkHttpClient()

    private val images = ImageStore(context)
    private val cipher = SecretCipher()
    private val settings = SettingsRepository(context, cipher)
    private val taxonomy = TaxonomyRepository(db, db.taxonomyDao(), db.garmentDao())
    private val providers = AiProviderRepository(db.aiProviderDao(), cipher, settings)
    private val usage = AiUsageRepository(db.aiUsageDao(), scope)
    private val index = VectorIndexManager(db.garmentDao(), db.vectorDao(), taxonomy, settings, providers, http, usage, scope)
    private val garments = GarmentRepository(db, db.garmentDao(), images, taxonomy, index)
    private val ai = AiService(http, providers, PromptRepository(db.promptOverrideDao()), taxonomy, images, AiLogBuffer(), settings, usage)
    private fun stylist() = OutfitStylistCoordinator({ ai }, garments, taxonomy, settings)

    private val outfits = OutfitRepository(db.outfitDao(), images)
    private val catalog = CatalogGenerator(scope, ai, images, garments, settings, ImageTaskRunner(), CloseUpReader(ai, garments))

    @get:Rule
    val compose = createComposeRule()

    private val prompts = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
        db.close()
    }

    @Test
    fun askingForMoreNeverShowsTheSameLookTwice() = runBlocking {
        fillCloset()
        // Always takes the first pairs that weren't shown yet
        answerWith { closet, shown ->
            val tops = closet.filter { it.value.startsWith("Top") }.entries.sortedBy { it.value }
            val bottoms = closet.filter { it.value.startsWith("Bottom") }.entries.sortedBy { it.value }
            tops.flatMap { t -> bottoms.map { b -> listOf(t.key, b.key) } }.filter { it.toSet() !in shown }.take(6)
        }
        val stylist = stylist()
        stylist.generate()
        assertEquals(6, stylist.state.value.proposals.size)
        assertTrue("Already shown" !in prompts[0] && "seen=" !in prompts[0])

        stylist.selectProposal(2)
        stylist.generate()
        val state = stylist.state.value
        assertEquals(12, state.proposals.size, "the first ones are still there")
        assertEquals(6, state.activeIndex, "and the first new one is open")
        assertTrue("seen=" in prompts[1])

        // Also after the app was closed
        val reopened = stylist()
        reopened.generate()
        assertEquals(4, reopened.state.value.proposals.size, "16 looks are possible")
        assertEquals(16, (state.proposals + reopened.state.value.proposals).map { it.garmentIds.toSet() }.distinct().size)

        // Everything was shown: the user hears that, keeps the looks, and can start over
        reopened.generate()
        assertEquals("ALL_SEEN", reopened.state.value.error)
        assertEquals(4, reopened.state.value.proposals.size)
        reopened.generate()
        assertNull(reopened.state.value.error)
        assertEquals(10, reopened.state.value.proposals.size)
    }

    @Test
    fun aModelThatRepeatsItselfDoesNotGetItsWay() = runBlocking {
        fillCloset()
        answerWith { closet, _ -> closet.entries.associate { it.value to it.key }.let { listOf(listOf(it.getValue("Top 1"), it.getValue("Bottom 1")), listOf(it.getValue("Top 2"), it.getValue("Bottom 2"))) } }
        val stylist = stylist()
        stylist.generate()
        assertEquals(2, stylist.state.value.proposals.size)
        stylist.generate()
        assertEquals("ALL_SEEN", stylist.state.value.error)
        assertEquals(2, stylist.state.value.proposals.size)

        // Another occasion starts a new list
        stylist.generate(wishOverride = "Chic Work")
        assertEquals("Chic Work", stylist.state.value.proposalsWish)
        assertEquals(2 to 0, stylist.state.value.let { it.proposals.size to it.activeIndex })
    }

    @Test
    fun styleThisBuildsLooksAroundThePiece() = runBlocking {
        fillCloset()
        // Forgets the pinned piece in half of the looks and doesn't care about what was shown
        answerWith { closet, _ -> closet.entries.associate { it.value to it.key }.let { ids -> (1..3).flatMap { t -> (1..2).map { b -> listOf(ids.getValue("Top $t"), ids.getValue("Bottom $b")) } } } }
        val stylist = stylist()
        stylist.setWish("Chic Work")
        stylist.generate()
        assertEquals(6, stylist.state.value.proposals.size)

        val piece = pieceOf("Bottom 2")
        stylist.styleAround(piece)
        val state = stylist.state.value
        assertEquals(3, state.proposals.size, "these were shown before, but still are what was asked for")
        assertTrue(state.proposals.all { piece in it.garmentIds })
        assertEquals(setOf(piece) to "", state.pinnedIds to state.wish)
        assertTrue("pinned_ids" in prompts.last() && "Chic Work" !in prompts.last())

        // The same piece again shows the same looks for free, another piece gets its own
        stylist.styleAround(piece)
        assertEquals(2, prompts.size)
        assertEquals(state, stylist.state.value)
        stylist.styleAround(pieceOf("Top 1"))
        assertEquals(3, prompts.size)
        assertEquals(2, stylist.state.value.proposals.size)
    }

    @Test
    fun aRoundThatIsStillRunningDoesNotEndUpInTheLooksOfThePiece() = runBlocking {
        fillCloset()
        val piece = pieceOf("Top 4")
        val held = CountDownLatch(1)
        var finishedInTime = false
        answerWith { closet, _ ->
            val ids = closet.entries.associate { it.value to it.key }
            val first = prompts.size == 1
            if (first) finishedInTime = held.await(20, TimeUnit.SECONDS)
            listOf(listOf(ids.getValue(if (first) "Top 1" else "Top 4"), ids.getValue("Bottom 1")))
        }
        val stylist = stylist()
        val first = launch(Dispatchers.IO) { stylist.generate() }
        withTimeout(20_000) { while (prompts.isEmpty()) delay(10) }
        stylist.styleAround(piece)
        val looks = stylist.state.value
        assertTrue(piece in looks.proposals.single().garmentIds)
        held.countDown()
        first.join()
        assertEquals(looks, stylist.state.value)
        assertTrue(finishedInTime, "the piece didn't have to wait for the other round")
    }

    /** From the page of an item to the pieces in the try-on, by tapping through the real screens */
    @Test
    @Config(qualifiers = "en-rUS-w390dp-h1800dp-xhdpi")
    fun fromTheItemPageToTheTryOn() {
        val requests = TryOnRequests()
        var prepared = false
        var openedOutfit: String? = null
        val shirt = runBlocking {
            fillCloset()
            garments.getAll().first { it.name == "Top 3" }.also { shirt ->
                outfits.save(Outfit("with", "Dinner look", garmentIds = listOf(shirt.id), createdAt = 0, updatedAt = 0))
                outfits.save(Outfit("without", "Other look", garmentIds = listOf("x"), createdAt = 0, updatedAt = 0))
            }
        }
        answerWith { closet, _ -> closet.entries.associate { it.value to it.key }.let { ids -> (1..3).map { listOf(ids.getValue("Top 3"), ids.getValue("Bottom $it")) } } }
        val model = GarmentDetailViewModel(SavedStateHandle(mapOf("id" to shirt.id)), garments, images, taxonomy, catalog, providers, outfits, stylist(), requests)
        compose.setContent {
            WardrobeTheme {
                GarmentDetailScreen(onBack = {}, onEdit = {}, onTryOn = {}, onOpenOutfit = { openedOutfit = it }, onOpenPreparedTryOn = { prepared = true }, viewModel = model)
            }
        }
        fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(20_000) { shown("Dinner look") && shown("Style this") }
        assertTrue(!shown("Other look"))
        compose.onNodeWithText("Dinner look").performClick()
        assertEquals("with", openedOutfit)

        // The picture that moves while the looks are made never comes to rest, so the clock is moved by hand
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Style this").performClick()
        val end = System.nanoTime() + 20_000_000_000
        while (!(shown("Look 3") && shown("Top 3 ×"))) {
            assertTrue(System.nanoTime() < end, "no looks: ${model.stylistState.value}")
            compose.mainClock.advanceTimeBy(100)
            Thread.sleep(10)
        }
        compose.mainClock.autoAdvance = true
        assertTrue(shown("Front tuck"))
        compose.onNodeWithText("Try On Selected (2)").performClick()
        compose.waitForIdle()
        assertTrue(prepared)
        val prefill = requests.prefill.value!!
        assertEquals(listOf(shirt.id), prefill.items.map { it.garmentId }.filter { it == shirt.id })
        assertEquals(2, prefill.items.size)
        // The AI said so for the trousers too, which makes no sense
        assertEquals("Top 3: only the front tucked in.", prefill.wearNote)
        assertEquals(1, prompts.size)
    }

    /** The page opens while the look is already waiting, just like after "Try On Selected" in the wardrobe */
    @Test
    fun theTryOnOpensWithTheLookAndItsNote() {
        val keys = runBlocking { fillCloset(); listOf("Top 1", "Bottom 1", "Top 2").map { name -> garments.getAll().first { it.name == name }.toStylistDeckPieces(taxonomy.current()).single().worn } }
        val requests = TryOnRequests().apply { prefillGarments(keys.take(2), "Top 1: tucked in at the waist.") }
        val runner = ImageTaskRunner()
        val closeUps = CloseUpReader(ai, garments)
        val bodies = BodyProfileRepository(db.bodyProfileDao(), images)
        val poses = PoseRepository(db.poseTemplateDao(), images)
        val backgrounds = BackgroundRepository(db.backgroundDao(), images)
        val tryOns = TryOnGenerator(scope, ai, images, bodies, outfits, garments, taxonomy, poses, backgrounds, runner, closeUps, OutfitTagger(scope, ai, outfits, garments, settings))
        val page = TryOnViewModel(
            context, SavedStateHandle(), bodies, outfits, garments, taxonomy, providers, tryOns, ModelImageGenerator(scope, ai, bodies, images, runner),
            poses, backgrounds, BackgroundGenerator(scope, ai, images, backgrounds, runner), PoseDetector(images), runner, requests, settings, stylist(),
        )
        fun waitForPieces(vararg names: String) {
            val end = System.nanoTime() + 20_000_000_000
            while (page.state.value.worn.map { it.name }.toSet() != names.toSet()) {
                assertTrue(System.nanoTime() < end, "wears ${page.state.value.worn.map { it.name }}, loading ${page.state.value.loading}")
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
        }
        waitForPieces("Top 1", "Bottom 1")
        assertEquals("Top 1: tucked in at the waist.", page.state.value.note)
        assertNull(requests.prefill.value)

        page.setNote("Coat open. " + page.state.value.note)
        requests.prefillGarments(keys.drop(1), "Top 2: untucked.")
        waitForPieces("Top 2", "Bottom 1")
        assertEquals("Coat open. Top 2: untucked.", page.state.value.note)
    }

    @Test
    fun theNoteOfTheNextLookReplacesOnlyTheOneOfTheLast() {
        assertEquals("Shirt: in.", replaceWearNote("", "", "Shirt: in."))
        assertEquals("Open coat Tee: out.", replaceWearNote("Open coat Shirt: in.", "Shirt: in.", "Tee: out."))
        assertEquals("Open coat", replaceWearNote("Open coat Shirt: in.", "Shirt: in.", ""))
        assertEquals("My own words", replaceWearNote("My own words", "Shirt: in.", ""))
    }

    private suspend fun pieceOf(name: String): String =
        garments.getAll().first { it.name == name }.toStylistDeckPieces(taxonomy.current()).single().key

    private suspend fun fillCloset() {
        taxonomy.seedDefaultsIfEmpty()
        providers.save(AiProviderConfig("t", "Text", apiFormat = ApiFormat.CHAT_COMPLETIONS, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-chat"))
        val photo = ByteArrayOutputStream().also { Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        for (i in 1..4) for ((kind, type) in listOf("Top" to GarmentType.TOP, "Bottom" to GarmentType.PANTS)) {
            garments.save(
                GarmentDraft(
                    name = "$kind $i",
                    images = listOf(DraftImage.New(images.importBytes(photo))),
                    tryOn = TryOnSpec(detected = listOf(TryOnPart(type, name = "$kind $i", id = "$kind$i"))),
                ),
            )
        }
    }

    /** [choose] gets the closet as id to name and the looks the prompt says were already shown */
    private fun answerWith(choose: (Map<String, String>, Set<Set<String>>) -> List<List<String>>) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val messages = LenientJson.parseToJsonElement(request.body!!.utf8()).jsonObject.getValue("messages").jsonArray
                val content = messages.last().jsonObject.getValue("content")
                val prompt = runCatching { content.jsonPrimitive.content }.getOrElse { content.jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content }
                prompts += prompt
                val closet = Regex("- id=\"(\\w+)\" \\| name=\"([^\"]+)\"").findAll(prompt).associate { it.groupValues[1] to it.groupValues[2] }
                val shown = prompt.substringAfter("Already shown:", "").lines().filter { it.trim().startsWith("- g") }.map { it.trim().removePrefix("- ").split(" + ").toSet() }.toSet()
                val answer = buildJsonObject {
                    putJsonArray("outfits") {
                        choose(closet, shown).forEach { look -> addJsonObject { put("title", "Look"); put("garment_ids", look.joinToString(",")); putJsonObject("tuck") { look.forEach { put(it, "half") } } } }
                    }
                }
                return MockResponse.Builder().code(200).body(
                    buildJsonObject { putJsonArray("choices") { addJsonObject { putJsonObject("message") { put("content", answer.toString()) } } } }.toString(),
                ).build()
            }
        }
    }
}
