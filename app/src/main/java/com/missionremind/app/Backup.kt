package com.missionremind.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

/**
 * Keeping the user's data safe.
 *
 * - Updates (and "Reinstall update") replace the app but keep its data: nothing to do.
 * - Uninstall wipes it. Android's Auto Backup (allowBackup + res/xml/data_extraction_rules.xml) copies the data
 *   to the user's Google account and puts it back on reinstall; Back up / Restore here does the same with a file.
 *
 * What's saved: tasks, characters, categories, your places, task photos and the app's settings.
 */
object Backup {
    private const val SETTINGS = "settings"
    private const val MARK = "scheduled"   // in noBackupFilesDir: missing after a fresh install or a restore

    private fun dataFiles(c: Context): List<File> =
        c.filesDir.listFiles().orEmpty().filter {
            it.isFile && it.name != "test_reminder.json" && (it.name.endsWith(".json") || it.name.startsWith("photo_"))
        }

    /** Writes a .zip with every data file plus the settings. */
    fun export(c: Context, to: Uri): Result<Int> = runCatching {
        val files = dataFiles(c)
        c.contentResolver.openOutputStream(to, "wt")!!.use { os ->
            ZipOutputStream(os).use { z ->
                z.putNextEntry(ZipEntry("yadone-backup.json"))
                z.write(JSONObject().put("app", "YaDone").put("version", Updater.currentCode)
                    .put("savedAt", System.currentTimeMillis()).toString().toByteArray())
                z.closeEntry()
                files.forEach { f -> z.putNextEntry(ZipEntry("files/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
                z.putNextEntry(ZipEntry("settings.json")); z.write(prefsToJson(c).toString().toByteArray()); z.closeEntry()
            }
        }
        files.size
    }

    /** Replaces all data with a backup file, then restarts the app so everything reloads and alarms are set again. */
    fun restore(c: Context, from: Uri): Result<Unit> = runCatching {
        val incoming = HashMap<String, ByteArray>()
        var settings: JSONObject? = null
        var ok = false
        c.contentResolver.openInputStream(from)!!.use { ins ->
            ZipInputStream(ins).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val bytes = z.readBytes()
                    when {
                        e.name == "yadone-backup.json" -> ok = true
                        e.name == "settings.json" -> settings = JSONObject(String(bytes))
                        e.name.startsWith("files/") -> {
                            val name = e.name.removePrefix("files/")
                            require(!name.contains('/') && !name.contains("..")) { "bad file name" }
                            incoming[name] = bytes
                        }
                    }
                }
            }
        }
        require(ok) { "This isn't a YaDone backup file." }
        dataFiles(c).forEach { it.delete() }
        incoming.forEach { (name, bytes) -> File(c.filesDir, name).writeBytes(bytes) }
        settings?.let { jsonToPrefs(c, it) }
        File(c.noBackupFilesDir, MARK).delete()
        restart(c)
    }

    /**
     * Once a day (when you leave the app): save a copy to Downloads/YaDone/YaDone auto backup.zip.
     * That folder survives uninstalling, so after a reinstall "I have a backup" can bring everything back.
     */
    fun autoBackup(c: Context) {
        val p = c.getSharedPreferences("backup", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - p.getLong("last", 0L) < 24 * 3600_000L) return
        if (dataFiles(c).none { it.name == "reminders.json" }) return          // nothing worth saving yet
        val app = c.applicationContext
        Thread {
            val old = p.getString("uri", null)?.let(Uri::parse)
            val ok = old != null && export(app, old).isSuccess                  // overwrite our own file
            if (!ok) {
                val v = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "YaDone auto backup.zip")
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/YaDone")
                }
                val uri = runCatching {
                    app.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                }.getOrNull() ?: return@Thread
                if (export(app, uri).isFailure) return@Thread
                p.edit().putString("uri", uri.toString()).apply()
            }
            p.edit().putLong("last", now).apply()
        }.start()
    }

    /** Fresh install or restored data: set every alarm and arrival zone once (not on normal launches, so snoozes stay). */
    fun ensureScheduled(c: Context) {
        val mark = File(c.noBackupFilesDir, MARK)
        if (mark.exists()) return
        Scheduler.rescheduleAll(c)
        Geo.sync(c)
        mark.writeText("1")
    }

    private fun restart(c: Context) {
        val launch = c.packageManager.getLaunchIntentForPackage(c.packageName)!!
        c.startActivity(Intent.makeRestartActivityTask(launch.component))
        exitProcess(0)
    }

    private fun prefsToJson(c: Context): JSONObject {
        val o = JSONObject()
        c.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).all.forEach { (k, v) ->
            when (v) {
                is Boolean -> o.put(k, JSONObject().put("t", "b").put("v", v))
                is Int -> o.put(k, JSONObject().put("t", "i").put("v", v))
                is Long -> o.put(k, JSONObject().put("t", "l").put("v", v))
                is Float -> o.put(k, JSONObject().put("t", "f").put("v", v.toDouble()))
                is String -> o.put(k, JSONObject().put("t", "s").put("v", v))
            }
        }
        return o
    }

    private fun jsonToPrefs(c: Context, o: JSONObject) {
        val e = c.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit().clear()
        o.keys().forEach { k ->
            val x = o.getJSONObject(k)
            when (x.optString("t")) {
                "b" -> e.putBoolean(k, x.getBoolean("v"))
                "i" -> e.putInt(k, x.getInt("v"))
                "l" -> e.putLong(k, x.getLong("v"))
                "f" -> e.putFloat(k, x.getDouble("v").toFloat())
                "s" -> e.putString(k, x.getString("v"))
            }
        }
        e.commit()
    }
}
