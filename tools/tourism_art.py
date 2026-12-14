#!/usr/bin/env python3
"""Draws the illustrated pictures for the Tourism tab's "History & places" guide.

Each picture is an original, stylised SVG scene of a landmark (an artistic impression, not a
photograph). Run from the repo root to regenerate:

    python3 tools/tourism_art.py

Output: src/main/resources/static/img/tourism/*.svg
"""
import math
import os
import random

OUT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'static', 'img', 'tourism')

SKIES = {
    'dawn':   ('#f6c7a5', '#fde9d2', '#fff6e8', '#ffd7a8'),
    'day':    ('#8fcbe8', '#cfe9f6', '#f2f9fc', '#fff3c4'),
    'golden': ('#f7b267', '#fcd9a0', '#fff1d6', '#fff0b8'),
    'dusk':   ('#5b4b8a', '#c77c8e', '#f6b98a', '#ffe0a3'),
}
GROUND = {
    'dawn':   ('#9fbf7c', '#6f9455'),
    'day':    ('#8cc174', '#5e9a4a'),
    'golden': ('#b9b56a', '#7f8a45'),
    'dusk':   ('#6f8a5f', '#465d3f'),
}

BRICK = '#b5653f'
BRICK_DARK = '#8f4a2c'
SAND = '#d9b27c'
SAND_DARK = '#b0844e'
WHITE = '#f7f3ea'
WHITE_SHADE = '#ddd6c6'
GOLD = '#e2a93b'
GREEN = '#3f7d3a'
GREEN_DARK = '#2c5e2a'


def f(v):
    return f'{v:.1f}'


def pts(points):
    return ' '.join(f'{f(x)},{f(y)}' for x, y in points)


