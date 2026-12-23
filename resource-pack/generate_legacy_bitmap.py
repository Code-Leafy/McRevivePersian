#!/usr/bin/env python3
"""Generate legacy Minecraft Java Edition (1.8 - 1.12.2) bitmap font sheets
and matching glyph_sizes.bin from smooth_persian.ttf.

Requirements:
    python -m pip install pillow

Usage (run from inside SmoothPersianFont_MC/):
    python generate_legacy_bitmap.py
    python generate_legacy_bitmap.py --size 256
    python generate_legacy_bitmap.py --base-glyph-sizes path/to/vanilla_glyph_sizes.bin
"""

from __future__ import annotations

import argparse
import math
import struct
import sys
from pathlib import Path

try:
    from PIL import Image, ImageDraw, ImageFont
except ImportError:
    print("Pillow is required to generate legacy bitmap font sheets.")
    print("Run this single command, then re-run this script:")
    print("    python -m pip install pillow")
    sys.exit(1)

PAGES = (0x06, 0xFB, 0xFE)
# Skip Latin ligatures (fi/fl/ffi/ffl) and BOM/ZWNBSP so vanilla behavior is kept.
SKIP_CODEPOINTS = {0xFB01, 0xFB02, 0xFB03, 0xFB04, 0xFEFF}
# Threshold for alpha when measuring tight horizontal glyph metrics (avoids faint halos).
ALPHA_MEASURE_THRESHOLD = 16


def read_ttf_cmap(ttf_path: Path) -> set[int]:
    """Read supported Unicode code points from a TTF/OTF cmap table (pure stdlib)."""
    data = ttf_path.read_bytes()
    if len(data) < 12:
        raise ValueError(f"Invalid font file: {ttf_path}")

    num_tables = struct.unpack_from(">H", data, 4)[0]
    cmap_offset = None
    for i in range(num_tables):
        entry_off = 12 + i * 16
        if entry_off + 16 > len(data):
            break
        tag, _checksum, offset, _length = struct.unpack_from(">4sIII", data, entry_off)
        if tag == b"cmap":
            cmap_offset = offset
            break

    if cmap_offset is None:
        raise ValueError(f"No 'cmap' table found in {ttf_path}")

    _version, num_encodings = struct.unpack_from(">HH", data, cmap_offset)
    selected: tuple[int, int] | None = None
    for i in range(num_encodings):
        pid, eid, sub_rel = struct.unpack_from(">HHI", data, cmap_offset + 4 + i * 8)
        if (pid, eid) in ((3, 10), (0, 4), (3, 1), (0, 3), (0, 0)):
            sub_off = cmap_offset + sub_rel
            fmt = struct.unpack_from(">H", data, sub_off)[0]
            if fmt == 12:
                selected = (12, sub_off)
                break
            if fmt == 4 and selected is None:
                selected = (4, sub_off)

    if selected is None:
        raise ValueError(f"Unsupported cmap format in {ttf_path}")

    fmt, off = selected
    codepoints: set[int] = set()

    if fmt == 4:
        seg_count = struct.unpack_from(">H", data, off + 6)[0] // 2
        end_codes = struct.unpack_from(f">{seg_count}H", data, off + 14)
        start_codes = struct.unpack_from(f">{seg_count}H", data, off + 16 + seg_count * 2)
        id_deltas = struct.unpack_from(f">{seg_count}h", data, off + 16 + seg_count * 4)
        id_ro_pos = off + 16 + seg_count * 6
        id_ros = struct.unpack_from(f">{seg_count}H", data, id_ro_pos)

        for i in range(seg_count):
            start, end, delta, ro = start_codes[i], end_codes[i], id_deltas[i], id_ros[i]
            if start == 0xFFFF:
                break
            for cp in range(start, end + 1):
                if ro == 0:
                    gid = (cp + delta) & 0xFFFF
                else:
                    gid_off = id_ro_pos + i * 2 + ro + (cp - start) * 2
                    gid = struct.unpack_from(">H", data, gid_off)[0]
                    if gid != 0:
                        gid = (gid + delta) & 0xFFFF
                if gid != 0:
                    codepoints.add(cp)
    elif fmt == 12:
        num_groups = struct.unpack_from(">I", data, off + 12)[0]
        for i in range(num_groups):
            start, end, _start_gid = struct.unpack_from(">III", data, off + 16 + i * 12)
            for cp in range(start, min(end, 0xFFFF) + 1):
                codepoints.add(cp)

    return codepoints


