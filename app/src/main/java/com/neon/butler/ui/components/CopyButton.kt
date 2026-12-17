package com.neon.butler.ui.components

import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.neon.butler.ui.theme.NeonTokens as T
import kotlinx.coroutines.delay

private fun plain(md: String): String {
    var code=false
    return md.lines().mapNotNull {
        when {
            it.trimStart().startsWith("```") -> { code=!code; null }
            code -> it
            it.matches(Regex("""\s*\|[ \-:|]+\|\s*""")) -> null
            else -> it.replace(Regex("""^#+\s+"""),"").replace("**","").replace("`","")
                .replace(Regex("""^[-*]\s+"""),"• ").replace(Regex("""\[([^]]+)]\(([^)]+)\)"""),"$1 ($2)")
                .let { line -> if(line.trim().startsWith('|')) line.trim().trim('|').split('|').joinToString("\t"){ c->c.trim() } else line }
        }
    }.joinToString("\n")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CopyButton(value: String, label: String="复制", markdown: Boolean=true, error: Boolean=false) {
    val clipboard=LocalClipboardManager.current
    val view=LocalView.current
    var copied by remember(value) { mutableLongStateOf(0L) }
    LaunchedEffect(copied) { if(copied>0) { delay(1500); copied=0 } }
    fun copy(original: Boolean) {
        clipboard.setText(AnnotatedString(if(markdown && !original) plain(value) else value))
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        copied=android.os.SystemClock.elapsedRealtime()
        if(original && markdown) Toast.makeText(view.context,"已复制 Markdown 原文",Toast.LENGTH_SHORT).show()
    }
    DisableSelection {
        Box(Modifier.widthIn(min=76.dp).clip(RoundedCornerShape(12.dp))
            .background(if(error) T.StateErr.copy(.16f) else T.FillGhost)
            .combinedClickable(onClick={copy(false)},onLongClick={copy(true)})
            .padding(horizontal=10.dp,vertical=7.dp),contentAlignment=Alignment.Center) {
            AnimatedContent(targetState=copied>0,contentAlignment=Alignment.Center,
                transitionSpec={ fadeIn(tween(110,delayMillis=55)) togetherWith fadeOut(tween(55)) },
                label="copy") { done ->
                val color=if(done) T.StateIdle else if(error) T.StateErr else T.Text1
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    Icon(if(done) Icons.Filled.Check else Icons.Filled.ContentCopy,null,Modifier.size(13.dp),tint=color)
                    Text(if(done) "已复制" else label,color=color,fontSize=12.sp,fontWeight=FontWeight.Medium,maxLines=1)
                }
            }
        }
    }
}

val logError=Regex("""(?im)\b(error|exception|traceback|fatal|failed)\b|^E/|^```(?:log|stderr)""")

@Composable
fun CodeBlockCard(code: String, language: String, viewer: Boolean=false) {
    val error=language.lowercase() in listOf("log","stderr","traceback","error") || logError.containsMatchIn(code)
    var wrap by remember { mutableStateOf(error) }
    var all by remember { mutableStateOf(viewer) }
    val lines=remember(code) { code.lines() }
    val folded=!all && lines.size>18
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(T.CodeBg).border(1.dp,T.Outline,RoundedCornerShape(12.dp))) {
        DisableSelection {
            Row(Modifier.fillMaxWidth().padding(horizontal=10.dp).height(40.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(if(error) "●  error log" else language.ifBlank { "code" },Modifier.weight(1f),color=if(error) T.StateErr else T.Text2,fontSize=12.sp)
                Text(if(wrap) "✓ 换行" else "↩ 换行",Modifier.clickable { wrap=!wrap }.padding(10.dp),fontSize=12.sp,color=T.AccentNeon)
                CopyButton(code,"复制",false)
            }
        }
        if(folded && error) Text("… 前 "+(lines.size-18)+" 行已折叠",Modifier.padding(start=12.dp),color=T.Text3,fontSize=11.sp)
        Text(if(!folded) code else (if(error) lines.takeLast(18) else lines.take(18)).joinToString("\n"),
            Modifier.then(if(wrap) Modifier else Modifier.horizontalScroll(rememberScrollState())).padding(12.dp),
            color=T.Text1,fontFamily=FontFamily.Monospace,fontSize=12.5.sp,lineHeight=18.sp)
        if(folded) DisableSelection {
            Text("展开全部 · 共 "+lines.size+" 行",Modifier.fillMaxWidth().clickable { all=true }.padding(10.dp),color=T.AccentNeon,fontSize=12.sp)
        }
    }
}
