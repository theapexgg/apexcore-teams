package gg.theapex.core.pass;

import gg.theapex.core.ApexCore;
import gg.theapex.core.pets.PetType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Builds battle pass payout commands (YAML + default tiers).
 * S3: scarce free track, premium feels like a paid Spring-tier pass —
 * P4U3 set pieces, weekly vouchers only, L1 pets sparse, APEX key at 100/200.
 * Keep in sync with {@code scripts/battlepass_reward_logic.mjs}.
 */
public final class BattlePassRewardTable {

    public static final int MAX_LEVEL = 200;

    private BattlePassRewardTable() {}

    public static List<String> freeCommands(int level) {
        return freeReward(level).commands;
    }

    public static String freeName(int level) {
        return freeReward(level).name;
    }

    public static Material freeIcon(int level) {
        return freeReward(level).icon;
    }

    public static List<String> premiumCommands(int level) {
        return premiumReward(level).commands;
    }

    public static String premiumName(int level) {
        return premiumReward(level).name;
    }

    public static Material premiumIcon(int level) {
        return premiumReward(level).icon;
    }

    private static TierReward freeReward(int level) {
        if (level == MAX_LEVEL) {
            return bundle("&6&lUltimate Season Capstone", Material.EMERALD_BLOCK,
                    "crate key %player% event 1",
                    "crate key %player% spring 1",
                    "crate key %player% parkour 1",
                    "eco give %player% 1500");
        }
        if (level == 100) {
            return bundle("&6&lSeason Capstone", Material.EMERALD,
                    "crate key %player% event 1",
                    "crate key %player% spring 1",
                    "eco give %player% 1000");
        }
        if (level % 50 == 0) {
            int eco = level == 50 ? 700 : 900;
            return bundle("&e&lTier " + level + " Bounty", Material.TRIPWIRE_HOOK,
                    "crate key %player% spring 1",
                    "giveitem xpbottle_5k %player%",
                    "eco give %player% " + eco);
        }
        if (level % 25 == 0) {
            return bundle("&e&lTier " + level + " Cache", Material.TRIPWIRE_HOOK,
                    "crate key %player% vote 1",
                    "crate key %player% kill 1",
                    "eco give %player% " + Math.min(700, 400 + level));
        }
        if (level % 10 == 0) {
            return bundle("&e&lTier " + level + " Milestone", Material.TRIPWIRE_HOOK,
                    "crate key %player% " + freeDecadeKey(level) + " 1",
                    "eco give %player% " + Math.min(200, 120 + level / 2));
        }
        if (level % 5 == 0) {
            boolean xp = (level / 5) % 2 == 0;
            String item = xp ? "giveitem xpbottle_5k %player%" : "giveitem combatweb %player%";
            String name = xp ? "&7&lXP Booster" : "&7&lCombat Utility Bundle";
            Material icon = xp ? Material.EXP_BOTTLE : Material.WEB;
            return bundle(name, icon, item, "eco give %player% " + Math.min(100, 50 + level / 4));
        }

        int mod = level % 4;
        if (mod == 1) {
            return bundle("&7&lSupply Drop", Material.GOLD_NUGGET,
                    "eco give %player% " + smallFreeEco(level));
        }
        if (mod == 2) {
            int idx = (level / 4) % 3;
            String[] items = {
                    "giveitem xpbottle_5k %player%",
                    "giveitem combatweb %player%",
                    "giveitem book_common %player%"
            };
            String[] names = {"&7&lXP Tonic", "&7&lCombat Web", "&7&lCommon Enchant"};
            Material[] icons = {Material.EXP_BOTTLE, Material.WEB, Material.BOOK};
            return bundle(names[idx], icons[idx], items[idx]);
        }
        if (mod == 3) {
            return bundle("&7&lMobCoin Stipend", Material.INK_SACK,
                    "mobcoins give %player% " + (10 + level / 10));
        }
        return bundle("&7&lPatrol Payout", Material.INK_SACK,
                "eco give %player% " + tinyFreeEco(level));
    }