class Scene:
    def __init__(self, w, h, mood, seed):
        self.w, self.h, self.mood = w, h, mood
        self.s = h / 800  # landmark scale
        self.gy = h * 0.8  # ground line
        self.cx = w / 2
        self.rng = random.Random(seed)
        self.parts = []

    def add(self, *items):
        self.parts.extend(items)

    # ── backdrop ────────────────────────────────────────────────────────────
    def backdrop(self, sun=True, hills=True, water=False):
        top, mid, low, sun_c = SKIES[self.mood]
        g1, g2 = GROUND[self.mood]
        w, h, gy, rng = self.w, self.h, self.gy, self.rng
        self.add(f'<rect width="{w}" height="{h}" fill="url(#sky)"/>')
        if sun:
            sx = w * rng.uniform(0.15, 0.3) if rng.random() < 0.5 else w * rng.uniform(0.7, 0.85)
            sy = h * (0.42 if self.mood in ('dawn', 'dusk', 'golden') else 0.2)
            self.add(f'<circle cx="{f(sx)}" cy="{f(sy)}" r="{f(h * 0.16)}" fill="{sun_c}" opacity="0.35"/>',
                     f'<circle cx="{f(sx)}" cy="{f(sy)}" r="{f(h * 0.075)}" fill="{sun_c}"/>')
        # soft clouds
        for _ in range(3):
            x, y = rng.uniform(0, w), rng.uniform(h * 0.08, h * 0.35)
            r = rng.uniform(30, 55) * self.s
            self.add(f'<g fill="#ffffff" opacity="0.55">'
                     f'<ellipse cx="{f(x)}" cy="{f(y)}" rx="{f(r * 2.2)}" ry="{f(r * 0.7)}"/>'
                     f'<ellipse cx="{f(x + r * 0.6)}" cy="{f(y - r * 0.4)}" rx="{f(r * 1.2)}" ry="{f(r * 0.7)}"/></g>')
        # birds
        for _ in range(4):
            x, y = rng.uniform(w * 0.1, w * 0.9), rng.uniform(h * 0.1, h * 0.3)
            b = rng.uniform(8, 14) * self.s
            self.add(f'<path d="M{f(x - b)},{f(y)} q{f(b / 2)},{f(-b / 2)} {f(b)},0 q{f(b / 2)},{f(-b / 2)} {f(b)},0" '
                     f'fill="none" stroke="#3d3b4f" stroke-width="{f(2 * self.s)}" opacity="0.6"/>')
        if hills:
            self.add(self.hill_band(gy - 140 * self.s, 70 * self.s, '#8fa7a0' if self.mood != 'dusk' else '#6c6a8f', 0.55),
                     self.hill_band(gy - 70 * self.s, 50 * self.s, '#7d9b78' if self.mood != 'dusk' else '#5c6b6a', 0.7))
        self.add(f'<rect x="0" y="{f(gy)}" width="{w}" height="{f(h - gy)}" fill="url(#ground)"/>')
        # grass tufts
        for _ in range(int(w / 40)):
            x = rng.uniform(0, w)
            y = rng.uniform(gy + 15 * self.s, h)
            t = rng.uniform(6, 12) * self.s
            self.add(f'<path d="M{f(x)},{f(y)} l{f(-t / 2)},{f(-t)} M{f(x)},{f(y)} l0,{f(-t * 1.2)} M{f(x)},{f(y)} l{f(t / 2)},{f(-t)}" '
                     f'stroke="{g2}" stroke-width="{f(2 * self.s)}" opacity="0.5"/>')
        self.defs_sky = (top, mid, low)
        self.defs_ground = (g1, g2)

    def hill_band(self, base, amp, color, opacity):
        w, rng = self.w, self.rng
        d = f'M0,{f(self.gy + 2)} L0,{f(base)} '
        x = 0
        while x < w:
            step = rng.uniform(w * 0.12, w * 0.22)
            peak = base - rng.uniform(0.3, 1) * amp
            d += f'Q{f(x + step / 2)},{f(peak)} {f(x + step)},{f(base - rng.uniform(0, 0.3) * amp)} '
            x += step
        d += f'L{f(w)},{f(self.gy + 2)} Z'
        return f'<path d="{d}" fill="{color}" opacity="{opacity}"/>'

    # ── shared bits ─────────────────────────────────────────────────────────
    def tree(self, x, scale=1.0, kind='round'):
        s, gy = self.s * scale, self.gy
        if kind == 'palm':
            top = (x + 30 * s, gy - 260 * s)
            out = [f'<path d="M{f(x)},{f(gy)} Q{f(x - 10 * s)},{f(gy - 140 * s)} {f(top[0])},{f(top[1])}" '
                   f'stroke="#7a5a3a" stroke-width="{f(12 * s)}" fill="none" stroke-linecap="round"/>']
            for a in range(0, 360, 45):
                r = math.radians(a)
                ex, ey = top[0] + math.cos(r) * 90 * s, top[1] + math.sin(r) * 45 * s + 25 * s
                out.append(f'<path d="M{f(top[0])},{f(top[1])} Q{f((top[0] + ex) / 2)},{f(top[1] - 30 * s)} {f(ex)},{f(ey)}" '
                           f'stroke="{GREEN}" stroke-width="{f(10 * s)}" fill="none" stroke-linecap="round"/>')
            return ''.join(out)
        if kind == 'bodhi':
            trunk = (f'<path d="M{f(x - 18 * s)},{f(gy)} Q{f(x - 6 * s)},{f(gy - 120 * s)} {f(x - 30 * s)},{f(gy - 200 * s)} '
                     f'L{f(x + 30 * s)},{f(gy - 200 * s)} Q{f(x + 6 * s)},{f(gy - 120 * s)} {f(x + 18 * s)},{f(gy)} Z" fill="#6b4a30"/>')
            blobs = [(0, -300, 150), (-110, -240, 100), (110, -240, 105), (-60, -360, 95), (70, -370, 100), (0, -200, 110)]
            return trunk + ''.join(
                f'<circle cx="{f(x + dx * s)}" cy="{f(gy + dy * s)}" r="{f(r * s)}" fill="{GREEN if i % 2 else GREEN_DARK}"/>'
                for i, (dx, dy, r) in enumerate(blobs))
        trunk = f'<rect x="{f(x - 9 * s)}" y="{f(gy - 120 * s)}" width="{f(18 * s)}" height="{f(120 * s)}" fill="#6b4a30"/>'
        return trunk + (f'<circle cx="{f(x)}" cy="{f(gy - 170 * s)}" r="{f(70 * s)}" fill="{GREEN_DARK}"/>'
                        f'<circle cx="{f(x - 45 * s)}" cy="{f(gy - 135 * s)}" r="{f(50 * s)}" fill="{GREEN}"/>'
                        f'<circle cx="{f(x + 45 * s)}" cy="{f(gy - 140 * s)}" r="{f(52 * s)}" fill="{GREEN}"/>')

    def shikhara(self, x, base, w, h, fill, shade, rib=True):
        d = (f'M{f(x - w / 2)},{f(base)} C{f(x - w / 2)},{f(base - h * 0.55)} {f(x - w * 0.2)},{f(base - h * 0.92)} {f(x)},{f(base - h)} '
             f'C{f(x + w * 0.2)},{f(base - h * 0.92)} {f(x + w / 2)},{f(base - h * 0.55)} {f(x + w / 2)},{f(base)} Z')
        out = [f'<path d="{d}" fill="{fill}"/>',
               f'<path d="M{f(x)},{f(base)} L{f(x)},{f(base - h)} C{f(x + w * 0.2)},{f(base - h * 0.92)} {f(x + w / 2)},{f(base - h * 0.55)} {f(x + w / 2)},{f(base)} Z" fill="{shade}" opacity="0.35"/>']
        if rib:
            for k in range(1, 6):
                y = base - h * k / 6.5
                half = w / 2 * (1 - (k / 6.5) ** 2.2)
                out.append(f'<line x1="{f(x - half)}" y1="{f(y)}" x2="{f(x + half)}" y2="{f(y)}" stroke="{shade}" stroke-width="{f(3 * self.s)}" opacity="0.6"/>')
        out.append(f'<ellipse cx="{f(x)}" cy="{f(base - h)}" rx="{f(w * 0.22)}" ry="{f(w * 0.08)}" fill="{shade}"/>')
        out.append(f'<path d="M{f(x)},{f(base - h - w * 0.06)} l0,{f(-w * 0.35)}" stroke="{GOLD}" stroke-width="{f(5 * self.s)}"/>'
                   f'<circle cx="{f(x)}" cy="{f(base - h - w * 0.2)}" r="{f(w * 0.07)}" fill="{GOLD}"/>')
        return ''.join(out)

    def flag(self, x, y, color='#e8671c'):
        s = self.s
        return (f'<line x1="{f(x)}" y1="{f(y)}" x2="{f(x)}" y2="{f(y - 90 * s)}" stroke="#6b4a30" stroke-width="{f(3 * s)}"/>'
                f'<path d="M{f(x)},{f(y - 90 * s)} l{f(55 * s)},{f(14 * s)} l{f(-55 * s)},{f(14 * s)} Z" fill="{color}"/>')

    def render(self):
        top, mid, low = self.defs_sky
        g1, g2 = self.defs_ground
        defs = (f'<defs>'
                f'<linearGradient id="sky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{top}"/>'
                f'<stop offset="0.6" stop-color="{mid}"/><stop offset="1" stop-color="{low}"/></linearGradient>'
                f'<linearGradient id="ground" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{g1}"/>'
                f'<stop offset="1" stop-color="{g2}"/></linearGradient>'
                f'<linearGradient id="water" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#7fb9c9"/>'
                f'<stop offset="1" stop-color="#3f7f95"/></linearGradient>'
                f'<linearGradient id="sandstone" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#e2c08e"/>'
                f'<stop offset="1" stop-color="{SAND_DARK}"/></linearGradient>'
                f'<linearGradient id="polish" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#e9d3a6"/>'
                f'<stop offset="0.45" stop-color="#f7e9c9"/><stop offset="1" stop-color="#b9965f"/></linearGradient>'
                f'<pattern id="brick" width="{f(36 * self.s)}" height="{f(16 * self.s)}" patternUnits="userSpaceOnUse">'
                f'<rect width="{f(36 * self.s)}" height="{f(16 * self.s)}" fill="{BRICK}"/>'
                f'<path d="M0,{f(15.5 * self.s)} H{f(36 * self.s)} M{f(18 * self.s)},0 V{f(8 * self.s)} M0,{f(8 * self.s)} H{f(36 * self.s)} M{f(1 * self.s)},{f(8 * self.s)} V{f(16 * self.s)}" '
                f'stroke="{BRICK_DARK}" stroke-width="{f(1.6 * self.s)}" fill="none"/></pattern>'
                f'</defs>')
        return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {self.w} {self.h}" '
                f'width="{self.w}" height="{self.h}" preserveAspectRatio="xMidYMid slice">'
                + defs + ''.join(self.parts) + '</svg>\n')


# ── landmarks ───────────────────────────────────────────────────────────────

