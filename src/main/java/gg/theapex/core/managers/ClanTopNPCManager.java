package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.npc.CustomNPC;
import gg.theapex.core.npc.NPCManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Maintains a 3-NPC podium that mirrors current team top standings.
 * NPCs are normal packet NPCs with fixed IDs so admins can move/remove safely.
 */
public class ClanTopNPCManager {

    private static final String[] IDS = {"ClanTop_1", "ClanTop_2", "ClanTop_3"};

    private final ApexCore plugin;
    private final Map<String, String> appliedClanByNpc = new HashMap<>();
    private final Map<String, String> appliedSkinByNpc = new HashMap<>();
    private final Map<String, String> appliedTextureByNpc = new HashMap<>();

    public ClanTopNPCManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * Spawns (or moves) a single Team Top NPC at the admin's exact location.
     * @param rank 1, 2, or 3
     */
    public void spawnOne(Player admin, int rank) {
        if (rank < 1 || rank > IDS.length) {
            admin.sendMessage(ChatUtil.color("&cRank must be 1, 2, or 3."));
            return;
        }
        NPCManager npcManager = plugin.getNPCManager();
        String id = IDS[rank - 1];
        Location loc = admin.getLocation().clone();
        CustomNPC existing = npcManager.getNPC(id);

        if (existing == null) {
            npcManager.createNPC(id, loc);
            existing = npcManager.getNPC(id);
        } else {
            npcManager.moveNPC(id, loc);
        }
        if (existing != null) existing.setCooldown(1);

        npcManager.saveData();
        refreshNow();
        admin.sendMessage(ChatUtil.color("&6&lNPC &8» &aPlaced &6Team Top #" + rank + " &7at your location."));
    }

    /**
     * Moves a single Team Top NPC to the admin's exact location.
     * @param rank 1, 2, or 3
     */
    public void moveOne(Player admin, int rank) {
        if (rank < 1 || rank > IDS.length) {
            admin.sendMessage(ChatUtil.color("&cRank must be 1, 2, or 3."));
            return;
        }
        NPCManager npcManager = plugin.getNPCManager();
        String id = IDS[rank - 1];
        if (npcManager.getNPC(id) == null) {
            admin.sendMessage(ChatUtil.color("&cTeam Top #" + rank + " hasn't been spawned yet. Use &f/npc clantop spawn " + rank + "&c first."));
            return;
        }
        npcManager.moveNPC(id, admin.getLocation().clone());
        npcManager.saveData();
        admin.sendMessage(ChatUtil.color("&6&lNPC &8» &aMoved &6Team Top #" + rank + " &7to your location."));
    }

    /**
     * Removes one specific Team Top NPC, or all three if rank == 0.
     */
    public void removeOne(Player admin, int rank) {
        NPCManager npcManager = plugin.getNPCManager();
        if (rank == 0) {
            for (String id : IDS) {
                if (npcManager.getNPC(id) != null) npcManager.removeNPC(id);
            }
            npcManager.saveData();
            admin.sendMessage(ChatUtil.color("&6&lNPC &8» &cRemoved all Team Top NPCs."));
        } else {
            if (rank < 1 || rank > IDS.length) {
                admin.sendMessage(ChatUtil.color("&cRank must be 1, 2, or 3 (or omit to remove all)."));
                return;
            }
            String id = IDS[rank - 1];
            if (npcManager.getNPC(id) == null) {
                admin.sendMessage(ChatUtil.color("&cTeam Top #" + rank + " is not currently spawned."));
                return;
            }
            npcManager.removeNPC(id);
            npcManager.saveData();
            admin.sendMessage(ChatUtil.color("&6&lNPC &8» &cRemoved &6Team Top #" + rank + "&c."));
        }
    }

    /**
     * Safe entrypoint from async ranking jobs.
     */
    public void scheduleRefresh() {
        plugin.getServer().getScheduler().runTask(plugin, this::refreshNow);
    }

    public void refreshNow() {
        NPCManager npcManager = plugin.getNPCManager();
        List<ClanTopCache.CachedClan> top = ClanTopCache.getTopClans();

        for (int i = 0; i < IDS.length; i++) {
            String id = IDS[i];
            CustomNPC npc = npcManager.getNPC(id);
            if (npc == null) continue;

            int rank = i + 1;
            if (i < top.size() && top.get(i) != null && top.get(i).clan != null) {
                ClanTopCache.CachedClan cached = top.get(i);
                String clanName = cached.clan.getName();
                String npcId = id;

                npc.setDisplayName(buildDisplayName(rank, clanName));
                npc.setSubtitle(null);

                String skinOwner = cached.leaderName;
                String previousClan = appliedClanByNpc.get(npcId);
                String previousSkin = appliedSkinByNpc.get(npcId);
                String previousTexture = appliedTextureByNpc.get(npcId);
                boolean changedClan = previousClan == null || !previousClan.equalsIgnoreCase(clanName);
                boolean changedSkin = previousSkin == null || !previousSkin.equalsIgnoreCase(skinOwner);
                String texture = cached.skin != null ? cached.skin.texture : null;
                boolean changedTexture = texture != null && (previousTexture == null || !previousTexture.equals(texture));

                if (cached.skin != null && cached.skin.hasSignedTexture()
                        && (changedClan || changedSkin || changedTexture)) {
                    npcManager.applySkin(npc, cached.skin.texture, cached.skin.signature);
                    appliedTextureByNpc.put(npcId, cached.skin.texture);
                } else if (skinOwner != null && !skinOwner.trim().isEmpty() && !"Unknown".equalsIgnoreCase(skinOwner)
                        && (changedClan || changedSkin)) {
                    npcManager.updateSkinAsync(npc, skinOwner, null);
                }
                npcManager.refreshNameTag(npc);
                npcManager.refreshSubtitle(npc);
                appliedClanByNpc.put(npcId, clanName);
                appliedSkinByNpc.put(npcId, skinOwner);
            } else {
                npc.setDisplayName(buildDisplayName(rank, null));
                npc.setSubtitle(null);
                npcManager.refreshNameTag(npc);
                npcManager.refreshSubtitle(npc);
                appliedClanByNpc.remove(id);
                appliedSkinByNpc.remove(id);
                appliedTextureByNpc.remove(id);
            }
        }
        npcManager.saveData();
    }

    private String rankColor(int rank) {
        if (rank == 1) return "&6&l";
        if (rank == 2) return "&f&l";
        return "&c&l";
    }

    private String buildDisplayName(int rank, String clanName) {
        if (clanName == null || clanName.trim().isEmpty()) {
            return rankColor(rank) + "#" + rank;
        }
        return rankColor(rank) + "#" + rank + " &8- &f" + clanName;
    }
}
