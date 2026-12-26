#!/usr/bin/env python3
"""
Packages the Nintendo Wii Homebrew Channel bundle:
  dist/wii/apps/solarsimciv/icon.png (128x48)
  dist/wii/apps/solarsimciv/meta.xml
  dist/wii/apps/solarsimciv/assets/... (fonts, prompts/wii, prompts/wiiu, prompts/key, trader_lines.txt, tech_icons.txt, *.ogg)
  dist/wii/SolarSimCiv-Wii-HBC.zip
"""
import pathlib
from datetime import date
import re
import shutil
import zipfile
from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parents[3]
APP_ASSETS = ROOT / "app" / "src" / "main" / "assets"
DIST_APP = ROOT / "dist" / "wii" / "apps" / "solarsimciv"
DIST_ZIP = ROOT / "dist" / "wii" / "SolarSimCiv-Wii-HBC.zip"
ICON_SRC = ROOT / "installer" / "assets" / "solarsim-civ-icon-1024.png"
BANNER_BG = ROOT / "launcher" / "src" / "main" / "resources" / "launcher-bio-world.png"


def read_version():
    txt = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    m = re.search(r'versionName\s*=\s*"([^"]+)"', txt)
    return m.group(1) if m else "0.8.8c8.5"


def read_proto():
    txt = (ROOT / "app/src/main/java/net/notaglitch/SolarSim/Net.java").read_text(encoding="utf-8")
    return re.search(r"int PROTO = (\d+)", txt).group(1)


def make_icon(out_path: pathlib.Path):
    w, h = 128, 48
    if BANNER_BG.is_file():
        bg = Image.open(BANNER_BG).convert("RGBA")
        # Crop center horizontal band for crisp widescreen HBC icon
        scale = max(w / bg.width, h / bg.height)
        nw, nh = int(bg.width * scale), int(bg.height * scale)
        bg = bg.resize((nw, nh), Image.LANCZOS)
        left, top = (nw - w) // 2, (nh - h) // 2
        canvas = bg.crop((left, top, left + w, top + h))
    else:
        canvas = Image.new("RGBA", (w, h), (12, 16, 30, 255))

    overlay = Image.new("RGBA", (w, h), (8, 12, 24, 145))
    canvas = Image.alpha_composite(canvas, overlay)

    if ICON_SRC.is_file():
        logo = Image.open(ICON_SRC).convert("RGBA").resize((40, 40), Image.LANCZOS)
        canvas.alpha_composite(logo, (5, 4))

    draw = ImageDraw.Draw(canvas)
    try:
        f_title = ImageFont.truetype(str(APP_ASSETS / "fonts" / "SSTTypwBd.TTF"), 13)
        f_sub = ImageFont.truetype(str(APP_ASSETS / "fonts" / "SSTTypwRg.TTF"), 8)
    except Exception:
        f_title = ImageFont.load_default()
        f_sub = ImageFont.load_default()

    draw.text((49, 10), "SolarSimCiv", font=f_title, fill=(240, 248, 255, 255))
    draw.text((50, 27), "WII HOMEBREW", font=f_sub, fill=(92, 225, 230, 255))
    canvas.save(out_path, "PNG")


def copy_assets():
    dst = DIST_APP / "assets"
    if dst.exists():
        shutil.rmtree(dst)
    dst.mkdir(parents=True, exist_ok=True)
    for rel in ["fonts", "prompts/wii", "prompts/wiiu", "prompts/key"]:
        s = APP_ASSETS / rel
        if s.is_dir():
            shutil.copytree(s, dst / rel, dirs_exist_ok=True)
    for name in ["trader_lines.txt", "tech_icons.txt"]:
        s = APP_ASSETS / name
        if s.is_file():
            shutil.copy2(s, dst / name)
    for ogg in APP_ASSETS.glob("*.ogg"):
        shutil.copy2(ogg, dst / ogg.name)


def write_meta(ver: str):
    xml = f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<app version="1">
  <name>SolarSimCiv</name>
  <coder>Not a Glitch Studios</coder>
  <version>{ver}</version>
  <release_date>{date.today():%Y%m%d}000000</release_date>
  <short_description>Solar system civilization sim</short_description>
  <long_description>SolarSimCiv ({ver}) ported to Nintendo Wii via TeaVM C + libogc GX.

Controls:
- Classic Controller / Pro (recommended)
- Wii Remote pointer (A=click, +/-=zoom, B=back), with or without a Nunchuk (stick=look around, Z/C=zoom)
- GameCube Controller

Online features:
- Account linking: accounts.notaglitch.net/link
- Benchmark uploads generate a short link for your phone
- LAN and Relay cross-play (protocol {read_proto()})</long_description>
  <no_ios_reload/>
</app>
"""
    (DIST_APP / "meta.xml").write_text(xml, encoding="utf-8")


def build_zip():
    if DIST_ZIP.exists():
        DIST_ZIP.unlink()
    with zipfile.ZipFile(DIST_ZIP, "w", zipfile.ZIP_DEFLATED) as zf:
        for f in sorted(DIST_APP.rglob("*")):
            if f.is_file():
                rel = f.relative_to(ROOT / "dist" / "wii")
                zf.write(f, rel.as_posix())


def main():
    DIST_APP.mkdir(parents=True, exist_ok=True)
    ver = read_version()
    make_icon(DIST_APP / "icon.png")
    copy_assets()
    write_meta(ver)
    build_zip()
    print(f"Packaged Wii HBC bundle: {DIST_ZIP} ({DIST_ZIP.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
