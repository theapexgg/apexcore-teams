package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.gui.ClanTopGUI;
import gg.theapex.core.utils.SkullTextureUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

public class ClanTopCache extends BukkitRunnable {
    private final ApexCore plugin;
    private static List<CachedClan> topClans = new ArrayList<>();
    private static List<CachedClan> topWeeklyClans = new ArrayList<>();

    public ClanTopCache(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        if (plugin.getClanManager() == null) return;

        TeamSprintManager sprint = plugin.getTeamSprintManager();
        if (sprint != null) {
            for (Clan clan : plugin.getClanManager().getAllClans()) {
                if (sprint.ensureClanWeekCurrent(clan)) {
                    plugin.getClanManager().saveClan(clan);
                }
            }
        }

        ClanManager clans = plugin.getClanManager();
        List<CachedClan> seasonCache = buildTop(
                clans.getAllClans().stream()
                        .sorted(Comparator.comparingDouble(clans::getEffectivePoints).reversed())
                        .limit(10)
                        .collect(Collectors.toList()),
                ClanTopGUI.Mode.SEASON);

        List<CachedClan> weeklyCache = buildTop(
                clans.getAllClans().stream()
                        .sorted(Comparator.comparingDouble(clans::getEffectiveWeeklyPoints).reversed())
                        .limit(10)
                        .collect(Collectors.toList()),
                ClanTopGUI.Mode.WEEKLY);

        topClans = seasonCache;
        topWeeklyClans = weeklyCache;

        if (plugin.getClanTopNPCManager() != null) {
            plugin.getClanTopNPCManager().scheduleRefresh();
        }
    }

    private List<CachedClan> buildTop(List<Clan> sorted, ClanTopGUI.Mode mode) {
        List<CachedClan> newCache = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            Clan clan = sorted.get(i);
            int rank = i + 1;
            String leaderName = resolveLeaderName(clan);
            SkullTextureUtil.Skin skin = SkullTextureUtil.resolve(clan.getLeader(), leaderName);
            ItemStack skull = ClanTopGUI.buildClanSkullItem(clan, leaderName, rank, mode, skin);
            newCache.add(new CachedClan(clan, leaderName, rank, skull, skin));
        }
        return newCache;
    }

    /**
     * Same order as {@code ClanCommand} / {@code TeamBundleManager}: clan cache → online →
     * OfflinePlayer name → PlayerData. Do not gate on {@code hasPlayedBefore()} — after a
     * world/usercache wipe mid-season that check fails for every leader and skulls become Steve.
     */
    private String resolveLeaderName(Clan clan) {
        UUID leaderId = clan.getLeader();
        if (leaderId == null) return "Unknown";

        String cached = clan.getCachedMemberName(leaderId);
        if (cached != null && !cached.isEmpty()) return cached;

        Player online = Bukkit.getPlayer(leaderId);
        if (online != null) {
            clan.cacheMemberName(leaderId, online.getName());
            return online.getName();
        }

        OfflinePlayer op = Bukkit.getOfflinePlayer(leaderId);
        String offlineName = op != null ? op.getName() : null;
        if (offlineName != null && !offlineName.isEmpty()) {
            clan.cacheMemberName(leaderId, offlineName);
            return offlineName;
        }

        if (plugin.getPlayerDataManager() != null) {
            PlayerData data = plugin.getPlayerDataManager().getData(leaderId);
            if (data != null && data.getName() != null && !data.getName().isEmpty()
                    && !"Unknown".equalsIgnoreCase(data.getName())) {
                clan.cacheMemberName(leaderId, data.getName());
                return data.getName();
            }
        }

        return "Unknown";
    }

    /** Clears the static podium snapshot after a deliberate clan DB wipe. */
    public static void clearStaticTop() {
        topClans = new ArrayList<>();
        topWeeklyClans = new ArrayList<>();
    }

    public static List<CachedClan> getTopClans() {
        return topClans;
    }

    public static List<CachedClan> getTopWeeklyClans() {
        return topWeeklyClans;
    }

    public static List<CachedClan> getTop(ClanTopGUI.Mode mode) {
        return mode == ClanTopGUI.Mode.WEEKLY ? topWeeklyClans : topClans;
    }

    public static class CachedClan {
        public final Clan clan;
        public final String leaderName;
        public final int rank;
        /** Pre-built on async cache tick — opening the GUI only clones this stack. */
        public final ItemStack skullItem;
        /** Baked leader skin — GUI clones the skull; podium NPCs reuse texture+signature. */
        public final SkullTextureUtil.Skin skin;

        public CachedClan(Clan clan, String leaderName, int rank, ItemStack skullItem, SkullTextureUtil.Skin skin) {
            this.clan = clan;
            this.leaderName = leaderName;
            this.rank = rank;
            this.skullItem = skullItem;
            this.skin = skin;
        }
    }
}
