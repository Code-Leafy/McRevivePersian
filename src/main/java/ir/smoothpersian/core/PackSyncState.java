package ir.smoothpersian.core;

/**
 * Shared runtime configuration for SmoothPersianUniversal.
 */
public final class PackSyncState {

    public enum ShieldMode {
        AUTO,   // U+FC00..U+FC94 only when client accepted/loaded SmoothPersianFont.zip
        ALWAYS, // Always emit U+FC00..U+FC94 (when pack is forced or standalone pre-configured)
        NEVER   // Never emit U+FC00..U+FC94 (standard FE/FB only)
    }

    public static volatile ShieldMode shieldMode = ShieldMode.AUTO;
    public static volatile boolean enableBoldFont = true;
    public static volatile boolean enableLegacyBidi = true;
    public static volatile boolean debug = false;

    private PackSyncState() {}

    public static ShieldMode parseMode(String s) {
        if (s == null) return ShieldMode.AUTO;
        String u = s.trim().toUpperCase();
        if ("ALWAYS".equals(u)) return ShieldMode.ALWAYS;
        if ("NEVER".equals(u)) return ShieldMode.NEVER;
        return ShieldMode.AUTO;
    }
}
