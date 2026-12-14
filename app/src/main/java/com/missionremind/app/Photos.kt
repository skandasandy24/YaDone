package com.missionremind.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.ContactsContract
import java.io.File
import java.io.InputStream

/** Caller photos: picked images are cropped square, shrunk and kept in the app's private storage. */
object Photos {
    private const val SIZE = 640

    private fun square(b: Bitmap): Bitmap {
        val s = minOf(b.width, b.height)
        val sq = Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s)
        return if (s > SIZE) Bitmap.createScaledBitmap(sq, SIZE, SIZE, true) else sq
    }

    private fun write(c: Context, id: Long, b: Bitmap): String {
        val f = File(c.filesDir, "photo_${id}_${System.currentTimeMillis()}.jpg")
        f.outputStream().use { square(b).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return f.path
    }

    /** From the photo picker. */
    fun fromUri(c: Context, id: Long, uri: Uri): String? = runCatching {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            val s = info.size
            val scale = (SIZE * 1.5f) / minOf(s.width, s.height)
            if (scale < 1f) d.setTargetSize((s.width * scale).toInt(), (s.height * scale).toInt())
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        write(c, id, bmp)
    }.getOrNull()

    private fun fromStream(c: Context, id: Long, input: InputStream): String? = runCatching {
        input.use { BitmapFactory.decodeStream(it) }?.let { write(c, id, it) }
    }.getOrNull()

    /** From a picked contact: returns its name and, if it has one, a copy of its photo. */
    fun fromContact(c: Context, id: Long, contactUri: Uri): Pair<String?, String?> {
        val name = runCatching {
            c.contentResolver.query(contactUri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) cur.getString(0) else null
            }
        }.getOrNull()
        val photo = runCatching {
            ContactsContract.Contacts.openContactPhotoInputStream(c.contentResolver, contactUri, true)
                ?.let { fromStream(c, id, it) }
        }.getOrNull()
        return name to photo
    }

    fun load(path: String?): Bitmap? = path?.let { p -> runCatching { BitmapFactory.decodeFile(p) }.getOrNull() }
}
