package com.neon.butler.ui.components

import android.app.Activity
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import android.view.WindowManager
import kotlinx.coroutines.*
import kotlin.math.*

fun Activity.setupSheet() {
    WindowCompat.setDecorFitsSystemWindows(window,false)
    window.setBackgroundBlurRadius(0)
    window.setDimAmount(0f)
    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
    window.attributes = window.attributes.apply {
        blurBehindRadius = 0
    }
    if (Build.VERSION.SDK_INT>=34) {
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,0,0)
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,0,0)
    } else @Suppress("DEPRECATION") overridePendingTransition(0,0)
}

private enum class Anchor { Full, Half, Hidden }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NeonDragSheet(receipt: Boolean = false, startFull: Boolean = false, onDismiss: () -> Unit,
                  content: @Composable ColumnScope.(close: () -> Unit, compact: Boolean) -> Unit) {
    val keyboard=LocalSoftwareKeyboardController.current
    val view=LocalView.current
    val scope=rememberCoroutineScope()
    val density=LocalDensity.current
    val d=density.density
    val ime=WindowInsets.ime.getBottom(density)
    val nav=WindowInsets.navigationBars.getBottom(density)
    val status=WindowInsets.statusBars.getTop(density)
    // Aim once at the IME's destination while the footer rides its actual inset.
    val targetIme=WindowInsets.imeAnimationTarget.getBottom(density)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen=constraints.maxHeight.toFloat()
        val compact=targetIme>0
        val bottom=screen-ime
        val targetBottom=screen-targetIme
        val full=min(status+6*d,targetBottom)
        val height=if (receipt) screen*.58f else min(screen*.62f, (if (compact) 356 else 448)*d)
        val half=max(full,targetBottom-height)
        var anchor by remember { mutableStateOf(if (startFull) Anchor.Full else Anchor.Half) }
        var raw by remember { mutableFloatStateOf(screen) }
        var drag by remember { mutableStateOf(false) }
        var crossed by remember { mutableStateOf(false) }
        var job by remember { mutableStateOf<Job?>(null) }
        var entering by remember { mutableStateOf(false) }
        var speed by remember { mutableFloatStateOf(0f) }
        var back by remember { mutableFloatStateOf(0f) }
        val openedAt = remember { android.os.SystemClock.uptimeMillis() }
        val over=(full-raw).coerceAtLeast(0f)
        val top=if (over>0) full-24*d*(1-1/(1+over*.35f/(24*d))) else raw
        val visualHalf by animateFloatAsState(half,spring(.88f,420f),label="sheet scrim")
        val p=((visualHalf-top)/max(visualHalf-full,1f)).coerceIn(0f,1f)
        val q=((top-visualHalf)/max(screen-visualHalf,1f)).coerceIn(0f,1f)
        val window=(LocalContext.current as? Activity)?.window
        val fullBlur=(22*d).roundToInt()
        // Six stops including both endpoints, snapped to the 4 px grid in between.
        val stop=if (q>.01f) ((1-q)*5).roundToInt() else 5
        val blur=if (stop==5) fullBlur else (fullBlur*stop/5f/4).roundToInt()*4
        SideEffect {
            if (window!=null && window.attributes.blurBehindRadius!=blur) {
                window.attributes=window.attributes.apply { blurBehindRadius=blur }
            }
        }
        val scrimAlpha=.30f*(1-q)+.20f*p
        fun settle(next: Anchor,v: Float=0f,follow: Boolean=false) {
            if (anchor==Anchor.Hidden) return
            job?.cancel()
            if (!follow) entering=false
            drag=false
            anchor=next
            val hide=next==Anchor.Hidden
            if (hide) keyboard?.hide()
            val end=when(next) { Anchor.Full -> full; Anchor.Half -> half; Anchor.Hidden -> screen }
            job=scope.launch {
                if (hide) {
                    Animatable(raw).animateTo(end,tween(180,easing=FastOutLinearInEasing)) {
                        raw=value
                    }
                } else {
                    val springSpec=when {
                        entering -> spring<Float>(.82f,380f)
                        follow -> spring(.88f,420f)
                        raw<full -> spring(.9f,700f)
                        else -> spring(.86f,520f)
                    }
                    Animatable(raw).animateTo(end,springSpec,initialVelocity=v) {
                        raw=value
                        speed=velocity
                    }
                }
                entering=false
                speed=0f
                if (hide) onDismiss()
            }
        }
        val close: () -> Unit = { settle(Anchor.Hidden) }
        val retreat: () -> Unit = { if (anchor==Anchor.Full) settle(Anchor.Half) else close() }
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(screen,half,full) {
            if (screen<=0 || drag || anchor==Anchor.Hidden) return@LaunchedEffect
            if (!entered) {
                if (status==0) withFrameNanos { }
                entered=true
                entering=true
                settle(anchor,-1650*d,follow=true)
            } else {
                // Retarget from the last rendered position and velocity, including during entry.
                settle(anchor,speed,follow=true)
            }
        }
        fun move(delta: Float) {
            if (anchor==Anchor.Hidden) return
            if (!drag) { job?.cancel(); entering=false; drag=true; crossed=false }
            raw=min(screen,raw+delta)
            val start=if (anchor==Anchor.Full) full else half
            if (ime>0 && raw>start+8*d) keyboard?.hide()
            val pass=raw<start-64*d || raw>start+96*d
            if (pass!=crossed && Build.VERSION.SDK_INT>=34) view.performHapticFeedback(
                if (pass) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
            crossed=pass
        }
        fun release(speed: Float) {
            if (!drag) return
            val v=speed/d
            val next=if (anchor==Anchor.Full) when {
                v>=2600 -> Anchor.Hidden
                v>=900 -> Anchor.Half
                v<=-900 -> Anchor.Full
                raw>half+96*d -> Anchor.Hidden
                raw>full+96*d -> Anchor.Half
                else -> Anchor.Full
            } else when {
                v<=-900 || raw<half-64*d -> Anchor.Full
                v>=900 || raw>half+max(96*d,.28f*(bottom-half)) -> Anchor.Hidden
                else -> Anchor.Half
            }
            settle(next,speed)
        }
        val moveNow by rememberUpdatedState<(Float)->Unit> { move(it) }
        val releaseNow by rememberUpdatedState<(Float)->Unit> { release(it) }
        val currentFull by rememberUpdatedState(full)
        val nested=remember {
            object: NestedScrollConnection {
                override fun onPreScroll(available: Offset,source: NestedScrollSource): Offset {
                    if (source!=NestedScrollSource.UserInput || available.y>=0 || raw<=currentFull) return Offset.Zero
                    val dy=max(available.y,currentFull-raw)
                    moveNow(dy)
                    return Offset(0f,dy)
                }
                override fun onPostScroll(consumed: Offset,available: Offset,source: NestedScrollSource): Offset {
                    if (source!=NestedScrollSource.UserInput || available.y<=0) return Offset.Zero
                    moveNow(available.y)
                    return Offset(0f,available.y)
                }
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!drag) return Velocity.Zero
                    val atFull=raw<=currentFull && available.y<0
                    releaseNow(available.y)
                    return if(atFull) Velocity.Zero else Velocity(0f,available.y)
                }
            }
        }
        PredictiveBackHandler(enabled=ime==0) { events ->
            try { events.collect { back=it.progress }; retreat() }
            finally { back=0f }
        }
        Box(
            Modifier.fillMaxSize().background(Color(0xFF120D1A).copy(alpha=scrimAlpha)).then(
                if (anchor!=Anchor.Hidden) {
                    Modifier.clickable(remember { MutableInteractionSource() },indication=null) {
                        if (!entering && android.os.SystemClock.uptimeMillis()-openedAt>=420L) retreat()
                    }
                } else Modifier
            )
        )
        val handle by animateDpAsState(if (drag) 44.dp else 36.dp,spring(1f,800f),label="handle")
        val shape=RoundedCornerShape(topStart=(28-10*p).dp,topEnd=(28-10*p).dp)
        val glass=remember { Brush.verticalGradient(listOf(Color(0xF0261E31),Color(0xF5181320))) }
        val rim=remember { Brush.verticalGradient(listOf(Color(0x42FFFFFF),Color(0x10FFFFFF))) }
        Column(Modifier.fillMaxWidth().layout { measurable, constraints ->
            val y=raw.coerceIn(full,half)
            val h=(bottom-y).roundToInt().coerceAtLeast(0)
            val place=measurable.measure(constraints.copy(minHeight=h,maxHeight=h))
            layout(place.width,constraints.maxHeight) { place.place(0,y.roundToInt()) }
        }.graphicsLayer {
            translationY=top-top.coerceIn(full,half)+back*48*d
            scaleX=1-back*.04f
            scaleY=scaleX
            this.shape=shape
            clip=true
        }.background(glass).border(1.dp,rim,shape)
            .nestedScroll(nested)
            .draggable(rememberDraggableState { moveNow(it) },Orientation.Vertical,onDragStopped={ releaseNow(it) })
            .padding(bottom=((nav-ime).coerceAtLeast(0)/d).dp)) {
            Box(Modifier.fillMaxWidth().height(28.dp).clickable {
                settle(if (anchor==Anchor.Half) Anchor.Full else Anchor.Half)
            },contentAlignment=Alignment.Center) {
                Box(Modifier.size(handle,4.dp).background(Color.White.copy(alpha=if(drag) .55f else .3f),RoundedCornerShape(2.dp)))
            }
            content(close,compact)
        }
    }
}
