package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.pass.BattlePassRewardTable;

import static gg.theapex.core.pass.BattlePassRewardTable.MAX_LEVEL;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

public class ApexPassManager {

    private final ApexCore plugin;
    private final Map<Integer, PassLevel> passLevels = new HashMap<>();
    private File customConfigFile;
    private FileConfiguration customConfig;

    public ApexPassManager(ApexCore plugin) {
        this.plugin = plugin;
        loadRewardsConfig();
    }

    public void loadRewardsConfig() {
        passLevels.clear();
        File battlepass = new File(plugin.getDataFolder(), "battlepass_rewards.yml");
        File legacy = new File(plugin.getDataFolder(), "season1_rewards.yml");

        if (!battlepass.exists()) {
            if (legacy.exists()) {
                try {
                    Files.copy(legacy.toPath(), battlepass.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    plugin.getLogger().info("[ApexPass] Migrated season1_rewards.yml -> battlepass_rewards.yml");
                } catch (IOException ex) {
                    plugin.getLogger().log(Level.WARNING, "[ApexPass] Could not migrate to battlepass_rewards.yml: " + ex.getMessage(), ex);
                }
            }
            if (!battlepass.exists()) {
                plugin.saveResource("battlepass_rewards.yml", false);
            }
        }
        customConfigFile = battlepass;
        customConfig = YamlConfiguration.loadConfiguration(customConfigFile);

        if (customConfig.contains("levels")) {
            for (String key : customConfig.getConfigurationSection("levels").getKeys(false)) {
                int level = Integer.parseInt(key);

                PassReward free = parseReward("levels." + level + ".free", level, false);
                PassReward premium = parseReward("levels." + level + ".premium", level, true);

                passLevels.put(level, new PassLevel(free, premium));
            }
        }
        ensureDefaultTiers();
        plugin.getPlayerDataManager().invalidateBattlePassThresholdCache();
        plugin.getLogger().info("Loaded " + passLevels.size() + " Battle Pass Tiers.");
    }

    private void ensureDefaultTiers() {
        for (int level = 1; level <= MAX_LEVEL; level++) {
            PassLevel existing = passLevels.get(level);
            PassReward free = existing != null ? existing.free : null;
            PassReward premium = existing != null ? existing.premium : null;

            if (free == null) {
                free = createDefaultReward(level, false);
            }
            if (premium == null) {
                premium = createDefaultReward(level, true);
            }
            passLevels.put(level, new PassLevel(free, premium));
        }
    }

    private PassReward createDefaultReward(int level, boolean premium) {
        if (premium) {
            return new PassReward(
                    color(BattlePassRewardTable.premiumName(level)),
                    BattlePassRewardTable.premiumIcon(level),
                    new ArrayList<>(BattlePassRewardTable.premiumCommands(level)));
        }
        return new PassReward(
                color(BattlePassRewardTable.freeName(level)),
                BattlePassRewardTable.freeIcon(level),
                new ArrayList<>(BattlePassRewardTable.freeCommands(level)));
    }

    private PassReward parseReward(String path, int level, boolean premium) {
        if (!customConfig.contains(path)) return null;
        String name = color(customConfig.getString(path + ".name", "&7Mystery Reward"));
        Material icon = Material.matchMaterial(customConfig.getString(path + ".icon", "CHEST"));
        List<String> commands = customConfig.getStringList(path + ".commands");
        List<String> normalized = new ArrayList<>();
        if (commands != null) {
            for (String cmd : commands) {
                normalized.add(BattlePassRewardTable.normalizeEconomyCommand(cmd, level, premium));
            }
        }
        return new PassReward(name, icon, normalized);
    }

    public Material getRewardIcon(int level, boolean isPremium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return isPremium ? Material.GOLD_INGOT : Material.EXP_BOTTLE;
        PassReward reward = isPremium ? pl.premium : pl.free;
        return (reward != null && reward.icon != null) ? reward.icon : Material.CHEST;
    }

    public String getRewardName(int level, boolean isPremium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return isPremium ? "&6Premium Loot" : "&7Basic Loot";
        PassReward reward = isPremium ? pl.premium : pl.free;
        return (reward != null) ? reward.name : "&7Hidden Loot";
    }

    public void claimSingleReward(Player p, int level, boolean isPremium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return;

        PassReward reward = isPremium ? pl.premium : pl.free;
        if (reward == null || reward.commands == null) return;
        if (isPremium && !plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId())) return;

        if (isPremium) {
            if (plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level)) return;
        } else {
            if (plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level)) return;
        }

        // Execute via BattlePassRewardTable so mobcoins/eco/crate/pet work from console context.
        for (String cmd : reward.commands) {
            if (cmd == null || cmd.trim().isEmpty()) continue;
            try {
                boolean ok = BattlePassRewardTable.executeCommand(plugin, p, cmd);
                if (!ok) {
                    plugin.getLogger().warning("[ApexPass] Reward command failed (level " + level
                            + (isPremium ? " premium" : " free") + "): " + cmd);
                    p.sendMessage(color("&c&lAPEX Pass &8» &7Reward payout failed for level &e" + level
                            + "&7. Not marked claimed — try again or contact staff."));
                    return;
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "[ApexPass] Command threw (level " + level
                        + (isPremium ? " premium" : " free") + "): " + cmd, t);
                p.sendMessage(color("&c&lAPEX Pass &8» &7Reward payout failed for level &e" + level
                        + "&7. Check console."));
                return;
            }
        }

        if (isPremium) {
            plugin.getPlayerDataManager().setPremiumRewardClaimed(p.getUniqueId(), level);
        } else {
            plugin.getPlayerDataManager().setPassRewardClaimed(p.getUniqueId(), level);
        }

        p.sendMessage(color("&6&lAPEX Pass &8&l» &7Claimed &f" + reward.name + " &7from level &e" + level));
        p.playSound(p.getLocation(), (level % 10 == 0) ? Sound.LEVEL_UP : Sound.ORB_PICKUP, 1f, 1.5f);
    }

    public void tryClaimReward(Player p) {
        int currentLevel = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());
        int count = 0;

        for (int i = 1; i <= currentLevel; i++) {
            if (passLevels.containsKey(i)) {
                if (!plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), i)) {
                    claimSingleReward(p, i, false);
                    count++;
                }
                if (hasPlus && !plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), i)) {
                    claimSingleReward(p, i, true);
                    count++;
                }
            }
        }

        if (count == 0) p.sendMessage(ChatColor.RED + "No new rewards to claim!");
        else p.sendMessage(color("&aClaimed &e" + count + " &arewards!"));
    }

    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static class PassLevel {
        PassReward free, premium;
        public PassLevel(PassReward free, PassReward premium) { this.free = free; this.premium = premium; }
    }

    private static class PassReward {
        String name;
        Material icon;
        List<String> commands;
        public PassReward(String name, Material icon, List<String> commands) {
            this.name = name; this.icon = icon; this.commands = commands;
        }
    }
}
