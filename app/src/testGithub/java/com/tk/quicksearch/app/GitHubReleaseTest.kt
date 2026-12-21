package com.tk.quicksearch.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleaseTest {
    private val url = "https://github.com/teja2495/quick-search/releases/download/v5.5-120/quick-search-v5.5-120.apk"

    private fun json(
        tag: String = "v5.5-120",
        name: String = "quick-search-v5.5-120.apk",
        apkUrl: String = url,
        digest: String = "\"sha256:ABCD\"",
    ) = """{"tag_name":"$tag","assets":[
        {"name":"notes.txt","size":1,"browser_download_url":"https://github.com/x"},
        {"name":"$name","size":42,"digest":$digest,"browser_download_url":"$apkUrl"}]}"""

    @Test
    fun readsVersionCodeAndApk() {
        assertEquals(GitHubRelease(120, url, 42, "abcd"), GitHubRelease.parse(json()))
    }

    @Test
    fun missingDigestIsAllowed() {
        assertNull(GitHubRelease.parse(json(digest = "null"))!!.apkSha256)
    }

    @Test
    fun ignoresReleasesItCannotInstall() {
        assertNull(GitHubRelease.parse(json(tag = "v5.5")))
        assertNull(GitHubRelease.parse(json(tag = "v5.5-120-fdroid")))
        assertNull(GitHubRelease.parse(json(name = "source.zip")))
        assertNull(GitHubRelease.parse(json(apkUrl = "https://example.com/quick-search.apk")))
        assertNull(GitHubRelease.parse("not json"))
    }
}
