package gg.theapex.core.sets;

import de.tr7zw.changeme.nbtapi.NBTItem;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

public enum SetBonus {

    BLACKBEARD("Arsenal Set", "Arsenal", "&c", "&4", 0.03, SetType.PVP_DAMAGE,
            new String[] {"Blackbeard's Set", "Blackbeard Set", "Blackbeard", "Raid Set", "Raid"}),
    BARBOSSA("Mint Set", "Mint", "&6", "&e", 0.04, SetType.PVP_DAMAGE_COINS,
            new String[] {"Barbossa's Set", "Barbossa Set", "Barbossa", "Bounty Set", "Bounty"}),
    DAVY_JONES("Leviathan Set", "Leviathan", "&b", "&3", 0.20, SetType.FISH_ECONOMY,
            new String[] {"Davy Jones's Set", "Davy Jones Set", "Davy Jones", "Davy", "Tide Set", "Tide"}),
    ARMANDO("Titan Set", "Titan", "&5", "&d", 0.10, SetType.NETHERSTAR_ECONOMY,
            new String[] {"Armando's Set", "Armando Set", "Armando", "Starfall Set", "Starfall"}),
    /** Full set: less damage taken (scales with level like other sets). */
    AETHER("Shrine Set", "Shrine", "&9", "&b", 0.04, SetType.PVP_TAKEN_REDUCTION,
            new String[] {"Aether Set", "Aether", "Aegis Set", "Aegis"}),
    OBLIVION("Citadel Set", "Citadel", "&4", "&7", 0.05, SetType.PVP_TAKEN_REDUCTION,
            new String[] {"Oblivion Set", "Oblivion", "Eclipse Set", "Eclipse"}),
    /** Same percent: less damage taken + more damage dealt (PvP only, see CombatEnchantListener). */
    IMMORTAL("Drip Set", "Drip", "&d", "&5", 0.04, SetType.PVP_TUNING_MIRROR,
            new String[] {"Immortal Set", "Immortal", "Sovereign Set", "Sovereign"}),
    /** Live seasonal — regen on PvP kill. New pieces are P4U3. */
    SPRING("Spring Set", "Spring", "&6", "&e", 0.0, SetType.KILL_EFFECT,
            new String[] {"Spring Set", "Spring"}),
    /** Retired seasonal — saturation on PvP kill. No longer drops. */
    EASTER("Easter Set", "Easter", "&a", "&2", 0.0, SetType.KILL_EFFECT,
            new String[] {"Easter Set", "Easter"});

    /** NBT key on set armor — must match {@link gg.theapex.core.managers.SetBonusManager#TAG_SET}. */
    public static final String NBT_TAG_SET = "apex_set";
    public static final String NBT_TAG_SET_LEVEL = "apex_set_lvl";

    private final String name;
    private final String shortName;
    private final String primaryColor;
    private final String accentColor;
    private final double multiplier;
    private final SetType type;
    private final String[] legacyNames;

    SetBonus(String name, String shortName, String primaryColor, String accentColor,
             double multiplier, SetType type, String[] legacyNames) {
        this.name = name;
        this.shortName = shortName;
        this.primaryColor = primaryColor;
        this.accentColor = accentColor;
        this.multiplier = multiplier;
        this.type = type;
        this.legacyNames = legacyNames;
    }

    public String getName() { return name; }
    public String getShortName() { return shortName; }
    public String getPrimaryColor() { return primaryColor; }
    public String getAccentColor() { return accentColor; }
    public double getMultiplier() { return multiplier; }
    public SetType getType() { return type; }
    public int getBasePercentPoints() { return (int) Math.round(multiplier * 100.0D); }

    /**
     * giveitem keys: enum id ({@code blackbeard}) plus S3 short name ({@code raid}).
     * Longest match wins in command parsing.
     */
    public String[] getCommandKeys() {
        return new String[] {
                name().toLowerCase(Locale.ROOT),
                shortName.toLowerCase(Locale.ROOT).replace(' ', '_')
        };
    }

    /** Catalog / crate preview summary — keep in sync with {@link gg.theapex.core.commands.SetsCommand}. */
    public String describeBonus() {
        int pct = getBasePercentPoints();
        switch (type) {
            case PVP_DAMAGE:
                return "&7Full set: " + primaryColor + "+" + pct + "% &7PvP damage &8· &7surges in fights.";
            case PVP_DAMAGE_COINS:
                return "&7Full set: " + primaryColor + "+" + pct + "% &7PvP damage &8· &7surges &8+ " + primaryColor + "2x &7kill coins.";
            case PVP_TUNING_MIRROR:
                return "&7Full set: " + primaryColor + "+" + pct + "% &7dealt &8| " + accentColor + "-" + pct + "% &7taken &8· &7surges in fights.";
            case PVP_TAKEN_REDUCTION:
                return "&7Full set: " + primaryColor + "-" + pct + "% &7incoming PvP damage &8· &7surges in fights.";
            case FISH_ECONOMY:
                return "&7Full set: " + primaryColor + "+" + pct + "% &7fishing sell price.";
            case NETHERSTAR_ECONOMY:
                return "&7Full set: " + primaryColor + "+" + pct + "% &7nether star sell price.";
            case KILL_EFFECT:
                return "&7Full set: " + primaryColor + describeKillEffect() + "&7.";
            default:
                return "&7See set lore in-game.";
        }
    }

