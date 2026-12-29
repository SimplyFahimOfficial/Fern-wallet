#!/usr/bin/env python3
"""Builds the README screenshots in docs/screenshots from the Paparazzi golden images.

The goldens are rendered from Compose previews with generic sample data (no real
accounts, names or amounts). This script removes the emulated system navigation bar
and rounds the corners.

Usage (requires Pillow: `pip install pillow`):
    ./gradlew recordPaparazziDebug
    python3 scripts/readme_screenshots.py
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "screenshots"

# docs file name -> Paparazzi golden (relative to the repo root)
SHOTS = {
    "home-light.png": "feature/home/src/test/snapshots/images/"
    "com.fernwallet.home_HomePaparazziTest_snapshot_Home_Screen[Light].png",
    "home-dark.png": "feature/home/src/test/snapshots/images/"
    "com.fernwallet.home_HomePaparazziTest_snapshot_Home_Screen[Dark].png",
    "accounts-light.png": "feature/accounts/src/test/snapshots/images/"
    "com.fernwallet.accounts_AccountsTabPaparazziTest_snapshot_accountTab_nonCompact_composable[Light].png",
    "add-menu-light.png": "feature/main/src/test/snapshots/images/"
    "com.fernwallet.main_MainFabMenuPaparazziTest_snapshot_add_transaction_menu[Light].png",
    "period-picker-light.png": "feature/home/src/test/snapshots/images/"
    "com.fernwallet.home_HomeOverlaysPaparazziTest_snapshot_period_picker[Light].png",
    "more-menu-light.png": "feature/home/src/test/snapshots/images/"
    "com.fernwallet.home_HomeOverlaysPaparazziTest_snapshot_more_menu[Light].png",
    "support-light.png": "feature/settings/src/test/snapshots/images/"
    "com.fernwallet.settings.support_SupportScreenPaparazziTest_snapshot_support_screen[Light].png",
}

# Paparazzi's Pixel 6 Pro (1440x3120 px, 3.5x) draws a translucent 48 dp 3-button navigation bar at the bottom.
DEVICE = (1440, 3120)
NAV_BAR_PX = 48 * 3.5
# Their golden draws actions under the navigation bar, so cropping it would cut them off.
KEEP_NAV_BAR = {"period-picker-light.png"}
CORNER_RADIUS_FRACTION = 0.065  # of the image width


def crop_nav_bar(img: Image.Image) -> Image.Image:
    """Crops the emulated system navigation bar at the bottom of a full-screen golden (scaled like the device)."""
    w, h = img.size
    if abs(w / h - DEVICE[0] / DEVICE[1]) > 0.01:  # not a whole device screen: no bar to remove
        return img
    return img.crop((0, 0, w, h - math.ceil(h * NAV_BAR_PX / DEVICE[1])))


def round_corners(img: Image.Image) -> Image.Image:
    w, h = img.size
    scale = 4  # supersampled mask for smooth, anti-aliased corners
    radius = int(w * CORNER_RADIUS_FRACTION) * scale
    mask = Image.new("L", (w * scale, h * scale), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w * scale - 1, h * scale - 1), radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask.resize((w, h), Image.LANCZOS))
    return out


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    for name, src in SHOTS.items():
        img = Image.open(ROOT / src).convert("RGB")
        round_corners(img if name in KEEP_NAV_BAR else crop_nav_bar(img)).save(OUT / name, optimize=True)
        print(f"wrote docs/screenshots/{name}")


if __name__ == "__main__":
    main()
