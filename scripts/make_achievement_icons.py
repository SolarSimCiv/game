"""Draws the icon of every SolarSim Civ achievement as pure math shapes (matching make_tech_icons.py,
BodyRenderer.java planets/rings, and CivView.java ships/crafts).

Generates:
  - SolarSimCiv/app/src/main/assets/achievement_icons.txt
  - SolarSimCiv-windows/app/src/main/assets/achievement_icons.txt
  - SolarSimCiv-website/images/achievements/<icon_key>.png  (128x128, all 121 icons)
  - SolarSimCiv-website/data/achievements-catalog.json      (120 entries)
  - achievement-icons-export/play-512/<icon_key>.png        (512x512, all 121 icons)
  - achievement-icons-export/steam-256/<icon_key>.png       (256x256, all 121 icons)
  - achievement-icons-export/steam-256/<icon_key>_locked.png (256x256 grayscale locked)

Run from anywhere:
    python e:/Projects/SolarSim/SolarSimCiv-windows/scripts/make_achievement_icons.py
"""
import json
import math
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageEnhance, ImageOps

SCRIPT_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(SCRIPT_DIR))

import make_tech_icons as mt
from make_tech_icons import (
    BIO, BLUE, CRAFT, CYAN, DARK, FIRE, GOLD, INK, INDUSTRY, LEAF, MAG, NIGHT,
    ORBITER, PINK, RED, RESEARCH, ROCK, SEA, SKIN, SOIL, STATION, STEEL, SUN,
    TAU, WHITE, Icon, around, arrow, badge, box, chevron, cos, dart, dish, ell,
    fan, flame, gear, globe, hexa, laurel, mix, moon, outline, pi, plume, ring,
    rock, rocket, satellite, sin, spread, sqrt, star, sun, swing, turned, waves,
)

# Extra palette colors tuned for achievement categories & add-ons
PLAT_CORE = (232, 240, 255)
PLAT_GLOW = (152, 200, 255)
PLAT_GOLD = (255, 224, 130)
AM_PURPLE = (182, 92, 255)
AM_CORE = (235, 195, 255)
AM_CYAN = (82, 242, 255)
AM_DARK = (38, 16, 68)
GW_BRONZE = (212, 138, 76)
GW_COPPER = (224, 118, 74)
GW_STONE = (154, 148, 140)
GW_IRON = (140, 152, 174)
GW_SAND = (228, 192, 122)
GW_CLAY = (168, 108, 74)
VS_CRIMSON = (236, 92, 108)
COOP_TEAL = (78, 214, 198)
SP_SKY = (113, 205, 233)
SECRET_SLATE = (104, 114, 142)

# Edge ring colors per category
EDGE_PLATINUM = PLAT_CORE
EDGE_SP = SP_SKY
EDGE_COOP = COOP_TEAL
EDGE_VS = VS_CRIMSON
EDGE_GW = GW_BRONZE
EDGE_AM = AM_PURPLE


