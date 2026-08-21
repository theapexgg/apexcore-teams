package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.ChatFilterManager;
import gg.theapex.core.utils.ChatUtil;
import net.md_5.bungee.api.chat.*;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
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
 * Apex public chat formatting (tag, level, clan, rank, name) plus
 * {@code [item]} / {@code [inv]} showcase tokens.
 */
public class ChatListener implements Listener {

    private final ApexCore plugin;

    private final Map<String, String> enchantNames = new HashMap<>();
    private final ConcurrentHashMap<UUID, AtomicLong> lastInvShowcase = new ConcurrentHashMap<>();
    private final TreeMap<Integer, String> romanMap = new TreeMap<>();

    public ChatListener(ApexCore plugin) {
        this.plugin = plugin;
        initEnchantNames();
        initRomanMap();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(final AsyncPlayerChatEvent e) {
        final Player sender = e.getPlayer();
        if (sender == null) return;

        final String originalMsg = e.getMessage() == null ? "" : e.getMessage();

        if (plugin.getPunishmentManager() != null && plugin.getPunishmentManager().isMuted(sender)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (sender.isOnline()) plugin.getPunishmentManager().tryBlockMutedChat(sender);
            });
            return;
        }

        final Set<Player> recipients = new HashSet<>(e.getRecipients());
        e.setCancelled(true);

        final boolean networkCoreChat = Bukkit.getPluginManager().isPluginEnabled("NetworkCore");

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!sender.isOnline()) return;

            String finalMsg = originalMsg;
            if (!networkCoreChat && plugin.getChatFilterManager() != null) {
                ChatFilterManager.FilterResult filtered = plugin.getChatFilterManager().process(sender, originalMsg);
                if (filtered.isBlocked()) {
                    if (filtered.getReason() != null) {
                        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', filtered.getReason()));
                    }
                    return;
                }
                if (filtered.getFilteredMessage() != null) {
                    finalMsg = filtered.getFilteredMessage();
                }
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
        lastInvShowcase.remove(e.getPlayer().getUniqueId());
    }

    private void sendJsonChat(Player sender, Set<Player> recipients, String message) {
        final String prefix = ChatColor.DARK_GRAY + " \u00BB "
                + ChatColor.translateAlternateColorCodes('&', resolveMessageColorLegacy(sender));

        String snapshotId = null;
        final boolean needsInv = containsToken(message, "[inv]") || containsToken(message, "[inventory]");

        if (needsInv && plugin.getShowcaseManager() != null) {
            long now = System.currentTimeMillis();
            AtomicLong stamp = lastInvShowcase.computeIfAbsent(
                    sender.getUniqueId(), k -> new AtomicLong(0L));

            long prev = stamp.get();
            if (now - prev >= 7000L && stamp.compareAndSet(prev, now)) {
                snapshotId = plugin.getShowcaseManager().createSnapshot(sender);
            }
        }

        TextComponent root = buildChatPrefixComponent(sender);
        for (BaseComponent b : TextComponent.fromLegacyText(prefix)) {
            root.addExtra(b);
        }

        String[] parts = message.split(" ");
        for (int i = 0; i < parts.length; i++) {
            String word = parts[i];

            if (word.equalsIgnoreCase("[inv]") || word.equalsIgnoreCase("[inventory]")) {
                root.addExtra(buildInventoryComponent(sender, snapshotId));
            } else if (word.equalsIgnoreCase("[item]")) {
                root.addExtra(buildItemComponent(sender));
            } else {
                root.addExtra(new TextComponent(word));
            }

            if (i < parts.length - 1) {
                root.addExtra(new TextComponent(" "));
            }
        }

        for (Player r : recipients) {
            if (r != null && r.isOnline()) {
                r.spigot().sendMessage(root);
            }
        }
        Bukkit.getConsoleSender().sendMessage(root.toLegacyText());
    }

    private BaseComponent buildInventoryComponent(Player sender, String snapshotId) {
        TextComponent btn = new TextComponent("[Inventory]");

        if (snapshotId != null && !snapshotId.isEmpty()) {
            btn.setColor(net.md_5.bungee.api.ChatColor.GOLD);
            btn.setBold(true);
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatColor.YELLOW + "Click to view "
                            + sender.getName() + "'s inventory").create()));
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/#showcase " + snapshotId));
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

    @EventHandler
    public void onShadowCommand(PlayerCommandPreprocessEvent e) {
        if (e.getMessage() == null || !e.getMessage().startsWith("/#showcase ")) return;

        e.setCancelled(true);
        String id = e.getMessage().substring("/#showcase ".length()).trim();
        Player p = e.getPlayer();

        if (id.isEmpty()) {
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
            String clanColor = clan.getNametagColorCode() != null ? "&" + clan.getNametagColorCode() : "&7";
            sb.append("&8[").append(clanColor).append(clan.getName()).append("&8] ");
        }

        String rankPart = plugin.getChatTagManager() != null
                ? plugin.getChatTagManager().getVaultPrefix(p) : null;
        String nameColor = "&7";

        if (rankPart != null && !rankPart.trim().isEmpty()) {
            String trimmed = rankPart.trim();
            sb.append(trimmed);
            if (!trimmed.endsWith(" ")) sb.append(" ");

            String translatedRank = ChatColor.translateAlternateColorCodes('&', rankPart);
            String lastColors = ChatColor.getLastColors(translatedRank);
            if (lastColors != null && !lastColors.isEmpty()) {
                nameColor = lastColors.replace(ChatColor.COLOR_CHAR, '&');
            }
        }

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

        StringBuilder sb = new StringBuilder();
        sb.append("&f&l").append(display).append('\n');
        if (nick) {
            sb.append("&7IGN &8» &f").append(p.getName()).append('\n');
        }
        sb.append('\n');

        PlayerData data = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getData(p.getUniqueId()) : null;
        if (data != null) {
            int lvl = data.getProfileLevel();
            sb.append("&7Level &8» ").append(getLevelColor(lvl)).append(lvl).append('\n');
            sb.append("&7Kills &8» &a").append(formatInt(data.getKills()))
                    .append(" &8· &7Deaths &8» &c").append(formatInt(data.getDeaths())).append('\n');
            sb.append("&7KDR &8» &e").append(String.format(Locale.US, "%.2f", data.getKDR())).append('\n');

            int streak = data.getCurrentStreak();
            int best = data.getBestStreak();
            sb.append("&7Streak &8» &6").append(streak);
            if (best > 0) {
                sb.append(" &8(&7best &e").append(best).append("&8)");
            }
            sb.append('\n');

            if (data.getBounty() > 0.0D) {
                sb.append("&7Bounty &8» &c$").append(formatInt((long) data.getBounty())).append('\n');
            }
        }

        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;
        if (clan != null) {
            String clanColor = clan.getNametagColorCode() != null ? "&" + clan.getNametagColorCode() : "&e";
            sb.append("&7Team &8» ").append(clanColor).append(clan.getName());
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

    private boolean containsToken(String msg, String token) {
        if (msg == null || token == null) return false;
        return msg.toLowerCase(Locale.ROOT).contains(token.toLowerCase(Locale.ROOT));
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
        if (!hasPremiumChatColorAccess(player)) return "&f";
        return configured == null || configured.isEmpty() ? "&f" : configured;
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
