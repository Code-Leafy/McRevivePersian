package ir.smoothpersian.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight pure-Java 8 BiDi visual reorderer for LEGACY Minecraft clients (< 1.16.2)
 * that do not perform client-side RTL reordering on chat, GUIs, scoreboards, or titles.
 *
 * - Preserves §x color/format state cleanly across reversed RTL character runs.
 * - Handles RTL Persian sentences, embedded LTR English words, numbers, and mirrored brackets.
 */
public final class MiniBidi {

    private static final int CLS_R = 1;
    private static final int CLS_L = 2;
    private static final int CLS_EN = 3;
    private static final int CLS_N = 0;

    private MiniBidi() {}

    public static String reorderVisual(String text) {
        if (text == null || text.isEmpty()) return text;
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            out.append(reorderLine(lines[i]));
        }
        return out.toString();
    }

    private static final class Token {
        final char ch;
        final String style; // effective §x formatting prefix for this char
        int cls;
        Token(char ch, String style, int cls) {
            this.ch = ch;
            this.style = style;
            this.cls = cls;
        }
    }

    private static String applyCode(String current, char code) {
        char lc = Character.toLowerCase(code);
        if (lc == 'r') {
            return "\u00A7r";
        }
        // Color codes (0-9, a-f) reset active modifiers in Minecraft.
        if ((lc >= '0' && lc <= '9') || (lc >= 'a' && lc <= 'f')) {
            return "\u00A7" + lc;
        }
        // Modifier codes (k, l, m, n, o) accumulate on top of current style.
        String mod = "\u00A7" + lc;
        return current.contains(mod) ? current : current + mod;
    }

    private static String reorderLine(String line) {
        if (line.isEmpty() || !PersianShaper.containsArabicScriptOrShielded(line)) {
            return line;
        }

        List<Token> tokens = new ArrayList<Token>();
        String curStyle = "";
        int n = line.length();
        for (int i = 0; i < n; ) {
            char c = line.charAt(i);
            if (c == '\u00A7' && i + 1 < n) {
                curStyle = applyCode(curStyle, line.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '\u200E' || c == '\u200F') {
                i++;
                continue;
            }
            tokens.add(new Token(c, curStyle, classify(c)));
            i++;
        }
        if (tokens.isEmpty()) return line;

        boolean hasRtl = false;
        for (Token t : tokens) {
            if (t.cls == CLS_R) {
                hasRtl = true;
                break;
            }
        }
        if (!hasRtl) return line;

        int m = tokens.size();
        for (int i = 0; i < m; i++) {
            if (tokens.get(i).cls != CLS_N) continue;
            int prev = CLS_R;
            for (int j = i - 1; j >= 0; j--) {
                int c = tokens.get(j).cls;
                if (c != CLS_N) { prev = (c == CLS_EN ? CLS_L : c); break; }
            }
            int next = CLS_R;
            for (int j = i + 1; j < m; j++) {
                int c = tokens.get(j).cls;
                if (c != CLS_N) { next = (c == CLS_EN ? CLS_L : c); break; }
            }
            tokens.get(i).cls = (prev == CLS_L && next == CLS_L) ? CLS_L : CLS_R;
        }
        for (Token t : tokens) {
            if (t.cls == CLS_EN) t.cls = CLS_L;
        }

        List<List<Token>> runs = new ArrayList<List<Token>>();
        int idx = 0;
        while (idx < m) {
            int cls = tokens.get(idx).cls;
            List<Token> run = new ArrayList<Token>();
            while (idx < m && tokens.get(idx).cls == cls) {
                run.add(tokens.get(idx));
                idx++;
            }
            runs.add(run);
        }

        StringBuilder sb = new StringBuilder(line.length() + 8);
        String emittedStyle = "";
        for (int r = runs.size() - 1; r >= 0; r--) {
            List<Token> run = runs.get(r);
            if (run.get(0).cls == CLS_R) {
                for (int k = run.size() - 1; k >= 0; k--) {
                    Token t = run.get(k);
                    if (!t.style.equals(emittedStyle)) {
                        sb.append(t.style.isEmpty() ? "\u00A7r" : t.style);
                        emittedStyle = t.style;
                    }
                    sb.append(mirrorChar(t.ch));
                }
            } else {
                for (int k = 0; k < run.size(); k++) {
                    Token t = run.get(k);
                    if (!t.style.equals(emittedStyle)) {
                        sb.append(t.style.isEmpty() ? "\u00A7r" : t.style);
                        emittedStyle = t.style;
                    }
                    sb.append(t.ch);
                }
            }
        }
        return sb.toString();
    }

    private static int classify(char c) {
        if (PersianShaper.isPersianOrArabicLetter(c) || c == '\u060C' || c == '\u061B' || c == '\u061F' || c == '\u0640') {
            return CLS_R;
        }
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
            return CLS_L;
        }
        if ((c >= '0' && c <= '9') || (c >= '\u06F0' && c <= '\u06F9') || (c >= '\u0660' && c <= '\u0669')) {
            return CLS_EN;
        }
        return CLS_N;
    }

    private static char mirrorChar(char c) {
        switch (c) {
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
            default: return c;
        }
    }
}
