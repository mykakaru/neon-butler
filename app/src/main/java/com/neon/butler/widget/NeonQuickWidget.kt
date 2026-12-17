package com.neon.butler.widget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.neon.butler.MainActivity
import com.neon.butler.R
import com.neon.butler.data.EffortOption
import com.neon.butler.data.ModelOption
import com.neon.butler.data.StageLabels
import androidx.compose.ui.graphics.toArgb
import com.neon.butler.data.NeonRepository
import com.neon.butler.data.NeonState
import com.neon.butler.ui.quickask.QuickAskActivity
import com.neon.butler.ui.receipt.ReceiptOverlayActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NeonQuickWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(110.dp, 110.dp),
            DpSize(250.dp, 110.dp),
            DpSize(250.dp, 250.dp)
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = NeonRepository(context.applicationContext)

        provideContent {
            val prefs = currentState<Preferences>()
            val tick = prefs[KEY_REFRESH_TICK] ?: 0L
            // Re-read .neon_state.json + full scrollable receipt lines on EVERY refresh tick!
            val state = remember(tick) { repo.loadState() }
            val receiptLines = remember(tick, state.latestReport, state.updatedAt, state.status) {
                repo.loadScrollableReceiptLines(state)
            }

            GlanceTheme {
                val size = LocalSize.current
                if (size.width >= 200.dp) {
                    WideWidgetContent(context, state, receiptLines)
                } else {
                    CompactWidgetContent(context, state)
                }
            }
        }
    }

    /**
     * 4x2 Dual-Pane Desktop Console:
     * - Left Pane (126dp): Brand + Live Animated Status Pill (no timer!) + Two labeled buttons ("语音下达" + "指令与提问")
     * - Right Pane (weight 1f): Native vertically-scrollable 简易回执窗口 (full width/height, zero truncation, tap -> ReceiptOverlayActivity)
     */
    @Composable
    private fun WideWidgetContent(
        context: Context,
        state: NeonState,
        receiptLines: List<String>
    ) {
        val openMainIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openReceiptIntent = Intent(context, ReceiptOverlayActivity::class.java).apply {
            if (state.latestReport.isNotBlank()) {
                putExtra(ReceiptOverlayActivity.EXTRA_REPORT_PATH, state.latestReport)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val voiceIntent = Intent(context, QuickAskActivity::class.java).apply {
            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_VOICE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val askIntent = Intent(context, QuickAskActivity::class.java).apply {
            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_PRESET)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val model = ModelOption.fromCliModel(state.modelId.ifBlank { state.model })
        val effort = EffortOption.fromId(
            state.effort.ifBlank { EffortOption.fromCliModel(state.modelId).id }
        )
        val compactTag = model.islandTag(effort)
        val timeText = formatShortHm(state.updatedAt)

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(R.drawable.bg_neon_card))
                .cornerRadius(22.dp)
                .padding(12.dp)
        ) {
            Row(modifier = GlanceModifier.fillMaxSize()) {
                // LEFT PANE: Clear Control Console (126dp so Right Receipt Window gets extra width)
                Column(
                    modifier = GlanceModifier
                        .width(126.dp)
                        .fillMaxHeight()
                ) {
                    // Header: ◉ 氖喵
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clickable(actionStartActivity(openMainIntent)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_neon_mark),
                            contentDescription = null,
                            modifier = GlanceModifier.size(16.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(COLOR_ACCENT_NEON))
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = "氖喵",
                            style = TextStyle(
                                color = ColorProvider(COLOR_TEXT_1),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = GlanceModifier.height(6.dp))

                    // Live Status Pill
                    StatusPill(state = state, model = model, effort = effort, openReceiptIntent = openReceiptIntent)

                    Spacer(modifier = GlanceModifier.defaultWeight())

                    // Primary button: 🎙 语音下达 (36dp)
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .background(ImageProvider(R.drawable.bg_pill_primary))
                            .cornerRadius(18.dp)
                            .clickable(actionStartActivity(voiceIntent))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_mic),
                            contentDescription = "语音下达",
                            modifier = GlanceModifier.size(15.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(COLOR_ON_ACCENT))
                        )
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Text(
                            text = "语音下达",
                            style = TextStyle(
                                color = ColorProvider(COLOR_ON_ACCENT),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = GlanceModifier.height(6.dp))

                    // Secondary button: ⌨ 指令与提问 (34dp, explicitly labeled!)
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(ImageProvider(R.drawable.bg_pill_ghost))
                            .cornerRadius(17.dp)
                            .clickable(actionStartActivity(askIntent))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_keyboard_cards),
                            contentDescription = "指令与提问",
                            modifier = GlanceModifier.size(15.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(COLOR_ACCENT_NEON))
                        )
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Text(
                            text = "指令与提问",
                            style = TextStyle(
                                color = ColorProvider(COLOR_TEXT_1),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.width(8.dp))

                // RIGHT PANE: Vertically-scrollable 简易回执窗口 (full width & height, zero truncation, 100% area clickable)
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight()
                        .background(ImageProvider(R.drawable.bg_receipt_pane))
                        .cornerRadius(16.dp)
                        .clickable(actionStartActivity(openReceiptIntent))
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                ) {
                    // Top micro-row: [unread dot] 回执 · 氢 Low · 21:40   ↕ 展开 ↗
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .clickable(actionStartActivity(openReceiptIntent)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.unread && state.status != "running") {
                            Box(
                                modifier = GlanceModifier
                                    .size(6.dp)
                                    .cornerRadius(3.dp)
                                    .background(ColorProvider(COLOR_ACCENT_NEON))
                            ) {}
                            Spacer(modifier = GlanceModifier.width(4.dp))
                        }
                        val metaLabel = if (state.status == "running") {
                            "进行中 · $compactTag"
                        } else if (timeText.isNotEmpty()) {
                            "回执 · $compactTag · $timeText"
                        } else {
                            "回执 · $compactTag"
                        }
                        Text(
                            text = metaLabel,
                            modifier = GlanceModifier.defaultWeight(),
                            style = TextStyle(
                                color = ColorProvider(COLOR_TEXT_3),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        Text(
                            text = if (state.status == "running") "详情 ↗" else "可滑 · 展开 ↗",
                            style = TextStyle(
                                color = ColorProvider(COLOR_ACCENT_NEON),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = GlanceModifier.height(5.dp))

                    if (state.status == "running") {
                        val rv = RemoteViews(context.packageName, R.layout.widget_running_pulse).apply {
                            setTextViewText(R.id.running_stage_text, StageLabels.long(state.stage))
                            setInt(R.id.running_stage_dot, "setColorFilter", model.accent.toArgb())
                            setTextColor(R.id.running_stage_text, model.accent.toArgb())
                            setChronometer(R.id.running_elapsed, android.os.SystemClock.elapsedRealtime() -
                                (System.currentTimeMillis() - state.startedAt).coerceAtLeast(0), null, true)
                            setTextViewText(
                                R.id.running_task_text,
                                state.task.ifBlank { "后台正在处理指令…" }
                            )
                        }
                        Box(
                            modifier = GlanceModifier
                                .fillMaxSize()
                                .clickable(actionStartActivity(openReceiptIntent))
                        ) {
                            AndroidRemoteViews(remoteViews = rv)
                        }
                    } else if (receiptLines.isNotEmpty()) {
                        val needsScroll = receiptLines.size > 5 || receiptLines.sumOf { it.length } > 110
                        if (!needsScroll) {
                            Column(
                                modifier = GlanceModifier
                                    .fillMaxSize()
                                    .clickable(actionStartActivity(openReceiptIntent))
                            ) {
                                receiptLines.forEach { line ->
                                    val isSection = line.startsWith("▸ ")
                                    Text(
                                        text = line,
                                        modifier = GlanceModifier
                                            .fillMaxWidth()
                                            .clickable(actionStartActivity(openReceiptIntent))
                                            .padding(bottom = 3.dp),
                                        style = TextStyle(
                                            color = ColorProvider(if (isSection) COLOR_ACCENT_NEON else COLOR_TEXT_1),
                                            fontSize = 12.sp,
                                            fontWeight = if (isSection) FontWeight.Bold else FontWeight.Normal
                                        )
                                    )
                                }
                            }
                        } else {
                            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                                itemsIndexed(receiptLines) { _, line ->
                                    val isSection = line.startsWith("▸ ")
                                    Text(
                                        text = line,
                                        modifier = GlanceModifier
                                            .fillMaxWidth()
                                            .clickable(actionStartActivity(openReceiptIntent))
                                            .padding(bottom = 3.dp),
                                        style = TextStyle(
                                            color = ColorProvider(if (isSection) COLOR_ACCENT_NEON else COLOR_TEXT_1),
                                            fontSize = 12.sp,
                                            fontWeight = if (isSection) FontWeight.Bold else FontWeight.Normal
                                        )
                                    )
                                }
                                item {
                                    Box(
                                        modifier = GlanceModifier
                                            .fillMaxWidth()
                                            .height(84.dp)
                                            .clickable(actionStartActivity(openReceiptIntent))
                                    ) {}
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "暂无回执\n点左侧「语音下达」或「指令与提问」，回复将同步显示在此处。",
                            modifier = GlanceModifier
                                .fillMaxSize()
                                .clickable(actionStartActivity(openReceiptIntent)),
                            style = TextStyle(
                                color = ColorProvider(COLOR_TEXT_3),
                                fontSize = 12.sp
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * 2x2 Compact Fallback (if user manually resizes smaller than 4x2)
     */
    @Composable
    private fun CompactWidgetContent(context: Context, state: NeonState) {
        val openReceiptIntent = Intent(context, ReceiptOverlayActivity::class.java).apply {
            if (state.latestReport.isNotBlank()) {
                putExtra(ReceiptOverlayActivity.EXTRA_REPORT_PATH, state.latestReport)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val voiceIntent = Intent(context, QuickAskActivity::class.java).apply {
            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_VOICE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val askIntent = Intent(context, QuickAskActivity::class.java).apply {
            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_PRESET)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val model = ModelOption.fromCliModel(state.modelId.ifBlank { state.model })
        val effort = EffortOption.fromId(state.effort.ifBlank { EffortOption.fromCliModel(state.modelId).id })

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(R.drawable.bg_neon_card))
                .cornerRadius(22.dp)
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(20.dp)
                        .clickable(actionStartActivity(openReceiptIntent)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_neon_mark),
                        contentDescription = null,
                        modifier = GlanceModifier.size(16.dp),
                        colorFilter = ColorFilter.tint(ColorProvider(COLOR_ACCENT_NEON))
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = "氖喵",
                        style = TextStyle(
                            color = ColorProvider(COLOR_TEXT_1),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }

                Spacer(modifier = GlanceModifier.height(6.dp))
                StatusPill(state = state, model = model, effort = effort, openReceiptIntent = openReceiptIntent)
                Spacer(modifier = GlanceModifier.height(4.dp))

                val previewText = when {
                    state.status == "running" && state.task.isNotBlank() -> state.task
                    state.latestSummary.isNotBlank() -> state.latestSummary
                    else -> "点语音或指令提问"
                }
                Text(
                    text = previewText,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity(openReceiptIntent)),
                    style = TextStyle(color = ColorProvider(COLOR_TEXT_2), fontSize = 11.sp),
                    maxLines = 2
                )

                Spacer(modifier = GlanceModifier.defaultWeight())

                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(38.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(38.dp)
                            .background(ImageProvider(R.drawable.bg_pill_primary))
                            .cornerRadius(19.dp)
                            .clickable(actionStartActivity(voiceIntent))
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_mic),
                            contentDescription = "语音下达",
                            modifier = GlanceModifier.size(14.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(COLOR_ON_ACCENT))
                        )
                        Spacer(modifier = GlanceModifier.width(3.dp))
                        Text(
                            text = "语音下达",
                            style = TextStyle(
                                color = ColorProvider(COLOR_ON_ACCENT),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = GlanceModifier.width(6.dp))

                    Box(
                        modifier = GlanceModifier
                            .size(38.dp)
                            .background(ImageProvider(R.drawable.bg_pill_ghost))
                            .cornerRadius(19.dp)
                            .clickable(actionStartActivity(askIntent)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_keyboard_cards),
                            contentDescription = "指令与提问",
                            modifier = GlanceModifier.size(17.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(COLOR_ACCENT_NEON))
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun StatusPill(state: NeonState, model: ModelOption, effort: EffortOption, openReceiptIntent: Intent) {
        val shortModel = model.islandTag(effort)
        val isRunning = state.status == "running"
        val (dotColor, label) = when (state.status) {
            "running" -> COLOR_STATE_RUN to "执行中 · $shortModel"
            "done" -> model.accent to "已完成 · $shortModel"
            "error" -> COLOR_STATE_ERR to "异常 · $shortModel"
            else -> COLOR_STATE_IDLE to "待命 · $shortModel"
        }

        Row(
            modifier = GlanceModifier
                .height(22.dp)
                .background(ImageProvider(R.drawable.bg_pill_ghost))
                .cornerRadius(11.dp)
                .clickable(actionStartActivity(openReceiptIntent))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRunning) {
                CircularProgressIndicator(
                    modifier = GlanceModifier.size(11.dp),
                    color = ColorProvider(model.accent)
                )
            } else {
                Box(
                    modifier = GlanceModifier
                        .size(6.dp)
                        .cornerRadius(3.dp)
                        .background(ColorProvider(dotColor))
                ) {}
            }
            Spacer(modifier = GlanceModifier.width(5.dp))
            Text(
                text = label,
                style = TextStyle(
                    color = ColorProvider(COLOR_TEXT_1),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }

    private fun formatShortHm(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
    }

    companion object {
        val KEY_REFRESH_TICK = longPreferencesKey("refresh_tick")
        val PARAM_PRESET_ID = ActionParameters.Key<String>("preset_id")

        suspend fun refreshAll(context: Context) {
            val appCtx = context.applicationContext
            val manager = GlanceAppWidgetManager(appCtx)
            val ids = manager.getGlanceIds(NeonQuickWidget::class.java)
            val now = System.nanoTime()
            val widget = NeonQuickWidget()
            for (gid in ids) {
                runCatching {
                    updateAppWidgetState(appCtx, PreferencesGlanceStateDefinition, gid) { prefs ->
                        prefs.toMutablePreferences().apply {
                            this[KEY_REFRESH_TICK] = now
                        }
                    }
                    widget.update(appCtx, gid)
                }
            }
        }

        val COLOR_TEXT_1 = Color(0xFFF5F0FA)
        val COLOR_TEXT_2 = Color(0xCCE6DDF0)
        val COLOR_TEXT_3 = Color(0x9CE6DDF0)
        val COLOR_ACCENT_NEON = Color(0xFFC9A7FF)
        val COLOR_STATE_IDLE = Color(0xFF9AE6B4)
        val COLOR_STATE_RUN = Color(0xFFFFC37A)
        val COLOR_STATE_ERR = Color(0xFFFF7A8A)
        val COLOR_ON_ACCENT = Color(0xFF241A33)
    }
}

class DispatchPresetCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val presetId = parameters[NeonQuickWidget.PARAM_PRESET_ID] ?: return
        val repo = NeonRepository(context)
        val card = repo.loadPresets().firstOrNull { it.id == presetId } ?: return
        if (card.template.contains("{输入}") || !card.directSend) {
            val intent = Intent(context, QuickAskActivity::class.java).apply {
                putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_PRESET)
                putExtra(QuickAskActivity.EXTRA_PRESET_ID, card.id)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } else {
            val model = ModelOption.fromId(card.modelId)
            val effort = model.clampEffort(EffortOption.fromId(card.effortId))
            repo.dispatchTask(card.template, model, effort)
            NeonQuickWidget.refreshAll(context)
        }
    }
}