def mahabodhi(sc, x=None):
    s, gy = sc.s, sc.gy
    x = sc.cx if x is None else x
    out = [f'<rect x="{f(x - 230 * s)}" y="{f(gy - 50 * s)}" width="{f(460 * s)}" height="{f(50 * s)}" fill="{SAND_DARK}"/>',
           f'<rect x="{f(x - 250 * s)}" y="{f(gy - 14 * s)}" width="{f(500 * s)}" height="{f(14 * s)}" fill="#9c7444"/>']
    for dx in (-175, 175):
        out.append(sc.shikhara(x + dx * s, gy - 50 * s, 80 * s, 230 * s, 'url(#sandstone)', SAND_DARK))
    # main pyramidal tower
    bw, tw, th = 230 * s, 70 * s, 470 * s
    base = gy - 50 * s
    out.append(f'<polygon points="{pts([(x - bw / 2, base), (x - tw / 2, base - th), (x + tw / 2, base - th), (x + bw / 2, base)])}" fill="url(#sandstone)"/>')
    for k in range(1, 14):
        y = base - th * k / 14
        half = bw / 2 - (bw - tw) / 2 * k / 14
        out.append(f'<line x1="{f(x - half)}" y1="{f(y)}" x2="{f(x + half)}" y2="{f(y)}" stroke="{SAND_DARK}" stroke-width="{f(3 * s)}"/>')
    for k in range(1, 6):
        y = base - th * k / 6 + 10 * s
        out.append(f'<path d="M{f(x - 12 * s)},{f(y)} v{f(-26 * s)} a{f(12 * s)},{f(12 * s)} 0 0 1 {f(24 * s)},0 v{f(26 * s)} Z" fill="#7a5530"/>')
    out.append(f'<ellipse cx="{f(x)}" cy="{f(base - th)}" rx="{f(48 * s)}" ry="{f(16 * s)}" fill="{SAND_DARK}"/>'
               f'<path d="M{f(x - 22 * s)},{f(base - th - 10 * s)} q{f(22 * s)},{f(-40 * s)} {f(44 * s)},0 Z" fill="{GOLD}"/>'
               f'<line x1="{f(x)}" y1="{f(base - th - 30 * s)}" x2="{f(x)}" y2="{f(base - th - 90 * s)}" stroke="{GOLD}" stroke-width="{f(6 * s)}"/>')
    out.append(f'<path d="M{f(x - 32 * s)},{f(base)} v{f(-70 * s)} a{f(32 * s)},{f(32 * s)} 0 0 1 {f(64 * s)},0 v{f(70 * s)} Z" fill="#5a3d22"/>')
    sc.add(sc.tree(x + 340 * s, 1.0, 'bodhi'), *out, sc.tree(x - 360 * s, 0.8))


def great_buddha(sc):
    s, gy, x = sc.s, sc.gy, sc.cx
    stone, shade = '#c9a47a', '#a8825a'
    sc.add(sc.tree(x - 330 * s, 0.9, 'palm'), sc.tree(x + 340 * s, 0.85, 'palm'),
           f'<rect x="{f(x - 190 * s)}" y="{f(gy - 110 * s)}" width="{f(380 * s)}" height="{f(110 * s)}" fill="#b48d63"/>',
           f'<rect x="{f(x - 210 * s)}" y="{f(gy - 20 * s)}" width="{f(420 * s)}" height="{f(20 * s)}" fill="#987247"/>',
           # lotus base
           ''.join(f'<ellipse cx="{f(x + dx * s)}" cy="{f(gy - 125 * s)}" rx="{f(38 * s)}" ry="{f(22 * s)}" fill="{shade}"/>'
                   for dx in range(-150, 151, 60)),
           f'<circle cx="{f(x)}" cy="{f(gy - 460 * s)}" r="{f(125 * s)}" fill="#f5e3b8" opacity="0.65"/>',
           f'<ellipse cx="{f(x)}" cy="{f(gy - 170 * s)}" rx="{f(175 * s)}" ry="{f(50 * s)}" fill="{stone}"/>',
           f'<path d="M{f(x - 140 * s)},{f(gy - 175 * s)} C{f(x - 150 * s)},{f(gy - 300 * s)} {f(x - 110 * s)},{f(gy - 380 * s)} {f(x - 70 * s)},{f(gy - 395 * s)} '
           f'L{f(x + 70 * s)},{f(gy - 395 * s)} C{f(x + 110 * s)},{f(gy - 380 * s)} {f(x + 150 * s)},{f(gy - 300 * s)} {f(x + 140 * s)},{f(gy - 175 * s)} Z" fill="{stone}"/>',
           f'<path d="M{f(x + 70 * s)},{f(gy - 395 * s)} C{f(x + 110 * s)},{f(gy - 380 * s)} {f(x + 150 * s)},{f(gy - 300 * s)} {f(x + 140 * s)},{f(gy - 175 * s)} L{f(x + 20 * s)},{f(gy - 175 * s)} Z" fill="{shade}" opacity="0.6"/>',
           f'<ellipse cx="{f(x)}" cy="{f(gy - 200 * s)}" rx="{f(55 * s)}" ry="{f(22 * s)}" fill="{shade}"/>',
           f'<rect x="{f(x - 22 * s)}" y="{f(gy - 420 * s)}" width="{f(44 * s)}" height="{f(30 * s)}" fill="{stone}"/>',
           f'<ellipse cx="{f(x - 52 * s)}" cy="{f(gy - 470 * s)}" rx="{f(10 * s)}" ry="{f(30 * s)}" fill="{shade}"/>',
           f'<ellipse cx="{f(x + 52 * s)}" cy="{f(gy - 470 * s)}" rx="{f(10 * s)}" ry="{f(30 * s)}" fill="{shade}"/>',
           f'<ellipse cx="{f(x)}" cy="{f(gy - 470 * s)}" rx="{f(50 * s)}" ry="{f(60 * s)}" fill="{stone}"/>',
           f'<circle cx="{f(x)}" cy="{f(gy - 535 * s)}" r="{f(26 * s)}" fill="#8a6a45"/>',
           f'<path d="M{f(x - 22 * s)},{f(gy - 475 * s)} q{f(10 * s)},{f(6 * s)} {f(18 * s)},0 M{f(x + 4 * s)},{f(gy - 475 * s)} q{f(10 * s)},{f(6 * s)} {f(18 * s)},0" '
           f'stroke="#6e5235" stroke-width="{f(3 * s)}" fill="none"/>')


def thai_monastery(sc):
    s, gy, x = sc.s, sc.gy, sc.cx
    red, gold = '#b3322b', GOLD
    out = [sc.tree(x - 380 * s, 0.9), sc.tree(x + 390 * s, 0.85),
           f'<rect x="{f(x - 230 * s)}" y="{f(gy - 30 * s)}" width="{f(460 * s)}" height="{f(30 * s)}" fill="#d8d0c0"/>',
           f'<rect x="{f(x - 190 * s)}" y="{f(gy - 190 * s)}" width="{f(380 * s)}" height="{f(160 * s)}" fill="{WHITE}"/>']
    for dx in range(-170, 171, 68):
        out.append(f'<rect x="{f(x + dx * s - 8 * s)}" y="{f(gy - 190 * s)}" width="{f(16 * s)}" height="{f(160 * s)}" fill="{gold}"/>')
    out.append(f'<path d="M{f(x - 30 * s)},{f(gy - 30 * s)} v{f(-90 * s)} a{f(30 * s)},{f(30 * s)} 0 0 1 {f(60 * s)},0 v{f(90 * s)} Z" fill="#7a2a20"/>')
    for i, (half, rise, base) in enumerate([(260, 120, 190), (200, 110, 260), (140, 100, 330)]):
        b = gy - base * s
        out.append(f'<polygon points="{pts([(x - half * s, b), (x, b - rise * s), (x + half * s, b)])}" fill="{red if i % 2 == 0 else "#2f6b4f"}"/>'
                   f'<polyline points="{pts([(x - half * s, b), (x, b - rise * s), (x + half * s, b)])}" fill="none" stroke="{gold}" stroke-width="{f(7 * s)}"/>'
                   f'<path d="M{f(x - half * s)},{f(b)} q{f(-25 * s)},{f(-5 * s)} {f(-30 * s)},{f(-35 * s)}" stroke="{gold}" stroke-width="{f(6 * s)}" fill="none"/>'
                   f'<path d="M{f(x + half * s)},{f(b)} q{f(25 * s)},{f(-5 * s)} {f(30 * s)},{f(-35 * s)}" stroke="{gold}" stroke-width="{f(6 * s)}" fill="none"/>')
    out.append(f'<path d="M{f(x)},{f(gy - 430 * s)} q{f(18 * s)},{f(-10 * s)} {f(14 * s)},{f(-50 * s)}" stroke="{gold}" stroke-width="{f(7 * s)}" fill="none"/>')
    sc.add(*out)


