package com.attendify.pro.domain

import com.attendify.pro.core.Lrn

data class CsvRowError(val line: Int, val message: String)
data class CsvParseResult(val rows: List<StudentInput>, val errors: List<CsvRowError>)

/** Header: lrn,first_name,middle_name,last_name,grade_level,section,school_year (middle_name optional). */
object CsvStudentParser {
    private val REQUIRED = listOf("lrn", "first_name", "last_name", "grade_level", "section", "school_year")

    fun parse(text: String): CsvParseResult {
        val lines = text.removePrefix("\uFEFF").lines().withIndex().filter { it.value.isNotBlank() }
        if (lines.isEmpty()) return CsvParseResult(emptyList(), listOf(CsvRowError(1, "File is empty")))
        val header = splitLine(lines.first().value).map { it.trim().lowercase() }
        val missing = REQUIRED.filter { it !in header }
        if (missing.isNotEmpty()) return CsvParseResult(emptyList(), listOf(CsvRowError(1, "Missing columns: ${missing.joinToString()}")))
        val col = header.withIndex().associate { it.value to it.index }

        val rows = mutableListOf<StudentInput>()
        val errors = mutableListOf<CsvRowError>()
        val seen = HashSet<String>()
        for ((idx, raw) in lines.drop(1)) {
            val f = splitLine(raw)
            fun get(name: String) = col[name]?.let { f.getOrNull(it) }?.trim().orEmpty()
            val lrn = get("lrn")
            val err = when {
                !Lrn.isValid(lrn) -> "Invalid LRN (must be exactly 12 digits)"
                !seen.add(lrn) -> "Duplicate LRN in file"
                REQUIRED.any { get(it).isBlank() } -> "Missing required value"
                else -> null
            }
            if (err != null) errors += CsvRowError(idx + 1, err)
            else rows += StudentInput(lrn, get("first_name"), get("middle_name").ifBlank { null }, get("last_name"),
                get("grade_level"), get("section"), get("school_year"))
        }
        return CsvParseResult(rows, errors)
    }

    internal fun splitLine(line: String): List<String> {
        val out = mutableListOf<String>(); val cur = StringBuilder(); var q = false; var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && q && line.getOrNull(i + 1) == '"' -> { cur.append('"'); i++ }
                c == '"' -> q = !q
                c == ',' && !q -> { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out
    }
}
