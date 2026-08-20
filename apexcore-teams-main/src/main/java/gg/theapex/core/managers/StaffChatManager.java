package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StaffChatManager {

    private final ApexCore plugin;
    private final Set<UUID> toggledPlayers = ConcurrentHashMap.newKeySet();

    private static final String PERMISSION = "apex.staff";

    public StaffChatManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isToggled(Player player) {
        return toggledPlayers.contains(player.getUniqueId());
    }

    public void toggle(Player player) {
        if (toggledPlayers.remove(player.getUniqueId())) {
            player.sendMessage(ChatUtil.channel("STAFF") + ChatUtil.color("&7Staff chat &cdisabled&7."));
        } else {
            toggledPlayers.add(player.getUniqueId());
            player.sendMessage(ChatUtil.channel("STAFF") + ChatUtil.color("&7Staff chat &aenabled&7. Messages go to staff only."));
        }
    }

    public void sendStaffMessage(Player sender, String message) {
        String senderName = getStaffDisplayName(sender);
        String formatted = ChatUtil.channel("STAFF") + senderName + formatMessage(sender, message);

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission(PERMISSION)) {
                p.sendMessage("");
                p.sendMessage(formatted);
                if (!p.equals(sender)) {
                    p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.8f);
                }
            }
        }
        Bukkit.getConsoleSender().sendMessage(formatted);
    }

    private String getStaffDisplayName(Player player) {
        if (plugin.getChatTagManager() != null) {
            return plugin.getChatTagManager().getRankColoredName(player);
        }
        return ChatUtil.color("&f" + player.getName());
    }

    /** Same colon + body rule as PM incoming: {@code &8: &f} so text is white, not inherited gray. */
    private String formatMessage(Player sender, String message) {
        if (sender.hasPermission("apex.chat.color")) {
            return ChatUtil.color("&8: &f" + message);
        }
        return ChatUtil.color("&8: &f") + message;
    }
}
