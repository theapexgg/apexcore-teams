package gg.theapex.core.utils;

import gg.theapex.core.ApexCore;
import me.clip.placeholderapi.PlaceholderAPI;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Locale;
import java.util.UUID;

/**
 * One palette for tab, chat IGN, hover, {@code /ranks}, and {@code /stats}.
 * Rank identity is the color; the word lives on hover / stats.
 */
public final class RankDisplay {

    /**
     * Staff, then creator, then paid. Famous must sit above APEX so inherited
     * donor perks do not steal the yellow name.
     */
    private static final String[] DISPLAY_PRIORITY = {
            "owner", "admin", "moderator", "mod",
            "admmin", "operator",
            "famous", "partner",
            "toxicrank",
            "apex", "serpent", "vanguard", "warrior"
    };

    private RankDisplay() {}

    /**
     * IGN color: {@code /rankcolor} override if allowed, else this group's color,
     * else trailing color on the Vault prefix.
     */
    public static String nameColorLegacy(ApexCore plugin, Player player) {
        if (player != null && plugin != null && plugin.getPlayerDataManager() != null) {
            String override = plugin.getPlayerDataManager().getRankColor(player.getUniqueId());
            if (isUsableOverride(player, override)) {
                String normalized = RankPrefixUtil.normalizeAmpersandColor(override);
                if (normalized != null) return normalized;
            }
        }
        String fromGroup = colorForGroup(resolveGroup(player));
        if (fromGroup != null) return fromGroup;
        return lastColorFromVault(plugin, player);
    }

    /** Colored rank title for hover (override tints the word except TOXIC). */
    public static String formatFor(ApexCore plugin, Player player) {
        String group = resolveGroup(player);
        String id = normalizeGroup(group);
        if ("toxicrank".equals(id)) {
            return format(group);
        }
        String color = nameColorLegacy(plugin, player);
        return color + labelForGroup(group);
    }

    /** Colored rank title from group id (no personal override). */
    public static String format(String groupId) {
        String id = normalizeGroup(groupId);
        if ("toxicrank".equals(id)) {
            return "&2&lT&a&lO&f&lX&a&lI&2&lC";
        }
        String color = colorForGroup(id);
        if (color == null) color = "&7";
        return color + labelForGroup(id);
    }

    public static String formatFor(ApexCore plugin, UUID uuid) {
        if (uuid == null) return format("default");
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return format(resolveGroup(online));
        return format(vaultPrimary(Bukkit.getOfflinePlayer(uuid)));
    }

    /**
     * Display rank. Creator ranks (Famous / Media) beat inherited paid ranks,
     * so a Famous player who inherits APEX does not show as gold APEX.
     */
    public static String resolveGroup(Player player) {
        if (player == null) return "default";
        for (int i = 0; i < DISPLAY_PRIORITY.length; i++) {
            String id = DISPLAY_PRIORITY[i];
            if (inGroup(player, id)) return id;
        }
        if (hasPapi() && Bukkit.isPrimaryThread()) {
            try {
                String highest = PlaceholderAPI.setPlaceholders(player, "%luckperms_highest_group_by_weight%");
                if (highest != null && !highest.isEmpty() && highest.indexOf('%') < 0) {
                    return highest;
                }
            } catch (Throwable ignored) {
            }
        }
        String primary = vaultPrimary(player);
        return primary != null ? primary : "default";
    }

    /**
     * Default name color for a LuckPerms group. Null if unknown
     * (caller should fall back to Vault trailing color).
     */
    public static String colorForGroup(String groupId) {
        String id = normalizeGroup(groupId);
        if ("owner".equals(id)) return "&4&o";
        if ("admin".equals(id)) return "&c&o";
        if ("moderator".equals(id) || "mod".equals(id)) return "&3&o";
        if ("apex".equals(id)) return "&6";
        if ("serpent".equals(id)) return "&a";
        if ("vanguard".equals(id)) return "&d";
        if ("warrior".equals(id)) return "&b";
        if ("famous".equals(id)) return "&f";
        if ("partner".equals(id)) return "&5";
        if ("admmin".equals(id) || "operator".equals(id)) return "&6&l";
        if ("toxicrank".equals(id)) return "&2";
        if ("default".equals(id) || "_default_".equals(id) || "player".equals(id) || id.isEmpty()) {
            return "&7";
        }
        return null;
    }