def stupa(sc, style, x=None, base=None, scale=1.0):
    s = sc.s * scale
    x = sc.cx if x is None else x
    gy = sc.gy if base is None else base
    if style == 'brick':  # weathered brick stupa mound (Sujata Garh)
        sc.add(f'<path d="M{f(x - 300 * s)},{f(gy)} C{f(x - 260 * s)},{f(gy - 230 * s)} {f(x + 260 * s)},{f(gy - 230 * s)} {f(x + 300 * s)},{f(gy)} Z" fill="url(#brick)"/>',
               f'<path d="M{f(x - 300 * s)},{f(gy)} C{f(x - 260 * s)},{f(gy - 230 * s)} {f(x + 260 * s)},{f(gy - 230 * s)} {f(x + 300 * s)},{f(gy)} Z" fill="#000" opacity="0.08"/>',
               f'<path d="M{f(x - 150 * s)},{f(gy - 160 * s)} C{f(x - 60 * s)},{f(gy - 195 * s)} {f(x + 60 * s)},{f(gy - 195 * s)} {f(x + 150 * s)},{f(gy - 160 * s)} '
               f'C{f(x + 60 * s)},{f(gy - 180 * s)} {f(x - 60 * s)},{f(gy - 180 * s)} {f(x - 150 * s)},{f(gy - 160 * s)} Z" fill="{GREEN}" opacity="0.8"/>',
               f'<rect x="{f(x - 360 * s)}" y="{f(gy - 8 * s)}" width="{f(720 * s)}" height="{f(8 * s)}" fill="{BRICK_DARK}"/>')
        return
    if style == 'relic':  # low brick base under a protective canopy (Relic Stupa)
        sc.add(f'<ellipse cx="{f(x)}" cy="{f(gy - 20 * s)}" rx="{f(260 * s)}" ry="{f(55 * s)}" fill="url(#brick)"/>',
               f'<path d="M{f(x - 220 * s)},{f(gy - 30 * s)} C{f(x - 180 * s)},{f(gy - 110 * s)} {f(x + 180 * s)},{f(gy - 110 * s)} {f(x + 220 * s)},{f(gy - 30 * s)} Z" fill="url(#brick)"/>')
        for dx in (-300, -100, 100, 300):
            sc.add(f'<rect x="{f(x + dx * s - 6 * s)}" y="{f(gy - 300 * s)}" width="{f(12 * s)}" height="{f(300 * s)}" fill="#55606b"/>')
        sc.add(f'<polygon points="{pts([(x - 340 * s, gy - 290 * s), (x, gy - 380 * s), (x + 340 * s, gy - 290 * s), (x + 340 * s, gy - 275 * s), (x - 340 * s, gy - 275 * s)])}" fill="#7d8a96"/>')
        return
    # white peace stupa with golden Buddha niche and spire
    sc.add(f'<rect x="{f(x - 280 * s)}" y="{f(gy - 50 * s)}" width="{f(560 * s)}" height="{f(50 * s)}" fill="{WHITE_SHADE}"/>',
           f'<rect x="{f(x - 240 * s)}" y="{f(gy - 100 * s)}" width="{f(480 * s)}" height="{f(50 * s)}" fill="{WHITE}"/>',
           f'<path d="M{f(x - 220 * s)},{f(gy - 100 * s)} A{f(220 * s)},{f(200 * s)} 0 0 1 {f(x + 220 * s)},{f(gy - 100 * s)} Z" fill="{WHITE}"/>',
           f'<path d="M{f(x)},{f(gy - 300 * s)} A{f(220 * s)},{f(200 * s)} 0 0 1 {f(x + 220 * s)},{f(gy - 100 * s)} L{f(x)},{f(gy - 100 * s)} Z" fill="{WHITE_SHADE}" opacity="0.6"/>',
           f'<path d="M{f(x - 42 * s)},{f(gy - 130 * s)} v{f(-50 * s)} a{f(42 * s)},{f(42 * s)} 0 0 1 {f(84 * s)},0 v{f(50 * s)} Z" fill="{GOLD}"/>',
           f'<circle cx="{f(x)}" cy="{f(gy - 190 * s)}" r="{f(13 * s)}" fill="#b07a1e"/>'
           f'<ellipse cx="{f(x)}" cy="{f(gy - 150 * s)}" rx="{f(26 * s)}" ry="{f(24 * s)}" fill="#b07a1e"/>',
           f'<rect x="{f(x - 40 * s)}" y="{f(gy - 340 * s)}" width="{f(80 * s)}" height="{f(42 * s)}" fill="{WHITE}"/>')
    for k in range(5):
        r = (34 - k * 6) * s
        sc.add(f'<ellipse cx="{f(x)}" cy="{f(gy - (355 + k * 24) * s)}" rx="{f(r)}" ry="{f(7 * s)}" fill="{GOLD}"/>')
    sc.add(f'<line x1="{f(x)}" y1="{f(gy - 350 * s)}" x2="{f(x)}" y2="{f(gy - 490 * s)}" stroke="{GOLD}" stroke-width="{f(6 * s)}"/>')


def peace_on_hill(sc, ropeway=True):
    s, gy, w = sc.s, sc.gy, sc.w
    top = gy - 300 * s
    x = sc.cx + 120 * s
    sc.add(f'<path d="M{f(x - 620 * s)},{f(gy)} C{f(x - 380 * s)},{f(top - 10 * s)} {f(x - 160 * s)},{f(top)} {f(x)},{f(top)} '
           f'C{f(x + 200 * s)},{f(top)} {f(x + 420 * s)},{f(top + 20 * s)} {f(x + 700 * s)},{f(gy)} Z" fill="#5f8a55"/>',
           f'<path d="M{f(x - 620 * s)},{f(gy)} C{f(x - 380 * s)},{f(top - 10 * s)} {f(x - 160 * s)},{f(top)} {f(x)},{f(top)} L{f(x)},{f(gy)} Z" fill="#6e9a60" opacity="0.6"/>')
    stupa(sc, 'peace', x=x, base=top + 5 * s, scale=0.55)
    if ropeway:
        x0, y0, x1, y1 = 0, gy - 40 * s, x - 160 * s, top + 10 * s
        sc.add(f'<line x1="{f(x0)}" y1="{f(y0)}" x2="{f(x1)}" y2="{f(y1)}" stroke="#3d3b4f" stroke-width="{f(2.5 * s)}"/>')
        for t in (0.2, 0.45, 0.7):
            cxx, cyy = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t
            sc.add(f'<line x1="{f(cxx)}" y1="{f(cyy)}" x2="{f(cxx)}" y2="{f(cyy + 28 * s)}" stroke="#3d3b4f" stroke-width="{f(2 * s)}"/>'
                   f'<rect x="{f(cxx - 12 * s)}" y="{f(cyy + 26 * s)}" width="{f(24 * s)}" height="{f(16 * s)}" rx="{f(3 * s)}" fill="#d64545"/>')


