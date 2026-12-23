package ir.smoothpersian.pe;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.chat.message.ChatMessage;
import com.github.retrooper.packetevents.protocol.chat.message.ChatMessage_v1_19_1;
import com.github.retrooper.packetevents.protocol.chat.message.ChatMessage_v1_19_3;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.common.server.WrapperCommonServerServerLinks.ServerLink;
import com.github.retrooper.packetevents.wrapper.configuration.server.WrapperConfigServerServerLinks;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerActionBar;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBossBar;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChatMessage;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDisconnect;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDisguisedChat;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerListHeaderAndFooter;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerScoreboardObjective;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerServerLinks;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleSubtitle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleText;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateScore;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import ir.smoothpersian.core.JsonTextProcessor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Shared PacketEvents listener reused identically across Paper, Purpur, Spigot, Bukkit,
 * Folia, Velocity, BungeeCord, and Waterfall! Intercepts 16 outgoing text packet types
 * with zero NMS code across Minecraft 1.7.10 - 26.4.2+.
 */
public final class PacketEventsCommonHook extends PacketListenerAbstract {

    public interface Policy {
        boolean shouldUseShield(UUID uuid);
        boolean shouldUseBoldFont(UUID uuid);
        boolean isLegacyClient(UUID uuid);
    }

    private static PacketEventsCommonHook instance;
    private final Policy policy;
    private final GsonComponentSerializer gson = GsonComponentSerializer.gson();

    private PacketEventsCommonHook(Policy policy) {
        super(PacketListenerPriority.HIGH);
        this.policy = policy;
    }

    public static void register(Policy policy) {
        unregister();
        instance = new PacketEventsCommonHook(policy);
        PacketEvents.getAPI().getEventManager().registerListener(instance);
    }

