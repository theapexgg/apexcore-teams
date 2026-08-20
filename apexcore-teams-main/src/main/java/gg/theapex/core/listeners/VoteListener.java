package gg.theapex.core.listeners;

import com.vexsoftware.votifier.model.VotifierEvent;
import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public class VoteListener implements Listener {

    private final ApexCore plugin;

    public VoteListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onVote(VotifierEvent event) {
        String username = event.getVote().getUsername();

        // Votifier can fire async depending on setup; always execute Bukkit mutations sync.
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = plugin.getServer().getPlayerExact(username);

            plugin.getVoteManager().processVoteParty();

            if (player != null && player.isOnline()) {
                plugin.getVoteManager().giveRewards(player);
                plugin.getVoteManager().broadcastVote(username);
            } else {
                plugin.getVoteManager().queueOfflineReward(username);
            }
        });
    }
}
