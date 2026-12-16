package com.neon.butler.ui.quickask

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.neon.butler.data.EffortOption
import com.neon.butler.data.ModelOption
import com.neon.butler.data.NeonRepository
import com.neon.butler.data.PresetCard
import com.neon.butler.ui.theme.NeonButlerTheme
import com.neon.butler.ui.theme.NeonTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

class QuickAskActivity : ComponentActivity() {

    private var speechRecognizer: SpeechRecognizer? = null
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentVoiceFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setBackgroundBlurRadius(66)
        }

        val initialMode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_VOICE
        val presetId = intent?.getStringExtra(EXTRA_PRESET_ID)
        val repo = NeonRepository(this)
        repo.ensureMonitoringIfRunning()

        setContent {
            NeonButlerTheme {
                QuickAskOverlay(
                    repo = repo,
                    initialMode = initialMode,
                    initialPresetId = presetId,
                    onStartDictation = { onPartial, onFinal, onStop ->
                        startDictation(onPartial, onFinal, onStop)
                    },
                    onStopDictation = { stopDictation() },
                    onStartRecording = { startAudioRecording(repo) },
                    onPollAmplitude = { pollAmplitude() },
                    onStopRecording = { cancel -> stopAudioRecording(cancel) },
                    onTogglePlayAudio = { path, onFinished -> togglePlayAudio(path, onFinished) },
                    onDismiss = { finishNoAnim() }
                )
            }
        }
    }

    private fun startDictation(
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onStop: () -> Unit
    ): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "请授予麦克风权限以使用语音听写", Toast.LENGTH_SHORT).show()
            onStop()
            return false
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "系统未提供语音听写服务，可切到「录音原声」直传 agy", Toast.LENGTH_SHORT).show()
            onStop()
            return false
        }
        stopDictation()
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                onStop()
            }
            override fun onResults(results: Bundle?) {
                val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!best.isNullOrBlank()) onFinal(best)
                onStop()
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) onPartial(partial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        sr.startListening(intent)
        return true
    }

    private fun stopDictation() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun startAudioRecording(repo: NeonRepository): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "请授予麦克风权限以录音", Toast.LENGTH_SHORT).show()
            return false
        }
        stopAudioRecording(cancel = true)
        val outFile = repo.getVoiceOutputFile()
        currentVoiceFile = outFile
        return try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(24_000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            true
        } catch (e: Exception) {
            Toast.makeText(this, "录音启动失败：${e.message}", Toast.LENGTH_SHORT).show()
            currentVoiceFile = null
            false
        }
    }

    private fun pollAmplitude(): Int {
        return runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
    }

    private fun stopAudioRecording(cancel: Boolean): File? {
        val rec = mediaRecorder
        mediaRecorder = null
        val file = currentVoiceFile
        currentVoiceFile = null
        if (rec != null) {
            runCatching {
                rec.stop()
                rec.release()
            }
        }
        if (cancel) {
            file?.delete()
            return null
        }
        return file?.takeIf { it.exists() && it.length() > 512 }
    }

    private fun togglePlayAudio(path: String, onFinished: () -> Unit): Boolean {
        if (mediaPlayer != null) {
            runCatching {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            }
            mediaPlayer = null
            onFinished()
            return false
        }
        return try {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                prepare()
                setOnCompletionListener {
                    it.release()
                    mediaPlayer = null
                    onFinished()
                }
                start()
            }
            mediaPlayer = mp
            true
        } catch (_: Exception) {
            onFinished()
            false
        }
    }

    private fun finishNoAnim() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        stopDictation()
        stopAudioRecording(cancel = true)
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_PRESET_ID = "preset_id"
        const val MODE_VOICE = "VOICE"
        const val MODE_PRESET = "PRESET"
        const val MODE_TEXT = "TEXT"
    }
}

private enum class VoiceMode { DICTATE, RECORD }

