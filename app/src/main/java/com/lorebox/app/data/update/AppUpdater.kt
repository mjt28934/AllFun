package com.lorebox.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lorebox.app.BuildConfig
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** One published AllFun release on GitHub, with the APK asset to install. */
data class AppRelease(
    /** Plain version number without the tag's leading "v", e.g. "0.3". */
    val version: String,
    /** Release tag, e.g. "v0.3". */
    val tag: String,
    /** Release title, e.g. "AllFun 0.3". */
    val title: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    /** Size of the APK in bytes, or -1 when GitHub did not report it. */
    val apkBytes: Long,
    val pageUrl: String,
)

/** Where the app updater is in its check / download / install cycle. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latestVersion: String) : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val downloadedBytes: Long, val totalBytes: Long) : UpdateState {
        /** 0..1 when the total size is known, otherwise null. */
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
    }
    data class Downloaded(val release: AppRelease, val file: File) : UpdateState
    data class Failed(val message: String, val release: AppRelease? = null) : UpdateState
}

/** Pure parsing and version rules for the updater; kept free of Android types so they can be tested on the JVM. */
object AppReleases {
    /** Latest published (non-draft, non-prerelease) release of the AllFun repository. */
    const val LATEST_URL = "https://api.github.com/repos/mjt28934/AllFun/releases/latest"

    /** "v0.2" -> "0.2". */
    fun normalize(version: String): String = version.trim().trimStart('v', 'V')

    /**
     * True when [candidate] is a newer release than [current]. Versions are dotted numbers such
     * as "0.2" or "0.10.1"; a pre-release suffix ("0.3.0-beta") sorts before its plain release,
     * and missing trailing parts count as zero.
     */
    fun isNewer(current: String, candidate: String): Boolean {
        val (currentNumbers, currentPre) = split(current)
        val (candidateNumbers, candidatePre) = split(candidate)
        val length = maxOf(currentNumbers.size, candidateNumbers.size)
        for (index in 0 until length) {
            val a = currentNumbers.getOrElse(index) { 0 }
            val b = candidateNumbers.getOrElse(index) { 0 }
            if (b != a) return b > a
        }
        // Same numbers: a plain release beats its pre-releases, and identical versions are not newer.
        return currentPre && !candidatePre
    }

    private fun split(version: String): Pair<List<Int>, Boolean> {
        val plain = normalize(version)
        val core = plain.substringBefore('-')
        val numbers = core.split('.').map { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
        val preRelease = plain.contains('-')
        return numbers to preRelease
    }

    /** Reads a GitHub "latest release" response; null when it isn't usable or has no APK asset. */
    fun parseLatest(json: String): AppRelease? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) return null
        val tag = root.optString("tag_name").trim()
        val version = normalize(tag)
        if (version.isBlank()) return null
        val assets = root.optJSONArray("assets") ?: return null
        var apkUrl = ""
        var apkName = ""
        var apkBytes = -1L
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val url = asset.optString("browser_download_url")
            if (url.isBlank()) continue
            apkName = name
            apkUrl = url
            apkBytes = asset.optLong("size", -1L)
            break
        }
        if (apkUrl.isBlank()) return null
        return AppRelease(
            version = version,
            tag = tag,
            title = root.optString("name").trim().ifBlank { "AllFun $version" },
            notes = root.optString("body").trim(),
            apkUrl = apkUrl,
            apkName = apkName,
            apkBytes = apkBytes,
            pageUrl = root.optString("html_url").trim(),
        )
    }
}

private const val APK_MIME = "application/vnd.android.package-archive"

/**
 * Checks GitHub Releases for a newer build, downloads its APK into the app's private files and
 * hands it to Android's package installer. All network work runs on [Dispatchers.IO].
 */
