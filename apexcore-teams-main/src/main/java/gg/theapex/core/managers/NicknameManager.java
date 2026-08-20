package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

public class NicknameManager {

    private final ApexCore plugin;

    public NicknameManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean hasNick(Player player) {
        if (player == null) return false;
        String nick = plugin.getPlayerDataManager().getNickname(player.getUniqueId());
        return nick != null && !nick.trim().isEmpty();
    }

    public String getDisplayName(Player player) {
        if (player == null) return "Unknown";
        String nick = plugin.getPlayerDataManager().getNickname(player.getUniqueId());
        return (nick == null || nick.trim().isEmpty()) ? player.getName() : nick;
    }

    public void setNick(Player player, String nick) {
        if (player == null) return;
        String clean = ChatColor.stripColor(nick == null ? "" : nick).trim();
        if (clean.isEmpty()) {
            clearNick(player);
            return;
        }
        plugin.getPlayerDataManager().setNickname(player.getUniqueId(), clean);
        applyDisplay(player, clean);
    }

    public void clearNick(Player player) {
        if (player == null) return;
        plugin.getPlayerDataManager().setNickname(player.getUniqueId(), null);
        applyDisplay(player, null);
    }

    public void applyFromStorage(Player player) {
        if (player == null) return;
        applyDisplay(player, plugin.getPlayerDataManager().getNickname(player.getUniqueId()));
    }

    private void applyDisplay(Player player, String nick) {
        if (nick == null || nick.trim().isEmpty()) {
            player.setDisplayName(player.getName());
            player.setPlayerListName(player.getName());
        } else {
            player.setDisplayName(nick);
            player.setPlayerListName(nick);
        }
    }
}
