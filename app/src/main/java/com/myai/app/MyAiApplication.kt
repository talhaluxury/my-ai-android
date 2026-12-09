package com.myai.app

import android.app.Application
import com.myai.core.domain.MessageRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MyAiApplication : Application() {

    @Inject lateinit var messages: MessageRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // A reply still STREAMING at startup was cut off by a killed process; mark it INTERRUPTED so the
        // UI shows "Stopped" instead of an endless spinner. Failure here must never stop the app.
        appScope.launch {
            try {
                messages.recoverInterrupted()
            } catch (_: Exception) {
            }
        }
    }
}
