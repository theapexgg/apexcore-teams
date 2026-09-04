package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

/**
 * Tab list and nametag: {@code Name [TAG]} in team nametag colour.
 * Lunar keeps the HCF line via {@link LunarNametagHook}.
 */
public class NametagHook {

    /** 1.8 scoreboard suffix cap (colour codes count). */
    private static final int VANILLA_TEAM_MAX = 16;

    public static void update(Player player, Clan clan) {
        update(player, clan, null);
    }

    public static void update(Player player, String customSuffix) {
        update(player, null, customSuffix);
    }

    public static void update(Player player, Clan clan, String customSuffix) {
        LunarNametagHook.updateTeamTag(player, clan);

        try {
            if (TabAPI.getInstance() == null) return;
            ApexCore plugin = ApexCore.getInstance();
            if (plugin == null) return;

            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(player.getUniqueId());
            if (tabPlayer == null) return;

            if (isStaffLocked(plugin, player)) {
                return;
            }

            boolean target = isEventTarget(plugin, player);
            boolean anonymous = plugin.getEventManager() != null
                    && plugin.getEventManager().hidesClanIdentity(player);

            if (!target && TabAPI.getInstance().getNameTagManager() != null) {
                String nameColor = ChatColor.translateAlternateColorCodes(
                        '&', nametagPrefixLegacy(plugin, player, clan));
                TabAPI.getInstance().getNameTagManager().setPrefix(tabPlayer, nameColor);
            }

            if (TabAPI.getInstance().getNameTagManager() != null) {
                String finalSuffix;
                if (customSuffix != null && !customSuffix.isEmpty()) {
                    finalSuffix = customSuffix;
                } else if (isRelicHolder(player)) {
                    finalSuffix = ChatColor.translateAlternateColorCodes('&', " &6[RELIC]");
                } else if (anonymous) {
                    finalSuffix = "";
                } else {
                    String tagSuffix = nametagSuffixLegacy(plugin, player, clan);
                    String bounty = getBountySuffix(player);
                    if (tagSuffix != null && !tagSuffix.isEmpty()) {
                        finalSuffix = ChatColor.translateAlternateColorCodes('&', tagSuffix);
                        if (bounty != null && !bounty.isEmpty()) {
                            finalSuffix = finalSuffix + bounty;
                        }
                    } else {
                        finalSuffix = bounty;
                    }
                }
                TabAPI.getInstance().getNameTagManager().setSuffix(
                        tabPlayer, fitVanilla(finalSuffix));
            }

            if (!target && TabAPI.getInstance().getTabListFormatManager() != null) {
                String tabPrefix = ChatColor.translateAlternateColorCodes(
                        '&', tabListPrefixLegacy(plugin, player, clan));
                String tabSuffix;
                if (isRelicHolder(player)) {
                    tabSuffix = ChatColor.translateAlternateColorCodes('&', " &6[RELIC]");
                } else if (anonymous) {
                    tabSuffix = "";
                } else {
                    tabSuffix = ChatColor.translateAlternateColorCodes('&', tabListSuffixLegacy(plugin, player, clan));
                }
                TabAPI.getInstance().getTabListFormatManager().setPrefix(tabPlayer, tabPrefix);
                TabAPI.getInstance().getTabListFormatManager().setSuffix(tabPlayer, tabSuffix);
            }
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /**
     * Tab-list prefix: team nametag colour (rank / {@code /rankcolor} if solo).
     * Tag sits in {@link #tabListSuffixLegacy}.
     */
    public static String tabListPrefixLegacy(ApexCore plugin, Player player, Clan clan) {
        return displayColorLegacy(plugin, player, clan);
    }

    /** Tab-list suffix: {@code  &8[&xTAG&8]}, empty when solo. */
    public static String tabListSuffixLegacy(ApexCore plugin, Player player, Clan clan) {
        return nametagSuffixLegacy(plugin, player, clan);
    }

    /** Above-head name colour: team nametag dye when in a team, else rank. */
    public static String nametagPrefixLegacy(ApexCore plugin, Player player, Clan clan) {
        return displayColorLegacy(plugin, player, clan);
    }

    /** Above-head suffix: {@code  &8[&xTAG&8]}, empty when solo. */
    public static String nametagSuffixLegacy(ApexCore plugin, Player player, Clan clan) {
        String tag = clan != null ? clan.getDisplayTag() : "";
        if (tag == null || tag.trim().isEmpty()) return "";
        return " &8[" + displayColorLegacy(plugin, player, clan) + tag.trim() + "&8]";
    }

    /** Bracket only ({@code &8[&xTAG&8] }), empty when solo. */
    public static String clanBracketLegacy(ApexCore plugin, Player player, Clan clan) {
        String tag = clan != null ? clan.getDisplayTag() : "";
        if (tag == null || tag.trim().isEmpty()) return "";
        return "&8[" + displayColorLegacy(plugin, player, clan) + tag.trim() + "&8] ";
    }

    /** Legacy-coloured bounty suffix (leading space included), or "" when no bounty. */
    public static String getBountySuffix(Player player) {
        try {
            if (ApexCore.getInstance() == null) return "";
            double bountyVal = ApexCore.getInstance().getPlayerDataManager().getData(player).getBounty();
            if (bountyVal <= 0) return "";
            String amount = bountyVal >= 1000 ? formatShort(bountyVal) : String.valueOf((int) bountyVal);
            return ChatColor.translateAlternateColorCodes('&', " &6&l$" + amount);
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * Team nametag dye when the player is on a team (purchased colour, else {@code &7}).
     * Rank / {@code /rankcolor} only when solo.
     */
    static String displayColorLegacy(ApexCore plugin, Player player, Clan clan) {
        if (clan != null) {
            if (clan.getNametagColorCode() != null && !clan.getNametagColorCode().isEmpty()) {
                return "&" + clan.getNametagColorCode();
            }
            return "&7";
        }
        return rankColorLegacy(plugin, player);
    }

    static String rankColorLegacy(ApexCore plugin, Player player) {
        if (plugin != null && plugin.getChatTagManager() != null && player != null) {
            String color = plugin.getChatTagManager().getNameColorLegacy(player);
            if (color != null && !color.isEmpty()) return color;
        }
        return "&7";
    }

    private static boolean isStaffLocked(ApexCore plugin, Player player) {
        if (plugin.getStaffManager() == null || player == null) return false;
        return plugin.getStaffManager().isInStaffMode(player)
                || plugin.getStaffManager().isFrozen(player);
    }

    private static boolean isEventTarget(ApexCore plugin, Player player) {
        return plugin.getTargetEventManager() != null
                && player != null
                && plugin.getTargetEventManager().isTarget(player);
    }

    private static boolean isRelicHolder(Player player) {
        return gg.theapex.core.events.RelicEvent.isHolder(player);
    }

    private static String fitVanilla(String raw) {
        if (raw == null) return "";
        if (raw.length() <= VANILLA_TEAM_MAX) return raw;
        return raw.substring(0, VANILLA_TEAM_MAX);
    }

    private static String formatShort(double value) {
        if (value >= 1000) {
            return String.format("%.1fk", value / 1000.0);
        }
        return String.valueOf((int) value);
    }
}
