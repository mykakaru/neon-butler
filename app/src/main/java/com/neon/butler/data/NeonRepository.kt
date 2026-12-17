package com.neon.butler.data

import android.content.Context
import android.content.Intent
import android.util.Log
import com.neon.butler.service.NeonTaskMonitorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class NeonRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val prefs by lazy {
        context.getSharedPreferences("neon_butler_prefs", Context.MODE_PRIVATE)
    }

    private val rootDir = File("/sdcard/Download/NeonReports")
    private val configDir = File(rootDir, "config")
    private val backupsDir = File(configDir, "backups")
    private val voiceDir = File(rootDir, "voice")
    private val jobsDir = File(rootDir, ".jobs")
    private val presetsFile = File(configDir, "presets.json")
    private val stateFile = File(rootDir, ".neon_state.json")
    private val healthFile = File(rootDir, ".health.json")
    private val rulesFile = File(configDir, "AGENTS.md")

    private fun ensureDirs() {
        runCatching {
            rootDir.mkdirs()
            configDir.mkdirs()
            backupsDir.mkdirs()
            voiceDir.mkdirs()
            jobsDir.mkdirs()
        }
    }

    fun getDefaultModel() = ModelOption.fromId(prefs.getString("model", null))

    fun getDefaultEffort() = EffortOption.fromId(prefs.getString("desiredEffort", null))

    fun rememberSelection(model: ModelOption, desired: EffortOption) {
        prefs.edit().putString("model", model.id).putString("desiredEffort", desired.id).apply()
    }

    fun getVoiceOutputFile(): File {
        ensureDirs()
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(voiceDir, "voice_$ts.m4a")
    }

    fun loadPresets(): List<PresetCard> {
        ensureDirs()
        if (!presetsFile.exists() || presetsFile.length() < 4) {
            val defaults = defaultPresets()
            savePresets(defaults)
            return defaults
        }
        return try {
            val parsed = json.decodeFromString<List<PresetCard>>(presetsFile.readText(Charsets.UTF_8))
            if (parsed.isEmpty()) defaultPresets() else parsed
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse presets.json: ${e.message}")
            defaultPresets()
        }
    }

    fun savePresets(presets: List<PresetCard>) {
        ensureDirs()
        runCatching {
            presetsFile.writeText(json.encodeToString(presets), Charsets.UTF_8)
        }
    }

    fun loadState(): NeonState {
        if (!stateFile.exists()) return deriveStateFromReports()
        return try {
            val raw = stateFile.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) deriveStateFromReports() else {
                val st = json.decodeFromString<NeonState>(raw)
                val guarded = st
                // Backfill latestReceipt from report if absent in older state JSON
                if (guarded.latestReceipt.isBlank() && guarded.latestReport.isNotBlank()) {
                    val f = File(guarded.latestReport)
                    if (f.exists()) {
                        val parsed = parseReportHeader(f)
                        guarded.copy(
                            latestReceipt = parsed.receiptExcerpt.ifBlank { guarded.latestSummary }
                        )
                    } else {
                        guarded
                    }
                } else {
                    guarded
                }
            }
        } catch (_: Exception) {
            deriveStateFromReports()
        }
    }

    private fun deriveStateFromReports(): NeonState {
        val reports = listReports(limit = 1)
        val latest = reports.firstOrNull()
        return if (latest != null) {
            NeonState(
                status = "done",
                model = latest.modelOption.label,
                modelId = latest.modelOption.resolveCliModel(latest.effortOption),
                effort = latest.effortOption.id,
                updatedAt = latest.modifiedAt,
                latestReport = latest.filePath,
                latestSummary = latest.summary.ifBlank { latest.title },
                latestReceipt = latest.receiptExcerpt.ifBlank { latest.summary.ifBlank { latest.title } },
                unread = latest.isUnread
            )
        } else {
            NeonState()
        }
    }

    fun saveState(state: NeonState) {
        ensureDirs()
        runCatching {
            val tmp = File(rootDir, ".state."+UUID.randomUUID()+".tmp")
            tmp.writeText(json.encodeToString(state), Charsets.UTF_8)
            android.system.Os.rename(tmp.absolutePath, stateFile.absolutePath)
        }
    }

    fun ensureMonitoringIfRunning() {
        val state = loadState()
        if (state.status == "running") {
            NeonTaskMonitorService.startMonitoring(context)
        }
    }

    fun markReportRead(filePath: String) {
        val readSet = prefs.getStringSet(KEY_READ_REPORTS, emptySet())?.toMutableSet() ?: mutableSetOf()
        readSet.add(filePath)
        prefs.edit().putStringSet(KEY_READ_REPORTS, readSet).apply()

        val state = loadState()
        if (state.latestReport == filePath && state.unread) {
            saveState(state.copy(unread = false))
            notifyWidgetRefresh()
        }
    }

    private fun isReportRead(filePath: String): Boolean {
        val readSet = prefs.getStringSet(KEY_READ_REPORTS, emptySet()) ?: emptySet()
        return filePath in readSet
    }

    fun listReports(limit: Int = 100): List<ReportItem> {
        ensureDirs()
        val files = rootDir.listFiles { f ->
            f.isFile && f.name.endsWith(".md", ignoreCase = true) && !f.name.startsWith(".")
        }?.sortedByDescending { it.lastModified() } ?: return emptyList()

        return files.take(limit).map { file ->
            parseReportHeader(file)
        }
    }

    fun readFullReport(filePath: String): ReportItem? {
        val file = File(filePath)
        if (!file.exists()) return null
        val content = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        val item = parseReportHeader(file, fullContent = content)
        markReportRead(filePath)
        return item.copy(content = content, isUnread = false)
    }

    fun deleteReport(filePath: String): Pair<String, String?>? {
        val mdFile = File(filePath)
        if (!mdFile.exists()) return null
        val mdContent = runCatching { mdFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val htmlFile = File(filePath.removeSuffix(".md") + ".html")
        val htmlContent = if (htmlFile.exists()) runCatching { htmlFile.readText(Charsets.UTF_8) }.getOrNull() else null
        mdFile.delete()
        if (htmlFile.exists()) htmlFile.delete()
        return mdContent to htmlContent
    }

    fun restoreReport(filePath: String, mdContent: String, htmlContent: String?) {
        runCatching {
            File(filePath).writeText(mdContent, Charsets.UTF_8)
            if (htmlContent != null) {
                File(filePath.removeSuffix(".md") + ".html").writeText(htmlContent, Charsets.UTF_8)
            }
        }
    }

    fun countOlderThanDays(days: Int = 7): Int {
        val cutoff = System.currentTimeMillis() - days * 24L * 3600L * 1000L
        return rootDir.listFiles { f ->
            f.isFile && f.name.endsWith(".md", ignoreCase = true) && !f.name.startsWith(".") && f.lastModified() < cutoff
        }?.size ?: 0
    }

    fun cleanOlderThanDays(days: Int = 7): Int {
        val cutoff = System.currentTimeMillis() - days * 24L * 3600L * 1000L
        val targets = rootDir.listFiles { f ->
            f.isFile && f.name.endsWith(".md", ignoreCase = true) && !f.name.startsWith(".") && f.lastModified() < cutoff
        } ?: return 0
        var count = 0
        for (f in targets) {
            val html = File(f.absolutePath.removeSuffix(".md") + ".html")
            if (f.delete()) {
                count++
                if (html.exists()) html.delete()
            }
        }
        return count
    }

    private fun parseReportHeader(file: File, fullContent: String? = null): ReportItem {
        val text = fullContent ?: runCatching {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                repeat(45) {
                    val line = reader.readLine() ?: return@repeat
                    sb.append(line).append('\n')
                }
                sb.toString()
            }
        }.getOrDefault("")

        val lines = text.lines()
        var title = file.nameWithoutExtension
        var modelLabel = ModelOption.DEFAULT.label
        var modelOpt = ModelOption.DEFAULT
        var effortOpt = EffortOption.DEFAULT
        var summary = ""
        val receiptLines = mutableListOf<String>()
        var inPromptRequirements = false

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) {
                inPromptRequirements = false
                continue
            }
            if (line.startsWith("# ")) {
                title = line.removePrefix("# ").removePrefix("任务：").trim()
                continue
            }
            if (line.startsWith("> 执行模型：") || line.startsWith("> 模型：")) {
                val inner = line.substringAfter("：").trim()
                val cliMatch = Regex("""`([^`]+)`""").find(inner)?.groupValues?.getOrNull(1)
                modelOpt = ModelOption.fromCliModel(cliMatch ?: inner)
                effortOpt = EffortOption.fromId(line.substringAfterLast("·", "").trim().ifEmpty { (cliMatch ?: inner).substringAfterLast('-') })
                modelLabel = modelOpt.badgeLabel(effortOpt)
                continue
            }
            if (line == "要求：" || line == "要求:" || line.startsWith("要求：")) {
                inPromptRequirements = true
                continue
            }
            if (inPromptRequirements && Regex("""^\d+\.\s+""").containsMatchIn(line)) {
                continue
            }
            if (line.startsWith("正在") || line.startsWith("#") || line.startsWith("---") || line.startsWith(">") || line.startsWith("|")) {
                continue
            }
            val cleaned = line
                .replace(Regex("""\[([^\]]+)\]\([^)]+\)"""), "$1")
                .replace(Regex("""(?:https?|androidamap|taobao|openapp\.jdmobile|pinduoduo)://\S+"""), "")
                .replace(Regex("""^[-*•]\s+"""), "• ")
                .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                .replace(Regex("""`([^`]+)`"""), "$1")
                .trim()
            if (cleaned.length >= 4) {
                if (summary.isEmpty()) {
                    summary = cleaned.removePrefix("• ").trim().take(80)
                }
                if (receiptLines.size < 30) {
                    receiptLines.add(cleaned)
                }
            }
        }
        if (summary.isEmpty()) summary = title
        val receiptExcerpt = receiptLines.joinToString("\n").take(1500).ifBlank { summary }

        val unread = !isReportRead(file.absolutePath) &&
            (System.currentTimeMillis() - file.lastModified() < 24 * 3600_000L)

        return ReportItem(
            filePath = file.absolutePath,
            fileName = file.name,
            title = title,
            summary = summary,
            receiptExcerpt = receiptExcerpt,
            modelLabel = modelLabel,
            modelOption = modelOpt,
            effortOption = effortOpt,
            modifiedAt = file.lastModified(),
            isUnread = unread,
            content = fullContent ?: ""
        )
    }

    /**
     * Load untruncated, cleanly formatted lines for the scrollable 4x2 Right Receipt Window.
     * Reads directly from latestReport on disk when present so nothing gets chopped at 140 chars.
     */
    fun loadScrollableReceiptLines(state: NeonState): List<String> {
        val reportFile = if (state.latestReport.isNotBlank()) File(state.latestReport) else null
        val rawSource = if (reportFile != null && reportFile.exists()) {
            runCatching { reportFile.readText(Charsets.UTF_8) }.getOrDefault("")
        } else {
            state.latestReceipt.ifBlank { state.latestSummary }
        }

        if (rawSource.isBlank()) return emptyList()

        val result = mutableListOf<String>()
        var inCodeFence = false
        var inPromptRequirements = false

        for (raw in rawSource.lines()) {
            val line = raw.trim()
            if (line.startsWith("```")) {
                inCodeFence = !inCodeFence
                continue
            }
            if (inCodeFence) continue
            if (line.isEmpty()) {
                inPromptRequirements = false
                continue
            }
            if (line.startsWith("# 任务：") || line.startsWith("> 执行模型：") || line.startsWith("> 模型：")) {
                continue
            }
            if (line == "---" || line == "***") continue
            if (line == "要求：" || line == "要求:" || line.startsWith("要求：")) {
                inPromptRequirements = true
                continue
            }
            if (inPromptRequirements && Regex("""^\d+\.\s+""").containsMatchIn(line)) {
                continue
            }
            if (line.startsWith("|")) {
                val cells = line.trim('|').split('|').map { it.trim() }.filter { it.isNotEmpty() }
                if (cells.isEmpty() || cells.all { Regex("""^:?-+:?$""").matches(it) }) continue
                val rowText = cells.joinToString(" · ")
                    .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                    .replace(Regex("""`([^`]+)`"""), "$1")
                    .trim()
                if (rowText.isNotEmpty() && result.size < 45) {
                    result.add("▪ $rowText")
                }
                continue
            }
            val isHeading = line.startsWith("## ") || line.startsWith("### ") || line.startsWith("# ")
            val cleaned = line
                .replace(Regex("""^#{1,4}\s+"""), "")
                .replace(Regex("""\[([^\]]+)\]\([^)]+\)"""), "$1")
                .replace(Regex("""(?:https?|androidamap|taobao|openapp\.jdmobile|pinduoduo)://\S+"""), "")
                .replace(Regex("""^>\s*"""), "")
                .replace(Regex("""^[-*•]\s+"""), "• ")
                .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                .replace(Regex("""`([^`]+)`"""), "$1")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            if (cleaned.isNotEmpty() && !cleaned.startsWith("正在")) {
                if (result.size < 45) {
                    result.add(if (isHeading) "▸ $cleaned" else cleaned)
                }
            }
        }
        return result
    }

    fun dispatchTask(
        prompt: String,
        model: ModelOption = ModelOption.DEFAULT,
        effort: EffortOption = EffortOption.DEFAULT,
        audioPath: String? = null
    ): Boolean {
        ensureDirs()
        val clampedEffort = model.clampEffort(effort)
        val resolvedCliModel = model.resolveCliModel(clampedEffort)

        val jobId = "job_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val promptFile = File(jobsDir, "$jobId.txt")
        runCatching { promptFile.writeText(prompt, Charsets.UTF_8) }

        val shortTask = prompt.replace("\n", " ").trim().ifBlank {
            if (audioPath != null) "语音指令" else "新任务"
        }.take(90)

        val now = System.currentTimeMillis()
        val cur = loadState()
        saveState(
            cur.copy(
                status = "running", jobId = jobId, stage = "connect", heartbeatAt = 0L, stageAt = now,
                latestLog = "", errorDetail = "", exitCode = null, latestReport = "",
                latestSummary = "", latestReceipt = "", unread = false,
                model = model.label,
                modelId = resolvedCliModel,
                effort = clampedEffort.id,
                task = shortTask,
                startedAt = now,
                updatedAt = now
            )
        )
        notifyWidgetRefresh()
        // Immediately launch ForegroundService watcher for live 2s widget ticks + Punch-Hole Island!
        NeonTaskMonitorService.startMonitoring(context)

        val args = mutableListOf(
            "/data/data/com.termux/files/home/neon-agent/neon_runner.py",
            "--model", resolvedCliModel,
            "--effort", clampedEffort.id,
            "--prompt-file", promptFile.absolutePath
        )
        if (!audioPath.isNullOrBlank()) {
            args.add("--audio")
            args.add(audioPath)
        }

        return runTermuxCommand(
            executablePath = "/data/data/com.termux/files/usr/bin/python3",
            arguments = args.toTypedArray(),
            background = true
        ).also { if (it) rememberSelection(model, effort) }
    }

    fun stopCurrentTask(): Boolean {
        val cur = loadState()
        saveState(cur.copy(status = "idle", task = "", startedAt = 0L, updatedAt = System.currentTimeMillis()))
        notifyWidgetRefresh()
        NeonTaskMonitorService.stopMonitoring(context)
        return runTermuxCommand(
            executablePath = "/data/data/com.termux/files/home/neon-agent/stop_neon.sh",
            arguments = emptyArray(),
            background = true
        )
    }

    fun loadRules(): String {
        ensureDirs()
        if (!rulesFile.exists()) {
            runTermuxCommand(
                executablePath = "/data/data/com.termux/files/home/neon-agent/sync_rules.sh",
                arguments = arrayOf("pull"),
                background = true
            )
            return ""
        }
        return runCatching { rulesFile.readText(Charsets.UTF_8) }.getOrDefault("")
    }

    fun saveAndSyncRules(content: String): Boolean {
        ensureDirs()
        return try {
            if (rulesFile.exists() && rulesFile.length() > 0) {
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val bak = File(backupsDir, "AGENTS_$ts.md")
                bak.writeText(rulesFile.readText(Charsets.UTF_8), Charsets.UTF_8)
            }
            rulesFile.writeText(content, Charsets.UTF_8)
            runTermuxCommand(
                executablePath = "/data/data/com.termux/files/home/neon-agent/sync_rules.sh",
                arguments = arrayOf("push"),
                background = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save rules: ${e.message}")
            false
        }
    }

    fun listRuleBackups(): List<BackupItem> {
        ensureDirs()
        val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())
        return backupsDir.listFiles { f -> f.isFile && f.name.endsWith(".md") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                BackupItem(
                    filePath = f.absolutePath,
                    fileName = f.name,
                    timestampLabel = fmt.format(Date(f.lastModified())),
                    sizeBytes = f.length()
                )
            } ?: emptyList()
    }

    fun readBackup(filePath: String): String? {
        return runCatching { File(filePath).readText(Charsets.UTF_8) }.getOrNull()
    }

    private var lastHealthRequest = 0L
    suspend fun checkHealth(): HealthState = withContext(Dispatchers.IO) {
        val vscreenUp = try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", 18765), 600)
                true
            }
        } catch (_: Exception) {
            false
        }

        var agyOk = true
        var health = HealthJson()
        if (healthFile.exists()) {
            runCatching {
                val h = json.decodeFromString<HealthJson>(healthFile.readText(Charsets.UTF_8))
                agyOk = h.agyOk
                health = h
            }
        }
        val now = System.currentTimeMillis()
        if (now - health.checkedAt > 5 * 60_000L && now-lastHealthRequest > 30_000L) {
            lastHealthRequest = now
            runTermuxCommand(
                executablePath = "/data/data/com.termux/files/home/neon-agent/check_health.sh",
                arguments = emptyArray(),
                background = true
            )
        }
        HealthState(checkedAt = health.checkedAt, gptOk = health.gptOk, agyOk = agyOk, vscreenOk = vscreenUp || health.vscreenOk && now-health.checkedAt < 300_000L)
    }

    fun runTermuxCommand(
        executablePath: String,
        arguments: Array<String>,
        background: Boolean = true
    ): Boolean {
        return try {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", executablePath)
                if (arguments.isNotEmpty()) {
                    putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arguments)
                }
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home/neon-agent")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", background)
            }
            context.startService(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Termux RUN_COMMAND failed: ${e.message}")
            false
        }
    }

    fun notifyWidgetRefresh() {
        val intent = Intent(ACTION_STATE_CHANGED).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(intent)
    }

    companion object {
        private const val TAG = "NeonRepo"
        private const val KEY_READ_REPORTS = "read_reports"
        const val ACTION_STATE_CHANGED = "com.neon.butler.ACTION_STATE_CHANGED"

        fun defaultPresets(): List<PresetCard> = listOf(
            PresetCard(
                id = "route_subway",
                emoji = "🚇",
                title = "地铁车厢与出口",
                modelId = "neon",
                effortId = "medium",
                template = "规划「{输入}」的最佳地铁换乘动线：核实每段行车方向、换乘及下车最近位置（车头/车尾/几号车厢，无实据禁填中段）与最佳出站口，附高德导航链接。",
                directSend = false
            ),
            PresetCard(
                id = "price_compare",
                emoji = "🛒",
                title = "三平台比价",
                modelId = "neon",
                effortId = "medium",
                template = "帮我在淘宝、京东、拼多多联合比价「{输入}」，按同规格折算真实单价并筛掉引流低配款，给出最值推荐。",
                directSend = false
            ),
            PresetCard(
                id = "product_audit",
                emoji = "🔍",
                title = "陌生品类排雷",
                modelId = "carbon",
                effortId = "high",
                template = "我想选购「{输入}」，帮我做深度反营销排雷，列出参数表没写的暗缩水与真实翻车点对比表，收敛到 2~3 个推荐型号。",
                directSend = false
            ),
            PresetCard(
                id = "deal_check",
                emoji = "💰",
                title = "神价格鉴定",
                modelId = "hydrogen",
                effortId = "medium",
                template = "帮我鉴定「{输入}」这个低价是真实叠券/国补价还是翻新引流坑，如果靠谱请拆解一步步领券凑单路径。",
                directSend = false
            )
        )
    }
}
