package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.quests.Quest;
import gg.theapex.core.quests.QuestType;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Clan mission stubs only. Player dailies live in {@link CompetitiveQuestManager}.
 */
public class QuestManager {

    private final ApexCore plugin;

    public QuestManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void checkAndResetQuests(PlayerData data) {
        // No-op: competitive reset is driven by {@link PlayerData#getCompetitiveDailyMs()}.
    }

    public void generateClanMissions(Clan clan) {
        if (clan == null) return;
        List<Quest> missions = new ArrayList<>();
        missions.add(new Quest("Team Warrior I", QuestType.CLAN_KILLS, 10,
                new ItemStack(Material.GOLDEN_APPLE, 4)));
        missions.add(new Quest("Team Warrior II", QuestType.CLAN_KILLS, 25,
                new ItemStack(Material.DIAMOND, 3)));
        missions.add(new Quest("Team Warrior III", QuestType.CLAN_KILLS, 50,
                new ItemStack(Material.EXP_BOTTLE, 16)));
        clan.setActiveMissions(missions);
    }

    public int getAvailableCount(Player player, String type) {
        if (player == null) return 0;
        if ("daily".equalsIgnoreCase(type) && plugin.getCompetitiveQuestManager() != null) {
            return plugin.getCompetitiveQuestManager().getPlayerQuests(player).size();
        }
        if ("clan".equalsIgnoreCase(type) && plugin.getClanManager() != null) {
            Clan c = plugin.getClanManager().getClanByPlayer(player);
            if (c == null) return 0;
            if (c.getActiveMissions().isEmpty()) {
                generateClanMissions(c);
            }
            return c.getActiveMissions().size();
        }
        return 0;
    }

    public void onVote(Player player) {
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(player, QuestType.VOTE_SERVER, 1);
        }
    }

    /** Progresses in-memory clan kill missions when a member gets a valid PvP kill. */
    public void addClanMissionKillProgress(Player killer) {
        if (plugin.getClanManager() == null) return;
        Clan clan = plugin.getClanManager().getClanByPlayer(killer);
        if (clan == null) return;
        if (clan.getActiveMissions().isEmpty()) {
            generateClanMissions(clan);
        }
        for (Quest q : clan.getActiveMissions()) {
            if (q.getType() == QuestType.CLAN_KILLS && !q.isCompleted()) {
                q.addProgress(1);
            }
        }
    }
}

