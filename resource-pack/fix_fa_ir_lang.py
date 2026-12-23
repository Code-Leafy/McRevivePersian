#!/usr/bin/env python3
"""Pre-shape Persian/Arabic UI strings in assets/minecraft/lang/fa_ir.json
to work around Minecraft Java's MC-188274 shaping bug (where ک/گ/پ/چ/ژ render
disconnected in menus, buttons, and tooltips), and strip redundant trailing
'...' from menu/options button labels.

Pure Python standard library (no pip install needed).
NOTE: Keeps logical RTL character order so Minecraft's built-in BiDi engine
reorders mixed Persian + English text (like 'کپی‌رایت Mojang AB.') correctly.

Usage (run from inside SmoothPersianFont_MC/):
    python fix_fa_ir_lang.py --input path/to/vanilla_fa_ir.json
"""

from __future__ import annotations

import argparse
import json
import re
import struct
from pathlib import Path

# Forms tuple: (isolated, final, initial, medial); None means form does not exist.
ARABIC_FORMS: dict[int, tuple[int, int, int | None, int | None]] = {
    0x0621: (0xFE80, 0xFE80, None, None),        # ء
    0x0622: (0xFE81, 0xFE82, None, None),        # آ
    0x0623: (0xFE83, 0xFE84, None, None),        # أ
    0x0624: (0xFE85, 0xFE86, None, None),        # ؤ
    0x0625: (0xFE87, 0xFE88, None, None),        # إ
    0x0626: (0xFE89, 0xFE8A, 0xFE8B, 0xFE8C),    # ئ
    0x0627: (0xFE8D, 0xFE8E, None, None),        # ا
    0x0628: (0xFE8F, 0xFE90, 0xFE91, 0xFE92),    # ب
    0x0629: (0xFE93, 0xFE94, None, None),        # ة
    0x062A: (0xFE95, 0xFE96, 0xFE97, 0xFE98),    # ت
    0x062B: (0xFE99, 0xFE9A, 0xFE9B, 0xFE9C),    # ث
    0x062C: (0xFE9D, 0xFE9E, 0xFE9F, 0xFEA0),    # ج
    0x062D: (0xFEA1, 0xFEA2, 0xFEA3, 0xFEA4),    # ح
    0x062E: (0xFEA5, 0xFEA6, 0xFEA7, 0xFEA8),    # خ
    0x062F: (0xFEA9, 0xFEAA, None, None),        # د
    0x0630: (0xFEAB, 0xFEAC, None, None),        # ذ
    0x0631: (0xFEAD, 0xFEAE, None, None),        # ر
    0x0632: (0xFEAF, 0xFEB0, None, None),        # ز
    0x0633: (0xFEB1, 0xFEB2, 0xFEB3, 0xFEB4),    # س
    0x0634: (0xFEB5, 0xFEB6, 0xFEB7, 0xFEB8),    # ش
    0x0635: (0xFEB9, 0xFEBA, 0xFEBB, 0xFEBC),    # ص
    0x0636: (0xFEBD, 0xFEBE, 0xFEBF, 0xFEC0),    # ض
    0x0637: (0xFEC1, 0xFEC2, 0xFEC3, 0xFEC4),    # ط
    0x0638: (0xFEC5, 0xFEC6, 0xFEC7, 0xFEC8),    # ظ
    0x0639: (0xFEC9, 0xFECA, 0xFECB, 0xFECC),    # ع
    0x063A: (0xFECD, 0xFECE, 0xFECF, 0xFED0),    # غ
    0x0641: (0xFED1, 0xFED2, 0xFED3, 0xFED4),    # ف
    0x0642: (0xFED5, 0xFED6, 0xFED7, 0xFED8),    # ق
    0x0643: (0xFED9, 0xFEDA, 0xFEDB, 0xFEDC),    # ك (Arabic Kaf)
    0x0644: (0xFEDD, 0xFEDE, 0xFEDF, 0xFEE0),    # ل
    0x0645: (0xFEE1, 0xFEE2, 0xFEE3, 0xFEE4),    # م
    0x0646: (0xFEE5, 0xFEE6, 0xFEE7, 0xFEE8),    # ن
    0x0647: (0xFEE9, 0xFEEA, 0xFEEB, 0xFEEC),    # ه
    0x0648: (0xFEED, 0xFEEE, None, None),        # و
    0x0649: (0xFEEF, 0xFEF0, None, None),        # ى
    0x064A: (0xFEF1, 0xFEF2, 0xFEF3, 0xFEF4),    # ي (Arabic Yeh)
    0x067E: (0xFB56, 0xFB57, 0xFB58, 0xFB59),    # پ (Persian Pe)
    0x0686: (0xFB7A, 0xFB7B, 0xFB7C, 0xFB7D),    # چ (Persian Che)
    0x0698: (0xFB8A, 0xFB8B, None, None),        # ژ (Persian Zhe)
    0x06A9: (0xFB8E, 0xFB8F, 0xFB90, 0xFB91),    # ک (Persian Keheh)
    0x06AF: (0xFB92, 0xFB93, 0xFB94, 0xFB95),    # گ (Persian Gaf)
    0x06C0: (0xFBA4, 0xFBA5, None, None),        # ۀ (Heh with Yeh above)
    0x06CC: (0xFBFC, 0xFBFD, 0xFBFE, 0xFBFF),    # ی (Persian Yeh)
}

