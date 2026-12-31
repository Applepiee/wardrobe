package io.github.nix18.wardrobe.core.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OutfitInspirationStylistTest {

    @Test
    fun `parses valid closet garment combinations and filters unknown ids`() {
        val raw = """
            {
              "outfits": [
                {
                  "title": "山茶暖杏 · 秋日看展叠穿",
                  "vibe": "温柔松弛",
                  "reason": "白衬衫打底提亮肤色，外搭驼色羊毛大衣与焦糖包呼应暖秋色调。",
                  "garment_ids": ["g_shirt", "g_coat", "g_jeans", "ghost_999", "g_bag"]
                },
                {
                  "title": "碎花茶歇 · 浪漫约会",
                  "vibe": "法式轻盈",
                  "reason": "酒红碎花吊带裙外披驼色大衣，冷暖平衡又有层次感。",
                  "garment_ids": ["g_dress", "g_coat"]
                }
              ]
            }
        """.trimIndent()

        val validIds = setOf("g_shirt", "g_coat", "g_jeans", "g_bag", "g_dress")
        val proposals = OutfitInspirationStylist.parseProposals(Json.parseToJsonElement(raw).jsonObject, validIds)

        assertEquals(2, proposals.size)
        assertEquals("山茶暖杏 · 秋日看展叠穿", proposals[0].title)
        assertEquals("温柔松弛", proposals[0].vibe)
        assertEquals(listOf("g_shirt", "g_coat", "g_jeans", "g_bag"), proposals[0].garmentIds)
        assertEquals(listOf("g_dress", "g_coat"), proposals[1].garmentIds)
    }

    @Test
    fun `deduplicates identical combinations and supports object item fallback`() {
        val raw = """
            {
              "proposals": [
                {
                  "name": "组合 A",
                  "mood": "日常",
                  "comment": "干净利落",
                  "items": [{"id": "g1"}, {"id": "g2"}, {"id": "g1"}]
                },
                {
                  "name": "重复组合",
                  "items": ["g2", "g1"]
                }
              ]
            }
        """.trimIndent()

        val proposals = OutfitInspirationStylist.parseProposals(
            Json.parseToJsonElement(raw).jsonObject,
            setOf("g1", "g2", "g3"),
        )
        assertEquals(1, proposals.size)
        assertEquals(listOf("g1", "g2"), proposals[0].garmentIds)
    }

    @Test
    fun `prioritizes pinned and wish-matching garments when closet exceeds prompt limit`() {
        val items = (1..275).map { idx ->
            ClosetStylistItem(
                id = "g$idx",
                name = if (idx == 72) "温柔羊毛大衣" else "普通单品 $idx",
                slot = "TOP",
                occasions = if (idx == 72) listOf("看展", "通勤") else emptyList(),
            )
        }
        val selected = OutfitInspirationStylist.selectCatalogForPrompt(
            allItems = items,
            wish = "看展穿的羊毛大衣",
            pinnedIds = setOf("g275"),
            // The first hundred were shown before, so the others get their turn
            seenCounts = (1..100).associate { "g$it" to 1 },
        )
        assertEquals(250, selected.size)
        assertTrue(selected.any { it.id == "g275" })
        assertTrue(selected.any { it.id == "g72" })
        assertTrue((101..275).all { idx -> selected.any { it.id == "g$idx" } })
    }

    @Test
    fun `each look says how its tops are worn`() {
        fun tuck(json: String) = OutfitInspirationStylist.parseProposals(
            Json.parseToJsonElement("""{"outfits":[{"title":"A","garment_ids":["g1","g2"],"tuck":$json}]}""").jsonObject, setOf("g1", "g2", "g3"),
        ).single().tuck
        assertEquals(mapOf("g1" to Tuck.IN), tuck("""{"g1":"in","g3":"out","g2":"whatever"}"""))
        assertEquals(mapOf("g1" to Tuck.HALF, "g2" to Tuck.OUT), tuck("""[{"id":"g1","tuck":"French tuck"},{"id":"g2","tuck":"Untucked"}]"""))
        assertEquals(emptyMap(), tuck("null"))
        assertEquals(listOf(Tuck.IN, Tuck.IN, Tuck.OUT, Tuck.OUT, Tuck.HALF), listOf("Tucked in", "true", "not tucked", "false", "front").map(Tuck::parse))

        val line = OutfitInspirationStylist.catalogLines(listOf(ClosetStylistItem("g1", "Shirt", "TOP", cut = listOf("loose", "cropped"))))
        assertTrue("cut=loose/cropped" in line)
        assertTrue("`tuck`" in OutfitInspirationStylist.buildSystemPrompt("en"))
    }

    @Test
    fun `each look says which socks go with it`() {
        fun socks(json: String) = OutfitInspirationStylist.parseProposals(
            Json.parseToJsonElement("""{"outfits":[{"title":"A","garment_ids":["g1"]$json}]}""").jsonObject, setOf("g1"),
        ).single().socks
        assertEquals("dark navy, crew", socks(""","socks":"dark navy, crew""""))
        assertEquals("Dark navy crew", socks(""","socks":"Dark navy crew socks.""""))
        assertEquals("White, no-show", socks(""","socks":"White  socks, no-show""""))
        assertEquals("none", socks(""","socks":"none""""))
        assertEquals("", socks(""))
        assertEquals("", socks(""","socks":null"""))
        assertTrue("`socks`" in OutfitInspirationStylist.buildSystemPrompt("en"))
    }

    @Test
    fun `the best belt and shoes may come back in every look`() {
        val items = listOf(ClosetStylistItem("shirt", "Shirt", "TOP"), ClosetStylistItem("coat", "Coat", "OUTER"), ClosetStylistItem("boots", "Boots", "SHOES"), ClosetStylistItem("belt", "Belt", "ACCESSORY"))
        val seen = listOf(listOf("shirt", "boots", "belt"), listOf("shirt", "coat", "boots", "belt"))
        assertEquals(mapOf("shirt" to 2, "coat" to 1), OutfitInspirationStylist.seenCounts(items, seen))
        val prompt = OutfitInspirationStylist.buildUserPrompt(items, "", emptyList(), seen)
        assertEquals(2, Regex("seen=").findAll(prompt).count(), prompt)
        // The one who makes the look and the one who rates it go by the same words
        assertTrue(OutfitStandard.TEXT in OutfitInspirationStylist.buildSystemPrompt("en"))
    }

    @Test
    fun `looks without the pinned piece are left out`() {
        fun look(vararg ids: String) = AiOutfitProposal("", "", "", ids.toList())
        val looks = listOf(look("tee", "jeans"), look("shirt", "jeans", "boots"), look("shirt", "skirt"))
        assertEquals(looks, OutfitInspirationStylist.withPinned(looks, emptyList()))
        assertEquals(looks.drop(1), OutfitInspirationStylist.withPinned(looks, listOf("shirt")))
        assertEquals(looks.subList(1, 2), OutfitInspirationStylist.withPinned(looks, listOf("shirt", "boots")))
        assertEquals(emptyList(), OutfitInspirationStylist.withPinned(looks, listOf("hat")))
    }

    @Test
    fun `another top or bottom makes a look new and other shoes do not`() {
        fun look(vararg ids: String) = AiOutfitProposal("", "", "", ids.toList())
        val slots = mapOf("tee" to "TOP", "shirt" to "TOP", "jeans" to "BOTTOM", "skirt" to "BOTTOM", "dress" to "DRESS", "boots" to "SHOES", "coat" to "OUTER")
        val seen = listOf(listOf("tee", "jeans", "boots"))
        val same = look("tee", "jeans", "coat")
        val new = listOf(look("shirt", "jeans", "boots"), look("tee", "skirt"), look("dress", "boots"))
        assertEquals(new, OutfitInspirationStylist.newLooks(listOf(same) + new + look("dress", "coat"), seen, slots::get))

        // A small closet: another coat has to do, but never exactly the same look
        assertEquals(listOf(new[0], same), OutfitInspirationStylist.newLooks(listOf(same, look("boots", "jeans", "tee"), new[0]), seen, slots::get))
        assertEquals(emptyList(), OutfitInspirationStylist.newLooks(listOf(look("tee", "jeans", "boots")), seen, slots::get))
    }
}
