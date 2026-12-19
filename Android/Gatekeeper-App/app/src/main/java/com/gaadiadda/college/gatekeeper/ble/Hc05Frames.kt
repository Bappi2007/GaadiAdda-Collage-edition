package com.gaadiadda.college.gatekeeper.ble

/** RFCOMM chunks can contain part of a line or several lines. Never guess a UID at a chunk boundary. */
internal class Hc05Frames {
    private val line = StringBuilder()
    private var invalid = false
    val incomplete get() = invalid || line.isNotBlank()

    // Discard the rest of a timed-out line too. Its suffix must never identify a card.
    fun discardPartial() {
        line.clear()
        invalid = true
    }

    fun feed(bytes: ByteArray, count: Int, onFrame: (String?) -> Unit) {
        for (i in 0 until count) {
            val ch = bytes[i].toInt().toChar()
            when {
                ch == '\r' || ch == '\n' -> {
                    if (incomplete) onFrame(if (invalid) null else normalize(line.toString()))
                    line.clear()
                    invalid = false
                }
                line.length >= 80 || (ch !in ' '..'~' && ch != '\t') -> invalid = true
                !invalid -> line.append(ch)
            }
        }
    }

    companion object {
        private val label = Regex("""^(?:card\s+)?uid\s*[:=]\s*""", RegexOption.IGNORE_CASE)
        private val hex = Regex("""[0-9A-Fa-f]{2}(?:[ \t:-]*[0-9A-Fa-f]{2}){0,9}""")

        fun normalize(raw: String?): String? {
            val value = raw?.trim()?.replaceFirst(label, "") ?: return null
            if (!hex.matches(value)) return null
            return value.filter { it.isLetterOrDigit() }.uppercase()
        }
    }
}
