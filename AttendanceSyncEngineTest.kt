package com.attendify.pro.sync

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

private fun ev(id: String, lrn: String = "000000000001") =
    PendingAttendanceEvent(id, "s1", lrn, "7-A", "2026-12-14", "MORNING", "PRESENT", 1L, "d1", 0)

private class FakeStore(val events: MutableList<PendingAttendanceEvent>) : SyncStore {
    val status = mutableMapOf<String, String>(); val retries = mutableMapOf<String, Int>(); var lastSync: Long? = null
    override suspend fun pending(limit: Int) = events.filter { status[it.eventId] == null }.take(limit)
    override suspend fun markSynced(eventId: String) { status[eventId] = "SYNCED" }
    override suspend fun markDuplicate(eventId: String) { status[eventId] = "DUPLICATE" }
    override suspend fun markRejected(eventId: String, reason: String) { status[eventId] = "REJECTED" }
    override suspend fun markRetry(eventId: String, reason: String) { retries[eventId] = (retries[eventId] ?: 0) + 1 }
    override suspend fun recordSyncTime(millis: Long) { lastSync = millis }
}

/** Models the server's deterministic-key uniqueness. This is a simulation, not Firestore. */
private class FakeServer(var offline: Boolean = false, var denied: Boolean = false) : RemoteAttendanceGateway {
    val owner = mutableMapOf<String, String>()
    override suspend fun upload(event: PendingAttendanceEvent): UploadResult {
        if (offline) return UploadResult.Transient("UNAVAILABLE")
        if (denied) return UploadResult.Rejected("PERMISSION_DENIED")
        val cur = owner.putIfAbsent(AttendanceKey.of(event.lrn, event.attendanceDate, event.session), event.eventId)
        return if (cur == null || cur == event.eventId) UploadResult.Uploaded else UploadResult.Duplicate
    }
}

class AttendanceSyncEngineTest {
    @Test fun uploadsAndMarksSynced() = runTest {
        val store = FakeStore(mutableListOf(ev("e1")))
        val s = AttendanceSyncEngine(store, FakeServer(), { 99L }).run()
        assertEquals("SYNCED", store.status["e1"]); assertEquals(1, s.synced); assertEquals(99L, store.lastSync)
    }
    @Test fun twoDevicesSameKeyProduceOneServerRecord() = runTest {
        val server = FakeServer(); val a = FakeStore(mutableListOf(ev("A1"))); val b = FakeStore(mutableListOf(ev("B1")))
        AttendanceSyncEngine(a, server).run(); AttendanceSyncEngine(b, server).run()
        assertEquals(1, server.owner.size); assertEquals("SYNCED", a.status["A1"]); assertEquals("DUPLICATE", b.status["B1"])
    }
    @Test fun offlineKeepsEventsPendingAndRequestsRetry() = runTest {
        val store = FakeStore(mutableListOf(ev("e1"), ev("e2", "000000000002")))
        val s = AttendanceSyncEngine(store, FakeServer(offline = true)).run()
        assertTrue(s.shouldRetry); assertEquals(1, store.retries["e1"]); assertEquals(2, store.pending(10).size)
    }
    @Test fun retryAfterReconnectSucceedsWithoutDuplicates() = runTest {
        val server = FakeServer(offline = true); val store = FakeStore(mutableListOf(ev("e1"))); val engine = AttendanceSyncEngine(store, server)
        engine.run(); server.offline = false; engine.run(); engine.run()
        assertEquals("SYNCED", store.status["e1"]); assertEquals(1, server.owner.size)
    }
    @Test fun permissionDeniedIsRejectedButKept() = runTest {
        val store = FakeStore(mutableListOf(ev("e1")))
        val s = AttendanceSyncEngine(store, FakeServer(denied = true)).run()
        assertEquals("REJECTED", store.status["e1"]); assertFalse(s.shouldRetry)
    }
    @Test fun keyIsDeterministicAndRejectsBadLrn() {
        assertEquals("000000000001_2026-12-14_MORNING", AttendanceKey.of("000000000001", "2026-12-14", "morning"))
        assertThrows(IllegalArgumentException::class.java) { AttendanceKey.of("123", "2026-12-14", "MORNING") }
    }
}
