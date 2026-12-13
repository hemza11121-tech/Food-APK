package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.chess.AppLanguage
import com.example.chess.PieceColor
import com.example.data.ChessAssistantStateHolder
import com.example.data.LocaleHelper
import com.example.overlay.ChessOverlayManager
import com.example.vision.AccessibilityBoardParser
import com.example.vision.ScreenCaptureBoardAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `all five supported languages resolve localized strings cleanly`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()

        val arCtx = LocaleHelper.localizedContext(baseContext, AppLanguage.ARABIC)
        val enCtx = LocaleHelper.localizedContext(baseContext, AppLanguage.ENGLISH)
        val frCtx = LocaleHelper.localizedContext(baseContext, AppLanguage.FRENCH)
        val ruCtx = LocaleHelper.localizedContext(baseContext, AppLanguage.RUSSIAN)
        val zhCtx = LocaleHelper.localizedContext(baseContext, AppLanguage.CHINESE)

        assertEquals("AI Chess View", arCtx.getString(R.string.app_name))
        assertEquals("الإعدادات", arCtx.getString(R.string.nav_settings))
        assertEquals("Settings", enCtx.getString(R.string.nav_settings))
        assertEquals("Paramètres", frCtx.getString(R.string.nav_settings))
        assertEquals("Настройки", ruCtx.getString(R.string.nav_settings))
        assertEquals("设置", zhCtx.getString(R.string.nav_settings))
    }

    @Test
    fun `overlay manager rejects non accessibility context and cleans up safely`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(ChessOverlayManager.canShowOverlay(baseContext, fromAccessibilityService = true))

        ChessOverlayManager.hideAll()
        assertFalse(ChessAssistantStateHolder.isOverlayVisible.value)
    }

    @Test
    fun `accessibility parser and screenshot analyzer safely handle invalid inputs`() {
        assertNull(AccessibilityBoardParser.parseRootNode(null, "com.test", PieceColor.WHITE))

        val tiny = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        assertNull(ScreenCaptureBoardAnalyzer.detectBoardBoundsFromBitmap(tiny))
        tiny.recycle()

        val recycled = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        recycled.recycle()
        assertNull(
            ScreenCaptureBoardAnalyzer.analyzeScreenshotIfBoardDetected(
                bitmap = recycled,
                sourcePackage = "com.test",
                activeColorHint = PieceColor.WHITE
            )
        )
    }

    @Test
    fun `screen capture analyzer adapts automatically to portrait, off-center landscape tablet, and compact screens`() {
        fun createScreenWithBoard(
            screenW: Int,
            screenH: Int,
            boardLeft: Int,
            boardTop: Int,
            boardSize: Int
        ): Bitmap {
            val bmp = Bitmap.createBitmap(screenW, screenH, Bitmap.Config.ARGB_8888)
            val bgColor = Color.rgb(22, 26, 34)
            val lightColor = Color.rgb(238, 224, 198)
            val darkColor = Color.rgb(118, 150, 86)
            val pixels = IntArray(screenW * screenH) { bgColor }
            val sq = boardSize / 8f
            val boardRight = (boardLeft + boardSize).coerceAtMost(screenW)
            val boardBottom = (boardTop + boardSize).coerceAtMost(screenH)
            for (y in boardTop.coerceAtLeast(0) until boardBottom) {
                val r = ((y - boardTop) / sq).toInt().coerceIn(0, 7)
                val rowOffset = y * screenW
                for (x in boardLeft.coerceAtLeast(0) until boardRight) {
                    val c = ((x - boardLeft) / sq).toInt().coerceIn(0, 7)
                    pixels[rowOffset + x] = if ((r + c) % 2 == 0) lightColor else darkColor
                }
            }
            bmp.setPixels(pixels, 0, screenW, 0, 0, screenW, screenH)
            return bmp
        }

        // 1. Portrait phone (720x1440)
        val portrait = createScreenWithBoard(720, 1440, boardLeft = 36, boardTop = 360, boardSize = 648)
        val pRect = ScreenCaptureBoardAnalyzer.detectBoardBoundsFromBitmap(portrait)
        portrait.recycle()
        assertNotNull(pRect)
        assertTrue("Portrait left rect=$pRect", abs(pRect!!.left - 36) <= 32)
        assertTrue("Portrait top rect=$pRect", abs(pRect.top - 360) <= 40)
        assertTrue("Portrait size rect=$pRect", abs(pRect.width() - 648) <= 40)

        // 2. Landscape / Tablet with off-center left-aligned board (1600x900)
        val tablet = createScreenWithBoard(1600, 900, boardLeft = 48, boardTop = 52, boardSize = 800)
        val tRect = ScreenCaptureBoardAnalyzer.detectBoardBoundsFromBitmap(tablet)
        tablet.recycle()
        assertNotNull(tRect)
        assertTrue("Expected off-center left near 48, got $tRect", abs(tRect!!.left - 48) <= 40)
        assertTrue("Expected top near 52, got $tRect", abs(tRect.top - 52) <= 40)
        assertTrue("Expected size near 800, got $tRect", abs(tRect.width() - 800) <= 48)

        // 3. Compact narrow screen (360x640)
        val compact = createScreenWithBoard(360, 640, boardLeft = 20, boardTop = 160, boardSize = 320)
        val cRect = ScreenCaptureBoardAnalyzer.detectBoardBoundsFromBitmap(compact)
        compact.recycle()
        assertNotNull(cRect)
        assertTrue("Compact left rect=$cRect", abs(cRect!!.left - 20) <= 24)
        assertTrue("Compact top rect=$cRect", abs(cRect.top - 160) <= 32)
        assertTrue("Compact size rect=$cRect", abs(cRect.width() - 320) <= 32)

        // 4. Rectangular Wide board (640x480) on Landscape Tablet (1440x900)
        val rectWideBmp = Bitmap.createBitmap(1440, 900, Bitmap.Config.ARGB_8888)
        run {
            val bgColor = Color.rgb(18, 22, 28)
            val lightColor = Color.rgb(232, 220, 194)
            val darkColor = Color.rgb(74, 118, 168) // Low-luminance-delta blue board theme
            val pixels = IntArray(1440 * 900) { bgColor }
            val bLeft = 80
            val bTop = 180
            val bW = 640
            val bH = 480
            val sqW = bW / 8f
            val sqH = bH / 8f
            for (y in bTop until (bTop + bH)) {
                val r = ((y - bTop) / sqH).toInt().coerceIn(0, 7)
                val rowOffset = y * 1440
                for (x in bLeft until (bLeft + bW)) {
                    val c = ((x - bLeft) / sqW).toInt().coerceIn(0, 7)
                    pixels[rowOffset + x] = if ((r + c) % 2 == 0) lightColor else darkColor
                }
            }
            // Place 4 white pieces on bottom ranks and 4 black pieces on top ranks
            fun drawBlockPiece(rankDisplayRow: Int, fileCol: Int, pieceColor: Int) {
                val cx = (bLeft + (fileCol + 0.5f) * sqW).toInt()
                val cy = (bTop + (rankDisplayRow + 0.5f) * sqH).toInt()
                val rw = (sqW * 0.24f).toInt().coerceAtLeast(4)
                val rh = (sqH * 0.28f).toInt().coerceAtLeast(4)
                for (py in (cy - rh)..(cy + rh)) {
                    for (px in (cx - rw)..(cx + rw)) {
                        pixels[py * 1440 + px] = pieceColor
                    }
                }
            }
            val whitePiece = Color.rgb(252, 252, 252)
            val blackPiece = Color.rgb(20, 20, 24)
            drawBlockPiece(0, 0, blackPiece)
            drawBlockPiece(0, 4, blackPiece)
            drawBlockPiece(1, 3, blackPiece)
            drawBlockPiece(6, 4, whitePiece)
            drawBlockPiece(7, 4, whitePiece)
            drawBlockPiece(7, 0, whitePiece)
            rectWideBmp.setPixels(pixels, 0, 1440, 0, 0, 1440, 900)
        }
        val detectedWideBounds = ScreenCaptureBoardAnalyzer.detectBoardBoundsFromBitmap(rectWideBmp)
        assertNotNull("Rectangular wide board bounds should be detected", detectedWideBounds)
        val wideDetection = ScreenCaptureBoardAnalyzer.analyzeScreenshotIfBoardDetected(
            bitmap = rectWideBmp,
            sourcePackage = "com.chess.rect",
            activeColorHint = PieceColor.WHITE
        )
        rectWideBmp.recycle()
        assertNotNull("Rectangular wide board should be detected (bounds=$detectedWideBounds)", wideDetection)
        val wideBounds = wideDetection!!.boardBounds!!
        assertTrue("Expected wide rect width ~640, got $wideBounds", abs(wideBounds.width() - 640) <= 44)
        assertTrue("Expected wide rect height ~480, got $wideBounds", abs(wideBounds.height() - 480) <= 44)
        assertEquals(com.example.chess.BoardShapeType.RECTANGULAR_WIDE, wideDetection.gridGeometry?.shapeType)
        assertTrue(wideDetection.whiteAtBottom)
        assertTrue(wideDetection.pieceCount >= 5)

        // 5. Rectangular Tall board (360x480) on Portrait Tall screen (720x1440)
        val rectTallBmp = Bitmap.createBitmap(720, 1440, Bitmap.Config.ARGB_8888)
        run {
            val bgColor = Color.rgb(16, 18, 22)
            val lightColor = Color.rgb(236, 224, 200)
            val darkColor = Color.rgb(92, 134, 96)
            val pixels = IntArray(720 * 1440) { bgColor }
            val bLeft = 180
            val bTop = 420
            val bW = 360
            val bH = 480
            val sqW = bW / 8f
            val sqH = bH / 8f
            for (y in bTop until (bTop + bH)) {
                val r = ((y - bTop) / sqH).toInt().coerceIn(0, 7)
                val rowOffset = y * 720
                for (x in bLeft until (bLeft + bW)) {
                    val c = ((x - bLeft) / sqW).toInt().coerceIn(0, 7)
                    pixels[rowOffset + x] = if ((r + c) % 2 == 0) lightColor else darkColor
                }
            }
            rectTallBmp.setPixels(pixels, 0, 720, 0, 0, 720, 1440)
        }
        val tallBounds = ScreenCaptureBoardAnalyzer.detectBoardBoundsFromBitmap(rectTallBmp)
        rectTallBmp.recycle()
        assertNotNull("Rectangular tall board bounds should be detected", tallBounds)
        assertTrue("Expected tall rect width ~360, got $tallBounds", abs(tallBounds!!.width() - 360) <= 40)
        assertTrue("Expected tall rect height ~480, got $tallBounds", abs(tallBounds.height() - 480) <= 40)
        assertEquals(
            com.example.chess.BoardShapeType.RECTANGULAR_TALL,
            com.example.chess.BoardGridGeometry(tallBounds).shapeType
        )
    }

    @Test
    fun `screen metrics recommended overlay grid bounds adapt across portrait, foldable, and tablet screens`() {
        val portraitTall = com.example.vision.ScreenMetricsInfo(
            widthPx = 1080,
            heightPx = 2400,
            density = 2.75f,
            widthDp = 392,
            heightDp = 872,
            layoutClass = com.example.vision.ScreenLayoutClass.COMPACT
        )
        val pBounds = portraitTall.recommendedOverlayBoardBounds(1f)
        assertEquals(pBounds.width(), pBounds.height())
        assertTrue(pBounds.right <= 1080 && pBounds.bottom <= 2400)

        val foldable = com.example.vision.ScreenMetricsInfo(
            widthPx = 1800,
            heightPx = 1850,
            density = 2.5f,
            widthDp = 720,
            heightDp = 740,
            layoutClass = com.example.vision.ScreenLayoutClass.MEDIUM
        )
        val fBounds = foldable.recommendedOverlayBoardBounds(1f)
        assertTrue(fBounds.width() in 800..1500)
        assertTrue(fBounds.right <= 1800 && fBounds.bottom <= 1850)

        val tabletLandscape = com.example.vision.ScreenMetricsInfo(
            widthPx = 2560,
            heightPx = 1600,
            density = 2.0f,
            widthDp = 1280,
            heightDp = 800,
            layoutClass = com.example.vision.ScreenLayoutClass.EXPANDED
        )
        val tWideRect = tabletLandscape.recommendedOverlayBoardBounds(1.30f)
        assertTrue(tWideRect.width() > tWideRect.height())
        assertTrue(tWideRect.right <= 2560 && tWideRect.bottom <= 1600)
    }

    @Test
    fun `main activity launches and navigates tabs, moves piece, and switches language without crashing`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_top_language").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_toggle_service").assertIsDisplayed()

        // Switch language via top bar switcher button (Russian -> Arabic)
        composeRule.onNodeWithTag("btn_top_language").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_top_lang_ru").performClick()
        composeRule.waitForIdle()

        // Navigate to Analyzer Lab and execute an animated move into Move History
        composeRule.onNodeWithTag("nav_analyzer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chip_reset_board").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("square_e2").performScrollTo().performClick()
        composeRule.onNodeWithTag("square_e4").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_move_0").performScrollTo().assertIsDisplayed()

        // Step back and forward in move history
        composeRule.onNodeWithTag("btn_history_back").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_history_forward").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Navigate to Settings and switch language
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chip_lang_en").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("chip_lang_ar").performClick()
        composeRule.waitForIdle()
    }
}
