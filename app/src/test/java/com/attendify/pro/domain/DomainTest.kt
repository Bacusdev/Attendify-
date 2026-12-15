package com.attendify.pro.domain

import com.attendify.pro.core.*
import com.attendify.pro.data.local.AttendanceEventEntity
import com.attendify.pro.data.local.StudentEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

private val ZONE = ZoneId.of("Asia/Manila")
private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 14, h, m, 0, 0, ZONE)
private fun student(lrn: String = "000000000001", token: String = QrPayload.newToken(), section: String = "7-A") = StudentEntity(
    lrn, "s1", "Juan", null, "Dela Cruz", "7", section, "2026-2027", null, Enrollment.ENROLLED, token, false, 0L)

/** Local-only fakes: no network exists in these tests, which is the point of the offline-lookup cases. */
class FakeStudents(vararg s: StudentEntity) : StudentLookup, StudentStore {
    val map = s.associateBy { it.lrn }.toMutableMap()
    override suspend fun byToken(token: String) = map.values.firstOrNull { it.qrToken == token }
    override suspend fun byLrn(lrn: String) = map[lrn]
    override suspend fun get(lrn: String) = map[lrn]
    override suspend fun create(s: StudentEntity) = if (map.containsKey(s.lrn)) false else { map[s.lrn] = s; true }
    override suspend fun update(s: StudentEntity) { map[s.lrn] = s }
}

class FakeAttendance : AttendanceStore {
    val rows = mutableListOf<AttendanceEventEntity>()
    private fun k(e: AttendanceEventEntity) = listOf(e.schoolId, e.lrn, e.attendanceDate, e.session)
    override suspend fun insertIgnore(e: AttendanceEventEntity) = if (rows.any { k(it) == k(e) }) false else { rows += e; true }
    override suspend fun find(schoolId: String, lrn: String, date: String, session: String) =
        rows.firstOrNull { it.schoolId == schoolId && it.lrn == lrn && it.attendanceDate == date && it.session == session }
}

class StudentServiceTest {
    private fun input(lrn: String = "000000000001") = StudentInput(lrn, "Juan", null, "Dela Cruz", "7", "7-A", "2026-2027")
    @Test fun registersWithQrTokenAndStoresLrnAsString() = runTest {
        val svc = StudentService(FakeStudents(), "s1")
        val s = svc.register(input()).getOrThrow()
        assertEquals("000000000001", s.lrn); assertTrue(QrPayload.decode(QrPayload.encode(s.qrToken)) is QrPayload.Decoded.Valid)
    }
    @Test fun lrnUniquenessEnforced() = runTest {
        val svc = StudentService(FakeStudents(), "s1")
        assertTrue(svc.register(input()).isSuccess)
        val second = svc.register(input())
        assertTrue(second.exceptionOrNull() is IllegalStateException)
    }
    @Test fun invalidLrnRejected() = runTest {
        assertTrue(StudentService(FakeStudents(), "s1").register(input("12345")).exceptionOrNull() is IllegalArgumentException)
    }
    @Test fun regenerateInvalidatesOldTokenAndRevokeFlagsIt() = runTest {
        val store = FakeStudents(); val svc = StudentService(store, "s1")
        val old = svc.register(input()).getOrThrow().qrToken
        val fresh = svc.regenerateQr("000000000001").getOrThrow().qrToken
        assertNotEquals(old, fresh); assertNull(store.byToken(old)); assertNotNull(store.byToken(fresh))
        assertTrue(svc.setQrRevoked("000000000001", true).getOrThrow().qrRevoked)
    }
    @Test fun deactivateSetsInactive() = runTest {
        val svc = StudentService(FakeStudents(), "s1"); svc.register(input())
        assertEquals(Enrollment.INACTIVE, svc.setEnrollment("000000000001", false).getOrThrow().enrollmentStatus)
    }
}