    private static TierReward premiumReward(int level) {
        if (level == MAX_LEVEL) {
            return bundle("&6&lAPEX+ Ultimate Grand Prize", Material.NETHER_STAR,
                    "crate key %player% apex 1",
                    "giveitem setp4u3_immortal_random %player%",
                    "giveitem setp4u3_oblivion_random %player%",
                    "giveitem voucher_apex_weekly %player%",
                    "eco give %player% 2000",
                    "mobcoins give %player% 250");
        }
        if (level == 100) {
            return bundle("&6&lAPEX+ Grand Prize", Material.NETHER_STAR,
                    "crate key %player% apex 1",
                    "giveitem setp4u3_blackbeard_random %player%",
                    "giveitem voucher_apex_weekly %player%",
                    "eco give %player% 1500",
                    "mobcoins give %player% 120");
        }
        if (level % 50 == 0) {
            int eco = level == 50 ? 800 : 900;
            int mob = level == 50 ? 70 : 90;
            if (level == 50) {
                return bundle("&6&lTier 50 Premium Cache", Material.TRIPWIRE_HOOK,
                        "crate key %player% event 1",
                        "crate key %player% spring 1",
                        "giveitem vault_unlocker %player%",
                        "mobcoins give %player% " + mob,
                        "eco give %player% " + eco);
            }
            // 150 — Shrine Piece (decade-50 would never fire under %50)
            return bundle("&6&lTier 150 Premium Cache", Material.TRIPWIRE_HOOK,
                    "crate key %player% event 1",
                    "crate key %player% spring 1",
                    "giveitem setp4u3_aether_random %player%",
                    "mobcoins give %player% " + mob,
                    "eco give %player% " + eco);
        }
        if (level % 25 == 0) {
            return bundle("&6&lTier " + level + " Premium Bundle", Material.TRIPWIRE_HOOK,
                    "crate key %player% kill 1",
                    "crate key %player% vote 1",
                    "mobcoins give %player% " + (50 + level / 5),
                    "eco give %player% " + Math.min(500, 300 + level / 2));
        }
        if (level % 10 == 0) {
            DecadeExtra extra = premiumDecadeExtras(level);
            List<String> cmds = new ArrayList<>(extra.commands);
            cmds.add("eco give %player% " + Math.min(300, 180 + level / 2));
            if (level <= 100) {
                cmds.add("mobcoins give %player% " + (40 + level / 4));
            }
            return bundle(extra.name, extra.icon, cmds);
        }
        if (level % 5 == 0) {
            int idx = ((level / 5) - 1) % PREM_FIVE_ITEMS.length;
            PremFiveSlot slot = PREM_FIVE_ITEMS[idx];
            return bundle(slot.name, slot.icon,
                    slot.command,
                    "mobcoins give %player% " + (22 + level / 8),
                    "eco give %player% " + Math.min(150, 80 + level / 5));
        }

        int mod = level % 3;
        if (mod == 0) {
            return bundle("&6&lMobCoin Boost", Material.GOLD_INGOT,
                    "mobcoins give %player% " + (18 + level / 8));
        }
        if (mod == 1) {
            return bundle("&6&lPremium Stipend", Material.GOLD_NUGGET,
                    "eco give %player% " + smallPremEco(level));
        }
        String pot = (level / 3) % 2 == 0
                ? "giveitem pot_strength2_burst %player%"
                : "giveitem pot_hyper %player%";
        return bundle("&6&lCombat Consumable", Material.POTION, pot);
    }

    private static int decadeCycle(int level) {
        int c = level % 100;
        return c == 0 ? 100 : c;
    }

    private static String freeDecadeKey(int level) {
        switch (decadeCycle(level)) {
            case 10: case 30: return "vote";
            case 20: case 70: return "kill";
            case 40: case 80: return "parkour";
            case 50: case 90: return "event";
            case 60: return "koth";
            default: return "vote";
        }
    }