# Lam (0x0644) + Alef variants -> (isolated, final) ligatures
LAM_ALEF: dict[int, tuple[int, int]] = {
    0x0622: (0xFEF5, 0xFEF6),  # لآ
    0x0623: (0xFEF7, 0xFEF8),  # لأ
    0x0625: (0xFEF9, 0xFEFA),  # لإ
    0x0627: (0xFEFB, 0xFEFC),  # لا
}

# Normalize Arabic-variant letters/digits in vanilla fa_ir.json to standard Persian.
ARABIC_TO_PERSIAN: dict[int, int] = {
    0x064A: 0x06CC,  # Arabic ي -> Persian ی
    0x0649: 0x06CC,  # Arabic ى -> Persian ی
    0x0643: 0x06A9,  # Arabic ك -> Persian ک
    0x0629: 0x0647,  # Arabic ة -> Persian ه
    0x0660: 0x06F0,  # ٠ -> ۰
    0x0661: 0x06F1,  # ١ -> ۱
    0x0662: 0x06F2,  # ٢ -> ۲
    0x0663: 0x06F3,  # ٣ -> ۳
    0x0664: 0x06F4,  # ٤ -> ۴
    0x0665: 0x06F5,  # ٥ -> ۵
    0x0666: 0x06F6,  # ٦ -> ۶
    0x0667: 0x06F7,  # ٧ -> ۷
    0x0668: 0x06F8,  # ٨ -> ۸
    0x0669: 0x06F9,  # ٩ -> ۹
}

# Shield ALL presentation forms (both U+FE80..U+FEFC AND Persian U+FB56..U+FBFF) into
# U+FC00..U+FC94 (Bidi=AL, aliased in smooth_persian.ttf by patch_ttf_joining.py).
# ICU4J 73+ ArabicShaping re-normalizes both FExx and FBxx; U+FC00..U+FC94 is 100% immune.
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

PERSIAN_LETTER_RE = re.compile(r"[\u0621-\u064A\u067E\u0686\u0698\u06A9\u06AF\u06C0\u06CC]")
LEADING_ASCII_OR_PH_RE = re.compile(r"^(?:§.)*\s*(?:[A-Za-z]|%(?:\d+\$)?[sdifx])")
RLM = "\u200f"

# Default values pre-filled inside vanilla EditBox inputs (which lack BiDi reordering),
# kept in clean English so they don't display reversed/corrupted while typing.
ENGLISH_EDITBOX_DEFAULTS: dict[str, str] = {
    "selectWorld.newWorld": "New World",
    "selectServer.defaultName": "Minecraft Server",
}

# Keys that have redundant trailing "..." on buttons/menus (not loading/status messages).
STRIP_ELLIPSIS_KEYS = {
    "accessibility.onboarding.accessibility.button",
    "controls.keybinds",
    "menu.custom_options",
    "menu.feedback",
    "menu.multiplayerOptions.button",
    "menu.options",
    "menu.quick_actions",
    "menu.server_links",
    "options.accessibility",
    "options.accessibility.title",
    "options.chat",
    "options.chat.title",
    "options.controls",
    "options.credits_and_attribution",
    "options.font",
    "options.language",
    "options.mouse_settings",
    "options.multiplayer.title",
    "options.online",
    "options.online.xboxSettings",
    "options.resourcepack",
    "options.skinCustomisation",
    "options.sounds",
    "options.telemetry",
    "options.video",
    "options.worldOptions.button",
    "selectWorld.moreWorldOptions",
}


