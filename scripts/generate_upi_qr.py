#!/usr/bin/env python3
"""Generates the styled UPI support QR (docs/assets/support/upi-qr.png) and checks it decodes.

Fern-styled card: white panel, rounded-square modules, green finder eyes, the app icon in the middle, UPI ID and payee below.
Runs offline; no QR web service is used.

    pip install "qrcode[pil]" zxing-cpp
    python3 <this script>

The URI has no amount (`am`), so the payer chooses how much to send.
"""
import sys
from pathlib import Path

import qrcode
import zxingcpp
from PIL import Image, ImageDraw, ImageFont

UPI_ID = "SimplyFahim@sbi"
UPI_URI = "upi://pay?pa=SimplyFahim@sbi&pn=Md%20Fahim&cu=INR"
OUT = Path(__file__).resolve().parent.parent / "docs/assets/support/upi-qr.png"

INK = (7, 59, 48)  # Fern deep green
GREEN = (15, 122, 92)  # dark enough that scanners still read the finder centres as dark
MINT = (126, 235, 192)
CREAM = (246, 248, 240)
EDGE = (203, 230, 216)
WHITE = (255, 255, 255)
W, H, PAD, TOP = 908, 1180, 70, 214
ROOT = Path(__file__).resolve().parent.parent
FONTS = ROOT / "shared/ui/core/src/main/res/font"
LOGO = ROOT / "docs/branding/icon.png"


def render() -> Image.Image:
    # High error correction: the logo in the middle hides some modules.
    qr = qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_H, border=0)
    qr.add_data(UPI_URI)
    qr.make(fit=True)
    m = qr.get_matrix()
    n = len(m)

    s = 4  # supersample for smooth dots and corners
    card = Image.new("RGBA", (W * s, H * s), CREAM + (255,))
    d = ImageDraw.Draw(card)
    for r in (110, 150, 190, 230):  # the same corner rings as the README link tiles
        d.ellipse(((W - r) * s, -r * s, (W + r) * s, r * s), outline=EDGE, width=3 * s)

    def text(y: int, value: str, weight: str, size: int, fill, family: str = "raleway") -> None:
        d.text((W * s / 2, y * s), value, font=ImageFont.truetype(str(FONTS / f"{family}_{weight}.ttf"), size * s),
               fill=fill, anchor="mm")

    text(92, "Scan to support.", "extrabold", 66, INK)
    text(160, "Any UPI app. You choose the amount.", "medium", 32, GREEN)

    panel = W - 2 * PAD
    d.rounded_rectangle((PAD * s, TOP * s, (W - PAD) * s, (TOP + panel) * s), 48 * s, fill=WHITE,
                        outline=EDGE, width=3 * s)
    cell = panel / (n + 6)  # 3-module quiet zone on each side
    ox, oy = PAD + 3 * cell, TOP + 3 * cell
    eyes = [(0, 0), (n - 7, 0), (0, n - 7)]

    def in_eye(r: int, c: int) -> bool:
        return any(er <= r < er + 7 and ec <= c < ec + 7 for er, ec in eyes)

    for r in range(n):
        for c in range(n):
            if m[r][c] and not in_eye(r, c):
                cx, cy, rad = (ox + (c + 0.5) * cell) * s, (oy + (r + 0.5) * cell) * s, 0.48 * cell * s
                d.rounded_rectangle((cx - rad, cy - rad, cx + rad, cy + rad), rad * 0.7, fill=INK)
    for er, ec in eyes:
        x0, y0 = (ox + ec * cell) * s, (oy + er * cell) * s
        size = 7 * cell * s
        d.rounded_rectangle((x0, y0, x0 + size, y0 + size), 0.8 * cell * s, fill=INK)
        d.rounded_rectangle((x0 + cell * s, y0 + cell * s, x0 + size - cell * s, y0 + size - cell * s),
                            0.4 * cell * s, fill=WHITE)
        d.rounded_rectangle((x0 + 2 * cell * s, y0 + 2 * cell * s, x0 + size - 2 * cell * s,
                             y0 + size - 2 * cell * s), 0.3 * cell * s, fill=GREEN)

    side = round(n * cell * 0.2) * s  # logo: about 4% of the code's area, well within what "H" can recover
    cx, cy, halo = W * s // 2, round((TOP + panel / 2) * s), side // 2 + round(cell * 0.7 * s)
    d.rounded_rectangle((cx - halo, cy - halo, cx + halo, cy + halo), halo // 3, fill=WHITE)
    logo = Image.open(LOGO).convert("RGBA").resize((side, side), Image.LANCZOS)
    card.alpha_composite(logo, (cx - side // 2, cy - side // 2))

    y = TOP + panel + 74
    d.rounded_rectangle(((PAD + 60) * s, (y - 44) * s, (W - PAD - 60) * s, (y + 44) * s), 44 * s, fill=INK)
    text(y - 2, UPI_ID, "bold", 44, MINT, "opensans")
    text(y + 82, "Payee: Md Fahim", "semibold", 30, INK, "opensans")

    mask = Image.new("L", card.size, 0)  # transparent outside the rounded card
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, W * s - 1, H * s - 1), 64 * s, fill=255)
    edge = ImageDraw.Draw(card)
    edge.rounded_rectangle((0, 0, W * s - 1, H * s - 1), 64 * s, outline=EDGE, width=5 * s)
    card.putalpha(mask)
    return card.resize((W, H), Image.LANCZOS)


def main() -> int:
    img = render()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT, optimize=True)
    saved = Image.alpha_composite(Image.new("RGBA", Image.open(OUT).size, WHITE + (255,)), Image.open(OUT).convert("RGBA")).convert("RGB")
    # Check the saved file at full size and at the sizes the READMEs and websites show it.
    for test in (saved, saved.resize((320, 416), Image.LANCZOS), saved.resize((220, 286), Image.LANCZOS)):
        results = zxingcpp.read_barcodes(test)
        if len(results) != 1 or results[0].text != UPI_URI:
            print(f"Decoded {[r.text for r in results]!r} at {test.size}, expected {UPI_URI!r}", file=sys.stderr)
            return 1
    print(f"{OUT}: {saved.size[0]}x{saved.size[1]}, decodes to {UPI_URI}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
