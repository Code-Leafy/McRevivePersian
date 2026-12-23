package ir.smoothpersian.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java 8 helper for shaping & visually reordering EditBox substrings while preserving
 * per-character styles (command syntax highlighting, colors, etc.) and joining context
 * across cursor splits (e.g. "دنی|ای" keeps medial/initial forms connected!).
 */
public final class StyledEditBoxShaper {

    public static final class VisualRun {
        public final int[] codePoints;
        public final int[] sourceIndices;

        VisualRun(int[] codePoints, int[] sourceIndices) {
            this.codePoints = codePoints;
            this.sourceIndices = sourceIndices;
        }
    }

    private static final class StyledChar {
        final int cp;
        final int srcIdx;
        int cls;

        StyledChar(int cp, int srcIdx, int cls) {
            this.cp = cp;
            this.srcIdx = srcIdx;
            this.cls = cls;
        }
    }

    private StyledEditBoxShaper() {}

    /**
     * Shapes a slice [offset, offset + text.length()) of fullValue (using neighbor context
     * from fullValue when available) and returns visually ordered codepoints mapped back to
     * their original indices in `text`. Returns null if no Persian/Arabic chars are present.
     */
    public static VisualRun shapeVisualSlice(String text, String fullValue, int offset) {
        if (text == null || text.isEmpty() || !PersianShaper.containsArabicScriptOrShielded(text)) {
            return null;
        }

        boolean useContext = fullValue != null && offset >= 0 && offset + text.length() <= fullValue.length()
            && fullValue.regionMatches(offset, text, 0, text.length());
        String target = useContext ? fullValue : text;
        int start = useContext ? offset : 0;
        int end = start + text.length();

        // Shape the FULL target string first so joining across cursor splits stays 100% accurate,
        // while tracking which logical index in `target` produced each shaped character.
        List<StyledChar> sliceChars = new ArrayList<StyledChar>(text.length());
        int n = target.length();
        String norm = PersianShaper.normalizeToPersian(target);
        for (int i = 0; i < n; ) {
            char ch = norm.charAt(i);
            if (i >= start && i < end) {
                int shapedCp = shapeSingleCharAt(norm, i);
                if (shapedCp == -1) {
                    // Consumed second char of Lam-Alef ligature inside this slice.
                    i++;
                    continue;
                }
                if (shapedCp >= 0x100000) {
                    // Encoded Lam-Alef ligature emitted here (advance handled on next char).
                    int lig = shapedCp & 0xFFFF;
                    sliceChars.add(new StyledChar(lig, i - start, classify(lig)));
                    if (i + 1 < end) {
                        i += 2;
                        continue;
                    }
                    i++;
                    continue;
                }
                sliceChars.add(new StyledChar(shapedCp, i - start, classify(shapedCp)));
            }
            i++;
        }

        if (sliceChars.isEmpty()) return null;

        boolean hasRtl = false;
        for (StyledChar sc : sliceChars) {
            if (sc.cls == 1) {
                hasRtl = true;
                break;
            }
        }
        if (!hasRtl) return null;

        // Resolve neutrals between strong LTR runs to LTR; otherwise RTL (default paragraph RTL).
        int m = sliceChars.size();
        for (int i = 0; i < m; i++) {
            if (sliceChars.get(i).cls != 0) continue;
            int prev = 1;
            for (int j = i - 1; j >= 0; j--) {
                int c = sliceChars.get(j).cls;
                if (c != 0) { prev = (c == 3 ? 2 : c); break; }
            }
            int next = 1;
            for (int j = i + 1; j < m; j++) {
                int c = sliceChars.get(j).cls;
                if (c != 0) { next = (c == 3 ? 2 : c); break; }
            }
            sliceChars.get(i).cls = (prev == 2 && next == 2) ? 2 : 1;
        }
        for (StyledChar sc : sliceChars) {
            if (sc.cls == 3) sc.cls = 2; // keep digits LTR inside themselves
        }

        // Split into contiguous direction runs and reverse RTL run order + chars inside RTL runs.
        List<List<StyledChar>> runs = new ArrayList<List<StyledChar>>();
        int idx = 0;
        while (idx < m) {
            int cls = sliceChars.get(idx).cls;
            List<StyledChar> run = new ArrayList<StyledChar>();
            while (idx < m && sliceChars.get(idx).cls == cls) {
                run.add(sliceChars.get(idx));
                idx++;
            }
            runs.add(run);
        }

        int[] cps = new int[m];
        int[] srcIdx = new int[m];
        int out = 0;
        for (int r = runs.size() - 1; r >= 0; r--) {
            List<StyledChar> run = runs.get(r);
            if (run.get(0).cls == 1) {
                for (int k = run.size() - 1; k >= 0; k--) {
                    StyledChar sc = run.get(k);
                    cps[out] = mirror(sc.cp);
                    srcIdx[out] = sc.srcIdx;
                    out++;
                }
            } else {
                for (int k = 0; k < run.size(); k++) {
                    StyledChar sc = run.get(k);
                    cps[out] = sc.cp;
                    srcIdx[out] = sc.srcIdx;
                    out++;
                }
            }
        }
        return new VisualRun(cps, srcIdx);
    }

