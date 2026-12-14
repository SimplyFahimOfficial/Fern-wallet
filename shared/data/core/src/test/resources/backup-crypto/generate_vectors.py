#!/usr/bin/env python3
"""Regenerates vectors.json with implementations that share no code with the app.

Needs `pip install cryptography`. The container layout is documented in BackupCrypto.kt and
docs/BACKUP_FORMAT.md. Run: python3 generate_vectors.py > vectors.json
"""
import hashlib
import json
import struct
import unicodedata

from cryptography.hazmat.primitives.ciphers.aead import AESGCM


def kdf(password: str, salt: bytes, iterations: int) -> bytes:
    pw = unicodedata.normalize("NFKC", password).encode("utf-8")
    return hashlib.pbkdf2_hmac("sha256", pw, salt, iterations, 32)


def container(plain: bytes, password: str, salt: bytes, nonce: bytes, iterations: int) -> bytes:
    header = (
        b"FERNENC\x00" + bytes([1, 1, 1, 0]) + struct.pack(">I", iterations)
        + bytes([len(salt)]) + salt + bytes([len(nonce)]) + nonce
    )
    return header + AESGCM(kdf(password, salt, iterations)).encrypt(nonce, plain, header)


def hx(b: bytes) -> str:
    return b.hex()


salt = bytes(range(16))
nonce = bytes(range(0xA0, 0xAC))
plain = '{"formatVersion":4,"note":"Fern Wallet test vector \u2713"}'.encode("utf-8")
decomposed = "pa\u0308sswo\u0308rd-\u65e5\u672c\u8a9e-\U0001F511"  # a + combining diaeresis
composed = unicodedata.normalize("NFC", decomposed)

out = {
    "kdf": [
        # RFC 7914 section 11 (first 32 of 64 bytes), and RFC 6070-style SHA-256 values.
        {"password": "passwd", "salt": hx(b"salt"), "iterations": 1, "key": hx(kdf("passwd", b"salt", 1))},
        {"password": "password", "salt": hx(b"salt"), "iterations": 1, "key": hx(kdf("password", b"salt", 1))},
        {"password": "password", "salt": hx(b"salt"), "iterations": 2, "key": hx(kdf("password", b"salt", 2))},
        {"password": composed, "salt": hx(salt), "iterations": 1000, "key": hx(kdf(composed, salt, 1000))},
    ],
    "container": [
        {
            "name": "ascii password, minimum iterations",
            "password": "correct horse battery staple",
            "iterations": 100000,
            "salt": hx(salt),
            "nonce": hx(nonce),
            "plain": hx(plain),
            "file": hx(container(plain, "correct horse battery staple", salt, nonce, 100000)),
        },
        {
            "name": "non-ASCII password, default iterations",
            "password": composed,
            "iterations": 600000,
            "salt": hx(salt),
            "nonce": hx(nonce),
            "plain": hx(plain),
            "file": hx(container(plain, composed, salt, nonce, 600000)),
        },
    ],
    "decomposedPassword": decomposed,
}
print(json.dumps(out, indent=2))
