package com.ravi.fit.data.feedback

import com.ravi.fit.domain.feedback.DiagnosticEvent
import com.ravi.fit.domain.feedback.DiagnosticRedactor

/**
 * Bounded thread-safe in-memory ring buffer storing recent non-PII application diagnostic events
 * for in-app bug and feedback reports. Every recorded message is scrubbed via [DiagnosticRedactor]
 * at ingestion time so raw secrets never enter memory logs.
 *
 * @property maxEntries Maximum retained events before evicting the oldest entries.
 * @property clockMillis Wall-clock UTC epoch supplier stamping recorded events.
 */
class DiagnosticLogBuffer(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val entries: ArrayDeque<DiagnosticEvent> = ArrayDeque(maxEntries)

    /**
     * Appends a redacted [DiagnosticEvent] labeled with [tag] and [message], evicting the oldest
     * entry when [maxEntries] is exceeded.
     *
     * @param tag Short subsystem category (e.g., `"nav"`, `"strength"`, `"runs"`).
     * @param message Event or error summary text to sanitize and store.
     */
    @Synchronized
    fun record(tag: String, message: String) {
        val cleanTag = DiagnosticRedactor.redact(tag.trim()).ifEmpty { DEFAULT_TAG }
        val cleanMessage = DiagnosticRedactor.redact(message.trim())
        if (cleanMessage.isEmpty()) return
        if (entries.size >= maxEntries) {
            entries.removeFirst()
        }
        entries.addLast(
            DiagnosticEvent(
                timestampEpochMillis = clockMillis(),
                tag = cleanTag,
                message = cleanMessage,
            ),
        )
    }

    /**
     * Returns an immutable chronological copy of all buffered [DiagnosticEvent] entries.
     */
    @Synchronized
    fun snapshot(): List<DiagnosticEvent> = entries.toList()

    /**
     * Removes all buffered diagnostic events.
     */
    @Synchronized
    fun clear() {
        entries.clear()
    }

    /**
     * Capacity and fallback tag constants for [DiagnosticLogBuffer].
     */
    companion object {
        /** Default maximum number of retained in-memory diagnostic events. */
        const val DEFAULT_MAX_ENTRIES: Int = 60

        private const val DEFAULT_TAG: String = "app"
    }
}