    /**
     * Premium every-10 milestones. First 100 = utility + one Drip Piece;
     * 110–190 = stronger keys/books + more setp4u3 Pieces + L1 pets + weekly vouchers.
     */
    private static DecadeExtra premiumDecadeExtras(int level) {
        int cycle = decadeCycle(level);
        boolean secondHalf = level > 100;

        if (!secondHalf) {
            switch (cycle) {
                case 10:
                    return new DecadeExtra("&6&lPremium Utility Pack", Material.PAPER,
                            "giveitem rename %player%",
                            "giveitem stattrak %player%",
                            "mobcoins give %player% 40");
                case 20:
                    return new DecadeExtra("&6&lPremium Key Bundle", Material.TRIPWIRE_HOOK,
                            "crate key %player% spring 1",
                            "crate key %player% event 1");
                case 30:
                    return new DecadeExtra("&6&lRare Enchant Tome", Material.BOOK,
                            "giveitem book_rare %player%",
                            "mobcoins give %player% 35");
                case 40:
                    return new DecadeExtra("&6&lStimulant Pack", Material.POTION,
                            "giveitem pot_strength2_burst %player%",
                            "giveitem pot_hyper %player%");
                case 50:
                    // Handled on %50 tier (50 = vault, 150 = Shrine) — keep fallback if order changes
                    return new DecadeExtra("&6&lVault Unlocker", Material.PAPER,
                            "giveitem vault_unlocker %player%",
                            "mobcoins give %player% 50");
                case 60:
                    return new DecadeExtra("&6&lKOTH Key Cache", Material.TRIPWIRE_HOOK,
                            "crate key %player% koth 1",
                            "mobcoins give %player% 45");
                case 70:
                    return new DecadeExtra("&d&lDrip Piece", Material.DIAMOND_CHESTPLATE,
                            "giveitem setp4u3_immortal_random %player%");
                case 80:
                    return new DecadeExtra("&e&lSpecial Kit Voucher", Material.PAPER,
                            "giveitem voucher_special_kit %player%");
                case 90:
                    return new DecadeExtra("&6&lEvent Key Cache", Material.TRIPWIRE_HOOK,
                            "crate key %player% event 1",
                            "giveitem kill_money_booster %player%",
                            "mobcoins give %player% 75");
                default:
                    return new DecadeExtra("&6&lPremium Milestone", Material.TRIPWIRE_HOOK);
            }
        }

        switch (cycle) {
            case 10:
                return new DecadeExtra("&6&lEnchant Resupply", Material.BOOK,
                        "giveitem book_rare %player%",
                        "giveitem book_common %player%",
                        "mobcoins give %player% 45");
            case 20:
                return new DecadeExtra("&c&lArsenal Piece", Material.DIAMOND_CHESTPLATE,
                        "giveitem setp4u3_blackbeard_random %player%");
            case 30:
                return new DecadeExtra("&6&lLegendary Tome", Material.BOOK,
                        "giveitem book_legendary %player%");
            case 40:
                return new DecadeExtra("&6&lRage Serum Pack", Material.POTION,
                        "giveitem pot_strength3 %player%",
                        "mobcoins give %player% 55");
            case 50:
                return new DecadeExtra("&9&lShrine Piece", Material.DIAMOND_CHESTPLATE,
                        "giveitem setp4u3_aether_random %player%");
            case 60:
                return new DecadeExtra("&6&lCheetah Pet (Lv.1)", Material.SKULL_ITEM,
                        "pet give %player% cheetah 1");
            case 70:
                return new DecadeExtra("&6&lEvent & Spring Keys", Material.TRIPWIRE_HOOK,
                        "crate key %player% event 1",
                        "crate key %player% spring 1");
            case 80:
                return new DecadeExtra("&a&lSerpent Weekly Voucher", Material.PAPER,
                        "giveitem voucher_serpent_weekly %player%");
            case 90:
                return new DecadeExtra("&6&lRhino Pet (Lv.1)", Material.SKULL_ITEM,
                        "pet give %player% rhino 1");
            default:
                return new DecadeExtra("&6&lPremium Milestone", Material.TRIPWIRE_HOOK);
        }
    }

    private static int smallFreeEco(int level) {
        return Math.min(80, 40 + level / 4);
    }

