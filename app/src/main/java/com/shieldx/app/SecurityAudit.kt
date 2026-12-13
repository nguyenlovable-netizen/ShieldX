package com.shieldx.app

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

object SecurityAudit {

    private fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    @Suppress("DEPRECATION")
    fun run(ctx: Context): List<Check> {
        val out = mutableListOf<Check>()
        val cr = ctx.contentResolver

        // 1. Khóa màn hình
        val km = ctx.getSystemService(KeyguardManager::class.java)
        if (km.isDeviceSecure) out += Check("Khóa màn hình", "Đã đặt PIN / mật khẩu / vân tay", Level.OK)
        else out += Check("Khóa màn hình", "CHƯA đặt khóa – ai nhặt được máy đều vào được", Level.BAD, 25)

        // 2. Mã hóa bộ nhớ
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val enc = dpm.storageEncryptionStatus
        if (enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE ||
            enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY ||
            enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER)
            out += Check("Mã hóa dữ liệu", "Bộ nhớ đã được mã hóa", Level.OK)
        else out += Check("Mã hóa dữ liệu", "Bộ nhớ chưa mã hóa", Level.BAD, 15)

        // 3. Bản vá bảo mật
        val patch = Build.VERSION.SECURITY_PATCH
        val days = try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)
            ((System.currentTimeMillis() - d!!.time) / 86400000L).toInt()
        } catch (e: Exception) { -1 }
        out += when {
            days < 0 -> Check("Bản vá bảo mật", "Không đọc được ($patch)", Level.INFO)
            days <= 120 -> Check("Bản vá bảo mật", "$patch · còn mới", Level.OK)
            days <= 270 -> Check("Bản vá bảo mật", "$patch · hơi cũ ($days ngày), nên cập nhật hệ thống", Level.WARN, 8)
            else -> Check("Bản vá bảo mật", "$patch · rất cũ ($days ngày), máy dễ dính lỗ hổng đã công bố", Level.BAD, 15)
        }

        // 4. Phiên bản Android
        out += if (Build.VERSION.SDK_INT >= 29) Check("Phiên bản Android", "Android ${Build.VERSION.RELEASE}", Level.OK)
        else Check("Phiên bản Android", "Android ${Build.VERSION.RELEASE} – cũ, thiếu nhiều cơ chế chống theo dõi mới", Level.WARN, 8)

        // 5. Root
        val su = arrayOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/system/app/Superuser.apk", "/data/adb/magisk")
        val rooted = su.any { File(it).exists() } || (Build.TAGS?.contains("test-keys") == true)
        out += if (rooted) Check("Root / ROM tùy biến", "Phát hiện dấu hiệu root – ứng dụng độc hại có thể chiếm quyền cao nhất", Level.BAD, 20)
        else Check("Root / ROM tùy biến", "Không thấy dấu hiệu root", Level.OK)

        // 6. Tùy chọn nhà phát triển / USB debugging
        val dev = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        val adb = Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1
        out += if (adb) Check("Gỡ lỗi USB", "Đang BẬT – cắm máy lạ có thể bị lấy dữ liệu", Level.BAD, 10)
        else Check("Gỡ lỗi USB", "Đã tắt", Level.OK)
        out += if (dev) Check("Tùy chọn nhà phát triển", "Đang bật – nên tắt nếu không dùng", Level.WARN, 4)
        else Check("Tùy chọn nhà phát triển", "Đã tắt", Level.OK)

        // 7. Dịch vụ trợ năng (hướng tấn công phổ biến của phần mềm gián điệp)
        val acc = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.filter { it.isNotBlank() }?.map { label(ctx, it.substringBefore('/')) }?.distinct().orEmpty()
        out += if (acc.isEmpty()) Check("Dịch vụ trợ năng", "Không có ứng dụng nào được bật", Level.OK)
        else Check("Dịch vụ trợ năng", "Đang bật: ${acc.joinToString()} – chúng đọc được toàn bộ màn hình. Chỉ giữ app bạn tin tưởng.", Level.WARN, 10)

        // 8. Ứng dụng đọc thông báo
        val listeners = NotificationManagerCompat.getEnabledListenerPackages(ctx).filter { it != ctx.packageName }
        out += if (listeners.isEmpty()) Check("Quyền đọc thông báo", "Không có ứng dụng nào", Level.OK)
        else Check("Quyền đọc thông báo", "${listeners.joinToString { label(ctx, it) }} – đọc được cả mã OTP", Level.WARN, 6)

        // 9. Quản trị thiết bị
        val admins = dpm.activeAdmins?.map { label(ctx, it.packageName) }?.distinct().orEmpty()
        out += if (admins.isEmpty()) Check("Quản trị thiết bị", "Không có ứng dụng nào", Level.OK)
        else Check("Quản trị thiết bị", "${admins.joinToString()} – có thể khóa/xóa máy, khó gỡ", Level.WARN, 6)

        // 10. Tự khóa màn hình
        val to = Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 60000)
        out += if (to > 300000) Check("Tự khóa màn hình", "${to / 60000} phút – hơi lâu", Level.WARN, 3)
        else Check("Tự khóa màn hình", "${maxOf(1, to / 1000)} giây", Level.OK)

        // 11. VPN
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val vpn = cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
        out += Check("VPN", if (vpn) "Đang bật" else "Không dùng (nên bật khi dùng Wi-Fi lạ)", if (vpn) Level.OK else Level.INFO)

        // 12. Chống lừa đảo: app lạ có quyền trợ năng
        val pm = ctx.packageManager
        val stores = setOf("com.android.vending", "com.heytap.market", "com.oppo.market",
            "com.sec.android.app.samsungapps", "com.xiaomi.mipicks", "com.huawei.appmarket")
        val strange = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.filter { it.isNotBlank() }?.map { it.substringBefore('/') }?.distinct().orEmpty()
            .filter {
                try {
                    val system = (pm.getApplicationInfo(it, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                    !system && pm.getInstallerPackageName(it) !in stores
                } catch (e: Exception) { false }
            }
        if (strange.isNotEmpty()) out += Check("Nghi ngờ mã độc lừa đảo",
            "${strange.joinToString { label(ctx, it) }} cài ngoài cửa hàng mà điều khiển được màn hình. Nếu có người lạ bảo bạn cài, hãy tắt mạng và gỡ ngay.",
            Level.BAD, 25)

        // 13. App điều khiển từ xa
        val remote = listOf("com.anydesk.anydeskandroid", "com.teamviewer.quicksupport.market",
            "com.teamviewer.teamviewer.market.mobile", "com.carriez.flutter_hbb", "com.sand.airdroid")
            .filter { try { pm.getPackageInfo(it, 0); true } catch (e: Exception) { false } }
        if (remote.isNotEmpty()) out += Check("Điều khiển từ xa",
            "Đang cài ${remote.joinToString { label(ctx, it) }}. Kẻ lừa đảo hay dùng để xem màn hình, không đọc mã cho người lạ.",
            Level.WARN, 8)

        return out
    }

    fun score(list: List<Check>): Int {
        val p = list.sumOf {
            when (it.level) {
                Level.BAD -> it.penalty
                Level.WARN -> it.penalty / 2 + 1
                else -> 0
            }
        }
        return (100 - p).coerceIn(0, 100)
    }

    fun verdict(score: Int) = when {
        score >= 80 -> "Thiết bị khá an toàn"
        score >= 55 -> "Cần cải thiện thêm"
        else -> "Nguy cơ cao – xử lý mục đỏ ngay"
    }
}
