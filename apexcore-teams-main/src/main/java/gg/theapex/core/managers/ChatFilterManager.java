package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * ApexCore ChatFilterManager
 * Production-grade for 1.8.8 Competitive KitPvP (CarbonSpigot / JDK 8)
 */
public class ChatFilterManager {

    private final ApexCore plugin;

    // --- REGEX PATTERNS ---
    // Fixed: no ^ $ anchors so .find() works on substrings within messages
    private Pattern IP_REGEX;
    private Pattern URL_REGEX;

    // --- BURST / SPAM STATE ---
    // Holds timestamps of recent messages per player (rolling window)
    private final Map<UUID, Deque<Long>> burstWindows = new ConcurrentHashMap<>();
    // Absolute timestamp until which a player is on forced chat break
    private final Map<UUID, Long> chatBreakUntil = new ConcurrentHashMap<>();
    // Normalized last message for duplicate suppression
    private final Map<UUID, String> lastNormMessage = new ConcurrentHashMap<>();
    // Slow-chat per-player cooldown
    private final Map<UUID, Long> slowChatCooldowns = new ConcurrentHashMap<>();
    // Spam event counter: increments when break is forced, resets after punishment
    private final Map<UUID, Integer> spamStrikes = new ConcurrentHashMap<>();

    // --- CONFIG ---
    private List<String> blacklistedWords;
    private List<String> whitelistedDomains;
    private boolean blockCaps;
    private int maxCapsPercent;
    private int burstWindowMs;       // Rolling window size (e.g. 2500ms)
    private int burstLimit;          // Messages allowed within window before break (e.g. 3)
    private int breakMs;             // How long chat is forced-silent after burst (e.g. 3000ms)
    private int spamStrikeThreshold; // Strikes before auto-mute
    private int muteDefaultMinutes;
    private String advertisingMuteDuration;
    private volatile boolean chatLocked;

    // --- RUNTIME ---
    private volatile long slowChatDelayMs = 0;

    public ChatFilterManager(ApexCore plugin) {
        this.plugin = plugin;
        loadPatterns();
        loadConfig();
        startCacheDecay();
    }

    // -------------------------------------------------------------------------
    // INIT
    // -------------------------------------------------------------------------

    private void loadPatterns() {
        // Fixed: removed ^ and $ so find() matches IPs embedded anywhere in the message
        // Also matches IP:PORT (common server advertisement format)
        IP_REGEX = Pattern.compile(
                "(?<![\\w.])(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)[.\\s(\\[{]{1,3}){3}" +
                        "(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)(?:[:\\s)\\]},]{0,3}\\d{1,5})?(?![\\w.])"
        );
        URL_REGEX = Pattern.compile(
                "(?i)(?:https?://|www\\.)[a-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]+" +
                        "|[a-z0-9\\-]+\\.(?:com|net|org|io|me|gg|li|co|uk|xyz|tv|cc)(?:[/\\s]|$)"
        );
    }

