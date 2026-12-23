package ir.smoothpersian.velocity;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.event.player.PlayerResourcePackStatusEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.player.ResourcePackInfo;
import ir.smoothpersian.core.EmbeddedPackServer;
import ir.smoothpersian.core.PackSyncState;
import ir.smoothpersian.core.PersianShaper;
import ir.smoothpersian.pe.PacketEventsCommonHook;
import org.slf4j.Logger;

import javax.inject.Inject;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Full Velocity 3.x proxy plugin entrypoint:
 *  - Auto-hosts SmoothPersianFont.zip from bundled assets/ (unless -Dsmoothpersian.autoHostPack=false)
 *  - Tracks PlayerResourcePackStatusEvent per player (zero tofu boxes!)
 *  - Auto-hooks PacketEventsCommonHook when PacketEvents is installed (16 outgoing packets!)
 *  - Opt-in incoming chat shaping via -Dsmoothpersian.proxyChat=true (safe default for 1.19.1+ signed chat)
 */
@Plugin(
    id = "smoothpersian",
    name = "SmoothPersianUniversal",
    version = "2.4.0",
    description = "All-in-one Persian fix for Velocity, BungeeCord, Waterfall, Paper, Purpur, Spigot, Bukkit, Folia, Sponge, Fabric, Quilt, Forge, NeoForge & Geyser."
)
public final class SmoothPersianVelocity implements PacketEventsCommonHook.Policy {

    private final ProxyServer server;
    private final Logger logger;
    private final Set<UUID> packLoaded = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final boolean proxyChatEnabled = Boolean.getBoolean("smoothpersian.proxyChat");
    private final boolean autoHostEnabled = !"false".equalsIgnoreCase(System.getProperty("smoothpersian.autoHostPack", "true"));
    private EmbeddedPackServer embeddedPack;
    private boolean packetEventsActive = false;

    @Inject
    public SmoothPersianVelocity(ProxyServer server, Logger logger) {
        this.server = server;
        this.logger = logger;
    }

    @Subscribe
    public void onInit(ProxyInitializeEvent event) {
        if (autoHostEnabled) {
            try {
                EmbeddedPackServer srv = new EmbeddedPackServer();
                String bind = System.getProperty("smoothpersian.packHost", "0.0.0.0");
                int port = Integer.getInteger("smoothpersian.packPort", 25581);
                String pub = System.getProperty("smoothpersian.packPublicUrl", "");
                srv.start(EmbeddedPackServer.resolveOwnJar(getClass()), bind, port, pub, new EmbeddedPackServer.LogCallback() {
                    @Override
                    public void log(String message) {
                        logger.info(message);
                    }
                });
                this.embeddedPack = srv;
            } catch (Throwable t) {
                logger.warn("Velocity auto-host-pack disabled: " + t.getMessage());
            }
        }
        if (server.getPluginManager().isLoaded("packetevents")) {
            try {
                PacketEventsCommonHook.register(this);
                packetEventsActive = true;
                logger.info("Hooked into PacketEvents on Velocity — full 16-packet Persian fixing enabled!");
            } catch (Throwable t) {
                logger.warn("Velocity PacketEvents hook failed: " + t.getMessage());
            }
        }
        logger.info("SmoothPersianUniversal v2.4 active on Velocity (autoHost=" + (embeddedPack != null)
            + ", packetEvents=" + packetEventsActive + ", proxyChat=" + proxyChatEnabled + ").");
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent event) {
        if (packetEventsActive) PacketEventsCommonHook.unregister();
        if (embeddedPack != null) {
            embeddedPack.stop();
            embeddedPack = null;
        }
        packLoaded.clear();
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        if (embeddedPack == null) return;
        Player p = event.getPlayer();
        if (!p.getAppliedResourcePacks().isEmpty()) return;
        try {
            ResourcePackInfo info = server.createResourcePackBuilder(embeddedPack.getPublicUrl())
                .setHash(embeddedPack.getSha1Bytes())
                .setShouldForce(false)
                .build();
            p.sendResourcePackOffer(info);
        } catch (Throwable ignored) {}
    }

    @Subscribe
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        String s = event.getStatus().name();
        if ("SUCCESSFUL".equals(s)) {
            packLoaded.add(id);
        } else if ("DECLINED".equals(s) || "FAILED_DOWNLOAD".equals(s) || "FAILED_RELOAD".equals(s) || "DISCARDED".equals(s)) {
            packLoaded.remove(id);
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        packLoaded.remove(event.getPlayer().getUniqueId());
    }

    @Subscribe
    public void onChat(PlayerChatEvent event) {
        if (!proxyChatEnabled || packetEventsActive) return;
        String msg = event.getMessage();
        if (!PersianShaper.containsRawPersianOrArabic(msg)) return;
        UUID id = event.getPlayer().getUniqueId();
        boolean legacy = isLegacyClient(id);
        boolean shield = !legacy && shouldUseShield(id);
        event.setResult(PlayerChatEvent.ChatResult.message(
            PersianShaper.shape(msg, shield, !legacy, legacy)
        ));
    }

    @Override
    public boolean shouldUseShield(UUID uuid) {
        if (PackSyncState.shieldMode == PackSyncState.ShieldMode.ALWAYS) return true;
        if (PackSyncState.shieldMode == PackSyncState.ShieldMode.NEVER) return false;
        return uuid != null && packLoaded.contains(uuid);
    }

    @Override
    public boolean shouldUseBoldFont(UUID uuid) {
        return PackSyncState.enableBoldFont && shouldUseShield(uuid);
    }

    @Override
    public boolean isLegacyClient(UUID uuid) {
        if (uuid == null) return false;
        Optional<Player> opt = server.getPlayer(uuid);
        return opt.isPresent() && opt.get().getProtocolVersion().getProtocol() < 751;
    }
}