class CsvParserTest {
    @Test fun parsesValidAndReportsBadRows() {
        val csv = "lrn,first_name,middle_name,last_name,grade_level,section,school_year\n" +
            "000000000001,Ana,,\"Reyes, Jr.\",7,7-A,2026-2027\n" +
            "123,Bad,,Row,7,7-A,2026-2027\n" +
            "000000000001,Dup,,Row,7,7-A,2026-2027\n"
        val r = CsvStudentParser.parse(csv)
        assertEquals(1, r.rows.size); assertEquals("Reyes, Jr.", r.rows[0].lastName); assertNull(r.rows[0].middleName)
        assertEquals(listOf(3, 4), r.errors.map { it.line })
    }
    @Test fun missingColumnsRejected() { assertEquals(1, CsvStudentParser.parse("lrn,first_name\n1,2").errors.size) }
}

class ScanProcessorTest {
    private fun processor(students: FakeStudents, att: FakeAttendance, time: ZonedDateTime, section: String = "", device: String = "devA", profile: UserProfile? = null) =
        ScanProcessor(students, att, { ScanContext("s1", device, section, profile) }, SessionPolicy(), { time })

    @Test fun recordsMorningScanFromLocalCacheOnly() = runTest {
        val s = student(); val att = FakeAttendance()
        val r = processor(FakeStudents(s), att, at(7, 0)).scanQr(QrPayload.encode(s.qrToken))
        assertTrue(r is ScanResult.Recorded); r as ScanResult.Recorded
        assertEquals(Session.MORNING, r.session); assertEquals(AttStatus.PRESENT, r.status)
        val row = att.rows.single(); assertEquals("PENDING", row.syncStatus); assertEquals(at(7, 0).toInstant().toEpochMilli(), row.scanTimestampMillis)
        assertTrue(row.eventId.isNotBlank()); assertEquals("devA", row.deviceId)
    }
    @Test fun lateAfterCutoff() = runTest {
        val s = student(); val r = processor(FakeStudents(s), FakeAttendance(), at(8, 0)).scanQr(QrPayload.encode(s.qrToken))
        assertEquals(AttStatus.LATE, (r as ScanResult.Recorded).status)
    }
    @Test fun morningAndAfternoonAreIndependent() = runTest {
        val s = student(); val st = FakeStudents(s); val att = FakeAttendance(); val raw = QrPayload.encode(s.qrToken)
        assertTrue(processor(st, att, at(7, 0)).scanQr(raw) is ScanResult.Recorded)
        val pm = processor(st, att, at(13, 0)).scanQr(raw)
        assertTrue(pm is ScanResult.Recorded); assertEquals(Session.AFTERNOON, (pm as ScanResult.Recorded).session)
        assertEquals(2, att.rows.size)
    }
    @Test fun sameSessionTwiceDoesNotDuplicate() = runTest {
        val s = student(); val att = FakeAttendance(); val p = processor(FakeStudents(s), att, at(7, 0)); val raw = QrPayload.encode(s.qrToken)
        p.scanQr(raw); assertTrue(p.scanQr(raw) is ScanResult.AlreadyRecorded); assertEquals(1, att.rows.size)
    }
    @Test fun twoDevicesSharingStoreProduceOneRecord() = runTest {
        val s = student(); val st = FakeStudents(s); val att = FakeAttendance(); val raw = QrPayload.encode(s.qrToken)
        assertTrue(processor(st, att, at(7, 0), device = "devA").scanQr(raw) is ScanResult.Recorded)
        assertTrue(processor(st, att, at(7, 1), device = "devB").scanQr(raw) is ScanResult.AlreadyRecorded)
        assertEquals(1, att.rows.size)
    }
    @Test fun invalidQrRejected() = runTest {
        val r = processor(FakeStudents(), FakeAttendance(), at(7, 0)).scanQr("https://evil.example")
        assertEquals(RejectReason.INVALID_QR, (r as ScanResult.Rejected).reason)
    }
    @Test fun unknownTokenAndUnknownLrnRejected() = runTest {
        val p = processor(FakeStudents(student()), FakeAttendance(), at(7, 0))
        assertEquals(RejectReason.UNKNOWN_STUDENT, (p.scanQr(QrPayload.encode(QrPayload.newToken())) as ScanResult.Rejected).reason)
        assertEquals(RejectReason.UNKNOWN_STUDENT, (p.scanManualLrn("999999999999") as ScanResult.Rejected).reason)
        assertEquals(RejectReason.INVALID_LRN, (p.scanManualLrn("12") as ScanResult.Rejected).reason)
    }
    @Test fun manualLrnFallbackRecords() = runTest {
        val att = FakeAttendance()
        assertTrue(processor(FakeStudents(student()), att, at(7, 0)).scanManualLrn(" 000000000001 ") is ScanResult.Recorded)
        assertEquals(1, att.rows.size)
    }
    @Test fun revokedInactiveAndWrongSectionRejected() = runTest {
        val rev = student("000000000001").copy(qrRevoked = true); val off = student("000000000002").copy(enrollmentStatus = Enrollment.INACTIVE)
        val other = student("000000000003", section = "8-B"); val st = FakeStudents(rev, off, other); val att = FakeAttendance()
        val p = processor(st, att, at(7, 0), section = "7-A")
        assertEquals(RejectReason.QR_REVOKED, (p.scanQr(QrPayload.encode(rev.qrToken)) as ScanResult.Rejected).reason)
        assertEquals(RejectReason.NOT_ENROLLED, (p.scanManualLrn("000000000002") as ScanResult.Rejected).reason)
        assertEquals(RejectReason.WRONG_SECTION, (p.scanManualLrn("000000000003") as ScanResult.Rejected).reason)
        assertTrue(att.rows.isEmpty())
    }
    @Test fun idBarcodeWithPlainLrnIsIdentified() = runTest {
        val att = FakeAttendance()
        val r = processor(FakeStudents(student()), att, at(7, 0)).scanAny("000000000001")
        assertTrue(r is ScanResult.Recorded); assertEquals(1, att.rows.size)
    }
    @Test fun printedLrnWithSeparatorsIsIdentified() = runTest {
        val r = processor(FakeStudents(student()), FakeAttendance(), at(7, 0)).scanAny("LRN: 0000-0000-0001")
        assertTrue(r is ScanResult.Recorded)
    }
    @Test fun scanAnyStillAcceptsAttendifyQr() = runTest {
        val s = student(); val att = FakeAttendance()
        assertTrue(processor(FakeStudents(s), att, at(7, 0)).scanAny(QrPayload.encode(s.qrToken)) is ScanResult.Recorded)
        assertEquals(1, att.rows.size)
    }
    @Test fun scanAnyRejectsUnrelatedCodes() = runTest {
        val p = processor(FakeStudents(student()), FakeAttendance(), at(7, 0))
        assertEquals(RejectReason.INVALID_QR, (p.scanAny("https://evil.example") as ScanResult.Rejected).reason)
        assertEquals(RejectReason.INVALID_QR, (p.scanAny("12345") as ScanResult.Rejected).reason)
        assertEquals(RejectReason.INVALID_QR, (p.scanAny(null) as ScanResult.Rejected).reason)
        assertEquals(RejectReason.UNKNOWN_STUDENT, (p.scanAny("999999999999") as ScanResult.Rejected).reason)
    }
    @Test fun teacherOutsideSectionRejected() = runTest {
        val teacher = UserProfile("t", "t@x", Roles.TEACHER, "s1", listOf("7-A"))
        val r = processor(FakeStudents(student(section = "8-B")), FakeAttendance(), at(7, 0), profile = teacher).scanManualLrn("000000000001")
        assertEquals(RejectReason.WRONG_SECTION, (r as ScanResult.Rejected).reason)
    }
}
