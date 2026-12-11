#!/usr/bin/env python3
"""Report APK contributors, and fail unless a per-ABI APK meets Blink's 16 MiB budget."""

import sys
from collections import Counter
from pathlib import Path
from zipfile import ZipFile


APK_LIMIT = 16 * 1024 * 1024


def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: python3 scripts/check-apk-size.py path/to/file.apk")
    apk = Path(sys.argv[1])
    size = apk.stat().st_size
    with ZipFile(apk) as archive:
        entries = [entry for entry in archive.infolist() if not entry.is_dir()]
    sections = Counter()
    for entry in entries:
        parts = entry.filename.split("/")
        section = "/".join(parts[:2]) if parts[0] in {"assets", "lib"} else parts[0]
        sections[section] += entry.compress_size
    print(f"Release APK: {size:,} bytes (limit: {APK_LIMIT:,})")
    print("Largest sections (bytes in APK):")
    for section, packed_size in sections.most_common(12):
        print(f"  {packed_size:>12,}  {section}")
    print("Largest individual files (bytes in APK):")
    for entry in sorted(entries, key=lambda entry: -entry.compress_size)[:12]:
        print(f"  {entry.compress_size:>12,}  {entry.filename}")
    if size > APK_LIMIT:
        raise SystemExit(f"APK exceeds budget by {size - APK_LIMIT:,} bytes")


if __name__ == "__main__":
    main()
