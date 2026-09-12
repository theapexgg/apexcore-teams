package gg.theapex.core.enums;

import java.util.ArrayList;
import java.util.List;

public enum ApexEnchant {

    // ===================================
    // TIER 1: COMMON
    // ===================================
    POISON("Poison", "poison", 3, EnchantType.WEAPON, EnchantRarity.COMMON,
            "Has a chance to poison enemies on hit.", 45),
    WISDOM("Wisdom", "wisdom", 3, EnchantType.WEAPON, EnchantRarity.COMMON,
            "Grants extra XP when you kill silvermites.", 32),
    CRIPPLE("Cripple", "cripple", 3, EnchantType.BOW, EnchantRarity.COMMON,
            "Has a chance to slow enemies hit by your arrows.", 70),
    AUTOSPEED("AutoSpeed", "autospeed", 2, EnchantType.BOOTS, EnchantRarity.COMMON,
            "Grants Speed while worn on boots.", 50),
    JUMPBOOST("JumpBoost", "jumpboost", 2, EnchantType.BOOTS, EnchantRarity.COMMON,
            "Grants Jump Boost while worn on boots.", 60),
    MULTI_CATCH("Multi-Catch", "multicatch", 3, EnchantType.FISHING_ROD, EnchantRarity.LEGENDARY,
            "Has a chance to catch extra fish.", 18),

    // ===================================
    // TIER 2: RARE
    // ===================================
    WITHER("Wither", "wither", 3, EnchantType.WEAPON, EnchantRarity.RARE,
            "Has a chance to wither enemies on hit.", 42),
    SNARE("Snare", "snare", 3, EnchantType.WEAPON, EnchantRarity.RARE,
            "Has a chance to slow enemies on melee hit.", 40),
    /** Legacy — no longer rolls or applies combat effects. Kept so old gear lore still parses. */
    EXECUTE("Execute", "execute", 2, EnchantType.WEAPON, EnchantRarity.RARE,
            "Retired. No longer applies in combat.", 0),
    WEB("Web", "web", 3, EnchantType.BOW, EnchantRarity.RARE,
            "Chance to web the target on arrow hit.", 45),
    BLAZE("Blaze", "blaze", 1, EnchantType.ARMOR, EnchantRarity.RARE,
            "Grants Fire Resistance while equipped.", 60),
    FROST("Frost", "frost", 3, EnchantType.ARMOR, EnchantRarity.RARE,
            "Has a chance to slow attackers who hit you.", 45),
    /** Legacy — no longer rolls or knocks back. Kept so old gear lore still parses. */
    REPULSE("Repulse", "repulse", 3, EnchantType.ARMOR, EnchantRarity.RARE,
            "Retired. No longer applies in combat.", 0),
    LOOTER("Looter", "looter", 3, EnchantType.FISHING_ROD, EnchantRarity.RARE,
            "Improves your odds of fishing rare loot.", 28),

