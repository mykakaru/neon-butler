package com.neon.butler.ui.receipt

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.butler.MainActivity
import com.neon.butler.data.EffortOption
import com.neon.butler.data.ModelOption
import com.neon.butler.data.NeonRepository
import com.neon.butler.data.ReportItem
import com.neon.butler.ui.components.MarkdownReportView
import com.neon.butler.ui.theme.NeonButlerTheme
import com.neon.butler.ui.theme.NeonTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 24dp Blurred Floating Reply Viewer launched from the 4x2 Right Receipt Window
 * or by tapping the expanded Punch-Hole Dynamic Island.
 */
class ReceiptOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setBackgroundBlurRadius(66) // ~24dp blur
        }

        val repo = NeonRepository(this)
        val requestedPath = intent?.getStringExtra(EXTRA_REPORT_PATH)

        setContent {
            NeonButlerTheme {
                ReceiptFloatingOverlay(
                    repo = repo,
                    requestedPath = requestedPath,
                    onOpenFullReports = {
                        val i = Intent(this, MainActivity::class.java).apply {
                            putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_REPORTS)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        startActivity(i)
                        finishNoAnim()
                    },
                    onDismiss = { finishNoAnim() }
                )
            }
        }
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_REPORT_PATH = "report_path"
    }
}

@Composable
private fun ReceiptFloatingOverlay(
    repo: NeonRepository,
    requestedPath: String?,
    onOpenFullReports: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val maxCardHeight = (config.screenHeightDp * 0.84f).dp

    val state = remember { repo.loadState() }
    val report: ReportItem? = remember(requestedPath) {
        val targetPath = requestedPath?.takeIf { it.isNotBlank() }
            ?: state.latestReport.takeIf { it.isNotBlank() }
            ?: repo.listReports(limit = 1).firstOrNull()?.filePath
        targetPath?.let { repo.readFullReport(it) }
    }

    val activeModel = report?.modelOption ?: ModelOption.fromCliModel(state.modelId)
    val activeEffort = report?.effortOption ?: EffortOption.fromId(state.effort)
    val badgeText = activeModel.badgeLabel(activeEffort)
    val timeLabel = formatOverlayTime(report?.modifiedAt ?: state.updatedAt)

    val summaryText = remember(report, state) {
        state.latestSummary.takeIf { report == null || state.latestReport == report.filePath && it.isNotBlank() }
            ?: report?.summary
            ?: "暂无最新回执，可直接在下方提问。"
    }
    val bodyMarkdown = remember(report) {
        stripLeadingReportMeta(report?.content.orEmpty())
    }

    var visible by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var followUpInput by remember { mutableStateOf("") }

    fun dismissSmooth() {
        scope.launch {
            visible = false
            delay(220)
            onDismiss()
        }
    }

    fun sendFollowUp() {
        val q = followUpInput.trim()
        if (q.isEmpty()) return
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        val contextTitle = report?.title?.take(40).orEmpty()
        val combinedPrompt = if (contextTitle.isNotBlank()) {
            "【承接上一次话题：$contextTitle】\n上一次核心结论：$summaryText\n\n用户顺手追问：$q"
        } else {
            q
        }
        val followModel = repo.getDefaultModel()
        val followEffort = repo.getDefaultEffort()
        repo.dispatchTask(combinedPrompt, followModel, followEffort)
        Toast.makeText(
            context,
            "已交给 ${followModel.badgeLabel(followEffort)}，结果将在消息岛同步",
            Toast.LENGTH_SHORT
        ).show()
        dismissSmooth()
    }

    LaunchedEffect(Unit) {
        visible = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { dismissSmooth() }
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = tween(280, easing = FastOutSlowInEasing)
            ) + fadeIn(tween(200)),
            exit = slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = tween(200, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(160))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight)
                    .offset { IntOffset(0, dragOffsetY.roundToInt().coerceAtLeast(0)) }
                    .clip(RoundedCornerShape(24.dp))
                    .background(NeonTokens.SheetFill)
                    .border(1.dp, NeonTokens.CardStroke, RoundedCornerShape(24.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .pointerInput(Unit) {
                        val threshold = with(density) { 100.dp.toPx() }
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetY > threshold) dismissSmooth() else dragOffsetY = 0f
                            },
                            onDragCancel = { dragOffsetY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                            }
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Drag handle
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x4DFFFFFF))
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Header: Model & Effort badge + Timestamp + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(activeModel.accent.copy(alpha = 0.18f))
                            .border(1.dp, activeModel.accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = activeModel.accent
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = timeLabel,
                        fontSize = 11.5.sp,
                        color = NeonTokens.Text3
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(NeonTokens.FillGhost)
                            .clickable { dismissSmooth() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = NeonTokens.Text2,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (report != null && report.title.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = report.title,
                        fontSize = 13.sp,
                        color = NeonTokens.Text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Highlighted Core Receipt Summary Box
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeonTokens.Surface2)
                        .border(1.dp, activeModel.accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "核心回执摘要",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = activeModel.accent
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = summaryText,
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NeonTokens.Text1
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Scrollable Markdown Body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 60.dp, max = 380.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 2.dp)
                ) {
                    if (bodyMarkdown.isNotBlank()) {
                        MarkdownReportView(
                            markdown = bodyMarkdown,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = summaryText,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = NeonTokens.Text2
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(thickness = 1.dp, color = NeonTokens.Outline.copy(alpha = 0.7f))
                Spacer(modifier = Modifier.height(10.dp))

                // Bottom 1-line Quick Follow-Up Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(NeonTokens.Surface2)
                        .border(1.dp, NeonTokens.Outline, RoundedCornerShape(22.dp))
                        .padding(start = 14.dp, end = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (followUpInput.isEmpty()) {
                            Text(
                                text = "顺手追问…（默认氢基米 · Low）",
                                fontSize = 13.5.sp,
                                color = NeonTokens.Text3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = followUpInput,
                            onValueChange = { followUpInput = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = NeonTokens.Text1),
                            cursorBrush = SolidColor(NeonTokens.AccentH),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .alpha(if (followUpInput.isNotBlank()) 1f else 0.3f)
                            .clip(CircleShape)
                            .background(NeonTokens.PrimaryGradientBrush)
                            .clickable(enabled = followUpInput.isNotBlank()) { sendFollowUp() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "发送追问",
                            tint = NeonTokens.OnAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom "打开完整报告匣" link
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenFullReports() }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = NeonTokens.AccentNeon,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "打开完整报告匣",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = NeonTokens.AccentNeon
                    )
                }
            }
        }
    }
}

private fun stripLeadingReportMeta(raw: String): String {
    val lines = raw.lines()
    var i = 0
    while (i < lines.size) {
        val t = lines[i].trim()
        if (t.isEmpty() || t.startsWith("# 任务：") || t.startsWith("> 执行模型：") || t.startsWith("> 模型：")) {
            i++
        } else {
            break
        }
    }
    return lines.drop(i).joinToString("\n").trim()
}

private fun formatOverlayTime(epochMs: Long): String {
    if (epochMs <= 0L) return "刚刚"
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = epochMs }
    val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
    return if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    ) {
        "今天 $hm"
    } else {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))
    }
}
