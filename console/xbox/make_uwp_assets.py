#!/usr/bin/env python3
"""Generates required Xbox/Windows UWP MSIX tile & splash PNG assets."""
import pathlib
import sys
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "console" / "build" / "xbox" / "stage" / "Assets"
ICON_SRC = ROOT / "installer" / "assets" / "solarsim-civ-icon-1024.png"
BG_SRC = ROOT / "launcher" / "src" / "main" / "resources" / "launcher-bio-world.png"


def fit_on_canvas(src: Image.Image, w: int, h: int, bg=(8, 12, 24, 255), pad_ratio=0.14):
    canvas = Image.new("RGBA", (w, h), bg)
    avail_w = int(w * (1.0 - pad_ratio * 2))
    avail_h = int(h * (1.0 - pad_ratio * 2))
    scale = min(avail_w / src.width, avail_h / src.height)
    nw, nh = max(1, int(src.width * scale)), max(1, int(src.height * scale))
    r = src.resize((nw, nh), Image.LANCZOS)
    canvas.alpha_composite(r, ((w - nw) // 2, (h - nh) // 2))
    return canvas


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    icon = Image.open(ICON_SRC).convert("RGBA")
    bg = Image.open(BG_SRC).convert("RGBA") if BG_SRC.is_file() else Image.new("RGBA", (1280, 720), (8, 12, 24, 255))

    fit_on_canvas(icon, 44, 44, pad_ratio=0.06).save(OUT / "Square44x44Logo.png")
    fit_on_canvas(icon, 150, 150, pad_ratio=0.10).save(OUT / "Square150x150Logo.png")
    fit_on_canvas(icon, 50, 50, pad_ratio=0.06).save(OUT / "StoreLogo.png")

    # Wide 310x150 tile
    scale = max(310 / bg.width, 150 / bg.height)
    nw, nh = int(bg.width * scale), int(bg.height * scale)
    wide = bg.resize((nw, nh), Image.LANCZOS).crop(((nw - 310) // 2, (nh - 150) // 2, (nw + 310) // 2, (nh + 150) // 2))
    wide = Image.alpha_composite(wide, Image.new("RGBA", (310, 150), (6, 10, 22, 110)))
    wi = icon.resize((96, 96), Image.LANCZOS)
    wide.alpha_composite(wi, ((310 - 96) // 2, (150 - 96) // 2))
    wide.save(OUT / "Wide310x150Logo.png")

    # Splash 620x300
    fit_on_canvas(icon, 620, 300, pad_ratio=0.16).save(OUT / "SplashScreen.png")
    print(f"Generated UWP tile assets in {OUT}")


if __name__ == "__main__":
    main()
