package moe.kmou424.taildroid.core

import android.os.Build
import android.system.Os

data class SelfSystemInfo(
    val androidRelease: String,
    val sdk: Int,
    val kernelRelease: String,
    val deviceModel: String,
)

internal fun readSelfSystemInfo() = SelfSystemInfo(Build.VERSION.RELEASE, Build.VERSION.SDK_INT, Os.uname().release, Build.MODEL)