def vulture_peak(sc):
    s, gy, x = sc.s, sc.gy, sc.cx
    top = gy - 420 * s
    sc.add(f'<path d="M{f(x - 640 * s)},{f(gy)} L{f(x - 300 * s)},{f(gy - 260 * s)} L{f(x - 120 * s)},{f(top + 40 * s)} L{f(x + 40 * s)},{f(top)} '
           f'L{f(x + 260 * s)},{f(gy - 250 * s)} L{f(x + 640 * s)},{f(gy)} Z" fill="#8b7d6b"/>',
           f'<path d="M{f(x + 40 * s)},{f(top)} L{f(x + 260 * s)},{f(gy - 250 * s)} L{f(x + 640 * s)},{f(gy)} L{f(x + 40 * s)},{f(gy)} Z" fill="#6f6252" opacity="0.6"/>',
           # beak-shaped outcrop
           f'<path d="M{f(x - 210 * s)},{f(gy - 300 * s)} q{f(-80 * s)},{f(-60 * s)} {f(-150 * s)},{f(-20 * s)} q{f(70 * s)},{f(-10 * s)} {f(100 * s)},{f(60 * s)} Z" fill="#6f6252"/>',
           f'<path d="M{f(x - 420 * s)},{f(gy)} Q{f(x - 300 * s)},{f(gy - 120 * s)} {f(x - 180 * s)},{f(gy - 170 * s)} T{f(x - 40 * s)},{f(top + 70 * s)} T{f(x + 10 * s)},{f(top + 10 * s)}" '
           f'fill="none" stroke="#e6d9c0" stroke-width="{f(7 * s)}" stroke-dasharray="{f(14 * s)} {f(8 * s)}"/>',
           f'<rect x="{f(x - 30 * s)}" y="{f(top - 30 * s)}" width="{f(130 * s)}" height="{f(40 * s)}" fill="url(#brick)"/>',
           sc.flag(x + 80 * s, top - 30 * s, '#f2b134'))


def cave(sc):
    s, gy, x = sc.s, sc.gy, sc.cx
    sc.add(f'<path d="M{f(x - 680 * s)},{f(gy)} C{f(x - 500 * s)},{f(gy - 470 * s)} {f(x + 420 * s)},{f(gy - 520 * s)} {f(x + 680 * s)},{f(gy)} Z" fill="#7d7364"/>',
           f'<path d="M{f(x - 420 * s)},{f(gy - 100 * s)} L{f(x + 420 * s)},{f(gy - 100 * s)} L{f(x + 380 * s)},{f(gy - 330 * s)} L{f(x - 380 * s)},{f(gy - 330 * s)} Z" fill="#988c79"/>',
           f'<rect x="{f(x - 460 * s)}" y="{f(gy - 100 * s)}" width="{f(920 * s)}" height="{f(30 * s)}" fill="#a8a08e"/>')
    for dx in (-270, -90, 90, 270):
        sc.add(f'<path d="M{f(x + dx * s - 55 * s)},{f(gy - 100 * s)} v{f(-90 * s)} a{f(55 * s)},{f(60 * s)} 0 0 1 {f(110 * s)},0 v{f(90 * s)} Z" fill="#2b2622"/>')
    sc.add(sc.tree(x - 560 * s, 0.7), sc.tree(x + 560 * s, 0.75))


def bamboo(sc):
    s, gy, w, h, rng = sc.s, sc.gy, sc.w, sc.h, sc.rng
    sc.add(f'<ellipse cx="{f(sc.cx)}" cy="{f(gy + 70 * s)}" rx="{f(w * 0.32)}" ry="{f(55 * s)}" fill="url(#water)"/>')
    for i in range(34):
        x = rng.uniform(0, w)
        if abs(x - sc.cx) < w * 0.18:
            continue
        top = gy - rng.uniform(380, 640) * s
        col = rng.choice(['#6fa04a', '#5d8f3f', '#7fae57'])
        sc.add(f'<rect x="{f(x)}" y="{f(top)}" width="{f(12 * s)}" height="{f(gy - top)}" fill="{col}"/>')
        y = top + 50 * s
        while y < gy:
            sc.add(f'<rect x="{f(x - 2 * s)}" y="{f(y)}" width="{f(16 * s)}" height="{f(4 * s)}" fill="#4d7a33"/>')
            y += 60 * s
        for _ in range(4):
            ly = rng.uniform(top, top + 220 * s)
            d = 1 if rng.random() < 0.5 else -1
            sc.add(f'<path d="M{f(x + 6 * s)},{f(ly)} q{f(d * 40 * s)},{f(-10 * s)} {f(d * 70 * s)},{f(10 * s)} q{f(-d * 35 * s)},{f(5 * s)} {f(-d * 70 * s)},{f(-10 * s)} Z" fill="{GREEN}"/>')
    sc.add(f'<path d="M{f(sc.cx - 40 * s)},{f(h)} Q{f(sc.cx)},{f(gy + 100 * s)} {f(sc.cx + 10 * s)},{f(gy)}" stroke="#d9c7a0" stroke-width="{f(40 * s)}" fill="none" opacity="0.8"/>')


def cyclopean_wall(sc):
    s, gy, w, rng = sc.s, sc.gy, sc.w, sc.rng

    def crest(t):  # height of the ridge the wall runs along
        return gy - (math.sin(t * math.pi * 0.9 + 0.15) * 300 + 30) * s

    ridge = ' '.join(f'L{f(i / 60 * w)},{f(crest(i / 60) + 18 * s)}' for i in range(61))
    sc.add(f'<path d="M0,{f(gy)} {ridge} L{f(w)},{f(gy)} Z" fill="#6d8f5b"/>')
    steps = 46
    for i in range(steps):
        t = i / (steps - 1)
        x = t * w
        bw = w / steps + 6 * s
        for row in range(3):
            y = crest(t) + 20 * s - row * 30 * s
            bh = rng.uniform(28, 36) * s
            j = rng.uniform(-3, 3) * s
            col = rng.choice(['#9b9488', '#8a8377', '#aaa396', '#7d776c'])
            sc.add(f'<polygon points="{pts([(x + j, y), (x + bw, y + j), (x + bw - 3 * s, y - bh), (x + 3 * s, y - bh + j)])}" '
                   f'fill="{col}" stroke="#5e594f" stroke-width="{f(1.5 * s)}"/>')
    sc.add(sc.tree(w * 0.08, 0.7), sc.tree(w * 0.9, 0.8))


