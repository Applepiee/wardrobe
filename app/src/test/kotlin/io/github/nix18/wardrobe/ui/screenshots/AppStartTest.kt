package io.github.nix18.wardrobe.ui.screenshots

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.nix18.wardrobe.MainActivity
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Starts the real app with an empty wardrobe and opens the main pages: catches missing bindings, routes and bad migrations */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
class AppStartTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val outDir = File(System.getProperty("screenshotDir") ?: "build/screens").apply { mkdirs() }

    @Test
    fun opensEveryPage() {
        shoot("app-start")
        listOf("Agree and continue", "Agree", "Accept").firstOrNull { shown(it) }?.let { tap(it) }
        // Search is no tab: it opens from the wardrobe page and goes back there
        compose.waitUntil(15_000) { described("Search") }
        compose.onAllNodesWithContentDescription("Search").onFirst().performClick()
        waitFor("Find duplicates by photo")
        shoot("app-search")
        compose.onAllNodesWithContentDescription("Back").onFirst().performClick()
        compose.waitUntil(15_000) { described("Search") }
        listOf("Outfits" to "No outfits yet", "Try on" to null, "Suggest" to "What to buy next", "Profile" to null).forEach { (tab, title) ->
            tap(tab)
            title?.let { waitFor(it) }
            shoot("app-" + tab.lowercase().replace(' ', '-'))
        }
        waitFor("AI usage and cost")
        compose.onNode(hasText("AI usage and cost")).performScrollTo().performClick()
        waitFor("This month")
        shoot("app-usage")
    }

    private fun described(text: String) = compose.onAllNodesWithContentDescription(text).fetchSemanticsNodes().isNotEmpty()

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = compose.waitUntil(15_000) { shown(text) }

    private fun tap(text: String) {
        waitFor(text)
        compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
