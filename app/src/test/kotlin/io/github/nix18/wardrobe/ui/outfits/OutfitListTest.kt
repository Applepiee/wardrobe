package io.github.nix18.wardrobe.ui.outfits

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.OutfitRating
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.PieceChange
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.data.ai.ChangedPiece
import io.github.nix18.wardrobe.data.ai.OutfitChanges
import io.github.nix18.wardrobe.data.repo.Ratings
import io.github.nix18.wardrobe.data.weather.DayWeather
import io.github.nix18.wardrobe.data.weather.Today
import io.github.nix18.wardrobe.data.weather.WeatherPlace
import io.github.nix18.wardrobe.ui.looks.LocalLookTools
import io.github.nix18.wardrobe.ui.looks.LookTools
import io.github.nix18.wardrobe.ui.theme.WardrobeTheme
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w390dp-h1600dp-xhdpi")
class OutfitListTest {
    @get:Rule val compose = createComposeRule()

    private fun outfit(id: String, vararg weather: String, score: Int? = null) =
        Outfit(id, id, garmentIds = listOf("$id top", "$id bottom"), createdAt = 0, updatedAt = 0, frontImage = "$id.jpg", tags = OutfitTags(id, "Worn.", listOf("work"), weather.toList(), score = score))

    private fun rated(vararg ratings: Pair<Outfit, Boolean>): Ratings = ratings.associate { (outfit, liked) -> OutfitRating.idOf(outfit.pieceKeys) to liked }

    private val suit = outfit("suit", "cool", "cold", score = 70)
    private val sweater = outfit("sweater", "cold", score = 90)
    private val liked = outfit("liked", "cold", score = 60)
    private val shirt = outfit("shirt", "warm", score = 95)
    private val linen = outfit("linen", "hot", "warm", score = 99)
    private val clash = outfit("clash", "cold")
    private val bad = outfit("bad", "cold")
    private val all = listOf(suit, sweater, liked, shirt, linen, clash, bad)
    private val seasons = mapOf(
        "suit" to setOf(Season.AUTUMN, Season.WINTER), "sweater" to setOf(Season.WINTER), "liked" to setOf(Season.WINTER), "shirt" to Season.entries.toSet(),
        "linen" to setOf(Season.SPRING, Season.SUMMER), "clash" to emptySet(), "bad" to setOf(Season.WINTER),
    )
    private val cold = Today(Season.WINTER, WeatherPlace("Lyon", "France", 45.7, 4.8), DayWeather("2026-12-31", 0, now = 3, low = -1, high = 4, feels = 1))
    private val ratings = rated(liked to true, bad to false)

    private fun state(filter: OutfitFilter = OutfitFilter(), today: Today? = cold) =
        OutfitsUiState(loading = false, all = all, filter = filter, ratings = ratings, today = today, seasons = seasons)

    private fun OutfitsUiState.ids() = shown.map { it.id }

    @Test
    fun theOutfitsForNowComeFirst() {
        val groups = state().groups
        assertEquals(listOf(listOf("suit", "sweater", "liked", "shirt"), listOf("linen"), listOf("clash")), groups.map { g -> g.outfits.map { it.id } })
        assertEquals(listOf(setOf(Season.WINTER), null, emptySet()), groups.map { it.seasons })
        assertEquals(listOf("linen", "shirt"), state(OutfitFilter(worn = WhenWorn.SUMMER)).ids().sorted())
        assertEquals(listOf("clash"), state(OutfitFilter(worn = WhenWorn.MIXED)).ids())
        assertEquals(1, state(OutfitFilter(worn = WhenWorn.SUMMER)).groups.size)
    }

    @Test
    fun todayLooksAtTheSeasonAndTheWeather() {
        val today = state(OutfitFilter(worn = WhenWorn.TODAY))
        assertEquals("liked", today.ids().first())
        assertEquals(setOf("liked", "sweater", "suit", "shirt"), today.ids().toSet())
        assertEquals("shirt", today.ids().last(), "too light, so only with something over it")
        assertTrue(today.needsLayer(shirt) && !today.needsLayer(sweater))
        // Without the weather only the season counts
        val calendar = state(OutfitFilter(worn = WhenWorn.TODAY), Today(Season.WINTER))
        assertEquals(listOf("liked", "shirt", "sweater", "suit"), calendar.ids())
        assertTrue(!calendar.needsLayer(shirt))
    }

    @Test
    fun aDislikedOutfitOnlyShowsBehindItsFilter() {
        assertTrue("bad" !in state().ids())
        assertEquals(1, state().disliked)
        listOf(OutfitFilter("bad"), OutfitFilter(worn = WhenWorn.TODAY), OutfitFilter(worn = WhenWorn.WINTER)).forEach { assertTrue("bad" !in state(it).ids(), "$it") }
        assertEquals(listOf("bad"), state(OutfitFilter(disliked = true)).ids())
        assertTrue(OutfitFilter(disliked = true).active && !OutfitFilter("  ").active)
    }

    @Test
    fun changedClothesAreCountedUntilTheNewPictureIsOnItsWay() {
        fun changes(vararg kinds: PieceChange) = OutfitChanges(listOf(ChangedPiece("k", "g", "Top", kinds.toSet())))
        val state = state().copy(changes = mapOf("suit" to changes(PieceChange.COLORS), "shirt" to changes(PieceChange.DETAILS), "bad" to changes(PieceChange.FIT)))
        assertEquals(listOf("suit"), state.changed, "tags don't show, and a disliked outfit isn't worth a picture")
        assertEquals(emptyList(), state.copy(remaking = setOf("suit")).changed)
        assertEquals(listOf("suit"), state.copy(filter = OutfitFilter(changed = true)).ids())
    }

    @Test
    fun aThumbsDownHidesTheOutfitAndCanBeTakenBack() {
        var rated by mutableStateOf<Ratings>(emptyMap())
        val tools = { r: Ratings ->
            LookTools(ratings = r, onRate = { pieces, liked, _ -> rated = OutfitRating.idOf(pieces).let { id -> if (liked == null) rated - id else rated + (id to liked) } })
        }
        compose.setContent {
            WardrobeTheme {
                CompositionLocalProvider(LocalLookTools provides tools(rated)) {
                    OutfitsContent(OutfitsUiState(loading = false, all = listOf(suit), ratings = rated, today = cold, seasons = seasons), OutfitsActions())
                }
            }
        }
        fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        assertTrue(shown("suit") && shown("For now: Winter"))
        compose.onAllNodesWithContentDescription("I don’t like this outfit").onFirst().performClick()
        compose.waitForIdle()
        assertTrue(!shown("suit") && shown("Disliked (1)"))
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertTrue(shown("suit") && !shown("Disliked (1)"))
        assertEquals(emptyMap(), rated)
    }

    @Test
    fun theCityIsFoundByItsName() {
        var asked: String? = null
        var chosen: WeatherPlace? = null
        val lyon = cold.place!!
        compose.setContent {
            WardrobeTheme { CityDialog(current = null, onSearch = { asked = it; listOf(lyon) }, onChoose = { chosen = it }, onDismiss = {}) }
        }
        compose.onNode(hasSetTextAction()).performTextInput("Lyo")
        assertNull(asked, "nothing is sent while typing")
        compose.onAllNodesWithContentDescription("Search").onFirst().performClick()
        compose.waitForIdle()
        assertEquals("Lyo", asked)
        compose.onNodeWithText("Lyon").performClick()
        assertEquals(lyon, chosen)
    }
}
