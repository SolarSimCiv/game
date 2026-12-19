#!/usr/bin/env python3
"""
Generates PlayStation Vita LiveArea 8-bit indexed PNG assets required by SceShell:
  icon0.png   128x128 (app bubble)
  pic0.png    960x544 (launch splash)
  bg.png      840x500 (LiveArea background)
  startup.png 280x158 (START gate button image)
"""
import pathlib
import sys
from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parents[3]
OUT_DIR = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "console" / "build" / "vita" / "livearea"
ICON_SRC = ROOT / "installer" / "assets" / "solarsim-civ-icon-1024.png"
BG_SRC = ROOT / "launcher" / "src" / "main" / "resources" / "launcher-bio-world.png"
FONT_BD = ROOT / "app" / "src" / "main" / "assets" / "fonts" / "SSTTypwBd.TTF"
FONT_RG = ROOT / "app" / "src" / "main" / "assets" / "fonts" / "SSTTypwRg.TTF"


def cover(img: Image.Image, w: int, h: int) -> Image.Image:
    scale = max(w / img.width, h / img.height)
    nw, nh = int(round(img.width * scale)), int(round(img.height * scale))
    r = img.resize((nw, nh), Image.LANCZOS)
    x, y = (nw - w) // 2, (nh - h) // 2
    return r.crop((x, y, x + w, y + h))


def save_vita_png(img: Image.Image, path: pathlib.Path, keep_alpha: bool = False):
    if keep_alpha:
        q = img.convert("RGBA").quantize(colors=256, method=Image.FASTOCTREE, dither=Image.NONE)
    else:
        q = img.convert("RGB").quantize(colors=256, method=Image.MEDIANCUT, dither=Image.FLOYDSTEINBERG)
    q.save(path, "PNG", optimize=True)


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    logo = Image.open(ICON_SRC).convert("RGBA")
    bg_raw = Image.open(BG_SRC).convert("RGBA") if BG_SRC.is_file() else Image.new("RGBA", (960, 544), (10, 14, 28, 255))

    # icon0.png (128x128)
    icon0 = logo.resize((128, 128), Image.LANCZOS)
    save_vita_png(icon0, OUT_DIR / "icon0.png", keep_alpha=False)

    # bg.png (840x500)
    bg = cover(bg_raw, 840, 500)
    bg = Image.alpha_composite(bg, Image.new("RGBA", (840, 500), (6, 10, 22, 95)))
    save_vita_png(bg, OUT_DIR / "bg.png", keep_alpha=False)

    # pic0.png (960x544)
    pic0 = cover(bg_raw, 960, 544)
    pic0 = Image.alpha_composite(pic0, Image.new("RGBA", (960, 544), (6, 10, 22, 130)))
    center_logo = logo.resize((190, 190), Image.LANCZOS)
    pic0.alpha_composite(center_logo, ((960 - 190) // 2, 130))
    d = ImageDraw.Draw(pic0)
    try:
        fb = ImageFont.truetype(str(FONT_BD), 44)
        fr = ImageFont.truetype(str(FONT_RG), 20)
    except Exception:
        fb = fr = ImageFont.load_default()
    title = "SolarSimCiv"
    tb = d.textbbox((0, 0), title, font=fb)
    d.text(((960 - (tb[2] - tb[0])) // 2, 340), title, font=fb, fill=(240, 248, 255, 255))
    sub = "PLAYSTATION VITA EDITION"
    sb = d.textbbox((0, 0), sub, font=fr)
    d.text(((960 - (sb[2] - sb[0])) // 2, 398), sub, font=fr, fill=(92, 225, 230, 255))
    save_vita_png(pic0, OUT_DIR / "pic0.png", keep_alpha=False)

    # startup.png (280x158)
    startup = Image.new("RGBA", (280, 158), (12, 18, 34, 255))
    sd = ImageDraw.Draw(startup)
    sd.rounded_rectangle([3, 3, 276, 154], radius=16, outline=(92, 225, 230, 255), width=3, fill=(14, 22, 42, 255))
    sl = logo.resize((72, 72), Image.LANCZOS)
    startup.alpha_composite(sl, (18, 43))
    try:
        fs1 = ImageFont.truetype(str(FONT_BD), 25)
        fs2 = ImageFont.truetype(str(FONT_RG), 14)
    except Exception:
        fs1 = fs2 = ImageFont.load_default()
    sd.text((100, 48), "SolarSimCiv", font=fs1, fill=(244, 248, 255, 255))
    sd.text((101, 82), "Tap to Launch", font=fs2, fill=(92, 225, 230, 255))
    save_vita_png(startup, OUT_DIR / "startup.png", keep_alpha=False)

    print(f"Generated Vita LiveArea assets in {OUT_DIR}")


if __name__ == "__main__":
    main()
