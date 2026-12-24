#!/usr/bin/env python3
"""Compare this build's versionCode with published releases in carlink-releases.

The in-app updater (UpdateVerifier) refuses any APK whose versionCode is not
strictly greater than the installed app (NOT_NEWER). versionCode is set by hand
in gradle.properties (carlink.versionCode); it is not computed from the
version name (that formula would give 20003 for 2.0.3, but the published
2.0.3 APK is 10096).

This check lists every non-draft GitHub release in the releases repo,
including pre-releases, reads versionCode from each CarLink-CS75Plus2023-v*.apk
asset, and requires the versionCode being built to be higher than all of them.

Severity depends on how the build will be used:

  strict  tags (v*), branch main, and workflow_dispatch release builds.
          These produce (or are) shippable APKs, so a stale versionCode fails
          the job.
  warn    any other branch, and workflow_dispatch validate builds. A stale
          versionCode is printed as a warning and the job still passes, so
          day-to-day test builds of the same version can run.
  auto    choose strict or warn from GitHub Actions environment variables
          (see detect_mode). Default when no flag is passed.

If the releases API or an APK download cannot be reached, the check warns
loudly and does not fail the job. That is inconclusive, not a pass: fix the
network and re-run before publishing. It is also described in docs/RELEASING.md.

Usage:
  scripts/check-version-code.sh
  scripts/check-version-code.sh --strict --version-code 10097
  scripts/check-version-code.sh --warn-only --max-published 10096
  scripts/check-version-code.sh --apk path/to.apk
"""

from __future__ import annotations

import argparse
import io
import json
import os
import re
import struct
import sys
import urllib.error
import urllib.request
import zipfile
import zlib
from dataclasses import dataclass
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(SCRIPT_DIR / "ci"))
from apk_version_code import version_code_from_apk, version_code_from_manifest  # noqa: E402

DEFAULT_RELEASES_REPO = "0nezar0/carlink-releases"
APK_PREFIX = "CarLink-CS75Plus2023-"
# CarLink Box (2026-12-24): releases also carry the new name; either counts.
APK_PREFIXES = ("CarLinkBox-CS75Plus2023-", APK_PREFIX)
USER_AGENT = "CarLink-versioncode-guard (0nezar0/CarLink-Changan)"
API_ACCEPT = "application/vnd.github+json"
API_VERSION = "2022-11-28"
# GitHub's release CDN rejects suffix ranges (bytes=-N) with 501; use explicit start-end.
EOCD_SCAN = 65557  # ZIP comment max 65535 + EOCD 22


class Inconclusive(Exception):
    """The published versionCodes could not be read; do not fail the job."""


def repo_root() -> Path:
    here = SCRIPT_DIR.parent
    if (here / "gradle.properties").is_file() and (here / "app").is_dir():
        return here
    raise SystemExit("check-version-code: cannot find the CarLink repository root")


def read_gradle_version_code(properties: Path) -> int:
    if not properties.is_file():
        raise SystemExit(f"check-version-code: {properties} is missing")
    value = None
    for raw in properties.read_text(encoding="utf-8").splitlines():
        line = raw.split("#", 1)[0].strip()
        if line.startswith("carlink.versionCode="):
            value = line.split("=", 1)[1].strip()
    if value is None:
        raise SystemExit(
            f"check-version-code: {properties} has no carlink.versionCode; "
            "set it by hand (2.0.3 is 10096; do not compute major*10000+minor*100+patch)"
        )
    if not re.fullmatch(r"[0-9]+", value):
        raise SystemExit(f"check-version-code: carlink.versionCode is not an integer: {value!r}")
    return int(value)


def detect_mode(explicit: str | None) -> str:
    if explicit in {"strict", "warn"}:
        return explicit
    env_mode = os.environ.get("CHECK_VERSION_CODE_MODE", "").strip().lower()
    if env_mode in {"strict", "warn"}:
        return env_mode
    # Local runs default to strict so a forgotten bump is visible before publish.
    if os.environ.get("GITHUB_ACTIONS") != "true" and not os.environ.get("CI"):
        return "strict"
    ref = os.environ.get("GITHUB_REF", "")
    ref_type = os.environ.get("GITHUB_REF_TYPE", "")
    if ref_type == "tag" or ref.startswith("refs/tags/"):
        return "strict"
    if ref == "refs/heads/main":
        return "strict"
    # workflow_dispatch release builds produce a signed APK that may be published.
    event = os.environ.get("GITHUB_EVENT_NAME", "")
    mode = os.environ.get("MODE", os.environ.get("INPUT_MODE", ""))
    if event == "workflow_dispatch" and mode == "release":
        return "strict"
    return "warn"


