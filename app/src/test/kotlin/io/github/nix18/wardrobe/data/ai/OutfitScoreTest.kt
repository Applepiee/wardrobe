package io.github.nix18.wardrobe.data.ai

import android.app.Application
import io.github.nix18.wardrobe.core.model.BodyGender
import io.github.nix18.wardrobe.core.model.BuyTip
import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.OutfitTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A finished try-on is rated from its picture, with what to buy to make it better */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class OutfitScoreTest : WithCloset() {
    private var answer = """{"title": "Plain", "description": "Two pieces.", "occasions": ["home"], "weather": ["warm"], "verdict": "The colors match, but it is plain.",
        "score": 68, "buy": [{"title": "Brown suede belt.", "reason": "Adds contrast", "search": "brown suede belt"}, {"title": "brown suede belt"}, {"reason": "nothing"}]}"""

    @Test
    fun aTryOnGetsAScoreAndTipsForTheModelWhoWearsIt() = runBlocking {
        fillCloset()
        val man = addModel(BodyGender.MALE)
        answerWith({ prompt -> answer.takeIf { "Then rate the outfit" in prompt } }) { _, _ -> emptyList() }

        assertNotNull(tryOns.start(man.id, wornOf("Top 1", "Bottom 1"), note = ""))
        val outfit = outfits.outfits.await { list -> list.any { it.tags != null } }.single()
        val tags = outfit.tags!!
        assertEquals(68, tags.score)
        assertEquals("The colors match, but it is plain.", tags.verdict)
        assertEquals(listOf(BuyTip("Brown suede belt", "Adds contrast", "men's brown suede belt")), tags.buys)
        val prompt = prompts.last { "Then rate the outfit" in it }
        assertTrue("The clothes are for a man" in prompt)
        assertTrue("Bottom 4" in prompt.substringAfter("The wardrobe, without") && "Top 1" !in prompt.substringAfter("The wardrobe, without"), prompt)

        // Tips are compared with today's wardrobe
        suspend fun tips() = tipsFor(outfits.get(outfit.id)!!, garments.getAll().toStylistItems(taxonomy.current()), garments.getAll().flatMap { it.toStylistDeckPieces(taxonomy.current()) })
        assertEquals(listOf(null), tips().map { it.piece })
        addGarment("Brown belt", GarmentType.ACCESSORY)
        addGarment("Black belt", GarmentType.ACCESSORY)
        val belt = tips().single()
        assertEquals("Brown belt", belt.piece?.name)
        assertEquals(listOf("Top 1", "Bottom 1", "Brown belt"), belt.look.map { it.name })
        // With another belt on, it takes its place; when the belt is on already, there is nothing to say
        val withBlack = wornOf("Top 1", "Bottom 1", "Black belt")
        val withBrown = wornOf("Top 1", "Bottom 1", "Brown belt")
        outfits.update(outfit.id) { it.copy(garmentSelection = withBlack) }
        assertEquals(listOf("Top 1", "Bottom 1", "Brown belt"), tips().single().look.map { it.name })
        outfits.update(outfit.id) { it.copy(garmentSelection = withBrown) }
        assertEquals(emptyList(), tips())

        // An outfit from before there were scores keeps its description and what the user changed
        outfits.update(outfit.id) { it.copy(tags = OutfitTags("Mine", "My words.", listOf(Occasion.WORK.key))) }
        tagger.complete(listOf(outfit.id))
        val rated = outfits.outfits.await { it.single().tags?.score != null }.single().tags!!
        assertEquals(OutfitTags("Mine", "My words.", listOf("work"), score = 68, verdict = tags.verdict), rated, "the brown belt is worn now")

        // Without a score nothing changes, and the user hears why
        tagger.state.await { it.running.isEmpty() }
        outfits.update(outfit.id) { it.copy(tags = OutfitTags("Mine")) }
        answer = """{"title": "Plain", "description": "Two pieces."}"""
        tagger.complete(listOf(outfit.id))
        val failed = tagger.state.await { it.running.isEmpty() && it.failed.isNotEmpty() }.failed
        assertTrue("gave no score" in failed.getValue(outfit.id))
        assertEquals(OutfitTags("Mine"), outfits.get(outfit.id)!!.tags)
    }

    @Test
    fun aLookOfTheStylistIsRatedForWhatItWasMadeFor() = runBlocking {
        fillCloset()
        addGarment("Boots", GarmentType.SHOES)
        addGarment("Loafers", GarmentType.SHOES)
        val man = addModel(BodyGender.MALE)
        val rated = """{"title": "Plain", "description": "Three pieces.", "score": 80, "socks": "white, ankle", "wear": [{"id": "g1", "replaces": 1, "score_with": 99}]}"""
        answerWith({ prompt ->
            val ids = closetIn(prompt).entries.associate { it.value to it.key }
            when {
                "Then rate the outfit" in prompt -> rated
                ids.isEmpty() -> null
                else -> """{"outfits": [{"title": "Sharp", "reason": "Calm colors.", "socks": "Dark navy crew socks", "garment_ids": ["${ids["Top 1"]}", "${ids["Bottom 1"]}", "${ids["Boots"]}"]}]}"""
            }
        }) { _, _ -> emptyList() }
        val stylist = stylist()
        stylist.generate(wishOverride = "Chic Work")
        assertEquals("Dark navy crew", stylist.state.value.proposals.single().socks)

        suspend fun tagsOf(vararg names: String): OutfitTags {
            val worn = wornOf(*names)
            assertNotNull(tryOns.start(man.id, worn, note = ""))
            return outfits.outfits.await { list -> list.any { it.tags != null && it.pieceKeys == worn.map { w -> w.key } } }.first { it.pieceKeys == worn.map { w -> w.key } }.tags!!
        }
        val same = tagsOf("Top 1", "Bottom 1", "Boots")
        assertEquals("Dark navy crew", same.socks, "the stylist and the outfit name the same socks")
        assertEquals(emptyList(), same.buys, "another top is another look")
        assertTrue("for: Chic Work. The idea behind it: Calm colors." in prompts.last { "Then rate the outfit" in it })

        // With other shoes it is still the stylist's outfit, but not with the same socks; the first shoes aren't suggested again
        assertEquals("white, ankle", tagsOf("Top 1", "Bottom 1", "Loafers").socks)
        prompts.last { "Then rate the outfit" in it }.let { assertTrue("for: Chic Work." in it && "The idea behind it" !in it && "Boots" !in it, it) }

        // This one is the user's own
        tagsOf("Top 2", "Bottom 1", "Boots")
        assertTrue("A stylist put this outfit together" !in prompts.last { "Then rate the outfit" in it })
    }
}
