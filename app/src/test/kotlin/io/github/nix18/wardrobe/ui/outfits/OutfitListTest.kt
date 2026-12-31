package io.github.nix18.wardrobe.ui.outfits

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.OutfitRating
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.PieceChange
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.ai.ChangedPiece
import io.github.nix18.wardrobe.data.ai.OutfitChanges
import io.github.nix18.wardrobe.data.repo.Ratings
import io.github.nix18.wardrobe.data.security.SecretCipher
import io.github.nix18.wardrobe.data.settings.OutfitSort
import io.github.nix18.wardrobe.data.settings.SettingsRepository
import io.github.nix18.wardrobe.data.weather.DayWeather
import io.github.nix18.wardrobe.data.weather.Today
import io.github.nix18.wardrobe.data.weather.WeatherPlace
import io.github.nix18.wardrobe.ui.looks.LocalLookTools
import io.github.nix18.wardrobe.ui.looks.LookTools
import io.github.nix18.wardrobe.ui.theme.WardrobeTheme
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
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

    private var made = 0L

    private fun outfit(id: String, vararg weather: String, score: Int? = null) =
        Outfit(id, id, garmentIds = listOf("$id top", "$id bottom"), createdAt = made++, updatedAt = 0, frontImage = "$id.jpg", tags = OutfitTags(id, "Worn.", listOf("work"), weather.toList(), score = score))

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

    private fun state(filter: OutfitFilter = OutfitFilter(), today: Today? = cold, sort: OutfitSort = OutfitSort.SEASON) =
        OutfitsUiState(loading = false, all = all, filter = filter, sort = sort, ratings = ratings, today = today, seasons = seasons)

    private fun by(vararg options: OutfitOption) = OutfitFilter(options = options.toSet())

    private fun OutfitsUiState.ids() = shown.map { it.id }

    @Test
    fun theOutfitsForNowComeFirst() {
        val groups = state().groups
        assertEquals(listOf(listOf("suit", "sweater", "liked", "shirt"), listOf("linen"), listOf("clash")), groups.map { g -> g.outfits.map { it.id } })
        assertEquals(listOf(setOf(Season.WINTER), null, emptySet()), groups.map { it.seasons })
        assertEquals(listOf("linen", "shirt"), state(by(WhenWorn.SUMMER)).ids().sorted())
        assertEquals(listOf("clash"), state(by(WhenWorn.MIXED)).ids())
        assertEquals(1, state(by(WhenWorn.SUMMER)).groups.size)
    }

    @Test
    fun todayLooksAtTheSeasonAndTheWeather() {
        val today = state(OutfitFilter(today = true))
        assertEquals("liked", today.ids().first())
        assertEquals(setOf("liked", "sweater", "suit", "shirt"), today.ids().toSet())
        assertEquals("shirt", today.ids().last(), "too light, so only with something over it")
        assertTrue(today.needsLayer(shirt) && !today.needsLayer(sweater))
        // Without the weather only the season counts
        val calendar = state(OutfitFilter(today = true), Today(Season.WINTER))
        assertEquals(listOf("liked", "shirt", "sweater", "suit"), calendar.ids())
        assertTrue(!calendar.needsLayer(shirt))
    }

    @Test
    fun aDislikedOutfitOnlyShowsBehindItsFilter() {
        assertTrue("bad" !in state().ids())
        assertEquals(1, state().countOf(OutfitMark.DISLIKED))
        listOf(OutfitFilter("bad"), OutfitFilter(today = true), by(WhenWorn.WINTER)).forEach { assertTrue("bad" !in state(it).ids(), "$it") }
        assertEquals(listOf("bad"), state(by(OutfitMark.DISLIKED)).ids())
        assertTrue(by(OutfitMark.DISLIKED).active && !OutfitFilter("  ").active)
    }

    @Test
    fun changedClothesAreCountedUntilTheNewPictureIsOnItsWay() {
        fun changes(vararg kinds: PieceChange) = OutfitChanges(listOf(ChangedPiece("k", "g", "Top", kinds.toSet())))
        val state = state().copy(changes = mapOf("suit" to changes(PieceChange.COLORS), "shirt" to changes(PieceChange.DETAILS), "bad" to changes(PieceChange.FIT)))
        assertEquals(listOf("suit"), state.changed, "tags don't show, and a disliked outfit isn't worth a picture")
        assertEquals(emptyList(), state.copy(remaking = setOf("suit")).changed)
        assertEquals(listOf("suit"), state.copy(filter = by(OutfitMark.CHANGED)).ids())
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
        assertTrue(!shown("suit") && shown("Hidden. You can find it in Filters under “Disliked”."))
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertTrue(shown("suit"))
        assertEquals(emptyMap(), rated)
    }

    @Test
    fun optionsOfOneKindAddUpAndDifferentKindsNarrow() {
        val party = outfit("party", "cold", score = 80).let { it.copy(tags = it.tags!!.copy(occasions = listOf("party"))) }
        fun ids(vararg options: OutfitOption) = state(by(*options)).copy(all = all + party).ids().toSet()
        assertEquals(setOf("party"), ids(ForOccasion(Occasion.PARTY)))
        assertEquals(setOf("suit", "sweater", "liked", "shirt", "linen", "clash", "party"), ids(ForOccasion(Occasion.PARTY), ForOccasion(Occasion.WORK)))
        assertEquals(setOf("shirt", "linen"), ids(ForOccasion(Occasion.PARTY), ForOccasion(Occasion.WORK), ForWeather(Weather.WARM)))
        assertEquals(setOf("linen"), ids(ForWeather(Weather.HOT), WhenWorn.SUMMER, OutfitMark.GOOD))
        assertEquals(setOf("liked"), ids(OutfitMark.LIKED))
        assertEquals(emptySet(), ids(OutfitMark.LIKED, OutfitMark.GOOD))
    }

    @Test
    fun everyOptionSaysHowManyOutfitsItLeaves() {
        assertEquals(listOf(4, 2), listOf(WhenWorn.WINTER, WhenWorn.SUMMER).map(state()::countOf))
        // Its own group doesn't count, because another season is added and doesn't take the place of this one
        assertEquals(listOf(4, 2), listOf(WhenWorn.WINTER, WhenWorn.SUMMER).map(state(by(WhenWorn.WINTER))::countOf))
        assertEquals(1, state(by(ForWeather(Weather.HOT))).countOf(WhenWorn.SUMMER))
        assertEquals(0, state(by(ForWeather(Weather.HOT))).countOf(WhenWorn.WINTER))
    }

    @Test
    fun todayTakesThePlaceOfASeasonAndTheWeather() {
        val work = ForOccasion(Occasion.WORK)
        assertEquals(OutfitFilter(today = true, options = setOf(work)), by(WhenWorn.SUMMER, work, ForWeather(Weather.HOT)).toggleToday())
        assertEquals(by(work, WhenWorn.WINTER), OutfitFilter(today = true, options = setOf(work)).toggle(WhenWorn.WINTER))
        assertEquals(OutfitFilter(today = true), OutfitFilter(today = true).toggle(work).toggle(work))
    }

    @Test
    fun theOrderGoesForAllOutfitsAtOnce() {
        fun ids(sort: OutfitSort, filter: OutfitFilter = OutfitFilter()) = state(filter, sort = sort).also { if (sort != OutfitSort.SEASON) assertEquals(1, it.groups.size) }.ids()
        assertEquals(listOf("clash", "linen", "shirt", "liked", "sweater", "suit"), ids(OutfitSort.NEWEST))
        assertEquals(listOf("suit", "sweater", "liked", "shirt", "linen", "clash"), ids(OutfitSort.OLDEST))
        assertEquals(listOf("linen", "shirt", "sweater", "suit", "liked", "clash"), ids(OutfitSort.SCORE), "one without a score comes last")
        assertEquals(listOf("liked", "linen", "shirt", "sweater", "suit", "clash"), ids(OutfitSort.LIKED))
        assertEquals(listOf("clash", "liked", "linen", "shirt", "suit", "sweater"), ids(OutfitSort.NAME))
        assertEquals(listOf("shirt", "sweater", "suit", "liked"), ids(OutfitSort.SCORE, OutfitFilter(today = true)))
        assertEquals(3, state().groups.size)
    }

    @Test
    fun filtersAndOrderAreAFewTapsAway() {
        var filter by mutableStateOf(OutfitFilter())
        var sort by mutableStateOf(OutfitSort.SEASON)
        val actions = OutfitsActions(onOption = { filter = filter.toggle(it) }, onSort = { sort = it }, onToday = { filter = filter.toggleToday() },
            onClearOptions = { filter = filter.copy(options = emptySet()) }, onQuery = { filter = filter.copy(query = it) })
        compose.setContent { WardrobeTheme { OutfitsContent(state(filter, sort = sort), actions) } }
        fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

        compose.onNodeWithText("Filters").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Summer").performClick()
        compose.waitForIdle()
        assertEquals(by(WhenWorn.SUMMER), filter)
        compose.onNodeWithText("Party").performClick()
        compose.waitForIdle()
        assertEquals(by(WhenWorn.SUMMER), filter, "nothing is for a party, so it can't be chosen")
        compose.onNodeWithText("Show 2 outfits").performClick()
        compose.waitForIdle()
        assertTrue(shown("2 outfits") && !shown("Show 2 outfits") && !shown("suit"))

        compose.onNodeWithText("Season").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Highest score first").performClick()
        compose.waitForIdle()
        assertEquals(OutfitSort.SCORE, sort)
        assertTrue(shown("Top score"))

        // The chip in the list takes the filter away again
        compose.onNodeWithContentDescription("Remove filter").performClick()
        compose.waitForIdle()
        assertEquals(OutfitFilter(), filter)

        compose.onNodeWithContentDescription("Search outfits").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("linen")
        compose.waitForIdle()
        assertTrue(shown("1 outfit"))
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.waitForIdle()
        assertEquals("", filter.query)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun theOrderIsRemembered() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = SettingsRepository(context, SecretCipher())
        assertEquals(OutfitSort.SEASON, settings.current().outfitSort)
        settings.setOutfitSort(OutfitSort.SCORE)
        assertEquals(OutfitSort.SCORE, SettingsRepository(context, SecretCipher()).current().outfitSort)
        settings.setOutfitSort(OutfitSort.SEASON)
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