def nalanda_ruins(sc):
    s, gy, x = sc.s, sc.gy, sc.cx
    out = []
    for i, (half, hgt) in enumerate([(330, 90), (270, 90), (210, 80), (150, 70)]):
        base = gy - sum(v for _, v in [(330, 90), (270, 90), (210, 80), (150, 70)][:i]) * s
        out.append(f'<rect x="{f(x - half * s)}" y="{f(base - hgt * s)}" width="{f(2 * half * s)}" height="{f(hgt * s)}" fill="url(#brick)"/>'
                   f'<rect x="{f(x - half * s)}" y="{f(base - hgt * s)}" width="{f(2 * half * s)}" height="{f(6 * s)}" fill="{BRICK_DARK}"/>')
        for dx in (-half + 20, half - 20):
            out.append(f'<path d="M{f(x + dx * s - 18 * s)},{f(base - hgt * s)} a{f(18 * s)},{f(22 * s)} 0 0 1 {f(36 * s)},0 Z" fill="{BRICK_DARK}"/>')
    out.append(f'<polygon points="{pts([(x - 55 * s, gy), (x - 35 * s, gy - 330 * s), (x + 35 * s, gy - 330 * s), (x + 55 * s, gy)])}" fill="#c98a62"/>')
    for k in range(1, 22):
        y = gy - k * 15 * s
        out.append(f'<line x1="{f(x - 52 * s + k * s)}" y1="{f(y)}" x2="{f(x + 52 * s - k * s)}" y2="{f(y)}" stroke="{BRICK_DARK}" stroke-width="{f(2 * s)}"/>')
    # monastery walls with cells in the foreground
    for side in (-1, 1):
        wx = x + side * 520 * s
        out.append(f'<rect x="{f(wx - 150 * s)}" y="{f(gy - 70 * s)}" width="{f(300 * s)}" height="{f(70 * s)}" fill="url(#brick)"/>')
        for k in range(4):
            out.append(f'<rect x="{f(wx - 130 * s + k * 72 * s)}" y="{f(gy - 50 * s)}" width="{f(40 * s)}" height="{f(50 * s)}" fill="#6e3a22"/>')
    sc.add(*out, sc.tree(x - 700 * s, 0.8), sc.tree(x + 720 * s, 0.7))


def museum_stele(sc):
    s, w, h = sc.s, sc.w, sc.h
    x, gy = sc.cx, sc.gy
    sc.parts = [f'<rect width="{w}" height="{h}" fill="#e8dcc6"/>',
                f'<rect x="0" y="{f(gy)}" width="{w}" height="{f(h - gy)}" fill="#a98f6f"/>',
                f'<rect x="{f(x - 330 * s)}" y="{f(gy - 600 * s)}" width="{f(660 * s)}" height="{f(600 * s)}" fill="#d6c6a8"/>',
                f'<ellipse cx="{f(x)}" cy="{f(gy - 330 * s)}" rx="{f(300 * s)}" ry="{f(280 * s)}" fill="#fff5dc" opacity="0.6"/>']
    sc.defs_sky, sc.defs_ground = ('#e8dcc6', '#e8dcc6', '#e8dcc6'), ('#a98f6f', '#8c7457')
    stone, relief = '#4a4a4f', '#6b6b70'
    sc.add(f'<rect x="{f(x - 150 * s)}" y="{f(gy - 90 * s)}" width="{f(300 * s)}" height="{f(90 * s)}" fill="#7c6a55"/>',
           f'<path d="M{f(x - 120 * s)},{f(gy - 90 * s)} V{f(gy - 420 * s)} Q{f(x - 110 * s)},{f(gy - 560 * s)} {f(x)},{f(gy - 590 * s)} '
           f'Q{f(x + 110 * s)},{f(gy - 560 * s)} {f(x + 120 * s)},{f(gy - 420 * s)} V{f(gy - 90 * s)} Z" fill="{stone}"/>',
           f'<circle cx="{f(x)}" cy="{f(gy - 440 * s)}" r="{f(62 * s)}" fill="{relief}" opacity="0.7"/>',
           f'<ellipse cx="{f(x)}" cy="{f(gy - 440 * s)}" rx="{f(32 * s)}" ry="{f(40 * s)}" fill="{relief}"/>',
           f'<circle cx="{f(x)}" cy="{f(gy - 485 * s)}" r="{f(16 * s)}" fill="{relief}"/>',
           f'<path d="M{f(x - 55 * s)},{f(gy - 395 * s)} Q{f(x - 70 * s)},{f(gy - 250 * s)} {f(x - 45 * s)},{f(gy - 110 * s)} L{f(x + 45 * s)},{f(gy - 110 * s)} '
           f'Q{f(x + 70 * s)},{f(gy - 250 * s)} {f(x + 55 * s)},{f(gy - 395 * s)} Z" fill="{relief}"/>',
           f'<path d="M{f(x - 30 * s)},{f(gy - 300 * s)} q{f(30 * s)},{f(20 * s)} {f(60 * s)},0" stroke="{stone}" stroke-width="{f(4 * s)}" fill="none"/>',
           f'<rect x="{f(x - 70 * s)}" y="{f(gy - 70 * s)}" width="{f(140 * s)}" height="{f(30 * s)}" fill="#e8dcc6" opacity="0.8"/>')


def chinese_hall(sc):
    s, gy, x = sc.s, sc.gy, sc.cx
    roof, red = '#3d5a4c', '#a8322a'
    out = [f'<rect x="{f(x - 330 * s)}" y="{f(gy - 50 * s)}" width="{f(660 * s)}" height="{f(50 * s)}" fill="#cfc6b4"/>',
           f'<rect x="{f(x - 70 * s)}" y="{f(gy - 50 * s)}" width="{f(140 * s)}" height="{f(50 * s)}" fill="#e3dccd"/>',
           f'<rect x="{f(x - 270 * s)}" y="{f(gy - 230 * s)}" width="{f(540 * s)}" height="{f(180 * s)}" fill="{WHITE}"/>']
    for dx in range(-250, 251, 100):
        out.append(f'<rect x="{f(x + dx * s - 10 * s)}" y="{f(gy - 230 * s)}" width="{f(20 * s)}" height="{f(180 * s)}" fill="{red}"/>')
    out.append(f'<rect x="{f(x - 40 * s)}" y="{f(gy - 170 * s)}" width="{f(80 * s)}" height="{f(120 * s)}" fill="#6a2a22"/>')
    for base, half, rise in ((gy - 230 * s, 360 * s, 90 * s), (gy - 340 * s, 260 * s, 80 * s)):
        out.append(f'<path d="M{f(x - half)},{f(base)} Q{f(x - half * 0.8)},{f(base - rise * 0.2)} {f(x - half * 0.7)},{f(base - rise)} '
                   f'L{f(x + half * 0.7)},{f(base - rise)} Q{f(x + half * 0.8)},{f(base - rise * 0.2)} {f(x + half)},{f(base)} '
                   f'Q{f(x)},{f(base - rise * 0.25)} {f(x - half)},{f(base)} Z" fill="{roof}"/>'
                   f'<line x1="{f(x - half * 0.7)}" y1="{f(base - rise)}" x2="{f(x + half * 0.7)}" y2="{f(base - rise)}" stroke="{GOLD}" stroke-width="{f(6 * s)}"/>')
    out.append(f'<rect x="{f(x - 200 * s)}" y="{f(gy - 340 * s)}" width="{f(400 * s)}" height="{f(30 * s)}" fill="{red}"/>')
    sc.add(sc.tree(x - 450 * s, 0.9), sc.tree(x + 460 * s, 0.85), *out)


