package com.taktey.simplepdfreader

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun welcomeOpensPicker() {
        var opened = false
        compose.setContent { ReaderTheme { ReaderApp(ReaderState.Empty, { opened = true }, {}, { _, _ -> }, {}) } }
        compose.onNodeWithText("Открыть PDF").assertIsDisplayed().performClick()
        assertTrue(opened)
        screenshot("welcome")
    }

    @Test fun readerCanNavigateZoomAndShare() {
        val session = PreviewPdfSource(samplePdf(RuntimeEnvironment.getApplication()))
        var shared = false
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Ready(session, 0, 0), {}, {}, { _, _ -> }, { shared = it === session })
        } }
        compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Страница 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Поделиться").performClick()
        assertTrue(shared)
        compose.onNodeWithContentDescription("Увеличить").performClick()
        compose.onNodeWithText("125%").assertIsDisplayed()
        compose.onNodeWithText("По ширине").performClick()
        compose.onNodeWithText("100%").assertIsDisplayed()
        compose.onNodeWithContentDescription("Следующая страница").performClick()
        compose.onNodeWithText("2 из 3").assertIsDisplayed()
        compose.onNodeWithText("2 из 3").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("3")
        compose.onNodeWithText("Перейти", useUnmergedTree = true).performClick()
        compose.onNodeWithText("3 из 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Следующая страница").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Предыдущая страница").performClick()
        compose.onNodeWithContentDescription("Предыдущая страница").performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Страница 1").fetchSemanticsNodes().isNotEmpty() }
        screenshot("reader")
        // The composition owns asynchronous page requests until the rule disposes it.
    }

    @Test fun tapTogglesReaderInPortrait() = checkTapToRead()

    @Test
    @Config(qualifiers = "w852dp-h393dp-land-xhdpi")
    fun tapTogglesReaderInLandscape() = checkTapToRead()

    private fun checkTapToRead() {
        val session = PreviewPdfSource(samplePdf(RuntimeEnvironment.getApplication()))
        var position = 0 to 0
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Ready(session, 1, 80), {}, {}, { page, offset -> position = page to offset }, {})
        } }
        compose.onNodeWithContentDescription("Увеличить").performClick()
        compose.onNodeWithText("125%").assertIsDisplayed()
        val viewport = compose.onNodeWithTag("document-viewport")
        val height = viewport.fetchSemanticsNode().size.height
        val before = position
        viewport.performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Поделиться").assertDoesNotExist()
        compose.onNodeWithContentDescription("Следующая страница").assertDoesNotExist()
        compose.onNodeWithText("125%").assertDoesNotExist()
        assertTrue(viewport.fetchSemanticsNode().size.height > height)
        assertEquals(before, position)
        viewport.performTouchInput { click(center) }
        compose.onNodeWithContentDescription("Поделиться").assertIsDisplayed()
        compose.onNodeWithText("125%").assertIsDisplayed()
        assertEquals(before, position)
        assertEquals(height, viewport.fetchSemanticsNode().size.height)
        compose.onNodeWithText("По ширине").performClick()
        compose.onNodeWithText("100%").assertIsDisplayed()
        fun assertFullWidth() {
            val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val page = compose.onNodeWithContentDescription("Страница 2").fetchSemanticsNode().boundsInRoot
            assertEquals(screen.left, page.left, 0f)
            assertEquals(screen.right, page.right, 0f)
        }
        assertFullWidth()
        viewport.performTouchInput { click(center) }
        compose.onNodeWithText("100%").assertDoesNotExist()
        assertFullWidth()
    }

    @Test fun invalidDocumentOffersAnotherFile() {
        var opened = false
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Error(R.string.error_invalid), { opened = true }, {}, { _, _ -> }, {})
        } }
        compose.onNodeWithText("Не удалось открыть PDF").assertIsDisplayed()
        compose.onNodeWithText("Открыть другой PDF").performClick()
        assertTrue(opened)
        screenshot("error")
    }

    @Test fun pinchAndDiagonalDragWorkOnTheSameViewport() {
        val session = PreviewPdfSource(samplePdf(RuntimeEnvironment.getApplication()))
        var position = 0
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Ready(session, 0, 0), {}, {}, { page, offset -> position = page * 10000 + offset }, {})
        } }
        val viewport = compose.onNodeWithTag("document-viewport")
        viewport.performTouchInput {
            pinch(start0 = Offset(width * .4f, height * .45f), end0 = Offset(width * .15f, height * .35f),
                start1 = Offset(width * .6f, height * .55f), end1 = Offset(width * .85f, height * .65f), durationMillis = 600)
        }
        compose.onNodeWithText("100%").assertDoesNotExist()
        fun xOffset() = viewport.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()
        val initialX = xOffset()
        val initialPosition = position
        viewport.performTouchInput {
            swipe(Offset(width * .7f, height * .65f), Offset(width * .35f, height * .4f), durationMillis = 500)
        }
        assertTrue("Diagonal drag must move horizontally", xOffset() > initialX)
        assertTrue("The same diagonal drag must also move vertically", position > initialPosition)
        viewport.performTouchInput {
            pinch(start0 = Offset(width * .15f, height * .35f), end0 = Offset(width * .4f, height * .45f),
                start1 = Offset(width * .85f, height * .65f), end1 = Offset(width * .6f, height * .55f), durationMillis = 600)
        }
        compose.onNodeWithText("100%").assertIsDisplayed()
        compose.onNodeWithText("По ширине").performClick()
        compose.onNodeWithText("100%").assertIsDisplayed()
        assertEquals(0f, xOffset())
        val beforeVertical = position
        viewport.performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue("Vertical scroll at 100% must remain available", position > beforeVertical)
    }

    @Test fun fastSwipeContinuesAfterReleaseAndStopsOnTouch() {
        val session = PreviewPdfSource(samplePdf(RuntimeEnvironment.getApplication()))
        var position = 0
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Ready(session, 0, 0), {}, {}, { page, offset -> position = page * 10000 + offset }, {})
        } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val viewport = compose.onNodeWithTag("document-viewport")
        viewport.performTouchInput { swipe(Offset(centerX, height * .65f), Offset(centerX, height * .4f), durationMillis = 120) }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        val releasedAt = position
        compose.mainClock.advanceTimeBy(160)
        compose.waitForIdle()
        assertTrue("Release must continue scrolling", position > releasedAt)
        viewport.performTouchInput { down(center) }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        val stoppedAt = position
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        assertEquals("Touch must stop inertia", stoppedAt, position)
        viewport.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithContentDescription("Поделиться").assertIsDisplayed()
    }

    @Test fun recentDocumentsCanBeOpenedFromHome() {
        val recent = RecentDocument("saved/document.pdf", "Документ.pdf", 1_700_000_000_000)
        var selected: RecentDocument? = null
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Empty, {}, {}, { _, _ -> }, {}, listOf(recent), { selected = it })
        } }
        compose.onNodeWithText("Недавние документы").performScrollTo().performClick()
        screenshot("recent")
        compose.onNodeWithText("Документ.pdf").assertIsDisplayed().performClick()
        assertEquals(recent, selected)
    }

    @Test fun deletingRecentDocumentRequiresConfirmation() {
        val recent = RecentDocument("saved/document.pdf", "Документ.pdf", 1_700_000_000_000)
        var deleted: RecentDocument? = null
        var cleared = false
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Empty, {}, {}, { _, _ -> }, {}, listOf(recent), {},
                onRecentDelete = { deleted = it }, onRecentClear = { cleared = true })
        } }
        compose.onNodeWithText("Недавние документы").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Удалить локальную копию").performClick()
        assertNull(deleted)
        compose.onNodeWithText("Отмена").performClick()
        assertNull(deleted)
        compose.onNodeWithContentDescription("Удалить локальную копию").performClick()
        compose.onNodeWithText("Удалить", useUnmergedTree = true).performClick()
        assertEquals(recent, deleted)
        compose.onNodeWithText("Удалить все локальные копии").performClick()
        assertFalse(cleared)
        compose.onNodeWithText("Удалить", useUnmergedTree = true).performClick()
        assertTrue(cleared)
    }

    @Test fun screenshotProtectionCanBeEnabled() {
        var protected = false
        compose.setContent { ReaderTheme {
            ReaderApp(ReaderState.Empty, {}, {}, { _, _ -> }, {}, onProtectionChange = { protected = it })
        } }
        compose.onNode(isToggleable()).performScrollTo().performClick()
        assertTrue(protected)
    }

    @Test fun recentDocumentsHaveAnEmptyState() {
        compose.setContent { ReaderTheme { ReaderApp(ReaderState.Empty, {}, {}, { _, _ -> }, {}) } }
        compose.onNodeWithText("Недавние документы").performScrollTo().performClick()
        compose.onNodeWithText("Пока нет открытых документов").assertIsDisplayed()
        compose.onNodeWithText("На главную").performClick()
        compose.onNodeWithText("Открыть PDF").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land-xhdpi")
    fun welcomeRemainsUsableInLandscape() {
        var opened = false
        compose.setContent { ReaderTheme { ReaderApp(ReaderState.Empty, { opened = true }, {}, { _, _ -> }, {}) } }
        compose.onNodeWithText("Открыть PDF").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(opened)
        screenshot("welcome-landscape")
    }

    private fun screenshot(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
