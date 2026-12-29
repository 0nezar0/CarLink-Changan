#!/usr/bin/env python3
"""Merge R8 classes.dex + L8 desugar classes2.dex into a single DEX 035 classes.dex.

AGP requires multiDexEnabled=true when coreLibraryDesugaring is enabled on minSdk 19,
causing L8 to emit j$.* in a separate classes2.dex even when combined method refs fit
comfortably under the 65,536 single-DEX limit. This script merges all classes*.dex into
one classes.dex via Android SDK's official d8 (--min-api 19 --release), re-aligns with
zipalign (-p 4), and re-signs with apksigner (v1 + v2). Fails if methods exceed 65,536.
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


def find_build_tool(name: str) -> str:
    found = shutil.which(name)
    if found:
        return found
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk:
        bt_dir = Path(sdk) / "build-tools"
        if bt_dir.is_dir():
            for ver in sorted(bt_dir.iterdir(), reverse=True):
                cand = ver / name
                if cand.is_file() and os.access(cand, os.X_OK):
                    return str(cand)
    raise RuntimeError(f"Android build-tool '{name}' not found")


def dex_method_count(data: bytes) -> int:
    return int.from_bytes(data[88:92], "little") if len(data) >= 92 else 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("apk", type=Path)
    ap.add_argument("--keystore", required=True)
    ap.add_argument("--ks-pass", required=True)
    ap.add_argument("--ks-key-alias", required=True)
    ap.add_argument("--key-pass", required=True)
    args = ap.parse_args()

    d8 = find_build_tool("d8")
    zipalign = find_build_tool("zipalign")
    apksigner = find_build_tool("apksigner")

    with tempfile.TemporaryDirectory() as td:
        tmp = Path(td)
        dex_inputs: list[Path] = []
        with zipfile.ZipFile(args.apk, "r") as zf:
            for info in zf.infolist():
                if re.fullmatch(r"classes\d*\.dex", info.filename):
                    raw = zf.read(info.filename)
                    print(f"Input {info.filename}: {len(raw)} bytes, {dex_method_count(raw)} method refs")
                    p = tmp / info.filename
                    p.write_bytes(raw)
                    dex_inputs.append(p)

        if len(dex_inputs) <= 1:
            print("APK already has a single classes.dex; nothing to merge.")
            return 0

        out_dir = tmp / "merged"
        out_dir.mkdir()
        cmd = [d8, "--min-api", "19", "--release", "--output", str(out_dir)] + [str(p) for p in sorted(dex_inputs)]
        subprocess.check_call(cmd)

        merged_dexes = sorted(out_dir.glob("classes*.dex"))
        for md in merged_dexes:
            raw = md.read_bytes()
            print(f"Merged {md.name}: {len(raw)} bytes, {dex_method_count(raw)} method refs")
        if len(merged_dexes) != 1:
            print(f"ERROR: d8 produced {len(merged_dexes)} DEX files; combined methods exceed 65,536 single-DEX limit.", file=sys.stderr)
            return 1

        # Repackage APK without old classes*.dex and META-INF signatures, preserving compression types
        repacked = tmp / "repacked.apk"
        with zipfile.ZipFile(args.apk, "r") as zin, zipfile.ZipFile(repacked, "w") as zout:
            for info in zin.infolist():
                name = info.filename
                if re.fullmatch(r"classes\d*\.dex", name):
                    continue
                if name.startswith("META-INF/") and name.upper().endswith((".SF", ".RSA", ".DSA", ".EC", "MANIFEST.MF")):
                    continue
                data = zin.read(name)
                zi = zipfile.ZipInfo(name, date_time=info.date_time)
                zi.compress_type = info.compress_type
                zi.external_attr = info.external_attr
                zout.writestr(zi, data)
            # Add single merged classes.dex
            zi_dex = zipfile.ZipInfo("classes.dex")
            zi_dex.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi_dex, merged_dexes[0].read_bytes())

        aligned = tmp / "aligned.apk"
        subprocess.check_call([zipalign, "-f", "-p", "4", str(repacked), str(aligned)])

        signed = tmp / "signed.apk"
        subprocess.check_call([
            apksigner, "sign",
            "--v1-signing-enabled", "true",
            "--v2-signing-enabled", "true",
            "--v3-signing-enabled", "false",
            "--ks", args.keystore,
            "--ks-pass", f"pass:{args.ks_pass}",
            "--ks-key-alias", args.ks_key_alias,
            "--key-pass", f"pass:{args.key_pass}",
            "--out", str(signed),
            str(aligned),
        ])
        subprocess.check_call([apksigner, "verify", "--verbose", str(signed)])
        shutil.copy2(signed, args.apk)
        print(f"OK: {args.apk} merged into single classes.dex, aligned, and re-signed (v1+v2).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
