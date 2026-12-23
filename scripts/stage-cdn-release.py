#!/usr/bin/env python3
"""Assemble multi-platform CI deliverables into SHA256SUMS, Launcher manifests, CDN trees, and downloads-catalog.json."""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import re
import shutil
from pathlib import Path


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        while chunk := f.read(131072):
            h.update(chunk)
    return h.hexdigest()


TARGETS = [
    "windows-x64",
    "windows-arm64",
    "macos-arm64",
    "macos-x64",
    "linux-x64",
    "linux-arm64",
    "linux-musl-x64",
    "linux-musl-arm64",
]


def classify_artifact(name: str) -> tuple[str, str, str, str, str] | None:
    """Return (os_key, target, format_key, label, subtitle) or None."""
    if m := re.match(r"^SolarSimCiv-Launcher-Setup-(x64|arm64)-.+\.exe$", name):
        arch = m.group(1)
        return ("windows", f"windows-{arch}", "inno", "Windows Installer (.exe)", f"Windows {arch.upper()} · Inno Setup")
    if m := re.match(r"^SolarSimCiv-Launcher-(x64|arm64)\.zip$", name):
        arch = m.group(1)
        return ("windows", f"windows-{arch}", "zip", "Portable Launcher (.zip)", f"Windows {arch.upper()} · Portable ZIP")
    if m := re.match(r"^SolarSimCiv-Launcher-macOS-(arm64|x64)-.+\.dmg$", name):
        arch = m.group(1)
        arch_label = "Apple Silicon" if arch == "arm64" else "Intel"
        return ("macos", f"macos-{arch}", "dmg", f"macOS Disk Image (.dmg)", f"macOS {arch_label} ({arch}) · Ad-hoc signed")
    if m := re.match(r"^SolarSimCiv-Launcher-macOS-(arm64|x64)-.+\.zip$", name):
        arch = m.group(1)
        arch_label = "Apple Silicon" if arch == "arm64" else "Intel"
        return ("macos", f"macos-{arch}", "zip", f"macOS App Archive (.zip)", f"macOS {arch_label} ({arch}) · Self-update / portable")
    if m := re.match(r"^SolarSimCiv-Launcher-(x64|arm64)-.+\.AppImage$", name):
        arch = m.group(1)
        return ("linux", f"linux-{arch}", "appimage", "AppImage (Universal)", f"Linux {arch} · Runs on most distros")
    if m := re.match(r"^SolarSimCiv-Launcher-(x64|arm64)-.+\.deb$", name):
        arch = m.group(1)
        return ("linux", f"linux-{arch}", "deb", "Debian / Ubuntu (.deb)", f"Linux {arch} · APT package")
    if m := re.match(r"^SolarSimCiv-Launcher-(x64|arm64)-.+\.rpm$", name):
        arch = m.group(1)
        return ("linux", f"linux-{arch}", "rpm", "Fedora / RHEL (.rpm)", f"Linux {arch} · DNF / RPM package")
    if m := re.match(r"^SolarSimCiv-Launcher-(x64|arm64)-.+\.pkg\.tar\.zst$", name):
        arch = m.group(1)
        return ("linux", f"linux-{arch}", "pacman", "Arch Linux (.pkg.tar.zst)", f"Linux {arch} · pacman package")
    if m := re.match(r"^SolarSimCiv-Launcher-musl-(x64|arm64)-.+\.apk$", name):
        arch = m.group(1)
        return ("linux", f"linux-musl-{arch}", "apk", "Alpine Linux (.apk)", f"Alpine musl {arch} · apk package")
    if m := re.match(r"^SolarSimCiv-Launcher-(x64|arm64)-.+\.flatpak$", name):
        arch = m.group(1)
        return ("linux", f"linux-{arch}", "flatpak", "Flatpak Bundle (.flatpak)", f"Linux {arch} · Sandboxed Flatpak")
    if m := re.match(r"^SolarSimCiv-Launcher-(x64|arm64)-.+\.snap$", name):
        arch = m.group(1)
        return ("linux", f"linux-{arch}", "snap", "Snap Package (.snap)", f"Linux {arch} · Snap bundle")
    if re.match(r"^SolarSimCiv-v.+\.apk$", name):
        return ("android", "android", "apk", "Android APK (.apk)", "Android 8.0+ · Standalone")
    return None


