import ir.smoothpersian.core.JsonTextProcessor;
import ir.smoothpersian.core.MiniBidi;
import ir.smoothpersian.core.PersianShaper;
import ir.smoothpersian.core.StyledEditBoxShaper;

public final class PersianShaperTest {
    private static int passed = 0;
    private static void check(String name, boolean ok, String detail) {
        if (!ok) {
            throw new AssertionError("FAIL [" + name + "]: " + detail);
        }
        passed++;
        System.out.println("PASS " + name);
    }

    public static void main(String[] args) {
        // 1. Arabic -> Persian normalization + typo fix
        String norm = PersianShaper.normalizeToPersian("\u064A\u0643\u0629 \u0660\u0661\u0662 \u0627\u0629\u0646");
        check("normalize_persian", norm.equals("\u06CC\u06A9\u0647 \u06F0\u06F1\u06F2 \u0622\u0646"), norm);

        // 2. Dynamic server links words: سایت & تلگرام (shielded U+FC00..U+FC94)
        String site = PersianShaper.shapeForShieldedPack("\u0633\u0627\u06CC\u062A");
        // سـ (FEB3->FC33), ـا (FE8E->FC0E), یـ (FBFE->FC93), ـت (FE96->FC16)
        check("site_shielded", site.equals("\uFC33\uFC0E\uFC93\uFC16"), codepoints(site));

        String tg = PersianShaper.shapeForShieldedPack("\u062A\u0644\u06AF\u0631\u0627\u0645");
        // تـ (FE97->FC17), ـلـ (FEE0->FC60), ـگـ (FB95->FC8E), ـر (FEAE->FC2E), ا (FE8D->FC0D), م (FEE1->FC61)
        check("telegram_shielded", tg.equals("\uFC17\uFC60\uFC8E\uFC2E\uFC0D\uFC61"), codepoints(tg));

        // 3. Standalone client Mixin mode (standard FE/FB, zero raw 0621..064A/06CC/06AF left)
        String tgPlain = PersianShaper.shapeForClientMixin("\u062A\u0644\u06AF\u0631\u0627\u0645");
        check("telegram_mixin", tgPlain.equals("\uFE97\uFEE0\uFB95\uFEAE\uFE8D\uFEE1"), codepoints(tgPlain));

        // 4. Lam-Alef ligature (سلام / لا)
        String la = PersianShaper.shapeForShieldedPack("\u0644\u0627");
        check("lam_alef_shielded", la.equals("\uFC7B"), codepoints(la)); // FEFB -> FC7B

        // 5. Idempotency: shaping already-shielded output leaves it unchanged (no double-shape / no double RLM)
        String mixed = "Mojang \u0633\u0644\u0627\u0645";
        String once = PersianShaper.shapeForShieldedPack(mixed);
        String twice = PersianShaper.shapeForShieldedPack(once);
        check("rlm_leading_ascii", once.startsWith("\u200F"), codepoints(once));
        check("idempotent_shielded", once.equals(twice), codepoints(once) + " vs " + codepoints(twice));

        // 6. Legacy visual BiDi reorder: numbers stay LTR, §a style preserved on reversed Persian
        String leg = PersianShaper.shapeForLegacyClient("\u00A7a\u0633\u0644\u0627\u0645 123");
        check("legacy_keeps_digits_ltr", leg.contains("123"), leg);
        check("legacy_keeps_color", leg.contains("\u00A7a"), leg);
        check("legacy_no_raw_persian", !PersianShaper.containsRawPersianOrArabic(leg), codepoints(leg));

        // 7. Bracket mirroring in legacy BiDi
        String mir = MiniBidi.reorderVisual("(\uFB90\uFEE7)");
        check("legacy_mirror_brackets", mir.startsWith("(") && mir.endsWith(")"), mir);

        // 8. Pure English untouched
        check("english_untouched", PersianShaper.shapeForShieldedPack("Hello World 123").equals("Hello World 123"), "changed!");

        // 9. JsonTextProcessor bold Persian -> font=minecraft:persian_bold, bold=false; English stays bold=true!
        String inJson = "{\"text\":\"\u0633\u0631\u0639\u062A Speed\",\"bold\":true,\"color\":\"yellow\"}";
        String outJson = JsonTextProcessor.processJson(inJson, true, true, false);
        check("json_persian_bold_font", outJson.contains("\"font\":\"minecraft:persian_bold\""), outJson);
        check("json_persian_bold_false", outJson.contains("\"bold\":false"), outJson);
        check("json_english_stays_bold", outJson.contains("\"text\":\" Speed\",\"bold\":true") || outJson.contains("\"text\":\"Speed\",\"bold\":true"), outJson);
        check("json_preserves_color", outJson.contains("\"color\":\"yellow\""), outJson);

        // 10. JsonTextProcessor preserves non-text keys (clickEvent / translate)
        String trJson = "{\"translate\":\"my.key\",\"with\":[\"\u0633\u0627\u06CC\u062A\"],\"clickEvent\":{\"action\":\"run_command\",\"value\":\"/سایت\"}}";
        String trOut = JsonTextProcessor.processJson(trJson, true, true, false);
        check("json_keeps_translate_key", trOut.contains("\"translate\":\"my.key\""), trOut);
        check("json_keeps_click_value", trOut.contains("\"value\":\"/سایت\""), trOut);
        check("json_shapes_with_arg", trOut.contains("\uFC33\uFC0E\uFC93\uFC16"), trOut);

        // 11. StyledEditBoxShaper (26.1/26.2 EditBox RTL + cursor-split joining + Lam-Alef)
        StyledEditBoxShaper.VisualRun vrFull = StyledEditBoxShaper.shapeVisualSlice("\u062F\u0646\u06CC\u0627\u06CC \u062C\u062F\u06CC\u062F", "\u062F\u0646\u06CC\u0627\u06CC \u062C\u062F\u06CC\u062F", 0);
        check("editbox_full_not_null", vrFull != null && vrFull.codePoints.length == 10, "null or wrong len");
        // First visual char (leftmost) of "دنیای جدید" is final ـد (FEAA); last visual char (rightmost) is د (FEA9).
        check("editbox_visual_order", vrFull.codePoints[0] == 0xFEAA && vrFull.codePoints[9] == 0xFEA9,
            String.format("0x%04X..0x%04X", vrFull.codePoints[0], vrFull.codePoints[9]));
        // Cursor split inside "دنیای": slice "دنی" (offset 0) keeps medial یـ (FBFF) because next char is ا!
        StyledEditBoxShaper.VisualRun vrSplit1 = StyledEditBoxShaper.shapeVisualSlice("\u062F\u0646\u06CC", "\u062F\u0646\u06CC\u0627\u06CC", 0);
        check("editbox_cursor_split_medial", vrSplit1 != null && vrSplit1.codePoints[0] == 0xFBFF,
            vrSplit1 == null ? "null" : String.format("0x%04X", vrSplit1.codePoints[0]));
        // Cursor split slice "ای" (offset 3) keeps final ـا (FE8E) because prev char is ی!
        StyledEditBoxShaper.VisualRun vrSplit2 = StyledEditBoxShaper.shapeVisualSlice("\u0627\u06CC", "\u062F\u0646\u06CC\u0627\u06CC", 3);
        check("editbox_cursor_split_final_alef", vrSplit2 != null && vrSplit2.codePoints[1] == 0xFE8E,
            vrSplit2 == null ? "null" : String.format("0x%04X", vrSplit2.codePoints[1]));
        // Lam-Alef in EditBox ("سلام" -> 3 visual glyphs: م FE E1, ـلا FEFC, سـ FEB3)
        StyledEditBoxShaper.VisualRun vrSalam = StyledEditBoxShaper.shapeVisualSlice("\u0633\u0644\u0627\u0645", "\u0633\u0644\u0627\u0645", 0);
        check("editbox_lam_alef", vrSalam != null && vrSalam.codePoints.length == 3
            && vrSalam.codePoints[0] == 0xFEE1 && vrSalam.codePoints[1] == 0xFEFC && vrSalam.codePoints[2] == 0xFEB3,
            vrSalam == null ? "null" : "len=" + vrSalam.codePoints.length);
        // Pure English EditBox returns null (untouched)
        check("editbox_english_untouched", StyledEditBoxShaper.shapeVisualSlice("Hello 123", "Hello 123", 0) == null, "should be null");

        // 12. Chat username anchoring (keep "username: persian" on LEFT, Persian RTL after ':')
        check("chat_prefix_detect_rlm_star", PersianShaper.isLtrPrefixChatLine("\u200F\u2726 P ALI_EGSGFGGV: \u06A9\u0645\u06A9"), "false");
        check("chat_prefix_detect_plain", PersianShaper.isLtrPrefixChatLine("MMBidyuau: \u0633\u0644\u0627\u0645"), "false");
        check("chat_prefix_detect_rank", PersianShaper.isLtrPrefixChatLine("[VIP] Reza \u00BB \u0633\u0644\u0627\u0645"), "false");
        check("chat_prefix_skip_rtl_ui", !PersianShaper.isLtrPrefixChatLine("\u06A9\u067E\u06CC Mojang AB: \u062A\u0648\u0632\u06CC\u0639"), "true");
        check("chat_prefix_skip_rlm_join", !PersianShaper.isLtrPrefixChatLine("\u200FAli \u0628\u0647 \u0628\u0627\u0632\u06CC \u067E\u06CC\u0648\u0633\u062A"), "true");
        String chatShaped = PersianShaper.shapeForShieldedPack("MMBidyuau: \u0633\u0644\u0627\u0645");
        check("chat_prefix_gets_lrm", chatShaped.startsWith("\u200E"), codepoints(chatShaped));
        String splitChatJson = "{\"text\":\"\",\"extra\":[{\"text\":\"MMBidyuau\"},{\"text\":\": \"},{\"text\":\"\u0633\u0644\u0627\u0645\"}]}";
        String splitChatOut = JsonTextProcessor.processJson(splitChatJson, true, true, false);
        check("json_split_chat_gets_lrm", splitChatOut.contains("\\u200e") || splitChatOut.contains("\u200E"), splitChatOut);

        // 13. Server-mod-only vanilla fallback (normalize + LRM, ZERO U+FCxx tofu, ZERO persian_bold)
        String srvOnlyIn = "{\"text\":\"MMBidyuau: \u0633\u0644\u0627\u0645 \u064A\u0643\",\"bold\":true}";
        String srvOnlyOut = JsonTextProcessor.normalizeAndAnchorLtr(srvOnlyIn);
        check("srv_only_normalizes_persian", srvOnlyOut.contains("\u06CC\u06A9"), srvOnlyOut);
        check("srv_only_adds_lrm", srvOnlyOut.contains("\\u200e") || srvOnlyOut.contains("\u200E"), srvOnlyOut);
        check("srv_only_no_fc_shield", srvOnlyOut.chars().noneMatch(c -> c >= 0xFC00 && c <= 0xFC94), srvOnlyOut);
        check("srv_only_no_bold_font", !srvOnlyOut.contains("persian_bold"), srvOnlyOut);

        // 14. Geyser/Bedrock unshield helper (U+FC00..U+FC94 -> clean logical Persian)
        String unsh = PersianShaper.unshieldToPersian(PersianShaper.shapeForShieldedPack("\u0633\u0644\u0627\u0645 \u062A\u0644\u06AF\u0631\u0627\u0645"));
        check("geyser_unshield_persian", unsh.equals("\u0633\u0644\u0627\u0645 \u062A\u0644\u06AF\u0631\u0627\u0645"), codepoints(unsh));

        System.out.println("ALL " + passed + " TESTS PASSED!");
    }

    private static String codepoints(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format("U+%04X", (int) s.charAt(i)));
        }
        return sb.toString();
    }
}
