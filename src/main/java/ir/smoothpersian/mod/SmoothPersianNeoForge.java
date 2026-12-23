package ir.smoothpersian.mod;

import net.neoforged.fml.common.Mod;

/**
 * NeoForge 1.20.5-26.1+ entrypoint (zero NeoForge runtime calls needed; Mixin handles MC-188274).
 */
@Mod("smoothpersian")
public final class SmoothPersianNeoForge {
    public SmoothPersianNeoForge() {
        System.out.println("[SmoothPersian] Active (NeoForge). Recommended companion: SmoothPersianFont.zip");
    }
}
