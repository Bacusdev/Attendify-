package com.attendify.pro.data.remote

import com.attendify.pro.core.*
import com.attendify.pro.data.local.*
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import java.util.Date

const val FUNCTIONS_REGION = "asia-southeast1"

class AuthRepository(
    private val prefs: LocalPrefs,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    fun isSignedIn() = auth.currentUser != null

    suspend fun signIn(email: String, password: String): UserProfile {
        val user = auth.signInWithEmailAndPassword(email.trim(), password).await().user ?: error("Sign-in failed")
        val snap = db.document("users/${user.uid}").get().await()
        val role = snap.getString("role")
        val school = snap.getString("schoolId")
        require((role == Roles.ADMIN || role == Roles.TEACHER) && !school.isNullOrBlank()) {
            "This account is not provisioned for Attendify. Ask your administrator."
        }
        @Suppress("UNCHECKED_CAST")
        val sections = (snap.get("sections") as? List<String>).orEmpty()
        return UserProfile(user.uid, email.trim(), role!!, school!!, sections).also { prefs.profile = it }
    }

    fun signOut() { auth.signOut(); prefs.profile = null }
}

data class DeviceInfo(
    val id: String, val name: String, val section: String,
    val lastSeenMillis: Long, val lastSyncMillis: Long, val pending: Int, val revoked: Boolean
) {
    fun isOnline(now: Long) = !revoked && lastSeenMillis > 0 && now - lastSeenMillis < 10 * 60_000L
}

class DeviceRepository(private val prefs: LocalPrefs, private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private fun ref(school: String, id: String) = db.document("schools/$school/devices/$id")

    /** Requires network once; rules only allow a signed-in school member to create their own device record. */
    suspend fun register(p: UserProfile, name: String, section: String) {
        ref(p.schoolId, prefs.deviceId).set(mapOf(
            "ownerUid" to p.uid, "name" to name, "section" to section, "revoked" to false,
            "lastSeenAt" to FieldValue.serverTimestamp(), "lastSyncAt" to null, "pendingCount" to 0
        )).await()
        prefs.deviceName = name; prefs.deviceSection = section
        prefs.deviceRegistered = true; prefs.deviceRevoked = false
    }

    /** Fire-and-forget so it never blocks while offline. */
    fun heartbeat(p: UserProfile, pending: Int, lastSyncMillis: Long) {
        val m = mutableMapOf<String, Any>("lastSeenAt" to FieldValue.serverTimestamp(), "pendingCount" to pending)
        if (lastSyncMillis > 0) m["lastSyncAt"] = Timestamp(Date(lastSyncMillis))
        ref(p.schoolId, prefs.deviceId).update(m)
    }

    suspend fun refreshRevoked(p: UserProfile) {
        val snap = ref(p.schoolId, prefs.deviceId).get().await()
        if (snap.exists()) prefs.deviceRevoked = snap.getBoolean("revoked") == true
    }

    suspend fun list(schoolId: String): List<DeviceInfo> =
        db.collection("schools/$schoolId/devices").get().await().documents.map {
            DeviceInfo(
                it.id, it.getString("name").orEmpty(), it.getString("section").orEmpty(),
                it.getTimestamp("lastSeenAt")?.toDate()?.time ?: 0L, it.getTimestamp("lastSyncAt")?.toDate()?.time ?: 0L,
                (it.getLong("pendingCount") ?: 0L).toInt(), it.getBoolean("revoked") == true
            )
        }

    suspend fun revoke(schoolId: String, deviceId: String) {
        ref(schoolId, deviceId).update("revoked", true).await()
    }
}

