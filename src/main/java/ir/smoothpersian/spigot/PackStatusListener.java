package ir.smoothpersian.spigot;

import ir.smoothpersian.core.EmbeddedPackServer;
import ir.smoothpersian.core.PackSyncState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Isolated listener for 1.8+ PlayerResourcePackStatusEvent so 1.7.10 servers
 * (which lack PlayerResourcePackStatusEvent) never hit NoClassDefFoundError!
 */
final class PackStatusListener implements Listener {

    private final SmoothPersianSpigot plugin;

    PackStatusListener(SmoothPersianSpigot plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        String statusName = event.getStatus().name();
        if ("SUCCESSFULLY_LOADED".equals(statusName)) {
            plugin.markPackLoaded(id, true);
            if (PackSyncState.debug) {
                plugin.getLogger().info("Pack loaded for " + event.getPlayer().getName() + " -> U+FC00 shield + persian_bold ON.");
            }
        } else if ("DECLINED".equals(statusName) || "FAILED_DOWNLOAD".equals(statusName)
            || "FAILED_RELOAD".equals(statusName) || "INVALID_URL".equals(statusName)
            || "DISCARDED".equals(statusName)) {
            plugin.markPackLoaded(id, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        EmbeddedPackServer srv = plugin.getEmbeddedPackServer();
        if (srv == null) return;
        // Respect any resource pack already configured in server.properties!
        try {
            String existing = org.bukkit.Bukkit.getServer().getResourcePack();
            if (existing != null && !existing.trim().isEmpty()) {
                return;
            }
        } catch (Throwable ignored) {}
        final Player p = event.getPlayer();
        final String url = srv.getPublicUrl();
        final byte[] sha1 = srv.getSha1Bytes();
        try {
            // Try Player.setResourcePack(String, byte[]) (1.10+ through 26.4.2+)
            Method m = p.getClass().getMethod("setResourcePack", String.class, byte[].class);
            m.invoke(p, url, sha1);
        } catch (NoSuchMethodException e) {
            try {
                // Fallback for 1.8 - 1.9
                Method mOld = p.getClass().getMethod("setResourcePack", String.class);
                mOld.invoke(p, url);
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }
}
