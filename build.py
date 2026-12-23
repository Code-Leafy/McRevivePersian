#!/usr/bin/env python3
"""Portable builder for SmoothPersianUniversal.jar using only the local JDK 21 and
compile-only API JARs inside _toolchain/ (zero global installs, zero Gradle/Maven caches).

Usage (run from inside SmoothPersianUniversal/):
    python build.py
"""
from __future__ import annotations

import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
TOOLCHAIN = ROOT / "_toolchain"
LIBS = TOOLCHAIN / "libs"
STUBS = TOOLCHAIN / "stubs"
SRC = ROOT / "src" / "main" / "java"
RES = ROOT / "src" / "main" / "resources"
PACK_ASSETS = ROOT / "resource-pack" / "assets"
TEST = ROOT / "test"
BUILD = ROOT / "build"
CLASSES = BUILD / "classes"
STUB_CLASSES = BUILD / "stub_classes"
TEST_CLASSES = BUILD / "test_classes"
OUT_JAR = ROOT / "SmoothPersianUniversal.jar"


def find_tool(name: str) -> Path:
    found = list((TOOLCHAIN / "jdk21").rglob(f"{name}.exe"))
    if not found:
        sys.exit(f"Missing portable {name}.exe under {TOOLCHAIN / 'jdk21'}")
    return found[0]


def main() -> None:
    javac = find_tool("javac")
    java = find_tool("java")
    print(f"Using portable JDK: {javac.parent.parent.name}")

    for d in (CLASSES, STUB_CLASSES, TEST_CLASSES):
        shutil.rmtree(d, ignore_errors=True)
        d.mkdir(parents=True, exist_ok=True)

    # 1. Compile tiny Forge/NeoForge @Mod annotation stubs (compile-only, NOT packaged into JAR)
    stub_files = [str(p) for p in sorted(STUBS.rglob("*.java"))]
    subprocess.run(
        [str(javac), "--release", "8", "-encoding", "UTF-8", "-d", str(STUB_CLASSES), *stub_files],
        check=True,
    )

    # 2. Compile Java 8 sources (--release 8 -> 1.7.10 - 26.4.2+!) and Geyser Extension separately (--release 17)
    cp_jars = [str(p) for p in sorted(LIBS.glob("*.jar"))]
    classpath = ";".join([str(STUB_CLASSES), *cp_jars])
    all_src = sorted(SRC.rglob("*.java"))
    java8_files = [str(p) for p in all_src if "ir/smoothpersian/geyser" not in p.as_posix()]
    geyser_files = [str(p) for p in all_src if "ir/smoothpersian/geyser" in p.as_posix()]
    print(f"Compiling {len(java8_files)} Java 8 files + {len(geyser_files)} Java 17 Geyser file(s)...")
    res = subprocess.run(
        [
            str(javac),
            "--release", "8",
            "-proc:none",
            "-encoding", "UTF-8",
            "-cp", classpath,
            "-d", str(CLASSES),
            *java8_files,
        ],
        capture_output=True,
        text=True,
    )
    if res.stdout:
        print(res.stdout)
    if res.stderr:
        print(res.stderr)
    if res.returncode != 0:
        sys.exit(res.returncode)

    if geyser_files:
        gres = subprocess.run(
            [
                str(javac),
                "--release", "17",
                "-proc:none",
                "-encoding", "UTF-8",
                "-cp", f"{CLASSES};{classpath}",
                "-d", str(CLASSES),
                *geyser_files,
            ],
            capture_output=True,
            text=True,
        )
        if gres.stdout:
            print(gres.stdout)
        if gres.stderr:
            print(gres.stderr)
        if gres.returncode != 0:
            sys.exit(gres.returncode)

    # 3. Package ONE universal standalone JAR with manifest + multi-loader metadata + classes + bundled font assets
    manifest = (
        "Manifest-Version: 1.0\r\n"
        "Implementation-Title: SmoothPersianUniversal\r\n"
        "Implementation-Version: 2.4.0\r\n"
        "MixinConfigs: smoothpersian.mixins.json\r\n"
        "Automatic-Module-Name: ir.smoothpersian\r\n"
        "\r\n"
    )
    with zipfile.ZipFile(OUT_JAR, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        zf.writestr("META-INF/MANIFEST.MF", manifest.encode("utf-8"))
        for f in sorted(CLASSES.rglob("*")):
            if f.is_file():
                zf.write(f, f.relative_to(CLASSES).as_posix())
        for f in sorted(RES.rglob("*")):
            if f.is_file():
                zf.write(f, f.relative_to(RES).as_posix())
        if PACK_ASSETS.exists():
            for f in sorted(PACK_ASSETS.rglob("*")):
                if f.is_file():
                    zf.write(f, f"assets/{f.relative_to(PACK_ASSETS).as_posix()}")

    with zipfile.ZipFile(OUT_JAR) as zf:
        assert zf.testzip() is None, "ZIP CRC check failed!"
        names = zf.namelist()
    print(f"\nBuilt: {OUT_JAR.name} ({OUT_JAR.stat().st_size:,} bytes / {OUT_JAR.stat().st_size/1024:.1f} KB, {len(names)} entries, CRC OK)")

    # 4. Compile & execute automated Java unit tests against the built JAR + Gson
    test_cp = ";".join([str(OUT_JAR), str(LIBS / "gson-2.10.1.jar")])
    test_files = [str(p) for p in sorted(TEST.rglob("*.java"))]
    subprocess.run(
        [str(javac), "--release", "8", "-encoding", "UTF-8", "-cp", test_cp, "-d", str(TEST_CLASSES), *test_files],
        check=True,
    )
    print("\nRunning Java unit tests...")
    subprocess.run(
        [str(java), "-cp", f"{TEST_CLASSES};{test_cp}", "PersianShaperTest"],
        check=True,
    )


if __name__ == "__main__":
    main()
