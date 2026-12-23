#!/usr/bin/env python3
"""Patch Persian/Arabic presentation-form glyphs in smooth_persian.ttf with
baseline joining bridges so Minecraft Java Edition's non-HarfBuzz font renderer
(and MC-188274 broken initial-form pairs like ک/گ/پ) connect cleanly without gaps.

Requires:
    python -m pip install fonttools

Usage (run from inside SmoothPersianFont_MC/):
    python patch_ttf_joining.py
"""

from __future__ import annotations

import argparse
import sys
import unicodedata
from pathlib import Path

try:
    from fontTools.pens.recordingPen import DecomposingRecordingPen
    from fontTools.pens.ttGlyphPen import TTGlyphPen
    from fontTools.ttLib import TTFont
except ImportError:
    print("fonttools is required to patch joining bridges in smooth_persian.ttf.")
    print("Run this single command, then re-run this script:")
    print("    python -m pip install fonttools")
    sys.exit(1)

# Default bridge extents in Vazirmatn unitsPerEm=2048 space (scaled proportionally for other UPMs).
DEFAULT_LEFT_EXTEND_RATIO = 240 / 2048.0   # bridges MC-188274 gaps (e.g. گـ + ا = 173u, کـ + نـ = 119u)
DEFAULT_RIGHT_EXTEND_RATIO = 60 / 2048.0   # seals FreeType rounding gaps on final/medial right bars
DEFAULT_BAR_Y0_RATIO = 0.0
DEFAULT_BAR_Y1_RATIO = 182 / 2048.0
DEFAULT_OVERLAP_RATIO = 20 / 2048.0        # overlaps cleanly into the glyph's own baseline bar


def detect_baseline_bar_y(font: TTFont) -> tuple[int, int]:
    """Detect the font's exact horizontal baseline connecting stroke [y0, y1]."""
    cmap = font.getBestCmap() or {}
    glyf = font["glyf"]
    upm = font["head"].unitsPerEm
    # Probe common non-composite joining glyphs (Be/Te/Meem/Seen initial forms).
    for cp in (0xFE91, 0xFE97, 0xFEE3, 0xFEB3):
        gn = cmap.get(cp)
        if not gn or gn not in glyf:
            continue
        pen = DecomposingRecordingPen(font.getGlyphSet())
        font.getGlyphSet()[gn].draw(pen)
        pts = [
            pt
            for _op, args in pen.value
            for pt in args
            if isinstance(pt, tuple) and len(pt) == 2
        ]
        left_ys = [y for x, y in pts if x <= upm * 0.03 and -upm * 0.05 <= y <= upm * 0.2]
        if len(left_ys) >= 2:
            y0, y1 = int(round(min(left_ys))), int(round(max(left_ys)))
            if y1 - y0 >= max(10, int(upm * 0.03)):
                return y0, y1
    return (
        int(round(upm * DEFAULT_BAR_Y0_RATIO)),
        int(round(upm * DEFAULT_BAR_Y1_RATIO)),
    )


def classify_joining_form(cp: int) -> tuple[bool, bool]:
    """Return (connects_left, connects_right) for Arabic/Persian presentation forms."""
    if not ((0xFB50 <= cp <= 0xFDFF) or (0xFE70 <= cp <= 0xFEFF)):
        return False, False
    name = unicodedata.name(chr(cp), "")
    if not (name.startswith("ARABIC LETTER ") or name.startswith("ARABIC LIGATURE LAM WITH ")):
        return False, False
    if "INITIAL FORM" in name:
        return True, False
    if "MEDIAL FORM" in name:
        return True, True
    if "FINAL FORM" in name:
        return False, True
    return False, False


def add_cw_rect(pen: TTGlyphPen, x0: int, y0: int, x1: int, y1: int) -> None:
    """Append a clockwise rectangle contour (matches TrueType outer winding)."""
    pen.moveTo((x0, y0))
    pen.lineTo((x0, y1))
    pen.lineTo((x1, y1))
    pen.lineTo((x1, y0))
    pen.closePath()