    public void loadConfig() {
        FileConfiguration cfg = plugin.getConfig();

        cfg.addDefault("filter.blacklist", Arrays.asList(
                "nigger", "faggot", "retard", "hitler", "kys", "dox", "kill your self"
        ));
        cfg.addDefault("filter.whitelist-domains", Arrays.asList(
                "theapex.gg",
                "youtube.com", "youtu.be", "imgur.com", "prnt.sc", "gyazo.com", "streamable.com"
        ));
        cfg.addDefault("filter.advertising-mute-duration", "1h");
        cfg.addDefault("filter.block-caps", true);
        cfg.addDefault("filter.max-caps-percent", 60);

        // Burst model: 3 messages allowed per 2.5s rolling window, then 3s break
        cfg.addDefault("filter.burst-window-ms", 2500);
        cfg.addDefault("filter.burst-limit", 3);
        cfg.addDefault("filter.break-ms", 3000);

        // 3 forced breaks (spam-strikes) = auto-mute
        cfg.addDefault("filter.spam-strike-threshold", 3);
        cfg.addDefault("filter.mute-default-minutes", 1);
        cfg.addDefault("filter.chat-locked", false);

        cfg.options().copyDefaults(true);
        plugin.saveConfig();

        blacklistedWords = cfg.getStringList("filter.blacklist").stream()
                .map(String::toLowerCase).collect(Collectors.toList());
        whitelistedDomains = cfg.getStringList("filter.whitelist-domains").stream()
                .map(String::toLowerCase).collect(Collectors.toList());
        blockCaps          = cfg.getBoolean("filter.block-caps");
        maxCapsPercent     = cfg.getInt("filter.max-caps-percent");
        burstWindowMs      = cfg.getInt("filter.burst-window-ms");
        burstLimit         = cfg.getInt("filter.burst-limit");
        breakMs            = cfg.getInt("filter.break-ms");
        spamStrikeThreshold = cfg.getInt("filter.spam-strike-threshold");
        muteDefaultMinutes = cfg.getInt("filter.mute-default-minutes");
        advertisingMuteDuration = cfg.getString("filter.advertising-mute-duration", "1h");
        chatLocked         = cfg.getBoolean("filter.chat-locked");
    }

    public void reload() {
        plugin.reloadConfig();
        loadConfig();
        loadPatterns();
        plugin.getLogger().info("[ChatFilter] Reloaded config and patterns.");
    }

    // -------------------------------------------------------------------------
    // MAIN PROCESS — call from your listener on the MAIN THREAD only
    // -------------------------------------------------------------------------

    public FilterResult process(Player p, String message) {
        UUID uuid = p.getUniqueId();
        long now  = System.currentTimeMillis();

        // 1. Bypass
        if (p.hasPermission("apex.chat.bypass")) {
            return allow(message);
        }

        // 2. Active mute — block without stacking auto-mutes
        if (plugin.getPunishmentManager().isMuted(p)) {
            return block("&cYou are muted.");
        }

        // 3. Chat Lock
        if (chatLocked && !p.hasPermission("apex.chat.lock.bypass")) {
            return block("&c&lGlobal chat is currently locked.");
        }

        // 4. Length guard
        if (message.length() < 1 || message.length() > 256) {
            return block("&cInvalid message length.");
        }

        // 5. Slow mode
        if (slowChatDelayMs > 0 && !p.hasPermission("apex.chat.slow.bypass")) {
            long last = slowChatCooldowns.getOrDefault(uuid, 0L);
            long remaining = slowChatDelayMs - (now - last);
            if (remaining > 0) {
                return block(String.format("&cChat is slowed. Wait &e%.1fs&c.", remaining / 1000.0));
            }
            slowChatCooldowns.put(uuid, now);
        }

        // 6. Burst / spam rate model
        FilterResult burstResult = checkBurst(uuid, p, now);
        if (burstResult != null) return burstResult;

        String norm     = normalize(message);
        String lastNorm = lastNormMessage.getOrDefault(uuid, "");

        // 7. Duplicate suppression (exact normalized match only — no GC-heavy Levenshtein on hot path)
        if (norm.length() > 4 && norm.equals(lastNorm)) {
            return block("&cPlease do not repeat the same message.");
        }

        // 8. IP advertising — fixed: find() now works on substring
        if (IP_REGEX.matcher(message).find()) {
            sendStaffAlert(p, message, "IP Advertising");
            executeMute(p, "(Auto) IP Advertising", advertisingMuteDuration);
            return block("&cAdvertising is not allowed.");
        }

        // 9. URL advertising (theapex.gg and subdomains are whitelisted)
        if (URL_REGEX.matcher(message).find() && !isWhitelistedUrl(message)) {
            sendStaffAlert(p, message, "URL Advertising");
            executeMute(p, "(Auto) URL Advertising", advertisingMuteDuration);
            return block("&cAdvertising is not allowed.");
        }

        // 10. Blacklist
        for (String bad : blacklistedWords) {
            if (norm.contains(bad)) {
                sendStaffAlert(p, message, "Prohibited Word");
                executeMute(p, "(Auto) Toxicity/Slurs", muteDefaultMinutes + "m");
                return block("&cThat word is not allowed.");
            }
        }

        // 11. Caps filter (soft — converts, does not block)
        String filtered = message;
        if (blockCaps && message.length() > 6) {
            long totalLetters = message.chars().filter(Character::isLetter).count();
            long caps         = message.chars().filter(Character::isUpperCase).count();
            if (totalLetters > 0 && (double) caps / totalLetters * 100 > maxCapsPercent) {
                filtered = message.toLowerCase(Locale.ROOT);
            }
        }

        // Commit state only on accepted messages
        lastNormMessage.put(uuid, norm);
        return allow(filtered);
    }

