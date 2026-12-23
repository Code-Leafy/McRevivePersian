package ir.smoothpersian.mixin;

import com.ibm.icu.text.Bidi;
import ir.smoothpersian.core.PersianShaper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Universal ICU4J Bidi Mixin (zero Minecraft mappings, remap=false).
 * Keeps chat usernames/ranks anchored on the LEFT like English mode:
 *   "✦ P MMBidyuau: سلام"  instead of  "سلام :P MMBidyuau ✦"
 * while keeping the Persian message itself cleanly RTL after the colon,
 * and leaving normal RTL UI/menus untouched!
 *
 * Works across Fabric, Quilt, Forge, and NeoForge (MC 1.16.2 - 26.2+).
 */
@Mixin(value = Bidi.class, remap = false)
public abstract class BidiMixin {

    private static final ThreadLocal<Boolean> REENTRANT = new ThreadLocal<Boolean>();

    @Inject(method = "setPara([CB[B)V", at = @At("HEAD"), cancellable = true, remap = false)
    private void smoothpersian$keepChatUsernamesLeft(char[] chars, byte paraLevel, byte[] embeddingLevels, CallbackInfo ci) {
        if (Boolean.TRUE.equals(REENTRANT.get())) {
            return;
        }
        if ((paraLevel == 127 || paraLevel == 126) && chars != null && chars.length > 0) {
            if (PersianShaper.isLtrPrefixChatLine(new String(chars))) {
                REENTRANT.set(Boolean.TRUE);
                try {
                    ((Bidi) (Object) this).setPara(chars, (byte) 0, embeddingLevels);
                    ci.cancel();
                } finally {
                    REENTRANT.remove();
                }
            }
        }
    }
}
