package com.tinyasr.studio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppRelease(
    val tag: String,
    val name: String,
    val publishedAt: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val isLatest: Boolean,
)

/**
 * Checks GitHub Releases for ALEX-ER97/tinyasr-studio-android:
 * - Shows Latest Version (with Update badge if newer than installed BuildConfig.VERSION_NAME)
 * - Shows ALL Older Versions so user can download/install/rollback any release
 * - Downloads APK into cache/updates/ with live progress and opens Android Installer via FileProvider
 */
object AppUpdater {
    const val REPO = "ALEX-ER97/tinyasr-studio-android"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO/releases"
    const val LATEST_RELEASE_URL = "https://github.com/$REPO/releases/latest"
    private const val RELEASES_API = "https://api.github.com/repos/$REPO/releases?per_page=30"

    fun buildShareMessage(release: AppRelease? = null): String {
        val tag = release?.tag ?: "Latest"
        val link = release?.apkUrl?.takeIf { it.isNotBlank() } ?: LATEST_RELEASE_URL
        val sizeInfo = if (release != null && release.apkSizeBytes > 0L) " (${formatMb(release.apkSizeBytes)})" else ""
        return "TinyASR Studio ($tag$sizeInfo) — 100% Offline Hindi & English Speech-to-Text Android App!\n" +
            "Direct Download: $link\n" +
            "All Versions & Changelog: $RELEASES_PAGE_URL"
    }

    suspend fun fetchReleases(): List<AppRelease> = withContext(Dispatchers.IO) {
        val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "TinyASR-Studio-Android")
            connectTimeout = 12_000
            readTimeout = 12_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub API returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            val list = mutableListOf<AppRelease>()
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                if (r.optBoolean("draft", false)) continue
                val assets = r.optJSONArray("assets") ?: continue
                var apkUrl = ""
                var apkName = ""
                var apkSize = 0L
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    val nm = a.optString("name", "")
                    if (nm.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = a.optString("browser_download_url", "")
                        apkName = nm
                        apkSize = a.optLong("size", 0L)
                        break
                    }
                }
                if (apkUrl.isBlank()) continue
                list.add(
                    AppRelease(
                        tag = r.optString("tag_name", "v?"),
                        name = r.optString("name", r.optString("tag_name", "Release")),
                        publishedAt = r.optString("published_at", "").take(10),
                        notes = r.optString("body", "").ifBlank { "No release notes." },
                        apkUrl = apkUrl,
                        apkName = apkName,
                        apkSizeBytes = apkSize,
                        isLatest = list.isEmpty(),
                    )
                )
            }
            list
        } finally {
            conn.disconnect()
        }
    }

    fun isNewerTag(remoteTag: String, currentVersion: String): Boolean {
        val parse = { s: String ->
            s.trim().removePrefix("v").removePrefix("V")
                .split(Regex("[^0-9]+"))
                .filter { it.isNotEmpty() }
                .map { it.toIntOrNull() ?: 0 }
        }
        val a = parse(remoteTag)
        val b = parse(currentVersion)
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av > bv
        }
        return false
    }

    suspend fun downloadApk(
        context: Context,
        release: AppRelease,
        onProgress: (Float, Long, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean old cached APKs to keep storage lean
        dir.listFiles()?.forEach { f -> if (f.name != release.apkName) f.delete() }
        val outFile = File(dir, release.apkName.ifBlank { "tinyasr-${release.tag}.apk" })
        val tmpFile = File(dir, "${outFile.name}.part")

        val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TinyASR-Studio-Android")
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("Download failed: HTTP $code")
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else release.apkSizeBytes
            var got = 0L
            conn.inputStream.use { inp ->
                tmpFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        got += n
                        val frac = if (total > 0) (got.toFloat() / total).coerceIn(0f, 1f) else 0f
                        onProgress(frac, got, total)
                    }
                }
            }
            if (outFile.exists()) outFile.delete()
            tmpFile.renameTo(outFile)
            outFile
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    /** Launches Android package installer for the downloaded APK (handles Android 8+ permission check). */
    fun installApk(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun formatMb(bytes: Long): String =
        if (bytes <= 0) "0.0 MB" else "%.1f MB".format(bytes / (1024.0 * 1024.0))

    /** Returns Pair(fileCount, totalBytes) of downloaded update APKs in cache. */
    fun getCachedApksStats(context: Context): Pair<Int, Long> {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) return 0 to 0L
        val files = dir.listFiles()?.filter { it.isFile } ?: return 0 to 0L
        return files.size to files.sumOf { it.length() }
    }

    /** Deletes ALL downloaded update APKs and partial files from cache. */
    fun clearDownloadedApks(context: Context): Int {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) return 0
        var removed = 0
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.delete()) removed++
        }
        return removed
    }
}
