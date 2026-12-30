#!/usr/bin/env python3
"""Verify Android 4.4.2 (API 19) compatibility invariants on a CarLink Legacy APK.

Checks:
1. minSdk <= 19 (via aapt2 dump badging when available).
2. Every classes*.dex uses DEX format <= 035 (required by Dalvik on Android 4.4).
3. v1 JAR signature (META-INF/*.SF + *.RSA/*.DSA/*.EC) is present.
4. Every lib/*.so is stored uncompressed (ZIP_STORED).
5. Multidex safety: if more than one classes*.dex exists, primary classes.dex must
   contain MultiDex, ZipUtil, DiPlayApplication, and autoreceiver App (prevents the
   KitKat startup ClassNotFoundException).
6. Release builds: methods that only C code or app_process calls survived R8.
7. Delegates ELF alignment and ABI checks to scripts/check_apk_layout.py.
"""

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


def find_build_tool(name: str) -> str | None:
    found = shutil.which(name)
    if found:
        return found
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not sdk:
        return None
    bt_dir = Path(sdk) / "build-tools"
    if not bt_dir.is_dir():
        return None
    for ver in sorted(bt_dir.iterdir(), reverse=True):
        cand = ver / name
        if cand.is_file() and os.access(cand, os.X_OK):
            return str(cand)
    return None


def check_min_sdk(apk: Path) -> list[str]:
    aapt2 = find_build_tool("aapt2")
    if not aapt2:
        return ["aapt2 not found on PATH/ANDROID_HOME; cannot verify minSdkVersion"]
    min_sdk: int | None = None
    badging = subprocess.check_output([aapt2, "dump", "badging", str(apk)], text=True, errors="replace")
    m = re.search(r"(?:minS|s)dkVersion:'(\d+)'", badging)
    if m:
        min_sdk = int(m.group(1))
    else:
        tree = subprocess.check_output(
            [aapt2, "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"],
            text=True,
            errors="replace",
        )
        m2 = re.search(r"minSdkVersion[^=]*=(?:\([^)]*\))?(0x[0-9a-fA-F]+|\d+)", tree)
        if m2:
            raw = m2.group(1)
            min_sdk = int(raw, 16) if raw.startswith("0x") else int(raw)
    if min_sdk is None:
        return ["Could not find minSdkVersion in aapt2 badging or AndroidManifest.xml"]
    print(f"minSdk={min_sdk}")
    if min_sdk > 19:
        return [f"minSdk is {min_sdk}, must be <= 19 for Android 4.4.2"]
    return []


def check_dex_and_zip(apk: Path, require_single_dex: bool = False) -> list[str]:
    problems: list[str] = []
    dex_files: list[str] = []
    has_sf = False
    has_cert = False
    so_count = 0
    compressed_so: list[str] = []

    with zipfile.ZipFile(apk, "r") as zf:
        for info in zf.infolist():
            name = info.filename
            if re.fullmatch(r"classes\d*\.dex", name):
                dex_files.append(name)
                dex_bytes = zf.read(name)
                header = dex_bytes[:8]
                if len(dex_bytes) >= 92:
                    m_cnt = int.from_bytes(dex_bytes[88:92], "little")
                    print(f"  {name}: {len(dex_bytes)} bytes, {m_cnt} method refs")
                if len(header) < 8 or not header.startswith(b"dex\n"):
                    problems.append(f"{name}: invalid DEX header")
                else:
                    ver_str = header[4:7].decode("ascii", errors="replace")
                    if not ver_str.isdigit() or int(ver_str) > 35:
                        problems.append(f"{name}: DEX version {ver_str} > 035 (incompatible with Android 4.4 Dalvik)")
            elif name.startswith("META-INF/"):
                upper = name.upper()
                if upper.endswith(".SF"):
                    has_sf = True
                elif upper.endswith((".RSA", ".DSA", ".EC")):
                    has_cert = True
            elif name.startswith("lib/") and name.endswith(".so"):
                so_count += 1
                if info.compress_type != zipfile.ZIP_STORED:
                    compressed_so.append(name)

        if not dex_files:
            problems.append("APK has no classes.dex")
        if not (has_sf and has_cert):
            problems.append("APK is missing v1 (JAR) signature in META-INF/ (required for Android 4.4.2)")
        if compressed_so:
            problems.append(f"Compressed native libraries found ({len(compressed_so)}): " + ", ".join(compressed_so[:5]))

        # Single-dex check for release builds (prevents KitKat 4.4.2 multidex startup crash)
        print(f"dex_count={len(dex_files)} so_count={so_count} v1_signed={has_sf and has_cert}")
        if require_single_dex and len(dex_files) != 1:
            problems.append(f"Release APK has {len(dex_files)} DEX files ({', '.join(sorted(dex_files))}); must be 1 (single classes.dex) for safe Android 4.4.2 startup")
        if len(dex_files) > 1:
            dexdump = find_build_tool("dexdump")
            if not dexdump:
                problems.append("dexdump not found on PATH/ANDROID_HOME; cannot verify multidex primary-dex bootstrap classes")
            else:
                with tempfile.TemporaryDirectory() as td:
                    primary = Path(td) / "classes.dex"
                    primary.write_bytes(zf.read("classes.dex"))
                    dump = subprocess.check_output([dexdump, "-f", str(primary)], text=True, errors="replace")
                    # Also list class descriptors in classes.dex
                    cls_dump = subprocess.check_output([dexdump, str(primary)], text=True, errors="replace")
                    required = [
                        "Landroidx/multidex/MultiDex;",
                        "Landroidx/multidex/ZipUtil;",
                        "Lcom/shilapi/xcertplay/DiPlayApplication;",
                        "Lcom/andrerinas/openheadunit/App;",
                    ]
                    missing = [r for r in required if r not in cls_dump]
                    if missing:
                        problems.append("Primary classes.dex missing KitKat multidex bootstrap classes: " + ", ".join(missing))
                    else:
                        print("Multidex primary-dex bootstrap classes verified in classes.dex")

    return problems


