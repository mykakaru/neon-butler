package com.neon.butler.ui.receipt

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.neon.butler.MainActivity
import com.neon.butler.data.*
import com.neon.butler.ui.components.*
import com.neon.butler.ui.theme.NeonButlerTheme
import com.neon.butler.ui.theme.NeonTokens as T
import java.io.File

class ReceiptOverlayActivity: ComponentActivity() {
    private var logPath by mutableStateOf<String?>(null)
    private var reportPath by mutableStateOf<String?>(null)
    private var startFull by mutableStateOf(false)
    private var reopenSeq by mutableIntStateOf(0)
    private var dismissing = false

    private fun syncFromIntent(incoming: Intent?, isNew: Boolean) {
        val nextLog = incoming?.getStringExtra(EXTRA_LOG_PATH)
        val nextReport = incoming?.getStringExtra(EXTRA_REPORT_PATH)
        val nextFull = nextLog != null || (incoming?.getBooleanExtra(EXTRA_START_FULL, false) == true)
        val changed = nextLog != logPath || nextReport != reportPath || nextFull != startFull
        logPath = nextLog
        reportPath = nextReport
        startFull = nextFull
        if (isNew && (changed || dismissing)) {
            dismissing = false
            reopenSeq++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSheet()
        syncFromIntent(intent, isNew = false)
        val repo=NeonRepository(this)
        repo.ensureMonitoringIfRunning()
        setContent {
            NeonButlerTheme {
                val log = logPath
                val path = reportPath
                val full = startFull
                key(reopenSeq, log, path) {
                    NeonDragSheet(
                        receipt=true,
                        startFull=full,
                        onDismiss={
                            dismissing = true
                            finish()
                        }
                    ) { close,_ ->
                        if(log!=null) LogViewer(log,close) else Receipt(repo,path,close)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        syncFromIntent(intent, isNew = true)
    }
    companion object {
        const val EXTRA_REPORT_PATH="report_path"
        const val EXTRA_START_FULL="start_full"
        const val EXTRA_LOG_PATH="log_path"
    }
}

private fun tail(file: File?, n: Int): String = runCatching {
    val rows=ArrayDeque<String>()
    file?.useLines { lines -> lines.forEach { if(rows.size==n) rows.removeFirst();rows.addLast(it) } }
    rows.joinToString("\n")
}.getOrDefault("")

@Composable
private fun ColumnScope.LogViewer(path: String, close: ()->Unit) {
    val text=remember(path) { tail(FileRouter.local(path),2000).ifBlank { "暂无日志" } }
    val scroll=rememberScrollState()
    var wrap by remember { mutableStateOf(true) }
    var top by remember { mutableStateOf(false) }
    LaunchedEffect(top) { scroll.scrollTo(if(top) 0 else scroll.maxValue) }
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text("日志",color=T.Text1,modifier=Modifier.weight(1f))
        TextButton(onClick={wrap=!wrap}) { Text(if(wrap)"✓ 换行" else "换行") }
        TextButton(onClick={top=!top}) { Text(if(top)"到末尾" else "回到顶部") }
        CopyButton(text,markdown=false)
        IconButton(onClick=close) { Icon(Icons.Rounded.Close,"关闭",tint=T.Text2) }
    }
    SelectionContainer(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
        Text(text,Modifier.then(if(wrap)Modifier else Modifier.horizontalScroll(rememberScrollState())).padding(14.dp),
            color=T.Text1,fontFamily=FontFamily.Monospace,fontSize=12.sp,lineHeight=18.sp)
    }
}

@Composable
private fun ColumnScope.Receipt(repo: NeonRepository, requested: String?, close: ()->Unit) {
    val context=LocalContext.current
    val state=remember { repo.loadState() }
    val report=remember(requested) {
        val path=requested?.takeIf { it.isNotBlank() } ?: state.latestReport
        if(FileRouter.local(path)!=null && path.endsWith(".md")) repo.readFullReport(path) else null
    }
    val latest=report==null || report.filePath==state.latestReport
    val model=report?.modelOption ?: ModelOption.fromCliModel(state.modelId)
    val effort=report?.effortOption ?: EffortOption.fromId(state.effort)
    val raw=report?.content.orEmpty()
    val body=raw.substringAfter("> 执行模型：","").substringAfter('\n',"").trim().ifEmpty { raw }
    val summary=if(latest) state.latestSummary.ifBlank { state.task } else report?.summary.orEmpty()
    val failed=latest && state.status=="error" || logError.containsMatchIn(body)
    val log=if(latest) state.latestLog else Regex("""/sdcard/[^)\s]+\.log""").find(body)?.value.orEmpty()
    val accent=if(failed) T.StateErr else model.accent
    var question by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(model.badgeLabel(effort),Modifier.weight(1f),color=accent,fontWeight=FontWeight.Bold,fontSize=15.sp,maxLines=1)
        IconButton(onClick={
            context.startActivity(Intent(context,MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE,MainActivity.ROUTE_REPORTS))
            close()
        }) { Icon(Icons.Rounded.Description,"报告匣",tint=T.Text2) }
        CopyButton(raw.ifBlank { summary })
        IconButton(onClick=close) { Icon(Icons.Rounded.Close,"关闭",tint=T.Text2) }
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(accent.copy(.09f))
            .border(1.dp,accent.copy(if(failed).45f else .25f),RoundedCornerShape(16.dp)).padding(14.dp)) {
            Text(if(failed)"执行异常" else if(state.status=="running" && latest) StageLabels.long(state.stage) else "核心回执摘要",
                color=accent,fontSize=12.sp,fontWeight=FontWeight.Bold)
            SelectionContainer { Text(summary.ifEmpty { "暂无回执" },color=T.Text1,fontSize=16.sp,lineHeight=24.sp) }
        }
        if(failed) {
            val details=remember(log) {
                val lines=tail(FileRouter.local(log),80).ifBlank { state.errorDetail.ifBlank { body } }
                val duration=((state.updatedAt-state.startedAt)/1000).coerceAtLeast(0)
                listOf("[NeonButler 错误详情]","任务："+(report?.title ?: state.task),
                    "模型："+model.badgeLabel(effort)+"（"+model.resolveCliModel(effort)+"）",
                    "时间："+DateFormat.format("yyyy-MM-dd HH:mm:ss",report?.modifiedAt ?: state.updatedAt)+
                        if(latest) "  耗时：%02d:%02d".format(duration/60,duration%60)+"  退出码："+(state.exitCode ?: "未知") else "",
                    "错误摘要："+(lines.lines().firstOrNull { logError.containsMatchIn(it) } ?: summary),
                    "—— 日志末尾 80 行 ——",lines,"日志文件："+log).joinToString("\n")
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                CopyButton(details,"一键复制错误详情",false,true)
                if(log.isNotEmpty()) TextButton(onClick={FileRouter.open(context,log)}) { Text("查看完整运行日志",fontSize=12.sp) }
            }
        }
        if(log.isNotEmpty() && !failed) Text("↗ 查看完整运行日志",Modifier.clickable { FileRouter.open(context,log) },color=T.AccentNeon,fontSize=12.sp)
        MarkdownReportView(body)
        Spacer(Modifier.height(10.dp))
    }
    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
        OutlinedTextField(question,{question=it},Modifier.weight(1f),placeholder={Text("继续追问…")},maxLines=3,shape=RoundedCornerShape(18.dp))
        TextButton(enabled=question.isNotBlank(),onClick={
            if(repo.dispatchTask("承接："+report?.title.orEmpty()+"\n上次结论："+summary+"\n追问："+question,repo.getDefaultModel(),repo.getDefaultEffort())) close()
        }) { Text("发送") }
    }
}
