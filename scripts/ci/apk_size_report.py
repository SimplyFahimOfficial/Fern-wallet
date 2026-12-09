#!/usr/bin/env python3
"""Report the size of an APK: total, by kind of content and the largest files (PERF-08).

With --compare it also prints the change against another APK (for example the one built from main).
It only reports: size is a number to watch in the job summary, not a gate. Standard library only.
"""

from __future__ import annotations

import argparse
import os
import sys
import zipfile

import ci_common

TOP_FILES = 10
CATEGORIES = (  # first match wins
    ("code (dex)", lambda n: n.startswith("classes") and n.endswith(".dex")),
    ("resource table", lambda n: n == "resources.arsc"),
    ("resources (res/)", lambda n: n.startswith("res/")),
    ("baseline profile", lambda n: n.startswith("assets/dexopt/")),
    ("assets", lambda n: n.startswith("assets/")),
    ("native libraries", lambda n: n.startswith("lib/")),
    ("signature and metadata", lambda n: n.startswith("META-INF/")),
)


def category(name: str) -> str:
    return next((label for label, matches in CATEGORIES if matches(name)), "other")


def measure(apk: str) -> tuple[int, dict[str, int], list[tuple[int, str]]]:
    """(file size, compressed bytes per category, largest entries as (compressed bytes, name))."""
    by_category: dict[str, int] = {}
    entries: list[tuple[int, str]] = []
    with zipfile.ZipFile(apk) as archive:
        for info in archive.infolist():
            by_category[category(info.filename)] = by_category.get(category(info.filename), 0) + info.compress_size
            entries.append((info.compress_size, info.filename))
    return os.path.getsize(apk), by_category, sorted(entries, reverse=True)[:TOP_FILES]


def kib(size: int) -> str:
    return f"{size / 1024:,.1f} KiB"


def delta(size: int, before: int | None) -> str:
    return "" if before is None else f" ({size - before:+,} B)"


def render(apk: str, other: str | None) -> str:
    total, cats, top = measure(apk)
    before_total, before_cats = (None, {}) if other is None else measure(other)[:2]
    lines = [f"### APK size: `{os.path.basename(apk)}`\n\n",
             f"**{total:,} bytes ({kib(total)})**{delta(total, before_total)}\n\n",
             "| Content | Compressed |\n|---|---|\n"]
    for label in sorted(cats, key=cats.get, reverse=True):
        lines.append(f"| {ci_common.md_cell(label)} | {kib(cats[label])}{delta(cats[label], before_cats.get(label) if other else None)} |\n")
    lines.append(f"\nLargest {len(top)} files:\n\n| File | Compressed |\n|---|---|\n")
    lines += [f"| `{ci_common.md_cell(name)}` | {kib(size)} |\n" for size, name in top]
    return "".join(lines)


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("apk")
    ap.add_argument("--compare", help="another APK to show the change against")
    args = ap.parse_args(argv)
    try:
        report = render(args.apk, args.compare)
    except (OSError, zipfile.BadZipFile) as e:
        print(f"error: {e}", file=sys.stderr)
        return 2
    print(report)
    ci_common.append_summary(report)
    return 0


if __name__ == "__main__":
    sys.exit(main())