class AppUpdater(
    context: Context,
    private val currentVersion: String = BuildConfig.VERSION_NAME,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("lorebox_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Whether the app looks for a newer release quietly when it opens. On unless turned off. */
    var autoCheck: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CHECK, value).apply()

    /**
     * Asks GitHub Releases for the latest build. A build that was already downloaded for the
     * current release reports [UpdateState.Downloaded] straight away. A check already under way
     * is not started twice.
     */
    suspend fun check(): UpdateState {
        if (_state.value is UpdateState.Checking) return _state.value
        _state.value = UpdateState.Checking
        val next = withContext(Dispatchers.IO) {
            try {
                val response = Http.get(
                    AppReleases.LATEST_URL,
                    headers = mapOf("Accept" to "application/vnd.github+json"),
                )
                val release = AppReleases.parseLatest(response.body)
                    ?: return@withContext UpdateState.Failed("The update check got a reply it couldn't read. Try again later.")
                if (!AppReleases.isNewer(currentVersion, release.version)) {
                    UpdateState.UpToDate(release.version)
                } else {
                    val existing = apkFileFor(release)
                    if (existing.isFile && existing.length() > 0L) {
                        UpdateState.Downloaded(release, existing)
                    } else {
                        UpdateState.Available(release)
                    }
                }
            } catch (e: SourceException) {
                val message = when (e.code) {
                    403, 429 -> "GitHub's release service is busy right now. Try again in a little while."
                    404 -> "No published release was found for AllFun."
                    else -> e.message ?: "Couldn't check for updates. Check your connection and try again."
                }
                UpdateState.Failed(message)
            } catch (e: Exception) {
                UpdateState.Failed("Couldn't check for updates. Check your connection and try again.")
            }
        }
        _state.value = next
        return next
    }

    /** Downloads the release's APK, reporting progress through [state]. */
    suspend fun download(release: AppRelease): UpdateState {
        if (_state.value is UpdateState.Downloading) return _state.value
        val dest = apkFileFor(release)
        _state.value = UpdateState.Downloading(release, 0L, release.apkBytes)
        val next = withContext(Dispatchers.IO) {
            try {
                // Only one update file is kept around, so clear anything left from older checks.
                dest.parentFile?.listFiles()?.forEach { file ->
                    if (file != dest && file.name != dest.name + ".part") file.delete()
                }
                var lastReport = 0L
                Http.download(
                    url = release.apkUrl,
                    dest = dest,
                    timeoutMs = 60_000,
                    onProgress = { done, total ->
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 120 || (total > 0L && done >= total)) {
                            lastReport = now
                            _state.value = UpdateState.Downloading(release, done, if (total > 0L) total else release.apkBytes)
                        }
                    },
                )
                if (!dest.isFile || dest.length() <= 0L) {
                    UpdateState.Failed("The update download came through empty. Try again.", release)
                } else {
                    UpdateState.Downloaded(release, dest)
                }
            } catch (e: SourceException) {
                UpdateState.Failed(e.message ?: "The update couldn't be downloaded. Try again.", release)
            } catch (e: Exception) {
                UpdateState.Failed("The update couldn't be downloaded. Check your connection and try again.", release)
            }
        }
        _state.value = next
        return next
    }

    /** Where the APK for [release] is (or will be) stored inside the app's private external files. */
    fun apkFileFor(release: AppRelease): File {
        val root = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        return File(File(root, "updates"), "AllFun-${release.version}.apk")
    }

    /** True when Android still needs the user to allow this app to install packages first. */
    fun needsInstallPermission(): Boolean =
        !appContext.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where installs from this app are allowed. */
    fun openInstallPermissionSettings() {
        val specific = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { appContext.startActivity(specific) }.isSuccess
        if (!opened) {
            runCatching {
                appContext.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    /**
     * Hands the downloaded APK to the system installer. Returns false when the user first has to
     * allow installs from this app (the matching settings screen is opened instead) or when the
     * file is missing.
     */
    fun install(file: File): Boolean {
        if (!file.isFile) return false
        if (needsInstallPermission()) {
            openInstallPermissionSettings()
            return false
        }
        return runCatching {
            val uri: Uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.updates", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }.isSuccess
    }

    private companion object {
        const val KEY_AUTO_CHECK = "auto_update_check"
    }
}