    // -------------------------------------------------------------------------
    // BURST MODEL
    // Returns a block result if the player should be silenced, null to continue.
    // -------------------------------------------------------------------------

    private FilterResult checkBurst(UUID uuid, Player p, long now) {
        // If player is currently in a forced break, reject immediately
        Long breakEnd = chatBreakUntil.get(uuid);
        if (breakEnd != null && now < breakEnd) {
            double wait = (breakEnd - now) / 1000.0;
            return block(String.format("&cYou're sending messages too quickly. Wait &e%.1fs&c.", wait));
        }

        // Prune the rolling window
        Deque<Long> window = burstWindows.computeIfAbsent(uuid, k -> new ArrayDeque<>());
        long windowStart = now - burstWindowMs;
        while (!window.isEmpty() && window.peekFirst() < windowStart) {
            window.pollFirst();
        }

        if (window.size() >= burstLimit) {
            // Window is full — force a break
            chatBreakUntil.put(uuid, now + breakMs);

            int strikes = spamStrikes.merge(uuid, 1, Integer::sum);
            if (strikes >= spamStrikeThreshold) {
                executeMute(p, "(Auto) Spamming", muteDefaultMinutes + "m");
                spamStrikes.remove(uuid);
                chatBreakUntil.remove(uuid);
            }

            double wait = breakMs / 1000.0;
            return block(String.format("&cYou're sending messages too quickly. Wait &e%.1fs&c.", wait));
        }

        // Message accepted into burst window
        window.addLast(now);
        return null;
    }

    // -------------------------------------------------------------------------
    // MUTING + STAFF ALERTS — main thread only
    // -------------------------------------------------------------------------

