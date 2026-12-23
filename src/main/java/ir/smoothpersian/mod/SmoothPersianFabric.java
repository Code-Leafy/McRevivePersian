package ir.smoothpersian.mod;

/**
 * Fabric / Quilt entrypoint (zero external Fabric API dependency).
 * The core MC-188274 fix is applied automatically via ArabicShapingMixin.
 */
public final class SmoothPersianFabric {
    public static final String MOD_ID = "smoothpersian";

    public void onInitialize() {
        System.out.println("[SmoothPersian] Active (Fabric/Quilt). Recommended companion: SmoothPersianFont.zip");
    }
}