def ashokan_pillar(sc):
    s, gy, x = sc.s * 0.82, sc.gy, sc.cx - 90 * sc.s
    stupa(sc, 'brick', x=sc.cx + 300 * sc.s, scale=0.85)
    sc.add(f'<polygon points="{pts([(x - 26 * s, gy), (x - 19 * s, gy - 470 * s), (x + 19 * s, gy - 470 * s), (x + 26 * s, gy)])}" fill="url(#polish)"/>',
           f'<path d="M{f(x - 34 * s)},{f(gy - 470 * s)} Q{f(x - 40 * s)},{f(gy - 520 * s)} {f(x - 22 * s)},{f(gy - 535 * s)} L{f(x + 22 * s)},{f(gy - 535 * s)} '
           f'Q{f(x + 40 * s)},{f(gy - 520 * s)} {f(x + 34 * s)},{f(gy - 470 * s)} Z" fill="#c9a874"/>',
           f'<rect x="{f(x - 40 * s)}" y="{f(gy - 555 * s)}" width="{f(80 * s)}" height="{f(20 * s)}" fill="#b9965f"/>',
           # seated lion
           f'<path d="M{f(x - 34 * s)},{f(gy - 555 * s)} L{f(x - 30 * s)},{f(gy - 600 * s)} Q{f(x)},{f(gy - 640 * s)} {f(x + 26 * s)},{f(gy - 610 * s)} L{f(x + 34 * s)},{f(gy - 555 * s)} Z" fill="#c9a874"/>',
           f'<circle cx="{f(x + 24 * s)}" cy="{f(gy - 640 * s)}" r="{f(30 * s)}" fill="#b9965f"/>',
           f'<circle cx="{f(x + 34 * s)}" cy="{f(gy - 645 * s)}" r="{f(17 * s)}" fill="#d8bb86"/>',
           f'<rect x="{f(x - 120 * s)}" y="{f(gy - 40 * s)}" width="{f(240 * s)}" height="{f(6 * s)}" fill="#6b5a45"/>',
           ''.join(f'<rect x="{f(x + dx * s)}" y="{f(gy - 40 * s)}" width="{f(6 * s)}" height="{f(40 * s)}" fill="#6b5a45"/>' for dx in range(-120, 121, 40)),
           sc.tree(sc.cx - 520 * sc.s, 0.85))


def tank(sc):
    s, gy, w, h = sc.s, sc.gy, sc.w, sc.h
    top = gy - 10 * s
    sc.add(f'<polygon points="{pts([(w * 0.22, top), (w * 0.78, top), (w * 0.95, h), (w * 0.05, h)])}" fill="#b9ab8e"/>',
           f'<polygon points="{pts([(w * 0.26, top + 22 * s), (w * 0.74, top + 22 * s), (w * 0.88, h), (w * 0.12, h)])}" fill="url(#water)"/>')
    for k in range(1, 6):
        y = top + 22 * s + (h - top) * k / 7
        sc.add(f'<line x1="{f(w * 0.3)}" y1="{f(y)}" x2="{f(w * 0.7)}" y2="{f(y)}" stroke="#ffffff" stroke-width="{f(2 * s)}" opacity="0.35"/>')
    stupa(sc, 'peace', x=w * 0.5, base=top - 4 * s, scale=0.32)
    sc.add(sc.tree(w * 0.12, 0.9), sc.tree(w * 0.88, 0.95), sc.tree(w * 0.2, 0.6, 'palm'))


def mound(sc):
    s, gy, x = sc.s, sc.gy, sc.cx
    sc.add(f'<path d="M{f(x - 700 * s)},{f(gy)} C{f(x - 500 * s)},{f(gy - 260 * s)} {f(x + 500 * s)},{f(gy - 280 * s)} {f(x + 700 * s)},{f(gy)} Z" fill="#7da35f"/>',
           f'<path d="M{f(x - 220 * s)},{f(gy - 150 * s)} L{f(x + 160 * s)},{f(gy - 160 * s)} L{f(x + 200 * s)},{f(gy - 60 * s)} L{f(x - 260 * s)},{f(gy - 50 * s)} Z" fill="url(#brick)"/>',
           f'<path d="M{f(x - 220 * s)},{f(gy - 150 * s)} L{f(x + 160 * s)},{f(gy - 160 * s)} L{f(x + 200 * s)},{f(gy - 60 * s)} L{f(x - 260 * s)},{f(gy - 50 * s)} Z" fill="#000" opacity="0.12"/>',
           f'<rect x="{f(x + 330 * s)}" y="{f(gy - 110 * s)}" width="{f(8 * s)}" height="{f(110 * s)}" fill="#4a4a4a"/>'
           f'<rect x="{f(x + 290 * s)}" y="{f(gy - 150 * s)}" width="{f(90 * s)}" height="{f(50 * s)}" fill="#2f6b4f"/>',
           sc.tree(x - 520 * s, 0.9), sc.tree(x + 560 * s, 0.8))


def jal_mandir(sc):
    s, gy, w, h, x = sc.s, sc.gy, sc.w, sc.h, sc.cx
    lake_top = gy - 40 * s
    sc.add(f'<rect x="0" y="{f(lake_top)}" width="{w}" height="{f(h - lake_top)}" fill="url(#water)"/>')
    base = lake_top + 30 * s

    def temple(flip=False):
        sign = -1 if flip else 1
        def Y(v):
            return base - sign * (base - v) if flip else v
        out = [f'<rect x="{f(x - 230 * s)}" y="{f(min(Y(base - 40 * s), base))}" width="{f(460 * s)}" height="{f(40 * s)}" fill="{WHITE_SHADE}"/>',
               f'<rect x="{f(x - 170 * s)}" y="{f(min(Y(base - 160 * s), Y(base - 40 * s)))}" width="{f(340 * s)}" height="{f(120 * s)}" fill="{WHITE}"/>']
        if not flip:
            for dx in (-120, -40, 40, 120):
                out.append(f'<path d="M{f(x + dx * s - 18 * s)},{f(base - 40 * s)} v{f(-55 * s)} a{f(18 * s)},{f(20 * s)} 0 0 1 {f(36 * s)},0 v{f(55 * s)} Z" fill="#c9bfa8"/>')
            for dx in (-150, 150):
                out.append(sc.shikhara(x + dx * s, base - 160 * s, 60 * s, 110 * s, WHITE, WHITE_SHADE))
            out.append(sc.shikhara(x, base - 160 * s, 130 * s, 240 * s, WHITE, WHITE_SHADE))
            out.append(sc.flag(x + 6 * s, base - 430 * s, '#d9452b'))
        return ''.join(out)

    sc.add(f'<g opacity="0.25" transform="translate(0,{f(2 * base)}) scale(1,-1)">{temple()}</g>')
    sc.add(temple())
    # causeway towards the viewer
    sc.add(f'<polygon points="{pts([(x - 30 * s, base), (x + 30 * s, base), (x + 150 * s, h), (x - 150 * s, h)])}" fill="#ece5d6"/>',
           f'<line x1="{f(x - 30 * s)}" y1="{f(base - 10 * s)}" x2="{f(x - 150 * s)}" y2="{f(h - 25 * s)}" stroke="#bfb39b" stroke-width="{f(5 * s)}"/>',
           f'<line x1="{f(x + 30 * s)}" y1="{f(base - 10 * s)}" x2="{f(x + 150 * s)}" y2="{f(h - 25 * s)}" stroke="#bfb39b" stroke-width="{f(5 * s)}"/>')
    rng = sc.rng
    for _ in range(26):
        lx, ly = rng.uniform(0, w), rng.uniform(base + 20 * s, h)
        if abs(lx - x) < 200 * s:
            continue
        r = rng.uniform(16, 30) * s
        sc.add(f'<ellipse cx="{f(lx)}" cy="{f(ly)}" rx="{f(r * 1.3)}" ry="{f(r * 0.5)}" fill="#4f8f4a"/>')
        if rng.random() < 0.45:
            sc.add(f'<path d="M{f(lx - 10 * s)},{f(ly - 4 * s)} q{f(10 * s)},{f(-26 * s)} {f(20 * s)},0 q{f(-10 * s)},{f(-14 * s)} {f(-20 * s)},0 Z" fill="#f08fb0"/>')


