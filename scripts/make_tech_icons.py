"""Draws the icon of every technology as shapes, which the game works out at the size it shows them (see TechIcons).

    python scripts/make_tech_icons.py            writes app/src/main/assets/tech_icons.txt
    python scripts/make_tech_icons.py out.json   writes them as a mod's data/visuals file instead, to look at

An icon lies in -1..1 with y down. Everything in one is math; there are no pictures to edit. Levels I, II and III of a
technology share the icon under their common name.
"""
import json
import math
import re
import sys
from pathlib import Path

TAU = 2 * math.pi
cos, sin, sqrt, pi = math.cos, math.sin, math.sqrt, math.pi
WHITE, STEEL, DARK, INK, NIGHT = (255, 244, 255), (190, 203, 230), (84, 94, 146), (13, 16, 41), (13, 16, 41)
CRAFT, STATION, ORBITER, INDUSTRY, BIO, RESEARCH, GOLD = (159, 140, 255), (113, 205, 233), (255, 197, 116), (255, 146, 105), (124, 221, 162), (222, 154, 239), (255, 212, 123)
FIRE, SUN, BLUE, CYAN, LEAF, SOIL = (255, 122, 56), (255, 214, 102), (74, 134, 232), (90, 220, 255), (86, 200, 110), (146, 96, 66)
RED, SEA, ROCK, PINK, MAG, SKIN = (226, 74, 74), (32, 92, 148), (120, 112, 128), (240, 150, 170), (216, 90, 244), (240, 200, 170)


def spread(a, b, n):
    return [a + (b - a) * i / (n - 1) for i in range(n)]


def mix(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


class Icon:
    """a list of shapes, and where the next ones go: moved, scaled, turned and perhaps mirrored"""

    def __init__(self, shapes=None, x=0.0, y=0.0, s=1.0, a=0.0, flip=False):
        self.shapes, self.x, self.y, self.s, self.a, self.flip = [] if shapes is None else shapes, x, y, s, a, flip

    def spot(self, x, y):
        x, y = (-x if self.flip else x) * self.s, y * self.s
        return self.x + x * cos(self.a) - y * sin(self.a), self.y + x * sin(self.a) + y * cos(self.a)

    def at(self, x, y, s=1.0, turn=0.0, flip=False):
        x, y = self.spot(x, y)
        a = math.radians(turn)
        return Icon(self.shapes, x, y, self.s * s, self.a + (-a if self.flip else a), self.flip != flip)

    def put(self, part, x=0.0, y=0.0, s=1.0, turn=0.0, *more, flip=False, **named):
        part(self.at(x, y, s, turn, flip), *more, **named)
        return self

    def add(self, form, numbers, color, alpha=1.0, **more):
        n = [float(v) for v in numbers]
        if form in ("disc", "ring", "glow"):
            n = [*self.spot(n[0], n[1]), n[2] * self.s]
        else:
            n = [v for i in range(0, len(n), 2) for v in self.spot(n[i], n[i + 1])]
        if "width" in more:
            more["width"] = more["width"] * self.s
        if "from" in more:
            t = math.degrees(self.a)
            a, b = more["from"], more["to"]
            if self.flip:
                a, b = 180 - b, 180 - a
            more["from"], more["to"] = a + t, b + t
        self.shapes.append((form, n, tuple(color), alpha, more))
        return self

    def disc(self, cx, cy, r, color, alpha=1.0):
        return self.add("disc", (cx, cy, r), color, alpha)

    def glow(self, cx, cy, r, color, power=2.0, peak=1.0):
        return self.add("glow", (cx, cy, r), color, peak, power=power)

    def ring(self, r, w, color):
        return self.add("ring", (0, 0, r), color, width=w)

    def polygon(self, pts, color, alpha=1.0):
        return self.add("polygon", [v for p in pts for v in p], color, alpha)

    def curve(self, pts, w, color, alpha=1.0):
        return self.add("curve", [v for p in pts for v in p], color, alpha, width=w)

    # shorthand for what most icons are made of
    def line(self, x0, y0, x1, y1, w, color, alpha=1.0):
        return self.curve([(x0, y0), (x1, y1)], w, color, alpha)

    def box(self, x0, y0, x1, y1, color, alpha=1.0):
        return self.polygon([(x0, y0), (x1, y0), (x1, y1), (x0, y1)], color, alpha)

    def arc(self, cx, cy, r, w, color, a0=None, a1=None, alpha=1.0):
        return self.add("ring", (cx, cy, r), color, alpha, width=w, **({} if a0 is None else {"from": a0, "to": a1}))

    def oval(self, cx, cy, a, b, color, turn=0.0, alpha=1.0):
        return self.polygon(ell(cx, cy, a, b, math.radians(turn), n=40), color, alpha)

    def loop(self, cx, cy, a, b, w, color, turn=0.0, t0=0.0, t1=TAU):
        return self.curve(ell(cx, cy, a, b, math.radians(turn), t0, t1, 40), w, color)

    def rim(self, color):
        """the edge again, over what reaches past it"""
        return self.arc(0, 0, 1.45, 0.966, INK).ring(0.955, 0.09, color)


def badge(edge):
    return Icon().disc(0, 0, 0.98, NIGHT).ring(0.955, 0.09, edge)


ICONS = {}


def icon(name, edge, rim=False):
    def keep(draw):
        f = badge(edge)
        draw(f)
        if rim:
            f.rim(edge)
        key = re.sub("[^a-z0-9]+", "_", name.lower()).strip("_")
        assert key not in ICONS, key
        ICONS[key] = (name, f)
        return draw
    return keep


def ell(cx, cy, a, b, turn=0.0, t0=0.0, t1=TAU, n=48):
    return [(cx + a * cos(t) * cos(turn) - b * sin(t) * sin(turn), cy + a * cos(t) * sin(turn) + b * sin(t) * cos(turn)) for t in spread(t0, t1, n)]


def turned(pts, a, cx=0.0, cy=0.0):
    return [(cx + x * cos(a) - y * sin(a), cy + x * sin(a) + y * cos(a)) for x, y in pts]


def outline(half_width, x0, x1, n=28):
    """a shape mirrored about the X axis, from its half width at each x"""
    top = [(x, half_width(x)) for x in (x0 + (x1 - x0) * (1 - cos(pi * i / n)) / 2 for i in range(n + 1))]
    return top + [(x, -y) for x, y in reversed(top) if abs(y) > 1e-6]


def plume(length, width):
    # sqrt(u) opens the bell, (1 - u) closes the tail
    return lambda x: width * 2.6 * sqrt(max(0.0, -x / length)) * max(0.0, 1 + x / length)


def ring(f, cx, cy, r, w, c, a0=None, a1=None):
    return f.arc(cx, cy, r, w, c, a0, a1)


def box(f, x0, y0, x1, y1, c):
    return f.box(x0, y0, x1, y1, c)


def flame(f, cx, top, length, width, outer=FIRE, inner=SUN):
    for k, c in ((1, outer), (0.62, inner)):
        f.polygon([(cx + y * width * k, top - x * length * k) for x, y in outline(plume(1, 1), -1, 0)], c)
    return f


def fan(n, r, w, c, f, start=0.0, inner=0.0):
    for i in range(n):
        a = start + TAU * i / n
        f.curve([(inner * cos(a), inner * sin(a)), (r * cos(a), r * sin(a))], w, c)
    return f


def around(n, r, start=-90.0):
    """n places on a circle, with the way each faces"""
    return [(r * cos(math.radians(start + 360 * i / n)), r * sin(math.radians(start + 360 * i / n)), start + 360 * i / n) for i in range(n)]


# ---------------------------------------------------------------- parts, each about as big as -1..1

def rocket(f, body=STEEL, fins=CRAFT, fire=True, port=BLUE):
    if fire:
        flame(f, 0, 0.55, 0.6, 0.2)
    for s in (-1, 1):
        f.polygon([(s * 0.2, 0.0), (s * 0.56, 0.7), (s * 0.15, 0.5)], fins)
    f.polygon([(y, 0.58 - x) for x, y in outline(lambda x: 0.3 * sqrt(max(0.0, 1 - x / 1.58)) * (0.75 + 0.45 * x), 0, 1.58)], body)
    if port:
        f.disc(0, -0.2, 0.13, port)


def dart(f, c=WHITE):
    """a craft from above, nose along +X"""
    f.polygon([(1, 0), (-0.8, -0.62), (-0.42, 0), (-0.8, 0.62)], c)


def arrow(f, c, w=0.2):
    f.line(-1, 0, 0.5, 0, w, c).polygon([(1, 0), (0.35, -0.42), (0.35, 0.42)], c)


def chevron(f, c, w=0.24):
    f.curve([(-0.6, 0.35), (0, -0.35), (0.6, 0.35)], w, c)


def swing(f, c, a0, a1, r=0.9, w=0.12):
    """an arrow round a circle, clockwise from a0 to a1"""
    f.arc(0, 0, r, w, c, a0, a1)
    a = math.radians(a1)
    f.at(r * cos(a), r * sin(a), 2.4 * w, a1 + 90).polygon([(1, 0), (-0.1, -0.85), (-0.1, 0.85)], c)


def satellite(f, body=STEEL, panel=BLUE):
    for s in (-1, 1):
        f.box(s * 0.3, -0.26, s * 1, 0.26, panel).line(s * 0.65, -0.26, s * 0.65, 0.26, 0.05, INK)
    f.line(-0.34, 0, 0.34, 0, 0.1, STEEL).box(-0.22, -0.32, 0.22, 0.32, body)


def dish(f, c=STEEL, feed=FIRE):
    """a parabola looking along +X, its feed at the focus"""
    bowl = [(0.62 * y * y - 0.5, y) for y in spread(-0.9, 0.9, 24)]
    f.polygon(bowl, mix(c, DARK, 0.4)).curve(bowl, 0.13, c).line(-0.5, 0, 0.25, 0, 0.08, WHITE).disc(0.28, 0, 0.13, feed)


def waves(f, c, n=3, first=0.45, step=0.32, half=38, w=0.12):
    for i in range(n):
        f.arc(0, 0, first + step * i, w, mix(c, INK, 0.2 * i), -half, half)


def globe(f, sea=SEA, land=LEAF, edge=None):
    f.disc(0, 0, 1, sea).polygon(ell(-0.4, -0.35, 0.42, 0.3, 0.5), land).polygon(ell(0.4, 0.25, 0.34, 0.42, 0.4), land).polygon(ell(-0.35, 0.55, 0.2, 0.14), land)
    if edge:
        f.arc(0, 0, 1, 0.1, edge)


def moon(f, c=(178, 176, 190)):
    f.disc(0, 0, 1, c)
    for x, y, r in ((-0.35, -0.3, 0.26), (0.4, 0.05, 0.18), (-0.1, 0.5, 0.2), (0.3, -0.55, 0.13)):
        f.disc(x, y, r, mix(c, INK, 0.28))


def rock(f, c=ROCK, seed=0):
    pts = [((0.86 + 0.14 * sin(2.3 * i + seed) * cos(1.1 * i + 2 * seed)) * cos(TAU * i / 11), (0.8 + 0.2 * cos(3.7 * i + seed)) * sin(TAU * i / 11)) for i in range(11)]
    f.polygon(pts, c).disc(-0.3, -0.2, 0.2, mix(c, INK, 0.35)).disc(0.32, 0.24, 0.15, mix(c, INK, 0.35)).disc(0.2, -0.42, 0.1, mix(c, INK, 0.35))


def sun(f, c=SUN, rays=8):
    fan(rays, 1, 0.14, c, f, 0, 0.75)
    f.disc(0, 0, 0.55, c)


def star(f, c=WHITE, n=4, inner=0.2):
    f.polygon([((1 if i % 2 == 0 else inner) * sin(pi * i / n), -(1 if i % 2 == 0 else inner) * cos(pi * i / n)) for i in range(2 * n)], c)


def gear(f, cx=0.0, cy=0.0, r=1.0, n=9, c=STEEL, turn=0.0, hole=INK):
    pts = []
    for i in range(n):
        for k, q in ((-0.3, 0.8), (-0.17, 1), (0.17, 1), (0.3, 0.8)):
            a = turn + TAU * (i + k) / n
            pts.append((cx + r * q * cos(a), cy + r * q * sin(a)))
    return f.polygon(pts, c).disc(cx, cy, r * 0.4, hole)


def cog(f, c=STEEL, n=9, hole=INK):
    gear(f, 0, 0, 1, n, c, 0.0, hole)


def leaf(f, c=LEAF, vein=True):
    """from its stalk at 0, 0 to its tip at 1, 0"""
    f.polygon([(t, 0.36 * sin(pi * t ** 0.8)) for t in spread(0, 1, 16)] + [(t, -0.36 * sin(pi * t ** 0.8)) for t in spread(1, 0, 16)][1:-1], c)
    if vein:
        f.line(0, 0, 0.8, 0, 0.06, mix(c, INK, 0.4))


def sprout(f, c=LEAF):
    f.curve([(0, 1), (0.04, 0.4), (0, 0)], 0.13, mix(c, INK, 0.2)).put(leaf, 0, 0.1, 1, -40, c).put(leaf, 0, 0.3, 0.9, -145, c)


def wheat(f, c=SUN, stalk=(150, 170, 80)):
    f.line(0, 1, 0, -0.6, 0.09, stalk)
    for i in range(4):
        for s in (-1, 1):
            f.oval(s * 0.2, 0.2 - 0.27 * i, 0.22, 0.1, c, -s * 52)
    f.oval(0, -0.86, 0.1, 0.2, c)


def tree(f, c=LEAF):
    f.line(0, 1, 0, 0.1, 0.18, SOIL).disc(0, -0.35, 0.6, c).disc(-0.38, 0.0, 0.36, c).disc(0.38, 0.0, 0.36, c).disc(-0.15, -0.5, 0.2, mix(c, WHITE, 0.25))


def helix(f, a=CYAN, b=PINK, turns=1.5, w=0.13):
    ys = spread(-1, 1, 40)
    x = lambda y: 0.38 * sin(turns * pi * (y + 1))
    for i in range(2, 39, 4):
        f.line(x(ys[i]), ys[i], -x(ys[i]), ys[i], 0.07, DARK)
    f.curve([(x(y), y) for y in ys], w, a).curve([(-x(y), y) for y in ys], w, b)


def flask(f, liquid=CYAN, glass=STEEL):
    side = lambda y: 0.2 if y < -0.35 else 0.2 + 0.6 * (y + 0.35) / 1.2
    f.polygon([(-side(0.15) + 0.03, 0.15), (side(0.15) - 0.03, 0.15), (side(0.85) - 0.03, 0.85), (-side(0.85) + 0.03, 0.85)], liquid)
    f.curve([(-0.2, -0.9), (-0.2, -0.35), (-0.8, 0.85), (0.8, 0.85), (0.2, -0.35), (0.2, -0.9)], 0.12, glass).line(-0.32, -0.9, 0.32, -0.9, 0.12, glass)
    f.disc(-0.15, 0.5, 0.1, WHITE, 0.8).disc(0.2, 0.62, 0.07, WHITE, 0.8).disc(0.05, 0.3, 0.06, WHITE, 0.8)


def tube(f, liquid=CYAN, glass=STEEL):
    f.line(0, 0.1, 0, 0.68, 0.42, liquid).curve([(-0.27, -0.9), (-0.27, 0.68)] + ell(0, 0.68, 0.27, 0.27, 0, pi, 0, 12) + [(0.27, 0.68), (0.27, -0.9)], 0.11, glass).line(-0.4, -0.9, 0.4, -0.9, 0.12, glass)


def book(f, c=RESEARCH, page=WHITE):
    for s in (-1, 1):
        f.polygon([(0, 0.62), (s * 1, 0.42), (s * 1, -0.62), (0, -0.42)], c).polygon([(0, 0.48), (s * 0.88, 0.28), (s * 0.88, -0.62), (0, -0.42)], page)
        for i in range(3):
            f.line(s * 0.18, -0.2 + 0.2 * i, s * 0.7, -0.33 + 0.2 * i, 0.06, DARK)
    f.line(0, -0.42, 0, 0.6, 0.07, c)


def paper(f, c=WHITE, ink=DARK, lines=4):
    f.polygon([(-0.7, -0.95), (0.35, -0.95), (0.7, -0.6), (0.7, 0.95), (-0.7, 0.95)], c).polygon([(0.35, -0.95), (0.35, -0.6), (0.7, -0.6)], mix(c, ink, 0.45))
    for i in range(lines):
        f.line(-0.45, -0.4 + 0.3 * i, 0.45 if i % 3 != 2 else 0.1, -0.4 + 0.3 * i, 0.09, ink)


def chip(f, c=DARK, core=CYAN, pins=4, pin=STEEL):
    for i in range(pins):
        q = -0.5 + i / (pins - 1)
        f.line(q, -1, q, 1, 0.09, pin).line(-1, q, 1, q, 0.09, pin)
    f.box(-0.74, -0.74, 0.74, 0.74, c)
    if core:
        f.box(-0.4, -0.4, 0.4, 0.4, core)


def coin(f, c=SUN):
    f.disc(0, 0, 1, mix(c, FIRE, 0.45)).disc(0, 0, 0.8, c).put(star, 0, 0, 0.5, 0, mix(c, FIRE, 0.6), 4, 0.35)


def coins(f, n=3, c=SUN):
    for i in range(n):
        y = 0.6 - 0.38 * i
        f.oval(0, y + 0.18, 0.9, 0.34, mix(c, FIRE, 0.55)).oval(0, y, 0.9, 0.34, c)


def person(f, c=WHITE):
    f.disc(0, -0.52, 0.36, c).polygon(ell(0, 0.95, 0.72, 0.98, 0, pi, TAU, 20), c)


def house(f, c=STEEL, roof=INDUSTRY, lit=SUN):
    f.box(-0.65, -0.1, 0.65, 0.85, c).polygon([(-0.95, -0.05), (0, -0.9), (0.95, -0.05)], roof).box(-0.17, 0.3, 0.17, 0.85, DARK)
    f.box(-0.52, 0.12, -0.28, 0.38, lit).box(0.28, 0.12, 0.52, 0.38, lit)


def tower(f, w, h, c=STEEL, lit=SUN):
    """stands on y = 0"""
    f.box(-w, -h, w, 0, c)
    n = max(1, round(h / 0.24) - 1)
    for i in range(n):
        for s in (-1, 1):
            f.box(s * w * 0.5 - w * 0.22, -h + 0.1 + 0.24 * i, s * w * 0.5 + w * 0.22, -h + 0.21 + 0.24 * i, lit if (i * 3 + s) % 4 else DARK)


def skyline(f, c=STEEL, lit=SUN):
    for x, w, h in ((-0.72, 0.2, 0.7), (0.72, 0.2, 0.85), (-0.28, 0.22, 1.2), (0.26, 0.24, 1.55)):
        tower(f.at(x, 0), w, h, mix(c, DARK, 0.35) if abs(x) > 0.5 else c, lit)


def dome(f, c=CYAN, edge=BIO):
    """stands on y = 0"""
    f.add("polygon", [v for p in ell(0, 0, 1, 1, 0, pi, TAU, 32) for v in p], c, 0.28)
    f.curve(ell(0, 0, 1, 1, 0, pi, TAU, 32), 0.09, edge).loop(0, 0, 0.42, 1, 0.045, edge, 0, pi, TAU).line(-0.84, -0.52, 0.84, -0.52, 0.045, edge).line(-1.08, 0, 1.08, 0, 0.1, edge)


def lens(f, c=STEEL, glass=CYAN):
    """a magnifier; what it looks at goes at 0, 0"""
    f.line(0.62, 0.62, 1.15, 1.15, 0.28, c).disc(0, 0, 0.8, glass, 0.18).arc(0, 0, 0.8, 0.16, c)


def shield(f, c=BLUE, edge=STEEL):
    pts = [(0, -1), (0.42, -0.8), (0.85, -0.74), (0.85, 0.05), (0.68, 0.45), (0.38, 0.78), (0, 1)]
    pts += [(-x, y) for x, y in reversed(pts[1:-1])]
    f.polygon(pts, c)
    if edge:
        f.curve(pts + pts[:1], 0.13, edge)


def crate(f, c=INDUSTRY):
    f.box(-0.8, -0.8, 0.8, 0.8, c).curve([(-0.72, -0.72), (0.72, -0.72), (0.72, 0.72), (-0.72, 0.72), (-0.72, -0.72)], 0.14, mix(c, INK, 0.35)).line(-0.65, 0.65, 0.65, -0.65, 0.13, mix(c, INK, 0.35))


def bolt(f, c=SUN):
    f.polygon([(0.25, -1), (-0.6, 0.15), (-0.05, 0.15), (-0.25, 1), (0.6, -0.2), (0.05, -0.2)], c)


def flake(f, c=WHITE, w=0.11):
    for i in range(6):
        g = f.at(0, 0, 1, 60 * i)
        g.line(0, 0, 0.95, 0, w, c).curve([(0.85, -0.28), (0.58, 0), (0.85, 0.28)], w, c)


def eye(f, c=WHITE, iris=CYAN):
    lid = [(x, 0.62 * (1 - x * x)) for x in spread(-1, 1, 24)]
    f.polygon(lid + [(x, -y) for x, y in reversed(lid[1:-1])], c).disc(0, 0, 0.42, iris).disc(0, 0, 0.2, INK).disc(-0.12, -0.14, 0.08, WHITE)


def drop(f, c=CYAN):
    """its point up"""
    f.polygon([(0.66 * sin(t) * sin(t / 2), -cos(t)) for t in spread(0, TAU, 40)][:-1], c).arc(0, 0.3, 0.34, 0.1, mix(c, WHITE, 0.6), 60, 140)


def heart(f, c=RED):
    f.polygon([(0.062 * 16 * sin(t) ** 3, -0.062 * (13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t))) for t in spread(0, TAU, 48)][:-1], c)


def ripple(f, c=CYAN, w=0.14, n=2, phase=0.0):
    """one line of sea"""
    f.curve([(x, 0.16 * sin(n * pi * x + phase)) for x in spread(-1, 1, 36)], w, c)


def arm(f, c=INDUSTRY, joint=DARK):
    """a robot's arm: its foot at 0, 1 and its hand at 0.8, -0.1"""
    f.box(-0.4, 0.8, 0.4, 1, STEEL).line(0, 0.8, -0.3, -0.1, 0.26, c).line(-0.3, -0.1, 0.45, -0.6, 0.22, c).line(0.45, -0.6, 0.72, -0.3, 0.16, STEEL)
    f.curve([(0.5, -0.12), (0.62, -0.32), (0.84, -0.28), (0.92, -0.06)], 0.1, STEEL)
    for x, y in ((0, 0.78), (-0.3, -0.1), (0.45, -0.6)):
        f.disc(x, y, 0.15, joint)


def brain(f, c=PINK, fold=(178, 84, 112)):
    f.polygon([((0.8 + 0.09 * abs(sin(3.5 * t))) * sin(t), -(0.78 + 0.09 * abs(sin(3.5 * t))) * cos(t)) for t in spread(0, TAU, 80)][:-1], c).line(0, -0.72, 0, 0.72, 0.07, fold)
    for s in (-1, 1):
        for y, w in ((-0.4, 0.4), (0, 0.55), (0.4, 0.42)):
            f.curve([(s * (0.14 + w * t), y + 0.08 * sin(9 * t)) for t in spread(0, 1, 16)], 0.07, fold)


def station(f, c=STEEL, panel=BLUE):
    for s in (-1, 1):
        for y in (-0.42, 0.42):
            f.box(s * 0.45, y - 0.2, s * 1, y + 0.2, panel)
        f.line(s * 0.72, -0.42, s * 0.72, 0.42, 0.07, c)
    f.line(-0.72, 0, 0.72, 0, 0.12, c).line(0, -0.62, 0, 0.62, 0.36, c).disc(0, -0.4, 0.09, SUN).disc(0, 0.4, 0.09, SUN).line(-0.18, 0, 0.18, 0, 0.09, DARK)


def tick(f, c=LEAF, w=0.24):
    f.curve([(-0.62, 0.05), (-0.18, 0.5), (0.68, -0.48)], w, c)


def clock(f, face=WHITE, edge=STEEL, hand=INK):
    f.disc(0, 0, 0.92, face).arc(0, 0, 0.92, 0.15, edge).line(0, 0, 0, -0.58, 0.12, hand).line(0, 0, 0.38, 0.2, 0.12, hand).disc(0, 0, 0.1, hand)


def gem(f, c=MAG):
    f.polygon([(-0.55, -0.7), (0.55, -0.7), (1, -0.15), (0, 0.95), (-1, -0.15)], c).polygon([(-0.55, -0.7), (0.55, -0.7), (0.36, -0.15), (-0.36, -0.15)], mix(c, WHITE, 0.55))
    f.polygon([(-0.36, -0.15), (0.36, -0.15), (0, 0.95)], mix(c, WHITE, 0.25)).polygon([(0.36, -0.15), (1, -0.15), (0, 0.95)], mix(c, INK, 0.25))


def crystal(f, c=MAG):
    for x, h, a in ((-0.35, 0.8, -24), (0.38, 0.9, 22), (0, 1.5, 0)):
        g = f.at(x * 0.6, 0.8, 1, a)
        g.polygon([(-0.24, 0), (-0.24, -h + 0.2), (0, -h - 0.1), (0.24, -h + 0.2), (0.24, 0)], c).polygon([(0, 0), (0, -h - 0.1), (0.24, -h + 0.2), (0.24, 0)], mix(c, INK, 0.3))


def atom(f, c=CYAN, core=FIRE, w=0.08):
    for a in (0, 60, 120):
        f.loop(0, 0, 0.95, 0.34, w, c, a)
    f.disc(0, 0, 0.18, core).disc(0.95, 0, 0.1, WHITE).disc(-0.475, 0.823, 0.1, WHITE).disc(-0.475, -0.823, 0.1, WHITE)


def cloud(f, c=STEEL):
    f.disc(-0.5, 0.12, 0.36, c).disc(0.5, 0.14, 0.34, c).disc(-0.08, -0.16, 0.5, c).box(-0.5, 0.1, 0.5, 0.48, c)


def bulb(f, c=SUN):
    f.disc(0, -0.25, 0.68, c).polygon([(-0.42, 0.2), (0.42, 0.2), (0.3, 0.55), (-0.3, 0.55)], c).line(-0.24, 0.66, 0.24, 0.66, 0.13, STEEL).line(-0.16, 0.85, 0.16, 0.85, 0.13, STEEL).curve([(-0.2, 0.5), (-0.24, -0.1), (0, 0.08), (0.24, -0.1), (0.2, 0.5)], 0.07, mix(c, FIRE, 0.7))


def bars(f, c=LEAF, n=4):
    for i in range(n):
        x = -0.75 + 1.5 * i / (n - 1)
        f.box(x - 0.17, 0.8 - 0.35 - 0.36 * i, x + 0.17, 0.8, mix(c, INK, 0.35 - 0.35 * i / (n - 1)))


def tank(f, c=STEEL, band=CYAN):
    f.line(0, -0.45, 0, 0.45, 1.0, c).line(-0.44, -0.3, 0.44, -0.3, 0.1, band).line(-0.44, 0.3, 0.44, 0.3, 0.1, band).line(-0.22, -0.55, -0.22, 0.5, 0.1, mix(c, WHITE, 0.6))


def fish(f, c=CYAN):
    f.polygon(ell(0.1, 0, 0.72, 0.4), c).polygon([(-0.5, 0), (-1, -0.42), (-0.85, 0), (-1, 0.42)], c).disc(0.5, -0.08, 0.08, INK).arc(0.2, 0, 0.3, 0.07, mix(c, INK, 0.4), -60, 60)


def mushroom(f, c=RED, stem=(236, 224, 204)):
    f.polygon([(-0.2, 0.05), (0.2, 0.05), (0.28, 0.95), (-0.28, 0.95)], stem).polygon(ell(0, 0.1, 0.95, 1, 0, pi, TAU, 30), c)
    for x, y, r in ((-0.45, -0.25, 0.15), (0.1, -0.55, 0.17), (0.5, -0.18, 0.13)):
        f.disc(x, y, r, WHITE)


