package com.example

import android.content.Context
import android.graphics.Bitmap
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
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
