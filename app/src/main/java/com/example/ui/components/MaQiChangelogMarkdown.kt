package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MazzardFontFamily

private sealed interface ChangelogBlock {
    data class Heading(val text: String, val level: Int) : ChangelogBlock
    data class Bullet(val text: String) : ChangelogBlock
    data class Quote(val text: String) : ChangelogBlock
    data class Paragraph(val text: String) : ChangelogBlock
}

/**
 * Lightweight GitHub-style markdown changelog renderer adapted from Mochy-Music's ChangelogMarkdown.
 * Supports headings, bullets, blockquotes, bold, italic, inline code, and markdown links.
 * Any unrecognized syntax is rendered as plain text rather than dropped.
 */
@Composable
fun MaQiChangelogMarkdown(
    markdown: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    bodyColor: Color = Color(0xFFCBD5E1)
) {
    val blocks = remember(markdown) { parseChangelogBlocks(markdown) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is ChangelogBlock.Heading -> {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildInlineMarkdown(block.text, accentColor, Color.White),
                        color = Color.White,
                        fontSize = when (block.level) {
                            1 -> 15.sp
                            2 -> 13.5.sp
                            else -> 12.5.sp
                        },
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }

                is ChangelogBlock.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            color = accentColor.copy(alpha = 0.92f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = buildInlineMarkdown(block.text, accentColor, bodyColor),
                            color = bodyColor,
                            fontSize = 12.5.sp,
                            lineHeight = 17.5.sp,
                            fontFamily = MazzardFontFamily,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is ChangelogBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(16.dp)
                                .background(accentColor.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = buildInlineMarkdown(block.text, accentColor, Color(0xFFB4BCC9)),
                            color = Color(0xFFB4BCC9),
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            fontStyle = FontStyle.Italic,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }

                is ChangelogBlock.Paragraph -> {
                    Text(
                        text = buildInlineMarkdown(block.text, accentColor, bodyColor),
                        color = bodyColor,
                        fontSize = 12.5.sp,
                        lineHeight = 17.5.sp,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }
    }
}

private fun parseChangelogBlocks(raw: String): List<ChangelogBlock> {
    val lines = raw.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() && !it.startsWith("<img", ignoreCase = true) }

    if (lines.isEmpty()) {
        return listOf(
            ChangelogBlock.Bullet("Faster playback and improved stability."),
            ChangelogBlock.Bullet("Polished UI, animations, and smoother navigation."),
            ChangelogBlock.Bullet("Bug fixes and performance updates.")
        )
    }

    return lines.map { line ->
        when {
            line.startsWith("### ") -> ChangelogBlock.Heading(line.removePrefix("### ").trim(), 3)
            line.startsWith("## ") -> ChangelogBlock.Heading(line.removePrefix("## ").trim(), 2)
            line.startsWith("# ") -> ChangelogBlock.Heading(line.removePrefix("# ").trim(), 1)
            line.startsWith("> ") -> ChangelogBlock.Quote(line.removePrefix("> ").trim())
            line.startsWith("• ") -> ChangelogBlock.Bullet(line.removePrefix("• ").trim())
            line.startsWith("•") -> ChangelogBlock.Bullet(line.substring(1).trim())
            line.startsWith("- ") -> ChangelogBlock.Bullet(line.removePrefix("- ").trim())
            line.startsWith("* ") -> ChangelogBlock.Bullet(line.removePrefix("* ").trim())
            else -> ChangelogBlock.Paragraph(line)
        }
    }
}

private val InlineTokenRegex = Regex(
    """\[([^\]]+)]\((https?://[^)\s]+)\)|\*\*([^*]+)\*\*|`([^`]+)`|\*([^*]+)\*"""
)

private fun buildInlineMarkdown(
    text: String,
    accentColor: Color,
    defaultColor: Color
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in InlineTokenRegex.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val linkLabel = match.groupValues[1]
        val linkUrl = match.groupValues[2]
        val boldText = match.groupValues[3]
        val codeText = match.groupValues[4]
        val italicText = match.groupValues[5]

        when {
            linkLabel.isNotEmpty() && linkUrl.isNotEmpty() -> {
                withLink(
                    LinkAnnotation.Url(
                        url = linkUrl,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = accentColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    )
                ) {
                    append(linkLabel)
                }
            }
            boldText.isNotEmpty() -> {
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                    append(boldText)
                }
            }
            codeText.isNotEmpty() -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = Color.White.copy(alpha = 0.09f),
                        color = accentColor.copy(alpha = 0.95f),
                        fontSize = 11.5.sp
                    )
                ) {
                    append(" $codeText ")
                }
            }
            italicText.isNotEmpty() -> {
                withStyle(SpanStyle(color = defaultColor, fontStyle = FontStyle.Italic)) {
                    append(italicText)
                }
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}
