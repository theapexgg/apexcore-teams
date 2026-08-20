package gg.theapex.core.sets;

import de.tr7zw.changeme.nbtapi.NBTItem;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public enum SetBonus {

    BLACKBEARD("Blackbeard's Set", 0.03, SetType.PVP_DAMAGE),
    BARBOSSA("Barbossa's Set", 0.04, SetType.PVP_DAMAGE_COINS),
    DAVY_JONES("Davy Jones's Set", 0.20, SetType.FISH_ECONOMY),
    ARMANDO("Armando's Set", 0.10, SetType.NETHERSTAR_ECONOMY),
    /** Full set: less damage taken (scales with level like other sets). */
    AETHER("Aether Set", 0.04, SetType.PVP_TAKEN_REDUCTION),
    OBLIVION("Oblivion Set", 0.05, SetType.PVP_TAKEN_REDUCTION),
    /** Same percent: less damage taken + more damage dealt (PvP only, see CombatEnchantListener). */
    IMMORTAL("Immortal Set", 0.04, SetType.PVP_TUNING_MIRROR);

    /** NBT key on set armor — must match {@link gg.theapex.core.managers.SetBonusManager#TAG_SET}. */
    public static final String NBT_TAG_SET = "apex_set";
    public static final String NBT_TAG_SET_LEVEL = "apex_set_lvl";

    private final String name;
    private final double multiplier;
    private final SetType type;

    SetBonus(String name, double multiplier, SetType type) {
        this.name = name;
        this.multiplier = multiplier;
        this.type = type;
    }

    public String getName() { return name;  }
    public double getMultiplier() { return multiplier; }
    public SetType getType() { return type; }
    public int getBasePercentPoints() { return (int) Math.round(multiplier * 100.0D); }

    /** Catalog / crate preview summary — keep in sync with {@link gg.theapex.core.commands.SetsCommand}. */
    public String describeBonus() {
        int pct = getBasePercentPoints();
        switch (type) {
            case PVP_DAMAGE:
                return "&7Full set: &c+" + pct + "% &7PvP damage dealt.";
            case PVP_DAMAGE_COINS:
                return "&7Full set: &c+" + pct + "% &7PvP damage &8+ &62x &7kill coins.";
            case PVP_TUNING_MIRROR:
                return "&7Full set: &c+" + pct + "% &7dealt &8| &9-" + pct + "% &7taken.";
            case PVP_TAKEN_REDUCTION:
                return "&7Full set: &9-" + pct + "% &7incoming PvP damage.";
            case FISH_ECONOMY:
                return "&7Full set: &b+" + pct + "% &7fishing sell price.";
            case NETHERSTAR_ECONOMY:
                return "&7Full set: &d+" + pct + "% &7nether star sell price.";
            default:
                return "&7See set lore in-game.";
        }
    }

    /** Parses set id from {@code giveitem set_blackbeard_random %player%} style commands. */
    public static SetBonus fromRandomSetCommand(String command) {
        if (command == null) return null;
        String lower = command.trim().toLowerCase();
        if (!lower.startsWith("giveitem set_") || !lower.contains("_random")) return null;
        int start = "giveitem set_".length();
        int end = lower.indexOf("_random");
        if (end <= start) return null;
        try {
            return SetBonus.valueOf(lower.substring(start, end).toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Detects which set bonus the player has active (if any).
     * Returns null if no full set is worn or pieces are mismatched.
     */
    public static SetBonus detectSet(Player p) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null || armor.length != 4) return null;

        String firstSet = null;
        for (ItemStack piece : armor) {
            // 1.8 Spigot protection: air slots can sometimes be null or Material.AIR
            if (piece == null || piece.getType() == Material.AIR || !piece.hasItemMeta() || !piece.getItemMeta().hasLore()) {
                return null;
            }

            String detected = extractSetFromLore(piece);
            if (detected == null) return null;

            if (firstSet == null) {
                firstSet = detected;
            } else if (!firstSet.equals(detected)) {
                // Mismatched pieces
                return null;
            }
        }

        return fromString(firstSet);
    }

    public static SetBonus detectSetFromSinglePiece(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return null;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(NBT_TAG_SET)) {
                SetBonus byNbt = fromString(nbt.getString(NBT_TAG_SET));
                if (byNbt != null) return byNbt;
            }
        } catch (Throwable ignored) { }

        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        String setName = extractSetFromLore(item);
        return setName != null ? fromString(setName) : null;
    }

    /**
     * Reads display set name from lore: {@code Part of the Blackbeard's Set Series}
     * (legacy {@code Part of: Name} still supported).
     */
    private static String extractSetFromLore(ItemStack item) {
        for (String line : item.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line).trim();
            if (stripped.contains("Part of the ") && stripped.endsWith(" Series")) {
                int start = stripped.indexOf("Part of the ") + "Part of the ".length();
                int end = stripped.indexOf(" Series", start);
                if (end > start) return stripped.substring(start, end).trim();
            }
            if (stripped.contains("Part of:")) {
                String[] parts = stripped.split("Part of:", 2);
                if (parts.length > 1) return parts[1].trim();
            }
        }
        return null;
    }

    private static SetBonus fromString(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String t = raw.trim();
        for (SetBonus set : values()) {
            if (set.name().equalsIgnoreCase(t) || set.getName().equalsIgnoreCase(t)) {
                return set;
            }
        }
        return null;
    }

    public enum SetType {
        PVP_DAMAGE,              // ~3% PvP damage (Blackbeard)
        PVP_DAMAGE_COINS,        // ~4% PvP damage + double coins on kill (Barbossa)
        FISH_ECONOMY,            // +20% fishing sell price (Davy Jones)
        NETHERSTAR_ECONOMY,      // +% nether star sell price (Armando)
        PVP_TAKEN_REDUCTION,     // % less incoming PvP damage (Aether / Oblivion)
        PVP_TUNING_MIRROR        // Immortal: same % DR on victim + same % damage boost on attacker
    }
}
