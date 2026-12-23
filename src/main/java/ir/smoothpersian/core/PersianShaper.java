package ir.smoothpersian.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java 8 Persian/Arabic shaper synced 1:1 with SmoothPersianFont_MC/fix_fa_ir_lang.py
 * and patch_ttf_joining.py.
 *
 * - Normalizes Arabic variants (ي/ى -> ی, ك -> ک, ة -> ه, ٠-٩ -> ۰-۹, اةن -> آن).
 * - Shapes all Arabic + Persian letters (پ چ ژ ک گ ۀ ی) + Lam-Alef ligatures.
 * - Optional ICU4J shield maps ALL FExx + Persian FBxx -> U+FC00..U+FC94 (Bidi=AL),
 *   making pre-shaped text 100% immune to MC-188274 & ICU4J 73+ on vanilla clients
 *   when SmoothPersianFont.zip is loaded.
 * - Prepends invisible RLM (U+200F) on Persian lines starting with ASCII or %s placeholders.
 * - Idempotent: characters already inside U+FC00..U+FC94 are left untouched.
 */
public final class PersianShaper {

    public static final char LRM = '\u200E';
    public static final char RLM = '\u200F';
    public static final String BOLD_FONT_ID = "minecraft:persian_bold";

    private static final Map<Integer, int[]> ARABIC_FORMS;
    private static final Map<Integer, int[]> LAM_ALEF;
    private static final Map<Integer, Integer> ARABIC_TO_PERSIAN;
    private static final Map<Integer, Integer> ICU_SHIELD_MAP;
    private static final Set<Integer> ALL_PERSIAN_ARABIC;
    // Reverse map U+FC00..U+FC94 -> base logical Persian/Arabic codepoint (for Bedrock/Geyser safety).
    private static final Map<Integer, Integer> UNSHIELD_TO_BASE;