def is_diacritic(cp: int) -> bool:
    return (0x064B <= cp <= 0x065F) or cp == 0x0670


def is_tatweel(cp: int) -> bool:
    return cp == 0x0640


def read_ttf_cmap(ttf_path: Path) -> set[int]:
    data = ttf_path.read_bytes()
    num_tables = struct.unpack_from(">H", data, 4)[0]
    cmap_offset = None
    for i in range(num_tables):
        tag, _csum, offset, _length = struct.unpack_from(">4sIII", data, 12 + i * 16)
        if tag == b"cmap":
            cmap_offset = offset
            break
    if cmap_offset is None:
        return set()
    _ver, n_enc = struct.unpack_from(">HH", data, cmap_offset)
    selected = None
    for i in range(n_enc):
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
        return set()
    fmt, off = selected
    cps: set[int] = set()
    if fmt == 4:
        seg_count = struct.unpack_from(">H", data, off + 6)[0] // 2
        end_codes = struct.unpack_from(f">{seg_count}H", data, off + 14)
        start_codes = struct.unpack_from(f">{seg_count}H", data, off + 16 + seg_count * 2)
        id_deltas = struct.unpack_from(f">{seg_count}h", data, off + 16 + seg_count * 4)
        id_ro_pos = off + 16 + seg_count * 6
        id_ros = struct.unpack_from(f">{seg_count}H", data, id_ro_pos)
        for i in range(seg_count):
            s, e, d, ro = start_codes[i], end_codes[i], id_deltas[i], id_ros[i]
            if s == 0xFFFF:
                break
            for cp in range(s, e + 1):
                if ro == 0:
                    gid = (cp + d) & 0xFFFF
                else:
                    gid = struct.unpack_from(">H", data, id_ro_pos + i * 2 + ro + (cp - s) * 2)[0]
                    if gid != 0:
                        gid = (gid + d) & 0xFFFF
                if gid != 0:
                    cps.add(cp)
    elif fmt == 12:
        n_groups = struct.unpack_from(">I", data, off + 12)[0]
        for i in range(n_groups):
            s, e, _g = struct.unpack_from(">III", data, off + 16 + i * 12)
            for cp in range(s, min(e, 0xFFFF) + 1):
                cps.add(cp)
    return cps


def connects_left(cp: int) -> bool:
    if is_tatweel(cp):
        return True
    forms = ARABIC_FORMS.get(cp)
    return forms is not None and forms[2] is not None


def connects_right(cp: int) -> bool:
    if is_tatweel(cp):
        return True
    return cp in ARABIC_FORMS


def normalize_to_persian(text: str) -> str:
    """Replace Arabic letter/digit variants with standard Persian equivalents."""
    # Fix known Mojang fa_ir.json typo where آن was typed as اةن in gui.abuseReport.message.
    text = text.replace("\u0627\u0629\u0646", "\u0622\u0646")
    return text.translate(ARABIC_TO_PERSIAN)


def shield_form(cp: int, supported_cps: set[int]) -> int:
    """Map FExx + Persian FBxx presentation forms to U+FC00..U+FC94 when in TTF."""
    alias = ICU_SHIELD_MAP.get(cp)
    if alias is not None and alias in supported_cps:
        return alias
    return cp


def apply_rtl_base_marks(text: str) -> str:
    """Prepend RLM (U+200F) to any Persian line starting with English or %s placeholder
    so BiDi keeps RTL paragraph order while English words stay naturally LTR."""
    lines = text.split("\n")
    out_lines: list[str] = []
    for line in lines:
        if PERSIAN_LETTER_RE.search(line) and LEADING_ASCII_OR_PH_RE.match(line):
            out_lines.append(RLM + line)
        else:
            out_lines.append(line)
    return "\n".join(out_lines)


