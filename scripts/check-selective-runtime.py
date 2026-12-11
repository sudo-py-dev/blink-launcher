#!/usr/bin/env python3
"""Check the universal candidate contains the expected voice runtime and 16 KiB ELF loads."""

import re
import struct
import sys
from zipfile import ZipFile

ABIS = {"arm64-v8a", "armeabi-v7a", "x86_64"}


def check_elf(name, data):
    assert data[:4] == b"\x7fELF" and data[5] == 1, name
    bits = data[4]
    if bits == 1:
        header = struct.unpack_from("<16sHHIIIIIHHHHHH", data)
        fmt, align_index = "<IIIIIIII", 7
    elif bits == 2:
        header = struct.unpack_from("<16sHHIQQQIHHHHHH", data)
        fmt, align_index = "<IIQQQQQQ", 7
    else:
        raise ValueError(f"Unknown ELF class: {name}")
    phoff, phentsize, phnum = header[5], header[9], header[10]
    loads = [struct.unpack_from(fmt, data, phoff + i * phentsize) for i in range(phnum)]
    # Android requires 16 KiB ELF alignment for 64-bit native code.
    if bits == 2 and not any(p[0] == 1 for p in loads):
        raise ValueError(f"No executable load segments: {name}")
    if bits == 2 and any(p[0] == 1 and p[align_index] < 16384 for p in loads):
        raise ValueError(f"Native load alignment below 16 KiB: {name}")


def main():
    with ZipFile(sys.argv[1]) as apk:
        names = apk.namelist()
        runtime = set()
        for name in names:
            if m := re.fullmatch(r"lib/([^/]+)/([^/]+\.so)", name):
                abi, library = m.groups()
                if library == "libtensorflowlite_jni.so":
                    runtime.add(abi)
                if library in {"libLiteRt.so", "liblitert_jni.so"}:
                    raise ValueError(f"Full voice runtime still packaged: {name}")
                check_elf(name, apk.read(name))
        if runtime != ABIS:
            raise ValueError(f"Selective voice library ABIs {sorted(runtime)}, expected {sorted(ABIS)}")
        print("Native library coverage verified; runtime inference still requires device tests")


if __name__ == "__main__":
    main()
