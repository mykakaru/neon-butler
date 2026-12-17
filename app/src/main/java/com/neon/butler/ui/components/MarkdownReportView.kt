package com.neon.butler.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.butler.ui.theme.NeonTokens

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val code: String, val language: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

private val target = """(?:https?|file|androidamap|amapuri|taobao|tbopen|openapp\.jdmobile|pinduoduo|weixin)://[^\s`"'，。；、)\]]+|(?:/sdcard|/storage/emulated/0)/[^\s`"'，。；、)\]]+|[\w.-]+\.(?:md|log|json|txt|m4a|mp3|wav|html|pdf|jpg|png)\b"""
private val links = Regex(target, RegexOption.IGNORE_CASE)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkdownReportView(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val paths = remember(markdown) { links.findAll(markdown).map { it.value.trimEnd('.',',',')') }.toList() }

    SelectionContainer(modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 19.sp
                        2 -> 17.sp
                        else -> 15.sp
                    }
                    val color = when (block.level) {
                        1 -> NeonTokens.Text1
                        2 -> NeonTokens.AccentNeon
                        else -> NeonTokens.Text1
                    }
                    if (block.level == 2) Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildInlineAnnotated(block.text),
                        fontSize = size,
                        fontWeight = FontWeight.SemiBold,
                        color = color,
                        lineHeight = (size.value * 1.4f).sp
                    )
                }

                is MdBlock.Paragraph -> Text(buildInlineAnnotated(block.text),color=NeonTokens.Text1,fontSize=15.sp,lineHeight=24.sp)
                is MdBlock.Bullet -> Row {
                    Text("•  ",color=NeonTokens.AccentNeon)
                    Text(buildInlineAnnotated(block.text),color=NeonTokens.Text1,fontSize=15.sp,lineHeight=24.sp)
                }
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeonTokens.Surface1)
                            .height(IntrinsicSize.Min)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(NeonTokens.AccentNeon)
                        )
                        Text(
                            text = buildInlineAnnotated(block.text),
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = NeonTokens.Text2,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                is MdBlock.CodeBlock -> CodeBlockCard(block.code,block.language)
                is MdBlock.Table -> {
                    MarkdownTable(block)
                }

                MdBlock.Divider -> {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = NeonTokens.Outline,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }

        DisableSelection { AttachmentDock(paths) }
    }
    }
}

