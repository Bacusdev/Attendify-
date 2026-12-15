package com.attendify.pro.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime

class LrnTest {
    @Test fun acceptsExactly12Digits() { assertTrue(Lrn.isValid("123456789012")) }
    @Test fun keepsLeadingZerosBecauseItIsAString() { assertEquals("000000000001", Lrn.requireValid("000000000001")) }
    @Test fun rejectsBadInput() {
        listOf("", "12345678901", "1234567890123", "12345678901a", " 23456789012", "１２３４５６７８９０１２").forEach { assertFalse(it, Lrn.isValid(it)) }
        assertFalse(Lrn.isValid(null))
        assertThrows(IllegalArgumentException::class.java) { Lrn.requireValid("123") }
    }
}

class LrnFindTest {
    @Test fun findsPlainEmbeddedAndSeparatedLrn() {
        assertEquals("123456789012", Lrn.find("123456789012"))
        assertEquals("123456789012", Lrn.find(" 123456789012 "))
        assertEquals("123456789012", Lrn.find("LRN 123456789012 Grade 7"))
        assertEquals("123456789012", Lrn.find("1234 5678 9012"))
        assertEquals("123456789012", Lrn.find("1234-5678-9012"))
    }
    @Test fun ignoresNonLrnText() {
        listOf(null, "", "  ", "12345", "1234567890123", "https://example.com", "ATTENDIFY1:abc").forEach { assertNull(it.toString(), Lrn.find(it)) }
    }
}

class QrPayloadTest {
    @Test fun generatedTokensAreUniqueAndDecodable() {
        val tokens = (1..500).map { QrPayload.newToken() }.toSet()
        assertEquals(500, tokens.size)
        val t = tokens.first()
        assertEquals(QrPayload.Decoded.Valid(t), QrPayload.decode(QrPayload.encode(t)))
    }
    @Test fun payloadContainsNoPersonalData() {
        val payload = QrPayload.encode(QrPayload.newToken())
        assertTrue(payload.startsWith("ATTENDIFY1:")); assertEquals(33, payload.length)
        assertFalse(Regex("[0-9]{12}").containsMatchIn(payload))
    }
    @Test fun rejectsInvalidPayloads() {
        listOf(null, "", "  ", "https://example.com", "ATTENDIFY1:", "ATTENDIFY1:short", "ATTENDIFY1:" + "!".repeat(22), "123456789012")
            .forEach { assertTrue(it.toString(), QrPayload.decode(it) is QrPayload.Decoded.Invalid) }
    }
}

class PermissionsTest {
    private val teacher = UserProfile("t", "t@x", Roles.TEACHER, "s1", listOf("7-A"))
    @Test fun teachersCannotCorrectOrCloseOrRevoke() {
        assertFalse(Permissions.canCorrectAttendance(Roles.TEACHER)); assertFalse(Permissions.canCloseSession(Roles.TEACHER))
        assertFalse(Permissions.canRevokeDevice(Roles.TEACHER)); assertFalse(Permissions.canDeactivateStudent(Roles.TEACHER))
        assertFalse(Permissions.canCorrectAttendance(null))
    }
    @Test fun adminsCan() { assertTrue(Permissions.canCorrectAttendance(Roles.ADMIN)); assertTrue(Permissions.canRevokeDevice(Roles.ADMIN)) }
    @Test fun teacherLimitedToOwnSections() {
        assertTrue(Permissions.canRecordInSection(teacher, "7-a")); assertFalse(Permissions.canRecordInSection(teacher, "8-B"))
    }
    @Test fun deviceAuthenticationGate() {
        assertEquals(DeviceDenial.NOT_SIGNED_IN, DeviceAccess.check(null, true, false))
        assertEquals(DeviceDenial.NOT_REGISTERED, DeviceAccess.check(teacher, false, false))
        assertEquals(DeviceDenial.REVOKED, DeviceAccess.check(teacher, true, true))
        assertNull(DeviceAccess.check(teacher, true, false))
    }
}

class SessionPolicyTest {
    private val p = SessionPolicy()
    @Test fun splitsMorningAndAfternoon() {
        assertEquals(Session.MORNING, p.sessionAt(LocalTime.of(7, 0))); assertEquals(Session.MORNING, p.sessionAt(LocalTime.of(11, 59)))
        assertEquals(Session.AFTERNOON, p.sessionAt(LocalTime.NOON)); assertEquals(Session.AFTERNOON, p.sessionAt(LocalTime.of(13, 0)))
    }
    @Test fun lateCutoffs() {
        assertEquals(AttStatus.PRESENT, p.statusAt(Session.MORNING, LocalTime.of(7, 30)))
        assertEquals(AttStatus.LATE, p.statusAt(Session.MORNING, LocalTime.of(7, 31)))
        assertEquals(AttStatus.PRESENT, p.statusAt(Session.AFTERNOON, LocalTime.of(13, 15)))
        assertEquals(AttStatus.LATE, p.statusAt(Session.AFTERNOON, LocalTime.of(13, 16)))
    }
}
