package com.neon.butler.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import com.neon.butler.MainActivity
import com.neon.butler.R
import com.neon.butler.data.EffortOption
import com.neon.butler.data.ModelOption
import com.neon.butler.data.NeonRepository
import com.neon.butler.data.NeonState
import com.neon.butler.overlay.NeonIslandOverlay
import com.neon.butler.ui.quickask.QuickAskActivity
import com.neon.butler.ui.receipt.ReceiptOverlayActivity
import com.neon.butler.widget.NeonQuickWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground watcher that keeps the desktop 4x2 widget timer live (every 2s)
 * and drives the Punch-Hole Dynamic Island (1s live timer + 8.5s reply marquee),
 * completely eliminating reliance on blocked cross-UID Termux broadcasts.
 * Stops itself immediately once the island collapses -> zero idle battery drain.
 */
class NeonTaskMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private lateinit var repo: NeonRepository
    private var island: NeonIslandOverlay? = null
    private var holdingReply = false

    // Keep the Termux dependency tied to this foreground task only.
    private val connection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName, binder: IBinder) = Unit
        override fun onServiceDisconnected(name: android.content.ComponentName) = Unit
    }
    private var bound = false

    override fun onCreate() {
        super.onCreate()
        repo = NeonRepository(applicationContext)
        ensureChannels()
        bound = runCatching {
            bindService(Intent("com.termux.RUN_COMMAND").setClassName("com.termux","com.termux.app.RunCommandService"),
                connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
        }.getOrDefault(false)
        island = NeonIslandOverlay(
            context = applicationContext,
            onTapRunning = {
                val i = Intent(applicationContext, QuickAskActivity::class.java).apply {
                    putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_PRESET)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(i)
            },
            onTapExpanded = {
                val i = Intent(applicationContext, ReceiptOverlayActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(i)
            },
            onDismissed = {
                if (holdingReply) {
                    holdingReply = false
                    stopSelfSafely()
                }
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_MONITOR -> {
                pollJob?.cancel()
                holdingReply = false
                island?.dismissImmediately(invokeCallback = false)
                scope.launch {
                    runCatching { NeonQuickWidget.refreshAll(applicationContext) }
                    stopSelfSafely()
                }
                return START_NOT_STICKY
            }
            else -> {
                val state = repo.loadState()
                startForegroundSafe(state)
                startPollingLoop()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSafe(state: NeonState) {
        val model = ModelOption.fromCliModel(state.modelId.ifBlank { state.model })
        val effort = EffortOption.fromId(state.effort.ifBlank { EffortOption.fromCliModel(state.modelId).id })
        val title = "氖喵执行中 · ${model.badgeLabel(effort)}"
        val content = state.task.ifBlank { "后台处理中，完成后将在顶部消息岛与桌面卡片同步" }
        val notif = buildRunningNotification(title, content)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID_RUNNING,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIF_ID_RUNNING, notif)
            }
        } catch (e: Exception) {
            Log.w(TAG, "startForeground failed: ${e.message}")
        }
    }

    private fun startPollingLoop() {
        pollJob?.cancel()
        holdingReply = false

        pollJob = scope.launch {
            val startedMonitoringAt = System.currentTimeMillis()
            var tick = 0
            var lastWake = 0L
            var lastRefresh = 0L
            var lastWidget = ""
            var sawRunning = false

            while (isActive) {
                var state = repo.loadState()
                val now = System.currentTimeMillis()
                if (state.status == "running" && now-maxOf(state.heartbeatAt,state.startedAt) in 6500L..24000L && now-lastWake > 8000L) {
                    lastWake=now
                    repo.runTermuxCommand("/data/data/com.termux/files/usr/bin/true", emptyArray())
                    val retry = buildRunningNotification("后台心跳暂停", "若系统冻结了 Termux，请点「唤醒 Termux」")
                    runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID_RUNNING,retry) }
                }
                if (state.status == "running" && (if (state.heartbeatAt > 0)
                        now - state.heartbeatAt > 25_000 else now - state.startedAt > 30_000)) {
                    if (repo.loadState() != state) continue
                    val msg = "后台执行进程意外中断（可能被系统清理），请重试"
                    state = state.copy(status = "error", latestSummary = msg, latestReceipt = msg,
                        errorDetail = msg, updatedAt = now, pid = 0, stage = "", unread = true)
                    repo.saveState(state)
                }
                val model = ModelOption.fromCliModel(state.modelId.ifBlank { state.model })
                val effort = EffortOption.fromId(
                    state.effort.ifBlank { EffortOption.fromCliModel(state.modelId).id }
                )

                if (state.status == "running") {
                    sawRunning = true
                    val startRef = if (state.startedAt > 0L) state.startedAt else startedMonitoringAt
                    val elapsedSec = ((System.currentTimeMillis() - startRef) / 1000L).coerceAtLeast(0L)

                    if (tick == 0) island?.showRunning(model, effort, elapsedSec, state.stage)
                    else island?.updateRunningTimer(model, effort, elapsedSec, state.stage)
                    val signature = state.stage + state.task + state.modelId
                    if (signature != lastWidget && now - lastRefresh >= 1500) {
                        runCatching { NeonQuickWidget.refreshAll(applicationContext) }
                        lastRefresh = now
                        lastWidget = signature
                    }
                    tick++
                    delay(1000L)
                } else if (state.status == "done" || state.status == "error") {
                    // Instantaneous completion handoff (<1s latency!)
                    runCatching { NeonQuickWidget.refreshAll(applicationContext) }

                    val isError = state.status == "error"
                    val summary = state.latestSummary.ifBlank {
                        state.latestReceipt.lineSequence().firstOrNull()?.trim().orEmpty()
                    }.ifBlank {
                        if (isError) "任务执行异常，点击查看详情" else "任务已完成，点击查看回执"
                    }

                    if (sawRunning || (System.currentTimeMillis() - state.updatedAt < 15_000L)) {
                        postCompletionNotification(model, effort, summary, isError)
                        holdingReply = true
                        island?.showReplyExpanded(
                            model = model,
                            effort = effort,
                            summary = summary,
                            isError = isError,
                            holdMillis = 8500L
                        )
                        // Safety fallback in case overlay was unavailable or didn't fire callback
                        delay(10_000L)
                        while (isActive && island?.isAttached() == true) delay(500)
                        if (holdingReply) {
                            holdingReply = false
                            island?.dismissImmediately(invokeCallback = false)
                            stopSelfSafely()
                        }
                    } else {
                        island?.dismissImmediately(invokeCallback = false)
                        stopSelfSafely()
                    }
                    return@launch
                } else {
                    // idle
                    runCatching { NeonQuickWidget.refreshAll(applicationContext) }
                    island?.dismissImmediately(invokeCallback = false)
                    stopSelfSafely()
                    return@launch
                }
            }
        }
    }

    private fun stopSelfSafely() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun ensureChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_MONITOR) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_MONITOR,
                    "氖喵任务实时状态",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "后台执行任务时同步桌面卡片与顶部消息岛"
                    setShowBadge(false)
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_DONE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_DONE,
                    "氖喵交作业回执",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "任务完成后的一行简洁回执通知"
                }
            )
        }
    }

    private fun buildRunningNotification(title: String, content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this, 1001, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val wake = PendingIntent.getActivity(this,1003,
            Intent().setClassName("com.termux","com.termux.app.TermuxActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL_MONITOR)
            .addAction(R.drawable.ic_neon_mark, "唤醒 Termux", wake)
            .setSmallIcon(R.drawable.ic_neon_mark)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
    }

    private fun postCompletionNotification(
        model: ModelOption,
        effort: EffortOption,
        summary: String,
        isError: Boolean
    ) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openReceipt = Intent(this, ReceiptOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this, 1002, openReceipt,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (isError) {
            "氖喵 · ${model.badgeLabel(effort)} 执行异常"
        } else {
            "氖喵 · ${model.badgeLabel(effort)} 已回复"
        }
        val notif = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_neon_mark)
            .setContentTitle(title)
            .setContentText(summary.take(90))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(NOTIF_ID_DONE, notif) }
    }

    override fun onDestroy() {
        pollJob?.cancel()
        island?.dismissImmediately(invokeCallback = false)
        if (bound) unbindService(connection)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "NeonMonitorSvc"
        private const val CHANNEL_MONITOR = "neon_monitor_channel"
        private const val CHANNEL_DONE = "neon_done_channel"
        private const val NOTIF_ID_RUNNING = 4101
        private const val NOTIF_ID_DONE = 4102


        const val ACTION_START_MONITOR = "com.neon.butler.action.START_MONITOR"
        const val ACTION_STOP_MONITOR = "com.neon.butler.action.STOP_MONITOR"

        fun startMonitoring(context: Context) {
            val intent = Intent(context, NeonTaskMonitorService::class.java).apply {
                action = ACTION_START_MONITOR
            }
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }.onFailure {
                Log.w(TAG, "Failed to start monitor service: ${it.message}")
            }
        }

        fun stopMonitoring(context: Context) {
            val intent = Intent(context, NeonTaskMonitorService::class.java).apply {
                action = ACTION_STOP_MONITOR
            }
            runCatching {
                context.applicationContext.startService(intent)
            }
        }
    }
}
