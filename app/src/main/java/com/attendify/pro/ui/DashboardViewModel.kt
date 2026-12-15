package com.attendify.pro.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.attendify.pro.AppContainer
import com.attendify.pro.core.AttStatus
import com.attendify.pro.data.local.SessionStateEntity
import com.attendify.pro.data.remote.DeviceInfo
import com.attendify.pro.sync.SyncScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

data class DashboardState(
    val closed: Boolean = false,
    val enrolled: Int = 0,
    val present: Int = 0,
    val late: Int = 0,
    val excused: Int = 0,
    val absent: Int? = null,
    val percent: Double = 0.0
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(private val c: AppContainer) : ViewModel() {

    val date: String = c.today()
    val session = MutableStateFlow(c.policy.sessionAt(ZonedDateTime.now(c.zone).toLocalTime()))
    val devices = MutableStateFlow<List<DeviceInfo>>(emptyList())
    val message = MutableStateFlow<String?>(null)

    private val schoolId: String
        get() = c.prefs.profile?.schoolId.orEmpty()

    val state: StateFlow<DashboardState> = session.flatMapLatest { s ->
        combine(
            c.db.attendanceDao().statusCounts(schoolId, date, s),
            c.db.studentDao().enrolledCount(schoolId),
            c.db.sessionStateDao().observeClosed("${date}_$s")
        ) { counts, enrolled, closed ->
            val by = counts.associate { it.status to it.count }
            val present = by[AttStatus.PRESENT] ?: 0
            val late = by[AttStatus.LATE] ?: 0
            val excused = by[AttStatus.EXCUSED] ?: 0
            val isClosed = closed == true
            DashboardState(
                closed = isClosed,
                enrolled = enrolled,
                present = present,
                late = late,
                excused = excused,
                absent = if (isClosed) (enrolled - present - late - excused).coerceAtLeast(0) else null,
                percent = if (enrolled == 0) 0.0 else (present + late) * 100.0 / enrolled
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardState())

    fun refresh() {
        viewModelScope.launch {
            var err: String? = null
            try { c.refreshFromServer() } catch (e: Exception) { err = e.message ?: "Refresh failed" }
            try { devices.value = c.devices.list(schoolId) } catch (e: Exception) { if (err == null) err = e.message ?: "Could not load devices" }
            message.value = err
        }
    }

    fun requeueRejected() {
        viewModelScope.launch {
            try {
                val n = c.db.attendanceDao().requeueRejected()
                SyncScheduler.syncNow(c.app)
                message.value = "$n rejected record(s) queued for retry"
            } catch (e: Exception) {
                message.value = e.message ?: "Retry failed"
            }
        }
    }

    fun revoke(deviceId: String) {
        viewModelScope.launch {
            try {
                c.devices.revoke(schoolId, deviceId)
                c.audit.log(c.prefs.profile, c.prefs.deviceId, "DEVICE_REVOKE", deviceId)
                devices.value = c.devices.list(schoolId)
                message.value = "Device revoked"
            } catch (e: Exception) {
                message.value = e.message ?: "Could not revoke device"
            }
        }
    }

    fun closeSession() {
        viewModelScope.launch {
            val p = c.prefs.profile ?: return@launch
            val s = session.value
            try {
                c.remoteAttendance.closeSession(p.schoolId, date, s, p.uid)
                c.db.sessionStateDao().upsert(SessionStateEntity("${date}_$s", p.schoolId, true))
                c.audit.log(p, c.prefs.deviceId, "SESSION_CLOSE", "${date}_$s")
                message.value = "Session closed"
            } catch (e: Exception) {
                message.value = e.message ?: "Could not close session"
            }
        }
    }

    fun correct(lrn: String, status: String, reason: String) {
        viewModelScope.launch {
            val p = c.prefs.profile ?: return@launch
            try {
                c.corrections.correct(p.schoolId, lrn, date, session.value, status, reason.trim())
                try { c.refreshFromServer() } catch (_: Exception) {}
                message.value = "Correction saved"
            } catch (e: Exception) {
                message.value = e.message ?: "Correction failed"
            }
        }
    }
}