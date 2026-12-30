package io.github.nix18.wardrobe.data.tryon

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.nix18.wardrobe.core.ai.AiFeature
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyProfile
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.ai.AiLogBuffer
import io.github.nix18.wardrobe.data.ai.AiService
import io.github.nix18.wardrobe.data.ai.AiUsageRepository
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
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.PromptRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.security.SecretCipher
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.tasks.ImageTaskRunner
import io.github.nix18.wardrobe.data.vector.VectorIndexManager
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

/**
 * The whole chain with a fake image service: a drawn thumbnail replaces the photo on the wardrobe card,
 * but thumbnails and try-ons are always made from the user's own photo.
 * The photo is red, the model is green, and everything the service draws is blue.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class ReferencePhotoTest {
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
    private val bodies = BodyProfileRepository(db.bodyProfileDao(), images)
    private val outfits = OutfitRepository(db.outfitDao(), images)
    private val ai = AiService(http, providers, PromptRepository(db.promptOverrideDao()), taxonomy, images, AiLogBuffer(), settings, usage)
    private val runner = ImageTaskRunner()
    private val catalog = CatalogGenerator(scope, ai, images, garments, settings, runner)
    private val tryOns = TryOnGenerator(
        scope, ai, images, bodies, outfits, garments, taxonomy,
        PoseRepository(db.poseTemplateDao(), images), BackgroundRepository(db.backgroundDao(), images), runner,
    )

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
        db.close()
    }

    @Test
    fun tryOnUsesThePhotoEvenWhenTheCardShowsADrawnThumbnail() = runBlocking {
        taxonomy.seedDefaultsIfEmpty()
        providers.save(AiProviderConfig("p", "Images", apiFormat = ApiFormat.OPENAI_IMAGES, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-image"))
        val shirt = garments.save(
            GarmentDraft(
                name = "Red shirt",
                images = listOf(DraftImage.New(images.importBytes(picture(Color.RED)))),
                tryOn = TryOnSpec(detected = listOf(TryOnPart(GarmentType.TOP, name = "Red shirt", id = "shirt"))),
            ),
        )
        val photo = assertNotNull(shirt.coverImage).fileName

        // Draw the thumbnail
        server.enqueue(drawnPicture())
        catalog.generate(shirt.id)
        val drawn = garments.observe(shirt.id).firstWhere { it?.catalogImage != null }!!
        assertEquals(listOf("red"), server.next().pictureColors(), "the thumbnail is drawn from the photo")
        assertEquals(photo, drawn.coverImage?.fileName, "the photo itself stays")
        assertTrue(images.exists(photo))
        val card = garments.summaries.firstWhere { list -> list.any { it.catalogThumb } }.single()
        assertEquals("blue", colorOf(images.file(card.thumbName!!).readBytes()), "the card shows the drawn thumbnail")

        // Try it on
        val model = bodies.save(BodyProfile("", "Me", heightCm = 170f, weightKg = 60f, bustCm = 88f, waistCm = 70f, hipCm = 94f, shoulderCm = 40f,
            inseamCm = 78f, frontImage = images.importBytes(picture(Color.GREEN)).fileName, createdAt = 0, updatedAt = 0))
        server.enqueue(drawnPicture())
        assertNotNull(tryOns.start(model.id, listOf(WornGarment(shirt.id)), note = ""))
        val unfinished = tryOns.jobs.firstWhere { list -> list.all { it.error != null } }
        assertEquals(emptyList(), unfinished.map { it.error })
        val outfit = outfits.outfits.firstWhere { it.isNotEmpty() }.single()
        assertEquals(listOf("green", "red"), server.next().pictureColors(), "model first, then the photo of the shirt")
        assertEquals(2, server.requestCount, "one request per picture")
        assertNotNull(outfit.frontImage)
        assertNull(outfit.sideImage)
        assertNull(outfit.backImage)

        // Both calls are on the usage page
        val totals = usage.totals(0).firstWhere { it.size == 2 }.associateBy { it.feature }
        listOf(AiFeature.THUMBNAIL, AiFeature.TRY_ON).forEach { feature ->
            val total = totals.getValue(feature.name)
            assertEquals(1, total.images)
            assertEquals(1300, total.tokens)
            assertEquals(1, total.unpriced, "an unknown service has no known price")
        }
    }

    @Test
    fun aRateLimitOnlyDelaysTheThumbnails() = runBlocking {
        val shirts = savedShirts(4)
        catalog.rateLimitWaitMs = 50
        repeat(3) { server.enqueue(refused("rate_limit_exceeded", "Rate limit reached for images per minute")) }
        repeat(4) { server.enqueue(drawnPicture()) }

        catalog.generateAll(shirts)
        garments.summaries.firstWhere { list -> list.size == 4 && list.all { it.catalogThumb } }
        catalog.jobs.firstWhere { it.isEmpty() }
        assertEquals(7, server.requestCount, "each refused picture is asked for once more")
    }

    @Test
    fun anEmptyBalanceStopsTheThumbnailsThatAreWaiting() = runBlocking {
        val shirts = savedShirts(8)
        repeat(8) { server.enqueue(refused("insufficient_quota", "You exceeded your current quota, please check your plan and billing details.")) }

        catalog.generateAll(shirts)
        val jobs = catalog.jobs.firstWhere { list -> list.size == 8 && list.values.all { it.error != null } }
        assertTrue(jobs.values.all { "your credit has run out" in it.error.orEmpty() }, jobs.values.map { it.error }.toString())
        assertTrue(server.requestCount < 8, "the rest isn't tried: ${server.requestCount}")
        assertTrue(garments.summaries.first().none { it.catalogThumb })
    }

    private suspend fun savedShirts(count: Int): List<String> {
        taxonomy.seedDefaultsIfEmpty()
        providers.save(AiProviderConfig("p", "Images", apiFormat = ApiFormat.OPENAI_IMAGES, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-image", maxRetries = 0))
        return List(count) { garments.save(GarmentDraft(name = "Shirt $it", images = listOf(DraftImage.New(images.importBytes(picture(Color.rgb(200, it, 0))))))).id }
    }

    private fun refused(code: String, message: String) =
        MockResponse.Builder().code(429).body("""{"error":{"message":"$message","type":"$code","code":"$code"}}""").build()

    private suspend fun <T> Flow<T>.firstWhere(condition: (T) -> Boolean): T = withTimeout(20_000) { first(condition) }

    private fun picture(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }

    private fun drawnPicture() = MockResponse.Builder().code(200).body(
        """{"data":[{"b64_json":"${Base64.getEncoder().encodeToString(picture(Color.BLUE))}"}],""" +
            """"usage":{"input_tokens":1100,"output_tokens":200,"input_tokens_details":{"text_tokens":100,"image_tokens":1000}}}""",
    ).build()

    private fun MockWebServer.next(): RecordedRequest = assertNotNull(takeRequest(5, TimeUnit.SECONDS))

    /** The dominant color of each uploaded picture, in order */
    private fun RecordedRequest.pictureColors(): List<String> {
        val boundary = headers["Content-Type"]!!.substringAfter("boundary=")
        return String(body!!.toByteArray(), Charsets.ISO_8859_1).split("--$boundary")
            .filter { Regex("name=\"image(\\[])?\"").containsMatchIn(it.substringBefore("\r\n\r\n")) }
            .map { colorOf(it.substringAfter("\r\n\r\n").removeSuffix("\r\n").toByteArray(Charsets.ISO_8859_1)) }
    }

    private fun colorOf(bytes: ByteArray): String {
        val bitmap = assertNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        return mapOf("red" to Color.red(pixel), "green" to Color.green(pixel), "blue" to Color.blue(pixel)).maxBy { it.value }.key
    }
}
