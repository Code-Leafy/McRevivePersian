#!/usr/bin/env python3
"""Package SmoothPersianFont_MC into SmoothPersianFont.zip (stdlib only)."""

from __future__ import annotations

import sys
import zipfile
from pathlib import Path

OUTPUT_NAME = "SmoothPersianFont.zip"
INCLUDE_DIRS = ("assets",)


def build_zip(root: Path) -> Path:
    pack_meta = root / "pack.mcmeta"
    if not pack_meta.is_file():
        print(f"ERROR: Missing {pack_meta}", file=sys.stderr)
        sys.exit(1)

    zip_path = root / OUTPUT_NAME
    added: list[str] = []

    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        zf.write(pack_meta, arcname="pack.mcmeta")
        added.append("pack.mcmeta")

        for folder_name in INCLUDE_DIRS:
            folder = root / folder_name
            if not folder.is_dir():
                continue
            for file_path in sorted(folder.rglob("*")):
                if file_path.is_file():
                    arcname = file_path.relative_to(root).as_posix()
                    zf.write(file_path, arcname=arcname)
                    added.append(arcname)

    # Verify zip structure: pack.mcmeta must sit directly at the archive root.
    with zipfile.ZipFile(zip_path, "r") as zf:
        names = zf.namelist()
        if "pack.mcmeta" not in names:
            print("ERROR: Verification failed - 'pack.mcmeta' is not at zip root!", file=sys.stderr)
            sys.exit(1)
        bad_roots = [n for n in names if n.endswith("/pack.mcmeta")]
        if bad_roots:
            print(f"ERROR: Found nested pack.mcmeta: {bad_roots}", file=sys.stderr)
            sys.exit(1)

    size_bytes = zip_path.stat().st_size
    size_kb = size_bytes / 1024
    print(f"Built: {zip_path.name}")
    print(f"Exact size: {size_bytes:,} bytes ({size_kb:.1f} KB)")
    print(f"Files packaged ({len(added)}):")
    for entry in added:
        print(f"  - {entry}")
    print("Verified: 'pack.mcmeta' is directly at the zip root (no nested folder).")
    return zip_path


if __name__ == "__main__":
    build_zip(Path(__file__).resolve().parent)
