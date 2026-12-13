package com.example.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.example.R
import com.example.chess.EngineAnalysis
import com.example.chess.UciMove
import com.example.chess.UiText
import com.example.data.AssistantCommand
import com.example.data.ChessAssistantStateHolder
import com.example.data.LocaleHelper
import com.example.vision.ScreenMetricsResolver
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object ChessOverlayManager {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var arrowWindowManager: WindowManager? = null
    private var hudWindowManager: WindowManager? = null
    private var arrowOverlayView: BoardArrowOverlayView? = null
    private var hudView: LinearLayout? = null
    private var hudParams: WindowManager.LayoutParams? = null
    private var arrowParams: WindowManager.LayoutParams? = null

    private var hudMoveText: TextView? = null
    private var hudEvalText: TextView? = null
    private var hudAnalyzeBtn: ImageButton? = null
    private var hudArrowBtn: ImageButton? = null
    private var hudFlipBtn: ImageButton? = null
    private var hudCloseBtn: ImageButton? = null

    private var currentOpacity: Float = 0.85f
    private var usingAccessibilityOverlay: Boolean = false

    @Volatile
    private var overlayGeneration: Long = 0L

    fun canShowOverlay(context: Context, fromAccessibilityService: Boolean): Boolean {
        val isA11yContext = fromAccessibilityService && (context is AccessibilityService)
        return isA11yContext || Settings.canDrawOverlays(context)
    }

    fun showOrUpdate(
        context: Context,
        fromAccessibilityService: Boolean,
        analysis: EngineAnalysis?,
        boardBounds: Rect?,
        whiteAtBottom: Boolean,
        arrowVisible: Boolean,
        opacity: Float
    ) {
        val expectedGeneration = overlayGeneration
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post {
                if (expectedGeneration != overlayGeneration) return@post
                showOrUpdateInternal(
                    context = context,
                    fromAccessibilityService = fromAccessibilityService,
                    analysis = analysis,
                    boardBounds = boardBounds,
                    whiteAtBottom = whiteAtBottom,
                    arrowVisible = arrowVisible,
                    opacity = opacity
                )
            }
        } else {
            showOrUpdateInternal(
                context = context,
                fromAccessibilityService = fromAccessibilityService,
                analysis = analysis,
                boardBounds = boardBounds,
                whiteAtBottom = whiteAtBottom,
                arrowVisible = arrowVisible,
                opacity = opacity
            )
        }
    }

    private fun showOrUpdateInternal(
        context: Context,
        fromAccessibilityService: Boolean,
        analysis: EngineAnalysis?,
        boardBounds: Rect?,
        whiteAtBottom: Boolean,
        arrowVisible: Boolean,
        opacity: Float
    ) {
        // Only AccessibilityService's own Context holds the active token required for TYPE_ACCESSIBILITY_OVERLAY.
        val effectiveA11y = fromAccessibilityService && (context is AccessibilityService)
        if (effectiveA11y && !ChessAssistantStateHolder.isAccessibilityConnected.value) {
            return
        }
        if (!effectiveA11y && !Settings.canDrawOverlays(context)) {
            return
        }

        val overlayType = resolveWindowType(effectiveA11y)
        val uiContext = resolveUiWindowContext(context, effectiveA11y, overlayType)
        val wm = (uiContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return

        // If switching between Accessibility overlay and SYSTEM_ALERT_WINDOW (or changing WindowManager owner),
        // tear down old views using their original WindowManager references first to prevent BadTokenException.
        val wmChanged = (arrowOverlayView != null && arrowWindowManager !== wm) ||
            (hudView != null && hudWindowManager !== wm)
        if ((arrowOverlayView != null || hudView != null) && (usingAccessibilityOverlay != effectiveA11y || wmChanged)) {
            hideAllInternal()
        }
        usingAccessibilityOverlay = effectiveA11y
        currentOpacity = opacity.coerceIn(0.25f, 1.0f)

        val localizedCtx = LocaleHelper.localizedContext(
            uiContext,
            ChessAssistantStateHolder.currentLanguage.value
        )

        // Always inflate overlay Views with the real Service/Window context (not createConfigurationContext wrapper),
        // while reading localized text from localizedCtx.
        ensureArrowOverlay(uiContext, wm, overlayType, effectiveA11y)
        ensureHudOverlay(uiContext, localizedCtx, wm, overlayType)
        clampHudInsideDisplay(uiContext, wm)

        arrowOverlayView?.updateState(
            move = if (arrowVisible) analysis?.bestMove else null,
            bounds = boardBounds,
            whiteAtBottom = whiteAtBottom,
            arrowVisible = arrowVisible,
            opacity = if (effectiveA11y) currentOpacity else currentOpacity.coerceAtMost(0.80f)
        )

        updateHudContent(localizedCtx, analysis, arrowVisible)
        val hasAnyView = arrowOverlayView != null || hudView != null
        ChessAssistantStateHolder.setOverlayVisible(hasAnyView)
    }

    private fun clampHudInsideDisplay(context: Context, wm: WindowManager) {
        val view = hudView ?: return
        val params = hudParams ?: return
        if (view.windowToken == null) return
        val metrics = ScreenMetricsResolver.resolve(context)
        val estW = view.width.takeIf { it > 0 } ?: (metrics.density * 240f).toInt()
        val estH = view.height.takeIf { it > 0 } ?: (metrics.density * 52f).toInt()
        val maxX = (metrics.widthPx - estW).coerceAtLeast(0)
        val maxY = (metrics.heightPx - estH).coerceAtLeast(0)
        val clampedX = params.x.coerceIn(0, maxX)
        val clampedY = params.y.coerceIn(0, maxY)
        if (clampedX != params.x || clampedY != params.y) {
            params.x = clampedX
            params.y = clampedY
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    private fun resolveUiWindowContext(
        context: Context,
        effectiveA11y: Boolean,
        overlayType: Int
    ): Context {
        if (effectiveA11y || context is android.app.Service || context is android.app.Activity) {
            return context
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
                if (display != null) {
                    context.createWindowContext(display, overlayType, null)
                } else {
                    context
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                @Suppress("DEPRECATION")
                context.createWindowContext(overlayType, null)
            } else {
                context
            }
        }.getOrDefault(context)
    }

    fun hideAll() {
        overlayGeneration++
        mainHandler.removeCallbacksAndMessages(null)
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { hideAllInternal() }
        } else {
            hideAllInternal()
        }
    }

    private fun hideAllInternal() {
        arrowOverlayView?.let { view ->
            val wm = arrowWindowManager
            runCatching { wm?.removeViewImmediate(view) }
                .onFailure { runCatching { wm?.removeView(view) } }
        }
        hudView?.let { view ->
            val wm = hudWindowManager
            runCatching { wm?.removeViewImmediate(view) }
                .onFailure { runCatching { wm?.removeView(view) } }
        }
        arrowOverlayView = null
        arrowParams = null
        arrowWindowManager = null
        hudView = null
        hudParams = null
        hudWindowManager = null
        hudMoveText = null
        hudEvalText = null
        hudAnalyzeBtn = null
        hudArrowBtn = null
        hudFlipBtn = null
        hudCloseBtn = null
        ChessAssistantStateHolder.setOverlayVisible(false)
    }

    private fun resolveWindowType(effectiveA11y: Boolean): Int {
        return when {
            effectiveA11y -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else -> @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun ensureArrowOverlay(
        context: Context,
        wm: WindowManager,
        windowType: Int,
        effectiveA11y: Boolean
    ) {
        if (arrowOverlayView != null) return

        val view = BoardArrowOverlayView(context)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = if (effectiveA11y) 1.0f else 0.80f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        runCatching {
            wm.addView(view, params)
            arrowOverlayView = view
            arrowParams = params
            arrowWindowManager = wm
        }.onFailure {
            ChessAssistantStateHolder.setError(UiText.Resource(R.string.err_overlay_permission_required))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureHudOverlay(
        viewContext: Context,
        localizedCtx: Context,
        wm: WindowManager,
        windowType: Int
    ) {
        if (hudView != null) return

        val screenMetrics = ScreenMetricsResolver.resolve(viewContext)
        val density = screenMetrics.density
        val isCompactNarrow = screenMetrics.widthDp < 360
        val touchSlop = ViewConfiguration.get(viewContext).scaledTouchSlop
        fun dp(value: Int): Int = (value * density).toInt()

        val container = LinearLayout(viewContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(if (isCompactNarrow) 8 else 12), dp(6), dp(if (isCompactNarrow) 8 else 10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#800D3B7A"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#FF22C55E"))
            }
            elevation = dp(8).toFloat()
        }

        val moveView = TextView(viewContext).apply {
            text = localizedCtx.getString(R.string.overlay_ready)
            setTextColor(Color.parseColor("#FFF3F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isCompactNarrow) 12.5f else 14f)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(4), 0, dp(6), 0)
        }

        val evalView = TextView(viewContext).apply {
            text = "--"
            setTextColor(Color.parseColor("#FF34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isCompactNarrow) 11f else 12f)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF064E3B"))
                cornerRadius = dp(10).toFloat()
            }
            setPadding(dp(if (isCompactNarrow) 6 else 8), dp(3), dp(if (isCompactNarrow) 6 else 8), dp(3))
        }

        fun createActionBtn(iconRes: Int, desc: String, onClick: () -> Unit): ImageButton {
            return ImageButton(viewContext).apply {
                setImageResource(iconRes)
                contentDescription = desc
                setColorFilter(Color.parseColor("#FFF3F4F6"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#FF1F2630"))
                    shape = GradientDrawable.OVAL
                }
                val size = dp(if (isCompactNarrow) 30 else 34)
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginStart = dp(if (isCompactNarrow) 4 else 6)
                }
                setOnClickListener { onClick() }
            }
        }

        val analyzeBtn = createActionBtn(
            android.R.drawable.ic_menu_rotate,
            localizedCtx.getString(R.string.overlay_cd_analyze)
        ) {
            ChessAssistantStateHolder.sendCommand(AssistantCommand.AnalyzeNow)
        }
        val arrowBtn = createActionBtn(
            android.R.drawable.ic_menu_view,
            localizedCtx.getString(R.string.overlay_cd_toggle_arrow)
        ) {
            ChessAssistantStateHolder.toggleArrowVisibility()
        }
        val flipBtn = createActionBtn(
            android.R.drawable.ic_menu_revert,
            localizedCtx.getString(R.string.overlay_cd_flip_side)
        ) {
            ChessAssistantStateHolder.toggleTurnOverride()
        }
        val closeBtn = createActionBtn(
            android.R.drawable.ic_menu_close_clear_cancel,
            localizedCtx.getString(R.string.overlay_cd_close)
        ) {
            hideAll()
        }

        container.addView(moveView)
        container.addView(evalView)
        container.addView(analyzeBtn)
        container.addView(arrowBtn)
        container.addView(flipBtn)
        container.addView(closeBtn)

        @SuppressLint("RtlHardcoded")
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            // Always anchor to physical LEFT so rawX drag deltas align in both LTR and RTL (Arabic) locales
            gravity = Gravity.TOP or Gravity.LEFT
            x = (screenMetrics.widthPx * 0.04f).toInt().coerceAtLeast(dp(10))
            y = (screenMetrics.heightPx * 0.08f).toInt().coerceIn(dp(24), dp(96))
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        container.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging && view === hudView && view.windowToken != null) {
                        val liveMetrics = ScreenMetricsResolver.resolve(view.context)
                        val maxX = (liveMetrics.widthPx - view.width).coerceAtLeast(0)
                        val maxY = (liveMetrics.heightPx - view.height).coerceAtLeast(0)
                        params.x = (initialX + dx.toInt()).coerceIn(0, maxX)
                        params.y = (initialY + dy.toInt()).coerceIn(0, maxY)
                        runCatching { wm.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(container, params)
            hudView = container
            hudParams = params
            hudWindowManager = wm
            hudMoveText = moveView
            hudEvalText = evalView
            hudAnalyzeBtn = analyzeBtn
            hudArrowBtn = arrowBtn
            hudFlipBtn = flipBtn
            hudCloseBtn = closeBtn
        }.onFailure {
            ChessAssistantStateHolder.setError(UiText.Resource(R.string.err_overlay_permission_required))
        }
    }

    private fun updateHudContent(localizedCtx: Context, analysis: EngineAnalysis?, arrowVisible: Boolean) {
        hudMoveText?.text = analysis?.bestMove?.formattedArrow()
            ?: localizedCtx.getString(R.string.overlay_ready)
        hudEvalText?.text = analysis?.evaluationText ?: "--"
        hudArrowBtn?.alpha = if (arrowVisible) 1.0f else 0.45f
        hudAnalyzeBtn?.contentDescription = localizedCtx.getString(R.string.overlay_cd_analyze)
        hudArrowBtn?.contentDescription = localizedCtx.getString(R.string.overlay_cd_toggle_arrow)
        hudFlipBtn?.contentDescription = localizedCtx.getString(R.string.overlay_cd_flip_side)
        hudCloseBtn?.contentDescription = localizedCtx.getString(R.string.overlay_cd_close)
    }

    private class BoardArrowOverlayView(context: Context) : View(context) {

        private var move: UciMove? = null
        private var boardBounds: Rect? = null
        private var whiteAtBottom: Boolean = true
        private var arrowVisible: Boolean = true
        private var overlayOpacity: Float = 0.85f

        private val screenLoc = IntArray(2)
        private val arrowPath = Path()
        private val fromRectF = RectF()
        private val toRectF = RectF()

        private val squareFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val squareBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val shaftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#FFF59E0B")
        }

        private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF0E1116")
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

        private val calibrationFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#6610B981")
            pathEffect = DashPathEffect(floatArrayOf(16f, 12f), 0f)
        }

        private val cornerBracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val gridSquareTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }

        private val coordLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }

        fun updateState(
            move: UciMove?,
            bounds: Rect?,
            whiteAtBottom: Boolean,
            arrowVisible: Boolean,
            opacity: Float
        ) {
            this.move = move
            this.boardBounds = bounds?.let { Rect(it) }
            this.whiteAtBottom = whiteAtBottom
            this.arrowVisible = arrowVisible
            this.overlayOpacity = opacity.coerceIn(0.25f, 1.0f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (width <= 0 || height <= 0 || !arrowVisible) return
            val activeMove = move
            if (activeMove == null && boardBounds == null) return

            getLocationOnScreen(screenLoc)
            val rawBounds = resolveAdaptiveBoardBounds(screenLoc)
            if (rawBounds.width() < 64 || rawBounds.height() < 64) return

            val left = rawBounds.left - screenLoc[0].toFloat()
            val top = rawBounds.top - screenLoc[1].toFloat()
            val boardW = rawBounds.width().toFloat()
            val boardH = rawBounds.height().toFloat()
            val sqW = boardW / 8f
            val sqH = boardH / 8f
            val unitSq = minOf(sqW, sqH)

            val alpha255 = (overlayOpacity * 255).toInt().coerceIn(40, 255)

            // Adaptive translucent 8x8 grid aligned to the exact chessboard shape (square or rectangular)
            gridSquareTintPaint.color = Color.argb((alpha255 * 0.10f).toInt(), 14, 17, 22)
            canvas.drawRect(left, top, left + boardW, top + boardH, gridSquareTintPaint)
            gridLinePaint.strokeWidth = (unitSq * 0.025f).coerceIn(1.2f, 3.0f)
            gridLinePaint.color = Color.argb((alpha255 * 0.24f).toInt(), 52, 211, 153)
            for (i in 1..7) {
                val gx = left + i * sqW
                val gy = top + i * sqH
                canvas.drawLine(gx, top, gx, top + boardH, gridLinePaint)
                canvas.drawLine(left, gy, left + boardW, gy, gridLinePaint)
            }
            calibrationFramePaint.color = Color.argb((alpha255 * 0.45f).toInt(), 16, 185, 129)
            canvas.drawRect(left, top, left + boardW, top + boardH, calibrationFramePaint)

            // Glowing corner calibration brackets so board bounds lock visually at any screen size
            val bracketLen = (unitSq * 0.42f).coerceIn(14f, 40f)
            cornerBracketPaint.strokeWidth = (unitSq * 0.065f).coerceIn(3f, 7f)
            cornerBracketPaint.color = Color.argb((alpha255 * 0.92f).toInt(), 52, 211, 153)
            val right = left + boardW
            val bottom = top + boardH
            // Top-Left
            canvas.drawLine(left, top + bracketLen, left, top, cornerBracketPaint)
            canvas.drawLine(left, top, left + bracketLen, top, cornerBracketPaint)
            // Top-Right
            canvas.drawLine(right - bracketLen, top, right, top, cornerBracketPaint)
            canvas.drawLine(right, top, right, top + bracketLen, cornerBracketPaint)
            // Bottom-Left
            canvas.drawLine(left, bottom - bracketLen, left, bottom, cornerBracketPaint)
            canvas.drawLine(left, bottom, left + bracketLen, bottom, cornerBracketPaint)
            // Bottom-Right
            canvas.drawLine(right - bracketLen, bottom, right, bottom, cornerBracketPaint)
            canvas.drawLine(right, bottom - bracketLen, right, bottom, cornerBracketPaint)

            // Subtle file/rank calibration ticks along bottom & left edges matching board orientation
            coordLabelPaint.color = Color.argb((alpha255 * 0.68f).toInt(), 243, 244, 246)
            coordLabelPaint.textSize = (unitSq * 0.20f).coerceIn(10f, 22f)
            for (i in 0..7) {
                val fileChar = if (whiteAtBottom) ('a' + i) else ('h' - i)
                val rankChar = if (whiteAtBottom) ('8' - i) else ('1' + i)
                canvas.drawText(
                    fileChar.toString(),
                    left + (i + 0.84f) * sqW,
                    bottom - (sqH * 0.08f).coerceAtLeast(4f),
                    coordLabelPaint
                )
                canvas.drawText(
                    rankChar.toString(),
                    left + (sqW * 0.14f).coerceAtLeast(8f),
                    top + (i + 0.28f) * sqH,
                    coordLabelPaint
                )
            }

            if (activeMove == null) return

            fun fillSquareRect(file: Int, rank: Int, out: RectF) {
                val col = if (whiteAtBottom) file else 7 - file
                val row = if (whiteAtBottom) 7 - rank else rank
                val sLeft = left + col * sqW
                val sTop = top + row * sqH
                out.set(sLeft, sTop, sLeft + sqW, sTop + sqH)
            }

            fillSquareRect(activeMove.from.file, activeMove.from.rank, fromRectF)
            fillSquareRect(activeMove.to.file, activeMove.to.rank, toRectF)
            val fromRect = fromRectF
            val toRect = toRectF

            // Medium semi-transparent square fills (~44%-48% of overlayOpacity) keep pieces readable underneath
            squareBorderPaint.strokeWidth = (unitSq * 0.055f).coerceIn(3f, 6f)
            squareFillPaint.color = Color.argb((alpha255 * 0.44f).toInt(), 245, 158, 11)
            squareBorderPaint.color = Color.argb((alpha255 * 0.85f).toInt(), 245, 158, 11)
            canvas.drawRect(fromRect, squareFillPaint)
            canvas.drawRect(fromRect, squareBorderPaint)

            squareFillPaint.color = Color.argb((alpha255 * 0.48f).toInt(), 16, 185, 129)
            squareBorderPaint.color = Color.argb(alpha255, 52, 211, 153)
            canvas.drawRect(toRect, squareFillPaint)
            canvas.drawRect(toRect, squareBorderPaint)

            val startX = fromRect.centerX()
            val startY = fromRect.centerY()
            val endX = toRect.centerX()
            val endY = toRect.centerY()

            val angle = atan2((endY - startY).toDouble(), (endX - startX).toDouble())
            val headLen = (unitSq * 0.42f).coerceIn(20f, 54f)
            val shaftEndX = endX - (headLen * 0.65f * cos(angle)).toFloat()
            val shaftEndY = endY - (headLen * 0.65f * sin(angle)).toFloat()

            glowPaint.strokeWidth = (unitSq * 0.24f).coerceIn(12f, 30f)
            glowPaint.color = Color.argb((alpha255 * 0.35f).toInt(), 16, 185, 129)
            canvas.drawLine(startX, startY, shaftEndX, shaftEndY, glowPaint)

            shaftPaint.strokeWidth = (unitSq * 0.13f).coerceIn(7f, 18f)
            shaftPaint.color = Color.argb(alpha255, 52, 211, 153)
            canvas.drawLine(startX, startY, shaftEndX, shaftEndY, shaftPaint)

            val headAngle1 = angle + Math.toRadians(148.0)
            val headAngle2 = angle - Math.toRadians(148.0)
            arrowPath.reset()
            arrowPath.moveTo(endX, endY)
            arrowPath.lineTo(
                endX + (headLen * cos(headAngle1)).toFloat(),
                endY + (headLen * sin(headAngle1)).toFloat()
            )
            arrowPath.lineTo(
                endX + (headLen * cos(headAngle2)).toFloat(),
                endY + (headLen * sin(headAngle2)).toFloat()
            )
            arrowPath.close()

            headPaint.color = Color.argb(alpha255, 52, 211, 153)
            canvas.drawPath(arrowPath, headPaint)

            activeMove.promotion?.let { promo ->
                val radius = (unitSq * 0.22f).coerceIn(14f, 26f)
                val bx = toRect.right - radius
                val by = toRect.top + radius
                canvas.drawCircle(bx, by, radius, badgeBgPaint)
                badgeTextPaint.textSize = radius * 1.2f
                canvas.drawText(
                    promo.uppercaseChar().toString(),
                    bx,
                    by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f,
                    badgeTextPaint
                )
            }
        }

        private fun resolveAdaptiveBoardBounds(screenOrigin: IntArray): Rect {
            val viewW = width.coerceAtLeast(240)
            val viewH = height.coerceAtLeast(240)
            val candidate = boardBounds
            if (candidate != null) {
                val relLeft = candidate.left - screenOrigin[0]
                val relTop = candidate.top - screenOrigin[1]
                val relRight = candidate.right - screenOrigin[0]
                val relBottom = candidate.bottom - screenOrigin[1]
                val tol = 32
                val fitsView = candidate.width() >= 64 &&
                    candidate.height() >= 64 &&
                    relLeft >= -tol &&
                    relTop >= -tol &&
                    relRight <= viewW + tol &&
                    relBottom <= viewH + tol
                if (fitsView) {
                    return candidate
                }
            }
            val metrics = ScreenMetricsResolver.resolve(context).copy(
                widthPx = viewW,
                heightPx = viewH
            )
            val aspect = if (candidate != null && candidate.height() > 0) {
                candidate.width().toFloat() / candidate.height().toFloat()
            } else {
                1f
            }
            val recommended = metrics.recommendedOverlayBoardBounds(aspect)
            return Rect(
                recommended.left + screenOrigin[0],
                recommended.top + screenOrigin[1],
                recommended.right + screenOrigin[0],
                recommended.bottom + screenOrigin[1]
            )
        }
    }
}