    // ===================================
    // TIER 3: LEGENDARY
    // ===================================
    LIFE_LEECH("Life Leech", "life_leech", 2, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Drains a small amount of health from enemies you hit.", 16),
    PLASMA("Plasma", "plasma", 1, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Has a rare chance to deal bonus damage on hit (armor still applies).", 12),
    THUNDERSTRIKE("Thunderstrike", "thunderstrike", 3, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Has a rare chance to strike lightning and briefly slow foes.", 16),
    EXPLOSIVE("Explosive", "explosive", 3, EnchantType.BOW, EnchantRarity.LEGENDARY,
            "Has a chance to explode when your arrow lands.", 30),
    /** Legacy — no longer rolls or applies Strength. Kept so old gear lore still parses. */
    BERSERKER("Berserker", "berserker", 3, EnchantType.ARMOR, EnchantRarity.LEGENDARY,
            "Retired. No longer applies in combat.", 0),
    INSULATION("Insulation", "insulation", 3, EnchantType.ARMOR, EnchantRarity.LEGENDARY,
            "Reduces PvP damage taken. Wearing all 4 pieces adds a bonus.", 18),
    QUICK_BITE("QuickBite", "quickbite", 3, EnchantType.FISHING_ROD, EnchantRarity.LEGENDARY,
            "Shortens how long you wait for a bite.", 16),
    /** Legacy — no longer rolls or adds combo damage. Kept so old gear lore still parses. */
    COMBO("Combo", "combo", 2, EnchantType.WEAPON, EnchantRarity.LEGENDARY,
            "Retired. No longer applies in combat.", 0);

    // ===================================
    // FIELDS
    // ===================================
    private final String displayName;
    private final String name;
    private final int maxLevel;
    private final EnchantType type;
    private final EnchantRarity rarity;
    private final String description;
    private final int weight;

    ApexEnchant(String displayName, String name, int maxLevel, EnchantType type,
                EnchantRarity rarity, String description, int weight) {
        this.displayName = displayName;
        this.name        = name;
        this.maxLevel    = maxLevel;
        this.type        = type;
        this.rarity      = rarity;
        this.description = description;
        this.weight      = weight;
    }

    public String getDisplayName()          { return displayName; }
    public String getName()                 { return name; }
    public int    getMaxLevel()             { return maxLevel; }
    public EnchantType getType()            { return type; }
    public EnchantRarity getRarity()        { return rarity; }
    public String getDescription()          { return description; }
    public int    getWeight()               { return weight; }

    /** Player-facing gear slot (books, help GUIs); not the enum constant name. */
    public String getTypeDisplayName() {
        return getEnchantTypeDisplayName(type);
    }

    /** Same labels as {@link #getTypeDisplayName()} for grouping in GUIs. */
    public static String getEnchantTypeDisplayName(EnchantType t) {
        if (t == null) return "Gear";
        switch (t) {
            case WEAPON:      return "Sword / Axe";
            case ARMOR:       return "All Armor";
            case BOOTS:       return "Boots";
            case BOW:         return "Bow";
            case FISHING_ROD: return "Fishing Rod";
            case TOOL:        return "Tool";
            default:          return "Gear";
        }
    }

    /** 1 = Common, 2 = Rare, 3 = Legendary */
    public int getTier()        { return rarity.ordinal() + 1; }
    public int getRarityTier()  { return getTier(); }

    public String getDisplayName(int level) {
        return displayName + " " + getRomanNumeral(level);
    }

    public String[] getDescriptionLines() {
        return wrapLore(description, 40);
    }

    /** Word-wrap for item lore (client line length). */
    private static String[] wrapLore(String text, int maxLen) {
        text = text.trim();
        if (text.isEmpty()) return new String[]{""};
        if (text.length() <= maxLen) return new String[]{text};
        List<String> lines = new ArrayList<>();
        String rest = text;
        while (!rest.isEmpty()) {
            if (rest.length() <= maxLen) {
                lines.add(rest);
                break;
            }
            int cut = maxLen;
            int space = rest.lastIndexOf(' ', maxLen);
            if (space > maxLen / 3) cut = space;
            lines.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        return lines.toArray(new String[lines.size()]);
    }

    /**
     * Canonical values used by BOTH the listener and documentation.
     * All values synced to match CombatEnchantListener exactly.
     */
    public double getValue(int level) {
        if (level <= 0) return 0;
        int safeLevel = Math.min(level, maxLevel);
        switch (this) {
            // WEAPON
            case LIFE_LEECH:    return safeLevel == 1 ? 0.3 : 0.5; // half-hearts drained from target
            case PLASMA:        return 0.5;              // bonus dmg half-hearts (armor applies), I only
            case THUNDERSTRIKE: return safeLevel * 15;   // slow ticks
            case EXECUTE:       return 0;                // retired
            case POISON:        return safeLevel * 15;   // ticks
            case WISDOM:        return safeLevel * 5;    // extra vanilla XP per silvermite kill: 5/10/15
            case WITHER:        return safeLevel * 12;   // ticks
            case SNARE:         return safeLevel * 15;   // slow ticks
            case COMBO:         return 0;                // retired
            // BOW
            case CRIPPLE:       return safeLevel * 20;   // slow ticks: 20/40/60
            case WEB:           return safeLevel >= 3 ? 3 : 2; // seconds: 2/2/3
            case EXPLOSIVE:     return 0.6 + safeLevel * 0.1; // Y launch velocity
            // ARMOR

            case FROST:         return safeLevel * 12;   // slow ticks on attacker
            case REPULSE:       return 0;                // retired
            // % PvP damage reduction per armor piece (see CombatEnchantListener)
            case INSULATION:    return safeLevel == 1 ? 0.75 : safeLevel == 2 ? 1.0 : 1.25;

            case BERSERKER:     return 0; // retired
            // BOOTS
            case AUTOSPEED:     return (safeLevel >= 2) ? 1 : 0; // speed amp: 0/1
            case JUMPBOOST:     return safeLevel - 1;    // jump amp: 0/1
            // FISHING
            case MULTI_CATCH:   return safeLevel == 1 ? 1 : safeLevel == 2 ? 2 : 3; // bonus fish when proc succeeds
            case LOOTER:        return 0.5 + safeLevel * 0.25;
            case QUICK_BITE:    return safeLevel * 0.10;
            default:            return 0;
        }
    }

    /** Web CE cobweb floor width (1 block high): I=3x3, II=4x4, III=5x5. */
    public static int getWebFloorSize(int level) {
        switch (level) {
            case 1:  return 3;
            case 2:  return 4;
            default: return 5;
        }
    }

    /** Proc chance (0–1) for fishing enchants that use a roll before applying {@link #getValue(int)}. */
    public double getProcChance(int level) {
        if (level <= 0) return 0;
        switch (this) {
            case MULTI_CATCH:
                // T1 17%, T2 22%, T3 27% — bonus fish, not every catch
                return 0.12 + level * 0.05;
            default:
                return 0;
        }
    }

    private String getRomanNumeral(int level) {
        switch (level) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(level);
        }
    }

    public enum EnchantType {
        WEAPON, ARMOR, BOOTS, BOW, FISHING_ROD, TOOL
    }

    public enum EnchantRarity {
        COMMON(org.bukkit.ChatColor.GREEN + "",    "Common"),
        RARE(org.bukkit.ChatColor.YELLOW + "",     "Rare"),
        LEGENDARY(org.bukkit.ChatColor.GOLD + "",  "Legendary");

        private final String color;
        private final String displayName;

        EnchantRarity(String color, String displayName) {
            this.color       = color;
            this.displayName = displayName;
        }

        public String getColor()       { return color; }
        public String getDisplayName() { return displayName; }
    }
}
