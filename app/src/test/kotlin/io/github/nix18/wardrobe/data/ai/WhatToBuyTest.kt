package io.github.nix18.wardrobe.data.ai

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.nix18.wardrobe.core.ai.ShoppingSuggestion
import io.github.nix18.wardrobe.core.model.AiProviderConfig
import io.github.nix18.wardrobe.core.model.ApiFormat
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.data.db.AppDatabase
import io.github.nix18.wardrobe.data.image.ImageStore
import io.github.nix18.wardrobe.data.repo.AiProviderRepository
import io.github.nix18.wardrobe.data.repo.BodyProfileRepository
import io.github.nix18.wardrobe.data.repo.DraftImage
import io.github.nix18.wardrobe.data.repo.GarmentDraft
import io.github.nix18.wardrobe.data.repo.GarmentRepository
import io.github.nix18.wardrobe.data.repo.OutfitRepository
import io.github.nix18.wardrobe.data.repo.PromptRepository
import io.github.nix18.wardrobe.data.repo.TaxonomyRepository
import io.github.nix18.wardrobe.data.security.SecretCipher
import io.github.nix18.wardrobe.data.settings.SavedShopping
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.vector.VectorIndexManager
import io.github.nix18.wardrobe.data.weather.WeatherRepository
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "What to buy next" with a pretended AI service: ideas pile up instead of replacing each other */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class WhatToBuyTest {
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
    private val outfits = OutfitRepository(db.outfitDao(), images)
    private val bodies = BodyProfileRepository(db.bodyProfileDao(), images)
    private val wearer = Wearer(settings, outfits, bodies)
    private val ai = AiService(http, providers, PromptRepository(db.promptOverrideDao()), taxonomy, images, AiLogBuffer(), settings, usage, wearer)
    private fun shop() = ShoppingCoordinator(scope, ai, garments, taxonomy, settings, WeatherRepository(scope, http, settings))

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
        db.close()
    }

    @Test
    fun newIdeasAreAddedAndTheOldOnesStay() = runBlocking {
        fillCloset()
        // Saved by the version before this one, with the wish and time next to the list
        settings.saveShoppingResult(SavedShopping("Office", 1000, listOf(ShoppingSuggestion("Navy blazer"), ShoppingSuggestion("Loafers"))))
        val shop = shop()
        shop.state.first { it.suggestions.size == 2 }

        shop.setWish("Winter coat")
        // Repeats one that is on the list
        reply("Camel coat", "navy blazer", "Wool scarf")
        shop.ask()
        assertEquals(listOf("Navy blazer", "Loafers", "Camel coat", "Wool scarf"), shop.titles())
        assertEquals(listOf("Office", "Office", "Winter coat", "Winter coat"), shop.state.value.suggestions.map { it.wish })
        assertEquals(1000, shop.state.value.suggestions.first().at)
        val prompt = body()
        assertTrue("Navy blazer; Loafers" in prompt && "Winter coat" in prompt)

        // A removed idea stays away, also after a restart
        shop.remove("Loafers")
        withTimeout(10_000) { while (settings.shoppingResult()?.removed != listOf("Loafers")) delay(10) }
        val reopened = shop()
        reopened.state.first { it.suggestions.isNotEmpty() }
        assertEquals(listOf("Navy blazer", "Camel coat", "Wool scarf"), reopened.titles())
        reply("Loafers", "Belt")
        reopened.ask()
        assertEquals(listOf("Navy blazer", "Camel coat", "Wool scarf", "Belt"), reopened.titles())
        assertTrue("Loafers; Navy blazer" in body())

        // Nothing new: the list stays and the user hears why
        reply("Belt")
        reopened.ask()
        assertTrue("no new ideas" in assertNotNull(reopened.state.value.error))
        assertEquals(4, reopened.titles().size)
        reply("Umbrella")
        reopened.ask()
        assertNull(reopened.state.value.error)
        assertEquals(5, reopened.titles().size)
    }

    @Test
    fun ideasFitTheOneWhoWearsThem() = runBlocking {
        fillCloset()
        bodies.seedDefaultsIfEmpty()
        // The settings of another test are still there
        settings.saveShoppingResult(SavedShopping())
        val shop = shop()
        // The app comes with a woman as the default model, which says nothing about its user
        assertEquals(BodyGender.NEUTRAL, wearer.current())
        reply("Umbrella")
        shop.ask()
        assertTrue("don't assume a woman" in body())
        assertEquals("Umbrella", shop.state.value.suggestions.single().search)

        // Trying clothes on a man does
        outfits.save(Outfit(id = "", name = "", bodyProfileId = "body-default-male", garmentIds = listOf("x"), frontImage = "a.jpg", createdAt = 5, updatedAt = 5))
        assertEquals(BodyGender.MALE, wearer.current())
        reply("Backpack", "Women's tote bag")
        shop.ask()
        body().let {
            assertTrue("The clothes are for a man" in it && "No women's handbags" in it, it)
        }
        assertEquals(listOf("Umbrella", "men's Backpack", "Women's tote bag"), shop.state.value.suggestions.map { it.search })

        // What the user says counts most, but an outfit is judged for the model who wears it
        wearer.choose(BodyGender.FEMALE)
        assertEquals(BodyGender.FEMALE, wearer.current())
        assertEquals(BodyGender.MALE, wearer.of("body-default-male"))
        assertEquals(BodyGender.FEMALE, wearer.of("deleted"))
        reply("Belt")
        shop.ask()
        assertTrue("The clothes are for a woman" in body())

        // Something the user has isn't suggested again
        reply("Top 0", "Sun hat")
        shop.ask()
        assertTrue("Sun hat" in shop.titles() && "Top 0" !in shop.titles(), shop.titles().toString())

        // A whole round goes at once and doesn't come back
        val second = shop.state.value.suggestions[1].at
        shop.removeRound(second)
        assertTrue("Backpack" !in shop.titles() && "Umbrella" in shop.titles(), shop.titles().toString())
        assertTrue("Backpack" in shop.state.value.removed)
    }

    private fun ShoppingCoordinator.titles() = state.value.suggestions.map { it.title }

    private suspend fun ShoppingCoordinator.ask() {
        suggest()
        withTimeout(20_000) { state.first { !it.generating } }
    }

    private fun body(): String = assertNotNull(server.takeRequest(5, TimeUnit.SECONDS)).body!!.utf8()

    private fun reply(vararg titles: String) {
        val answer = buildJsonObject { putJsonArray("suggestions") { titles.forEach { addJsonObject { put("title", it) } } } }
        server.enqueue(
            MockResponse.Builder().code(200).body(
                buildJsonObject { putJsonArray("choices") { addJsonObject { putJsonObject("message") { put("content", answer.toString()) } } } }.toString(),
            ).build(),
        )
    }

    private suspend fun fillCloset() {
        taxonomy.seedDefaultsIfEmpty()
        providers.save(AiProviderConfig("t", "Text", apiFormat = ApiFormat.CHAT_COMPLETIONS, baseUrl = server.url("/v1").toString(), apiKey = "", model = "test-chat"))
        val photo = ByteArrayOutputStream().also { Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        repeat(3) {
            garments.save(
                GarmentDraft(
                    name = "Top $it", images = listOf(DraftImage.New(images.importBytes(photo))),
                    tryOn = TryOnSpec(detected = listOf(TryOnPart(GarmentType.TOP, name = "Top $it", id = "top$it"))),
                ),
            )
        }
    }
}