# Shield ALL presentation forms (both U+FE80..U+FEFC AND Persian U+FB56..U+FBFF) into
# U+FC00..U+FC94 (Arabic Presentation Forms-A). ICU4J 73+ ArabicShaping re-normalizes both
# FExx and FBxx and breaks letters next to each other; U+FC00..U+FC94 has Bidi class AL
# (native RTL) and is 100% untouched by every version of ICU4J ArabicShaping.
ICU_SHIELD_MAP: dict[int, int] = {
    **{cp: 0xFC00 + (cp - 0xFE80) for cp in range(0xFE80, 0xFEFD)},
    **{
        0xFB56: 0xFC7D, 0xFB57: 0xFC7E, 0xFB58: 0xFC7F, 0xFB59: 0xFC80,  # پ
        0xFB7A: 0xFC81, 0xFB7B: 0xFC82, 0xFB7C: 0xFC83, 0xFB7D: 0xFC84,  # چ
        0xFB8A: 0xFC85, 0xFB8B: 0xFC86,                                  # ژ
        0xFB8E: 0xFC87, 0xFB8F: 0xFC88, 0xFB90: 0xFC89, 0xFB91: 0xFC8A,  # ک
        0xFB92: 0xFC8B, 0xFB93: 0xFC8C, 0xFB94: 0xFC8D, 0xFB95: 0xFC8E,  # گ
        0xFBA4: 0xFC8F, 0xFBA5: 0xFC90,                                  # ۀ
        0xFBFC: 0xFC91, 0xFBFD: 0xFC92, 0xFBFE: 0xFC93, 0xFBFF: 0xFC94,  # ی
    },
}


# Map Arabic ي/ك/ى (and their presentation forms) to true Persian ی/ک glyphs in cmap
# so even dynamic server chat, custom server menus, signs, books, and mods render
# Persian letterforms instead of Arabic dotted ي or ك.
DYNAMIC_PERSIAN_REMAP: dict[int, int] = {
    0x064A: 0x06CC,  # ي -> ی
    0x0649: 0x06CC,  # ى -> ی
    0xFEF1: 0xFBFC,  # ي iso -> ی iso
    0xFEF2: 0xFBFD,  # ـي fin -> ـی fin
    0xFEF3: 0xFBFE,  # يـ init -> یـ init
    0xFEF4: 0xFBFF,  # ـيـ med -> ـیـ med
    0xFEEF: 0xFBFC,  # ى iso -> ی iso
    0xFEF0: 0xFBFD,  # ـى fin -> ـی fin
    0x0643: 0x06A9,  # ك -> ک
    0xFED9: 0xFB8E,  # ك iso -> ک iso
    0xFEDA: 0xFB8F,  # ـك fin -> ـک fin
    0xFEDB: 0xFB90,  # كـ init -> کـ init
    0xFEDC: 0xFB91,  # ـكـ med -> ـکـ med
}


def add_persian_dynamic_aliases(font: TTFont) -> int:
    """Point Arabic ي/ك/ى codepoints to Persian ی/ک glyphs across Unicode cmap subtables."""
    cmap_table = font["cmap"]
    best = font.getBestCmap() or {}
    mapping: dict[int, str] = {}
    for arabic_cp, persian_cp in DYNAMIC_PERSIAN_REMAP.items():
        gn = best.get(persian_cp)
        if gn:
            mapping[arabic_cp] = gn
    for table in cmap_table.tables:
        if table.isUnicode() and table.format in (4, 12):
            for arabic_cp, gn in mapping.items():
                table.cmap[arabic_cp] = gn
    return len(mapping)


def add_icu_shield_aliases(font: TTFont) -> int:
    """Alias FExx + Persian FBxx glyphs to U+FC00..U+FC94 across all Unicode cmap subtables."""
    cmap_table = font["cmap"]
    best = font.getBestCmap() or {}
    mapping: dict[int, str] = {}
    for src_cp, alias_cp in ICU_SHIELD_MAP.items():
        gn = best.get(src_cp)
        if gn:
            mapping[alias_cp] = gn

    updated_tables = 0
    for table in cmap_table.tables:
        if table.isUnicode() and table.format in (4, 12):
            for alias_cp, gn in mapping.items():
                table.cmap[alias_cp] = gn
            updated_tables += 1
    if updated_tables == 0:
        raise ValueError("No Unicode format 4/12 cmap subtables found to add aliases.")
    return len(mapping)


