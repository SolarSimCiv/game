#!/usr/bin/env python3
"""List every Mach-O file in a Mac app with its architectures and minimum macOS, and fail if one can't run on the target.

  check-mac-app-binaries.py path/to/Name.app x64|arm64 [--max-macos 11.0]

Fails when a file lacks the architecture or, with --max-macos, needs a newer macOS than that or
the app's Info.plist states a different minimum.
"""
import argparse
import pathlib
import plistlib
import struct
import sys

CPUS = {0x01000007: "x86_64", 0x0100000C: "arm64", 7: "i386", 12: "arm"}
LC_VERSION_MIN_MACOSX, LC_BUILD_VERSION = 0x24, 0x32


def thin(data, at):
    """(architecture, minimum macOS or None) of the Mach-O image at this offset."""
    magic = data[at:at + 4]
    order = {b"\xcf\xfa\xed\xfe": "<", b"\xce\xfa\xed\xfe": "<", b"\xfe\xed\xfa\xcf": ">", b"\xfe\xed\xfa\xce": ">"}[magic]
    wide = magic in (b"\xcf\xfa\xed\xfe", b"\xfe\xed\xfa\xcf")
    cpu, _, _, commands = struct.unpack_from(order + "4I", data, at + 4)
    pos, minimum = at + (32 if wide else 28), None
    for _ in range(commands):
        command, size = struct.unpack_from(order + "2I", data, pos)
        if command == LC_VERSION_MIN_MACOSX:
            minimum = struct.unpack_from(order + "I", data, pos + 8)[0]
        elif command == LC_BUILD_VERSION:
            platform, version = struct.unpack_from(order + "2I", data, pos + 8)
            if platform == 1:  # macOS
                minimum = version
        pos += size
    return CPUS.get(cpu, hex(cpu)), None if minimum is None else (minimum >> 16, minimum >> 8 & 0xFF)


def slices(data):
    """Every image in a file; empty when it isn't Mach-O."""
    if data[:4] in (b"\xcf\xfa\xed\xfe", b"\xce\xfa\xed\xfe", b"\xfe\xed\xfa\xcf", b"\xfe\xed\xfa\xce"):
        return [thin(data, 0)]
    if data[:4] in (b"\xca\xfe\xba\xbe", b"\xca\xfe\xba\xbf") and len(data) >= 8:
        count = struct.unpack_from(">I", data, 4)[0]
        if count > 30:  # a Java class file starts with the same four bytes
            return []
        wide = data[3] == 0xBF
        return [thin(data, struct.unpack_from(">Q" if wide else ">I", data, 8 + i * (32 if wide else 20) + 8)[0]) for i in range(count)]
    return []


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("app", type=pathlib.Path)
    parser.add_argument("arch", choices=["x64", "arm64"])
    parser.add_argument("--max-macos")
    args = parser.parse_args()
    want = {"x64": "x86_64", "arm64": "arm64"}[args.arch]
    limit = tuple(int(n) for n in (args.max_macos + ".0").split(".")[:2]) if args.max_macos else None
    count, problems = 0, []
    for path in sorted(p for p in args.app.rglob("*") if p.is_file() and not p.is_symlink()):
        found = slices(path.read_bytes())
        if not found:
            continue
        count += 1
        name = path.relative_to(args.app).as_posix()
        print(" + ".join(f"{arch} macOS {'%d.%d' % low if low else '?'}" for arch, low in found), name, sep="\t")
        lows = [low for arch, low in found if arch == want]
        if not lows:
            problems.append(f"{name}: no {want} code")
        elif limit and (lows[0] is None or lows[0] > limit):
            problems.append(f"{name}: needs macOS {'%d.%d' % lows[0] if lows[0] else '(not stated)'}, more than {args.max_macos}")
    if limit:
        stated = plistlib.loads((args.app / "Contents/Info.plist").read_bytes()).get("LSMinimumSystemVersion", "")
        if stated != args.max_macos:
            problems.append(f"Info.plist says macOS {stated or '(nothing)'} is enough, not {args.max_macos}")
    if not count:
        problems.append("no Mach-O files found")
    for problem in problems:
        print(f"{args.app.name}: {problem}", file=sys.stderr)
    if problems:
        sys.exit(1)
    print(f"{args.app.name}: all {count} Mach-O files run on {want}" + (f" with macOS {args.max_macos}" if limit else ""))


main()
