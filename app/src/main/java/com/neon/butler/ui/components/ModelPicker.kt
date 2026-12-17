package com.neon.butler.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.neon.butler.data.*
import com.neon.butler.ui.theme.NeonTokens as T

@Composable
fun ModelPicker(model: ModelOption, desired: EffortOption, choose: (ModelOption)->Unit, effort: (EffortOption)->Unit) {
    val view=LocalView.current
    val state=rememberLazyListState()
    val density=LocalDensity.current
    LaunchedEffect(model) {
        state.animateScrollToItem(model.ordinal,-(state.layoutInfo.viewportSize.width/2-with(density){38.dp.roundToPx()}).coerceAtLeast(0))
    }
    LazyRow(Modifier.fillMaxWidth().height(38.dp).graphicsLayer { compositingStrategy=CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.horizontalGradient(0f to if(state.canScrollBackward) Color.Transparent else Color.Black,
                .05f to Color.Black,.95f to Color.Black,1f to if(state.canScrollForward) Color.Transparent else Color.Black),blendMode=BlendMode.DstIn)
        },state=state,contentPadding=PaddingValues(horizontal=10.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),
        verticalAlignment=Alignment.CenterVertically) {
        items(ModelOption.entries.toList()) { m ->
            val sel=m==model
            val fill by animateColorAsState(if(sel) m.accent.copy(.18f) else T.FillGhost,tween(150),label="fill")
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(m==ModelOption.ASTRA) Box(Modifier.padding(end=4.dp).size(1.dp,16.dp).background(T.Outline))
                Row(Modifier.height(34.dp).clip(CircleShape).background(fill)
                    .border(1.dp,if(sel) m.accent.copy(.7f) else Color.Transparent,CircleShape)
                    .clickable { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); choose(m) }
                    .padding(horizontal=7.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(5.dp).background(m.accent.copy(if(sel) 1f else .5f),CircleShape))
                    Spacer(Modifier.width(4.dp))
                    Text(m.label,color=if(sel) m.accent else T.Text2,fontSize=12.sp,fontWeight=FontWeight.SemiBold,maxLines=1)
                }
            }
        }
    }
    val x by animateDpAsState((64*model.clampEffort(desired).ordinal).dp,spring(.8f,700f),label="effort")
    Box(Modifier.padding(start=14.dp,top=6.dp,bottom=6.dp).clip(CircleShape).background(T.FillGhost).animateContentSize(spring(1f,600f))) {
        Box(Modifier.offset(x=x).padding(2.dp).size(60.dp,26.dp).background(model.accent.copy(.2f),CircleShape))
        Row {
            model.efforts.forEach { e ->
                Box(Modifier.size(64.dp,30.dp).clickable {
                    view.performHapticFeedback(if(Build.VERSION.SDK_INT>=34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
                    effort(e)
                },contentAlignment=Alignment.Center) {
                    Text(e.shortLabel,color=if(e==model.clampEffort(desired)) model.accent else T.Text2,fontSize=12.5.sp,fontWeight=FontWeight.Medium)
                }
            }
        }
    }
}