    private static int tinyFreeEco(int level) {
        return Math.min(50, 25 + level / 5);
    }

    private static int smallPremEco(int level) {
        return Math.min(100, 50 + level / 4);
    }

    private static TierReward bundle(String name, Material icon, String... commands) {
        return new TierReward(name, icon, Arrays.asList(commands));
    }

    private static TierReward bundle(String name, Material icon, List<String> commands) {
        return new TierReward(name, icon, commands);
    }

    private static final PremFiveSlot[] PREM_FIVE_ITEMS = {
            new PremFiveSlot("&6&lTitan Stimulant", Material.POTION, "giveitem pot_strength2_burst %player%"),
            new PremFiveSlot("&6&lAPEX Stim", Material.POTION, "giveitem pot_hyper %player%"),
            new PremFiveSlot("&6&lCombat Web", Material.WEB, "giveitem combatweb %player%"),
            new PremFiveSlot("&6&lRare Combat Web", Material.WEB, "giveitem rarecombatweb %player%"),
            new PremFiveSlot("&6&lCommon Enchant", Material.BOOK, "giveitem book_common %player%"),
            new PremFiveSlot("&b&lRename Token", Material.PAPER, "giveitem rename %player%"),
            new PremFiveSlot("&a&lSmall Money Pouch", Material.ENDER_CHEST, "giveitem money_pouch_small %player%")
    };

    private static class TierReward {
        final String name;
        final Material icon;
        final List<String> commands;

        TierReward(String name, Material icon, List<String> commands) {
            this.name = name;
            this.icon = icon;
            this.commands = commands;
        }
    }

    private static class DecadeExtra {
        final String name;
        final Material icon;
        final List<String> commands;

        DecadeExtra(String name, Material icon, String... commands) {
            this.name = name;
            this.icon = icon;
            this.commands = Arrays.asList(commands);
        }
    }

    private static class PremFiveSlot {
        final String name;
        final Material icon;
        final String command;

        PremFiveSlot(String name, Material icon, String command) {
            this.name = name;
            this.icon = icon;
            this.command = command;
        }
    }

    /** Returns null when valid, otherwise a player-safe error reason. */
    public static String validateCommand(ApexCore plugin, String rawCmd) {
        if (rawCmd == null || rawCmd.trim().isEmpty()) return null;
        String[] parts = rawCmd.trim().split("\\s+");
        if (parts.length == 0) return null;

        if (parts[0].equalsIgnoreCase("crate") && parts.length >= 3 && parts[1].equalsIgnoreCase("key")) {
            if (parts.length < 5) return "Invalid crate key command.";
            String crateId = parts[3].toLowerCase(Locale.ROOT);
            if (plugin.getCrateManager().getCrate(crateId) == null) {
                return "Unknown crate type: " + crateId;
            }
            return null;
        }

        if (parts[0].equalsIgnoreCase("pet") && parts.length >= 2 && parts[1].equalsIgnoreCase("give")) {
            if (parts.length < 5) return "Invalid pet give command.";
            try {
                PetType.valueOf(parts[3].toUpperCase(Locale.ROOT));
                int lvl = Integer.parseInt(parts[4]);
                if (lvl < 1 || lvl > 3) return "Invalid pet level.";
            } catch (Exception ex) {
                return "Invalid pet type or level.";
            }
            return null;
        }

        if (parts[0].equalsIgnoreCase("mobcoins") && parts.length >= 2
                && (parts[1].equalsIgnoreCase("give") || parts[1].equalsIgnoreCase("add"))) {
            if (parts.length < 4) return "Invalid mobcoins command.";
            try {
                int amount = Integer.parseInt(parts[3]);
                if (amount <= 0) return "Invalid mobcoin amount.";
            } catch (NumberFormatException ex) {
                return "Invalid mobcoin amount.";
            }
            return null;
        }

        return null;
    }