def icon_key_for(ach_id: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", ach_id.lower()).strip("_")


# ---------------------------------------------------------------- reusable achievement motifs

def space_bg(f, seed=1, glow_col=None, glow_r=0.82, glow_alpha=0.22):
    """Subtle starfield and optional nebula glow inside the badge."""
    if glow_col:
        f.glow(0, 0, glow_r, glow_col, 2.0, glow_alpha)
    for i in range(10):
        a = seed * 1.7 + i * 2.39996
        r = 0.28 + 0.56 * ((i * 37 + seed * 13) % 100) / 100.0
        sr = 0.014 if i % 3 else 0.024
        col = WHITE if i % 2 == 0 else mix(STEEL, CYAN, (i % 5) / 4.0)
        f.disc(r * cos(a), r * sin(a), sr, col, 0.72 if i % 2 else 0.45)


def planet_body(f, cx=0.0, cy=0.0, r=0.42, base=SEA, band=None, land=None, atmo=CYAN, tilt=-22, ringed=False, ring_col=GOLD):
    """Planet inspired by BodyRenderer.java with atmospheric glow, surface bands/continents, and tilted ring."""
    g = f.at(cx, cy, r)
    if atmo:
        g.glow(0, 0, 1.38, atmo, 2.2, 0.36)
    if ringed:
        g.loop(0, 0, 1.65, 0.42, 0.16, mix(ring_col, INK, 0.35), tilt, pi, TAU)
        g.loop(0, 0, 1.44, 0.36, 0.08, ring_col, tilt, pi, TAU)
    g.disc(0, 0, 1.0, base)
    if band:
        g.oval(0, -0.35, 0.88, 0.16, band, tilt, 0.55)
        g.oval(0, 0.05, 0.94, 0.2, mix(band, WHITE, 0.2), tilt, 0.48)
        g.oval(0, 0.4, 0.8, 0.14, mix(band, INK, 0.25), tilt, 0.5)
    if land:
        g.polygon(ell(-0.32, -0.24, 0.36, 0.25, 0.4, n=20), land)
        g.polygon(ell(0.32, 0.22, 0.32, 0.34, 0.3, n=20), land)
        g.polygon(ell(-0.28, 0.5, 0.18, 0.12, 0.2, n=16), land)
    # Soft terminator shadow
    g.oval(0.45, 0.22, 0.72, 0.86, INK, -15, 0.28)
    # Specular crescent rim
    if atmo:
        g.arc(0, 0, 1.0, 0.08, mix(atmo, WHITE, 0.4), 195, 295, 0.7)
    if ringed:
        g.loop(0, 0, 1.65, 0.42, 0.16, ring_col, tilt, 0, pi)
        g.loop(0, 0, 1.44, 0.36, 0.08, mix(ring_col, WHITE, 0.35), tilt, 0, pi)


def starship(f, cx=0.0, cy=0.0, s=0.45, turn=-30, hull=STEEL, stripe=CRAFT, flame_col=FIRE):
    """Colony starship inspired by CivView.drawCraft(K_STARSHIP)."""
    g = f.at(cx, cy, s, turn)
    # Engine plume
    g.polygon([(-0.56, -0.14), (-1.05, 0), (-0.56, 0.14)], flame_col, 0.85)
    g.polygon([(-0.56, -0.07), (-0.84, 0), (-0.56, 0.07)], SUN, 0.95)
    # Engine bell
    g.polygon([(-0.35, -0.12), (-0.56, -0.19), (-0.56, 0.19), (-0.35, 0.12)], DARK)
    # Radiator fins
    g.polygon([(-0.18, -0.12), (-0.46, -0.5), (-0.34, -0.5), (-0.06, -0.12)], mix(DARK, BLUE, 0.3))
    g.polygon([(-0.18, 0.12), (-0.46, 0.5), (-0.34, 0.5), (-0.06, 0.12)], mix(DARK, BLUE, 0.3))
    g.line(-0.22, -0.22, -0.38, -0.44, 0.04, FIRE)
    g.line(-0.22, 0.22, -0.38, 0.44, 0.04, FIRE)
    # Spine
    g.box(-0.36, -0.13, 0.58, 0.13, hull)
    g.box(-0.3, -0.05, 0.54, 0.05, stripe)
    # Habitat pods
    for px in (-0.1, 0.12, 0.34):
        g.box(px - 0.07, -0.26, px + 0.07, -0.13, WHITE)
        g.box(px - 0.07, 0.13, px + 0.07, 0.26, WHITE)
        g.disc(px, -0.195, 0.028, SUN)
        g.disc(px, 0.195, 0.028, SUN)
    # Bridge nose
    g.polygon([(0.56, -0.13), (0.86, 0), (0.56, 0.13)], WHITE)
    g.disc(0.62, 0, 0.05, CYAN)


def warship(f, cx=0.0, cy=0.0, s=0.42, turn=-25, hull=STEEL, stripe=VS_CRIMSON, drive=CYAN):
    """Sleek triangular warship inspired by CivView.drawShip."""
    g = f.at(cx, cy, s, turn)
    g.polygon([(-0.55, -0.12), (-1.02, 0), (-0.55, 0.12)], drive, 0.78)
    g.polygon([(-0.55, -0.06), (-0.82, 0), (-0.55, 0.06)], WHITE, 0.9)
    g.polygon([(0.95, 0), (0.15, -0.26), (-0.55, -0.44), (-0.42, 0), (-0.55, 0.44), (0.15, 0.26)], hull)
    g.polygon([(0.82, 0), (0.12, -0.12), (-0.36, -0.12), (-0.36, 0.12), (0.12, 0.12)], mix(hull, DARK, 0.25))
    g.box(-0.38, -0.06, 0.62, 0.06, stripe)
    g.disc(0.18, 0, 0.07, WHITE)


def station_icon(f, cx=0.0, cy=0.0, s=0.42, col=STATION):
    g = f.at(cx, cy, s)
    g.ring(0.72, 0.14, col)
    for a in (0, 90, 180, 270):
        t = math.radians(a)
        g.line(0, 0, 0.72 * cos(t), 0.72 * sin(t), 0.08, STEEL)
    g.disc(0, 0, 0.24, WHITE)
    g.disc(0, 0, 0.12, CYAN)


def dyson_icon(f, cx=0.0, cy=0.0, s=0.52, star_col=SUN, ring_col=GOLD):
    g = f.at(cx, cy, s)
    g.glow(0, 0, 0.95, star_col, 1.8, 0.45)
    g.loop(0, 0, 0.92, 0.34, 0.1, ring_col, 24)
    g.loop(0, 0, 0.92, 0.34, 0.1, mix(ring_col, CYAN, 0.35), -38)
    g.disc(0, 0, 0.36, star_col)
    g.disc(0, 0, 0.2, WHITE)
    for i in range(6):
        t = TAU * i / 6
        g.box(0.58 * cos(t) - 0.06, 0.58 * sin(t) - 0.04, 0.58 * cos(t) + 0.06, 0.58 * sin(t) + 0.04, BLUE)


def gate_icon(f, cx=0.0, cy=0.0, s=0.54, col=GOLD, core=CYAN):
    g = f.at(cx, cy, s)
    g.glow(0, 0, 1.1, core, 1.9, 0.45)
    g.ring(0.78, 0.14, col)
    for i in range(8):
        t = TAU * i / 8
        g.disc(0.78 * cos(t), 0.78 * sin(t), 0.08, WHITE if i % 2 == 0 else col)
    g.ring(0.52, 0.06, mix(core, WHITE, 0.4))
    g.disc(0, 0, 0.34, core, 0.85)
    g.put(star, 0, 0, 0.28, 0, WHITE, 4, 0.24)


def antimatter_ring(f, cx=0.0, cy=0.0, s=0.55, col=AM_PURPLE, core=AM_CYAN):
    g = f.at(cx, cy, s)
    g.glow(0, 0, 1.05, col, 1.9, 0.48)
    g.ring(0.78, 0.14, mix(col, STEEL, 0.3))
    for i in range(6):
        t = TAU * i / 6
        g.at(0.78 * cos(t), 0.78 * sin(t), 0.16, math.degrees(t) + 90).box(-0.7, -0.5, 0.7, 0.5, col)
    g.loop(0, 0, 0.54, 0.22, 0.06, core, 35)
    g.loop(0, 0, 0.54, 0.22, 0.06, AM_CORE, -35)
    g.disc(0, 0, 0.18, WHITE)


def crystal_icon(f, cx=0.0, cy=0.0, s=0.45, c=AM_CYAN):
    g = f.at(cx, cy, s)
    g.glow(0, 0, 1.0, c, 2.0, 0.42)
    g.polygon([(0, -0.95), (0.48, -0.2), (0.34, 0.82), (0, 0.96), (-0.34, 0.82), (-0.48, -0.2)], c)
    g.polygon([(0, -0.95), (0.16, -0.15), (0.04, 0.95), (-0.28, 0.72), (-0.44, -0.2)], mix(c, WHITE, 0.42))
    g.polygon([(0, -0.95), (0.48, -0.2), (0.16, -0.15)], mix(c, INK, 0.25))
    g.line(-0.18, -0.45, -0.12, 0.45, 0.05, WHITE, 0.75)


def pyramid_icon(f, cx=0.0, cy=0.08, s=0.52, col=GW_SAND, shade=GW_CLAY):
    g = f.at(cx, cy, s)
    g.polygon([(-0.92, 0.55), (0.0, -0.78), (0.3, 0.55)], col)
    g.polygon([(0.0, -0.78), (0.92, 0.55), (0.3, 0.55)], shade)
    for k in (0.15, -0.15, -0.45):
        g.line(-0.92 + (0.55 - k) * 0.69, k, 0.92 - (0.55 - k) * 0.69, k, 0.03, mix(INK, shade, 0.4), 0.5)
    g.polygon([(-0.18, -0.52), (0.0, -0.78), (0.059, -0.52)], GOLD)
    g.polygon([(0.0, -0.78), (0.18, -0.52), (0.059, -0.52)], mix(GOLD, shade, 0.35))


def shield_icon(f, cx=0.0, cy=0.0, s=0.5, fill=BLUE, edge=WHITE):
    g = f.at(cx, cy, s)
    pts = [(0, -0.9), (0.72, -0.6), (0.64, 0.16), (0, 0.92), (-0.64, 0.16), (-0.72, -0.6)]
    g.polygon(pts, edge)
    g.polygon([(x * 0.84, y * 0.84) for x, y in pts], fill)
    g.polygon([(-0.54, -0.5), (0, -0.74), (0, 0.76), (-0.5, 0.14)], mix(fill, WHITE, 0.18))


def laurel_wide(f, c=GOLD, n=6, r=0.76):
    for s in (-1, 1):
        for i in range(n):
            a = 95 + s * (18 + 20 * i)
            t = math.radians(a)
            f.put(mt.leaf, r * cos(t), r * sin(t), 0.16, a + s * 62, c, False)


def person_icon(f, cx=0.0, cy=0.0, s=0.22, col=WHITE):
    g = f.at(cx, cy, s)
    g.disc(0, -0.42, 0.34, col)
    g.polygon([(-0.62, 0.75), (-0.48, 0.05), (0.48, 0.05), (0.62, 0.75)], col)


def lock_emblem(f, cx=0.0, cy=0.05, s=0.42, body=SECRET_SLATE):
    g = f.at(cx, cy, s)
    g.arc(0, -0.25, 0.38, 0.18, mix(body, WHITE, 0.35), 180, 360)
    g.line(-0.38, -0.25, -0.38, 0.05, 0.18, mix(body, WHITE, 0.35))
    g.line(0.38, -0.25, 0.38, 0.05, 0.18, mix(body, WHITE, 0.35))
    g.box(-0.58, 0.0, 0.58, 0.78, body)
    g.box(-0.52, 0.06, 0.52, 0.72, mix(body, INK, 0.35))
    g.disc(0, 0.32, 0.14, WHITE)
    g.polygon([(-0.07, 0.36), (0.07, 0.36), (0.11, 0.6), (-0.11, 0.6)], WHITE)


def olive_branch(f, cx=0.0, cy=0.0, s=0.45, turn=-25, col=BIO):
    g = f.at(cx, cy, s, turn)
    g.curve([(-0.7, 0.4), (-0.1, 0.0), (0.7, -0.4)], 0.09, mix(col, SOIL, 0.35))
    for t, side in ((-0.45, -1), (-0.18, 1), (0.08, -1), (0.35, 1), (0.58, -1)):
        g.put(mt.leaf, t, -t * 0.55 + side * 0.16, 0.24, side * 42 - 22, col, False)


def swords_crossed(f, cx=0.0, cy=0.0, s=0.46, col=STEEL, hilt=GOLD):
    for sgn in (-1, 1):
        g = f.at(cx, cy, s, sgn * 45)
        g.polygon([(0, -0.95), (0.12, -0.68), (0.1, 0.38), (-0.1, 0.38), (-0.12, -0.68)], col)
        g.box(-0.32, 0.34, 0.32, 0.46, hilt)
        g.box(-0.07, 0.46, 0.07, 0.8, SOIL)
        g.disc(0, 0.84, 0.09, hilt)


def crown_icon(f, cx=0.0, cy=0.0, s=0.46, col=GOLD):
    g = f.at(cx, cy, s)
    g.polygon([(-0.82, 0.55), (-0.9, -0.35), (-0.36, 0.12), (0, -0.58), (0.36, 0.12), (0.9, -0.35), (0.82, 0.55)], col)
    g.box(-0.82, 0.42, 0.82, 0.58, mix(col, FIRE, 0.35))
    for x, y in ((-0.9, -0.35), (0, -0.58), (0.9, -0.35)):
        g.disc(x, y, 0.11, WHITE)


def spiral_galaxy(f, cx=0.0, cy=0.0, s=0.72, c1=PLAT_GLOW, c2=AM_PURPLE, core=PLAT_GOLD):
    g = f.at(cx, cy, s)
    g.glow(0, 0, 1.0, c1, 1.8, 0.38)
    for arm in range(3):
        base_a = arm * TAU / 3
        pts = []
        for i in range(28):
            u = i / 27.0
            r = 0.08 + 0.82 * u
            a = base_a + u * 2.55
            pts.append((r * cos(a), r * sin(a) * 0.62))
        col = c1 if arm != 2 else mix(c1, c2, 0.48)
        g.curve(turned(pts, -0.32), 0.12, col, 0.68)
        g.curve(turned(pts[:20], -0.32), 0.05, WHITE, 0.72)
    g.glow(0, 0, 0.48, core, 1.5, 0.62)
    g.disc(0, 0, 0.18, WHITE)


def handshake_icon(f, cx=0.0, cy=0.0, s=0.45, c1=COOP_TEAL, c2=GOLD):
    g = f.at(cx, cy, s)
    g.line(-0.88, -0.05, -0.18, -0.05, 0.28, c1)
    g.line(0.88, -0.05, 0.18, -0.05, 0.28, c2)
    g.oval(0, 0.0, 0.32, 0.24, SKIN, 0)
    g.line(-0.18, -0.1, 0.18, 0.12, 0.08, mix(SKIN, SOIL, 0.45))
    g.line(-0.12, 0.12, 0.18, -0.08, 0.08, mix(SKIN, SOIL, 0.45))


def scroll_icon(f, cx=0.0, cy=0.0, s=0.46, col=GW_SAND):
    g = f.at(cx, cy, s)
    g.box(-0.52, -0.58, 0.52, 0.58, col)
    g.box(-0.62, -0.68, 0.62, -0.48, mix(col, SOIL, 0.35))
    g.box(-0.62, 0.48, 0.62, 0.68, mix(col, SOIL, 0.35))
    for yy in (-0.28, -0.06, 0.16, 0.34):
        g.line(-0.34, yy, 0.34, yy, 0.06, mix(SOIL, INK, 0.45))


def coins_icon(f, cx=0.0, cy=0.0, s=0.45, col=GOLD):
    g = f.at(cx, cy, s)
    for dx, dy in ((-0.26, 0.12), (0.22, 0.2), (0.0, -0.22)):
        g.disc(dx, dy, 0.34, mix(col, FIRE, 0.25))
        g.disc(dx, dy, 0.26, col)
        g.arc(dx, dy, 0.2, 0.05, WHITE, 200, 320, 0.65)


def tower_icon(f, cx=0.0, cy=0.0, s=0.48, col=STEEL, accent=CYAN):
    g = f.at(cx, cy, s)
    g.box(-0.6, 0.2, -0.25, 0.72, mix(col, DARK, 0.2))
    g.box(-0.2, -0.65, 0.22, 0.72, col)
    g.box(0.28, -0.15, 0.6, 0.72, mix(col, DARK, 0.3))
    g.polygon([(-0.18, -0.65), (0, -0.88), (0.2, -0.65)], accent)
    for yy in (-0.42, -0.18, 0.06, 0.3, 0.52):
        g.disc(-0.04, yy, 0.045, SUN)
        g.disc(0.08, yy, 0.045, SUN)


def hex_tool(f, cx=0.0, cy=0.0, s=0.46, col=GW_BRONZE):
    """Pre-space anvil/ingot/tool emblem."""
    g = f.at(cx, cy, s)
    g.polygon([(-0.82, 0.58), (-0.52, 0.25), (0.52, 0.25), (0.82, 0.58)], mix(col, DARK, 0.35))
    g.polygon([(-0.48, 0.25), (-0.3, -0.05), (0.3, -0.05), (0.48, 0.25)], col)
    g.polygon([(-0.78, -0.05), (0.78, -0.05), (0.58, -0.32), (-0.65, -0.32)], mix(col, WHITE, 0.25))


def eye_signal(f, cx=0.0, cy=0.0, s=0.5, col=AM_CYAN):
    """Listening eye / signal emblem for Null Signal & reconnaissance."""
    g = f.at(cx, cy, s)
    g.glow(0, 0, 1.0, col, 2.0, 0.36)
    top = [(x, -0.48 * (1 - x * x)) for x in spread(-0.92, 0.92, 20)]
    bot = [(x, 0.48 * (1 - x * x)) for x in spread(0.92, -0.92, 20)]
    g.polygon(top + bot, mix(col, INK, 0.65))
    g.curve(top + bot[:1], 0.09, col)
    g.disc(0, 0, 0.28, col)
    g.disc(0, 0, 0.14, INK)
    g.disc(-0.07, -0.08, 0.055, WHITE)


def camp_tent(f, cx=0.0, cy=0.1, s=0.48, col=GW_STONE, door=FIRE):
    g = f.at(cx, cy, s)
    g.polygon([(-0.8, 0.55), (0, -0.68), (0.8, 0.55)], col)
    g.polygon([(-0.22, 0.55), (0, 0.05), (0.22, 0.55)], INK)
    flame(g, 0.56, 0.56, 0.44, 0.16, FIRE, SUN)
    g.line(-0.18, -0.88, 0.18, -0.45, 0.06, SOIL)
    g.line(0.18, -0.88, -0.18, -0.45, 0.06, SOIL)


def orbit_dots(f, n=3, r=0.62, dot_r=0.11, col=CYAN, turn=0):
    f.arc(0, 0, r, 0.035, mix(col, DARK, 0.4))
    for i in range(n):
        t = math.radians(turn + 360 * i / n)
        f.disc(r * cos(t), r * sin(t), dot_r, col)


def count_badge(f, num_text_dots, cx=0.48, cy=0.48, col=GOLD):
    """Small circular badge with 1..3 pips representing count/tier (pure shapes, zero fonts)."""
    f.disc(cx, cy, 0.24, INK).arc(cx, cy, 0.24, 0.055, col)
    if num_text_dots == 1:
        f.disc(cx, cy, 0.08, col)
    elif num_text_dots == 2:
        f.disc(cx - 0.08, cy, 0.06, col).disc(cx + 0.08, cy, 0.06, col)
    else:
        for i in range(min(num_text_dots, 4)):
            a = -pi / 2 + i * TAU / min(num_text_dots, 4)
            f.disc(cx + 0.1 * cos(a), cy + 0.1 * sin(a), 0.048, col)


# ---------------------------------------------------------------- catalog definition (120 + 1 secret_locked)

CATALOG = []
ICON_BUILDERS = {}


def ach(ach_id, title, desc, pack, mode, secret=False, conditional=False, progress_target=1, draw=None):
    key = icon_key_for(ach_id)
    assert key not in ICON_BUILDERS, f"Duplicate icon key: {key}"
    CATALOG.append({
        "id": ach_id,
        "iconKey": key,
        "title": title,
        "description": desc,
        "pack": pack,           # "platinum" | "base" | "groundwork" | "antimatter"
        "mode": mode,           # "ALL" | "SP" | "COOP" | "VS"
        "secret": bool(secret),
        "conditional": bool(conditional),
        "progressTarget": int(progress_target),
    })
    ICON_BUILDERS[key] = draw


def square_badge():
    return Icon().box(-1.0, -1.0, 1.0, 1.0, NIGHT)


def square_rim(f, edge, w=0.085, inset=0.89):
    # Mask anything reaching past the inner inset with INK
    f.box(-1.0, -1.0, 1.0, -inset, INK)
    f.box(-1.0, inset, 1.0, 1.0, INK)
    f.box(-1.0, -inset, -inset, inset, INK)
    f.box(inset, -inset, 1.0, inset, INK)
    # Crisp outer square border in the category color
    f.box(-1.0, -1.0, 1.0, -1.0 + w, edge)
    f.box(-1.0, 1.0 - w, 1.0, 1.0, edge)
    f.box(-1.0, -1.0 + w, -1.0 + w, 1.0 - w, edge)
    f.box(1.0 - w, -1.0 + w, 1.0, 1.0 - w, edge)
    # Subtle inner accent bevel line
    accent = mix(edge, INK, 0.45)
    t = 0.018
    f.box(-inset, -inset, inset, -inset + t, accent)
    f.box(-inset, inset - t, inset, inset, accent)
    f.box(-inset, -inset + t, -inset + t, inset - t, accent)
    f.box(inset - t, -inset + t, inset, inset - t, accent)


def make_icon_shapes(edge, draw_fn, rim=True):
    f = square_badge()
    draw_fn(f)
    if rim:
        square_rim(f, edge)
    return f


# ---- 1. PLATINUM: Master of the Cosmos (cosmic spiral + twin ringed worlds + laurel + 8-point star, NOT a cup!)
def _draw_platinum(f):
    f.glow(0, 0, 1.15, PLAT_GLOW, 1.6, 0.40)
    f.glow(0, 0, 0.62, AM_PURPLE, 2.0, 0.36)
    # Subtle corner stars to fill the square frame
    for sx, sy in ((-0.72, -0.72), (0.72, -0.72), (-0.72, 0.72), (0.72, 0.72)):
        f.put(star, sx, sy, 0.09, 0, PLAT_GOLD, 4, 0.28)
    # Inner constellation ring
    f.ring(0.79, 0.024, mix(PLAT_CORE, CYAN, 0.35))
    for i in range(12):
        t = TAU * i / 12
        f.disc(0.79 * cos(t), 0.79 * sin(t), 0.032 if i % 3 else 0.05, PLAT_GOLD if i % 3 == 0 else PLAT_CORE)
    # Subtle cosmic laurel framing lower arc
    laurel_wide(f, mix(PLAT_GOLD, PLAT_CORE, 0.38), n=6, r=0.73)
    # Sweeping spiral galaxy centerpiece
    spiral_galaxy(f, 0, -0.02, 0.68, PLAT_GLOW, AM_PURPLE, PLAT_GOLD)
    # Twin ringed planets orbiting diagonally
    planet_body(f, -0.42, -0.32, 0.16, SEA, band=CYAN, land=LEAF, atmo=CYAN, tilt=-28, ringed=True, ring_col=PLAT_GOLD)
    planet_body(f, 0.44, 0.28, 0.18, (148, 86, 178), band=AM_CYAN, land=None, atmo=PLAT_GLOW, tilt=22, ringed=True, ring_col=PLAT_CORE)
    # Radiant 8-point cosmic star in the center
    f.put(star, 0, -0.02, 0.29, 0, PLAT_GOLD, 8, 0.28)
    f.put(star, 0, -0.02, 0.16, 22.5, WHITE, 4, 0.32)
    # Double-line square inner gold trim
    g = 0.855
    f.line(-g, -g, g, -g, 0.022, PLAT_GOLD, 0.85)
    f.line(-g, g, g, g, 0.022, PLAT_GOLD, 0.85)
    f.line(-g, -g, -g, g, 0.022, PLAT_GOLD, 0.85)
    f.line(g, -g, g, g, 0.022, PLAT_GOLD, 0.85)
    for sx, sy in ((-g, -g), (g, -g), (-g, g), (g, g)):
        f.disc(sx, sy, 0.042, PLAT_GOLD)


ach(
    "solarsim:platinum",
    "Master of the Cosmos",
    "Unlock all 70 base-game achievements across Singleplayer, Co-op, and VS on this platform.",
    "platinum", "ALL", secret=False, conditional=False, progress_target=70,
    draw=lambda f: _draw_platinum(f),
)

# ---- 2. BASE GAME — SINGLEPLAYER CO-OP (25) ----
_SP_DEFS = [
    ("orbit", "One Small Step", "Place a station into stable orbit.", 1,
     lambda f: (space_bg(f, 2, CYAN), f.loop(0, 0, 0.72, 0.3, 0.045, WHITE, -20), planet_body(f, 0, 0.06, 0.36, SEA, land=LEAF, atmo=CYAN), station_icon(f, 0.56, -0.18, 0.22, STATION))),
    ("moon_miner", "Moon Miner", "Establish the first extraterrestrial mining rig.", 1,
     lambda f: (space_bg(f, 3, STEEL), f.put(moon, -0.1, 0.16, 0.52), f.box(0.05, -0.35, 0.38, -0.04, INDUSTRY), f.line(0.22, -0.35, 0.45, -0.58, 0.08, STEEL), f.line(0.22, -0.04, 0.22, 0.18, 0.09, DARK), f.disc(0.45, -0.58, 0.09, GOLD))),
    ("research", "Eureka!", "Research the first standard technology.", 1,
     lambda f: (space_bg(f, 4, RESEARCH), f.glow(0, -0.08, 0.72, SUN, 1.9, 0.42), f.disc(0, -0.16, 0.36, SUN), f.box(-0.18, 0.12, 0.18, 0.42, STEEL), f.box(-0.12, 0.42, 0.12, 0.54, DARK), fan(8, 0.62, 0.06, GOLD, f, pi / 8, 0.46))),
    ("home_setup", "Home Sweet Home", "Complete the home system setup goal.", 1,
     lambda f: (space_bg(f, 5, BIO), planet_body(f, -0.14, 0.1, 0.42, SEA, land=LEAF, atmo=CYAN), station_icon(f, 0.42, -0.34, 0.22, GOLD), f.arc(0, 0, 0.66, 0.035, BIO, -80, 180))),
    ("second_planet", "Another Home", "Settle a second planet.", 2,
     lambda f: (space_bg(f, 6, CYAN), planet_body(f, -0.36, 0.2, 0.28, SEA, land=LEAF, atmo=CYAN), planet_body(f, 0.34, -0.18, 0.32, (186, 98, 66), land=GW_SAND, atmo=ORBITER), f.curve([(-0.14, 0.04), (0.04, -0.2), (0.2, -0.28)], 0.05, WHITE), f.put(dart, 0.05, -0.18, 0.14, -40, WHITE))),
    ("spaceport", "Port Authority", "Establish a spaceport away from the homeworld.", 1,
     lambda f: (space_bg(f, 7, ORBITER), planet_body(f, 0, 0.68, 0.64, ROCK, land=GW_STONE, atmo=ORBITER), tower_icon(f, 0, -0.1, 0.48, STEEL, CYAN), f.put(dart, 0.48, -0.42, 0.18, -35, GOLD))),
    ("manual_transfer", "Master of Orbits", "Manually complete a successful interplanetary orbital transfer.", 1,
     lambda f: (space_bg(f, 8, SUN), f.disc(0, 0, 0.16, SUN), f.arc(0, 0, 0.36, 0.03, DARK), f.arc(0, 0, 0.68, 0.03, DARK), f.curve([(0.36 * cos(t), 0.36 * sin(t) + 0.0) for t in spread(pi, 2 * pi, 18)], 0.06, CYAN), f.arc(0, 0, 0.68, 0.06, GOLD, -100, 10), f.disc(-0.36, 0, 0.08, BLUE), f.disc(0.68, 0, 0.11, INDUSTRY), f.put(dart, 0.16, -0.5, 0.16, 15, WHITE))),
    ("jump_drive", "Faster Than Light", "Research Jump Drive.", 1,
     lambda f: (space_bg(f, 9, CRAFT), f.glow(0, 0, 0.8, CYAN, 1.8, 0.42), [f.line(-0.78 + 0.12 * i, -0.45 + 0.18 * i, 0.42, -0.45 + 0.18 * i, 0.04, mix(CYAN, CRAFT, i / 5.0)) for i in range(6)], starship(f, 0.08, 0, 0.56, 0, WHITE, CYAN, MAG))),
    ("interstellar_colony", "Beyond the Heliosphere", "Establish a colony outside the home system.", 1,
     lambda f: (space_bg(f, 10, GOLD), f.glow(-0.45, 0.3, 0.45, SUN, 1.8, 0.5), f.disc(-0.45, 0.3, 0.16, SUN), f.arc(-0.45, 0.3, 0.46, 0.04, mix(SUN, CYAN, 0.5), -110, 20), planet_body(f, 0.35, -0.22, 0.28, SEA, land=BIO, atmo=CYAN), starship(f, -0.02, -0.06, 0.32, -32))),
    ("four_systems", "Galactic Neighborhood", "Maintain colonies in four star systems simultaneously.", 4,
     lambda f: (space_bg(f, 11, CYAN), [f.line(a[0], a[1], b[0], b[1], 0.035, DARK) for a, b in (((-0.4, -0.35), (0.4, -0.3)), ((-0.4, -0.35), (-0.32, 0.38)), ((0.4, -0.3), (0.38, 0.34)), ((-0.32, 0.38), (0.38, 0.34)))], [f.put(star, x, y, 0.22, 0, c, 4, 0.3) for x, y, c in ((-0.4, -0.35, SUN), (0.4, -0.3, CYAN), (-0.32, 0.38, BIO), (0.38, 0.34, GOLD))])),
    ("rival_contact", "We Are Not Alone", "Establish contact with an AI rival civilization.", 1,
     lambda f: (space_bg(f, 12, RESEARCH), f.put(dish, -0.32, 0.14, 0.42, -30, STEEL, CYAN), f.put(waves, -0.08, -0.08, 0.65, -35, CYAN, 3, 0.3, 0.24, 34, 0.08), planet_body(f, 0.48, -0.34, 0.18, MAG, atmo=PINK))),
    ("trade_pact", "Interstellar Commerce", "Establish a trade pact with an AI civilization.", 1,
     lambda f: (space_bg(f, 13, GOLD), planet_body(f, -0.44, 0, 0.22, SEA, land=LEAF, atmo=CYAN), planet_body(f, 0.44, 0, 0.22, INDUSTRY, atmo=GOLD), f.line(-0.2, -0.14, 0.2, -0.14, 0.07, GOLD), f.line(-0.2, 0.14, 0.2, 0.14, 0.07, CYAN), coins_icon(f, 0, 0, 0.34, GOLD))),
    ("diplomacy", "The Diplomat", "Maintain peaceful agreements with three distinct AI civilizations.", 3,
     lambda f: (space_bg(f, 14, BIO), orbit_dots(f, 3, 0.48, 0.15, BIO, -90), f.put(star, -0.42, 0.24, 0.14, 0, WHITE, 4, 0.3), olive_branch(f, 0, 0.04, 0.56, -15, BIO))),
    ("demand", "Terms and Conditions", "Successfully negotiate a rival demand.", 1,
     lambda f: (space_bg(f, 15, ORBITER), scroll_icon(f, 0, 0, 0.58, WHITE), f.disc(0.28, 0.28, 0.18, RED), f.disc(0.28, 0.28, 0.12, GOLD))),
    ("shipment", "Special Delivery", "Successfully deliver resources between star systems.", 1,
     lambda f: (space_bg(f, 16, INDUSTRY), f.box(-0.24, -0.24, 0.24, 0.24, INDUSTRY), f.line(-0.24, 0, 0.24, 0, 0.05, GOLD), f.line(0, -0.24, 0, 0.24, 0.05, GOLD), f.put(arrow, 0.48, 0.0, 0.26, 0, CYAN, 0.24), f.put(arrow, -0.48, 0.0, 0.26, 0, GOLD, 0.24))),
    ("population_2b", "Two Billion Souls", "Reach a population of 2 billion.", 2000,
     lambda f: (space_bg(f, 17, BIO), planet_body(f, 0, 0.28, 0.46, SEA, land=LEAF, atmo=CYAN), person_icon(f, -0.22, -0.28, 0.26, WHITE), person_icon(f, 0.22, -0.28, 0.26, BIO))),
    ("population_5b", "Worlds of Plenty", "Reach a population of 5 billion.", 5000,
     lambda f: (space_bg(f, 18, CYAN), [person_icon(f, -0.42 + i * 0.21, -0.18 + (0.08 if i % 2 else 0), 0.2, BIO if i % 2 else WHITE) for i in range(5)], planet_body(f, 0, 0.34, 0.42, SEA, land=LEAF, atmo=GOLD))),
    ("population_10b", "Ten Billion Dreams", "Reach a population of 10 billion.", 10000,
     lambda f: (space_bg(f, 19, GOLD), planet_body(f, 0, 0.04, 0.56, SEA, land=LEAF, atmo=GOLD), [f.disc(0.32 * cos(TAU * i / 8), 0.04 + 0.32 * sin(TAU * i / 8), 0.048, SUN) for i in range(8)], f.put(star, 0, -0.58, 0.22, 0, GOLD, 4, 0.3))),
    ("ring_habitat", "Ring of Life", "Construct an operational Ring Habitat.", 1,
     lambda f: (space_bg(f, 20, BIO), f.loop(0, 0, 0.66, 0.66, 0.16, STEEL, 0), f.loop(0, 0, 0.58, 0.58, 0.08, BIO, 0), f.loop(0, 0, 0.66, 0.66, 0.03, WHITE, 0), f.disc(0, 0, 0.16, SUN))),
    ("terraform", "A World Reborn", "Construct an operational Terraforming Array.", 1,
     lambda f: (space_bg(f, 21, LEAF), f.disc(0, 0, 0.5, SOIL), f.polygon(ell(0, 0, 0.5, 0.5, 0, 0, pi, 24), SEA), f.polygon(ell(-0.18, 0.14, 0.24, 0.18, 0.4, n=18), LEAF), f.polygon(ell(0.2, 0.26, 0.22, 0.15, -0.2, n=18), BIO), f.arc(0, 0, 0.64, 0.055, CYAN, 195, 345), f.put(sun, 0, -0.52, 0.22, 0, SUN, 6))),
    ("dyson", "Bottling a Star", "Construct an operational Dyson Collector.", 1,
     lambda f: (space_bg(f, 22, GOLD), dyson_icon(f, 0, 0, 0.66, SUN, GOLD))),
    ("visit_50", "Cosmic Cartographer", "Physically visit 50 distinct star systems in one galaxy.", 50,
     lambda f: (space_bg(f, 23, CYAN), f.ring(0.58, 0.07, GOLD), fan(8, 0.48, 0.05, STEEL, f, 0, 0.14), f.polygon([(0, -0.66), (0.14, 0), (0, 0.66), (-0.14, 0)], WHITE), f.polygon([(0, -0.66), (0.14, 0), (0, 0)], RED), f.disc(0, 0, 0.1, GOLD))),
    ("technology_master", "The Sum of All Knowledge", "Complete every standard technology and its upgrades.", 1,
     lambda f: (space_bg(f, 24, RESEARCH), f.glow(0, 0, 0.78, RESEARCH, 1.9, 0.42), [f.loop(0, 0, 0.64, 0.24, 0.06, c, ang) for c, ang in ((CYAN, 0), (RESEARCH, 60), (GOLD, 120))], f.disc(0, 0, 0.18, WHITE))),
    ("ascension", "Ascension", "Activate the Ascension Gate.", 1,
     lambda f: (space_bg(f, 25, GOLD), gate_icon(f, 0, 0, 0.72, GOLD, CYAN))),
    ("pacifist", "The Pacifist", "Achieve ascension without ever declaring war or subjugating another civilization during the run.", 1,
     lambda f: (space_bg(f, 26, BIO), f.glow(0, 0, 0.78, BIO, 1.8, 0.36), laurel_wide(f, BIO, 6, 0.74), olive_branch(f, 0, 0.02, 0.62, -20, LEAF), f.put(star, 0, -0.44, 0.2, 0, WHITE, 4, 0.3))),
]

for suffix, title, desc, target, fn in _SP_DEFS:
    ach(f"solarsim:sp.{suffix}", title, desc, "base", "SP", secret=(suffix == "pacifist"), progress_target=target, draw=fn)


# ---- 3. BASE GAME — MULTIPLAYER CO-OP (20) ----
_COOP_DEFS = [
    ("play", "Better Together", "Participate in an active co-op game with another real player.", 1,
     lambda f: (space_bg(f, 30, COOP_TEAL), person_icon(f, -0.26, 0.04, 0.34, COOP_TEAL), person_icon(f, 0.26, 0.04, 0.34, GOLD), f.put(star, 0, -0.46, 0.2, 0, WHITE, 4, 0.3))),
    ("founders", "Founding Partners", "Begin a new civilization with another player.", 1,
     lambda f: (space_bg(f, 31, COOP_TEAL), handshake_icon(f, 0, 0.14, 0.62, COOP_TEAL, GOLD), planet_body(f, 0, -0.34, 0.24, SEA, land=LEAF, atmo=COOP_TEAL))),
    ("research", "Shared Knowledge", "Complete research initiated by two distinct players.", 2,
     lambda f: (space_bg(f, 32, RESEARCH), f.disc(-0.28, -0.02, 0.26, COOP_TEAL, 0.6), f.disc(0.28, -0.02, 0.26, RESEARCH, 0.6), f.put(star, 0, -0.02, 0.26, 0, WHITE, 4, 0.26), f.box(-0.16, 0.36, 0.16, 0.56, GOLD))),
    ("launches", "Mission Control", "Two distinct players successfully launch separate spacecraft.", 2,
     lambda f: (space_bg(f, 33, COOP_TEAL), f.put(rocket, -0.32, 0.0, 0.38, -12, STEEL, COOP_TEAL), f.put(rocket, 0.32, -0.04, 0.38, 12, WHITE, GOLD))),
    ("second_planet", "Our Second Home", "Establish a second planetary colony together.", 2,
     lambda f: (space_bg(f, 34, COOP_TEAL), planet_body(f, -0.32, 0.18, 0.3, SEA, land=LEAF, atmo=COOP_TEAL), planet_body(f, 0.32, -0.18, 0.3, (74, 178, 162), land=GOLD, atmo=WHITE), handshake_icon(f, 0, 0, 0.3, COOP_TEAL, GOLD))),
    ("home_setup", "Teamwork Makes the Dream Work", "Complete the home system setup goal together.", 1,
     lambda f: (space_bg(f, 35, BIO), f.ring(0.56, 0.06, COOP_TEAL), gear(f, -0.24, -0.1, 0.32, 8, COOP_TEAL), gear(f, 0.26, 0.16, 0.28, 8, GOLD, 0.2))),
    ("roles", "Divide and Conquer", "Three distinct players perform different productive gameplay actions.", 3,
     lambda f: (space_bg(f, 36, COOP_TEAL), person_icon(f, 0, -0.32, 0.24, GOLD), person_icon(f, -0.38, 0.26, 0.24, COOP_TEAL), person_icon(f, 0.38, 0.26, 0.24, RESEARCH), f.line(0, -0.14, -0.32, 0.16, 0.045, WHITE), f.line(0, -0.14, 0.32, 0.16, 0.045, WHITE), f.line(-0.24, 0.28, 0.24, 0.28, 0.045, WHITE))),
    ("interstellar_colony", "Our Place in the Universe", "Establish an interstellar colony together.", 1,
     lambda f: (space_bg(f, 37, COOP_TEAL), starship(f, 0, -0.22, 0.44, -22, WHITE, COOP_TEAL, CYAN), planet_body(f, 0.18, 0.34, 0.28, SEA, land=BIO, atmo=COOP_TEAL))),
    ("exploration", "The Expedition", "Two players personally direct successful exploration of different star systems.", 2,
     lambda f: (space_bg(f, 38, CYAN), f.put(star, -0.38, -0.26, 0.24, 0, CYAN, 4, 0.28), f.put(star, 0.38, 0.26, 0.24, 0, GOLD, 4, 0.28), f.curve([(-0.4, 0.35), (0, 0), (0.4, -0.35)], 0.06, COOP_TEAL), f.put(dart, 0.16, -0.16, 0.2, -40, WHITE))),
    ("supply_network", "Galactic Supply Network", "Maintain active supply connections between five distinct star systems.", 5,
     lambda f: (space_bg(f, 39, COOP_TEAL), [f.line(0, 0, x, y, 0.045, COOP_TEAL) for x, y, _ in around(5, 0.56, -90)], [f.disc(x, y, 0.12, GOLD if i % 2 else CYAN) for i, (x, y, _) in enumerate(around(5, 0.56, -90))], f.disc(0, 0, 0.18, WHITE))),
    ("deliveries_100", "Working Together", "Complete 100 successful supply deliveries together.", 100,
     lambda f: (space_bg(f, 40, INDUSTRY), f.box(-0.28, -0.22, 0.28, 0.28, INDUSTRY), f.line(-0.28, 0.02, 0.28, 0.02, 0.06, GOLD), f.put(swing, 0, 0, 0.62, 0, COOP_TEAL, 200, 490, 0.9, 0.1))),
    ("defense", "Safety in Numbers", "Successfully defend a shared colony from an AI civilization.", 1,
     lambda f: (space_bg(f, 41, COOP_TEAL), shield_icon(f, 0, 0.02, 0.56, mix(SEA, COOP_TEAL, 0.5), COOP_TEAL), planet_body(f, 0, 0.04, 0.26, SEA, land=LEAF, atmo=WHITE))),
    ("supply_front", "Hold the Line", "Complete the wartime supply goal together.", 1,
     lambda f: (space_bg(f, 42, INDUSTRY), f.line(-0.62, 0, 0.62, 0, 0.12, VS_CRIMSON), shield_icon(f, -0.26, 0, 0.34, COOP_TEAL, WHITE), f.box(0.14, -0.2, 0.54, 0.2, INDUSTRY))),
    ("peace", "One Voice", "Establish peace with an AI rival after a shared war.", 1,
     lambda f: (space_bg(f, 43, BIO), olive_branch(f, 0, 0.08, 0.58, -18, COOP_TEAL), f.disc(0, -0.28, 0.22, WHITE))),
    ("population_10b", "A Growing Family", "Reach a shared population of 10 billion.", 10000,
     lambda f: (space_bg(f, 44, COOP_TEAL), planet_body(f, 0, 0.12, 0.5, SEA, land=LEAF, atmo=COOP_TEAL), person_icon(f, -0.34, -0.38, 0.18, GOLD), person_icon(f, 0, -0.44, 0.22, WHITE), person_icon(f, 0.34, -0.38, 0.18, COOP_TEAL))),
    ("dyson", "Stellar Engineers", "Construct an operational Dyson Collector together.", 1,
     lambda f: (space_bg(f, 45, GOLD), dyson_icon(f, 0, 0, 0.64, SUN, COOP_TEAL))),
    ("technology_branch", "Research Collective", "Fully research a standard technology branch together.", 1,
     lambda f: (space_bg(f, 46, RESEARCH), f.line(-0.42, 0.35, 0, -0.35, 0.06, COOP_TEAL), f.line(0.42, 0.35, 0, -0.35, 0.06, RESEARCH), f.line(-0.42, 0.35, 0.42, 0.35, 0.06, GOLD), f.disc(0, -0.35, 0.16, GOLD), f.disc(-0.42, 0.35, 0.14, COOP_TEAL), f.disc(0.42, 0.35, 0.14, RESEARCH))),
    ("systems_25", "Galactic Partnership", "Maintain colonies in 25 star systems simultaneously.", 25,
     lambda f: (space_bg(f, 47, COOP_TEAL), spiral_galaxy(f, 0, 0, 0.72, COOP_TEAL, GOLD, WHITE), [f.disc(x, y, 0.06, GOLD) for x, y, _ in around(5, 0.45, -70)])),
    ("ascension", "Together We Ascend", "Activate the Ascension Gate in multiplayer co-op.", 1,
     lambda f: (space_bg(f, 48, COOP_TEAL), gate_icon(f, 0, 0, 0.68, COOP_TEAL, GOLD))),
    ("founders_ascend", "United From the Beginning", "Ascend with the original founding players having participated from the beginning through victory.", 1,
     lambda f: (space_bg(f, 49, GOLD), laurel_wide(f, COOP_TEAL, 6, 0.76), gate_icon(f, 0, -0.06, 0.48, GOLD, COOP_TEAL), person_icon(f, -0.32, 0.4, 0.18, WHITE), person_icon(f, 0.32, 0.4, 0.18, GOLD))),
]

for suffix, title, desc, target, fn in _COOP_DEFS:
    ach(f"solarsim:coop.{suffix}", title, desc, "base", "COOP", secret=(suffix == "founders_ascend"), progress_target=target, draw=fn)


# ---- 4. BASE GAME — MULTIPLAYER VS (25) ----
_VS_DEFS = [
    ("join", "A Galaxy of Rivals", "Join an eligible multiplayer VS galaxy.", 1,
     lambda f: (space_bg(f, 50, VS_CRIMSON), spiral_galaxy(f, 0, 0, 0.72, VS_CRIMSON, GOLD, WHITE))),
    ("sovereignty", "Sovereignty", "Establish an independent civilization.", 1,
     lambda f: (space_bg(f, 51, GOLD), crown_icon(f, 0, -0.02, 0.6, GOLD), f.arc(0, 0.08, 0.68, 0.05, VS_CRIMSON, 195, 345))),
    ("nearby_spawn", "Galactic Neighbors", "Successfully use the consenting nearby-friend spawn feature.", 1,
     lambda f: (space_bg(f, 52, VS_CRIMSON), planet_body(f, -0.32, 0.04, 0.28, SEA, land=LEAF, atmo=CYAN), planet_body(f, 0.32, 0.04, 0.28, (186, 76, 86), atmo=VS_CRIMSON), f.line(-0.08, 0.04, 0.08, 0.04, 0.08, GOLD))),
    ("expansion", "First Expansion", "Colonize a second star system.", 2,
     lambda f: (space_bg(f, 53, VS_CRIMSON), f.disc(-0.38, 0.24, 0.18, SUN), f.disc(0.38, -0.24, 0.18, VS_CRIMSON), f.put(arrow, 0.0, 0.0, 0.36, -32, WHITE, 0.18))),
    ("contact", "First Contact", "Discover another player's civilization.", 1,
     lambda f: (space_bg(f, 54, VS_CRIMSON), eye_signal(f, 0, 0, 0.6, VS_CRIMSON), f.disc(0, 0, 0.12, GOLD))),
    ("alliance", "A United Front", "Form an alliance with another player.", 1,
     lambda f: (space_bg(f, 55, GOLD), shield_icon(f, -0.26, 0, 0.38, VS_CRIMSON, WHITE), shield_icon(f, 0.26, 0, 0.38, BLUE, WHITE), f.put(star, 0, -0.04, 0.22, 0, GOLD, 4, 0.28))),
    ("shared_charts", "Open Borders", "Establish a shared star charts agreement with another player.", 1,
     lambda f: (space_bg(f, 56, CYAN), f.box(-0.56, -0.44, 0.56, 0.44, mix(SEA, INK, 0.3)), f.line(0, -0.44, 0, 0.44, 0.04, CYAN), f.line(-0.56, 0, 0.56, 0, 0.04, CYAN), [f.disc(x, y, 0.06, GOLD) for x, y in ((-0.3, -0.22), (0.28, -0.18), (-0.22, 0.24), (0.32, 0.22))])),
    ("three_allies", "Strength in Numbers", "Be allied with three distinct player civilizations simultaneously.", 3,
     lambda f: (space_bg(f, 57, GOLD), [shield_icon(f, x, y, 0.26, c, WHITE) for (x, y, _), c in zip(around(3, 0.42, -90), (VS_CRIMSON, BLUE, BIO))], f.disc(0, 0, 0.14, GOLD))),
    ("map_rival", "Galactic Intelligence", "Successfully use the map-territory reconnaissance mechanic on another player.", 1,
     lambda f: (space_bg(f, 58, CYAN), f.ring(0.58, 0.06, CYAN), f.ring(0.32, 0.04, mix(CYAN, INK, 0.3)), f.polygon([(0, 0), (0.56, -0.18), (0.5, 0.24)], VS_CRIMSON, 0.6), f.disc(0.36, 0.02, 0.08, WHITE))),
    ("systems_10", "Territorial Ambitions", "Maintain control of 10 star systems.", 10,
     lambda f: (space_bg(f, 59, VS_CRIMSON), f.ring(0.62, 0.08, VS_CRIMSON), [f.disc(x, y, 0.07, GOLD) for x, y, _ in around(5, 0.42, -90)], [f.disc(x, y, 0.05, WHITE) for x, y, _ in around(5, 0.2, -54)])),
    ("credits_1m", "Economic Superpower", "Accumulate 1 million credits in one's own civilization.", 1000000,
     lambda f: (space_bg(f, 60, GOLD), f.glow(0, 0, 0.72, GOLD, 1.8, 0.36), coins_icon(f, 0, 0, 0.68, GOLD))),
    ("population_25b", "Galactic Metropolis", "Reach a population of 25 billion.", 25000,
     lambda f: (space_bg(f, 61, VS_CRIMSON), tower_icon(f, 0, 0.06, 0.68, STEEL, GOLD), crown_icon(f, 0, -0.58, 0.26, GOLD))),
    ("ascendant_age", "Technological Supremacy", "Reach the Ascendant Age.", 1,
     lambda f: (space_bg(f, 62, GOLD), laurel_wide(f, GOLD, 6, 0.76), f.glow(0, 0, 0.52, WHITE, 1.4, 0.5), f.put(star, 0, 0, 0.36, 0, MAG, 8, 0.3))),
    ("defense_platforms", "Guardian of the Empire", "Operate defence platforms around five distinct colonized worlds.", 5,
     lambda f: (space_bg(f, 63, VS_CRIMSON), planet_body(f, 0, 0, 0.34, SEA, land=LEAF, atmo=CYAN), [f.box(x - 0.08, y - 0.08, x + 0.08, y + 0.08, VS_CRIMSON) for x, y, _ in around(5, 0.6, -90)])),
    ("capture", "The Art of War", "Successfully capture a colony belonging to another player.", 1,
     lambda f: (space_bg(f, 64, VS_CRIMSON), planet_body(f, 0, 0.14, 0.38, (186, 76, 86), atmo=VS_CRIMSON), swords_crossed(f, 0, -0.14, 0.54, STEEL, GOLD))),
    ("defend", "Not Today", "Successfully defend a colony against another player's attack.", 1,
     lambda f: (space_bg(f, 65, CYAN), shield_icon(f, 0, 0, 0.62, VS_CRIMSON, GOLD), f.put(star, 0, 0, 0.24, 0, WHITE, 4, 0.28))),
    ("survive_war", "Never Surrender", "Survive and conclude a genuine player war without losing the homeworld.", 1,
     lambda f: (space_bg(f, 66, VS_CRIMSON), shield_icon(f, 0, 0.04, 0.58, DARK, STEEL), planet_body(f, 0, 0.04, 0.24, SEA, land=LEAF, atmo=GOLD), f.line(-0.32, -0.3, 0.28, 0.36, 0.06, VS_CRIMSON))),
    ("supply_front", "War Machine", "Maintain a steadily supplied war front against another player.", 1,
     lambda f: (space_bg(f, 67, VS_CRIMSON), warship(f, 0, -0.16, 0.58, -10, STEEL, VS_CRIMSON, FIRE), f.box(-0.56, 0.3, -0.22, 0.56, INDUSTRY), f.box(-0.12, 0.3, 0.22, 0.56, INDUSTRY), f.box(0.32, 0.3, 0.62, 0.56, GOLD))),
    ("recapture", "Reclaim What Was Lost", "Recapture a colony previously lost to another player.", 1,
     lambda f: (space_bg(f, 68, GOLD), planet_body(f, 0, 0.04, 0.38, SEA, land=LEAF, atmo=GOLD), f.put(swing, 0, 0.04, 0.64, 0, VS_CRIMSON, 180, 490, 0.9, 0.12), f.put(star, 0, -0.52, 0.2, 0, GOLD, 4, 0.28))),
    ("peace", "Peace in Our Time", "Negotiate peace with another player following a genuine war.", 1,
     lambda f: (space_bg(f, 69, BIO), olive_branch(f, 0, 0.02, 0.66, -15, BIO), swords_crossed(f, 0, 0, 0.32, mix(STEEL, INK, 0.3), GOLD))),
    ("alliance_365", "Lasting Friendship", "Maintain the same player alliance for 365 eligible in-game days.", 365,
     lambda f: (space_bg(f, 70, GOLD), f.ring(0.62, 0.09, GOLD), f.disc(0, 0, 0.22, SUN), handshake_icon(f, 0, 0, 0.5, CYAN, GOLD))),
    ("coalition_50", "Galactic Coalition", "Maintain an alliance whose members collectively control 50 distinct star systems.", 50,
     lambda f: (space_bg(f, 71, GOLD), crown_icon(f, 0, -0.34, 0.34, GOLD), [f.disc(x, y, 0.1, c) for (x, y, _), c in zip(around(6, 0.44, -90), (VS_CRIMSON, CYAN, BIO, GOLD, RESEARCH, WHITE))])),
    ("peaceful_25", "A Peaceful Power", "Maintain 25 colonized star systems without declaring war on another player during the run.", 25,
     lambda f: (space_bg(f, 72, BIO), laurel_wide(f, BIO, 5, 0.72), globe(f.at(0, 0, 0.38), SEA, BIO, CYAN), f.put(star, 0, -0.52, 0.18, 0, GOLD, 4, 0.3))),
    ("ascension", "Ascendant Empire", "Activate one's own Ascension Gate in VS.", 1,
     lambda f: (space_bg(f, 73, VS_CRIMSON), gate_icon(f, 0, 0, 0.68, VS_CRIMSON, GOLD))),
    ("peaceful_ascension", "The Peaceful Ascendant", "Achieve ascension without declaring war on another player during the run.", 1,
     lambda f: (space_bg(f, 74, BIO), gate_icon(f, 0, 0, 0.58, GOLD, BIO), olive_branch(f, -0.26, 0.46, 0.34, -18, BIO), olive_branch(f, 0.26, 0.46, 0.34, 18, BIO))),
]

for suffix, title, desc, target, fn in _VS_DEFS:
    ach(f"solarsim:vs.{suffix}", title, desc, "base", "VS", secret=(suffix in ("recapture", "peaceful_ascension")), progress_target=target, draw=fn)


# ---- 5. OFFICIAL ADD-ON — GROUNDWORK (25: 15 SP + 5 COOP + 5 VS) ----
_GW_SP_DEFS = [
    ("first_settlement", "Humble Beginnings", "Establish the first Stone Age settlement.", 1,
     lambda f: (space_bg(f, 80, GW_STONE), camp_tent(f, 0, 0.08, 0.64, GW_STONE, FIRE))),
    ("copper", "The First Metal", "Reach the Copper Age.", 1,
     lambda f: (space_bg(f, 81, GW_COPPER), hex_tool(f, 0, 0.04, 0.62, GW_COPPER))),
    ("bronze", "Written History", "Reach the Bronze Age.", 1,
     lambda f: (space_bg(f, 82, GW_BRONZE), scroll_icon(f, 0, 0, 0.6, GW_BRONZE))),
    ("iron", "An Age of Iron", "Reach the Iron Age.", 1,
     lambda f: (space_bg(f, 83, GW_IRON), swords_crossed(f, 0, 0, 0.6, GW_IRON, GW_BRONZE))),
    ("ancient", "Wonders of Antiquity", "Reach the Ancient Age.", 1,
     lambda f: (space_bg(f, 84, GW_SAND), pyramid_icon(f, 0, 0.08, 0.66, GW_SAND, GW_CLAY))),
    ("medieval", "The Age of Kingdoms", "Reach the Medieval Age.", 1,
     lambda f: (space_bg(f, 85, GOLD), crown_icon(f, 0, -0.02, 0.56, GOLD), shield_icon(f, 0, 0.34, 0.28, RED, WHITE))),
    ("early_modern", "A New World", "Reach the Early Modern Age.", 1,
     lambda f: (space_bg(f, 86, CYAN), globe(f.at(0, 0, 0.44), SEA, LEAF, GW_BRONZE), f.put(dart, 0.32, -0.32, 0.22, -30, WHITE))),
    ("modern", "The Industrial Revolution", "Reach the Modern Age.", 1,
     lambda f: (space_bg(f, 87, INDUSTRY), gear(f, -0.22, 0.14, 0.38, 9, GW_IRON), gear(f, 0.28, -0.18, 0.32, 8, GW_BRONZE, 0.2))),
    ("tribe_contact", "We Are Not Alone", "Discover a neighboring homeworld tribe.", 1,
     lambda f: (space_bg(f, 88, GW_BRONZE), camp_tent(f, -0.32, 0.16, 0.36, GW_STONE, FIRE), camp_tent(f, 0.32, 0.16, 0.36, GW_SAND, SUN))),
    ("shared_ages", "Friends Through the Ages", "Share technological ages with another tribe.", 1,
     lambda f: (space_bg(f, 89, GW_BRONZE), handshake_icon(f, 0, 0.04, 0.64, GW_BRONZE, GW_SAND))),
    ("tech_hint", "Wisdom of Others", "Research a technology discounted by tribal knowledge.", 1,
     lambda f: (space_bg(f, 90, GW_SAND), scroll_icon(f, -0.14, 0.04, 0.48, GW_SAND), f.put(star, 0.32, -0.28, 0.26, 0, GOLD, 4, 0.28))),
    ("all_tribes", "United Under One Sky", "Ally with all three neighboring tribes simultaneously.", 3,
     lambda f: (space_bg(f, 91, BIO), [camp_tent(f, x, y, 0.26, c, SUN) for (x, y, _), c in zip(around(3, 0.42, -90), (GW_STONE, GW_COPPER, GW_SAND))], f.ring(0.68, 0.04, BIO))),
    ("wonder", "A Monument to History", "Complete a pyramid or historical wonder.", 1,
     lambda f: (space_bg(f, 92, GOLD), f.glow(0, -0.1, 0.78, GOLD, 1.8, 0.4), pyramid_icon(f, 0, 0.12, 0.68, GOLD, GW_CLAY))),
    ("planetary", "From Dust to Stars", "Complete all eight pre-space ages and enter the Planetary Age.", 8,
     lambda f: (space_bg(f, 93, GOLD), pyramid_icon(f, -0.28, 0.32, 0.34, GW_SAND, GW_CLAY), planet_body(f, 0.26, -0.22, 0.3, SEA, land=LEAF, atmo=CYAN), f.put(rocket, 0.0, 0.0, 0.26, 36, WHITE, GOLD))),
    ("ascension", "From Nothing to Everything", "Start in the Stone Age and ascend in the same civilization.", 1,
     lambda f: (space_bg(f, 94, GOLD), laurel_wide(f, GW_BRONZE, 6, 0.76), pyramid_icon(f, 0, 0.28, 0.38, GW_SAND, GW_CLAY), gate_icon(f, 0, -0.26, 0.38, GOLD, CYAN))),
]

for suffix, title, desc, target, fn in _GW_SP_DEFS:
    ach(f"groundwork:sp.{suffix}", title, desc, "groundwork", "SP", secret=(suffix == "ascension"), progress_target=target, draw=fn)

_GW_COOP_DEFS = [
    ("start", "A Shared Beginning", "Start a Stone Age civilization together.", 1,
     lambda f: (space_bg(f, 95, COOP_TEAL), camp_tent(f, 0, 0.12, 0.56, GW_STONE, FIRE), person_icon(f, -0.42, -0.26, 0.18, COOP_TEAL), person_icon(f, 0.42, -0.26, 0.18, GOLD))),
    ("wonder", "Builders of History", "Collaboratively construct a historical wonder.", 1,
     lambda f: (space_bg(f, 96, COOP_TEAL), pyramid_icon(f, 0, 0.1, 0.62, GOLD, GW_CLAY), f.arc(0, 0, 0.68, 0.055, COOP_TEAL, 195, 345))),
    ("plague", "An Enduring Society", "Survive and resolve a plague together.", 1,
     lambda f: (space_bg(f, 97, BIO), shield_icon(f, 0, 0, 0.56, BIO, COOP_TEAL), f.box(-0.1, -0.34, 0.1, 0.34, WHITE), f.box(-0.34, -0.1, 0.34, 0.1, WHITE))),
    ("planetary", "Through Every Age", "Complete all eight pre-space ages together.", 8,
     lambda f: (space_bg(f, 98, COOP_TEAL), [f.disc(x, y, 0.08, c) for (x, y, _), c in zip(around(8, 0.54, -90), (GW_STONE, GW_COPPER, GW_BRONZE, GW_IRON, GW_SAND, GOLD, CYAN, WHITE))], planet_body(f, 0, 0, 0.3, SEA, land=LEAF, atmo=COOP_TEAL))),
    ("ascension", "The Longest Journey", "Progress from the Stone Age to ascension together.", 1,
     lambda f: (space_bg(f, 99, GOLD), laurel_wide(f, COOP_TEAL, 6, 0.76), camp_tent(f, -0.28, 0.28, 0.28, GW_STONE, FIRE), gate_icon(f, 0.22, -0.22, 0.36, GOLD, COOP_TEAL))),
]

for suffix, title, desc, target, fn in _GW_COOP_DEFS:
    ach(f"groundwork:coop.{suffix}", title, desc, "groundwork", "COOP", secret=(suffix == "ascension"), progress_target=target, draw=fn)

_GW_VS_DEFS = [
    ("start", "Independent Origins", "Establish an independent Stone Age civilization in VS.", 1,
     lambda f: (space_bg(f, 100, VS_CRIMSON), camp_tent(f, 0, 0.12, 0.58, GW_STONE, VS_CRIMSON), crown_icon(f, 0, -0.46, 0.24, GOLD))),
    ("legacy", "A Legacy of Your Own", "Enter the Planetary Age with a historical wonder's legacy bonus.", 1,
     lambda f: (space_bg(f, 101, VS_CRIMSON), pyramid_icon(f, 0, 0.2, 0.54, GOLD, GW_CLAY), f.ring(0.62, 0.06, VS_CRIMSON))),
    ("first_planetary", "Ahead of Our Time", "Be first to reach the Planetary Age in an eligible fresh VS galaxy.", 1,
     lambda f: (space_bg(f, 102, GOLD), planet_body(f, 0, 0.08, 0.4, SEA, land=LEAF, atmo=GOLD), f.put(star, 0, -0.52, 0.28, 0, GOLD, 4, 0.28))),
    ("planetary", "Through the Ages", "Complete all eight pre-space ages in VS.", 8,
     lambda f: (space_bg(f, 103, VS_CRIMSON), f.ring(0.6, 0.06, VS_CRIMSON), planet_body(f, 0, 0, 0.38, (186, 86, 76), land=GW_SAND, atmo=GOLD))),
    ("ascension", "From Tribe to Superpower", "Start in the Stone Age and achieve ascension in VS.", 1,
     lambda f: (space_bg(f, 104, VS_CRIMSON), pyramid_icon(f, -0.26, 0.28, 0.3, GW_SAND, GW_CLAY), gate_icon(f, 0.22, -0.2, 0.4, VS_CRIMSON, GOLD))),
]

for suffix, title, desc, target, fn in _GW_VS_DEFS:
    ach(f"groundwork:vs.{suffix}", title, desc, "groundwork", "VS", secret=False, progress_target=target, draw=fn)


# ---- 6. OFFICIAL ADD-ON — ANTIMATTER FRONTIER (24: 12 SP + 6 COOP + 6 VS conditional) ----
_AM_SP_DEFS = [
    ("drives", "Beyond Conventional Physics", "Research Antimatter Drives through normal progression.", 1,
     lambda f: (space_bg(f, 110, AM_PURPLE), f.glow(-0.18, 0, 0.72, AM_CYAN, 1.8, 0.44), starship(f, 0.06, 0, 0.56, 0, WHITE, AM_PURPLE, AM_CYAN))),
    ("synthesis", "Matter Meets Antimatter", "Research Positron Synthesis.", 1,
     lambda f: (space_bg(f, 111, AM_PURPLE), f.glow(0, 0, 0.75, AM_PURPLE, 1.8, 0.44), f.disc(-0.34, 0, 0.24, CYAN), f.disc(0.34, 0, 0.24, AM_PURPLE), f.put(star, 0, 0, 0.32, 0, WHITE, 8, 0.2))),
    ("ring", "Controlled Annihilation", "Complete an operational Containment Ring.", 1,
     lambda f: (space_bg(f, 112, AM_PURPLE), antimatter_ring(f, 0, 0, 0.68, AM_PURPLE, AM_CYAN))),
    ("produced", "A Spark of Nothing", "Produce a positive quantity of antimatter via reactor production.", 1,
     lambda f: (space_bg(f, 113, AM_CYAN), f.glow(0, 0, 0.85, AM_CYAN, 1.9, 0.46), f.put(star, 0, 0, 0.46, 0, AM_CYAN, 4, 0.24), f.disc(0, 0, 0.16, WHITE))),
    ("cruiser", "Frontier Vessel", "Successfully launch and operate an Antimatter Cruiser.", 1,
     lambda f: (space_bg(f, 114, AM_PURPLE), warship(f, 0, 0, 0.64, -22, mix(STEEL, AM_CORE, 0.4), AM_PURPLE, AM_CYAN))),
    ("first_trap", "The First Trap", "Complete The First Trap quest, including its final choice.", 1,
     lambda f: (space_bg(f, 115, AM_PURPLE), f.polygon([(0, -0.58), (0.58, 0), (0, 0.58), (-0.58, 0)], AM_DARK), f.line(-0.58, 0, 0, -0.58, 0.08, AM_PURPLE), f.line(0, -0.58, 0.58, 0, 0.08, AM_PURPLE), f.line(0.58, 0, 0, 0.58, 0.08, AM_CYAN), f.line(0, 0.58, -0.58, 0, 0.08, AM_CYAN), f.disc(0, 0, 0.18, GOLD))),
    ("null_signal", "Something Is Listening", "Complete The Null Signal quest.", 1,
     lambda f: (space_bg(f, 116, AM_PURPLE), eye_signal(f, 0, 0, 0.68, AM_PURPLE), f.put(waves, -0.1, 0, 0.72, 0, AM_CYAN, 3, 0.42, 0.18, 42, 0.06))),
    ("prepared", "Ready for the Null", "Meet the six-warship goal before The Null Signal's 90-day preparation deadline.", 6,
     lambda f: (space_bg(f, 117, AM_CYAN), [warship(f, x, y, 0.24, -22, STEEL, AM_PURPLE, AM_CYAN) for x, y in ((-0.36, -0.26), (0.04, -0.26), (0.4, -0.26), (-0.36, 0.22), (0.04, 0.22), (0.4, 0.22))])),
    ("scholar", "Master of the Frontier", "Research all twelve add-on technologies in one eligible run.", 12,
     lambda f: (space_bg(f, 118, AM_PURPLE), f.ring(0.62, 0.05, AM_CYAN), [f.disc(x, y, 0.055, AM_CORE if i % 2 else AM_CYAN) for i, (x, y, _) in enumerate(around(12, 0.62, -90))], antimatter_ring(f, 0, 0, 0.42, AM_PURPLE, GOLD))),
    ("crystalline", "Crystalline Ascension", "Ascend as the Crystalline species in an eligible non-First-Light scenario.", 1,
     lambda f: (space_bg(f, 119, AM_CYAN), gate_icon(f, 0, 0, 0.68, AM_PURPLE, AM_CYAN), crystal_icon(f, 0, 0, 0.34, AM_CYAN))),
    ("first_light", "First Light", "Win the official First Light scenario by satisfying its victory conditions before defeat.", 1,
     lambda f: (space_bg(f, 120, GOLD), f.glow(0, -0.05, 0.85, AM_CYAN, 1.8, 0.42), fan(12, 0.72, 0.055, GOLD, f, 0, 0.34), crystal_icon(f, 0, 0, 0.44, AM_CYAN))),
    ("crystal_age", "The Crystal Age", "Win the official Crystal Age scenario via ascension.", 1,
     lambda f: (space_bg(f, 121, AM_CYAN), laurel_wide(f, AM_CYAN, 6, 0.76), crystal_icon(f, 0, 0, 0.56, AM_CYAN))),
]

for suffix, title, desc, target, fn in _AM_SP_DEFS:
    ach(f"official.antimatter_frontier:sp.{suffix}", title, desc, "antimatter", "SP", secret=(suffix == "null_signal"), progress_target=target, draw=fn)

_AM_COOP_DEFS = [
    ("ring", "A Shared Containment", "Construct an operational Containment Ring together.", 1,
     lambda f: (space_bg(f, 122, COOP_TEAL), antimatter_ring(f, 0, 0, 0.62, COOP_TEAL, AM_PURPLE))),
    ("stockpile_300", "The Great Stockpile", "Hold 300 antimatter in the shared civilization.", 300,
     lambda f: (space_bg(f, 123, AM_PURPLE), [f.box(x, -0.28, x + 0.24, 0.34, AM_DARK) for x in (-0.48, -0.12, 0.24)], [f.box(x + 0.04, -0.18, x + 0.2, 0.28, AM_CYAN) for x in (-0.48, -0.12, 0.24)])),
    ("stable_reactors", "Keeping It Together", "Sustain 30 in-game days of active antimatter production without any reactor breach.", 30,
     lambda f: (space_bg(f, 124, COOP_TEAL), shield_icon(f, 0, 0, 0.58, AM_DARK, COOP_TEAL), f.disc(0, 0, 0.22, AM_CYAN))),
    ("quest", "Into the Unknown", "Complete The Null Signal with eligible participating players.", 1,
     lambda f: (space_bg(f, 125, AM_PURPLE), eye_signal(f, 0, -0.1, 0.56, AM_CYAN), person_icon(f, -0.32, 0.42, 0.16, COOP_TEAL), person_icon(f, 0.32, 0.42, 0.16, GOLD))),
    ("first_light", "Shared First Light", "Win First Light together.", 1,
     lambda f: (space_bg(f, 126, GOLD), f.ring(0.68, 0.07, COOP_TEAL), crystal_icon(f, 0, 0, 0.48, GOLD))),
    ("crystal_age", "Crystalline Collective", "Win Crystal Age together.", 1,
     lambda f: (space_bg(f, 127, COOP_TEAL), crystal_icon(f, -0.26, 0.04, 0.34, AM_CYAN), crystal_icon(f, 0.26, 0.04, 0.34, COOP_TEAL), crystal_icon(f, 0, -0.18, 0.4, WHITE))),
]

for suffix, title, desc, target, fn in _AM_COOP_DEFS:
    ach(f"official.antimatter_frontier:coop.{suffix}", title, desc, "antimatter", "COOP", secret=False, progress_target=target, draw=fn)

_AM_VS_DEFS = [
    ("synthesis", "A New Kind of Power", "Research Positron Synthesis in one's own VS civilization.", 1,
     lambda f: (space_bg(f, 128, VS_CRIMSON), f.disc(-0.28, 0, 0.22, VS_CRIMSON), f.disc(0.28, 0, 0.22, AM_PURPLE), f.put(star, 0, 0, 0.32, 0, AM_CYAN, 8, 0.22))),
    ("ring", "Independent Containment", "Construct an operational Containment Ring in one's own territory.", 1,
     lambda f: (space_bg(f, 129, VS_CRIMSON), antimatter_ring(f, 0, 0, 0.62, VS_CRIMSON, AM_PURPLE))),
    ("stockpile_300", "Antimatter Superpower", "Hold 300 antimatter in one's own civilization.", 300,
     lambda f: (space_bg(f, 130, VS_CRIMSON), f.box(-0.34, -0.28, 0.34, 0.42, AM_DARK), f.box(-0.26, -0.18, 0.26, 0.34, AM_PURPLE), crown_icon(f, 0, -0.48, 0.28, GOLD))),
    ("cruiser", "Frontier Vanguard", "Successfully launch and operate an owned Antimatter Cruiser.", 1,
     lambda f: (space_bg(f, 131, VS_CRIMSON), warship(f, 0, 0, 0.64, -22, STEEL, VS_CRIMSON, AM_PURPLE))),
    ("tech_master", "Knowledge Is Power", "Research all twelve add-on technologies in one's own civilization.", 12,
     lambda f: (space_bg(f, 132, VS_CRIMSON), f.ring(0.62, 0.06, VS_CRIMSON), [f.disc(x, y, 0.055, AM_CORE) for x, y, _ in around(12, 0.62, -90)], f.put(star, 0, 0, 0.34, 0, GOLD, 4, 0.25))),
    ("ascension", "The Crystalline Empire", "Activate one's own Ascension Gate as Crystalline in an eligible VS galaxy.", 1,
     lambda f: (space_bg(f, 133, VS_CRIMSON), gate_icon(f, 0, 0, 0.64, VS_CRIMSON, AM_CYAN), crystal_icon(f, 0, 0, 0.32, AM_CYAN))),
]

for suffix, title, desc, target, fn in _AM_VS_DEFS:
    ach(f"official.antimatter_frontier:vs.{suffix}", title, desc, "antimatter", "VS", secret=False, conditional=True, progress_target=target, draw=fn)


# ---- 7. Secret locked placeholder (121st icon, NOT in catalog JSON) ----
def _draw_secret_locked(f):
    space_bg(f, 999, SECRET_SLATE, 0.78, 0.28)
    f.ring(0.76, 0.03, mix(SECRET_SLATE, DARK, 0.3))
    lock_emblem(f, 0, 0.04, 0.6, SECRET_SLATE)
    for i in range(4):
        a = pi / 4 + i * pi / 2
        f.disc(0.76 * cos(a), 0.76 * sin(a), 0.045, STEEL)


def edge_for(entry):
    p = entry["pack"]
    m = entry["mode"]
    if p == "platinum":
        return EDGE_PLATINUM
    if p == "groundwork":
        return EDGE_GW
    if p == "antimatter":
        return EDGE_AM
    if m == "COOP":
        return EDGE_COOP
    if m == "VS":
        return EDGE_VS
    return EDGE_SP


def build_all_icons():
    icons = {}
    for entry in CATALOG:
        key = entry["iconKey"]
        icons[key] = make_icon_shapes(edge_for(entry), ICON_BUILDERS[key], rim=True)
    icons["secret_locked"] = make_icon_shapes(SECRET_SLATE, _draw_secret_locked, rim=True)
    return icons


# ---------------------------------------------------------------- serialization (exact IconShapes.java format)

def format_shapes_text(icons_dict) -> str:
    lines = []
    for key in sorted(icons_dict.keys()):
        f = icons_dict[key]
        parts = [key]
        for form, n, c, alpha, more in f.shapes:
            a = round(255 * alpha)
            if a <= 0:
                continue
            code = form[0]
            if code == "p" and (len(n) < 6 or len(n) % 2 != 0):
                continue
            if code == "c" and (len(n) < 4 or len(n) % 2 != 0):
                continue
            if code in ("d", "g", "r") and (len(n) != 3 or n[2] <= 0):
                continue
            col_hex = hexa((int(c[0]), int(c[1]), int(c[2])), alpha)
            extra = [more[k] for k in ("width",) if k in more] + ([more["power"]] if form == "glow" else [])
            degrees = [round(more["from"]), round(more["to"])] if "from" in more else ([0, 360] if form == "ring" else [])
            nums = [code, col_hex]
            nums += [str(round(1000 * v)) for v in extra]
            nums += [str(int(v)) for v in degrees]
            nums += [str(round(1000 * v)) for v in n]
            parts.append(" ".join(nums))
        lines.append("|".join(parts))
    return "\n".join(lines) + "\n"


# ---------------------------------------------------------------- Pillow rasterizer matching IconShapes.java

def _make_glow_sprite(size: int, rgb, alpha: float, power: float) -> Image.Image:
    size = max(2, size)
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    pix = img.load()
    half = size / 2.0
    r, g, b = int(rgb[0]), int(rgb[1]), int(rgb[2])
    peak = alpha * 255.0
    for y in range(size):
        dy = (y + 0.5 - half) / half
        for x in range(size):
            dx = (x + 0.5 - half) / half
            d = math.sqrt(dx * dx + dy * dy)
            if d < 1.0:
                t = 1.0 - d
                c = t if power == 1.0 else (t * t if power == 2.0 else t ** power)
                a = int(peak * c + 0.5)
                if a > 0:
                    pix[x, y] = (r, g, b, a)
    return img


def rasterize_icon(f: Icon, side: int) -> Image.Image:
    ss = side * 2
    unit = ss / 2.0

    def px(v):
        return (v + 1.0) * unit

    canvas = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))

    for form, n, c, alpha, more in f.shapes:
        a_byte = max(0, min(255, round(255 * alpha)))
        if a_byte <= 0:
            continue
        rgba = (int(c[0]), int(c[1]), int(c[2]), a_byte)

        if form == "glow":
            cx, cy, rad = px(n[0]), px(n[1]), n[2] * unit
            power = more.get("power", 2.0)
            dia = max(2, int(round(rad * 2)))
            sprite_side = min(96, dia)
            sprite = _make_glow_sprite(sprite_side, c, alpha, power)
            if sprite_side != dia:
                sprite = sprite.resize((dia, dia), Image.Resampling.BILINEAR)
            layer = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
            layer.alpha_composite(sprite, (int(round(cx - rad)), int(round(cy - rad))))
            canvas = Image.alpha_composite(canvas, layer)
            continue

        layer = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
        draw = ImageDraw.Draw(layer, "RGBA")

        if form == "disc":
            cx, cy, rad = px(n[0]), px(n[1]), n[2] * unit
            draw.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], fill=rgba)
        elif form == "ring":
            cx, cy, rad = px(n[0]), px(n[1]), n[2] * unit
            w = max(1, round(more.get("width", 0.05) * unit))
            outer_r = rad + w / 2.0
            a0 = more.get("from", 0.0)
            a1 = more.get("to", 360.0)
            if abs(a1 - a0) % 360 == 0 and a1 != a0:
                draw.ellipse([cx - outer_r, cy - outer_r, cx + outer_r, cy + outer_r], outline=rgba, width=w)
            else:
                draw.arc([cx - outer_r, cy - outer_r, cx + outer_r, cy + outer_r], start=a0, end=a1, fill=rgba, width=w)
        elif form == "polygon":
            pts = [(px(n[i]), px(n[i + 1])) for i in range(0, len(n), 2)]
            if len(pts) >= 3:
                draw.polygon(pts, fill=rgba)
        elif form == "curve":
            pts = [(px(n[i]), px(n[i + 1])) for i in range(0, len(n), 2)]
            w = max(1, round(more.get("width", 0.05) * unit))
            if len(pts) >= 2:
                draw.line(pts, fill=rgba, width=w, joint="curve")
                # Round caps matching IconShapes.java distance-to-segment
                hr = w / 2.0
                for x, y in (pts[0], pts[-1]):
                    draw.ellipse([x - hr, y - hr, x + hr, y + hr], fill=rgba)

        canvas = Image.alpha_composite(canvas, layer)

    return canvas.resize((side, side), Image.Resampling.LANCZOS)


