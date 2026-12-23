package ir.smoothpersian.mixin;

import ir.smoothpersian.core.PersianShaper;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import java.util.List;
import java.util.function.Consumer;

/**
 * Adds 40% top and 40% bottom line spacing ONLY to chat lines containing Persian/Arabic
 * text (default lineHeight=9 -> +4px top, +4px bottom), leaving English lines at exact
 * vanilla 9px spacing with zero overlap or gap. Shifts backgrounds, tag bars, icons, and
 * click/hover hitboxes in lockstep!
 *
 * Uses only the public ChatComponent$ChatGraphicsAccess interface and standard Mixin @ModifyArgs.
 * Guarded by SmoothPersianMixinPlugin (active on unobfuscated MC 26.1 - 26.4.2+).
 */
@Mixin(value = ChatComponent.class, remap = false)
public abstract class ChatComponentMixin26 {

    private static final float PERSIAN_PAD_RATIO = 0.40f;

    @Shadow
    private List<GuiMessage.Line> trimmedMessages;

    @Shadow
    private int chatScrollbarPos;

    @Shadow
    public abstract int getLinesPerPage();

    @Shadow
    private int getLineHeight() {
        throw new AssertionError();
    }

    @Shadow
    private double getScale() {
        throw new AssertionError();
    }

    private static boolean lineHasPersian(GuiMessage.Line line) {
        if (line == null) return false;
        FormattedCharSequence seq = line.content();
        if (seq == null) return false;
        final boolean[] found = new boolean[1];
        seq.accept(new FormattedCharSink() {
            @Override
            public boolean accept(int index, Style style, int codePoint) {
                if (codePoint >= 0 && codePoint <= 0xFFFF
                    && PersianShaper.isPersianOrArabicLetter((char) codePoint)) {
                    found[0] = true;
                    return false;
                }
                return true;
            }
        });
        return found[0];
    }

    @ModifyArgs(
        method = {
            "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            "captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
        },
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
        ),
        require = 0,
        remap = false
    )
    private void smoothpersian$wrapChatAccess(Args args) {
        ChatComponent.ChatGraphicsAccess orig = args.get(0);
        int height = args.get(1);
        ChatComponent.ChatGraphicsAccess wrapped = wrapIfPersian(orig, height);
        if (wrapped != orig) {
            args.set(0, wrapped);
        }
    }

    private ChatComponent.ChatGraphicsAccess wrapIfPersian(final ChatComponent.ChatGraphicsAccess orig, int height) {
        if (orig == null || trimmedMessages == null || trimmedMessages.isEmpty()) {
            return orig;
        }
        final int visible = Math.min(trimmedMessages.size() - chatScrollbarPos, getLinesPerPage());
        if (visible <= 0) {
            return orig;
        }
        final boolean[] isP = new boolean[visible];
        boolean anyPersian = false;
        for (int k = 0; k < visible; k++) {
            int msgIdx = k + chatScrollbarPos;
            if (msgIdx >= 0 && msgIdx < trimmedMessages.size() && lineHasPersian(trimmedMessages.get(msgIdx))) {
                isP[k] = true;
                anyPersian = true;
            }
        }
        if (!anyPersian) {
            return orig;
        }
        final int entryHeight = Math.max(1, getLineHeight());
        final float scale = (float) getScale();
        final int chatBottom = (int) Math.floor((height - 40) / (scale > 0.0f ? scale : 1.0f));
        final int padPx = Math.max(1, Math.round(entryHeight * PERSIAN_PAD_RATIO));
        final int[] shiftBelow = new int[visible];
        for (int k = 1; k < visible; k++) {
            shiftBelow[k] = shiftBelow[k - 1] + (isP[k - 1] ? 2 * padPx : 0);
        }

        return new ChatComponent.ChatGraphicsAccess() {
            private int lastTagK = -1;

            private int shift(int k) {
                return (k >= 0 && k < shiftBelow.length) ? shiftBelow[k] : 0;
            }

            private int pad(int k) {
                return (k >= 0 && k < isP.length && isP[k]) ? padPx : 0;
            }

            @Override
            public void updatePose(Consumer<Object> consumer) {
                orig.updatePose(consumer);
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int color) {
                // Line backgrounds start at x0 == -4; scrollbar uses x0 == -2 / width+2.
                if (x0 == -4 && y1 - y0 == entryHeight) {
                    int k = (chatBottom - y1) / entryHeight;
                    if (k >= 0 && k < visible) {
                        int sb = shift(k);
                        int p = pad(k);
                        orig.fill(x0, y0 - sb - 2 * p, x1, y1 - sb, color);
                        return;
                    }
                }
                orig.fill(x0, y0, x1, y1, color);
            }

            @Override
            public boolean handleMessage(int y, float alpha, FormattedCharSequence content) {
                int diff = chatBottom - y;
                if (diff > 0) {
                    int k = (diff - 1) / entryHeight;
                    if (k >= 0 && k < visible) {
                        lastTagK = k;
                        return orig.handleMessage(y - shift(k) - pad(k), alpha, content);
                    }
                }
                return orig.handleMessage(y, alpha, content);
            }

            @Override
            public void handleTag(int x0, int y0, int x1, int y1, float alpha, GuiMessageTag tag) {
                int k = (chatBottom - y1) / entryHeight;
                if (k >= 0 && k < visible) {
                    lastTagK = k;
                    int sb = shift(k);
                    int p = pad(k);
                    orig.handleTag(x0, y0 - sb - 2 * p, x1, y1 - sb, alpha, tag);
                    return;
                }
                orig.handleTag(x0, y0, x1, y1, alpha, tag);
            }

            @Override
            public void handleTagIcon(int x, int y, boolean force, GuiMessageTag tag, GuiMessageTag.Icon icon) {
                int k = lastTagK;
                if (k >= 0 && k < visible) {
                    orig.handleTagIcon(x, y - shift(k) - pad(k), force, tag, icon);
                    return;
                }
                orig.handleTagIcon(x, y, force, tag, icon);
            }
        };
    }
}