def shape_logical(text: str, supported_cps: set[int]) -> str:
    """Normalize to Persian, protect RTL base direction, and shape to U+FC00..U+FC94."""
    text = apply_rtl_base_marks(normalize_to_persian(text))
    n = len(text)
    out: list[str] = []
    i = 0

    def prev_base(idx: int) -> int | None:
        j = idx - 1
        while j >= 0 and is_diacritic(ord(text[j])):
            j -= 1
        return ord(text[j]) if j >= 0 else None

    def next_base(idx: int) -> tuple[int | None, int]:
        j = idx + 1
        while j < n and is_diacritic(ord(text[j])):
            j += 1
        return (ord(text[j]), j) if j < n else (None, j)

    while i < n:
        cp = ord(text[i])
        if cp not in ARABIC_FORMS:
            out.append(text[i])
            i += 1
            continue

        prev_cp = prev_base(i)
        join_prev = prev_cp is not None and connects_left(prev_cp)

        nxt_cp, nxt_idx = next_base(i)
        # Handle Lam + Alef ligatures cleanly (only when no diacritic sits between them).
        if cp == 0x0644 and nxt_idx == i + 1 and nxt_cp in LAM_ALEF:
            lig_iso, lig_fin = LAM_ALEF[nxt_cp]
            lig = lig_fin if join_prev else lig_iso
            if lig in supported_cps:
                out.append(chr(shield_form(lig, supported_cps)))
                i += 2
                continue

        forms = ARABIC_FORMS[cp]
        join_next = nxt_cp is not None and forms[2] is not None and connects_right(nxt_cp)

        if join_prev and join_next and forms[3] is not None:
            target = forms[3]
        elif join_prev:
            target = forms[1]
        elif join_next and forms[2] is not None:
            target = forms[2]
        else:
            target = forms[0]

        if target in supported_cps:
            out.append(chr(shield_form(target, supported_cps)))
        elif cp == 0x06C0 and 0xFEE9 in supported_cps:
            # Rare isolated ۀ (U+FBA4) is absent in Vazirmatn; use shielded ه.
            out.append(chr(shield_form(0xFEE9, supported_cps)))
        else:
            # Graceful fallback if a rare presentation form isn't in the TTF.
            out.append(chr(cp))
        i += 1

    return "".join(out)


def transform_lang(
    src_path: Path,
    dst_path: Path,
    ttf_path: Path,
    strip_button_ellipsis: bool = True,
) -> tuple[int, int]:
    supported_cps = read_ttf_cmap(ttf_path)
    data = json.loads(src_path.read_text(encoding="utf-8"))
    out: dict[str, str] = {}
    shaped_count = 0
    ellipsis_count = 0

    for k, v in data.items():
        if not isinstance(v, str):
            out[k] = v
            continue
        if k in ENGLISH_EDITBOX_DEFAULTS:
            out[k] = ENGLISH_EDITBOX_DEFAULTS[k]
            continue
        new_v = v
        if strip_button_ellipsis and k in STRIP_ELLIPSIS_KEYS:
            stripped = new_v.rstrip()
            if stripped.endswith("..."):
                new_v = stripped[:-3].rstrip()
                ellipsis_count += 1
            elif stripped.endswith("\u2026"):
                new_v = stripped[:-1].rstrip()
                ellipsis_count += 1
        shaped_v = shape_logical(new_v, supported_cps)
        if shaped_v != new_v:
            shaped_count += 1
        out[k] = shaped_v

    dst_path.parent.mkdir(parents=True, exist_ok=True)
    dst_path.write_text(
        json.dumps(out, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return shaped_count, ellipsis_count


def main() -> None:
    root = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(
        description="Pre-shape Minecraft fa_ir.json to bypass MC-188274 and clean button '...'."
    )
    parser.add_argument("--input", type=Path, required=True, help="Path to vanilla fa_ir.json.")
    parser.add_argument(
        "--output",
        type=Path,
        default=root / "assets" / "minecraft" / "lang" / "fa_ir.json",
        help="Destination fa_ir.json path inside the resource pack.",
    )
    parser.add_argument(
        "--ttf",
        type=Path,
        default=root / "assets" / "minecraft" / "font" / "smooth_persian.ttf",
        help="TTF file used to check presentation-form glyph support.",
    )
    parser.add_argument(
        "--keep-ellipsis",
        action="store_true",
        help="Keep trailing '...' on menu/options button labels.",
    )
    args = parser.parse_args()

    shaped, stripped = transform_lang(
        args.input.resolve(),
        args.output.resolve(),
        args.ttf.resolve(),
        strip_button_ellipsis=not args.keep_ellipsis,
    )
    print(f"Wrote {args.output.name}: shaped {shaped:,} strings, removed '...' from {stripped} buttons.")


if __name__ == "__main__":
    main()
