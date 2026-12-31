package com.carlink.legacy.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LegacyUpdateCheckTest {

    private fun release(n: Int, prerelease: Boolean = false, draft: Boolean = false,
                        withApk: Boolean = true, withSha: Boolean = true,
                        apkHost: String? = null): String {
        val tag = "lite-$n"
        val name = LegacyUpdateCheck.apkName(n)
        val base = apkHost ?: "https://github.com/0nezar0/carlink-releases/releases/download/$tag"
        val assets = buildString {
            append("[")
            if (withApk) append("""{"name":"$name","size":1024,"browser_download_url":"$base/$name"}""")
            if (withApk && withSha) append(",")
            if (withSha) append("""{"name":"$name.sha256","size":64,"browser_download_url":"$base/$name.sha256"}""")
            append("]")
        }
        return """{"tag_name":"$tag","name":"CarLink Box Lite","body":"notes","draft":$draft,"prerelease":$prerelease,"assets":$assets}"""
    }

    private fun list(vararg entries: String) = "[" + entries.joinToString(",") + "]"

    @Test fun picksTheHighestLiteReleaseNewerThanInstalled() {
        val json = list(release(19017), release(19020), release(19019))
        val r = LegacyUpdateCheck.pickLatest(json, installedCode = 19016, includeTests = false)!!
        assertEquals(19020, r.number)
        assertEquals("lite-19020", r.tag)
        assertEquals("CarLinkBoxLite-Android4.4-19020.apk", r.apkName)
        assertTrue(r.apkUrl.endsWith("/releases/download/lite-19020/CarLinkBoxLite-Android4.4-19020.apk"))
        assertTrue(r.checksumUrl.endsWith(".apk.sha256"))
        assertEquals(1024L, r.size)
    }

    @Test fun nothingWhenInstalledIsCurrentOrNewer() {
        val json = list(release(19017))
        assertNull(LegacyUpdateCheck.pickLatest(json, 19017, includeTests = false))
        assertNull(LegacyUpdateCheck.pickLatest(json, 19018, includeTests = false))
    }

    @Test fun preReleasesCountOnlyWhenTestsAreOn() {
        val json = list(release(19020, prerelease = true))
        assertNull(LegacyUpdateCheck.pickLatest(json, 19016, includeTests = false))
        assertEquals(19020, LegacyUpdateCheck.pickLatest(json, 19016, includeTests = true)?.number)
    }

    @Test fun draftsAreNeverOffered() {
        val json = list(release(19020, draft = true))
        assertNull(LegacyUpdateCheck.pickLatest(json, 19016, includeTests = true))
    }

    @Test fun theModernEditionsVersionTagsAreIgnored() {
        val modern = """{"tag_name":"v2.5.4","name":"x","body":"","draft":false,"prerelease":false,"assets":[]}"""
        assertNull(LegacyUpdateCheck.pickLatest(list(modern), 19016, includeTests = true))
    }

    @Test fun aReleaseMissingItsApkOrChecksumIsSkipped() {
        assertNull(LegacyUpdateCheck.pickLatest(list(release(19020, withSha = false)), 19016, false))
        assertNull(LegacyUpdateCheck.pickLatest(list(release(19020, withApk = false)), 19016, false))
    }

    @Test fun anAssetFromAnotherHostIsNotTrusted() {
        val json = list(release(19020, apkHost = "https://malicious.example/x"))
        assertNull(LegacyUpdateCheck.pickLatest(json, 19016, includeTests = false))
    }

    @Test fun onlyOurOwnDownloadUrlIsAllowed() {
        assertTrue(LegacyUpdateCheck.isAllowedAsset(
            "https://github.com/0nezar0/carlink-releases/releases/download/lite-19020/CarLinkBoxLite-Android4.4-19020.apk",
            "lite-19020", "CarLinkBoxLite-Android4.4-19020.apk"))
        assertFalse(LegacyUpdateCheck.isAllowedAsset(
            "https://evil.example/lite-19020/CarLinkBoxLite-Android4.4-19020.apk",
            "lite-19020", "CarLinkBoxLite-Android4.4-19020.apk"))
        // A matching name under the wrong tag path is rejected.
        assertFalse(LegacyUpdateCheck.isAllowedAsset(
            "https://github.com/0nezar0/carlink-releases/releases/download/lite-1/CarLinkBoxLite-Android4.4-19020.apk",
            "lite-19020", "CarLinkBoxLite-Android4.4-19020.apk"))
    }
}
