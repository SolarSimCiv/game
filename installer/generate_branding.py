"""Generate Inno Setup wizard art from the actual SolarSim Civ launcher icon.

Run from any directory with Pillow installed:
    python installer/generate_branding.py
The resulting PNGs are checked into source control and require no CI image packages.
"""
from pathlib import Path
from math import sin
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = Path(__file__).resolve().parent / "assets"
ASSETS.mkdir(parents=True, exist_ok=True)
ICON = Image.open(ASSETS / "solarsim-civ-icon-1024.png").convert("RGBA")
BLUE = (45, 192, 243)
WHITE = (241, 246, 255)
MUTED = (174, 199, 229)


def font(size: int, bold: bool = False):
    candidates = [
        Path("C:/Windows/Fonts/segoeuib.ttf" if bold else "C:/Windows/Fonts/segoeui.ttf"),
        Path("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
    ]
    for path in candidates:
        if path.exists():
            return ImageFont.truetype(str(path), size)
    return ImageFont.load_default()


def make_background(width: int, height: int) -> Image.Image:
    image = Image.new("RGB", (width, height))
    pixels = image.load()
    for y in range(height):
        fy = y / max(height - 1, 1)
        for x in range(width):
            fx = x / max(width - 1, 1)
            glow = max(0.0, 1.0 - ((fx - 0.78) ** 2 * 2.6 + (fy - 0.18) ** 2 * 1.3)) * 0.24
            pixels[x, y] = (
                int(9 + 19 * fy + 34 * glow),
                int(12 + 14 * (1 - fy) + 53 * glow),
                int(38 + 38 * fx + 67 * glow),
            )
    return image


def stars(draw: ImageDraw.ImageDraw, w: int, h: int, count: int):
    for i in range(count):
        x = (i * 193 + 73) % w
        y = (i * 311 + 43) % h
        r = 1 if i % 5 else 2
        color = (86, 158, 213) if i % 4 else (195, 224, 246)
        draw.ellipse((x-r, y-r, x+r, y+r), fill=color)


def place_icon(canvas: Image.Image, center_x: int, top: int, size: int):
    draw = ImageDraw.Draw(canvas)
    pad = int(size * 0.13)
    draw.rounded_rectangle(
        (center_x - size // 2 - pad, top - pad,
         center_x + size // 2 + pad, top + size + pad),
        radius=max(20, size // 8), fill=(20, 30, 78),
        outline=(75, 139, 190), width=max(2, size // 70))
    badge = ICON.resize((size, size), Image.Resampling.LANCZOS)
    canvas.paste(badge, (center_x - size // 2, top), badge)


def big() -> Image.Image:
    w, h = 480, 960
    image = make_background(w, h)
    d = ImageDraw.Draw(image)
    stars(d, w, h, 37)
    d.arc((28, 155, 685, 700), 193, 330, fill=(51, 110, 166), width=3)
    d.arc((-180, 85, 465, 830), 190, 290, fill=(44, 107, 165), width=2)
    place_icon(image, w // 2, 205, 236)
    d = ImageDraw.Draw(image)
    d.text((w//2, 542), "SOLARSIM", font=font(55, True), fill=WHITE, anchor="mm")
    d.text((w//2, 607), "CIV", font=font(77, True), fill=BLUE, anchor="mm")
    d.line((98, 669, 382, 669), fill=(58, 117, 178), width=2)
    d.text((w//2, 728), "BUILD YOUR UNIVERSE", font=font(26, True), fill=MUTED, anchor="mm")
    d.text((w//2, 845), "NOT A GLITCH STUDIOS", font=font(18, True), fill=(128, 168, 204), anchor="mm")
    return image


def small() -> Image.Image:
    w, h = 960, 192
    image = make_background(w, h)
    d = ImageDraw.Draw(image)
    stars(d, w, h, 24)
    place_icon(image, 107, 37, 114)
    d = ImageDraw.Draw(image)
    d.text((210, 55), "SOLARSIM CIV", font=font(54, True), fill=WHITE)
    d.text((213, 129), "NOT A GLITCH STUDIOS", font=font(23, True), fill=BLUE)
    return image


def dmg_background(scale: int = 1) -> Image.Image:
    w, h = 660 * scale, 400 * scale
    image = make_background(w, h)
    d = ImageDraw.Draw(image)
    stars(d, w, h, 42)
    d.arc((-80 * scale, 50 * scale, 350 * scale, 470 * scale), 220, 340, fill=(49, 108, 166), width=max(1, 2 * scale))
    d.arc((330 * scale, -60 * scale, 780 * scale, 370 * scale), 110, 220, fill=(52, 114, 174), width=max(1, 2 * scale))
    d.text((w // 2, 46 * scale), "SOLARSIM CIV LAUNCHER", font=font(24 * scale, True), fill=WHITE, anchor="mm")
    d.text((w // 2, 74 * scale), "Drag to Applications to install", font=font(13 * scale, False), fill=MUTED, anchor="mm")
    ax1, ax2, ay = 265 * scale, 395 * scale, 195 * scale
    d.line((ax1, ay, ax2, ay), fill=BLUE, width=max(2, 4 * scale))
    head = 12 * scale
    d.polygon([(ax2 + 6 * scale, ay), (ax2 - head, ay - head), (ax2 - head, ay + head)], fill=BLUE)
    d.rounded_rectangle((435 * scale, 128 * scale, 555 * scale, 248 * scale), radius=18 * scale,
                        outline=(75, 139, 190), width=max(1, 2 * scale))
    d.text((w // 2, h - 28 * scale), "NOT A GLITCH STUDIOS", font=font(11 * scale, True), fill=(128, 168, 204), anchor="mm")
    return image


big().save(ASSETS / "wizard-large.png", optimize=True)
small().save(ASSETS / "wizard-small.png", optimize=True)
dmg_background(1).save(ASSETS / "dmg-background.png", optimize=True)
dmg_background(2).save(ASSETS / "dmg-background@2x.png", optimize=True)
print("Wrote branded Inno Setup wizard artwork and macOS DMG backgrounds from the official game icon.")
