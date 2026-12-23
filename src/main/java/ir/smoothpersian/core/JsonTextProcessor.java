package ir.smoothpersian.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.Map;

/**
 * Recursive Minecraft chat component JSON transformer.
 *
 * - Shapes Persian/Arabic inside "text", "extra", "with", and hover text ("contents"/"value").
 * - Leaves "keybind", "selector", "score", "nbt", "translate" keys, and clickEvent values untouched.
 * - When useBoldFont=true (SmoothPersianFont.zip v9 loaded), rewrites bold Persian segments to
 *   bold=false + font="minecraft:persian_bold" (real vector Vazirmatn-Black, zero double-stamp!),
 *   while keeping English/ASCII segments bold=true on their original font.
 */
public final class JsonTextProcessor {

    private JsonTextProcessor() {}

    /**
     * Safe mode for vanilla 1.16.2+ clients WITHOUT SmoothPersianFont.zip loaded:
     * normalizes Arabic ي/ك/ى/ة/٠-٩ -> Persian ی/ک/ه/۰-۹ and anchors "username: persian"
     * chat lines on the LEFT with LRM (U+200E), without emitting U+FC00..U+FC94 or custom fonts.
     */
    public static String normalizeAndAnchorLtr(String json) {
        if (json == null || json.isEmpty()) return json;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!needsProcessing(parsed)) {
                return json;
            }
            JsonElement out = normalizeElement(parsed);
            if (out.isJsonObject()) {
                String flat = flattenPlain(out);
                if (PersianShaper.isLtrPrefixChatLine(flat) && !flat.startsWith(String.valueOf(PersianShaper.LRM))) {
                    JsonObject root = new JsonObject();
                    root.addProperty("text", String.valueOf(PersianShaper.LRM));
                    JsonArray extra = new JsonArray();
                    extra.add(out);
                    root.add("extra", extra);
                    return root.toString();
                }
            }
            return out.toString();
        } catch (Throwable ignored) {
            return PersianShaper.normalizeToPersian(json);
        }
    }

    private static JsonElement normalizeElement(JsonElement el) {
        if (el == null || el.isJsonNull()) return el;
        if (el.isJsonPrimitive()) {
            JsonPrimitive p = el.getAsJsonPrimitive();
            if (!p.isString()) return el;
            String raw = p.getAsString();
            String norm = PersianShaper.normalizeToPersian(raw);
            return norm.equals(raw) ? el : new JsonPrimitive(norm);
        }
        if (el.isJsonArray()) {
            JsonArray arr = new JsonArray();
            for (JsonElement child : el.getAsJsonArray()) arr.add(normalizeElement(child));
            return arr;
        }
        if (el.isJsonObject()) {
            JsonObject copy = new JsonObject();
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                String k = e.getKey();
                JsonElement v = e.getValue();
                if ("text".equals(k) || "extra".equals(k) || "with".equals(k)
                    || "contents".equals(k) || "value".equals(k)) {
                    if (("value".equals(k) || "name".equals(k)) && !el.getAsJsonObject().has("action")) {
                        copy.add(k, v);
                    } else {
                        copy.add(k, normalizeElement(v));
                    }
                } else if (("hoverEvent".equals(k) || "hover_event".equals(k)) && v.isJsonObject()) {
                    JsonObject hv = v.getAsJsonObject();
                    if (hv.has("action") && hv.get("action").isJsonPrimitive()
                        && "show_text".equals(hv.get("action").getAsString())) {
                        JsonObject hvCopy = hv.deepCopy();
                        if (hvCopy.has("contents")) hvCopy.add("contents", normalizeElement(hvCopy.get("contents")));
                        if (hvCopy.has("value")) hvCopy.add("value", normalizeElement(hvCopy.get("value")));
                        copy.add(k, hvCopy);
                    } else {
                        copy.add(k, v);
                    }
                } else {
                    copy.add(k, v);
                }
            }
            return copy;
        }
        return el;
    }

    public static String processJson(String json, boolean useShield, boolean useBoldFont, boolean visualReorder) {
        if (json == null || json.isEmpty()) return json;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!needsProcessing(parsed)) {
                return json;
            }
            JsonElement out = transformElement(parsed, false, null, useShield, useBoldFont, visualReorder);
            if (!visualReorder && out.isJsonObject()) {
                String flat = flattenPlain(out);
                if (PersianShaper.isLtrPrefixChatLine(flat) && !flat.startsWith(String.valueOf(PersianShaper.LRM))) {
                    // Wrap with leading LRM (U+200E) so even vanilla fa_ir clients keep "username: persian" on the left!
                    JsonObject root = new JsonObject();
                    root.addProperty("text", String.valueOf(PersianShaper.LRM));
                    JsonArray extra = new JsonArray();
                    extra.add(out);
                    root.add("extra", extra);
                    return root.toString();
                }
            }
            return out.toString();
        } catch (Throwable ignored) {
            // If raw non-JSON string slips in, safely shape as plain text.
            return PersianShaper.shape(json, useShield, true, visualReorder);
        }
    }

    private static String flattenPlain(JsonElement el) {
        StringBuilder sb = new StringBuilder();
        appendPlain(el, sb);
        return sb.toString();
    }

    private static void appendPlain(JsonElement el, StringBuilder sb) {
        if (el == null || el.isJsonNull()) return;
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            sb.append(el.getAsString());
            return;
        }
        if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) appendPlain(child, sb);
            return;
        }
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("text") && obj.get("text").isJsonPrimitive()) {
                sb.append(obj.get("text").getAsString());
            }
            if (obj.has("extra") && obj.get("extra").isJsonArray()) {
                appendPlain(obj.get("extra"), sb);
            }
        }
    }

    private static boolean needsProcessing(JsonElement el) {
        if (el == null || el.isJsonNull()) return false;
        if (el.isJsonPrimitive()) {
            JsonPrimitive p = el.getAsJsonPrimitive();
            return p.isString() && PersianShaper.containsArabicScriptOrShielded(p.getAsString());
        }
        if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) {
                if (needsProcessing(child)) return true;
            }
            return false;
        }
        if (el.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                String k = e.getKey();
                if ("text".equals(k) || "extra".equals(k) || "with".equals(k)
                    || "hoverEvent".equals(k) || "hover_event".equals(k)
                    || "contents".equals(k) || "value".equals(k) || "name".equals(k)) {
                    if (needsProcessing(e.getValue())) return true;
                }
            }
        }
        return false;
    }

    private static JsonElement transformElement(
        JsonElement el,
        boolean inheritedBold,
        String inheritedFont,
        boolean useShield,
        boolean useBoldFont,
        boolean visualReorder
    ) {
        if (el == null || el.isJsonNull()) return el;

        if (el.isJsonPrimitive()) {
            JsonPrimitive p = el.getAsJsonPrimitive();
            if (!p.isString()) return el;
            String raw = p.getAsString();
            if (!PersianShaper.containsArabicScriptOrShielded(raw)) {
                return el;
            }
            String shaped = PersianShaper.shape(raw, useShield, !visualReorder, visualReorder);
            if (useBoldFont && inheritedBold && (inheritedFont == null || "minecraft:default".equals(inheritedFont))) {
                return splitBoldPersian(raw, shaped, useShield, visualReorder, null);
            }
            return new JsonPrimitive(shaped);
        }

        if (el.isJsonArray()) {
            JsonArray arr = new JsonArray();
            for (JsonElement child : el.getAsJsonArray()) {
                arr.add(transformElement(child, inheritedBold, inheritedFont, useShield, useBoldFont, visualReorder));
            }
            return arr;
        }

        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            boolean effBold = obj.has("bold") && obj.get("bold").isJsonPrimitive()
                ? obj.get("bold").getAsBoolean()
                : inheritedBold;
            String effFont = obj.has("font") && obj.get("font").isJsonPrimitive()
                ? obj.get("font").getAsString()
                : inheritedFont;

            JsonObject copy = new JsonObject();
            JsonArray splitExtraPrefix = null;

            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                String k = e.getKey();
                JsonElement v = e.getValue();

                if ("text".equals(k) && v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    String raw = v.getAsString();
                    if (!PersianShaper.containsArabicScriptOrShielded(raw)) {
                        copy.add(k, v);
                        continue;
                    }
                    // Strip inline §l only when splitting into persian_bold segments; otherwise keep intact.
                    String shaped = PersianShaper.shape(raw, useShield, !visualReorder, visualReorder);
                    boolean canApplyBoldFont = useBoldFont
                        && (effBold || containsSectionBold(raw))
                        && (effFont == null || "minecraft:default".equals(effFont));

                    if (canApplyBoldFont) {
                        JsonObject wrapper = splitBoldIntoObject(shaped, effBold, copy);
                        if (wrapper != null) {
                            copy.addProperty("text", "");
                            splitExtraPrefix = wrapper.getAsJsonArray("extra");
                            continue;
                        }
                    }
                    copy.addProperty("text", shaped);
                } else if ("extra".equals(k) && v.isJsonArray()) {
                    JsonArray transformed = new JsonArray();
                    if (splitExtraPrefix != null) {
                        for (JsonElement se : splitExtraPrefix) transformed.add(se);
                        splitExtraPrefix = null;
                    }
                    for (JsonElement child : v.getAsJsonArray()) {
                        transformed.add(transformElement(child, effBold, effFont, useShield, useBoldFont, visualReorder));
                    }
                    copy.add(k, transformed);
                } else if ("with".equals(k) && v.isJsonArray()) {
                    copy.add(k, transformElement(v, effBold, effFont, useShield, useBoldFont, visualReorder));
                } else if (("hoverEvent".equals(k) || "hover_event".equals(k)) && v.isJsonObject()) {
                    JsonObject hv = v.getAsJsonObject();
                    if (hv.has("action") && hv.get("action").isJsonPrimitive()
                        && "show_text".equals(hv.get("action").getAsString())) {
                        JsonObject hvCopy = hv.deepCopy();
                        if (hvCopy.has("contents")) {
                            hvCopy.add("contents", transformElement(hvCopy.get("contents"), false, null, useShield, useBoldFont, visualReorder));
                        }
                        if (hvCopy.has("value")) {
                            hvCopy.add("value", transformElement(hvCopy.get("value"), false, null, useShield, useBoldFont, visualReorder));
                        }
                        copy.add(k, hvCopy);
                    } else {
                        copy.add(k, v);
                    }
                } else {
                    copy.add(k, v);
                }
            }

            if (splitExtraPrefix != null) {
                copy.add("extra", splitExtraPrefix);
            }
            return copy;
        }
        return el;
    }

    private static boolean containsSectionBold(String s) {
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) == '\u00A7' && Character.toLowerCase(s.charAt(i + 1)) == 'l') {
                return true;
            }
        }
        return false;
    }

    private static JsonElement splitBoldPersian(String raw, String shaped, boolean useShield, boolean visualReorder, JsonObject unused) {
        JsonObject wrap = splitBoldIntoObject(shaped, true, new JsonObject());
        if (wrap == null) return new JsonPrimitive(shaped);
        wrap.addProperty("text", "");
        return wrap;
    }

    /**
     * Splits a shaped string into contiguous (isPersianBold) runs so Persian bold characters
     * render with font="minecraft:persian_bold", bold=false (real vector Black!) while English
     * keeps bold=true on minecraft:default.
     */
    private static JsonObject splitBoldIntoObject(String shaped, boolean baseBold, JsonObject parent) {
        if (shaped.isEmpty()) return null;
        JsonArray parts = new JsonArray();
        StringBuilder buf = new StringBuilder();
        boolean curBold = baseBold;
        boolean curPersian = false;
        boolean hasAny = false;
        boolean sawPersianBold = false;
        String activeColorOrMod = "";

        int n = shaped.length();
        for (int i = 0; i < n; ) {
            char c = shaped.charAt(i);
            if (c == '\u00A7' && i + 1 < n) {
                char code = Character.toLowerCase(shaped.charAt(i + 1));
                if (code == 'l') {
                    if (buf.length() > 0) {
                        parts.add(makeSegment(buf.toString(), curPersian && curBold, curBold, activeColorOrMod));
                        if (curPersian && curBold) sawPersianBold = true;
                        buf.setLength(0);
                    }
                    curBold = true;
                    hasAny = true;
                    i += 2;
                    continue;
                } else if (code == 'r') {
                    if (buf.length() > 0) {
                        parts.add(makeSegment(buf.toString(), curPersian && curBold, curBold, activeColorOrMod));
                        if (curPersian && curBold) sawPersianBold = true;
                        buf.setLength(0);
                    }
                    curBold = false;
                    activeColorOrMod = "\u00A7r";
                    i += 2;
                    continue;
                } else if ((code >= '0' && code <= '9') || (code >= 'a' && code <= 'f')) {
                    if (buf.length() > 0) {
                        parts.add(makeSegment(buf.toString(), curPersian && curBold, curBold, activeColorOrMod));
                        if (curPersian && curBold) sawPersianBold = true;
                        buf.setLength(0);
                    }
                    curBold = false;
                    activeColorOrMod = "\u00A7" + code;
                    i += 2;
                    continue;
                } else {
                    buf.append(c).append(shaped.charAt(i + 1));
                    i += 2;
                    continue;
                }
            }

            boolean isP = isPersianBoldChar(c, curPersian);
            if (!hasAny) {
                curPersian = isP;
                hasAny = true;
            } else if (isP != curPersian) {
                parts.add(makeSegment(buf.toString(), curPersian && curBold, curBold, activeColorOrMod));
                if (curPersian && curBold) sawPersianBold = true;
                buf.setLength(0);
                curPersian = isP;
            }
            buf.append(c);
            i++;
        }
        if (buf.length() > 0) {
            parts.add(makeSegment(buf.toString(), curPersian && curBold, curBold, activeColorOrMod));
            if (curPersian && curBold) sawPersianBold = true;
        }
        if (!sawPersianBold) return null;

        JsonObject res = new JsonObject();
        res.add("extra", parts);
        return res;
    }

    private static boolean isPersianBoldChar(char c, boolean prevPersian) {
        if (PersianShaper.isPersianOrArabicLetter(c)
            || (c >= 0x06F0 && c <= 0x06F9)
            || (c >= 0x0660 && c <= 0x0669)
            || c == '\u060C' || c == '\u061B' || c == '\u061F'
            || c == '\u200C' || c == '\u200D' || c == '\u200F' || c == '\u200B') {
            return true;
        }
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
            return false;
        }
        // Keep spaces/punctuation attached to surrounding Persian run to prevent flicker.
        return prevPersian;
    }

    private static JsonObject makeSegment(String text, boolean usePersianBold, boolean boldFlag, String prefix) {
        JsonObject seg = new JsonObject();
        seg.addProperty("text", prefix + text);
        if (usePersianBold) {
            seg.addProperty("font", PersianShaper.BOLD_FONT_ID);
            seg.addProperty("bold", false);
        } else {
            seg.addProperty("bold", boldFlag);
        }
        return seg;
    }
}
