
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
import java.util.concurrent.TimeUnit

class PortalSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val authPrefs = applicationContext.getSharedPreferences(
                "rzr_auth",
                Context.MODE_PRIVATE
            )

            val activeMarket = authPrefs
                .getString("selected_market", "cz")
                ?.lowercase()
                ?: "cz"

            // Výběr správného serveru CZ / SK.
            var api = if (activeMarket == "sk") {
                PortalApi.createSlovak()
            } else {
                PortalApi.createCzech()
            }

            var ver = api.getAppVersion(activeMarket)

            // Pokud slovenský trh není aktivní, použije se český server.
            val resolvedMarket = if (
                activeMarket == "sk" &&
                ver.sk_enabled &&
                ver.market == "sk"
            ) {
                "sk"
            } else {
                "cz"
            }

            if (resolvedMarket != activeMarket) {
                api = PortalApi.createCzech()
                ver = api.getAppVersion("cz")
            }

            val isSk = resolvedMarket == "sk"

            val prefs = applicationContext.getSharedPreferences(
                "rzr_sync",
                Context.MODE_PRIVATE
            )

            val countKey = "last_req_count_$resolvedMarket"
            val previousRequests = prefs.getInt(countKey, -1)

            prefs.edit()
                .putInt(countKey, ver.approved_requests)
                .putString("last_sync", ver.timestamp)
                .putString("last_sync_market", resolvedMarket)
                .apply()

            // Upozornění na nové schválené poptávky.
            if (
                previousRequests != -1 &&
                ver.approved_requests > previousRequests
            ) {
                notifyUser(
                    if (isSk) {
                        "Nový dopyt na portáli"
                    } else {
                        "Nová poptávka na portálu"
                    },
                    if (isSk) {
                        "Na Slovensku pribudol nový schválený dopyt."
                    } else {
                        "V regionu Žatec + 50 km přibyla nová schválená poptávka."
                    }
                )
            }

            // Upozornění na dostupnou aktualizaci aplikace.
            if (
                ver.apk_available &&
                ver.apk_version_code > BuildConfig.VERSION_CODE
            ) {
                notifyUser(
                    if (isSk) {
                        "Aktualizácia aplikácie k dispozícii"
                    } else {
                        "Aktualizace aplikace k dispozici"
                    },
                    if (isSk) {
                        "Otvorte záložku Účet a stiahnite novú verziu z portálu."
                    } else {
                        "Otevřete záložku Účet a stáhněte novou verzi z portálu."
                    }
                )
            }

            Result.success()

        } catch (e: Exception) {
            if (runAttemptCount < 5) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }

    private fun notifyUser(
        title: String,
        body: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

            if (!granted) return
        }

        val notificationManager =
            applicationContext.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

        val channelId = "rzr_sync_channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Synchronizace portálu",
                NotificationManager.IMPORTANCE_DEFAULT
            )

            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(
            applicationContext,
            channelId
        )
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(
            (System.currentTimeMillis() % 10000).toInt(),
            notification
        )
    }
}

// ============================================================
// SPRÁVCE AKTUALIZACÍ APK
// ============================================================

object AppUpdater {

    const val ERR_INSTALL_PERMISSION = "NEEDS_INSTALL_PERMISSION"

    private const val MAX_APK_SIZE = 100L * 1024L * 1024L

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        apkUrl: String
    ): Result<Unit> = withContext(Dispatchers.IO) {

        try {
            // Ověření adresy aktualizace.
            val updateUri = Uri.parse(apkUrl)

            val validHosts = setOf(
                Uri.parse(BuildConfig.PORTAL_URL).host,
                Uri.parse(BuildConfig.SK_PORTAL_URL).host
            ).filterNotNull()

            if (
                updateUri.scheme != "https" ||
                updateUri.host !in validHosts ||
                updateUri.userInfo != null ||
                (updateUri.port != -1 && updateUri.port != 443)
            ) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        "Neplatná nebo nedůvěryhodná adresa aktualizace."
                    )
                )
            }

            // Kontrola oprávnění k instalaci APK.
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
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

                return@withContext Result.failure(
                    IllegalStateException(ERR_INSTALL_PERMISSION)
                )
            }

            // Stažení instalačního souboru.
            val request = Request.Builder()
                .url(apkUrl)
                .get()
                .build()

            val response = downloadClient.newCall(request).execute()

            val apkBytes = response.use { resp ->

                if (!resp.isSuccessful) {
                    throw IllegalStateException(
                        "Stažení aktualizace selhalo: HTTP ${resp.code}"
                    )
                }

                // Kontrola konečné adresy po případném přesměrování.
                if (
                    resp.request.url.scheme != "https" ||
                    resp.request.url.host !in validHosts
                ) {
                    throw IllegalStateException(
                        "Server přesměroval stahování na nedůvěryhodnou adresu."
                    )
                }

                val body = resp.body
                    ?: throw IllegalStateException(
                        "Server neposlal instalační soubor."
                    )

                val contentLength = body.contentLength()

                if (
                    contentLength > MAX_APK_SIZE
                ) {
                    throw IllegalStateException(
                        "Instalační soubor je příliš velký."
                    )
                }

                val bytes = body.bytes()

                if (bytes.isEmpty()) {
                    throw IllegalStateException(
                        "Stažený soubor je prázdný."
                    )
                }

                if (bytes.size.toLong() > MAX_APK_SIZE) {
                    throw IllegalStateException(
                        "Instalační soubor překračuje povolenou velikost."
                    )
                }

                // Základní kontrola formátu APK (ZIP).
                if (
                    bytes.size < 4 ||
                    bytes[0] != 0x50.toByte() ||
                    bytes[1] != 0x4B.toByte()
                ) {
                    throw IllegalStateException(
                        "Stažený soubor není platný APK archiv."
                    )
                }

                bytes
            }

            // Uložení APK do privátní cache aplikace.
            val outputFile = File(
                context.cacheDir,
                "remeslnik-za-rohem-update.apk"
            )

            outputFile.writeBytes(apkBytes)

            // Vytvoření bezpečné URI přes FileProvider.
            val fileUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outputFile
            )

            // Spuštění systémového instalačního dialogu.
            val installIntent = Intent(
                Intent.ACTION_VIEW
            ).apply {
                setDataAndType(
                    fileUri,
                    "application/vnd.android.package-archive"
                )

                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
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
