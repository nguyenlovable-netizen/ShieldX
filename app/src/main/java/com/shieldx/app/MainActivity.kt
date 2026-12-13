package com.shieldx.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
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
    private val names = listOf("Tổng quan", "Mạng", "Ứng dụng", "Cập nhật")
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
            val v = tv(t, 12f, C.SUB, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(15), 0, dp(15))
                setOnClickListener { select(i) }
            }
            navItems.add(v)
            nav.addView(v, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        val bar = FrameLayout(this).apply { setBackgroundColor(C.NAV) }
        pill = View(this).apply { background = roundBg(C.TRACK, 20) }
        bar.addView(pill, FrameLayout.LayoutParams(0, dp(38), Gravity.CENTER_VERTICAL))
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
        if (paused && current in 0..2) select(current, false)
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
        val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private fun select(i: Int, anim: Boolean = true) {
        animate = anim
        current = i
        if (pill.width > 0) pill.animate().translationX((content.width / names.size * i + dp(6)).toFloat())
            .setDuration(420).setInterpolator(SPRING).start()
        navItems.forEachIndexed { idx, v -> v.setTextColor(if (idx == i) C.OK else C.SUB) }
        content.removeAllViews()
        content.addView(
            when (i) {
                0 -> overview()
                1 -> network()
                2 -> apps()
                else -> update()
            }
        )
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
            addView(tv("ShieldX", 26f, C.TEXT, true))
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
            addView(tv("Mạng", 26f, C.TEXT, true), lp(bottom = 12))
            card {
                addView(tv(if (hide) info.summary.replace(Regex("\".*\""), "••••••") else info.summary, 17f, info.level.color(), true))
                if (info.detail.isNotEmpty()) addView(tv(info.detail, 13f, C.SUB), lp(top = 4))
            }
            card { info.rows.forEach { addView(checkRow(if (hide && it.title in secret) it.copy(detail = "•••••• (đã ẩn)") else it)) } }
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
            addView(tv("Ứng dụng", 26f, C.TEXT, true))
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

    // ───────────── Cập nhật ─────────────
    private fun update(): View {
        val status = tv("Chạm nút bên dưới để kiểm tra.", 14f, C.TEXT)
        val notes = tv("", 12f, C.SUB)
        val prog = tv("", 13f, C.OK, true)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        return page {
            addView(tv("Cập nhật", 26f, C.TEXT, true), lp(bottom = 12))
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