# Nothing in Java or Kotlin calls these, so R8 removes them unless mobile/release-dex.pro keeps them.
CALLED_FROM_OUTSIDE = {
    "Lcom/shilapi/xcertplay/network/LwipNcmNative;": "onTxFrame",
    "Lcom/shilapi/xcertplay/transport/LinuxI2cNativeException;": "<init>",
    "Lcom/shilapi/xcertplay/network/WifiRadioHelperMain;": "main",
    "Lcom/shilapi/xcertplay/network/HotspotJoinRepairMain;": "main",
    "Lcom/shilapi/xcertplay/usbbt/UsbDefaultGrantMain;": "main",
    "Lcom/carlink/legacy/aibox/AiBoxUsbGrantTool;": "main",
    "Lcom/shilapi/xcertplay/hud/Byd13CatalogProbeMain;": "main",
    "Lcom/shilapi/xcertplay/hud/BydCarPlayCallTool;": "main",
    "Lcom/shilapi/xcertplay/hud/BydClusterSongTool;": "main",
    "Lio/github/gcbond/openhc/platform/media/AudioUsage;": "values",
}


def missing_outside_calls(dump_lines) -> list[str]:
    """The entries of CALLED_FROM_OUTSIDE that a dexdump listing does not define."""
    left = dict(CALLED_FROM_OUTSIDE)
    current = None
    for line in dump_lines:
        m = re.match(r"\s*Class descriptor\s*:\s*'(.*)'", line)
        if m:
            current = m.group(1)
            continue
        if current in left and re.match(r"\s*name\s*:\s*'" + re.escape(left[current]) + "'", line):
            del left[current]
    return [f"{cls}{name}" for cls, name in left.items()]


def check_outside_calls(apk: Path) -> list[str]:
    dexdump = find_build_tool("dexdump")
    if not dexdump:
        return ["dexdump not found on PATH/ANDROID_HOME; cannot verify methods called from C and app_process"]
    with tempfile.TemporaryDirectory() as td, zipfile.ZipFile(apk) as zf:
        dex = Path(td) / "classes.dex"
        dex.write_bytes(zf.read("classes.dex"))
        with subprocess.Popen([dexdump, str(dex)], stdout=subprocess.PIPE, text=True, errors="replace") as p:
            missing = missing_outside_calls(p.stdout)
        if p.returncode != 0:
            return [f"dexdump failed ({p.returncode}) on classes.dex"]
    if missing:
        return ["R8 removed methods called only from C or app_process: " + ", ".join(missing)]
    print("Methods called from C and app_process verified in classes.dex")
    return []


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--release", action="store_true")
    args = parser.parse_args()

    problems = []
    problems.extend(check_min_sdk(args.apk))
    problems.extend(check_dex_and_zip(args.apk, require_single_dex=args.release))

    if args.release:
        problems.extend(check_outside_calls(args.apk))

    layout_script = Path(__file__).with_name("check_apk_layout.py")
    if layout_script.is_file():
        cmd = [sys.executable, str(layout_script), str(args.apk)]
        if args.release:
            cmd.append("--release")
        r = subprocess.run(cmd)
        if r.returncode != 0:
            problems.append("check_apk_layout.py failed")

    if problems:
        print("LEGACY APK CHECK FAILED:", file=sys.stderr)
        for p in problems:
            print(f"  - {p}", file=sys.stderr)
        return 1
    print(f"OK: {args.apk} passed all Android 4.4.2 (API 19) legacy APK checks.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
