package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.npc.CustomNPC;
import gg.theapex.core.npc.NPCManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.SkullTextureUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * One packet NPC per personal board: #1 kills, KS, fishing, playtime, K/D, target, silvermite.
 * Same spawn/move/remove flow as {@link ClanTopNPCManager}.
 */
public class StatsTopNPCManager {

    private static final DecimalFormat INT = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
    private static final DecimalFormat KDR = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));
    private static final int MAX_SANE_KILLS = 10_000;
    private static final int MAX_SANE_STREAK = 10_000;
    private static final int MAX_SANE_TARGET = 10_000;
    private static final int MAX_SANE_PLAYTIME = 10 * 365 * 86400;
    private static final String DEFAULT_CLICK = "stats top";

    public enum Board {
        KILLS("StatTop_Kills", "Kills", "&e", "kills", DEFAULT_CLICK),
        STREAK("StatTop_Streak", "Killstreak", "&6", "KS", DEFAULT_CLICK),
        FISHING("StatTop_Fishing", "Fishing", "&b", "fish", DEFAULT_CLICK),
        PLAYTIME("StatTop_Playtime", "Playtime", "&d", "played", "playtime"),
        KDR("StatTop_KDR", "K/D", "&e", "K/D", DEFAULT_CLICK),
        TARGET("StatTop_Target", "Target", "&a", "targets", DEFAULT_CLICK),
        SILVERMITE("StatTop_Silvermite", "Silvermite", "&f", "kills", DEFAULT_CLICK);

        final String id;
        final String label;
        final String valueColor;
        final String valueSuffix;
        final String clickCommand;

        Board(String id, String label, String valueColor, String valueSuffix, String clickCommand) {
            this.id = id;
            this.label = label;
            this.valueColor = valueColor;
            this.valueSuffix = valueSuffix;
            this.clickCommand = clickCommand;
        }
    }

    private final ApexCore plugin;
    private final Map<String, String> appliedUuidByNpc = new HashMap<String, String>();
    private final Map<String, String> appliedTextureByNpc = new HashMap<String, String>();
    private BukkitTask refreshTask;

    public StatsTopNPCManager(ApexCore plugin) {
        this.plugin = plugin;
        refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                refreshNow();
            }
        }, 100L, 1200L);
    }

    public void shutdown() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    public static Board parseBoard(String raw) {
        if (raw == null) return null;
        String key = raw.toLowerCase(Locale.ENGLISH);
        if (key.equals("kills") || key.equals("kill")) return Board.KILLS;
        if (key.equals("ks") || key.equals("streak") || key.equals("killstreak") || key.equals("killstreaks")) {
            return Board.STREAK;
        }
        if (key.equals("fishing") || key.equals("fish") || key.equals("catches") || key.equals("fish_caught")) {
            return Board.FISHING;
        }
        if (key.equals("playtime") || key.equals("play") || key.equals("played") || key.equals("time")) {
            return Board.PLAYTIME;
        }
        if (key.equals("kdr") || key.equals("kd") || key.equals("k/d")) return Board.KDR;
        if (key.equals("target") || key.equals("targets") || key.equals("bounty")) return Board.TARGET;
        if (key.equals("silvermite") || key.equals("silverfish") || key.equals("mites") || key.equals("mite")) {
            return Board.SILVERMITE;
        }
        return null;
    }

    public void spawnOne(Player admin, Board board) {
        NPCManager npcManager = plugin.getNPCManager();
        Location loc = admin.getLocation().clone();
        CustomNPC existing = npcManager.getNPC(board.id);

        if (existing == null) {
            npcManager.createNPC(board.id, loc);
            existing = npcManager.getNPC(board.id);
        } else {
            npcManager.moveNPC(board.id, loc);
        }
        if (existing != null) {
            existing.setCooldown(1);
            ensureClickCommand(existing, board.clickCommand);
        }

        npcManager.saveData();
        refreshNow();
        admin.sendMessage(ChatUtil.color("&6&lNPC &8» &aPlaced &6#1 " + board.label + " &7at your location."));
    }

    public void moveOne(Player admin, Board board) {
        NPCManager npcManager = plugin.getNPCManager();
        if (npcManager.getNPC(board.id) == null) {
            admin.sendMessage(ChatUtil.color("&c#1 " + board.label + " hasn't been spawned yet. Use &f/npc top spawn "
                    + boardAlias(board) + "&c first."));
            return;
        }
        npcManager.moveNPC(board.id, admin.getLocation().clone());
        npcManager.saveData();
        admin.sendMessage(ChatUtil.color("&6&lNPC &8» &aMoved &6#1 " + board.label + " &7to your location."));
    }

    public void removeOne(Player admin, Board board) {
        NPCManager npcManager = plugin.getNPCManager();
        if (board == null) {
            for (Board b : Board.values()) {
                if (npcManager.getNPC(b.id) != null) npcManager.removeNPC(b.id);
                appliedUuidByNpc.remove(b.id);
                appliedTextureByNpc.remove(b.id);
            }
            npcManager.saveData();
            admin.sendMessage(ChatUtil.color("&6&lNPC &8» &cRemoved all #1 stat NPCs."));
            return;
        }
        if (npcManager.getNPC(board.id) == null) {
            admin.sendMessage(ChatUtil.color("&c#1 " + board.label + " is not currently spawned."));
            return;
        }
        npcManager.removeNPC(board.id);
        appliedUuidByNpc.remove(board.id);
        appliedTextureByNpc.remove(board.id);
        npcManager.saveData();
        admin.sendMessage(ChatUtil.color("&6&lNPC &8» &cRemoved &6#1 " + board.label + "&c."));
    }

    public void scheduleRefresh() {
        plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                refreshNow();
            }
        });
    }

    public void refreshNow() {
        NPCManager npcManager = plugin.getNPCManager();
        boolean any = false;
        for (Board board : Board.values()) {
            CustomNPC npc = npcManager.getNPC(board.id);
            if (npc == null) continue;
            any = true;
            applyBoard(npcManager, npc, board);
        }
        if (any) npcManager.saveData();
    }

    private void applyBoard(NPCManager npcManager, CustomNPC npc, Board board) {
        Holder holder = resolveHolder(board);
        if (holder == null) {
            npc.setDisplayName("&6&l#1 " + board.label);
            npc.setSubtitle("&7No data");
            npcManager.refreshNameTag(npc);
            npcManager.refreshSubtitle(npc);
            appliedUuidByNpc.remove(board.id);
            appliedTextureByNpc.remove(board.id);
            return;
        }

        npc.setDisplayName("&6&l#1 " + board.label + " &8- &f" + holder.name);
        npc.setSubtitle(holder.subtitle);
        npcManager.refreshNameTag(npc);
        npcManager.refreshSubtitle(npc);
        applyPlayerSkin(npcManager, npc, holder.uuid, holder.name);
    }

    private Holder resolveHolder(Board board) {
        if (board == Board.FISHING) {
            return fromStat("fish_caught", board);
        }
        if (board == Board.SILVERMITE) {
            return fromStat("silverfish_kills", board);
        }
        if (plugin.getLeaderboardManager() == null) return null;

        if (board == Board.PLAYTIME) {
            return fromPlaytime();
        }
        if (board == Board.KDR) {
            return fromKdr();
        }

        List<PlayerData> list;
        int max;
        if (board == Board.KILLS) {
            list = plugin.getLeaderboardManager().getTopKills();
            max = MAX_SANE_KILLS;
        } else if (board == Board.TARGET) {
            list = plugin.getLeaderboardManager().getTopTargetKills();
            max = MAX_SANE_TARGET;
        } else {
            list = plugin.getLeaderboardManager().getTopStreak();
            max = MAX_SANE_STREAK;
        }
        if (list == null) return null;

        for (int i = 0; i < list.size(); i++) {
            PlayerData row = list.get(i);
            if (row == null || row.getUuid() == null) continue;
            PlayerData live = plugin.getPlayerDataManager() != null
                    ? plugin.getPlayerDataManager().getData(row.getUuid())
                    : null;
            PlayerData ref = live != null ? live : row;
            int value;
            if (board == Board.KILLS) value = ref.getKills();
            else if (board == Board.TARGET) value = ref.getTargetKills();
            else value = ref.getBestStreak();
            if (value <= 0 || value > max) continue;
            String name = resolveName(ref, row);
            return new Holder(row.getUuid(), name, formatInt(board, value));
        }
        return null;
    }

    private Holder fromStat(String path, Board board) {
        if (plugin.getStatsManager() == null) return null;
        List<StatsManager.TopStatEntry> top = plugin.getStatsManager().getTopStats(path, 1);
        if (top == null || top.isEmpty()) return null;
        StatsManager.TopStatEntry row = top.get(0);
        if (row == null || row.getUuid() == null || row.getValue() <= 0) return null;
        String name = row.getName();
        if (name == null || name.isEmpty()) name = "Unknown";
        return new Holder(row.getUuid(), name, formatInt(board, row.getValue()));
    }

    private Holder fromPlaytime() {
        List<PlayerData> list = plugin.getLeaderboardManager().getTopPlaytime();
        if (list == null) return null;
        for (int i = 0; i < list.size(); i++) {
            PlayerData row = list.get(i);
            if (row == null || row.getUuid() == null) continue;
            PlayerData live = plugin.getPlayerDataManager() != null
                    ? plugin.getPlayerDataManager().getData(row.getUuid())
                    : null;
            PlayerData ref = live != null ? live : row;
            int seconds = ref.getPlaytimeSeconds();
            if (seconds <= 0 || seconds > MAX_SANE_PLAYTIME) continue;
            String name = resolveName(ref, row);
            return new Holder(row.getUuid(), name, formatPlaytime(seconds));
        }
        return null;
    }

    private Holder fromKdr() {
        List<PlayerData> list = plugin.getLeaderboardManager().getTopKDR();
        if (list == null) return null;
        for (int i = 0; i < list.size(); i++) {
            PlayerData row = list.get(i);
            if (row == null || row.getUuid() == null) continue;
            PlayerData live = plugin.getPlayerDataManager() != null
                    ? plugin.getPlayerDataManager().getData(row.getUuid())
                    : null;
            PlayerData ref = live != null ? live : row;
            double kdr = ref.getKDR();
            if (Double.isNaN(kdr) || Double.isInfinite(kdr) || kdr <= 0) continue;
            String name = resolveName(ref, row);
            return new Holder(row.getUuid(), name,
                    Board.KDR.valueColor + KDR.format(kdr) + " &7" + Board.KDR.valueSuffix);
        }
        return null;
    }

    private String formatInt(Board board, int value) {
        return board.valueColor + INT.format(value) + " &7" + board.valueSuffix;
    }

    private String formatPlaytime(int seconds) {
        String time;
        if (plugin.getRetentionManager() != null) {
            time = plugin.getRetentionManager().formatTime(seconds);
        } else {
            int d = seconds / 86400;
            int h = (seconds % 86400) / 3600;
            time = d > 0 ? d + "d " + h + "h" : h + "h";
        }
        return Board.PLAYTIME.valueColor + time + " &7" + Board.PLAYTIME.valueSuffix;
    }

    private static String resolveName(PlayerData ref, PlayerData row) {
        String name = ref.getName();
        if (name == null || name.isEmpty() || "Unknown".equalsIgnoreCase(name)) {
            name = row.getName();
        }
        if (name == null || name.isEmpty()) name = "Unknown";
        return name;
    }

    private void applyPlayerSkin(final NPCManager npcManager, CustomNPC npc, UUID uuid, String name) {
        String npcId = npc.getId();
        String uuidKey = uuid.toString();
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            SkullTextureUtil.Skin live = SkullTextureUtil.fromOnline(online);
            if (live != null && live.hasSignedTexture()) {
                String previousTexture = appliedTextureByNpc.get(npcId);
                if (uuidKey.equals(appliedUuidByNpc.get(npcId))
                        && live.texture.equals(previousTexture)) {
                    return;
                }
                npcManager.applySkin(npc, live.texture, live.signature);
                appliedUuidByNpc.put(npcId, uuidKey);
                appliedTextureByNpc.put(npcId, live.texture);
                return;
            }
        }

        if (uuidKey.equals(appliedUuidByNpc.get(npcId)) && npc.getTexture() != null) {
            return;
        }

        final String skinName = name;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                final SkullTextureUtil.Skin skin = SkullTextureUtil.resolve(uuid, skinName);
                if (skin == null || !skin.hasSignedTexture()) return;
                plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                    @Override
                    public void run() {
                        CustomNPC current = npcManager.getNPC(npcId);
                        if (current == null) return;
                        npcManager.applySkin(current, skin.texture, skin.signature);
                        npcManager.saveData();
                        appliedUuidByNpc.put(npcId, uuidKey);
                        appliedTextureByNpc.put(npcId, skin.texture);
                    }
                });
            }
        });
    }

    private static void ensureClickCommand(CustomNPC npc, String command) {
        List<String> commands = npc.getCommands();
        if (commands == null || command == null || command.isEmpty()) return;
        for (int i = 0; i < commands.size(); i++) {
            String cmd = commands.get(i);
            if (cmd != null && cmd.equalsIgnoreCase(command)) return;
        }
        npc.addCommand(command);
    }

    private static String boardAlias(Board board) {
        if (board == Board.STREAK) return "ks";
        if (board == Board.FISHING) return "fishing";
        if (board == Board.PLAYTIME) return "playtime";
        if (board == Board.KDR) return "kdr";
        if (board == Board.TARGET) return "target";
        if (board == Board.SILVERMITE) return "silvermite";
        return "kills";
    }

    public static String boardList() {
        return "kills|ks|fishing|playtime|kdr|target|silvermite";
    }

    private static final class Holder {
        final UUID uuid;
        final String name;
        final String subtitle;

        Holder(UUID uuid, String name, String subtitle) {
            this.uuid = uuid;
            this.name = name;
            this.subtitle = subtitle;
        }
    }
}
