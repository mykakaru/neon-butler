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
import androidx.compose.foundation.text.ClickableText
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
    data class CodeBlock(val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

private data class DeepLinkAction(
    val url: String,
    val label: String,
    val icon: ImageVector,
    val appName: String
)

private val DEEP_LINK_REGEX = Regex(
    """(?:\[([^\]]+)\]\()?((?:androidamap|taobao|openapp\.jdmobile|pinduoduo)://[^\s\)\]>]+)\)?"""
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkdownReportView(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val deepLinks = remember(markdown) { extractDeepLinks(markdown) }

    Column(
        modifier = modifier,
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

                is MdBlock.Paragraph -> {
                    val blockDeepLinks = extractDeepLinks(block.text)
                    val cleanText = stripDeepLinkUrls(block.text)
                    if (cleanText.isNotBlank()) {
                        InlineMarkdownText(
                            text = cleanText,
                            style = TextStyle(
                                fontSize = 15.sp,
                                lineHeight = 24.sp,
                                color = NeonTokens.Text1
                            ),
                            onOpenUrl = { openExternalUri(context, it, "链接") }
                        )
                    }
                    if (blockDeepLinks.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            blockDeepLinks.forEach { action ->
                                DeepLinkChip(action = action) {
                                    openExternalUri(context, action.url, action.appName)
                                }
                            }
                        }
                    }
                }

                is MdBlock.Bullet -> {
                    val blockDeepLinks = extractDeepLinks(block.text)
                    val cleanText = stripDeepLinkUrls(block.text)
                    Column {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "•",
                                color = NeonTokens.AccentNeon,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(end = 8.dp, top = 1.dp)
                            )
                            InlineMarkdownText(
                                text = cleanText.ifBlank { block.text },
                                style = TextStyle(
                                    fontSize = 15.sp,
                                    lineHeight = 24.sp,
                                    color = NeonTokens.Text1
                                ),
                                onOpenUrl = { openExternalUri(context, it, "链接") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (blockDeepLinks.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(start = 16.dp, top = 6.dp)
                            ) {
                                blockDeepLinks.forEach { action ->
                                    DeepLinkChip(action = action) {
                                        openExternalUri(context, action.url, action.appName)
                                    }
                                }
                            }
                        }
                    }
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

                is MdBlock.CodeBlock -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeonTokens.Surface2)
                            .border(1.dp, NeonTokens.Outline, RoundedCornerShape(12.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = block.code,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NeonTokens.Text1
                        )
                    }
                }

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

        // If deep links exist anywhere in the report, also render a convenient quick-action dock at bottom
        if (deepLinks.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(thickness = 1.dp, color = NeonTokens.Outline)
            Text(
                text = "直达入口",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = NeonTokens.Text3
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                deepLinks.distinctBy { it.url }.forEach { action ->
                    DeepLinkChip(action = action) {
                        openExternalUri(context, action.url, action.appName)
                    }
                }
            }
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
private fun DeepLinkChip(
    action: DeepLinkAction,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(NeonTokens.Surface2)
            .border(1.dp, NeonTokens.AccentNeon.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            tint = NeonTokens.AccentNeon,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = action.label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = NeonTokens.AccentNeon
        )
    }
}

@Suppress("DEPRECATION")
@Composable
private fun InlineMarkdownText(
    text: String,
    style: TextStyle,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val annotated = remember(text) { buildInlineAnnotated(text) }
    ClickableText(
        text = annotated,
        style = style,
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                .firstOrNull()?.let { onOpenUrl(it.item) }
        }
    )
}

private fun buildInlineAnnotated(text: String): AnnotatedString {
    val tokenRegex = Regex("""\[([^\]]+)\]\((https?://[^\s\)]+)\)|\*\*(.+?)\*\*|`([^`]+)`|(https?://[^\s\)]+)""")
    return buildAnnotatedString {
        var idx = 0
        for (m in tokenRegex.findAll(text)) {
            if (m.range.first > idx) {
                append(text.substring(idx, m.range.first))
            }
            when {
                m.groups[1] != null && m.groups[2] != null -> {
                    val label = m.groups[1]!!.value
                    val url = m.groups[2]!!.value
                    pushStringAnnotation(tag = "URL", annotation = url)
                    withStyle(SpanStyle(color = NeonTokens.AccentGemini, fontWeight = FontWeight.Medium)) {
                        append(label)
                    }
                    pop()
                }
                m.groups[3] != null -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = NeonTokens.Text1)) {
                        append(m.groups[3]!!.value)
                    }
                }
                m.groups[4] != null -> {
                    withStyle(
                        SpanStyle(
                            background = NeonTokens.Surface2,
                            color = NeonTokens.AccentNeon,
                            fontFamily = FontFamily.Monospace
                        )
                    ) {
                        append(" ${m.groups[4]!!.value} ")
                    }
                }
                m.groups[5] != null -> {
                    val url = m.groups[5]!!.value
                    pushStringAnnotation(tag = "URL", annotation = url)
                    withStyle(SpanStyle(color = NeonTokens.AccentGemini)) {
                        append(url)
                    }
                    pop()
                }
            }
            idx = m.range.last + 1
        }
        if (idx < text.length) {
            append(text.substring(idx))
        }
    }
}

private fun extractDeepLinks(text: String): List<DeepLinkAction> {
    return DEEP_LINK_REGEX.findAll(text).map { m ->
        val rawTitle = m.groups[1]?.value?.trim()
        val url = m.groups[2]!!.value.trim()
        when {
            url.startsWith("androidamap://") -> DeepLinkAction(
                url = url,
                label = if (!rawTitle.isNullOrBlank() && rawTitle.length <= 10) rawTitle else "在高德打开",
                icon = Icons.Rounded.Navigation,
                appName = "高德地图"
            )
            url.startsWith("taobao://") -> DeepLinkAction(
                url = url,
                label = if (!rawTitle.isNullOrBlank() && rawTitle.length <= 10) rawTitle else "在淘宝打开",
                icon = Icons.Rounded.ShoppingBag,
                appName = "淘宝"
            )
            url.startsWith("openapp.jdmobile://") -> DeepLinkAction(
                url = url,
                label = if (!rawTitle.isNullOrBlank() && rawTitle.length <= 10) rawTitle else "在京东打开",
                icon = Icons.Rounded.Storefront,
                appName = "京东"
            )
            url.startsWith("pinduoduo://") -> DeepLinkAction(
                url = url,
                label = if (!rawTitle.isNullOrBlank() && rawTitle.length <= 10) rawTitle else "在拼多多打开",
                icon = Icons.Rounded.ShoppingBag,
                appName = "拼多多"
            )
            else -> DeepLinkAction(
                url = url,
                label = "打开链接",
                icon = Icons.Rounded.OpenInNew,
                appName = "目标应用"
            )
        }
    }.toList()
}

private fun stripDeepLinkUrls(text: String): String {
    return DEEP_LINK_REGEX.replace(text, "").replace(Regex("""\s{2,}"""), " ").trim()
}

private fun openExternalUri(context: Context, url: String, appName: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "未安装$appName 或无法打开该链接", Toast.LENGTH_SHORT).show()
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
            blocks.add(MdBlock.CodeBlock(sb.toString()))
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
