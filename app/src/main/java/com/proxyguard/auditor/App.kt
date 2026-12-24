package com.proxyguard.auditor

import android.app.Application
import com.proxyguard.auditor.export.Exporter
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Shared reports are temporary copies. Remove whatever the last session left.
        Exporter.clear(this)
    }
}
