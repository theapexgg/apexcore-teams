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
                    BattlePassRewardTable.premiumName(level),
                    BattlePassRewardTable.premiumIcon(level),
                    new ArrayList<>(BattlePassRewardTable.premiumCommands(level)));
        }
        return new PassReward(
                BattlePassRewardTable.freeName(level),
                BattlePassRewardTable.freeIcon(level),
                new ArrayList<>(BattlePassRewardTable.freeCommands(level)));
    }

    private PassReward parseReward(String path, int level, boolean premium) {
        if (!customConfig.contains(path)) return null;
        String name = customConfig.getString(path + ".name", "&7Mystery Reward");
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
        return (reward != null) ? color(toAmpersand(reward.name)) : "&7Hidden Loot";
    }

    public String getRewardNameRaw(int level, boolean isPremium) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || reward.name == null) return isPremium ? "&6Premium Loot" : "&7Basic Loot";
        return toAmpersand(reward.name);
    }

    public List<String> getRewardCommands(int level, boolean isPremium) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || reward.commands == null) return new ArrayList<String>();
        return new ArrayList<String>(reward.commands);
    }

    public boolean setRewardName(int level, boolean isPremium, String name) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || name == null || name.trim().isEmpty()) return false;
        reward.name = name.trim();
        return saveRewardsConfig();
    }

    public boolean setRewardIcon(int level, boolean isPremium, Material icon) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || icon == null || icon == Material.AIR) return false;
        reward.icon = icon;
        return saveRewardsConfig();
    }

    public boolean addRewardCommand(int level, boolean isPremium, String command) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || command == null || command.trim().isEmpty()) return false;
        if (reward.commands == null) reward.commands = new ArrayList<String>();
        if (reward.commands.size() >= 14) return false;
        reward.commands.add(command.trim());
        return saveRewardsConfig();
    }

    public boolean replaceRewardCommand(int level, boolean isPremium, int index, String command) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || reward.commands == null) return false;
        if (index < 0 || index >= reward.commands.size()) return false;
        if (command == null || command.trim().isEmpty()) return false;
        reward.commands.set(index, command.trim());
        return saveRewardsConfig();
    }

    public boolean removeRewardCommand(int level, boolean isPremium, int index) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || reward.commands == null) return false;
        if (index < 0 || index >= reward.commands.size()) return false;
        reward.commands.remove(index);
        return saveRewardsConfig();
    }

    public boolean moveRewardCommand(int level, boolean isPremium, int index, int delta) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || reward.commands == null) return false;
        int dest = index + delta;
        if (index < 0 || index >= reward.commands.size()) return false;
        if (dest < 0 || dest >= reward.commands.size()) return false;
        String cmd = reward.commands.remove(index);
        reward.commands.add(dest, cmd);
        return saveRewardsConfig();
    }

    public boolean resetRewardToDefault(int level, boolean isPremium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return false;
        PassReward fresh = createDefaultReward(level, isPremium);
        if (isPremium) pl.premium = fresh;
        else pl.free = fresh;
        return saveRewardsConfig();
    }

    public boolean testGiveReward(Player player, int level, boolean isPremium) {
        PassReward reward = rewardAt(level, isPremium);
        if (reward == null || reward.commands == null || reward.commands.isEmpty()) return false;
        boolean allOk = true;
        for (String cmd : reward.commands) {
            if (cmd == null || cmd.trim().isEmpty()) continue;
            try {
                if (!BattlePassRewardTable.executeCommand(plugin, player, cmd)) {
                    allOk = false;
                    player.sendMessage(color("&c&lPASS EDITOR &8» &7Failed: &f" + cmd));
                }
            } catch (Throwable t) {
                allOk = false;
                plugin.getLogger().log(Level.SEVERE, "[ApexPass] Editor test threw: " + cmd, t);
                player.sendMessage(color("&c&lPASS EDITOR &8» &7Threw: &f" + cmd));
            }
        }
        return allOk;
    }

    public boolean saveRewardsConfig() {
        if (customConfig == null || customConfigFile == null) return false;
        for (int level = 1; level <= MAX_LEVEL; level++) {
            PassLevel pl = passLevels.get(level);
            if (pl == null) continue;
            writeReward("levels." + level + ".free", pl.free);
            writeReward("levels." + level + ".premium", pl.premium);
        }
        try {
            customConfig.save(customConfigFile);
            return true;
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[ApexPass] Could not save battlepass_rewards.yml: " + ex.getMessage(), ex);
            return false;
        }
    }

    private void writeReward(String path, PassReward reward) {
        if (reward == null) return;
        customConfig.set(path + ".name", toAmpersand(reward.name));
        customConfig.set(path + ".icon", reward.icon != null ? reward.icon.name() : "CHEST");
        customConfig.set(path + ".commands", reward.commands != null ? new ArrayList<String>(reward.commands) : new ArrayList<String>());
    }

    private PassReward rewardAt(int level, boolean premium) {
        PassLevel pl = passLevels.get(level);
        if (pl == null) return null;
        return premium ? pl.premium : pl.free;
    }

    private static String toAmpersand(String s) {
        if (s == null) return "";
        return s.replace(ChatColor.COLOR_CHAR, '&');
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
