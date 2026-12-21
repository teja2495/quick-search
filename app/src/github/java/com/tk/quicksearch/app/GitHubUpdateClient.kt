package com.tk.quicksearch.app

import android.content.Context
import com.tk.quicksearch.tools.quickAnswer.trackCancellation
import com.tk.quicksearch.tools.quickAnswer.withCancellableHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Reads the latest GitHub release and downloads its APK. Everything it stores is in the cache directory. */
internal class GitHubUpdateClient(context: Context) {
    // file_paths.xml shares this folder with the system installer.
    private val directory = File(context.cacheDir, "updates")
    private val releaseFile = File(directory, "latest.json")

    /** The last fetched release, or null if it is older than [maxAgeMs]. */
    suspend fun cachedRelease(maxAgeMs: Long): GitHubRelease? =
        withContext(Dispatchers.IO) {
            val ageMs = System.currentTimeMillis() - releaseFile.lastModified()
            if (!releaseFile.isFile || ageMs !in 0..maxAgeMs) return@withContext null
            runCatching { releaseFile.readText() }.getOrNull()?.let(GitHubRelease::parse)
        }

    /** Null when the latest release has no usable APK; throws when GitHub can't be reached. */
    suspend fun fetchLatestRelease(): GitHubRelease? =
        withCancellableHttp {
            val connection = open(GitHubRelease.LATEST_RELEASE_URL)
            try {
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.requireOk()
                val json = connection.inputStream.bufferedReader().use { it.readText() }
                GitHubRelease.parse(json)?.also {
                    directory.mkdirs()
                    releaseFile.writeText(json)
                }
            } finally {
                connection.disconnect()
            }
        }

    /** Returns the verified APK, reusing one that already finished downloading. */
    suspend fun downloadApk(release: GitHubRelease): File =
        withCancellableHttp {
            val apk = File(directory, "quick-search-${release.versionCode}.apk")
            // Only a verified download gets this name.
            if (apk.length() == release.apkSizeBytes) return@withCancellableHttp apk

            deleteApkFiles()
            directory.mkdirs()
            val partial = File(directory, "${apk.name}.part")
            val digest = MessageDigest.getInstance("SHA-256")
            val connection = open(release.apkUrl)
            try {
                connection.requireOk()
                connection.inputStream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                    }
                }
                val sha256 = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
                if (partial.length() != release.apkSizeBytes ||
                    (release.apkSha256 != null && release.apkSha256 != sha256)
                ) {
                    throw IOException("Downloaded APK doesn't match the release")
                }
                if (!partial.renameTo(apk)) throw IOException("Couldn't save the APK")
                apk
            } finally {
                connection.disconnect()
                partial.delete()
            }
        }

    /** Frees the space of an update that was installed or replaced. */
    suspend fun clearDownloads() = withContext(Dispatchers.IO) { deleteApkFiles() }

    private fun deleteApkFiles() {
        directory.listFiles()?.filter { it != releaseFile }?.forEach { it.delete() }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).trackCancellation().apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
        }

    private fun HttpURLConnection.requireOk() {
        if (responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP $responseCode")
    }

    private companion object {
        const val TIMEOUT_MS = 20_000
        const val BUFFER_BYTES = 64 * 1024
    }
}
