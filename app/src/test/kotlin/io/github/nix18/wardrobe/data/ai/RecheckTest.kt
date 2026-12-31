package io.github.nix18.wardrobe.data.ai

import android.app.Application
import android.graphics.Color
import io.github.nix18.wardrobe.core.model.ColorAdjust
import io.github.nix18.wardrobe.core.model.GarmentTags
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.PieceChange
import io.github.nix18.wardrobe.core.model.Season
import io.github.nix18.wardrobe.core.model.TagDimension
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.TryOnSpec
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.data.repo.DraftImage
import io.github.nix18.wardrobe.data.repo.GarmentDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class RecheckTest : WithCloset() {
    private val rechecker by lazy { OutfitRechecker(scope, ai, outfits, garments, taxonomy, settings, ratings, providers, usage, tagger, starter) }
    private var score = 60

    /** One finished outfit of a top and a bottom, described and rated */
    private suspend fun outfit(): Outfit {
        fillCloset()
        addModel()
        settings.setAutoAnalyze(true)
        answerWith(other = { """{"title":"Look $score","description":"Worn together.","occasions":["work"],"weather":["cool"],"score":$score,"verdict":"Fine."}""" }) { _, _ -> emptyList() }
        assertNull(starter.queue(wornOf("Top 1", "Bottom 1"), "Look"))
        return outfits.outfits.await { all -> all.singleOrNull()?.tags?.score == score }.single()
    }

    private suspend fun edit(name: String, change: (GarmentDraft) -> GarmentDraft) = garments.save(change(GarmentDraft.from(garments.getAll().first { it.name == name })))
    private suspend fun changes(id: String) = rechecker.changes.first()[id]

    @Test
    fun correctedColorsAskForANewPictureThatTakesThePlaceOfTheOld() = runBlocking<Unit> {
        val before = outfit()
        assertNull(changes(before.id))
        outfits.update(before.id) { it.copy(tags = it.tags!!.toggle(Weather.COLD)) }
        val top = garments.getAll().first { it.name == "Top 1" }
        garments.recolor(top.id, mapOf(top.coverImage!!.id to ColorAdjust(hue = 0.5f)))

        val change = assertNotNull(changes(before.id))
        assertTrue(change.drawn)
        assertEquals(listOf("Top 1" to setOf(PieceChange.COLORS)), change.pieces.map { it.name to it.changes })
        val asked = prompts.size
        rechecker.lookAgain(rechecker.changes.first())
        delay(300)
        assertEquals(asked, prompts.size, "there is no use in judging a picture with the old colors")

        score = 85
        assertNull(rechecker.makeAgain(listOf(before.id)))
        val after = outfits.outfits.await { all -> all.singleOrNull()?.tags?.score == 85 }.single()
        assertEquals(before.id, after.id)
        assertTrue(after.frontImage != before.frontImage)
        assertTrue(before.frontImage !in outfits.allImageFiles(), "the old picture isn't kept")
        assertEquals("Look 85", after.tags!!.title)
        assertEquals(listOf("cool", "cold"), after.tags!!.weather, "when to wear it is up to the user")
        assertNull(changes(before.id))
        assertEquals(before.createdAt, after.createdAt)
    }

    @Test
    fun anotherFitIsNoticedAndCanBeLeftAsItIs() = runBlocking<Unit> {
        val before = outfit()
        val top = garments.getAll().first { it.name == "Top 1" }
        garments.setFit(top.id, "loose")
        assertEquals(setOf(PieceChange.FIT), changes(before.id)!!.pieces.single().changes)
        rechecker.keep(before.id)
        rechecker.changes.await { it.isEmpty() }
        garments.setFavorite(top.id, true)
        assertNull(changes(before.id), "a heart changes nothing about an outfit")
        garments.setFit(top.id, "slim")
        assertNotNull(changes(before.id))
    }

    @Test
    fun otherTagsGiveANewScoreWithoutANewPicture() = runBlocking<Unit> {
        val before = outfit()
        edit("Top 1") { it.copy(tags = it.tags.with(TagDimension.MATERIAL, listOf("wool"))) }
        assertEquals(false, changes(before.id)?.drawn)
        score = 72
        rechecker.lookAgain(rechecker.changes.first())
        val after = outfits.outfits.await { all -> all.single().tags?.score == 72 }.single()
        assertEquals(before.frontImage, after.frontImage)
        rechecker.changes.await { it.isEmpty() }
        assertTrue("material: wool" in prompts.last())

        // Another season costs nothing at all: it is read from the clothes
        val asked = prompts.size
        assertEquals(Season.entries.toSet(), after.seasons(garments.byId.first()))
        edit("Top 1") { it.copy(tags = it.tags.with(TagDimension.SEASON, listOf("summer"))) }
        assertEquals(setOf(Season.SUMMER), after.seasons(garments.byId.first()))
        assertNull(changes(before.id))
        rechecker.lookAgain(rechecker.changes.first())
        delay(300)
        assertEquals(asked, prompts.size)
    }

    @Test
    fun outfitsFromOlderVersionsCountToo() = runBlocking<Unit> {
        val made = outfit()
        // Before 0.2.134 only the photo was written down
        val old = outfits.update(made.id) { it.copy(garmentSelection = it.garmentSelection.map { piece -> piece.copy(state = null) }) }!!
        val top = garments.getAll().first { it.name == "Top 1" }
        garments.setFit(top.id, "loose")
        assertNull(changes(old.id), "nobody knows how it was before")
        garments.recolor(top.id, mapOf(top.coverImage!!.id to ColorAdjust(warmth = 0.5f)))
        assertEquals(setOf(PieceChange.COLORS), changes(old.id)!!.pieces.single().changes)

        // From the first start on, the rest is known as well, and the colors that were corrected before that stay on the list
        rechecker.remember()
        assertEquals(setOf(PieceChange.COLORS), changes(old.id)!!.pieces.single().changes)
        garments.setFit(top.id, "tight")
        assertEquals(setOf(PieceChange.COLORS, PieceChange.FIT), changes(old.id)!!.pieces.single().changes)
        addGarment("Hat", GarmentType.HAT, GarmentTags())
        assertEquals(1, rechecker.changes.first().size)
    }

    /** What the user does in the edit page: another photo in, the old one out */
    private suspend fun replacePhoto(name: String, change: (GarmentDraft) -> GarmentDraft = { it }) {
        val new = DraftImage.New(images.importBytes(photo(Color.RED)))
        edit(name) { change(it.copy(images = listOf(new))) }
    }

    /** One new picture has to be enough, whatever happened to the piece */
    private suspend fun oneNewPictureIsEnough(before: Outfit) {
        assertTrue(assertNotNull(changes(before.id)).drawn)
        score += 10
        assertNull(rechecker.makeAgain(listOf(before.id)))
        val after = outfits.outfits.await { all -> all.singleOrNull()?.tags?.score == score || tryOns.jobs.value.any { it.error != null } }.single()
        assertEquals(emptyList(), tryOns.jobs.value.mapNotNull { it.error })
        assertTrue(after.frontImage != before.frontImage)
        assertNull(changes(before.id), "one new picture is enough")
        val top = garments.getAll().first { it.name == "Top 1" }
        assertEquals(top.coverImage!!.fileName, after.worn.first { it.garmentId == top.id }.sourceFile, "made from the photo it has now")
        assertEquals(before.pieceKeys, after.pieceKeys, "the rating and the filters still know it")
    }

    @Test
    fun aReplacedPhotoNeedsOneNewPicture() = runBlocking<Unit> {
        val before = outfit()
        replacePhoto("Top 1")
        oneNewPictureIsEnough(before)
    }

    @Test
    fun aReplacedPhotoThatWasRecognizedAgainNeedsOneNewPicture() = runBlocking<Unit> {
        val before = outfit()
        // Recognizing gives the piece another id when it gets another name
        replacePhoto("Top 1") { it.copy(tryOn = TryOnSpec(detected = listOf(TryOnPart(GarmentType.TOP, name = "Red top", id = "new")))) }
        oneNewPictureIsEnough(before)
    }

    @Test
    fun severalChangesAtOnceNeedOneNewPicture() = runBlocking<Unit> {
        val before = outfit()
        val top = garments.getAll().first { it.name == "Top 1" }
        garments.setFit(top.id, "loose")
        garments.recolor(top.id, mapOf(top.coverImage!!.id to ColorAdjust(hue = 0.5f)))
        garments.recolor(top.id, mapOf(top.coverImage!!.id to ColorAdjust(hue = 0.2f, warmth = 0.3f)))
        edit("Top 1") { it.copy(tags = it.tags.with(TagDimension.COLOR, listOf("red"))) }
        oneNewPictureIsEnough(before)
    }

    @Test
    fun aReplacedPhotoDoesntTakeAnItemOutOfTheWardrobe() = runBlocking<Unit> {
        outfit()
        replacePhoto("Top 1")
        val top = garments.getAll().first { it.name == "Top 1" }
        assertEquals(top.coverImage!!.id, top.tryOn.detected.single().imageId)
        assertEquals(1, top.toStylistDeckPieces(taxonomy.current()).size)
        assertNull(starter.queue(wornOf("Top 1", "Bottom 2"), "Another look"))
        outfits.outfits.await { it.size == 2 }
    }

    @Test
    fun aPictureThatFailedIsMadeWithTheClothesAsTheyAreAtTheNextAttempt() = runBlocking<Unit> {
        val before = outfit()
        replacePhoto("Top 1")
        failImages = true
        assertNull(rechecker.makeAgain(listOf(before.id)))
        tryOns.jobs.await { jobs -> jobs.singleOrNull()?.error != null }
        assertEquals(before.id, tryOns.jobs.value.single().replaces)
        assertEquals(before.frontImage, outfits.get(before.id)!!.frontImage)
        failImages = false
        replacePhoto("Top 1")
        oneNewPictureIsEnough(before)
        assertEquals(emptyList(), tryOns.jobs.value)
    }
}
