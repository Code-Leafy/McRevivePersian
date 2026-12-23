package ir.smoothpersian.bungee;

import ir.smoothpersian.core.EmbeddedPackServer;
import ir.smoothpersian.core.PackSyncState;
import ir.smoothpersian.core.PersianShaper;
import ir.smoothpersian.pe.PacketEventsCommonHook;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

import java.util.UUID;

/**
 * Full BungeeCord & Waterfall proxy plugin entrypoint:
 *  - Auto-hosts SmoothPersianFont.zip from bundled assets/ (unless -Dsmoothpersian.autoHostPack=false)
 *  - Auto-hooks PacketEventsCommonHook when PacketEvents is installed (16 outgoing packets!)
 *  - Opt-in incoming chat shaping via -Dsmoothpersian.proxyChat=true
 */
public final class SmoothPersianBungee extends Plugin implements Listener, PacketEventsCommonHook.Policy {

    private final boolean proxyChatEnabled = Boolean.getBoolean("smoothpersian.proxyChat");
    private final boolean proxyShield = Boolean.getBoolean("smoothpersian.proxyShield");
    private final boolean autoHostEnabled = !"false".equalsIgnoreCase(System.getProperty("smoothpersian.autoHostPack", "true"));
    private EmbeddedPackServer embeddedPack;
    private boolean packetEventsActive = false;

    @Override
    public void onEnable() {
        getProxy().getPluginManager().registerListener(this, this);
        if (autoHostEnabled) {
            try {
                EmbeddedPackServer srv = new EmbeddedPackServer();
                String bind = System.getProperty("smoothpersian.packHost", "0.0.0.0");
                int port = Integer.getInteger("smoothpersian.packPort", 25582);
                String pub = System.getProperty("smoothpersian.packPublicUrl", "");
                srv.start(getFile(), bind, port, pub, new EmbeddedPackServer.LogCallback() {
                    @Override
                    public void log(String message) {
                        getLogger().info(message);
                    }
                });
                this.embeddedPack = srv;
            } catch (Throwable t) {
                getLogger().warning("BungeeCord auto-host-pack disabled: " + t.getMessage());
            }
        }
        if (getProxy().getPluginManager().getPlugin("packetevents") != null) {
            try {
                PacketEventsCommonHook.register(this);
                packetEventsActive = true;
                getLogger().info("Hooked into PacketEvents on BungeeCord/Waterfall — full 16-packet fixing enabled!");
            } catch (Throwable t) {
                getLogger().warning("BungeeCord PacketEvents hook failed: " + t.getMessage());
            }
        }
        getLogger().info("SmoothPersianUniversal v2.4 active on BungeeCord/Waterfall (autoHost="
            + (embeddedPack != null) + ", packetEvents=" + packetEventsActive + ", proxyChat=" + proxyChatEnabled + ").");
    }

    @Override
    public void onDisable() {
        if (packetEventsActive) PacketEventsCommonHook.unregister();
        if (embeddedPack != null) {
            embeddedPack.stop();
            embeddedPack = null;
        }
    }

    @EventHandler
    public void onChat(ChatEvent event) {
        if (!proxyChatEnabled || packetEventsActive || event.isCancelled() || event.isCommand()) return;
        String msg = event.getMessage();
        if (!PersianShaper.containsRawPersianOrArabic(msg)) return;
        if (event.getSender() instanceof ProxiedPlayer) {
            ProxiedPlayer p = (ProxiedPlayer) event.getSender();
            boolean legacy = p.getPendingConnection().getVersion() < 751;
            event.setMessage(PersianShaper.shape(msg, !legacy && proxyShield, !legacy, legacy));
        }
    }

    @Override
    public boolean shouldUseShield(UUID uuid) {
        if (PackSyncState.shieldMode == PackSyncState.ShieldMode.ALWAYS || proxyShield) return true;
        return false; // BungeeCord API has no built-in ResourcePackStatusEvent; use proxyShield=true when forcing pack.
    }

    @Override
    public boolean shouldUseBoldFont(UUID uuid) {
        return PackSyncState.enableBoldFont && shouldUseShield(uuid);
    }

    @Override
    public boolean isLegacyClient(UUID uuid) {
        if (uuid == null) return false;
        ProxiedPlayer p = getProxy().getPlayer(uuid);
        return p != null && p.getPendingConnection().getVersion() < 751;
    }
}