    static {
        Map<Integer, int[]> f = new HashMap<Integer, int[]>();
        // {isolated, final, initial, medial} (-1 = absent)
        f.put(0x0621, new int[]{0xFE80, 0xFE80, -1, -1});          // ء
        f.put(0x0622, new int[]{0xFE81, 0xFE82, -1, -1});          // آ
        f.put(0x0623, new int[]{0xFE83, 0xFE84, -1, -1});          // أ
        f.put(0x0624, new int[]{0xFE85, 0xFE86, -1, -1});          // ؤ
        f.put(0x0625, new int[]{0xFE87, 0xFE88, -1, -1});          // إ
        f.put(0x0626, new int[]{0xFE89, 0xFE8A, 0xFE8B, 0xFE8C});  // ئ
        f.put(0x0627, new int[]{0xFE8D, 0xFE8E, -1, -1});          // ا
        f.put(0x0628, new int[]{0xFE8F, 0xFE90, 0xFE91, 0xFE92});  // ب
        f.put(0x0629, new int[]{0xFE93, 0xFE94, -1, -1});          // ة
        f.put(0x062A, new int[]{0xFE95, 0xFE96, 0xFE97, 0xFE98});  // ت
        f.put(0x062B, new int[]{0xFE99, 0xFE9A, 0xFE9B, 0xFE9C});  // ث
        f.put(0x062C, new int[]{0xFE9D, 0xFE9E, 0xFE9F, 0xFEA0});  // ج
        f.put(0x062D, new int[]{0xFEA1, 0xFEA2, 0xFEA3, 0xFEA4});  // ح
        f.put(0x062E, new int[]{0xFEA5, 0xFEA6, 0xFEA7, 0xFEA8});  // خ
        f.put(0x062F, new int[]{0xFEA9, 0xFEAA, -1, -1});          // د
        f.put(0x0630, new int[]{0xFEAB, 0xFEAC, -1, -1});          // ذ
        f.put(0x0631, new int[]{0xFEAD, 0xFEAE, -1, -1});          // ر
        f.put(0x0632, new int[]{0xFEAF, 0xFEB0, -1, -1});          // ز
        f.put(0x0633, new int[]{0xFEB1, 0xFEB2, 0xFEB3, 0xFEB4});  // س
        f.put(0x0634, new int[]{0xFEB5, 0xFEB6, 0xFEB7, 0xFEB8});  // ش
        f.put(0x0635, new int[]{0xFEB9, 0xFEBA, 0xFEBB, 0xFEBC});  // ص
        f.put(0x0636, new int[]{0xFEBD, 0xFEBE, 0xFEBF, 0xFEC0});  // ض
        f.put(0x0637, new int[]{0xFEC1, 0xFEC2, 0xFEC3, 0xFEC4});  // ط
        f.put(0x0638, new int[]{0xFEC5, 0xFEC6, 0xFEC7, 0xFEC8});  // ظ
        f.put(0x0639, new int[]{0xFEC9, 0xFECA, 0xFECB, 0xFECC});  // ع
        f.put(0x063A, new int[]{0xFECD, 0xFECE, 0xFECF, 0xFED0});  // غ
        f.put(0x0641, new int[]{0xFED1, 0xFED2, 0xFED3, 0xFED4});  // ف
        f.put(0x0642, new int[]{0xFED5, 0xFED6, 0xFED7, 0xFED8});  // ق
        f.put(0x0643, new int[]{0xFED9, 0xFEDA, 0xFEDB, 0xFEDC});  // ك
        f.put(0x0644, new int[]{0xFEDD, 0xFEDE, 0xFEDF, 0xFEE0});  // ل
        f.put(0x0645, new int[]{0xFEE1, 0xFEE2, 0xFEE3, 0xFEE4});  // م
        f.put(0x0646, new int[]{0xFEE5, 0xFEE6, 0xFEE7, 0xFEE8});  // ن
        f.put(0x0647, new int[]{0xFEE9, 0xFEEA, 0xFEEB, 0xFEEC});  // ه
        f.put(0x0648, new int[]{0xFEED, 0xFEEE, -1, -1});          // و
        f.put(0x0649, new int[]{0xFEEF, 0xFEF0, -1, -1});          // ى
        f.put(0x064A, new int[]{0xFEF1, 0xFEF2, 0xFEF3, 0xFEF4});  // ي
        f.put(0x067E, new int[]{0xFB56, 0xFB57, 0xFB58, 0xFB59});  // پ
        f.put(0x0686, new int[]{0xFB7A, 0xFB7B, 0xFB7C, 0xFB7D});  // چ
        f.put(0x0698, new int[]{0xFB8A, 0xFB8B, -1, -1});          // ژ
        f.put(0x06A9, new int[]{0xFB8E, 0xFB8F, 0xFB90, 0xFB91});  // ک
        f.put(0x06AF, new int[]{0xFB92, 0xFB93, 0xFB94, 0xFB95});  // گ
        f.put(0x06C0, new int[]{0xFBA4, 0xFBA5, -1, -1});          // ۀ
        f.put(0x06CC, new int[]{0xFBFC, 0xFBFD, 0xFBFE, 0xFBFF});  // ی
        ARABIC_FORMS = Collections.unmodifiableMap(f);

        Map<Integer, int[]> la = new HashMap<Integer, int[]>();
        la.put(0x0622, new int[]{0xFEF5, 0xFEF6}); // لآ
        la.put(0x0623, new int[]{0xFEF7, 0xFEF8}); // لأ
        la.put(0x0625, new int[]{0xFEF9, 0xFEFA}); // لإ
        la.put(0x0627, new int[]{0xFEFB, 0xFEFC}); // لا
        LAM_ALEF = Collections.unmodifiableMap(la);

        Map<Integer, Integer> norm = new HashMap<Integer, Integer>();
        norm.put(0x064A, 0x06CC); // ي -> ی
        norm.put(0x0649, 0x06CC); // ى -> ی
        norm.put(0x0643, 0x06A9); // ك -> ک
        norm.put(0x0629, 0x0647); // ة -> ه
        for (int i = 0; i <= 9; i++) {
            norm.put(0x0660 + i, 0x06F0 + i); // ٠-٩ -> ۰-۹
        }
        ARABIC_TO_PERSIAN = Collections.unmodifiableMap(norm);

        Map<Integer, Integer> sh = new HashMap<Integer, Integer>();
        for (int cp = 0xFE80; cp <= 0xFEFC; cp++) {
            sh.put(cp, 0xFC00 + (cp - 0xFE80));
        }
        sh.put(0xFB56, 0xFC7D); sh.put(0xFB57, 0xFC7E); sh.put(0xFB58, 0xFC7F); sh.put(0xFB59, 0xFC80);
        sh.put(0xFB7A, 0xFC81); sh.put(0xFB7B, 0xFC82); sh.put(0xFB7C, 0xFC83); sh.put(0xFB7D, 0xFC84);
        sh.put(0xFB8A, 0xFC85); sh.put(0xFB8B, 0xFC86);
        sh.put(0xFB8E, 0xFC87); sh.put(0xFB8F, 0xFC88); sh.put(0xFB90, 0xFC89); sh.put(0xFB91, 0xFC8A);
        sh.put(0xFB92, 0xFC8B); sh.put(0xFB93, 0xFC8C); sh.put(0xFB94, 0xFC8D); sh.put(0xFB95, 0xFC8E);
        sh.put(0xFBA4, 0xFC8F); sh.put(0xFBA5, 0xFC90);
        sh.put(0xFBFC, 0xFC91); sh.put(0xFBFD, 0xFC92); sh.put(0xFBFE, 0xFC93); sh.put(0xFBFF, 0xFC94);
        ICU_SHIELD_MAP = Collections.unmodifiableMap(sh);

        Set<Integer> all = new HashSet<Integer>(f.keySet());
        ALL_PERSIAN_ARABIC = Collections.unmodifiableSet(all);

        Map<Integer, Integer> unsh = new HashMap<Integer, Integer>();
        for (Map.Entry<Integer, int[]> e : f.entrySet()) {
            int baseCp = e.getKey();
            int[] forms = e.getValue();
            for (int pf : forms) {
                if (pf != -1 && sh.containsKey(pf)) {
                    unsh.put(sh.get(pf), baseCp);
                }
            }
        }
        UNSHIELD_TO_BASE = Collections.unmodifiableMap(unsh);
    }

