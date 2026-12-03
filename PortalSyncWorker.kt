package cz.remeslnikzarohem.app.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import cz.remeslnikzarohem.app.BuildConfig
import cz.remeslnikzarohem.app.network.PortalApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

class PortalSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val authPrefs = applicationContext.getSharedPreferences("rzr_auth", Context.MODE_PRIVATE)
            val activeMarket = authPrefs.getString("selected_market", "cz") ?: "cz"
            val api = PortalApi.create()
            val ver = api.getAppVersion(activeMarket)
            val resolvedMarket = if (ver.sk_enabled && ver.market == "sk") "sk" else "cz"
            val isSk = resolvedMarket == "sk"

            val prefs = applicationContext.getSharedPreferences("rzr_sync", Context.MODE_PRIVATE)
            val countKey = "last_req_count_$resolvedMarket"
            val prevRequests = prefs.getInt(countKey, -1)
            prefs.edit()
                .putInt(countKey, ver.approved_requests)
                .putString("last_sync", ver.timestamp)
                .apply()

            if (prevRequests != -1 && ver.approved_requests > prevRequests) {
                notifyUser(
                    if (isSk) "Nový dopyt na portáli" else "Nová poptávka na portálu",
                    if (isSk) "Na Slovensku pribudol nový schválený dopyt." else "V regionu Žatec + 50 km přibyla nová schválená poptávka."
                )
            }
            if (ver.apk_available && ver.apk_version_code > BuildConfig.VERSION_CODE) {
                notifyUser(
                    if (isSk) "Aktualizácia aplikácie k dispozícii" else "Aktualizace aplikace k dispozici",
                    if (isSk) "Otvorte záložku Účet a stiahnite novú verziu z portálu." else "Otevřete záložku Účet a stáhněte novou verzi z portálu."
                )
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun notifyUser(title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "rzr_sync_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Synchronizace portálu", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notif = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() % 10000).toInt(), notif)
    }
}

object AppUpdater {
    const val ERR_INSTALL_PERMISSION = "NEEDS_INSTALL_PERMISSION"

    suspend fun downloadAndInstallApk(context: Context, apkUrl: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !context.packageManager.canRequestPackageInstalls()
                ) {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    withContext(Dispatchers.Main) {
                        context.startActivity(settingsIntent)
                    }
                    return@withContext Result.failure(IllegalStateException(ERR_INSTALL_PERMISSION))
                }

                val client = OkHttpClient()
                val req = Request.Builder().url(apkUrl).build()
                val resp = client.newCall(req).execute()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val bytes = resp.body?.bytes()
                    ?: return@withContext Result.failure(IllegalStateException("Empty response"))
                val outFile = File(context.cacheDir, "remeslnik-za-rohem-update.apk")
                if (outFile.exists()) outFile.delete()
                outFile.writeBytes(bytes)

                val uri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
                withContext(Dispatchers.Main) {
                    context.startActivity(installIntent)
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
