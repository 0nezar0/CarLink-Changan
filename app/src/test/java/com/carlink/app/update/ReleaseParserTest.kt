package com.carlink.app.update

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** org.json is Android's, so these run on Robolectric. Fixtures: src/test/resources/update/. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class ReleaseParserTest {

    private fun fixture(name: String): String =
        checkNotNull(javaClass.classLoader!!.getResource("update/$name")) { "missing fixture $name" }.readText()

    private fun unusable(name: String): ParsedRelease.Reason? =
        (ReleaseParser.parse(fixture(name)) as? ParsedRelease.Unusable)?.reason

    @Test fun parsesAUsableRelease() {
        val release = (ReleaseParser.parse(fixture("release_ok.json")) as ParsedRelease.Usable).release
        assertEquals("v1.2", release.tag)
        assertEquals(AppVersion(1, 2), release.version)
        assertEquals("CarLink CS75 Plus 2023 v1.2", release.title)
        assertEquals("https://github.com/0nezar0/carlink-releases/releases/download/v1.2/CarLink-CS75Plus2023-v1.2.apk", release.apkUrl)
        assertEquals("https://github.com/0nezar0/carlink-releases/releases/download/v1.2/CarLink-CS75Plus2023-v1.2.apk.sha256", release.checksumUrl)
        assertEquals(48_234_567L, release.apkSize)
        assertTrue(release.notes.contains("Faster"))
    }

    @Test fun parsesThePublishedV11Release() {
        // GitHub's answer for v1.1 (trimmed): this build's tag and asset names.
        val release = (ReleaseParser.parse(fixture("release_v1_1_github.json")) as ParsedRelease.Usable).release
        assertEquals(AppVersion(1, 1), release.version)
        assertEquals("https://github.com/0nezar0/carlink-releases/releases/download/v1.1/CarLink-CS75Plus2023-v1.1.apk", release.apkUrl)
        assertEquals(release.apkUrl + ".sha256", release.checksumUrl)
        // The installed v1.1 is up to date with it; v1.0 would be offered it.
        val http = FakeHttp(HttpText(200, fixture("release_v1_1_github.json")))
        assertEquals(CheckOutcome.UpToDate, GitHubReleaseSource(http, AppVersion.parseVersionName("CS75 Plus 2023 v1.1")!!).latest())
        assertTrue(GitHubReleaseSource(http, AppVersion.parseVersionName("CS75 Plus 2023 v1.0")!!).latest() is CheckOutcome.Newer)
    }

    // CarLink Box (2026-12-24): the new name alone, and both names in one release (the new one is taken).
    @Test fun newFileNameAndBothNames() {
        val renamed = fixture("release_ok.json").replace("CarLink-CS75Plus2023-v1.2", "CarLinkBox-CS75Plus2023-v1.2")
        val only = (ReleaseParser.parse(renamed) as ParsedRelease.Usable).release
        assertTrue(only.apkUrl.endsWith("/CarLinkBox-CS75Plus2023-v1.2.apk"))
        assertTrue(only.checksumUrl!!.endsWith("/CarLinkBox-CS75Plus2023-v1.2.apk.sha256"))
        val old = org.json.JSONObject(fixture("release_ok.json"))
        val fresh = org.json.JSONObject(renamed).getJSONArray("assets")
        for (i in 0 until fresh.length()) old.getJSONArray("assets").put(fresh.getJSONObject(i))
        val both = (ReleaseParser.parse(old.toString()) as ParsedRelease.Usable).release
        assertTrue(both.apkUrl.endsWith("/CarLinkBox-CS75Plus2023-v1.2.apk"))
        assertTrue(both.checksumUrl!!.endsWith("/CarLinkBox-CS75Plus2023-v1.2.apk.sha256"))
    }

    @Test fun releaseWithoutApkIsUnusable() = assertEquals(ParsedRelease.Reason.NO_APK, unusable("release_no_apk.json"))

    @Test fun releaseWithoutChecksumIsUnusable() = assertEquals(ParsedRelease.Reason.NO_CHECKSUM, unusable("release_no_sha.json"))

    @Test fun preReleaseIsUnusable() = assertEquals(ParsedRelease.Reason.PRERELEASE, unusable("release_prerelease.json"))

    @Test fun malformedTagIsIgnored() = assertEquals(ParsedRelease.Reason.MALFORMED_TAG, unusable("release_malformed_tag.json"))

    @Test fun anApkForAnotherVersionOrUpstreamIsIgnored() {
        // The tag says v1.3 but the APK is v1.2: not offered.
        assertEquals(ParsedRelease.Reason.NO_APK, (ReleaseParser.parse(fixture("release_ok.json").replace("\"tag_name\": \"v1.2\"", "\"tag_name\": \"v1.3\""))
            as ParsedRelease.Unusable).reason)
        // Upstream CarLink's asset names are never picked.
        assertEquals(ParsedRelease.Reason.NO_APK, (ReleaseParser.parse(fixture("release_ok.json").replace("CarLink-CS75Plus2023-v1.2", "CarLink-1.2.0"))
            as ParsedRelease.Unusable).reason)
        // A v1.2.0 tag with v1.2 assets is the same release.
        assertTrue(ReleaseParser.parse(fixture("release_ok.json").replace("\"tag_name\": \"v1.2\"", "\"tag_name\": \"v1.2.0\"")) is ParsedRelease.Usable)
    }

    @Test fun assetsFromAnotherRepositoryAreIgnored() =
        assertEquals(ParsedRelease.Reason.NO_APK, unusable("release_foreign_assets.json"))

    @Test fun draftAndGarbageAreUnusable() {
        assertEquals(ParsedRelease.Reason.DRAFT,
            (ReleaseParser.parse(fixture("release_ok.json").replace("\"draft\": false", "\"draft\": true")) as ParsedRelease.Unusable).reason)
        assertEquals(ParsedRelease.Reason.NOT_JSON, (ReleaseParser.parse("<html>rate limited</html>") as ParsedRelease.Unusable).reason)
        assertEquals(ParsedRelease.Reason.MALFORMED_TAG, (ReleaseParser.parse("{}") as ParsedRelease.Unusable).reason)
    }

    @Test fun parsesChecksumFiles() {
        val hex = "a".repeat(64)
        assertEquals(hex, ReleaseParser.parseChecksum(hex))
        assertEquals(hex, ReleaseParser.parseChecksum("${hex.uppercase()}  CarLink-CS75Plus2023-v1.2.apk\n"))
        assertNull(ReleaseParser.parseChecksum("not a digest"))
        assertNull(ReleaseParser.parseChecksum("abc123"))
        assertNull(ReleaseParser.parseChecksum(""))
    }

    @Test fun releaseNotesBecomePlainText() {
        val notes = ReleaseNotes.plain((ReleaseParser.parse(fixture("release_ok.json")) as ParsedRelease.Usable).release.notes)
        assertEquals("• Faster wireless CarPlay\n• Fixed Android Auto audio\n\nSee the changelog.", notes)
        assertTrue(ReleaseNotes.plain("x".repeat(5000)).endsWith("…"))
    }

    @Test fun popupStopsAtTheMoreMarker() {
        val body = "## What's new\r\n\r\n- Faster CarPlay\r\n\r\n<!-- more -->\r\n\r\n## Install\r\n![shot](x.webp)"
        assertEquals("• Faster CarPlay", ReleaseNotes.plain(body))
        // An indented marker counts; text that merely mentions it does not cut.
        assertEquals("a", ReleaseNotes.plain("a\n  <!-- more -->  \nb"))
        assertEquals("a <!-- more --> b", ReleaseNotes.plain("a <!-- more --> b"))
    }

    @Test fun gitHubSourceAnswers() {
        val current = AppVersion(1, 1)
        fun source(answer: HttpText) = GitHubReleaseSource(FakeHttp(answer), current).latest()
        val ok = fixture("release_ok.json")
        assertTrue(source(HttpText(200, ok)) is CheckOutcome.Newer)
        assertEquals(CheckOutcome.UpToDate, GitHubReleaseSource(FakeHttp(HttpText(200, ok)), AppVersion(1, 2)).latest())
        assertEquals(CheckOutcome.UpToDate, source(HttpText(200, fixture("release_no_apk.json"))))
        // A private repository (or none published yet) is not "up to date".
        assertEquals(CheckOutcome.NotFound, source(HttpText(404, "{\"message\":\"Not Found\"}")))
        assertEquals(CheckOutcome.RateLimited, source(HttpText(403, "{}", rateLimited = true)))
        assertEquals(CheckOutcome.RateLimited, source(HttpText(429, "", rateLimited = true)))
        assertTrue(source(HttpText(500, "")) is CheckOutcome.Failed)
        assertTrue(GitHubReleaseSource(FakeHttp(null), current).latest() is CheckOutcome.Failed)
    }

    /** [fixture] as version [v] (tag, assets), a pre-release or draft when asked. */
    private fun release(v: String, prerelease: Boolean = false, draft: Boolean = false): String =
        fixture("release_ok.json").replace("1.2", v)
            .replace("\"prerelease\": false", "\"prerelease\": $prerelease").replace("\"draft\": false", "\"draft\": $draft")

    private fun versionOf(parsed: ParsedRelease) = (parsed as ParsedRelease.Usable).release.version

    @Test fun testVersionsTakeTheHighestUsableReleaseOrPreRelease() {
        // GitHub lists newest first by date, not by version: the highest version wins.
        val list = "[" + listOf(release("1.1.1"), release("1.1.2", prerelease = true), release("1.1.3", draft = true),
            fixture("release_no_apk.json").replace("1.2", "1.1.4")).joinToString(",") + "]"
        assertEquals(AppVersion(1, 1, 2), versionOf(ReleaseParser.newest(list)))
        // A stable release newer than every pre-release is still offered.
        assertEquals(AppVersion(1, 2), versionOf(ReleaseParser.newest("[${release("1.1.2", prerelease = true)},${release("1.2")}]")))
        assertTrue(ReleaseParser.newest("[]") is ParsedRelease.Unusable)
        assertTrue(ReleaseParser.newest("{}") is ParsedRelease.Unusable)
        assertEquals(ParsedRelease.Reason.DRAFT, (ReleaseParser.newest("[${release("1.3", draft = true)}]") as ParsedRelease.Unusable).reason)
        // Without test versions a pre-release is never usable.
        assertEquals(ParsedRelease.Reason.PRERELEASE,
            (ReleaseParser.parse(release("1.1.2", prerelease = true)) as ParsedRelease.Unusable).reason)
    }

    @Test fun gitHubSourceAsksForTheListOnlyWithTestVersions() {
        val list = "[${release("1.1.2", prerelease = true)},${release("1.1.1")}]"
        var beta = true
        val source = GitHubReleaseSource(FakeHttp(HttpText(200, list), ReleaseRepo.LIST_URL), AppVersion(1, 1, 1)) { beta }
        assertEquals(AppVersion(1, 1, 2), (source.latest() as CheckOutcome.Newer).release.version)
        assertEquals(CheckOutcome.UpToDate,
            GitHubReleaseSource(FakeHttp(HttpText(200, list), ReleaseRepo.LIST_URL), AppVersion(1, 1, 2)) { true }.latest())
        beta = false
        assertEquals(CheckOutcome.UpToDate,
            GitHubReleaseSource(FakeHttp(HttpText(200, release("1.1.1"))), AppVersion(1, 1, 1)) { beta }.latest())
    }

    private class FakeHttp(private val answer: HttpText?, private val expectedUrl: String = ReleaseRepo.LATEST_URL) : UpdateHttp {
        override fun getText(url: String, accept: String?): HttpText {
            assertEquals(expectedUrl, url)
            assertEquals("application/vnd.github+json", accept)
            return answer ?: throw java.io.IOException("offline")
        }
        override fun download(url: String, destination: File, isCancelled: () -> Boolean, onProgress: (Long, Long?) -> Unit) =
            error("not used")
    }
    private fun withDigest(fixtureName: String, digest: String): String =
        fixture(fixtureName).replace("\"size\":", "\"digest\": \"" + digest + "\", \"size\":")

    @Test fun gitHubsDigestReplacesTheChecksumFile() {
        val release = (ReleaseParser.parse(withDigest("release_ok.json", "sha256:" + "AB".repeat(32))) as ParsedRelease.Usable).release
        assertEquals("ab".repeat(32), release.sha256)
        // No checksum file at all is fine too, once GitHub gives the digest.
        val noFile = (ReleaseParser.parse(withDigest("release_no_sha.json", "sha256:" + "cd".repeat(32))) as ParsedRelease.Usable).release
        assertEquals("cd".repeat(32), noFile.sha256)
    }

    @Test fun anUnusableDigestCountsAsNone() {
        for (digest in listOf("", "null", "sha512:" + "ab".repeat(64), "sha256:abc", "ab".repeat(32))) {
            val release = (ReleaseParser.parse(withDigest("release_ok.json", digest)) as ParsedRelease.Usable).release
            assertNull(digest, release.sha256)
            assertTrue(digest, release.checksumUrl!!.endsWith(".apk.sha256"))
            assertEquals(digest, ParsedRelease.Reason.NO_CHECKSUM,
                (ReleaseParser.parse(withDigest("release_no_sha.json", digest)) as ParsedRelease.Unusable).reason)
        }
    }
}