class RemoteStudents(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private fun col(school: String) = db.collection("schools/$school/students")

    private fun StudentEntity.toMap(): Map<String, Any?> = mapOf(
        "lrn" to lrn, "schoolId" to schoolId, "firstName" to firstName, "middleName" to middleName,
        "lastName" to lastName, "gradeLevel" to gradeLevel, "section" to section, "schoolYear" to schoolYear,
        "enrollmentStatus" to enrollmentStatus, "qrToken" to qrToken, "qrRevoked" to qrRevoked,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun DocumentSnapshot.toStudent(school: String): StudentEntity? {
        val lrn = getString("lrn") ?: return null
        return StudentEntity(
            lrn, school, getString("firstName").orEmpty(), getString("middleName"), getString("lastName").orEmpty(),
            getString("gradeLevel").orEmpty(), getString("section").orEmpty(), getString("schoolYear").orEmpty(),
            null, getString("enrollmentStatus") ?: Enrollment.ENROLLED, getString("qrToken").orEmpty(),
            getBoolean("qrRevoked") == true, getTimestamp("updatedAt")?.toDate()?.time ?: 0L
        )
    }

    suspend fun pullAll(school: String): List<StudentEntity> =
        col(school).get().await().documents.mapNotNull { it.toStudent(school) }

    /** Document id == LRN, so cross-device uniqueness is enforced by Firestore itself. */
    suspend fun create(s: StudentEntity): Boolean {
        val ref = col(s.schoolId).document(s.lrn)
        return db.runTransaction { tx ->
            if (tx.get(ref).exists()) false else { tx.set(ref, s.toMap()); true }
        }.await()
    }

    suspend fun update(s: StudentEntity) { col(s.schoolId).document(s.lrn).set(s.toMap()).await() }
}

class RemoteAttendance(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    suspend fun fetchDay(schoolId: String, date: String): List<AttendanceEventEntity> =
        db.collection("schools/$schoolId/attendance").whereEqualTo("attendanceDate", date).get().await().documents.mapNotNull {
            val lrn = it.getString("lrn") ?: return@mapNotNull null
            val ts = it.getTimestamp("scanTimestamp") ?: it.getTimestamp("serverReceivedAt")
            AttendanceEventEntity(
                eventId = it.getString("eventId") ?: "srv-${it.id}", schoolId = schoolId, lrn = lrn,
                section = it.getString("section").orEmpty(), attendanceDate = date,
                session = it.getString("session").orEmpty(), status = it.getString("status").orEmpty(),
                scanTimestampMillis = ts?.toDate()?.time ?: 0L, deviceId = it.getString("originDeviceId").orEmpty(),
                syncStatus = "SYNCED"
            )
        }

    suspend fun fetchSessions(schoolId: String, date: String): List<SessionStateEntity> =
        db.collection("schools/$schoolId/sessions").whereEqualTo("date", date).get().await().documents.map {
            SessionStateEntity(it.id, schoolId, it.getBoolean("closed") == true)
        }

    suspend fun closeSession(schoolId: String, date: String, session: String, uid: String) {
        db.document("schools/$schoolId/sessions/${date}_$session").set(mapOf(
            "date" to date, "session" to session, "closed" to true,
            "closedBy" to uid, "closedAt" to FieldValue.serverTimestamp()
        )).await()
    }
}

/** Corrections go through a trusted Cloud Function that checks the role and writes the audit log. */
class CorrectionRepository(private val fn: FirebaseFunctions = FirebaseFunctions.getInstance(FUNCTIONS_REGION)) {
    suspend fun correct(schoolId: String, lrn: String, date: String, session: String, status: String, reason: String) {
        fn.getHttpsCallable("correctAttendance").call(mapOf(
            "schoolId" to schoolId, "lrn" to lrn, "date" to date, "session" to session,
            "status" to status, "reason" to reason
        )).await()
    }
}

/** Append-only audit entries (rules forbid update/delete). Fire-and-forget so offline use is not blocked. */
class AuditLogger(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    fun log(p: UserProfile?, deviceId: String, action: String, target: String, details: String = "") {
        p ?: return
        db.collection("schools/${p.schoolId}/auditLogs").add(mapOf(
            "action" to action, "target" to target, "details" to details,
            "actorUid" to p.uid, "deviceId" to deviceId, "at" to FieldValue.serverTimestamp()
        ))
    }
}
