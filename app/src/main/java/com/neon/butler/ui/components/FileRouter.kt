package com.neon.butler.ui.components

import android.content.*
import android.net.Uri
import android.widget.Toast
import android.media.MediaPlayer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import com.neon.butler.ui.receipt.ReceiptOverlayActivity
import com.neon.butler.ui.theme.NeonTokens as T
import kotlinx.coroutines.delay
import java.io.File

object FileRouter {
    private val root=File("/sdcard/Download/NeonReports")
    fun local(raw: String): File? = runCatching {
        val path=Uri.decode(raw.removePrefix("file://")).replaceFirst("/storage/emulated/0/","/sdcard/")
        val file=if(path.startsWith('/')) File(path) else File(root,path)
        file.canonicalFile.takeIf { it.toPath().startsWith(root.canonicalFile.toPath()) && it.isFile }
    }.getOrNull()
    fun copy(ctx: Context, text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("链接",text))
    }
    fun open(ctx: Context, raw: String) {
        val uri=Uri.parse(raw)
        val external=uri.scheme in setOf("http","https","androidamap","amapuri","taobao","tbopen","openapp.jdmobile","pinduoduo")
        runCatching {
            if(external) ctx.startActivity(Intent(Intent.ACTION_VIEW,uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else {
                val f=local(raw) ?: error("missing")
                val ext=f.extension.lowercase()
                if(ext in listOf("log","md","json","txt")) {
                    ctx.startActivity(Intent(ctx,ReceiptOverlayActivity::class.java)
                        .putExtra(if(ext=="md") ReceiptOverlayActivity.EXTRA_REPORT_PATH else ReceiptOverlayActivity.EXTRA_LOG_PATH,f.absolutePath)
                        .putExtra(ReceiptOverlayActivity.EXTRA_START_FULL,true))
                } else {
                    val content=FileProvider.getUriForFile(ctx,ctx.packageName+".files",f)
                    ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(content,ctx.contentResolver.getType(content))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }
        }.onFailure {
            copy(ctx,raw)
            Toast.makeText(ctx,if(external) "未安装对应应用，链接已复制" else "文件不存在或无法打开，路径已复制",Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class,ExperimentalFoundationApi::class)
@Composable
fun AttachmentDock(paths: List<String>) {
    val context=LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var selected by remember { mutableStateOf("") }
    var pos by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { onDispose { player?.release() } }
    LaunchedEffect(player) { while(player!=null) { pos=player?.currentPosition ?: 0;delay(200) } }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        paths.distinct().forEach { path ->
            val audio=path.substringAfterLast('.').lowercase() in listOf("mp3","m4a","wav")
            val name=if(path.startsWith("http")) Uri.parse(path).host ?: path else path.substringAfterLast('/').ifBlank { path.substringBefore(':') }
            Column(Modifier.background(T.Surface2,RoundedCornerShape(10.dp)).combinedClickable(onLongClick={FileRouter.copy(context,path)},onClick={
                val file=if(audio) FileRouter.local(path) else null
                if(file==null) FileRouter.open(context,path)
                else runCatching {
                    if(selected!=path) {
                        player?.release()
                        player=MediaPlayer.create(context,Uri.fromFile(file))
                        selected=path
                    }
                    player?.let { if(it.isPlaying) it.pause() else it.start() }
                }
            }).padding(horizontal=10.dp,vertical=5.dp)) {
                val playing=selected==path && player!=null
                Text((if(audio) "▶ " else "↗ ")+(if(name.length>24) name.take(11)+"…"+name.takeLast(12) else name),
                    color=if(audio) T.AccentSakura else T.AccentNeon,fontSize=12.5.sp,maxLines=1)
                if(playing) {
                    val dur=player!!.duration.coerceAtLeast(1)
                    Text("%d:%02d / %d:%02d".format(pos/60000,pos/1000%60,dur/60000,dur/1000%60),color=T.Text2,fontSize=11.sp)
                    LinearProgressIndicator(progress={pos.toFloat()/dur},modifier=Modifier.width(100.dp).height(2.dp))
                }
            }
        }
    }
}
