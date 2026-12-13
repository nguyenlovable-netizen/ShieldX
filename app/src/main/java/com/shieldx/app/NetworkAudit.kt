package com.shieldx.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import java.net.Inet4Address

data class NetInfo(val key: String, val summary: String, val detail: String, val level: Level, val rows: List<Check>)

@Suppress("DEPRECATION")
object NetworkAudit {

    fun classify(cap: String): Pair<String, Level> = when {
        cap.isBlank() -> "Chưa xác định (cần cấp quyền Vị trí)" to Level.INFO
        cap.contains("WEP") -> "WEP – rất yếu, bẻ khóa trong vài phút" to Level.BAD
        cap.contains("SAE") || cap.contains("WPA3") -> "WPA3 – rất tốt" to Level.OK
        cap.contains("WPA2") || cap.contains("RSN") -> "WPA2 – tốt" to Level.OK
        cap.contains("WPA") -> "WPA đời đầu – yếu" to Level.WARN
        cap.contains("OWE") -> "Enhanced Open (OWE) – mã hóa nhưng không xác thực" to Level.WARN
        else -> "MỞ – không mã hóa, ai cũng nghe lén được" to Level.BAD
    }

    private fun worst(a: Level, b: Level): Level {
        val order = listOf(Level.INFO, Level.OK, Level.WARN, Level.BAD)
        return if (order.indexOf(a) >= order.indexOf(b)) a else b
    }

    fun snapshot(ctx: Context): NetInfo {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val nets = cm.allNetworks.mapNotNull { n ->
            cm.getNetworkCapabilities(n)?.let { Triple(n, it, cm.getLinkProperties(n)) }
        }
        val vpn = nets.any { it.second.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
        val wifi = nets.firstOrNull {
            it.second.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !it.second.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        val cell = nets.firstOrNull {
            it.second.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                !it.second.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        if (wifi == null && cell == null) {
            return NetInfo("none", "Không có mạng", "", Level.INFO, listOf(Check("Kết nối", "Đang ngoại tuyến", Level.INFO)))
        }

        val rows = mutableListOf<Check>()

        if (wifi != null) {
            val caps = wifi.second
            val lp = wifi.third
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ci = wm.connectionInfo
            val ssid = ci?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
            val bssid = ci?.bssid
            val scan = try { wm.scanResults ?: emptyList() } catch (e: Exception) { emptyList() }
            val me = scan.firstOrNull { bssid != null && it.BSSID.equals(bssid, true) }
                ?: scan.firstOrNull { ssid != null && it.SSID == ssid }
            val (secText, secLevel) = classify(me?.capabilities.orEmpty())
            var lvl = secLevel

            rows += Check("Wi-Fi", ssid ?: "Tên mạng ẩn (cần quyền Vị trí để xem)", Level.INFO)
            rows += Check("Mã hóa", secText, secLevel)
            if (ci != null) {
                val band = if (ci.frequency > 4900) "5 GHz" else "2.4 GHz"
                rows += Check("Tín hiệu", "${ci.rssi} dBm · ${ci.linkSpeed} Mbps · $band", Level.INFO)
            }
            if (lp != null) {
                val ip = lp.linkAddresses.firstOrNull { it.address is Inet4Address }?.address?.hostAddress
                val gw = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
                rows += Check("Địa chỉ IP", "${ip ?: "?"} · cổng ${gw ?: "?"}", Level.INFO)
                rows += Check("DNS", lp.dnsServers.joinToString { it.hostAddress ?: "" }.ifBlank { "?" }, Level.INFO)
                if (Build.VERSION.SDK_INT >= 28) {
                    rows += if (lp.isPrivateDnsActive) Check("DNS riêng tư", "Đang bật – truy vấn DNS được mã hóa", Level.OK)
                    else Check("DNS riêng tư", "Chưa bật – nhà mạng/quán Wi-Fi thấy bạn vào trang nào", if (secLevel == Level.OK) Level.INFO else Level.WARN)
                }
                if (lp.httpProxy != null) {
                    rows += Check("HTTP proxy", "Có proxy: ${lp.httpProxy} – lưu lượng có thể đi qua trung gian", Level.WARN)
                    lvl = worst(lvl, Level.WARN)
                }
            }
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
                rows += Check("Trang đăng nhập Wi-Fi", "Mạng yêu cầu đăng nhập web – cẩn thận trang giả mạo", Level.WARN)
                lvl = worst(lvl, Level.WARN)
            }
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                rows += Check("Internet", "Chưa xác nhận có Internet", Level.WARN)
            }
            rows += when {
                vpn -> Check("VPN", "Đang bật – dữ liệu được mã hóa đầu-cuối đến máy chủ VPN", Level.OK)
                secLevel == Level.BAD -> Check("VPN", "Mạng không an toàn mà CHƯA bật VPN", Level.BAD)
                else -> Check("VPN", "Không dùng", Level.INFO)
            }

            val detail = when {
                vpn -> "Có VPN bảo vệ. $secText."
                secLevel == Level.BAD -> "$secText. Hãy bật VPN, tránh đăng nhập ngân hàng/mạng xã hội."
                lvl == Level.WARN -> "$secText. Có điểm đáng ngờ, xem chi tiết trong ShieldX."
                else -> "$secText. Kết nối ổn."
            }
            val finalLevel = if (vpn && lvl == Level.BAD) Level.WARN else lvl
            return NetInfo("wifi:${bssid ?: ssid ?: "?"}", "Wi-Fi ${ssid?.let { "\"$it\"" } ?: "(ẩn tên)"} · $secText", detail, finalLevel, rows)
        }

        rows += Check("Dữ liệu di động", "Đang dùng mạng di động", Level.INFO)
        rows += Check("VPN", if (vpn) "Đang bật" else "Không dùng", if (vpn) Level.OK else Level.INFO)
        rows += Check("Lưu ý", "Mạng di động an toàn hơn Wi-Fi công cộng, nhưng vẫn nên dùng VPN ở nơi lạ", Level.INFO)
        return NetInfo("cell", "Dữ liệu di động", "Đã chuyển sang dữ liệu di động.", Level.OK, rows)
    }
}
