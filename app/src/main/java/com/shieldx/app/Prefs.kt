package com.shieldx.app

import android.content.Context
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("shieldx", Context.MODE_PRIVATE)

    fun watch(c: Context) = sp(c).getBoolean("watch", false)
    fun setWatch(c: Context, on: Boolean) = sp(c).edit().putBoolean("watch", on).apply()

    fun lastCheck(c: Context) = sp(c).getLong("lastCheck", 0L)
    fun setLastCheck(c: Context, t: Long) = sp(c).edit().putLong("lastCheck", t).apply()

    fun hide(c: Context) = sp(c).getBoolean("hide", true)
    fun setHide(c: Context, on: Boolean) = sp(c).edit().putBoolean("hide", on).apply()

    private fun read(c: Context): JSONArray = try {
        val enc = sp(c).getString("log_enc", null)
        // "log" là dữ liệu chưa mã hóa của bản 1.0.0
        JSONArray(if (enc != null) Vault.open(enc) ?: "[]" else sp(c).getString("log", "[]"))
    } catch (e: Exception) { JSONArray() }

    private fun write(c: Context, a: JSONArray) {
        val enc = Vault.seal(a.toString()) ?: return
        sp(c).edit().putString("log_enc", enc).remove("log").apply()
    }

    @Synchronized
    fun log(c: Context, msg: String) {
        val old = read(c)
        val n = JSONArray()
        n.put(SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date()) + "|" + msg)
        for (i in 0 until minOf(old.length(), 39)) n.put(old.getString(i))
        write(c, n)
    }

    @Synchronized
    fun logs(c: Context): List<String> {
        val a = read(c)
        if (sp(c).contains("log")) write(c, a)
        return (0 until a.length()).map { a.getString(it) }
    }
}
