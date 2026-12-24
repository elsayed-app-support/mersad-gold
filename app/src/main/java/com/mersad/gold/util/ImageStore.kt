package com.mersad.gold.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.util.UUID

/** حفظ صورة الفاتورة داخل مساحة التطبيق الخاصة، مشفّرة إن أمكن. لا تُرسل لأي جهة خارجية. */
object ImageStore {

    fun importImage(context: Context, uri: Uri): String? {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            ?: return null
        val dir = File(context.filesDir, "invoices").apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val encrypted = CryptoStore.encrypt(bytes)
        return if (encrypted != null) {
            val f = File(dir, id + ".enc")
            f.writeBytes(encrypted)
            f.absolutePath
        } else {
            val f = File(dir, id + ".jpg")
            f.writeBytes(bytes)
            f.absolutePath
        }
    }

    fun loadBitmap(path: String?): Bitmap? {
        val f = path?.let { File(it) } ?: return null
        if (!f.exists()) return null
        val bytes = if (f.name.endsWith(".enc")) CryptoStore.decrypt(f.readBytes()) else f.readBytes()
        return bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }

    fun delete(path: String?) {
        path?.let { runCatching { File(it).delete() } }
    }
}
