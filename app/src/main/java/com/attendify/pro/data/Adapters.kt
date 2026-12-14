package com.attendify.pro.data

import com.attendify.pro.core.UserProfile
import com.attendify.pro.data.local.*
import com.attendify.pro.data.remote.AuditLogger
import com.attendify.pro.data.remote.RemoteStudents
import com.attendify.pro.domain.AttendanceStore
import com.attendify.pro.domain.StudentLookup
import com.attendify.pro.domain.StudentStore
import com.attendify.pro.sync.PendingAttendanceEvent
import com.attendify.pro.sync.SyncStore

class RoomStudentLookup(private val dao: StudentDao) : StudentLookup {
    override suspend fun byToken(token: String) = dao.byToken(token)
    override suspend fun byLrn(lrn: String) = dao.byLrn(lrn)
}

class RoomAttendanceStore(private val dao: AttendanceDao) : AttendanceStore {
    override suspend fun insertIgnore(e: AttendanceEventEntity) = dao.insertIgnore(e) != -1L
    override suspend fun find(schoolId: String, lrn: String, date: String, session: String) = dao.find(schoolId, lrn, date, session)
}

class RoomSyncStore(private val dao: AttendanceDao, private val prefs: LocalPrefs) : SyncStore {
    override suspend fun pending(limit: Int) = dao.pending(limit).map {
        PendingAttendanceEvent(it.eventId, it.schoolId, it.lrn, it.section, it.attendanceDate, it.session,
            it.status, it.scanTimestampMillis, it.deviceId, it.attempts)
    }
    override suspend fun markSynced(eventId: String) = dao.setStatus(eventId, "SYNCED", null)
    override suspend fun markDuplicate(eventId: String) = dao.setStatus(eventId, "DUPLICATE", null)
    override suspend fun markRejected(eventId: String, reason: String) = dao.setStatus(eventId, "REJECTED", reason)
    override suspend fun markRetry(eventId: String, reason: String) = dao.bumpAttempt(eventId, reason)
    override suspend fun recordSyncTime(millis: Long) { prefs.lastSyncMillis = millis }
}

/** Remote write first (server-enforced uniqueness), then refresh the local cache. Admin/teacher actions need network. */
class SyncedStudentStore(
    private val dao: StudentDao, private val remote: RemoteStudents, private val audit: AuditLogger,
    private val profile: () -> UserProfile?, private val deviceId: () -> String
) : StudentStore {
    override suspend fun get(lrn: String) = dao.byLrn(lrn)
    override suspend fun create(s: StudentEntity): Boolean {
        val created = remote.create(s)
        if (created) { dao.upsert(s); audit.log(profile(), deviceId(), "STUDENT_REGISTER", s.lrn) }
        return created
    }
    override suspend fun update(s: StudentEntity) {
        remote.update(s)
        dao.upsert(s)
        audit.log(profile(), deviceId(), "STUDENT_UPDATE", s.lrn, "status=${s.enrollmentStatus};qrRevoked=${s.qrRevoked}")
    }
}