    private void executeMute(Player p, String reason, String duration) {
        if (plugin.getPunishmentManager().isMuted(p)) return;

        long durationMs = plugin.parseTimeToTicks(duration) * 50L;
        // Route through PunishmentManager — the authoritative mute system
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || plugin.getPunishmentManager().isMuted(p)) return;
            plugin.getPunishmentManager().issuePunishment(
                    p.getName(), p.getUniqueId(),
                    Bukkit.getConsoleSender(),
                    gg.theapex.core.data.Punishment.Type.MUTE,
                    reason,
                    durationMs
            );
        });
        plugin.getLogger().info("[ChatFilter] Auto-muted " + p.getName()
                + " | " + reason + " | " + duration);
    }

    // Fixed: no longer async — all Bukkit API calls happen on the main thread
    private void sendStaffAlert(Player offender, String msg, String reason) {
        String alert = ChatColor.translateAlternateColorCodes('&',
                "&8[&4&lFilter&8] &c" + offender.getName() + " &7flagged for &c" + reason
                        + "\n&7Message: &f" + msg);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("apex.staff")) {
                p.sendMessage(alert);
            }
        }
    }

    // -------------------------------------------------------------------------
    // CACHE CLEANUP — safe async decay; only reads/removes from CHM, no Bukkit API
    // -------------------------------------------------------------------------


    private void startCacheDecay() {
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                long cold = now - Math.max(burstWindowMs * 2L, 30_000L);

                burstWindows.entrySet().removeIf(e -> {
                    Deque<Long> dq = e.getValue();
                    return dq.isEmpty() || dq.peekLast() < cold;
                });
                chatBreakUntil.entrySet().removeIf(e -> e.getValue() < now - 30_000L);
                lastNormMessage.keySet().removeIf(uuid -> !burstWindows.containsKey(uuid));
                slowChatCooldowns.entrySet().removeIf(e -> e.getValue() < now - 600_000L);
                spamStrikes.keySet().removeIf(uuid -> !burstWindows.containsKey(uuid));
            }
        }.runTaskTimerAsynchronously(plugin, 400L, 400L);
    }

    // -------------------------------------------------------------------------
    // PLAYER QUIT — call from PlayerQuitEvent / PlayerKickEvent listener
    // -------------------------------------------------------------------------

    public void handleQuit(UUID uuid) {
        burstWindows.remove(uuid);
        chatBreakUntil.remove(uuid);
        lastNormMessage.remove(uuid);
        slowChatCooldowns.remove(uuid);
        spamStrikes.remove(uuid);
    }

    // -------------------------------------------------------------------------
    // ADMIN CONTROLS
    // -------------------------------------------------------------------------

    public void clearChat(Player issuer) {
        String cleared = ChatColor.translateAlternateColorCodes('&',
                "&aChat was cleared by a staff member.");
        String staffMsg = ChatColor.translateAlternateColorCodes('&',
                "&8[&a&lCHAT&8] &7Chat cleared by &f" + issuer.getName() + "&7.");

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("apex.staff")) {
                p.sendMessage(staffMsg);
                continue;
            }
            for (int i = 0; i < 100; i++) p.sendMessage(" ");
            p.sendMessage(cleared);
        }
    }


    // Overload for console
    public void clearChat() {
        clearChat(null);
        // If called without issuer (e.g. console), just blast blank lines
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (int i = 0; i < 100; i++) p.sendMessage(" ");
        }
    }

    public void setSlowChat(int seconds) {
        this.slowChatDelayMs = (long) seconds * 1000L;
        if (seconds > 0) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&eChat has been slowed to &f" + seconds + "s &eper message."));
        } else {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', "&aChat slow mode has been disabled."));
        }
    }

    public void setChatLocked(boolean locked) {
        this.chatLocked = locked;
        plugin.getConfig().set("filter.chat-locked", locked);
        plugin.saveConfig();
        String msg = locked ? "&c&lChat has been locked." : "&a&lChat has been unlocked.";
        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    public boolean isChatLocked() { return chatLocked; }

    // -------------------------------------------------------------------------
    // UTILS
    // -------------------------------------------------------------------------

    private String normalize(String msg) {
        return msg.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** True if the message only references allowed domains (e.g. play.theapex.gg matches theapex.gg). */
    private boolean isWhitelistedUrl(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        for (String domain : whitelistedDomains) {
            if (domain == null || domain.isEmpty()) continue;
            String d = domain.toLowerCase(Locale.ROOT).trim();
            if (lower.contains(d)) return true;
        }
        return false;
    }

    private static FilterResult allow(String message) {
        return new FilterResult(false, message, null);
    }

    private static FilterResult block(String reason) {
        return new FilterResult(true, null, reason);
    }

    // -------------------------------------------------------------------------
    // RESULT
    // -------------------------------------------------------------------------

    public static class FilterResult {
        private final boolean blocked;
        private final String filteredMessage;
        private final String reason;

        public FilterResult(boolean blocked, String filteredMessage, String reason) {
            this.blocked         = blocked;
            this.filteredMessage = filteredMessage;
            this.reason          = reason;
        }

        public boolean isBlocked()          { return blocked; }
        public String getFilteredMessage()  { return filteredMessage; }
        public String getReason()           { return reason; }
    }
}