def jain_temple(sc, style):
    s, gy, x = sc.s, sc.gy, sc.cx
    out = []
    if style == 'samosaran':
        for i, (rx, hgt) in enumerate([(360, 60), (290, 60), (220, 60)]):
            base = gy - i * 60 * s
            out.append(f'<rect x="{f(x - rx * s)}" y="{f(base - hgt * s)}" width="{f(2 * rx * s)}" height="{f(hgt * s)}" fill="{WHITE if i % 2 == 0 else WHITE_SHADE}"/>')
            for k in range(-3, 4):
                out.append(f'<path d="M{f(x + k * rx / 3.6 * s - 12 * s)},{f(base - 8 * s)} v{f(-30 * s)} a{f(12 * s)},{f(12 * s)} 0 0 1 {f(24 * s)},0 v{f(30 * s)} Z" fill="#cfc4ad"/>')
        for dx in (-160, 160):
            out.append(sc.shikhara(x + dx * s, gy - 180 * s, 70 * s, 120 * s, WHITE, WHITE_SHADE))
        out.append(sc.shikhara(x, gy - 180 * s, 170 * s, 300 * s, WHITE, WHITE_SHADE))
        out.append(sc.flag(x + 6 * s, gy - 540 * s))
    else:  # village temple
        out.append(f'<rect x="{f(x - 260 * s)}" y="{f(gy - 40 * s)}" width="{f(520 * s)}" height="{f(40 * s)}" fill="#d9cdb4"/>')
        out.append(f'<rect x="{f(x - 230 * s)}" y="{f(gy - 170 * s)}" width="{f(250 * s)}" height="{f(130 * s)}" fill="{WHITE}"/>')
        for k in range(3):
            out.append(f'<rect x="{f(x - 215 * s + k * 80 * s)}" y="{f(gy - 170 * s)}" width="{f(14 * s)}" height="{f(130 * s)}" fill="#e3a24a"/>')
        out.append(f'<path d="M{f(x - 235 * s)},{f(gy - 170 * s)} A{f(130 * s)},{f(70 * s)} 0 0 1 {f(x + 25 * s)},{f(gy - 170 * s)} Z" fill="{WHITE_SHADE}"/>')
        out.append(f'<rect x="{f(x + 20 * s)}" y="{f(gy - 200 * s)}" width="{f(200 * s)}" height="{f(160 * s)}" fill="{WHITE}"/>')
        out.append(sc.shikhara(x + 120 * s, gy - 200 * s, 190 * s, 290 * s, '#f1e6cf', '#d8c49c'))
        out.append(f'<path d="M{f(x + 95 * s)},{f(gy - 40 * s)} v{f(-90 * s)} a{f(25 * s)},{f(28 * s)} 0 0 1 {f(50 * s)},0 v{f(90 * s)} Z" fill="#8a5a2b"/>')
        out.append(sc.flag(x + 126 * s, gy - 560 * s))
        out.append(sc.tree(x - 450 * s, 0.9))
    sc.add(sc.tree(x + 480 * s, 0.85), *out)


# ── catalogue ───────────────────────────────────────────────────────────────

HERO = (1600, 700)
PLACE = (1200, 800)

PICTURES = {
    'bodh-gaya-hero':            (HERO,  'dawn',   lambda sc: mahabodhi(sc)),
    'bodh-gaya-mahabodhi':       (PLACE, 'day',    lambda sc: mahabodhi(sc)),
    'bodh-gaya-great-buddha':    (PLACE, 'golden', great_buddha),
    'bodh-gaya-thai-monastery':  (PLACE, 'day',    thai_monastery),
    'bodh-gaya-sujata-garh':     (PLACE, 'dusk',   lambda sc: stupa(sc, 'brick', scale=1.25)),
    'rajgir-hero':               (HERO,  'golden', lambda sc: peace_on_hill(sc)),
    'rajgir-vulture-peak':       (PLACE, 'dawn',   vulture_peak),
    'rajgir-saptaparni-cave':    (PLACE, 'day',    cave),
    'rajgir-venu-van':           (PLACE, 'day',    bamboo),
    'rajgir-cyclopean-wall':     (PLACE, 'golden', cyclopean_wall),
    'nalanda-hero':              (HERO,  'golden', nalanda_ruins),
    'nalanda-ruins':             (PLACE, 'day',    nalanda_ruins),
    'nalanda-museum':            (PLACE, 'day',    museum_stele),
    'nalanda-xuanzang-hall':     (PLACE, 'dawn',   chinese_hall),
    'vaishali-hero':             (HERO,  'dusk',   lambda sc: stupa(sc, 'peace')),
    'vaishali-ashokan-pillar':   (PLACE, 'golden', ashokan_pillar),
    'vaishali-relic-stupa':      (PLACE, 'day',    lambda sc: stupa(sc, 'relic')),
    'vaishali-abhishek-pushkarini': (PLACE, 'dawn', tank),
    'vaishali-raja-vishal-garh': (PLACE, 'day',    mound),
    'pawapuri-hero':             (HERO,  'dawn',   jal_mandir),
    'pawapuri-jal-mandir':       (PLACE, 'day',    jal_mandir),
    'pawapuri-samosaran':        (PLACE, 'golden', lambda sc: jain_temple(sc, 'samosaran')),
    'pawapuri-gaon-mandir':      (PLACE, 'day',    lambda sc: jain_temple(sc, 'gaon')),
}


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, ((w, h), mood, draw) in PICTURES.items():
        sc = Scene(w, h, mood, seed=name)
        sc.backdrop()
        draw(sc)
        with open(os.path.join(OUT, f'{name}.svg'), 'w', encoding='utf-8') as fh:
            fh.write(sc.render())
    print(f'wrote {len(PICTURES)} pictures to {os.path.normpath(OUT)}')


if __name__ == '__main__':
    main()
