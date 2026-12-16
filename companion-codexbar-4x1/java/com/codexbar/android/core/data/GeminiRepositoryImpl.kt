package com.codexbar.android.core.data

import android.content.Context
import android.content.Intent
import android.util.Log
import com.codexbar.android.core.domain.model.AiService
import com.codexbar.android.core.domain.model.AppError
import com.codexbar.android.core.domain.model.Credential
import com.codexbar.android.core.domain.model.QuotaInfo
import com.codexbar.android.core.domain.model.Result
import com.codexbar.android.core.domain.model.UsageWindow
import com.codexbar.android.core.domain.repository.QuotaRepository
import com.codexbar.android.core.network.gemini.GeminiApiService
import com.codexbar.android.core.network.gemini.GeminiDto
import com.codexbar.android.core.network.gemini.GeminiTokenRefreshService
import com.codexbar.android.core.security.EncryptedPrefsManager
import com.codexbar.android.core.widget.WidgetPrefsManager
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
import java.io.IOException
import java.time.Instant
import javax.inject.Inject

class GeminiRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiService: GeminiApiService,
    private val tokenRefreshService: GeminiTokenRefreshService,
    private val prefsManager: EncryptedPrefsManager,
    private val widgetPrefsManager: WidgetPrefsManager
) : QuotaRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun fetchQuota(): Result<QuotaInfo, AppError> {
        // Prefer Termux agy bridge so we don't compete with Termux OAuth token rotation
        if (widgetPrefsManager.isGeminiTermuxBridgeEnabled()) {
            val bridgeResult = fetchQuotaViaTermuxBridge()
            if (bridgeResult is Result.Success) {
                return bridgeResult
            }
        }

        val credential = prefsManager.loadCredential(AiService.GEMINI)
            as? Credential.GeminiCredential
            ?: return Result.Failure(AppError.CredentialNotFound(AiService.GEMINI))

        val workingCredential = ensureValidToken(credential)
            ?: return Result.Failure(AppError.AuthError(AiService.GEMINI, isTerminal = true))

        return try {
            val result = fetchQuotaWithToken(workingCredential)
            if (result is Result.Failure && result.error is AppError.AuthError) {
                val refreshed = refreshToken(workingCredential)
                if (refreshed != null) {
                    fetchQuotaWithToken(refreshed)
                } else {
                    Result.Failure(AppError.AuthError(AiService.GEMINI, isTerminal = true))
                }
            } else {
                result
            }
        } catch (e: IOException) {
            Result.Failure(AppError.NetworkError(e.message ?: "Network error", e))
        } catch (e: Exception) {
            Result.Failure(AppError.ParseError("${e::class.simpleName}: ${e.message}", e))
        }
    }

    private suspend fun fetchQuotaViaTermuxBridge(): Result<QuotaInfo, AppError> = withContext(Dispatchers.IO) {
        val quotaFile = File(AGY_QUOTA_PATH)
        val beforeModified = if (quotaFile.exists()) quotaFile.lastModified() else 0L
        val triggeredAt = System.currentTimeMillis()

        // Fire Termux RUN_COMMAND in background
        try {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", DUMP_SCRIPT_PATH)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            }
            context.startService(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Termux RUN_COMMAND startService failed: ${e.message}")
        }

        // Wait up to 10 seconds for a fresh update
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            if (quotaFile.exists() && quotaFile.length() > 2 && quotaFile.lastModified() > maxOf(beforeModified, triggeredAt - 500L)) {
                break
            }
            delay(300L)
        }

        if (!quotaFile.exists() || quotaFile.length() <= 2) {
            return@withContext Result.Failure(AppError.NetworkError("Termux agy quota file not ready"))
        }

        return@withContext try {
            val raw = quotaFile.readText(Charsets.UTF_8).trim()
            val parsed = parseAgyUsageJson(raw)
            if (parsed != null && parsed.windows.isNotEmpty()) {
                Result.Success(parsed)
            } else {
                Result.Failure(AppError.ParseError("Unable to parse agy usage JSON"))
            }
        } catch (e: Exception) {
            Result.Failure(AppError.ParseError("agy quota parse error: ${e.message}", e))
        }
    }

    private fun parseAgyUsageJson(raw: String): QuotaInfo? {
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

            // Case 0: Official agy 1.5.x `command.data.groups` schema — pick Gemini Models group
            val groups = (root["command"] as? JsonObject)
                ?.get("data")?.let { it as? JsonObject }
                ?.get("groups") as? JsonArray
            if (groups != null) {
                val geminiGroup = groups
                    .mapNotNull { it as? JsonObject }
                    .firstOrNull { grp ->
                        val gname = grp["name"]?.jsonPrimitive?.content.orEmpty()
                        gname.contains("Gemini", ignoreCase = true)
                    } ?: groups.firstOrNull() as? JsonObject
                val buckets = geminiGroup?.get("buckets") as? JsonArray
                if (buckets != null) {
                    collectModelEntries(buckets, windows)
                }
            }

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
        } else if (root is JsonArray) {
            collectModelEntries(root, windows)
        }

        if (windows.isEmpty()) return null
        return QuotaInfo(
            service = AiService.GEMINI,
            windows = windows,
            extraUsage = null,
            tier = tier ?: "Ultra",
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

        val rawLabel = obj["label"]?.jsonPrimitive?.content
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
        return parseInstant(raw)
    }

    private suspend fun fetchQuotaWithToken(
        credential: Credential.GeminiCredential
    ): Result<QuotaInfo, AppError> {
        val loadResponse = apiService.loadCodeAssist(
            authorization = "Bearer ${credential.accessToken}",
            body = GeminiDto.LoadCodeAssistRequest()
        )

        if (!loadResponse.isSuccessful) {
            return handleErrorResponse(loadResponse.code())
        }

        val loadBody = loadResponse.body()
            ?: return Result.Failure(AppError.ParseError("Empty loadCodeAssist response"))

        val projectId = extractProjectId(loadBody)
        val tierRaw = loadBody.currentTier?.id
        val tier = mapTier(tierRaw)

        val quotaRequest = GeminiDto.RetrieveUserQuotaRequest(
            project = projectId ?: ""
        )
        val quotaResponse = apiService.retrieveUserQuota(
            authorization = "Bearer ${credential.accessToken}",
            body = quotaRequest
        )

        if (!quotaResponse.isSuccessful) {
            return handleErrorResponse(quotaResponse.code())
        }

        val quotaBody = quotaResponse.body()
            ?: return Result.Failure(AppError.ParseError("Empty quota response"))

        return Result.Success(mapToQuotaInfo(quotaBody, tier))
    }

    override suspend fun validateCredential(): Result<Unit, AppError> {
        return when (val result = fetchQuota()) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> Result.Failure(result.error)
        }
    }

    private fun extractProjectId(response: GeminiDto.LoadCodeAssistResponse): String? {
        val element = response.cloudaicompanionProject ?: return null
        return when (element) {
            is JsonPrimitive -> element.content
            is JsonObject -> element["id"]?.jsonPrimitive?.content
            else -> null
        }
    }

    private fun mapTier(tierId: String?): String? {
        return when (tierId) {
            "free-tier" -> "Free"
            "standard-tier" -> "Paid"
            "legacy-tier" -> "Legacy"
            null -> null
            else -> tierId
        }
    }

    private fun mapToQuotaInfo(response: GeminiDto.QuotaResponse, tier: String?): QuotaInfo {
        val groups = response.buckets.groupBy { bucket ->
            if (bucket.modelId.contains("flash", ignoreCase = true)) "Flash" else "Pro"
        }

        val windows = listOfNotNull(
            groups["Pro"]?.let { buckets ->
                UsageWindow(
                    label = "Pro",
                    utilization = buckets.maxOf { 1.0 - it.remainingFraction },
                    resetsAt = buckets.mapNotNull { it.resetTime?.let { ts -> parseInstant(ts) } }.minOrNull()
                )
            },
            groups["Flash"]?.let { buckets ->
                UsageWindow(
                    label = "Flash",
                    utilization = buckets.maxOf { 1.0 - it.remainingFraction },
                    resetsAt = buckets.mapNotNull { it.resetTime?.let { ts -> parseInstant(ts) } }.minOrNull()
                )
            }
        )

        return QuotaInfo(
            service = AiService.GEMINI,
            windows = windows,
            extraUsage = null,
            tier = tier,
            fetchedAt = Instant.now()
        )
    }

    private suspend fun ensureValidToken(credential: Credential.GeminiCredential): Credential.GeminiCredential? {
        if (System.currentTimeMillis() < credential.expiresAtMs - 60_000) {
            return credential
        }
        return refreshToken(credential)
    }

    private suspend fun refreshToken(credential: Credential.GeminiCredential): Credential.GeminiCredential? {
        return try {
            val request = GeminiDto.TokenRefreshRequest(
                refreshToken = credential.refreshToken,
                clientId = credential.oauthClientId,
                clientSecret = credential.oauthClientSecret
            )
            val response = tokenRefreshService.refreshToken(request)
            if (response.isSuccessful) {
                val body = response.body() ?: return null
                val expiresIn = body.expiresIn ?: 3600
                val newCredential = Credential.GeminiCredential(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken ?: credential.refreshToken,
                    expiresAtMs = System.currentTimeMillis() + (expiresIn * 1000L),
                    oauthClientId = credential.oauthClientId,
                    oauthClientSecret = credential.oauthClientSecret
                )
                prefsManager.saveCredential(AiService.GEMINI, newCredential)
                newCredential
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun <T> handleErrorResponse(code: Int): Result<T, AppError> {
        return when (code) {
            401 -> Result.Failure(AppError.AuthError(AiService.GEMINI, isTerminal = false))
            429 -> Result.Failure(AppError.RateLimited)
            503 -> Result.Failure(AppError.ServiceUnavailable)
            else -> Result.Failure(AppError.NetworkError("HTTP $code"))
        }
    }

    private fun parseInstant(isoString: String): Instant? {
        return try {
            Instant.parse(isoString)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TAG = "GeminiRepo"
        const val AGY_QUOTA_PATH = "/sdcard/Download/NeonReports/.agy_quota.json"
        const val DUMP_SCRIPT_PATH = "/data/data/com.termux/files/home/neon-agent/dump_agy_quota.sh"
    }
}
