package ir.smoothpersian.sponge;

import com.google.inject.Inject;
import ir.smoothpersian.core.EmbeddedPackServer;
import ir.smoothpersian.core.JsonTextProcessor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.apache.logging.log4j.Logger;
import org.spongepowered.api.Server;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.entity.living.player.ResourcePackStatusEvent;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.event.lifecycle.StoppingEngineEvent;
import org.spongepowered.api.event.message.PlayerChatEvent;
import org.spongepowered.api.event.network.ServerSideConnectionEvent;
import org.spongepowered.api.resourcepack.ResourcePack;
import org.spongepowered.plugin.builtin.jvm.Plugin;

import java.net.URI;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Full SpongeAPI 8+ server plugin entrypoint:
 *  - Auto-hosts SmoothPersianFont.zip directly from bundled assets/
 *  - Sends pack automatically on join & tracks ResourcePackStatusEvent
 *  - Rewrites PlayerChatEvent with U+FC00 shield + persian_bold (or normalize + LRM fallback)
 */
@Plugin("smoothpersian")
public final class SmoothPersianSponge {

    private final Logger logger;
    private final Set<UUID> packLoaded = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final GsonComponentSerializer gson = GsonComponentSerializer.gson();
    private EmbeddedPackServer embeddedPack;

    @Inject
    public SmoothPersianSponge(Logger logger) {
        this.logger = logger;
    }

    @Listener
    public void onServerStarted(StartedEngineEvent<Server> event) {
        if (!"false".equalsIgnoreCase(System.getProperty("smoothpersian.autoHostPack", "true"))) {
            try {
                EmbeddedPackServer srv = new EmbeddedPackServer();
                String bind = System.getProperty("smoothpersian.packHost", "0.0.0.0");
                int port = Integer.getInteger("smoothpersian.packPort", 25583);
                String pub = System.getProperty("smoothpersian.packPublicUrl", "");
                srv.start(EmbeddedPackServer.resolveOwnJar(getClass()), bind, port, pub, new EmbeddedPackServer.LogCallback() {
                    @Override
                    public void log(String message) {
                        logger.info(message);
                    }
                });
                this.embeddedPack = srv;
            } catch (Throwable t) {
                logger.warn("Sponge auto-host-pack disabled: " + t.getMessage());
            }
        }
        logger.info("SmoothPersianUniversal v2.4 active on Sponge (autoHost=" + (embeddedPack != null) + ").");
    }

    @Listener
    public void onServerStopping(StoppingEngineEvent<Server> event) {
        if (embeddedPack != null) {
            embeddedPack.stop();
            embeddedPack = null;
        }
        packLoaded.clear();
    }

    @Listener
    public void onJoin(ServerSideConnectionEvent.Join event) {
        if (embeddedPack == null) return;
        try {
            ResourcePack pack = ResourcePack.fromUriUnchecked(URI.create(embeddedPack.getPublicUrl()));
            event.player().sendResourcePack(pack);
        } catch (Throwable ignored) {}
    }

    @Listener
    public void onPackStatus(ResourcePackStatusEvent event) {
        UUID id = event.player().uniqueId();
        String s = event.status().name();
        if ("SUCCESSFULLY_LOADED".equals(s)) {
            packLoaded.add(id);
        } else if ("DECLINED".equals(s) || "FAILED".equals(s)) {
            packLoaded.remove(id);
        }
    }

    @Listener
    public void onDisconnect(ServerSideConnectionEvent.Disconnect event) {
        packLoaded.remove(event.player().uniqueId());
    }

    @Listener
    public void onChat(PlayerChatEvent event) {
        Component orig = event.message();
        if (orig == null) return;
        String json = gson.serialize(orig);
        ServerPlayer sp = event.cause().first(ServerPlayer.class).orElse(null);
        boolean shield = sp != null && packLoaded.contains(sp.uniqueId());
        String out = shield
            ? JsonTextProcessor.processJson(json, true, true, false)
            : JsonTextProcessor.normalizeAndAnchorLtr(json);
        if (!out.equals(json)) {
            event.setMessage(gson.deserialize(out));
        }
    }
}
