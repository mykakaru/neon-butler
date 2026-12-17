package com.neon.butler.ui.quickask

import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.view.inputmethod.InputMethodManager
import com.neon.butler.ui.components.*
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
        setupSheet()
        val initialMode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_VOICE
        if (initialMode==MODE_TEXT) window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        val presetId = intent?.getStringExtra(EXTRA_PRESET_ID)
        val repo = NeonRepository(this)
        repo.ensureMonitoringIfRunning()

        setContent {
            NeonButlerTheme {
                QuickAskOverlay(
                    repo = repo,
                    initialMode = initialMode,
                    initialPresetId = presetId,
                    onStartDictation = ::startDictation,
                    onStopDictation = { runCatching { speechRecognizer?.stopListening() } },
                    onCancelDictation = ::stopDictation,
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
        onErrorCode: (Int) -> Unit,
        rms: (Float) -> Unit
    ): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            onErrorCode(0)
            return false
        }
        stopDictation()
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = rms(rmsdB)
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                if (speechRecognizer === sr) onErrorCode(error)
            }
            override fun onResults(results: Bundle?) {
                val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (speechRecognizer === sr) onFinal(best.orEmpty())
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (speechRecognizer === sr && !partial.isNullOrBlank()) onPartial(partial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
        }
        sr.startListening(intent)
        return true
    }

    private fun stopDictation() {
        runCatching {
            val old=speechRecognizer
            speechRecognizer=null
            old?.cancel()
            old?.destroy()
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
                setAudioEncodingBitRate(48_000)
                setAudioChannels(1)
                setAudioSamplingRate(16_000)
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
            }
            runCatching { rec.release() }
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

    override fun onNewIntent(next: Intent) {
        super.onNewIntent(next)
        setIntent(next)
        recreate()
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

private val speechErrors = listOf("系统听写不可用，已切到原声直录","小爱识别要联网，现在网络不通","小爱识别要联网，现在网络不通",
    "麦克风被占用，请检查通话或录音","小爱识别服务异常","识别被中断","没听到说话","没听清，再说一次？","识别服务忙",
    "还没授权麦克风","识别太频繁，稍等几秒","小爱识别服务异常","当前识别服务不支持中文","当前识别服务不支持中文")

@Composable
private fun QuickAskOverlay(repo: NeonRepository, initialMode: String, initialPresetId: String?,
    onStartDictation: ((String)->Unit,(String)->Unit,(Int)->Unit,(Float)->Unit)->Boolean,
    onStopDictation: ()->Unit,onCancelDictation: ()->Unit,onStartRecording: ()->Boolean,
    onPollAmplitude: ()->Int,onStopRecording: (Boolean)->File?,
    onTogglePlayAudio: (String,()->Unit)->Boolean,onDismiss: ()->Unit) {
    val context=LocalContext.current
    val view=LocalView.current
    val scope=rememberCoroutineScope()
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=remember { FocusRequester() }
    val cards=remember { repo.loadPresets() }
    var model by remember { mutableStateOf(repo.getDefaultModel()) }
    var desired by remember { mutableStateOf(repo.getDefaultEffort()) }
    var input by remember { mutableStateOf(TextFieldValue()) }
    var voice by remember { mutableStateOf(initialMode==QuickAskActivity.MODE_VOICE) }
    var raw by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf(false) }
    var cancel by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf<File?>(null) }
    var playing by remember { mutableStateOf(false) }
    var start by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var rms by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    val waves=remember { mutableStateListOf<Float>().apply { repeat(24){add(.08f)} } }
    val prefs=remember { context.getSharedPreferences("neon_butler_prefs",0) }
    var hint by remember { mutableStateOf(!prefs.getBoolean("imeHint",false)) }
    fun append(s: String) {
        val t=input.text+s
        input=TextFieldValue(t,TextRange(t.length))
        partial=""
    }
    fun listen(id: Int) {
        if (!active || generation!=id || raw) return
        runCatching {
            onStartDictation({ partial=it },{ result ->
                append(result.ifBlank { partial })
                if(active && !ending) scope.launch { delay(140); listen(id) }
                else ending=false
            },{ code ->
                if(code==8 && !busy && active && !ending) {
                    busy=true
                    scope.launch { delay(400); listen(id) }
                } else {
                    error=speechErrors.getOrElse(code) { "识别失败，请重试" }
                    if (code==0) raw=true
                    active=false
                    ending=false
                }
            },{ rms=((it+2)/12).coerceIn(.08f,1f) })
        }.onFailure { error=speechErrors[5]; active=false }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        error=if(it) "已授权，请点重试" else speechErrors[9]
    }
    fun begin() {
        if(active || ending) return
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        error=""
        busy=false
        cancel=false
        start=android.os.SystemClock.elapsedRealtime()
        elapsed=0
        generation++
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        active=true
        if (raw) {
            active=onStartRecording()
            if(!active) error=speechErrors[3]
        } else listen(generation)
    }
    fun end(discard: Boolean=false) {
        if(!active || ending) return
        ending=true
        val duration=android.os.SystemClock.elapsedRealtime()-start
        scope.launch {
            if (!discard) delay(300)
            active=false
            generation++
            if(raw) {
                val clip=onStopRecording(discard || duration<600)
                if(clip!=null) { audio?.delete(); audio=clip }
                else if(!discard) error=if(duration<600) "太短了，请再说一次" else "录音失败，请重试"
            } else if(discard) { onCancelDictation(); partial="" }
            else {
                onStopDictation()
                repeat(15) { if(ending) delay(80) }
                if(ending && partial.isNotBlank()) append(partial)
                onCancelDictation()
            }
            cancel=false
            ending=false
        }
    }
    LaunchedEffect(active) {
        while(active) {
            elapsed=android.os.SystemClock.elapsedRealtime()-start
            val a=if(raw) (onPollAmplitude()/14000f).coerceIn(.08f,1f) else rms
            val last=waves.last()
            waves.removeAt(0)
            waves.add(last+(a-last)*if(a>last) .6f else .25f)
            if(elapsed>=300000) end()
            delay(60)
        }
    }
    fun apply(card: PresetCard) {
        model=ModelOption.fromId(card.modelId)
        desired=EffortOption.fromId(card.effortId)
        val i=card.template.indexOf("{输入}")
        input=TextFieldValue(card.template,if(i>=0) TextRange(i,i+4) else TextRange(card.template.length))
        voice=false
    }
    LaunchedEffect(voice) {
        if(!voice && (initialMode!=QuickAskActivity.MODE_PRESET || input.text.isNotEmpty())) {
            delay(390)
            focus.requestFocus()
            keyboard?.show()
            if(hint) { prefs.edit().putBoolean("imeHint",true).apply(); delay(3200); hint=false }
        }
    }
    NeonDragSheet(onDismiss=onDismiss) { close, compact ->
        fun submit() {
            if(active || ending || (input.text.isBlank() && audio==null)) return
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            if(repo.dispatchTask(input.text.trim(),model,desired,audio?.absolutePath)) close()
            else Toast.makeText(context,"派发失败，请检查 Termux 权限",Toast.LENGTH_SHORT).show()
        }
        LaunchedEffect(Unit) {
            val card=cards.find { it.id==initialPresetId }
            if (card!=null) {
                apply(card)
                if(card.directSend && !card.template.contains("{输入}")) { delay(300); submit() }
                else { delay(390); focus.requestFocus(); keyboard?.show() }
            } else if(voice) { delay(300); begin() }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).height(36.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(if(voice) "语音下达" else "指令与提问",color=NeonTokens.Text1,fontSize=17.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
            IconButton(onClick=close) { Icon(Icons.Rounded.Close,"关闭",tint=NeonTokens.Text2) }
        }
        ModelPicker(model,desired,{model=it;repo.rememberSelection(model,desired)},{desired=it;repo.rememberSelection(model,desired)})
        if(!voice) {
            Box(Modifier.fillMaxWidth().heightIn(max=if(compact) 48.dp else 108.dp)) {
                val deck=if(compact) listOf(cards) else cards.chunked(2)
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    deck.forEach { group ->
                        Row(if(compact) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            group.forEach { card ->
                                Text(card.emoji+"  "+card.title, (if(compact) Modifier.width(154.dp) else Modifier.weight(1f))
                                    .clip(RoundedCornerShape(14.dp)).background(NeonTokens.Surface2)
                                    .clickable {
                                        apply(card)
                                        if(card.directSend && !card.template.contains("{输入}")) submit()
                                        else { focus.requestFocus(); keyboard?.show() }
                                    }.padding(12.dp),color=NeonTokens.Text2,fontSize=13.sp,maxLines=1)
                            }
                        }
                    }
                }
            }
        }
        if(audio!=null) Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
            Text((if(playing) "Ⅱ " else "▶ ")+"原声 %d:%02d".format(elapsed/60000,elapsed/1000%60),
                Modifier.clickable { playing=onTogglePlayAudio(audio!!.absolutePath){playing=false} },color=NeonTokens.AccentSakura)
            TextButton(onClick={ audio?.delete();audio=null }) { Text("删除") }
        }
        if(voice) {
            Text(input.text+partial.ifBlank { if(input.text.isEmpty()) "说出你的问题…" else "" },
                Modifier.padding(horizontal=16.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .clickable { if(!ending){end();voice=false} },color=NeonTokens.Text1)
            Row(Modifier.fillMaxWidth().height(32.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                waves.forEach { a -> Box(Modifier.padding(horizontal=2.dp).size(4.dp,(4+24*a).dp).background(model.accent,CircleShape)) }
                Text("  %d:%02d".format(elapsed/60000,elapsed/1000%60),color=NeonTokens.Text2,fontSize=12.sp)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
                listOf("听写转文字","原声直录").forEachIndexed { i,t ->
                    TextButton(enabled=!active && !ending,onClick={raw=i==1;error=""}) { Text(t,color=if(raw==(i==1)) model.accent else NeonTokens.Text3) }
                }
            }
            if(error.isNotBlank()) Row(Modifier.fillMaxWidth().background(NeonTokens.StateErr.copy(.14f)).padding(horizontal=10.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text(error,Modifier.weight(1f),color=NeonTokens.StateErr,fontSize=12.sp)
                TextButton(onClick={begin()}) { Text(if(error==speechErrors[9]) "去授权" else "重试") }
                TextButton(onClick={ if(raw || error==speechErrors[12]) voice=false else {raw=true;error=""} }) { Text(if(raw || error==speechErrors[12]) "输入法语音" else "改用原声") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=30.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                IconButton(onClick={end();voice=false}) { Icon(Icons.Rounded.Keyboard,"键盘",tint=NeonTokens.Text1) }
                Box(Modifier.size(72.dp).graphicsLayer { scaleX=if(ending) .9f else 1f;scaleY=scaleX }
                    .background(if(cancel) NeonTokens.StateErr else model.accent,CircleShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val first=awaitFirstDown()
                            val wasActive=active
                            if(!active) begin()
                            do {
                                val e=awaitPointerEvent().changes.first()
                                cancel=e.position.y-first.position.y < -72.dp.toPx()
                                e.consume()
                                if(!e.pressed) {
                                    if(cancel || wasActive || e.uptimeMillis-first.uptimeMillis>=250) end(cancel)
                                    break
                                }
                            } while(true)
                        }
                    },contentAlignment=Alignment.Center) {
                    Icon(if(active) Icons.Rounded.Stop else Icons.Rounded.Mic,"录音",tint=NeonTokens.OnAccent)
                }
                IconButton(onClick=::submit,enabled=!active && !ending) { Icon(Icons.Rounded.ArrowUpward,"发送",tint=if(input.text.isNotBlank() || audio!=null) model.accent else NeonTokens.Text3) }
            }
            Text(when { cancel -> "松开取消"; ending -> "收尾中"; active -> "点一下结束 · 上滑取消"; else -> "轻点开始，再点完成 · 也可以按住说，松开结束" },
                Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp),color=NeonTokens.Text2,fontSize=12.sp)
        } else {
            BasicTextField(input,{input=it},Modifier.weight(1f).padding(horizontal=14.dp,vertical=6.dp).fillMaxWidth().focusRequester(focus)
                .heightIn(min=84.dp).background(NeonTokens.Surface2,RoundedCornerShape(16.dp)).padding(14.dp),
                textStyle=TextStyle(color=NeonTokens.Text1,fontSize=16.sp),cursorBrush=SolidColor(model.accent),
                decorationBox={ inner -> Box { if(input.text.isEmpty()) Text("想问什么？",color=NeonTokens.Text3);inner() } })
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp).height(52.dp),verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()}) {
                    Icon(Icons.Rounded.Keyboard,null,Modifier.size(17.dp)); Text(" 切输入法",fontSize=12.sp)
                }
                IconButton(onClick={keyboard?.hide();voice=true}) { Icon(Icons.Rounded.Mic,"语音",tint=model.accent) }
                Spacer(Modifier.weight(1f))
                if(hint) Text("键盘话筒也能说",color=NeonTokens.Text3,fontSize=11.sp)
                Spacer(Modifier.weight(1f))
                Button(onClick=::submit,enabled=input.text.isNotBlank() || audio!=null) { Text("↑ 发送") }
            }
        }
    }
}
