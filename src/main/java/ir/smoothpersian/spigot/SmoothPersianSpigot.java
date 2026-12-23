package ir.smoothpersian.spigot;

import ir.smoothpersian.core.EmbeddedPackServer;
import ir.smoothpersian.core.PackSyncState;
import ir.smoothpersian.core.PersianShaper;
import ir.smoothpersian.pe.PacketEventsCommonHook;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Paper / Purpur / Spigot / Folia / Cardboard (hybrid Fabric) plugin entrypoint.
 * Compatible from Minecraft 1.7.10 through 26.4.2+!
 *
 * - Safe on 1.7.10 (PlayerResourcePackStatusEvent isolated in PackStatusListener).
 * - Optional PacketEvents hook (auto-detected) rewrites ALL major packets across 1.7-26.4.2+.
 * - Optional ViaVersion hook detects legacy (<1.16.2) clients for MiniBidi visual reordering.
 * - Optional opt-in embedded HTTP pack server (`auto-host-pack: true`) pushes bundled
 *   SmoothPersianFont.zip automatically without external hosting or editing server.properties!
 */
public final class SmoothPersianSpigot extends JavaPlugin implements Listener, PacketEventsCommonHook.Policy {

    private final Set<UUID> packLoadedPlayers = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Map<UUID, Integer> protocolCache = new ConcurrentHashMap<UUID, Integer>();
    private boolean packetEventsActive = false;
    private int serverMajorMinor = 121;
    private EmbeddedPackServer embeddedPackServer;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadPluginConfig();
        detectServerVersion();

        Bukkit.getPluginManager().registerEvents(this, this);

        // Register 1.8+ resource pack status listener only when class exists (keeps 1.7.10 safe!).
        try {
            Class.forName("org.bukkit.event.player.PlayerResourcePackStatusEvent");
            Bukkit.getPluginManager().registerEvents(new PackStatusListener(this), this);
        } catch (Throwable ignored) {
            getLogger().info("Legacy <1.8 server detected — running MiniBidi compatibility mode.");
        }

        // Start opt-in built-in resource pack HTTP server if enabled in config.yml.
        startEmbeddedPackIfEnabled();

        // Optional PacketEvents detection (zero hard dependencies).
        if (Bukkit.getPluginManager().getPlugin("packetevents") != null) {
            try {
                PacketEventsCommonHook.register(this);
                packetEventsActive = true;
                getLogger().info("Hooked into PacketEvents — full 16-packet Persian fixing enabled (1.7-26.4.2+).");
            } catch (Throwable t) {
                getLogger().warning("PacketEvents detected but hook failed (" + t.getMessage() + "); using Bukkit fallback.");
            }
        } else {
            getLogger().info("PacketEvents not found — running standalone Bukkit/Paper mode. "
                + "Tip: install PacketEvents for ServerLinks/scoreboard/bossbar/title/GUI-item packets.");
        }

        // Only mutate global ServerLinks in-place when PacketEvents is absent AND shield-mode=ALWAYS.
        if (!packetEventsActive) {
            tryPatchGlobalServerLinks();
        }

