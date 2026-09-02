package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Staff chat controls (lock / slow / clear). No word, ad, caps, or spam filter.
 */
public class ChatFilterManager {

    private final ApexCore plugin;
    private final Map<UUID, Long> slowChatCooldowns = new ConcurrentHashMap<UUID, Long>();

    private volatile boolean chatLocked;
    private volatile long slowChatDelayMs = 0;

    public ChatFilterManager(ApexCore plugin) {
        this.plugin = plugin;
        loadConfig();
        startCacheDecay();
    }

    public void loadConfig() {
        chatLocked = plugin.getConfig().getBoolean("filter.chat-locked", false);
    }

    public void reload() {
        plugin.reloadConfig();
        loadConfig();
    }

    public FilterResult process(Player p, String message) {
        if (p.hasPermission("apex.chat.bypass")) {
            return allow(message);
        }

        if (plugin.getPunishmentManager() != null && plugin.getPunishmentManager().isMuted(p)) {
            return block("&cYou are muted.");
        }

        if (chatLocked && !p.hasPermission("apex.chat.lock.bypass")) {
            return block("&c&lGlobal chat is currently locked.");
        }

        if (message.length() < 1 || message.length() > 256) {
            return block("&cInvalid message length.");
        }

        if (slowChatDelayMs > 0 && !p.hasPermission("apex.chat.slow.bypass")) {
            UUID uuid = p.getUniqueId();
            long now = System.currentTimeMillis();
            long last = slowChatCooldowns.getOrDefault(uuid, 0L);
            long remaining = slowChatDelayMs - (now - last);
            if (remaining > 0) {
                return block(String.format("&cChat is slowed. Wait &e%.1fs&c.", remaining / 1000.0));
            }
            slowChatCooldowns.put(uuid, now);
        }

        return allow(message);
    }

    /** @return message body, or null if blocked (player already notified) */
    public String processOrDeny(Player p, String message) {
        FilterResult result = process(p, message);
        if (result.isBlocked()) {
            if (result.getReason() != null) {
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', result.getReason()));
            }
            return null;
        }
        return result.getFilteredMessage() != null ? result.getFilteredMessage() : message;
    }

    public void handleQuit(UUID uuid) {
        slowChatCooldowns.remove(uuid);
    }

    public void clearChat(Player issuer) {
        String cleared = ChatColor.translateAlternateColorCodes('&',
                "&aChat was cleared by a staff member.");
        String staffMsg = ChatColor.translateAlternateColorCodes('&',
                "&8[&a&lCHAT&8] &7Chat cleared by &f"
                        + (issuer != null ? issuer.getName() : "Console") + "&7.");

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("apex.staff")) {
                p.sendMessage(staffMsg);
                continue;
            }
            for (int i = 0; i < 100; i++) p.sendMessage(" ");
            p.sendMessage(cleared);
        }
    }

    public void clearChat() {
        clearChat(null);
    }

    public void setSlowChat(int seconds) {
        this.slowChatDelayMs = (long) seconds * 1000L;
        if (seconds > 0) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&eChat has been slowed to &f" + seconds + "s &eper message."));
        } else {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&aChat slow mode has been disabled."));
        }
    }

    public void setChatLocked(boolean locked) {
        this.chatLocked = locked;
        plugin.getConfig().set("filter.chat-locked", locked);
        plugin.saveConfig();
        String msg = locked ? "&c&lChat has been locked." : "&a&lChat has been unlocked.";
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    public boolean isChatLocked() {
        return chatLocked;
    }

    private void startCacheDecay() {
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                slowChatCooldowns.entrySet().removeIf(e -> e.getValue() < now - 600_000L);
            }
        }.runTaskTimerAsynchronously(plugin, 400L, 400L);
    }

    private static FilterResult allow(String message) {
        return new FilterResult(false, message, null);
    }

    private static FilterResult block(String reason) {
        return new FilterResult(true, null, reason);
    }

    public static class FilterResult {
        private final boolean blocked;
        private final String filteredMessage;
        private final String reason;

        public FilterResult(boolean blocked, String filteredMessage, String reason) {
            this.blocked = blocked;
            this.filteredMessage = filteredMessage;
            this.reason = reason;
        }

        public boolean isBlocked() {
            return blocked;
        }

        public String getFilteredMessage() {
            return filteredMessage;
        }

        public String getReason() {
            return reason;
        }
    }
}