@Composable
private fun QuickAskOverlay(
    repo: NeonRepository,
    initialMode: String,
    initialPresetId: String?,
    onStartDictation: ((String) -> Unit, (String) -> Unit, () -> Unit) -> Boolean,
    onStopDictation: () -> Unit,
    onStartRecording: () -> Boolean,
    onPollAmplitude: () -> Int,
    onStopRecording: (Boolean) -> File?,
    onTogglePlayAudio: (String, () -> Unit) -> Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val snackbarHostState = remember { SnackbarHostState() }

    val presets = remember { repo.loadPresets() }
    var visible by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    var selectedModel by remember { mutableStateOf(ModelOption.DEFAULT) }
    var selectedEffort by remember { mutableStateOf(EffortOption.DEFAULT) }
    var inputValue by remember { mutableStateOf(TextFieldValue("")) }
    var voiceMode by remember { mutableStateOf(VoiceMode.DICTATE) }

    var isDictating by remember { mutableStateOf(false) }
    var partialSpeech by remember { mutableStateOf("") }

    var isRecording by remember { mutableStateOf(false) }
    var isRecordLocked by remember { mutableStateOf(false) }
    var recordCancelHint by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    val amplitudes = remember { mutableStateListOf<Float>().apply { repeat(24) { add(0.15f) } } }

    var attachedAudioPath by remember { mutableStateOf<String?>(null) }
    var attachedAudioSec by remember { mutableIntStateOf(0) }
    var isPlayingAudio by remember { mutableStateOf(false) }

    val config = LocalConfiguration.current
    val maxSheetHeight = (config.screenHeightDp * 0.88f).dp
    val density = LocalDensity.current

    fun dismissSmooth() {
        scope.launch {
            onStopDictation()
            if (isRecording) onStopRecording(true)
            visible = false
            delay(240)
            onDismiss()
        }
    }

    fun applyPreset(card: PresetCard) {
        val m = ModelOption.fromId(card.modelId)
        val e = m.clampEffort(EffortOption.fromId(card.effortId))
        selectedModel = m
        selectedEffort = e
        val placeholder = "{输入}"
        val idx = card.template.indexOf(placeholder)
        if (idx >= 0 || !card.directSend) {
            val selection = if (idx >= 0) {
                TextRange(idx, idx + placeholder.length)
            } else {
                TextRange(card.template.length)
            }
            inputValue = TextFieldValue(card.template, selection = selection)
            scope.launch {
                delay(50)
                runCatching { focusRequester.requestFocus() }
                keyboard?.show()
            }
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            scope.launch {
                val res = snackbarHostState.showSnackbar(
                    message = "已派发「${card.title}」",
                    actionLabel = "撤销",
                    duration = SnackbarDuration.Short
                )
                if (res != SnackbarResult.ActionPerformed) {
                    repo.dispatchTask(card.template, selectedModel, selectedEffort)
                    Toast.makeText(context, "已交给 ${selectedModel.badgeLabel(selectedEffort)}，结果将在消息岛同步", Toast.LENGTH_SHORT).show()
                    dismissSmooth()
                }
            }
        }
    }

    fun submitJob() {
        val prompt = inputValue.text.trim()
        val audio = attachedAudioPath
        if (prompt.isEmpty() && audio == null) return
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        val finalPrompt = prompt.ifBlank { "请先听取附带语音文件并按其中要求完成任务。" }
        val clamped = selectedModel.clampEffort(selectedEffort)
        repo.dispatchTask(finalPrompt, selectedModel, clamped, audio)
        Toast.makeText(context, "已交给 ${selectedModel.badgeLabel(clamped)}，结果将在消息岛同步", Toast.LENGTH_SHORT).show()
        dismissSmooth()
    }

    LaunchedEffect(Unit) {
        visible = true
        if (initialPresetId != null) {
            presets.firstOrNull { it.id == initialPresetId }?.let { applyPreset(it) }
        } else if (initialMode == QuickAskActivity.MODE_VOICE) {
            delay(280)
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
                SpeechRecognizer.isRecognitionAvailable(context)
            ) {
                isDictating = onStartDictation(
                    { partial -> partialSpeech = partial },
                    { finalText ->
                        val merged = if (inputValue.text.isBlank()) finalText else "${inputValue.text} $finalText"
                        inputValue = TextFieldValue(merged, TextRange(merged.length))
                        partialSpeech = ""
                    },
                    {
                        isDictating = false
                        partialSpeech = ""
                    }
                )
            }
        }
    }

    // Waveform + timer sampler while recording
    LaunchedEffect(isRecording) {
        if (isRecording) {
            val startMs = System.currentTimeMillis()
            while (isRecording) {
                val amp = onPollAmplitude()
                val norm = (amp / 14000f).coerceIn(0.12f, 1f)
                amplitudes.removeAt(0)
                amplitudes.add(norm)
                recordSeconds = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                delay(60)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onStopDictation()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { dismissSmooth() }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(320, easing = FastOutSlowInEasing)
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(240, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(180))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .offset { IntOffset(0, dragOffsetY.roundToInt().coerceAtLeast(0)) }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(NeonTokens.SheetFill)
                    .border(
                        width = 1.dp,
                        color = NeonTokens.CardStroke,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .pointerInput(Unit) {
                        val dismissThreshold = with(density) { 120.dp.toPx() }
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetY > dismissThreshold) {
                                    dismissSmooth()
                                } else {
                                    dragOffsetY = 0f
                                }
                            },
                            onDragCancel = { dragOffsetY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                            }
                        )
                    }
                    .padding(horizontal = 16.dp)
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                // 1. Drag Handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x4DFFFFFF))
                    )
                }

                // 2. Model Pills Row (34dp)
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(ModelOption.entries) { model ->
                        val selected = selectedModel == model
                        val bgColor by animateColorAsState(
                            targetValue = if (selected) model.accent.copy(alpha = 0.20f) else NeonTokens.FillGhost,
                            animationSpec = tween(150),
                            label = "pillBg"
                        )
                        val textColor by animateColorAsState(
                            targetValue = if (selected) model.accent else NeonTokens.Text2,
                            animationSpec = tween(150),
                            label = "pillText"
                        )
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .then(
                                    if (selected) {
                                        Modifier.shadow(
                                            elevation = 8.dp,
                                            shape = RoundedCornerShape(17.dp),
                                            ambientColor = model.accent.copy(alpha = 0.40f),
                                            spotColor = model.accent.copy(alpha = 0.40f)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clip(RoundedCornerShape(17.dp))
                                .background(bgColor)
                                .then(
                                    if (selected) {
                                        Modifier.border(1.dp, model.accent, RoundedCornerShape(17.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    selectedModel = model
                                    selectedEffort = model.clampEffort(selectedEffort)
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = model.pillLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = textColor
                            )
                        }
                    }
                }

                // 2.5 Thinking Effort Segmented Pill Row (Low · 秒回 / Med / High / Max)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EffortOption.entries.forEach { effort ->
                        val supported = effort != EffortOption.XHIGH || selectedModel.supportsXHigh
                        val activeEffort = selectedModel.clampEffort(selectedEffort)
                        val selected = supported && activeEffort == effort
                        val effBg by animateColorAsState(
                            targetValue = when {
                                selected -> selectedModel.accent.copy(alpha = 0.18f)
                                supported -> NeonTokens.FillGhost
                                else -> NeonTokens.FillGhost.copy(alpha = 0.06f)
                            },
                            animationSpec = tween(140),
                            label = "effortBg"
                        )
                        val effText by animateColorAsState(
                            targetValue = when {
                                selected -> selectedModel.accent
                                supported -> NeonTokens.Text2
                                else -> NeonTokens.Text3.copy(alpha = 0.35f)
                            },
                            animationSpec = tween(140),
                            label = "effortText"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(effBg)
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            1.dp,
                                            selectedModel.accent.copy(alpha = 0.7f),
                                            RoundedCornerShape(14.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(enabled = supported) {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    selectedEffort = effort
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = effort.pillLabel,
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = effText,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 3. Preset Cards 2-row Horizontal Grid (156x60dp each)
                LazyHorizontalGrid(
                    rows = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .height(128.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(presets, key = { it.id }) { card ->
                        val cardModel = ModelOption.fromId(card.modelId)
                        val cardEffort = cardModel.clampEffort(EffortOption.fromId(card.effortId))
                        Row(
                            modifier = Modifier
                                .width(156.dp)
                                .height(60.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(NeonTokens.Surface2)
                                .border(1.dp, NeonTokens.Outline.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    applyPreset(card)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = card.emoji, fontSize = 20.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = card.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = NeonTokens.Text1,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = cardModel.badgeLabel(cardEffort),
                                    fontSize = 11.sp,
                                    color = NeonTokens.Text3,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 4. Input Area OR Live 24-Bar Waveform
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NeonTokens.Surface2)
                        .border(
                            1.dp,
                            if (isRecording || isDictating) NeonTokens.AccentNeon.copy(alpha = 0.5f) else NeonTokens.Outline,
                            RoundedCornerShape(16.dp)
                        )
                        .padding(14.dp)
                ) {
                    if (isRecording) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 76.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%d:%02d", recordSeconds / 60, recordSeconds % 60),
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (recordCancelHint) NeonTokens.StateErr else NeonTokens.AccentSakura,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(32.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    amplitudes.forEachIndexed { idx, amp ->
                                        val barH by animateDpAsState(
                                            targetValue = (4f + amp * 24f).dp,
                                            animationSpec = tween(80),
                                            label = "wave$idx"
                                        )
                                        val color = lerp(
                                            NeonTokens.AccentNeon,
                                            NeonTokens.AccentSakura,
                                            idx / 23f
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(barH)
                                                .clip(RoundedCornerShape(1.5.dp))
                                                .background(color)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when {
                                        recordCancelHint -> "松开取消录音"
                                        isRecordLocked -> "已锁定录音，点停止结束"
                                        else -> "↑ 上滑取消 · ← 左滑锁定"
                                    },
                                    fontSize = 12.sp,
                                    color = if (recordCancelHint) NeonTokens.StateErr else NeonTokens.Text3
                                )
                                if (isRecordLocked) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "取消",
                                            fontSize = 12.sp,
                                            color = NeonTokens.StateErr,
                                            modifier = Modifier
                                                .clickable {
                                                    isRecording = false
                                                    isRecordLocked = false
                                                    onStopRecording(true)
                                                }
                                                .padding(4.dp)
                                        )
                                        Text(
                                            text = "完成",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = NeonTokens.AccentNeon,
                                            modifier = Modifier
                                                .clickable {
                                                    isRecording = false
                                                    isRecordLocked = false
                                                    val f = onStopRecording(false)
                                                    if (f != null) {
                                                        attachedAudioPath = f.absolutePath
                                                        attachedAudioSec = recordSeconds.coerceAtLeast(1)
                                                    }
                                                }
                                                .padding(4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp, max = 180.dp)) {
                                if (inputValue.text.isEmpty() && partialSpeech.isEmpty()) {
                                    Text(
                                        text = "说点什么，或选上面的卡片",
                                        fontSize = 15.sp,
                                        color = NeonTokens.Text3
                                    )
                                }
                                Column {
                                    BasicTextField(
                                        value = inputValue,
                                        onValueChange = { inputValue = it },
                                        textStyle = TextStyle(
                                            fontSize = 15.sp,
                                            lineHeight = 23.sp,
                                            color = NeonTokens.Text1
                                        ),
                                        cursorBrush = SolidColor(NeonTokens.AccentNeon),
                                        minLines = 3,
                                        maxLines = 8,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                    )
                                    if (partialSpeech.isNotBlank()) {
                                        Text(
                                            text = partialSpeech,
                                            fontSize = 14.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = NeonTokens.Text3,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }
                            }

                            // Audio attachment chip if recorded
                            if (attachedAudioPath != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(NeonTokens.Surface1)
                                        .border(1.dp, NeonTokens.AccentNeon.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = NeonTokens.AccentSakura,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = String.format(Locale.US, "%d:%02d 原声", attachedAudioSec / 60, attachedAudioSec % 60),
                                        style = TextStyle(
                                            fontSize = 12.sp,
                                            color = NeonTokens.Text1,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(
                                        onClick = {
                                            isPlayingAudio = onTogglePlayAudio(attachedAudioPath!!) {
                                                isPlayingAudio = false
                                            }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlayingAudio) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                            contentDescription = "播放",
                                            tint = NeonTokens.AccentNeon,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            attachedAudioPath?.let { File(it).delete() }
                                            attachedAudioPath = null
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "删除语音",
                                            tint = NeonTokens.Text3,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Mode hint + Background Dispatch Pill
                val hasContent = inputValue.text.isNotBlank() || attachedAudioPath != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when {
                            isDictating -> "正在听写，说完自动写入…"
                            voiceMode == VoiceMode.DICTATE -> "听写模式 · 转文字到输入框"
                            else -> "录音模式 · 按住录原声发给 agy"
                        },
                        fontSize = 11.sp,
                        color = if (isDictating) NeonTokens.AccentNeon else NeonTokens.Text3
                    )

                    if (hasContent) {
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(NeonTokens.FillGhost)
                                .border(1.dp, NeonTokens.AccentNeon.copy(alpha = 0.35f), RoundedCornerShape(17.dp))
                                .clickable { submitJob() }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "锁屏后台交作业",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = NeonTokens.AccentNeon
                            )
                        }
                    }
                }

                // 5. Voice + Send Bar (72dp height)
                val infinite = rememberInfiniteTransition(label = "breath")
                val pulseScale by infinite.animateFloat(
                    initialValue = 1.0f,
                    targetValue = 1.15f,
                    animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
                    label = "pulse"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left 48dp mode toggle
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(NeonTokens.FillGhost)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                if (isDictating) {
                                    onStopDictation()
                                    isDictating = false
                                }
                                voiceMode = if (voiceMode == VoiceMode.DICTATE) VoiceMode.RECORD else VoiceMode.DICTATE
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (voiceMode == VoiceMode.DICTATE) Icons.Rounded.TextFields else Icons.Rounded.GraphicEq,
                            contentDescription = "切换语音模式",
                            tint = NeonTokens.AccentNeon,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Center 64dp circular primary voice button
                    Box(
                        modifier = Modifier.size(72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRecording || isDictating) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .scale(pulseScale)
                                    .clip(CircleShape)
                                    .background(NeonTokens.AccentNeon.copy(alpha = 0.25f))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(NeonTokens.PrimaryGradientBrush)
                                .then(
                                    if (voiceMode == VoiceMode.DICTATE) {
                                        Modifier.clickable {
                                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                            if (isDictating) {
                                                onStopDictation()
                                                isDictating = false
                                                partialSpeech = ""
                                            } else {
                                                isDictating = onStartDictation(
                                                    { partial -> partialSpeech = partial },
                                                    { finalText ->
                                                        val merged = if (inputValue.text.isBlank()) finalText else "${inputValue.text} $finalText"
                                                        inputValue = TextFieldValue(merged, TextRange(merged.length))
                                                        partialSpeech = ""
                                                    },
                                                    {
                                                        isDictating = false
                                                        partialSpeech = ""
                                                    }
                                                )
                                            }
                                        }
                                    } else {
                                        Modifier.pointerInput(Unit) {
                                            val cancelPx = with(density) { 60.dp.toPx() }
                                            val lockPx = with(density) { 60.dp.toPx() }
                                            awaitEachGesture {
                                                val down = awaitFirstDown()
                                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                if (!onStartRecording()) return@awaitEachGesture
                                                isRecording = true
                                                isRecordLocked = false
                                                recordCancelHint = false
                                                recordSeconds = 0
                                                var totalDx = 0f
                                                var totalDy = 0f
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!change.pressed) {
                                                        if (!isRecordLocked) {
                                                            isRecording = false
                                                            val f = onStopRecording(recordCancelHint)
                                                            if (f != null && !recordCancelHint) {
                                                                attachedAudioPath = f.absolutePath
                                                                attachedAudioSec = recordSeconds.coerceAtLeast(1)
                                                            }
                                                            recordCancelHint = false
                                                        }
                                                        break
                                                    }
                                                    val delta = change.position - change.previousPosition
                                                    totalDx += delta.x
                                                    totalDy += delta.y
                                                    recordCancelHint = totalDy < -cancelPx
                                                    if (totalDx < -lockPx && !isRecordLocked) {
                                                        isRecordLocked = true
                                                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when {
                                    isRecordLocked -> Icons.Rounded.Lock
                                    isDictating -> Icons.Rounded.Stop
                                    voiceMode == VoiceMode.DICTATE -> Icons.Rounded.KeyboardVoice
                                    else -> Icons.Rounded.Mic
                                },
                                contentDescription = "语音输入",
                                tint = NeonTokens.OnAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    // Right 48dp Send button
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .alpha(if (hasContent) 1f else 0.30f)
                            .clip(CircleShape)
                            .background(NeonTokens.AccentNeon)
                            .clickable(enabled = hasContent) { submitJob() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "发送",
                            tint = NeonTokens.OnAccent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                SnackbarHost(hostState = snackbarHostState)
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}
