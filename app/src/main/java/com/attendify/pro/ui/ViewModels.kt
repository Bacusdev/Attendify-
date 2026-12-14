package com.attendify.pro.ui

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.attendify.pro.AppContainer
import com.attendify.pro.core.AttStatus
import com.attendify.pro.core.Lrn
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
    val result = MutableStateFlow