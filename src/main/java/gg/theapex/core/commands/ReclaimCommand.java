package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.PlayerDataManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * HCF-style reclaim. Each paid rank has its own key pack; players receive the
 * highest pack they qualify for. Rank-up (e.g. Serpent → APEX) unlocks that
 * new pack on the same map. Staff: {@code /reclaim reset|give|status|editor}.
 */
public class ReclaimCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "apex.admin";
    private static final List<String> ADMIN_SUBS = Arrays.asList(
            "reset", "give", "status", "editor", "help");

    private final ApexCore plugin;

    public ReclaimCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && sender.hasPermission(ADMIN_PERM) && isAdminSub(args[0])) {
            return handleAdmin(sender, args);
        }

        if (!(sender instanceof Player)) {
            if (sender.hasPermission(ADMIN_PERM)) {
                sendAdminUsage(sender);
            } else {
                sender.sendMessage(ChatUtil.color("&cOnly players can use /reclaim."));
            }
            return true;
        }

        Player player = (Player) sender;
        FileConfiguration cfg = plugin.getConfig();
        if (!cfg.getBoolean("reclaim.enabled", true)) {
            player.sendMessage(ChatUtil.color(cfg.getString("reclaim.messages.disabled",
                    "&cReclaim is currently disabled.")));
            return true;
        }

        RankPack pack = resolvePack(player, cfg);
        if (pack == null) {
            player.sendMessage(ChatUtil.color(cfg.getString("reclaim.messages.no-permission",
                    "&cOnly &fWARRIOR&c, &fVANGUARD&c, &fSERPENT&c and &fAPEX&c ranks can use /reclaim.")));
            return true;
        }

        String mapId = currentMapId(cfg);
        UUID uuid = player.getUniqueId();
        PlayerDataManager pdm = plugin.getPlayerDataManager();

        if (isLockedForPack(pdm, uuid, mapId, pack, cfg)) {
            player.sendMessage(ChatUtil.color(cfg.getString("reclaim.messages.already-claimed",
                    "&cYou already claimed this rank's reclaim for this map.")));
            return true;
        }

        if (!grantPackKeys(player, pack, false)) {
            return true;
        }

        pdm.markReclaimClaimed(uuid, mapId, pack.id);

        String header = cfg.getString("reclaim.messages.claimed-header",
                "&6&lRECLAIM &8» &aYou claimed your &f%pack% &apack!");
        player.sendMessage(ChatUtil.color(header.replace("%pack%", pack.displayName)));
        for (KeyReward reward : pack.keys) {
            player.sendMessage(ChatUtil.color(" &8• &fx" + reward.amount + " &e" + reward.crateId
                    + " &7Key" + (reward.amount == 1 ? "" : "s")));
        }
        player.sendMessage(ChatUtil.color(cfg.getString("reclaim.messages.claimed-footer",
                "&7This reclaim is now locked until you rank up or the map changes.")));
        return true;
    }

    private boolean handleAdmin(CommandSender sender, String[] args) {
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("help")) {
            sendAdminUsage(sender);
            return true;
        }
        if (sub.equals("editor")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cRun &f/reclaim editor &cin-game."));
                return true;
            }
            if (plugin.getReclaimEditorGUI() == null) {
                sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&cEditor is not loaded."));
                return true;
            }
            plugin.getReclaimEditorGUI().openHub((Player) sender);
            return true;
        }

        if (args.length < 2) {
            sendAdminUsage(sender);
            return true;
        }

        String targetName = args[1];
        if (sub.equals("reset")) {
            return adminReset(sender, targetName);
        }
        if (sub.equals("give")) {
            String packId = args.length >= 3 ? args[2] : null;
            return adminGive(sender, targetName, packId);
        }
        if (sub.equals("status")) {
            return adminStatus(sender, targetName);
        }
        sendAdminUsage(sender);
        return true;
    }

    private boolean adminReset(CommandSender sender, String targetName) {
        PlayerData data = loadTargetData(targetName);
        if (data == null) {
            sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&cPlayer not found: &f" + targetName));
            return true;
        }
        String mapId = currentMapId(plugin.getConfig());
        String previous = data.getClaimedReclaimPack(mapId);
        boolean had = plugin.getPlayerDataManager().clearReclaimClaim(data.getUuid(), mapId);
        String name = displayName(data);
        if (!had) {
            sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&e" + name
                    + " &7had no reclaim claim on &f" + mapId + "&7."));
            return true;
        }
        sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&aCleared &f" + name
                + " &7(" + mapId + (previous != null ? " / " + previous : "") + "&7). They can /reclaim again."));
        Player online = Bukkit.getPlayer(data.getUuid());
        if (online != null && online.isOnline() && !online.equals(sender)) {
            online.sendMessage(ChatUtil.color("&6&lRECLAIM &8» &aYou can /reclaim again."));
        }
        return true;
    }

    private boolean adminGive(CommandSender sender, String targetName, String packId) {
        PlayerData data = loadTargetData(targetName);
        if (data == null) {
            sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&cPlayer not found: &f" + targetName));
            return true;
        }
        FileConfiguration cfg = plugin.getConfig();
        RankPack pack;
        Player online = Bukkit.getPlayer(data.getUuid());
        if (packId != null && !packId.trim().isEmpty()) {
            pack = resolvePackById(cfg, packId.trim().toLowerCase(Locale.ROOT));
            if (pack == null || pack.keys.isEmpty()) {
                sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&cUnknown reclaim pack: &f" + packId));
                return true;
            }
        } else if (online != null && online.isOnline()) {
            pack = resolvePack(online, cfg);
        } else {
            sender.sendMessage(ChatUtil.channel("RECLAIM")
                    + ChatUtil.color("&cOffline give needs a pack id. Usage: /reclaim give <player> <pack>"));
            return true;
        }
        if (pack == null) {
            sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&e" + displayName(data)
                    + " &7has no reclaim pack."));
            return true;
        }
        if (plugin.getCrateManager() == null) {
            sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&cCrates are not loaded."));
            return true;
        }
        List<String> missing = missingCrates(pack);
        if (!missing.isEmpty()) {
            sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&cMissing crate id(s): &f"
                    + String.join(", ", missing)));
            return true;
        }
        for (KeyReward reward : pack.keys) {
            plugin.getCrateManager().giveKey(data.getUuid(), reward.crateId, reward.amount, true);
        }
        sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&aGave &f" + pack.displayName
                + " &ato &f" + displayName(data) + "&a. Claim was not marked."));
        if (online != null && online.isOnline() && !online.equals(sender)) {
            online.sendMessage(ChatUtil.color("&6&lRECLAIM &8» &aYou received the &f"
                    + pack.displayName + " &apack."));
        }
        return true;
    }

    private boolean adminStatus(CommandSender sender, String targetName) {
        PlayerData data = loadTargetData(targetName);
        if (data == null) {
            sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&cPlayer not found: &f" + targetName));
            return true;
        }
        String mapId = currentMapId(plugin.getConfig());
        String claimedPack = data.getClaimedReclaimPack(mapId);
        boolean claimed = data.hasClaimedReclaim(mapId);
        sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&f" + displayName(data)
                + " &7· map &f" + mapId));
        if (!claimed && (claimedPack == null || claimedPack.isEmpty())) {
            sender.sendMessage(ChatUtil.color(" &8• &7Claim: &anot claimed"));
        } else {
            sender.sendMessage(ChatUtil.color(" &8• &7Claim: &f" + (claimedPack != null && !claimedPack.isEmpty()
                    ? claimedPack : "locked (no pack stored)")));
        }
        Player online = Bukkit.getPlayer(data.getUuid());
        if (online != null && online.isOnline()) {
            RankPack current = resolvePack(online, plugin.getConfig());
            sender.sendMessage(ChatUtil.color(" &8• &7Current pack: &f"
                    + (current != null ? current.displayName : "none")));
        }
        return true;
    }

    private void sendAdminUsage(CommandSender sender) {
        sender.sendMessage(ChatUtil.channel("RECLAIM") + ChatUtil.color("&7Staff"));
        sender.sendMessage(ChatUtil.color(" &8• &e/reclaim reset <player>"));
        sender.sendMessage(ChatUtil.color(" &8• &e/reclaim give <player> [pack]"));
        sender.sendMessage(ChatUtil.color(" &8• &e/reclaim status <player>"));
        sender.sendMessage(ChatUtil.color(" &8• &e/reclaim editor"));
    }

    private static boolean isAdminSub(String raw) {
        if (raw == null) return false;
        String sub = raw.toLowerCase(Locale.ROOT);
        return ADMIN_SUBS.contains(sub);
    }

    private PlayerData loadTargetData(String rawName) {
        UUID uuid = plugin.getPlayerDataManager().resolveStoredUuidByName(rawName);
        if (uuid == null) return null;
        Player online = Bukkit.getPlayer(uuid);
        String fallback = online != null ? online.getName() : rawName;
        return plugin.getPlayerDataManager().getOrLoadData(uuid, fallback);
    }

    private static String displayName(PlayerData data) {
        if (data.getName() != null && !data.getName().isEmpty()) return data.getName();
        return data.getUuid().toString();
    }

    /**
     * Locked when this map is claimed at the same or a higher pack.
     * Legacy claims (map flagged, no pack id) stay locked — staff {@code /reclaim reset}.
     */
    private boolean isLockedForPack(PlayerDataManager pdm, UUID uuid, String mapId,
                                    RankPack pack, FileConfiguration cfg) {
        String claimedPack = pdm.getClaimedReclaimPack(uuid, mapId);
        if (claimedPack != null && !claimedPack.isEmpty()) {
            if (claimedPack.equalsIgnoreCase(pack.id)) return true;
            return packPriorityById(cfg, claimedPack) >= pack.priority;
        }
        return pdm.hasClaimedReclaim(uuid, mapId);
    }

    private boolean grantPackKeys(Player player, RankPack pack, boolean silentMissing) {
        if (pack.keys.isEmpty()) {
            player.sendMessage(ChatUtil.color("&cReclaim has no key rewards configured for &f"
                    + pack.displayName + "&c."));
            return false;
        }
        List<String> missing = missingCrates(pack);
        if (!missing.isEmpty()) {
            if (!silentMissing) {
                player.sendMessage(ChatUtil.color("&cReclaim is not ready. Missing crate id(s): &f"
                        + String.join(", ", missing)));
            }
            plugin.getLogger().warning("[Reclaim] Missing crate id(s) in reclaim config: "
                    + String.join(", ", missing));
            return false;
        }
        for (KeyReward reward : pack.keys) {
            giveKey(player, reward.crateId, reward.amount);
        }
        return true;
    }

    private List<String> missingCrates(RankPack pack) {
        List<String> missing = new ArrayList<String>();
        if (plugin.getCrateManager() == null) {
            missing.add("(crates unloaded)");
            return missing;
        }
        for (KeyReward reward : pack.keys) {
            if (plugin.getCrateManager().getCrate(reward.crateId) == null) {
                missing.add(reward.crateId);
            }
        }
        return missing;
    }

    private String currentMapId(FileConfiguration cfg) {
        String mapId = cfg.getString("reclaim.map-id", "map-1");
        if (mapId == null) return "map-1";
        mapId = mapId.trim().toLowerCase(Locale.ROOT);
        return mapId.isEmpty() ? "map-1" : mapId;
    }

    /**
     * Highest matching pack by {@code priority}. Falls back to the flat
     * {@code reclaim.keys} list when no {@code reclaim.packs} section exists.
     */
    private RankPack resolvePack(Player player, FileConfiguration cfg) {
        if (player.hasPermission("apex.reclaim.bypass") || player.hasPermission("apex.reclaim")) {
            RankPack staff = loadPackSection(cfg, "staff", "STAFF", 1000);
            if (staff != null && !staff.keys.isEmpty()) {
                return staff;
            }
        }

        List<RankPack> packs = loadConfiguredPacks(cfg);
        RankPack best = null;
        for (RankPack pack : packs) {
            if (!player.hasPermission(pack.permission)) continue;
            if (best == null || pack.priority > best.priority) {
                best = pack;
            }
        }
        if (best != null) return best;

        // Legacy flat keys — any listed rank permission unlocks the same pack.
        if (hasLegacyPermission(player, cfg)) {
            List<KeyReward> keys = parseKeyList(cfg.getMapList("reclaim.keys"));
            if (keys.isEmpty()) {
                keys = parseKeyPackLines(cfg.getStringList("reclaim.key-pack"));
            }
            if (!keys.isEmpty()) {
                return new RankPack("legacy", "STARTER", "apex.reclaim", 0, keys);
            }
        }
        return null;
    }

    private RankPack resolvePackById(FileConfiguration cfg, String id) {
        if (id == null || id.trim().isEmpty()) return null;
        String key = id.trim().toLowerCase(Locale.ROOT);
        RankPack pack = loadPackSection(cfg, key, key.toUpperCase(Locale.ROOT), defaultPriority(key));
        if (pack != null) return pack;
        List<RankPack> packs = loadConfiguredPacks(cfg);
        for (RankPack candidate : packs) {
            if (candidate.id.equalsIgnoreCase(key) || candidate.displayName.equalsIgnoreCase(id)) {
                return candidate;
            }
        }
        return null;
    }

    private int packPriorityById(FileConfiguration cfg, String packId) {
        RankPack pack = resolvePackById(cfg, packId);
        if (pack != null) return pack.priority;
        return defaultPriority(packId);
    }

    private boolean hasLegacyPermission(Player player, FileConfiguration cfg) {
        if (player.hasPermission("apex.reclaim")) return true;
        List<String> permissions = cfg.getStringList("reclaim.permissions");
        if (permissions == null || permissions.isEmpty()) {
            permissions = new ArrayList<String>();
            permissions.add("apex.rank.warrior");
            permissions.add("apex.rank.vanguard");
            permissions.add("apex.rank.serpent");
            permissions.add("apex.rank.apex");
        }
        for (String permission : permissions) {
            if (permission != null && !permission.trim().isEmpty()
                    && player.hasPermission(permission.trim())) {
                return true;
            }
        }
        return false;
    }

    private List<RankPack> loadConfiguredPacks(FileConfiguration cfg) {
        ConfigurationSection section = cfg.getConfigurationSection("reclaim.packs");
        if (section == null) return Collections.emptyList();

        List<RankPack> packs = new ArrayList<RankPack>();
        for (String id : section.getKeys(false)) {
            RankPack pack = loadPackSection(cfg, id, id.toUpperCase(Locale.ROOT), defaultPriority(id));
            if (pack != null) packs.add(pack);
        }
        Collections.sort(packs, new Comparator<RankPack>() {
            @Override
            public int compare(RankPack a, RankPack b) {
                return Integer.compare(b.priority, a.priority);
            }
        });
        return packs;
    }

    private RankPack loadPackSection(FileConfiguration cfg, String id, String fallbackDisplay, int fallbackPriority) {
        ConfigurationSection section = cfg.getConfigurationSection("reclaim.packs." + id);
        if (section == null) return null;

        String permission = section.getString("permission", "apex.rank." + id);
        if (permission == null || permission.trim().isEmpty()) return null;
        String display = section.getString("display-name", fallbackDisplay);
        int priority = section.getInt("priority", fallbackPriority);
        List<KeyReward> keys = parseKeyList(section.getMapList("keys"));
        if (keys.isEmpty()) {
            keys = parseKeyPackLines(section.getStringList("key-pack"));
        }
        return new RankPack(id, display == null ? fallbackDisplay : display, permission.trim(), priority, keys);
    }

    private static int defaultPriority(String id) {
        String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        if ("apex".equals(key)) return 30;
        if ("serpent".equals(key)) return 20;
        if ("vanguard".equals(key)) return 10;
        if ("warrior".equals(key)) return 5;
        if ("staff".equals(key)) return 1000;
        return 1;
    }

    private List<KeyReward> parseKeyList(List<Map<?, ?>> maps) {
        List<KeyReward> rewards = new ArrayList<KeyReward>();
        if (maps == null || maps.isEmpty()) return rewards;
        for (Map<?, ?> map : maps) {
            Object rawId = map.containsKey("crate") ? map.get("crate") : map.get("id");
            if (rawId == null) rawId = map.get("key");
            String crateId = rawId == null ? null : String.valueOf(rawId).trim();
            int amount = 1;
            Object rawAmount = map.get("amount");
            if (rawAmount instanceof Number) amount = ((Number) rawAmount).intValue();
            else if (rawAmount != null) {
                try {
                    amount = Integer.parseInt(String.valueOf(rawAmount));
                } catch (NumberFormatException ignored) {
                }
            }
            addReward(rewards, crateId, amount);
        }
        return rewards;
    }

    private List<KeyReward> parseKeyPackLines(List<String> lines) {
        List<KeyReward> rewards = new ArrayList<KeyReward>();
        if (lines == null || lines.isEmpty()) return rewards;
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            String[] parts = line.split(":");
            String crateId = parts[0].trim();
            int amount = 1;
            if (parts.length >= 2) {
                try {
                    amount = Integer.parseInt(parts[1].trim());
                } catch (NumberFormatException ignored) {
                }
            }
            addReward(rewards, crateId, amount);
        }

        if (rewards.isEmpty()) {
            addReward(rewards, "vote", 1);
            addReward(rewards, "kill", 1);
        }
        return rewards;
    }

    private void addReward(List<KeyReward> rewards, String crateId, int amount) {
        if (crateId == null || crateId.trim().isEmpty()) return;
        rewards.add(new KeyReward(crateId.trim(), Math.max(1, amount)));
    }

    private void giveKey(Player player, String crateId, int amount) {
        if (plugin.getCrateManager().getCrate(crateId) == null) return;
        plugin.getCrateManager().giveKey(player, crateId, Math.max(1, amount));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN_PERM)) return Collections.emptyList();
        if (args.length == 1) {
            return prefixMatch(ADMIN_SUBS, args[0]);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("reset") || sub.equals("give") || sub.equals("status")) {
                List<String> names = new ArrayList<String>();
                String prefix = args[1].toLowerCase(Locale.ROOT);
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        names.add(online.getName());
                    }
                }
                return names;
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            List<String> ids = new ArrayList<String>();
            for (RankPack pack : loadConfiguredPacks(plugin.getConfig())) {
                ids.add(pack.id);
            }
            return prefixMatch(ids, args[2]);
        }
        return Collections.emptyList();
    }

    private static List<String> prefixMatch(List<String> options, String raw) {
        String prefix = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<String>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(option);
        }
        return out;
    }

    private static final class RankPack {
        private final String id;
        private final String displayName;
        private final String permission;
        private final int priority;
        private final List<KeyReward> keys;

        private RankPack(String id, String displayName, String permission, int priority, List<KeyReward> keys) {
            this.id = id;
            this.displayName = displayName;
            this.permission = permission;
            this.priority = priority;
            this.keys = keys;
        }
    }

    private static final class KeyReward {
        private final String crateId;
        private final int amount;

        private KeyReward(String crateId, int amount) {
            this.crateId = crateId;
            this.amount = amount;
        }
    }
}
