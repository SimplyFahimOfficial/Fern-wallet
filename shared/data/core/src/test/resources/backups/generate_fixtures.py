#!/usr/bin/env python3
"""Regenerates the format 2, 3 and 4 backup fixtures from 450-150.json with code that shares nothing with the app.

Needs `pip install cryptography`. Run from this folder: python3 generate_fixtures.py

The files are committed, and BackupFixtureCompatibilityTest reads them. A fixture changes only with a format
bump (docs/BACKUP_FORMAT.md): if a change of the writer makes the reader refuse one of these files, the change is
the bug. Everything is fixed (timestamps, salt, nonce), so a second run gives the same bytes.
"""
import hashlib
import json
import struct
import unicodedata
import zipfile
import zlib
from io import BytesIO

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

PASSWORD = "fixture password 1"
ITERATIONS = 100_000  # the smallest the reader accepts, so the test stays fast
SALT = bytes(range(16))
NONCE = bytes(range(0xB0, 0xBC))
STAMP = (2026, 12, 1, 0, 0, 0)
LOGO = "media/cash-logo.png"

base = json.loads(open("450-150.json", "rb").read().decode("utf-16"))


def png(side: int) -> bytes:
    def chunk(kind: bytes, data: bytes) -> bytes:
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    rows = b"".join(b"\x00" + b"\x2e\x7d\x32" * side for _ in range(side))  # a flat green square
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", side, side, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(rows, 9))
        + chunk(b"IEND", b"")
    )


def data(version: int) -> dict:
    d = json.loads(json.dumps(base))
    d["formatVersion"] = version
    if version >= 3:
        d["exchangeRates"] = [
            {"baseCurrency": "USD", "currency": "EUR", "rate": 0.9, "manualOverride": True, "updatedAt": 1764547200000},
            {"baseCurrency": "USD", "currency": "INR", "rate": 83.5},
        ]
    if version >= 4:
        d["accounts"][0]["customLogoPath"] = LOGO
        d["sharedPrefs"]["start_date_of_month"] = "15"
        d["dataStorePrefs"] = {"appearance_v1": "v1;preset=Fern", "home_support_card_enabled": "false"}
    return d


def archive(entries) -> bytes:
    out = BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for name, content in entries:
            info = zipfile.ZipInfo(name, STAMP)
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, content)
    return out.getvalue()


def utf16(d: dict) -> bytes:
    return json.dumps(d, separators=(",", ":"), ensure_ascii=False).encode("utf-16")  # with a byte-order mark


def utf8(d: dict) -> bytes:
    return json.dumps(d, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


def encrypt(plain: bytes) -> bytes:
    key = hashlib.pbkdf2_hmac("sha256", unicodedata.normalize("NFKC", PASSWORD).encode(), SALT, ITERATIONS, 32)
    header = (
        b"FERNENC\x00" + bytes([1, 1, 1, 0]) + struct.pack(">I", ITERATIONS)
        + bytes([len(SALT)]) + SALT + bytes([len(NONCE)]) + NONCE
    )
    return header + AESGCM(key).encrypt(NONCE, plain, header)


v4 = archive([("data.json", utf8(data(4))), (LOGO, png(16))])
files = {
    "fern-v2.zip": archive([("data.json", utf16(data(2)))]),
    "fern-v3.zip": archive([("data.json", utf16(data(3)))]),
    "fern-v4.zip": v4,
    "fern-v4-encrypted.fern": encrypt(v4),
}
for name, content in files.items():
    open(name, "wb").write(content)
    print(name, len(content))