def cross(f, c=WHITE):
    f.box(-0.28, -0.85, 0.28, 0.85, c).box(-0.85, -0.28, 0.85, 0.28, c)


def ringed(f, c=(214, 178, 128), band=ORBITER):
    f.loop(0, 0, 1.0, 0.27, 0.13, band, -18, pi, TAU).disc(0, 0, 0.56, c).line(-0.5, -0.12, 0.5, -0.24, 0.1, mix(c, INK, 0.25)).loop(0, 0, 1.0, 0.27, 0.13, band, -18, 0, pi)


def hole(f, c=FIRE):
    """a black hole with its disc"""
    f.glow(0, 0, 1, c, 1.3, 0.7).oval(0, 0, 1, 0.24, mix(c, SUN, 0.5)).disc(0, 0, 0.44, INK).arc(0, 0, 0.46, 0.08, SUN).polygon(ell(0, 0.02, 0.95, 0.2, 0, 0, pi, 24) + ell(0, 0.02, 0.6, 0.06, 0, pi, 0, 16), mix(c, SUN, 0.7))


def freighter(f, c=STEEL, load=INDUSTRY):
    """nose along +X"""
    f.line(-0.8, 0, 0.6, 0, 0.14, c).polygon([(0.55, -0.26), (0.8, -0.2), (1, 0), (0.8, 0.2), (0.55, 0.26)], c).box(-1, -0.24, -0.72, 0.24, c)
    for i in range(3):
        f.box(-0.62 + 0.38 * i, -0.34, -0.3 + 0.38 * i, 0.34, load if i % 2 == 0 else mix(load, WHITE, 0.4))


def warship(f, c=STEEL, trim=RED):
    f.polygon([(1, 0), (0.2, -0.22), (-0.35, -0.24), (-0.75, -0.6), (-0.85, -0.2), (-0.85, 0.2), (-0.75, 0.6), (-0.35, 0.24), (0.2, 0.22)], c).line(-0.6, 0, 0.55, 0, 0.12, trim).disc(-0.1, -0.13, 0.08, DARK).disc(-0.1, 0.13, 0.08, DARK).glow(-1, 0, 0.35, CYAN, 1.2)


def pickaxe(f, c=STEEL):
    f.line(0, -0.6, 0, 1, 0.16, SOIL).polygon(ell(0, 0.25, 1, 1.05, 0, pi + 0.35, TAU - 0.35, 20) + ell(0, 0.1, 1, 0.68, 0, TAU - 0.5, pi + 0.5, 20), c)


def cable(f, x0, y0, x1, y1, sag, w, c):
    f.curve([(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t + sag * 4 * t * (1 - t)) for t in spread(0, 1, 16)], w, c)


def ground(f, y, c, depth=None):
    """everything under y, inside the edge"""
    a = math.asin(max(-1, min(1, y / 0.9)))
    f.polygon(ell(0, 0, 0.9, 0.9, 0, a, pi - a, 32), c)


def limb(f, c=SEA, edge=CYAN, y=1.35, r=0.85, w=0.05):
    """the edge of a world below"""
    f.disc(0, y, r, c).arc(0, y, r, w, edge)


def hexes(rings, r):
    out = []
    for q in range(-rings, rings + 1):
        for s in range(max(-rings, -q - rings), min(rings, -q + rings) + 1):
            out.append((r * 1.5 * q, r * sqrt(3) * (s + q / 2)))
    return out


def hexagon(x, y, r, turn=0.0):
    return [(x + r * cos(TAU * i / 6 + turn), y + r * sin(TAU * i / 6 + turn)) for i in range(6)]


def bell(f, c=STEEL, deep=DARK):
    """an engine's bell, its throat at 0, -1 and its mouth at y = 1"""
    side = [(0.22 + 0.5 * sqrt(t), -1 + 2 * t) for t in spread(0, 1, 14)]
    f.polygon(side + [(-x, y) for x, y in reversed(side)], c)
    for t in (0.35, 0.65):
        w = 0.22 + 0.5 * sqrt(t)
        f.line(-w, -1 + 2 * t, w, -1 + 2 * t, 0.07, deep)


# ---------------------------------------------------------------- the first ones, a few from each branch

def fan_at(f, x, y, n, r):
    for i in range(n):
        a = TAU * i / n - math.pi / 2
        f.disc(x + r * 0.8 * cos(a), y + r * 0.8 * sin(a), r * 0.5, INK)


@icon("Chemical Rockets", CRAFT)
def _(f):
    flame(f, 0, 0.3, 0.55, 0.2, FIRE, SUN)
    for s in (-1, 1):
        f.polygon([(s * 0.15, 0.0), (s * 0.4, 0.42), (s * 0.12, 0.3)], CRAFT)
    f.polygon([(y, 0.32 - x) for x, y in outline(lambda x: 0.22 * sqrt(max(0, 1 - x / 1.02)) * (0.72 + 0.6 * x), 0, 1.02)], STEEL)
    ring(f.disc(0, -0.24, 0.1, BLUE), 0, -0.24, 0.1, 0.045, DARK)


@icon("Ion Drives", CRAFT)
def _(f):
    for i in range(5):  # beams through the holes of a charged grid
        y = -0.36 + 0.18 * i
        f.curve([(-0.05, y), (0.62 - 0.12 * abs(i - 2), y * 0.9)], 0.055, mix(CYAN, WHITE, 0.45)).glow(0.08, y, 0.2, CYAN, 1.4, 0.6)
    box(f, -0.62, -0.34, -0.3, 0.34, STEEL)
    box(f, -0.3, -0.48, -0.2, 0.48, DARK)
    for x in (-0.14, -0.02):
        for i in range(6):
            f.curve([(x, -0.45 + 0.18 * i - 0.045), (x, -0.45 + 0.18 * i + 0.045)], 0.06, CRAFT)
    f.disc(-0.46, 0, 0.09, CYAN)


@icon("Nuclear Thermal Rockets", CRAFT)
def _(f):
    flame(f, 0, 0.42, 0.42, 0.21, CYAN, WHITE)
    bell = [(0.12 + 0.24 * sqrt(t), 0.12 + 0.34 * t) for t in spread(0, 1, 16)]
    f.polygon(bell + [(-x, y) for x, y in reversed(bell)], STEEL)
    f.disc(0, -0.26, 0.42, DARK)
    ring(f, 0, -0.26, 0.42, 0.06, STEEL)
    for i in range(3):  # the trefoil, as it is really drawn: blades of 60 degrees from 1.5 to 5 times the hub
        a = -pi / 2 + TAU * (i + 0.5) / 3
        f.polygon(ell(0, -0.26, 0.32, 0.32, 0, a - pi / 6, a + pi / 6, 12) + ell(0, -0.26, 0.1, 0.1, 0, a + pi / 6, a - pi / 6, 6), SUN)
    f.disc(0, -0.26, 0.065, SUN)


@icon("Jump Drive", CRAFT)
def _(f):
    for x, s, c in ((-0.42, 1, CRAFT), (0.42, -1, CYAN)):  # two mouths of one throat
        for k in range(4):
            f.curve(ell(x + s * 0.12 * k, 0, 0.17 - 0.035 * k, 0.56 * math.exp(-0.42 * k)), 0.05, mix(c, INK, 0.18 * k))
    f.glow(0, 0, 0.34, WHITE, 1.3)
    f.polygon([(0.2, 0), (-0.13, -0.11), (-0.06, 0), (-0.13, 0.11)], WHITE)


@icon("Orbital Station", STATION, True)
def _(f):
    f.disc(0, 1.35, 0.85, (32, 78, 140)).add("ring", (0, 1.35, 0.85), STATION, width=0.05, **{"from": 200, "to": 340})
    for s in (-1, 1):
        box(f, s * 0.3, -0.4, s * 0.72, 0.06, BLUE)
        for k in range(1, 3):
            f.curve([(s * (0.3 + 0.14 * k), -0.4), (s * (0.3 + 0.14 * k), 0.06)], 0.025, INK)
        f.curve([(s * 0.3, -0.17), (s * 0.72, -0.17)], 0.025, INK)
    f.curve([(-0.32, -0.17), (0.32, -0.17)], 0.08, STEEL)
    f.curve([(0, -0.52), (0, 0.24)], 0.24, STEEL).curve([(-0.12, -0.17), (0.12, -0.17)], 0.05, DARK)
    f.disc(0, -0.42, 0.055, SUN).disc(0, 0.08, 0.055, SUN)
    ring(f, 0, 1.35, 0.94, 0.02, STATION, 215, 325)


@icon("Ring Habitat", STATION)
def _(f):
    fan(6, 0.52, 0.06, DARK, f, TAU / 12)
    f.ring(0.58, 0.2, STEEL).ring(0.53, 0.07, LEAF)
    for i in range(12):
        a = TAU * i / 12
        f.disc(0.635 * cos(a), 0.635 * sin(a), 0.028, SUN)
    f.disc(0, 0, 0.17, STEEL).disc(0, 0, 0.09, STATION)


@icon("Dyson Collector", STATION)
def _(f):
    f.glow(0, 0, 0.8, SUN, 1.6).disc(0, 0, 0.24, WHITE)
    for k, r in enumerate((0.45, 0.7)):
        n = 6 + 4 * k
        for i in range(n):
            a = TAU * i / n + 0.26 * k
            f.polygon(turned([(-0.05, -0.12), (0.05, -0.12), (0.05, 0.12), (-0.05, 0.12)], a, r * cos(a), r * sin(a)), BLUE)
            f.polygon(turned([(-0.05, -0.12), (-0.02, -0.12), (-0.02, 0.12), (-0.05, 0.12)], a, r * cos(a), r * sin(a)), mix(SUN, WHITE, 0.4))


@icon("Space Elevator", STATION, True)
def _(f):
    f.disc(0, 1.05, 0.62, (32, 92, 128)).add("ring", (0, 1.05, 0.62), LEAF, width=0.07)
    f.curve([(0, 0.46), (0, -0.6)], 0.045, WHITE)
    f.disc(0, -0.62, 0.15, STEEL).disc(0, -0.62, 0.07, DARK)
    for y, w in ((-0.2, 0.13), (0.2, 0.13)):
        f.polygon([(-w, y - 0.09), (w, y - 0.09), (w, y + 0.09), (-w, y + 0.09)], SUN if y < 0 else STATION)
    for s in (-1, 1):
        f.curve([(s * 0.28 - 0.08, -0.12), (s * 0.28, -0.22), (s * 0.28 + 0.08, -0.12)], 0.05, STATION)
        f.curve([(s * 0.28 - 0.08, 0.04), (s * 0.28, -0.06), (s * 0.28 + 0.08, 0.04)], 0.05, mix(STATION, INK, 0.45))


@icon("Survey Satellites", ORBITER, True)
def _(f):
    f.disc(0, 0.85, 0.7, (120, 84, 60))
    f.add("polygon", (0, -0.22, 0.42, 0.42, -0.42, 0.42), SUN, 0.35)
    for x, r in ((-0.3, 0.06), (0.1, 0.09), (0.36, 0.05)):
        f.disc(x, 0.5 + 0.35 * x * x, r, (92, 62, 46))
    for i in range(3):
        f.curve(ell(0, -0.3, 0.3 + 0.18 * i, 0.3 + 0.18 * i, 0, pi / 2 - 0.5, pi / 2 + 0.5, 12), 0.035, SUN)
    for s in (-1, 1):
        box(f, s * 0.18, -0.55, s * 0.6, -0.29, BLUE)
        f.curve([(s * 0.39, -0.55), (s * 0.39, -0.29)], 0.03, INK)
    f.curve([(-0.2, -0.42), (0.2, -0.42)], 0.05, STEEL)
    box(f, -0.13, -0.58, 0.13, -0.26, STEEL)


@icon("Comm Relays", ORBITER)
def _(f):
    f.curve([(-0.34, 0.3), (-0.34, 0.64)], 0.09, DARK).curve([(-0.56, 0.64), (-0.12, 0.64)], 0.08, DARK)
    bowl = turned([(x, 1.1 * x * x) for x in spread(-0.5, 0.5, 24)], TAU * 5 / 8, -0.36, 0.28)  # a parabola, its feed at the focus
    f.polygon(bowl, mix(STEEL, DARK, 0.35)).curve(bowl, 0.07, STEEL)
    f.curve([(-0.36, 0.28), (-0.06, -0.02)], 0.04, WHITE).disc(-0.06, -0.02, 0.07, FIRE)
    for i in range(3):
        ring(f, -0.06, -0.02, 0.26 + 0.18 * i, 0.07, mix(ORBITER, INK, 0.2 * i), -78, -12)


