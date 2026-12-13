package com.shieldx.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object Updater {
    data class Release(val tag: String, val notes: String, val apkUrl: String, val shaUrl: String?, val size: Long)

    private fun getText(url: String, json: Boolean): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "ShieldX")
        if (json) c.setRequestProperty("Accept", "application/vnd.github+json")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    /** Lấy bản phát hành mới nhất trên GitHub (repo phải public). */
    fun latest(): Release? {
        val body = try {
            getText("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest", true)
        } catch (e: FileNotFoundException) { return null }
        val j = JSONObject(body)
        val assets = j.getJSONArray("assets")
        var apk: String? = null
        var sha: String? = null
        var size = 0L
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.getString("name")
            val url = a.getString("browser_download_url")
            if (name.endsWith(".apk")) { apk = url; size = a.optLong("size") }
            else if (name.endsWith(".sha256")) sha = url
        }
        val notes = if (j.isNull("body")) "" else j.optString("body")
        return apk?.let { Release(j.getString("tag_name"), notes, it, sha, size) }
    }

    private fun nums(s: String) = s.trim().removePrefix("v").split('.', '-').mapNotNull { it.toIntOrNull() }

    fun isNewer(remote: String, local: String): Boolean {
        val r = nums(remote)
        val l = nums(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Tải APK, kiểm tra SHA-256 so với file .sha256 trong bản phát hành. */
    fun download(ctx: Context, rel: Release, onProgress: (Int) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "update.apk")
        val c = URL(rel.apkUrl).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "ShieldX")
        val total = if (c.contentLengthLong > 0) c.contentLengthLong else rel.size
        val md = MessageDigest.getInstance("SHA-256")
        c.inputStream.use { input ->
            f.outputStream().use { out ->
                val buf = ByteArray(32768)
                var done = 0L
                var last = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    md.update(buf, 0, n)
                    done += n
                    if (total > 0) {
                        val p = (done * 100 / total).toInt()
                        if (p != last) { last = p; onProgress(p) }
                    }
                }
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        rel.shaUrl?.let {
            val expect = getText(it, false).trim().split(Regex("\\s+"))[0].lowercase()
            if (expect != hex) {
                f.delete()
                throw SecurityException("Sai mã SHA-256 – file có thể bị can thiệp, đã hủy cài.")
            }
        }
        return f
    }

    fun install(ctx: Context, f: File) {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
