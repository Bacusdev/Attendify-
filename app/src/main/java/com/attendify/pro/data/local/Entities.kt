package com.attendify.pro.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "students", indices = [Index(value = ["qrToken"], unique = true), Index("section")])
data class StudentEntity(
    @PrimaryKey val lrn: String,            // STRING, never integer
    val schoolId: String,
    val firstName: String,
    val middleName: String?,
    val lastName: String,
    val gradeLevel: String,
    val section: String,
    val schoolYear: String,
    val photoUri: String?,
    val enrollmentStatus: String,
    val qrToken: String,
    val qrRevoked: Boolean,
    val updatedAtMillis: Long
)

fun StudentEntity.displayName(): String =
    listOfNotNull(firstName, middleName?.takeIf { it.isNotBlank() }, lastName).joinToString(" ")

/** One row per (school, LRN, date, session): enforced by the unique index. */
@Entity(
    tableName = "attendance_events",
    indices = [Index(value = ["schoolId", "lrn", "attendanceDate", "session"], unique = true), Index("syncStatus")]
)
data class AttendanceEventEntity(
    @PrimaryKey val eventId: String,
    val schoolId: String,
    val lrn: String,
    val section: String,
    val attendanceDate: String,
    val session: String,
    val status: String,
    val scanTimestampMillis: Long,
    val deviceId: String,
    val syncStatus: String,   // PENDING | SYNCED | DUPLICATE | REJECTED
    val attempts: Int = 0,
    val lastError: String? = null
)

@Entity(tableName = "session_state")
data class SessionStateEntity(
    @PrimaryKey val id: String, // "<date>_<SESSION>"
    val schoolId: String,
    val closed: Boolean
)

data class StatusCount(val status: String, val count: Int)
