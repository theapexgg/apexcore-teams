package gg.theapex.core.clans;

import org.bukkit.Material;

/**
 * Purchasable Team Token upgrade nodes.
 *
 * <p>Bank access and Vault page 1 stay free. Bank has a free balance cap that
 * expands via Bank Storage nodes. Claim Stabilizer was dropped — owned
 * uncontested restore already ships free and is strictly better.
 */
public enum TeamUpgrade {

    OUTPOST_ALARM(
            "outpost-alarm", Branch.OUTPOST, "Outpost Alarm",
            "Alert your team when enemies start capturing your outpost.",
            null, Material.NOTE_BLOCK, 1),

    GARRISON(
            "garrison", Branch.OUTPOST, "Garrison",
            "Idle-neutralize window extended from 2h to 3h on your outposts.",
            "outpost-alarm", Material.IRON_FENCE, 1),

    ENTRENCHMENT(
            "entrenchment", Branch.OUTPOST, "Entrenchment",
            "Enemies drain your outpost control bar at half speed.",
            "garrison", Material.IRON_DOOR, 1),

    OUTPOST_RECOVERY(
            "outpost-recovery", Branch.OUTPOST, "Outpost Recovery",
            "Neutral sites you last held recover toward 50% while empty, then stop.",
            "entrenchment", Material.COMPASS, 1),

    EXPANDED_ROSTER_I(
            "expanded-roster-i", Branch.TEAM, "Expanded Roster I",
            "Raise roster cap from 8 to 12 members.",
            null, Material.SKULL_ITEM, 1),

    VAULT_EXPANSION_I(
            "vault-expansion-i", Branch.TEAM, "Vault Expansion I",
            "Expand team vault from 9 to 18 slots.",
            null, Material.CHEST, 1),

    BANK_STORAGE_I(
            "bank-storage-i", Branch.TEAM, "Bank Storage I",
            "Raise team bank capacity from the free tier.",
            null, Material.GOLD_INGOT, 1),

    EXPANDED_ROSTER_II(
            "expanded-roster-ii", Branch.TEAM, "Expanded Roster II",
            "Raise roster cap from 12 to 16 members.",
            "expanded-roster-i", Material.SKULL_ITEM, 1),

    VAULT_EXPANSION_II(
            "vault-expansion-ii", Branch.TEAM, "Vault Expansion II",
            "Expand team vault from 18 to 27 slots.",
            "vault-expansion-i", Material.ENDER_CHEST, 1),

    BANK_STORAGE_II(
            "bank-storage-ii", Branch.TEAM, "Bank Storage II",
            "Further raise team bank capacity.",
            "bank-storage-i", Material.GOLD_BLOCK, 1),

    VAULT_EXPANSION_III(
            "vault-expansion-iii", Branch.TEAM, "Vault Expansion III",
            "Expand team vault from 27 to 36 slots.",
            "vault-expansion-ii", Material.ENDER_CHEST, 1),

    BANK_STORAGE_III(
            "bank-storage-iii", Branch.TEAM, "Bank Storage III",
            "Max team bank capacity for the map.",
            "bank-storage-ii", Material.GOLD_BLOCK, 1),

    MINT_PRESS(
            "mint-press", Branch.YIELD, "Mint Press",
            "While you hold The Mint, cash drops to the team bank on a timer.",
            null, Material.EMERALD, 1),

    FORGE_SURPLUS(
            "forge-surplus", Branch.YIELD, "Forge Surplus",
            "While you hold The Forge, each key tick grants one extra crate key.",
            "mint-press", Material.ANVIL, 1),

    OUTPOST_KEYS(
            "outpost-keys", Branch.YIELD, "Outpost Keys",
            "Hold any site: a Vote key drops to the team leader on a timer.",
            "forge-surplus", Material.TRIPWIRE_HOOK, 1);

    public enum Branch {
        OUTPOST,
        TEAM,
        YIELD
    }

    private final String configKey;
    private final Branch branch;
    private final String displayName;
    private final String description;
    private final String prerequisiteKey;
    private final Material icon;
    private final int maxLevel;

    TeamUpgrade(String configKey, Branch branch, String displayName, String description,
                String prerequisiteKey, Material icon, int maxLevel) {
        this.configKey = configKey;
        this.branch = branch;
        this.displayName = displayName;
        this.description = description;
        this.prerequisiteKey = prerequisiteKey;
        this.icon = icon;
        this.maxLevel = maxLevel;
    }

    public String getConfigKey() { return configKey; }
    public Branch getBranch() { return branch; }
    public String getDisplayName() { return displayName; }
    public String getDescription() { return description; }
    public Material getIcon() { return icon; }
    public int getMaxLevel() { return maxLevel; }

    public TeamUpgrade getPrerequisite() {
        if (prerequisiteKey == null) return null;
        return fromConfigKey(prerequisiteKey);
    }

    public static TeamUpgrade fromConfigKey(String key) {
        if (key == null) return null;
        for (TeamUpgrade u : values()) {
            if (u.configKey.equalsIgnoreCase(key) || u.name().equalsIgnoreCase(key)) {
                return u;
            }
        }
        return null;
    }
}