    public static void unregister() {
        if (instance != null) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(instance);
            } catch (Throwable ignored) {}
            instance = null;
        }
    }

    private Component rewrite(User user, Component comp) {
        if (comp == null || user == null) return comp;
        UUID id = user.getUUID();
        boolean legacy = policy.isLegacyClient(id);
        boolean shield = !legacy && policy.shouldUseShield(id);
        boolean boldFont = !legacy && policy.shouldUseBoldFont(id);
        String json = gson.serialize(comp);
        if (!legacy && !shield) {
            String out = JsonTextProcessor.normalizeAndAnchorLtr(json);
            return out.equals(json) ? comp : gson.deserialize(out);
        }
        String out = JsonTextProcessor.processJson(json, shield, boldFont, legacy);
        if (out.equals(json)) return comp;
        return gson.deserialize(out);
    }

    private ItemStack rewriteItem(User user, ItemStack item) {
        if (item == null || item.isEmpty()) return item;
        boolean changed = false;
        ItemStack copy = null;
        Optional<Component> customName = item.getComponent(ComponentTypes.CUSTOM_NAME);
        if (customName.isPresent()) {
            Component next = rewrite(user, customName.get());
            if (next != customName.get()) {
                copy = item.copy();
                copy.setComponent(ComponentTypes.CUSTOM_NAME, next);
                changed = true;
            }
        }
        Optional<Component> itemName = item.getComponent(ComponentTypes.ITEM_NAME);
        if (itemName.isPresent()) {
            Component next = rewrite(user, itemName.get());
            if (next != itemName.get()) {
                if (copy == null) copy = item.copy();
                copy.setComponent(ComponentTypes.ITEM_NAME, next);
                changed = true;
            }
        }
        Optional<ItemLore> loreOpt = item.getComponent(ComponentTypes.LORE);
        if (loreOpt.isPresent()) {
            List<Component> lines = loreOpt.get().getLines();
            if (lines != null && !lines.isEmpty()) {
                List<Component> nextLines = new ArrayList<Component>(lines.size());
                boolean loreChanged = false;
                for (Component line : lines) {
                    Component nl = rewrite(user, line);
                    if (nl != line) loreChanged = true;
                    nextLines.add(nl);
                }
                if (loreChanged) {
                    if (copy == null) copy = item.copy();
                    copy.setComponent(ComponentTypes.LORE, new ItemLore(nextLines));
                    changed = true;
                }
            }
        }
        return changed ? copy : item;
    }

    private List<ServerLink> rewriteLinks(User user, List<ServerLink> links) {
        if (links == null || links.isEmpty()) return links;
        boolean changed = false;
        List<ServerLink> out = new ArrayList<ServerLink>(links.size());
        for (ServerLink link : links) {
            Component custom = link.getCustomType();
            if (custom != null) {
                Component next = rewrite(user, custom);
                if (next != custom) {
                    out.add(new ServerLink(next, link.getUrl()));
                    changed = true;
                    continue;
                }
            }
            out.add(link);
        }
        return changed ? out : links;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PacketTypeCommon type = event.getPacketType();
        User user = event.getUser();
        if (user == null) return;

        try {
            if (type == PacketType.Play.Server.SYSTEM_CHAT_MESSAGE) {
                WrapperPlayServerSystemChatMessage w = new WrapperPlayServerSystemChatMessage(event);
                Component next = rewrite(user, w.getMessage());
                if (next != w.getMessage()) {
                    w.setMessage(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.CHAT_MESSAGE) {
                WrapperPlayServerChatMessage w = new WrapperPlayServerChatMessage(event);
                ChatMessage cm = w.getMessage();
                Component orig = cm.getChatContent();
                Component next = rewrite(user, orig);
                if (next != orig) {
                    if (cm instanceof ChatMessage_v1_19_3) {
                        ((ChatMessage_v1_19_3) cm).setUnsignedChatContent(next);
                    } else if (cm instanceof ChatMessage_v1_19_1) {
                        ((ChatMessage_v1_19_1) cm).setUnsignedChatContent(next);
                    } else {
                        cm.setChatContent(next);
                    }
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.DISGUISED_CHAT) {
                WrapperPlayServerDisguisedChat w = new WrapperPlayServerDisguisedChat(event);
                Component next = rewrite(user, w.getMessage());
                if (next != w.getMessage()) {
                    w.setMessage(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.ACTION_BAR) {
                WrapperPlayServerActionBar w = new WrapperPlayServerActionBar(event);
                Component next = rewrite(user, w.getActionBarText());
                if (next != w.getActionBarText()) {
                    w.setActionBarText(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.SET_TITLE_TEXT) {
                WrapperPlayServerSetTitleText w = new WrapperPlayServerSetTitleText(event);
                Component next = rewrite(user, w.getTitle());
                if (next != w.getTitle()) {
                    w.setTitle(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.SET_TITLE_SUBTITLE) {
                WrapperPlayServerSetTitleSubtitle w = new WrapperPlayServerSetTitleSubtitle(event);
                Component next = rewrite(user, w.getSubtitle());
                if (next != w.getSubtitle()) {
                    w.setSubtitle(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.PLAYER_LIST_HEADER_AND_FOOTER) {
                WrapperPlayServerPlayerListHeaderAndFooter w = new WrapperPlayServerPlayerListHeaderAndFooter(event);
                Component h = rewrite(user, w.getHeader());
                Component f = rewrite(user, w.getFooter());
                if (h != w.getHeader() || f != w.getFooter()) {
                    w.setHeader(h);
                    w.setFooter(f);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.OPEN_WINDOW) {
                WrapperPlayServerOpenWindow w = new WrapperPlayServerOpenWindow(event);
                Component next = rewrite(user, w.getTitle());
                if (next != w.getTitle()) {
                    w.setTitle(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.DISCONNECT) {
                WrapperPlayServerDisconnect w = new WrapperPlayServerDisconnect(event);
                Component next = rewrite(user, w.getReason());
                if (next != w.getReason()) {
                    w.setReason(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.BOSS_BAR) {
                WrapperPlayServerBossBar w = new WrapperPlayServerBossBar(event);
                if (w.getAction() == WrapperPlayServerBossBar.Action.ADD
                    || w.getAction() == WrapperPlayServerBossBar.Action.UPDATE_TITLE) {
                    Component next = rewrite(user, w.getTitle());
                    if (next != w.getTitle()) {
                        w.setTitle(next);
                        event.markForReEncode(true);
                    }
                }
            } else if (type == PacketType.Play.Server.SCOREBOARD_OBJECTIVE) {
                WrapperPlayServerScoreboardObjective w = new WrapperPlayServerScoreboardObjective(event);
                Component next = rewrite(user, w.getDisplayName());
                if (next != w.getDisplayName()) {
                    w.setDisplayName(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.UPDATE_SCORE) {
                WrapperPlayServerUpdateScore w = new WrapperPlayServerUpdateScore(event);
                Component dn = w.getEntityDisplayName();
                if (dn != null) {
                    Component next = rewrite(user, dn);
                    if (next != dn) {
                        w.setEntityDisplayName(next);
                        event.markForReEncode(true);
                    }
                }
            } else if (type == PacketType.Play.Server.TEAMS) {
                WrapperPlayServerTeams w = new WrapperPlayServerTeams(event);
                Optional<WrapperPlayServerTeams.ScoreBoardTeamInfo> opt = w.getTeamInfo();
                if (opt.isPresent()) {
                    WrapperPlayServerTeams.ScoreBoardTeamInfo info = opt.get();
                    Component dn = rewrite(user, info.getDisplayName());
                    Component pre = rewrite(user, info.getPrefix());
                    Component suf = rewrite(user, info.getSuffix());
                    if (dn != info.getDisplayName() || pre != info.getPrefix() || suf != info.getSuffix()) {
                        info.setDisplayName(dn);
                        info.setPrefix(pre);
                        info.setSuffix(suf);
                        event.markForReEncode(true);
                    }
                }
            } else if (type == PacketType.Play.Server.SERVER_LINKS) {
                WrapperPlayServerServerLinks w = new WrapperPlayServerServerLinks(event);
                List<ServerLink> next = rewriteLinks(user, w.getLinks());
                if (next != w.getLinks()) {
                    w.setLinks(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Configuration.Server.SERVER_LINKS) {
                WrapperConfigServerServerLinks w = new WrapperConfigServerServerLinks(event);
                List<ServerLink> next = rewriteLinks(user, w.getLinks());
                if (next != w.getLinks()) {
                    w.setLinks(next);
                    event.markForReEncode(true);
                }
            } else if (type == PacketType.Play.Server.WINDOW_ITEMS) {
                WrapperPlayServerWindowItems w = new WrapperPlayServerWindowItems(event);
                if (w.getWindowId() != 0) {
                    List<ItemStack> items = w.getItems();
                    boolean changed = false;
                    List<ItemStack> out = new ArrayList<ItemStack>(items.size());
                    for (ItemStack it : items) {
                        ItemStack ni = rewriteItem(user, it);
                        if (ni != it) changed = true;
                        out.add(ni);
                    }
                    if (changed) {
                        w.setItems(out);
                        event.markForReEncode(true);
                    }
                }
            } else if (type == PacketType.Play.Server.SET_SLOT) {
                WrapperPlayServerSetSlot w = new WrapperPlayServerSetSlot(event);
                if (w.getWindowId() != 0) {
                    ItemStack orig = w.getItem();
                    ItemStack next = rewriteItem(user, orig);
                    if (next != orig) {
                        w.setItem(next);
                        event.markForReEncode(true);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }
}
