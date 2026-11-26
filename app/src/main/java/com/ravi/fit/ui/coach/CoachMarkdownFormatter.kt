package com.ravi.fit.ui.coach

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Lightweight Compose text formatter turning Gemini Coach markdown bullets (`- `, `* `) and
 * inline `**bold**` markers into styled [AnnotatedString] spans without exposing raw syntax tokens.
 */
object CoachMarkdownFormatter {
    private const val BOLD_DELIMITER: String = "**"
    private const val BOLD_DELIMITER_LENGTH: Int = 2
    private const val DASH_BULLET_PREFIX: String = "- "
    private const val STAR_BULLET_PREFIX: String = "* "
    private const val RENDERED_BULLET_PREFIX: String = "• "
    private const val NOT_FOUND_INDEX: Int = -1
    private const val START_INDEX: Int = 0

    /**
     * Converts [raw] markdown-lite coach prose into an [AnnotatedString] with bolded `**spans**`
     * and clean `• ` list bullets while keeping all plain words intact for accessibility and UI tests.
     *
     * @param raw Raw message content from the user or Gemini Coach response.
     * @return Styled [AnnotatedString] ready for Jetpack Compose `Text`.
     */
    fun format(raw: String): AnnotatedString {
        if (raw.isEmpty()) return AnnotatedString("")
        val normalizedLines = raw.split('\n').map(::normalizeBulletPrefix)
        return buildAnnotatedString {
            normalizedLines.forEachIndexed { index, line ->
                appendFormattedLine(line)
                if (index < normalizedLines.lastIndex) {
                    append('\n')
                }
            }
        }
    }

    /**
     * Replaces a leading `- ` or `* ` markdown list marker with `• ` while preserving indentation.
     *
     * @param line Single line of coach text.
     * @return Line with bullet prefix normalized, or [line] unchanged when not a bullet.
     */
    private fun normalizeBulletPrefix(line: String): String {
        val trimmedStart = line.trimStart()
        val indent = line.substring(START_INDEX, line.length - trimmedStart.length)
        return when {
            trimmedStart.startsWith(DASH_BULLET_PREFIX) ->
                "$indent$RENDERED_BULLET_PREFIX${trimmedStart.removePrefix(DASH_BULLET_PREFIX)}"
            trimmedStart.startsWith(STAR_BULLET_PREFIX) ->
                "$indent$RENDERED_BULLET_PREFIX${trimmedStart.removePrefix(STAR_BULLET_PREFIX)}"
            else -> line
        }
    }

    /**
     * Appends a single [line] to this [AnnotatedString.Builder], converting paired `**bold**`
     * delimiters into [FontWeight.Bold] spans.
     *
     * @param line Bullet-normalized line to append.
     */
    private fun AnnotatedString.Builder.appendFormattedLine(line: String) {
        var cursor = START_INDEX
        while (cursor < line.length) {
            val openIndex = line.indexOf(BOLD_DELIMITER, cursor)
            if (openIndex == NOT_FOUND_INDEX) {
                append(line.substring(cursor))
                return
            }
            val closeIndex = line.indexOf(BOLD_DELIMITER, openIndex + BOLD_DELIMITER_LENGTH)
            if (closeIndex == NOT_FOUND_INDEX) {
                append(line.substring(cursor))
                return
            }
            if (openIndex > cursor) {
                append(line.substring(cursor, openIndex))
            }
            val boldText = line.substring(openIndex + BOLD_DELIMITER_LENGTH, closeIndex)
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(boldText)
            }
            cursor = closeIndex + BOLD_DELIMITER_LENGTH
        }
    }
}