def release_folder(version: str) -> str:
    """Where a game version sits under /cdn/releases/: alphas and their snapshots each have their own folder."""
    if not version.startswith("0."):
        return version
    return f"alpha/snapshots/{version}" if "-snapshot" in version else f"alpha/{version}"


def main() -> int:
    parser = argparse.ArgumentParser(description="Stage release artifacts & build multi-platform CDN metadata")
    parser.add_argument("--artifacts-dir", required=True, help="Directory holding collected release files")
    parser.add_argument("--cdn-targets-dir", help="Optional directory containing targets/<target>/ trees")
    parser.add_argument("--launcher-meta-dir", help="Optional directory containing <target>.launcher.json metadata")
    parser.add_argument("--version", required=True, help="Release version, e.g. 0.8.8c8")
    parser.add_argument("--launcher-version", help="Launcher version if distinct from game version")
    parser.add_argument("--output-cdn", required=True, help="Output CDN staging root directory")
    parser.add_argument("--existing-catalog", help="Optional existing downloads-catalog.json to preserve other OS versions")
    args = parser.parse_args()

    artifacts_dir = Path(args.artifacts_dir).resolve()
    out_cdn = Path(args.output_cdn).resolve()
    launcher_ver = args.launcher_version or args.version
    # launcher packages go to releases/launcher/<launcher version>, the game's files to its own folder
    game_folder = release_folder(args.version)
    launcher_folder = f"launcher/{launcher_ver}" if args.launcher_version else game_folder
    rel_dir = out_cdn / "releases" / game_folder
    launcher_dir = out_cdn / "releases" / launcher_folder
    launcher_dir.mkdir(parents=True, exist_ok=True)
    rel_dir.mkdir(parents=True, exist_ok=True)

    checksums: list[str] = []
    launcher_checksums: list[str] = []
    catalog_platforms: dict[str, dict] = {}
    if args.existing_catalog and Path(args.existing_catalog).is_file():
        existing = json.loads(Path(args.existing_catalog).read_text(encoding="utf-8"))
        catalog_platforms = existing.get("platforms", {})

    launcher_artifacts_by_target: dict[str, dict[str, dict]] = {}
    os_builds: dict[str, list[dict]] = {"windows": [], "macos": [], "linux": [], "android": []}

    for item in sorted(artifacts_dir.iterdir(), key=lambda p: p.name):
        if not item.is_file() or item.name in ("SHA256SUMS", "Launcher-MANIFEST"):
            continue
        is_launcher = item.name.startswith("SolarSimCiv-Launcher-")
        dst = (launcher_dir if is_launcher else rel_dir) / item.name
        if item.resolve() != dst.resolve():
            shutil.copy2(item, dst)
        digest = sha256_file(dst)
        (launcher_checksums if is_launcher and launcher_dir != rel_dir else checksums).append(f"{digest}  {item.name}")

        classified = classify_artifact(item.name)
        if classified:
            os_key, target, fmt, label, subtitle = classified
            url = f"/cdn/releases/{launcher_folder if is_launcher else game_folder}/{item.name}"
            full_url = f"https://solarsim.fun{url}"
            launcher_artifacts_by_target.setdefault(target, {})[fmt] = {
                "filename": item.name,
                "sha256": digest,
                "url": full_url,
            }
            if not (os_key == "macos" and fmt == "zip"):  # macOS zip is internal self-update payload; primary user download is .dmg
                arch = "arm64" if "arm64" in target else ("universal" if os_key == "android" else "x64")
                os_builds[os_key].append({
                    "id": f"{os_key}-{fmt}-{arch}" if "musl" not in target else f"alpine-{fmt}-{arch}",
                    "target": target,
                    "arch": arch,
                    "format": fmt,
                    "label": label,
                    "subtitle": subtitle,
                    "file": item.name,
                    "url": url,
                    "sha256": digest,
                    "status": "available",
                })

    (rel_dir / "SHA256SUMS").write_text("\n".join(checksums) + "\n", encoding="utf-8", newline="\n")
    if launcher_checksums:
        (launcher_dir / "SHA256SUMS").write_text("\n".join(launcher_checksums) + "\n", encoding="utf-8", newline="\n")

    # Copy target CDN trees & mirror windows-x64 -> legacy windows/
    if args.cdn_targets_dir and Path(args.cdn_targets_dir).is_dir():
        src_targets = Path(args.cdn_targets_dir)
        dst_targets = out_cdn / "targets"
        for tdir in sorted(src_targets.iterdir()):
            if not tdir.is_dir():
                continue
            target_dst = dst_targets / tdir.name
            if target_dst.exists():
                shutil.rmtree(target_dst)
            shutil.copytree(tdir, target_dst)
            if tdir.name == "windows-x64":
                legacy_win = out_cdn / "windows"
                if legacy_win.exists():
                    shutil.rmtree(legacy_win)
                shutil.copytree(tdir, legacy_win)

    # Emit per-target Launcher-MANIFEST.json & legacy Windows x64 Launcher-MANIFEST
    meta_dir = Path(args.launcher_meta_dir) if args.launcher_meta_dir else None
    for target in TARGETS:
        meta_file = meta_dir / f"{target}.launcher.json" if meta_dir else None
        meta = json.loads(meta_file.read_text(encoding="utf-8")) if meta_file and meta_file.is_file() else {}
        bin_sha = meta.get("binarySha256", "")
        jar_sha = meta.get("jarSha256", "")
        arts = launcher_artifacts_by_target.get(target, {})
        if not (bin_sha and jar_sha and arts):
            continue
        manifest_obj = {
            "version": launcher_ver,
            "target": target,
            "binarySha256": bin_sha,
            "jarSha256": jar_sha,
            "artifacts": arts,
        }
        t_latest = out_cdn / "launcher" / "targets" / target / "latest"
        t_latest.mkdir(parents=True, exist_ok=True)
        (t_latest / "MANIFEST.json").write_text(json.dumps(manifest_obj, indent=2) + "\n", encoding="utf-8")

        if target == "windows-x64" and "inno" in arts:
            legacy_latest = out_cdn / "launcher" / "latest"
            legacy_latest.mkdir(parents=True, exist_ok=True)
            legacy_line = f"{launcher_ver} {bin_sha} {jar_sha} {arts['inno']['sha256']}\n"
            (legacy_latest / "MANIFEST").write_text(legacy_line, encoding="utf-8")
            (launcher_dir / "Launcher-MANIFEST").write_text(legacy_line, encoding="utf-8")

    # Update catalog platforms that produced builds in this run
    defaults = {
        "windows": ("Windows", "x64", "inno", False),
        "macos": ("macOS", "arm64", "dmg", False),
        "linux": ("Linux", "x64", "appimage", True),
        "android": ("Android", "universal", "apk", False),
    }
    for os_key, (label, def_arch, def_fmt, experimental) in defaults.items():
        if os_builds[os_key]:
            catalog_platforms[os_key] = {
                "label": label,
                "gameVersion": args.version,
                "launcherVersion": args.version if os_key == "android" else launcher_ver,
                "defaultArch": def_arch,
                "defaultFormat": def_fmt,
                "experimental": experimental,
                "builds": os_builds[os_key],
            }

    catalog = {
        "generatedAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "platforms": catalog_platforms,
    }
    (out_cdn / "downloads-catalog.json").write_text(json.dumps(catalog, indent=2) + "\n", encoding="utf-8")
    print(f"Staged CDN release {args.version} into {out_cdn}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
