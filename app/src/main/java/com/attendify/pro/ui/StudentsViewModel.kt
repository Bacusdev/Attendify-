package com.attendify.pro.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.attendify.pro.AppContainer
import com.attendify.pro.domain.CsvStudentParser
import com.attendify.pro.domain.StudentInput
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class StudentsViewModel(private val c: AppContainer) : ViewModel() {

    val query = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)

    val students = query
        .flatMapLatest { c.db.studentDao().search(it.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun report(r: Result<*>, ok: String) {
        message.value = if (r.isSuccess) ok else (r.exceptionOrNull()?.message ?: "Something went wrong")
    }

    fun save(input: StudentInput, isNew: Boolean) {
        viewModelScope.launch {
            val svc = c.studentService()
            val r = if (isNew) svc.register(input) else svc.edit(input)
            report(r, if (isNew) "Student registered" else "Student updated")
        }
    }

    fun regenerate(lrn: String) {
        viewModelScope.launch {
            report(c.studentService().regenerateQr(lrn), "QR regenerated")
        }
    }

    fun revokeQr(lrn: String) {
        viewModelScope.launch {
            report(c.studentService().setQrRevoked(lrn, true), "QR revoked")
        }
    }

    fun deactivate(lrn: String) {
        viewModelScope.launch {
            report(c.studentService().setEnrollment(lrn, false), "Enrollment deactivated")
        }
    }

    fun importCsv(text: String) {
        viewModelScope.launch {
            val parsed = CsvStudentParser.parse(text)
            val svc = c.studentService()
            var added = 0
            val failed = mutableListOf<String>()
            for (row in parsed.rows) {
                val r = svc.register(row)
                if (r.isSuccess) added++
                else failed += "${row.lrn}: ${r.exceptionOrNull()?.message}"
            }
            val skipped = parsed.errors.size + failed.size
            val firstProblem = parsed.errors.firstOrNull()?.let { "line ${it.line}: ${it.message}" }
                ?: failed.firstOrNull()
            message.value = buildString {
                append("Imported $added")
                if (skipped > 0) append(", skipped $skipped")
                if (firstProblem != null) append(" ($firstProblem)")
            }
        }
    }
}