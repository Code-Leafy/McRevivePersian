package ir.smoothpersian.mixin;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces vanilla's hardcoded 1.0px TTF bold double-stamp offset with 0.45px on MC 26.1/26.2+
 * so bold Persian (and any other TTF font) has crisp, solid stems and clean dots with ZERO
 * hollow double-vision or +1px inter-letter gaps — even with no custom persian_bold font!
 * Guarded by SmoothPersianMixinPlugin so older versions and servers skip it safely.
 */
@Mixin(value = TrueTypeGlyphProvider.Glyph.class, remap = false)
public abstract class TrueTypeBoldMixin26 {

    @Shadow
    @Final
    @Mutable
    private GlyphInfo info;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void smoothpersian$tightenBoldOffset(CallbackInfo ci) {
        final GlyphInfo base = this.info;
        if (base == null) return;
        this.info = new GlyphInfo() {
            @Override
            public float getAdvance() {
                return base.getAdvance();
            }

            @Override
            public float getBoldOffset() {
                return 0.45f;
            }

            @Override
            public float getShadowOffset() {
                return base.getShadowOffset();
            }
        };
    }
}
