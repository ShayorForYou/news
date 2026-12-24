package com.shayor.meridian

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.shayor.meridian.data.Refused
import com.shayor.meridian.data.Release
import com.shayor.meridian.data.Releases
import com.shayor.meridian.data.Repository
import com.shayor.meridian.data.fetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Where the app stands with its own updates. */
sealed interface Update {
    data object Unknown : Update
    data object Checking : Update
    data object Latest : Update
    /** The check itself failed. */
    data class Unreachable(val why: String) : Update
    /** There is a newer version. [problem] says why the last attempt to install it came to nothing. */
    data class Ready(val release: Release, val problem: String? = null) : Update
    data class Loading(val release: Release) : Update
    data class Installing(val release: Release) : Update
}

/**
 * Finds new versions on GitHub and hands them to Android to install. Android itself makes sure that an update is signed with the same
 * key as the app it replaces. The file is kept only until the update has succeeded, so trying again needs no second download.
 */
class Updater(private val context: Context, private val http: OkHttpClient, private val scope: CoroutineScope) {
    private val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val version: String = info.versionName.orEmpty()

    private val now = MutableStateFlow<Update>(Update.Unknown)
    val state: StateFlow<Update> = now
    private val done = MutableStateFlow(0f)
    /** How much of the file has arrived, from 0 to 1. */
    val progress: StateFlow<Float> = done

    private val folder = File(context.cacheDir, "updates")
    private var work: Job? = null
    /** The installation Android was last asked for. News of earlier ones no longer matters. */
    @Volatile
    private var session = 0
    /** Whether this app could already install others when Android was asked. If not, Android first sends the reader to its settings. */
    @Volatile
    private var allowed = true
    /** Whether the app is on screen. Android lets it ask nothing from behind another one. */
    @Volatile
    private var visible = false
    /** An installation to go on with when the reader comes back. */
    @Volatile
    private var waiting: Release? = null

    /** Settles once whatever the last run left behind is gone. True when it was the file of the version that now runs. */
    private val cleaned = CompletableDeferred<Boolean>()

    init {
        scope.launch(Dispatchers.IO) { cleaned.complete(runCatching { clean() }.getOrDefault(false)) }
    }

    suspend fun justUpdated() = cleaned.await()

    /** Deletes the files of versions that are installed by now, and downloads that never ended. */
    private fun clean(): Boolean {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        var updated = false
        folder.listFiles()?.forEach { file ->
            val of = file.name.removeSuffix(END)
            if (file.name.endsWith(END) && Releases.newer(of, version)) return@forEach
            if (of == version) updated = true
            file.delete()
        }
        folder.delete() // only works when it is empty
        return updated
    }

    fun check() {
        if (now.value !is Update.Unknown && now.value !is Update.Latest && now.value !is Update.Unreachable) return
        now.value = Update.Checking
        work = scope.launch {
            now.value = try {
                val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").cacheControl(Repository.ASK).build()
                val found = http.fetch(request) { Releases.read(it.body.string()) }
                if (found != null && Releases.newer(found.version, version)) Update.Ready(found) else Update.Latest
            } catch (e: CancellationException) {
                throw e
            } catch (e: Refused) {
                Update.Unreachable(if (e.code == 403 || e.code == 429) "Too many checks for now. Try again in an hour" else "The update server didn’t answer as expected")
            } catch (e: IOException) {
                Update.Unreachable("No connection. Try again in a moment")
            } catch (e: Exception) {
                Update.Unreachable("The update server didn’t answer as expected")
            }
        }
    }

