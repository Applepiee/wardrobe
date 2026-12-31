package io.github.nix18.wardrobe.data.ai

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import io.github.nix18.wardrobe.core.ai.AiOutfitProposal
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.data.background.BackgroundGenerator
import io.github.nix18.wardrobe.data.pose.PoseDetector
import io.github.nix18.wardrobe.data.tryon.ModelImageGenerator
import io.github.nix18.wardrobe.ui.looks.LooksHost
import io.github.nix18.wardrobe.ui.looks.LooksViewModel
import io.github.nix18.wardrobe.ui.looks.latestFirst
import io.github.nix18.wardrobe.ui.tryon.TryOnRequests
import io.github.nix18.wardrobe.ui.garment.GarmentDetailScreen
import io.github.nix18.wardrobe.ui.garment.GarmentDetailViewModel
import io.github.nix18.wardrobe.ui.theme.WardrobeTheme
import io.github.nix18.wardrobe.ui.tryon.TryOnViewModel
import io.github.nix18.wardrobe.ui.tryon.replaceWearNote
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
class StyleMeTest : WithCloset() {
    @get:Rule
    val compose = createComposeRule()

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
    fun theLooksAreStillThereAfterARestart() = runBlocking {
        fillCloset()
        var round = 0
        answerWith { closet, _ -> closet.entries.associate { it.value to it.key }.let { ids -> (round++).let { r -> (1..3).map { listOf(ids.getValue("Top ${r % 4 + 1}"), ids.getValue("Bottom $it")) } } } }
        val stylist = stylist()
        stylist.generate(wishOverride = "Chic Work")
        val work = stylist.state.value.proposals
        stylist.generate(wishOverride = "Weekend")
        stylist.generate()
        val open = stylist.state.value
        assertEquals(6 to 3, open.proposals.size to open.activeIndex)

        // The last list opens where it was, for free, and the one before it can be looked up
        val reopened = stylist()
        reopened.restore()
        assertEquals(open, reopened.state.value.copy(checkedIdsByProposal = open.checkedIdsByProposal))
        assertEquals(3, prompts.size)
        suspend fun remembered() = history.looks.first().map { it.look }.filter { it in work + open.proposals }
        assertEquals(work + open.proposals, remembered())
        assertEquals("Chic Work", history.looks.first().first { it.look == work[0] }.wish)

        // More of them go into the same list, and nothing that was started already is replaced
        reopened.generate()
        assertEquals(9, reopened.state.value.proposals.size)
        assertEquals(1, history.lastList().map { it.list }.distinct().size)
        assertEquals(9, history.lastList().size)
        reopened.restore()
        assertEquals(9, reopened.state.value.proposals.size)

        // A look that is removed may come back; the others still don't
        assertTrue(work[0].garmentIds in history.seen())
        history.forget(history.looks.first().first { it.look == work[0] })
        assertTrue(work[0].garmentIds !in history.seen() && work[1].garmentIds in history.seen())
        // When there is nothing new left, they may all come back, and are still there to look up
        history.allowAgain()
        assertEquals(emptyList(), history.seen())
        assertEquals(work.drop(1) + open.proposals, remembered())
    }

    @Test
    fun theLooksOfTheVersionBeforeAreFoundAgain() = runBlocking {
        fillCloset()
        val old = listOf(listOf(pieceOf("Top 1"), pieceOf("Bottom 1")), listOf(pieceOf("Top 2"), pieceOf("Bottom 2")))
        settings.pretendVersion132(old)
        assertEquals(old, history.seen())
        assertEquals(old, history.looks.first().map { it.look.garmentIds })
        history.add(listOf(EarlierLook(AiOutfitProposal("New", "", "", listOf(pieceOf("Top 3"), pieceOf("Bottom 3"))), at = 5)))
        assertEquals(listOf("New", "", ""), latestFirst(history.looks.first()).map { it.look.title })
        assertEquals(old.reversed(), latestFirst(history.looks.first()).drop(1).map { it.look.garmentIds })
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
        val coordinator = stylist()
        val page = GarmentDetailViewModel(SavedStateHandle(mapOf("id" to shirt.id)), garments, images, taxonomy, catalog, providers, outfits)
        val looks = LooksViewModel(ratings, outfits, tryOns, starter, requests, coordinator, taxonomy, providers, history,
            OutfitRechecker(scope, ai, outfits, garments, taxonomy, settings, ratings, providers, usage, tagger, starter), weather)
        compose.setContent {
            WardrobeTheme {
                LooksHost(onOpenTryOn = { prepared = true }, onOpenOutfit = {}, onOpenPiece = { _, _ -> }, onOpenAiSettings = {}, viewModel = looks, withConsent = { it() }) {
                    GarmentDetailScreen(onBack = {}, onEdit = {}, onTryOn = {}, onOpenOutfit = { openedOutfit = it }, viewModel = page)
                }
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
            assertTrue(System.nanoTime() < end, "no looks: ${coordinator.state.value}")
            compose.mainClock.advanceTimeBy(100)
            Thread.sleep(10)
        }
        compose.mainClock.autoAdvance = true
        assertTrue(shown("Front tuck"))

        // The look is rated and queued without leaving it
        compose.onNodeWithContentDescription("I like this outfit").performClick()
        compose.waitUntil(20_000) { compose.waitForIdle(); looks.state.value.ratings.values.singleOrNull() == true }
        compose.onNodeWithText("Add to queue").performClick()
        compose.waitUntil(20_000) { shown("Set up an image service first.") }
        runBlocking { addModel() }
        compose.onNodeWithText("Add to queue").performClick()
        compose.waitUntil(20_000) { shown("See try-on") }
        val made = runBlocking { outfits.outfits.await { it.size == 3 } }.first { it.id != "with" && it.id != "without" }
        assertEquals(setOf(shirt.id), made.garmentIds.filter { it == shirt.id }.toSet())
        assertEquals("Top 3: only the front tucked in.", made.note)
        assertTrue(!prepared, "still on the page of the shirt")

        compose.onNodeWithText("Try On Selected (2)").performClick()
        compose.waitForIdle()
        assertTrue(prepared)
        val prefill = requests.prefill.value!!
        assertEquals(listOf(shirt.id), prefill.items.map { it.garmentId }.filter { it == shirt.id })
        assertEquals(2, prefill.items.size)
        // The AI said so for the trousers too, which makes no sense
        assertEquals("Top 3: only the front tucked in.", prefill.wearNote)
        assertEquals(1, prompts.count { closetIn(it).isNotEmpty() })
    }

    /** The page opens while the look is already waiting, just like after "Try On Selected" in the wardrobe */
    @Test
    fun theTryOnOpensWithTheLookAndItsNote() {
        val keys = runBlocking { fillCloset(); wornOf("Top 1", "Bottom 1", "Top 2") }
        val requests = TryOnRequests().apply { prefillGarments(keys.take(2), "Top 1: tucked in at the waist.") }
        val page = TryOnViewModel(
            context, SavedStateHandle(), bodies, outfits, garments, taxonomy, providers, tryOns, ModelImageGenerator(scope, ai, bodies, images, runner),
            poses, backgrounds, BackgroundGenerator(scope, ai, images, backgrounds, runner), PoseDetector(images), runner, requests, settings, starter,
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
}
