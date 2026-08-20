package gg.theapex.core.duels;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;

/**
 * Predefined duel kits. Each kit provides a full loadout.
 * Add new kits here — they auto-appear in /duel invite flow.
 *
 * <p>Layout follows MMC / practice-style archetypes: pearls + Speed II on combat kits,
 * NoDebuff = heal splash wall (no gapples), Gapple = diamond + apple sustain.
 */
public enum DuelKit {

    OWN_ITEMS("Own Items", Material.CHEST, "Use your own current inventory") {
        @Override public ItemStack[] getArmor()    { return null; }
        @Override public ItemStack[] getContents() { return null; }
    },

    NO_DEBUFF("NoDebuff", Material.DIAMOND_SWORD, "Classic NoDebuff") {
        @Override
        public ItemStack[] getArmor() {
            return diamondProtArmor(true);
        }

        @Override
        public ItemStack[] getContents() {
            ItemStack speedPot = makeSplashPotion(PotionType.SPEED, true, true);
            ItemStack healPot  = makeSplashPotion(PotionType.INSTANT_HEAL, true, false);

            ItemStack[] inv = new ItemStack[36];
            inv[0] = diamondSharpSword();
            inv[1] = new ItemStack(Material.ENDER_PEARL, 16);
            inv[2] = speedPot.clone();        // 1× Speed II in hotbar
            fillSlots(inv, 9, 11, speedPot);  // extra speeds in inventory
            fillSlots(inv, 3, 7, healPot);    // hotbar healing
            inv[8] = new ItemStack(Material.COOKED_BEEF, 64);
            fillSlots(inv, 12, 35, healPot);  // inventory healing
            return inv;
        }
    },

    GAPPLE("Gapple", Material.GOLDEN_APPLE, "") {
        @Override
        public ItemStack[] getArmor() {
            return diamondProtArmor(false);
        }

        @Override
        public ItemStack[] getContents() {
            ItemStack speedPot = makeSplashPotion(PotionType.SPEED, true, true);

            ItemStack[] inv = new ItemStack[36];
            inv[0] = diamondSharpSword();
            inv[1] = new ItemStack(Material.ENDER_PEARL, 16);
            inv[2] = speedPot.clone();
            inv[3] = new ItemStack(Material.GOLDEN_APPLE, 64, (short) 1); // enchanted (notch) apples
            fillSlots(inv, 9, 10, speedPot);  // 2 extra speeds in inventory
            return inv;
        }
    },

