package com.codexbar.android.core.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.compose.runtime.key
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.codexbar.android.MainActivity
import com.codexbar.android.R
import com.codexbar.android.core.domain.model.AiService
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

private val refreshKey = longPreferencesKey("quota_updated")

class QuotaGlanceWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    suspend fun refreshAll(context: Context) {
        GlanceAppWidgetManager(context).getGlanceIds(QuotaGlanceWidget::class.java).forEach { id ->
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { prefs ->
                prefs.toMutablePreferences().apply { this[refreshKey] = System.nanoTime() }
            }
            update(context,id)
        }
    }


    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(110.dp, 55.dp),
            DpSize(250.dp, 55.dp),
            DpSize(110.dp, 110.dp),
            DpSize(250.dp, 110.dp)
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgetPrefs = WidgetPrefsManager(context)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val configured = widgetPrefs.migratePools(appWidgetId)
        val services = if (configured.isEmpty()) {
            listOf(AiService.CODEX, AiService.GEMINI)
        } else {
            configured.toList().sortedBy { serviceOrder(it) }
        }
        provideContent {
            val revision = currentState<Preferences>()[refreshKey]
            key(revision) {
            val isRefreshing = widgetPrefs.isRefreshing()
            GlanceTheme {
                val size = LocalSize.current
                when {
                    size.height < 95.dp -> {
                        HorizontalBarLayout(
                            services = services,
                            widgetPrefs = widgetPrefs,
                            isRefreshing = isRefreshing
                        )
                    }
                    size.width < 200.dp -> {
                        CompactLayout(
                            services = selectCompactServices(services),
                            widgetPrefs = widgetPrefs,
                            isRefreshing = isRefreshing
                        )
                    }
                    else -> {
                        ExpandedLayout(
                            services = services,
                            widgetPrefs = widgetPrefs,
                            isRefreshing = isRefreshing
                        )
                    }
                }
            }
        }
        }
    }

    @Composable
    private fun HorizontalBarLayout(
        services: List<AiService>,
        widgetPrefs: WidgetPrefsManager,
        isRefreshing: Boolean
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(R.drawable.bg_neon_card))
                .cornerRadius(22.dp)
                .clickable(actionStartActivity<MainActivity>())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                services.take(3).forEachIndexed { index, service ->
                    if (index > 0) {
                        Spacer(GlanceModifier.width(6.dp))
                        Box(GlanceModifier.width(1.dp).height(24.dp).background(ColorProvider(COLOR_DIVIDER))) {}
                        Spacer(GlanceModifier.width(6.dp))
                    }
                    HorizontalServiceSlot(service, widgetPrefs, GlanceModifier.defaultWeight())
                }
                Box(
                    modifier = GlanceModifier
                        .size(28.dp)
                        .clickable(actionRunCallback<RefreshWidgetAction>()),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_refresh),
                        contentDescription = "刷新额度",
                        modifier = GlanceModifier.size(16.dp),
                        colorFilter = ColorFilter.tint(
                            ColorProvider(if (isRefreshing) COLOR_ACCENT_NEON else COLOR_TEXT_3)
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun HorizontalServiceSlot(
        service: AiService,
        widgetPrefs: WidgetPrefsManager,
        modifier: GlanceModifier = GlanceModifier
    ) {
        val labels = widgetPrefs.getCachedLabels(service)
        val tightestLabel = labels.maxByOrNull { widgetPrefs.getCachedUtilization(service, it) }
        val hasData = tightestLabel != null
        val utilization = if (hasData) {
            widgetPrefs.getCachedUtilization(service, tightestLabel!!).coerceIn(0f, 1f)
        } else {
            1f
        }
        val remaining = ((1f - utilization) * 100f).roundToInt().coerceIn(0, 100)
        val resetsAt = tightestLabel?.let { widgetPrefs.getCachedResetsAt(service, it) }
        val brandColor = serviceAccentColor(service)
        val valueColor = if (!hasData) COLOR_TEXT_3 else statusAccentColor(service, remaining)
        val compactReset = if (!hasData) {
            "--"
        } else {
            resetsAt?.let { formatResetTimeCompact(it) }.orEmpty().ifBlank { abbreviateWindowLabel(tightestLabel!!) }
        }

        Column(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(5.dp)
                        .cornerRadius(3.dp)
                        .background(ColorProvider(brandColor))
                ) {}
                Spacer(modifier = GlanceModifier.width(3.dp))
                Text(
                    text = shortServiceName(service),
                    style = TextStyle(
                        color = ColorProvider(COLOR_TEXT_2),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = if (hasData) "$remaining%" else "—",
                    style = TextStyle(
                        color = ColorProvider(valueColor),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.height(5.dp))

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val bitmap = renderSegmentedBarBitmap(
                    segments = 8,
                    remainingPercent = if (hasData) remaining else 0,
                    fillArgb = valueColor.toArgb(),
                    trackArgb = COLOR_FILL_GHOST.toArgb(),
                    widthPx = 240
                )
                Image(
                    provider = ImageProvider(bitmap),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(3.dp)
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = compactReset,
                    style = TextStyle(
                        color = ColorProvider(COLOR_TEXT_3),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
        }
    }

    private fun serviceOrder(service: AiService): Int = when (service) {
        AiService.CODEX -> 0
        AiService.GEMINI -> 1
        AiService.CLAUDE -> 2
    }

    private fun selectCompactServices(services: List<AiService>): List<AiService> {
        val preferred = listOf(AiService.CODEX, AiService.GEMINI).filter { it in services }
        return when {
            preferred.size >= 2 -> preferred.take(2)
            services.isNotEmpty() -> services.take(2)
            else -> listOf(AiService.CODEX, AiService.GEMINI)
        }
    }

    @Composable
    private fun CompactLayout(
        services: List<AiService>,
        widgetPrefs: WidgetPrefsManager,
        isRefreshing: Boolean
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(R.drawable.bg_neon_card))
                .cornerRadius(22.dp)
                .clickable(actionStartActivity<MainActivity>())
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                // Header row: 20dp height, matches NeonQuickWidget baseline
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "额度",
                        style = TextStyle(
                            color = ColorProvider(COLOR_TEXT_1),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    // Visual placeholder space for the 40dp top-right touch overlay
                    Spacer(modifier = GlanceModifier.width(24.dp))
                }

                Spacer(modifier = GlanceModifier.height(8.dp))

                services.forEachIndexed { index, service ->
                    if (index > 0) {
                        Spacer(modifier = GlanceModifier.height(9.dp))
                    }
                    CompactServiceBlock(service = service, widgetPrefs = widgetPrefs)
                }
            }

            // Dedicated 40x40dp touch target for refresh in top-right corner
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(top = 4.dp, end = 4.dp),
                contentAlignment = Alignment.TopEnd
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(40.dp)
                        .clickable(actionRunCallback<RefreshWidgetAction>()),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_refresh),
                        contentDescription = "刷新额度",
                        modifier = GlanceModifier.size(16.dp),
                        colorFilter = ColorFilter.tint(
                            ColorProvider(if (isRefreshing) COLOR_ACCENT_NEON else COLOR_TEXT_3)
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun CompactServiceBlock(
        service: AiService,
        widgetPrefs: WidgetPrefsManager
    ) {
        val labels = widgetPrefs.getCachedLabels(service)
        val tightestLabel = labels.maxByOrNull { widgetPrefs.getCachedUtilization(service, it) }
        val hasData = tightestLabel != null
        val utilization = if (hasData) {
            widgetPrefs.getCachedUtilization(service, tightestLabel!!).coerceIn(0f, 1f)
        } else {
            1f
        }
        val remaining = ((1f - utilization) * 100f).roundToInt().coerceIn(0, 100)
        val resetsAt = tightestLabel?.let { widgetPrefs.getCachedResetsAt(service, it) }
        val brandColor = serviceAccentColor(service)
        val valueColor = if (!hasData) COLOR_TEXT_3 else statusAccentColor(service, remaining)

        val subtitle = if (!hasData) {
            "等待同步"
        } else {
            val shortWindow = abbreviateWindowLabel(tightestLabel!!)
            val resetText = resetsAt?.let { formatResetTime(it) }.orEmpty()
            if (resetText.isNotEmpty()) "$shortWindow · $resetText" else shortWindow
        }

        Column(modifier = GlanceModifier.fillMaxWidth()) {
            // Label row: 22dp height
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(6.dp)
                        .cornerRadius(3.dp)
                        .background(ColorProvider(brandColor))
                ) {}
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = shortServiceName(service),
                    style = TextStyle(
                        color = ColorProvider(COLOR_TEXT_2),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = if (hasData) "$remaining%" else "—",
                    modifier = GlanceModifier.width(50.dp),
                    style = TextStyle(
                        color = ColorProvider(valueColor),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.height(4.dp))

            // 16-segment crisp 3dp progress bar
            SegmentedBarImage(
                remainingPercent = if (hasData) remaining else 0,
                fillColor = valueColor,
                trackColor = COLOR_FILL_GHOST,
                segments = 16
            )

            Spacer(modifier = GlanceModifier.height(3.dp))

            Text(
                text = subtitle,
                style = TextStyle(
                    color = ColorProvider(COLOR_TEXT_3),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }

    @Composable
    private fun ExpandedLayout(
        services: List<AiService>,
        widgetPrefs: WidgetPrefsManager,
        isRefreshing: Boolean
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(R.drawable.bg_neon_card))
                .cornerRadius(22.dp)
                .clickable(actionStartActivity<MainActivity>())
                .padding(14.dp)
        ) {
            if (services.isEmpty()) {
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "等待同步",
                        style = TextStyle(color = ColorProvider(COLOR_TEXT_3), fontSize = 13.sp)
                    )
                }
            } else {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "额度",
                            style = TextStyle(
                                color = ColorProvider(COLOR_TEXT_1),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Image(
                            provider = ImageProvider(R.drawable.ic_refresh),
                            contentDescription = "刷新额度",
                            modifier = GlanceModifier
                                .size(18.dp)
                                .clickable(actionRunCallback<RefreshWidgetAction>()),
                            colorFilter = ColorFilter.tint(
                                ColorProvider(if (isRefreshing) COLOR_ACCENT_NEON else COLOR_TEXT_3)
                            )
                        )
                    }

                    Spacer(modifier = GlanceModifier.height(8.dp))

                    services.forEachIndexed { index, service ->
                        if (index > 0) {
                            Spacer(modifier = GlanceModifier.height(8.dp))
                            Box(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(ColorProvider(COLOR_FILL_GHOST))
                            ) {}
                            Spacer(modifier = GlanceModifier.height(8.dp))
                        }
                        ExpandedServiceSection(service, widgetPrefs)
                    }
                }
            }
        }
    }

    @Composable
    private fun ExpandedServiceSection(
        service: AiService,
        widgetPrefs: WidgetPrefsManager
    ) {
        val labels = widgetPrefs.getCachedLabels(service)
        val tier = widgetPrefs.getCachedTier(service)
        val brandColor = serviceAccentColor(service)

        Column(modifier = GlanceModifier.fillMaxWidth()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(7.dp)
                        .cornerRadius(4.dp)
                        .background(ColorProvider(brandColor))
                ) {}
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = shortServiceName(service),
                    style = TextStyle(
                        color = ColorProvider(COLOR_TEXT_1),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                if (tier != null) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .cornerRadius(6.dp)
                            .background(ColorProvider(COLOR_FILL_GHOST))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = tier,
                            style = TextStyle(color = ColorProvider(COLOR_TEXT_2), fontSize = 10.sp)
                        )
                    }
                }
            }

            Spacer(modifier = GlanceModifier.height(6.dp))

            if (labels.isEmpty()) {
                Text(
                    text = "等待同步",
                    style = TextStyle(color = ColorProvider(COLOR_TEXT_3), fontSize = 11.sp)
                )
            } else {
                labels.take(2).forEachIndexed { i, label ->
                    if (i > 0) Spacer(modifier = GlanceModifier.height(6.dp))
                    val util = widgetPrefs.getCachedUtilization(service, label).coerceIn(0f, 1f)
                    val remaining = ((1f - util) * 100f).roundToInt().coerceIn(0, 100)
                    val resetText = widgetPrefs.getCachedResetsAt(service, label)?.let { formatResetTime(it) }.orEmpty()
                    val color = statusAccentColor(service, remaining)
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (resetText.isNotEmpty()) "${abbreviateWindowLabel(label)} · $resetText" else abbreviateWindowLabel(label),
                            style = TextStyle(color = ColorProvider(COLOR_TEXT_3), fontSize = 11.sp)
                        )
                        Spacer(modifier = GlanceModifier.defaultWeight())
                        Text(
                            text = "$remaining%",
                            style = TextStyle(
                                color = ColorProvider(color),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    SegmentedBarImage(
                        remainingPercent = remaining,
                        fillColor = color,
                        trackColor = COLOR_FILL_GHOST,
                        segments = 16
                    )
                }
            }
        }
    }

    @Composable
    private fun SegmentedBarImage(
        remainingPercent: Int,
        fillColor: Color,
        trackColor: Color,
        segments: Int = 16
    ) {
        val bitmap = renderSegmentedBarBitmap(
            segments = segments,
            remainingPercent = remainingPercent,
            fillArgb = fillColor.toArgb(),
            trackArgb = trackColor.toArgb()
        )
        Image(
            provider = ImageProvider(bitmap),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(3.dp)
        )
    }

    companion object {
        // Shared design tokens (ui_design_spec.md §1.1)
        val COLOR_TEXT_1 = Color(0xFFF5F0FA)
        val COLOR_TEXT_2 = Color(0xCCE6DDF0)
        val COLOR_TEXT_3 = Color(0x9CE6DDF0)
        val COLOR_FILL_GHOST = Color(0x1FFFFFFF)
        val COLOR_DIVIDER = Color(0x24FFFFFF)
        val COLOR_ACCENT_NEON = Color(0xFFC9A7FF)
        val COLOR_ACCENT_GPT = Color(0xFF7FE0C2)
        val COLOR_ACCENT_GEMINI = Color(0xFF8AB4FF)
        val COLOR_ACCENT_OPUS = Color(0xFFFFB38A)
        val COLOR_STATE_RUN = Color(0xFFFFC37A)
        val COLOR_STATE_ERR = Color(0xFFFF7A8A)

        fun shortServiceName(service: AiService): String = when (service) {
            AiService.CODEX -> "GPT"
            AiService.GEMINI -> "Gemini"
            AiService.CLAUDE -> "Claude"
        }

        fun serviceAccentColor(service: AiService): Color = when (service) {
            AiService.CODEX -> COLOR_ACCENT_GPT
            AiService.GEMINI -> COLOR_ACCENT_GEMINI
            AiService.CLAUDE -> COLOR_ACCENT_OPUS
        }

        fun statusAccentColor(service: AiService, remainingPercent: Int): Color = when {
            remainingPercent < 15 -> COLOR_STATE_ERR
            remainingPercent < 30 -> COLOR_STATE_RUN
            else -> serviceAccentColor(service)
        }

        fun abbreviateWindowLabel(label: String): String {
            val low = label.lowercase()
            return when {
                low.contains("5-hour") || low.contains("5h") || low == "primary" || low.contains("session") -> "5h 窗"
                low.contains("7-day") || low.contains("7d") || low.contains("week") || low == "secondary" -> "周"
                low.contains("day") || low.contains("daily") || low.contains("24h") -> "日"
                low.contains("pro") || low.contains("neon") -> "5h 窗"
                low.contains("flash") -> "5h 窗"
                else -> label.take(6)
            }
        }

        fun renderSegmentedBarBitmap(
            segments: Int,
            remainingPercent: Int,
            fillArgb: Int,
            trackArgb: Int,
            widthPx: Int = 372
        ): Bitmap {
            val heightPx = 9
            val gapPx = 6f // ~2dp
            val radiusPx = 4.5f // 1.5dp
            val segWidth = (widthPx - gapPx * (segments - 1)) / segments.toFloat()
            val filled = ((remainingPercent / 100f) * segments).roundToInt().coerceIn(0, segments)

            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rect = RectF()

            for (i in 0 until segments) {
                paint.color = if (i < filled) fillArgb else trackArgb
                val left = i * (segWidth + gapPx)
                rect.set(left, 0f, left + segWidth, heightPx.toFloat())
                canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
            }
            return bitmap
        }

        fun formatResetTime(epochSecond: Long): String {
            val now = Instant.now()
            val resetAt = Instant.ofEpochSecond(epochSecond)
            if (resetAt.isBefore(now)) return ""
            val duration = Duration.between(now, resetAt)
            val hours = duration.toHours()
            val minutes = duration.toMinutes() % 60
            return when {
                hours >= 24 -> "${hours / 24}d ${hours % 24}h"
                hours > 0 -> "${hours}h ${minutes}m"
                else -> "${minutes}m"
            }
        }

        fun formatResetTimeCompact(epochSecond: Long): String {
            val now = Instant.now()
            val resetAt = Instant.ofEpochSecond(epochSecond)
            if (resetAt.isBefore(now)) return ""
            val duration = Duration.between(now, resetAt)
            val hours = duration.toHours()
            val minutes = duration.toMinutes() % 60
            return when {
                hours >= 24 -> "${((hours + 12) / 24).coerceAtLeast(1)}d"
                hours > 0 -> "${hours}h"
                else -> "${minutes.coerceAtLeast(1)}m"
            }
        }
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val widgetPrefs = WidgetPrefsManager(context)
        widgetPrefs.setRefreshing(true)
        QuotaGlanceWidget().update(context, glanceId)

        val intent = Intent("com.codexbar.android.ACTION_REFRESH")
        intent.setPackage(context.packageName)
        context.sendBroadcast(intent)
    }
}
