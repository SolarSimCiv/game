#!/usr/bin/env python3
"""
Builds an installable Wii System Menu Forwarder WAD (Title ID: SSCV) that launches:
  sd:/apps/solarsimciv/boot.dol (or usb:/apps/solarsimciv/boot.dol)

Uses ONLY verified ModMii / WiiPy binaries (never hand-rolls unverified Wii banner binaries!):
  - Donor WAD:  C:\\ModMii\\temp\\Open_HBC_1.1.5_LULZ.wad (override via --donor-wad)
  - Forwarder:  C:\\ModMii\\Support\\DOLS\\SDUSBFORWARDER_v14.dol
  - NAND loader: C:\\ModMii\\Support\\NandLoaders\\comex.app
  - Packer:     C:\\ModMii\\Support\\wiipy\\wiipy.exe

SAFETY: Always test dist/wii/SolarSimCiv-Forwarder-SSCV.wad inside Dolphin's Wii System Menu
before installing on real Wii hardware!
"""
import argparse
import pathlib
import shutil
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[3]
DEFAULT_WIIPY = pathlib.Path(r"C:\ModMii\Support\wiipy\wiipy.exe")
DEFAULT_DONOR = pathlib.Path(r"C:\ModMii\temp\Open_HBC_1.1.5_LULZ.wad")
DEFAULT_FWD_DOL = pathlib.Path(r"C:\ModMii\Support\DOLS\SDUSBFORWARDER_v14.dol")
DEFAULT_NAND_LDR = pathlib.Path(r"C:\ModMii\Support\NandLoaders\comex.app")
OUT_WAD = ROOT / "dist" / "wii" / "SolarSimCiv-Forwarder-SSCV.wad"
WORK_DIR = ROOT / "console" / "build" / "wii" / "forwarder"

# Exact ModMii SDUSBFORWARDER_v14.dol path slots (per ModMii.bat :FORWARDER)
V14_SLOT1 = 0x7F979
V14_SLOT2 = 0x7FA79
BOOT_PATH = b"/apps/solarsimciv/boot.dol"


def run(cmd):
    print("+", " ".join(str(c) for c in cmd))
    res = subprocess.run([str(c) for c in cmd], capture_output=True, text=True)
    if res.stdout.strip():
        print(res.stdout.strip())
    if res.returncode != 0:
        if res.stderr.strip():
            print(res.stderr.strip(), file=sys.stderr)
        raise SystemExit(f"Command failed with exit code {res.returncode}")
    return res.stdout


def patch_forwarder_dol(src_dol: pathlib.Path, dst_dol: pathlib.Path):
    data = bytearray(src_dol.read_bytes())
    # Clear 204-byte path slots and write null-terminated target path
    for off in (V14_SLOT1, V14_SLOT2):
        slot_len = 204
        if off + slot_len > len(data):
            raise SystemExit(f"Forwarder DOL too small for offset {hex(off)}")
        data[off:off + slot_len] = b"\x00" * slot_len
        data[off:off + len(BOOT_PATH)] = BOOT_PATH
    dst_dol.write_bytes(data)
    print(f"Patched forwarder DOL -> {dst_dol} (target={BOOT_PATH.decode()})")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--wiipy", type=pathlib.Path, default=DEFAULT_WIIPY)
    ap.add_argument("--donor-wad", type=pathlib.Path, default=DEFAULT_DONOR)
    ap.add_argument("--fwd-dol", type=pathlib.Path, default=DEFAULT_FWD_DOL)
    ap.add_argument("--nand-loader", type=pathlib.Path, default=DEFAULT_NAND_LDR)
    ap.add_argument("--output", type=pathlib.Path, default=OUT_WAD)
    ap.add_argument("--tid", default="SSCV")
    ap.add_argument("--name", default="SolarSim Civ")
    args = ap.parse_args()

    for label, p in [
        ("wiipy", args.wiipy),
        ("donor WAD", args.donor_wad),
        ("forwarder DOL", args.fwd_dol),
        ("NAND loader", args.nand_loader),
    ]:
        if not p.is_file():
            raise SystemExit(f"Missing {label}: {p}")

    WORK_DIR.mkdir(parents=True, exist_ok=True)
    args.output.parent.mkdir(parents=True, exist_ok=True)

    patched_dol = WORK_DIR / "solarsim_fwd_v14.dol"
    patch_forwarder_dol(args.fwd_dol, patched_dol)

    work_wad = WORK_DIR / "working.wad"
    shutil.copy2(args.donor_wad, work_wad)

    # Open_HBC_1.1.5_LULZ.wad has 2 contents:
    #   index 0 = banner (00000000)
    #   index 1 = boot content (00000001) -> replace with comex.app NAND loader
    # Add index 2 = patched SDUSBFORWARDER_v14.dol (launched by comex.app)
    run([args.wiipy, "wad", "set", "-i", "1", work_wad, args.nand_loader])
    run([args.wiipy, "wad", "add", "--cid", "00000002", "--type", "Normal", work_wad, patched_dol])
    run([
        args.wiipy, "wad", "edit",
        "--tid", args.tid,
        "--ios", "58",
        "--type", "Channel",
        "--channel-name", args.name,
        work_wad,
    ])
    run([args.wiipy, "fakesign", work_wad])

    shutil.copy2(work_wad, args.output)
    print("\n=== Verifying Forwarder WAD ===")
    info = run([args.wiipy, "info", args.output])
    if f"({args.tid})" not in info:
        raise SystemExit(f"Verification failed: expected Title ID ({args.tid}) in wiipy info output")
    print(f"\nBuilt & verified: {args.output} ({args.output.stat().st_size:,} bytes)")
    print("SAFETY: Always test this WAD in Dolphin's Wii System Menu before installing on real Wii hardware.")


if __name__ == "__main__":
    main()
