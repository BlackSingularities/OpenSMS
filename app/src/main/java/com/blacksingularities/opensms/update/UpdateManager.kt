package com.blacksingularities.opensms.update

import com.blacksingularities.opensms.tr

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.blacksingularities.opensms.BuildConfig
import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.notify.Notifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Aktualizacje z GitHub Releases: sprawdzenie najnowszego wydania, pobranie APK i instalacja
 * przez PackageInstaller. Instalacja zawsze czeka na potwierdzenie w systemowym oknie – cicha
 * instalacja APK pobranego z sieci przez aplikację z dostępem do SMS-ów to wzorzec, który
 * Play Protect łączy ze złośliwym oprogramowaniem.
 */
object UpdateManager {
    const val ACTION_STATUS = "com.blacksingularities.opensms.UPDATE_STATUS"
    private const val RESTART_KEY = "update.restart"
    private const val NOTIFICATION_ID = 4711
    private val API = "https://redzikowski.com/api/releases/repos/${BuildConfig.UPDATE_REPO}/releases/latest"

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    suspend fun check(): ReleaseInfo = withContext(Dispatchers.IO) { parseRelease(httpGet(API)) }

    /**
     * Po aktualizacji: otwiera aplikację ponownie. Android 10+ może zablokować otwarcie ekranu
     * z tła – wtedy zostaje powiadomienie „dotknij, aby otworzyć” (usuwane po starcie aplikacji).
     */
    fun relaunchAfterUpdate(context: Context) {
        val prefs = context.getSharedPreferences("opensms_update", Context.MODE_PRIVATE)
        val requested = prefs.getLong(RESTART_KEY, 0L)
        if (requested == 0L || System.currentTimeMillis() - requested > 30 * 60_000L) return
        prefs.edit().remove(RESTART_KEY).apply()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) ?: return
        runCatching { context.startActivity(launch) }
        val pending = PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, Notifier.CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr(R.string.opensms_zaktualizowany_do_1, BuildConfig.VERSION_NAME))
            .setContentText(tr(R.string.dotknij_aby_otworzyc_aplikacje))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching {
            Notifier.createChannels(context)
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        }
    }

    fun clearUpdatedNotification(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "OpenSMS/" + BuildConfig.VERSION_NAME)
        }
        try {
            when (conn.responseCode) {
                200 -> return conn.inputStream.bufferedReader().use { it.readText() }
                404 -> error(tr(R.string.brak_opublikowanych_wydan))
                403 -> error(tr(R.string.limit_zapytan_serwera_aktualizacji_sprobuj))
                else -> error(tr(R.string.serwer_odpowiedzial_kodem_1, conn.responseCode))
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun download(context: Context, info: ReleaseInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "OpenSMS-${info.version}.apk")
        val part = File(dir, target.name + ".part")
        val conn = (URL(info.assetUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "OpenSMS/" + BuildConfig.VERSION_NAME)
        }
        try {
            if (conn.responseCode !in 200..299) error(tr(R.string.pobieranie_nie_powiodlo_sie_1, conn.responseCode))
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    var lastReport = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0 && read - lastReport > 128 * 1024) {
                            lastReport = read
                            onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (!part.renameTo(target)) error(tr(R.string.nie_mozna_zapisac_pliku_aktualizacji))
            onProgress(1f)
            target
        } finally {
            conn.disconnect()
        }
    }

    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    suspend fun install(context: Context, file: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        // Znacznik dla nowej wersji: po instalacji uruchom aplikację ponownie.
        context.getSharedPreferences("opensms_update", Context.MODE_PRIVATE).edit()
            .putLong(RESTART_KEY, System.currentTimeMillis()).apply()
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, UpdateReceiver::class.java).setAction(ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(context, id, intent, flags)
            session.commit(pending.intentSender)
        }
    }
}

/** Odbiera status instalacji; gdy system wymaga potwierdzenia – pokazuje jego okno. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> UpdateManager.relaunchAfterUpdate(context)
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "kod $status"
                if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    Toast.makeText(context, tr(R.string.aktualizacja_nieudana_1, msg), Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

/** Nowa wersja zainstalowana – system wysyła to do zaktualizowanej aplikacji. */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) UpdateManager.relaunchAfterUpdate(context)
    }
}
