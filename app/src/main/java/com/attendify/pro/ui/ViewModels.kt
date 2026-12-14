package com.attendify.pro.ui

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.attendify.pro.AppContainer
import com.attendify.pro.core.AttStatus
import com.attendify.pro.core.Permissions
import com.attendify.pro.data.remote.DeviceInfo
import com.attendify.pro.domain.CsvStudentParser
import com.attendify.pro.domain.ScanResult
import com.attendify.pro.domain.StudentInput
import com.attendify.pro.sync.SyncScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalTime

class VmFactory(private val make: () -> ViewModel) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = make() as T
}

class AppViewModel(private val c: AppContainer) : ViewModel() {
    val profile = MutableStateFlow(c.prefs.profile)
    val registered = MutableStateFlow(c.prefs.deviceRegistered)
    val revoked = MutableStateFlow(c.prefs.deviceRevoked)
    val lastSync = MutableStateFlow(c.prefs.lastSyncMillis)
    val online = c.connectivity.online.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val pending = c.db.attendanceDao().pendingCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val error = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val deviceName get() = c.prefs.deviceName

    init {
        viewModelScope.launch { online.collect { if (it && profile.value != null) SyncScheduler.syncNow(c.app) } }
        viewModelScope.launch {
            while (true) { lastSync.value = c.prefs.lastSyncMillis; revoked.value = c.prefs.deviceRevoked; delay(5000) }
        }
    }

    private fun run(block: suspend () -> Unit) = viewModelScope.launch {
        busy.value = true; error.value = null
        try { block() } catch (e: Exception) { error.value = e.message ?: "Something went wrong" } finally { busy.value = false }
    }

    fun login(email: String, password: String) = run {
        profile.value = c.auth.signIn(email, password)
        registered.value = c.prefs.deviceRegistered
        SyncScheduler.syncNow(c.app)
    }

    fun registerDevice(name: String, section: String) = run {
        c.devices.register(profile.value!!, name.trim(), section.trim())
        registered.value = true
        SyncScheduler.syncNow(c.app)
    }

    fun logout() { c.auth.signOut(); profile.value = null }
    fun syncNow() = SyncScheduler.syncNow(c.app)
}

class ScanViewModel(private val c: AppContainer) : ViewModel() {
    val result = MutableStateFlow<ScanResult?>(null)
    private var lastRaw: String? = null
    private var lastAt = 0L
    private var busy = false

    fun currentSession(): String = c.policy.sessionAt(LocalTime.now(c.zone))

    /** Called from the camera thread. Cooldown + same-code suppression + single in-flight scan. */
    fun onQr(raw: String) {
        val now = SystemClock.elapsedRealtime()
        synchronized(this) {
            if (busy) return
            if (now - lastAt < GLOBAL_COOLDOWN_MS) return
            if (raw == lastRaw && now - lastAt < SAME_CODE_COOLDOWN_MS) return
            lastRaw = raw; lastAt = now; busy = true
        }
        launchScan { c.scanProcessor.scanQr(raw) }
    }

    fun manual(lrn: String) { launchScan { c.scanProcessor.scanManualLrn(lrn) } }

    private fun launchScan(block: suspend () -> ScanResult) = viewModelScope.launch {
        try {
            val r = block()
            result.value = r
            if (r is ScanResult.Recorded) SyncScheduler.syncNow(c.app)
        } finally {
            synchronized(this@ScanViewModel) { busy = false }
        }
    }

    companion object { const val GLOBAL_COOLDOWN_MS = 1500L; const val SAME_CODE_COOLDOWN_MS = 5000L }
}

data class DashboardState(
    val enrolled: Int, val present: Int, val late: Int, val excused: Int,
    val absent: Int?, val percent: Double, val closed: Boolean
)

