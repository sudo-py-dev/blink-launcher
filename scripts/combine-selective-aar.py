#!/usr/bin/env python3
"""Combine each separately built voice JNI library into a single universal AAR."""

import sys
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

ABIS = ("arm64-v8a", "armeabi-v7a", "x86_64")


def combine(source, output):
    libraries = {}
    shared = {}
    for abi in ABIS:
        with ZipFile(source / f"{abi}.aar") as archive:
            path = f"jni/{abi}/libtensorflowlite_jni.so"
            native = [name for name in archive.namelist() if name.startswith("jni/") and name.endswith(".so")]
            if path not in native or any(not name.startswith(f"jni/{abi}/") for name in native):
                raise ValueError(f"Expected {path} and only {abi} native files; got {native}")
            libraries.update({name: archive.read(name) for name in native})
            if abi == ABIS[0]:
                shared = {
                    entry.filename: archive.read(entry)
                    for entry in archive.infolist()
                    if not entry.is_dir() and not entry.filename.startswith("jni/")
                }
    if not {"AndroidManifest.xml", "classes.jar"} <= shared.keys():
        raise ValueError("Missing AAR manifest or Java runtime")
    with ZipFile(output, "w", compression=ZIP_DEFLATED) as archive:
        for name, data in sorted((shared | libraries).items()):
            archive.writestr(name, data)


if __name__ == "__main__":
    combine(Path(sys.argv[1]), Path(sys.argv[2]))
