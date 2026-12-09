package com.myai.inference.llama

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Android facts the engine needs, behind an interface so the engine can be unit-tested on a plain JVM. */
interface DeviceInfo {
    val supportsArm64: Boolean
    val cpuCores: Int
    fun memory(): MemoryStatus

    /** [listener] receives ComponentCallbacks2 trim levels. */
    fun registerTrimListener(listener: (Int) -> Unit)
}

@Singleton
class AndroidDeviceInfo @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeviceInfo {
    override val supportsArm64: Boolean
        get() = Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

    override val cpuCores: Int
        get() = Runtime.getRuntime().availableProcessors()

    override fun memory(): MemoryStatus {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return MemoryStatus(0, 0)
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return MemoryStatus(totalBytes = info.totalMem, availBytes = info.availMem)
    }

    override fun registerTrimListener(listener: (Int) -> Unit) {
        context.registerComponentCallbacks(
            object : ComponentCallbacks2 {
                override fun onTrimMemory(level: Int) = listener(level)
                override fun onConfigurationChanged(newConfig: Configuration) = Unit
                override fun onLowMemory() = Unit
            },
        )
    }
}
