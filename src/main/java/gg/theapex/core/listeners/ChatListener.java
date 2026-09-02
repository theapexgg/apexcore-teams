package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.RankDisplay;
import net.md_5.bungee.api.chat.*;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Apex public chat formatting (tag, level, clan, colored name) plus
 * {@code [item]} / {@code [inv]} / {@code [inventory]} showcase tokens.
 *
 * Runs at {@link EventPriority#HIGHEST} so NetworkCore can lock/slow first
 * without sending the line. NetworkCore must not own public chat when ApexCore is loaded.
 */
public class ChatListener implements Listener, CommandExecutor {

    private static final String SHOWCASE_CLICK = "/apexshowcase ";
    private static final String SHOWCASE_LEGACY = "/#showcase ";
    private static final String COLOR_CODES = "0123456789abcdefklmnorABCDEFKLMNOR";

    private final ApexCore plugin;

    private final Map<String, String> enchantNames = new HashMap<>();
    private final ConcurrentHashMap<UUID, AtomicLong> lastInvShowcase = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, String> rawChat = new ConcurrentHashMap<UUID, String>();
    private final TreeMap<Integer, String> romanMap = new TreeMap<>();

    public ChatListener(ApexCore plugin) {
        this.plugin = plugin;
        initEnchantNames();
        initRomanMap();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void captureRawChat(AsyncPlayerChatEvent e) {
        if (e.getPlayer() == null || e.getMessage() == null) return;
        rawChat.put(e.getPlayer().getUniqueId(), e.getMessage());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(final AsyncPlayerChatEvent e) {
        final Player sender = e.getPlayer();
        if (sender == null) return;

        String captured = rawChat.remove(sender.getUniqueId());
        String originalMsg = captured != null && !captured.isEmpty()
                ? captured
                : (e.getMessage() != null ? e.getMessage() : "");

        if (plugin.getPunishmentManager() != null && plugin.getPunishmentManager().isMuted(sender)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (sender.isOnline()) plugin.getPunishmentManager().tryBlockMutedChat(sender);
            });
            return;
        }

        final Set<Player> recipients = new HashSet<>(e.getRecipients());
        e.setCancelled(true);

        final String pendingMsg = originalMsg;

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!sender.isOnline()) return;

            String finalMsg = pendingMsg;
            if (plugin.getChatFilterManager() != null) {
                String allowed = plugin.getChatFilterManager().processOrDeny(sender, pendingMsg);
                if (allowed == null) return;
                finalMsg = allowed;
            }

            if (finalMsg.length() > 256 || finalMsg.isEmpty()) {
                sender.sendMessage(ChatColor.RED + "Message too long.");
                return;
            }

            if (sender.hasPermission("apex.chat.color")) {
                finalMsg = ChatColor.translateAlternateColorCodes('&', finalMsg);
            }
            sendJsonChat(sender, recipients, finalMsg);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        lastInvShowcase.remove(id);
        rawChat.remove(id);
        if (plugin.getChatFilterManager() != null) {
            plugin.getChatFilterManager().handleQuit(id);
        }
    }

    private void sendJsonChat(Player sender, Set<Player> recipients, String message) {
        final String bodyColor = ChatColor.translateAlternateColorCodes('&', resolveMessageColorLegacy(sender));
        final String prefix = ChatColor.DARK_GRAY + " \u00BB " + bodyColor;

        String snapshotId = null;
        if (containsInvToken(message) && plugin.getShowcaseManager() != null) {
            long now = System.currentTimeMillis();
            AtomicLong stamp = lastInvShowcase.computeIfAbsent(
                    sender.getUniqueId(), k -> new AtomicLong(0L));

            long prev = stamp.get();
            if (now - prev >= 7000L && stamp.compareAndSet(prev, now)) {
                try {
                    snapshotId = plugin.getShowcaseManager().createSnapshot(sender);
                } catch (Exception ex) {
                    plugin.getLogger().warning("[Chat] Inventory showcase failed: " + ex.getMessage());
                }
            }
        }

        TextComponent root = buildChatPrefixComponent(sender);
        appendLegacy(root, prefix);

        List<ShowcaseToken> tokens = findShowcaseTokens(message);
        int last = 0;
        for (int t = 0; t < tokens.size(); t++) {
            ShowcaseToken token = tokens.get(t);
            if (token.start > last) {
                appendLegacy(root, bodyColor + message.substring(last, token.start));
            }
            try {
                if ("item".equals(token.kind)) {
                    root.addExtra(buildItemComponent(sender));
                } else {
                    root.addExtra(buildInventoryComponent(sender, snapshotId));
                }
            } catch (Exception ex) {
                appendLegacy(root, bodyColor + message.substring(token.start, token.end));
                plugin.getLogger().warning("[Chat] Showcase token failed: " + ex.getMessage());
            }
            last = token.end;
        }
        if (last < message.length()) {
            appendLegacy(root, bodyColor + message.substring(last));
        }

        for (Player r : recipients) {
            if (r != null && r.isOnline()) {
                r.spigot().sendMessage(root);
            }
        }
        Bukkit.getConsoleSender().sendMessage(root.toLegacyText());
    }

    private static void appendLegacy(TextComponent root, String legacy) {
        if (legacy == null || legacy.isEmpty()) return;
        for (BaseComponent b : TextComponent.fromLegacyText(legacy)) {
            root.addExtra(b);
        }
    }

    private BaseComponent buildInventoryComponent(Player sender, String snapshotId) {
        TextComponent btn = new TextComponent("[Inventory]");

        if (snapshotId != null && !snapshotId.isEmpty()) {
            btn.setColor(net.md_5.bungee.api.ChatColor.GOLD);
            btn.setBold(true);
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatColor.YELLOW + "Click to view "
                            + sender.getName() + "'s inventory").create()));
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, SHOWCASE_CLICK + snapshotId));
        } else {
            btn.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);
            btn.setBold(false);
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatColor.RED + "Inventory preview is on cooldown.").create()));
        }

        return btn;
    }

    private BaseComponent buildItemComponent(Player sender) {
        ItemStack hand = sender.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            TextComponent none = new TextComponent("[No Item]");
            none.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);
            return none;
        }

        String iName = getItemName(hand);

        TextComponent open  = new TextComponent("[");
        TextComponent item  = new TextComponent(iName);
        TextComponent close = new TextComponent("]");
        open.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);
        item.setColor(net.md_5.bungee.api.ChatColor.AQUA);
        close.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);

        StringBuilder hov = new StringBuilder();
        hov.append(ChatColor.AQUA).append(iName).append("\n");

        Map<Enchantment, Integer> enchants = hand.getEnchantments();
        if (enchants != null && !enchants.isEmpty()) {
            for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                hov.append(ChatColor.GRAY)
                        .append(getCleanEnchantName(entry.getKey()))
                        .append(" ")
                        .append(toRoman(entry.getValue()))
                        .append("\n");
            }
        }

        if (hand.hasItemMeta() && hand.getItemMeta().hasLore()) {
            for (String line : hand.getItemMeta().getLore()) {
                hov.append(ChatColor.translateAlternateColorCodes('&', line)).append("\n");
            }
        }

        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(hov.toString()).create());
        open.setHoverEvent(hover);
        item.setHoverEvent(hover);
        close.setHoverEvent(hover);

        TextComponent combined = new TextComponent("");
        combined.addExtra(open);
        combined.addExtra(item);
        combined.addExtra(close);
        return combined;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onShadowCommand(PlayerCommandPreprocessEvent e) {
        if (e.getMessage() == null) return;
        String msg = e.getMessage();
        String id = null;
        if (startsWithIgnoreCase(msg, SHOWCASE_CLICK)) {
            id = msg.substring(SHOWCASE_CLICK.length()).trim();
        } else if (startsWithIgnoreCase(msg, SHOWCASE_LEGACY)) {
            id = msg.substring(SHOWCASE_LEGACY.length()).trim();
        } else {
            return;
        }

        e.setCancelled(true);
        openShowcase(e.getPlayer(), id);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        if (args.length < 1) return true;
        openShowcase((Player) sender, args[0]);
        return true;
    }

    private void openShowcase(Player p, String id) {
        if (p == null) return;
        if (id == null || id.isEmpty()) {
            p.sendMessage(ChatColor.RED + "Invalid showcase ID.");
            return;
        }

        Inventory snap = plugin.getShowcaseManager() != null
                ? plugin.getShowcaseManager().getSnapshot(id)
                : null;

        if (snap != null) {
            p.openInventory(snap);
        } else {
            p.sendMessage(ChatColor.RED + "This inventory preview has expired.");
        }
    }

    private String[] buildPrefixParts(Player p) {
        StringBuilder sb = new StringBuilder();

        if (plugin.getChatTagManager() != null) {
            String activeId = plugin.getChatTagManager().getActiveTagId(p);
            if (activeId != null && !activeId.equalsIgnoreCase("default")) {
                String display = plugin.getChatTagManager().getActiveTagDisplay(p);
                if (display != null && !display.trim().isEmpty()) {
                    sb.append(display.trim()).append(" ");
                }
            }
        }

        PlayerData data = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getData(p.getUniqueId()) : null;
        if (data != null) {
            int lvl = data.getProfileLevel();
            sb.append("&8[").append(getLevelColor(lvl)).append(lvl).append("&8] ");
        }

        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;
        if (clan != null) {
            sb.append(clan.getChatPrefix());
        }

        String nameColor = plugin.getChatTagManager() != null
                ? plugin.getChatTagManager().getNameColorLegacy(p)
                : "&7";

        String displayName = plugin.getNicknameManager() != null
                ? plugin.getNicknameManager().getDisplayName(p)
                : p.getName();
        return new String[] {
                ChatColor.translateAlternateColorCodes('&', sb.toString()),
                ChatColor.translateAlternateColorCodes('&', nameColor + displayName)
        };
    }

    private TextComponent buildChatPrefixComponent(Player p) {
        String[] parts = buildPrefixParts(p);
        TextComponent root = new TextComponent("");
        for (BaseComponent b : TextComponent.fromLegacyText(parts[0])) {
            root.addExtra(b);
        }

        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(buildPlayerInfoHover(p)).create());
        ClickEvent click = new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/msg " + p.getName() + " ");
        for (BaseComponent b : TextComponent.fromLegacyText(parts[1])) {
            b.setHoverEvent(hover);
            b.setClickEvent(click);
            root.addExtra(b);
        }
        return root;
    }

    private String buildPlayerInfoHover(Player p) {
        String display = plugin.getNicknameManager() != null
                ? plugin.getNicknameManager().getDisplayName(p)
                : p.getName();
        boolean nick = plugin.getNicknameManager() != null
                && plugin.getNicknameManager().hasNick(p)
                && !display.equalsIgnoreCase(p.getName());

        String nameColor = plugin.getChatTagManager() != null
                ? plugin.getChatTagManager().getNameColorLegacy(p)
                : "&7";

        StringBuilder sb = new StringBuilder();
        sb.append(nameColor).append(display).append('\n');
        if (nick) {
            sb.append(ApexTypography.MUTED).append("IGN ").append(ApexTypography.SEP_CHANNEL)
                    .append(ApexTypography.VALUE).append(p.getName()).append('\n');
        }
        sb.append('\n');

        sb.append(ApexTypography.MUTED).append("Rank ").append(ApexTypography.SEP_CHANNEL)
                .append(RankDisplay.formatFor(plugin, p)).append('\n');

        PlayerData data = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getData(p.getUniqueId()) : null;
        if (data != null) {
            int lvl = data.getProfileLevel();
            sb.append(ApexTypography.MUTED).append("Level ").append(ApexTypography.SEP_CHANNEL)
                    .append(getLevelColor(lvl)).append(lvl).append('\n');
            sb.append(ApexTypography.MUTED).append("Kills ").append(ApexTypography.SEP_CHANNEL)
                    .append("&a").append(formatInt(data.getKills()))
                    .append(' ').append(ApexTypography.SEP_META)
                    .append(ApexTypography.MUTED).append("Deaths ").append(ApexTypography.SEP_CHANNEL)
                    .append("&c").append(formatInt(data.getDeaths())).append('\n');
            sb.append(ApexTypography.MUTED).append("KDR ").append(ApexTypography.SEP_CHANNEL)
                    .append("&e").append(String.format(Locale.US, "%.2f", data.getKDR())).append('\n');

            int streak = data.getCurrentStreak();
            int best = data.getBestStreak();
            sb.append(ApexTypography.MUTED).append("Streak ").append(ApexTypography.SEP_CHANNEL)
                    .append("&6").append(streak);
            if (best > 0) {
                sb.append(' ').append(ApexTypography.SEP_META)
                        .append(ApexTypography.MUTED).append("best ")
                        .append("&e").append(best);
            }
            sb.append('\n');

            if (data.getBounty() > 0.0D) {
                sb.append(ApexTypography.MUTED).append("Bounty ").append(ApexTypography.SEP_CHANNEL)
                        .append("&c$").append(formatInt((long) data.getBounty())).append('\n');
            }
        }

        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;
        if (clan != null) {
            String clanColor = clan.getNametagColorCode() != null ? "&" + clan.getNametagColorCode() : "&e";
            sb.append(ApexTypography.MUTED).append("Team ").append(ApexTypography.SEP_CHANNEL)
                    .append(clanColor).append(clan.getName());
            String tag = clan.getTag();
            if (tag != null && !tag.trim().isEmpty()) {
                sb.append(" &8[").append(clanColor).append(tag.trim().toUpperCase(Locale.ROOT)).append("&8]");
            }
            sb.append('\n');
        }

        sb.append('\n').append("&8Click to message");
        return ChatUtil.color(sb.toString());
    }

    private static String formatInt(long n) {
        return String.format(Locale.US, "%,d", n);
    }

    private boolean containsInvToken(String msg) {
        if (msg == null) return false;
        List<ShowcaseToken> tokens = findShowcaseTokens(msg);
        for (int i = 0; i < tokens.size(); i++) {
            String kind = tokens.get(i).kind;
            if ("inv".equals(kind) || "inventory".equals(kind)) return true;
        }
        return false;
    }

    private static List<ShowcaseToken> findShowcaseTokens(String message) {
        List<ShowcaseToken> found = new ArrayList<ShowcaseToken>();
        if (message == null || message.isEmpty()) return found;

        int i = 0;
        while (i < message.length()) {
            int open = indexOfOpenBracket(message, i);
            if (open < 0) break;
            int close = indexOfCloseBracket(message, open + 1);
            if (close < 0) break;

            String inner = stripColorCodes(message.substring(open + 1, close)).trim();
            String kind = inner.toLowerCase(Locale.ROOT);
            if ("item".equals(kind) || "inv".equals(kind) || "inventory".equals(kind)) {
                found.add(new ShowcaseToken(open, close + 1, kind));
                i = close + 1;
            } else {
                i = open + 1;
            }
        }
        return found;
    }

    private static int indexOfOpenBracket(String message, int from) {
        for (int i = from; i < message.length(); i++) {
            if (isColorCode(message, i)) {
                i++;
                continue;
            }
            if (message.charAt(i) == '[') return i;
        }
        return -1;
    }

    private static int indexOfCloseBracket(String message, int from) {
        for (int i = from; i < message.length(); i++) {
            if (isColorCode(message, i)) {
                i++;
                continue;
            }
            if (message.charAt(i) == ']') return i;
        }
        return -1;
    }

    private static boolean isColorCode(String message, int index) {
        if (index + 1 >= message.length()) return false;
        char marker = message.charAt(index);
        if (marker != '&' && marker != ChatColor.COLOR_CHAR) return false;
        return COLOR_CODES.indexOf(message.charAt(index + 1)) >= 0;
    }

    private static String stripColorCodes(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            if (isColorCode(value, i)) {
                i++;
                continue;
            }
            out.append(value.charAt(i));
        }
        return out.toString();
    }

    private static final class ShowcaseToken {
        final int start;
        final int end;
        final String kind;

        ShowcaseToken(int start, int end, String kind) {
            this.start = start;
            this.end = end;
            this.kind = kind;
        }
    }

    private static boolean startsWithIgnoreCase(String value, String prefix) {
        return value.length() >= prefix.length()
                && value.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private String getLevelColor(int level) {
        if (level >= 100) return "&c";
        if (level >= 75)  return "&d";
        if (level >= 50)  return "&b";
        if (level >= 30)  return "&a";
        if (level >= 10)  return "&6";
        return "&7";
    }

    private String resolveMessageColorLegacy(Player player) {
        String configured = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getChatColor(player.getUniqueId())
                : "&f";
        if (configured == null || configured.isEmpty()) return "&f";
        if (isStaffOnlyChatColor(configured)) {
            return isStaff(player) ? configured : "&f";
        }
        if (!hasPremiumChatColorAccess(player) && !isStaff(player)) return "&f";
        return configured;
    }

    private static boolean isStaffOnlyChatColor(String legacyCode) {
        return "&c".equalsIgnoreCase(legacyCode);
    }

    private static boolean isStaff(Player player) {
        return player.hasPermission("apex.staff") || player.hasPermission("apex.admin");
    }

    private boolean hasPremiumChatColorAccess(Player player) {
        return player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.chatcolor");
    }

    private String getItemName(ItemStack item) {
        if (item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            return ChatColor.translateAlternateColorCodes('&', item.getItemMeta().getDisplayName());
        }
        String type = (item == null ? "AIR" : item.getType().name())
                .replace("_", " ").toLowerCase(Locale.ROOT);
        char[] chars = type.toCharArray();
        boolean found = false;
        for (int i = 0; i < chars.length; i++) {
            if (!found && Character.isLetter(chars[i])) {
                chars[i] = Character.toUpperCase(chars[i]);
                found = true;
            } else if (Character.isWhitespace(chars[i])) {
                found = false;
            }
        }
        return String.valueOf(chars);
    }

    private String getCleanEnchantName(Enchantment ench) {
        if (ench == null) return "Unknown";
        String mapped = enchantNames.get(ench.getName());
        return mapped != null ? mapped : capitalizeFully(ench.getName());
    }

    private String capitalizeFully(String name) {
        if (name == null || name.isEmpty()) return "";
        String[] parts = name.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }

    private String toRoman(int number) {
        if (number <= 0) return "0";
        if (number > 10) return String.valueOf(number);
        Integer l = romanMap.floorKey(number);
        if (l == null) return String.valueOf(number);
        if (number == l) return romanMap.get(number);
        return romanMap.get(l) + toRoman(number - l);
    }

    private void initEnchantNames() {
        enchantNames.put("DAMAGE_ALL",               "Sharpness");
        enchantNames.put("DAMAGE_ARTHROPODS",         "Bane of Arthropods");
        enchantNames.put("DAMAGE_UNDEAD",             "Smite");
        enchantNames.put("DIG_SPEED",                 "Efficiency");
        enchantNames.put("DURABILITY",                "Unbreaking");
        enchantNames.put("THORNS",                    "Thorns");
        enchantNames.put("FIRE_ASPECT",               "Fire Aspect");
        enchantNames.put("KNOCKBACK",                 "Knockback");
        enchantNames.put("LOOT_BONUS_BLOCKS",         "Fortune");
        enchantNames.put("LOOT_BONUS_MOBS",           "Looting");
        enchantNames.put("OXYGEN",                    "Respiration");
        enchantNames.put("PROTECTION_ENVIRONMENTAL",  "Protection");
        enchantNames.put("PROTECTION_EXPLOSIONS",     "Blast Protection");
        enchantNames.put("PROTECTION_FALL",           "Feather Falling");
        enchantNames.put("PROTECTION_FIRE",           "Fire Protection");
        enchantNames.put("PROTECTION_PROJECTILE",     "Projectile Protection");
        enchantNames.put("SILK_TOUCH",                "Silk Touch");
        enchantNames.put("WATER_WORKER",              "Aqua Affinity");
        enchantNames.put("ARROW_FIRE",                "Flame");
        enchantNames.put("ARROW_DAMAGE",              "Power");
        enchantNames.put("ARROW_KNOCKBACK",           "Punch");
        enchantNames.put("ARROW_INFINITE",            "Infinity");
        enchantNames.put("LUCK",                      "Luck of the Sea");
        enchantNames.put("LURE",                      "Lure");
        enchantNames.put("DEPTH_STRIDER",             "Depth Strider");
    }

    private void initRomanMap() {
        romanMap.put(10, "X");
        romanMap.put(9,  "IX");
        romanMap.put(5,  "V");
        romanMap.put(4,  "IV");
        romanMap.put(1,  "I");
    }
}
