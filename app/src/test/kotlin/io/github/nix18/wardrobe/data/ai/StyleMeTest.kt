package io.github.nix18.wardrobe.data.ai

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.nix18.wardrobe.core.ai.LenientJson
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.data.db.AppDatabase
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.DraftImage
import io.github.nix18.wardrobe.data.repo.GarmentDraft
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.PromptRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.security.SecretCipher
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.vector.VectorIndexManager
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Style Me with four tops and four bottoms, which makes 16 possible looks, and a pretended AI service */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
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
                        choose(closet, shown).forEach { look -> addJsonObject { put("title", "Look"); put("garment_ids", look.joinToString(",")) } }
                    }
                }
                return MockResponse.Builder().code(200).body(
                    buildJsonObject { putJsonArray("choices") { addJsonObject { putJsonObject("message") { put("content", answer.toString()) } } } }.toString(),
                ).build()
            }
        }
    }
}
