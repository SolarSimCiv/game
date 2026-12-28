"""Generates achievement-map.jpg matching research-overhaul/icon-map.png style:
deep space #0B0E24 background, clean sections, 10 columns of crisp square tiles with centered labels.
"""
import json
import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont


def load_font(size: int, bold: bool = False):
    candidates = [
        r"C:/Windows/Fonts/segoeuib.ttf" if bold else r"C:/Windows/Fonts/segoeui.ttf",
        r"C:/Windows/Fonts/arialbd.ttf" if bold else r"C:/Windows/Fonts/arial.ttf",
        r"C:/Windows/Fonts/calibrib.ttf" if bold else r"C:/Windows/Fonts/calibri.ttf",
    ]
    for p in candidates:
        if Path(p).exists():
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


def wrap_two_lines(draw: ImageDraw.ImageDraw, text: str, font, max_w: int):
    words = text.split()
    lines = []
    cur = ""
    for w in words:
        cand = w if not cur else f"{cur} {w}"
        bbox = draw.textbbox((0, 0), cand, font=font)
        if bbox[2] - bbox[0] <= max_w or not cur:
            cur = cand
        else:
            lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    if len(lines) > 2:
        # Fold remainder onto line 2
        lines = [lines[0], " ".join(lines[1:])]
        while draw.textbbox((0, 0), lines[1], font=font)[2] > max_w and len(lines[1]) > 4:
            lines[1] = lines[1][:-2] + "…"
    return lines


def generate_achievement_map():
    root = Path(r"e:/Projects/SolarSim")
    catalog_path = root / "SolarSimCiv-website/data/achievements-catalog.json"
    play_dir = root / "achievement-icons-export/play-512"
    out_export = root / "achievement-icons-export/achievement-map.jpg"
    out_downloads = Path(r"C:/Users/Andromeda/Downloads/achievement-map.jpg")

    data = json.loads(catalog_path.read_text(encoding="utf-8"))
    entries = data["achievements"]

    plat = [e for e in entries if e["pack"] == "platinum"]
    placeholder = [{
        "id": "secret_locked",
        "iconKey": "secret_locked",
        "title": "Secret (Locked)",
        "pack": "placeholder",
        "mode": "ALL",
        "secret": False,
        "conditional": False,
    }]
    sp = [e for e in entries if e["pack"] == "base" and e["mode"] == "SP"]
    coop = [e for e in entries if e["pack"] == "base" and e["mode"] == "COOP"]
    vs = [e for e in entries if e["pack"] == "base" and e["mode"] == "VS"]
    gw = [e for e in entries if e["pack"] == "groundwork"]
    am = [e for e in entries if e["pack"] == "antimatter"]

    sections = [
        ("Master of the Cosmos & Secret Placeholder (2)", plat + placeholder, (232, 240, 255)),
        ("Base Game — Singleplayer Co-op (25)", sp, (113, 205, 233)),
        ("Base Game — Multiplayer Co-op (20)", coop, (78, 214, 198)),
        ("Base Game — Multiplayer VS (25)", vs, (236, 118, 132)),
        ("SolarSim: Groundwork (25)", gw, (224, 158, 96)),
        ("SolarSim: Antimatter Frontier (24)", am, (198, 128, 255)),
    ]

    cols = 10
    tile = 152
    gap_x = 24
    gap_y = 26
    label_h = 54
    pad_x = 44
    pad_top = 48
    pad_bottom = 44
    title_h = 68
    sec_head_h = 52
    sec_gap = 28

    width = pad_x * 2 + cols * tile + (cols - 1) * gap_x
    total_h = pad_top + title_h + pad_bottom
    for _, items, _ in sections:
        rows = math.ceil(len(items) / cols)
        total_h += sec_head_h + rows * (tile + label_h) + (rows - 1) * gap_y + sec_gap

    bg = (11, 14, 36)
    img = Image.new("RGB", (width, total_h), bg)
    draw = ImageDraw.Draw(img)

    f_title = load_font(38, bold=True)
    f_sub = load_font(19, bold=False)
    f_sec = load_font(26, bold=True)
    f_lbl = load_font(15, bold=False)
    f_tag = load_font(12, bold=True)

    # Header
    draw.text((pad_x, pad_top - 4), "SolarSim Civ — Achievement Icon Map (120 + Secret Placeholder)", fill=(242, 246, 255), font=f_title)
    draw.text((pad_x, pad_top + 42), "Procedural square icons · Base 70 + Groundwork 25 + Antimatter Frontier 24 + Master of the Cosmos (Platinum) · 7 Secret · 6 Conditional", fill=(146, 168, 206), font=f_sub)

    y = pad_top + title_h + 18
    for heading, items, accent in sections:
        draw.text((pad_x, y + 6), heading, fill=accent, font=f_sec)
        draw.line([(pad_x, y + 40), (width - pad_x, y + 40)], fill=(accent[0] // 3, accent[1] // 3, accent[2] // 3), width=2)
        y += sec_head_h

        for idx, e in enumerate(items):
            r = idx // cols
            c = idx % cols
            x0 = pad_x + c * (tile + gap_x)
            y0 = y + r * (tile + label_h + gap_y)

            icon_path = play_dir / f"{e['iconKey']}.png"
            if icon_path.exists():
                tile_img = Image.open(icon_path).convert("RGB").resize((tile, tile), Image.Resampling.LANCZOS)
                img.paste(tile_img, (x0, y0))

            # Centered label underneath
            cx = x0 + tile // 2
            lines = wrap_two_lines(draw, e["title"], f_lbl, tile + 14)
            ly = y0 + tile + 7
            for line in lines:
                bbox = draw.textbbox((0, 0), line, font=f_lbl)
                lw = bbox[2] - bbox[0]
                draw.text((cx - lw / 2, ly), line, fill=(224, 232, 248), font=f_lbl)
                ly += 18

            tag = None
            tag_col = None
            if e.get("secret"):
                tag = "(Secret)"
                tag_col = (196, 140, 255)
            elif e.get("conditional"):
                tag = "(Conditional)"
                tag_col = (255, 198, 108)
            if tag:
                bbox = draw.textbbox((0, 0), tag, font=f_tag)
                tw = bbox[2] - bbox[0]
                draw.text((cx - tw / 2, ly), tag, fill=tag_col, font=f_tag)

        rows = math.ceil(len(items) / cols)
        y += rows * (tile + label_h) + (rows - 1) * gap_y + sec_gap

    out_export.parent.mkdir(parents=True, exist_ok=True)
    img.save(out_export, "JPEG", quality=94, subsampling=0, optimize=True)
    img.save(out_downloads, "JPEG", quality=94, subsampling=0, optimize=True)
    print(f"OK: {out_downloads} ({img.width}x{img.height}, {out_downloads.stat().st_size // 1024} KB)")


if __name__ == "__main__":
    generate_achievement_map()
