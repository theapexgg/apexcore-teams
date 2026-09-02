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
 * One packet NPC per personal board: #1 kills, #1 killstreak, #1 fishing.
 * Same spawn/move/remove flow as {@link ClanTopNPCManager}.
 */
public class StatsTopNPCManager {

    private static final DecimalFormat INT = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
    private static final int MAX_SANE_KILLS = 10_000;
    private static final int MAX_SANE_STREAK = 10_000;
    private static final String CLICK_COMMAND = "stats top";

    public enum Board {
        KILLS("StatTop_Kills", "Kills", "&e", "kills"),
        STREAK("StatTop_Streak", "Killstreak", "&6", "KS"),
        FISHING("StatTop_Fishing", "Fishing", "&b", "fish");

        final String id;
        final String label;
        final String valueColor;
        final String valueSuffix;

        Board(String id, String label, String valueColor, String valueSuffix) {
            this.id = id;
            this.label = label;
            this.valueColor = valueColor;
            this.valueSuffix = valueSuffix;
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
            ensureClickCommand(existing);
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
        npc.setSubtitle(board.valueColor + INT.format(holder.value) + " &7" + board.valueSuffix);
        npcManager.refreshNameTag(npc);
        npcManager.refreshSubtitle(npc);
        applyPlayerSkin(npcManager, npc, holder.uuid, holder.name);
    }

    private Holder resolveHolder(Board board) {
        if (board == Board.FISHING) {
            if (plugin.getStatsManager() == null) return null;
            List<StatsManager.TopStatEntry> top = plugin.getStatsManager().getTopStats("fish_caught", 1);
            if (top == null || top.isEmpty()) return null;
            StatsManager.TopStatEntry row = top.get(0);
            if (row == null || row.getUuid() == null || row.getValue() <= 0) return null;
            String name = row.getName();
            if (name == null || name.isEmpty()) name = "Unknown";
            return new Holder(row.getUuid(), name, row.getValue());
        }

        if (plugin.getLeaderboardManager() == null) return null;
        List<PlayerData> list = board == Board.KILLS
                ? plugin.getLeaderboardManager().getTopKills()
                : plugin.getLeaderboardManager().getTopStreak();
        if (list == null) return null;

        int max = board == Board.KILLS ? MAX_SANE_KILLS : MAX_SANE_STREAK;
        for (int i = 0; i < list.size(); i++) {
            PlayerData row = list.get(i);
            if (row == null || row.getUuid() == null) continue;
            PlayerData live = plugin.getPlayerDataManager() != null
                    ? plugin.getPlayerDataManager().getData(row.getUuid())
                    : null;
            PlayerData ref = live != null ? live : row;
            int value = board == Board.KILLS ? ref.getKills() : ref.getBestStreak();
            if (value < 0 || value > max) continue;
            String name = ref.getName();
            if (name == null || name.isEmpty() || "Unknown".equalsIgnoreCase(name)) {
                name = row.getName();
            }
            if (name == null || name.isEmpty()) name = "Unknown";
            return new Holder(row.getUuid(), name, value);
        }
        return null;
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

    private static void ensureClickCommand(CustomNPC npc) {
        List<String> commands = npc.getCommands();
        if (commands == null) return;
        for (int i = 0; i < commands.size(); i++) {
            String cmd = commands.get(i);
            if (cmd != null && cmd.equalsIgnoreCase(CLICK_COMMAND)) return;
        }
        npc.addCommand(CLICK_COMMAND);
    }

    private static String boardAlias(Board board) {
        if (board == Board.STREAK) return "ks";
        if (board == Board.FISHING) return "fishing";
        return "kills";
    }

    private static final class Holder {
        final UUID uuid;
        final String name;
        final int value;

        Holder(UUID uuid, String name, int value) {
            this.uuid = uuid;
            this.name = name;
            this.value = value;
        }
    }
}
