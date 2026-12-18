#!/usr/bin/env python3
"""Generate SolarSim CDN release tree (MANIFEST, RELEASE, files/) from a jpackage app-image."""
from __future__ import annotations

import argparse
import hashlib
import os
import shutil
import stat
from pathlib import Path


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        while chunk := f.read(131072):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate SolarSim CDN manifest from app-image")
    parser.add_argument("--input", required=True, help="Packaged app-image root directory")
    parser.add_argument("--version", required=True, help="Game version string, e.g. 0.8.8c8")
    parser.add_argument("--target", required=True, help="Canonical target, e.g. windows-x64, linux-x64, macos-arm64")
    parser.add_argument("--output", required=True, help="Output target CDN directory")
    args = parser.parse_args()

    src_root = Path(args.input).resolve()
    if not src_root.is_dir():
        raise SystemExit(f"Input directory not found: {src_root}")

    out_root = Path(args.output).resolve()
    rel_dir = out_root / "releases" / args.version
    files_dir = rel_dir / "files"
    latest_dir = out_root / "latest"
    if rel_dir.exists():
        shutil.rmtree(rel_dir)
    files_dir.mkdir(parents=True, exist_ok=True)
    latest_dir.mkdir(parents=True, exist_ok=True)

    is_legacy_win_x64 = args.target == "windows-x64"
    is_windows = args.target.startswith("windows-")
    entries: list[str] = []
    if is_legacy_win_x64:
        entries.append("# SHA256\tbytes\tpath")
    else:
        entries.append("# format=2\tSHA256|symlink\tbytes\tpath\tmode|target")

    items: list[Path] = []
    for root, dirs, files in os.walk(src_root, topdown=True, followlinks=False):
        root_p = Path(root)
        # Preserve symlinked directories on macOS (.app/Contents/runtime etc.) as symlinks
        kept_dirs = []
        for d in sorted(dirs):
            dp = root_p / d
            if dp.is_symlink():
                items.append(dp)
            else:
                kept_dirs.append(d)
        dirs[:] = kept_dirs
        for f in sorted(files):
            items.append(root_p / f)

    items.sort(key=lambda p: p.relative_to(src_root).as_posix())

    for path in items:
        rel = path.relative_to(src_root).as_posix()
        if path.is_symlink():
            if is_windows:
                raise SystemExit(f"Unexpected symlink in Windows app-image: {rel}")
            link_target = os.readlink(path).replace("\\", "/")
            if os.path.isabs(link_target):
                raise SystemExit(f"Absolute symlink forbidden in CDN manifest: {rel} -> {link_target}")
            resolved = (path.parent / link_target).resolve()
            if not str(resolved).startswith(str(src_root)):
                raise SystemExit(f"Escaping symlink forbidden in CDN manifest: {rel} -> {link_target}")
            entries.append(f"symlink\t0\t{rel}\t{link_target}")
            continue

        digest = sha256_file(path)
        size = path.stat().st_size
        dst = files_dir / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, dst)

        if is_legacy_win_x64:
            entries.append(f"{digest}\t{size}\t{rel}")
        elif is_windows:
            entries.append(f"{digest}\t{size}\t{rel}\t0644")
        else:
            st_mode = path.stat().st_mode
            mode_str = "0755" if (st_mode & stat.S_IXUSR) else "0644"
            entries.append(f"{digest}\t{size}\t{rel}\t{mode_str}")

    (rel_dir / "MANIFEST").write_text("\n".join(entries) + "\n", encoding="utf-8", newline="\n")
    (latest_dir / "RELEASE").write_text(args.version + "\n", encoding="utf-8", newline="\n")
    print(f"Generated CDN manifest ({args.target} @ {args.version}): {len(entries) - 1} entries -> {out_root}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
