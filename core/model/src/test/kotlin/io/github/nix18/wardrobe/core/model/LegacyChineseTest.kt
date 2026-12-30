package io.github.nix18.wardrobe.core.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

class LegacyChineseTest {
    @Test
    fun translatesStoredTags() {
        assertEquals("white", LegacyChinese.tag(TagDimension.COLOR, "白色"))
        assertEquals("dark blue", LegacyChinese.tag(TagDimension.COLOR, "深蓝"))
        // The same word means something else per dimension
        assertEquals("denim", LegacyChinese.tag(TagDimension.MATERIAL, "牛仔"))
        assertEquals("tank top", LegacyChinese.tag(TagDimension.CATEGORY, "背心"))
        assertEquals("vest", LegacyChinese.tag(null, "背心"))
        // Unknown words stay as they are, for the AI translation
        assertEquals("山茶花", LegacyChinese.tag(TagDimension.PATTERN, "山茶花"))
    }

    @Test
    fun englishTagsAreNotTouched() {
        val tags = GarmentTags.of(TagDimension.COLOR to listOf("white"))
        assertSame(tags, LegacyChinese.tags(tags))
    }

    /** Built-in names change to English; a name the user typed themselves stays */
    @Test
    fun onlyUntouchedDefaultNamesChange() {
        DefaultTaxonomy.all(0).forEach { term ->
            assertFalse(term.name.hasChinese(), term.name)
            val old = LegacyChinese.originalName(term.id) ?: return@forEach
            assertNotEquals(old, LegacyChinese.taxonomyName(term.id, old), term.id)
            assertEquals(term.name, LegacyChinese.taxonomyName(term.id, old))
            assertEquals("我的" + old, LegacyChinese.taxonomyName(term.id, "我的" + old))
        }
    }
}
