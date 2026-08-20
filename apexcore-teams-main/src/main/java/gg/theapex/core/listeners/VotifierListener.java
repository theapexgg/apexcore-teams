package gg.theapex.core.listeners;

import com.vexsoftware.votifier.model.Vote;
import com.vexsoftware.votifier.model.VotifierEvent;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public class VotifierListener implements Listener {

    private final ApexCore plugin;

    public VotifierListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onVote(VotifierEvent event) {
        Vote vote = event.getVote();
        String username = vote.getUsername();

        // Handle vote on main thread (Votifier event is async)
        Bukkit.getScheduler().runTask(plugin, () -> {

            // Global party progress (Always counts)
            plugin.getVoteManager().processVoteParty();

            Player player = Bukkit.getPlayerExact(username);

            if (player != null && player.isOnline()) {
                // Defer personal rewards if player is currently in combat
                if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
                    plugin.getVoteManager().deferVoteReward(player.getUniqueId());
                    player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            "&b&lVOTE &8» &7Thanks for voting! &cYou are in combat &8— rewards will be delivered once you leave combat."));
                    broadcastVote(player.getName());
                } else {
                    plugin.getVoteManager().giveRewards(player);
                    broadcastVote(player.getName());
                }
            } else {
                plugin.getVoteManager().queueOfflineReward(username);
                plugin.getLogger().info("[VOTE] Queued reward for offline player: " + username);
            }
        });
    }

    private void broadcastVote(String playerName) {
        Bukkit.broadcastMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                "&b&lVOTE &8» &f" + playerName + " &7voted! &8(&7/vote&8)"));
    }
}
