package com.attendify.pro.domain

import com.attendify.pro.core.*
import com.attendify.pro.data.local.AttendanceEventEntity
import com.attendify.pro.data.local.StudentEntity
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

interface StudentLookup {
    suspend fun byToken(token: String): StudentEntity?
    suspend fun byLrn(lrn: String): StudentEntity?
}

interface AttendanceStore {
    /** true if inserted, false if the unique key already exists. */
    suspend fun insertIgnore(e: AttendanceEventEntity): Boolean
    suspend fun find(schoolId: String, lrn: String, date: String, session: String): AttendanceEventEntity?
}

data class ScanContext(val schoolId: String, val deviceId: String, val deviceSection: String, val profile: UserProfile?)

enum class RejectReason { INVALID_QR, INVALID_LRN, UNKNOWN_STUDENT, QR_REVOKED, NOT_ENROLLED, WRONG_SECTION }

sealed interface ScanResult {
    data class Recorded(val student: StudentEntity, val status: String, val session: String) : ScanResult
    data class AlreadyRecorded(val student: StudentEntity, val existingStatus: String, val session: String) : ScanResult
    data class Rejected(val reason: RejectReason, val student: StudentEntity? = null) : ScanResult
}

/** Works entirely against local storage: no network is needed to recognise or record a scan. */
class ScanProcessor(
    private val students: StudentLookup,
    private val attendance: AttendanceStore,
    private val context: () -> ScanContext,
    private val policy: SessionPolicy = SessionPolicy(),
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now(ZoneId.of("Asia/Manila")) },
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    suspend fun scanQr(raw: String?): ScanResult {
        val decoded = QrPayload.decode(raw)
        if (decoded !is QrPayload.Decoded.Valid) return ScanResult.Rejected(RejectReason.INVALID_QR)
        val student = students.byToken(decoded.token) ?: return ScanResult.Rejected(RejectReason.UNKNOWN_STUDENT)
        if (student.qrRevoked) return ScanResult.Rejected(RejectReason.QR_REVOKED, student)
        return record(student)
    }

    /**
     * Entry point for the camera (QR, ID barcode or printed number read by OCR).
     * An Attendify QR is matched by its token; anything else is checked for a 12-digit LRN,
     * so ordinary school ID barcodes and printed LRNs are identified too.
     */
    suspend fun scanAny(raw: String?): ScanResult {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ScanResult.Rejected(RejectReason.INVALID_QR)
        if (QrPayload.decode(text) is QrPayload.Decoded.Valid) return scanQr(text)
        val lrn = Lrn.find(text) ?: return ScanResult.Rejected(RejectReason.INVALID_QR)
        return scanManualLrn(lrn)
    }

    suspend fun scanManualLrn(input: String): ScanResult {
        val lrn = input.trim()
        if (!Lrn.isValid(lrn)) return ScanResult.Rejected(RejectReason.INVALID_LRN)
        val student = students.byLrn(lrn) ?: return ScanResult.Rejected(RejectReason.UNKNOWN_STUDENT)
        return record(student)
    }

    private suspend fun record(s: StudentEntity): ScanResult {
        val ctx = context()
        if (s.enrollmentStatus != Enrollment.ENROLLED) return ScanResult.Rejected(RejectReason.NOT_ENROLLED, s)
        if (ctx.deviceSection.isNotBlank() && !ctx.deviceSection.equals(s.section, ignoreCase = true))
            return ScanResult.Rejected(RejectReason.WRONG_SECTION, s)
        if (ctx.profile != null && !Permissions.canRecordInSection(ctx.profile, s.section))
            return ScanResult.Rejected(RejectReason.WRONG_SECTION, s)

        val now = clock()
        val session = policy.sessionAt(now.toLocalTime())
        val date = now.toLocalDate().toString()

        attendance.find(ctx.schoolId, s.lrn, date, session)?.let {
            return ScanResult.AlreadyRecorded(s, it.status, session)
        }
        val status = policy.statusAt(session, now.toLocalTime())
        val event = AttendanceEventEntity(
            eventId = newId(), schoolId = ctx.schoolId, lrn = s.lrn, section = s.section,
            attendanceDate = date, session = session, status = status,
            scanTimestampMillis = now.toInstant().toEpochMilli(), deviceId = ctx.deviceId, syncStatus = "PENDING"
        )
        if (!attendance.insertIgnore(event)) {
            val existing = attendance.find(ctx.schoolId, s.lrn, date, session)
            return ScanResult.AlreadyRecorded(s, existing?.status ?: status, session)
        }
        return ScanResult.Recorded(s, status, session)
    }
}
