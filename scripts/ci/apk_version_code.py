#!/usr/bin/env python3
"""Read android:versionCode from an APK's binary AndroidManifest.xml."""

from __future__ import annotations

import struct
import zipfile
from pathlib import Path

RES_XML_TYPE = 0x0003
RES_STRING_POOL_TYPE = 0x0001
RES_XML_RESOURCE_MAP_TYPE = 0x0180
RES_XML_START_ELEMENT_TYPE = 0x0102
ATTR_VERSION_CODE = 0x0101021B
UTF8_FLAG = 1 << 8


def _u16(data: bytes, off: int) -> int:
    return struct.unpack_from("<H", data, off)[0]


def _u32(data: bytes, off: int) -> int:
    return struct.unpack_from("<I", data, off)[0]


def _utf8_len(data: bytes, p: int) -> tuple[int, int]:
    b = data[p]
    if b & 0x80:
        return ((b & 0x7F) << 8) | data[p + 1], p + 2
    return b, p + 1


def _parse_string_pool(data: bytes, off: int) -> list[str]:
    header_size = _u16(data, off + 2)
    string_count = _u32(data, off + 8)
    flags = _u32(data, off + 16)
    strings_start = _u32(data, off + 20)
    utf8 = bool(flags & UTF8_FLAG)
    offsets_off = off + header_size
    strings: list[str] = []
    for i in range(string_count):
        str_off = off + strings_start + _u32(data, offsets_off + i * 4)
        if utf8:
            _, p = _utf8_len(data, str_off)
            byte_len, p = _utf8_len(data, p)
            strings.append(data[p : p + byte_len].decode("utf-8", "replace"))
        else:
            length = _u16(data, str_off)
            p = str_off + 2
            if length & 0x8000:
                length = ((length & 0x7FFF) << 16) | _u16(data, p)
                p += 2
            strings.append(data[p : p + length * 2].decode("utf-16le", "replace"))
    return strings


def version_code_from_manifest(data: bytes) -> int:
    """Return android:versionCode from a binary AndroidManifest.xml."""
    if len(data) < 8:
        raise ValueError("AndroidManifest.xml is too short")
    off = _u16(data, 2) if _u16(data, 0) == RES_XML_TYPE else 0
    strings: list[str] = []
    res_map: list[int] = []
    while off + 8 <= len(data):
        typ = _u16(data, off)
        size = _u32(data, off + 4)
        if size < 8 or off + size > len(data):
            break
        if typ == RES_STRING_POOL_TYPE:
            strings = _parse_string_pool(data, off)
        elif typ == RES_XML_RESOURCE_MAP_TYPE:
            res_map = [_u32(data, o) for o in range(off + 8, off + size, 4)]
        elif typ == RES_XML_START_ELEMENT_TYPE:
            attr_start = _u16(data, off + 24)
            attr_size = _u16(data, off + 26)
            attr_count = _u16(data, off + 28)
            attr_ext = off + 16
            for i in range(attr_count):
                a = attr_ext + attr_start + i * attr_size
                if a + 20 > off + size:
                    break
                name_idx = _u32(data, a + 4)
                value = _u32(data, a + 16)
                is_version_code = (
                    name_idx < len(res_map) and res_map[name_idx] == ATTR_VERSION_CODE
                ) or (name_idx < len(strings) and strings[name_idx] == "versionCode")
                if is_version_code:
                    return value
        off += size
    raise ValueError("android:versionCode was not found in AndroidManifest.xml")


def version_code_from_apk_bytes(apk: bytes) -> int:
    import io

    with zipfile.ZipFile(io.BytesIO(apk)) as zf:
        return version_code_from_manifest(zf.read("AndroidManifest.xml"))


def version_code_from_apk(path: Path) -> int:
    with zipfile.ZipFile(path) as zf:
        return version_code_from_manifest(zf.read("AndroidManifest.xml"))
