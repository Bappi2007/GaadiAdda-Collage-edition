package com.gaadiadda.college.gatekeeper.domain

/**
 * Pure Kotlin Indian vehicle registration number extractor, OCR normalizer & validator.
 *
 * Supports:
 * - Standard State/UT series: e.g. MH12AB1234, KA01M1234, DL4CAF1234, GJ051234
 * - Bharat (BH) series:       e.g. 22BH1234AA, 24BH0001A
 * - Two-line stacked plates:  e.g. ["MH 12", "AB 1234"]
 *
 * Never authorizes access — used solely to assist gatekeepers with read-only local plate lookup
 * and non-student/visitor vehicle screening.
 */
object IndianPlateParser {

    val VALID_STATE_CODES: Set<String> = setOf(
        "AN", "AP", "AR", "AS", "BR", "CG", "CH", "DD", "DL", "DN",
        "GA", "GJ", "HP", "HR", "JH", "JK", "KA", "KL", "LA", "LD",
        "MH", "ML", "MN", "MP", "MZ", "NL", "OD", "OR", "PB", "PY",
        "RJ", "SK", "TG", "TN", "TR", "TS", "UA", "UK", "UP", "WB",
    )

    private val STATE_PLATE_REGEX = Regex("^([A-Z]{2})([0-9]{2})([A-Z]{0,3})([0-9]{4})$")
    private val DL_SINGLE_RTO_REGEX = Regex("^(DL)([0-9]{1})([A-Z]{1,3})([0-9]{4})$")
    private val BH_PLATE_REGEX = Regex("^([0-9]{2})(BH)([0-9]{4})([A-Z]{1,2})$")

    data class ParsedPlate(
        val plateNormalized: String,
        val plateDisplay: String,
        val seriesType: String, // STATE | BH
        val confidenceScore: Int, // higher = cleaner exact match with fewer OCR corrections
        val correctedFromOcr: Boolean,
    )

    /**
     * Normalizes a manually typed plate (no aggressive digit/letter guessing so typos stay visible).
     */
    fun normalizeManual(raw: String): ParsedPlate? {
        val compact = cleanCompact(raw)
        return matchExact(compact, corrections = 0)
    }

    /**
     * Extracts the highest-confidence valid Indian plate from raw ML Kit OCR text lines.
     */
    fun extractBestPlate(lines: List<String>): ParsedPlate? =
        extractCandidates(lines).firstOrNull()

    /**
     * Returns all distinct valid plate candidates ordered by confidence score descending.
     */
    fun extractCandidates(lines: List<String>): List<ParsedPlate> {
        val rawTokens = mutableListOf<String>()
        val cleanedLines = lines
            .map { stripPlateStickers(it) }
            .filter { it.isNotBlank() }

        for (i in cleanedLines.indices) {
            val single = cleanCompact(cleanedLines[i])
            if (single.length in 7..13) {
                rawTokens.add(single)
            }
            // Also evaluate sliding windows of whitespace-separated chunks inside a noisy line.
            val parts = cleanedLines[i].split(Regex("\\s+")).filter { it.isNotBlank() }
            if (parts.size in 2..5) {
                rawTokens.add(cleanCompact(parts.joinToString("")))
            }
            // Support 2-line stacked number plates (e.g. "MH 12" followed by "AB 1234").
            if (i + 1 < cleanedLines.size) {
                val combined = cleanCompact(cleanedLines[i] + cleanedLines[i + 1])
                if (combined.length in 7..12) {
                    rawTokens.add(combined)
                }
            }
        }

        val bestByNormalized = mutableMapOf<String, ParsedPlate>()
        for (token in rawTokens) {
            if (token.length < 7 || token.length > 12) continue
            // Try exact first, then positional OCR confusion repair.
            val exact = matchExact(token, corrections = 0)
            if (exact != null) {
                val prev = bestByNormalized[exact.plateNormalized]
                if (prev == null || exact.confidenceScore > prev.confidenceScore) {
                    bestByNormalized[exact.plateNormalized] = exact
                }
                continue
            }
            val repaired = repairAndMatch(token)
            if (repaired != null) {
                val prev = bestByNormalized[repaired.plateNormalized]
                if (prev == null || repaired.confidenceScore > prev.confidenceScore) {
                    bestByNormalized[repaired.plateNormalized] = repaired
                }
            }
        }
        return bestByNormalized.values.sortedByDescending { it.confidenceScore }
    }