def auth_headers() -> dict[str, str]:
    headers = {"User-Agent": USER_AGENT, "Accept": API_ACCEPT, "X-GitHub-Api-Version": API_VERSION}
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN") or ""
    if not token:
        # gh is often logged in on a maintainer computer; never print the token.
        try:
            import subprocess

            got = subprocess.run(
                ["gh", "auth", "token"],
                check=False,
                capture_output=True,
                text=True,
                timeout=5,
            )
            if got.returncode == 0:
                token = got.stdout.strip()
        except (FileNotFoundError, subprocess.TimeoutExpired, OSError):
            token = ""
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return headers


def http_open(url: str, headers: dict[str, str] | None = None, timeout: int = 60):
    req = urllib.request.Request(url, headers=headers or {"User-Agent": USER_AGENT})
    return urllib.request.urlopen(req, timeout=timeout)


def github_get_json(url: str) -> tuple[object, dict[str, str]]:
    try:
        with http_open(url, auth_headers()) as resp:
            raw_headers = {k.lower(): v for k, v in resp.headers.items()}
            body = json.loads(resp.read().decode("utf-8"))
            return body, raw_headers
    except urllib.error.HTTPError as exc:
        raise Inconclusive(f"GitHub API HTTP {exc.code} for {url.split('?')[0]}") from exc
    except urllib.error.URLError as exc:
        raise Inconclusive(f"cannot reach the GitHub API: {exc.reason}") from exc
    except TimeoutError as exc:
        raise Inconclusive("the GitHub API timed out") from exc
    except json.JSONDecodeError as exc:
        raise Inconclusive(f"GitHub API returned invalid JSON: {exc}") from exc


def next_link(link_header: str) -> str | None:
    # <url>; rel="next", <url>; rel="last"
    for part in link_header.split(","):
        if 'rel="next"' in part:
            start = part.find("<")
            end = part.find(">", start)
            if start >= 0 and end > start:
                return part[start + 1 : end]
    return None


def list_releases(repo: str) -> list[dict]:
    releases: list[dict] = []
    url: str | None = f"https://api.github.com/repos/{repo}/releases?per_page=100"
    while url:
        body, headers = github_get_json(url)
        if not isinstance(body, list):
            raise Inconclusive(f"GitHub releases API did not return a list for {repo}")
        releases.extend(body)
        url = next_link(headers.get("link", ""))
    return releases


def official_apk_asset(release: dict) -> dict | None:
    assets = release.get("assets") or []
    matches = []
    for asset in assets:
        name = asset.get("name") or ""
        if name.startswith(APK_PREFIXES) and name.endswith(".apk") and not name.endswith(".apk.sha256"):
            matches.append(asset)
    if not matches:
        return None
    # Prefer the asset whose name matches the tag: CarLink-CS75Plus2023-vX.Y.Z.apk
    tag = release.get("tag_name") or ""
    for prefix in APK_PREFIXES:
        expected = f"{prefix}{tag}.apk"
        for asset in matches:
            if asset.get("name") == expected:
                return asset
    return matches[0]


@dataclass
class Published:
    tag: str
    prerelease: bool
    asset: str
    version_code: int


def resolve_url_and_length(url: str) -> tuple[str, int]:
    # Public release assets: never send a GitHub API token. urllib would
    # forward Authorization to release-assets.githubusercontent.com and the
    # CDN answers 401.
    headers = {"User-Agent": USER_AGENT}
    req = urllib.request.Request(url, headers=headers, method="HEAD")
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            final = resp.geturl()
            length = resp.headers.get("Content-Length")
            if not length:
                raise Inconclusive(f"no Content-Length for {url}")
            return final, int(length)
    except urllib.error.HTTPError as exc:
        raise Inconclusive(f"HTTP {exc.code} HEAD {url}") from exc
    except urllib.error.URLError as exc:
        raise Inconclusive(f"cannot download {url}: {exc.reason}") from exc


def range_get(url: str, start: int, end: int) -> bytes:
    """Inclusive byte range on a resolved CDN URL (explicit start-end only)."""
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Range": f"bytes={start}-{end}"})
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            if resp.status not in (200, 206):
                raise Inconclusive(f"range GET HTTP {resp.status} for {url}")
            return resp.read()
    except urllib.error.HTTPError as exc:
        raise Inconclusive(f"HTTP {exc.code} range GET {url}") from exc
    except urllib.error.URLError as exc:
        raise Inconclusive(f"cannot download range of {url}: {exc.reason}") from exc


def full_get(url: str) -> bytes:
    headers = {"User-Agent": USER_AGENT}
    try:
        with http_open(url, headers) as resp:
            return resp.read()
    except urllib.error.HTTPError as exc:
        raise Inconclusive(f"HTTP {exc.code} GET {url}") from exc
    except urllib.error.URLError as exc:
        raise Inconclusive(f"cannot download {url}: {exc.reason}") from exc


