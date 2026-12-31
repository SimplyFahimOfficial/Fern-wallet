#!/usr/bin/env python3
"""Rounded-corner copies of the store designs for the README (GitHub strips CSS, so corners are baked in).

Run after replacing a design:  pip install pillow && python3 scripts/readme_screenshots.py
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
STORE = ROOT / "fastlane/metadata/android/en-US/images/phoneScreenshots"
OUT = ROOT / "docs/screenshots"
# 0.webp is the cover; 1-8.webp are the store screenshots, in the same order.
SOURCES = [ROOT / "docs/branding/cover.png", *(STORE / f"{i}.png" for i in range(1, 9))]


def rounded(img: Image.Image, radius: int = 40) -> Image.Image:
    w, h = img.size
    scale = 4  # supersampled, for smooth corners and border
    box = (0, 0, w * scale - 1, h * scale - 1)
    mask = Image.new("L", (w * scale, h * scale), 0)
    ImageDraw.Draw(mask).rounded_rectangle(box, radius * scale, fill=255)
    border = Image.new("RGBA", mask.size)
    # A faint edge, so light designs don't melt into a white page.
    ImageDraw.Draw(border).rounded_rectangle(box, radius * scale, outline=(18, 110, 82, 110), width=2 * scale)
    out = img.convert("RGBA")
    out.alpha_composite(border.resize((w, h), Image.LANCZOS))
    out.putalpha(mask.resize((w, h), Image.LANCZOS))
    return out


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    for n, src in enumerate(SOURCES):
        # The cover is shown twice as wide as the others, so half the radius looks the same on the page.
        out = rounded(Image.open(src), radius=20 if n == 0 else 40)
        assert out.getpixel((0, 0))[3] == 0 and out.getpixel((out.width // 2, out.height // 2))[3] == 255
        out.save(OUT / f"{n}.webp", quality=90, method=6)
        print(f"wrote docs/screenshots/{n}.webp")


if __name__ == "__main__":
    main()
