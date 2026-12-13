package com.example.vision

import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.view.WindowManager
import kotlin.math.abs

enum class ScreenLayoutClass {
    COMPACT,
    MEDIUM,
    EXPANDED
}

enum class ScreenShape {
    PORTRAIT_TALL,
    PORTRAIT_STANDARD,
    SQUARE_FOLDABLE,
    LANDSCAPE_WIDE,
    LANDSCAPE_TABLET
}

data class ScreenMetricsInfo(
    val widthPx: Int = 1080,
    val heightPx: Int = 2400,
    val density: Float = 2.75f,
    val widthDp: Int = 392,
    val heightDp: Int = 872,
    val layoutClass: ScreenLayoutClass = ScreenLayoutClass.COMPACT
) {
    val isLandscape: Boolean
        get() = widthPx > heightPx

    val minDimPx: Int
        get() = minOf(widthPx, heightPx)

    val maxDimPx: Int
        get() = maxOf(widthPx, heightPx)

    val aspectRatio: Float
        get() = widthPx.toFloat() / heightPx.coerceAtLeast(1).toFloat()

    val screenShape: ScreenShape
        get() {
            val ratio = aspectRatio
            return when {
                ratio in 0.85f..1.18f -> ScreenShape.SQUARE_FOLDABLE
                isLandscape && layoutClass == ScreenLayoutClass.EXPANDED -> ScreenShape.LANDSCAPE_TABLET
                isLandscape -> ScreenShape.LANDSCAPE_WIDE
                ratio < 0.52f -> ScreenShape.PORTRAIT_TALL
                else -> ScreenShape.PORTRAIT_STANDARD
            }
        }

    /**
     * Computes an adaptive 8x8 fallback board Rect that matches both the screen shape
     * (portrait, tall, square foldable, landscape, tablet) and an optional board aspect ratio.
     */
    fun recommendedOverlayBoardBounds(boardAspectRatio: Float = 1f): Rect {
        val safeW = widthPx.coerceAtLeast(240)
        val safeH = heightPx.coerceAtLeast(240)
        val clampedAspect = boardAspectRatio.coerceIn(0.62f, 1.60f)

        val maxAreaRatio = when (screenShape) {
            ScreenShape.PORTRAIT_TALL -> 0.90f
            ScreenShape.PORTRAIT_STANDARD -> 0.88f
            ScreenShape.SQUARE_FOLDABLE -> 0.78f
            ScreenShape.LANDSCAPE_WIDE -> 0.76f
            ScreenShape.LANDSCAPE_TABLET -> 0.72f
        }

        val maxAvailW = safeW * maxAreaRatio
        val maxAvailH = safeH * maxAreaRatio

        var boardW = maxAvailW
        var boardH = boardW / clampedAspect
        if (boardH > maxAvailH) {
            boardH = maxAvailH
            boardW = boardH * clampedAspect
        }

        val finalW = boardW.toInt().coerceIn(96, safeW)
        val finalH = boardH.toInt().coerceIn(96, safeH)
        val left = ((safeW - finalW) / 2).coerceAtLeast(0)
        val topOffsetRatio = when (screenShape) {
            ScreenShape.LANDSCAPE_WIDE, ScreenShape.LANDSCAPE_TABLET -> 0.52f
            else -> 0.50f
        }
        val top = ((safeH - finalH) * topOffsetRatio).toInt().coerceIn(0, (safeH - finalH).coerceAtLeast(0))
        return Rect(left, top, left + finalW, top + finalH)
    }
}

object ScreenMetricsResolver {

    fun resolve(context: Context): ScreenMetricsInfo {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)

        val (widthPx, heightPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = runCatching { wm.currentWindowMetrics.bounds }.getOrNull()
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                bounds.width() to bounds.height()
            } else {
                dm.widthPixels.coerceAtLeast(240) to dm.heightPixels.coerceAtLeast(240)
            }
        } else {
            dm.widthPixels.coerceAtLeast(240) to dm.heightPixels.coerceAtLeast(240)
        }

        val widthDp = (widthPx / density).toInt().coerceAtLeast(200)
        val heightDp = (heightPx / density).toInt().coerceAtLeast(200)
        val layoutClass = when {
            widthDp >= 840 -> ScreenLayoutClass.EXPANDED
            widthDp >= 600 -> ScreenLayoutClass.MEDIUM
            else -> ScreenLayoutClass.COMPACT
        }

        return ScreenMetricsInfo(
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
            widthDp = widthDp,
            heightDp = heightDp,
            layoutClass = layoutClass
        )
    }

    fun fromConfiguration(context: Context, config: Configuration?): ScreenMetricsInfo {
        val base = resolve(context)
        if (config == null) return base
        val density = if (config.densityDpi > 0) config.densityDpi / 160f else base.density
        val cfgWidthDp = if (config.screenWidthDp > 0) config.screenWidthDp else base.widthDp
        val cfgHeightDp = if (config.screenHeightDp > 0) config.screenHeightDp else base.heightDp

        val configMatchesOrientation = (cfgWidthDp > cfgHeightDp) == (base.widthPx > base.heightPx)
        val significantDpDelta = abs(base.widthDp - cfgWidthDp) > 24 || abs(base.heightDp - cfgHeightDp) > 24

        val widthPx = if (!configMatchesOrientation || significantDpDelta || base.widthPx <= 0) {
            (cfgWidthDp * density).toInt().coerceAtLeast(240)
        } else {
            base.widthPx
        }
        val heightPx = if (!configMatchesOrientation || significantDpDelta || base.heightPx <= 0) {
            (cfgHeightDp * density).toInt().coerceAtLeast(240)
        } else {
            base.heightPx
        }

        val effectiveWidthDp = (widthPx / density).toInt().coerceAtLeast(200)
        val effectiveHeightDp = (heightPx / density).toInt().coerceAtLeast(200)
        val layoutClass = when {
            effectiveWidthDp >= 840 -> ScreenLayoutClass.EXPANDED
            effectiveWidthDp >= 600 -> ScreenLayoutClass.MEDIUM
            else -> ScreenLayoutClass.COMPACT
        }
        return ScreenMetricsInfo(
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
            widthDp = effectiveWidthDp,
            heightDp = effectiveHeightDp,
            layoutClass = layoutClass
        )
    }
}