def make_locked_variant(img: Image.Image) -> Image.Image:
    alpha = img.getchannel("A")
    gray = ImageOps.grayscale(img)
    gray = ImageEnhance.Brightness(gray).enhance(0.55)
    gray = ImageEnhance.Contrast(gray).enhance(0.9)
    rgb = Image.merge("RGB", (gray, gray, gray))
    out = rgb.convert("RGBA")
    out.putalpha(alpha)
    return out


def validate_catalog_and_icons(icons):
    assert len(CATALOG) == 120, f"Expected 120 catalog entries, got {len(CATALOG)}"
    assert len(icons) == 121, f"Expected 121 icons (120 + secret_locked), got {len(icons)}"
    secrets = [e["id"] for e in CATALOG if e["secret"]]
    expected_secrets = {
        "solarsim:sp.pacifist",
        "solarsim:coop.founders_ascend",
        "solarsim:vs.recapture",
        "solarsim:vs.peaceful_ascension",
        "groundwork:sp.ascension",
        "groundwork:coop.ascension",
        "official.antimatter_frontier:sp.null_signal",
    }
    assert set(secrets) == expected_secrets, f"Secret mismatch: {set(secrets)} vs {expected_secrets}"
    assert sum(1 for e in CATALOG if e["pack"] == "platinum") == 1
    assert sum(1 for e in CATALOG if e["pack"] == "base") == 70
    assert sum(1 for e in CATALOG if e["pack"] == "base" and e["mode"] == "SP") == 25
    assert sum(1 for e in CATALOG if e["pack"] == "base" and e["mode"] == "COOP") == 20
    assert sum(1 for e in CATALOG if e["pack"] == "base" and e["mode"] == "VS") == 25
    assert sum(1 for e in CATALOG if e["pack"] == "groundwork") == 25
    assert sum(1 for e in CATALOG if e["pack"] == "groundwork" and e["mode"] == "SP") == 15
    assert sum(1 for e in CATALOG if e["pack"] == "groundwork" and e["mode"] == "COOP") == 5
    assert sum(1 for e in CATALOG if e["pack"] == "groundwork" and e["mode"] == "VS") == 5
    assert sum(1 for e in CATALOG if e["pack"] == "antimatter") == 24
    assert sum(1 for e in CATALOG if e["pack"] == "antimatter" and e["mode"] == "SP") == 12
    assert sum(1 for e in CATALOG if e["pack"] == "antimatter" and e["mode"] == "COOP") == 6
    assert sum(1 for e in CATALOG if e["pack"] == "antimatter" and e["mode"] == "VS" and e["conditional"]) == 6


