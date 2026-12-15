package com.attendify.pro.core

/** Philippine DepEd Learner Reference Number: exactly 12 digits, always a String. */
object Lrn {
    private val PATTERN = Regex("[0-9]{12}")
    fun isValid(value: String?): Boolean = value != null && PATTERN.matches(value)

    private val EMBEDDED = Regex("(?<!\\d)\\d{12}(?!\\d)")
    private val SEPARATORS = Regex("[\\s-]")

    /**
     * Finds a 12-digit LRN inside scanned text: a plain LRN barcode ("123456789012"), an LRN with
     * spaces or hyphens ("1234-5678-9012"), or text that contains one. Returns null if none.
     */
    fun find(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val t = text.trim()
        if (isValid(t)) return t
        EMBEDDED.find(t)?.let { return it.value }
        for (line in t.lines()) EMBEDDED.find(line.replace(SEPARATORS, ""))?.let { return it.value }
        return null
    }
    fun requireValid(value: String): String {
        require(isValid(value)) { "LRN must be exactly 12 numeric digits" }
        return value
    }
}
