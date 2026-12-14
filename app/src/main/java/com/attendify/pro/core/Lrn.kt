package com.attendify.pro.core

/** Philippine DepEd Learner Reference Number: exactly 12 digits, always a String. */
object Lrn {
    private val PATTERN = Regex("[0-9]{12}")
    fun isValid(value: String?): Boolean = value != null && PATTERN.matches(value)
    fun requireValid(value: String): String {
        require(isValid(value)) { "LRN must be exactly 12 numeric digits" }
        return value
    }
}
