package com.neon.butler

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.butler.data.NeonRepository
import com.neon.butler.ui.deck.CommandDeckScreen
import com.neon.butler.ui.reports.ReportsScreen
import com.neon.butler.ui.rules.RulesScreen
import com.neon.butler.ui.theme.NeonButlerTheme
import com.neon.butler.ui.theme.NeonTokens

class MainActivity : ComponentActivity() {

    private var initialRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialRoute = intent?.getStringExtra(EXTRA_ROUTE)
        val repo = NeonRepository(this)
        repo.ensureMonitoringIfRunning()

        setContent {
            NeonButlerTheme {
                NeonButlerShell(
                    repo = repo,
                    initialRoute = initialRoute,
                    onConsumeRoute = { initialRoute = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        initialRoute = intent.getStringExtra(EXTRA_ROUTE)
    }

    companion object {
        const val EXTRA_ROUTE = "route"
        const val ROUTE_LATEST_REPORT = "reports/latest"
        const val ROUTE_REPORTS = "reports"
        const val ROUTE_RULES = "rules"
    }
}

private val TABS = listOf("指令台", "报告匣", "规则")

@Composable
private fun NeonButlerShell(
    repo: NeonRepository,
    initialRoute: String?,
    onConsumeRoute: () -> Unit
) {
    var selectedTab by remember {
        mutableIntStateOf(
            when (initialRoute) {
                MainActivity.ROUTE_LATEST_REPORT, MainActivity.ROUTE_REPORTS -> 1
                MainActivity.ROUTE_RULES -> 2
                else -> 0
            }
        )
    }
    var openLatestReport by remember { mutableStateOf(initialRoute == MainActivity.ROUTE_LATEST_REPORT) }
    var isReaderOpen by remember { mutableStateOf(false) }
    var rulesDirty by remember { mutableStateOf(false) }
    var saveRulesAction by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var pendingTabSwitch by remember { mutableStateOf<Int?>(null) }

    if (initialRoute != null) {
        when (initialRoute) {
            MainActivity.ROUTE_LATEST_REPORT -> {
                selectedTab = 1
                openLatestReport = true
            }
            MainActivity.ROUTE_REPORTS -> selectedTab = 1
            MainActivity.ROUTE_RULES -> selectedTab = 2
        }
        onConsumeRoute()
    }

    fun requestTabSwitch(target: Int) {
        if (target == selectedTab) return
        if (selectedTab == 2 && rulesDirty) {
            pendingTabSwitch = target
        } else {
            selectedTab = target
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NeonTokens.AppBg)
    ) {
        // Subtle radial lavender glow at top-left (20%, 0), radius 360dp
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonTokens.AccentNeon.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.2f, 0f),
                    radius = 360.dp.toPx()
                ),
                radius = 360.dp.toPx(),
                center = Offset(size.width * 0.2f, 0f)
            )
        }

        val contentBottomPadding = PaddingValues(bottom = 84.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            when (selectedTab) {
                0 -> CommandDeckScreen(
                    repo = repo,
                    bottomPadding = contentBottomPadding
                )
                1 -> ReportsScreen(
                    repo = repo,
                    openLatestTrigger = openLatestReport,
                    onConsumeOpenLatest = { openLatestReport = false },
                    onReaderOpenChanged = { isReaderOpen = it },
                    bottomPadding = contentBottomPadding
                )
                2 -> RulesScreen(
                    repo = repo,
                    bottomPadding = contentBottomPadding,
                    onDirtyChanged = { rulesDirty = it },
                    registerSaveCallback = { saveRulesAction = it }
                )
            }

            // Floating Bottom Segmented Bar (hidden while reading a full report)
            if (!(selectedTab == 1 && isReaderOpen)) {
                FloatingSegmentedBar(
                    selectedIndex = selectedTab,
                    onSelect = { requestTabSwitch(it) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }

    // Unsaved Rules Guard Dialog
    if (pendingTabSwitch != null) {
        AlertDialog(
            onDismissRequest = { pendingTabSwitch = null },
            containerColor = NeonTokens.Surface1,
            title = { Text("有未保存的规则修改", color = NeonTokens.Text1) },
            text = { Text("是否在离开前保存并同步到 GEMINI.md？", color = NeonTokens.Text2) },
            confirmButton = {
                TextButton(onClick = {
                    saveRulesAction?.invoke()
                    rulesDirty = false
                    selectedTab = pendingTabSwitch!!
                    pendingTabSwitch = null
                }) {
                    Text("保存", color = NeonTokens.AccentNeon)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        rulesDirty = false
                        selectedTab = pendingTabSwitch!!
                        pendingTabSwitch = null
                    }) {
                        Text("放弃", color = NeonTokens.StateErr)
                    }
                    TextButton(onClick = { pendingTabSwitch = null }) {
                        Text("取消", color = NeonTokens.Text2)
                    }
                }
            }
        )
    }
}

@Composable
private fun FloatingSegmentedBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(NeonTokens.Surface1)
            .border(1.dp, NeonTokens.Outline, RoundedCornerShape(28.dp))
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / TABS.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "tabSlide"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(24.dp))
                .background(NeonTokens.AccentNeon.copy(alpha = 0.16f))
        )

        Row(modifier = Modifier.fillMaxSize()) {
            TABS.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(idx) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) NeonTokens.Text1 else NeonTokens.Text3
                    )
                }
            }
        }
    }
}
