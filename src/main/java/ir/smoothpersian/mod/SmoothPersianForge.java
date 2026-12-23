package ir.smoothpersian.mod;

import net.minecraftforge.fml.common.Mod;

/**
 * Forge 1.16.2-1.21.x entrypoint (zero Forge runtime calls needed; Mixin handles MC-188274).
 */
@Mod("smoothpersian")
public final class SmoothPersianForge {
    public SmoothPersianForge() {
        System.out.println("[SmoothPersian] Active (Forge). Recommended companion: SmoothPersianFont.zip");
    }
}
