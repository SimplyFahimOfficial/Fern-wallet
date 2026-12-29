#!/usr/bin/env python3
"""Builds the store screenshots in fastlane/metadata/android/en-US/images/phoneScreenshots.

Each one is a Paparazzi golden (generic sample data, no real accounts, names or amounts) in a
phone frame on a Fern green background, with a caption. 1080x1920, so Google Play's 2:1 limit holds.

Usage (requires Pillow: `pip install pillow`):
    ./gradlew recordPaparazziDebug
    python3 scripts/store_screenshots.py
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from readme_screenshots import ROOT, crop_nav_bar, round_corners

OUT = ROOT / "fastlane/metadata/android/en-US/images/phoneScreenshots"
FONT = ROOT / "shared/ui/core/src/main/res/font/raleway_extrabold.ttf"
GOLDENS = "src/test/snapshots/images/com.fernwallet."

# (caption, golden) in store order
SHOTS = [
    ("Your money\nat a glance", f"feature/home/{GOLDENS}home_HomePaparazziTest_snapshot_Home_Screen[Light].png"),
    ("Every account and\ncard in one place", f"feature/accounts/{GOLDENS}"
     "accounts_AccountsTabPaparazziTest_snapshot_accountTab_nonCompact_composable[Light].png"),
    ("Add income, expenses\nand transfers fast",
     f"feature/main/{GOLDENS}main_MainFabMenuPaparazziTest_snapshot_add_transaction_menu[Light].png"),
    ("Budgets, loans, reports\nand planned payments",
     f"feature/home/{GOLDENS}home_HomeOverlaysPaparazziTest_snapshot_more_menu[Light].png"),
    ("Light, dark, AMOLED\nand your own colours", f"feature/settings/{GOLDENS}"
     "settings.appearance_AppearanceScreenPaparazziTest_snapshot_appearance_screen[Light].png"),
    ("Offline. No ads.\nNo account.", f"feature/home/{GOLDENS}home_HomePaparazziTest_snapshot_Home_Screen[Dark].png"),
]

SIZE = (1080, 1920)
BACKGROUND = ((18, 184, 128), (8, 82, 57))  # FernColors.Green primary -> extraDark, top to bottom
BEZEL = (20, 24, 22)
# shortcut: Paparazzi caps goldens at 1000 px tall, so the screen is upscaled ~1.6x and text is a little soft;
# render from a device at full density if a store needs sharper images.
SCREEN_WIDTH = 740
BEZEL_WIDTH = 18


def gradient() -> Image.Image:
    (r1, g1, b1), (r2, g2, b2) = BACKGROUND
    img = Image.new("RGB", SIZE)
    draw = ImageDraw.Draw(img)
    for y in range(SIZE[1]):
        t = y / (SIZE[1] - 1)
        draw.line([(0, y), (SIZE[0], y)], fill=(round(r1 + (r2 - r1) * t), round(g1 + (g2 - g1) * t),
                                                round(b1 + (b2 - b1) * t)))
    return img


def mockup(caption: str, golden: Path) -> Image.Image:
    screen = crop_nav_bar(Image.open(golden).convert("RGB"))
    screen = screen.resize((SCREEN_WIDTH, round(screen.height * SCREEN_WIDTH / screen.width)), Image.LANCZOS)
    screen = round_corners(screen)
    w, h = screen.size
    phone = round_corners(Image.new("RGB", (w + 2 * BEZEL_WIDTH, h + 2 * BEZEL_WIDTH), BEZEL))
    phone.alpha_composite(screen, (BEZEL_WIDTH, BEZEL_WIDTH))

    img = gradient()
    draw = ImageDraw.Draw(img)
    font = ImageFont.truetype(str(FONT), 76)
    draw.multiline_text((SIZE[0] // 2, 120), caption, font=font, fill="white", anchor="ma", align="center",
                        spacing=18)
    # The phone runs off the bottom edge, as in most store listings.
    img.paste(phone, ((SIZE[0] - phone.width) // 2, 400), phone)
    return img


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    for i, (caption, golden) in enumerate(SHOTS, start=1):
        img = mockup(caption, ROOT / golden)
        assert img.size == SIZE and max(SIZE) <= 2 * min(SIZE)
        img.save(OUT / f"{i}.png", optimize=True)
        print(f"wrote {(OUT / f'{i}.png').relative_to(ROOT)}")


if __name__ == "__main__":
    main()