def main():
    root = Path(r"e:/Projects/SolarSim")
    android_assets = root / "SolarSimCiv/app/src/main/assets/achievement_icons.txt"
    desktop_assets = root / "SolarSimCiv-windows/app/src/main/assets/achievement_icons.txt"
    web_img_dir = root / "SolarSimCiv-website/images/achievements"
    web_catalog = root / "SolarSimCiv-website/data/achievements-catalog.json"
    export_play = root / "achievement-icons-export/play-512"
    export_steam = root / "achievement-icons-export/steam-256"

    for d in (android_assets.parent, desktop_assets.parent, web_img_dir, web_catalog.parent, export_play, export_steam):
        d.mkdir(parents=True, exist_ok=True)

    icons = build_all_icons()
    validate_catalog_and_icons(icons)

    text = format_shapes_text(icons)
    android_assets.write_text(text, encoding="utf-8", newline="\n")
    desktop_assets.write_text(text, encoding="utf-8", newline="\n")

    web_catalog.write_text(
        json.dumps(
            {
                "version": 1,
                "platinumId": "solarsim:platinum",
                "secretIconKey": "secret_locked",
                "baseCount": 70,
                "totalCount": 120,
                "achievements": CATALOG,
            },
            indent=2,
        ) + "\n",
        encoding="utf-8",
        newline="\n",
    )

    skip_pngs = "--text-only" in sys.argv
    if not skip_pngs:
        for key in sorted(icons.keys()):
            f = icons[key]
            img512 = rasterize_icon(f, 512)
            img512.save(export_play / f"{key}.png", optimize=True)

            img256 = img512.resize((256, 256), Image.Resampling.LANCZOS)
            img256.save(export_steam / f"{key}.png", optimize=True)
            make_locked_variant(img256).save(export_steam / f"{key}_locked.png", optimize=True)

            img128 = img512.resize((128, 128), Image.Resampling.LANCZOS)
            img128.save(web_img_dir / f"{key}.png", optimize=True)

    print(f"OK: {len(CATALOG)} catalog entries, {len(icons)} icons ({len(text.splitlines())} lines, {len(text) // 1024} KB)")
    if not skip_pngs:
        print(
            f"PNGs: web={len(list(web_img_dir.glob('*.png')))}, "
            f"play={len(list(export_play.glob('*.png')))}, "
            f"steam={len(list(export_steam.glob('*.png')))}"
        )


if __name__ == "__main__":
    main()
