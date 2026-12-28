package com.collector.inventory

import android.app.Application
import com.collector.inventory.core.AppLogger
import java.util.Locale

class App : Application() {
    lateinit var container: AppContainer
        private set
    var startupError: Throwable? = null
        private set
    var startupOpId: String = ""
        private set

    override fun onCreate() {
        super.onCreate()
        Locale.setDefault(Locale.Builder().setLanguage("pt").setRegion("BR").build())
        startupOpId = AppLogger.newOpId()
        runCatching { AppContainer(this) }
            .onSuccess { container = it }
            .onFailure {
                startupError = it
                AppLogger.error(startupOpId, "app.startup", "DB_ERROR", it)
            }
    }
}
