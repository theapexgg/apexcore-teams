package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * HCF-style one-time-per-map reclaim. Each paid rank has its own key pack;
 * players always receive the highest pack they qualify for.
 */
public class ReclaimCommand implements CommandExecutor {

    private final ApexCore plugin;

    public ReclaimCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cOnly players can use /reclaim."));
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

        String mapId = cfg.getString("reclaim.map-id", "map-1").trim().toLowerCase(Locale.ROOT);
        if (mapId.isEmpty()) mapId = "map-1";
        UUID uuid = player.getUniqueId();

        if (plugin.getPlayerDataManager().hasClaimedReclaim(uuid, mapId)) {
            player.sendMessage(ChatUtil.color(cfg.getString("reclaim.messages.already-claimed",
                    "&cYou already claimed your reclaim for this map.")));
            return true;
        }

        if (pack.keys.isEmpty()) {
            player.sendMessage(ChatUtil.color("&cReclaim has no key rewards configured for &f"
                    + pack.displayName + "&c."));
            return true;
        }

        List<String> missing = new ArrayList<String>();
        for (KeyReward reward : pack.keys) {
            if (plugin.getCrateManager().getCrate(reward.crateId) == null) {
                missing.add(reward.crateId);
            }
        }
        if (!missing.isEmpty()) {
            player.sendMessage(ChatUtil.color("&cReclaim is not ready. Missing crate id(s): &f"
                    + String.join(", ", missing)));
            plugin.getLogger().warning("[Reclaim] Missing crate id(s) in reclaim config: "
                    + String.join(", ", missing));
            return true;
        }

        for (KeyReward reward : pack.keys) {
            giveKey(player, reward.crateId, reward.amount);
        }

        plugin.getPlayerDataManager().markReclaimClaimed(uuid, mapId);

        String header = cfg.getString("reclaim.messages.claimed-header",
                "&6&lRECLAIM &8» &aYou claimed your &f%pack% &apack!");
        player.sendMessage(ChatUtil.color(header.replace("%pack%", pack.displayName)));
        for (KeyReward reward : pack.keys) {
            player.sendMessage(ChatUtil.color(" &8• &fx" + reward.amount + " &e" + reward.crateId
                    + " &7Key" + (reward.amount == 1 ? "" : "s")));
        }
        player.sendMessage(ChatUtil.color(cfg.getString("reclaim.messages.claimed-footer",
                "&7This reclaim is now locked for the current map.")));
        return true;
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

    private static final class RankPack {
        private final String displayName;
        private final String permission;
        private final int priority;
        private final List<KeyReward> keys;

        private RankPack(String id, String displayName, String permission, int priority, List<KeyReward> keys) {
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
