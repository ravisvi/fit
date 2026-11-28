package com.ravi.fit.ui.coach

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * Lightweight Compose text formatter and renderer turning Gemini Coach markdown headings,
 * bullets (`- `, `* `, `• `), numbered lists, horizontal rules, and inline spans (`***`, `**`, `*`,
 * `` `code` ``) into styled [AnnotatedString] spans while scrubbing any stray delimiter tokens.
 */
object CoachMarkdownFormatter {
    private const val BOLD_ITALIC_DELIMITER: String = "***"
    private const val BOLD_DELIMITER: String = "**"
    private const val ITALIC_CHAR: Char = '*'
    private const val CODE_CHAR: Char = '`'
    private const val TRIPLE_LEN: Int = 3
    private const val DOUBLE_LEN: Int = 2
    private const val SINGLE_LEN: Int = 1
    private const val NOT_FOUND: Int = -1
    private const val START_INDEX: Int = 0
    private val PARAGRAPH_SPACING = 8.dp

    private val HEADING_REGEX = Regex("""^\s*#{1,6}\s+(.*)$""")
    private val BULLET_REGEX = Regex("""^(\s*)[-*•]\s+(.*)$""")
    private val NUMBERED_LIST_REGEX = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
    private val HORIZONTAL_RULE_REGEX = Regex("""^\s*[-*_]{3,}\s*$""")
    private val PARAGRAPH_SPLIT_REGEX = Regex("""\n\s*\n+""")
    private val STRAY_HEADING_REGEX = Regex("""^\s*#{1,6}(?:\s+|$)""")
    private val STRAY_BOUNDARY_STAR_REGEX = Regex("""(?<=^|\s)\*(?=\S)|(?<=\S)\*(?=$|\s)""")

    /**
     * Converts [raw] markdown-lite coach prose into an [AnnotatedString] with styled headings,
     * clean `• ` bullets, numbered list prefixes, inline bold/italic/code spans, and zero raw
     * `**` or `###` delimiter tokens.
     *
     * @param raw Raw message content from the user or Gemini Coach response.
     * @return Styled [AnnotatedString] ready for Jetpack Compose `Text`.
     */
    fun format(raw: String): AnnotatedString {
        if (raw.isEmpty()) return AnnotatedString("")
        val lines = raw.split('\n')
        return buildAnnotatedString {
            lines.forEachIndexed { index, rawLine ->
                appendBlockLine(rawLine)
                if (index < lines.lastIndex) {
                    append('\n')
                }
            }
        }
    }