        getLogger().info("SmoothPersianUniversal v2.4 enabled! (serverMajorMinor=" + serverMajorMinor
            + ", autoHostPack=" + (embeddedPackServer != null) + ")");
    }

    @Override
    public void onDisable() {
        if (packetEventsActive) {
            try {
                PacketEventsCommonHook.unregister();
            } catch (Throwable ignored) {}
        }
        stopEmbeddedPack();
        packLoadedPlayers.clear();
        protocolCache.clear();
    }

    private void loadPluginConfig() {
        reloadConfig();
        PackSyncState.shieldMode = PackSyncState.parseMode(getConfig().getString("shield-mode", "AUTO"));
        PackSyncState.enableBoldFont = getConfig().getBoolean("persian-bold-font", true);
        PackSyncState.enableLegacyBidi = getConfig().getBoolean("legacy-bidi", true);
        PackSyncState.debug = getConfig().getBoolean("debug", false);
    }

    private void startEmbeddedPackIfEnabled() {
        stopEmbeddedPack();
        if (!getConfig().getBoolean("auto-host-pack", true)) return;
        String host = getConfig().getString("pack-host", "0.0.0.0");
        int port = getConfig().getInt("pack-port", 25580);
        String publicUrl = getConfig().getString("pack-public-url", "");
        try {
            EmbeddedPackServer srv = new EmbeddedPackServer();
            srv.start(getFile(), host, port, publicUrl, new EmbeddedPackServer.LogCallback() {
                @Override
                public void log(String message) {
                    getLogger().info(message);
                }
            });
            this.embeddedPackServer = srv;
        } catch (Throwable t) {
            getLogger().warning("Auto-host-pack disabled (port unavailable): " + t.getMessage()
                + " — falling back cleanly to shield-mode: AUTO.");
        }
    }

    private void stopEmbeddedPack() {
        if (embeddedPackServer != null) {
            embeddedPackServer.stop();
            embeddedPackServer = null;
        }
    }

    EmbeddedPackServer getEmbeddedPackServer() {
        return embeddedPackServer;
    }

    void markPackLoaded(UUID id, boolean loaded) {
        if (id == null) return;
        if (loaded) {
            packLoadedPlayers.add(id);
        } else {
            packLoadedPlayers.remove(id);
        }
    }

    private void detectServerVersion() {
        try {
            String v = Bukkit.getBukkitVersion(); // e.g. "1.7.10-R0.1-SNAPSHOT", "1.21.11-R0.1-SNAPSHOT", "26.4.2-R0.1"
            String[] parts = v.split("-")[0].split("\\.");
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            serverMajorMinor = major * 100 + minor;
        } catch (Throwable ignored) {
            serverMajorMinor = 121;
        }
    }

    public boolean shouldUseShield(UUID uuid) {
        PackSyncState.ShieldMode m = PackSyncState.shieldMode;
        if (m == PackSyncState.ShieldMode.ALWAYS) return true;
        if (m == PackSyncState.ShieldMode.NEVER) return false;
        return uuid != null && packLoadedPlayers.contains(uuid);
    }

    public boolean shouldUseBoldFont(UUID uuid) {
        return PackSyncState.enableBoldFont && shouldUseShield(uuid);
    }

    public boolean isLegacyClient(UUID uuid) {
        if (!PackSyncState.enableLegacyBidi) return false;
        Integer proto = uuid != null ? protocolCache.get(uuid) : null;
        if (proto == null && uuid != null) {
            proto = queryViaVersionProtocol(uuid);
            if (proto != null) protocolCache.put(uuid, proto);
        }
        if (proto != null) {
            return proto < 751; // 751 = Minecraft 1.16.2
        }
        return serverMajorMinor < 116;
    }

    private Integer queryViaVersionProtocol(UUID uuid) {
        try {
            if (Bukkit.getPluginManager().getPlugin("ViaVersion") == null) return null;
            Class<?> apiCls = Class.forName("com.viaversion.viaversion.api.Via");
            Object api = apiCls.getMethod("getAPI").invoke(null);
            Method pv = api.getClass().getMethod("getPlayerVersion", UUID.class);
            Object res = pv.invoke(api, uuid);
            return (res instanceof Integer) ? (Integer) res : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public String shapeForPlayer(Player player, String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        UUID id = player != null ? player.getUniqueId() : null;
        if (isLegacyClient(id)) {
            return PersianShaper.shape(raw, false, false, true);
        }
        if (shouldUseShield(id)) {
            return PersianShaper.shape(raw, true, true, false);
        }
        // Vanilla client without pack: normalize Arabic -> Persian and anchor usernames LTR.
        String norm = PersianShaper.normalizeToPersian(raw);
        if (PersianShaper.isLtrPrefixChatLine(norm) && !norm.startsWith(String.valueOf(PersianShaper.LRM))) {
            return PersianShaper.LRM + norm;
        }
        return norm;
    }

    private void tryPatchGlobalServerLinks() {
        if (PackSyncState.shieldMode != PackSyncState.ShieldMode.ALWAYS) return;
        try {
            Method getLinks = Bukkit.class.getMethod("getServerLinks");
            Object serverLinks = getLinks.invoke(null);
            if (serverLinks == null) return;
            Method getAll = serverLinks.getClass().getMethod("getLinks");
            Object linksObj = getAll.invoke(serverLinks);
            if (!(linksObj instanceof List)) return;
            List<?> links = new ArrayList<Object>((List<?>) linksObj);
            Method removeLink = null;
            for (Method m : serverLinks.getClass().getMethods()) {
                if ("removeLink".equals(m.getName()) && m.getParameterCount() == 1) {
                    removeLink = m;
                    break;
                }
            }
            if (removeLink == null) return;
            for (Object link : links) {
                Method getDisplay = link.getClass().getMethod("getDisplayName");
                Object display = getDisplay.invoke(link);
                if (display instanceof String) {
                    String s = (String) display;
                    if (PersianShaper.containsRawPersianOrArabic(s)) {
                        String shaped = PersianShaper.shapeForShieldedPack(s);
                        Method getUri = link.getClass().getMethod("getUrl");
                        java.net.URI uri = (java.net.URI) getUri.invoke(link);
                        removeLink.invoke(serverLinks, link);
                        serverLinks.getClass().getMethod("addLink", String.class, java.net.URI.class)
                            .invoke(serverLinks, shaped, uri);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        packLoadedPlayers.remove(id);
        protocolCache.remove(id);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (packetEventsActive) return;
        String msg = event.getMessage();
        if (!PersianShaper.containsPersianOrArabic(msg) && !PersianShaper.containsRawPersianOrArabic(msg)) {
            return;
        }
        event.setMessage(shapeForPlayer(event.getPlayer(), msg));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (PackSyncState.shieldMode != PackSyncState.ShieldMode.ALWAYS) return;
        for (int i = 0; i < 4; i++) {
            String line = event.getLine(i);
            if (line != null && PersianShaper.containsRawPersianOrArabic(line)) {
                event.setLine(i, PersianShaper.shapeForShieldedPack(line));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBookEdit(PlayerEditBookEvent event) {
        if (PackSyncState.shieldMode != PackSyncState.ShieldMode.ALWAYS) return;
        BookMeta meta = event.getNewBookMeta();
        if (meta == null) return;
        boolean changed = false;
        if (meta.hasTitle() && PersianShaper.containsRawPersianOrArabic(meta.getTitle())) {
            meta.setTitle(PersianShaper.shapeForShieldedPack(meta.getTitle()));
            changed = true;
        }
        if (meta.hasPages()) {
            List<String> pages = new ArrayList<String>();
            for (String page : meta.getPages()) {
                if (PersianShaper.containsRawPersianOrArabic(page)) {
                    pages.add(PersianShaper.shapeForShieldedPack(page));
                    changed = true;
                } else {
                    pages.add(page);
                }
            }
            if (changed) meta.setPages(pages);
        }
        if (changed) event.setNewBookMeta(meta);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (packetEventsActive || PackSyncState.shieldMode != PackSyncState.ShieldMode.ALWAYS) return;
        if (!(event.getPlayer() instanceof Player)) return;
        Player p = (Player) event.getPlayer();
        Inventory inv = event.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || !it.hasItemMeta()) continue;
            ItemMeta meta = it.getItemMeta();
            if (meta == null) continue;
            boolean mod = false;
            if (meta.hasDisplayName()) {
                String dn = meta.getDisplayName();
                if (PersianShaper.containsRawPersianOrArabic(dn)) {
                    meta.setDisplayName(shapeForPlayer(p, dn));
                    mod = true;
                }
            }
            if (meta.hasLore() && meta.getLore() != null) {
                List<String> lore = meta.getLore();
                List<String> outLore = new ArrayList<String>(lore.size());
                boolean loreMod = false;
                for (String line : lore) {
                    if (PersianShaper.containsRawPersianOrArabic(line)) {
                        outLore.add(shapeForPlayer(p, line));
                        loreMod = true;
                    } else {
                        outLore.add(line);
                    }
                }
                if (loreMod) {
                    meta.setLore(outLore);
                    mod = true;
                }
            }
            if (mod) it.setItemMeta(meta);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && "reload".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission("smoothpersian.admin")) {
                sender.sendMessage("No permission.");
                return true;
            }
            loadPluginConfig();
            startEmbeddedPackIfEnabled();
            if (!packetEventsActive) tryPatchGlobalServerLinks();
            sender.sendMessage("[SmoothPersian] Reloaded. shield-mode=" + PackSyncState.shieldMode
                + ", bold-font=" + PackSyncState.enableBoldFont
                + ", packetEvents=" + packetEventsActive
                + ", autoHostPack=" + (embeddedPackServer != null));
            return true;
        }
        sender.sendMessage("[SmoothPersian] v2.4 | shield-mode=" + PackSyncState.shieldMode
            + " | bold-font=" + PackSyncState.enableBoldFont
            + " | packetEvents=" + packetEventsActive
            + " | autoHostPack=" + (embeddedPackServer != null)
            + " | packLoadedPlayers=" + packLoadedPlayers.size());
        return true;
    }
}
