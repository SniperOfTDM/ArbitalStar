// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Immutable
import com.sniperoftdm.arbitalstar.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Immutable
data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val publishedAt: String
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val checkedAtMs: Long) : AppUpdateState
    data class Available(
        val info: AppUpdateInfo,
        val waitingForWifi: Boolean = false
    ) : AppUpdateState
    data class Downloading(
        val info: AppUpdateInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val apkPath: String
    ) : AppUpdateState
    data class NeedsInstallPermission(
        val info: AppUpdateInfo,
        val apkPath: String
    ) : AppUpdateState
    data class Installing(val info: AppUpdateInfo) : AppUpdateState
    data class Error(
        val message: String,
        val info: AppUpdateInfo? = null
    ) : AppUpdateState
}

/**
 * Self-contained GitHub Releases updater with network awareness, signing-cert verification,
 * customizable check intervals, optional auto-download, and native Android PackageInstaller sessions.
 *
 * Completely inert when [BuildConfig.ENABLE_SELF_UPDATER] is false (`fdroid` flavor).
 */
class AppUpdateManager(
    context: Context,
    private val settingsStore: AppSettingsStore
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.e("AppUpdateManager", "Unhandled update coroutine error", throwable)
        }
    )
    private val updatesDir = File(appContext.cacheDir, "updates")

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _bannerDismissed = MutableStateFlow(false)
    val bannerDismissed: StateFlow<Boolean> = _bannerDismissed.asStateFlow()

    private var activeJob: Job? = null
    private var lastInstallingInfo: AppUpdateInfo? = null
    private var lastInstallingApkPath: String? = null
    @Volatile
    private var userCancelledInstallVersion: String? = null
    @Volatile
    private var rateLimitBackoffUntilMs: Long = 0L

    val isEnabled: Boolean get() = BuildConfig.ENABLE_SELF_UPDATER
    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    init {
        if (isEnabled) {
            UpdateInstallResultReceiver.onResultCallback = { status, message ->
                handleInstallResult(status, message)
            }
            scope.launch { cleanupOldApks() }
        }
    }

    fun dismissBanner() {
        _bannerDismissed.value = true
    }

    fun skipVersion(versionName: String) {
        settingsStore.setSkippedUpdateVersion(versionName)
        _bannerDismissed.value = true
        _state.value = AppUpdateState.Idle
    }

    /**
     * Checks GitHub Releases for a newer APK.
     * Auto-checks honor [AppSettings.autoCheckUpdates], [AppSettings.updateCheckInterval],
     * skipped versions, and active internet connectivity without surfacing intrusive errors.
     */
    fun checkForUpdates(manual: Boolean) {
        if (!isEnabled) return
        val currentState = _state.value
        if (currentState is AppUpdateState.Checking ||
            currentState is AppUpdateState.Downloading ||
            currentState is AppUpdateState.Installing
        ) {
            return
        }

        val settings = settingsStore.settings.value
        val now = System.currentTimeMillis()
        if (!manual) {
            if (!settings.autoCheckUpdates) return
            if (now < rateLimitBackoffUntilMs) return
            val elapsed = now - settings.lastUpdateCheckMs
            if (settings.lastUpdateCheckMs > 0L && elapsed < settings.updateCheckInterval.intervalMs) {
                return
            }
            if (!hasValidatedInternet()) return
        } else {
            _bannerDismissed.value = false
            if (!hasValidatedInternet()) {
                _state.value = AppUpdateState.Error("No internet connection. Connect to Wi-Fi or mobile data and try again.")
                return
            }
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.value = AppUpdateState.Checking
            try {
                val release = fetchLatestRelease()
                settingsStore.setLastUpdateCheckMs(System.currentTimeMillis())

                if (release == null || !isNewerVersion(release.versionName, currentVersionName)) {
                    _state.value = AppUpdateState.UpToDate(System.currentTimeMillis())
                    return@launch
                }

                val latestSettings = settingsStore.settings.value
                if (!manual && latestSettings.skippedUpdateVersion == release.versionName) {
                    _state.value = AppUpdateState.Idle
                    return@launch
                }

                _bannerDismissed.value = false
                val cachedApk = apkFileFor(release)
                if (cachedApk.exists()) {
                    val sizeOk = release.apkSizeBytes <= 0L || cachedApk.length() == release.apkSizeBytes
                    if (sizeOk && verifyApkMatchesInstalledApp(cachedApk) == null) {
                        _state.value = AppUpdateState.ReadyToInstall(release, cachedApk.absolutePath)
                        if (latestSettings.autoInstallUpdates && userCancelledInstallVersion != release.versionName) {
                            installApkInternal(release, cachedApk)
                        }
                        return@launch
                    } else {
                        runCatching { cachedApk.delete() }
                    }
                }

                if (latestSettings.autoDownloadUpdates) {
                    val canAutoDownload = !latestSettings.autoDownloadWifiOnly || isUnmeteredNetwork()
                    if (canAutoDownload) {
                        downloadApkInternal(release, autoTriggerInstall = latestSettings.autoInstallUpdates)
                    } else {
                        _state.value = AppUpdateState.Available(release, waitingForWifi = true)
                    }
                } else {
                    _state.value = AppUpdateState.Available(release, waitingForWifi = false)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                // Record attempt timestamp even on failure so periodic auto-checks back off instead of hammering GitHub
                settingsStore.setLastUpdateCheckMs(System.currentTimeMillis())
                if (manual) {
                    _state.value = AppUpdateState.Error(e.message ?: "Failed to check for updates")
                } else {
                    _state.value = AppUpdateState.Idle
                }
            }
        }
    }

    fun startDownload(info: AppUpdateInfo) {
        if (!isEnabled) return
        if (!hasValidatedInternet()) {
            _state.value = AppUpdateState.Error("No internet connection available to download update.", info)
            return
        }
        activeJob?.cancel()
        activeJob = scope.launch {
            val autoInstall = settingsStore.settings.value.autoInstallUpdates
            downloadApkInternal(info, autoTriggerInstall = autoInstall)
        }
    }

    fun cancelDownload() {
        val current = _state.value
        activeJob?.cancel()
        activeJob = null
        if (current is AppUpdateState.Downloading) {
            _state.value = AppUpdateState.Available(current.info, waitingForWifi = false)
        }
    }

    fun installReadyUpdate() {
        if (!isEnabled) return
        val current = _state.value
        val (info, path) = when (current) {
            is AppUpdateState.ReadyToInstall -> current.info to current.apkPath
            is AppUpdateState.NeedsInstallPermission -> current.info to current.apkPath
            else -> return
        }
        val file = File(path)
        if (!file.exists()) {
            _state.value = AppUpdateState.Available(info, waitingForWifi = false)
            return
        }
        userCancelledInstallVersion = null
        scope.launch {
            installApkInternal(info, file)
        }
    }

    /**
     * Called from MainActivity.onResume() so returning from Android's "Install unknown apps"
     * settings screen immediately continues the pending update without extra taps.
     */
    fun resumePendingInstallIfPermitted() {
        if (!isEnabled) return
        val current = _state.value
        if (current is AppUpdateState.NeedsInstallPermission && canRequestPackageInstalls()) {
            installReadyUpdate()
        }
    }

    fun createUnknownSourcesPermissionIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${appContext.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun canRequestPackageInstalls(): Boolean =
        runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    private suspend fun downloadApkInternal(info: AppUpdateInfo, autoTriggerInstall: Boolean) {
        if (!updatesDir.exists()) updatesDir.mkdirs()
        val targetFile = apkFileFor(info)
        val partFile = File(updatesDir, "${targetFile.name}.part")
        if (partFile.exists()) partFile.delete()

        _state.value = AppUpdateState.Downloading(info, 0L, info.apkSizeBytes)

        var conn: HttpURLConnection? = null
        try {
            conn = openFollowingRedirects(info.apkUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Download failed (HTTP $code)")
            }
            val contentLen = conn.contentLengthLong
            val expectedTotal = when {
                contentLen > 0L -> contentLen
                info.apkSizeBytes > 0L -> info.apkSizeBytes
                else -> -1L
            }
            if (expectedTotal > MAX_APK_SIZE_BYTES) {
                throw IllegalStateException("APK exceeds maximum expected size")
            }

            var downloaded = 0L
            var lastEmitElapsed = 0L

            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                            throw CancellationException("Download cancelled")
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > MAX_APK_SIZE_BYTES) {
                            throw IllegalStateException("APK download exceeded safety size limit")
                        }
                        output.write(buffer, 0, read)
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (nowElapsed - lastEmitElapsed >= 120L || (expectedTotal > 0L && downloaded >= expectedTotal)) {
                            lastEmitElapsed = nowElapsed
                            _state.value = AppUpdateState.Downloading(info, downloaded, expectedTotal.coerceAtLeast(0L))
                        }
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }

            // Never promote a truncated / half-written APK if the network dropped mid-stream
            if (downloaded <= 0L || (expectedTotal > 0L && downloaded != expectedTotal)) {
                partFile.delete()
                throw java.io.IOException("Download interrupted before completion ($downloaded/${expectedTotal.coerceAtLeast(0L)} bytes). Tap Retry to download again.")
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            val verifyError = verifyApkMatchesInstalledApp(targetFile)
            if (verifyError != null) {
                targetFile.delete()
                _state.value = AppUpdateState.Error(verifyError, info)
                return
            }

            _bannerDismissed.value = false
            _state.value = AppUpdateState.ReadyToInstall(info, targetFile.absolutePath)
            if (autoTriggerInstall && userCancelledInstallVersion != info.versionName) {
                installApkInternal(info, targetFile)
            }
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            throw ce
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            _state.value = AppUpdateState.Error(e.message ?: "APK download failed", info)
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun installApkInternal(info: AppUpdateInfo, apkFile: File) {
        if (!canRequestPackageInstalls()) {
            _state.value = AppUpdateState.NeedsInstallPermission(info, apkFile.absolutePath)
            return
        }

        val expectedSha256 = runCatching { sha256(apkFile) }.getOrNull()
        val verifyError = verifyApkMatchesInstalledApp(apkFile)
        if (verifyError != null || expectedSha256 == null) {
            runCatching { apkFile.delete() }
            _state.value = AppUpdateState.Error(verifyError ?: "Could not hash downloaded APK.", info)
            return
        }

        lastInstallingInfo = info
        lastInstallingApkPath = apkFile.absolutePath
        _state.value = AppUpdateState.Installing(info)

        withContext(Dispatchers.IO) {
            var session: PackageInstaller.Session? = null
            try {
                val apkSize = apkFile.length()
                val installer = appContext.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(appContext.packageName)
                    setSize(apkSize)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val sessionId = installer.createSession(params)
                session = installer.openSession(sessionId)

                val digest = MessageDigest.getInstance("SHA-256")
                var bytesWritten = 0L
                FileInputStream(apkFile).use { input ->
                    session.openWrite("arbitalstar_update.apk", 0L, apkSize).use { out ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            digest.update(buffer, 0, read)
                            out.write(buffer, 0, read)
                            bytesWritten += read
                        }
                        session.fsync(out)
                    }
                }

                // Close TOCTOU window: verify the exact bytes written into the PackageInstaller session match the verified APK
                val writtenSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                if (bytesWritten != apkSize || writtenSha256 != expectedSha256) {
                    session.abandon()
                    runCatching { apkFile.delete() }
                    _state.value = AppUpdateState.Error(
                        "APK integrity changed before installation and was rejected.",
                        info
                    )
                    return@withContext
                }

                val callbackIntent = Intent(appContext, UpdateInstallResultReceiver::class.java)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pendingIntent = PendingIntent.getBroadcast(appContext, sessionId, callbackIntent, flags)
                session.commit(pendingIntent.intentSender)
            } catch (ce: CancellationException) {
                session?.abandon()
                throw ce
            } catch (e: Exception) {
                session?.abandon()
                _state.value = AppUpdateState.Error(e.message ?: "Could not start Android installer", info)
            } finally {
                session?.close()
            }
        }
    }

    private fun handleInstallResult(status: Int, message: String?) {
        val info = lastInstallingInfo
        val path = lastInstallingApkPath
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                path?.let { runCatching { File(it).delete() } }
                _state.value = AppUpdateState.UpToDate(System.currentTimeMillis())
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                // User cancelled system installer dialog: remember so auto-install never prompts in a loop
                userCancelledInstallVersion = info?.versionName
                if (info != null && path != null && File(path).exists()) {
                    _state.value = AppUpdateState.ReadyToInstall(info, path)
                } else {
                    _state.value = AppUpdateState.Idle
                }
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                _state.value = AppUpdateState.Error(
                    "APK signature conflict: this build is signed with a different key (for example GitHub vs F-Droid/IzzyOnDroid or debug). Uninstall the other channel first to switch.",
                    info
                )
            }
            else -> {
                _state.value = AppUpdateState.Error(
                    message?.takeIf { it.isNotBlank() } ?: "Installation failed (code $status)",
                    info
                )
            }
        }
    }

    private fun fetchLatestRelease(): AppUpdateInfo? {
        val conn = openFollowingRedirects(GITHUB_LATEST_RELEASE_URL, acceptJson = true)
        return try {
            val code = conn.responseCode
            if (code == 403 || code == 429) {
                val now = System.currentTimeMillis()
                val resetEpochSec = conn.getHeaderField("X-RateLimit-Reset")?.trim()?.toLongOrNull()
                val retryAfterSec = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                val backoffUntil = when {
                    resetEpochSec != null && resetEpochSec * 1000L > now -> resetEpochSec * 1000L
                    retryAfterSec != null && retryAfterSec > 0L -> now + retryAfterSec * 1000L
                    else -> now + 15L * 60L * 1000L
                }
                rateLimitBackoffUntilMs = backoffUntil.coerceAtMost(now + 2L * 60L * 60L * 1000L)
                throw IllegalStateException("GitHub rate limit reached — please try again later.")
            }
            if (code !in 200..299) {
                throw IllegalStateException("GitHub Releases returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) {
                return null
            }
            val tagName = json.optString("tag_name", "").trim()
            val versionName = tagName.removePrefix("v").removePrefix("V")
            if (versionName.isBlank()) return null

            val assets = json.optJSONArray("assets") ?: return null
            var chosenUrl = ""
            var chosenName = ""
            var chosenSize = 0L
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    chosenUrl = url
                    chosenName = name
                    chosenSize = asset.optLong("size", 0L)
                    if (name.startsWith("ArbitalStar", ignoreCase = true)) break
                }
            }
            if (chosenUrl.isBlank()) return null

            AppUpdateInfo(
                versionName = versionName,
                tagName = tagName,
                title = json.optString("name", tagName).ifBlank { tagName },
                releaseNotes = json.optString("body", "").trim(),
                apkUrl = chosenUrl,
                apkName = chosenName,
                apkSizeBytes = chosenSize,
                htmlUrl = json.optString("html_url", "https://github.com/SniperOfTDM/ArbitalStar/releases"),
                publishedAt = json.optString("published_at", "")
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(startUrl: String, acceptJson: Boolean = false): HttpURLConnection {
        var currentUrl = startUrl
        repeat(6) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw SecurityException("Refusing insecure non-HTTPS update URL")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "ArbitalStar/$currentVersionName (Android)")
                if (acceptJson) {
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header")
                }
                val nextUrl = URL(parsed, location)
                if (!nextUrl.protocol.equals("https", ignoreCase = true)) {
                    throw SecurityException("Refusing HTTPS-to-HTTP redirect during update")
                }
                currentUrl = nextUrl.toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while contacting GitHub")
    }

    /**
     * Verifies the downloaded APK has the exact same applicationId, non-downgrading versionCode,
     * and exact active signing certificate SHA-256 set as the currently installed app before
     * handing it to Android's PackageInstaller.
     */
    private fun verifyApkMatchesInstalledApp(apkFile: File): String? {
        return runCatching {
            if (!apkFile.isFile || apkFile.length() <= 0L) {
                return "Downloaded APK file is missing or empty."
            }
            val pm = appContext.packageManager
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            } ?: return "Downloaded file is not a valid Android APK."

            if (archiveInfo.packageName != appContext.packageName) {
                return "APK package ID (${archiveInfo.packageName}) does not match ArbitalStar."
            }

            val installedInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNATURES)
            }

            val archiveVersionCode = packageVersionCode(archiveInfo)
            val installedVersionCode = packageVersionCode(installedInfo)
            if (archiveVersionCode < installedVersionCode) {
                return "Refusing APK downgrade (version $archiveVersionCode is older than installed $installedVersionCode)."
            }

            val archiveDigests = signingDigests(archiveInfo)
            val installedDigests = signingDigests(installedInfo)
            if (archiveDigests.isEmpty() || installedDigests.isEmpty()) {
                return "Could not verify APK signing certificate."
            }
            // Strict exact-set equality on active APK signers (never partial overlap or unverified history)
            if (archiveDigests != installedDigests) {
                return "APK signature does not match this installation. GitHub, F-Droid/IzzyOnDroid, and debug builds use different signing keys and cannot install over each other."
            }
            null
        }.getOrElse { err ->
            "APK verification error: ${err.message}"
        }
    }

    private fun packageVersionCode(pkgInfo: android.content.pm.PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }

    private fun signingDigests(pkgInfo: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            signingInfo?.apkContentsSigners?.takeIf { it.isNotEmpty() }
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun cleanupOldApks() {
        if (!updatesDir.exists()) return
        updatesDir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part")) {
                file.delete()
            } else if (file.name.endsWith(".apk")) {
                val versionInName = Regex("""v?(\d+(?:\.\d+)+)""").find(file.name)?.groupValues?.getOrNull(1)
                if (versionInName == null || !isNewerVersion(versionInName, currentVersionName)) {
                    file.delete()
                }
            }
        }
    }

    private fun apkFileFor(info: AppUpdateInfo): File {
        val safeName = info.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(updatesDir, safeName)
    }

    @SuppressLint("MissingPermission")
    fun hasValidatedInternet(): Boolean = runCatching {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching true
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun isUnmeteredNetwork(): Boolean = runCatching {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)

    companion object {
        private const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/SniperOfTDM/ArbitalStar/releases/latest"
        private const val MAX_APK_SIZE_BYTES = 120L * 1024L * 1024L

        fun isNewerVersion(remote: String, current: String): Boolean {
            val rParts = parseVersionParts(remote)
            val cParts = parseVersionParts(current)
            val maxLen = maxOf(rParts.size, cParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun parseVersionParts(raw: String): List<Int> =
            raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .split('.')
                .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    }
}
