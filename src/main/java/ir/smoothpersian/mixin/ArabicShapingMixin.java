package ir.smoothpersian.mixin;

import com.ibm.icu.text.ArabicShaping;
import ir.smoothpersian.core.PersianShaper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Universal client/server Mixin targeting ICU4J ArabicShaping (zero Minecraft mappings!).
 *
 * Works identically across Fabric, Quilt, Forge, and NeoForge from Minecraft 1.16.2 through 26.1+
 * with remap=false, fixing MC-188274 globally for:
 *  - Vanilla menus, buttons, tooltips, Server Links (سایت / تلگرام)
 *  - Live chat, scoreboards, bossbars, nametags, books, signs, custom server GUIs
 *  - Third-party mods (Mod Menu, etc.)
 *  - Standalone (standard FE/FB) AND synced with SmoothPersianFont.zip (FC00..FC94 untouched).
 */
@Mixin(value = ArabicShaping.class, remap = false)
public abstract class ArabicShapingMixin {

    @Shadow
    @Final
    private int options;

    @Inject(method = "shape(Ljava/lang/String;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, remap = false)
    private void smoothpersian$fixShape(String text, CallbackInfoReturnable<String> cir) {
        int mode = this.options & ArabicShaping.LETTERS_MASK;
        if (mode != ArabicShaping.LETTERS_SHAPE && mode != ArabicShaping.LETTERS_SHAPE_TASHKEEL_ISOLATED) {
            return;
        }
        if (text == null || text.isEmpty()) {
            return;
        }
        if (PersianShaper.containsPersianOrArabic(text) || PersianShaper.containsRawPersianOrArabic(text)) {
            cir.setReturnValue(PersianShaper.shapeForClientMixin(text));
        }
    }
}
