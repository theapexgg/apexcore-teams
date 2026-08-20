package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

public class NametagHook {

    public static void update(Player player, Clan clan) {
        update(player, clan, null);
    }

    public static void update(Player player, String customSuffix) {
        update(player, null, customSuffix);
    }

    public static void update(Player player, Clan clan, String customSuffix) {
        // Lunar Client (Apollo): HCF-style [Team] / Name / hearts above the player.
        LunarNametagHook.updateTeamTag(player, clan);

        try {

            if (TabAPI.getInstance() == null) return;
            if (ApexCore.getInstance() == null) return;

            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(player.getUniqueId());
            if (tabPlayer == null) return;

            String finalSuffix;

            if (customSuffix != null && !customSuffix.isEmpty()) {
                finalSuffix = customSuffix;
            }

            else if (!getBountySuffix(player).isEmpty()) {
                finalSuffix = getBountySuffix(player);
            }

            else if (clan != null) {
                String tag = clan.getTag();
                String display = (tag != null && !tag.isEmpty()) ? tag : clan.getName();
                // Apply team nametag colour if purchased
                String clanColor = clan.getNametagColorCode() != null
                        ? "§" + clan.getNametagColorCode()
                        : "§7";
                finalSuffix = " §8[" + clanColor + display + "§8]";
            }

            else {
                finalSuffix = "";
            }

            if (TabAPI.getInstance().getNameTagManager() != null) {

                if (finalSuffix.length() > 16) {
                    finalSuffix = finalSuffix.substring(0, 16);
                }
                TabAPI.getInstance().getNameTagManager().setSuffix(tabPlayer, finalSuffix);
            }

        } catch (NoClassDefFoundError | Exception ignored) {

        }
    }

    /** Legacy-coloured bounty suffix (leading space included), or "" when no bounty. */
    public static String getBountySuffix(Player player) {
        try {
            if (ApexCore.getInstance() == null) return "";
            double bountyVal = ApexCore.getInstance().getPlayerDataManager().getData(player).getBounty();
            if (bountyVal <= 0) return "";
            if (bountyVal >= 1000) {
                return ChatColor.translateAlternateColorCodes('&', " &6&l$" + formatShort(bountyVal));
            }
            return ChatColor.translateAlternateColorCodes('&', " &6$" + (int) bountyVal);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String formatShort(double value) {
        if (value >= 1000) {
            return String.format("%.1fk", value / 1000.0);
        }
        return String.valueOf((int) value);
    }
}