    public static boolean executeCommand(ApexCore plugin, Player player, String rawCmd) {
        String cmd = rawCmd.replace("%player%", player.getName()).trim();
        String[] parts = cmd.split("\\s+");
        if (parts.length == 0) return true;

        // Direct Vault/ApexEconomy deposit — do not rely on /eco existing.
        if (parts[0].equalsIgnoreCase("eco") && parts.length >= 4 && parts[1].equalsIgnoreCase("give")) {
            Player target = Bukkit.getPlayerExact(parts[2]);
            if (target == null || !target.isOnline()) return false;
            double amount;
            try {
                amount = Double.parseDouble(parts[3]);
            } catch (NumberFormatException ex) {
                return false;
            }
            if (!Double.isFinite(amount) || amount <= 0) return false;
            if (plugin.getEconomyManager() == null) return false;
            plugin.getEconomyManager().deposit(target, amount, false);
            target.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                    "&6&lAPEX Pass &8» &7You received &a$" + String.format(Locale.US, "%,.0f", amount) + "&7."));
            return true;
        }

        if (parts[0].equalsIgnoreCase("mobcoins") && parts.length >= 4
                && (parts[1].equalsIgnoreCase("give") || parts[1].equalsIgnoreCase("add"))) {
            Player target = Bukkit.getPlayerExact(parts[2]);
            if (target == null || !target.isOnline()) return false;
            int amount = Integer.parseInt(parts[3]);
            plugin.getPlayerDataManager().addMobCoins(target.getUniqueId(), amount);
            target.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                    "&6&lAPEX &8» &7You received &6" + amount + " &eMobCoins&7!"));
            return true;
        }

        if (parts[0].equalsIgnoreCase("crate") && parts.length >= 5 && parts[1].equalsIgnoreCase("key")) {
            Player target = Bukkit.getPlayerExact(parts[2]);
            if (target == null || !target.isOnline()) return false;
            String crateId = parts[3].toLowerCase(Locale.ROOT);
            int amount = Integer.parseInt(parts[4]);
            if (plugin.getCrateManager().getCrate(crateId) == null) return false;
            plugin.getCrateManager().giveKey(target, crateId, amount);
            return true;
        }

        if (parts[0].equalsIgnoreCase("pet") && parts.length >= 5 && parts[1].equalsIgnoreCase("give")) {
            Player target = Bukkit.getPlayerExact(parts[2]);
            if (target == null || !target.isOnline()) return false;
            PetType type = PetType.valueOf(parts[3].toUpperCase(Locale.ROOT));
            int level = Integer.parseInt(parts[4]);
            ItemStack pet = plugin.getPetManager().createPetItem(type, level);
            target.getInventory().addItem(pet);
            target.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&',
                    "&6&lPET &8» &aYou received a &lLvl " + level + " " + type.name() + " Pet&a!"));
            return true;
        }

        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    /**
     * Caps legacy YAML {@code eco give} amounts to combat-economy season targets so old
     * battlepass_rewards.yml files do not dump tens of thousands of dollars.
     */
    public static String normalizeEconomyCommand(String rawCmd, int level, boolean premium) {
        if (rawCmd == null) return null;
        String cmd = rawCmd.trim();
        String[] parts = cmd.split("\\s+");
        if (parts.length < 4) return cmd;
        if (!parts[0].equalsIgnoreCase("eco") || !parts[1].equalsIgnoreCase("give")) return cmd;
        double amount;
        try {
            amount = Double.parseDouble(parts[3]);
        } catch (NumberFormatException ex) {
            return cmd;
        }
        double cap = ecoCapForLevel(level, premium);
        if (amount > cap) amount = cap;
        return "eco give " + parts[2] + " " + (long) Math.floor(amount);
    }

    private static double ecoCapForLevel(int level, boolean premium) {
        if (level >= MAX_LEVEL) return premium ? 2000 : 1500;
        if (level >= 100) return premium ? 1500 : 1000;
        if (level % 50 == 0) return premium ? 900 : 700;
        if (level % 25 == 0) return premium ? 500 : 400;
        if (level % 10 == 0) return premium ? 300 : 200;
        if (level % 5 == 0) return premium ? 150 : 100;
        return premium ? 120 : 80;
    }
}
