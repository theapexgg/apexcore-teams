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

        SeriesManager series = plugin.getSeriesManager();

        // Series week board — the only team ladder now.
        List<CachedClan> seriesCache = new ArrayList<>();
        if (series != null) {
            List<SeriesManager.Standing> standings = series.getStandings();
            int rank = 0;
            for (SeriesManager.Standing s : standings) {
                if (rank >= 10) break;
                Clan clan = plugin.getClanManager().getClanById(s.clanId);
                if (clan == null) continue;
                rank++;
                String leaderName = resolveLeaderName(clan);
                SkullTextureUtil.Skin skin = SkullTextureUtil.resolve(clan.getLeader(), leaderName);
                ItemStack skull = ClanTopGUI.buildSeriesSkullItem(clan, leaderName, rank,
                        ClanTopGUI.Mode.SERIES, skin, s);
                seriesCache.add(new CachedClan(clan, leaderName, rank, skull, skin));
            }
        }

        // Last Sunday podium.
        List<CachedClan> sundayCache = new ArrayList<>();
        if (series != null) {
            int rank = 0;
            for (String name : series.getLastSundayPodium()) {
                Clan clan = plugin.getClanManager().getClanByName(name);
                if (clan == null) continue;
                rank++;
                String leaderName = resolveLeaderName(clan);
                SkullTextureUtil.Skin skin = SkullTextureUtil.resolve(clan.getLeader(), leaderName);
                ItemStack skull = ClanTopGUI.buildSeriesSkullItem(clan, leaderName, rank,
                        ClanTopGUI.Mode.SUNDAY, skin, null);
                sundayCache.add(new CachedClan(clan, leaderName, rank, skull, skin));
            }
        }

        topClans = seriesCache;
        topWeeklyClans = sundayCache;

        if (plugin.getClanTopNPCManager() != null) {
            plugin.getClanTopNPCManager().scheduleRefresh();
        }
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
        return mode == ClanTopGUI.Mode.SUNDAY ? topWeeklyClans : topClans;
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
