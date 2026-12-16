package com.neon.butler.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.neon.butler.data.EffortOption
import com.neon.butler.data.ModelOption
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure pitch-black punch-hole Dynamic Island overlay for Redmi K60 Pro (1080x2400 @ 420dpi)
 * and adaptive cutout geometry on any Android 12+ device.
 *
 * Verified K60 Pro cutout: centerX = 540px, holeWidth ~ 20dp, holeBottom ~ 39.6dp.
 * - Compact (running): 168dp x 36dp at y = 4dp (spans y = 4..40dp), flanking the lens cleanly.
 * - Expanded (reply arrived): 316dp x 78dp at y = 4dp:
 *   - Upper tier (y = 0..36dp in view): model/effort badge left of camera, status right of camera,
 *     40dp pure-black cutout zone dead-center over the physical lens.
 *   - Lower tier (y = 39..74dp in view, i.e. screen y = 43..78dp, strictly BELOW holeBottom = 39.6dp):
 *     single-line smooth horizontal marquee of the reply summary with zero cutout collision.
 */
class NeonIslandOverlay(
    private val context: Context,
    private val onTapRunning: () -> Unit,
    private val onTapExpanded: () -> Unit,
    private val onDismissed: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var islandView: IslandCapsuleView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var attached = false

    private val autoCollapseRunnable = Runnable {
        collapseAndDismiss(invokeCallback = true)
    }

    fun isAttached(): Boolean = attached

    fun showRunning(model: ModelOption, effort: EffortOption, elapsedSec: Long) {
        mainHandler.post {
            if (!Settings.canDrawOverlays(context)) {
                Log.w(TAG, "Overlay permission missing, skipping island")
                return@post
            }
            mainHandler.removeCallbacks(autoCollapseRunnable)
            val view = ensureAttached() ?: return@post
            view.setRunningState(
                tag = model.islandTag(effort),
                timerText = formatElapsed(elapsedSec),
                accentColor = toAndroidColor(model.accent)
            )
            updateWindowSize(view.targetWidthPx(), view.targetHeightPx())
        }
    }

    fun updateRunningTimer(model: ModelOption, effort: EffortOption, elapsedSec: Long) {
        mainHandler.post {
            val view = islandView ?: return@post
            if (!attached || view.isExpandedMode()) return@post
            view.setRunningState(
                tag = model.islandTag(effort),
                timerText = formatElapsed(elapsedSec),
                accentColor = toAndroidColor(model.accent)
            )
        }
    }

    fun showReplyExpanded(
        model: ModelOption,
        effort: EffortOption,
        summary: String,
        isError: Boolean,
        holdMillis: Long = 8500L
    ) {
        mainHandler.post {
            if (!Settings.canDrawOverlays(context)) {
                onDismissed()
                return@post
            }
            mainHandler.removeCallbacks(autoCollapseRunnable)
            val view = ensureAttached() ?: run {
                onDismissed()
                return@post
            }
            val accent = if (isError) COLOR_ERR else toAndroidColor(model.accent)
            val badge = "✦ ${model.badgeLabel(effort)}"
            val statusRight = if (isError) "执行异常 · 查看 ↗" else "已完成 · 点看 ↗"
            val cleanSummary = summary.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
                .ifBlank { if (isError) "任务执行异常，点击查看日志详情" else "任务已完成，点击查看完整回执" }

            // Expand window frame first so the spring animation has room to grow cleanly
            val expandedW = view.dp(320f).toInt()
            val expandedH = view.dp(86f).toInt()
            updateWindowSize(expandedW, expandedH)

            view.transitionToExpanded(
                leftBadge = badge,
                rightStatus = statusRight,
                marqueeText = cleanSummary,
                accentColor = accent
            )
            mainHandler.postDelayed(autoCollapseRunnable, holdMillis)
        }
    }

    fun dismissImmediately(invokeCallback: Boolean = false) {
        mainHandler.post {
            mainHandler.removeCallbacks(autoCollapseRunnable)
            detachView()
            if (invokeCallback) onDismissed()
        }
    }

    private fun collapseAndDismiss(invokeCallback: Boolean) {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        val view = islandView
        if (!attached || view == null) {
            if (invokeCallback) onDismissed()
            return
        }
        view.animateOut {
            detachView()
            if (invokeCallback) onDismissed()
        }
    }

    private fun ensureAttached(): IslandCapsuleView? {
        if (attached && islandView != null) return islandView
        return try {
            val view = IslandCapsuleView(
                context = context,
                onTap = { isExpanded ->
                    if (isExpanded) {
                        collapseAndDismiss(invokeCallback = true)
                        onTapExpanded()
                    } else {
                        onTapRunning()
                    }
                },
                onSwipeUp = {
                    collapseAndDismiss(invokeCallback = true)
                }
            )
            val lp = WindowManager.LayoutParams(
                view.dp(156f).toInt(),
                view.dp(44f).toInt(),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = view.dp(4f).toInt()
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                title = "NeonIslandOverlay"
            }
            windowManager.addView(view, lp)
            islandView = view
            layoutParams = lp
            attached = true
            view.animateIn()
            view
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach NeonIslandOverlay: ${e.message}")
            attached = false
            islandView = null
            null
        }
    }

    private fun updateWindowSize(widthPx: Int, heightPx: Int) {
        val view = islandView ?: return
        val lp = layoutParams ?: return
        if (!attached) return
        if (lp.width != widthPx || lp.height != heightPx) {
            lp.width = widthPx
            lp.height = heightPx
            runCatching { windowManager.updateViewLayout(view, lp) }
        }
    }

    private fun detachView() {
        val view = islandView
        islandView = null
        layoutParams = null
        if (attached && view != null) {
            view.releaseAnimators()
            runCatching { windowManager.removeViewImmediate(view) }
        }
        attached = false
    }

    private fun formatElapsed(sec: Long): String {
        val s = sec.coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    private fun toAndroidColor(c: androidx.compose.ui.graphics.Color): Int {
        return Color.argb(
            (c.alpha * 255f).toInt(),
            (c.red * 255f).toInt(),
            (c.green * 255f).toInt(),
            (c.blue * 255f).toInt()
        )
    }

    private class IslandCapsuleView(
        context: Context,
        private val onTap: (Boolean) -> Unit,
        private val onSwipeUp: () -> Unit
    ) : View(context) {

        private val density = context.resources.displayMetrics.density
        private val scaledDensity = context.resources.displayMetrics.scaledDensity

        fun dp(v: Float): Float = v * density
        private fun sp(v: Float): Float = v * scaledDensity

        // Dynamic cutout measurement (fallback calibrated to K60 Pro 1080x2400 @ 420dpi)
        private var cutoutWidthPx = dp(22f)
        private var cutoutBottomPx = dp(40f)

        // State
        private var expanded = false
        private var accentColor = COLOR_H
        private var compactTag = "氢·L"
        private var timerText = "00:00"
        private var expandedLeftBadge = "✦ 氢基米 · Low"
        private var expandedRightStatus = "已完成 · 点看 ↗"
        private var marqueeText = ""

        // Geometry animated values (in px)
        private val compactW = dp(148f)
        private val compactH = dp(36f)
        private val expandedW = dp(312f)
        private val expandedH = dp(78f)

        private var curW = compactW
        private var curH = compactH
        private var curRadius = dp(18f)
        private var expandProgress = 0f // 0 = compact, 1 = expanded
        private var breathAlpha = 1f
        private var marqueeOffsetPx = 0f
        private var marqueeTextWidth = 0f
        private var marqueeActive = false

        // Touch tracking
        private var downX = 0f
        private var downY = 0f
        private var swiped = false

        // Animators
        private var sizeAnimator: ValueAnimator? = null
        private var breathAnimator: ValueAnimator? = null
        private var marqueeAnimator: ValueAnimator? = null

        // Paints
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#FF08060C")
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1.1f)
        }
        private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#1AFFFFFF")
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF5F0FA")
            textSize = sp(11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val timerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFE6DDF0")
            textSize = sp(11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sp(11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B8E6DDF0")
            textSize = sp(10.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        private val marqueePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF5F0FA")
            textSize = sp(13.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        private val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pillRect = RectF()
        private val clipPath = Path()

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
            startBreathAnimator()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            val rect = rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull()
            if (rect != null && rect.width() > 0 && rect.bottom > 0) {
                cutoutWidthPx = max(dp(20f), rect.width().toFloat())
                cutoutBottomPx = max(dp(36f), rect.bottom.toFloat())
            }
        }

        fun isExpandedMode(): Boolean = expanded
        fun targetWidthPx(): Int = (if (expanded) expandedW + dp(8f) else compactW + dp(8f)).toInt()
        fun targetHeightPx(): Int = (if (expanded) expandedH + dp(8f) else compactH + dp(8f)).toInt()

        fun animateIn() {
            alpha = 0f
            scaleX = 0.85f
            scaleY = 0.85f
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()
        }

        fun animateOut(onEnd: () -> Unit) {
            animate()
                .alpha(0f)
                .scaleX(0.84f)
                .scaleY(0.84f)
                .setDuration(220)
                .setInterpolator(DecelerateInterpolator())
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        onEnd()
                    }
                })
                .start()
        }

        fun setRunningState(tag: String, timerText: String, accentColor: Int) {
            this.expanded = false
            this.compactTag = tag
            this.timerText = timerText
            this.accentColor = accentColor
            this.expandProgress = 0f
            this.curW = compactW
            this.curH = compactH
            this.curRadius = dp(18f)
            stopMarquee()
            invalidate()
        }

        fun transitionToExpanded(
            leftBadge: String,
            rightStatus: String,
            marqueeText: String,
            accentColor: Int
        ) {
            this.expanded = true
            this.expandedLeftBadge = leftBadge
            this.expandedRightStatus = rightStatus
            this.marqueeText = marqueeText
            this.accentColor = accentColor
            this.marqueeTextWidth = marqueePaint.measureText(marqueeText)
            this.marqueeOffsetPx = 0f

            sizeAnimator?.cancel()
            val startW = curW
            val startH = curH
            val startR = curRadius
            val targetR = dp(24f)

            sizeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 380
                interpolator = OvershootInterpolator(0.85f)
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    expandProgress = t.coerceIn(0f, 1f)
                    curW = startW + (expandedW - startW) * t
                    curH = startH + (expandedH - startH) * t
                    curRadius = startR + (targetR - startR) * t
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        expandProgress = 1f
                        curW = expandedW
                        curH = expandedH
                        curRadius = targetR
                        startMarqueeIfNeeded()
                        invalidate()
                    }
                })
                start()
            }
        }

        private fun startBreathAnimator() {
            breathAnimator?.cancel()
            breathAnimator = ValueAnimator.ofFloat(0.35f, 1f).apply {
                duration = 950
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    breathAlpha = it.animatedValue as Float
                    if (!expanded) invalidate()
                }
                start()
            }
        }

        private fun startMarqueeIfNeeded() {
            stopMarquee()
            val visibleBandWidth = expandedW - dp(28f)
            if (marqueeTextWidth <= visibleBandWidth) {
                marqueeOffsetPx = 0f
                marqueeActive = false
                invalidate()
                return
            }
            marqueeActive = true
            val gapPx = dp(44f)
            val cycleDistance = marqueeTextWidth + gapPx
            val speedPxPerSec = dp(46f)
            val durationMs = ((cycleDistance / speedPxPerSec) * 1000f).toLong().coerceAtLeast(3200L)

            marqueeAnimator = ValueAnimator.ofFloat(0f, cycleDistance).apply {
                duration = durationMs
                startDelay = 800L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener {
                    marqueeOffsetPx = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        private fun stopMarquee() {
            marqueeAnimator?.cancel()
            marqueeAnimator = null
            marqueeOffsetPx = 0f
            marqueeActive = false
        }

        fun releaseAnimators() {
            sizeAnimator?.cancel()
            breathAnimator?.cancel()
            marqueeAnimator?.cancel()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    swiped = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downY
                    if (!swiped && dy < -dp(22f)) {
                        swiped = true
                        onSwipeUp()
                        return true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!swiped) {
                        val dx = abs(event.rawX - downX)
                        val dy = abs(event.rawY - downY)
                        if (dx < dp(18f) && dy < dp(18f)) {
                            onTap(expanded)
                        }
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val topPad = dp(2f)
            val left = cx - curW / 2f
            val right = cx + curW / 2f
            val top = topPad
            val bottom = topPad + curH

            pillRect.set(left, top, right, bottom)

            // 1. Pitch-black capsule fill
            canvas.drawRoundRect(pillRect, curRadius, curRadius, bgPaint)

            // 2. Subtle glowing 1dp model-accent hairline border (~40% alpha)
            borderPaint.color = (accentColor and 0x00FFFFFF) or 0x66000000
            canvas.drawRoundRect(pillRect, curRadius, curRadius, borderPaint)

            // 3. Clip inner content cleanly to the pill silhouette
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(pillRect, curRadius, curRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)

            if (expandProgress < 0.35f) {
                drawCompactContent(canvas, left, right, top, bottom, cx, 1f - expandProgress * 2.5f)
            } else {
                val alphaFactor = ((expandProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
                drawExpandedContent(canvas, left, right, top, bottom, cx, alphaFactor)
            }

            canvas.restore()
        }

        private fun drawCompactContent(
            canvas: Canvas,
            left: Float,
            right: Float,
            top: Float,
            bottom: Float,
            cx: Float,
            alphaFactor: Float
        ) {
            val a = (alphaFactor.coerceIn(0f, 1f) * 255f).toInt()
            val midY = (top + bottom) / 2f
            val holeHalf = max(dp(14f), cutoutWidthPx / 2f + dp(4f))

            // Left wing: breathing accent dot + short tag (e.g. "氢·L")
            val leftWingCenter = (left + (cx - holeHalf)) / 2f
            val tagW = tagPaint.measureText(compactTag)
            val dotR = dp(3f)
            val gap = dp(5f)
            val totalLeftW = dotR * 2f + gap + tagW
            val startX = leftWingCenter - totalLeftW / 2f

            dotPaint.color = accentColor
            dotPaint.alpha = (breathAlpha * a).toInt()
            canvas.drawCircle(startX + dotR, midY, dotR, dotPaint)

            tagPaint.alpha = a
            val tagBaseline = midY - (tagPaint.descent() + tagPaint.ascent()) / 2f
            canvas.drawText(compactTag, startX + dotR * 2f + gap, tagBaseline, tagPaint)

            // Center cutout zone (cx - holeHalf .. cx + holeHalf) stays pure pitch-black!

            // Right wing: crisp tabular timer ("00:08")
            val rightWingCenter = ((cx + holeHalf) + right) / 2f
            val timerW = timerPaint.measureText(timerText)
            timerPaint.alpha = a
            val timerBaseline = midY - (timerPaint.descent() + timerPaint.ascent()) / 2f
            canvas.drawText(timerText, rightWingCenter - timerW / 2f, timerBaseline, timerPaint)
        }

        private fun drawExpandedContent(
            canvas: Canvas,
            left: Float,
            right: Float,
            top: Float,
            bottom: Float,
            cx: Float,
            alphaFactor: Float
        ) {
            val a = (alphaFactor.coerceIn(0f, 1f) * 255f).toInt()

            // Upper tier: y = top .. top + 36dp (wraps physical punch-hole cleanly!)
            val upperMidY = top + dp(18f)
            val padH = dp(14f)
            val holeClearHalf = max(dp(20f), cutoutWidthPx / 2f + dp(9f))

            // Left of physical lens: "✦ 氢基米 · Low"
            badgePaint.color = accentColor
            badgePaint.alpha = a
            val badgeBaseline = upperMidY - (badgePaint.descent() + badgePaint.ascent()) / 2f
            canvas.save()
            canvas.clipRect(left + padH, top, cx - holeClearHalf, top + dp(36f))
            canvas.drawText(expandedLeftBadge, left + padH, badgeBaseline, badgePaint)
            canvas.restore()

            // Right of physical lens: "已完成 · 点看 ↗"
            statusPaint.alpha = a
            val statusW = statusPaint.measureText(expandedRightStatus)
            val statusBaseline = upperMidY - (statusPaint.descent() + statusPaint.ascent()) / 2f
            canvas.save()
            canvas.clipRect(cx + holeClearHalf, top, right - padH, top + dp(36f))
            canvas.drawText(expandedRightStatus, right - padH - statusW, statusBaseline, statusPaint)
            canvas.restore()

            // Subtle hairline divider right at y = top + 37dp
            val dividerY = top + dp(37f)
            dividerPaint.alpha = (0x1E * alphaFactor).toInt()
            canvas.drawRect(left + padH, dividerY, right - padH, dividerY + dp(0.75f), dividerPaint)

            // Lower marquee tier: y = top + 39dp .. bottom (screen y >= 43dp, STRICTLY below holeBottom=39.6dp!)
            val bandLeft = left + padH
            val bandRight = right - padH
            val bandTop = dividerY + dp(2f)
            val bandMidY = (bandTop + bottom - dp(2f)) / 2f
            val marqueeBaseline = bandMidY - (marqueePaint.descent() + marqueePaint.ascent()) / 2f

            canvas.save()
            canvas.clipRect(bandLeft, bandTop, bandRight, bottom)
            marqueePaint.alpha = a
            if (marqueeActive) {
                val gapPx = dp(44f)
                val x1 = bandLeft - marqueeOffsetPx
                val x2 = x1 + marqueeTextWidth + gapPx
                canvas.drawText(marqueeText, x1, marqueeBaseline, marqueePaint)
                canvas.drawText(marqueeText, x2, marqueeBaseline, marqueePaint)

                // Soft left & right edge fades into pitch-black capsule
                val fadeW = dp(18f)
                fadePaint.shader = LinearGradient(
                    bandLeft, 0f, bandLeft + fadeW, 0f,
                    Color.parseColor("#FF08060C"), Color.TRANSPARENT, Shader.TileMode.CLAMP
                )
                canvas.drawRect(bandLeft, bandTop, bandLeft + fadeW, bottom, fadePaint)

                fadePaint.shader = LinearGradient(
                    bandRight - fadeW, 0f, bandRight, 0f,
                    Color.TRANSPARENT, Color.parseColor("#FF08060C"), Shader.TileMode.CLAMP
                )
                canvas.drawRect(bandRight - fadeW, bandTop, bandRight, bottom, fadePaint)
            } else {
                canvas.drawText(marqueeText, bandLeft, marqueeBaseline, marqueePaint)
            }
            canvas.restore()
        }
    }

    companion object {
        private const val TAG = "NeonIsland"
        private val COLOR_H = Color.parseColor("#FF7FE0C2")
        private val COLOR_ERR = Color.parseColor("#FFFF7A8A")
    }
}
