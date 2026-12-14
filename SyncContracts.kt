package com.attendify.pro.sync

data class PendingAttendanceEvent(
    val eventId: String, val schoolId: String, val lrn: String, val section: String,
    val attendanceDate: String, val session: String, val status: String,
    val scanTimestampMillis: Long, val deviceId: String, val attempts: Int
)

object AttendanceKey {
    private val LRN = Regex("[0-9]{12}")
    /** Deterministic key: LRN + date + session. The school is part of the Firestore path. */
    fun of(lrn: String, date: String, session: String): String {
        require(LRN.matches(lrn)) { "LRN must be exactly 12 digits" }
        return "${lrn}_${date}_${session.uppercase()}"
    }
}

sealed interface UploadResult {
    data object Uploaded : UploadResult
    data object Duplicate : UploadResult
    data class Rejected(val reason: String) : UploadResult
    data class Transient(val reason: String) : UploadResult
}

/** Nothing behind this interface may delete events. */
interface SyncStore {
    suspend fun pending(limit: Int): List<PendingAttendanceEvent>
    suspend fun markSynced(eventId: String)
    suspend fun markDuplicate(eventId: String)
    suspend fun markRejected(eventId: String, reason: String)
    suspend fun markRetry(eventId: String, reason: String)
    suspend fun recordSyncTime(millis: Long)
}

interface RemoteAttendanceGateway { suspend fun upload(event: PendingAttendanceEvent): UploadResult }
