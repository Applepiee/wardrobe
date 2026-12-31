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
import io.github.nix18.wardrobe.core.model.ColorAdjust
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.core.model.WornGarment
import io.github.nix18.wardrobe.data.ai.AiLogBuffer
import io.github.nix18.wardrobe.data.ai.AiService
import io.github.nix18.wardrobe.data.ai.AiUsageRepository
import io.github.nix18.wardrobe.data.ai.CloseUpReader
import io.github.nix18.wardrobe.data.ai.LookHistory
import io.github.nix18.wardrobe.data.ai.OutfitTagger
import io.github.nix18.wardrobe.data.ai.Wearer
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
import io.github.nix18.wardrobe.data.store.StoreRepository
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
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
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
    private val ai = AiService(http, providers, PromptRepository(db.promptOverrideDao()), taxonomy, images, AiLogBuffer(), settings, usage, Wearer(settings, outfits, bodies))
    private val runner = ImageTaskRunner()
    private val closeUps = CloseUpReader(ai, garments)
    private val catalog = CatalogGenerator(scope, ai, images, garments, settings, runner, closeUps)
    private val tagger = OutfitTagger(scope, ai, outfits, garments, taxonomy, settings, LookHistory(settings))
    private val tryOns = TryOnGenerator(
        scope, ai, images, bodies, outfits, garments, StoreRepository(db.storeItemDao(), images), taxonomy,
        PoseRepository(db.poseTemplateDao(), images), BackgroundRepository(db.backgroundDao(), images), runner, closeUps, tagger,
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

    /** Red is the whole shirt, blue the close-up, green the model */
    @Test
    fun aCloseUpIsLookedAtOnceAndThenSentWithItsDescription() = runBlocking {
        taxonomy.seedDefaultsIfEmpty()
        saveImageService()
        providers.save(AiProviderConfig("t", "Text", apiFormat = ApiFormat.CHAT_COMPLETIONS, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-chat"))
        val shirt = garments.save(shirtDraft(DraftImage.New(images.importBytes(picture(Color.RED))), DraftImage.New(images.importBytes(picture(Color.BLUE)))))
        assertEquals(listOf(null, null), shirt.images.map { it.closeUp }, "nobody has looked yet")

        server.enqueue(answer("""{"close_up": true, "texture": "Chunky waffle knit with a matt surface."}"""))
        server.enqueue(drawnPicture())
        catalog.generate(shirt.id)
        val drawn = garments.observe(shirt.id).firstWhere { it?.catalogImage != null }!!
        assertEquals(listOf(null, true), drawn.images.map { it.closeUp })
        assertEquals("Chunky waffle knit with a matt surface.", drawn.images[1].texture)
        assertTrue(server.next().url.encodedPath.endsWith("/chat/completions"))
        val thumbnail = server.next()
        assertEquals(listOf("red", "blue"), thumbnail.pictureColors())
        thumbnail.text().let {
            assertTrue("Image 1: the whole item" in it, it.take(3000))
            assertTrue("Image 2: close-up of the fabric of the item: the same item as above, not an extra garment. It shows: Chunky waffle knit" in it)
        }

        val model = savedModel()
        garments.updateTagsForTest(shirt.id)
        server.enqueue(drawnPicture())
        server.enqueue(answer("""{"title": "Red waffle shirt", "description": "A red shirt.", "occasions": ["Everyday", "gala"], "weather": ["cool"], "styles": ["casual"]}"""))
        assertNotNull(tryOns.start(model.id, listOf(WornGarment(shirt.id)), note = ""))
        val outfit = outfits.outfits.firstWhere { list -> list.any { it.tags != null } }.single()
        val tryOn = server.next()
        assertEquals(listOf("green", "red", "blue"), tryOn.pictureColors(), "model, shirt, close-up")
        assertTrue("Image 3: close-up of the fabric of “Red shirt”" in tryOn.text())
        assertTrue("exactly 1 separate item" in tryOn.text(), "the close-up is no second garment")

        // The finished outfit is described from its picture, together with what the wardrobe knows about the pieces
        assertEquals(OutfitTags("Red waffle shirt", "A red shirt.", listOf("everyday"), listOf("cool"), listOf("casual")), outfit.tags)
        assertEquals("Red waffle shirt", outfit.displayName)
        val described = server.next().body!!.utf8()
        assertTrue("1. Red shirt; material: wool" in described, described.take(1500))
        assertEquals(4, server.requestCount, "the close-up was only looked at once")

        // What the user taps stays until they ask for a new description
        outfits.update(outfit.id) { it.copy(tags = it.tags!!.toggle(Occasion.WORK)) }
        tagger.onOutfitReady("gone")
        assertEquals(listOf("everyday", "work"), outfits.get(outfit.id)!!.tags!!.occasions)
        server.enqueue(answer("""{"title": "Red shirt", "description": "Red.", "occasions": ["home"], "weather": []}"""))
        tagger.describe(listOf(outfit.id))
        assertEquals(listOf("home"), outfits.outfits.firstWhere { it.single().tags?.title == "Red shirt" }.single().tags!!.occasions)

        // A failure is shown and changes nothing
        server.enqueue(answer("{}"))
        tagger.describe(listOf(outfit.id))
        assertTrue(tagger.state.firstWhere { it.running.isEmpty() && it.failed.isNotEmpty() }.failed.keys == setOf(outfit.id))
        assertTrue(outfits.get(outfit.id)!!.tags!!.title == "Red shirt")
    }

    private suspend fun GarmentRepository.updateTagsForTest(id: String) =
        save(GarmentDraft.from(get(id)!!).let { it.copy(tags = it.tags.with(TagDimension.MATERIAL, listOf("wool"))) })

    /** No text service: both photos still go along. A photo the user says is no close-up stays home. */
    @Test
    fun theUserDecidesWhatIsACloseUp() = runBlocking {
        taxonomy.seedDefaultsIfEmpty()
        saveImageService()
        val open = garments.save(shirtDraft(DraftImage.New(images.importBytes(picture(Color.RED))), DraftImage.New(images.importBytes(picture(Color.BLUE)))))
        server.enqueue(drawnPicture())
        catalog.generate(open.id)
        garments.observe(open.id).firstWhere { it?.catalogImage != null }
        val request = server.next()
        assertEquals(listOf("red", "blue"), request.pictureColors())
        assertTrue("another photo of the item, probably a close-up" in request.text())

        val back = garments.save(shirtDraft(DraftImage.New(images.importBytes(picture(Color.RED))), DraftImage.New(images.importBytes(picture(Color.BLUE))).seenAs(false)))
        server.enqueue(drawnPicture())
        catalog.generate(back.id)
        garments.observe(back.id).firstWhere { it?.catalogImage != null }
        assertEquals(listOf("red"), server.next().pictureColors())
    }

    @Test
    fun correctedColorsAreSentAndTheOriginalIsNeverTouched() = runBlocking {
        taxonomy.seedDefaultsIfEmpty()
        saveImageService()
        val shirt = garments.save(shirtDraft(DraftImage.New(images.importBytes(picture(Color.rgb(170, 150, 120))))))
        val original = shirt.coverImage!!.fileName
        val bytes = images.file(original).readBytes()
        server.enqueue(drawnPicture())
        catalog.generate(shirt.id)
        val thumbnail = garments.observe(shirt.id).firstWhere { it?.catalogImage != null }!!.catalogImage!!
        assertEquals(listOf("red"), server.next().pictureColors(), "yellow light")

        val cooler = assertNotNull(garments.recolor(shirt.id, mapOf(shirt.coverImage!!.id to ColorAdjust(warmth = -0.9f))))
        val first = cooler.coverImage!!
        assertEquals(shirt.coverImage!!.id, first.id)
        assertEquals(original, first.originalFile)
        assertTrue(first.fileName != original)
        assertEquals("blue", colorOf(images.file(first.fileName).readBytes()))
        assertNull(cooler.catalogImage, "the thumbnail with the old colors is gone")
        assertTrue(gone(thumbnail))

        // Correcting it again starts from the original and leaves no copies behind
        val adjust = ColorAdjust(warmth = -0.8f, tint = 0.1f)
        val second = assertNotNull(garments.recolor(shirt.id, mapOf(first.id to adjust))).coverImage!!
        assertEquals(original to adjust, second.originalFile to second.adjust)
        assertTrue(gone(first.fileName) && images.exists(second.fileName))

        // An ordinary edit and the cleanup at the start of the app keep both files
        garments.save(GarmentDraft.from(garments.get(shirt.id)!!).copy(name = "Renamed"))
        listOf(original, second.fileName).forEach { images.file(it).setLastModified(1) }
        images.cleanupUnreferenced(db.imageReferenceDao().all())
        assertTrue(images.exists(original) && images.exists(second.fileName))
        assertTrue(bytes.contentEquals(images.file(original).readBytes()), "not one byte changed")

        server.enqueue(drawnPicture())
        catalog.generate(shirt.id)
        garments.observe(shirt.id).firstWhere { it?.catalogImage != null }
        assertEquals(listOf("blue"), server.next().pictureColors(), "the corrected photo is sent")

        val restored = assertNotNull(garments.recolor(shirt.id, mapOf(first.id to ColorAdjust()))).coverImage!!
        assertEquals(original, restored.fileName)
        assertNull(restored.originalFile)
        assertNull(restored.adjust)
        assertTrue(images.exists(original))
        assertTrue(gone(second.fileName))

        garments.recolor(shirt.id, mapOf(first.id to adjust))
        val files = garments.get(shirt.id)!!.coverImage!!.files
        garments.delete(shirt.id)
        assertEquals(2, files.size)
        assertTrue(files.all { gone(it) }, "deleting the item deletes both")
    }

    /** One tap on the item's page is enough: the next thumbnail and try-on know the fit */
    @Test
    fun theFitTagReachesBothGenerators() = runBlocking {
        taxonomy.seedDefaultsIfEmpty()
        saveImageService()
        val shirt = garments.save(shirtDraft(DraftImage.New(images.importBytes(picture(Color.RED)))))
        garments.setFit(shirt.id, "slim")
        garments.setFit(shirt.id, "loose")
        assertEquals(listOf("loose"), garments.get(shirt.id)!!.tags[TagDimension.FIT])
        server.enqueue(drawnPicture())
        catalog.generate(shirt.id)
        garments.observe(shirt.id).firstWhere { it?.catalogImage != null }
        assertTrue("Fit when worn: loose" in server.next().text())

        val model = savedModel()
        server.enqueue(drawnPicture())
        assertNotNull(tryOns.start(model.id, listOf(WornGarment(shirt.id)), note = ""))
        outfits.outfits.firstWhere { it.isNotEmpty() }
        assertTrue("Fit: loose — hangs away" in server.next().text())

        garments.setFit(shirt.id, null)
        assertEquals(emptyList(), garments.get(shirt.id)!!.tags[TagDimension.FIT])
        assertTrue(garments.get(shirt.id)!!.catalogImage != null, "the thumbnail stays until it is drawn again")
    }

    /** An outfit remembers its photos; trying it on again uses the colors they have now */
    @Test
    fun tryingAnOutfitOnAgainUsesTheCorrectedColors() = runBlocking {
        taxonomy.seedDefaultsIfEmpty()
        saveImageService()
        val shirt = garments.save(shirtDraft(DraftImage.New(images.importBytes(picture(Color.rgb(170, 150, 120))))))
        val model = savedModel()
        server.enqueue(drawnPicture())
        assertNotNull(tryOns.start(model.id, listOf(WornGarment(shirt.id)), note = ""))
        val outfit = outfits.outfits.firstWhere { it.isNotEmpty() }.single()
        assertEquals(listOf("green", "red"), server.next().pictureColors())

        // Corrected twice: neither the original nor the first correction is what goes along
        repeat(2) { garments.recolor(shirt.id, mapOf(shirt.coverImage!!.id to ColorAdjust(warmth = -0.7f - it * 0.1f))) }
        server.enqueue(drawnPicture())
        assertNotNull(tryOns.start(model.id, outfit.worn, note = ""))
        val again = outfits.outfits.firstWhere { it.size == 2 }.first { it.id != outfit.id }
        assertEquals(listOf("green", "blue"), server.next().pictureColors())
        assertEquals(garments.get(shirt.id)!!.coverImage!!.fileName, again.worn.single().sourceFile)

        // A deleted item can still be tried on from the photo the outfit kept
        garments.delete(shirt.id)
        assertTrue(images.exists(again.worn.single().sourceFile!!))
    }

    /** Windows can't delete a picture that was just decoded, Android can. There it only has to be free for the cleanup at the start of the app. */
    private suspend fun gone(file: String): Boolean =
        !images.exists(file) || System.getProperty("os.name").startsWith("Windows") && file !in db.imageReferenceDao().all()

    private suspend fun saveImageService() =
        providers.save(AiProviderConfig("p", "Images", apiFormat = ApiFormat.OPENAI_IMAGES, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-image"))

    private fun shirtDraft(vararg photos: DraftImage) = GarmentDraft(
        name = "Red shirt",
        images = photos.toList(),
        tryOn = TryOnSpec(detected = listOf(TryOnPart(GarmentType.TOP, name = "Red shirt", id = "shirt"))),
    )

    private suspend fun savedModel() = bodies.save(BodyProfile("", "Me", heightCm = 170f, weightKg = 60f, bustCm = 88f, waistCm = 70f, hipCm = 94f, shoulderCm = 40f,
        inseamCm = 78f, frontImage = images.importBytes(picture(Color.GREEN)).fileName, createdAt = 0, updatedAt = 0))

    private fun answer(content: String) = MockResponse.Builder().code(200).body(
        buildJsonObject { putJsonArray("choices") { addJsonObject { putJsonObject("message") { put("content", content) } } } }.toString(),
    ).build()

    private fun RecordedRequest.text(): String = body!!.utf8()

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
