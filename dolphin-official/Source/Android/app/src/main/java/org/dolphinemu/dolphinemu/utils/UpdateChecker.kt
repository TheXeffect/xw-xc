// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.ui.platform.AppVariant
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * X-Wii / X-Cube Stage 9.10 (vc28): in-app update check.
 *
 * Xue's standing rule (2026-12-25): every build carries an update
 * check against its GitHub repo BEFORE it is published there. Once
 * per process, shortly after the library starts, this quietly asks
 * GitHub for the latest release of TheXeffect/xw-xc, compares its
 * version against the installed app's version, and - only when the
 * release is strictly newer - shows ONE prompt offering the APK
 * download. "Later" (or dismissing the prompt) remembers that
 * version and never nags for it again; a still-newer release may
 * prompt again.
 *
 * Versions are the PUBLIC dotted numbers (Xue, 2026-12-25): the
 * GitHub release line starts at 1.0 and goes 1.1, 1.2... as the
 * release tag and the apps' versionName, while versionCode keeps
 * climbing underneath (28, 29...) purely so Android installs each
 * update in place. The comparison therefore parses the dotted
 * version out of the release tag ("v1.0", "1.1", "v1.2.1") and
 * compares it component-wise against the installed versionName -
 * never against versionCode.
 *
 * Everything about the check is fail-silent by design: offline, the
 * repo or release not existing yet, an unparsable tag, a missing
 * APK asset, or any other error leaves the app behaving exactly as
 * it did before this checker existed. No spinners, no error UI.
 */
object UpdateChecker {
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/TheXeffect/xw-xc/releases/latest"
    private const val PREFS_NAME = "update_checker"
    private const val KEY_DISMISSED_VERSION = "dismissed_version"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    // One check per process is enough: the library is the entry
    // point, and re-checking on every rotation/resume would just
    // repeat the same network call.
    @Volatile
    private var checkStarted = false

    @JvmStatic
    fun checkForUpdate(activity: Activity) {
        synchronized(this) {
            if (checkStarted) {
                return
            }
            checkStarted = true
        }
        val appContext = activity.applicationContext
        Thread {
            try {
                val update = fetchLatestRelease(appContext) ?: return@Thread
                val (version, downloadUrl) = update
                val prefs =
                    appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val dismissed = prefs.getString(KEY_DISMISSED_VERSION, null)
                if (dismissed != null && compareVersions(dismissed, version) >= 0) {
                    return@Thread
                }
                activity.runOnUiThread {
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        showUpdatePrompt(activity, version, downloadUrl)
                    }
                }
            } catch (t: Throwable) {
                // Silent by design - see the class doc.
                Log.debug("[UpdateCheck] check skipped: " + t.message)
            }
        }.start()
    }

    /**
     * Returns (release version string, this flavor's APK download
     * URL) when the latest release's public version is newer than
     * the installed app's versionName, else null. The returned
     * version string is normalized ("v1.2.1" in the tag comes back
     * as "1.2.1") and is what the dismiss memory keys on.
     */
    private fun fetchLatestRelease(context: Context): Pair<String, String>? {
        val installed = parseVersion(installedVersionName(context)) ?: return null
        val connection = URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "XW-XC-UpdateCheck")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return null
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "")
            val release = parseVersion(tag) ?: return null
            if (compareVersions(release, installed) <= 0) {
                return null
            }
            val assets = json.optJSONArray("assets") ?: return null
            val wantedName = if (AppVariant.isWiiOnly) "XW.apk" else "XC.apk"
            val wantedPrefix = wantedName.removeSuffix(".apk")
            var fallbackUrl: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (url.isEmpty()) {
                    continue
                }
                if (name == wantedName) {
                    return Pair(release.joinToString("."), url)
                }
                if (fallbackUrl == null && name.startsWith(wantedPrefix) &&
                    name.endsWith(".apk")
                ) {
                    fallbackUrl = url
                }
            }
            return fallbackUrl?.let { Pair(release.joinToString("."), it) }
        } finally {
            connection.disconnect()
        }
    }

    private fun installedVersionName(context: Context): String? {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * Extracts a dotted version from a string like "v1.0", "1.1" or
     * "v1.2.1" (the first run of dot-separated numbers anywhere in
     * the string). Returns the numeric components, or null when the
     * string carries no version at all.
     */
    private fun parseVersion(raw: String?): List<Int>? {
        if (raw == null) {
            return null
        }
        val match = Regex("\\d+(?:\\.\\d+)*").find(raw) ?: return null
        val parts = match.value.split(".").map { it.toIntOrNull() ?: return null }
        return if (parts.isEmpty()) null else parts
    }

    /** Component-wise compare; the shorter version is padded with
     * zeros, so "1.0" and "1.0.0" are equal. Unparsable input sorts
     * below everything. */
    private fun compareVersions(a: List<Int>, b: List<Int>): Int {
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) {
                return if (x < y) -1 else 1
            }
        }
        return 0
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = parseVersion(a) ?: return -1
        val pb = parseVersion(b) ?: return 1
        return compareVersions(pa, pb)
    }

    private fun showUpdatePrompt(activity: Activity, version: String, downloadUrl: String) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.update_available_title)
            .setMessage(R.string.update_available_message)
            .setPositiveButton(R.string.update_download) { _, _ ->
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)))
                } catch (t: Throwable) {
                    // No browser / handler: stay silent rather than
                    // crash over an optional prompt.
                    Log.debug("[UpdateCheck] could not open download: " + t.message)
                }
            }
            .setNegativeButton(R.string.update_later) { _, _ ->
                rememberDismissed(activity, version)
            }
            .setOnCancelListener { rememberDismissed(activity, version) }
            .show()
    }

    private fun rememberDismissed(context: Context, version: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_VERSION, version)
            .apply()
    }
}