    /** Convert U+FC00..U+FC94 shielded glyphs back to standard Persian/Arabic letters (for Bedrock/Geyser). */
    public static String unshieldToPersian(String text) {
        if (text == null || text.isEmpty()) return text;
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int cp = c;
            if (cp == 0xFC75 || cp == 0xFC76) { sb.append("\u0644\u0622"); continue; } // لآ
            if (cp == 0xFC77 || cp == 0xFC78) { sb.append("\u0644\u0623"); continue; } // لأ
            if (cp == 0xFC79 || cp == 0xFC7A) { sb.append("\u0644\u0625"); continue; } // لإ
            if (cp == 0xFC7B || cp == 0xFC7C) { sb.append("\u0644\u0627"); continue; } // لا
            Integer base = UNSHIELD_TO_BASE.get(cp);
            sb.append(base != null ? (char) base.intValue() : c);
        }
        return normalizeToPersian(sb.toString());
    }

    private PersianShaper() {}

    public static boolean isDiacritic(int cp) {
        return (cp >= 0x064B && cp <= 0x065F) || cp == 0x0670;
    }

    public static boolean isTatweel(int cp) {
        return cp == 0x0640;
    }

    public static boolean isPersianOrArabicLetter(char ch) {
        int cp = ch;
        return ALL_PERSIAN_ARABIC.contains(cp)
            || (cp >= 0xFB56 && cp <= 0xFBFF)
            || (cp >= 0xFE80 && cp <= 0xFEFC)
            || (cp >= 0xFC00 && cp <= 0xFC94);
    }

    public static boolean isRawUnshapedLetter(char ch) {
        return ALL_PERSIAN_ARABIC.contains((int) ch);
    }

    public static boolean containsPersianOrArabic(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            if (isPersianOrArabicLetter(text.charAt(i))) return true;
        }
        return false;
    }

    public static boolean containsRawPersianOrArabic(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (ALL_PERSIAN_ARABIC.contains((int) c) || (c >= 0x0660 && c <= 0x0669)) {
                return true;
            }
        }
        return false;
    }

    public static boolean containsArabicScriptOrShielded(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isPersianOrArabicLetter(c) || (c >= 0x06F0 && c <= 0x06F9) || (c >= 0x0660 && c <= 0x0669)) {
                return true;
            }
        }
        return false;
    }

    /** Normalize Arabic ي/ى/ك/ة/٠-٩ variants to standard Persian ی/ک/ه/۰-۹. */
    public static String normalizeToPersian(String text) {
        if (text == null || text.isEmpty()) return text;
        String fixed = text.replace("\u0627\u0629\u0646", "\u0622\u0646"); // اةن -> آن
        StringBuilder sb = new StringBuilder(fixed.length());
        for (int i = 0; i < fixed.length(); i++) {
            char c = fixed.charAt(i);
            Integer rep = ARABIC_TO_PERSIAN.get((int) c);
            sb.append(rep != null ? (char) rep.intValue() : c);
        }
        return sb.toString();
    }

    /** Shield an already-shaped FExx/FBxx codepoint into U+FC00..U+FC94. */
    public static int shield(int cp) {
        // Isolated ۀ (U+FBA4) is absent in Vazirmatn; fallback to shielded ه (U+FEE9 -> U+FC69).
        if (cp == 0xFBA4) return ICU_SHIELD_MAP.get(0xFEE9);
        Integer alias = ICU_SHIELD_MAP.get(cp);
        return alias != null ? alias : cp;
    }

    private static boolean connectsLeft(int cp) {
        if (isTatweel(cp)) return true;
        int[] forms = ARABIC_FORMS.get(cp);
        return forms != null && forms[2] != -1;
    }

    private static boolean connectsRight(int cp) {
        if (isTatweel(cp)) return true;
        return ARABIC_FORMS.containsKey(cp);
    }

    /**
     * Shape logical Persian/Arabic text into presentation forms.
     *
     * @param text          input string (safe if already shaped or pure English)
     * @param useShield     true -> output U+FC00..U+FC94 (for vanilla clients w/ SmoothPersianFont.zip)
     *                      false -> output standard U+FE80..U+FEFC + U+FB56..U+FBFF (standalone / client Mixin / legacy <1.16.2)
     * @param addRlm        true -> prepend U+200F to Persian lines starting with ASCII letters or %s placeholders
     * @param visualReorder true -> apply visual BiDi reorder (ONLY for legacy <1.16.2 clients)
     */
    public static String shape(String text, boolean useShield, boolean addRlm, boolean visualReorder) {
        if (text == null || text.isEmpty()) return text;
        if (!containsPersianOrArabic(text) && !containsRawPersianOrArabic(text)) {
            return text;
        }

        String norm = normalizeToPersian(text);
        if (addRlm && !visualReorder) {
            norm = applyRtlBaseMarks(norm);
        }

        int n = norm.length();
        StringBuilder out = new StringBuilder(n);
        int i = 0;
        while (i < n) {
            char ch = norm.charAt(i);
            // Skip Minecraft legacy formatting codes (§x) without breaking joining neighbors!
            if (ch == '\u00A7' && i + 1 < n) {
                out.append(ch).append(norm.charAt(i + 1));
                i += 2;
                continue;
            }
            int cp = ch;
            // Already shielded U+FC00..U+FC94: pass through untouched (idempotent).
            if (cp >= 0xFC00 && cp <= 0xFC94) {
                out.append(ch);
                i++;
                continue;
            }
            // Already shaped FExx/FBxx: optionally upgrade to shield when pack is active.
            if (useShield && ICU_SHIELD_MAP.containsKey(cp)) {
                out.append((char) shield(cp));
                i++;
                continue;
            }
            int[] forms = ARABIC_FORMS.get(cp);
            if (forms == null) {
                out.append(ch);
                i++;
                continue;
            }

            int prevCp = findPrevBase(norm, i);
            boolean joinPrev = prevCp != -1 && connectsLeft(prevCp);

            int[] nextInfo = findNextBase(norm, i);
            int nextCp = nextInfo[0];
            int nextIdx = nextInfo[1];

            // Handle Lam + Alef ligatures (only when adjacent with no diacritic/format code between)
            if (cp == 0x0644 && nextIdx == i + 1 && LAM_ALEF.containsKey(nextCp)) {
                int[] lig = LAM_ALEF.get(nextCp);
                int target = joinPrev ? lig[1] : lig[0];
                out.append((char) (useShield ? shield(target) : target));
                i += 2;
                continue;
            }

            boolean joinNext = nextCp != -1 && forms[2] != -1 && connectsRight(nextCp);
            int target;
            if (joinPrev && joinNext && forms[3] != -1) {
                target = forms[3];
            } else if (joinPrev) {
                target = forms[1];
            } else if (joinNext && forms[2] != -1) {
                target = forms[2];
            } else {
                target = forms[0];
            }

            if (target == 0xFBA4) {
                // Vazirmatn omits U+FBA4 (isolated ۀ); fallback to ه (U+FEE9).
                target = 0xFEE9;
            }
            out.append((char) (useShield ? shield(target) : target));
            i++;
        }

        String shaped = out.toString();
        return visualReorder ? MiniBidi.reorderVisual(shaped) : shaped;
    }

    /** Convenience method for 1.16.2+ client Mixin (ICU4J is bypassed, so standard FE/FB works everywhere). */
    public static String shapeForClientMixin(String text) {
        return shape(text, false, false, false);
    }

    /** Convenience method for servers pushing SmoothPersianFont.zip (shields against ICU4J 73+). */
    public static String shapeForShieldedPack(String text) {
        return shape(text, true, true, false);
    }

    /** Convenience method for legacy <1.16.2 clients (visual BiDi reorder + standard FE/FB for unicode_page_*.png). */
    public static String shapeForLegacyClient(String text) {
        return shape(text, false, false, true);
    }

    private static int findPrevBase(String s, int idx) {
        int j = idx - 1;
        while (j >= 0) {
            char c = s.charAt(j);
            if (j > 0 && s.charAt(j - 1) == '\u00A7') {
                j -= 2;
                continue;
            }
            if (isDiacritic(c)) {
                j--;
                continue;
            }
            return c;
        }
        return -1;
    }

    private static int[] findNextBase(String s, int idx) {
        int n = s.length();
        int j = idx + 1;
        while (j < n) {
            char c = s.charAt(j);
            if (c == '\u00A7' && j + 1 < n) {
                j += 2;
                continue;
            }
            if (isDiacritic(c)) {
                j++;
                continue;
            }
            return new int[]{c, j};
        }
        return new int[]{-1, j};
    }

    private static String applyRtlBaseMarks(String text) {
        String[] lines = text.split("\n", -1);
        StringBuilder sb = new StringBuilder(text.length() + lines.length);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            String line = lines[i];
            if (isLtrPrefixChatLine(line)) {
                // Anchor username/prefix on the LEFT like English mode while Persian after ':' stays RTL.
                if (line.indexOf(LRM) != 0) {
                    sb.append(LRM).append(line);
                } else {
                    sb.append(line);
                }
            } else if (line.indexOf(RLM) == -1 && containsRawPersianOrArabic(line) && startsWithAsciiOrPlaceholder(line)) {
                sb.append(RLM).append(line);
            } else {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    /**
     * Detects chat-style lines whose prefix is an ASCII rank/username followed by ':', '»', '›', '>', or '|'
     * before Persian/Arabic message content (e.g. "✦ P MMBidyuau: سلام", "[VIP] Ali » سلام", "<Reza> سلام"),
     * even if a server prepended RLM (U+200F) or a non-letter icon badge.
     */
    public static boolean isLtrPrefixChatLine(String line) {
        if (line == null || line.isEmpty() || !containsArabicScriptOrShielded(line)) {
            return false;
        }
        int n = line.length();
        int i = 0;
        boolean sawAsciiWord = false;
        int sepIdx = -1;
        int limit = Math.min(n, 48);

        while (i < limit) {
            char c = line.charAt(i);
            if (c == '\u00A7' && i + 1 < n) {
                i += 2;
                continue;
            }
            // Skip translation format templates like "%s: خاموش" or "NBT: %s تگ".
            if (c == '%' && i + 1 < n) {
                int j = i + 1;
                while (j < n && Character.isDigit(line.charAt(j))) j++;
                if (j < n && line.charAt(j) == '$') j++;
                if (j < n && "sdifx".indexOf(line.charAt(j)) >= 0) {
                    return false;
                }
            }
            // If a Persian/Arabic letter appears BEFORE the separator, this is normal RTL prose, not username:msg.
            if (isPersianOrArabicLetter(c)) {
                return false;
            }
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                sawAsciiWord = true;
                i++;
                continue;
            }
            // Chat separators: ':', '»', '›', '>' (after at least one ASCII username/rank token)
            if (sawAsciiWord && (c == ':' || c == '\u00BB' || c == '\u203A' || c == '>')) {
                sepIdx = i;
                break;
            }
            i++;
        }
        if (sepIdx == -1 || sepIdx + 1 >= n) {
            return false;
        }
        // Skip format templates whose text after ':' contains "%s"/"%d" (e.g. "NBT: %s تگ").
        String after = line.substring(sepIdx + 1);
        if (after.contains("%s") || after.contains("%d") || after.contains("$s")) {
            return false;
        }
        // Require Persian/Arabic text AFTER the separator (so pure English "Tip: hi" is untouched).
        return containsArabicScriptOrShielded(after);
    }

    private static boolean startsWithAsciiOrPlaceholder(String line) {
        int i = 0;
        int n = line.length();
        while (i < n) {
            char c = line.charAt(i);
            if (c == '\u00A7' && i + 1 < n) {
                i += 2;
                continue;
            }
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                return true;
            }
            if (c == '%') {
                int j = i + 1;
                while (j < n && Character.isDigit(line.charAt(j))) j++;
                if (j < n && line.charAt(j) == '$') j++;
                if (j < n && "sdifx".indexOf(line.charAt(j)) >= 0) return true;
            }
            return false;
        }
        return false;
    }
}
