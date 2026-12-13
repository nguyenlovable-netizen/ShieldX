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

    @Synchronized
    fun log(c: Context, msg: String) {
        val old = try { JSONArray(sp(c).getString("log", "[]")) } catch (e: Exception) { JSONArray() }
        val n = JSONArray()
        n.put(SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date()) + "|" + msg)
        for (i in 0 until minOf(old.length(), 39)) n.put(old.getString(i))
        sp(c).edit().putString("log", n.toString()).apply()
    }

    fun logs(c: Context): List<String> {
        val a = try { JSONArray(sp(c).getString("log", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until a.length()).map { a.getString(it) }
    }
}
