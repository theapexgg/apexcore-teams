package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import gg.theapex.core.ApexCore;
import org.bson.Document;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Date;

/**
 * Persistent kill/death audit trail used to verify killstreak leaderboards and IRL reward integrity.
 */
public class KillDeathHistoryManager {

    private final ApexCore plugin;

    public KillDeathHistoryManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void logDeath(Player victim, Player killer, String context, boolean counted,
                         int victimStreakBeforeDeath, int statTrakKills) {
        if (victim == null || plugin.getMongoManager() == null || !plugin.getMongoManager().isConnected()) return;

        final String victimId = victim.getUniqueId().toString();
        final String victimName = victim.getName();
        final String killerId = killer != null ? killer.getUniqueId().toString() : null;
        final String killerName = killer != null ? killer.getName() : null;
        final String weapon = describeWeapon(killer != null ? killer.getItemInHand() : null);
        final String safeContext = context == null ? "UNKNOWN" : context;
        final long now = System.currentTimeMillis();

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                MongoCollection<Document> collection = plugin.getMongoManager().getKillDeathHistoryCollection();
                if (collection == null) return;
                collection.insertOne(new Document()
                        .append("victimUuid", victimId)
                        .append("victimName", victimName)
                        .append("killerUuid", killerId)
                        .append("killerName", killerName)
                        .append("context", safeContext)
                        .append("counted", counted)
                        .append("victimStreakBeforeDeath", victimStreakBeforeDeath)
                        .append("statTrakKills", statTrakKills)
                        .append("weapon", weapon)
                        .append("createdAt", now)
                        .append("createdAtDate", new Date(now)));
            } catch (Exception e) {
                plugin.getLogger().warning("[KillHistory] Failed to log death for " + victimName + ": " + e.getMessage());
            }
        });
    }

    private String describeWeapon(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return "HAND";
        String base = item.getType().name() + ":" + item.getDurability() + " x" + item.getAmount();
        if (!item.hasItemMeta()) return base;
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return base + " name=" + meta.getDisplayName().replace('§', '&');
        }
        return base;
    }
}
