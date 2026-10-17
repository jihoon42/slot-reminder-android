#!/usr/bin/env python3
"""Draws the widget picker's preview for Android 11 and below (docs/app-android.md §4 "위젯").

    app/src/main/res/values/tokens.xml                 the widget's colours
        → app/src/main/res/drawable-nodpi/widget_preview.png

Android 12 and up render the widget's own layout in the picker (previewLayout); older launchers show this picture.
It is the sample of the layout's defaults and of the iOS gallery (WidgetSamples.evaluation): the user evaluates
Philosophers on Thursday afternoon — in light mode and in English, since a picture follows neither the theme nor the
language. The picture is written from the tokens; it is not drawn or edited by hand.

Rules
- A 160 dp square at 3× (xxhdpi), the shape of a two-by-two widget: the background colour of tokens.xml with 16 dp
  corners and 16 dp padding; the head — a 16 dp glyph in the accent and "Next evaluation" at 12 sp — at the top; the
  title (16 sp, medium) over the detail line (12 sp) at the bottom, 4 dp apart (design.md §4.2, §4.3).
- The text colours are what the layout's Material text appearances resolve to in the light theme: 87 % and 54 % black.
- The glyph stands in for Material Symbols "group" (design.md §4.4) with rings and domes: Pillow draws no vector paths.
- Fonts: Helvetica Neue Medium for the title and Helvetica for the rest, from macOS; another TTF goes in with
  --title-font and --font. drawable-nodpi: the picker scales the picture itself.

Usage: python3 scripts/make-widget-preview.py      needs Pillow: python3 -m pip install --user pillow
"""

from __future__ import annotations

import argparse
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

try:
    from PIL import Image, ImageDraw, ImageFont
except ImportError:
    sys.exit("make-widget-preview: needs Pillow — python3 -m pip install --user pillow")

HERE = Path(__file__).resolve().parent.parent
TOKENS = HERE / "app/src/main/res/values/tokens.xml"
TARGET = HERE / "app/src/main/res/drawable-nodpi/widget_preview.png"

SCALE = 3                      # px per dp: xxhdpi
SIDE_DP = 160                  # a two-by-two widget
CORNER_DP, PADDING_DP, GAP_DP = 16, 16, 4
GLYPH_DP, CAPTION_SP, TITLE_SP = 16, 12, 16
PRIMARY_ALPHA, SECONDARY_ALPHA = 0.87, 0.54   # Material light text colours over the background

LABEL, TITLE, DETAIL = "Next evaluation", "Philosophers", "Thu 2:00 PM · Eval"

MAC_TITLE_FONT = Path("/System/Library/Fonts/HelveticaNeue.ttc")
MAC_FONT = Path("/System/Library/Fonts/Helvetica.ttc")


def tokens() -> dict[str, tuple[int, int, int]]:
    """The colours of tokens.xml as RGB (the alpha is always FF)."""
    colours = {}
    for element in ElementTree.parse(TOKENS).getroot():
        if element.tag != "color":
            continue
        hex_text = (element.text or "").strip()
        if len(hex_text) != 9 or not hex_text.startswith("#"):
            sys.exit(f"make-widget-preview: {element.get('name')} in {TOKENS} is not #AARRGGBB")
        colours[element.get("name")] = tuple(int(hex_text[i : i + 2], 16) for i in (3, 5, 7))
    return colours


def over(colour: tuple[int, int, int], alpha: float, background: tuple[int, int, int]) -> tuple[int, int, int]:
    """`colour` at `alpha` composited over `background`."""
    return tuple(round(c * alpha + b * (1 - alpha)) for c, b in zip(colour, background))


def face(path: Path, size: int, style: str) -> ImageFont.FreeTypeFont:
    """The face named `style` ("Medium", "Regular") in a .ttc or .ttf, else the file's first face."""
    for index in range(0, 32):
        try:
            font = ImageFont.truetype(str(path), size, index=index)
        except (OSError, IndexError):
            break
        if font.getname()[1] == style:
            return font
    return ImageFont.truetype(str(path), size)


def glyph(draw: ImageDraw.ImageDraw, x: int, y: int, size: int, accent, background) -> None:
    """Material "group" as rings and domes in a 24-unit box at (x, y), `size` px wide: the person behind, then the one in front over it."""
    unit = size / 24
    stroke = max(1, round(2 * unit))

    def box(left, top, right, bottom):
        return [x + left * unit, y + top * unit, x + right * unit, y + bottom * unit]

    def person(cx: float, occlude: bool) -> None:
        head = box(cx - 3.5, 5, cx + 3.5, 12)
        dome = box(cx - 7, 13.75, cx + 7, 24.25)
        if occlude:
            draw.ellipse(box(cx - 4.5, 4, cx + 4.5, 13), fill=background)
            draw.pieslice(box(cx - 8, 12.75, cx + 8, 25.25), 180, 360, fill=background)
        draw.ellipse(head, outline=accent, width=stroke)
        draw.arc(dome, 180, 360, fill=accent, width=stroke)
        draw.line(box(cx - 7, 19, cx + 7, 19)[0:2] + box(cx - 7, 19, cx + 7, 19)[2:4], fill=accent, width=stroke)

    person(15, occlude=False)
    person(9, occlude=True)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.split("\n", 1)[0])
    parser.add_argument("--title-font", type=Path, default=MAC_TITLE_FONT, help="a TTF/TTC with a Medium face for the title")
    parser.add_argument("--font", type=Path, default=MAC_FONT, help="a TTF/TTC with a Regular face for the rest")
    arguments = parser.parse_args()
    for path in (arguments.title_font, arguments.font):
        if not path.is_file():
            sys.exit(f"make-widget-preview: {path} not found — pass --title-font and --font")

    colours = tokens()
    background, accent = colours["widget_background"], colours["widget_accent"]
    primary = over((0, 0, 0), PRIMARY_ALPHA, background)
    secondary = over((0, 0, 0), SECONDARY_ALPHA, background)

    side = SIDE_DP * SCALE
    padding, gap, glyph_px = PADDING_DP * SCALE, GAP_DP * SCALE, GLYPH_DP * SCALE
    image = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle([0, 0, side - 1, side - 1], radius=CORNER_DP * SCALE, fill=background + (255,))

    caption = face(arguments.font, CAPTION_SP * SCALE, "Regular")
    title = face(arguments.title_font, TITLE_SP * SCALE, "Medium")

    # The head: the glyph, and the label centred on it.
    glyph(draw, padding, padding, glyph_px, accent, background)
    draw.text((padding + glyph_px + gap, padding + glyph_px / 2), LABEL, font=caption, fill=secondary, anchor="lm")

    # The bottom: the detail line on the padding, the title a gap above it.
    detail_top = side - padding - (caption.getbbox(DETAIL)[3] - caption.getbbox(DETAIL)[1]) - caption.getbbox(DETAIL)[1]
    draw.text((padding, side - padding), DETAIL, font=caption, fill=secondary, anchor="ls")
    detail_ascent = caption.getmetrics()[0]
    draw.text((padding, side - padding - detail_ascent - gap), TITLE, font=title, fill=primary, anchor="ls")
    del detail_top

    TARGET.parent.mkdir(parents=True, exist_ok=True)
    image.save(TARGET, optimize=True)
    print(f"make-widget-preview: wrote {TARGET.relative_to(HERE)} ({side}×{side})")


if __name__ == "__main__":
    main()
