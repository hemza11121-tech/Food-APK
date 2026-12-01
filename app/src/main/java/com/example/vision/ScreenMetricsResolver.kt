package com.example.vision

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.WindowManager

enum class ScreenLayoutClass {
    COMPACT,
    MEDIUM,
    EXPANDED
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
        val widthPx = if (base.widthPx > 0) base.widthPx else (cfgWidthDp * density).toInt()
        val heightPx = if (base.heightPx > 0) base.heightPx else (cfgHeightDp * density).toInt()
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
