package com.tk.quicksearch.app

import org.json.JSONException
import org.json.JSONObject

/** The APK attached to a GitHub release tagged `v<versionName>-<versionCode>`. */
internal data class GitHubRelease(
    val versionCode: Int,
    val apkUrl: String,
    val apkSizeBytes: Long,
    /** Lowercase hex, or null when GitHub didn't report one. */
    val apkSha256: String?,
) {
    companion object {
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/teja2495/quick-search/releases/latest"
        private const val DOWNLOAD_URL_PREFIX = "https://github.com/teja2495/quick-search/releases/download/"
        private const val SHA256_PREFIX = "sha256:"

        /** F-Droid tags end in `-fdroid`, so they don't match. */
        private val TAG_PATTERN = Regex("""v[\d.]+-(\d+)""")

        /** Null when [json] isn't a release this app can update to. */
        fun parse(json: String): GitHubRelease? =
            try {
                val release = JSONObject(json)
                val versionCode =
                    TAG_PATTERN.matchEntire(release.getString("tag_name"))?.groupValues?.get(1)?.toIntOrNull()
                val assets = release.getJSONArray("assets")
                val apk =
                    (0 until assets.length())
                        .map(assets::getJSONObject)
                        .firstOrNull {
                            it.getString("name").endsWith(".apk") &&
                                it.getString("browser_download_url").startsWith(DOWNLOAD_URL_PREFIX)
                        }
                if (versionCode == null || apk == null) {
                    null
                } else {
                    GitHubRelease(
                        versionCode = versionCode,
                        apkUrl = apk.getString("browser_download_url"),
                        apkSizeBytes = apk.getLong("size"),
                        apkSha256 =
                            apk
                                .optString("digest")
                                .takeIf { it.startsWith(SHA256_PREFIX) }
                                ?.removePrefix(SHA256_PREFIX)
                                ?.lowercase(),
                    )
                }
            } catch (_: JSONException) {
                null
            }
    }
}
