package io.github.nix18.wardrobe.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.nix18.wardrobe.core.ai.LenientJson
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.background.BackgroundRepository
import io.github.nix18.wardrobe.data.catalog.CatalogGenerator
import io.github.nix18.wardrobe.data.db.AppDatabase
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.pose.PoseRepository
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.repo.DraftImage
import io.github.nix18.wardrobe.data.repo.GarmentDraft
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRatingRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.PromptRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.security.SecretCipher
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.store.StoreRepository
import io.github.nix18.wardrobe.data.tasks.ImageTaskRunner
import io.github.nix18.wardrobe.data.tryon.TryOnGenerator
import io.github.nix18.wardrobe.data.tryon.TryOnStarter
import io.github.nix18.wardrobe.data.vector.VectorIndexManager
import io.github.nix18.wardrobe.data.weather.WeatherRepository
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

/** The real app without its screens: an empty database and a pretended AI service */
abstract class WithCloset {
    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = MockWebServer()
    private val http = OkHttpClient()

    protected val images = ImageStore(context)
    private val cipher = SecretCipher()
    protected val settings = SettingsRepository(context, cipher)
    protected val taxonomy = TaxonomyRepository(db, db.taxonomyDao(), db.garmentDao())
    protected val providers = AiProviderRepository(db.aiProviderDao(), cipher, settings)
    protected val usage = AiUsageRepository(db.aiUsageDao(), scope)
    private val index = VectorIndexManager(db.garmentDao(), db.vectorDao(), taxonomy, settings, providers, http, usage, scope)
    protected val garments = GarmentRepository(db, db.garmentDao(), images, taxonomy, index)
    protected val outfits = OutfitRepository(db.outfitDao(), images)
    protected val bodies = BodyProfileRepository(db.bodyProfileDao(), images)
    protected val wearer = Wearer(settings, outfits, bodies)
    protected val ai = AiService(http, providers, PromptRepository(db.promptOverrideDao()), taxonomy, images, AiLogBuffer(), settings, usage, wearer)

    protected val ratings = OutfitRatingRepository(db.outfitRatingDao(), outfits)
    protected val store = StoreRepository(db.storeItemDao(), images)
    protected val runner = ImageTaskRunner()
    protected val closeUps = CloseUpReader(ai, garments)
    protected val catalog = CatalogGenerator(scope, ai, images, garments, settings, runner, closeUps)
    protected val history = LookHistory(settings)
    protected val weather = WeatherRepository(scope, http, settings)
    protected val tagger = OutfitTagger(scope, ai, outfits, garments, taxonomy, settings, history)
    protected val poses = PoseRepository(db.poseTemplateDao(), images)
    protected val backgrounds = BackgroundRepository(db.backgroundDao(), images)
    protected val tryOns = TryOnGenerator(scope, ai, images, bodies, outfits, garments, store, taxonomy, poses, backgrounds, runner, closeUps, tagger)
    protected val starter = TryOnStarter(tryOns, bodies, providers)

    protected fun stylist() = OutfitStylistCoordinator({ ai }, garments, taxonomy, history, ratings, weather)

    /** What the AI was asked, without the requests for a picture */
    protected val prompts = CopyOnWriteArrayList<String>()

    /** What the weather service says; null is no connection */
    protected var forecast: String? = null

    /** The image service refuses */
    @Volatile protected var failImages = false
    protected val weatherRequests = CopyOnWriteArrayList<String>()

    @Before
    fun startServer() {
        server.start()
        weather.forecastUrl = server.url("/weather/forecast")
        weather.searchUrl = server.url("/weather/search")
        weather.day = { LocalDate.of(2026, 12, 31) }
        // Settings outlive a test
        runBlocking { weather.choose(null) }
    }

    protected fun forecastOf(vararg feels: Pair<IntRange, Int>, rain: IntRange = IntRange.EMPTY): String {
        val hours = (0..23).map { h -> feels.first { h in it.first }.second }
        return """{"current":{"temperature_2m":${hours[12] + 1.4}},"hourly":{"temperature_2m":${hours.map { it + 1.4 }},"apparent_temperature":${hours.map { it.toDouble() }},""" +
            """"precipitation_probability":${(0..23).map { if (it in rain) 80 else 0 }},"precipitation":${(0..23).map { if (it in rain) 0.6 else 0.0 }},"snowfall":${(0..23).map { null }}}}"""
    }

    @After
    fun closeAll() {
        scope.cancel()
        server.close()
        db.close()
    }

