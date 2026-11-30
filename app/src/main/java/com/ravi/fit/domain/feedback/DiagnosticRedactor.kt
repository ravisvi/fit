package com.ravi.fit.domain.feedback

/**
 * Strictly redacts API keys, GitHub Personal Access Tokens, bearer headers, and auth query/JSON
 * secrets from diagnostic previews and outbound feedback payloads before leaving the device.
 */
object DiagnosticRedactor {
    private const val REDACTED_PLACEHOLDER: String = "[REDACTED]"

    private val GOOGLE_API_KEY_REGEX: Regex = Regex("(AIza[0-9A-Za-z_\\-]{10,}|AQ\\.[0-9A-Za-z_\\-]{10,})")
    private val GITHUB_TOKEN_REGEX: Regex = Regex("(ghp_[0-9A-Za-z_]{10,}|github_pat_[0-9A-Za-z_]{10,}|gho_[0-9A-Za-z_]{10,})")
    private val AUTH_HEADER_REGEX: Regex = Regex(
        pattern = "(?i)(authorization|x-goog-api-key)\\s*[:=]\\s*(?:bearer\\s+|token\\s+)?[^\\s,;\"'\\n]+",
    )
    private val BEARER_TOKEN_REGEX: Regex = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._\\-]{8,}")
    private val KEY_VALUE_TOKEN_REGEX: Regex = Regex(
        pattern = "(?i)(\"?(?:access_token|api_key|apiKey|token|pat)\"?\\s*[:=]\\s*\"?)([^\\s,\"'&\\n]+)(\"?)",
    )

    /**
     * Returns [rawText] with all recognized secret tokens and authorization headers replaced by
     * `[REDACTED]`.
     *
     * @param rawText Arbitrary diagnostic log, error string, or user/system payload text.
     * @return Sanitized text safe for UI preview, GitHub Issues, and Android Share Sheet output.
     */
    fun redact(rawText: String): String {
        if (rawText.isEmpty()) return rawText
        var sanitized = GOOGLE_API_KEY_REGEX.replace(rawText, REDACTED_PLACEHOLDER)
        sanitized = GITHUB_TOKEN_REGEX.replace(sanitized, REDACTED_PLACEHOLDER)
        sanitized = AUTH_HEADER_REGEX.replace(sanitized) { match ->
            val headerName = match.groupValues[1]
            "$headerName: $REDACTED_PLACEHOLDER"
        }
        sanitized = BEARER_TOKEN_REGEX.replace(sanitized, "Bearer $REDACTED_PLACEHOLDER")
        sanitized = KEY_VALUE_TOKEN_REGEX.replace(sanitized) { match ->
            "${match.groupValues[1]}$REDACTED_PLACEHOLDER${match.groupValues[3]}"
        }
        return sanitized
    }
}
