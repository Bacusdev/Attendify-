package com.attendify.pro.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import kotlinx.coroutines.tasks.await
import java.util.Date

class FirestoreAttendanceGateway(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : RemoteAttendanceGateway {

    override suspend fun upload(event: PendingAttendanceEvent): UploadResult = try {
        val key = AttendanceKey.of(event.lrn, event.attendanceDate, event.session)
        val ref = db.collection("schools").document(event.schoolId).collection("attendance").document(key)
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            if (snap.exists()) {
                if (snap.getString("eventId") == event.eventId) UploadResult.Uploaded else UploadResult.Duplicate
            } else {
                tx.set(ref, mapOf(
                    "eventId" to event.eventId, "lrn" to event.lrn, "section" to event.section,
                    "attendanceDate" to event.attendanceDate, "session" to event.session, "status" to event.status,
                    "originDeviceId" to event.deviceId,
                    "scanTimestamp" to Timestamp(Date(event.scanTimestampMillis)), // device clock, preserved
                    "serverReceivedAt" to FieldValue.serverTimestamp()               // authoritative
                ))
                UploadResult.Uploaded
            }
        }.await()
    } catch (e: FirebaseFirestoreException) {
        when (e.code) {
            Code.PERMISSION_DENIED, Code.INVALID_ARGUMENT -> UploadResult.Rejected(e.code.name)
            else -> UploadResult.Transient(e.code.name) // UNAVAILABLE, UNAUTHENTICATED, ABORTED, DEADLINE_EXCEEDED...
        }
    } catch (e: IllegalArgumentException) {
        UploadResult.Rejected("INVALID_LRN")
    } catch (e: Exception) {
        UploadResult.Transient(e.javaClass.simpleName)
    }
}