    /**
     * Shapes one char inside an already-normalized string using neighbor context.
     * Note: returns (0x100000 | ligCp) for Lam in Lam-Alef ligatures.
     */
    private static int shapeSingleCharAt(String norm, int i) {
        char ch = norm.charAt(i);
        // Handle Lam + Alef ligature check (prev char was Lam).
        if (i > 0 && norm.charAt(i - 1) == '\u0644' && isAlefVariant(ch)) {
            return -1;
        }
        if (ch == '\u0644' && i + 1 < norm.length() && isAlefVariant(norm.charAt(i + 1))) {
            String shaped = PersianShaper.shapeForClientMixin(
                (i > 0 ? String.valueOf(norm.charAt(i - 1)) : "") + ch + norm.charAt(i + 1)
            );
            // Extract ligature char at end of shaped output.
            return 0x100000 | shaped.charAt(shaped.length() - 1);
        }
        if (!PersianShaper.isRawUnshapedLetter(ch)) {
            return ch;
        }
        // Pass minimal 3-char context window to PersianShaper so rules stay 100% single-source!
        int lo = i - 1;
        while (lo >= 0 && PersianShaper.isDiacritic(norm.charAt(lo))) lo--;
        int hi = i + 1;
        while (hi < norm.length() && PersianShaper.isDiacritic(norm.charAt(hi))) hi++;
        StringBuilder win = new StringBuilder();
        int targetPos = 0;
        if (lo >= 0) {
            win.append(norm.charAt(lo));
            targetPos = 1;
        }
        win.append(ch);
        if (hi < norm.length()) {
            win.append(norm.charAt(hi));
        }
        // Wait: if lo was Lam and ch is Alef variant, already caught above; if ch is Lam,
        // passing hi guarantees right shaping.
        String s = PersianShaper.shapeForClientMixin(win.toString());
        // If lo+ch formed a Lam-Alef ligature, handle cleanly.
        if (targetPos < s.length()) {
            return s.charAt(targetPos);
        }
        return ch;
    }

    private static boolean isAlefVariant(char c) {
        return c == '\u0622' || c == '\u0623' || c == '\u0625' || c == '\u0627';
    }

    private static int classify(int cp) {
        if (PersianShaper.isPersianOrArabicLetter((char) cp)
            || cp == '\u060C' || cp == '\u061B' || cp == '\u061F' || cp == '\u0640') {
            return 1; // RTL
        }
        if ((cp >= 'A' && cp <= 'Z') || (cp >= 'a' && cp <= 'z')) {
            return 2; // LTR
        }
        if ((cp >= '0' && cp <= '9') || (cp >= '\u06F0' && cp <= '\u06F9') || (cp >= '\u0660' && cp <= '\u0669')) {
            return 3; // Number
        }
        return 0; // Neutral
    }

    private static int mirror(int cp) {
        switch (cp) {
            case '(': return ')';
            case ')': return '(';
            case '[': return ']';
            case ']': return '[';
            case '{': return '}';
            case '}': return '{';
            case '<': return '>';
            case '>': return '<';
            case '\u00AB': return '\u00BB';
            case '\u00BB': return '\u00AB';
            default: return cp;
        }
    }
}