@icon("Deep Space Telescope", ORBITER)
def _(f):
    for i in range(18):  # mirror segments in two rings, the middle left open
        q = [(1, 0), (0.5, 0.866), (-0.5, 0.866), (-1, 0), (-0.5, -0.866), (0.5, -0.866)]
        if i < 6:
            x, y = q[i]
        else:
            a, b, k = q[(i - 6) // 2], q[((i - 6) // 2 + 1) % 6], (i - 6) % 2
            x, y = 2 * a[0] + (b[0] - a[0]) * k, 2 * a[1] + (b[1] - a[1]) * k
        f.polygon([(0.255 * x + 0.137 * sin(TAU * j / 6), 0.255 * y - 0.137 * cos(TAU * j / 6)) for j in range(6)], mix(SUN, (214, 134, 52), 0.5 + 0.45 * (0.6 * x + 0.8 * y) / 2))
    for a in (-pi / 2, pi / 6, 5 * pi / 6):
        f.curve([(0, 0), (0.7 * cos(a), 0.7 * sin(a))], 0.03, DARK)
    f.disc(0, 0, 0.1, DARK)
    for x, y, r in ((0.3, -0.36, 0.2),):
        f.glow(x, y, r, WHITE, 2).polygon([(x, y - r), (x + 0.03, y - 0.03), (x + r, y), (x + 0.03, y + 0.03), (x, y + r), (x - 0.03, y + 0.03), (x - r, y), (x - 0.03, y - 0.03)], WHITE)


@icon("Terraforming Array", ORBITER)
def _(f):
    f.disc(0, 0.06, 0.56, (176, 96, 62))
    f.disc(-0.28, -0.12, 0.09, (142, 74, 50)).disc(-0.36, 0.22, 0.07, (142, 74, 50)).disc(-0.12, 0.38, 0.06, (142, 74, 50))
    edge = lambda y: 0.09 * sin(5 * y)  # where the change has got to
    ys = spread(-0.558, 0.558, 40)
    f.polygon([(edge(y), 0.06 + y) for y in ys] + [(sqrt(max(0, 0.56 ** 2 - y * y)), 0.06 + y) for y in reversed(ys)], (44, 120, 200))
    f.polygon(ell(0.28, -0.12, 0.17, 0.12, 0.6), LEAF).polygon(ell(0.24, 0.3, 0.12, 0.09, -0.5), LEAF)
    ring(f, 0, 0.06, 0.62, 0.05, CYAN, -88, 88)
    f.curve([(0.1, -0.76), (0.06, -0.46)], 0.05, SUN).glow(0.06, -0.46, 0.22, SUN, 1.3)
    f.polygon([(-0.08, -0.82), (0.26, -0.82), (0.2, -0.71), (-0.02, -0.71)], STEEL)


@icon("Deep Core Mining", INDUSTRY, True)
def _(f):
    for y, r, c in ((0, 0, SOIL), (0.24, 0, (112, 68, 52)), (0.5, 0, (84, 46, 44))):  # the ground, deeper and darker
        a = math.asin((y + 0.02) / 0.9)
        f.polygon(ell(0, 0, 0.9, 0.9, 0, a, pi - a, 24), c)
    f.glow(0, 0.78, 0.46, FIRE, 1.1)
    f.polygon([(-0.18, -0.1), (0.18, -0.1), (0, 0.62)], STEEL)
    for i in range(4):  # the thread narrows with the bit
        y, w = 0.0 + 0.14 * i, 0.17 - 0.036 * i
        f.curve([(-w, y - 0.04), (w, y + 0.05)], 0.05, DARK)
    box(f, -0.25, -0.24, 0.25, -0.08, INDUSTRY)
    box(f, -0.09, -0.62, 0.09, -0.24, STEEL)
    for s in (-1, 1):
        f.curve([(s * 0.5, 0.0), (0, -0.62)], 0.05, INDUSTRY)


@icon("Automation", INDUSTRY)
def _(f):
    gear(f, -0.24, 0.2, 0.46, 10, INDUSTRY)
    gear(f, 0.36, -0.26, 0.31, 7, STEEL, 0.36)
    ring(f, 0, 0, 0.74, 0.055, CYAN, 185, 262)
    ring(f, 0, 0, 0.74, 0.055, CYAN, 5, 82)
    for a, s in ((math.radians(264), 1), (math.radians(84), 1)):
        x, y, b = 0.74 * cos(a), 0.74 * sin(a), a + pi / 2
        f.polygon([(x + 0.13 * cos(b), y + 0.13 * sin(b)), (x + 0.1 * cos(a), y + 0.1 * sin(a)), (x - 0.1 * cos(a), y - 0.1 * sin(a))], CYAN)
    f.disc(-0.24, 0.2, 0.09, CYAN)


@icon("Superconductors", INDUSTRY)
def _(f):
    for i in range(5):  # field lines pushed out of the cold disc: a magnet floats
        for s in (-1, 1):
            f.curve([(s * (0.06 + 0.12 * i + (0.52 - 0.1 * i) * math.exp(-((y - 0.2) / 0.2) ** 2)), y) for y in spread(-0.12, 0.55, 24) if (0.06 + 0.12 * i) < 0.6], 0.03, mix(CYAN, INK, 0.12 * i))
    box(f, -0.34, -0.44, 0.0, -0.18, (226, 74, 74))
    box(f, 0.0, -0.44, 0.34, -0.18, STEEL)
    f.polygon(ell(0, 0.24, 0.46, 0.12), (44, 62, 110)).polygon(ell(0, 0.18, 0.46, 0.12), mix(CYAN, WHITE, 0.4))
    f.glow(0, 0.02, 0.34, CYAN, 1.5, 0.8)


@icon("Molecular Assemblers", INDUSTRY)
def _(f):
    atoms = [(-0.36, 0.42), (0, 0.42), (0.36, 0.42), (-0.18, 0.14), (0.18, 0.14)]
    for i, j in ((0, 1), (1, 2), (0, 3), (3, 1), (1, 4), (4, 2), (3, 4)):
        f.curve([atoms[i], atoms[j]], 0.05, DARK)
    for i, (x, y) in enumerate(atoms):
        f.disc(x, y, 0.13, INDUSTRY if i % 2 else CYAN).glow(x - 0.04, y - 0.04, 0.09, WHITE, 1.2)
    for s in (-1, 1):  # two arms set the next atom
        f.curve([(s * 0.56, -0.56), (s * 0.4, -0.22), (s * 0.13, -0.2)], 0.08, STEEL).disc(s * 0.4, -0.22, 0.075, DARK)
    f.disc(0, -0.2, 0.13, SUN).glow(-0.04, -0.24, 0.09, WHITE, 1.2)
    f.curve([(0, -0.02), (0, 0.02)], 0.03, SUN)


@icon("Crop Genetics", BIO)
def _(f):
    ys = spread(0.68, -0.05, 40)
    a, b = [[(s * 0.15 * sin(9 * (y - 0.68)), y) for y in ys] for s in (-1, 1)]
    for i in range(2, 38, 4):  # a stem that is a double helix
        f.curve([a[i], b[i]], 0.03, mix(BIO, INK, 0.35))
    f.curve(a, 0.06, LEAF).curve(b, 0.06, CYAN)
    for i in range(4):
        y = -0.06 - 0.15 * i
        for s in (-1, 1):
            f.polygon(ell(s * 0.13, y - 0.02, 0.13, 0.06, -s * 0.9, 0, TAU, 24), SUN)
    f.polygon(ell(0, -0.68, 0.06, 0.12), SUN).curve([(0, -0.05), (0, -0.6)], 0.035, (214, 160, 60))


@icon("Habitat Domes", BIO, True)
def _(f):
    f.polygon(ell(0, 0, 0.9, 0.9, 0, 0.36, pi - 0.36, 24), (112, 74, 66))
    f.add("polygon", [v for p in ell(0, 0.32, 0.62, 0.66, 0, pi, TAU, 32) for v in p], CYAN, 0.28)
    for x, h, w in ((-0.27, 0.26, 0.1), (0.02, 0.4, 0.11), (0.28, 0.2, 0.1)):
        box(f, x - w, 0.32 - h, x + w, 0.32, STEEL)
        for k in range(int(h / 0.12)):
            f.disc(x, 0.32 - h + 0.08 + 0.12 * k, 0.028, SUN)
    for x in (-0.46, 0.46):
        f.disc(x, 0.22, 0.08, LEAF).curve([(x, 0.22), (x, 0.32)], 0.03, SOIL)
    f.curve(ell(0, 0.32, 0.62, 0.66, 0, pi, TAU, 32), 0.05, BIO)
    f.curve(ell(0, 0.32, 0.26, 0.66, 0, pi, TAU, 32), 0.025, BIO)
    f.curve([(-0.52, -0.04), (0.52, -0.04)], 0.025, BIO)
    f.curve([(-0.66, 0.33), (0.66, 0.33)], 0.06, BIO)


@icon("Vaccines", BIO)
def _(f):
    fan(10, 0.44, 0.045, (226, 92, 110), f, 0.0, 0.2)  # a virus, held by antibodies
    for i in range(10):
        a = TAU * i / 10
        f.disc(0.44 * cos(a), 0.44 * sin(a), 0.055, (226, 92, 110))
    f.disc(0, 0, 0.29, (186, 62, 88)).disc(-0.08, -0.08, 0.06, (226, 92, 110)).disc(0.11, 0.03, 0.045, (226, 92, 110)).disc(-0.02, 0.13, 0.04, (226, 92, 110))
    for i in range(5):  # each antibody is a Y, its arms round one spike
        a = TAU * i / 5
        at = lambda r, w: (r * cos(a) - w * sin(a), r * sin(a) + w * cos(a))
        f.curve([at(0.8, 0), at(0.64, 0)], 0.055, BIO).curve([at(0.48, -0.13), at(0.64, 0), at(0.48, 0.13)], 0.055, BIO)


@icon("Neural Interfaces", BIO)
def _(f):
    for s in (-1, 1):  # half a brain, half a circuit
        if s < 0:
            f.polygon([(min(0, -0.03 - (0.5 + 0.06 * abs(sin(3.5 * t))) * sin(t)), -0.06 - (0.5 + 0.06 * abs(sin(3.5 * t))) * cos(t)) for t in spread(0, pi, 64)], (240, 150, 170))
            for y, w in ((-0.3, 0.26), (-0.06, 0.36), (0.2, 0.28)):
                f.curve([(-0.08 - w * t, y + 0.05 * sin(9 * t)) for t in spread(0, 1, 20)], 0.04, (178, 84, 112))
        else:
            for y, w in ((-0.42, 0.2), (-0.24, 0.44), (-0.06, 0.32), (0.12, 0.46), (0.3, 0.22)):
                k = 0.08 if y < 0 else -0.08
                f.curve([(0.06, y), (w * 0.5, y), (w * 0.5 + 0.08, y - k), (w + 0.06, y - k)], 0.04, CYAN).disc(w + 0.06, y - k, 0.05, CYAN)
    f.curve([(0, -0.6), (0, 0.66)], 0.05, WHITE)
    f.glow(0, -0.06, 0.3, WHITE, 2, 0.8)


@icon("Universities", RESEARCH)
def _(f):
    f.polygon([(-0.62, -0.2), (0, -0.58), (0.62, -0.2)], RESEARCH).disc(0, -0.33, 0.08, INK)
    box(f, -0.56, -0.18, 0.56, -0.09, STEEL)
    for i in range(4):
        x = -0.42 + 0.28 * i
        f.polygon([(x - 0.065, -0.05), (x + 0.065, -0.05), (x + 0.08, 0.34), (x - 0.08, 0.34)], STEEL)
        f.curve([(x, 0.0), (x, 0.3)], 0.02, DARK)
    box(f, -0.56, 0.36, 0.56, 0.44, STEEL)
    box(f, -0.66, 0.46, 0.66, 0.54, RESEARCH)


@icon("Particle Physics Labs", RESEARCH)
def _(f):
    f.ring(0.7, 0.05, DARK).ring(0.52, 0.035, DARK)
    for i, (k, c) in enumerate(((2.6, CYAN), (-2.0, SUN), (1.2, RESEARCH), (-3.6, (124, 221, 162)), (0.5, WHITE), (-0.8, FIRE), (3.2, RESEARCH), (-1.5, CYAN))):
        a = TAU * i / 8 + 0.2  # tracks bend in the magnet: tightly when slow, either way by charge
        f.curve([(r * cos(a + k * r * r * 0.7), r * sin(a + k * r * r * 0.7)) for r in spread(0, 0.66, 28)], 0.04, c)
    f.glow(0, 0, 0.26, WHITE, 1.1)


@icon("Quantum Simulation", RESEARCH)
def _(f):
    f.glow(0, 0, 0.62, RESEARCH, 1.2, 0.35).ring(0.6, 0.05, RESEARCH)  # a Bloch sphere: one qubit
    f.curve(ell(0, 0, 0.6, 0.19), 0.035, mix(RESEARCH, INK, 0.35)).curve(ell(0, 0, 0.19, 0.6), 0.03, mix(RESEARCH, INK, 0.55))
    f.curve([(0, 0.6), (0, -0.6)], 0.03, STEEL)
    f.disc(0, -0.6, 0.065, WHITE).disc(0, 0.6, 0.065, WHITE)
    f.curve([(0, 0), (0.3, -0.36)], 0.065, CYAN).polygon(turned([(0.15, 0), (-0.05, -0.1), (-0.05, 0.1)], math.atan2(-0.36, 0.3), 0.32, -0.385), CYAN)
    ring(f, 0, 0, 0.24, 0.035, SUN, -90, -50)
    f.disc(0, 0, 0.06, CYAN)


@icon("Unified Field Theory", RESEARCH)
def _(f):
    for i, c in enumerate(((255, 120, 110), CYAN, SUN, LEAF)):  # four forces, one source
        a = TAU * i / 4 + TAU / 8
        pts = [(r * cos(a + 1.5 * (r - 0.62)), r * sin(a + 1.5 * (r - 0.62))) for r in spread(0.1, 0.56, 24)]
        f.curve(pts, 0.07, c)
        x, y = 0.62 * cos(a), 0.62 * sin(a)
        f.disc(x, y, 0.15, c)
        if i == 0: fan_at(f, x, y, 3, 0.08)          # strong: three quarks
        elif i == 1: f.curve([(x - 0.1, y), (x - 0.03, y - 0.06), (x + 0.03, y + 0.06), (x + 0.1, y)], 0.04, INK)  # light
        elif i == 2: f.curve([(x - 0.08, y), (x + 0.08, y)], 0.04, INK).curve([(x, y - 0.08), (x, y + 0.08)], 0.04, INK)  # charge
        else: f.curve([(x, y - 0.08), (x, y + 0.07)], 0.04, INK).curve([(x - 0.06, y + 0.01), (x, y + 0.08), (x + 0.06, y + 0.01)], 0.04, INK)  # weight
    f.glow(0, 0, 0.34, WHITE, 1.1).disc(0, 0, 0.13, WHITE)


# ---------------------------------------------------------------- spacecraft

@icon("Reusable Boosters", CRAFT)
def _(f):
    f.put(rocket, 0, -0.02, 0.56, 0, fire=False)
    for s in (-1, 1):
        f.line(s * 0.1, 0.26, s * 0.3, 0.52, 0.05, STEEL).line(s * 0.22, 0.53, s * 0.38, 0.53, 0.05, STEEL)
    flame(f, 0, 0.3, 0.24, 0.08)
    f.put(swing, 0, 0, 0.76, 0, LEAF, 120, 240, 0.92, 0.08).put(swing, 0, 0, 0.76, 0, LEAF, -60, 60, 0.92, 0.08)


@icon("Guidance Computers", CRAFT)
def _(f):
    f.put(chip, 0, 0, 0.62, 0, core=None).curve([(-0.34, 0.3), (-0.2, 0.02), (0.02, -0.14), (0.24, -0.2)], 0.05, CYAN).put(dart, 0.26, -0.21, 0.13, -12)
    f.arc(-0.12, 0.1, 0.14, 0.035, SUN).disc(-0.34, 0.3, 0.05, SUN)


@icon("Fusion Torch", CRAFT)
def _(f):
    flame(f, 0, 0.02, 0.8, 0.24, MAG, WHITE)
    f.glow(0, -0.25, 0.6, CYAN, 1.4, 0.8).oval(0, -0.25, 0.56, 0.25, STEEL).oval(0, -0.27, 0.42, 0.14, INK).loop(0, -0.27, 0.45, 0.16, 0.07, MAG)
    for i in range(9):
        a = TAU * i / 9
        f.line(0.38 * cos(a), -0.26 + 0.12 * sin(a), 0.6 * cos(a), -0.25 + 0.28 * sin(a), 0.06, DARK)


@icon("Antimatter Catapult", CRAFT)
def _(f):
    for i in range(5):
        x = -0.6 + 0.24 * i
        f.loop(x, 0.32 - 0.17 * i, 0.07, 0.24, 0.06, mix(CRAFT, CYAN, i / 4), 20)
    f.line(-0.7, 0.36, 0.36, -0.38, 0.03, WHITE)
    f.glow(0.46, -0.44, 0.42, MAG, 1.3).disc(0.46, -0.44, 0.16, mix(MAG, WHITE, 0.3)).line(0.39, -0.44, 0.53, -0.44, 0.045, INK)


@icon("Cryo-Sleep", CRAFT)
def _(f):
    f.line(0, -0.34, 0, 0.36, 0.72, DARK).line(0, -0.34, 0, 0.36, 0.58, (120, 200, 236)).put(person, 0, 0.18, 0.34, 0, WHITE)
    f.put(flake, 0.0, -0.4, 0.15).line(-0.2, -0.3, -0.2, 0.3, 0.04, WHITE).put(flake, 0.58, -0.36, 0.15, 0, CYAN).put(flake, -0.58, 0.36, 0.15, 0, CYAN)


@icon("Transfer Autopilot", CRAFT)
def _(f):
    f.glow(0, 0, 0.34, SUN, 1.2).disc(0, 0, 0.11, SUN).arc(0, 0, 0.32, 0.03, DARK).arc(0, 0, 0.68, 0.03, DARK)
    f.loop(0.18, 0, 0.5, 0.466, 0.055, CYAN, 0, pi, TAU)  # half an ellipse, from one orbit to the other, the sun at its focus
    f.disc(-0.32, 0, 0.09, BLUE).disc(0.68, 0, 0.11, INDUSTRY).put(dart, 0.27, -0.462, 0.13, 8)


@icon("Composite Hulls", CRAFT)
def _(f):
    for i in range(5):
        for j in range(5):
            x, y = -0.44 + 0.22 * i, -0.44 + 0.22 * j
            if (i + j) % 2:
                f.box(x - 0.14, y - 0.08, x + 0.14, y + 0.08, CRAFT)
            else:
                f.box(x - 0.08, y - 0.14, x + 0.08, y + 0.14, STEEL)


@icon("Staged Boosters", CRAFT)
def _(f):
    g = f.at(0, 0, 1, 32)
    g.polygon([(0, -0.78), (0.13, -0.5), (0.13, -0.3), (-0.13, -0.3), (-0.13, -0.5)], WHITE).box(-0.13, -0.18, 0.13, 0.12, STEEL).box(-0.16, 0.24, 0.16, 0.6, CRAFT)
    g.polygon([(-0.08, -0.3), (0.08, -0.3), (0.11, -0.22), (-0.11, -0.22)], DARK).polygon([(-0.08, 0.12), (0.08, 0.12), (0.12, 0.2), (-0.12, 0.2)], DARK)
    flame(g, 0, -0.22, 0.14, 0.06)
    f.put(swing, -0.05, 0.2, 0.55, 0, FIRE, 95, 170, 0.8, 0.07)


@icon("Attitude Thrusters", CRAFT)
def _(f):
    f.box(-0.24, -0.24, 0.24, 0.24, STEEL).arc(0, 0, 0.12, 0.05, DARK)
    for x, y, a in ((0.24, -0.24, 0), (-0.24, 0.24, 180)):
        g = f.at(x, y, 1, a)
        g.box(-0.02, -0.08, 0.1, 0.08, DARK).polygon([(0.12, -0.04), (0.42, -0.12), (0.5, 0), (0.42, 0.12), (0.12, 0.04)], CYAN, 0.8)
    f.put(swing, 0, 0, 0.7, 0, CRAFT, 60, 125, 0.95, 0.07).put(swing, 0, 0, 0.7, 0, CRAFT, -120, -55, 0.95, 0.07)


@icon("Plasma Thrusters", CRAFT)
def _(f):
    f.disc(0, 0, 0.7, DARK).glow(0, 0, 0.9, BLUE, 1.0, 0.7).arc(0, 0, 0.42, 0.2, mix(BLUE, WHITE, 0.35)).arc(0, 0, 0.42, 0.08, WHITE).disc(0, 0, 0.2, STEEL).disc(0, 0, 0.08, DARK)
    for x, y, _a in around(8, 0.62):
        f.disc(x, y, 0.05, STEEL)


@icon("Methalox Engines", CRAFT)
def _(f):
    f.disc(-0.26, -0.42, 0.24, INDUSTRY).disc(0.26, -0.42, 0.24, CYAN).line(-0.26, -0.2, -0.05, -0.02, 0.07, STEEL).line(0.26, -0.2, 0.05, -0.02, 0.07, STEEL)
    flame(f, 0, 0.36, 0.45, 0.17, BLUE, CYAN)
    f.put(bell, 0, 0.18, 0.28)


@icon("Heavy Lift Rockets", CRAFT)
def _(f):
    for s in (-1, 1):
        f.put(rocket, s * 0.27, 0.1, 0.46, 0, STEEL, CRAFT, port=None)
    f.put(rocket, 0, -0.06, 0.68, 0, WHITE, CRAFT)
    f.line(-0.3, 0.12, 0.3, 0.12, 0.05, DARK)


@icon("Orbital Refueling", CRAFT)
def _(f):
    f.put(tank, -0.4, -0.12, 0.36, 0, STEEL, FIRE).put(rocket, 0.42, -0.12, 0.42, 0, fire=False)
    cable(f, -0.4, 0.24, 0.4, 0.14, 0.32, 0.06, CYAN)
    f.put(drop, 0, 0.12, 0.17, 0, FIRE)


@icon("Aerobraking", CRAFT, True)
def _(f):
    f.disc(0, 1.2, 0.85, SEA).arc(0, 1.2, 0.95, 0.2, CYAN, 180, 360, 0.35).arc(0, 1.2, 0.85, 0.04, CYAN)
    g = f.at(-0.05, -0.05, 1, -28)
    for i in range(3):
        g.line(0.1, -0.2 + 0.2 * i, 0.72, -0.32 + 0.32 * i, 0.05, mix(FIRE, SUN, i / 2))
    g.polygon(ell(-0.05, 0, 0.3, 0.42, 0, pi / 2, 1.5 * pi, 20), FIRE).polygon([(-0.16, -0.32), (0.28, -0.13), (0.28, 0.13), (-0.16, 0.32)], STEEL).line(-0.16, -0.32, -0.16, 0.32, 0.1, DARK)


@icon("Magnetic Sails", CRAFT, True)
def _(f):
    f.glow(-0.8, 0, 0.5, SUN, 1.2)
    for i in range(4):
        y = 0.12 + 0.13 * i
        for s in (-1, 1):
            f.curve([(x, s * (y + (0.36 - 0.06 * i) * math.exp(-((x - 0.12) / 0.32) ** 2))) for x in spread(-0.64, 0.66 - 0.1 * i, 20)], 0.032, mix(CYAN, INK, 0.15 * i))
    f.loop(0.12, 0, 0.13, 0.42, 0.08, CRAFT).line(0.12, -0.4, 0.55, 0, 0.022, STEEL).line(0.12, 0.4, 0.55, 0, 0.022, STEEL).disc(0.55, 0, 0.09, WHITE)


@icon("Mass Driver", CRAFT, True)
def _(f):
    ground(f, 0.5, (104, 98, 116))
    g = f.at(-0.1, 0.1, 1, -30)
    for s in (-1, 1):
        g.line(-0.7, s * 0.14, 0.6, s * 0.14, 0.06, STEEL)
    for i in range(5):
        g.box(-0.62 + 0.26 * i, -0.24, -0.52 + 0.26 * i, 0.24, CRAFT)
    f.line(-0.1, 0.12, -0.1, 0.55, 0.07, DARK).line(0.28, -0.1, 0.28, 0.55, 0.07, DARK)
    g.glow(0.7, 0, 0.3, CYAN, 1.3).box(0.58, -0.08, 0.84, 0.08, WHITE)


@icon("Laser Launch Array", CRAFT, True)
def _(f):
    ground(f, 0.56, (70, 66, 104))
    for x in (-0.5, 0, 0.5):
        f.line(x, 0.42, 0, -0.18, 0.045, RED).disc(x, 0.5, 0.1, STEEL).box(x - 0.13, 0.5, x + 0.13, 0.62, STEEL)
    f.glow(0, -0.16, 0.34, FIRE, 1.2).polygon([(0, -0.66), (0.2, -0.2), (-0.2, -0.2)], WHITE).line(-0.22, -0.18, 0.22, -0.18, 0.07, CRAFT)


@icon("Inertial Dampers", CRAFT)
def _(f):
    for s in (-1, 1):
        f.curve([(s * (0.3 + 0.045 * i), 0.13 * (1 if i % 2 else -1) if 0 < i < 7 else 0) for i in range(8)], 0.055, CRAFT).line(s * 0.66, -0.3, s * 0.66, 0.3, 0.08, STEEL)
    f.arc(0, 0, 0.3, 0.07, CYAN).put(person, 0, 0.02, 0.19, 0, WHITE)
    for s in (-1, 1):
        f.arc(0, 0, 0.5, 0.05, DARK, 90 * s - 30, 90 * s + 30)


@icon("Gravity Drive", CRAFT)
def _(f):
    dip = lambda x, z: 0.12 + 0.3 * z + 0.46 * math.exp(-(x * x + z * z) / 0.045)
    for z in spread(-0.62, 0.62, 7):  # space as a sheet, seen from above and in front, pulled down by the drive
        f.curve([(x * (1 + 0.16 * z), dip(x, z)) for x in spread(-0.62, 0.62, 30)], 0.028, mix(CRAFT, INK, 0.3 - 0.4 * z))
    for x in spread(-0.62, 0.62, 9):
        f.curve([(x * (1 + 0.16 * z), dip(x, z)) for z in spread(-0.62, 0.62, 18)], 0.024, mix(CRAFT, INK, 0.3))
    f.glow(0, -0.4, 0.34, CYAN, 1.4, 0.8).put(dart, 0, -0.42, 0.24, -90)


@icon("Quantum Slipstream", CRAFT)
def _(f):
    for i in range(5):
        for s in (-1, 1):
            f.curve([(x, s * (0.1 + 0.12 * i * (0.55 + 0.45 * abs(x)) + 0.02 * sin(9 * x + i))) for x in spread(-0.72 + 0.05 * i, 0.72 - 0.05 * i, 24)], 0.035, mix(CYAN, CRAFT, i / 4))
    f.glow(0.1, 0, 0.36, WHITE, 1.4, 0.7).put(dart, 0.14, 0, 0.24)


@icon("Stellar Catapult", CRAFT)
def _(f):
    f.glow(-0.2, 0.18, 0.72, SUN, 1.5).put(sun, -0.2, 0.18, 0.34, 0, SUN, 10)
    f.curve([(-0.2 + 0.52 * cos(t) * (1 + 0.16 * (t + 2.6)), 0.18 + 0.52 * sin(t) * (1 + 0.16 * (t + 2.6))) for t in spread(-4.6, -0.95, 32)], 0.05, CRAFT)
    f.line(0.3, -0.42, 0.44, -0.54, 0.05, CRAFT).put(dart, 0.52, -0.56, 0.17, -30)


@icon("Antigravity Lift", CRAFT)
def _(f):
    f.oval(0, 0.56, 0.46, 0.12, DARK).oval(0, 0.52, 0.46, 0.12, CRAFT).glow(0, 0.42, 0.46, CYAN, 1.2, 0.8).put(crate, 0, -0.26, 0.34)
    for i in range(2):
        f.put(chevron, 0, 0.2 + 0.17 * i, 0.22, 0, mix(CYAN, INK, 0.35 * i))
    for s in (-1, 1):
        f.put(chevron, s * 0.52, -0.2, 0.17, 0, CYAN).put(chevron, s * 0.52, -0.02, 0.17, 0, mix(CYAN, INK, 0.4))


@icon("Ablative Shielding", CRAFT)
def _(f):
    flame(f.at(0, 0.38, 1, 180), 0, -0.1, 1.05, 0.42, FIRE, SUN)
    f.polygon([(-0.4, 0.14), (0.4, 0.14), (0.16, -0.34), (-0.16, -0.34)], STEEL).disc(0, -0.08, 0.09, BLUE)
    f.polygon(ell(0, 0.14, 0.52, 0.32, 0, 0, pi, 24), SOIL).curve(ell(0, 0.14, 0.52, 0.32, 0, 0, pi, 24), 0.07, FIRE)
    for x, y in ((-0.42, 0.52), (0.1, 0.62), (0.45, 0.5)):
        f.line(x, y, x * 1.12, y + 0.09, 0.05, SUN)


@icon("Cryogenic Tanks", CRAFT)
def _(f):
    f.line(-0.38, 0.34, -0.46, 0.68, 0.06, DARK).line(0.38, 0.34, 0.46, 0.68, 0.06, DARK).disc(0, -0.02, 0.52, STEEL).arc(0, -0.02, 0.52, 0.06, WHITE).box(-0.08, -0.7, 0.08, -0.5, DARK).put(flake, 0, -0.02, 0.36, 0, BLUE)


@icon("Turbopumps", CRAFT)
def _(f):
    f.box(0.18, -0.62, 0.62, -0.38, STEEL).curve([((0.42 + 0.028 * t) * cos(t), (0.42 + 0.028 * t) * sin(t)) for t in spread(0.6, 5.6, 40)], 0.16, STEEL).disc(0, 0, 0.42, DARK)
    for i in range(7):
        f.curve(turned([(0.1 + 0.27 * t, 0.16 * t * t) for t in spread(0, 1, 8)], TAU * i / 7), 0.065, CRAFT)
    f.disc(0, 0, 0.11, CYAN)


@icon("Avionics", CRAFT)
def _(f):
    f.disc(0, 0, 0.6, (70, 150, 230))
    t = 0.3
    f.polygon(ell(0, 0, 0.6, 0.6, 0, t, t + pi, 32), SOIL).line(-0.6 * cos(t), -0.6 * sin(t), 0.6 * cos(t), 0.6 * sin(t), 0.04, WHITE)
    for k in (-0.3, -0.15, 0.15, 0.3):
        w = 0.1 if abs(k) < 0.2 else 0.17
        f.curve(turned([(-w, k), (w, k)], t), 0.028, WHITE)
    f.arc(0, 0, 0.62, 0.1, STEEL).curve([(-0.36, 0), (-0.13, 0), (0, 0.11), (0.13, 0), (0.36, 0)], 0.06, SUN)


@icon("Launch Scheduling", CRAFT)
def _(f):
    f.box(-0.56, -0.44, 0.56, 0.58, WHITE).box(-0.56, -0.52, 0.56, -0.24, CRAFT).line(-0.3, -0.62, -0.3, -0.44, 0.07, STEEL).line(0.3, -0.62, 0.3, -0.44, 0.07, STEEL)
    for i in range(4):
        for j in range(3):
            if not (i in (1, 2) and j < 3):
                f.disc(-0.41 + 0.273 * i, -0.08 + 0.23 * j, 0.05, DARK)
    f.put(rocket, 0, 0.14, 0.32, 0, DARK, CRAFT)


@icon("Thrust Vectoring", CRAFT)
def _(f):
    f.box(-0.26, -0.7, 0.26, -0.42, STEEL)
    g = f.at(0, -0.4, 1, -24)
    flame(g, 0, 0.5, 0.56, 0.18)
    g.put(bell, 0, 0.28, 0.28)
    f.disc(0, -0.4, 0.12, CRAFT)
    f.put(swing, 0, -0.4, 0.92, 0, CYAN, 100, 122, 1.0, 0.05).line(0, -0.2, 0, 0.62, 0.02, CYAN)


@icon("Propellant Depots", CRAFT)
def _(f):
    f.line(-0.62, 0, 0.62, 0, 0.08, DARK).line(0, -0.6, 0, 0.6, 0.08, DARK)
    for x, y, c in ((-0.32, -0.3, FIRE), (0.32, -0.3, CYAN), (-0.32, 0.3, CYAN), (0.32, 0.3, FIRE)):
        f.disc(x, y, 0.25, STEEL).put(drop, x, y, 0.15, 0, c)
    f.disc(0, 0, 0.12, CRAFT)


@icon("Ion Grids", CRAFT)
def _(f):
    f.disc(0, 0, 0.7, STEEL)
    for x, y in hexes(3, 0.115):
        r = sqrt(x * x + y * y)
        if r < 0.62:
            f.disc(x, y, 0.066, mix(CYAN, BLUE, r / 0.62))
    f.glow(0, 0, 0.5, CYAN, 1.6, 0.6).arc(0, 0, 0.7, 0.07, CRAFT)


@icon("Fairing Recovery", CRAFT)
def _(f):
    f.polygon(ell(0, -0.24, 0.52, 0.44, 0, pi, TAU, 24), CRAFT)
    for i in range(4):
        f.oval(-0.39 + 0.26 * i, -0.24, 0.13, 0.07, INK)
    f.polygon(ell(0, -0.24, 0.13, 0.44, 0, pi, TAU, 16), WHITE).oval(0, -0.24, 0.13, 0.07, INK)
    for x in (-0.5, -0.17, 0.17, 0.5):
        f.line(x, -0.22, 0, 0.22, 0.022, STEEL)
    for k in (-1, 1):  # the nose cone's two halves
        g = f.at(k * 0.05, 0.46, 1, k * 14, k > 0)
        g.polygon([(0, -0.3), (-0.13, -0.12), (-0.18, 0.06), (-0.18, 0.28), (0, 0.28)], STEEL).polygon([(0, -0.18), (-0.07, -0.06), (-0.1, 0.08), (-0.1, 0.28), (0, 0.28)], DARK)


@icon("Engine Clusters", CRAFT)
def _(f):
    f.disc(0, 0, 0.72, DARK)
    for x, y, _a in [(0, 0, 0)] + around(8, 0.47):
        f.glow(x, y, 0.26, FIRE, 1.3).disc(x, y, 0.155, STEEL).disc(x, y, 0.115, FIRE).disc(x, y, 0.06, SUN)


@icon("Radiation Hardening", CRAFT)
def _(f):
    f.put(shield, 0, 0.04, 0.64, 0, DARK, CRAFT).put(chip, 0, 0, 0.34, 0, INK, CYAN, 3)
    for x, y, a in ((-0.68, -0.4, 35), (0.68, -0.4, 145)):
        f.at(x, y, 1, a).curve([(0.0, 0), (0.05, -0.05), (0.1, 0.05), (0.15, -0.05), (0.2, 0)], 0.04, SUN)
    f.put(star, -0.44, -0.26, 0.12, 20, SUN).put(star, 0.44, -0.26, 0.12, 20, SUN)


@icon("Docking Automation", CRAFT)
def _(f):
    for s in (-1, 1):
        g = f.at(s * 0.46, 0, 1, 0, s > 0)
        g.polygon([(-0.32, -0.3), (0.06, -0.3), (0.14, -0.18), (0.14, 0.18), (0.06, 0.3), (-0.32, 0.3)], STEEL if s < 0 else CRAFT).box(0.14, -0.13, 0.24, 0.13, DARK).disc(-0.1, 0, 0.09, BLUE)
    f.arc(0, 0, 0.17, 0.035, LEAF).line(0, -0.26, 0, -0.12, 0.035, LEAF).line(0, 0.12, 0, 0.26, 0.035, LEAF)
    for s in (-1, 1):
        f.put(arrow, 0.36 * s, -0.5, 0.18, 0 if s < 0 else 180, CYAN)


@icon("Hull Printing", CRAFT)
def _(f):
    for i in range(6):
        y = 0.56 - 0.1 * i
        w = 0.48 - 0.018 * i * i
        f.line(-w, y, w if i < 5 else 0.08, y, 0.08, mix(CRAFT, WHITE, 0.09 * i))
    f.box(-0.72, -0.62, 0.72, -0.52, DARK).box(-0.08, -0.62, 0.28, -0.3, STEEL).polygon([(-0.02, -0.3), (0.22, -0.3), (0.13, -0.1), (0.07, -0.1)], INDUSTRY).glow(0.1, -0.02, 0.17, SUN, 1.2)


@icon("Deep Space Network", CRAFT, True)
def _(f):
    ground(f, 0.56, (96, 74, 70))
    for x, y, s, a in ((-0.46, 0.22, 0.26, -115), (0.46, 0.22, 0.26, -65), (0, 0.1, 0.38, -90)):
        f.line(x, y + 0.08, x, 0.62, 0.07, DARK).put(dish, x, y, s, a)
    f.put(waves, 0, -0.02, 0.5, -90, CYAN, 2, 0.6, 0.3, 32, 0.09).put(satellite, 0, -0.64, 0.18, 20)


@icon("Nuclear Pulse", CRAFT)
def _(f):
    for y, r in ((0.36, 0.42), (0.68, 0.24)):
        f.glow(0, y, r, FIRE, 1.2).put(star, 0, y, r * 0.55, 0, SUN, 8, 0.5)
    f.polygon(ell(0, 0.1, 0.5, 0.1, 0, 0, TAU, 28), DARK).oval(0, 0.06, 0.5, 0.09, STEEL)
    for s in (-1, 1):
        f.line(s * 0.2, 0.04, s * 0.14, -0.18, 0.06, CRAFT)
    f.polygon([(-0.24, -0.16), (0.24, -0.16), (0.2, -0.44), (0, -0.76), (-0.2, -0.44)], STEEL).disc(0, -0.38, 0.08, BLUE)


@icon("Beamed Propulsion", CRAFT)
def _(f):
    f.polygon([(-0.72, -0.05), (0.2, -0.36), (0.2, 0.36), (-0.72, 0.05)], RED, 0.45).line(-0.72, 0, 0.2, 0, 0.05, mix(RED, WHITE, 0.5)).box(-0.8, -0.13, -0.62, 0.13, STEEL)
    f.polygon(ell(0.24, 0, 0.1, 0.52), SUN).polygon(ell(0.21, 0, 0.05, 0.44), mix(SUN, WHITE, 0.6))
    for y in (-0.48, 0.48):
        f.line(0.26, y, 0.62, 0, 0.022, STEEL)
    f.disc(0.62, 0, 0.09, CRAFT)


@icon("Obstacle Avoidance", CRAFT)
def _(f):
    f.put(rock, 0, 0.12, 0.3).line(-0.68, 0.12, -0.36, 0.12, 0.03, DARK).line(0.36, 0.12, 0.68, 0.12, 0.03, DARK)
    f.curve([(x, 0.12 - 0.58 * math.exp(-(x / 0.3) ** 2)) for x in spread(-0.7, 0.44, 32)], 0.06, CYAN).put(dart, 0.52, 0.06, 0.18, 30).arc(0, 0.12, 0.42, 0.025, RED)


@icon("Living Ships", GOLD)
def _(f):
    for i in range(3):
        f.put(ripple, 0, 0.46 + 0.11 * i, 0.5 - 0.1 * i, 0, mix(BLUE, INK, 0.2 * i), 0.1)
    f.polygon([(0.66 - 1.24 * t, -0.06 - 0.32 * sin(pi * t ** 0.62)) for t in spread(0, 1, 24)] + [(-0.58 + 1.24 * t, -0.06 + 0.3 * sin(pi * t ** 1.5) ** 1.0) for t in spread(0, 1, 24)][1:-1], (70, 150, 200))
    f.polygon([(-0.5, -0.06), (-0.78, -0.34), (-0.62, -0.06), (-0.78, 0.18)], (70, 150, 200)).polygon([(0.1, 0.12), (-0.18, 0.42), (-0.14, 0.12)], (50, 116, 168))
    f.disc(0.42, -0.12, 0.05, WHITE)
    for i in range(4):
        f.disc(0.16 - 0.17 * i, -0.12, 0.045, SUN)
    f.glow(-0.1, -0.1, 0.4, CYAN, 1.6, 0.5)


# ---------------------------------------------------------------- stations

@icon("Orbital Lab", STATION, True)
def _(f):
    limb(f)
    f.box(-0.72, -0.3, -0.36, -0.06, BLUE).box(0.36, -0.3, 0.72, -0.06, BLUE).line(-0.4, -0.18, 0.4, -0.18, 0.09, STEEL).line(0, -0.42, 0, 0.12, 0.44, STEEL)
    f.disc(0, -0.16, 0.26, INK).put(flask, 0, -0.17, 0.2, 0, LEAF)


@icon("Gas Harvester", STATION, True)
def _(f):
    f.disc(0, 1.02, 0.86, (206, 150, 104))
    for y, c in ((0.44, (232, 190, 140)), (0.66, (170, 110, 84))):
        w = sqrt(0.86 ** 2 - (1.02 - y) ** 2) - 0.06
        f.line(-w, y, w, y, 0.09, c)
    f.curve([(0.06 * sin(9 * y), y) for y in spread(0.36, -0.1, 14)], 0.1, SUN).polygon([(-0.12, -0.1), (0.12, -0.1), (0.3, 0.1), (-0.3, 0.1)], DARK)
    f.line(-0.3, -0.24, 0.3, -0.24, 0.3, STEEL).put(tank, -0.5, -0.3, 0.22, 0, STEEL, FIRE).put(tank, 0.5, -0.3, 0.22, 0, STEEL, FIRE).disc(0, -0.24, 0.08, CYAN)


@icon("Orbital Shipyard", STATION)
def _(f):
    for s in (-1, 1):
        f.line(-0.66, s * 0.5, 0.66, s * 0.5, 0.09, STATION)
        for i in range(4):
            f.line(-0.6 + 0.4 * i, s * 0.5, -0.6 + 0.4 * i, s * 0.3, 0.05, DARK)
    f.polygon([(0.5, 0), (0.1, -0.2), (-0.1, -0.2), (-0.1, 0.2), (0.1, 0.2)], STEEL)
    for i in range(3):
        f.curve([(-0.24 - 0.14 * i, -0.2), (-0.24 - 0.14 * i, 0.2)], 0.045, STEEL)
    f.line(-0.54, -0.2, -0.1, -0.2, 0.04, STEEL).line(-0.54, 0.2, -0.1, 0.2, 0.04, STEEL).line(-0.54, 0, -0.1, 0, 0.03, STEEL)
    f.line(-0.2, -0.46, -0.24, -0.26, 0.06, INDUSTRY).glow(-0.24, -0.2, 0.22, SUN, 1.2).put(star, -0.24, -0.2, 0.12, 0, WHITE)


@icon("Ascension Gate", STATION)
def _(f):
    f.glow(0, 0, 0.62, WHITE, 1.0).glow(0, 0, 0.8, MAG, 1.4, 0.6)
    for i in range(3):
        f.arc(0, 0, 0.62, 0.13, STATION, 120 * i - 82, 120 * i + 22)
    for x, y, a in around(3, 0.62, 90):
        f.at(x, y, 0.13, a).polygon([(1, 0), (0, -1), (-1, 0), (0, 1)], SUN)
    f.arc(0, 0, 0.44, 0.03, WHITE).put(star, 0, 0, 0.34, 0, WHITE, 4, 0.12)


@icon("Modular Habitats", STATION)
def _(f):
    for x, y, c in ((-0.32, -0.32, STATION), (0.32, -0.32, STEEL), (-0.32, 0.32, STEEL)):
        f.line(x, y - 0.06, x, y + 0.06, 0.42, c).disc(x, y, 0.1, SUN)
    f.line(-0.12, -0.32, 0.12, -0.32, 0.1, DARK).line(-0.32, -0.08, -0.32, 0.08, 0.1, DARK)
    for i in range(4):
        x, y, a = around(4, 0.21, 45)[i]
        f.arc(0.38, 0.38, 0.25, 0.05, CYAN, a - 28, a + 28)
    f.line(0.38, 0.28, 0.38, 0.48, 0.07, CYAN).line(0.28, 0.38, 0.48, 0.38, 0.07, CYAN)


@icon("Station Logistics", STATION)
def _(f):
    f.put(station, 0, -0.28, 0.46)
    for i, x in enumerate((-0.44, 0, 0.44)):
        f.put(crate, x, 0.4, 0.17, 0, (INDUSTRY, SUN, INDUSTRY)[i])
    f.put(arrow, 0, 0.12, 0.12, -90, CYAN).put(arrow, -0.38, 0.12, 0.12, -70, CYAN).put(arrow, 0.38, 0.12, 0.12, -110, CYAN)


@icon("Orbital Manufacturing", STATION, True)
def _(f):
    limb(f)
    f.box(-0.5, -0.28, 0.5, 0.14, STEEL)
    for i in range(3):
        x = -0.5 + 0.333 * i
        f.polygon([(x, -0.28), (x, -0.5), (x + 0.333, -0.28)], STEEL)
    f.box(-0.5, 0.14, 0.5, 0.2, DARK).put(cog, 0, -0.07, 0.18, 0, INDUSTRY, 8, STEEL)
    for s in (-1, 1):
        f.box(s * 0.54, -0.16, s * 0.76, 0.04, BLUE)


@icon("Zero-G Foundries", STATION)
def _(f):
    f.glow(0, 0, 0.62, FIRE, 1.2)
    f.polygon([((0.27 + 0.025 * sin(3 * t + 1)) * cos(t), (0.27 + 0.025 * sin(3 * t + 1)) * sin(t)) for t in spread(0, TAU, 48)][:-1], FIRE).disc(-0.05, -0.05, 0.16, SUN).disc(-0.08, -0.08, 0.07, WHITE)
    for s in (-1, 1):
        f.loop(s * 0.42, 0, 0.12, 0.46, 0.09, STATION).loop(s * 0.6, 0, 0.09, 0.34, 0.06, DARK)
    for x, y, r in ((0.1, -0.52, 0.05), (-0.16, 0.5, 0.06), (0.2, 0.44, 0.035)):
        f.disc(x, y, r, FIRE)


@icon("Research Modules", STATION)
def _(f):
    f.line(-0.56, 0, 0.56, 0, 0.42, STEEL).box(-0.1, -0.24, 0.1, 0.24, DARK)
    f.disc(-0.42, 0, 0.14, INK).put(atom, -0.42, 0, 0.12, 0, CYAN, FIRE, 0.12).disc(0.42, 0, 0.14, INK).put(leaf, 0.35, 0.07, 0.2, -45)
    f.line(0, -0.24, 0, -0.5, 0.06, STATION).put(dish, 0, -0.56, 0.2, -90).line(0, 0.24, 0, 0.44, 0.06, STATION).box(-0.4, 0.44, 0.4, 0.6, BLUE)


@icon("Orbital Banking", STATION)
def _(f):
    f.arc(0, 0, 0.66, 0.05, DARK).disc(0, 0, 0.5, STEEL).arc(0, 0, 0.5, 0.07, STATION).disc(0, 0, 0.36, DARK)
    fan(4, 0.3, 0.06, STEEL, f, pi / 4)
    f.put(coin, 0, 0, 0.18)
    for x, y, _a in around(8, 0.43, 22.5):
        f.disc(x, y, 0.03, DARK)
    for a in (-35, 145):
        f.put(coin, 0.66 * cos(math.radians(a)), 0.66 * sin(math.radians(a)), 0.12)


@icon("Microgravity Pharma", STATION)
def _(f):
    g = f.at(-0.18, 0.08, 1, -40)
    g.line(-0.26, 0, 0.26, 0, 0.36, WHITE).polygon([(0, -0.18), (0.26, -0.18)] + ell(0.26, 0, 0.18, 0.18, 0, -pi / 2, pi / 2, 14) + [(0, 0.18)], (232, 92, 110)).line(-0.26, -0.08, 0.24, -0.08, 0.04, WHITE)
    for x, y, r, c in ((0.42, 0.22, 0.13, CYAN), (0.34, 0.52, 0.08, LEAF), (-0.42, -0.42, 0.1, SUN), (0.08, -0.6, 0.07, CYAN)):
        f.disc(x, y, r, c).glow(x - r * 0.3, y - r * 0.3, r * 0.7, WHITE, 1.2)
    f.arc(0, 0, 0.74, 0.035, STATION, 200, 330)


@icon("Skyhook Network", STATION, True)
def _(f):
    limb(f, (32, 92, 128), LEAF, 1.2, 0.72, 0.06)
    f.arc(0, -0.12, 0.52, 0.03, DARK).at(0, -0.12, 1, 24).line(0, -0.52, 0, 0.52, 0.045, WHITE)
    a = math.radians(24)
    f.disc(0, -0.12, 0.15, STEEL).disc(0, -0.12, 0.07, STATION).disc(0.52 * sin(a), -0.12 - 0.52 * cos(a), 0.08, SUN)
    x, y = -0.52 * sin(a), -0.12 + 0.52 * cos(a)
    f.arc(x, y + 0.02, 0.09, 0.05, SUN, -30, 200).put(rocket, x - 0.02, y + 0.2, 0.13, 20, port=None).put(swing, 0, -0.12, 0.66, 0, STATION, -40, 10, 1.0, 0.06)


@icon("Torus Megahabs", STATION)
def _(f):
    f.loop(0, 0, 0.62, 0.3, 0.26, STEEL).loop(0, -0.02, 0.6, 0.28, 0.13, LEAF)
    for i in range(10):
        a = TAU * i / 10
        f.disc(0.6 * cos(a), -0.02 + 0.28 * sin(a), 0.04, SUN)
    f.line(-0.5, 0, 0.5, 0, 0.05, DARK).line(0, -0.24, 0, 0.24, 0.05, DARK).line(0, -0.55, 0, 0.2, 0.13, STEEL).put(sun, 0, -0.64, 0.15)


@icon("Station AI", STATION)
def _(f):
    f.box(-0.72, -0.12, -0.44, 0.12, BLUE).box(0.44, -0.12, 0.72, 0.12, BLUE).disc(0, 0, 0.46, STEEL).disc(0, 0, 0.36, INK).glow(0, 0, 0.4, RED, 1.2).disc(0, 0, 0.13, mix(RED, SUN, 0.4)).disc(0, 0, 0.05, WHITE)
    for s in (-1, 1):
        f.curve([(s * 0.18, -0.44), (s * 0.18, -0.58), (s * 0.34, -0.68)], 0.045, CYAN).disc(s * 0.36, -0.69, 0.05, CYAN).curve([(s * 0.18, 0.44), (s * 0.18, 0.58), (s * 0.34, 0.68)], 0.045, CYAN).disc(s * 0.36, 0.69, 0.05, CYAN)
    f.line(0, -0.46, 0, -0.66, 0.045, CYAN).line(0, 0.46, 0, 0.66, 0.045, CYAN)


@icon("Solar Power Satellites", STATION, True)
def _(f):
    limb(f, (32, 92, 128), LEAF)
    f.polygon([(-0.06, -0.28), (0.06, -0.28), (0.24, 0.54), (-0.24, 0.54)], SUN, 0.5)
    for s in (-1, 1):
        for i in range(2):
            f.box(s * (0.16 + 0.29 * i), -0.6, s * (0.42 + 0.29 * i), -0.2, BLUE).line(s * (0.29 + 0.29 * i), -0.6, s * (0.29 + 0.29 * i), -0.2, 0.025, INK).line(s * (0.16 + 0.29 * i), -0.4, s * (0.42 + 0.29 * i), -0.4, 0.025, INK)
    f.line(-0.16, -0.4, 0.16, -0.4, 0.07, STEEL).disc(0, -0.34, 0.13, STEEL).put(bolt, 0, 0.16, 0.2, 0, WHITE)


@icon("Swarm Logistics", STATION)
def _(f):
    f.glow(0, 0, 0.5, SUN, 1.3).disc(0, 0, 0.13, SUN)
    spots = [(x, y) for x, y, _a in around(5, 0.36)] + [(x, y) for x, y, _a in around(9, 0.66, -70)]
    for i in range(5):
        f.line(*spots[i], *spots[(i + 1) % 5], 0.025, STATION)
        f.line(*spots[i], *spots[5 + (i * 9 // 5) % 9], 0.025, mix(STATION, INK, 0.35))
    for x, y in spots:
        f.polygon(hexagon(x, y, 0.085), CYAN).disc(x, y, 0.035, INK)


@icon("Matrioshka Shells", STATION)
def _(f):
    f.glow(0, 0, 0.36, SUN, 1.0).disc(0, 0, 0.1, WHITE)
    for i, r in enumerate((0.26, 0.42, 0.58, 0.74)):
        c = mix(SUN, STATION, (i + 1) / 4)
        for k in range(3):
            f.arc(0, 0, r, 0.09 - 0.01 * i, c, 120 * k + 37 * i, 120 * k + 37 * i + 92)


@icon("Orbital Ringworld", STATION)
def _(f):
    f.loop(0, 0, 0.76, 0.2, 0.09, STEEL, -16, pi, TAU).put(globe, 0, 0, 0.44).loop(0, 0, 0.76, 0.2, 0.09, STATION, -16, 0, pi)
    for t in (0.5, 1.1, 1.7, 2.3):
        x, y = ell(0, 0, 0.76, 0.2, math.radians(-16), t, t, 2)[0]
        f.disc(x, y, 0.03, SUN)


@icon("Stellar Forges", STATION, True)
def _(f):
    f.glow(0, 1.0, 1.1, FIRE, 1.2).disc(0, 1.05, 0.72, SUN)
    f.curve(ell(-0.35, 0.42, 0.16, 0.2, 0, pi, TAU, 14), 0.05, FIRE).curve(ell(0.4, 0.48, 0.12, 0.15, 0, pi, TAU, 14), 0.05, FIRE)
    f.polygon([(-0.44, -0.4), (0.3, -0.4), (0.52, -0.26), (0.18, -0.2), (0.12, -0.02), (0.26, 0.12), (-0.26, 0.12), (-0.12, -0.02), (-0.16, -0.22)], STEEL)
    f.glow(-0.04, -0.46, 0.24, FIRE, 1.1).line(-0.22, -0.46, 0.14, -0.46, 0.1, FIRE).line(0.0, -0.58, 0.32, -0.74, 0.06, SOIL).box(-0.1, -0.7, 0.06, -0.52, DARK)


@icon("Zero-Point Stations", STATION)
def _(f):
    for s in (-1, 1):
        f.box(s * 0.3 - 0.05, -0.56, s * 0.3 + 0.05, 0.56, STEEL).line(s * 0.35, 0, s * 0.64, 0, 0.08, DARK).disc(s * 0.66, 0, 0.1, STATION)
    f.glow(0, 0, 0.4, WHITE, 1.2, 0.8)
    for i, y in enumerate((-0.4, -0.2, 0, 0.2, 0.4)):
        f.curve([(x, y + 0.05 * sin((i + 2) * pi * (x + 0.25) / 0.5)) for x in spread(-0.23, 0.23, 20)], 0.035, mix(CYAN, MAG, i / 4))


@icon("Hydroponic Bays", STATION)
def _(f):
    f.line(-0.42, 0, 0.42, 0, 0.66, STEEL).line(-0.42, 0, 0.42, 0, 0.52, INK)
    for y in (-0.02, 0.26):
        f.line(-0.5 if y < 0 else -0.4, y, 0.5 if y < 0 else 0.4, y, 0.05, BLUE)
        for i in range(4):
            f.put(sprout, -0.36 + 0.24 * i, y - 0.1, 0.1)
    f.line(-0.36, -0.24, 0.36, -0.24, 0.04, MAG).glow(0, -0.24, 0.36, MAG, 1.4, 0.5)


@icon("Spin Gravity", STATION)
def _(f):
    f.ring(0.52, 0.14, STEEL)
    for x, y, a in around(4, 0.37):
        f.put(person, x, y, 0.1, a - 90, CYAN)
    f.disc(0, 0, 0.1, STATION)
    f.put(swing, 0, 0, 0.72, 0, SUN, -80, -20, 1.0, 0.07).put(swing, 0, 0, 0.72, 0, SUN, 100, 160, 1.0, 0.07)


@icon("Berth Expansion", STATION)
def _(f):
    f.line(0, -0.7, 0, 0.7, 0.18, STEEL)
    for i, y in enumerate((-0.48, 0, 0.48)):
        f.line(-0.2, y, 0.2, y, 0.06, DARK).put(dart, -0.4, y, 0.17, 0, CYAN).put(dart, 0.4, y, 0.17, 180, CYAN)
        f.disc(0, y, 0.05, SUN)
    f.disc(0.4, 0.48, 0.2, INK).arc(0.4, 0.48, 0.17, 0.04, LEAF).line(0.4, 0.39, 0.4, 0.57, 0.05, LEAF).line(0.31, 0.48, 0.49, 0.48, 0.05, LEAF)


@icon("Radiation Shelters", STATION)
def _(f):
    for y in (-0.48, -0.3, -0.12):
        f.curve([(-0.72 + 0.05 * i, y + (0.04 if i % 2 else -0.04)) for i in range(6)], 0.035, SUN)
    f.arc(0.08, 0.42, 0.56, 0.16, DARK, 180, 360).arc(0.08, 0.42, 0.56, 0.05, STATION, 180, 360).line(-0.56, 0.45, 0.7, 0.45, 0.08, STEEL)
    f.put(person, -0.08, 0.2, 0.2, 0, WHITE).put(person, 0.3, 0.2, 0.2, 0, WHITE).put(person, 0.11, 0.29, 0.13, 0, SUN)


@icon("Truss Fabrication", STATION)
def _(f):
    g = f.at(0, 0, 1, -32)
    for i in range(6):
        x = -0.66 + 0.2 * i
        g.curve([(x, 0.15), (x + 0.1, -0.15), (x + 0.2, 0.15)], 0.045, STATION)
    g.line(-0.66, 0.15, 0.54, 0.15, 0.06, STEEL).line(-0.56, -0.15, 0.44, -0.15, 0.06, STEEL)
    for i in range(6):
        g.disc(-0.66 + 0.2 * i, 0.15, 0.045, WHITE)
    g.glow(0.56, 0.06, 0.26, SUN, 1.2).put(star, 0.56, 0.06, 0.14, 20, WHITE)


@icon("Microgravity Labs", STATION)
def _(f):
    f.arc(0, 0, 0.68, 0.045, DARK).put(flask, -0.08, 0.02, 0.36, -28, INK)
    for x, y, r, c in ((0.22, -0.46, 0.13, CYAN), (0.44, -0.18, 0.085, LEAF), (0.02, -0.58, 0.05, CYAN), (-0.14, 0.12, 0.09, CYAN), (0.03, 0.22, 0.06, LEAF)):
        f.disc(x, y, r, c).glow(x - r * 0.3, y - r * 0.3, r * 0.6, WHITE, 1.2)


@icon("Orbital Markets", STATION, True)
def _(f):
    limb(f)
    for i in range(6):
        f.polygon([(-0.48 + 0.16 * i, -0.44), (-0.32 + 0.16 * i, -0.44), (-0.36 + 0.18 * i - 0.0, -0.18), (-0.54 + 0.18 * i, -0.18)], STATION if i % 2 else WHITE)
    f.box(-0.48, -0.16, 0.48, 0.3, DARK).box(-0.54, 0.16, 0.54, 0.32, STEEL).put(coin, 0, 0.02, 0.13).put(crate, -0.3, 0.05, 0.11).put(gem, 0.3, 0.05, 0.11)


@icon("Station Reactors", STATION)
def _(f):
    f.disc(0, 0, 0.6, STEEL).disc(0, 0, 0.5, INK).glow(0, 0, 0.55, CYAN, 1.0)
    for x, y in hexes(1, 0.17):
        f.polygon(hexagon(x, y, 0.145), mix(CYAN, WHITE, 0.6 if x == y == 0 else 0.15))
    for x, y, a in around(4, 0.68, 0):
        f.at(x, y, 1, a).box(-0.1, -0.1, 0.08, 0.1, STATION)
    f.put(bolt, 0, 0, 0.2, 0, INK)


@icon("Habitat Rotation", STATION)
def _(f):
    for s, c in ((-1, STATION), (1, LEAF)):
        g = f.at(s * 0.26, 0)
        g.loop(0, 0, 0.17, 0.56, 0.13, STEEL).loop(0, 0, 0.17, 0.56, 0.05, c).line(0, -0.5, 0, 0.5, 0.04, DARK)
    f.line(-0.72, 0, 0.72, 0, 0.12, STEEL)
    for s in (-1, 1):
        f.put(chevron, s * 0.52, -s * 0.36, 0.14, 0 if s > 0 else 180, SUN, 0.35)


@icon("Debris Sweepers", STATION)
def _(f):
    f.line(-0.66, -0.52, -0.3, -0.3, 0.09, STEEL).put(satellite, -0.52, -0.46, 0.26, 32)
    for k in range(4):
        f.arc(-0.3, -0.3, 0.32 + 0.16 * k, 0.03, STATION, 8, 82)
    for a in (8, 26, 45, 64, 82):
        t = math.radians(a)
        f.line(-0.3, -0.3, -0.3 + 0.8 * cos(t), -0.3 + 0.8 * sin(t), 0.03, STATION)
    for x, y, r, k in ((0.2, 0.06, 0.09, 0), (0.02, 0.26, 0.07, 2), (0.34, 0.36, 0.11, 4), (0.62, 0.1, 0.06, 1), (0.08, 0.62, 0.06, 3)):
        f.put(rock, x, y, r, 40 * k, ROCK, k)


@icon("Vacuum Refineries", STATION)
def _(f):
    f.put(tank, -0.38, 0.0, 0.42, 0, STEEL, STATION).box(-0.02, -0.5, 0.22, 0.56, STATION)
    for i in range(4):
        f.line(-0.02, -0.34 + 0.25 * i, 0.22, -0.34 + 0.25 * i, 0.035, INK)
    f.curve([(-0.38, -0.42), (-0.38, -0.62), (0.1, -0.62), (0.1, -0.5)], 0.06, DARK)
    for i, c in enumerate((CYAN, SUN, FIRE)):
        y = -0.2 + 0.28 * i
        f.line(0.22, y, 0.44, y, 0.05, DARK).put(drop, 0.54, y, 0.12, 0, c)


@icon("Orbital Mints", STATION)
def _(f):
    f.box(-0.3, -0.7, 0.3, -0.42, STEEL).box(-0.12, -0.44, 0.12, -0.2, DARK).box(-0.26, -0.24, 0.26, -0.14, STEEL).glow(0, 0.02, 0.4, SUN, 1.3).put(coin, 0, 0.1, 0.24).box(-0.46, 0.38, 0.46, 0.5, STEEL)
    for s in (-1, 1):
        f.line(s * 0.42, -0.56, s * 0.42, 0.42, 0.08, STATION).line(s * 0.3, -0.56, s * 0.42, -0.56, 0.08, STATION).put(coin, s * 0.2, 0.64, 0.1)


@icon("Collector Optics", STATION)
def _(f):
    f.put(sun, -0.44, -0.44, 0.22)
    mirror = [(0.5 - 0.5 * t * t, t) for t in spread(-0.62, 0.62, 20)]
    g = f.at(0.08, 0.08, 1, 45)
    g.curve([(x + 0.06, y) for x, y in mirror], 0.09, DARK).curve(mirror, 0.07, WHITE)
    for y in (-0.4, 0.4):
        g.line(-0.42, y, 0.5 - 0.5 * y * y, y, 0.035, SUN).line(0.5 - 0.5 * y * y, y, 0.06, 0, 0.035, SUN)
    g.glow(0.06, 0, 0.22, SUN, 1.1).disc(0.06, 0, 0.07, WHITE)


@icon("Ore Processors", STATION)
def _(f):
    f.polygon([(-0.44, -0.36), (0.44, -0.36), (0.14, 0.02), (-0.14, 0.02)], STEEL)
    for x, r, k in ((-0.24, 0.13, 0), (0.05, 0.16, 2), (0.3, 0.1, 5)):
        f.put(rock, x, -0.46, r, 30 * k, SOIL, k)
    for s in (-1, 1):
        f.put(cog, s * 0.15, 0.14, 0.16, 20 * (s > 0), STATION, 8)
    for i in range(3):
        f.polygon([(-0.42 + 0.3 * i, 0.6), (-0.36 + 0.3 * i, 0.44), (-0.24 + 0.3 * i, 0.44), (-0.18 + 0.3 * i, 0.6)], SUN)


@icon("Data Vaults", STATION)
def _(f):
    for i in range(3):
        y = 0.36 - 0.34 * i
        f.oval(0, y + 0.2, 0.46, 0.15, DARK).box(-0.46, y, 0.46, y + 0.2, DARK).oval(0, y, 0.46, 0.15, STATION if i == 2 else STEEL).disc(0.28, y + 0.22, 0.035, LEAF).disc(0.16, y + 0.255, 0.035, CYAN)
    f.box(-0.16, 0.0, 0.16, 0.26, SUN).arc(0, 0.0, 0.11, 0.055, SUN, 180, 360).disc(0, 0.11, 0.045, INK)


@icon("Arcology Modules", STATION)
def _(f):
    f.polygon([(0, -0.7), (0.34, 0.12), (-0.34, 0.12)], STATION).polygon([(0, -0.7), (0.34, 0.12), (0.08, 0.12)], mix(STATION, INK, 0.35))
    for i in range(3):
        w = 0.07 + 0.08 * i
        f.line(-w, -0.4 + 0.18 * i, w, -0.4 + 0.18 * i, 0.04, SUN)
    f.box(-0.42, 0.16, 0.42, 0.27, STEEL)
    for s in (-1, 1):
        f.line(s * 0.26, 0.3, s * 0.26, 0.4, 0.05, SUN)
    f.box(-0.42, 0.44, 0.42, 0.6, DARK).put(tree, -0.24, 0.42, 0.1).put(tree, 0.24, 0.42, 0.1).put(arrow, 0, 0.36, 0.1, -90, SUN)


@icon("Star Base", STATION)
def _(f):
    f.glow(0, 0.95, 0.75, SUN, 1.1).polygon(ell(0, 0.98, 0.4, 0.3, 0, pi, TAU, 20), SUN).rim(STATION)
    f.oval(0, -0.02, 0.6, 0.15, STEEL).polygon([(-0.16, 0.06), (0.16, 0.06), (0.05, 0.5), (-0.05, 0.5)], STEEL).polygon(ell(0, -0.08, 0.32, 0.3, 0, pi, TAU, 20), STATION).line(0, -0.36, 0, -0.62, 0.05, STEEL).disc(0, -0.62, 0.055, RED)
    for i in range(7):
        f.disc(-0.42 + 0.14 * i, -0.01, 0.035, SUN)
    f.put(dart, -0.5, -0.4, 0.1, 30).put(dart, 0.52, -0.34, 0.1, 150)


@icon("Warships", STATION)
def _(f):
    f.put(warship, 0.02, 0, 0.7, -35).put(warship, -0.42, -0.34, 0.24, -35, mix(STEEL, INK, 0.3)).put(warship, 0.36, 0.42, 0.24, -35, mix(STEEL, INK, 0.3))


@icon("Orbital Defences", STATION, True)
def _(f):
    limb(f, (32, 92, 128), LEAF, 1.1, 0.7)
    f.arc(0, 1.1, 1.0, 0.03, CYAN, 215, 325)
    g = f.at(0, -0.06, 1, -40)
    g.line(0.1, -0.09, 0.62, -0.09, 0.08, STEEL).line(0.1, 0.09, 0.62, 0.09, 0.08, STEEL).glow(0.7, 0, 0.26, RED, 1.2)
    f.disc(0, -0.06, 0.24, STATION).disc(0, -0.06, 0.12, DARK).polygon([(-0.34, 0.16), (0.34, 0.16), (0.24, 0.3), (-0.24, 0.3)], STEEL)
    f.put(rock, 0.6, -0.56, 0.1, 0, ROCK, 1)


@icon("Kinetic Bombardment", STATION, True)
def _(f):
    limb(f, (150, 84, 62), FIRE, 1.05, 0.72, 0.05)
    for x, y, s in ((-0.3, -0.5, 1.0), (0.22, -0.36, 1.25), (0.5, -0.66, 0.7)):
        g = f.at(x, y, s, 14)
        g.polygon([(-0.035, 0), (0, -0.4), (0.035, 0)], FIRE).polygon([(-0.05, 0), (0.05, 0), (0.05, 0.26), (0, 0.36), (-0.05, 0.26)], STEEL)
    f.glow(-0.2, 0.36, 0.34, FIRE, 1.1).put(star, -0.2, 0.36, 0.2, 10, SUN, 8, 0.45).curve(ell(-0.2, 0.42, 0.34, 0.12, 0, pi, TAU, 14), 0.035, SUN)


@icon("Orbital Tugs", STATION)
def _(f):
    f.put(moon, 0.24, -0.04, 0.4)
    f.box(-0.42, -0.2, -0.16, 0.14, SUN).line(-0.2, -0.16, 0.0, -0.36, 0.06, STEEL).line(-0.2, 0.1, 0.0, 0.3, 0.06, STEEL).disc(-0.3, -0.03, 0.07, BLUE)
    flame(f.at(-0.42, -0.03, 1, 90), 0, 0, 0.42, 0.13, CYAN, WHITE)
    f.put(arrow, 0.24, 0.58, 0.24, 0, STATION)


@icon("Stellar Destabiliser", STATION)
def _(f):
    f.glow(0, 0, 0.8, FIRE, 1.3).put(star, 0, 0, 0.74, 12, FIRE, 11, 0.6).disc(0, 0, 0.34, SUN).disc(0, 0, 0.17, INK)
    for a in (20, 95, 160, 235, 305):
        t = math.radians(a)
        f.curve([(0.17 * cos(t), 0.17 * sin(t)), (0.25 * cos(t + 0.25), 0.25 * sin(t + 0.25)), (0.33 * cos(t - 0.05), 0.33 * sin(t - 0.05)), (0.42 * cos(t + 0.15), 0.42 * sin(t + 0.15))], 0.035, INK)
    for x, y, a in around(4, 0.7, 45):
        f.put(arrow, x, y, 0.1, a + 180, STATION)


# ---------------------------------------------------------------- orbiters

@icon("Solar Mirrors", ORBITER, True)
def _(f):
    limb(f, (32, 92, 128), LEAF)
    f.put(sun, -0.52, -0.44, 0.2).polygon([(-0.4, -0.36), (0.3, -0.46), (0.5, -0.06)], SUN, 0.35).polygon([(0.3, -0.46), (0.5, -0.06), (0.14, 0.54), (-0.2, 0.52)], SUN, 0.35)
    f.at(0.42, -0.26, 1, -28).oval(0, 0, 0.09, 0.3, STEEL).oval(-0.03, 0, 0.06, 0.26, WHITE)
    f.put(wheat, -0.03, 0.44, 0.16)


@icon("Prospecting Sensors", ORBITER, True)
def _(f):
    ground(f, 0.02, SOIL)
    ground(f, 0.4, (104, 66, 56))
    f.put(satellite, 0, -0.56, 0.32)
    for i in range(3):
        f.arc(0, -0.5, 0.42 + 0.22 * i, 0.04, mix(CYAN, INK, 0.15 * i), 62, 118)
    f.put(gem, 0, 0.42, 0.2, 0, MAG).put(gem, -0.42, 0.3, 0.12, 0, SUN).put(gem, 0.4, 0.22, 0.12, 0, CYAN)


@icon("Weather Forecasting", ORBITER)
def _(f):
    f.put(sun, 0.24, -0.26, 0.4).put(cloud, -0.08, 0.04, 0.52)
    for i in range(4):
        f.put(drop, -0.4 + 0.22 * i, 0.5 + 0.08 * (i % 2), 0.1)


@icon("Orbital Imaging", ORBITER)
def _(f):
    for x, y in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        f.curve([(0.62 * x, 0.36 * y), (0.62 * x, 0.6 * y), (0.38 * x, 0.6 * y)], 0.06, ORBITER)
    f.put(globe, 0, 0, 0.42).line(-0.12, 0, 0.12, 0, 0.03, WHITE).line(0, -0.12, 0, 0.12, 0.03, WHITE).disc(0.46, -0.46, 0.05, RED)


@icon("Asteroid Tracking", ORBITER)
def _(f):
    f.line(-0.62, 0.6, 0.62, -0.5, 0.025, DARK)
    for i in range(3):
        f.disc(-0.62 + 0.22 * i, 0.6 - 0.195 * i, 0.035, ORBITER)
    f.put(rock, 0.1, -0.04, 0.32).arc(0.1, -0.04, 0.46, 0.05, RED)
    for a in range(0, 360, 90):
        t = math.radians(a)
        f.line(0.1 + 0.38 * cos(t), -0.04 + 0.38 * sin(t), 0.1 + 0.58 * cos(t), -0.04 + 0.58 * sin(t), 0.05, RED)


@icon("Space Weather Monitors", ORBITER)
def _(f):
    f.glow(-0.78, 0, 0.62, FIRE, 1.1).disc(-0.86, 0, 0.32, SUN).rim(ORBITER)
    for i in range(3):
        f.arc(-0.86, 0, 0.62 + 0.2 * i, 0.06, mix(FIRE, INK, 0.2 * i), -32, 32)
    f.put(satellite, 0.4, 0, 0.36, 70)


@icon("Deep Radar", ORBITER, True)
def _(f):
    ground(f, 0.0, (196, 222, 240))
    ground(f, 0.2, (120, 92, 84))
    f.oval(-0.1, 0.5, 0.36, 0.14, BLUE).oval(-0.16, 0.46, 0.2, 0.05, CYAN)
    f.put(satellite, 0.1, -0.52, 0.32)
    for x in (-0.24, -0.04, 0.16, 0.36):
        f.curve([(x * 0.4 + 0.08, -0.38), (x, 0.4)], 0.03, ORBITER, 0.8)


@icon("Gravimetry", ORBITER)
def _(f):
    f.oval(0, 0.46, 0.6, 0.2, (92, 80, 100)).glow(0.16, 0.44, 0.24, MAG, 1.2).disc(0.16, 0.44, 0.08, MAG)
    f.line(-0.5, -0.62, 0.5, -0.62, 0.08, STEEL).line(-0.16, -0.6, 0.12, 0.1, 0.04, STEEL).line(-0.16, -0.6, -0.16, 0.12, 0.02, DARK)
    f.disc(0.13, 0.14, 0.12, ORBITER)
    f.arc(-0.16, -0.6, 0.5, 0.03, SUN, 68, 90)
    for r in (0.34, 0.48):
        f.arc(0.16, 0.44, r, 0.03, MAG, 215, 325)


@icon("Navigation Network", ORBITER)
def _(f):
    f.put(globe, 0, 0, 0.36)
    p = around(4, 0.64, -45)
    for i in range(4):
        f.line(p[i][0], p[i][1], p[(i + 1) % 4][0], p[(i + 1) % 4][1], 0.03, ORBITER)
    for x, y, a in p:
        f.put(satellite, x, y, 0.17, a + 90)
    f.disc(0.06, -0.1, 0.05, RED).polygon([(0.0, -0.09), (0.12, -0.09), (0.06, 0.06)], RED)


@icon("Interferometer Array", ORBITER)
def _(f):
    p = around(3, 0.52, -90)
    for i in range(3):
        f.line(p[i][0], p[i][1], p[(i + 1) % 3][0], p[(i + 1) % 3][1], 0.035, RED)
    for x, y, a in p:
        f.disc(x, y, 0.19, STEEL).disc(x, y, 0.14, INK).arc(x, y, 0.08, 0.03, CYAN)
    for i in range(5):
        f.line(-0.14 + 0.07 * i, -0.0 - 0.09 * (1 - abs(i - 2) / 2.4), -0.14 + 0.07 * i, 0.06 + 0.09 * (1 - abs(i - 2) / 2.4), 0.035, SUN)


@icon("Orbital Lenses", ORBITER, True)
def _(f):
    ground(f, 0.52, (92, 128, 62))
    for x in (-0.36, -0.12, 0.12, 0.36):
        f.line(x, -0.74, x, -0.2, 0.035, SUN)
    f.polygon([(-0.42, -0.2), (0.42, -0.2), (0.06, 0.56), (-0.06, 0.56)], SUN, 0.35)
    f.polygon(ell(0, 0.3, 0.72, 0.64, 0, pi + 0.92, TAU - 0.92, 20) + ell(0, -0.72, 0.72, 0.64, 0, 0.92, pi - 0.92, 20), (170, 226, 250)).line(-0.64, -0.21, -0.42, -0.21, 0.05, STEEL).line(0.42, -0.21, 0.64, -0.21, 0.05, STEEL)
    f.glow(0, 0.54, 0.24, SUN, 1.2)
    for x in (-0.36, 0, 0.36):
        f.put(wheat, x, 0.5, 0.15)


@icon("Climate Engineering", ORBITER)
def _(f):
    f.put(globe, -0.12, 0.02, 0.5).put(cloud, -0.36, -0.36, 0.2, 0, WHITE).put(cloud, 0.12, 0.3, 0.18, 0, WHITE)
    f.line(0.56, -0.4, 0.56, 0.3, 0.17, STEEL).line(0.56, -0.4, 0.56, 0.3, 0.1, INK).line(0.56, -0.02, 0.56, 0.3, 0.08, RED).disc(0.56, 0.36, 0.14, STEEL).disc(0.56, 0.36, 0.1, RED)


@icon("Quantum Relays", ORBITER)
def _(f):
    for s, c in ((-1, CYAN), (1, MAG)):
        f.glow(s * 0.46, 0, 0.34, c, 1.2).disc(s * 0.46, 0, 0.14, c).put(arrow, s * 0.46, 0, 0.17, 90 * s, WHITE).arc(s * 0.46, 0, 0.26, 0.035, ORBITER)
    for k in (0, pi):
        f.curve([(x, 0.16 * sin(4 * pi * (x + 0.24) / 0.48 + k) * cos(pi * x / 0.6)) for x in spread(-0.24, 0.24, 36)], 0.035, mix(CYAN, MAG, 0.5))


@icon("Stellar Engineering", ORBITER)
def _(f):
    f.glow(0, 0, 0.6, SUN, 1.2).disc(0, 0, 0.32, SUN)
    f.polygon(ell(0, 0, 0.32, 0.32, 0, 0, pi, 24), FIRE).line(-0.32, 0, 0.32, 0, 0.035, WHITE)
    for x, y, a in around(3, 0.62, 30):
        g = f.at(x, y, 1, a)
        g.arc(0, 0, 0.14, 0.09, STEEL, 100, 260).line(0.0, 0, 0.12, 0, 0.09, ORBITER)
    f.put(swing, 0, 0, 0.46, 0, WHITE, -70, 10, 1, 0.08).put(swing, 0, 0, 0.46, 0, WHITE, 110, 190, 1, 0.08)


@icon("Planetary Shields", ORBITER)
def _(f):
    f.put(globe, 0, 0.12, 0.42).glow(0, 0.12, 0.72, CYAN, 0.7, 0.35)
    for i in range(6):
        f.arc(0, 0.12, 0.6, 0.08, CYAN, 184 + 29.4 * i, 184 + 29.4 * i + 24)
    f.put(rock, 0.42, -0.58, 0.12).put(star, 0.3, -0.42, 0.14, 0, SUN, 8, 0.4).line(-0.44, -0.72, -0.3, -0.48, 0.05, FIRE).put(star, -0.3, -0.42, 0.12, 0, SUN, 8, 0.4)


@icon("Gravitational Wave Observatory", ORBITER)
def _(f):
    for s in (0, pi):  # two bodies spiralling in, and the wave they send out
        f.curve([(0.036 * t * cos(t + s), 0.036 * t * sin(t + s)) for t in spread(4, 17.5, 60)], 0.045, mix(CYAN, BLUE, 0.3))
    f.disc(-0.1, -0.03, 0.12, INK).disc(0.1, 0.03, 0.12, INK).arc(-0.1, -0.03, 0.12, 0.05, ORBITER).arc(0.1, 0.03, 0.12, 0.05, ORBITER)


@icon("Starlifting", ORBITER, True)
def _(f):
    f.glow(-0.2, 0.75, 0.95, FIRE, 1.2).disc(-0.2, 0.8, 0.6, SUN)
    f.curve([(-0.1 + 0.42 * t + 0.05 * sin(9 * t), 0.22 - 0.5 * t) for t in spread(0, 1, 20)], 0.15, FIRE).curve([(-0.1 + 0.42 * t + 0.05 * sin(9 * t), 0.22 - 0.5 * t) for t in spread(0, 1, 20)], 0.06, SUN)
    for t in (0.2, 0.5, 0.8):
        f.loop(-0.1 + 0.42 * t, 0.22 - 0.5 * t, 0.16, 0.06, 0.035, CYAN, 40)
    f.at(0.4, -0.42, 1, 40).box(-0.24, -0.14, 0.24, 0.14, STEEL).box(-0.24, 0.06, 0.24, 0.14, ORBITER).disc(0, -0.03, 0.06, MAG)


@icon("Hyperspectral Scanners", ORBITER, True)
def _(f):
    cs = (RED, FIRE, SUN, LEAF, CYAN, MAG)
    for i, c in enumerate(cs):
        a, b = -0.54 + 0.18 * i, -0.54 + 0.18 * (i + 1)
        f.polygon([(0.12 * a, -0.4), (0.12 * b, -0.4), (b, 0.5), (a, 0.5)], c, 0.85)
    ground(f, 0.5, (96, 80, 84))
    f.put(satellite, 0, -0.52, 0.36)


@icon("Ocean Mapping", ORBITER, True)
def _(f):
    ground(f, -0.16, SEA)
    f.curve([(x, -0.16 + 0.03 * sin(14 * x)) for x in spread(-0.84, 0.84, 40)], 0.05, CYAN)
    f.polygon([(x, 0.34 - 0.2 * sin(3.1 * x + 1) + 0.06 * sin(9 * x)) for x in spread(-0.84, 0.84, 30)] + [(0.7, 0.9), (-0.7, 0.9)], (24, 48, 86))
    f.rim(ORBITER)
    f.put(satellite, -0.1, -0.56, 0.28)
    for i in range(3):
        f.arc(-0.1, -0.5, 0.5 + 0.17 * i, 0.03, SUN, 66, 114)
    f.put(fish, 0.42, 0.06, 0.14, 0, ORBITER).put(fish, 0.18, 0.24, 0.1, 0, ORBITER)


@icon("Crop Monitoring", ORBITER, True)
def _(f):
    g = f.at(0, 0.38, 1)
    for i in range(5):
        for j in range(3):
            x0, x1, y0, y1 = -0.7 + 0.28 * i, -0.42 + 0.28 * i, -0.24 + 0.2 * j, -0.04 + 0.2 * j
            c = RED if (i, j) == (3, 1) else (LEAF if (i + j) % 2 else (70, 150, 84))
            k = lambda x, y: (x * (0.72 + 0.6 * (y + 0.24)), y)
            g.polygon([k(x0, y0), k(x1, y0), k(x1, y1), k(x0, y1)], c)
    f.put(satellite, 0, -0.52, 0.32).line(0, -0.42, 0.3, 0.28, 0.025, SUN).line(0, -0.42, 0.42, 0.28, 0.025, SUN).put(lens, 0.36, 0.34, 0.2, 0, STEEL)


@icon("Subsurface Sounding", ORBITER, True)
def _(f):
    for y, c in ((-0.12, SOIL), (0.1, (124, 82, 66)), (0.34, (96, 62, 60)), (0.58, (66, 44, 54))):
        f.polygon([(x, y + 0.05 * sin(4 * x + 9 * y)) for x in spread(-0.86, 0.86, 24)] + [(0.86, 0.95), (-0.86, 0.95)], c)
    f.rim(ORBITER)
    f.curve([(-0.62 + 0.0155 * i, -0.44 + 0.22 * sin(0.8 * i) * math.exp(-((i - 40) / 12) ** 2) + 0.1 * sin(1.1 * i) * math.exp(-((i - 62) / 6) ** 2)) for i in range(81)], 0.035, CYAN)
    for x in (-0.3, 0, 0.3):
        f.put(arrow, x, 0.2, 0.17, 90, ORBITER, 0.24)


@icon("Gas Plume Tracking", ORBITER, True)
def _(f):
    f.disc(0, 1.02, 0.8, (200, 220, 236)).line(-0.4, 0.5, -0.1, 0.62, 0.03, BLUE).line(0.1, 0.44, 0.34, 0.6, 0.03, BLUE)
    for x, h, t in ((-0.16, 0.66, -0.2), (0.06, 0.82, 0.04), (0.24, 0.56, 0.26)):
        f.polygon([(x - 0.03, 0.3), (x + 0.03, 0.3), (x + t + 0.14, 0.3 - h), (x + t - 0.14, 0.3 - h)], CYAN, 0.45)
    for x, y, r in ((-0.36, -0.36, 0.07), (-0.24, -0.16, 0.045), (0.1, -0.5, 0.08), (0.12, -0.2, 0.05), (0.5, -0.26, 0.06)):
        f.disc(x, y, r, WHITE)
    f.arc(0.02, -0.3, 0.36, 0.04, ORBITER, 200, 250).arc(0.02, -0.3, 0.36, 0.04, ORBITER, 290, 340).arc(0.02, -0.3, 0.36, 0.04, ORBITER, 20, 70).arc(0.02, -0.3, 0.36, 0.04, ORBITER, 110, 160)


@icon("Solar Observatories", ORBITER)
def _(f):
    f.glow(-0.22, -0.18, 0.7, SUN, 1.2).disc(-0.22, -0.18, 0.4, SUN).disc(-0.34, -0.26, 0.06, FIRE).disc(-0.1, -0.06, 0.08, FIRE).disc(-0.08, -0.05, 0.04, INK).curve(ell(0.12, -0.32, 0.13, 0.16, 0.9, pi, TAU, 14), 0.045, FIRE)
    g = f.at(0.36, 0.38, 1, -135)
    g.box(-0.26, -0.13, 0.2, 0.13, STEEL).box(0.2, -0.17, 0.32, 0.17, DARK).box(-0.36, -0.08, -0.26, 0.08, DARK)
    for s in (-1, 1):
        g.box(-0.12, s * 0.17, 0.08, s * 0.46, BLUE)


@icon("Tidal Models", ORBITER)
def _(f):
    f.oval(0, 0.04, 0.5, 0.4, CYAN, alpha=0.35).oval(0, 0.04, 0.44, 0.36, BLUE).disc(0, 0.04, 0.3, LEAF).polygon(ell(0.08, 0.0, 0.16, 0.1, 0.5), (60, 150, 84))
    f.put(moon, 0.68, -0.3, 0.13).arc(0, 0.04, 0.74, 0.025, DARK, 150, 325)
    f.put(arrow, 0.46, 0.04, 0.11, -14, WHITE).put(arrow, -0.46, 0.04, 0.11, 180, WHITE)


@icon("Signal Boosters", ORBITER)
def _(f):
    f.line(0, -0.24, -0.26, 0.66, 0.06, STEEL).line(0, -0.24, 0.26, 0.66, 0.06, STEEL).line(-0.08, 0.06, 0.08, 0.06, 0.05, STEEL)
    f.line(-0.09, 0.06, 0.2, 0.44, 0.04, DARK).line(0.09, 0.06, -0.2, 0.44, 0.04, DARK).line(-0.2, 0.44, 0.2, 0.44, 0.05, STEEL)
    f.glow(0, -0.3, 0.3, FIRE, 1.2).disc(0, -0.3, 0.1, FIRE)
    f.put(waves, 0, -0.3, 0.62, 0, ORBITER, 3, 0.36, 0.28).put(waves, 0, -0.3, 0.62, 180, ORBITER, 3, 0.36, 0.28)


@icon("Orbital Census", ORBITER, True)
def _(f):
    limb(f, (32, 92, 128), LEAF, 1.2, 0.72)
    f.polygon([(-0.05, -0.36), (0.05, -0.36), (0.56, 0.42), (-0.56, 0.42)], ORBITER, 0.3)
    f.put(satellite, 0, -0.5, 0.34)
    for x, y, c in ((-0.3, 0.24, CYAN), (0.0, 0.14, WHITE), (0.3, 0.24, SUN)):
        f.put(person, x, y, 0.17, 0, c)


@icon("Storm Steering", ORBITER)
def _(f):
    g = f.at(-0.12, 0.06)
    for s in (0, pi):
        g.curve([((0.1 + 0.095 * t) * cos(t + s), (0.1 + 0.095 * t) * sin(t + s)) for t in spread(0, 4.4, 40)], 0.13, STEEL)
    g.disc(0, 0, 0.17, STEEL).disc(0, 0, 0.08, INK)
    f.curve([(0.62 * cos(t), 0.0 + 0.62 * sin(t)) for t in spread(-1.5, -0.2, 16)], 0.06, ORBITER).at(0.61, -0.1, 0.17, 84).polygon([(1, 0), (0, -0.7), (0, 0.7)], ORBITER)


@icon("Laser Comms", ORBITER)
def _(f):
    f.put(globe, -0.46, 0.4, 0.24).put(globe, 0.46, -0.4, 0.2, 0, (176, 96, 62), (206, 130, 84))
    f.line(-0.28, 0.24, 0.32, -0.28, 0.12, RED, 0.4).line(-0.28, 0.24, 0.32, -0.28, 0.04, WHITE)
    for i in range(6):
        t = 0.12 + 0.15 * i
        x, y = -0.28 + 0.6 * t, 0.24 - 0.52 * t
        f.at(x - 0.13, y - 0.15, 1, -41).box(-0.03, -0.045, 0.03 if i % 2 else 0.0, 0.045, CYAN)
        f.at(x + 0.13, y + 0.15, 1, -41).box(-0.03, -0.045, 0.0 if i % 2 else 0.03, 0.045, SUN)


@icon("Magnetosphere Mapping", ORBITER)
def _(f):
    for L, c in ((0.42, CYAN), (0.66, mix(CYAN, BLUE, 0.5)), (0.92, BLUE)):  # a dipole's lines: r = L cos² of the latitude
        for s in (-1, 1):
            f.curve([(s * L * cos(t) ** 3, L * cos(t) ** 2 * sin(t)) for t in spread(-1.35, 1.35, 30)] if L < 0.8 else [(s * 0.78 * cos(t) ** 3, 1.35 * cos(t) ** 2 * sin(t)) for t in spread(-1.35, 1.35, 30)], 0.035, c)
    f.put(globe, 0, 0, 0.21).line(0, -0.36, 0, -0.18, 0.04, RED).line(0, 0.18, 0, 0.36, 0.04, WHITE).put(satellite, 0.5, -0.46, 0.17, 30)


@icon("Ring Surveys", ORBITER)
def _(f):
    f.put(ringed, -0.06, 0.04, 0.68).put(gem, 0.46, -0.32, 0.12, 0, MAG).arc(0.46, -0.32, 0.2, 0.04, WHITE).line(0.6, -0.18, 0.7, -0.07, 0.06, WHITE)
    for x, y in ((-0.5, 0.34), (-0.3, 0.42), (0.16, 0.36)):
        f.put(star, x, y, 0.06, 0, WHITE)


@icon("Defense Grid", ORBITER)
def _(f):
    f.put(globe, 0, 0.34, 0.3)
    p = [(-0.6, 0.12), (-0.34, -0.2), (0, -0.32), (0.34, -0.2), (0.6, 0.12)]
    f.curve(p, 0.035, CYAN)
    for x, y in p:
        f.disc(x, y, 0.07, STEEL).disc(x, y, 0.035, RED)
    f.put(rock, 0.2, -0.62, 0.13, 0, ROCK, 1).line(0, -0.32, 0.16, -0.54, 0.035, RED).line(0.34, -0.2, 0.24, -0.54, 0.035, RED).put(star, 0.2, -0.52, 0.12, 0, SUN, 8, 0.4)


@icon("Sky Surveys", ORBITER, True)
def _(f):
    ground(f, 0.5, (52, 62, 82))
    pts = [(-0.56, -0.2), (-0.34, -0.48), (-0.04, -0.34), (0.2, -0.6), (0.5, -0.4), (0.36, -0.08)]
    f.curve(pts, 0.022, ORBITER)
    for i, (x, y) in enumerate(pts):
        f.put(star, x, y, 0.1 if i % 2 else 0.075, 0, WHITE)
    f.polygon(ell(0, 0.5, 0.3, 0.32, 0, pi, TAU, 24), STEEL).box(-0.34, 0.48, 0.34, 0.6, DARK).at(0, 0.32, 1, -60).box(0.0, -0.06, 0.34, 0.06, INK).box(0.08, -0.045, 0.38, 0.045, ORBITER)


@icon("Hazard Navigation", ORBITER)
def _(f):
    f.polygon([(-0.18, -0.58), (0.38, 0.4), (-0.74, 0.4)], SUN).polygon([(-0.18, -0.38), (0.21, 0.3), (-0.57, 0.3)], INK).line(-0.18, -0.14, -0.18, 0.1, 0.075, SUN).disc(-0.18, 0.21, 0.045, SUN)
    f.curve([(-0.66, 0.6), (-0.1, 0.56), (0.36, 0.3), (0.56, -0.1)], 0.045, CYAN).put(dart, 0.6, -0.24, 0.2, -76)


@icon("Hazard Mining Rigs", ORBITER, True)
def _(f):
    f.glow(0.1, 0.62, 0.5, RED, 1.2).put(rock, 0.02, 0.52, 0.42, 0, (110, 70, 80))
    f.box(-0.34, -0.42, 0.34, -0.08, SUN)
    for i in range(4):
        f.polygon([(-0.34 + 0.18 * i, -0.08), (-0.26 + 0.18 * i, -0.08), (-0.16 + 0.18 * i, -0.24), (-0.24 + 0.18 * i, -0.24)], INK)
    for s in (-1, 1):
        f.curve([(s * 0.3, -0.12), (s * 0.54, 0.08), (s * 0.44, 0.34)], 0.07, STEEL)
    f.polygon([(-0.09, -0.08), (0.09, -0.08), (0, 0.26)], STEEL).box(-0.14, -0.56, 0.14, -0.42, STEEL).disc(0, -0.62, 0.06, RED)


@icon("Faraday Hulls", ORBITER)
def _(f):
    for i in range(4):
        for s in (-1, 1):
            f.curve([(x, s * (0.08 + 0.13 * i + (0.46 - 0.1 * i) * math.exp(-(x / 0.34) ** 2))) for x in spread(-0.74 + 0.07 * i, 0.74 - 0.07 * i, 24)], 0.028, mix(MAG, INK, 0.18 * i))
    f.disc(0, 0, 0.42, INK)
    for a in (0.14, 0.28, 0.4):
        f.loop(0, 0, a, 0.4, 0.028, ORBITER)
    for y in (-0.24, 0, 0.24):
        w = sqrt(0.16 - y * y)
        f.line(-w, y, w, y, 0.028, ORBITER)
    f.put(dart, 0.02, 0, 0.2, -90)


# ---------------------------------------------------------------- industry

@icon("Fuel Refining", INDUSTRY, True)
def _(f):
    ground(f, 0.56, (74, 66, 84))
    f.box(-0.52, -0.3, -0.32, 0.58, STEEL).box(-0.22, -0.52, -0.02, 0.58, INDUSTRY).box(0.1, 0.16, 0.58, 0.58, STEEL).oval(0.34, 0.16, 0.24, 0.07, DARK)
    flame(f.at(-0.12, -0.5, 1, 180), 0, 0, 0.24, 0.07)
    f.line(-0.32, 0.0, -0.22, 0.0, 0.05, DARK).line(-0.02, 0.0, 0.34, 0.0, 0.05, DARK).line(0.34, 0.0, 0.34, 0.16, 0.05, DARK).put(drop, 0.34, 0.38, 0.13, 0, FIRE)
    for y in (-0.1, 0.12, 0.34):
        f.line(-0.52, y, -0.32, y, 0.03, DARK).line(-0.22, y - 0.14, -0.02, y - 0.14, 0.03, INK)


@icon("Exotic Matter Refining", INDUSTRY)
def _(f):
    f.glow(0, -0.06, 0.62, MAG, 1.2).put(crystal, 0, -0.02, 0.44)
    for s in (-1, 1):
        f.arc(0, 0, 0.62, 0.08, STEEL, 90 + s * 55 - 28, 90 + s * 55 + 28)
    f.curve([(-0.4, 0.4), (-0.3, 0.6), (0.3, 0.6), (0.4, 0.4)], 0.09, INDUSTRY)
    for x, y, r in ((-0.44, -0.3, 0.05), (0.42, -0.36, 0.06), (0.52, -0.04, 0.035), (-0.54, 0.02, 0.035)):
        f.disc(x, y, r, MAG)


@icon("Quantum Computing", INDUSTRY)
def _(f):
    for i, (y, w) in enumerate(((-0.56, 0.44), (-0.3, 0.36), (-0.06, 0.28), (0.16, 0.2))):  # the cooler: each plate colder than the last
        f.oval(0, y + 0.03, w, 0.075, mix(SOIL, INK, 0.2)).oval(0, y, w, 0.075, SUN)
        if i < 3:
            for s in (-1, 1):
                f.line(s * w * 0.55, y + 0.05, s * w * 0.5, y + 0.22, 0.028, INDUSTRY)
    f.line(0, 0.2, 0, 0.32, 0.05, INDUSTRY).glow(0, 0.46, 0.36, CYAN, 1.3).box(-0.13, 0.33, 0.13, 0.59, DARK).put(atom, 0, 0.46, 0.11, 0, CYAN, WHITE, 0.14)


@icon("Interplanetary Commerce", INDUSTRY)
def _(f):
    f.put(globe, -0.5, 0.34, 0.22).put(globe, 0.5, -0.34, 0.22, 0, (176, 96, 62), (206, 130, 84))
    f.curve(ell(0, 0, 0.62, 0.34, -0.6, pi, TAU, 28), 0.04, INDUSTRY).curve(ell(0, 0, 0.62, 0.34, -0.6, 0, pi, 28), 0.04, CYAN)
    f.put(freighter, -0.2, -0.28, 0.2, -36).put(coin, 0.2, 0.28, 0.14)


@icon("Nanofabrication", INDUSTRY)
def _(f):
    for x, y in hexes(2, 0.15):
        if not (x > 0.2 and y < 0):
            f.curve(hexagon(x - 0.05, y + 0.08, 0.15) + hexagon(x - 0.05, y + 0.08, 0.15)[:1], 0.03, DARK)
    for x, y in hexes(2, 0.15):
        if not (x > 0.2 and y < 0):
            f.disc(x + 0.1, y + 0.08, 0.04, INDUSTRY)
    g = f.at(0.3, -0.34, 1, 20)
    for a in (-60, 0, 60):
        t = math.radians(a)
        for s in (-1, 1):
            g.curve([(0, 0), (s * 0.2 * cos(t), 0.2 * sin(t) - 0.05), (s * 0.27 * cos(t), 0.27 * sin(t) + 0.09)], 0.035, STEEL)
    g.polygon(hexagon(0, 0, 0.14, pi / 6), CYAN).disc(0, 0, 0.05, INK)


@icon("Smelting Furnaces", INDUSTRY)
def _(f):
    g = f.at(-0.16, -0.22, 1, 38)
    g.polygon([(-0.36, -0.28), (0.36, -0.28), (0.26, 0.3), (-0.26, 0.3)], DARK).oval(0, -0.28, 0.36, 0.09, SUN).line(-0.32, 0.02, 0.32, 0.02, 0.05, STEEL)
    f.curve([(0.2, -0.26), (0.32, -0.08), (0.34, 0.3)], 0.11, FIRE).curve([(0.2, -0.26), (0.32, -0.08), (0.34, 0.3)], 0.045, SUN).glow(0.34, 0.36, 0.36, FIRE, 1.2)
    f.polygon([(0.0, 0.34), (0.66, 0.34), (0.56, 0.58), (0.1, 0.58)], STEEL).oval(0.33, 0.35, 0.28, 0.06, SUN)


@icon("Accounting Software", INDUSTRY)
def _(f):
    f.box(-0.58, -0.5, 0.58, 0.26, STEEL).box(-0.52, -0.44, 0.52, 0.2, INK).box(-0.1, 0.26, 0.1, 0.44, DARK).box(-0.3, 0.42, 0.3, 0.52, STEEL)
    for i, w in enumerate((0.3, 0.2, 0.26)):
        y = -0.3 + 0.17 * i
        f.line(-0.42, y, -0.42 + w, y, 0.05, CYAN).line(0.02, y, 0.14, y, 0.05, (LEAF, RED, LEAF)[i])
    f.put(coin, 0.34, -0.14, 0.13).line(-0.42, 0.13, 0.42, 0.13, 0.03, INDUSTRY)


@icon("Trade Guilds", INDUSTRY)
def _(f):
    f.line(0, -0.58, 0, 0.5, 0.07, STEEL).box(-0.24, 0.48, 0.24, 0.58, STEEL).line(-0.48, -0.4, 0.48, -0.4, 0.07, INDUSTRY).disc(0, -0.58, 0.08, SUN)
    for s in (-1, 1):
        f.line(s * 0.48, -0.4, s * 0.68, 0.06, 0.025, STEEL).line(s * 0.48, -0.4, s * 0.28, 0.06, 0.025, STEEL).polygon(ell(s * 0.48, 0.06, 0.24, 0.17, 0, 0, pi, 16), INDUSTRY)
    f.put(coin, -0.48, -0.04, 0.12).put(crate, 0.48, -0.04, 0.11)


@icon("Robotic Mining", INDUSTRY, True)
def _(f):
    ground(f, 0.44, SOIL)
    f.line(-0.44, 0.42, 0.2, 0.42, 0.24, DARK)
    for x in (-0.44, -0.23, -0.02, 0.2):
        f.disc(x, 0.42, 0.075, STEEL)
    f.box(-0.44, -0.04, 0.12, 0.28, INDUSTRY).box(-0.36, -0.28, 0.0, -0.04, STEEL).disc(-0.24, -0.16, 0.05, CYAN).disc(-0.1, -0.16, 0.05, CYAN).line(-0.18, -0.28, -0.18, -0.46, 0.03, STEEL).disc(-0.18, -0.48, 0.045, RED)
    f.line(0.1, 0.08, 0.34, -0.16, 0.08, STEEL).line(0.34, -0.16, 0.5, 0.12, 0.08, STEEL).polygon([(0.38, 0.1), (0.6, 0.02), (0.64, 0.4)], CYAN).put(rock, 0.62, 0.44, 0.12, 0, (96, 62, 60), 2)


@icon("Supply Chains", INDUSTRY)
def _(f):
    for i in range(3):
        g = f.at(-0.4 + 0.4 * i, 0.32 - 0.32 * i, 1, -38)
        g.curve([(-0.13, -0.11), (0.13, -0.11)] + ell(0.13, 0, 0.11, 0.11, 0, -pi / 2, pi / 2, 10) + [(-0.13, 0.11)] + ell(-0.13, 0, 0.11, 0.11, 0, pi / 2, 1.5 * pi, 10), 0.075, (INDUSTRY, STEEL, INDUSTRY)[i])
    f.put(crate, -0.36, -0.32, 0.2).put(house, 0.4, 0.4, 0.2)


@icon("Isotope Separation", INDUSTRY)
def _(f):
    for i, x in enumerate((-0.44, 0, 0.44)):  # centrifuges in a cascade
        f.line(x, -0.26, x, 0.34, 0.26, STEEL).box(x - 0.13, -0.04, x + 0.13, 0.02, INDUSTRY).disc(x, 0.22, 0.045, LEAF).arc(x, -0.46, 0.09, 0.035, CYAN, 200, 500)
    f.curve([(-0.44, 0.48), (-0.44, 0.6), (-0.22, 0.6), (-0.22, -0.62), (0, -0.62), (0, -0.4)], 0.035, FIRE).curve([(0, 0.48), (0, 0.6), (0.22, 0.6), (0.22, -0.62), (0.44, -0.62), (0.44, -0.4)], 0.035, SUN)


@icon("Recycling", INDUSTRY)
def _(f):
    for i in range(3):  # three arrows, each round one corner
        g = f.at(0, 0.06, 1, 120 * i)
        g.curve([(-0.32, -0.14), (-0.11, -0.5), (0.11, -0.5), (0.2, -0.34)], 0.15, (LEAF, CYAN, INDUSTRY)[i]).polygon([(0.36, -0.42), (0.04, -0.26), (0.33, -0.06)], (LEAF, CYAN, INDUSTRY)[i])


@icon("Fusion Power Grid", INDUSTRY, True)
def _(f):
    ground(f, 0.56, (60, 58, 84))
    f.glow(-0.36, -0.12, 0.44, MAG, 1.2).disc(-0.36, -0.12, 0.22, STEEL).disc(-0.36, -0.12, 0.15, INK).disc(-0.36, -0.12, 0.08, MAG).box(-0.44, 0.08, -0.28, 0.58, STEEL)
    for x, h in ((0.12, -0.24), (0.56, -0.14)):
        f.line(x, h, x - 0.1, 0.56, 0.035, STEEL).line(x, h, x + 0.1, 0.56, 0.035, STEEL).line(x - 0.14, h + 0.12, x + 0.14, h + 0.12, 0.04, STEEL).line(x - 0.05, 0.2, x + 0.05, 0.2, 0.03, STEEL)
    cable(f, -0.18, -0.12, 0.0, -0.12, 0.06, 0.025, SUN)
    cable(f, 0.25, -0.12, 0.43, -0.02, 0.08, 0.025, SUN)
    f.put(bolt, 0.34, -0.42, 0.18)


@icon("Arc Furnaces", INDUSTRY)
def _(f):
    f.polygon([(-0.52, 0.02), (0.52, 0.02), (0.4, 0.58), (-0.4, 0.58)], DARK).oval(0, 0.03, 0.52, 0.12, FIRE).oval(0, 0.04, 0.4, 0.075, SUN).glow(0, -0.02, 0.5, CYAN, 1.3, 0.7)
    for x in (-0.28, 0, 0.28):
        f.box(x - 0.065, -0.68 + 0.25 * (x * x), x + 0.065, -0.28, STEEL)
        f.curve([(x, -0.28), (x + 0.05, -0.2), (x - 0.04, -0.12), (x + 0.02, 0.0)], 0.04, WHITE)
    f.line(-0.44, 0.3, 0.44, 0.3, 0.05, INDUSTRY)


@icon("Strange Matter Synthesis", INDUSTRY)
def _(f):
    f.glow(0, 0, 0.7, MAG, 1.2, 0.7).disc(0, 0, 0.5, (70, 34, 96)).arc(0, 0, 0.5, 0.05, MAG)
    p = around(3, 0.25)
    for i, c in enumerate((RED, LEAF, BLUE)):
        x, y, _a = p[i]
        x1, y1, _b = p[(i + 1) % 3]
        f.curve([(x + (x1 - x) * t + 0.03 * sin(14 * t) * (y1 - y) * 4, y + (y1 - y) * t - 0.03 * sin(14 * t) * (x1 - x) * 4) for t in spread(0, 1, 16)], 0.035, SUN)
    for (x, y, _a), c in zip(p, (RED, LEAF, BLUE)):
        f.disc(x, y, 0.14, c).glow(x - 0.04, y - 0.05, 0.09, WHITE, 1.2)
    x, y, _a = p[0]
    f.curve([(x + 0.05, y - 0.05), (x - 0.02, y - 0.07), (x - 0.05, y - 0.03), (x + 0.05, y + 0.03), (x + 0.02, y + 0.07), (x - 0.05, y + 0.05)], 0.028, WHITE)


@icon("Post-Scarcity Economy", INDUSTRY)
def _(f):
    f.curve([(0.62 * cos(t) / (1 + sin(t) ** 2), 0.06 + 0.85 * sin(t) * cos(t) / (1 + sin(t) ** 2)) for t in spread(0, TAU, 60)], 0.13, SUN)
    f.put(crate, 0, -0.44, 0.13).put(wheat, -0.34, 0.06, 0.13).put(gem, 0.34, 0.06, 0.11, 0, CYAN).put(heart, 0, 0.5, 0.13)


@icon("Matter Compilers", INDUSTRY)
def _(f):
    for i in range(5):
        for j in range(6):
            if (i * 7 + j * 3) % 4 < 2 + (j < 3):
                f.box(-0.4 + 0.18 * i - 0.05, -0.66 + 0.11 * j - 0.03, -0.4 + 0.18 * i + 0.05, -0.66 + 0.11 * j + 0.03, mix(CYAN, INK, 0.45 - 0.09 * j))
    f.line(-0.56, 0.02, 0.56, 0.02, 0.08, STEEL).glow(0, 0.06, 0.5, CYAN, 1.3, 0.8)
    f.put(cog, 0, 0.36, 0.26, 0, INDUSTRY, 9)


@icon("Artilect Governance", INDUSTRY)
def _(f):
    for s in (-1, 1):
        for i in range(5):  # a laurel round an eye that never closes
            a = math.radians(90 + s * (24 + 26 * i))
            f.at(0.6 * cos(a), 0.6 * sin(a), 0.22, 90 + s * (24 + 26 * i) + s * 60).put(leaf, 0, 0, 1, 0, SUN, vein=False)
    f.put(eye, 0, 0, 0.42, 0, WHITE, RED)
    f.line(0, -0.32, 0, -0.5, 0.04, CYAN).disc(0, -0.52, 0.05, CYAN).line(-0.16, -0.28, -0.24, -0.4, 0.04, CYAN).disc(-0.26, -0.42, 0.05, CYAN).line(0.16, -0.28, 0.24, -0.4, 0.04, CYAN).disc(0.26, -0.42, 0.05, CYAN)


@icon("Computronium", INDUSTRY)
def _(f):
    up = lambda x, y, z: ((x - y) * 0.866, (x + y) * 0.5 - z)
    q = 0.6
    f.glow(0, 0, 0.8, CYAN, 1.4, 0.6)
    f.polygon([up(0, 0, q), up(q, 0, q), up(q, q, q), up(0, q, q)], mix(CYAN, DARK, 0.3)).polygon([up(0, q, q), up(q, q, q), up(q, q, 0), up(0, q, 0)], mix(DARK, INK, 0.2)).polygon([up(q, 0, q), up(q, q, q), up(q, q, 0), up(q, 0, 0)], DARK)
    for i in range(3):
        for j in range(3):
            a, b = 0.1 + 0.2 * i, 0.1 + 0.2 * j
            for p, c in ((up(a, b, q), WHITE), (up(a, q, b), CYAN if (i + j) % 2 else SUN), (up(q, a, b), SUN if (i * j) % 2 else CYAN)):
                f.disc(p[0], p[1], 0.04, c)
    for a, b in (((0.1, 0.1, q), (0.5, 0.1, q)), ((0.1, 0.5, q), (0.5, 0.5, q)), ((0.1, q, 0.3), (0.5, q, 0.3)), ((q, 0.1, 0.3), (q, 0.5, 0.3))):
        f.line(*up(*a), *up(*b), 0.025, WHITE)


@icon("Blast Furnaces", INDUSTRY, True)
def _(f):
    ground(f, 0.58, (74, 60, 66))
    f.polygon([(-0.12, -0.5), (0.12, -0.5), (0.3, 0.2), (0.24, 0.6), (-0.24, 0.6), (-0.3, 0.2)], STEEL)
    for y, w in ((-0.24, 0.2), (0.04, 0.27), (0.28, 0.3)):
        f.line(-w, y, w, y, 0.045, DARK)
    f.polygon(ell(0, 0.6, 0.12, 0.2, 0, pi, TAU, 14), FIRE).curve([(0, 0.6), (0.3, 0.64), (0.6, 0.62)], 0.07, SUN)
    flame(f.at(0, -0.48, 1, 180), 0, 0, 0.3, 0.09)
    f.line(-0.62, 0.52, -0.16, -0.44, 0.05, INDUSTRY).line(-0.62, 0.58, -0.5, 0.58, 0.05, INDUSTRY).put(crate, -0.42, 0.04, 0.08, -64, SOIL)


@icon("Distillation Towers", INDUSTRY, True)
def _(f):
    ground(f, 0.58, (74, 66, 84))
    for x, h in ((-0.4, 0.9), (0, 1.15), (0.4, 0.74)):
        f.line(x, 0.5 - h + 0.12, x, 0.5, 0.24, STEEL)
        for k in range(int(h / 0.22)):
            f.line(x - 0.12, 0.4 - 0.22 * k, x + 0.12, 0.4 - 0.22 * k, 0.04, (INDUSTRY, CYAN, SUN)[k % 3])
    f.curve([(-0.4, -0.34), (-0.4, -0.5), (-0.2, -0.5), (-0.2, 0.2), (-0.1, 0.2)], 0.04, DARK).curve([(0, -0.58), (0, -0.7), (0.24, -0.7), (0.24, 0.1), (0.3, 0.1)], 0.04, DARK)


@icon("Exotic Assays", INDUSTRY)
def _(f):
    f.put(gem, -0.12, -0.14, 0.3, 0, MAG).put(lens, -0.12, -0.12, 0.56, 0, STEEL)
    for i, h in enumerate((0.1, 0.26, 0.16, 0.34, 0.12)):
        f.box(0.12 + 0.1 * i - 0.4 + 0.0, 0.62 - 0.4 * h, 0.12 + 0.1 * i - 0.34, 0.62, (CYAN, MAG, SUN, LEAF, FIRE)[i])
    f.line(-0.36, 0.64, 0.2, 0.64, 0.03, STEEL)


@icon("Lean Manufacturing", INDUSTRY)
def _(f):
    f.line(-0.58, 0.3, 0.58, 0.3, 0.16, DARK)
    for i in range(6):
        f.disc(-0.55 + 0.22 * i, 0.3, 0.055, STEEL)
    for i, s in enumerate((0.2, 0.15, 0.11)):
        f.put(crate, -0.44 + 0.42 * i, 0.22 - s, s)
    f.put(arrow, 0, -0.32, 0.5, 0, LEAF, 0.16)


@icon("Commodity Futures", INDUSTRY)
def _(f):
    for i, (o, c) in enumerate(((0.36, 0.12), (0.12, 0.26), (0.24, -0.08), (-0.06, 0.06), (0.04, -0.32), (-0.3, -0.5))):
        x, k = -0.5 + 0.2 * i, LEAF if c < o else RED
        f.line(x, min(o, c) - 0.1, x, max(o, c) + 0.1, 0.03, k).box(x - 0.06, min(o, c), x + 0.06, max(o, c), k)
    f.line(-0.62, 0.54, 0.62, 0.54, 0.05, STEEL).put(clock, 0.36, 0.3, 0.2)


@icon("Logistics AI", INDUSTRY)
def _(f):
    n = [(-0.56, 0.1), (-0.24, -0.4), (-0.18, 0.44), (0.18, -0.02), (0.24, -0.52), (0.3, 0.46), (0.58, 0.06)]
    for i, j in ((0, 2), (1, 4), (2, 5), (4, 6), (2, 3), (1, 0), (5, 3)):
        f.line(*n[i], *n[j], 0.03, DARK)
    f.curve([n[0], n[1], n[3], n[6]], 0.07, CYAN)
    for i, (x, y) in enumerate(n):
        f.disc(x, y, 0.09, CYAN if i in (0, 1, 3, 6) else STEEL)
    f.put(chip, 0.18, -0.02, 0.19, 0, INDUSTRY, INK, 3).put(crate, -0.56, 0.1, 0.1, 0, SUN)


@icon("Research Grants", INDUSTRY)
def _(f):
    f.put(bulb, 0, -0.22, 0.42).polygon([(-0.5, 0.36), (-0.24, 0.28), (0.14, 0.36), (0.14, 0.46), (0.52, 0.28), (0.6, 0.38), (0.18, 0.66), (-0.5, 0.66)], SKIN).box(-0.6, 0.3, -0.46, 0.7, INDUSTRY).put(coin, -0.46, -0.1, 0.12).put(coin, 0.46, -0.1, 0.12)


@icon("Deep Drilling", INDUSTRY)
def _(f):
    f.disc(0, 0, 0.72, SOIL).disc(0, 0, 0.56, (176, 78, 48)).disc(0, 0, 0.36, FIRE).glow(0, 0, 0.36, SUN, 0.8).disc(0, 0, 0.14, WHITE)
    f.line(0, -0.78, 0, -0.3, 0.08, STEEL).polygon([(-0.09, -0.34), (0.09, -0.34), (0, -0.16)], WHITE)
    for s in (-1, 1):
        f.line(s * 0.02, -0.86, s * 0.14, -0.68, 0.04, INDUSTRY)
    f.arc(0, 0, 0.72, 0.05, LEAF, -78, 258)


@icon("Cryo-Extraction", INDUSTRY, True)
def _(f):
    ground(f, 0.0, (206, 230, 244))
    ground(f, 0.16, (110, 150, 196))
    f.put(flake, -0.46, 0.44, 0.15).put(flake, 0.42, 0.52, 0.11).box(-0.09, -0.3, 0.09, 0.44, STEEL).polygon([(-0.09, 0.44), (0.09, 0.44), (0, 0.6)], DARK)
    for i in range(3):
        f.put(chevron, 0, 0.34 - 0.2 * i, 0.09, 0, BLUE, 0.4)
    f.box(-0.24, -0.46, 0.24, -0.28, INDUSTRY).line(0.24, -0.36, 0.5, -0.36, 0.07, DARK).line(0.5, -0.36, 0.5, -0.12, 0.07, DARK).put(tank, 0.5, -0.14, 0.17, 0, STEEL, CYAN)
    for x in (-0.12, 0.06):
        f.disc(x, -0.58, 0.07, WHITE, 0.7).disc(x + 0.08, -0.68, 0.05, WHITE, 0.5)


@icon("Mining Lasers", INDUSTRY)
def _(f):
    f.put(rock, 0.32, 0.3, 0.38, 0, ROCK, 1)
    g = f.at(-0.42, -0.42, 1, 45)
    g.box(-0.26, -0.13, 0.14, 0.13, INDUSTRY).box(0.14, -0.08, 0.26, 0.08, STEEL).line(0.26, 0, 0.8, 0, 0.1, RED, 0.6).line(0.26, 0, 0.8, 0, 0.035, WHITE)
    f.glow(0.16, 0.16, 0.34, SUN, 1.2).put(star, 0.15, 0.15, 0.17, 10, WHITE, 6, 0.3)
    f.curve([(0.18, 0.2), (0.3, 0.26), (0.32, 0.42), (0.46, 0.5)], 0.04, FIRE)


@icon("Modular Factories", INDUSTRY)
def _(f):
    for i, (x, y, c) in enumerate(((-0.32, 0.3, INDUSTRY), (0.02, 0.3, STEEL), (0.36, 0.3, INDUSTRY), (-0.15, -0.02, STEEL))):
        f.box(x - 0.15, y - 0.14, x + 0.15, y + 0.14, c).put(cog, x, y, 0.09, 0, INK, 8, c)
    f.box(0.06, -0.52, 0.36, -0.24, INDUSTRY).put(cog, 0.21, -0.38, 0.09, 0, INK, 8, INDUSTRY).put(arrow, 0.21, -0.08, 0.1, 90, CYAN)
    f.line(-0.6, 0.52, 0.6, 0.52, 0.07, DARK).line(0.21, -0.72, 0.21, -0.54, 0.03, STEEL)


@icon("Patent Offices", INDUSTRY)
def _(f):
    f.put(paper, -0.08, -0.04, 0.58, 0, WHITE, DARK, 0).put(bulb, -0.12, -0.18, 0.24)
    for i in range(2):
        f.line(-0.34, 0.2 + 0.14 * i, 0.12, 0.2 + 0.14 * i, 0.045, DARK)
    f.polygon([(0.24, 0.38), (0.14, 0.72), (0.28, 0.64), (0.4, 0.74), (0.4, 0.38)], RED).put(star, 0.3, 0.32, 0.2, 0, INDUSTRY, 12, 0.8).disc(0.3, 0.32, 0.1, SUN)


@icon("Industrial Robots", INDUSTRY)
def _(f):
    f.put(arm, -0.2, 0.0, 0.62).line(-0.1, 0.56, 0.62, 0.56, 0.1, DARK).put(cog, 0.36, 0.26, 0.19, 0, STEEL, 9).glow(0.32, 0.02, 0.2, SUN, 1.2)


@icon("Exchange Networks", INDUSTRY)
def _(f):
    p = around(5, 0.54)
    for i in range(5):
        f.line(0, 0, p[i][0], p[i][1], 0.04, DARK).line(p[i][0], p[i][1], p[(i + 1) % 5][0], p[(i + 1) % 5][1], 0.03, DARK)
    for i, (x, y, _a) in enumerate(p):
        f.put(globe, x, y, 0.15, 40 * i, (SEA, (176, 96, 62), (96, 84, 130), (200, 160, 90), (70, 130, 110))[i], (LEAF, (206, 130, 84), (130, 118, 170), (226, 196, 130), (120, 190, 150))[i])
    f.put(coin, 0, 0, 0.2)


@icon("Particle Accelerators", INDUSTRY)
def _(f):
    f.ring(0.6, 0.11, STEEL).ring(0.6, 0.035, CYAN)
    for x, y, a in around(8, 0.6, 22.5):
        f.at(x, y, 1, a).box(-0.1, -0.09, 0.1, 0.09, INDUSTRY)
    f.glow(0, -0.6, 0.3, SUN, 1.1).put(star, 0, -0.6, 0.2, 0, WHITE, 8, 0.25)
    f.put(swing, 0, 0, 0.36, 0, CYAN, 120, 230, 1, 0.12).put(swing, 0, 0, 0.36, 0, RED, -60, 50, 1, 0.12)


@icon("Ore Sorting", INDUSTRY)
def _(f):
    g = f.at(-0.18, -0.3, 1, 14)
    g.line(-0.46, 0.12, 0.3, 0.12, 0.13, DARK)
    for x, k, c in ((-0.36, 0, ROCK), (-0.12, 2, SUN), (0.12, 4, ROCK)):
        g.put(rock, x, -0.06, 0.1, 0, c, k)
    f.curve([(0.2, -0.12), (0.34, 0.1), (0.4, 0.34)], 0.03, SUN).curve([(0.14, -0.08), (0.0, 0.1), (-0.12, 0.34)], 0.03, ROCK)
    f.polygon([(0.2, 0.38), (0.62, 0.38), (0.56, 0.62), (0.26, 0.62)], LEAF).polygon([(-0.34, 0.38), (0.08, 0.38), (0.02, 0.62), (-0.28, 0.62)], RED).put(rock, 0.41, 0.34, 0.1, 0, SUN, 2).put(rock, -0.13, 0.34, 0.1, 0, ROCK, 1)


@icon("Tidal Power", GOLD, True)
def _(f):
    ground(f, -0.12, SEA)
    f.curve([(x, -0.12 + 0.04 * sin(12 * x)) for x in spread(-0.84, 0.84, 40)], 0.06, CYAN)
    f.box(-0.06, 0.2, 0.06, 0.8, DARK).disc(0, 0.2, 0.09, STEEL)
    for i in range(3):
        f.at(0, 0.2, 1, 120 * i - 90).polygon([(0.06, -0.03), (0.2, -0.09), (0.44, 0), (0.06, 0.05)], WHITE)
    f.put(moon, -0.4, -0.5, 0.17).put(bolt, 0.4, -0.46, 0.2)


@icon("Continental Grid", GOLD, True)
def _(f):
    ground(f, 0.36, (92, 128, 72))
    f.line(-0.86, 0.36, 0.86, 0.36, 0.05, STEEL)
    for x in (-0.5, 0, 0.5):
        f.line(x, 0.36, x, 0.62, 0.07, STEEL)
    f.polygon([(-0.78, -0.02), (0.24, -0.02), (0.6, 0.2), (0.62, 0.32), (-0.78, 0.32)], WHITE).polygon([(0.2, 0.04), (0.32, 0.04), (0.5, 0.18), (0.2, 0.18)], DARK).line(-0.76, 0.24, 0.6, 0.24, 0.05, RED)
    for i in range(4):
        f.box(-0.7 + 0.22 * i, 0.04, -0.56 + 0.22 * i, 0.15, DARK)
    f.rim(GOLD)
    for x, h in ((-0.5, 0.3), (-0.26, 0.46), (0.0, 0.36)):
        f.put(tower, x, -0.08, 1, 0, 0.1, h, mix(STEEL, DARK, 0.5))
    f.put(bolt, 0.42, -0.36, 0.22)


@icon("Self-Replication", GOLD)
def _(f):
    def bot(g, c):
        g.box(-0.7, -0.5, 0.7, 0.5, c).disc(-0.3, -0.08, 0.17, INK).disc(0.3, -0.08, 0.17, INK).disc(-0.3, -0.08, 0.08, CYAN).disc(0.3, -0.08, 0.08, CYAN).line(0, -0.5, 0, -0.82, 0.1, c).disc(0, -0.86, 0.12, RED).line(-0.3, 0.3, 0.3, 0.3, 0.09, INK)
    bot(f.at(0, -0.38, 0.34), GOLD)
    for s in (-1, 1):
        f.line(s * 0.1, -0.16, s * 0.3, 0.12, 0.045, STEEL)
        bot(f.at(s * 0.36, 0.38, 0.32), STEEL)


@icon("Overclocking", GOLD)
def _(f):
    f.arc(0, 0.12, 0.58, 0.14, LEAF, 180, 250).arc(0, 0.12, 0.58, 0.14, SUN, 252, 300).arc(0, 0.12, 0.58, 0.14, RED, 302, 360)
    f.put(chip, 0, 0.42, 0.24, 0, DARK, FIRE, 3)
    f.line(0, 0.12, 0.42, -0.14, 0.07, WHITE).disc(0, 0.12, 0.09, WHITE)


# ---------------------------------------------------------------- biology

@icon("Hydroponics", BIO)
def _(f):
    f.box(-0.6, 0.12, 0.6, 0.5, (44, 110, 180)).line(-0.6, 0.12, 0.6, 0.12, 0.08, STEEL)
    for x in (-0.38, 0, 0.38):
        f.put(sprout, x, -0.2, 0.32 if x else 0.42)
        for k in (-1, 0, 1):
            f.curve([(x, 0.14), (x + 0.05 * k, 0.26), (x + 0.08 * k, 0.4)], 0.025, WHITE)
    for x, y in ((-0.2, 0.36), (0.18, 0.42), (0.22, 0.26)):
        f.disc(x, y, 0.035, CYAN)


@icon("Arcologies", BIO, True)
def _(f):
    ground(f, 0.52, (70, 120, 84))
    side = [(0.5 - 0.46 * (t ** 0.55), 0.54 - 1.22 * t) for t in spread(0, 1, 16)]
    f.polygon(side + [(-x, y) for x, y in reversed(side)], STEEL)
    for i in range(5):
        t = 0.08 + 0.17 * i
        w = 0.5 - 0.46 * t ** 0.55
        f.line(-w, 0.54 - 1.22 * t, w, 0.54 - 1.22 * t, 0.055, LEAF).line(-w * 0.75, 0.45 - 1.22 * t, w * 0.75, 0.45 - 1.22 * t, 0.025, SUN)
    f.line(0, -0.66, 0, -0.78, 0.03, STEEL).put(tree, -0.62, 0.42, 0.14).put(tree, 0.62, 0.42, 0.14)


@icon("Gene Adaptation", BIO)
def _(f):
    f.put(helix, -0.16, 0.02, 0.6, 12, LEAF, CYAN)
    for y, c in ((-0.36, FIRE), (0.0, SUN), (0.36, CYAN)):
        f.disc(0.4, y, 0.16, c)
    f.put(sun, 0.4, -0.36, 0.1, 0, WHITE).put(leaf, 0.31, 0.05, 0.2, -30, WHITE, False).put(flake, 0.4, 0.36, 0.11, 0, WHITE, 0.16)


@icon("Vertical Farms", BIO, True)
def _(f):
    ground(f, 0.56, (92, 74, 66))
    f.box(-0.4, -0.62, 0.4, 0.58, (52, 84, 112)).line(-0.4, -0.64, -0.4, 0.56, 0.05, STEEL).line(0.4, -0.64, 0.4, 0.56, 0.05, STEEL)
    for i in range(4):
        y = -0.36 + 0.3 * i
        f.line(-0.4, y, 0.4, y, 0.05, SOIL).line(-0.3, y - 0.24, 0.3, y - 0.24, 0.02, MAG)
        for x in (-0.24, 0, 0.24):
            f.put(leaf, x, y - 0.02, 0.17, -50, (LEAF, SUN)[i % 2], False).put(leaf, x, y - 0.02, 0.17, -130, (LEAF, SUN)[i % 2], False)


@icon("Advanced Medicine", BIO)
def _(f):
    f.line(0, -0.6, 0, 0.66, 0.07, STEEL).disc(0, -0.62, 0.09, SUN)
    f.curve([((0.2 + 0.08 * (0.5 - y)) * sin(7.4 * (y + 0.44)), y) for y in spread(-0.4, 0.56, 50)], 0.085, BIO).disc(0.07, -0.44, 0.08, BIO).disc(0.09, -0.46, 0.025, INK)
    f.disc(-0.46, 0.28, 0.2, RED).put(cross, -0.46, 0.28, 0.13).disc(0.46, 0.28, 0.2, WHITE).put(heart, 0.46, 0.29, 0.13)


@icon("Synthetic Food", BIO)
def _(f):
    f.box(-0.5, -0.62, 0.5, -0.5, STEEL).box(-0.1, -0.5, 0.1, -0.3, DARK).polygon([(-0.08, -0.3), (0.08, -0.3), (0.03, -0.16), (-0.03, -0.16)], CYAN)
    f.disc(0.0, 0.06, 0.24, RED).disc(-0.12, 0.05, 0.19, RED).disc(0.12, 0.05, 0.19, RED).box(-0.35, -0.16, 0.35, 0.02, INK, 0.45)
    for i in range(4):
        f.line(-0.3, -0.12 + 0.07 * i - 0.0, 0.3, -0.12 + 0.07 * i, 0.018, CYAN)
    f.oval(0, 0.42, 0.56, 0.14, WHITE).oval(0, 0.4, 0.4, 0.08, STEEL).line(0.62, 0.0, 0.62, 0.0, 0.02, INK).curve([(0.0, -0.16), (0.08, -0.26)], 0.04, LEAF)


@icon("Soil Science", BIO, True)
def _(f):
    ground(f, 0.0, (94, 62, 48))
    ground(f, 0.24, (130, 88, 62))
    ground(f, 0.5, (168, 128, 92))
    f.put(sprout, 0, -0.3, 0.38)
    for x, y in ((-0.14, 0.24), (0.16, 0.28), (0.0, 0.36), (-0.24, 0.12), (0.28, 0.12)):
        f.curve([(0, 0.02), (x * 0.6, y * 0.5), (x, y)], 0.03, WHITE)
    for x, y, r in ((-0.5, 0.14, 0.05), (0.54, 0.36, 0.06), (-0.4, 0.4, 0.045), (0.3, 0.62, 0.07), (-0.2, 0.64, 0.05)):
        f.disc(x, y, r, ROCK)
    f.curve([(-0.62 + 0.03 * i, 0.3 + 0.025 * sin(1.6 * i)) for i in range(9)], 0.05, PINK)


@icon("Sanitation", BIO)
def _(f):
    f.box(-0.62, -0.42, 0.06, -0.24, STEEL).box(-0.1, -0.42, 0.12, -0.02, STEEL).box(-0.34, -0.6, -0.22, -0.42, STEEL).line(-0.44, -0.62, -0.12, -0.62, 0.08, BIO).line(-0.12, -0.02, 0.14, -0.02, 0.07, DARK)
    f.put(drop, 0.01, 0.2, 0.14).polygon([(-0.4, 0.38), (0.42, 0.38), (0.3, 0.68), (-0.28, 0.68)], CYAN).line(-0.44, 0.38, 0.46, 0.38, 0.05, WHITE)
    for x, y, s in ((0.42, -0.36, 0.16), (0.56, -0.08, 0.1), (0.34, 0.06, 0.08)):
        f.put(star, x, y, s, 0, WHITE)


@icon("Nutrition Science", BIO)
def _(f):
    f.disc(0, 0, 0.62, WHITE).disc(0, 0, 0.5, INK)
    for i, c in enumerate((LEAF, SUN, RED)):
        a = -90 + 120 * i
        f.polygon([(0, 0)] + ell(0, 0, 0.46, 0.46, 0, math.radians(a + 3), math.radians(a + 117), 18), mix(c, INK, 0.45))
    f.put(leaf, 0.12, -0.08, 0.3, -35).put(wheat, 0.0, 0.26, 0.2).disc(-0.23, -0.12, 0.12, RED).curve([(-0.23, -0.22), (-0.19, -0.3)], 0.03, LEAF)


@icon("Aquaculture", BIO)
def _(f):
    f.loop(0, -0.44, 0.52, 0.12, 0.07, BIO)
    for i in range(7):
        a = pi * i / 6
        x = 0.52 * cos(a)
        f.curve([(x, -0.44 + 0.12 * sin(a)), (x * 0.96, 0.1 + 0.1 * sin(a)), (x * 0.4, 0.62)], 0.018, STEEL)
    for y in (-0.14, 0.12, 0.36):
        w = 0.5 - 0.1 * max(0, y) * 4
        f.curve(ell(0, y, w, 0.1, 0, 0, pi, 16), 0.018, STEEL)
    f.put(fish, 0.12, -0.12, 0.22, 0, ORBITER).put(fish, -0.16, 0.12, 0.2, 0, CYAN, flip=True).put(fish, 0.14, 0.32, 0.14, 0, PINK)
    f.put(ripple, 0, -0.62, 0.6, 0, CYAN, 0.08)


@icon("Urban Planning", BIO)
def _(f):
    f.polygon([(-0.58, -0.58), (0.58, -0.58), (0.58, 0.58), (-0.58, 0.58)], (40, 70, 130))
    for i in range(1, 5):
        v = -0.58 + 0.232 * i
        f.line(v, -0.58, v, 0.58, 0.014, CYAN, 0.5).line(-0.58, v, 0.58, v, 0.014, CYAN, 0.5)
    for x0, y0, x1, y1, c in ((-0.48, -0.48, -0.2, -0.14, WHITE), (-0.48, 0.04, -0.2, 0.46, SUN), (0.02, -0.48, 0.46, -0.24, WHITE), (0.22, -0.02, 0.46, 0.2, WHITE)):
        f.box(x0, y0, x1, y1, c, 0.85)
    f.disc(0.1, 0.36, 0.13, LEAF).disc(0.32, 0.4, 0.08, LEAF).line(-0.09, -0.58, -0.09, 0.58, 0.07, STEEL).line(-0.09, -0.1, 0.58, -0.1, 0.07, STEEL)


@icon("Drought-Resistant Crops", BIO, True)
def _(f):
    ground(f, 0.3, (206, 160, 100))
    f.put(sun, 0.4, -0.44, 0.24).put(wheat, -0.12, -0.12, 0.5)
    for p in (((-0.7, 0.44), (-0.42, 0.52), (-0.3, 0.42)), ((-0.42, 0.52), (-0.36, 0.74)), ((0.1, 0.46), (0.3, 0.56), (0.66, 0.46)), ((0.3, 0.56), (0.2, 0.76)), ((-0.12, 0.62), (0.04, 0.72))):
        f.curve(p, 0.03, (130, 90, 60))


@icon("Cloning", BIO)
def _(f):
    f.put(person, 0, -0.24, 0.3, 0, WHITE)
    for s in (-1, 1):
        f.put(person, s * 0.42, 0.34, 0.26, 0, BIO if s < 0 else CYAN).put(arrow, s * 0.42, -0.18, 0.13, 90 - s * 30, SUN)
    f.put(helix, 0, 0.36, 0.2)


@icon("Lab-Grown Meat", BIO)
def _(f):
    f.oval(0, 0.38, 0.64, 0.2, STEEL).oval(0, 0.33, 0.56, 0.15, (120, 190, 210))
    f.polygon([(-0.36, 0.2), (-0.4, -0.02), (-0.2, -0.2), (0.1, -0.16), (0.36, -0.22), (0.44, 0.04), (0.3, 0.28), (-0.1, 0.32)], RED).curve([(-0.36, 0.2), (-0.4, -0.02), (-0.2, -0.2), (0.1, -0.16), (0.36, -0.22), (0.44, 0.04)], 0.07, WHITE)
    f.curve([(-0.2, 0.0), (0.0, 0.06), (0.16, 0.0)], 0.035, PINK).curve([(-0.1, 0.18), (0.1, 0.18), (0.26, 0.1)], 0.035, PINK).disc(0.28, -0.06, 0.06, WHITE)
    f.line(0.0, -0.7, 0.0, -0.44, 0.12, STEEL).line(0, -0.44, 0, -0.32, 0.04, STEEL).disc(0, -0.27, 0.035, PINK)


@icon("Longevity Therapy", BIO)
def _(f):
    for s in (-1, 1):
        f.polygon([(-0.36, s * 0.56), (0.36, s * 0.56), (0.32, s * 0.3), (0.03, s * 0.0), (-0.03, s * 0.0), (-0.32, s * 0.3)], CYAN, 0.35).line(-0.44, s * 0.6, 0.44, s * 0.6, 0.1, STEEL)
    f.polygon([(-0.32, 0.54), (0.32, 0.54), (0.24, 0.36), (0, 0.24), (-0.24, 0.36)], SUN).polygon([(-0.2, -0.2), (0.2, -0.2), (0.02, 0), (-0.02, 0)], SUN).line(0, 0, 0, 0.3, 0.03, SUN)
    f.put(heart, 0, -0.34, 0.15).put(swing, 0, 0, 0.72, 0, BIO, -40, 40, 1, 0.07).put(swing, 0, 0, 0.72, 0, BIO, 140, 220, 1, 0.07)


@icon("Designer Ecosystems", BIO)
def _(f):
    f.disc(0, 0, 0.6, (34, 74, 110)).polygon(ell(0, 0, 0.6, 0.6, 0, 0.35, pi - 0.35, 24), (120, 84, 62)).polygon(ell(0, 0, 0.6, 0.6, 0, 0.35, 1.2, 12), BLUE)
    f.put(tree, -0.22, 0.0, 0.24).put(sprout, 0.06, 0.1, 0.12).put(cloud, 0.2, -0.3, 0.17, 0, WHITE).put(fish, 0.3, 0.3, 0.08, 0, ORBITER)
    f.arc(0, 0, 0.6, 0.06, STEEL).arc(0, 0, 0.5, 0.04, WHITE, 200, 240).box(-0.2, 0.6, 0.2, 0.7, STEEL)
    f.at(0.52, -0.5, 1, 45).box(-0.06, -0.18, 0.06, 0.1, SUN).polygon([(-0.06, 0.1), (0.06, 0.1), (0, 0.22)], WHITE)


@icon("Uplifted Biospheres", BIO)
def _(f):
    f.glow(0, 0.06, 0.78, LEAF, 1.2, 0.5).put(globe, 0, 0.12, 0.44, 0, BLUE, LEAF)
    for x, y, a in ((-0.3, -0.22, -120), (0.02, -0.32, -90), (0.32, -0.2, -58)):
        f.put(leaf, x, y, 0.26, a, BIO)
    for s in (-1, 1):
        f.put(chevron, s * 0.62, -0.02, 0.13, 0, SUN).put(chevron, s * 0.62, 0.16, 0.13, 0, mix(SUN, INK, 0.45))


@icon("Digital Consciousness", BIO)
def _(f):
    head = [(-0.3, 0.6), (-0.3, 0.32), (-0.46, 0.1), (-0.48, -0.2), (-0.34, -0.48), (-0.04, -0.6), (0.26, -0.5), (0.42, -0.24), (0.42, -0.08), (0.54, 0.1), (0.42, 0.16), (0.42, 0.32), (0.32, 0.4), (0.14, 0.4), (0.14, 0.6)]
    f.polygon(head, BIO).disc(-0.04, -0.14, 0.32, INK)
    f.put(chip, -0.04, -0.14, 0.21, 0, DARK, CYAN, 3)
    for i in range(4):
        for j in range(3):
            if (i + 2 * j) % 3:
                f.box(-0.72 + 0.09 * j, -0.3 + 0.16 * i, -0.66 + 0.09 * j, -0.24 + 0.16 * i, mix(CYAN, INK, 0.5 - 0.2 * j))


@icon("Directed Panspermia", BIO)
def _(f):
    f.put(globe, -0.5, 0.42, 0.2)
    for x, y, a in ((0.08, -0.42, -52), (0.3, -0.02, -22), (0.38, 0.4, 6)):
        t = math.radians(a)
        f.line(-0.3, 0.26, x - 0.18 * cos(t), y - 0.18 * sin(t), 0.02, DARK)
        g = f.at(x, y, 1, a)
        g.oval(0, 0, 0.2, 0.12, BIO).put(sprout, 0, 0, 0.08, 0, INK)
        g.line(-0.2, 0, -0.34, 0, 0.04, CYAN)
    for x, y in ((-0.4, -0.36), (0.6, -0.36), (-0.1, 0.66), (-0.6, -0.04)):
        f.put(star, x, y, 0.07)


@icon("Fertilisers", BIO, True)
def _(f):
    ground(f, 0.46, SOIL)
    f.polygon([(-0.56, -0.4), (-0.08, -0.4), (-0.02, 0.5), (-0.62, 0.5)], WHITE).box(-0.58, -0.5, -0.06, -0.38, BIO).put(leaf, -0.42, 0.18, 0.26, -45)
    for i, (x, y) in enumerate(((0.12, 0.0), (0.24, 0.14), (0.1, 0.24), (0.3, 0.3), (0.18, 0.38), (0.04, 0.1))):
        f.disc(x, y, 0.04, (SUN, CYAN, PINK)[i % 3])
    f.put(sprout, 0.46, 0.2, 0.28)


@icon("Pest Control", BIO)
def _(f):
    g = f.at(0, 0.02, 1, 20)
    for s in (-1, 1):
        for y in (-0.12, 0.08, 0.28):
            g.curve([(0, y), (s * 0.3, y - 0.06), (s * 0.4, y + 0.1)], 0.04, STEEL)
        g.curve([(0, -0.34), (s * 0.12, -0.52)], 0.035, STEEL)
    g.oval(0, 0.1, 0.22, 0.34, RED).disc(0, -0.28, 0.13, DARK).line(0, -0.18, 0, 0.42, 0.03, INK).disc(-0.1, 0.0, 0.05, INK).disc(0.1, 0.0, 0.05, INK).disc(-0.1, 0.22, 0.05, INK).disc(0.1, 0.22, 0.05, INK)
    f.arc(0, 0, 0.66, 0.09, BIO).line(-0.46, -0.46, 0.46, 0.46, 0.09, BIO)


@icon("Public Health", BIO, True)
def _(f):
    ground(f, 0.5, (70, 120, 84))
    f.box(-0.44, -0.2, 0.44, 0.52, WHITE).box(-0.5, -0.28, 0.5, -0.18, BIO).box(-0.1, 0.24, 0.1, 0.52, DARK).disc(0, -0.02, 0.14, RED).put(cross, 0, -0.02, 0.09)
    for x in (-0.28, 0.28):
        f.box(x - 0.08, 0.02, x + 0.08, 0.16, CYAN).box(x - 0.08, 0.26, x + 0.08, 0.4, CYAN)
    f.curve([(-0.6, -0.5), (-0.26, -0.5), (-0.16, -0.66), (-0.02, -0.36), (0.08, -0.5), (0.6, -0.5)], 0.045, RED)


@icon("Childcare", BIO)
def _(f):
    f.put(person, -0.26, 0.04, 0.46, 0, BIO).put(person, 0.3, 0.26, 0.28, 0, SUN).line(0.02, 0.36, 0.18, 0.36, 0.06, WHITE)
    f.put(heart, 0.24, -0.34, 0.17).line(0.0, 0.52, 0.0, 0.52, 0.02, INK)
    f.curve([(0.52, 0.2), (0.58, 0.0), (0.54, -0.12)], 0.018, STEEL).disc(0.54, -0.22, 0.11, CYAN)


@icon("Housing Codes", BIO)
def _(f):
    f.put(house, -0.16, 0.02, 0.52).put(paper, 0.4, 0.22, 0.32, 0, WHITE, DARK, 0)
    for i in range(3):
        f.put(tick, 0.28, 0.1 + 0.14 * i, 0.055, 0, LEAF, 0.4).line(0.38, 0.1 + 0.14 * i, 0.52, 0.1 + 0.14 * i, 0.03, DARK)


@icon("Xenobiology", BIO)
def _(f):
    f.arc(0, 0, 0.62, 0.05, STEEL).disc(0, 0, 0.6, (38, 58, 84))
    f.oval(0, -0.06, 0.32, 0.26, (150, 110, 230)).oval(0, 0.06, 0.3, 0.12, (110, 74, 190))
    for i in range(5):
        x = -0.24 + 0.12 * i
        f.curve([(x + 0.05 * sin(9 * t + i), 0.08 + 0.36 * t) for t in spread(0, 1, 14)], 0.045, (150, 110, 230))
    for x in (-0.13, 0, 0.13):
        f.disc(x, -0.1 - (0.05 if x == 0 else 0), 0.055, WHITE).disc(x, -0.1 - (0.05 if x == 0 else 0), 0.026, INK)
    f.arc(0, 0, 0.52, 0.035, WHITE, 205, 245)


@icon("Food Preservation", BIO)
def _(f):
    f.line(0, -0.1, 0, 0.36, 0.76, (150, 210, 230)).line(0, -0.1, 0, 0.36, 0.64, (40, 78, 104)).box(-0.36, -0.66, 0.36, -0.48, BIO)
    for x, y, c in ((-0.16, 0.42, RED), (0.14, 0.44, SUN), (0.0, 0.2, LEAF), (-0.2, 0.12, SUN), (0.2, 0.16, RED), (0.0, -0.06, SUN), (-0.16, -0.14, RED), (0.18, -0.12, LEAF)):
        f.disc(x, y, 0.13, c)
    f.line(-0.27, -0.28, -0.27, 0.4, 0.05, WHITE, 0.7).put(flake, 0.52, -0.34, 0.16, 0, CYAN)


@icon("Gene Banks", BIO)
def _(f):
    f.disc(0, 0, 0.64, STEEL).disc(0, 0, 0.5, DARK).put(helix, 0, 0, 0.36, 20, LEAF, CYAN)
    for x, y, _a in around(12, 0.57):
        f.disc(x, y, 0.035, DARK)
    for y in (-0.3, 0.3):
        f.box(0.58, y - 0.1, 0.74, y + 0.1, BIO)


@icon("Telemedicine", BIO)
def _(f):
    f.box(-0.34, -0.62, 0.34, 0.62, STEEL).box(-0.28, -0.52, 0.28, 0.48, (40, 84, 120)).disc(0, 0.55, 0.035, DARK).put(person, 0, 0.06, 0.28, 0, WHITE).put(cross, 0, 0.24, 0.07, 0, RED)
    f.put(waves, 0.3, -0.3, 0.42, -30, BIO, 3, 0.4, 0.28).put(waves, -0.3, -0.3, 0.42, 210, BIO, 3, 0.4, 0.28)


@icon("Education Systems", BIO)
def _(f):
    f.box(-0.62, -0.56, 0.62, 0.16, (48, 104, 78)).curve([(-0.62, -0.56), (0.62, -0.56), (0.62, 0.16), (-0.62, 0.16), (-0.62, -0.56)], 0.06, SOIL)
    f.curve([(-0.46, -0.1), (-0.34, -0.42), (-0.22, -0.1)], 0.045, WHITE).line(-0.41, -0.22, -0.27, -0.22, 0.04, WHITE).line(-0.06, -0.16, 0.08, -0.16, 0.045, WHITE).line(-0.06, -0.28, 0.08, -0.28, 0.045, WHITE).arc(0.34, -0.22, 0.13, 0.045, SUN)
    for x, c in ((-0.4, CYAN), (0, SUN), (0.4, BIO)):
        f.put(person, x, 0.46, 0.2, 0, c)


@icon("Mycology", BIO, True)
def _(f):
    ground(f, 0.44, (84, 62, 60))
    f.glow(0, 0.1, 0.8, CYAN, 1.5, 0.4).put(mushroom, 0.02, 0.0, 0.5, 0, RED).put(mushroom, -0.48, 0.24, 0.26, -10, ORBITER).put(mushroom, 0.5, 0.28, 0.2, 10, (150, 110, 230))
    for a in range(5):
        x = -0.5 + 0.25 * a
        f.curve([(x, 0.5), (x + 0.08, 0.6), (x - 0.02, 0.7)], 0.02, WHITE)


@icon("Bioreactors", BIO)
def _(f):
    f.line(0, -0.18, 0, 0.3, 0.7, STEEL).line(0, -0.18, 0, 0.3, 0.56, INK).polygon([(-0.28, 0.0), (0.28, 0.0)] + ell(0, 0.3, 0.28, 0.28, 0, 0, pi, 16), LEAF)
    f.line(0, -0.7, 0, 0.22, 0.05, STEEL).line(-0.18, 0.22, 0.18, 0.22, 0.07, STEEL).box(-0.12, -0.72, 0.12, -0.56, BIO)
    for x, y, r in ((-0.14, 0.4, 0.045), (0.12, 0.12, 0.05), (-0.16, 0.1, 0.035), (0.08, 0.42, 0.035)):
        f.disc(x, y, r, WHITE, 0.8)
    f.line(0.34, 0.3, 0.52, 0.3, 0.05, DARK).put(drop, 0.58, 0.44, 0.12, 0, FIRE).line(-0.34, -0.2, -0.58, -0.2, 0.05, DARK).disc(-0.6, -0.2, 0.08, CYAN)


@icon("Symbiotic Crops", BIO, True)
def _(f):
    ground(f, 0.34, SOIL)
    f.put(wheat, -0.24, -0.14, 0.48).line(0.26, 0.36, 0.26, -0.2, 0.05, (90, 150, 80)).put(leaf, 0.26, 0.1, 0.3, -30).put(leaf, 0.26, -0.02, 0.3, -150).put(star, 0.26, -0.32, 0.24, 0, PINK, 7, 0.6).disc(0.26, -0.32, 0.08, SUN)
    f.curve([(-0.24, 0.34), (-0.16, 0.52), (0.18, 0.52), (0.26, 0.34)], 0.04, WHITE).curve([(-0.24, 0.34), (-0.1, 0.66), (0.12, 0.66), (0.26, 0.34)], 0.03, WHITE)
    f.disc(-0.02, 0.52, 0.05, SUN).disc(0.0, 0.65, 0.04, SUN)


@icon("Bionics", BIO)
def _(f):
    f.polygon([(-0.3, 0.68), (-0.34, 0.2), (-0.24, 0.06), (0.24, 0.06), (0.32, 0.2), (0.22, 0.68)], STEEL)
    for i, (x, h) in enumerate(((-0.22, 0.34), (-0.07, 0.46), (0.08, 0.42), (0.22, 0.3))):
        f.line(x, 0.1, x * 1.15, 0.1 - h, 0.11, STEEL).line(x * 1.15, 0.1 - h, x * 1.3, -0.06 - h, 0.1, BIO).disc(x * 1.15, 0.1 - h, 0.05, DARK)
    f.line(-0.3, 0.3, -0.5, 0.08, 0.12, STEEL).line(-0.5, 0.08, -0.54, -0.1, 0.1, BIO).disc(-0.5, 0.08, 0.05, DARK).disc(-0.02, 0.26, 0.12, INK).glow(-0.02, 0.26, 0.2, CYAN, 1.2).line(-0.24, 0.52, 0.2, 0.52, 0.05, DARK)


@icon("Synthetic Biology", BIO)
def _(f):
    g = f.at(0.0, 0.04, 1, -24)
    g.line(-0.3, 0, 0.3, 0, 0.56, BIO).line(-0.3, 0, 0.3, 0, 0.44, (40, 96, 84))
    for x, y in ((-0.4, -0.28), (-0.2, -0.3), (0, -0.3), (0.2, -0.3), (0.4, -0.28), (-0.4, 0.28), (-0.2, 0.3), (0, 0.3), (0.2, 0.3), (0.4, 0.28)):
        g.line(x, y, x * 1.15, y * 1.4, 0.03, BIO)
    g.loop(-0.2, 0, 0.17, 0.12, 0.045, CYAN).put(crystal, 0.2, -0.02, 0.2, 24, MAG).glow(0.2, 0, 0.26, MAG, 1.3, 0.6)
    g.curve([(-0.58 - 0.02 * i, 0.05 * sin(1.2 * i)) for i in range(8)], 0.035, BIO)


@icon("Deep Habitats", GOLD, True)
def _(f):
    f.disc(0, 0, 0.92, (18, 52, 96)).polygon(ell(0, 0, 0.92, 0.92, 0, pi + 0.56, TAU - 0.56, 24), (200, 224, 240)).polygon(ell(0, 0, 0.92, 0.92, 0, 0.7, pi - 0.7, 24), (52, 48, 72))
    f.put(dome, 0, 0.52, 0.42, 0, CYAN, STEEL)
    for x, h in ((-0.17, 0.16), (0, 0.28), (0.17, 0.2)):
        f.put(tower, x, 0.5, 1, 0, 0.065, h)
    f.put(fish, 0.54, -0.12, 0.13, 0, ORBITER).put(fish, -0.52, 0.0, 0.1, 0, PINK, flip=True)
    for x, y, r in ((-0.3, -0.1, 0.03), (-0.26, -0.24, 0.04), (0.2, -0.2, 0.03)):
        f.arc(x, y, r, 0.014, WHITE)


@icon("Terrace Farming", GOLD, True)
def _(f):
    f.put(sun, -0.44, -0.46, 0.2)
    for i, (y, x) in enumerate(((-0.24, 0.2), (-0.02, -0.06), (0.2, -0.32), (0.42, -0.6))):
        f.polygon([(x, y), (0.9, y), (0.9, 0.9), (x - 0.12, 0.9)], mix(SOIL, INK, 0.1 * i)).box(x, y - 0.05, 0.9, y + 0.03, (LEAF, SUN)[i % 2])
        for k in range(5 + i):
            if x + 0.07 + 0.17 * k < 0.84:
                f.line(x + 0.07 + 0.17 * k, y - 0.04, x + 0.07 + 0.17 * k, y - 0.12, 0.04, (LEAF, SUN)[i % 2])


@icon("Megacities", GOLD, True)
def _(f):
    f.disc(0, 1.05, 0.95, (60, 62, 96)).arc(0, 1.05, 0.95, 0.05, GOLD)
    for x, w, h, a in ((-0.62, 0.09, 0.4, -36), (-0.4, 0.1, 0.6, -23), (-0.17, 0.1, 0.86, -10), (0.07, 0.11, 0.72, 4), (0.31, 0.1, 0.92, 18), (0.55, 0.09, 0.5, 32)):
        t = math.radians(a)
        f.put(tower, 0.95 * sin(t), 1.05 - 0.95 * cos(t) + 0.03, 1, a, w, h, mix(STEEL, DARK, abs(a) / 60))


# ---------------------------------------------------------------- research

@icon("Scientific Method", RESEARCH)
def _(f):
    for i in range(4):
        f.put(swing, 0, 0, 0.5, 0, RESEARCH, -68 + 90 * i, -34 + 90 * i, 1, 0.09)
    f.put(eye, 0, -0.5, 0.21).put(bulb, 0.5, 0, 0.2).put(flask, 0, 0.5, 0.2).put(bars, -0.5, 0, 0.21, 0, CYAN)


@icon("Peer Review", RESEARCH)
def _(f):
    f.put(paper, 0, -0.06, 0.46).disc(0.24, 0.26, 0.17, LEAF).put(tick, 0.24, 0.26, 0.11, 0, WHITE, 0.32)
    for s in (-1, 1):
        f.put(person, s * 0.56, 0.36, 0.2, 0, CYAN if s < 0 else SUN)
        f.line(s * 0.48, 0.1, s * 0.36, -0.1, 0.03, DARK)


@icon("Scientific Journals", RESEARCH)
def _(f):
    for i, c in enumerate((CYAN, SUN, RESEARCH)):
        g = f.at(-0.2 + 0.2 * i, 0.08 - 0.08 * i, 1, -14 + 9 * i)
        g.box(-0.3, -0.42, 0.3, 0.42, c).box(-0.3, -0.42, -0.24, 0.42, mix(c, INK, 0.4))
    g.line(-0.12, -0.28, 0.2, -0.28, 0.07, WHITE).put(atom, 0.03, 0.02, 0.17, 0, WHITE, WHITE, 0.12).line(-0.12, 0.28, 0.12, 0.28, 0.035, INK)


@icon("Lab Equipment", RESEARCH)
def _(f):
    f.line(-0.36, 0.56, 0.44, 0.56, 0.11, STEEL).arc(-0.02, 0.1, 0.44, 0.11, STEEL, -58, 88).box(-0.36, 0.26, 0.12, 0.33, DARK)
    g = f.at(-0.04, -0.12, 1, -28)
    g.box(-0.11, -0.44, 0.11, 0.18, RESEARCH).box(-0.15, -0.58, 0.15, -0.42, STEEL).box(-0.07, 0.18, 0.07, 0.34, CYAN)
    f.disc(0.34, 0.14, 0.09, DARK).glow(-0.06, 0.26, 0.17, LEAF, 1.2).disc(-0.06, 0.24, 0.035, LEAF)


@icon("Grant Committees", RESEARCH)
def _(f):
    for x, c in ((-0.42, CYAN), (0, WHITE), (0.42, SUN)):
        f.put(person, x, -0.08, 0.25, 0, c)
    f.polygon([(-0.62, 0.14), (0.62, 0.14), (0.7, 0.34), (-0.7, 0.34)], SOIL).box(-0.6, 0.34, 0.6, 0.5, mix(SOIL, INK, 0.35)).put(coins, 0, 0.13, 0.14)
    for s in (-1, 1):
        f.box(s * 0.36 - 0.09, 0.18, s * 0.36 + 0.09, 0.3, WHITE)
    f.put(tick, 0, -0.54, 0.13, 0, LEAF, 0.3)


@icon("Research Institutes", RESEARCH, True)
def _(f):
    ground(f, 0.46, (64, 104, 84))
    f.box(-0.62, -0.02, -0.1, 0.48, STEEL).box(-0.1, -0.34, 0.3, 0.48, mix(RESEARCH, STEEL, 0.4)).box(0.3, 0.1, 0.64, 0.48, STEEL).polygon(ell(0.1, -0.34, 0.2, 0.2, 0, pi, TAU, 18), CYAN)
    for i in range(3):
        for j in range(2):
            f.box(-0.55 + 0.15 * i, 0.08 + 0.18 * j, -0.46 + 0.15 * i, 0.18 + 0.18 * j, SUN)
    for j in range(4):
        f.line(-0.03, -0.22 + 0.16 * j, 0.23, -0.22 + 0.16 * j, 0.05, INK)
    f.box(0.4, 0.2, 0.54, 0.3, SUN).put(atom, -0.36, -0.34, 0.2, 0, RESEARCH, SUN, 0.12)


@icon("Supercomputers", RESEARCH)
def _(f):
    for i, x in enumerate((-0.42, 0, 0.42)):
        f.box(x - 0.18, -0.52, x + 0.18, 0.52, DARK).box(x - 0.14, -0.48, x + 0.14, 0.48, INK)
        for k in range(6):
            y = -0.39 + 0.155 * k
            f.line(x - 0.09, y, x + 0.03, y, 0.045, mix(RESEARCH, DARK, 0.3)).disc(x + 0.1, y, 0.025, (LEAF, CYAN, SUN)[(i + k) % 3])
    f.line(-0.62, 0.58, 0.62, 0.58, 0.07, STEEL).curve([(-0.42, -0.56), (-0.42, -0.66), (0.42, -0.66), (0.42, -0.56)], 0.035, CYAN).line(0, -0.66, 0, -0.56, 0.035, CYAN)


@icon("Open Science", RESEARCH)
def _(f):
    f.put(book, 0, 0.22, 0.5)
    for a in (-150, -120, -90, -60, -30):
        t = math.radians(a)
        f.line(0.28 * cos(t), 0.26 * sin(t), 0.52 * cos(t), 0.0 + 0.52 * sin(t), 0.035, RESEARCH).disc(0.62 * cos(t), 0.6 * sin(t), 0.075, (CYAN, SUN, WHITE, LEAF, PINK)[(a + 150) // 30])


@icon("Field Stations", RESEARCH, True)
def _(f):
    ground(f, 0.4, (150, 84, 62))
    f.put(dome, -0.24, 0.42, 0.36, 0, CYAN, STEEL).put(flask, -0.24, 0.28, 0.13, 0, LEAF)
    f.line(0.34, 0.42, 0.34, -0.36, 0.05, STEEL).polygon([(0.34, -0.38), (0.62, -0.28), (0.34, -0.16)], RESEARCH).line(0.24, 0.06, 0.44, 0.06, 0.035, STEEL).disc(0.24, 0.06, 0.05, SUN).disc(0.44, 0.06, 0.05, CYAN)
    f.put(moon, -0.42, -0.48, 0.13).put(rock, 0.6, 0.44, 0.09, 0, (110, 62, 52))


@icon("Tech Transfer Offices", RESEARCH)
def _(f):
    f.put(flask, -0.42, 0, 0.28).put(arrow, 0, 0, 0.17, 0, RESEARCH, 0.3).put(crate, 0.42, 0.02, 0.23).put(cog, 0.42, 0.02, 0.15, 0, INK, 9, INDUSTRY)
    f.curve(ell(0, -0.16, 0.42, 0.34, 0, pi + 0.35, TAU - 0.35, 18), 0.04, SUN).put(coin, 0, -0.5, 0.12).curve(ell(0, 0.18, 0.42, 0.34, 0, 0.35, pi - 0.35, 18), 0.04, DARK)


@icon("Think Tanks", RESEARCH)
def _(f):
    f.box(-0.56, -0.24, 0.56, 0.5, (60, 120, 180), 0.6).curve([(-0.56, -0.44), (-0.56, 0.52), (0.56, 0.52), (0.56, -0.44)], 0.07, STEEL).put(ripple, 0, -0.24, 0.52, 0, CYAN, 0.08)
    f.put(brain, 0, 0.12, 0.34)
    for x, y, r in ((-0.4, 0.3, 0.035), (-0.42, 0.06, 0.05), (0.42, 0.2, 0.04), (0.38, -0.08, 0.03)):
        f.disc(x, y, r, WHITE, 0.8)
    f.put(bulb, 0, -0.52, 0.17)


@icon("AI Research Assistants", RESEARCH)
def _(f):
    f.box(-0.4, -0.42, 0.24, 0.06, STEEL).box(-0.33, -0.34, 0.17, -0.02, INK).disc(-0.2, -0.2, 0.06, CYAN).disc(0.04, -0.2, 0.06, CYAN).curve([(-0.16, -0.08), (-0.08, -0.05), (0.0, -0.08)], 0.03, CYAN).line(-0.08, -0.42, -0.08, -0.58, 0.04, STEEL).disc(-0.08, -0.6, 0.055, RESEARCH)
    f.box(-0.34, 0.12, 0.18, 0.52, RESEARCH).line(0.18, 0.2, 0.4, 0.3, 0.07, STEEL).line(0.4, 0.3, 0.44, 0.08, 0.07, STEEL).put(tube, 0.46, -0.16, 0.26, 12, LEAF).line(-0.34, 0.2, -0.52, 0.42, 0.07, STEEL).put(paper, -0.2, 0.32, 0.13)


@icon("Interplanetary Academy", RESEARCH)
def _(f):
    f.put(globe, -0.42, 0.4, 0.2).put(globe, 0.42, 0.4, 0.2, 0, (176, 96, 62), (206, 130, 84)).put(ringed, 0, 0.56, 0.17)
    f.line(-0.36, 0.2, -0.1, -0.04, 0.03, DARK).line(0.36, 0.2, 0.1, -0.04, 0.03, DARK).line(0, 0.42, 0, 0, 0.03, DARK)
    f.polygon([(-0.24, -0.26), (0.24, -0.26), (0.24, -0.02), (0, 0.06), (-0.24, -0.02)], mix(RESEARCH, INK, 0.4)).polygon([(0, -0.62), (0.56, -0.36), (0, -0.1), (-0.56, -0.36)], RESEARCH).curve([(0, -0.36), (0.42, -0.3), (0.42, -0.06)], 0.03, SUN).disc(0.42, -0.03, 0.05, SUN)


@icon("Big Science Projects", RESEARCH)
def _(f):
    f.disc(0, 0, 0.66, DARK).disc(0, 0, 0.56, (150, 72, 60)).disc(0, 0, 0.44, (60, 78, 150)).disc(0, 0, 0.3, INK)
    for x, y, a in around(8, 0.55, 22.5):
        f.at(x, y, 1, a).box(-0.1, -0.13, 0.1, 0.13, RESEARCH)
    fan(12, 0.44, 0.02, STEEL, f, 0.13, 0.3)
    f.glow(0, 0, 0.3, CYAN, 1.1).disc(0, 0, 0.07, WHITE).put(person, -0.12, 0.62, 0.12).put(person, 0.12, 0.62, 0.12)


@icon("Deep Field Labs", RESEARCH)
def _(f):
    for x, y, a, b, t, c in ((-0.36, -0.34, 0.16, 0.06, 30, CYAN), (0.36, -0.46, 0.12, 0.05, -40, SUN), (0.46, 0.04, 0.1, 0.09, 0, PINK), (-0.56, 0.08, 0.09, 0.035, -20, SUN), (0.0, -0.6, 0.06, 0.05, 0, FIRE)):
        f.glow(x, y, a * 1.7, c, 1.4, 0.6).oval(x, y, a, b, c, t).disc(x, y, b * 0.6, WHITE)
    for x, y in ((-0.1, -0.3), (0.2, -0.2), (-0.3, -0.06), (0.6, -0.24), (0.14, -0.42)):
        f.disc(x, y, 0.018, WHITE)
    f.line(-0.24, 0.42, 0.24, 0.42, 0.26, STEEL).disc(-0.18, 0.42, 0.06, CYAN).disc(0, 0.42, 0.06, CYAN).disc(0.18, 0.42, 0.06, CYAN).box(-0.7, 0.36, -0.42, 0.48, BLUE).box(0.42, 0.36, 0.7, 0.48, BLUE).line(0, 0.3, 0, 0.18, 0.035, STEEL).put(dish, 0, 0.12, 0.13, -90)


@icon("Singularity Engine", RESEARCH)
def _(f):
    f.put(cog, 0, 0, 0.72, 0, RESEARCH, 12)
    f.disc(0, 0, 0.5, INK).glow(0, 0, 0.5, FIRE, 0.9, 0.6)
    for k in range(3):
        f.curve([((0.17 + 0.1 * t) * cos(t + TAU * k / 3), (0.17 + 0.1 * t) * sin(t + TAU * k / 3)) for t in spread(0, 2.9, 24)], 0.05, mix(SUN, FIRE, k / 3))
    f.disc(0, 0, 0.17, INK).arc(0, 0, 0.17, 0.035, WHITE)


@icon("Galactic Archive", RESEARCH)
def _(f):
    for s in (0, pi):
        f.curve([(0.1 * math.exp(0.42 * t) * cos(t + s), -0.2 + 0.055 * math.exp(0.42 * t) * sin(t + s)) for t in spread(0, 4.6, 44)], 0.07, mix(RESEARCH, CYAN, 0.3 if s else 0.0))
    f.glow(0, -0.2, 0.3, WHITE, 1.2).disc(0, -0.2, 0.06, WHITE)
    for i, (h, c) in enumerate(((0.3, RED), (0.36, SUN), (0.32, LEAF), (0.38, CYAN), (0.3, BLUE), (0.35, RESEARCH), (0.31, INDUSTRY))):
        f.box(-0.43 + 0.125 * i, 0.54 - h * 0.8, -0.33 + 0.125 * i, 0.54, c)
    f.line(-0.52, 0.58, 0.54, 0.58, 0.07, SOIL)


@icon("Omniscience Network", RESEARCH)
def _(f):
    p = around(8, 0.62, 0)
    for x, y, a in p:
        f.line(0, 0, x, y, 0.03, DARK)
    for i, (x, y, a) in enumerate(p):
        f.arc(0, 0, 0.62, 0.025, RESEARCH, a + 9, a + 36)
        f.put(eye, x, y, 0.12, 0, WHITE, CYAN)
    f.disc(0, 0, 0.36, INK).put(eye, 0, 0, 0.36, 0, WHITE, RESEARCH)


@icon("Theory of Everything", RESEARCH)
def _(f):
    f.glow(0, 0, 0.75, RESEARCH, 1.3, 0.5)
    f.arc(-0.42, 0, 0.17, 0.07, WHITE, 40, 320).line(-0.58, 0, -0.34, 0, 0.06, WHITE)  # E equals everything
    f.line(-0.13, -0.08, 0.09, -0.08, 0.06, SUN).line(-0.13, 0.08, 0.09, 0.08, 0.06, SUN)
    f.curve([(0.42 + 0.2 * cos(t) / (1 + sin(t) ** 2) * 1.15, 0.36 * sin(t) * cos(t) / (1 + sin(t) ** 2)) for t in spread(0, TAU, 40)], 0.07, WHITE)
    for i, (x, y, _a) in enumerate(around(12, 0.68, 0)):
        f.disc(x, y, 0.045, (RED, SUN, LEAF, CYAN)[i % 4])


@icon("Time-Dilated Labs", RESEARCH)
def _(f):
    f.put(hole, -0.26, 0.24, 0.46)
    f.put(clock, 0.34, -0.3, 0.3)
    for t in (1, 2):
        f.arc(0.34, -0.3, 0.3 + 0.1 * t, 0.03, mix(RESEARCH, INK, 0.25 * t), 100, 190)


@icon("Matter-Information Conversion", RESEARCH)
def _(f):
    f.put(crystal, -0.38, 0.0, 0.34).put(arrow, 0.0, 0, 0.14, 0, WHITE, 0.3)
    for i in range(4):
        for j in range(5):
            x, y = 0.26 + 0.12 * i, -0.3 + 0.15 * j
            if (5 * i + 3 * j) % 7 < 3:
                f.line(x, y - 0.035, x, y + 0.035, 0.03, CYAN)
            else:
                f.loop(x, y, 0.03, 0.043, 0.024, RESEARCH)
    f.put(swing, 0, 0, 0.72, 0, RESEARCH, -140, -44, 1, 0.06).put(swing, 0, 0, 0.72, 0, RESEARCH, 40, 136, 1, 0.06)


@icon("Lab Automation", RESEARCH)
def _(f):
    f.line(-0.6, 0.5, 0.6, 0.5, 0.09, DARK)
    for i, c in enumerate((LEAF, CYAN, SUN, PINK)):
        f.put(tube, -0.44 + 0.29 * i, 0.22, 0.24, 0, c)
    f.box(-0.62, -0.64, 0.62, -0.54, STEEL).box(-0.0, -0.6, 0.28, -0.4, RESEARCH).line(0.14, -0.4, 0.14, -0.26, 0.09, STEEL).curve([(0.05, -0.12), (0.05, -0.25), (0.23, -0.25), (0.23, -0.12)], 0.045, STEEL)


@icon("Citizen Science", RESEARCH)
def _(f):
    cs = (CYAN, SUN, LEAF, PINK, INDUSTRY, WHITE, RESEARCH)
    for k, (n, r, s) in enumerate(((7, 0.58, 0.14),)):
        for i, (x, y, _a) in enumerate(around(n, r)):
            f.line(x * 0.72, y * 0.72, x * 0.45, y * 0.45, 0.025, DARK).put(person, x, y, s, 0, cs[i])
    f.disc(0, 0, 0.24, RESEARCH).put(flask, 0, 0, 0.17, 0, CYAN, WHITE)


@icon("Data Mining", RESEARCH)
def _(f):
    for i in range(6):
        for j in range(4):
            x, y = -0.5 + 0.2 * i, 0.06 + 0.16 * j
            hit = (i, j) in ((2, 1), (3, 2), (4, 1))
            f.box(x - 0.08, y - 0.06, x + 0.08, y + 0.06, SUN if hit else mix(DARK, INK, 0.12 * j))
    f.line(-0.1, 0.22, 0.1, 0.38, 0.03, WHITE).line(0.1, 0.38, 0.3, 0.22, 0.03, WHITE).put(pickaxe, -0.02, -0.28, 0.38, 35)


@icon("Sensor Calibration", RESEARCH)
def _(f):
    f.arc(0, 0.2, 0.6, 0.06, STEEL, 180, 360)
    for i in range(11):
        t = math.radians(180 + 18 * i)
        k = 0.44 if i % 5 == 0 else 0.5
        f.line(k * cos(t), 0.2 + k * sin(t), 0.58 * cos(t), 0.2 + 0.58 * sin(t), 0.03, STEEL)
    f.polygon([(0, 0.2)] + ell(0, 0.2, 0.42, 0.42, 0, math.radians(262), math.radians(278), 6), LEAF, 0.7).line(0, 0.2, 0, -0.26, 0.05, RESEARCH).disc(0, 0.2, 0.09, RESEARCH)
    f.line(-0.5, 0.5, 0.5, 0.5, 0.05, DARK).disc(0.12, 0.5, 0.08, CYAN)


@icon("Research Funding", RESEARCH)
def _(f):
    f.put(flask, 0, 0.12, 0.5, 0, SUN).put(coin, 0, 0.4, 0.14).put(coin, -0.17, 0.28, 0.09).put(coin, 0.18, 0.3, 0.09)
    for y, x in ((-0.52, 0.02), (-0.7, -0.06)):
        f.put(coin, x, y, 0.09)
    f.put(arrow, 0.54, 0.1, 0.24, -90, LEAF).put(arrow, -0.54, 0.1, 0.24, -90, LEAF)


@icon("Experimental Methods", RESEARCH)
def _(f):
    for s, c, k in ((-1, CYAN, 1), (1, SUN, 0)):
        f.put(tube, s * 0.36, -0.12, 0.42, 0, c)
        f.disc(s * 0.36, 0.5, 0.14, LEAF if s > 0 else DARK).put(tick, s * 0.36, 0.5, 0.09, 0, WHITE, 0.34) if s > 0 else f.disc(s * 0.36, 0.5, 0.14, RED).line(s * 0.36 - 0.05, 0.45, s * 0.36 + 0.05, 0.55, 0.035, WHITE).line(s * 0.36 + 0.05, 0.45, s * 0.36 - 0.05, 0.55, 0.035, WHITE)
    f.line(0, -0.56, 0, 0.62, 0.03, DARK).disc(0, 0, 0.13, INK).line(-0.07, -0.05, 0.07, 0.05, 0.04, RESEARCH).line(0.07, -0.05, -0.07, 0.05, 0.04, RESEARCH)


@icon("Scientific Computing", RESEARCH)
def _(f):
    f.box(-0.6, -0.5, 0.6, 0.38, DARK).box(-0.54, -0.36, 0.54, 0.32, INK)
    for i, c in enumerate((RED, SUN, LEAF)):
        f.disc(-0.5 + 0.1 * i, -0.43, 0.03, c)
    f.line(-0.44, 0.24, 0.46, 0.24, 0.025, STEEL).line(-0.44, 0.24, -0.44, -0.28, 0.025, STEEL)
    f.curve([(-0.44 + 0.9 * t, 0.16 - 0.4 * math.exp(-((t - 0.5) / 0.17) ** 2)) for t in spread(0, 1, 30)], 0.05, RESEARCH)
    for i in range(5):
        t = 0.3 + 0.1 * i
        f.line(-0.44 + 0.9 * t, 0.22, -0.44 + 0.9 * t, 0.2 - 0.4 * math.exp(-((t - 0.5) / 0.17) ** 2), 0.03, CYAN)
    f.line(-0.36, 0.52, 0.36, 0.52, 0.12, STEEL)


@icon("Lab Safety", RESEARCH)
def _(f):
    for s in (-1, 1):
        f.polygon([(s * 0.04, -0.3), (s * 0.56, -0.36), (s * 0.6, -0.06), (s * 0.42, 0.1), (s * 0.14, 0.04)], CYAN, 0.75).curve([(s * 0.04, -0.3), (s * 0.56, -0.36), (s * 0.6, -0.06), (s * 0.42, 0.1), (s * 0.14, 0.04), (s * 0.04, -0.3)], 0.06, RESEARCH).line(s * 0.2, -0.22, s * 0.3, -0.04, 0.04, WHITE).line(s * 0.6, -0.24, s * 0.74, -0.3, 0.06, STEEL)
    f.put(shield, 0, 0.42, 0.24, 0, LEAF, WHITE).put(tick, 0, 0.42, 0.13, 0, WHITE)


@icon("Collaborative Networks", RESEARCH)
def _(f):
    p = [(-0.48, -0.32), (0.48, -0.32), (0, 0.5)]
    for i in range(3):
        a, b = p[i], p[(i + 1) % 3]
        f.line(*a, *b, 0.05, RESEARCH)
        f.disc((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, 0.05, WHITE)
    for (x, y), c, d in zip(p, (SEA, (150, 84, 62), (96, 84, 150)), (CYAN, SUN, PINK)):
        f.disc(x, y, 0.26, c).arc(x, y, 0.26, 0.04, d).put(person, x, y + 0.01, 0.16, 0, WHITE)
    f.put(bulb, 0, -0.04, 0.15)


@icon("Distributed Mind", GOLD)
def _(f):
    f.put(brain, 0, 0, 0.36, 0, GOLD, (170, 120, 50))
    for i, (x, y, a) in enumerate(around(6, 0.64, -90)):
        f.line(x * 0.56, y * 0.56, x * 0.85, y * 0.85, 0.035, CYAN)
        g = f.at(x, y, 0.15)
        g.box(-0.7, -0.55, 0.7, 0.55, STEEL).disc(-0.3, -0.05, 0.18, INK).disc(0.3, -0.05, 0.18, INK).line(-0.25, 0.32, 0.25, 0.32, 0.1, INK)


# ---------------------------------------------------------------- the ages

def laurel(f, c):
    for s in (-1, 1):
        for i in range(6):
            a = 90 + s * (18 + 23 * i)
            t = math.radians(a)
            f.put(leaf, 0.72 * cos(t), 0.72 * sin(t), 0.19, a + s * 62, c, False)


@icon("Planetary Age", GOLD)
def _(f):
    laurel(f, GOLD)
    f.put(globe, 0, 0, 0.46, 0, SEA, LEAF, CYAN)


@icon("Orbital Age", GOLD)
def _(f):
    laurel(f, GOLD)
    f.loop(0, 0, 0.52, 0.17, 0.035, WHITE, -24, pi, TAU).put(globe, 0, 0, 0.32).loop(0, 0, 0.52, 0.17, 0.035, WHITE, -24, 0, pi).put(satellite, 0.36, 0.0, 0.17, -24)


@icon("Interplanetary Age", GOLD)
def _(f):
    laurel(f, GOLD)
    f.glow(-0.0, 0.0, 0.36, SUN, 1.2).disc(0, 0, 0.13, SUN)
    for r, a, s, c in ((0.24, 200, 0.05, CYAN), (0.38, 320, 0.07, (206, 110, 74)), (0.53, 100, 0.09, (214, 178, 128))):
        t = math.radians(a)
        f.arc(0, 0, r, 0.022, DARK).disc(r * cos(t), r * sin(t), s, c)
    f.curve([((0.24 + 0.055 * (t - 3.5)) * cos(t), (0.24 + 0.055 * (t - 3.5)) * sin(t)) for t in spread(3.5, 5.2, 20)], 0.03, WHITE).put(dart, 0.17, -0.3, 0.08, 40)


@icon("Interstellar Age", GOLD)
def _(f):
    laurel(f, GOLD)
    s = [(-0.36, 0.26, 0.13, SUN), (0.36, -0.28, 0.12, CYAN), (0.3, 0.3, 0.09, FIRE), (-0.3, -0.32, 0.08, WHITE)]
    for i, j in ((0, 1), (0, 2), (1, 3)):
        f.line(s[i][0], s[i][1], s[j][0], s[j][1], 0.025, DARK)
    for x, y, r, c in s:
        f.glow(x, y, r * 2.2, c, 1.3).put(star, x, y, r * 1.3, 0, mix(c, WHITE, 0.5), 4, 0.25)
    f.put(dart, 0.02, -0.02, 0.16, -37)


@icon("Ascendant Age", GOLD)
def _(f):
    laurel(f, GOLD)
    f.glow(0, 0, 0.56, WHITE, 1.2)
    for i in range(12):
        f.at(0, 0, 1, 30 * i).polygon([(0.22, -0.035), (0.54 if i % 2 == 0 else 0.4, 0), (0.22, 0.035)], GOLD)
    f.disc(0, 0, 0.2, WHITE).put(star, 0, 0, 0.19, 0, MAG, 4, 0.3)


# ---------------------------------------------------------------- writing them down

def hexa(c, alpha):
    a = round(255 * alpha)
    return ("" if a == 255 else "%02X" % a) + "%02X%02X%02X" % c


def as_json():
    out = []
    for key, (_, f) in ICONS.items():
        shapes = []
        for form, n, c, alpha, more in f.shapes:
            shapes.append({form: [round(v, 3) + 0.0 for v in n], "color": "#" + hexa(c, alpha), **{k: round(v, 3) for k, v in more.items()}})
        out.append("  " + json.dumps({"type": "icon", "target": "solarsim:" + key, "shapes": shapes}))
    return '{"visuals": [\n' + ",\n".join(out) + "\n]}\n"


def as_text():
    """a line for each icon: its name, then each shape as its letter, its colour and thousandths"""
    out = []
    for key, (_, f) in sorted(ICONS.items()):
        line = [key]
        for form, n, c, alpha, more in f.shapes:
            extra = [more[k] for k in ("width",) if k in more] + ([more["power"]] if form == "glow" else [])
            degrees = [round(more["from"]), round(more["to"])] if "from" in more else [0, 360] if form == "ring" else []
            line.append(" ".join([form[0], hexa(c, alpha)] + ["%d" % round(1000 * v) for v in extra] + ["%d" % v for v in degrees] + ["%d" % round(1000 * v) for v in n]))
        out.append("|".join(line))
    return "\n".join(out) + "\n"


if __name__ == "__main__":
    if len(sys.argv) > 1:
        Path(sys.argv[1]).write_text(as_json(), encoding="utf-8", newline="\n")
    else:
        file = Path(__file__).resolve().parent.parent / "app/src/main/assets/tech_icons.txt"
        file.write_text(as_text(), encoding="utf-8", newline="\n")
        print("%d icons, %d KB" % (len(ICONS), file.stat().st_size // 1024))