    protected suspend fun <T> Flow<T>.await(condition: (T) -> Boolean): T = withTimeout(20_000) { first(condition) }

    /** The key under which a one-piece item shows up in looks and outfits */
    protected suspend fun pieceOf(name: String): String = deckPiece(name).key

    protected suspend fun wornOf(vararg names: String): List<WornGarment> = names.map { deckPiece(it).worn }

    private suspend fun deckPiece(name: String) = garments.getAll().first { it.name == name }.toStylistDeckPieces(taxonomy.current()).single()

    /** Four tops and four bottoms, which makes 16 possible looks */
    protected suspend fun fillCloset() {
        taxonomy.seedDefaultsIfEmpty()
        providers.save(AiProviderConfig("t", "Text", apiFormat = ApiFormat.CHAT_COMPLETIONS, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-chat"))
        for (i in 1..4) for ((kind, type) in listOf("Top" to GarmentType.TOP, "Bottom" to GarmentType.PANTS)) addGarment("$kind $i", type)
    }

    protected suspend fun addGarment(name: String, type: GarmentType, tags: GarmentTags = GarmentTags()) = garments.save(
        GarmentDraft(
            name = name,
            tags = tags,
            images = listOf(DraftImage.New(images.importBytes(photo()))),
            tryOn = TryOnSpec(detected = listOf(TryOnPart(type, name = name, id = name.replace(" ", "")))),
        ),
    )

    /** What is needed to make try-on images */
    protected suspend fun addModel(gender: BodyGender = BodyGender.FEMALE): BodyProfile {
        providers.save(AiProviderConfig("p", "Images", apiFormat = ApiFormat.OPENAI_IMAGES, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-image"))
        return bodies.save(
            BodyProfile(
                "", "Me", gender, heightCm = 170f, weightKg = 60f, bustCm = 88f, waistCm = 70f, hipCm = 94f, shoulderCm = 40f, inseamCm = 78f,
                frontImage = images.importBytes(photo()).fileName, createdAt = 0, updatedAt = 0,
            ),
        )
    }

    protected fun photo(color: Int = Color.WHITE): ByteArray {
        val bitmap = Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    /**
     * [choose] gets the closet as id to name and the looks the prompt says were already shown, and gives the looks.
     * [other] answers what isn't about looks; null leaves it to [choose]. Pictures are always made.
     */
    protected fun answerWith(other: (prompt: String) -> String? = { null }, choose: (Map<String, String>, Set<Set<String>>) -> List<List<String>>) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if ("/weather/" in request.url.encodedPath) {
                    weatherRequests += request.url.query.orEmpty()
                    return forecast?.let { MockResponse.Builder().code(200).body(it).build() } ?: MockResponse.Builder().code(503).build()
                }
                if ("/images/" in request.url.encodedPath) {
                    if (failImages) return MockResponse.Builder().code(400).body("""{"error":{"message":"Your request was rejected by the safety system"}}""").build()
                    return MockResponse.Builder().code(200).body("""{"data":[{"b64_json":"${Base64.getEncoder().encodeToString(photo(Color.BLUE))}"}]}""").build()
                }
                val messages = LenientJson.parseToJsonElement(request.body!!.utf8()).jsonObject.getValue("messages").jsonArray
                val content = messages.last().jsonObject.getValue("content")
                val prompt = runCatching { content.jsonPrimitive.content }.getOrElse {
                    content.jsonArray.mapNotNull { part -> part.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("\n")
                }
                prompts += prompt
                val closet = closetIn(prompt)
                val shown = prompt.substringAfter("Already shown:", "").lines().filter { it.trim().startsWith("- g") }.map { it.trim().removePrefix("- ").split(" + ").toSet() }.toSet()
                val answer = other(prompt) ?: if (closet.isEmpty()) "{}" else buildJsonObject {
                    putJsonArray("outfits") {
                        choose(closet, shown).forEach { look -> addJsonObject { put("title", "Look"); put("garment_ids", look.joinToString(",")); putJsonObject("tuck") { look.forEach { put(it, "half") } } } }
                    }
                }.toString()
                return MockResponse.Builder().code(200).body(
                    buildJsonObject { putJsonArray("choices") { addJsonObject { putJsonObject("message") { put("content", answer) } } } }.toString(),
                ).build()
            }
        }
    }

    /** The clothes a prompt lists, as id to name */
    protected fun closetIn(prompt: String): Map<String, String> =
        Regex("- id=\"(\\w+)\" \\| name=\"([^\"]+)\"").findAll(prompt).associate { it.groupValues[1] to it.groupValues[2] }
}
