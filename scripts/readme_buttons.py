#!/usr/bin/env python3
"""Writes the README's buttons, chips and support banner (docs/assets/support/button-*, chip-*, support-banner-*).

The letters are drawn as paths from the app's Open Sans, so every device shows the same size and centring, and every
label comes out at the same size at the width the README gives it.

    pip install fonttools && python3 scripts/readme_buttons.py
"""
from pathlib import Path

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs/assets/support"
FONTS = ROOT / "shared/ui/core/src/main/res/font"
FONT = TTFont(FONTS / "opensans_bold.ttf")
HEADLINE, BODY = TTFont(FONTS / "raleway_extrabold.ttf"), TTFont(FONTS / "raleway_semibold.ttf")
# Motion stops, leaving a still picture, for readers who ask their system for less of it.
CALM = "@media (prefers-reduced-motion:reduce){*{animation:none!important}}"
SHOWN_PX = 12  # text height on the page

SOLID = ("#13876A", "#13876A", "#FFFFFF")  # background, border, ink
DEEP = ("#0A2A23", "#2E7D66", "#7EEBC0")
PALE = ("#F6F8F0", "#13876A", "#073B30")

ICONS = {
    "download": '<path d="M12 3v12m0 0-5-5m5 5 5-5M4 20h16"/>',
    "telegram": '<path d="M3 11.5 21 4l-3 16-6-4.5-3 3v-5.5L18 7 7 13z"/>',
    "contact": '<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4 3.5-6 8-6s8 2 8 6"/>',
    "upi": '<path d="M6 3h12M6 8h12M9 3c8 0 8 10 0 10H6l9 8"/>',
    "more": '<path d="M7 17 17 7M8 7h9v9"/>',
    "star": '<path d="m12 3 2.8 5.700 6.2.9-4.5 4.400 1.100 6.200-5.600-3-5.600 3 1.100-6.200L3 9.600l6.200-.9z"/>',
}
# file name, label, colours, viewBox width, width in the README, icon
BUTTONS = [
    ("button-download", "Download APK", SOLID, 240, 140, "download"),
    ("button-telegram", "Join Telegram", DEEP, 240, 140, "telegram"),
    ("button-contact", "Contact me", PALE, 240, 140, "contact"),
    ("button-upi", "Pay with UPI", SOLID, 240, 140, "upi"),
    ("button-more", "More ways to pay", DEEP, 240, 140, "more"),
    ("button-star", "Star this repo", PALE, 240, 140, "star"),
    *((f"chip-{n}", label, PALE, 200, 92, None) for n, label in [
        ("screenshots", "Screenshots"), ("features", "Features"), ("download", "Download"),
        ("connect", "Connect"), ("support", "Support"), ("stars", "Star history")]),
    *((f"chip-{n}", label, PALE, 200, 140, None) for n, label in [
        ("bug", "Report a bug"), ("feature", "Suggest a feature"),
        ("contribute", "Contribute"), ("conduct", "Code of conduct")]),
]


def text_path(label: str, size: float, font: TTFont = FONT) -> tuple[str, float]:
    """The label as SVG paths starting at x=0 on the baseline, and its width."""
    glyphs, cmap = font.getGlyphSet(), font.getBestCmap()
    scale, x, parts = size / font["head"].unitsPerEm, 0.0, []
    for char in label:
        glyph = glyphs[cmap[ord(char)]]
        pen = SVGPathPen(glyphs)
        glyph.draw(pen)
        if pen.getCommands():
            parts.append(f'<path transform="translate({x:.2f}) scale({scale:.5f} {-scale:.5f})" d="{pen.getCommands()}"/>')
        x += glyph.width * scale
    return "".join(parts), x


def svg(label: str, colours: tuple[str, str, str], width: int, shown: int, icon: str | None) -> str:
    bg, edge, ink = colours
    height = 60 if width == 240 else 56
    size = SHOWN_PX * width / shown
    paths, text_width = text_path(label, size)
    icon_width, gap = (22, 9) if icon else (0, 0)
    left = (width - icon_width - gap - text_width) / 2
    assert left >= 10, f"'{label}' doesn't fit: {left:.1f} px left"
    mark = (f'\n  <g transform="translate({left - 1:.2f} {height / 2 - 12:g})" fill="none" stroke="{ink}" stroke-width="2.4" '
            f'stroke-linecap="round" stroke-linejoin="round">{ICONS[icon]}</g>') if icon else ""
    if icon == "star":  # the one button that asks for attention: its star twinkles
        mark = (f"\n  <style>.t{{animation:t 2.4s ease-in-out infinite;transform-box:fill-box;transform-origin:center}}"
                f"@keyframes t{{50%{{transform:scale(1.25) rotate(18deg);fill:#F2B84B}}}}{CALM}</style>"
                + mark.replace(ICONS["star"], ICONS["star"].replace("<path ", '<path class="t" ')))
    baseline = height / 2 + size * 0.36
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" role="img" aria-label="{label}">
  <rect x="1" y="1" width="{width - 2}" height="{height - 2}" rx="{height / 2 - 1:g}" fill="{bg}" stroke="{edge}" stroke-width="2"/>{mark}
  <g transform="translate({left + icon_width + gap:.2f} {baseline:.2f})" fill="{ink}">{paths}</g>
