package com.attendify.pro

import android.app.Application
import com.attendify.pro.sync.SyncDependencies
import com.attendify.pro.sync.SyncScheduler

class AttendifyApp : Application() {
    lateinit var container: AppContainer
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        SyncDependencies.provider = { container.syncCoordinator() }
        SyncScheduler.schedulePeriodic(this)
    }
}
