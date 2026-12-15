package com.yadone.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates from GitHub Releases. Every push to the repo builds a signed APK and publishes it as release
 * v<build number> (see .github/workflows/release.yml). The app compares that number with its own versionCode.
 *
 * Android's rules: the first update needs the user to tap Install (and to allow "install unknown apps" for
 * YaDone once). After that YaDone is its own installer, so later updates can install with no prompt.
 */
object Updater {
    const val REPO = "skandasandy24/YaDone"
    private const val CHECK_EVERY_MS = 30 * 60 * 1000L

    data class Release(val code: Int, val name: String, val apkUrl: String, val sizeBytes: Long, val notes: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val latest: Release?) : State
        /** Newer version found but not downloaded yet (we're on mobile data, or auto-download was skipped). */
        data class Available(val rel: Release) : State
        data class Downloading(val rel: Release, val progress: Float) : State
        data class Ready(val rel: Release) : State
        data class Installing(val rel: Release) : State
        data class Failed(val message: String) : State
    }

    val state = MutableStateFlow<State>(State.Idle)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    val currentCode: Int get() = BuildConfig.VERSION_CODE
    val currentName: String get() = BuildConfig.VERSION_NAME

    private fun prefs(c: Context) = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private fun apkFile(c: Context) = File(c.cacheDir, "update.apk")

    /** On app open: at most every 30 minutes; on Wi-Fi a newer version downloads by itself. */
    fun autoCheck(c: Context) {
        val now = System.currentTimeMillis()
        if (now - prefs(c).getLong("last", 0L) < CHECK_EVERY_MS) return
        prefs(c).edit().putLong("last", now).apply()
        check(c, auto = true)
    }

    /** "Check for updates": always asks GitHub now. */
    fun check(c: Context, auto: Boolean = false) {
        if (job?.isActive == true) return
        val app = c.applicationContext
        job = scope.launch {
            state.value = State.Checking
            val rel = runCatching { latest() }.getOrElse {
                state.value = if (auto) State.Idle else State.Failed("Couldn't reach GitHub. Check your internet and try again.")
                return@launch
            }
            when {
                rel == null || rel.code <= currentCode -> state.value = State.UpToDate(rel)
                auto && isMetered(app) -> state.value = State.Available(rel)
                else -> download(app, rel, installAfter = false)   // the private one: we are already inside [job]
            }
        }
    }

    /** "Reinstall update": downloads the newest release again and installs it, even if it's the version you have. */
    fun reinstall(c: Context) {
        if (job?.isActive == true) return
        val app = c.applicationContext
        job = scope.launch {
            state.value = State.Checking
            val rel = runCatching { latest() }.getOrNull()
            if (rel == null) { state.value = State.Failed("No published version found yet."); return@launch }
            download(app, rel, installAfter = true)
        }
    }

    fun download(c: Context, rel: Release) {
        if (job?.isActive == true) return
        job = scope.launch { download(c.applicationContext, rel, installAfter = false) }
    }

    private fun latest(): Release? {
        val con = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        con.setRequestProperty("Accept", "application/vnd.github+json")
        con.setRequestProperty("User-Agent", "YaDone-updater")
        con.connectTimeout = 15000; con.readTimeout = 15000
        if (con.responseCode == 404) return null
        if (con.responseCode !in 200..299) error("HTTP ${con.responseCode}")
        val o = JSONObject(con.inputStream.bufferedReader().readText())
        val code = o.optString("tag_name").removePrefix("v").toIntOrNull() ?: return null
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk"))
                return Release(code, o.optString("name").removePrefix("YaDone ").ifBlank { "$code" }, a.getString("browser_download_url"), a.optLong("size"), o.optString("body"))
        }
        return null
    }

    private fun download(c: Context, rel: Release, installAfter: Boolean) {
        state.value = State.Downloading(rel, 0f)
        val out = apkFile(c)
        val ok = runCatching {
            var url = URL(rel.apkUrl)
            var con: HttpURLConnection
            var hops = 0
            while (true) {   // GitHub redirects release files to its file host
                con = url.openConnection() as HttpURLConnection
                con.instanceFollowRedirects = false
                con.setRequestProperty("User-Agent", "YaDone-updater")
                con.connectTimeout = 20000; con.readTimeout = 30000
                val loc = con.getHeaderField("Location")
                if (con.responseCode in 300..399 && loc != null && hops++ < 6) { url = URL(url, loc); continue }
                break
            }
            if (con.responseCode !in 200..299) error("HTTP ${con.responseCode}")
            val total = con.contentLengthLong.takeIf { it > 0 } ?: rel.sizeBytes
            con.inputStream.use { inp ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var done = 0L; var last = 0L
                    while (true) {
                        val n = inp.read(buf); if (n < 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0 && done - last > 512 * 1024) { last = done; state.value = State.Downloading(rel, done.toFloat() / total) }
                    }
                }
            }
        }.isSuccess
        if (!ok) { out.delete(); state.value = State.Failed("The download didn't finish. Try again."); return }
        state.value = State.Ready(rel)
        if (installAfter) install(c)
    }

    /** True once YaDone installed itself before: then updates need no tap. */
    fun silentPossible(c: Context): Boolean = runCatching {
        c.packageManager.getInstallSourceInfo(c.packageName).installingPackageName == c.packageName
    }.getOrDefault(false)

    fun canInstall(c: Context) = c.packageManager.canRequestPackageInstalls()

    /** Opens the one-time "Allow from this source" screen for YaDone. */
    fun allowInstallsIntent(c: Context) =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Installs the downloaded update. The app closes when it is replaced; a notification says it's updated. */
    fun install(c: Context) {
        val rel = (state.value as? State.Ready)?.rel ?: return
        val f = apkFile(c)
        if (!f.exists()) { state.value = State.Failed("The update file is missing. Check again."); return }
        if (!canInstall(c)) { c.startActivity(allowInstallsIntent(c)); return }
        state.value = State.Installing(rel)
        runCatching {
            val pi = c.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(c.packageName)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = pi.createSession(params)
            pi.openSession(id).use { s ->
                s.openWrite("yadone.apk", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
                val cb = PendingIntent.getBroadcast(c, 7, Intent(c, UpdateReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                s.commit(cb.intentSender)
            }
        }.onFailure { state.value = State.Failed("Couldn't start the install: ${it.message}") }
    }

    /** Leaving the app with an update downloaded: install it quietly if Android allows it without a tap. */
    fun installIfQuiet(c: Context) {
        if (state.value is State.Ready && silentPossible(c) && canInstall(c)) install(c)
    }

    private fun isMetered(c: Context) = c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    internal fun failed(msg: String) { state.value = State.Failed(msg) }
}

/** Result of an install session: asks for the tap when Android needs it, reports failures. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                              else i.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit   // the app is replaced; UpdatedReceiver posts the note
            else -> Updater.failed(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { "Install failed: $it" }
                ?: "Install was cancelled.")
        }
    }
}

/** After YaDone is replaced by a new version: a notification to say so (tap opens the app). */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("updates", "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE)
        nm.notify(4242, Notification.Builder(c, "updates")
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle("YaDone updated")
            .setContentText("You're on version ${BuildConfig.VERSION_NAME}. Tap to open.")
            .setContentIntent(open).setAutoCancel(true).build())
    }
}