class DashboardViewModel(private val c: AppContainer) : ViewModel() {
    private val school = c.prefs.profile?.schoolId.orEmpty()
    val date = c.today()
    val session = MutableStateFlow(c.policy.sessionAt(LocalTime.now(c.zone)))

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<DashboardState> = session.flatMapLatest { s ->
        combine(
            c.db.attendanceDao().statusCounts(school, date, s),
            c.db.studentDao().enrolledCount(school),
            c.db.sessionStateDao().observeClosed("${date}_$s")
        ) { counts, enrolled, closed ->
            val m = counts.associate { it.status to it.count }
            val p = m[AttStatus.PRESENT] ?: 0; val l = m[AttStatus.LATE] ?: 0; val e = m[AttStatus.EXCUSED] ?: 0
            // Absent is only derived AFTER the session is closed; never automatically before.
            val absent = if (closed == true) maxOf(0, enrolled - (p + l + e)) else null
            DashboardState(enrolled, p, l, e, absent, if (enrolled == 0) 0.0 else (p + l) * 100.0 / enrolled, closed == true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardState(0, 0, 0, 0, null, 0.0, false))

    val devices = MutableStateFlow<List<DeviceInfo>>(emptyList())
    val message = MutableStateFlow<String?>(null)
    private val role get() = c.prefs.profile?.role

    private fun run(block: suspend () -> String?) = viewModelScope.launch {
        message.value = try { block() } catch (e: Exception) { "Failed: ${e.message}" }
    }

    fun refresh() = run { c.refreshFromServer(); devices.value = c.devices.list(school); null }

    fun revoke(deviceId: String) = run {
        if (!Permissions.canRevokeDevice(role)) return@run "Not authorized"
        c.devices.revoke(school, deviceId)
        c.audit.log(c.prefs.profile, c.prefs.deviceId, "DEVICE_REVOKE", deviceId)
        devices.value = c.devices.list(school); "Device revoked"
    }

    fun closeSession() = run {
        if (!Permissions.canCloseSession(role)) return@run "Not authorized"
        val p = c.prefs.profile!!
        c.remoteAttendance.closeSession(school, date, session.value, p.uid)
        c.db.sessionStateDao().upsert(com.attendify.pro.data.local.SessionStateEntity("${date}_${session.value}", school, true))
        c.audit.log(p, c.prefs.deviceId, "SESSION_CLOSE", "${date}_${session.value}"); "Session closed"
    }

    fun correct(lrn: String, status: String, reason: String) = run {
        if (!Permissions.canCorrectAttendance(role)) return@run "Not authorized"
        c.corrections.correct(school, lrn.trim(), date, session.value, status, reason.trim())
        c.refreshFromServer(); "Correction saved and audited"
    }

    fun requeueRejected() = run {
        val n = c.db.attendanceDao().requeueRejected()
        SyncScheduler.syncNow(c.app)
        "Requeued $n rejected events"
    }
}

class StudentsViewModel(private val c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val students = query.flatMapLatest { c.db.studentDao().search(it.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun run(block: suspend () -> String) = viewModelScope.launch {
        message.value = try { block() } catch (e: Exception) { "Failed: ${e.message}" }
    }

    fun save(input: StudentInput, isNew: Boolean) = run {
        val svc = c.studentService()
        val r = if (isNew) svc.register(input) else svc.edit(input)
        r.fold({ "Saved ${it.lrn}" }, { it.message ?: "Failed" })
    }

    fun regenerate(lrn: String) = run { c.studentService().regenerateQr(lrn).fold({ "New QR issued. Old QR no longer works." }, { it.message ?: "Failed" }) }
    fun revokeQr(lrn: String) = run { c.studentService().setQrRevoked(lrn, true).fold({ "QR revoked" }, { it.message ?: "Failed" }) }
    fun deactivate(lrn: String) = run {
        if (!Permissions.canDeactivateStudent(c.prefs.profile?.role)) "Only administrators can deactivate"
        else c.studentService().setEnrollment(lrn, false).fold({ "Enrollment deactivated" }, { it.message ?: "Failed" })
    }

    fun importCsv(text: String) = run {
        val parsed = CsvStudentParser.parse(text)
        val svc = c.studentService()
        var created = 0; var skipped = 0; var failed = 0
        for (row in parsed.rows) {
            val r = svc.register(row)
            if (r.isSuccess) created++ else if (r.exceptionOrNull() is IllegalStateException) skipped++ else failed++
        }
        "Imported $created, already registered $skipped, failed $failed, invalid rows ${parsed.errors.size}" +
            parsed.errors.take(3).joinToString("") { "\nLine ${it.line}: ${it.message}" }
    }
}
