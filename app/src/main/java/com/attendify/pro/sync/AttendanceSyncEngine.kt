package com.attendify.pro.sync

data class SyncSummary(val synced: Int, val duplicates: Int, val rejected: Int, val transientFailures: Int) {
    val shouldRetry get() = transientFailures > 0
}

class AttendanceSyncEngine(
    private val store: SyncStore,
    private val gateway: RemoteAttendanceGateway,
    private val clock: () -> Long = System::currentTimeMillis,
    private val batchSize: Int = 50
) {
    suspend fun run(): SyncSummary {
        var synced = 0; var dup = 0; var rej = 0; var transient = 0
        for (e in store.pending(batchSize)) {
            when (val r = gateway.upload(e)) {
                UploadResult.Uploaded -> { store.markSynced(e.eventId); synced++ }
                UploadResult.Duplicate -> { store.markDuplicate(e.eventId); dup++ }
                is UploadResult.Rejected -> { store.markRejected(e.eventId, r.reason); rej++ }
                is UploadResult.Transient -> { store.markRetry(e.eventId, r.reason); transient++; break }
            }
        }
        if (synced + dup > 0) store.recordSyncTime(clock())
        return SyncSummary(synced, dup, rej, transient)
    }
}