    /**
     * Renders multi-paragraph coach prose cleanly by splitting on blank lines and formatting each
     * paragraph via [format] with consistent vertical spacing.
     *
     * @param raw Raw markdown-lite reply string.
     * @param textColor Foreground text [Color] applied to each rendered paragraph.
     * @param modifier Optional [Modifier] applied to the outer [Column].
     */
    @Composable
    fun CoachRichMessageBody(
        raw: String,
        textColor: Color,
        modifier: Modifier = Modifier,
    ) {
        val paragraphs = raw
            .split(PARAGRAPH_SPLIT_REGEX)
            .map { part -> part.trim('\n', '\r') }
            .filter { part -> part.isNotBlank() && !HORIZONTAL_RULE_REGEX.matches(part) }
        if (paragraphs.isEmpty()) return
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(PARAGRAPH_SPACING),
        ) {
            paragraphs.forEach { paragraph ->
                Text(
                    text = format(paragraph),
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor,
                )
            }
        }
    }

    /**
     * Parses block-level syntax on [rawLine] (horizontal rule, heading, bullet, numbered list) and
     * delegates inline formatting to [appendInlineFormatted].
     *
     * @param rawLine Single line of coach text.
     */
    private fun AnnotatedString.Builder.appendBlockLine(rawLine: String) {
        if (HORIZONTAL_RULE_REGEX.matches(rawLine)) return
        HEADING_REGEX.matchEntire(rawLine)?.let { match ->
            val headingBody = match.groupValues[1]
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                appendInlineFormatted(headingBody)
            }
            return
        }
        BULLET_REGEX.matchEntire(rawLine)?.let { match ->
            val indent = match.groupValues[1]
            val body = match.groupValues[2]
            append("$indent• ")
            appendInlineFormatted(body)
            return
        }
        NUMBERED_LIST_REGEX.matchEntire(rawLine)?.let { match ->
            val indent = match.groupValues[1]
            val ordinal = match.groupValues[2]
            val body = match.groupValues[3]
            append("$indent$ordinal. ")
            appendInlineFormatted(body)
            return
        }
        appendInlineFormatted(rawLine)
    }

    /**
     * Scans [text] left-to-right for inline `***bold-italic***`, `**bold**`, `*italic*`, and
     * `` `code` `` spans, flushing unmatched text through [scrubStrayDelimiters].
     *
     * @param text Single line body after block-prefix normalization.
     */
    private fun AnnotatedString.Builder.appendInlineFormatted(text: String) {
        val plainBuffer = StringBuilder()
        var plainBufferAtLineStart = true
        var cursor = START_INDEX
        while (cursor < text.length) {
            val matchedEnd = tryConsumeInlineSpan(
                text = text,
                cursor = cursor,
                plainBuffer = plainBuffer,
                plainBufferAtLineStart = plainBufferAtLineStart,
            )
            if (matchedEnd != NOT_FOUND) {
                plainBufferAtLineStart = false
                cursor = matchedEnd
            } else {
                plainBuffer.append(text[cursor])
                cursor += SINGLE_LEN
            }
        }
        flushPlainBuffer(plainBuffer, isAtLineStart = plainBufferAtLineStart)
    }

    /**
     * Attempts to match a paired inline markdown span starting at [cursor] inside [text].
     *
     * @param text Single line body after block-prefix normalization.
     * @param cursor Current character index inside [text].
     * @param plainBuffer Buffer holding preceding unmatched plain characters to flush before styling.
     * @param plainBufferAtLineStart Whether [plainBuffer] begins at column 0 of the line.
     * @return Advanced cursor index after consuming the span, or [NOT_FOUND] when unmatched.
     */
    private fun AnnotatedString.Builder.tryConsumeInlineSpan(
        text: String,
        cursor: Int,
        plainBuffer: StringBuilder,
        plainBufferAtLineStart: Boolean,
    ): Int {
        if (text.startsWith(BOLD_ITALIC_DELIMITER, cursor)) {
            val close = text.indexOf(BOLD_ITALIC_DELIMITER, cursor + TRIPLE_LEN)
            if (close != NOT_FOUND && close > cursor + TRIPLE_LEN) {
                flushPlainBuffer(plainBuffer, isAtLineStart = plainBufferAtLineStart)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                    append(scrubStrayDelimiters(text.substring(cursor + TRIPLE_LEN, close), isAtLineStart = false))
                }
                return close + TRIPLE_LEN
            }
        }
        if (text.startsWith(BOLD_DELIMITER, cursor)) {
            val close = text.indexOf(BOLD_DELIMITER, cursor + DOUBLE_LEN)
            if (close != NOT_FOUND) {
                flushPlainBuffer(plainBuffer, isAtLineStart = plainBufferAtLineStart)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(scrubStrayDelimiters(text.substring(cursor + DOUBLE_LEN, close), isAtLineStart = false))
                }
                return close + DOUBLE_LEN
            }
        }
        if (text[cursor] == CODE_CHAR) {
            val close = text.indexOf(CODE_CHAR, cursor + SINGLE_LEN)
            if (close != NOT_FOUND && close > cursor + SINGLE_LEN) {
                flushPlainBuffer(plainBuffer, isAtLineStart = plainBufferAtLineStart)
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                    append(text.substring(cursor + SINGLE_LEN, close))
                }
                return close + SINGLE_LEN
            }
        }
        if (text[cursor] == ITALIC_CHAR && isValidItalicOpener(text, cursor)) {
            val close = findClosingItalicIndex(text, cursor + SINGLE_LEN)
            if (close != NOT_FOUND) {
                flushPlainBuffer(plainBuffer, isAtLineStart = plainBufferAtLineStart)
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(scrubStrayDelimiters(text.substring(cursor + SINGLE_LEN, close), isAtLineStart = false))
                }
                return close + SINGLE_LEN
            }
        }
        return NOT_FOUND
    }

    /**
     * Checks that an `*` at [index] opens an inline italic span (not preceded by a letter/digit
     * like `3*5` and followed by non-whitespace, non-`*`).
     *
     * @param text Single line body after block-prefix normalization.
     * @param index Character index of the candidate opening `*`.
     */
    private fun isValidItalicOpener(
        text: String,
        index: Int,
    ): Boolean {
        val prev = text.getOrNull(index - SINGLE_LEN)
        if (prev != null && prev.isLetterOrDigit()) return false
        val next = text.getOrNull(index + SINGLE_LEN) ?: return false
        return !next.isWhitespace() && next != ITALIC_CHAR
    }

    /**
     * Finds the matching single `*` closer starting from [searchFrom] bounded by non-whitespace.
     *
     * @param text Single line body after block-prefix normalization.
     * @param searchFrom First character index inside the italic span.
     */
    private fun findClosingItalicIndex(
        text: String,
        searchFrom: Int,
    ): Int {
        var idx = searchFrom
        while (idx < text.length) {
            if (text[idx] == ITALIC_CHAR) {
                val prevOk = idx > searchFrom && !text[idx - SINGLE_LEN].isWhitespace()
                val nextIsStar = text.getOrNull(idx + SINGLE_LEN) == ITALIC_CHAR
                if (prevOk && !nextIsStar) return idx
            }
            idx += SINGLE_LEN
        }
        return NOT_FOUND
    }

    /**
     * Flushes accumulated plain text from [plainBuffer] after scrubbing stray markdown delimiters.
     *
     * @param plainBuffer Buffer containing unmatched plain characters.
     * @param isAtLineStart Whether [plainBuffer] starts at the beginning of the line.
     */
    private fun AnnotatedString.Builder.flushPlainBuffer(
        plainBuffer: StringBuilder,
        isAtLineStart: Boolean,
    ) {
        if (plainBuffer.isEmpty()) return
        append(scrubStrayDelimiters(plainBuffer.toString(), isAtLineStart = isAtLineStart))
        plainBuffer.clear()
    }

    /**
     * Strips unmatched `**`, `***`, stray boundary `*`, and leading `###` markers when [isAtLineStart]
     * is `true` from [plain].
     *
     * @param plain Plain-text slice outside paired markdown spans.
     * @param isAtLineStart `true` only when [plain] begins at column 0 of the current line.
     */
    private fun scrubStrayDelimiters(
        plain: String,
        isAtLineStart: Boolean,
    ): String {
        val strippedDelimiters = plain
            .replace(BOLD_ITALIC_DELIMITER, "")
            .replace(BOLD_DELIMITER, "")
        val headingScrubbed = if (isAtLineStart) {
            strippedDelimiters.replace(STRAY_HEADING_REGEX, "")
        } else {
            strippedDelimiters
        }
        return headingScrubbed.replace(STRAY_BOUNDARY_STAR_REGEX, "")
    }
}

/**
 * Top-level composable helper delegating to [CoachMarkdownFormatter.CoachRichMessageBody].
 *
 * @param raw Raw markdown-lite reply string.
 * @param textColor Foreground text [Color] applied to each rendered paragraph.
 * @param modifier Optional [Modifier] applied to the rendered paragraph container.
 */
@Composable
fun CoachRichMessageBody(
    raw: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    CoachMarkdownFormatter.CoachRichMessageBody(
        raw = raw,
        textColor = textColor,
        modifier = modifier,
    )
}
