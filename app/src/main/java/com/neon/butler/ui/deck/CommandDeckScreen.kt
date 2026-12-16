package com.neon.butler.ui.deck

import android.content.Intent
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.butler.R
import com.neon.butler.data.EffortOption
import com.neon.butler.data.HealthState
import com.neon.butler.data.ModelOption
import com.neon.butler.data.NeonRepository
import com.neon.butler.data.NeonState
import com.neon.butler.data.PresetCard
import com.neon.butler.ui.quickask.QuickAskActivity
import com.neon.butler.ui.theme.NeonTokens
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.UUID

private val COMMON_EMOJIS = listOf("🚇", "🛒", "🔍", "💰", "🍜", "📦", "✈️", "📱", "🎧", "🏠", "⚡", "📝")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandDeckScreen(
    repo: NeonRepository,
    bottomPadding: PaddingValues
) {
    val context = LocalContext.current
    val view = LocalView.current

    var presets by remember { mutableStateOf(repo.loadPresets()) }
    var neonState by remember { mutableStateOf(repo.loadState()) }
    var health by remember { mutableStateOf(HealthState()) }
    var editingCard by remember { mutableStateOf<PresetCard?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var quickInput by remember { mutableStateOf("") }
    var quickModel by remember { mutableStateOf(ModelOption.DEFAULT) }
    var quickEffort by remember { mutableStateOf(EffortOption.DEFAULT) }

    LaunchedEffect(Unit) {
        health = repo.checkHealth()
        while (true) {
            neonState = repo.loadState()
            delay(3000)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = bottomPadding.calculateBottomPadding() + 82.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. Page Header
            item(span = { GridItemSpan(2) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "氖喵管家",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NeonTokens.Text1
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(NeonTokens.Surface2)
                            .border(1.dp, NeonTokens.AccentNeon.copy(alpha = 0.4f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_neon_mark),
                            contentDescription = null,
                            tint = NeonTokens.AccentNeon,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 2. Live Health + Running Task Card
            item(span = { GridItemSpan(2) }) {
                HealthStatusCard(
                    health = health,
                    state = neonState,
                    onRequestStop = { showStopConfirm = true }
                )
            }

            // 3. Preset Cards
            items(presets, key = { it.id }) { card ->
                PresetDeckCard(
                    card = card,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        if (card.template.contains("{输入}") || !card.directSend) {
                            val intent = Intent(context, QuickAskActivity::class.java).apply {
                                putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_PRESET)
                                putExtra(QuickAskActivity.EXTRA_PRESET_ID, card.id)
                            }
                            context.startActivity(intent)
                        } else {
                            val m = ModelOption.fromId(card.modelId)
                            val e = m.clampEffort(EffortOption.fromId(card.effortId))
                            repo.dispatchTask(card.template, m, e)
                            neonState = repo.loadState()
                            Toast.makeText(context, "已交给 ${m.badgeLabel(e)}，结果将在消息岛同步", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onEdit = {
                        isCreatingNew = false
                        editingCard = card
                    }
                )
            }

            // 4. Add New Preset Dashed Card
            item {
                AddPresetDashedCard(
                    onClick = {
                        isCreatingNew = true
                        editingCard = PresetCard(
                            id = "preset_${UUID.randomUUID().toString().take(6)}",
                            emoji = "⚡",
                            title = "",
                            modelId = "hydrogen",
                            effortId = "low",
                            template = "",
                            directSend = false
                        )
                    }
                )
            }
        }

        // 5. Collapsible Single-Line Quick Input Bar docked above floating nav bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 8.dp
                )
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(NeonTokens.Surface1)
                .border(1.dp, NeonTokens.Outline, RoundedCornerShape(26.dp))
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(NeonTokens.FillGhost)
                    .clickable {
                        val intent = Intent(context, QuickAskActivity::class.java).apply {
                            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_VOICE)
                        }
                        context.startActivity(intent)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "语音速问",
                    tint = NeonTokens.AccentNeon,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (quickInput.isEmpty()) {
                    Text(
                        text = "直接交代一句给 ${quickModel.badgeLabel(quickEffort)}…",
                        fontSize = 14.sp,
                        color = NeonTokens.Text3,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = quickInput,
                    onValueChange = { quickInput = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = NeonTokens.Text1),
                    cursorBrush = SolidColor(NeonTokens.AccentNeon),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .alpha(if (quickInput.isNotBlank()) 1f else 0.3f)
                    .clip(CircleShape)
                    .background(NeonTokens.AccentNeon)
                    .clickable(enabled = quickInput.isNotBlank()) {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        repo.dispatchTask(quickInput.trim(), quickModel, quickEffort)
                        quickInput = ""
                        neonState = repo.loadState()
                        Toast.makeText(context, "已交给 ${quickModel.badgeLabel(quickEffort)}，结果将在消息岛同步", Toast.LENGTH_SHORT).show()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "派发",
                    tint = NeonTokens.OnAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    // Stop confirmation dialog
    if (showStopConfirm) {
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            containerColor = NeonTokens.Surface1,
            title = { Text("停止当前任务？", color = NeonTokens.Text1) },
            text = { Text("将终止后台运行的 agy 进程并释放虚拟副屏。", color = NeonTokens.Text2) },
            confirmButton = {
                TextButton(onClick = {
                    showStopConfirm = false
                    repo.stopCurrentTask()
                    neonState = repo.loadState()
                    Toast.makeText(context, "已请求停止任务", Toast.LENGTH_SHORT).show()
                }) {
                    Text("确认停止", color = NeonTokens.StateErr)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) {
                    Text("继续运行", color = NeonTokens.Text2)
                }
            }
        )
    }

    // Preset Editor BottomSheet
    if (editingCard != null) {
        PresetEditorSheet(
            initial = editingCard!!,
            isNew = isCreatingNew,
            onDismiss = { editingCard = null },
            onSave = { updated ->
                val list = presets.toMutableList()
                val idx = list.indexOfFirst { it.id == updated.id }
                if (idx >= 0) list[idx] = updated else list.add(updated)
                presets = list
                repo.savePresets(list)
                repo.notifyWidgetRefresh()
                editingCard = null
            },
            onDelete = { toDelete ->
                val list = presets.filterNot { it.id == toDelete.id }
                presets = list
                repo.savePresets(list)
                repo.notifyWidgetRefresh()
                editingCard = null
            }
        )
    }
}

@Composable
private fun HealthStatusCard(
    health: HealthState,
    state: NeonState,
    onRequestStop: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "errPulse")
    val errAlpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "errAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(NeonTokens.Surface1)
            .border(1.dp, NeonTokens.Outline, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HealthDotItem("Agy Ultra", health.agyOk, errAlpha)
            HealthDotItem("VScreen", health.vscreenOk, errAlpha)
        }

        if (state.status == "running") {
            Spacer(modifier = Modifier.height(12.dp))
            val elapsedSec = if (state.startedAt > 0) {
                ((System.currentTimeMillis() - state.startedAt) / 1000L).coerceAtLeast(0L)
            } else 0L
            val elapsedStr = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeonTokens.Surface2)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(NeonTokens.StateRun)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.task.ifBlank { "后台任务执行中" },
                        fontSize = 15.sp,
                        color = NeonTokens.Text1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.model} · $elapsedStr",
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = NeonTokens.Text2,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.dp, NeonTokens.StateErr, CircleShape)
                        .clickable(onClick = onRequestStop),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "停止任务",
                        tint = NeonTokens.StateErr,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthDotItem(label: String, ok: Boolean, errAlpha: Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(if (ok) 1f else errAlpha)
                .clip(CircleShape)
                .background(if (ok) NeonTokens.StateIdle else NeonTokens.StateErr)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (ok) NeonTokens.Text1 else NeonTokens.Text2
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PresetDeckCard(
    card: PresetCard,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val model = ModelOption.fromId(card.modelId)
    val effort = model.clampEffort(EffortOption.fromId(card.effortId))
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(100),
        label = "cardScale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(116.dp)
            .scale(scale)
            .clip(RoundedCornerShape(20.dp))
            .background(NeonTokens.Surface1)
            .border(1.dp, NeonTokens.Outline, RoundedCornerShape(20.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onEdit
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(text = card.emoji, fontSize = 22.sp)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onEdit),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "编辑",
                    tint = NeonTokens.Text3,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Column {
            Text(
                text = card.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = NeonTokens.Text1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(model.accent.copy(alpha = 0.16f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = model.badgeLabel(effort),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = model.accent
                )
            }
        }
    }
}

@Composable
private fun AddPresetDashedCard(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(116.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                color = NeonTokens.Outline,
                cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                )
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "新建指令卡",
                tint = NeonTokens.Text2,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "新建指令卡",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = NeonTokens.Text2
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetEditorSheet(
    initial: PresetCard,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (PresetCard) -> Unit,
    onDelete: (PresetCard) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var emoji by remember { mutableStateOf(initial.emoji) }
    var title by remember { mutableStateOf(initial.title) }
    var model by remember { mutableStateOf(ModelOption.fromId(initial.modelId)) }
    var effort by remember { mutableStateOf(model.clampEffort(EffortOption.fromId(initial.effortId))) }
    var template by remember { mutableStateOf(initial.template) }
    var directSend by remember { mutableStateOf(initial.directSend) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NeonTokens.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isNew) "新建指令卡" else "编辑指令卡",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = NeonTokens.Text1
            )

            // Emoji picker row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(COMMON_EMOJIS) { item ->
                    val selected = emoji == item
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) NeonTokens.AccentNeon.copy(alpha = 0.2f) else NeonTokens.Surface2)
                            .border(
                                1.dp,
                                if (selected) NeonTokens.AccentNeon else Color.Transparent,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { emoji = item },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = item, fontSize = 20.sp)
                    }
                }
            }

            // Title input (<= 8 chars)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NeonTokens.Surface2)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (title.isEmpty()) {
                    Text("标题（最多 8 字）", fontSize = 15.sp, color = NeonTokens.Text3)
                }
                BasicTextField(
                    value = title,
                    onValueChange = { if (it.length <= 8) title = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 15.sp, color = NeonTokens.Text1),
                    cursorBrush = SolidColor(NeonTokens.AccentNeon),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 4-model segmented row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ModelOption.entries.forEach { opt ->
                    val sel = model == opt
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) opt.accent.copy(alpha = 0.2f) else NeonTokens.Surface2)
                            .border(
                                1.dp,
                                if (sel) opt.accent else Color.Transparent,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                model = opt
                                effort = opt.clampEffort(effort)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = opt.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (sel) opt.accent else NeonTokens.Text2
                        )
                    }
                }
            }

            // 4-effort segmented row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EffortOption.entries.forEach { opt ->
                    val supported = opt != EffortOption.XHIGH || model.supportsXHigh
                    val sel = supported && model.clampEffort(effort) == opt
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) model.accent.copy(alpha = 0.2f) else NeonTokens.Surface2)
                            .border(
                                1.dp,
                                if (sel) model.accent else Color.Transparent,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = supported) { effort = opt },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = opt.shortLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = when {
                                sel -> model.accent
                                supported -> NeonTokens.Text2
                                else -> NeonTokens.Text3.copy(alpha = 0.35f)
                            }
                        )
                    }
                }
            }

            // Template label + Insert {输入} chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Prompt 模板", fontSize = 13.sp, color = NeonTokens.Text2)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(NeonTokens.AccentNeon.copy(alpha = 0.16f))
                        .clickable { template += "{输入}" }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("插入 {输入}", fontSize = 12.sp, color = NeonTokens.AccentNeon)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NeonTokens.Surface2)
                    .padding(14.dp)
            ) {
                if (template.isEmpty()) {
                    Text("输入提示词模板，可用 {输入} 代表每次临时填入的内容", fontSize = 14.sp, color = NeonTokens.Text3)
                }
                BasicTextField(
                    value = template,
                    onValueChange = { template = it },
                    minLines = 3,
                    maxLines = 6,
                    textStyle = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = NeonTokens.Text1),
                    cursorBrush = SolidColor(NeonTokens.AccentNeon),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Direct send toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("点击直接派发", fontSize = 14.sp, color = NeonTokens.Text1)
                    Text("关闭时先填入输入框确认后再发", fontSize = 11.sp, color = NeonTokens.Text3)
                }
                Switch(
                    checked = directSend,
                    onCheckedChange = { directSend = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = NeonTokens.OnAccent,
                        checkedTrackColor = NeonTokens.AccentNeon
                    )
                )
            }

            // Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isNew) {
                    TextButton(onClick = { onDelete(initial) }) {
                        Text("删除", color = NeonTokens.StateErr, fontSize = 14.sp)
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }

                val canSave = title.isNotBlank() && template.isNotBlank()
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .alpha(if (canSave) 1f else 0.4f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(NeonTokens.PrimaryGradientBrush)
                        .clickable(enabled = canSave) {
                            onSave(
                                initial.copy(
                                    emoji = emoji.ifBlank { "⚡" },
                                    title = title.trim(),
                                    modelId = model.id,
                                    effortId = model.clampEffort(effort).id,
                                    template = template.trim(),
                                    directSend = directSend
                                )
                            )
                        }
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "保存",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NeonTokens.OnAccent
                    )
                }
            }
        }
    }
}