    fun install(release: Release) {
        if (now.value !is Update.Ready && now.value !is Update.Installing) return
        val before = work
        waiting = null
        done.value = 0f
        now.value = Update.Loading(release)
        work = scope.launch {
            try {
                before?.join() // a cancelled download may still be putting its file away
                cleaned.await()
                val file = File(folder, release.version + END)
                if (!runInterruptible(Dispatchers.IO) { file.exists() && matches(file, release) }) load(release, file)
                now.value = Update.Installing(release)
                runInterruptible(Dispatchers.IO) { inspect(file); hand(file) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Unusable) {
                ensureActive()
                File(folder, release.version + END).delete()
                now.value = Update.Ready(release, e.message)
            } catch (e: Exception) {
                ensureActive() // cancelling breaks the connection, which is not worth a complaint
                now.value = Update.Ready(release, if (now.value is Update.Installing) "Android couldn’t start the installation" else "The download stopped. Check your connection and try again")
            }
        }
    }

    fun cancel() {
        val release = (now.value as? Update.Loading)?.release ?: return
        work?.cancel()
        now.value = Update.Ready(release)
    }

    private suspend fun load(release: Release, file: File) {
        folder.mkdirs()
        val part = File(folder, release.version + ".part")
        try {
            // A slow connection may need minutes, as long as something keeps arriving.
            val patient = http.newBuilder().cache(null).callTimeout(0, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
            patient.fetch(Request.Builder().url(release.url).build()) { response ->
                val all = response.body.contentLength().takeIf { it > 0 } ?: release.size
                response.body.byteStream().use { from ->
                    part.outputStream().use { to ->
                        val buffer = ByteArray(64 * 1024)
                        var sum = 0L
                        while (true) {
                            val n = from.read(buffer)
                            if (n < 0) break
                            to.write(buffer, 0, n)
                            sum += n
                            if (all > 0) done.value = (sum.toFloat() / all).coerceAtMost(1f)
                        }
                    }
                }
                if (!matches(part, release)) throw Unusable("The download was damaged. Try again")
                if (!part.renameTo(file)) throw IOException("Can't keep the file")
            }
        } finally {
            part.delete()
        }
    }

    private fun matches(file: File, release: Release): Boolean {
        if (release.size > 0 && file.length() != release.size) return false
        if (release.digest == null) return true
        val sum = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { from ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = from.read(buffer)
                if (n < 0) break
                sum.update(buffer, 0, n)
            }
        }
        return sum.digest().joinToString("") { "%02x".format(it) } == release.digest
    }

    /** Android would refuse these too, but without saying why. */
    private fun inspect(file: File) {
        val found = context.packageManager.getPackageArchiveInfo(file.path, 0) ?: throw Unusable("The download was damaged. Try again")
        if (found.packageName != context.packageName) throw Unusable("This update is for another copy of the app")
        if (PackageInfoCompat.getLongVersionCode(found) <= PackageInfoCompat.getLongVersionCode(info)) throw Unusable("This update isn’t newer than the installed version")
    }

    private fun hand(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        val id = installer.createSession(params)
        session = id
        allowed = context.packageManager.canRequestPackageInstalls()
        installer.mySessions.forEach { if (it.sessionId != id) runCatching { installer.abandonSession(it.sessionId) } }
        try {
            installer.openSession(id).use { open ->
                open.openWrite("app", 0, file.length()).use { to ->
                    file.inputStream().use { it.copyTo(to) }
                    open.fsync(to)
                }
                // Android fills in the outcome, so the intent has to be mutable. It names its receiver and can go nowhere else.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                open.commit(PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java), flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    /** Shows Android's question, now or when the reader is back. */
    internal fun ask(id: Int, question: Intent) {
        val release = (now.value as? Update.Installing)?.release ?: return
        if (id != session) return
        if (!visible) return later(release)
        runCatching { context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { heard(id, PackageInstaller.STATUS_FAILURE, null) }
    }

    private fun later(release: Release) {
        if (visible) return install(release)
        now.value = Update.Ready(release)
        waiting = release
    }

    fun shown() {
        visible = true
        waiting?.let(::install)
    }

    fun hidden() {
        visible = false
    }

    /** What Android says about the installation. After a success this app is no longer running; the next start cleans up. */
    internal fun heard(id: Int, status: Int, message: String?) {
        if (id != session) return
        val release = (now.value as? Update.Installing)?.release ?: return
        now.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> Update.Latest
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                // Once the reader has allowed it in the settings, Android forgets what it was asked. The reader has not.
                if (!allowed && context.packageManager.canRequestPackageInstalls()) return later(release)
                Update.Ready(release)
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> Update.Ready(release, "There isn’t enough free space on this phone")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> Update.Ready(release, "This phone blocked the installation")
            PackageInstaller.STATUS_FAILURE_CONFLICT -> Update.Ready(release, OTHER_KEY)
            else -> Update.Ready(release, if (message != null && "SIGNATURE" in message.uppercase()) OTHER_KEY else "Android couldn’t install the update")
        }
    }

    private class Unusable(message: String) : Exception(message)

    companion object {
        private const val LATEST = "https://api.github.com/repos/ShayorForYou/news/releases/latest"
        private const val END = ".apk"
        private const val OTHER_KEY = "This copy of the app was signed with another key, so it can’t be updated from here"
    }
}

/** Hears from Android how an installation is going, and shows its question to the reader. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as MeridianApp).updater
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (ask != null) updater.ask(id, ask) else updater.heard(id, PackageInstaller.STATUS_FAILURE, null)
        } else updater.heard(id, status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