    /** Catalog / item lore for {@link SetType#KILL_EFFECT} — keep in sync with seasonal-sets config defaults. */
    public String describeKillEffect() {
        switch (this) {
            case SPRING:
                return "Regen II for 3s on kill";
            case EASTER:
                return "Saturation on kill";
            default:
                return "Effect on PvP kill";
        }
    }

    /**
     * Parses set id from {@code giveitem set_blackbeard_random %player%} or
     * {@code giveitem setp4u3_arsenal_random %player%} style commands.
     */
    public static SetBonus fromRandomSetCommand(String command) {
        if (command == null) return null;
        String lower = command.trim().toLowerCase(Locale.ROOT);
        if (!lower.startsWith("giveitem ") || !lower.contains("_random")) return null;
        boolean p4u3 = lower.startsWith("giveitem setp4u3_");
        boolean legacy = lower.startsWith("giveitem set_");
        if (!p4u3 && !legacy) return null;
        String prefix = p4u3 ? "giveitem setp4u3_" : "giveitem set_";
        int start = prefix.length();
        int end = lower.indexOf("_random");
        if (end <= start) return null;
        return fromAlias(lower.substring(start, end));
    }

    /**
     * Detects which set bonus the player has active (if any).
     * Returns null if no full set is worn or pieces are mismatched.
     */
    public static SetBonus detectSet(Player p) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null || armor.length != 4) return null;

        SetBonus firstSet = null;
        for (ItemStack piece : armor) {
            // 1.8 Spigot protection: air slots can sometimes be null or Material.AIR
            if (piece == null || piece.getType() == Material.AIR) {
                return null;
            }

            SetBonus detected = detectSetFromSinglePiece(piece);
            if (detected == null) return null;

            if (firstSet == null) {
                firstSet = detected;
            } else if (firstSet != detected) {
                return null;
            }
        }

        return firstSet;
    }

    public static SetBonus detectSetFromSinglePiece(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return null;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(NBT_TAG_SET)) {
                SetBonus byNbt = fromAlias(nbt.getString(NBT_TAG_SET));
                if (byNbt != null) return byNbt;
            }
        } catch (Throwable ignored) { }

        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        String setName = extractSetFromLore(item);
        return setName != null ? fromAlias(setName) : null;
    }

    /**
     * Reads display set name from lore: {@code Part of the Arsenal Set Series}
     * (legacy pirate names and {@code Part of: Name} still supported).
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

    public static SetBonus fromAlias(String raw) {
        if (raw == null) return null;
        String t = ChatColor.stripColor(raw).trim();
        if (t.isEmpty()) return null;
        String compact = compactKey(t);
        for (SetBonus set : values()) {
            if (set.name().equalsIgnoreCase(t)
                    || set.name.equalsIgnoreCase(t)
                    || set.shortName.equalsIgnoreCase(t)) {
                return set;
            }
            if (compactKey(set.name()).equals(compact)
                    || compactKey(set.name).equals(compact)
                    || compactKey(set.shortName).equals(compact)) {
                return set;
            }
            for (int i = 0; i < set.legacyNames.length; i++) {
                String legacy = set.legacyNames[i];
                if (legacy.equalsIgnoreCase(t) || compactKey(legacy).equals(compact)) {
                    return set;
                }
            }
        }
        return null;
    }

    private static String compactKey(String raw) {
        return raw.toLowerCase(Locale.ROOT)
                .replace("'", "")
                .replace(" ", "")
                .replace("_", "")
                .replace("-", "");
    }

    public enum SetType {
        PVP_DAMAGE,              // ~3% PvP damage (Arsenal)
        PVP_DAMAGE_COINS,        // ~4% PvP damage + double coins on kill (Mint)
        FISH_ECONOMY,            // +20% fishing sell price (Leviathan)
        NETHERSTAR_ECONOMY,      // +% nether star sell price (Titan)
        PVP_TAKEN_REDUCTION,     // % less incoming PvP damage (Shrine / Citadel)
        PVP_TUNING_MIRROR,       // Drip: same % DR on victim + same % damage boost on attacker
        KILL_EFFECT              // Seasonal: potion on PvP kill (Spring regen / Easter sat)
    }
}