    public static String labelForGroup(String groupId) {
        String id = normalizeGroup(groupId);
        if ("owner".equals(id)) return "Owner";
        if ("admin".equals(id)) return "Admin";
        if ("moderator".equals(id) || "mod".equals(id)) return "Moderator";
        if ("apex".equals(id)) return "APEX";
        if ("serpent".equals(id)) return "Serpent";
        if ("vanguard".equals(id)) return "Vanguard";
        if ("warrior".equals(id)) return "Warrior";
        if ("famous".equals(id)) return "Famous";
        if ("partner".equals(id)) return "Media";
        if ("admmin".equals(id) || "operator".equals(id)) return "Operator";
        if ("toxicrank".equals(id)) return "TOXIC";
        if ("default".equals(id) || "_default_".equals(id) || "player".equals(id) || id.isEmpty()) {
            return "Player";
        }
        if (id.length() == 1) {
            return id.toUpperCase(Locale.ROOT);
        }
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }

    public static boolean isUsableOverride(Player player, String override) {
        String n = RankPrefixUtil.normalizeAmpersandColor(override);
        if (n == null) return false;
        if (!RankPrefixUtil.isStaffLockedNameColor(n)) return true;
        return player != null
                && (player.hasPermission("apex.staff") || player.hasPermission("apex.admin"));
    }

    private static boolean hasPapi() {
        return Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
    }

    private static String lastColorFromVault(ApexCore plugin, Player player) {
        if (player == null) return "&7";
        if (plugin == null || !plugin.getServer().getPluginManager().isPluginEnabled("Vault")) {
            return "&7";
        }
        RegisteredServiceProvider<Chat> rsp = Bukkit.getServicesManager().getRegistration(Chat.class);
        if (rsp == null || rsp.getProvider() == null) return "&7";
        String prefix = rsp.getProvider().getPlayerPrefix(player);
        return RankPrefixUtil.lastAmpersandColors(prefix);
    }

    private static boolean inGroup(Player player, String group) {
        if (player == null || group == null || group.isEmpty()) return false;
        RegisteredServiceProvider<Permission> rsp =
                Bukkit.getServicesManager().getRegistration(Permission.class);
        if (rsp == null || rsp.getProvider() == null) return false;
        Permission perm = rsp.getProvider();
        try {
            if (containsGroup(perm.getPlayerGroups((String) null, player), group)) return true;
        } catch (Throwable ignored) {
        }
        try {
            if (containsGroup(perm.getPlayerGroups(player), group)) return true;
        } catch (Throwable ignored) {
        }
        try {
            if (perm.playerInGroup((String) null, player, group)) return true;
        } catch (Throwable ignored) {
        }
        try {
            return perm.playerInGroup(player, group);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean containsGroup(String[] groups, String want) {
        if (groups == null) return false;
        for (int i = 0; i < groups.length; i++) {
            if (groups[i] != null && want.equalsIgnoreCase(groups[i])) return true;
        }
        return false;
    }

    private static String vaultPrimary(OfflinePlayer target) {
        if (target == null) return "default";
        RegisteredServiceProvider<Permission> rsp =
                Bukkit.getServicesManager().getRegistration(Permission.class);
        if (rsp == null || rsp.getProvider() == null) return "default";
        Permission perm = rsp.getProvider();
        try {
            String g = perm.getPrimaryGroup(null, target);
            if (g != null && !g.isEmpty()) return g;
        } catch (Throwable ignored) {
        }
        Player p = target.getPlayer();
        if (p != null) {
            try {
                String g = perm.getPrimaryGroup(p);
                if (g != null && !g.isEmpty()) return g;
            } catch (Throwable ignored) {
            }
        }
        return "default";
    }

    private static String normalizeGroup(String groupId) {
        if (groupId == null) return "default";
        return groupId.trim().toLowerCase(Locale.ROOT);
    }
}
