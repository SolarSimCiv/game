#!/usr/bin/env python3
"""Draws the SolarSim Civ icon (installer/assets/solarsim-civ-icon-1024.png) at Apple's sizes, from its circles.
iPhone and iPad take one square. Apple TV takes three layers, which move apart as the icon tilts, and a banner for the
top shelf. Writes ios.xcassets and tvos.xcassets beside this file; build-apple.sh compiles them.  Needs numpy and Pillow."""
import json
import pathlib
import shutil

import numpy as np
from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
SKY, RING, PLANET = (10, 12, 40), (90, 110, 170), (70, 140, 255)
SUN = [(0.0, (255, 230, 120)), (0.55, (255, 190, 59)), (1.0, (255, 160, 32))]
INFO = {"author": "xcode", "version": 1}


def layer(w, h, size, parts, back):
    """size: how many pixels the 1024 of the original icon become"""
    s = size / 1024
    y, x = np.mgrid[0:h, 0:w].astype(np.float64)
    x, y = (x + 0.5 - w / 2) / s, (y + 0.5 - h / 2) / s
    rgb = np.zeros((h, w, 3)) + (SKY if back else (0, 0, 0))
    a = np.zeros((h, w)) + (1.0 if back else 0.0)

    def put(distance, color):  # distance in the original's units, below 0 inside
        nonlocal rgb, a
        k = np.clip(0.5 - distance * s, 0, 1)
        out = k + a * (1 - k)
        rgb = np.where(out[..., None] > 0, (color * k[..., None] + rgb * (a * (1 - k))[..., None]) / np.maximum(out, 1e-9)[..., None], 0)
        a = out

    if "ring" in parts:
        put(np.abs(np.hypot(x, y) - 331.5) - 16, np.array(RING, float))
    if "sun" in parts:
        r = np.hypot(x, y)
        put(r - 160, np.stack([np.interp(r / 160, [p for p, _ in SUN], [c[i] for _, c in SUN]) for i in range(3)], -1))
    if "planet" in parts:
        put(np.hypot(x - 234.5, y + 234.5) - 61.3, np.array(PLANET, float))
    img = np.dstack([rgb, a * 255]).round().astype(np.uint8)
    return Image.fromarray(img if not back else img[..., :3])


def folder(path, contents):
    path.mkdir(parents=True)
    (path / "Contents.json").write_text(json.dumps({**contents, "info": INFO}, indent=2) + "\n", newline="\n")
    return path


def images(path, idiom, w, h, scales, size, parts, back):
    entries = []
    for k in scales:
        name = f"{path.stem.lower()}@{k}x.png"
        entries.append({"idiom": idiom, "scale": f"{k}x", "filename": name})
    folder(path, {"images": entries})
    for k, e in zip(scales, entries):
        layer(w * k, h * k, size * k, parts, back).save(path / e["filename"], optimize=True)


def stack(path, w, h, scales):
    folder(path, {"layers": [{"filename": f"{n}.imagestacklayer"} for n in ("Front", "Middle", "Back")]})
    for name, parts, back in (("Front", ("sun", "planet"), False), ("Middle", ("ring",), False), ("Back", (), True)):
        folder(path / f"{name}.imagestacklayer", {})
        images(path / f"{name}.imagestacklayer" / "Content.imageset", "tv", w, h, scales, h * 1.12, parts, back)


def main():
    for p in ("ios.xcassets", "tvos.xcassets"):
        shutil.rmtree(HERE / p, ignore_errors=True)
    ios = folder(folder(HERE / "ios.xcassets", {}) / "AppIcon.appiconset",
                 {"images": [{"idiom": "universal", "platform": "ios", "size": "1024x1024", "filename": "icon.png"}]})
    layer(1024, 1024, 1024, ("ring", "sun", "planet"), True).save(ios / "icon.png", optimize=True)
    brand = folder(folder(HERE / "tvos.xcassets", {}) / "Brand.brandassets", {"assets": [
        {"idiom": "tv", "role": "primary-app-icon", "size": "1280x768", "filename": "App Icon - App Store.imagestack"},
        {"idiom": "tv", "role": "primary-app-icon", "size": "400x240", "filename": "App Icon.imagestack"},
        {"idiom": "tv", "role": "top-shelf-image-wide", "size": "2320x720", "filename": "Top Shelf Image Wide.imageset"},
        {"idiom": "tv", "role": "top-shelf-image", "size": "1920x720", "filename": "Top Shelf Image.imageset"}]})
    stack(brand / "App Icon - App Store.imagestack", 1280, 768, (1,))
    stack(brand / "App Icon.imagestack", 400, 240, (1, 2))
    everything = ("ring", "sun", "planet")
    images(brand / "Top Shelf Image Wide.imageset", "tv", 2320, 720, (1, 2), 800, everything, True)
    images(brand / "Top Shelf Image.imageset", "tv", 1920, 720, (1, 2), 800, everything, True)


if __name__ == "__main__":
    main()