</svg>
'''


def banner(bg: str, edge: str, ink: str, accent: str) -> str:
    """Coins dropping into the wallet of the app icon, beside the ask."""
    def line(label: str, x: int, y: int, size: int, font: TTFont, fill: str) -> str:
        paths, width = text_path(label, size, font)
        assert x + width < 420, f"'{label}' runs into the wallet"
        return f'<g transform="translate({x} {y})" fill="{fill}">{paths}</g>'

    rupee = ICONS["upi"]
    coins = "".join(
        f'<g transform="translate({x} {y})"><g class="coin" style="animation-delay:{delay}s"><circle r="19" fill="#F2B84B"/>'
        f'<circle r="15" fill="none" stroke="#FFE2A3" stroke-width="2"/><g transform="translate(-9.6 -9.6) scale(.8)" fill="none" '
        f'stroke="#5A3D05" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">{rupee}</g></g></g>'
        for x, y, delay in ((492, 66, 0), (532, 40, -1), (570, 72, -2)))
    waves = "".join(
        f'<path d="M-10 {y} C 110 {y + 34}, 230 {y + 30}, 340 {y + 6} S 540 {y - 22}, 650 {y + 4}" stroke-opacity="{o}"/>'
        for y, o in ((196, .45), (209, .3), (222, .18)))
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="640" height="240" viewBox="0 0 640 240" role="img" aria-label="Support this project. A small tip keeps Fern Wallet growing.">
  <style>.coin{{animation:drop 3s ease-in infinite}}@keyframes drop{{0%{{transform:translateY(-34px);opacity:0}}20%{{opacity:1}}75%{{transform:translateY(96px);opacity:1}}100%{{transform:translateY(96px);opacity:0}}}}{CALM}</style>
  <clipPath id="c"><rect width="640" height="240" rx="28"/></clipPath>
  <g clip-path="url(#c)">
    <rect width="640" height="240" fill="{bg}"/>
    <g fill="none" stroke="{accent}" stroke-width="1.5">{waves}</g>
  </g>
  <rect x="1" y="1" width="638" height="238" rx="27" fill="none" stroke="{edge}" stroke-width="2"/>
  {line("Support this", 40, 86, 46, HEADLINE, ink)}
  {line("project.", 40, 136, 46, HEADLINE, ink)}
  {line("A small tip keeps Fern Wallet growing.", 40, 176, 19, BODY, accent)}
  <path d="M462 128 570 92q14-4 14 10v30z" fill="#4BF0B0"/>
  <rect x="462" y="122" width="122" height="24" rx="10" fill="#03291D"/>
  {coins}
  <rect x="446" y="136" width="154" height="80" rx="18" fill="#087058"/>
  <path d="M474 214c0-34 20-54 46-60 13-3 24-6 31-14-2 21-14 33-34 37-24 5-39 18-43 37z" fill="#6EF5AE"/>
  <path d="M474 214c7-25 29-42 66-49-9 27-33 43-66 49z" fill="#3FDD93"/>
  <rect x="560" y="160" width="50" height="34" rx="11" fill="#03291D"/><circle cx="586" cy="177" r="8" fill="#6EF5AE"/>
</svg>
'''


def main() -> None:
    for name, label, colours, width, shown, icon in BUTTONS:
        (OUT / f"{name}.svg").write_text(svg(label, colours, width, shown, icon), encoding="utf-8")
    for theme, colours in (("light", ("#F6F8F0", "#CBE6D8", "#073B30", "#0F7A5C")),
                           ("dark", ("#0A2A23", "#1F5A49", "#F6F8F0", "#7EEBC0"))):
        (OUT / f"support-banner-{theme}.svg").write_text(banner(*colours), encoding="utf-8")
    print(f"wrote {len(BUTTONS) + 2} files to docs/assets/support")


if __name__ == "__main__":
    main()
