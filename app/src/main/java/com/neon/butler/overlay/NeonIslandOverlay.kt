package com.neon.butler.overlay

import android.content.Context
import android.graphics.*
import android.os.*
import android.view.*
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.*
import com.neon.butler.data.*
import kotlin.math.*

class NeonIslandOverlay(private val context: Context, private val onTapRunning: () -> Unit,
    private val onTapExpanded: () -> Unit, private val onDismissed: () -> Unit) {
    private val ui = Handler(Looper.getMainLooper())
    private val wm = context.getSystemService(WindowManager::class.java)
    @Volatile private var island: Capsule? = null
    private var hidden = false
    fun isAttached() = island != null

    fun showRunning(model: ModelOption, effort: EffortOption, elapsedSec: Long, stage: String) {
        ui.post {
            if (island?.expanded == true || island?.closing == true) remove()
            hidden = false
            attach()?.running(model, effort, elapsedSec, stage)
        }
    }

    fun updateRunningTimer(model: ModelOption, effort: EffortOption, elapsedSec: Long, stage: String) {
        ui.post { if (!hidden) attach()?.running(model, effort, elapsedSec, stage) }
    }

    fun showReplyExpanded(model: ModelOption, effort: EffortOption, summary: String, isError: Boolean, holdMillis: Long) {
        ui.post {
            if (island?.closing == true) remove()
            attach()?.expand(model, effort, summary, isError, holdMillis) ?: onDismissed()
        }
    }

    fun dismissImmediately(invokeCallback: Boolean = false) {
        ui.post { remove(); if (invokeCallback) onDismissed() }
    }

    private fun remove() {
        island?.let { it.dispose(); runCatching { wm.removeViewImmediate(it) } }
        island = null
    }

    private fun attach(): Capsule? = island ?: runCatching {
        val v = Capsule(context)
        val params = WindowManager.LayoutParams(v.px(376), v.px(132),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            x = v.shiftPx.roundToInt()
            y = 0
            title = "NeonIslandOverlay"
        }
        wm.addView(v, params)
        island = v
        v
    }.getOrNull()

    private inner class Capsule(ctx: Context) : View(ctx) {
        private val d = resources.displayMetrics.density
        private fun dp(v: Float) = v * d
        @Suppress("DEPRECATION")
        private fun sp(v: Float) = v * resources.displayMetrics.scaledDensity
        fun px(v: Int) = dp(v.toFloat()).roundToInt()
        val shiftPx = 0f
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        private val bold = Typeface.create("sans-serif", Typeface.BOLD)
        private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        private val matrix = Matrix()
        private val rect = RectF()
        private val path = Path()
        private val touch = Region()
        private var edge: LinearGradient? = null
        private var feather: LinearGradient? = null
        private var featherWidth = 0f
        private var featherLeft = -1f
        private var accent = Color.WHITE
        private var badge = ""
        private var tag = ""
        private var timer = ""
        private var stage = ""
        private var previous = ""
        private var summary = ""
        private var action = ""
        private var changed = 0L
        private var completed = 0L
        private var stable = 0L
        private var closingAt = 0L
        private var faded = 0L
        private var down = 0f
        private var dragging = false
        private var velocity: VelocityTracker? = null
        private var compactWidth = 34
        var expanded = false
        var closing = false
        private val auto = Runnable { collapse(0f) }
        private fun now() = SystemClock.uptimeMillis()
        private fun ramp(v: Float) = v.coerceIn(0f,1f).let { it*it*(3-2*it) }

        private inner class Axis(start: Float) {
            private val holder = FloatValueHolder(start)
            val value get() = holder.value
            private val animation = SpringAnimation(holder).apply {
                minimumVisibleChange = .012f
                addUpdateListener { _,_,_ -> invalidate() }
            }
            fun follow(target: Float, z: Float, k: Float, v: Float = 0f) {
                animation.cancel()
                animation.spring = SpringForce(target).setDampingRatio(z).setStiffness(k)
                animation.setStartVelocity(v)
                animation.start()
            }
            fun move(v: Float) { stop(); holder.value=v; invalidate() }
            fun stop() = animation.cancel()
        }
        private val y = Axis(5f)
        private val w = Axis(34f)
        private val h = Axis(30f)
        private val radius = Axis(15f)
        private val pull = Axis(0f)
        private val axes = listOf(y,w,h,radius,pull)

        private fun hitRegion() {
            val cx = width/2f
            val half = dp(if (expanded) 178f else compactWidth/2f)
            val top = dp(if (expanded) 43f else 3.5f)
            val r = dp(if (expanded) 23f else 18.5f)
            path.rewind()
            path.addRoundRect(cx-half,top,cx+half,top+dp(if (expanded) 70f else 37f),r,r,Path.Direction.CW)
            touch.setPath(path,Region(0,0,width,height))
            if (Build.VERSION.SDK_INT>=33) rootSurfaceControl?.setTouchableRegion(touch)
        }

        override fun onSizeChanged(width: Int, height: Int, oldw: Int, oldh: Int) {
            hitRegion()
        }

        fun running(model: ModelOption, effort: EffortOption, sec: Long, code: String) {
            if (expanded || closing) return
            tag = model.shortTag
            accent = model.accent.toArgb()
            timer = if (sec>=3600) "%dh%02d".format(sec/3600,sec/60%60) else "%d:%02d".format(sec/60,sec%60)
            val next = when (code) {
                "connect", "连接模型" -> "连接"
                "think", "思考中" -> "思考"
                "search_web", "联网搜索" -> "搜网"
                "vscreen", "操控副屏" -> "副屏"
                "read_file" -> "读档"
                "view_image", "读取画面" -> "看图"
                "code" -> "写码"
                "summarize", "整理回执" -> "汇总"
                "report" -> "报告"
                "queue" -> "排队"
                "retry", "重连重试" -> "重连"
                else -> ""
            }
            if (next!=stage) {
                previous = if (now()-changed<2200) stage else ""
                changed = now()
                stage = next
            }
            val target = 104
            if (target!=compactWidth) {
                compactWidth = target
                if (isLaidOut) hitRegion()
                w.follow(target.toFloat(),.79f,400f)
                h.follow(37f,.9f,520f)
                y.follow(3.5f,1f,400f)
                radius.follow(18.5f,1f,440f)
            }
            invalidate()
        }

        private val bloom = Choreographer.FrameCallback {
            if (island===this && !closing) {
                completed = now()
                y.follow(43f,.76f,330f)
                w.follow(356f,.78f,300f)
                radius.follow(23f,1f,260f)
                postDelayed(grow,40)
            }
        }
        private val grow = Runnable { if (!closing) h.follow(70f,.84f,265f) }

        fun expand(model: ModelOption, effort: EffortOption, text: String, failed: Boolean, hold: Long) {
            if (expanded || closing) return
            expanded = true
            badge = "✦ "+model.badgeLabel(effort)
            action = if (failed) "执行异常 · 查看 ↗" else "已完成 · 点看 ↗"
            summary = text.replace('\n',' ').trim()
            accent = if (failed) 0xffff7a8a.toInt() else model.accent.toArgb()
            edge = LinearGradient(0f,0f,dp(240f),dp(36f),
                intArrayOf(tint(accent,.75f),0x73ff9ec7,0x2effffff),null,Shader.TileMode.MIRROR)
            if (isLaidOut) hitRegion()
            Choreographer.getInstance().postFrameCallback(bloom)
            postDelayed(auto,hold)
        }

        fun dispose() {
            removeCallbacks(auto)
            removeCallbacks(grow)
            Choreographer.getInstance().removeFrameCallback(bloom)
            axes.forEach { it.stop() }
            velocity?.recycle()
            velocity = null
        }

        private fun collapse(v: Float) {
            if (closing) return
            closing = true
            closingAt = now()
            hidden = !expanded
            removeCallbacks(auto)
            removeCallbacks(grow)
            val impulse = v.coerceIn(-620f,0f)
            // Preserve the finger's position. Narrow before crossing back into the status bar.
            pull.follow(0f,1f,340f)
            y.follow(5f,.95f,420f,impulse*.45f)
            w.follow(34f,.95f,640f,impulse*.95f)
            h.follow(30f,1f,520f,impulse*.2f)
            radius.follow(15f,1f,340f)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (closing) return true
            if (e.actionMasked==MotionEvent.ACTION_DOWN) {
                if (!touch.contains(e.x.toInt(),e.y.toInt())) return false
                removeCallbacks(auto)
                velocity?.recycle()
                velocity = VelocityTracker.obtain()
                down = e.rawY
                dragging = false
            }
            velocity?.addMovement(e)
            val dy = (e.rawY-down)/d
            if (e.actionMasked==MotionEvent.ACTION_MOVE && (dragging || abs(dy)>6)) {
                dragging = true
                val limit = if (dy<0) (if (expanded) 11f else 4f) else 6f
                pull.move(limit*dy/(abs(dy)+limit*1.6f))
            }
            if (e.actionMasked==MotionEvent.ACTION_UP || e.actionMasked==MotionEvent.ACTION_CANCEL) {
                velocity?.computeCurrentVelocity(1000)
                val v = (velocity?.yVelocity ?: 0f)/d
                velocity?.recycle()
                velocity = null
                val up = e.actionMasked==MotionEvent.ACTION_UP
                val tap = up && (!dragging && abs(dy)<12 || dy>=16)
                if (up && (dy<=-28 || v<=-600)) collapse(v)
                else if (tap && expanded) {
                    collapse(0f)
                    ui.postDelayed({ onTapExpanded() },60)
                } else {
                    pull.follow(0f,.78f,720f,v.coerceIn(-120f,120f))
                    if (expanded) postDelayed(auto,8500)
                    if (tap) onTapRunning()
                }
            }
            return true
        }

        private fun tint(color: Int, a: Float) = (color and 0xffffff) or
            ((Color.alpha(color)*a.coerceIn(0f,1f)).roundToInt() shl 24)

        private fun neck(c: Canvas, cx: Float, top: Float, progress: Float, a: Float) {
            val u = 1-ramp(progress)
            if (u<=0 || top<dp(5f)) return
            val root = dp(14f)*u
            val foot = root*2.25f
            val y0 = dp(5f)
            val y1 = top+dp(3f)
            val mid = (y0+y1)*.5f
            ink.color = tint(Color.BLACK,a)
            c.drawRoundRect(cx-root,y0,cx+root,y0+dp(30f)*u,root,root,ink)
            path.rewind()
            path.moveTo(cx-root,y0)
            path.cubicTo(cx-root,mid,cx-root*.2f,y1,cx-foot,y1)
            path.lineTo(cx+foot,y1)
            path.cubicTo(cx+root*.2f,y1,cx+root,mid,cx+root,y0)
            path.close()
            c.drawPath(path,ink)
        }

        override fun onDraw(c: Canvas) {
            val t = now()
            val cx = width/2f
            val top = y.value+pull.value
            val travel = ((top-3.5f)/39.5f).coerceIn(0f,1f)
            // Limit the wings until they clear the status icons.
            val clear = ramp((y.value-26f)/15f)
            // Continue narrowing while crossing the status bar on the way back.
            val compactLimit = if (closing && expanded) 34f+70f*ramp((y.value-5f)/21f) else 104f
            val wide = min(w.value,compactLimit+260f*clear)
            val center = cx
            val half = dp(wide*.5f)
            val r = dp(radius.value)
            rect.set(center-half,dp(top),center+half,dp(top+h.value))
            if (closing && wide<72f && faded==0L) faded=t
            val alpha = if (faded==0L) 1f else 1-((t-faded)/110f).coerceIn(0f,1f)
            if (alpha<=0) {
                post { if (island===this) { remove(); if (expanded) onDismissed() } }
                return
            }
            val content = if (closing) 1-ramp((t-closingAt)/100f) else 1f
            val card = if (!expanded) 0f else ramp((wide-162f)/173f)*content
            ink.style = Paint.Style.FILL
            ink.shader = null
            if (expanded || closing) neck(c,cx,rect.top,travel/.72f,alpha)
            val blend = if (expanded) ramp((travel-.72f)/.28f) else 0f
            ink.color = tint(ColorUtils.blendARGB(Color.BLACK,0xfc120e1a.toInt(),blend),alpha)
            c.drawRoundRect(rect,r,r,ink)
            ink.shader=null
            if (card>0f) {
                matrix.setTranslate(dp(((t-completed)%9800)/9800f*480f),0f)
                edge?.setLocalMatrix(matrix)
                ink.shader=edge
                ink.alpha=(255*card*ramp((travel-.72f)/.28f)).roundToInt()
                ink.strokeWidth=dp(1.1f)
                ink.style=Paint.Style.STROKE
                c.drawRoundRect(rect,r,r,ink)
                ink.style=Paint.Style.FILL
                ink.shader=null
                if (stable==0L && abs(w.value-356)<1 && abs(y.value-43)<1 && abs(h.value-70)<1) stable=t
                val textAlpha=content*ramp((wide-286)/65)*ramp((h.value-46)/19)
                if (textAlpha>0f) drawCard(c,t,textAlpha)
            } else if (tag.isNotEmpty() && (!closing || !expanded)) {
                val a=content*ramp((wide-84)/20)*(1-ramp((top-6)/17))
                if (a>0f) drawRunning(c,cx,t,a)
            }
            postInvalidateOnAnimation()
        }

        private fun label(c: Canvas, text: String, x: Float, y: Float, color: Int, size: Float,
                          font: Typeface, max: Float, align: Paint.Align = Paint.Align.CENTER) {
            ink.typeface=font
            ink.textSize=sp(size)
            ink.textAlign=align
            val measured=ink.measureText(text)
            if (measured>max) ink.textSize*=max/measured
            ink.color=color
            c.drawText(text,x,y-(ink.ascent()+ink.descent())*.5f,ink)
        }

        private fun drawRunning(c: Canvas, cx: Float, t: Long, a: Float) {
            val mid=rect.centerY()
            val holeHalf=dp(13f)
            val wing=rect.width()*.5f-holeHalf
            val left=cx-holeHalf-wing*.5f
            val right=cx+holeHalf+wing*.5f
            ink.typeface=bold
            ink.textSize=sp(11f)
            val tagWidth=min(ink.measureText(tag),dp(15f))
            val dotX=left-(dp(4f)+tagWidth)*.5f
            val wave=.5f+.5f*sin((t%2200)*Math.PI/1100).toFloat()
            ink.color=tint(accent,a*.22f)
            c.drawCircle(dotX,mid,dp(4.2f+wave*1.9f),ink)
            ink.color=tint(accent,a)
            c.drawCircle(dotX,mid,dp(2.5f),ink)
            label(c,tag,left+dp(4.5f),mid,tint(accent,a),11f,bold,dp(15f))
            val limit=wing-dp(6f)
            val age=t-changed
            val showStage=stage.isNotEmpty() && age<2200
            val phase=ramp((if (showStage || stage.isEmpty()) age else age-2200)/210f)
            val prior=if (showStage || stage.isEmpty()) previous else stage
            if (phase<1 && prior.isNotEmpty())
                label(c,prior,right,mid-dp(6f)*phase,tint(Color.WHITE,a*(1-ramp(phase/.65f))),10.5f,bold,limit)
            val opacity=if (prior.isEmpty()) 1f else ramp((phase-.35f)/.65f)
            ink.fontFeatureSettings = if (showStage) null else "tnum"
            label(c,if (showStage) stage else timer,right,mid+dp(6f)*(1-opacity),
                tint(0xfff5f0fa.toInt(),a*opacity),10.5f,bold,limit)
            ink.fontFeatureSettings = null
        }

        private fun drawCard(c: Canvas, t: Long, a: Float) {
            val left=rect.left+dp(15f)
            val right=rect.right-dp(15f)
            val top=rect.top
            ink.typeface=bold
            ink.textSize=sp(11.5f)
            val badgeWidth=min(ink.measureText(badge)+dp(18f),(right-left)*.57f)
            ink.color=tint(accent,.18f*a)
            c.drawRoundRect(left,top+dp(10f),left+badgeWidth,top+dp(30f),dp(10f),dp(10f),ink)
            label(c,badge,left+badgeWidth*.5f,top+dp(20f),tint(accent,a),11.5f,bold,badgeWidth-dp(16f))
            label(c,action,right,top+dp(20f),tint(0xb8e6ddf0.toInt(),a),11f,medium,
                right-left-badgeWidth-dp(6f),Paint.Align.RIGHT)
            ink.textAlign=Paint.Align.LEFT
            ink.typeface=medium
            ink.textSize=sp(13.5f)
            ink.color=tint(0xfff5f0fa.toInt(),a)
            val line=top+dp(48f)-(ink.ascent()+ink.descent())*.5f
            val span=right-left
            val len=ink.measureText(summary)
            if (len<=span) {
                c.drawText(summary,left,line,ink)
                return
            }
            val stride=len+dp(48f)
            val offset=if (stable==0L) 0f else (t-stable-800L).coerceAtLeast(0L)*dp(42f)/1000f%stride
            val y0=top+dp(33f)
            val y1=top+dp(64f)
            val layer=c.saveLayer(left,y0,right,y1,null)
            c.clipRect(left,y0,right,y1)
            c.drawText(summary,left-offset,line,ink)
            if (stride-offset<span) c.drawText(summary,left-offset+stride,line,ink)
            // Keep the first glyph solid until it starts scrolling off the card.
            val fadeLeft=min(offset,dp(20f))
            if (featherWidth!=span || featherLeft!=fadeLeft) {
                featherLeft=fadeLeft
                featherWidth=span
                val f=dp(20f)/span
                feather=LinearGradient(left,0f,right,0f,intArrayOf(0,Color.BLACK,Color.BLACK,0),
                    floatArrayOf(0f,fadeLeft/span,1-f,1f),Shader.TileMode.CLAMP)
            }
            mask.shader=feather
            c.drawRect(left,y0,right,y1,mask)
            c.restoreToCount(layer)
        }
    }
}