def compute_font_layout(ttf_path: Path, cell_size: int, font_scale: float) -> tuple[int, int]:
    """Compute a shared font pixel size and baseline Y inside each cell.

    Measures representative Persian/Arabic glyphs so ascenders, dots, and
    descenders fit cleanly inside the 16x16 grid cell without clipping.
    """
    sample_chars = (
        "\u0622\u0627\u0628\u067e\u062a\u062c\u0686\u062f\u0631\u0698\u0633"
        "\u0635\u0637\u0639\u0641\u0642\u06a9\u06af\u0644\u0645\u0646\u0648"
        "\u0647\u06cc\u064b\u064e\u064f\u0650\u0651\ufefb\ufefc\ufb58\ufb7c"
        "\ufb94\ufbfe\ufe92\ufed4\ufee4"
    )
    target_px = max(8, int(round(cell_size * font_scale)))
    font = ImageFont.truetype(str(ttf_path), target_px)

    min_top = 0
    max_bottom = 0
    for ch in sample_chars:
        bbox = font.getbbox(ch, anchor="ls")
        if bbox is not None:
            min_top = min(min_top, bbox[1])
            max_bottom = max(max_bottom, bbox[3])

    ink_height = max_bottom - min_top
    usable_height = cell_size - max(2, cell_size // 16)
    if ink_height > usable_height and ink_height > 0:
        shrink = usable_height / ink_height
        target_px = max(8, int(math.floor(target_px * shrink)))
        font = ImageFont.truetype(str(ttf_path), target_px)
        min_top = 0
        max_bottom = 0
        for ch in sample_chars:
            bbox = font.getbbox(ch, anchor="ls")
            if bbox is not None:
                min_top = min(min_top, bbox[1])
                max_bottom = max(max_bottom, bbox[3])
        ink_height = max_bottom - min_top

    # Vertically center the Persian ink band within the cell so ascenders, dots,
    # and descenders align cleanly on a shared baseline across all three sheets.
    top_margin = (cell_size - ink_height) / 2.0
    baseline_y = int(round(top_margin - min_top))
    return target_px, baseline_y


def render_glyph_alpha(
    ch: str,
    ttf_path: Path,
    base_font: ImageFont.FreeTypeFont,
    base_px: int,
    cell_size: int,
    baseline_y: int,
) -> Image.Image:
    """Render a single glyph as an anti-aliased grayscale mask centered in cell_size."""
    canvas_w = cell_size * 2
    canvas_h = cell_size * 2
    pad_x = cell_size // 2
    pad_y = cell_size // 2

    def draw_with(fnt: ImageFont.FreeTypeFont) -> tuple[Image.Image, tuple[int, int, int, int] | None]:
        mask = Image.new("L", (canvas_w, canvas_h), 0)
        d = ImageDraw.Draw(mask)
        d.text((pad_x, pad_y + baseline_y), ch, font=fnt, fill=255, anchor="ls")
        return mask, mask.getbbox()

    mask, bbox = draw_with(base_font)
    if bbox is None:
        return Image.new("L", (cell_size, cell_size), 0)

    gw = bbox[2] - bbox[0]
    gh = bbox[3] - bbox[1]
    max_inner = cell_size - 2

    # If a rare wide glyph or tall ligature exceeds the cell, shrink only that glyph.
    if gw > max_inner or gh > max_inner:
        scale = min(max_inner / max(gw, 1), max_inner / max(gh, 1))
        smaller_px = max(6, int(math.floor(base_px * scale)))
        smaller_font = ImageFont.truetype(str(ttf_path), smaller_px)
        mask, bbox = draw_with(smaller_font)
        if bbox is None:
            return Image.new("L", (cell_size, cell_size), 0)

    # Crop vertically if needed, keep shared baseline when it fits inside cell.
    x0, y0, x1, y1 = bbox
    gw = x1 - x0
    gh = y1 - y0

    # Place horizontally centered inside the cell for clean glyph_sizes.bin cropping.
    dest_x = max(0, min(cell_size - gw, (cell_size - gw) // 2))
    # Preserve shared baseline Y whenever the glyph fits vertically.
    rel_y0 = y0 - pad_y
    if 0 <= rel_y0 and rel_y0 + gh <= cell_size:
        dest_y = rel_y0
    elif rel_y0 < 0:
        dest_y = 0
    else:
        dest_y = max(0, cell_size - gh)

    cell = Image.new("L", (cell_size, cell_size), 0)
    cropped = mask.crop((x0, y0, x1, y1))
    cell.paste(cropped, (dest_x, dest_y))
    return cell


def measure_glyph_nibble(alpha_cell: Image.Image, cell_size: int) -> int:
    """Compute Minecraft 1.8-1.12.2 glyph_sizes.bin byte: (startPos << 4) | endPos."""
    w, h = alpha_cell.size
    pixels = alpha_cell.load()
    x_min: int | None = None
    x_max: int | None = None

    for x in range(w):
        col_has_ink = False
        for y in range(h):
            if pixels[x, y] >= ALPHA_MEASURE_THRESHOLD:
                col_has_ink = True
                break
        if col_has_ink:
            if x_min is None:
                x_min = x
            x_max = x

    if x_min is None or x_max is None:
        return 0x00

    scale = cell_size / 16.0
    start_pos = max(0, min(15, int(math.floor(x_min / scale))))
    end_pos = max(start_pos, min(15, int(math.ceil((x_max + 1) / scale)) - 1))
    return (start_pos << 4) | end_pos


def generate_legacy_assets(
    root: Path,
    ttf_path: Path,
    sheet_size: int = 512,
    font_scale: float = 0.75,
    base_glyph_sizes_path: Path | None = None,
) -> None:
    if sheet_size % 16 != 0 or sheet_size < 128:
        raise ValueError("--size must be a multiple of 16 and at least 128 (e.g. 256 or 512).")
    if not ttf_path.is_file():
        raise FileNotFoundError(f"TTF file not found: {ttf_path}")

    cell_size = sheet_size // 16
    tex_dir = root / "assets" / "minecraft" / "textures" / "font"
    font_dir = root / "assets" / "minecraft" / "font"
    tex_dir.mkdir(parents=True, exist_ok=True)
    font_dir.mkdir(parents=True, exist_ok=True)

    cmap = read_ttf_cmap(ttf_path)
    base_px, baseline_y = compute_font_layout(ttf_path, cell_size, font_scale)
    base_font = ImageFont.truetype(str(ttf_path), base_px)

    if base_glyph_sizes_path is not None:
        raw = base_glyph_sizes_path.read_bytes()
        if len(raw) != 65536:
            raise ValueError(
                f"Expected 65536-byte base glyph_sizes.bin, got {len(raw)} bytes."
            )
        glyph_sizes = bytearray(raw)
        print(f"Loaded base glyph_sizes.bin from {base_glyph_sizes_path}")
    else:
        # 0x0F (start=0, end=15) prevents non-Persian vanilla glyphs from becoming
        # invisible or clipped when no vanilla glyph_sizes.bin is supplied.
        glyph_sizes = bytearray([0x0F] * 65536)

    print(
        f"Rendering from {ttf_path.name} | sheet={sheet_size}x{sheet_size} "
        f"| cell={cell_size}px | font_px={base_px} | baseline_y={baseline_y}"
    )

    for page in PAGES:
        alpha_sheet = Image.new("L", (sheet_size, sheet_size), 0)
        rendered = 0
        for idx in range(256):
            cp = (page << 8) | idx
            if cp in SKIP_CODEPOINTS or cp not in cmap:
                if base_glyph_sizes_path is None:
                    glyph_sizes[cp] = 0x00
                continue

            alpha_cell = render_glyph_alpha(
                chr(cp), ttf_path, base_font, base_px, cell_size, baseline_y
            )
            nibble = measure_glyph_nibble(alpha_cell, cell_size)
            if nibble == 0x00 and base_glyph_sizes_path is None:
                glyph_sizes[cp] = 0x00
                continue

            row = idx // 16
            col = idx % 16
            alpha_sheet.paste(alpha_cell, (col * cell_size, row * cell_size))
            glyph_sizes[cp] = nibble
            rendered += 1

        # Pure white RGB with anti-aliased alpha prevents dark fringes when Minecraft tints text.
        white = Image.new("L", (sheet_size, sheet_size), 255)
        rgba_sheet = Image.merge("RGBA", (white, white, white, alpha_sheet))

        out_png = tex_dir / f"unicode_page_{page:02x}.png"
        rgba_sheet.save(out_png, format="PNG", optimize=True)
        print(f"  Wrote {out_png.relative_to(root)} ({rendered} glyphs, {out_png.stat().st_size:,} bytes)")

    out_bin = font_dir / "glyph_sizes.bin"
    out_bin.write_bytes(glyph_sizes)
    print(f"  Wrote {out_bin.relative_to(root)} ({out_bin.stat().st_size:,} bytes)")


def main() -> None:
    root = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(
        description="Generate 1.8-1.12.2 legacy bitmap font sheets and glyph_sizes.bin."
    )
    parser.add_argument(
        "--ttf",
        type=Path,
        default=root / "assets" / "minecraft" / "font" / "smooth_persian.ttf",
        help="Path to the Persian/Arabic .ttf font file.",
    )
    parser.add_argument(
        "--size",
        type=int,
        default=512,
        help="Sheet width & height in pixels (256 or 512 recommended; default: 512).",
    )
    parser.add_argument(
        "--font-scale",
        type=float,
        default=0.75,
        help="Font pixel size relative to cell size (default: 0.75).",
    )
    parser.add_argument(
        "--base-glyph-sizes",
        type=Path,
        default=None,
        help="Optional path to vanilla 1.8-1.12.2 glyph_sizes.bin to preserve non-Persian widths.",
    )
    args = parser.parse_args()

    generate_legacy_assets(
        root=root,
        ttf_path=args.ttf.resolve(),
        sheet_size=args.size,
        font_scale=args.font_scale,
        base_glyph_sizes_path=args.base_glyph_sizes.resolve() if args.base_glyph_sizes else None,
    )
    print("Done! Re-run 'python build_zip.py' to update SmoothPersianFont.zip.")


if __name__ == "__main__":
    main()
