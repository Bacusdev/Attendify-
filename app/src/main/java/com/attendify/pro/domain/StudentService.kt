package com.attendify.pro.domain

import com.attendify.pro.core.Enrollment
import com.attendify.pro.core.Lrn
import com.attendify.pro.core.QrPayload
import com.attendify.pro.data.local.StudentEntity

data class StudentInput(
    val lrn: String, val firstName: String, val middleName: String?, val lastName: String,
    val gradeLevel: String, val section: String, val schoolYear: String
)

interface StudentStore {
    suspend fun get(lrn: String): StudentEntity?
    /** Must be atomic and unique across devices: false if the LRN already exists anywhere. */
    suspend fun create(s: StudentEntity): Boolean
    suspend fun update(s: StudentEntity)
}

class StudentService(
    private val store: StudentStore,
    private val schoolId: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val tokenGen: () -> String = { QrPayload.newToken() }
) {
    fun validate(i: StudentInput): String? = when {
        !Lrn.isValid(i.lrn) -> "LRN must be exactly 12 numeric digits"
        i.firstName.isBlank() -> "First name is required"
        i.lastName.isBlank() -> "Last name is required"
        i.gradeLevel.isBlank() -> "Grade level is required"
        i.section.isBlank() -> "Section is required"
        i.schoolYear.isBlank() -> "School year is required"
        else -> null
    }

    suspend fun register(i: StudentInput): Result<StudentEntity> {
        validate(i)?.let { return Result.failure(IllegalArgumentException(it)) }
        val s = StudentEntity(
            lrn = i.lrn, schoolId = schoolId, firstName = i.firstName.trim(),
            middleName = i.middleName?.trim()?.ifBlank { null }, lastName = i.lastName.trim(),
            gradeLevel = i.gradeLevel.trim(), section = i.section.trim(), schoolYear = i.schoolYear.trim(),
            photoUri = null, enrollmentStatus = Enrollment.ENROLLED, qrToken = tokenGen(),
            qrRevoked = false, updatedAtMillis = clock()
        )
        return try {
            if (store.create(s)) Result.success(s)
            else Result.failure(IllegalStateException("LRN ${i.lrn} is already registered"))
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun edit(i: StudentInput): Result<StudentEntity> {
        validate(i)?.let { return Result.failure(IllegalArgumentException(it)) }
        val cur = store.get(i.lrn) ?: return Result.failure(IllegalStateException("Student not found"))
        return save(cur.copy(
            firstName = i.firstName.trim(), middleName = i.middleName?.trim()?.ifBlank { null },
            lastName = i.lastName.trim(), gradeLevel = i.gradeLevel.trim(), section = i.section.trim(),
            schoolYear = i.schoolYear.trim()
        ))
    }

    suspend fun regenerateQr(lrn: String) = mutate(lrn) { it.copy(qrToken = tokenGen(), qrRevoked = false) }
    suspend fun setQrRevoked(lrn: String, revoked: Boolean) = mutate(lrn) { it.copy(qrRevoked = revoked) }
    suspend fun setEnrollment(lrn: String, enrolled: Boolean) =
        mutate(lrn) { it.copy(enrollmentStatus = if (enrolled) Enrollment.ENROLLED else Enrollment.INACTIVE) }

    private suspend fun mutate(lrn: String, f: (StudentEntity) -> StudentEntity): Result<StudentEntity> {
        val cur = store.get(lrn) ?: return Result.failure(IllegalStateException("Student not found"))
        return save(f(cur))
    }

    private suspend fun save(s: StudentEntity): Result<StudentEntity> = try {
        val updated = s.copy(updatedAtMillis = clock())
        store.update(updated); Result.success(updated)
    } catch (e: Exception) { Result.failure(e) }
}
