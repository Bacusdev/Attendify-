package com.attendify.pro.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.attendify.pro.AppContainer
import com.attendify.pro.domain.ScanResult
import com.attendify.pro.sync.SyncScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

class VmFactory(
    private val make: () -> ViewModel
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(
        modelClass: Class<T>
    ): T {
        return make() as T
    }
}

class AppViewModel(
    private val c: AppContainer
) : ViewModel() {

    val profile = MutableStateFlow(c.prefs.profile)

    val registered = MutableStateFlow(
        c.prefs.deviceRegistered
    )

    val revoked = MutableStateFlow(
        c.prefs.deviceRevoked
    )

    val lastSync = MutableStateFlow(
        c.prefs.lastSyncMillis
    )

    val online = c.connectivity.online.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        true
    )

    val pending = c.db.attendanceDao()
        .pendingCount()
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            0
        )

    val error = MutableStateFlow<String?>(null)

    val busy = MutableStateFlow(false)

    val deviceName: String
        get() = c.prefs.deviceName

    init {
        viewModelScope.launch {
            online.collect { isOnline ->
                if (isOnline && profile.value != null) {
                    SyncScheduler.syncNow(c.app)
                }
            }
        }

        viewModelScope.launch {
            while (true) {
                lastSync.value = c.prefs.lastSyncMillis
                revoked.value = c.prefs.deviceRevoked
                delay(5000)
            }
        }
    }

    private fun execute(
        block: suspend () -> Unit
    ) = viewModelScope.launch {

        if (busy.value) return@launch

        busy.value = true
        error.value = null

        try {
            block()
        } catch (e: Exception) {
            error.value =
                e.message ?: "Something went wrong"
        } finally {
            busy.value = false
        }
    }

    fun login(
        email: String,
        password: String
    ) = execute {
        profile.value = c.auth.signIn(
            email.trim(),
            password
        )

        registered.value = c.prefs.deviceRegistered

        SyncScheduler.syncNow(c.app)
    }

    fun registerDevice(
        name: String,
        section: String
    ) = execute {

        val currentProfile = profile.value
            ?: throw IllegalStateException(
                "Please log in first"
            )

        c.devices.register(
            currentProfile,
            name.trim(),
            section.trim()
        )

        registered.value = true

        SyncScheduler.syncNow(c.app)
    }

    fun logout() {
        c.auth.signOut()
        profile.value = null
        registered.value = false
        error.value = null
    }

    fun syncNow() = execute {
        SyncScheduler.syncNow(c.app)
    }
}

class ScanViewModel(
    private val c: AppContainer
) : ViewModel() {

    // Latest scan result shown on the screen
    val result = MutableStateFlow<ScanResult?>(null)

    // True while a scan is being processed (also blocks repeated camera hits)
    val busy = MutableStateFlow(false)

    val error = MutableStateFlow<String?>(null)

    fun currentSession(): String =
        c.policy.sessionAt(ZonedDateTime.now(c.zone).toLocalTime())

    fun onQr(raw: String) = process { c.scanProcessor.scanAny(raw) }

    fun manual(lrn: String) = process { c.scanProcessor.scanManualLrn(lrn) }

    private fun process(block: suspend () -> ScanResult) {
        if (!busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                error.value = null
                val r = block()
                result.value = r
                if (r is ScanResult.Recorded) SyncScheduler.syncNow(c.app)
                // short cooldown so the camera does not re-scan the same code
                delay(1500)
            } catch (e: Exception) {
                error.value = e.message ?: "Scan failed"
            } finally {
                busy.value = false
            }
        }
    }

    fun clearResult() {
        result.value = null
        error.value = null
    }

    fun setResult(scanResult: ScanResult?) {
        result.value = scanResult
        error.value = null
    }

    fun setBusy(isBusy: Boolean) {
        busy.value = isBusy
    }

    fun setError(message: String?) {
        error.value = message
    }
}