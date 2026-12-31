package io.github.nix18.wardrobe.data.ai

import android.app.Application
import android.net.Uri
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.data.repo.of
import io.github.nix18.wardrobe.data.store.StoreCoordinator
import io.github.nix18.wardrobe.data.tryon.QueueProblem
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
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

/** Ratings and what is made with them: Style Me, the looks of the day, better versions of outfits, and clothes in a store */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class TasteTest : WithCloset() {
    private fun Map<String, String>.look(vararg names: String) = names.map { name -> entries.first { it.value == name }.key }

    @Test
    fun ratingsReachTheStylistAndADislikedLookStaysAway() = runBlocking {
        fillCloset()
        val good = listOf(pieceOf("Top 2"), pieceOf("Bottom 2"))
        val bad = listOf(pieceOf("Top 1"), pieceOf("Bottom 1"))
        ratings.rate(good, true, "Work")
        ratings.rate(bad, true)
        ratings.rate(bad.reversed(), false)
        assertEquals(listOf(true, false), ratings.ratings.first().let { listOf(it.of(good), it.of(bad)) }, "the order of the pieces doesn't matter")

        answerWith { closet, _ -> listOf(closet.look("Top 1", "Bottom 1"), closet.look("Top 3", "Bottom 3")) }
        val stylist = stylist()
        stylist.generate(wishOverride = "Chic Work")
        assertEquals(listOf(setOf(pieceOf("Top 3"), pieceOf("Bottom 3"))), stylist.state.value.proposals.map { it.garmentIds.toSet() })
        val closet = closetIn(prompts.single())
        val liked = prompts.single().substringAfter("Liked (").substringBefore("Disliked (")
        assertTrue(closet.look("Top 2", "Bottom 2").joinToString(" + ") + " (Work)" in liked, prompts.single())
        assertTrue(closet.look("Top 1", "Bottom 1").reversed().joinToString(" + ") in prompts.single().substringAfter("Disliked ("))

        // Taken back
        ratings.rate(bad, null)
        assertNull(ratings.ratings.first().of(bad))
        stylist.generate(wishOverride = "Party")
        assertTrue(stylist.state.value.proposals.any { it.garmentIds.toSet() == bad.toSet() })
        assertTrue("Disliked (" !in prompts.last())
    }

    @Test
    fun looksForTodayAreMadeOncePerDayAndOccasion() = runBlocking {
        fillCloset()
        var round = 0
        answerWith { closet, _ -> (round++ % 4 + 1).let { t -> (1..3).map { closet.look("Top $t", "Bottom $it") } } }
        var day = LocalDate.of(2026, 12, 30)
        fun daily() = DailyOutfits(scope, ai, garments, taxonomy, settings, ratings, history, weather).apply { today = { day } }
        val daily = daily()
        daily.open("en")
        val first = daily.state.await { it.looks.size == 3 && !it.generating }
        assertEquals(Occasion.EVERYDAY, first.occasion)
        assertTrue("to wear today. It is ${timeOfYear(day, ZoneId.systemDefault())}" in prompts.single(), prompts.single())

        // Looking again costs nothing, also after a restart
        daily.open("en")
        val restarted = daily()
        restarted.open("en")
        assertEquals(first.looks, restarted.state.await { it.looks.isNotEmpty() }.looks)
        delay(300)
        assertEquals(1, prompts.size)

        restarted.choose(Occasion.WORK, "en")
        val work = restarted.state.await { it.occasion == Occasion.WORK && it.looks.size == 3 && !it.generating }
        assertTrue(Occasion.WORK.label in prompts.last())
        restarted.more("en")
        assertEquals(work.looks, restarted.state.await { it.looks.size == 6 && !it.generating }.looks.take(3), "more go behind them")
        restarted.choose(Occasion.EVERYDAY, "en")
        assertEquals(first.looks, restarted.state.await { it.occasion == Occasion.EVERYDAY }.looks)
        restarted.choose(Occasion.WORK, "en")
        restarted.state.await { it.occasion == Occasion.WORK }
        assertEquals(3, prompts.size)

        // A new day, still for work; the weekend has its own occasion
        day = day.plusDays(1)
        restarted.open("en")
        assertEquals(Occasion.WORK, restarted.state.await { prompts.size == 4 && it.looks.size == 3 && !it.generating }.occasion)
        day = LocalDate.of(2027, 1, 2)
        restarted.open("en")
        assertEquals(Occasion.EVERYDAY, restarted.state.await { prompts.size == 5 && it.looks.size == 3 && !it.generating }.occasion)

        // The looks of the days before can still be looked up, and don't keep Style Me from suggesting them
        val here = garments.getAll().map { it.id }.toSet()
        val kept = history.looks.first().filter { earlier -> earlier.look.garmentIds.all { id -> here.any { id.startsWith(it) } } }
        assertEquals(12, kept.size)
        assertTrue(kept.all { it.daily } && kept.map { it.wish }.toSet() == setOf(Occasion.WORK.label, Occasion.EVERYDAY.label))
        assertTrue(history.seen().none { look -> kept.any { it.look.garmentIds == look } })

        restarted.setOff(true, "en")
        restarted.state.await { it.off }
        day = day.plusDays(1)
        restarted.open("en")
        delay(300)
        assertEquals(5, prompts.size, "off is off")
    }

    @Test
    fun theSeasonFollowsTheSideOfTheEquator() {
        val brussels = ZoneId.of("Europe/Brussels")
        val sydney = ZoneId.of("Australia/Sydney")
        assertEquals("winter (December)", timeOfYear(LocalDate.of(2026, 12, 30), brussels))
        assertEquals("summer (December)", timeOfYear(LocalDate.of(2026, 12, 30), sydney))
        assertEquals("spring (March)", timeOfYear(LocalDate.of(2027, 3, 5), brussels))
        assertEquals("autumn (November)", timeOfYear(LocalDate.of(2027, 11, 5), brussels))
        assertEquals("winter (July)", timeOfYear(LocalDate.of(2027, 7, 5), sydney))
    }

    @Test
    fun somethingNewIsComparedOnceWithTheOutfits() = runBlocking {
        fillCloset()
        val upgrader = OutfitUpgrader(scope, ai, garments, outfits, taxonomy, settings, ratings, db.outfitUpgradeDao())
        suspend fun outfit(id: String, vararg names: String) = outfits.save(wornOf(*names).let { Outfit(id, id, garmentIds = it.map { w -> w.garmentId }, garmentSelection = it, createdAt = 0, updatedAt = 0) })
        outfit("a", "Top 1", "Bottom 1")
        outfit("b", "Top 2", "Bottom 2")
        outfit("c", "Top 3", "Bottom 3")
        ratings.rate(listOf(pieceOf("Top 2"), pieceOf("Bottom 2")), false)
        upgrader.check(garments.summaries.first())
        assertEquals(0, prompts.size, "what was there before isn't new")

        delay(5)
        addGarment("Boots", GarmentType.SHOES)
        answerWith(other = { prompt ->
            val outfit = Regex("- (\\w+): (.+)").findAll(prompt.substringAfter("\nOutfits:")).first { m -> closetIn(prompt).look("Top 1", "Bottom 1").all { it in m.groupValues[2] } }.groupValues[1]
            """{"upgrades": [{"outfit": "$outfit", "use": "${closetIn(prompt).look("Boots").single()}", "instead_of": [], "reason": "The boots ground the look."}]}"""
        }) { _, _ -> emptyList() }
        upgrader.check(garments.summaries.first())
        val prompt = prompts.single()
        assertEquals(setOf("Boots"), closetIn(prompt.substringAfter("New clothes:").substringBefore("Clothes in the outfits:")).values.toSet())
        assertEquals(setOf("Top 1", "Bottom 1", "Top 3", "Bottom 3"), closetIn(prompt.substringAfter("Clothes in the outfits:")).values.toSet(), "not the disliked one")
        val found = upgrader.upgrades.await { it.isNotEmpty() }
        assertEquals(setOf("a"), found.keys)
        val upgrade = found.getValue("a")
        assertEquals(listOf(pieceOf("Top 1"), pieceOf("Bottom 1"), pieceOf("Boots")), upgrade.pieces)
        assertEquals(listOf(pieceOf("Boots")) to "The boots ground the look.", upgrade.added to upgrade.reason)

        upgrader.check(garments.summaries.first())
        assertEquals(1, prompts.size, "it was compared already")

        // Once the better version exists, there is nothing left to try
        outfit("better", "Top 1", "Bottom 1", "Boots")
        assertEquals(emptyMap(), upgrader.upgrades.await { it.isEmpty() })
        outfits.delete("better")
        upgrader.upgrades.await { it.isNotEmpty() }
        upgrader.dismiss("a")
        assertEquals(emptyMap(), upgrader.upgrades.await { it.isEmpty() })
    }

    @Test
    fun clothesInAStoreStayOutOfTheWardrobeUntilTheyAreBought() = runBlocking {
        fillCloset()
        addModel()
        answerWith(other = { prompt ->
            if (closetIn(prompt).isNotEmpty()) null
            else """{"name": "Red knit", "garment_type": "TOP", "tags": {"color": ["red"], "material": ["wool"]}, "parts": [{"garment_type": "TOP", "name": "Red knit"}]}"""
        }) { closet, _ -> listOf(closet.look("Red knit", "Bottom 1"), closet.look("Red knit", "Bottom 2"), closet.look("Top 1", "Bottom 1")) }
        val coordinator = StoreCoordinator(scope, ai, store, garments, taxonomy, images, closeUps, ratings, outfits, tagger, catalog, weather)
        val photo = File(context.cacheDir, "knit.jpg").apply { writeBytes(photo()) }
        val id = coordinator.add(listOf(Uri.fromFile(photo)))
        coordinator.work.await { it.running.isEmpty() }
        assertEquals(emptyMap(), coordinator.work.value.failed)
        val item = assertNotNull(store.get(id))
        assertEquals("Red knit", item.garment.name)
        val knit = assertNotNull(item.piece)
        assertEquals(2, item.looks.size, "the look without it is no answer")
        assertTrue(item.looks.all { knit in it.garmentIds })
        assertEquals(8, garments.getAll().size)

        // The try-on goes to the item and not to the outfits, and it is made from the photo taken in the store
        val worn = item.garment.toStylistDeckPieces(taxonomy.current()).map { it.worn } + wornOf("Bottom 1")
        assertNull(starter.queue(worn, "Red knit + Bottom 1", storeItemId = id))
        val tryOn = store.items.await { it.single().tryOns.isNotEmpty() }.single().tryOns.single()
        assertEquals(setOf(knit, pieceOf("Bottom 1")), tryOn.pieceKeys.toSet())
        assertEquals(emptyList(), outfits.outfits.first())
        tryOns.jobs.await { it.isEmpty() }
        val kept = db.imageReferenceDao().all()
        assertTrue(item.garment.coverImage!!.fileName in kept && tryOn.frontImage in kept, "the cleanup at the start of the app leaves them alone")

        // Bought: the same item and its try-on, now where they belong
        assertEquals(id, coordinator.bought(id))
        assertEquals(emptyList(), store.items.first())
        assertEquals("Red knit", garments.get(id)?.name)
        assertEquals(tryOn.frontImage, outfits.outfits.await { it.isNotEmpty() }.single().frontImage)
        assertTrue(images.exists(tryOn.frontImage!!) && images.exists(garments.get(id)!!.coverImage!!.fileName))

        // Not bought: nothing is left. A photo that can't be read is a message and no crash.
        val other = coordinator.add(listOf(Uri.fromFile(photo)))
        coordinator.work.await { it.running.isEmpty() }
        coordinator.addPhotos(other, listOf(Uri.fromFile(File(context.cacheDir, "missing.jpg"))))
        coordinator.work.await { other in it.failed }
        assertEquals(1, store.get(other)!!.garment.images.size)
        val files = assertNotNull(store.get(other)).files
        assertTrue(files.isNotEmpty())
        coordinator.remove(other)
        store.items.await { it.isEmpty() }
        assertTrue(files.none { it in db.imageReferenceDao().all() })
        assertEquals(9, garments.getAll().size)
    }

    @Test
    fun theQueueTakesALookOnceAndSaysWhatIsMissing() = runBlocking {
        fillCloset()
        answerWith { _, _ -> emptyList() }
        val worn = wornOf("Top 1", "Bottom 1")
        assertEquals(QueueProblem.NO_SERVICE, starter.queue(worn, "Look"))
        val model = addModel()
        bodies.update(model.id) { it.copy(frontImage = null) }
        assertEquals(QueueProblem.NO_MODEL, starter.queue(worn, "Look"))
        val picture = images.importBytes(photo()).fileName
        bodies.update(model.id) { it.copy(frontImage = picture) }
        assertNull(starter.queue(worn, "Look", "Top 1: untucked."))
        starter.queue(worn.reversed(), "Look")
        assertTrue(tryOns.jobs.value.size <= 1, "the same look isn't made twice: ${tryOns.jobs.value.map { it.title }}")
        val made = outfits.outfits.await { it.isNotEmpty() }.first()
        assertEquals(worn.map { it.key }.toSet(), made.pieceKeys.toSet())
        assertEquals(model.id, made.bodyProfileId)
    }
}