def patch_font(
    ttf_path: Path,
    out_path: Path | None = None,
    left_extend: int | None = None,
    right_extend: int | None = None,
) -> tuple[int, int, int, int]:
    font = TTFont(str(ttf_path))
    if "glyf" not in font:
        raise ValueError("Only TrueType (.ttf) fonts with a 'glyf' table are supported.")

    upm = font["head"].unitsPerEm
    glyf = font["glyf"]
    hmtx = font["hmtx"]
    cmap = font.getBestCmap() or {}
    glyph_set = font.getGlyphSet()

    y0, y1 = detect_baseline_bar_y(font)
    print(f"Detected baseline bar y=[{y0}, {y1}] (upm={upm})")
    l_ext = left_extend if left_extend is not None else int(round(upm * DEFAULT_LEFT_EXTEND_RATIO))
    r_ext = right_extend if right_extend is not None else int(round(upm * DEFAULT_RIGHT_EXTEND_RATIO))
    overlap = int(round(upm * DEFAULT_OVERLAP_RATIO))

    # Avoid patching a shared glyph name twice.
    targets: dict[str, tuple[bool, bool]] = {}
    for cp, gn in cmap.items():
        cl, cr = classify_joining_form(cp)
        if not (cl or cr):
            continue
        prev_l, prev_r = targets.get(gn, (False, False))
        targets[gn] = (prev_l or cl, prev_r or cr)

    patched_left = 0
    patched_right = 0

    for gn, (cl, cr) in targets.items():
        if gn not in glyf:
            continue
        adv, _lsb = hmtx[gn]
        orig_g = glyf[gn]
        orig_g.recalcBounds(glyf)

        # Idempotency check: skip adding bridges if the glyph already extends past our threshold.
        add_left = cl and (getattr(orig_g, "xMin", 0) > -l_ext + overlap)
        add_right = cr and (getattr(orig_g, "xMax", adv) < adv + r_ext - overlap)
        if not (add_left or add_right):
            continue

        # Decompose any composite glyph into plain contours, then append CW bridge rects.
        rec = DecomposingRecordingPen(glyph_set)
        glyph_set[gn].draw(rec)
        tt_pen = TTGlyphPen(glyph_set)
        rec.replay(tt_pen)

        if add_left:
            add_cw_rect(tt_pen, -l_ext, y0, overlap, y1)
            patched_left += 1
        if add_right:
            add_cw_rect(tt_pen, adv - overlap, y0, adv + r_ext, y1)
            patched_right += 1

        new_g = tt_pen.glyph()
        new_g.recalcBounds(glyf)
        glyf[gn] = new_g
        hmtx[gn] = (adv, getattr(new_g, "xMin", 0))

    # Critical: recalculate bounds and hmtx.lsb for ALL glyphs (including composite glyphs
    # such as شـ/خـ/ضـ/ظـ/غـ whose base component was just extended leftward!).
    for gn in glyf.keys():
        g = glyf[gn]
        g.recalcBounds(glyf)
        if g.numberOfContours != 0:
            adv, _lsb = hmtx[gn]
            hmtx[gn] = (adv, getattr(g, "xMin", 0))

    alias_count = add_icu_shield_aliases(font)
    dyn_count = add_persian_dynamic_aliases(font)

    dest = out_path or ttf_path
    font.save(str(dest))
    return patched_left, patched_right, alias_count, dyn_count


def main() -> None:
    root = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(
        description="Add baseline joining bridges to Persian/Arabic presentation forms in a TTF."
    )
    parser.add_argument(
        "--ttf",
        type=Path,
        default=root / "assets" / "minecraft" / "font" / "smooth_persian.ttf",
        help="Path to the .ttf file to patch in place.",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=None,
        help="Optional output path (defaults to overwriting --ttf).",
    )
    args = parser.parse_args()

    ttf_path = args.ttf.resolve()
    out_path = args.out.resolve() if args.out else ttf_path
    l_cnt, r_cnt, a_cnt, d_cnt = patch_font(ttf_path, out_path)
    print(
        f"Patched {out_path.name}: {l_cnt} left bridges, {r_cnt} right bridges, "
        f"{a_cnt} ICU4J-shield aliases (U+FC00..U+FC94), "
        f"{d_cnt} dynamic Persian ي/ك/ى->ی/ک remaps."
    )


if __name__ == "__main__":
    main()