    private fun stripPlateStickers(line: String): String {
        val up = line.uppercase()
            .replace(Regex("[^A-Z0-9\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        // Drop standalone HSRP "IND" prefix token only (never touch plates containing IND inside? none do).
        return if (up == "IND" || up == "INDIA") {
            ""
        } else {
            up.removePrefix("IND ").trim()
        }
    }

    private fun cleanCompact(raw: String): String =
        raw.uppercase().replace(Regex("[^A-Z0-9]"), "")

    private fun matchExact(compact: String, corrections: Int): ParsedPlate? {
        val bh = BH_PLATE_REGEX.matchEntire(compact)
        if (bh != null) {
            val (yy, bhTag, num, alpha) = bh.destructured
            val year = yy.toIntOrNull() ?: return null
            if (year !in 21..99) return null // BH series introduced in 2021
            val display = "$yy $bhTag $num $alpha"
            val score = 100 - corrections * 8
            return ParsedPlate(compact, display, "BH", score, corrections > 0)
        }

        val dl = DL_SINGLE_RTO_REGEX.matchEntire(compact)
        if (dl != null) {
            val (st, rto, series, num) = dl.destructured
            val display = "$st ${rto}$series $num"
            val score = 96 - corrections * 8
            return ParsedPlate(compact, display, "STATE", score, corrections > 0)
        }

        val stMatch = STATE_PLATE_REGEX.matchEntire(compact)
        if (stMatch != null) {
            val (st, rto, series, num) = stMatch.destructured
            if (st !in VALID_STATE_CODES) return null
            val display = if (series.isEmpty()) "$st $rto $num" else "$st $rto $series $num"
            val score = 100 - corrections * 8
            return ParsedPlate(compact, display, "STATE", score, corrections > 0)
        }
        return null
    }

    /**
     * Applies conservative positional OCR repairs (max 2 edits) so e.g.
     * "MHI2AB1234" -> "MH12AB1234" or "MH12AB123O" -> "MH12AB1230".
     */
    private fun repairAndMatch(token: String): ParsedPlate? {
        // 1. Check BH pattern positions: [DD][LL][DDDD][L{1,2}]
        if (token.length in 9..10) {
            val chars = token.toCharArray()
            var edits = 0
            for (i in 0..1) {
                toDigit(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            for (i in 2..3) {
                toLetter(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            for (i in 4..7) {
                toDigit(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            for (i in 8 until chars.size) {
                toLetter(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            if (edits in 1..2) {
                val res = matchExact(String(chars), edits)
                if (res != null) return res
            }
        }

        // 2. Check State/UT pattern: [LL][DD][L{0,3}][DDDD]
        if (token.length in 8..11) {
            val chars = token.toCharArray()
            var edits = 0
            for (i in 0..1) {
                toLetter(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            for (i in 2..3) {
                toDigit(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            val last4Start = chars.size - 4
            for (i in 4 until last4Start) {
                toLetter(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            for (i in last4Start until chars.size) {
                toDigit(chars[i])?.let { if (it != chars[i]) { chars[i] = it; edits++ } }
            }
            if (edits in 1..2) {
                val res = matchExact(String(chars), edits)
                if (res != null) return res
            }
        }
        return null
    }

    private fun toDigit(c: Char): Char? = when (c) {
        in '0'..'9' -> c
        'O', 'Q', 'D' -> '0'
        'I', 'L' -> '1'
        'Z' -> '2'
        'S' -> '5'
        'G' -> '6'
        'B' -> '8'
        else -> null
    }

    private fun toLetter(c: Char): Char? = when (c) {
        in 'A'..'Z' -> c
        '0' -> 'O'
        '1' -> 'I'
        '2' -> 'Z'
        '5' -> 'S'
        '6' -> 'G'
        '8' -> 'B'
        else -> null
    }
}
