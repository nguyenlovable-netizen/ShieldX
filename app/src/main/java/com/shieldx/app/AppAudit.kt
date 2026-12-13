package com.shieldx.app

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build

data class AppRisk(val label: String, val pkg: String, val perms: List<String>, val sideload: Boolean) {
    val score get() = perms.size * 2 + (if (sideload) 3 else 0)
}

object AppAudit {
    private val watch = mapOf(
        "android.permission.RECORD_AUDIO" to "Micro",
        "android.permission.CAMERA" to "Camera",
        "android.permission.ACCESS_FINE_LOCATION" to "Vị trí",
        "android.permission.READ_SMS" to "Đọc SMS",
        "android.permission.RECEIVE_SMS" to "Nhận SMS",
        "android.permission.READ_CONTACTS" to "Danh bạ",
        "android.permission.READ_CALL_LOG" to "Nhật ký gọi",
        "android.permission.READ_PHONE_STATE" to "Trạng thái máy"
    )
    private val stores = setOf(
        "com.android.vending", "com.heytap.market", "com.oppo.market", "com.coloros.appstore",
        "com.sec.android.app.samsungapps", "com.xiaomi.mipicks", "com.huawei.appmarket", "com.amazon.venezia"
    )

    @Suppress("DEPRECATION")
    fun scan(ctx: Context): List<AppRisk> {
        val pm = ctx.packageManager
        val out = mutableListOf<AppRisk>()
        for (pi in pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            val ai = pi.applicationInfo ?: continue
            if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            if (pi.packageName == ctx.packageName) continue
            val req = pi.requestedPermissions ?: emptyArray()
            val fl = pi.requestedPermissionsFlags
            val got = req.indices
                .filter { fl != null && (fl[it] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0 }
                .mapNotNull { watch[req[it]] }.distinct()
            val installer = try {
                if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pi.packageName).installingPackageName
                else pm.getInstallerPackageName(pi.packageName)
            } catch (e: Exception) { null }
            val side = installer == null || installer !in stores
            if (got.isEmpty() && !side) continue
            out += AppRisk(pm.getApplicationLabel(ai).toString(), pi.packageName, got, side)
        }
        return out.sortedByDescending { it.score }.take(60)
    }
}