def _eocd_offset(tail: bytes) -> int:
    sig = b"PK\x05\x06"
    pos = tail.rfind(sig)
    if pos < 0 or pos + 22 > len(tail):
        raise Inconclusive("APK has no ZIP end-of-central-directory record")
    comment_len = struct.unpack_from("<H", tail, pos + 20)[0]
    if pos + 22 + comment_len != len(tail):
        # Comment length should run to the end; keep searching backwards.
        while True:
            pos = tail.rfind(sig, 0, pos)
            if pos < 0 or pos + 22 > len(tail):
                raise Inconclusive("APK ZIP end-of-central-directory is malformed")
            comment_len = struct.unpack_from("<H", tail, pos + 20)[0]
            if pos + 22 + comment_len == len(tail):
                break
    return pos


def manifest_from_remote_apk(download_url: str) -> int:
    """Read versionCode from a remote APK, fetching only the ZIP directory and the manifest."""
    try:
        final, length = resolve_url_and_length(download_url)
        if length < 22:
            raise Inconclusive(f"APK is too small ({length} bytes)")
        scan = min(length, EOCD_SCAN)
        tail = range_get(final, length - scan, length - 1)
        if len(tail) != scan:
            raise Inconclusive(f"short tail read for APK ({len(tail)} of {scan})")
        eocd = _eocd_offset(tail)
        cd_size = struct.unpack_from("<I", tail, eocd + 12)[0]
        cd_offset = struct.unpack_from("<I", tail, eocd + 16)[0]
        if cd_offset == 0xFFFFFFFF or cd_size == 0xFFFFFFFF:
            raise Inconclusive("ZIP64 APK is not supported by the ranged reader")
        if cd_offset + cd_size > length:
            raise Inconclusive("ZIP central directory is out of range")
        central = range_get(final, cd_offset, cd_offset + cd_size - 1)
        # Walk central directory entries for AndroidManifest.xml
        pos = 0
        local_off = compressed_size = compress = name_len = extra_len = None
        while pos + 46 <= len(central):
            if central[pos : pos + 4] != b"PK\x01\x02":
                break
            compress = struct.unpack_from("<H", central, pos + 10)[0]
            compressed_size = struct.unpack_from("<I", central, pos + 20)[0]
            name_len = struct.unpack_from("<H", central, pos + 28)[0]
            extra_len = struct.unpack_from("<H", central, pos + 30)[0]
            comment_len = struct.unpack_from("<H", central, pos + 32)[0]
            local_off = struct.unpack_from("<I", central, pos + 42)[0]
            name = central[pos + 46 : pos + 46 + name_len]
            if name == b"AndroidManifest.xml":
                break
            pos += 46 + name_len + extra_len + comment_len
            local_off = None
        if local_off is None or compressed_size is None or compress is None:
            raise Inconclusive("remote APK has no AndroidManifest.xml")
        # Local header is 30 + name + extra, then payload.
        header = range_get(final, local_off, local_off + 29)
        if header[:4] != b"PK\x03\x04":
            raise Inconclusive("APK local file header is missing")
        loc_name = struct.unpack_from("<H", header, 26)[0]
        loc_extra = struct.unpack_from("<H", header, 28)[0]
        data_start = local_off + 30 + loc_name + loc_extra
        payload = range_get(final, data_start, data_start + compressed_size - 1)
        if compress == 0:
            manifest = payload
        elif compress == 8:
            manifest = zlib.decompress(payload, -15)
        else:
            raise Inconclusive(f"AndroidManifest.xml compression {compress} is unsupported")
        return version_code_from_manifest(manifest)
    except Inconclusive:
        raise
    except (struct.error, ValueError, OSError, zlib.error) as exc:
        # Last resort: download the whole APK (about 20 MB).
        try:
            apk = full_get(download_url)
            return version_code_from_manifest(zipfile.ZipFile(io.BytesIO(apk)).read("AndroidManifest.xml"))
        except Exception as fallback_exc:
            raise Inconclusive(f"cannot read versionCode from APK: {exc}; fallback: {fallback_exc}") from fallback_exc


def published_version_codes(repo: str) -> list[Published]:
    found: list[Published] = []
    skipped = []
    for release in list_releases(repo):
        if release.get("draft"):
            continue
        tag = release.get("tag_name") or "(no tag)"
        asset = official_apk_asset(release)
        if not asset:
            skipped.append(tag)
            continue
        url = asset.get("browser_download_url")
        if not url:
            raise Inconclusive(f"release {tag} has no browser_download_url")
        code = manifest_from_remote_apk(url)
        found.append(
            Published(
                tag=tag,
                prerelease=bool(release.get("prerelease")),
                asset=asset.get("name") or "",
                version_code=code,
            )
        )
    if skipped:
        print(
            "check-version-code: no CarLink-CS75Plus2023-v*.apk on: " + ", ".join(skipped),
            file=sys.stderr,
        )
    if not found:
        raise Inconclusive(f"no published CarLink-CS75Plus2023-v*.apk assets in {repo}")
    return found