    APEX_GKIT("APEX GKit", Material.DIAMOND_CHESTPLATE, "APEX ranked tournament class") {
        @Override
        public ItemStack[] getArmor() {
            ItemStack helmet = enchant(new ItemStack(Material.DIAMOND_HELMET), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            ItemStack chest  = enchant(new ItemStack(Material.DIAMOND_CHESTPLATE), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            ItemStack legs   = enchant(new ItemStack(Material.DIAMOND_LEGGINGS), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            ItemStack boots  = enchant(new ItemStack(Material.DIAMOND_BOOTS), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
            applyUnbreaking(helmet, chest, legs, boots);
            return new ItemStack[]{ boots, legs, chest, helmet };
        }

        @Override
        public ItemStack[] getContents() {
            ItemStack speedPot = makeSplashPotion(PotionType.SPEED, true, true);
            ItemStack bow = enchant(new ItemStack(Material.BOW), Enchantment.ARROW_DAMAGE, 5);
            enchant(bow, Enchantment.ARROW_KNOCKBACK, 2);
            enchant(bow, Enchantment.ARROW_INFINITE, 1);
            enchant(bow, Enchantment.DURABILITY, 5);

            ItemStack[] inv = new ItemStack[36];
            inv[0] = diamondSharpSword();
            inv[1] = new ItemStack(Material.FISHING_ROD);
            inv[2] = new ItemStack(Material.ENDER_PEARL, 16);
            inv[3] = new ItemStack(Material.GOLDEN_APPLE, 12);
            inv[4] = new ItemStack(Material.COOKED_BEEF, 32);
            inv[5] = bow;
            inv[6] = new ItemStack(Material.ARROW, 48);
            inv[7] = speedPot.clone();
            fillSlots(inv, 9, 10, speedPot);
            return inv;
        }
    },

    ARCHER("Archer", Material.BOW, "Bow pressure — rod, pearls, Speed II, light armor") {
        @Override
        public ItemStack[] getArmor() {
            ItemStack helmet = enchant(new ItemStack(Material.LEATHER_HELMET), Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack chest  = enchant(new ItemStack(Material.CHAINMAIL_CHESTPLATE), Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack legs   = enchant(new ItemStack(Material.LEATHER_LEGGINGS), Enchantment.PROTECTION_ENVIRONMENTAL, 2);
            ItemStack boots  = enchant(new ItemStack(Material.CHAINMAIL_BOOTS), Enchantment.PROTECTION_PROJECTILE, 4);
            return new ItemStack[]{ boots, legs, chest, helmet };
        }

        @Override
        public ItemStack[] getContents() {
            ItemStack bow = enchant(new ItemStack(Material.BOW), Enchantment.ARROW_DAMAGE, 5);
            enchant(bow, Enchantment.ARROW_INFINITE, 1);
            enchant(bow, Enchantment.ARROW_KNOCKBACK, 2);

            ItemStack sword    = enchant(new ItemStack(Material.STONE_SWORD), Enchantment.DAMAGE_ALL, 2);
            ItemStack speedPot = makeSplashPotion(PotionType.SPEED, true, true);
            ItemStack healPot  = makeSplashPotion(PotionType.INSTANT_HEAL, true, false);

            ItemStack[] inv = new ItemStack[36];
            inv[0] = bow;
            inv[1] = sword;
            inv[2] = new ItemStack(Material.ARROW, 1);
            inv[3] = new ItemStack(Material.FISHING_ROD);
            inv[4] = new ItemStack(Material.ENDER_PEARL, 16);
            fillSlots(inv, 5, 8, speedPot);    // 4× Speed II splash
            fillSlots(inv, 9, 14, healPot);    // 6× Instant Health II splash
            return inv;
        }
    };

    // ── Metadata ────────────────────────────────────────
    private final String displayName;
    private final Material icon;
    private final String description;

    DuelKit(String displayName, Material icon, String description) {
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
    }

    public String getDisplayName() { return displayName; }
    public Material getIcon()      { return icon; }
    public String getDescription() { return description; }

    public abstract ItemStack[] getArmor();
    public abstract ItemStack[] getContents();

    // ── Helpers ─────────────────────────────────────────
    protected static ItemStack enchant(ItemStack item, Enchantment enchantment, int level) {
        item.addUnsafeEnchantment(enchantment, level);
        return item;
    }

    protected static void applyUnbreaking(ItemStack... items) {
        for (ItemStack item : items) {
            item.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        }
    }

    protected static ItemStack[] diamondProtArmor(boolean featherFallingBoots) {
        ItemStack helmet = enchant(new ItemStack(Material.DIAMOND_HELMET), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        ItemStack chest  = enchant(new ItemStack(Material.DIAMOND_CHESTPLATE), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        ItemStack legs   = enchant(new ItemStack(Material.DIAMOND_LEGGINGS), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        ItemStack boots  = enchant(new ItemStack(Material.DIAMOND_BOOTS), Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        if (featherFallingBoots) {
            enchant(boots, Enchantment.PROTECTION_FALL, 4);
        }
        applyUnbreaking(helmet, chest, legs, boots);
        return new ItemStack[]{ boots, legs, chest, helmet };
    }

    protected static ItemStack diamondSharpSword() {
        ItemStack sword = enchant(new ItemStack(Material.DIAMOND_SWORD), Enchantment.DAMAGE_ALL, 5);
        enchant(sword, Enchantment.DURABILITY, 3);
        return sword;
    }

    protected static void fillSlots(ItemStack[] inv, int fromInclusive, int toInclusive, ItemStack template) {
        if (template == null) return;
        int start = Math.max(0, fromInclusive);
        int end = Math.min(inv.length - 1, toInclusive);
        ItemStack stack = template.clone();
        for (int i = start; i <= end; i++) {
            inv[i] = stack.clone();
        }
    }

    @SuppressWarnings("deprecation")
    protected static ItemStack makeSplashPotion(PotionType type, boolean splash, boolean extended) {
        Potion potion = new Potion(type, 2, splash, extended);
        return potion.toItemStack(1);
    }

    public static DuelKit fromName(String name) {
        for (DuelKit k : values()) {
            if (k.name().equalsIgnoreCase(name) || k.displayName.equalsIgnoreCase(name)) return k;
        }
        return OWN_ITEMS;
    }

    /** Applies tournament/duel loadout (not {@link #OWN_ITEMS}). */
    public void applyTo(org.bukkit.entity.Player player) {
        if (this == OWN_ITEMS || player == null) return;
        player.getInventory().clear();
        ItemStack[] armor = getArmor();
        if (armor != null) {
            player.getInventory().setArmorContents(armor);
        }
        ItemStack[] contents = getContents();
        if (contents != null) {
            player.getInventory().setContents(contents);
        }
        player.updateInventory();
    }

    public static DuelKit forTournament(String name) {
        DuelKit kit = fromName(name);
        return kit == OWN_ITEMS ? GAPPLE : kit;
    }

    public static String[] tournamentKitNames() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (DuelKit k : values()) {
            if (k != OWN_ITEMS) names.add(k.name().toLowerCase());
        }
        return names.toArray(new String[0]);
    }
}
