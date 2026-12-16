package com.neon.butler.ui.rules

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.butler.data.BackupItem
import com.neon.butler.data.NeonRepository
import com.neon.butler.ui.theme.NeonTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class SectionAnchor(val title: String, val lineIndex: Int)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(
    repo: NeonRepository,
    bottomPadding: PaddingValues,
    onDirtyChanged: (Boolean) -> Unit,
    registerSaveCallback: ((() -> Boolean) -> Unit)
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }

    var savedContent by remember { mutableStateOf(repo.loadRules()) }
    var draftContent by remember { mutableStateOf(savedContent) }
    var justSynced by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<BackupItem>>(emptyList()) }
    var pendingRestore by remember { mutableStateOf<BackupItem?>(null) }
    val shakeOffset = remember { Animatable(0f) }

    val isDirty = draftContent != savedContent

    LaunchedEffect(isDirty) {
        onDirtyChanged(isDirty)
    }

    // Retry loading once if initial pull from Termux was triggered
    LaunchedEffect(Unit) {
        if (savedContent.isBlank()) {
            delay(1200)
            val pulled = repo.loadRules()
            if (pulled.isNotBlank()) {
                savedContent = pulled
                draftContent = pulled
            }
        }
    }

    fun performSave(): Boolean {
        val ok = repo.saveAndSyncRules(draftContent)
        if (ok) {
            savedContent = draftContent
            onDirtyChanged(false)
            justSynced = true
            scope.launch {
                delay(1500)
                justSynced = false
            }
        } else {
            scope.launch {
                repeat(3) {
                    shakeOffset.animateTo(12f, tween(45))
                    shakeOffset.animateTo(-12f, tween(45))
                }
                shakeOffset.animateTo(0f, tween(45))
                snackbarHostState.showSnackbar("保存同步失败，请检查存储与 Termux 权限")
            }
        }
        return ok
    }

    LaunchedEffect(draftContent) {
        registerSaveCallback { performSave() }
    }

    val sections = remember(draftContent) {
        draftContent.lines().mapIndexedNotNull { idx, line ->
            val t = line.trim()
            if (t.startsWith("## ")) {
                SectionAnchor(t.removePrefix("## ").trim(), idx)
            } else {
                null
            }
        }
    }

    val highlightTransformation = remember { MarkdownEditorHighlightTransformation() }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = bottomPadding.calculateBottomPadding() + 64.dp)
        ) {
            // Header
            Text(
                text = "规则 · AGENTS.md",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = NeonTokens.Text1,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)
            )

            // Sticky horizontal ## section jump chips
            if (sections.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    items(sections) { sec ->
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeonTokens.Surface2)
                                .border(1.dp, NeonTokens.Outline, RoundedCornerShape(12.dp))
                                .clickable {
                                    scope.launch {
                                        val totalLines = draftContent.lines().size.coerceAtLeast(1)
                                        val ratio = sec.lineIndex.toFloat() / totalLines.toFloat()
                                        val targetY = (scrollState.maxValue * ratio).roundToInt()
                                        scrollState.animateScrollTo(targetY)
                                    }
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = sec.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = NeonTokens.Text2
                            )
                        }
                    }
                }
            }

            // Full-screen BasicTextField with lightweight syntax highlight
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(NeonTokens.Surface1)
                    .border(1.dp, NeonTokens.Outline, RoundedCornerShape(20.dp))
                    .verticalScroll(scrollState)
                    .padding(16.dp)
            ) {
                if (draftContent.isEmpty()) {
                    Text(
                        text = "正在同步 AGENTS.md 规则…",
                        fontSize = 14.sp,
                        color = NeonTokens.Text3
                    )
                }
                BasicTextField(
                    value = draftContent,
                    onValueChange = { draftContent = it },
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        color = NeonTokens.Text1
                    ),
                    cursorBrush = SolidColor(NeonTokens.AccentNeon),
                    visualTransformation = highlightTransformation,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Bottom 56dp action bar docked above floating nav bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 6.dp
                )
                .height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(NeonTokens.Surface1)
                    .border(1.dp, NeonTokens.Outline, RoundedCornerShape(21.dp))
                    .clickable {
                        backups = repo.listRuleBackups()
                        showBackupSheet = true
                    }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = NeonTokens.Text2,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("恢复备份", fontSize = 13.sp, color = NeonTokens.Text2)
            }

            Box(
                modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
            ) {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(NeonTokens.PrimaryGradientBrush)
                        .clickable { performSave() }
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (justSynced) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = NeonTokens.OnAccent,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "已同步",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NeonTokens.OnAccent
                        )
                    } else {
                        Text(
                            text = "保存并同步 GEMINI.md",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NeonTokens.OnAccent
                        )
                    }
                }

                if (isDirty) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 2.dp, y = (-2).dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(NeonTokens.AccentSakura)
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPadding.calculateBottomPadding() + 62.dp)
        )
    }

    if (showBackupSheet) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { showBackupSheet = false },
            sheetState = sheetState,
            containerColor = NeonTokens.Surface1,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "规则历史备份",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonTokens.Text1,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                if (backups.isEmpty()) {
                    Text(
                        text = "暂无历史备份（每次保存修改时会自动创建备份）",
                        fontSize = 13.sp,
                        color = NeonTokens.Text3,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 24.dp)
                    ) {
                        items(backups, key = { it.filePath }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(NeonTokens.Surface2)
                                    .clickable {
                                        showBackupSheet = false
                                        pendingRestore = item
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.timestampLabel, fontSize = 14.sp, color = NeonTokens.Text1)
                                Text(
                                    text = "${(item.sizeBytes / 1024.0).let { String.format("%.1f KB", it) }}",
                                    fontSize = 12.sp,
                                    color = NeonTokens.Text3
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingRestore != null) {
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = NeonTokens.Surface1,
            title = { Text("确认恢复备份？", color = NeonTokens.Text1) },
            text = {
                Text(
                    text = "将用 ${pendingRestore!!.timestampLabel} 的备份覆盖当前编辑内容，点击保存后生效。",
                    color = NeonTokens.Text2
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val content = repo.readBackup(pendingRestore!!.filePath)
                    if (content != null) {
                        draftContent = content
                    }
                    pendingRestore = null
                }) {
                    Text("确认恢复", color = NeonTokens.AccentNeon)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("取消", color = NeonTokens.Text2)
                }
            }
        )
    }
}

private class MarkdownEditorHighlightTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val styled = buildAnnotatedString {
            append(raw)
            var offset = 0
            for (line in raw.split('\n')) {
                val end = offset + line.length
                val trimmed = line.trimStart()
                when {
                    trimmed.startsWith("# ") || trimmed.startsWith("## ") || trimmed.startsWith("### ") -> {
                        addStyle(
                            SpanStyle(
                                color = NeonTokens.AccentNeon,
                                fontWeight = FontWeight.SemiBold
                            ),
                            offset,
                            end
                        )
                    }
                    trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                        val dashIdx = line.indexOfFirst { it == '-' || it == '*' }
                        if (dashIdx >= 0) {
                            addStyle(
                                SpanStyle(color = NeonTokens.Text3, fontWeight = FontWeight.Bold),
                                offset + dashIdx,
                                offset + dashIdx + 1
                            )
                        }
                    }
                }
                // Highlight inline `code`
                Regex("`[^`]+`").findAll(line).forEach { m ->
                    addStyle(
                        SpanStyle(
                            background = NeonTokens.Surface2,
                            color = NeonTokens.AccentGemini,
                            fontFamily = FontFamily.Monospace
                        ),
                        offset + m.range.first,
                        offset + m.range.last + 1
                    )
                }
                offset = end + 1
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}
