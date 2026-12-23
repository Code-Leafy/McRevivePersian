package ir.smoothpersian.mixin;

import ir.smoothpersian.core.StyledEditBoxShaper;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Fixes Persian letter shaping and RTL visual order inside vanilla EditBox text inputs
 * (World Name, Server Name, Chat input, Anvil rename, Search bars) on unobfuscated MC 26.1/26.2+.
 * Guarded by SmoothPersianMixinPlugin so older versions and servers skip it safely.
 */
@Mixin(value = EditBox.class, remap = false)
public abstract class EditBoxMixin26 {

    @Shadow
    private String value;

    @Inject(method = "applyFormat", at = @At("RETURN"), cancellable = true, remap = false)
    private void smoothpersian$shapeEditBox(String text, int offset, CallbackInfoReturnable<FormattedCharSequence> cir) {
        if (text == null || text.isEmpty()) return;
        final StyledEditBoxShaper.VisualRun run = StyledEditBoxShaper.shapeVisualSlice(text, this.value, offset);
        if (run == null) return;

        FormattedCharSequence orig = cir.getReturnValue();
        if (orig == null) return;

        final List<Style> styles = new ArrayList<Style>(text.length());
        orig.accept(new FormattedCharSink() {
            @Override
            public boolean accept(int idx, Style style, int cp) {
                styles.add(style != null ? style : Style.EMPTY);
                return true;
            }
        });

        cir.setReturnValue(new FormattedCharSequence() {
            @Override
            public boolean accept(FormattedCharSink sink) {
                int len = run.codePoints.length;
                for (int i = 0; i < len; i++) {
                    int src = run.sourceIndices[i];
                    Style st = (src >= 0 && src < styles.size()) ? styles.get(src) : Style.EMPTY;
                    if (!sink.accept(i, st, run.codePoints[i])) {
                        return false;
                    }
                }
                return true;
            }
        });
    }
}