def format_highest(items: list[Published]) -> str:
    highest = max(item.version_code for item in items)
    holders = [item for item in items if item.version_code == highest]
    parts = []
    for item in holders:
        kind = "pre-release" if item.prerelease else "release"
        parts.append(f"{item.tag} ({kind}, {item.asset})")
    return f"{highest} from " + ", ".join(parts)


def banner(kind: str, lines: list[str]) -> None:
    bar = "=" * 72
    stream = sys.stderr
    print(bar, file=stream)
    print(f"VERSION CODE CHECK: {kind}", file=stream)
    for line in lines:
        print(line, file=stream)
    print(bar, file=stream)
    # GitHub Actions annotations (visible in the job UI). Never use ::error
    # for the inconclusive case: that would look like a hard failure.
    text = " ".join(lines)
    if os.environ.get("GITHUB_ACTIONS") == "true":
        if kind == "FAILED":
            print(f"::error::{text}")
        else:
            print(f"::warning::{text}")


def parse_args(argv: list[str]) -> argparse.Namespace:
    p = argparse.ArgumentParser(
        description="Fail when carlink.versionCode is not newer than every published release."
    )
    g = p.add_mutually_exclusive_group()
    g.add_argument("--strict", action="store_true", help="fail the job when the versionCode is not newer")
    g.add_argument(
        "--warn-only",
        action="store_true",
        help="print a warning and exit 0 when the versionCode is not newer",
    )
    p.add_argument(
        "--version-code",
        type=int,
        metavar="N",
        help="use this versionCode instead of reading gradle.properties (for tests)",
    )
    p.add_argument(
        "--max-published",
        type=int,
        metavar="N",
        help="use this as the highest published versionCode instead of calling the API (for tests)",
    )
    p.add_argument(
        "--gradle-properties",
        type=Path,
        default=None,
        help="path to gradle.properties (default: the repository's file)",
    )
    p.add_argument(
        "--releases-repo",
        default=os.environ.get("CARLINK_RELEASES_REPO", DEFAULT_RELEASES_REPO),
        help=f"GitHub repo that holds the APKs (default: {DEFAULT_RELEASES_REPO})",
    )
    p.add_argument(
        "--apk",
        type=Path,
        help="print versionCode from this APK and exit (no published-release check)",
    )
    return p.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv if argv is not None else sys.argv[1:])
    if args.apk:
        code = version_code_from_apk(args.apk)
        print(code)
        return 0

    explicit = "strict" if args.strict else "warn" if args.warn_only else None
    mode = detect_mode(explicit)
    props = args.gradle_properties or (repo_root() / "gradle.properties")
    built = args.version_code if args.version_code is not None else read_gradle_version_code(props)

    print(f"check-version-code: this build's versionCode is {built}")
    print(f"check-version-code: mode is {mode}")

    if args.max_published is not None:
        highest = args.max_published
        highest_desc = f"{highest} (given with --max-published)"
        items: list[Published] | None = None
    else:
        try:
            items = published_version_codes(args.releases_repo)
        except Inconclusive as exc:
            banner(
                "INCONCLUSIVE (not a pass)",
                [
                    f"Could not read published versionCodes from {args.releases_repo}: {exc}",
                    "The job is not failed, but this does not mean the versionCode is safe to publish.",
                    "Re-run the check when GitHub is reachable, and do not publish until it passes.",
                    f"This build's versionCode is {built}.",
                ],
            )
            return 0
        highest = max(item.version_code for item in items)
        highest_desc = format_highest(items)
        for item in sorted(items, key=lambda x: (x.version_code, x.tag)):
            kind = "pre-release" if item.prerelease else "release"
            print(f"  published {item.tag}: versionCode {item.version_code} ({kind})")

    print(f"check-version-code: highest published versionCode is {highest_desc}")

    if built > highest:
        print(f"check-version-code: OK ({built} > {highest})")
        return 0

    reason = [
        f"This build's versionCode is {built}, which is not greater than the highest published "
        f"versionCode {highest_desc}.",
        "The in-app updater would refuse the APK (UpdateVerifier, NOT_NEWER).",
        "Raise carlink.versionCode in gradle.properties so it is strictly greater than every "
        "published release, including pre-releases. Do not compute it as "
        "major*10000+minor*100+patch (that would be 20003 for 2.0.3; the real series is 10096).",
    ]
    if mode == "warn":
        banner("WARNING (job continues)", reason + ["This is a non-release branch or validate build, so the check does not fail the job."])
        return 0
    banner("FAILED", reason)
    return 1


if __name__ == "__main__":
    sys.exit(main())
