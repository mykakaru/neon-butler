package com.neon.butler.ui.reports

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.butler.data.NeonRepository
import com.neon.butler.data.ReportItem
import com.neon.butler.ui.components.MarkdownReportView
import com.neon.butler.ui.theme.NeonTokens
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    repo: NeonRepository,
    openLatestTrigger: Boolean,
    onConsumeOpenLatest: () -> Unit,
    onReaderOpenChanged: (Boolean) -> Unit,
    bottomPadding: PaddingValues
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var reports by remember { mutableStateOf(repo.listReports()) }
    var activeReport by remember { mutableStateOf<ReportItem?>(null) }
    var showCleanConfirm by remember { mutableStateOf(false) }
    var cleanableCount by remember { mutableStateOf(0) }

    LaunchedEffect(activeReport != null) {
        onReaderOpenChanged(activeReport != null)
    }

    BackHandler(enabled = activeReport != null) {
        activeReport = null
        reports = repo.listReports()
    }

    LaunchedEffect(openLatestTrigger) {
        reports = repo.listReports()
        if (openLatestTrigger && reports.isNotEmpty()) {
            activeReport = repo.readFullReport(reports.first().filePath)
            reports = repo.listReports()
            onConsumeOpenLatest()
        }
    }

    if (activeReport != null) {
        ReportReaderView(
            report = activeReport!!,
            onBack = {
                activeReport = null
                reports = repo.listReports()
            },
            onDelete = { toDelete ->
                val backup = repo.deleteReport(toDelete.filePath)
                activeReport = null
                reports = repo.listReports()
                if (backup != null) {
                    scope.launch {
                        val res = snackbarHostState.showSnackbar(
                            message = "已删除报告",
                            actionLabel = "撤销",
                            duration = SnackbarDuration.Short
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            repo.restoreReport(toDelete.filePath, backup.first, backup.second)
                            reports = repo.listReports()
                        }
                    }
                }
            }
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "报告匣",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonTokens.Text1
                )
                TextButton(
                    onClick = {
                        cleanableCount = repo.countOlderThanDays(7)
                        showCleanConfirm = true
                    }
                ) {
                    Text(
                        text = "清理 7 天前",
                        fontSize = 13.sp,
                        color = NeonTokens.Text2
                    )
                }
            }

            if (reports.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomPadding.calculateBottomPadding()),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "还没有后台报告",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = NeonTokens.Text2
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "在指令台或桌面卡片下达任务后，报告会自动归档在这里",
                            fontSize = 13.sp,
                            color = NeonTokens.Text3
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = bottomPadding.calculateBottomPadding() + 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(reports, key = { it.filePath }) { item ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    val backup = repo.deleteReport(item.filePath)
                                    reports = repo.listReports()
                                    if (backup != null) {
                                        scope.launch {
                                            val res = snackbarHostState.showSnackbar(
                                                message = "已删除「${item.title.take(12)}」",
                                                actionLabel = "撤销",
                                                duration = SnackbarDuration.Short
                                            )
                                            if (res == SnackbarResult.ActionPerformed) {
                                                repo.restoreReport(item.filePath, backup.first, backup.second)
                                                reports = repo.listReports()
                                            }
                                        }
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                        )

                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            backgroundContent = {
                                val bg by animateColorAsState(
                                    targetValue = if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                                        NeonTokens.StateErr.copy(alpha = 0.25f)
                                    } else {
                                        Color.Transparent
                                    },
                                    label = "swipeBg"
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(bg)
                                        .padding(end = 20.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除",
                                        tint = NeonTokens.StateErr
                                    )
                                }
                            }
                        ) {
                            ReportListCard(
                                item = item,
                                onClick = {
                                    activeReport = repo.readFullReport(item.filePath)
                                    reports = repo.listReports()
                                }
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPadding.calculateBottomPadding() + 8.dp)
        )
    }

    if (showCleanConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanConfirm = false },
            containerColor = NeonTokens.Surface1,
            title = { Text("清理 7 天前报告", color = NeonTokens.Text1) },
            text = {
                Text(
                    text = if (cleanableCount > 0) "将清理 $cleanableCount 份超过 7 天的历史报告，释放存储空间。" else "当前没有超过 7 天的报告。",
                    color = NeonTokens.Text2
                )
            },
            confirmButton = {
                if (cleanableCount > 0) {
                    TextButton(onClick = {
                        val removed = repo.cleanOlderThanDays(7)
                        reports = repo.listReports()
                        showCleanConfirm = false
                        scope.launch {
                            snackbarHostState.showSnackbar("已清理 $removed 份旧报告")
                        }
                    }) {
                        Text("确认清理", color = NeonTokens.StateErr)
                    }
                } else {
                    TextButton(onClick = { showCleanConfirm = false }) {
                        Text("知道了", color = NeonTokens.AccentNeon)
                    }
                }
            },
            dismissButton = {
                if (cleanableCount > 0) {
                    TextButton(onClick = { showCleanConfirm = false }) {
                        Text("取消", color = NeonTokens.Text2)
                    }
                }
            }
        )
    }
}

@Composable
private fun ReportListCard(
    item: ReportItem,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(NeonTokens.Surface1)
            .border(1.dp, NeonTokens.Outline, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        // Row 1: Unread dot + Model badge + timestamp
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.isUnread) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(NeonTokens.AccentNeon)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(item.modelOption.accent.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = item.modelLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = item.modelOption.accent
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formatReportTime(item.modifiedAt),
                fontSize = 11.sp,
                color = NeonTokens.Text3
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Row 2: Title
        Text(
            text = item.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = NeonTokens.Text1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(4.dp))

        // Row 3: 1-line summary
        Text(
            text = item.summary,
            fontSize = 13.sp,
            color = NeonTokens.Text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ReportReaderView(
    report: ReportItem,
    onBack: () -> Unit,
    onDelete: (ReportItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NeonTokens.AppBg)
    ) {
        // 56dp Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = NeonTokens.Text1
                )
            }
            Text(
                text = report.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = NeonTokens.Text1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            com.neon.butler.ui.components.CopyButton(report.content)
            IconButton(onClick = { onDelete(report) }) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除报告",
                    tint = NeonTokens.Text2
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(report.modelOption.accent.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = report.modelLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = report.modelOption.accent
                    )
                }
                Text(
                    text = formatReportTime(report.modifiedAt),
                    fontSize = 12.sp,
                    color = NeonTokens.Text3
                )
            }

            MarkdownReportView(
                markdown = report.content,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(100.dp))
        }
    }
}

private fun formatReportTime(epochMs: Long): String {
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
