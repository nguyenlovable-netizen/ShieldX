package com.shieldx.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.provider.OpenableColumns
import android.widget.Toast
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat

class MainActivity : Activity() {
    private lateinit var content: FrameLayout
    private val navItems = mutableListOf<TextView>()
    private val names = listOf("Tổng quan", "Mạng", "Ứng dụng", "Cập nhật", "Két sắt", "Đèn LED")
    private val icons = listOf("◉", "≋", "▦", "↻", "▣", "✦")
    private var unlocked = false
    private var picking = false
    private var exportId = ""
    private val led by lazy { LedController(this) }
    private var ledDevices = linkedMapOf<String, android.bluetooth.BluetoothDevice>()
    private var classicDevices = linkedMapOf<String, android.bluetooth.BluetoothDevice>()
    private var ledConnected = false
    private var ledScanning = false
    private var current = -1
    private var animate = true
    private var paused = false
    private lateinit var pill: View

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.NAV

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
        }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(C.NAV)
        }
        names.forEachIndexed { i, t ->
            val v = tv("${icons[i]}\n$t", 11f, C.SUB, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(9), 0, dp(9))
                setOnClickListener { select(i) }
            }
            navItems.add(v)
            nav.addView(v, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        val bar = FrameLayout(this).apply { setBackgroundColor(C.NAV) }
        pill = View(this).apply { background = roundBg(C.TRACK, 20) }
        bar.addView(pill, FrameLayout.LayoutParams(0, dp(50), Gravity.CENTER_VERTICAL))
        bar.addView(nav, FrameLayout.LayoutParams(MATCH, WRAP))
        bar.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            val w = (r - l) / names.size
            if (pill.layoutParams.width != w - dp(12)) pill.post {
                pill.layoutParams.width = w - dp(12)
                pill.requestLayout()
                pill.translationX = (w * current + dp(6)).toFloat()
            }
        }
        root.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        setContentView(root)

        applySecure()
        requestPerms()
        select(0)
        autoCheckUpdate()
    }

    override fun onPause() {
        super.onPause()
        paused = true
    }

    override fun onResume() {
        super.onResume()
        if (paused && (current in 0..2 || current == 4)) select(current, false)
        paused = false
    }

    /** Khi ẩn thông tin: chặn chụp/quay/chia sẻ màn hình. */
    private fun applySecure() {
        if (Prefs.hide(this)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (current in 0..2) select(current, false)
    }

    private fun requestPerms() {
        val need = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) need += Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= 31) need += listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private fun select(i: Int, anim: Boolean = true) {
        val dir = if (i >= current) 1 else -1
        animate = anim
        current = i
        if (pill.width > 0) pill.animate().translationX((content.width / names.size * i + dp(6)).toFloat())
            .setDuration(420).setInterpolator(SPRING).start()
        navItems.forEachIndexed { idx, v -> v.setTextColor(if (idx == i) C.INFO else C.SUB) }
        content.removeAllViews()
        content.addView(
            when (i) {
                0 -> overview()
                1 -> network()
                2 -> apps()
                3 -> update()
                4 -> safe()
                else -> ledPage()
            }
        )
        if (anim) content.getChildAt(0).apply {
            translationX = (dp(60) * dir).toFloat()
            animate().translationX(0f).setDuration(420).setInterpolator(SMOOTH).start()
        }
    }

    private fun page(block: LinearLayout.() -> Unit): ScrollView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }
        col.block()
        if (animate) col.stagger()
        return ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(col)
        }
    }

    // ───────────── Tổng quan ─────────────
    private fun overview(): View {
        val checks = SecurityAudit.run(this)
        val pts = SecurityAudit.score(checks)
        return page {
            addView(tv("ShieldX", 34f, C.TEXT, true))
            addView(tv("Bảo mật thiết bị · v${BuildConfig.VERSION_NAME}", 13f, C.SUB), lp(bottom = 12))

            card {
                gravity = Gravity.CENTER_HORIZONTAL
                val sv = ScoreView(context).apply {
                    this.pts = pts
                    animated = animate
                    arcColor = when { pts >= 80 -> C.OK; pts >= 55 -> C.WARN; else -> C.BAD }
                }
                addView(sv, LinearLayout.LayoutParams(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
                addView(tv(SecurityAudit.verdict(pts), 15f, C.TEXT, true).apply { gravity = Gravity.CENTER }, lp(top = 6))
            }

            card {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                col.addView(tv("Giám sát thời gian thực", 15f, C.TEXT, true))
                col.addView(tv("Cảnh báo khi micro/camera bị dùng và khi vào Wi-Fi nguy hiểm", 12f, C.SUB))
                row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
                val sw = IosSwitch(context, Prefs.watch(context)) { toggleWatch(it) }
                row.addView(sw)
                addView(row)
            }

            card {
                val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                col.addView(tv("Ẩn thông tin máy", 15f, C.TEXT, true))
                col.addView(tv("Che IP, tên Wi-Fi; chặn chụp và chia sẻ màn hình ShieldX. Nhật ký luôn được mã hóa AES-256.", 12f, C.SUB))
                row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
                row.addView(IosSwitch(context, Prefs.hide(context)) { Prefs.setHide(context, it); applySecure() })
                addView(row)
            }

            card {
                addView(tv("Cảnh báo gần đây", 15f, C.TEXT, true))
                val logs = Prefs.logs(context).take(8)
                if (logs.isEmpty()) addView(tv("Chưa có cảnh báo nào.", 13f, C.SUB), lp(top = 6))
                else logs.forEach { addView(tv(it.replace("|", "  "), 12f, C.SUB), lp(top = 6)) }
            }

            card {
                addView(tv("Kiểm tra thiết bị", 15f, C.TEXT, true))
                checks.forEach { addView(checkRow(it)) }
            }
            addView(button("Quét lại") { select(0) })
        }
    }

    private fun toggleWatch(on: Boolean) {
        Prefs.setWatch(this, on)
        val i = Intent(this, WatchService::class.java)
        if (on) ContextCompat.startForegroundService(this, i) else stopService(i)
    }

    // ───────────── Mạng ─────────────
    private fun network(): View {
        val info = NetworkAudit.snapshot(this)
        val hide = Prefs.hide(this)
        val secret = setOf("Wi-Fi", "Địa chỉ IP", "DNS", "HTTP proxy")
        return page {
            addView(tv("Mạng", 34f, C.TEXT, true), lp(bottom = 12))
            card {
                addView(tv(if (hide) info.summary.replace(Regex("\".*\""), "••••••") else info.summary, 17f, info.level.color(), true))
                if (info.detail.isNotEmpty()) addView(tv(info.detail, 13f, C.SUB), lp(top = 4))
            }
            card { info.rows.forEach { addView(checkRow(if (hide && it.title in secret) it.copy(detail = "•••••• (đã ẩn)") else it)) } }
            card {
                addView(tv("Tăng cường bảo vệ", 17f, C.TEXT, true))
                addView(tv("Android buộc bạn tự xác nhận khi bật VPN. Các nút dưới đưa bạn đến đúng chỗ.", 12f, C.SUB), lp(bottom = 8))
                addView(button("VPN miễn phí 1.1.1.1 (Cloudflare)") { openWarp() }, lp(bottom = 8))
                addView(button("Cài đặt VPN của máy") { go(Intent(Settings.ACTION_VPN_SETTINGS)) }, lp(bottom = 8))
                addView(button("Mã hóa DNS (chép địa chỉ)") {
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("dns", "one.one.one.one"))
                    Toast.makeText(this@MainActivity, "Đã chép. Tìm 'DNS riêng tư' trong cài đặt rồi dán vào.", Toast.LENGTH_LONG).show()
                    go(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                }, lp(bottom = 8))
                addView(button("Khóa màn hình & bảo mật") { go(Intent(Settings.ACTION_SECURITY_SETTINGS)) })
            }
            val out = tv("", 13f, C.SUB)
            card {
                addView(tv("IP công khai", 15f, C.TEXT, true))
                addView(out, lp(top = 4, bottom = 8))
                addView(button("Xem IP công khai") {
                    out.text = "Đang kiểm tra..."
                    Thread {
                        val r = try {
                            val c = java.net.URL("https://api.ipify.org").openConnection()
                            c.connectTimeout = 8000; c.readTimeout = 8000
                            c.getInputStream().bufferedReader().use { it.readText() }
                        } catch (e: Exception) { "lỗi: ${e.message}" }
                        runOnUiThread { out.text = if (Prefs.hide(this@MainActivity)) "IP công khai: •••••• (tắt Ẩn thông tin để xem)" else "IP công khai: $r" }
                    }.start()
                })
            }
            addView(button("Quét lại") { select(1) })
        }
    }

    // ───────────── Ứng dụng ─────────────
    private fun apps(): View {
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val v = page {
            addView(tv("Ứng dụng", 34f, C.TEXT, true))
            addView(tv("App cài thêm đang giữ quyền nhạy cảm hoặc cài ngoài cửa hàng. Chạm để mở cài đặt quyền.", 12f, C.SUB), lp(bottom = 12))
            addView(holder)
            holder.addView(tv("Đang quét...", 13f, C.SUB))
        }
        Thread {
            val list = AppAudit.scan(this)
            runOnUiThread {
                if (current != 2) return@runOnUiThread
                holder.removeAllViews()
                if (list.isEmpty()) holder.addView(tv("Không có ứng dụng đáng chú ý.", 13f, C.SUB))
                list.forEach { a ->
                    val c = holder.card {
                        addView(tv(a.label, 15f, C.TEXT, true))
                        val line = (a.perms + if (a.sideload) listOf("cài ngoài cửa hàng") else emptyList()).joinToString(" · ")
                        addView(tv(line, 12f, if (a.sideload) C.WARN else C.SUB), lp(top = 2))
                    }
                    c.setOnClickListener {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}")))
                    }
                }
            }
        }.start()
        return v
    }

    private fun go(i: Intent) {
        try { startActivity(i) } catch (e: Exception) {
            Toast.makeText(this, "Máy không mở được mục này, hãy vào Cài đặt.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openWarp() {
        val pkg = "com.cloudflare.onedotonedotonedotone"
        go(packageManager.getLaunchIntentForPackage(pkg)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
    }

    // ───────────── Két sắt ─────────────
    @Suppress("DEPRECATION")
    private fun launch(i: Intent, code: Int) {
        picking = true
        try { startActivityForResult(i, code) } catch (e: Exception) { picking = false }
    }

    @Suppress("DEPRECATION")
    private fun unlock() {
        val i = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Mở két sắt", "Xác nhận là bạn")
        if (i == null) Toast.makeText(this, "Hãy đặt khóa màn hình trước.", Toast.LENGTH_LONG).show()
        else launch(i, 10)
    }

    private fun safe(): View = page {
        addView(tv("Két sắt", 34f, C.TEXT, true), lp(bottom = 8))
        addView(tv("Mã hóa ảnh, giấy tờ (tối đa 50 MB/file). Gỡ app hoặc xóa dữ liệu app là MẤT file trong két, hãy giữ một bản sao ở nơi an toàn.", 13f, C.WARN), lp(bottom = 14))
        if (!unlocked) addView(button("Mở khóa") { unlock() })
        else {
            addView(button("+ Thêm file") {
                launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 11)
            }, lp(bottom = 12))
            Safe.list(this@MainActivity).forEach { (id, name) ->
                card {
                    addView(tv(name, 15f, C.TEXT, true), lp(bottom = 8))
                    addView(button("Giải mã & lưu ra") {
                        exportId = id
                        launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name), 12)
                    })
                    addView(tv("Xóa khỏi két", 14f, C.BAD).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(12), 0, 0)
                        setOnClickListener {
                            AlertDialog.Builder(this@MainActivity).setMessage("Xóa vĩnh viễn $name?")
                                .setPositiveButton("Xóa") { _, _ -> Safe.delete(this@MainActivity, id); select(4, false) }
                                .setNegativeButton("Hủy", null).show()
                        }
                    })
                }
            }
        }
    }

    private fun work(done: String, job: () -> Unit) {
        Toast.makeText(this, "Đang xử lý...", Toast.LENGTH_SHORT).show()
        Thread {
            val msg = try { job(); done } catch (e: Exception) { "Lỗi: ${e.message}" }
            runOnUiThread {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                if (current == 4) select(4, false)
            }
        }.start()
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        picking = false
        if (result != RESULT_OK) return
        if (code == 10) { unlocked = true; select(4) }
        val uri = data?.data ?: return
        if (code == 11) work("Đã mã hóa vào két. Kiểm tra xong hãy tự xóa bản gốc.") {
            val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"
            contentResolver.openInputStream(uri)!!.use { Safe.add(this, name, it) }
        }
        if (code == 12) work("Đã giải mã và lưu.") {
            contentResolver.openOutputStream(uri)!!.use { Safe.export(this, exportId, it) }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!picking) unlocked = false
    }

    // ───────────── Đèn LED ─────────────
    private fun ledPage(): View = page {
        addView(tv("Đèn LED", 34f, C.TEXT, true), lp(bottom = 4))
        addView(tv("Dò và điều khiển đèn LED Bluetooth giá rẻ không cần app riêng. Nếu bấm màu mà đèn không đổi, bấm \"Đổi giao thức\" rồi thử lại.", 13f, C.SUB), lp(bottom = 14))

        if (!led.enabled()) { addView(tv("Hãy bật Bluetooth trước.", 14f, C.BAD)); return@page }

        if (!ledConnected) {
            addView(button(if (ledScanning) "Đang dò..." else "Dò thiết bị quanh đây (đèn, loa, tai nghe...)") { scanLed() }, lp(bottom = 12))
            ledDevices.forEach { (addr, dev) ->
                card {
                    addView(tv(try { dev.name ?: addr } catch (e: Exception) { addr }, 15f, C.TEXT, true))
                    addView(tv("Đèn LED (BLE) – chạm Kết nối để đổi màu", 12f, C.SUB), lp(top = 2))
                    addView(button("Kết nối") { connectLed(dev) }, lp(top = 8))
                }
            }
            classicDevices.forEach { (addr, dev) ->
                card {
                    addView(tv(try { dev.name ?: addr } catch (e: Exception) { addr }, 15f, C.TEXT, true))
                    addView(tv(led.kind(dev), 12f, C.SUB), lp(top = 2))
                    addView(button(if (dev.bondState == android.bluetooth.BluetoothDevice.BOND_BONDED) "Mở Cài đặt Bluetooth để nghe nhạc" else "Ghép đôi") { pairSpeaker(dev) }, lp(top = 8))
                }
            }
            if (ledDevices.isEmpty() && classicDevices.isEmpty() && !ledScanning)
                addView(tv("Chưa tìm thấy. Thiết bị phải đang bật và ở gần máy.", 13f, C.SUB))
            return@page
        }

        card {
            addView(tv("Đã kết nối · giao thức: ${led.proto.label}", 14f, C.OK, true))
            addView(button("Đổi giao thức") {
                val v = LedProto.values()
                led.proto = v[(v.indexOf(led.proto) + 1) % v.size]
                select(5, false)
            }, lp(top = 8))
        }
        card {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("Bật") { led.power(true) }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(8) })
            row.addView(button("Tắt") { led.power(false) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(row)
        }
        card {
            addView(tv("Chọn màu", 15f, C.TEXT, true), lp(bottom = 8))
            val colors = listOf(
                "Đỏ" to Triple(255, 0, 0), "Xanh lá" to Triple(0, 255, 0), "Xanh dương" to Triple(0, 0, 255),
                "Trắng" to Triple(255, 255, 255), "Vàng" to Triple(255, 200, 0), "Tím" to Triple(170, 0, 255),
                "Hồng" to Triple(255, 0, 150), "Cam" to Triple(255, 90, 0)
            )
            var row: LinearLayout? = null
            colors.forEachIndexed { i, (name, rgb) ->
                if (i % 2 == 0) { row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }; addView(row, lp(bottom = 8)) }
                val b = button(name) { led.color(rgb.first, rgb.second, rgb.third) }
                b.background = roundBg(android.graphics.Color.rgb(rgb.first, rgb.second, rgb.third), 16)
                b.setTextColor(if (rgb.first + rgb.second + rgb.third > 400) C.BG else C.TEXT)
                row!!.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (i % 2 == 0) marginEnd = dp(8) })
            }
        }
        addView(button("Ngắt kết nối") { led.close(); ledConnected = false; select(5, false) }, lp(top = 4))
    }

    private fun scanLed() {
        ledDevices.clear()
        classicDevices.clear()
        ledScanning = true
        select(5, false)
        var bleDone = false
        var classicDone = false
        fun maybeDone() { if (bleDone && classicDone) { ledScanning = false; if (current == 5) select(5, false) } }
        led.scan(
            onFound = { dev, _ -> ledDevices[dev.address] = dev; if (current == 5) select(5, false) },
            onDone = { bleDone = true; maybeDone() }
        )
        led.scanClassic(
            onFound = { dev -> classicDevices[dev.address] = dev; if (current == 5) select(5, false) },
            onDone = { classicDone = true; maybeDone() }
        )
    }

    private fun pairSpeaker(dev: android.bluetooth.BluetoothDevice) {
        if (dev.bondState == android.bluetooth.BluetoothDevice.BOND_BONDED) {
            Toast.makeText(this, "Đã ghép đôi. Mở Cài đặt Bluetooth, chạm vào tên thiết bị để kết nối rồi phát nhạc.", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return
        }
        Toast.makeText(this, "Đang ghép đôi... xác nhận mã trên 2 máy nếu được hỏi.", Toast.LENGTH_LONG).show()
        led.pair(dev) { ok ->
            if (ok) {
                Toast.makeText(this, "Ghép đôi xong! Mở Cài đặt Bluetooth để kết nối rồi phát nhạc.", Toast.LENGTH_LONG).show()
                go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            } else Toast.makeText(this, "Ghép đôi thất bại hoặc bị từ chối.", Toast.LENGTH_LONG).show()
            if (current == 5) select(5, false)
        }
    }

    private fun connectLed(dev: android.bluetooth.BluetoothDevice) {
        Toast.makeText(this, "Đang kết nối...", Toast.LENGTH_SHORT).show()
        led.connect(dev, onReady = { ok ->
            if (ok) { ledConnected = true; select(5, false) }
            else Toast.makeText(this, "Đèn không có lệnh ghi được – thử đèn khác.", Toast.LENGTH_LONG).show()
        }, onLost = {
            if (ledConnected) Toast.makeText(this, "Mất kết nối với đèn.", Toast.LENGTH_SHORT).show()
            ledConnected = false
            if (current == 5) select(5, false)
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        led.close()
        led.stopClassicScan()
    }

    // ───────────── Cập nhật ─────────────
    private fun update(): View {
        val status = tv("Chạm nút bên dưới để kiểm tra.", 14f, C.TEXT)
        val notes = tv("", 12f, C.SUB)
        val prog = tv("", 13f, C.OK, true)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        return page {
            addView(tv("Cập nhật", 34f, C.TEXT, true), lp(bottom = 12))
            card {
                addView(tv("Phiên bản hiện tại", 12f, C.SUB))
                addView(tv("v${BuildConfig.VERSION_NAME}  (build ${BuildConfig.VERSION_CODE})", 22f, C.TEXT, true))
                addView(tv("Nguồn: github.com/${BuildConfig.GITHUB_REPO}", 12f, C.SUB), lp(top = 4))
            }
            card {
                addView(status)
                addView(notes, lp(top = 6))
                addView(prog, lp(top = 6))
                addView(actions)
                addView(button("Kiểm tra cập nhật") { checkUpdate(status, notes, actions, prog) }, lp(top = 12))
            }
        }
    }

    private fun checkUpdate(status: TextView, notes: TextView, actions: LinearLayout, prog: TextView) {
        status.text = "Đang kiểm tra..."
        Thread {
            try {
                val r = Updater.latest()
                runOnUiThread {
                    actions.removeAllViews()
                    when {
                        r == null -> status.text = "Chưa có bản phát hành nào trên GitHub."
                        Updater.isNewer(r.tag, BuildConfig.VERSION_NAME) -> {
                            status.text = "Có bản mới: ${r.tag}"
                            notes.text = r.notes.take(600)
                            actions.addView(button("Tải & cài đặt (${r.size / 1048576} MB)") { download(r, prog) }, lp(top = 12))
                        }
                        else -> status.text = "Bạn đang dùng bản mới nhất ✔"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Không kiểm tra được: ${e.message}" }
            }
        }.start()
    }

    private fun download(r: Updater.Release, prog: TextView) {
        prog.text = "Đang tải..."
        Thread {
            try {
                val f = Updater.download(this, r) { p -> runOnUiThread { prog.text = "Đang tải $p%" } }
                runOnUiThread {
                    prog.text = "Đã xác thực SHA-256 ✔ – mở trình cài đặt"
                    Updater.install(this, f)
                }
            } catch (e: Exception) {
                runOnUiThread { prog.text = "Lỗi: ${e.message}" }
            }
        }.start()
    }

    private fun autoCheckUpdate() {
        if (System.currentTimeMillis() - Prefs.lastCheck(this) < 6 * 3600_000L) return
        Thread {
            try {
                val r = Updater.latest()
                Prefs.setLastCheck(this, System.currentTimeMillis())
                if (r != null && Updater.isNewer(r.tag, BuildConfig.VERSION_NAME)) {
                    runOnUiThread {
                        AlertDialog.Builder(this)
                            .setTitle("Có bản cập nhật ${r.tag}")
                            .setMessage(r.notes.take(400))
                            .setPositiveButton("Cập nhật") { _, _ -> select(3) }
                            .setNegativeButton("Để sau", null)
                            .show()
                    }
                }
            } catch (e: Exception) { }
        }.start()
    }
}