@Composable
private fun MarkdownTable(table: MdBlock.Table) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, NeonTokens.Outline, RoundedCornerShape(12.dp))
            .horizontalScroll(scroll)
    ) {
        // Header row: surface.2
        Row(
            modifier = Modifier
                .background(NeonTokens.Surface2)
                .height(IntrinsicSize.Min)
        ) {
            table.headers.forEachIndexed { idx, cell ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(NeonTokens.Outline)
                    )
                }
                Text(
                    text = buildInlineAnnotated(cell),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonTokens.Text1,
                    modifier = Modifier
                        .widthIn(min = 84.dp, max = 180.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
        table.rows.forEach { row ->
            HorizontalDivider(thickness = 1.dp, color = NeonTokens.Outline)
            Row(
                modifier = Modifier
                    .background(NeonTokens.Surface1)
                    .height(IntrinsicSize.Min)
            ) {
                val cols = maxOf(table.headers.size, row.size)
                for (i in 0 until cols) {
                    if (i > 0) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(NeonTokens.Outline)
                        )
                    }
                    Text(
                        text = buildInlineAnnotated(row.getOrElse(i) { "" }),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = NeonTokens.Text2,
                        modifier = Modifier
                            .widthIn(min = 84.dp, max = 180.dp)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun buildInlineAnnotated(text: String): AnnotatedString {
    val context=LocalContext.current
    return remember(text,context) {
        buildAnnotatedString {
            val regex=Regex("""\[([^\]]+)]\(([^)\s]+)\)|\*\*(.+?)\*\*|`([^`]+)`|($target)""",RegexOption.IGNORE_CASE)
            var start=0
            for (m in regex.findAll(text)) {
                append(text.substring(start,m.range.first))
                val inline=m.groupValues[4]
                val path=(m.groups[2]?.value ?: m.groups[5]?.value ?: inline.takeIf { links.matches(it) })?.trimEnd('.',',',')')
                when {
                    path!=null -> {
                        val local=path.startsWith("/") || path.startsWith("file:") || !path.contains("://")
                        val style=if(local) SpanStyle(fontFamily=FontFamily.Monospace,color=NeonTokens.Text1,background=NeonTokens.Surface2)
                            else SpanStyle(color=NeonTokens.AccentNeon)
                        val styles=TextLinkStyles(style=style,pressedStyle=SpanStyle(background=NeonTokens.AccentNeon.copy(.2f)))
                        val link=if(local) LinkAnnotation.Clickable("file:"+path,styles){FileRouter.open(context,path)}
                            else LinkAnnotation.Url(path,styles){FileRouter.open(context,path)}
                        withLink(link) {
                            append(m.groups[1]?.value ?: when(path.substringBefore(":")) {
                                "androidamap","amapuri" -> "高德路线"
                                "taobao","tbopen" -> "淘宝链接"
                                "openapp.jdmobile" -> "京东链接"
                                else -> path
                            })
                        }
                    }
                    m.groups[3]!=null -> withStyle(SpanStyle(fontWeight=FontWeight.Bold)){append(m.groupValues[3])}
                    else -> withStyle(SpanStyle(fontFamily=FontFamily.Monospace,background=NeonTokens.Surface2)){append(inline)}
                }
                start=m.range.last+1
            }
            append(text.substring(start))
        }
    }
}

private fun parseMarkdown(markdown: String): List<MdBlock> {
    val lines = markdown.lines()
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val trimmed = lines[i].trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        if (trimmed.startsWith("```")) {
            val sb = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MdBlock.CodeBlock(sb.toString(),trimmed.drop(3).trim()))
            continue
        }
        if (trimmed == "---" || trimmed == "***") {
            blocks.add(MdBlock.Divider)
            i++
            continue
        }
        if (trimmed.startsWith("### ")) {
            blocks.add(MdBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            i++
            continue
        }
        if (trimmed.startsWith("## ")) {
            blocks.add(MdBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            i++
            continue
        }
        if (trimmed.startsWith("# ")) {
            blocks.add(MdBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            i++
            continue
        }
        if (trimmed.startsWith("> ")) {
            blocks.add(MdBlock.Quote(trimmed.removePrefix("> ").trim()))
            i++
            continue
        }
        // Table detection
        if (trimmed.startsWith("|") && trimmed.endsWith("|")) {
            val tableLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().endsWith("|")) {
                tableLines.add(lines[i].trim())
                i++
            }
            if (tableLines.size >= 2) {
                val headers = splitTableRow(tableLines.first())
                val rows = tableLines.drop(1)
                    .filterNot { isSeparatorRow(it) }
                    .map { splitTableRow(it) }
                blocks.add(MdBlock.Table(headers, rows))
                continue
            } else {
                blocks.add(MdBlock.Paragraph(tableLines.first()))
                continue
            }
        }
        if (Regex("""^[-*]\s+""").containsMatchIn(trimmed)) {
            blocks.add(MdBlock.Bullet(trimmed.replaceFirst(Regex("""^[-*]\s+"""), "")))
            i++
            continue
        }
        if (Regex("""^\d+\.\s+""").containsMatchIn(trimmed)) {
            blocks.add(MdBlock.Bullet(trimmed))
            i++
            continue
        }
        blocks.add(MdBlock.Paragraph(trimmed))
        i++
    }
    return blocks
}

private fun splitTableRow(line: String): List<String> =
    line.trim('|').split('|').map { it.trim() }

private fun isSeparatorRow(line: String): Boolean =
    splitTableRow(line).all { it.matches(Regex("""^:?-+:?$""")) }
