package com.attendify.pro

import android.app.Application
import androidx.room.Room
import com.attendify.pro.core.SessionPolicy
import com.attendify.pro.data.*
import com.attendify.pro.data.local.AppDatabase
import com.attendify.pro.data.local.LocalPrefs
import com.attendify.pro.data.remote.*
import com.attendify.pro.domain.*
import com.attendify.pro.sync.*
import java.time.LocalDate
import java.time.ZoneId

/** Manual dependency container (no DI framework). */
class AppContainer(val app: Application) {
    val zone: ZoneId = ZoneId.of("Asia/Manila")
    val policy = SessionPolicy()
    fun today(): String = LocalDate.now(zone).toString()

    val db: AppDatabase by lazy { Room.databaseBuilder(app, AppDatabase::class.java, "attendify.db").build() }
    val prefs = LocalPrefs(app)
    val connectivity = ConnectivityObserver(app)

    val auth = AuthRepository(prefs)
    val devices = DeviceRepository(prefs)
    val remoteStudents = RemoteStudents()
    val remoteAttendance = RemoteAttendance()
    val corrections = CorrectionRepository()
    val audit = AuditLogger()

    val scanProcessor by lazy {
        ScanProcessor(
            RoomStudentLookup(db.studentDao()), RoomAttendanceStore(db.attendanceDao()),
            { ScanContext(prefs.profile?.schoolId.orEmpty(), prefs.deviceId, prefs.deviceSection, prefs.profile) },
            policy, { java.time.ZonedDateTime.now(zone) }
        )
    }

    fun studentService(): StudentService {
        val p = prefs.profile
        return StudentService(
            SyncedStudentStore(db.studentDao(), remoteStudents, audit, { prefs.profile }, { prefs.deviceId }),
            p?.schoolId.orEmpty()
        )
    }

    /** Pull students, today's attendance from other devices, session state and revocation flag. */
    suspend fun refreshFromServer() {
        val p = prefs.profile ?: return
        val sDao = db.studentDao()
        sDao.upsertAll(remoteStudents.pullAll(p.schoolId).map { r -> r.copy(photoUri = sDao.byLrn(r.lrn)?.photoUri) })
        val aDao = db.attendanceDao()
        for (e in remoteAttendance.fetchDay(p.schoolId, today())) {
            aDao.insertIgnore(e) // IGNORE: never overwrite a locally saved event
            aDao.applyServerStatus(e.schoolId, e.lrn, e.attendanceDate, e.session, e.status)
        }
        remoteAttendance.fetchSessions(p.schoolId, today()).forEach { db.sessionStateDao().upsert(it) }
        devices.refreshRevoked(p)
    }

    fun syncCoordinator() = SyncCoordinator(
        engine = AttendanceSyncEngine(RoomSyncStore(db.attendanceDao(), prefs), FirestoreAttendanceGateway()),
        isReady = { auth.isSignedIn() && prefs.deviceRegistered && !prefs.deviceRevoked && prefs.profile != null },
        refresh = { refreshFromServer() },
        heartbeat = { devices.heartbeat(prefs.profile!!, db.attendanceDao().pendingCountNow(), prefs.lastSyncMillis) }
    )
}
