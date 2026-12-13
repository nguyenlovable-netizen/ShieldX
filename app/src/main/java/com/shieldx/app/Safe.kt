package com.shieldx.app

import android.content.Context
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/** Két sắt: mỗi file được mã hóa AES-256-GCM, tên file cũng được mã hóa. */
object Safe {
    private const val MAX = 50L * 1024 * 1024
    private fun dir(c: Context) = File(c.filesDir, "safe").apply { mkdirs() }

    fun list(c: Context): List<Pair<String, String>> =
        dir(c).listFiles().orEmpty().filter { it.name.endsWith(".bin") }.map {
            val id = it.name.removeSuffix(".bin")
            val f = File(dir(c), "$id.name")
            id to ((if (f.exists()) Vault.open(f.readText()) else null) ?: "(không đọc được tên)")
        }.sortedBy { it.second.lowercase() }

    private fun pump(cipher: Cipher, input: InputStream, out: OutputStream) {
        val buf = ByteArray(65536)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            require(total <= MAX + 16) { "File lớn hơn 50 MB" }
            cipher.update(buf, 0, n)?.let { out.write(it) }
        }
        cipher.doFinal()?.let { out.write(it) }
    }

    fun add(c: Context, name: String, input: InputStream) {
        val id = UUID.randomUUID().toString()
        val tmp = File(dir(c), "$id.tmp")
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, Vault.key())
            tmp.outputStream().use { out ->
                out.write(cipher.iv)
                pump(cipher, input, out)
            }
            File(dir(c), "$id.name").writeText(requireNotNull(Vault.seal(name)))
            check(tmp.renameTo(File(dir(c), "$id.bin"))) { "Không lưu được" }
        } finally {
            tmp.delete()
        }
    }

    fun export(c: Context, id: String, out: OutputStream) {
        DataInputStream(File(dir(c), "$id.bin").inputStream()).use { input ->
            val iv = ByteArray(12)
            input.readFully(iv)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, Vault.key(), GCMParameterSpec(128, iv))
            pump(cipher, input, out)
        }
    }

    fun delete(c: Context, id: String) {
        File(dir(c), "$id.bin").delete()
        File(dir(c), "$id.name").delete()
    }
}
