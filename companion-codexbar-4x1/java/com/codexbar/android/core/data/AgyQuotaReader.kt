package com.codexbar.android.core.data

import android.content.Context
import android.content.Intent
import com.codexbar.android.core.domain.model.AiService
import com.codexbar.android.core.domain.model.AppError
import com.codexbar.android.core.domain.model.QuotaInfo
import com.codexbar.android.core.domain.model.Result
import com.codexbar.android.core.domain.model.UsageWindow
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.time.Instant
import javax.inject.Inject

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Singleton

@Singleton
class AgyQuotaReader @Inject constructor(@ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private var snapshot = ""
    private var collected = 0L
    private var lastAttempt = -15000L

    suspend fun read(service: AiService): Result<QuotaInfo, AppError> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = File("/sdcard/Download/NeonReports/.agy_quota.json")
            // Shared storage can preserve yesterday's mtime across a rename.
            fun fresh(): Boolean {
                if (System.currentTimeMillis() - collected in 0..14999L) return true
                return runCatching {
                    val raw = file.readText()
                    val root = json.parseToJsonElement(raw) as JsonObject
                    val stamp = root["collectedAt"]?.jsonPrimitive?.longOrNull ?: file.lastModified()
                    if (System.currentTimeMillis() - stamp !in 0..14999L) return false
                    snapshot = raw
                    collected = stamp
                    true
                }.getOrDefault(false)
            }
            val now = android.os.SystemClock.elapsedRealtime()
            if (!fresh() && now - lastAttempt >= 15000L) {
                lastAttempt = now
                val request = Intent("com.termux.RUN_COMMAND").apply {
                    setClassName("com.termux", "com.termux.app.RunCommandService")
                    putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/home/neon-agent/dump_agy_quota.sh")
                    putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                }
                if (runCatching { context.startService(request) }.getOrNull() != null) {
                    while (!fresh() && android.os.SystemClock.elapsedRealtime() - now < 12000L) delay(250)
                }
            }
            if (!fresh()) return@withLock Result.Failure(AppError.NetworkError("Termux quota unavailable"))
            val parsed = runCatching { parseAgyUsageJson(snapshot, service) }.getOrNull()
            if (parsed == null) Result.Failure(AppError.ParseError("Missing agy quota group"))
            else Result.Success(parsed)
        }
    }

    private fun parseAgyUsageJson(raw: String, service: AiService): QuotaInfo? {
        val root = json.parseToJsonElement(raw)
        val windows = mutableListOf<UsageWindow>()
        var tier: String? = null

        if (root is JsonObject) {
            tier = root["tier"]?.jsonPrimitive?.content
                ?: root["plan"]?.jsonPrimitive?.content
                ?: root["subscriptionTier"]?.jsonPrimitive?.content
                ?: root["subscription"]?.let { sub ->
                    (sub as? JsonObject)?.get("tier")?.jsonPrimitive?.content
                        ?: (sub as? JsonPrimitive)?.content
                }
                ?: "Ultra"

            // Case 0: Official agy 1.5.x `command.data.groups` schema — select by group name
            val groups = (root["command"] as? JsonObject)
                ?.get("data")?.let { it as? JsonObject }
                ?.get("groups") as? JsonArray
            if (groups != null) {
                val group = groups
                    .mapNotNull { it as? JsonObject }
                    .firstOrNull { grp ->
                        val gname = grp["name"]?.jsonPrimitive?.content.orEmpty()
                        gname.equals(if (service == AiService.CLAUDE) "Claude and GPT models" else "Gemini Models", true)
                    } ?: return null
                val buckets = group.get("buckets") as? JsonArray
                if (buckets != null) {
                    collectModelEntries(buckets, windows)
                }
            }

            if (groups != null && windows.isEmpty()) return null
            if (service == AiService.CLAUDE && groups == null) return null
            // Case 1: Explicit windows array (normalized or custom format)
            if (windows.isEmpty()) {
                (root["windows"] as? JsonArray)?.let { arr ->
                    arr.forEach { el ->
                        parseWindowObject(el as? JsonObject)?.let { windows.add(it) }
                    }
                }
            }

            // Case 2: Model/bucket list (e.g., models / buckets / quotas / modelQuotas / rateLimits)
            val listKeys = listOf("models", "buckets", "quotas", "modelQuotas", "model_quotas", "rateLimits", "rate_limits", "limits")
            if (windows.isEmpty()) {
                for (key in listKeys) {
                    val elem = root[key] ?: continue
                    when (elem) {
                        is JsonArray -> collectModelEntries(elem, windows)
                        is JsonObject -> collectModelMap(elem, windows)
                        else -> Unit
                    }
                    if (windows.isNotEmpty()) break
                }
            }

            // Case 3: Nested userStatus / cascadeModelConfigData / clientModelConfigs
            if (windows.isEmpty()) {
                val collected = mutableListOf<UsageWindow>()
                scanRecursive(root, collected)
                windows.addAll(deduplicateWindows(collected))
            }
        } else if (root is JsonArray && service == AiService.GEMINI) {
            collectModelEntries(root, windows)
        }

        if (windows.isEmpty()) return null
        return QuotaInfo(
            service = service,
            windows = windows,
            extraUsage = null,
            tier = if (service == AiService.CLAUDE) "Agy Ultra" else tier ?: "Ultra",
            fetchedAt = Instant.now()
        )
    }

    private fun collectModelEntries(array: JsonArray, out: MutableList<UsageWindow>) {
        val rawWindows = mutableListOf<UsageWindow>()
        for (item in array) {
            val obj = item as? JsonObject ?: continue
            parseWindowObject(obj)?.let { rawWindows.add(it) }
        }
        out.addAll(deduplicateWindows(rawWindows))
    }

    private fun collectModelMap(mapObj: JsonObject, out: MutableList<UsageWindow>) {
        val rawWindows = mutableListOf<UsageWindow>()
        for ((k, v) in mapObj) {
            val obj = v as? JsonObject ?: continue
            parseWindowObject(obj, fallbackLabel = k)?.let { rawWindows.add(it) }
        }
        out.addAll(deduplicateWindows(rawWindows))
    }

    private fun parseWindowObject(obj: JsonObject?, fallbackLabel: String? = null): UsageWindow? {
        if (obj == null) return null
        val quotaInfo = obj["quotaInfo"] as? JsonObject
        val target = quotaInfo ?: obj

        val remainingFraction = extractFraction(target, listOf("remainingFraction", "remaining_fraction"))
            ?: extractPercent(target, listOf("remainingPercent", "remaining_percent", "remainingPercentage", "remaining"))?.div(100.0)
        val usedFraction = extractFraction(target, listOf("usedFraction", "used_fraction", "utilization"))
            ?: extractPercent(target, listOf("usedPercent", "used_percent", "usedPercentage"))?.div(100.0)

        val utilization = when {
            remainingFraction != null -> (1.0 - remainingFraction).coerceIn(0.0, 1.0)
            usedFraction != null -> usedFraction.coerceIn(0.0, 1.0)
            else -> return null
        }

        val resetRaw = target["resetTime"]?.jsonPrimitive?.content
            ?: target["reset_time"]?.jsonPrimitive?.content
            ?: target["resetsAt"]?.jsonPrimitive?.content
            ?: target["resets_at"]?.jsonPrimitive?.content
            ?: target["resetAt"]?.jsonPrimitive?.content
            ?: obj["resetTime"]?.jsonPrimitive?.content
        val resetsAt = parseFlexibleInstant(resetRaw)

        val rawLabel = obj["id"]?.jsonPrimitive?.content?.takeIf { it.startsWith("3p-") }
            ?: obj["label"]?.jsonPrimitive?.content
            ?: obj["window"]?.jsonPrimitive?.content
            ?: obj["model"]?.jsonPrimitive?.content
            ?: obj["modelId"]?.jsonPrimitive?.content
            ?: obj["model_id"]?.jsonPrimitive?.content
            ?: obj["displayName"]?.jsonPrimitive?.content
            ?: obj["name"]?.jsonPrimitive?.content
            ?: fallbackLabel
            ?: "5h"

        return UsageWindow(
            label = normalizeWindowLabel(rawLabel, resetsAt),
            utilization = utilization,
            resetsAt = resetsAt
        )
    }

    private fun scanRecursive(el: JsonElement, out: MutableList<UsageWindow>, keyHint: String? = null) {
        when (el) {
            is JsonObject -> {
                parseWindowObject(el, fallbackLabel = keyHint)?.let {
                    out.add(it)
                    return
                }
                for ((k, v) in el) {
                    scanRecursive(v, out, keyHint = k)
                }
            }
            is JsonArray -> {
                el.forEach { scanRecursive(it, out, keyHint = keyHint) }
            }
            else -> Unit
        }
    }

    private fun deduplicateWindows(list: List<UsageWindow>): List<UsageWindow> {
        if (list.isEmpty()) return emptyList()
        return list.groupBy { it.label }.map { (label, group) ->
            val worst = group.maxBy { it.utilization }
            val earliestReset = group.mapNotNull { it.resetsAt }.minOrNull()
            UsageWindow(label = label, utilization = worst.utilization, resetsAt = earliestReset ?: worst.resetsAt)
        }.sortedByDescending { it.utilization }
    }

    private fun normalizeWindowLabel(raw: String, resetsAt: Instant?): String {
        val low = raw.lowercase()
        return when {
            low.contains("5h") || low.contains("5-hour") || low.contains("session") -> "5-Hour"
            low.contains("7d") || low.contains("7-day") || low.contains("week") -> "7-Day"
            low.contains("day") || low.contains("24h") -> "Daily"
            low.contains("flash") || low.contains("hydrogen") -> "Flash"
            low.contains("neon") || low.contains("pro") || low.contains("carbon") -> "5-Hour"
            resetsAt != null -> {
                val hours = java.time.Duration.between(Instant.now(), resetsAt).toHours()
                when {
                    hours > 30 -> "7-Day"
                    hours > 8 -> "Daily"
                    else -> "5-Hour"
                }
            }
            else -> raw.take(12)
        }
    }

    private fun extractFraction(obj: JsonObject, keys: List<String>): Double? {
        for (k in keys) {
            val v = obj[k]?.jsonPrimitive?.doubleOrNull ?: continue
            return if (v > 1.0) v / 100.0 else v
        }
        return null
    }

    private fun extractPercent(obj: JsonObject, keys: List<String>): Double? {
        for (k in keys) {
            val v = obj[k]?.jsonPrimitive?.doubleOrNull ?: continue
            return if (v in 0.0..1.0 && k.contains("fraction", ignoreCase = true)) v * 100.0 else v
        }
        return null
    }

    private fun parseFlexibleInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        raw.toLongOrNull()?.let { num ->
            return if (num > 1_000_000_000_000L) Instant.ofEpochMilli(num) else Instant.ofEpochSecond(num)
        }
        return runCatching { Instant.parse(raw) }.getOrNull()
    }

}
