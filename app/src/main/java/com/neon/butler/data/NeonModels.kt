package com.neon.butler.data

import androidx.compose.ui.graphics.Color
import com.neon.butler.ui.theme.NeonTokens
import kotlinx.serialization.Serializable

enum class EffortOption(
    val id: String,
    val shortLabel: String,
    val pillLabel: String,
    val tinyTag: String
) {
    LOW("low", "Low", "Low · 秒回", "L"),
    MEDIUM("medium", "Med", "Med · 均衡", "M"),
    HIGH("high", "High", "High · 深度", "H"),
    XHIGH("xhigh", "Max", "Max · 满血", "X");

    companion object {
        val DEFAULT = LOW

        fun fromId(id: String?): EffortOption = when (id?.lowercase()) {
            "low", "l" -> LOW
            "medium", "med", "m" -> MEDIUM
            "high", "h" -> HIGH
            "xhigh", "max", "x" -> XHIGH
            else -> DEFAULT
        }

        fun fromCliModel(cli: String?): EffortOption = when {
            cli == null -> DEFAULT
            cli.endsWith("-xhigh", ignoreCase = true) || cli.endsWith("-max", ignoreCase = true) -> XHIGH
            cli.endsWith("-high", ignoreCase = true) -> HIGH
            cli.endsWith("-medium", ignoreCase = true) || cli.endsWith("-med", ignoreCase = true) -> MEDIUM
            cli.endsWith("-low", ignoreCase = true) -> LOW
            else -> DEFAULT
        }
    }
}

enum class ModelOption(
    val id: String,
    val baseCliModel: String,
    val label: String,
    val shortTag: String,
    val pillLabel: String,
    val accent: Color,
    val supportsXHigh: Boolean
) {
    HYDROGEN("hydrogen", "gemini-4-hydrogen", "氢基米", "氢", "氢基米 (默认)", NeonTokens.AccentH, true),
    NEON("neon", "gemini-4-neon", "Neon", "氖", "Neon", NeonTokens.AccentNeon, true),
    CARBON("carbon", "gemini-4-carbon", "碳基米", "碳", "碳基米", NeonTokens.AccentC, false),
    OPUS("opus", "claude-opus-5-5", "Opus", "O", "Opus", NeonTokens.AccentOpus, false);

    val cliModel: String
        get() = resolveCliModel(EffortOption.DEFAULT)

    fun clampEffort(effort: EffortOption): EffortOption =
        if (!supportsXHigh && effort == EffortOption.XHIGH) EffortOption.HIGH else effort

    fun resolveCliModel(effort: EffortOption): String {
        val clamped = clampEffort(effort)
        return "$baseCliModel-${clamped.id}"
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
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DEFAULT

        fun fromCliModel(cli: String?): ModelOption = when {
            cli == null -> DEFAULT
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
    val model: String = "氢基米",
    val modelId: String = "gemini-4-hydrogen-low",
    val effort: String = "low",
    val task: String = "",
    val startedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val pid: Int = 0,
    val latestReport: String = "",
    val latestSummary: String = "",
    val latestReceipt: String = "",
    val unread: Boolean = false
)

@Serializable
data class HealthJson(
    val agyOk: Boolean = true,
    val vscreenOk: Boolean = true,
    val checkedAt: Long = 0L
)

data class HealthState(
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
