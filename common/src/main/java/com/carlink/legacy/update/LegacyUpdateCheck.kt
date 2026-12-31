package com.carlink.legacy.update

import org.json.JSONArray
import org.json.JSONObject

/**
 * Picks the newest CarLink Box Lite release from the GitHub releases JSON of the Lite releases
 * repository. Pure, so it is unit tested without a network call. The installer and download are
 * the engine's; this only decides which release, if any, to offer.
 *
 * Lite releases are tagged `lite-<versionCode>` and carry two assets,
 * `CarLinkBoxLite-Android4.4-<versionCode>.apk` and its `.sha256`. The modern edition's
 * `vX.Y.Z` releases in the same repo are never matched, so the two editions never cross.
 */
object LegacyUpdateCheck {
    const val REPO = "0nezar0/carlink-releases"
    const val LIST_URL = "https://api.github.com/repos/$REPO/releases?per_page=100"
    /** Offered as a manual fallback when the in-app flow cannot finish. */
    const val PAGE_URL = "https://0nezar0.github.io/carlink-releases/lite/"
    private const val DOWNLOAD_PREFIX = "https://github.com/$REPO/releases/download/"
    private val TAG = Regex("^lite-(\\d+)$")

    data class LiteRelease(
        /** The version code, from the `lite-<n>` tag; what the installed code is compared against. */
        val number: Int,
        val tag: String,
        val title: String,
        val notes: String,
        val apkName: String,
        val apkUrl: String,
        val checksumUrl: String,
        val size: Long,
    )

    /** The published APK file name for a Lite version code. */
    fun apkName(n: Int): String = "CarLinkBoxLite-Android4.4-$n.apk"

    /** Only our own releases-download host, under this exact tag; nothing else is ever downloaded. */
    fun isAllowedAsset(url: String, tag: String, name: String): Boolean =
        url == "$DOWNLOAD_PREFIX$tag/$name"

    /**
     * The newest `lite-<n>` release whose n is greater than [installedCode], or null when there is
     * nothing newer. Drafts are always skipped; pre-releases count only when [includeTests] is on.
     * A release missing its APK or `.sha256` asset, or whose asset URL is not ours, is skipped.
     */
    fun pickLatest(json: String, installedCode: Int, includeTests: Boolean): LiteRelease? {
        val releases = JSONArray(json)
        var best: LiteRelease? = null
        for (i in 0 until releases.length()) {
            val entry = releases.optJSONObject(i) ?: continue
            if (entry.optBoolean("draft")) continue
            if (entry.optBoolean("prerelease") && !includeTests) continue
            val tag = entry.optString("tag_name")
            val n = TAG.matchEntire(tag)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (n <= installedCode) continue
            if (best != null && n <= best.number) continue
            best = fromAssets(entry, n, tag) ?: continue
        }
        return best
    }

    private fun fromAssets(entry: JSONObject, n: Int, tag: String): LiteRelease? {
        val apk = apkName(n)
        val assets = entry.optJSONArray("assets") ?: return null
        var apkUrl: String? = null
        var checksumUrl: String? = null
        var size = 0L
        for (j in 0 until assets.length()) {
            val asset = assets.optJSONObject(j) ?: continue
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            when (name) {
                apk -> if (isAllowedAsset(url, tag, name)) {
                    apkUrl = url
                    size = asset.optLong("size")
                }
                "$apk.sha256" -> if (isAllowedAsset(url, tag, name)) checksumUrl = url
            }
        }
        if (apkUrl == null || checksumUrl == null || size <= 0) return null
        val title = entry.optString("name").ifBlank { tag }
        return LiteRelease(n, tag, title, entry.optString("body").take(6000), apk, apkUrl, checksumUrl, size)
    }
}
