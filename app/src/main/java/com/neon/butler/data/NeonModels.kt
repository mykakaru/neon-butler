package com.neon.butler.data

import androidx.compose.ui.graphics.Color
import com.neon.butler.ui.theme.NeonTokens
import kotlinx.serialization.Serializable

enum class EffortOption(val id: String, val shortLabel: String, val tinyTag: String) {
    LOW("low","Low","L"), MEDIUM("medium","Medium","M"), HIGH("high","High","H"),
    EXTRA("xhigh","Extra","E"), MAX("max","Max","X");

    val pillLabel get() = shortLabel
    companion object {
        val DEFAULT = LOW
        fun fromId(id: String?) = when(id?.lowercase()) {
            "med","medium","m" -> MEDIUM
            "high","h" -> HIGH
            "xhigh","extra","e" -> EXTRA
            "max","x" -> MAX
            else -> LOW
        }
        fun fromCliModel(cli: String?) = fromId(cli?.substringAfterLast('-'))
    }
}

enum class ModelOption(val id: String, val baseCliModel: String, val label: String,
    val shortTag: String, val accent: Color, private val levels: Int) {
    HYDROGEN("hydrogen","gemini-4-hydrogen","氢喵","氢", NeonTokens.AccentH,4),
    NEON("neon","gemini-4-neon","氖喵","氖",NeonTokens.AccentNeon,4),
    CARBON("carbon","gemini-4-carbon","碳喵","碳",NeonTokens.AccentC,3),
    OPUS("opus","claude-opus-5-5","Opus","O",NeonTokens.AccentOpus,3),
    ASTRA("astra","gpt-6.3-astra","6.3Astra","A",NeonTokens.AccentAstra,5),
    SOL("sol","gpt-6.2-sol","6.2Sol","S",NeonTokens.AccentSol,5);

    val efforts = EffortOption.entries.take(levels)
    val pillLabel get() = label
    val cliModel: String
        get() = resolveCliModel(EffortOption.DEFAULT)

    fun clampEffort(effort: EffortOption): EffortOption =
        minOf(effort, efforts.last())

    fun resolveCliModel(effort: EffortOption): String {
        val clamped = clampEffort(effort)
        return if (levels == 5) baseCliModel else "$baseCliModel-${clamped.id}"
    }

    fun badgeLabel(effort: EffortOption): String {
        val clamped = clampEffort(effort)
        return "$label · ${clamped.shortLabel}"
    }

    fun compactLabel(effort: EffortOption): String {
        val clamped = clampEffort(effort)
        return "$shortTag ${clamped.shortLabel}"
    }

    fun islandTag(effort: EffortOption): String {
        val clamped = clampEffort(effort)
        return "$shortTag·${clamped.tinyTag}"
    }

    companion object {
        val DEFAULT = HYDROGEN

        fun fromId(id: String?): ModelOption =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: fromCliModel(id)

        fun fromCliModel(cli: String?): ModelOption = when {
            cli == null -> DEFAULT
            cli.contains("astra", true) -> ASTRA
            cli.contains("sol", true) -> SOL
            cli.contains("neon", ignoreCase = true) || cli.contains("氖") -> NEON
            cli.contains("carbon", ignoreCase = true) || cli.contains("碳") -> CARBON
            cli.contains("opus", ignoreCase = true) -> OPUS
            cli.contains("hydrogen", ignoreCase = true) || cli.contains("氢") -> HYDROGEN
            else -> DEFAULT
        }
    }
}

@Serializable
data class PresetCard(
    val id: String,
    val emoji: String,
    val title: String,
    val modelId: String = "hydrogen",
    val effortId: String = "low",
    val template: String,
    val directSend: Boolean = false
)

@Serializable
data class NeonState(
    val status: String = "idle", // idle | running | done | error
    val model: String = "氢喵",
    val modelId: String = "gemini-4-hydrogen-low",
    val effort: String = "low",
    val task: String = "",
    val startedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val jobId: String = "",
    val stage: String = "",
    val stageAt: Long = 0L,
    val heartbeatAt: Long = 0L,
    val latestLog: String = "",
    val errorDetail: String = "",
    val exitCode: Int? = null,
    val pid: Int = 0,
    val latestReport: String = "",
    val latestSummary: String = "",
    val latestReceipt: String = "",
    val unread: Boolean = false
)

@Serializable
data class HealthJson(
    val gptOk: Boolean = true,
    val agyOk: Boolean = true,
    val vscreenOk: Boolean = true,
    val checkedAt: Long = 0L
)

data class HealthState(
    val checkedAt: Long = 0L,
    val gptOk: Boolean = true,
    val agyOk: Boolean = true,
    val vscreenOk: Boolean = true
)

data class ReportItem(
    val filePath: String,
    val fileName: String,
    val title: String,
    val summary: String,
    val receiptExcerpt: String = "",
    val modelLabel: String,
    val modelOption: ModelOption,
    val effortOption: EffortOption = EffortOption.DEFAULT,
    val modifiedAt: Long,
    val isUnread: Boolean,
    val content: String = ""
)

data class BackupItem(
    val filePath: String,
    val fileName: String,
    val timestampLabel: String,
    val sizeBytes: Long
)
