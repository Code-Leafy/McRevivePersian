package ir.smoothpersian.geyser;

import ir.smoothpersian.core.PersianShaper;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.event.bedrock.SessionJoinEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.extension.Extension;

/**
 * GeyserMC 2.x Extension entrypoint (compiled targeting Java 17; only loaded by Geyser).
 *
 * Bedrock Edition renders Persian/Arabic natively with HarfBuzz shaping and crisp bold,
 * so no Java font pack is pushed to Bedrock clients. When paired with SmoothPersianUniversal
 * on Paper/Purpur/Spigot/Velocity/Sponge (`shield-mode: AUTO`), Bedrock players never receive
 * U+FC00..U+FC94 tofu boxes. Also provides unshieldToPersian() helper for custom extensions.
 */
public final class SmoothPersianGeyserExtension implements Extension {

    @Subscribe
    public void onPostInitialize(GeyserPostInitializeEvent event) {
        logger().info("SmoothPersianUniversal v2.4 active as Geyser Extension! "
            + "Bedrock clients use native Persian shaping (shield-mode: AUTO keeps U+FC00 off Bedrock).");
    }

    @Subscribe
    public void onSessionJoin(SessionJoinEvent event) {
        if (logger().isDebug()) {
            logger().debug("Bedrock session joined (native Persian shaping active).");
        }
    }

    public static String unshieldForBedrock(String text) {
        return PersianShaper.unshieldToPersian(text);
    }
}
