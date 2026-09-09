package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.AdminItemGUI;
import gg.theapex.core.sets.SetBonus;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * APEX GiveItem Command — Admin item distribution system
 * 
 * Provides both GUI and CLI access to server items including:
 * - Special items (flares, tokens, passes)
 * - Combat items (potions, swords, armor)
 * - Set pieces and loadout vouchers
 * - Crate keys and economy items
 * - Pets and cosmetics
 */
public class GiveItemCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private final AdminItemGUI gui;
    
    private static final String PREFIX = ChatColor.translateAlternateColorCodes('&', "&6&lAPEX &8» &7");

    public GiveItemCommand(ApexCore plugin, AdminItemGUI gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // ─── Permission Check ────────────────────────────────────────────────
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "You do not have access to this command.");
            return true;
        }

        // ─── No Arguments: Open GUI ──────────────────────────────────────────
        if (args.length == 0) {
            if (sender instanceof Player) {
                gui.open((Player) sender);
            } else {
                sender.sendMessage(PREFIX + ChatColor.RED + "Console must specify: /giveitem give <itemId> <player>");
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        // ─── Subcommand: help ────────────────────────────────────────────────
        if (sub.equals("help")) {
            sendHelp(sender);
            return true;
        }

        // ─── Subcommand: categories ──────────────────────────────────────────
        if (sub.equals("categories")) {
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "Available categories:");
            sender.sendMessage(ChatColor.GRAY + " " + String.join(ChatColor.DARK_GRAY + " | " + ChatColor.GRAY, gui.getCategoryIds()));
            return true;
        }

        // ─── Subcommand: list ────────────────────────────────────────────────
        if (sub.equals("list")) {
            if (args.length < 2) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /giveitem list <category>");
                sender.sendMessage(ChatColor.GRAY + "Tip: Use /giveitem categories to see all categories.");
                return true;
            }
            String category = args[1].toLowerCase();
            List<String> ids = gui.getItemIdsByCategory(category);
            if (ids.isEmpty()) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Category '" + category + "' does not exist or is empty.");
                return true;
            }
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "Items in category '" + ChatColor.GOLD + category + ChatColor.YELLOW + "':");
            sendWrappedItemIds(sender, ids);
            return true;
        }

        // ─── Subcommand: search ──────────────────────────────────────────────
        if (sub.equals("search")) {
            if (args.length < 2) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /giveitem search <query>");
                return true;
            }
            String query = args[1].toLowerCase();
            java.util.LinkedHashSet<String> matchSet = new java.util.LinkedHashSet<>();
            for (String category : gui.getCategoryIds()) {
                if ("all".equalsIgnoreCase(category)) continue;
                for (String id : gui.getItemIdsByCategory(category)) {
                    if (id.contains(query)) {
                        matchSet.add(id);
                    }
                }
            }
            if (matchSet.isEmpty()) {
                sender.sendMessage(PREFIX + ChatColor.RED + "No items matched query: " + ChatColor.WHITE + query);
                return true;
            }
            java.util.List<String> matches = new java.util.ArrayList<>(matchSet);
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "Found " + ChatColor.GOLD + matches.size() + ChatColor.YELLOW + " matching items:");
            sendWrappedItemIds(sender, matches);
            return true;
        }

        // ─── Subcommand: give ────────────────────────────────────────────────
        if (sub.equals("give")) {
            if (args.length < 2) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /giveitem give <itemId> [player]");
                return true;
            }
            String itemId = args[1].toLowerCase();
            Player target = resolveTarget(sender, args, 2);
            if (target == null) return true;
            return giveItemById(sender, target, itemId);
        }

        // ─── Legacy Support: /giveitem <itemId> [player] ────────────────────
        String type = sub;
        Player target = resolveTarget(sender, args, 1);
        if (target == null) {
            return true;
        }

        return giveItemById(sender, target, type);
    }

    // ═════════════════════════════════════════════════════════════════════
    //  GIVE FLOW
    // ═════════════════════════════════════════════════════════════════════

    private boolean giveItemById(CommandSender sender, Player target, String itemId) {
        ItemStack item = resolveItem(itemId);
        
        if (item != null) {
            target.getInventory().addItem(item);
            String itemName = item.hasItemMeta() && item.getItemMeta().hasDisplayName()
                    ? item.getItemMeta().getDisplayName()
                    : ChatColor.YELLOW + item.getType().name().replace("_", " ");
            
            sender.sendMessage(PREFIX + ChatColor.GREEN + "Gave " + itemName + ChatColor.GREEN 
                    + " to " + ChatColor.WHITE + target.getName() + ChatColor.GREEN + ".");
            
            if (!sender.equals(target)) {
                target.sendMessage(PREFIX + ChatColor.GRAY + "You received " + itemName + ChatColor.GRAY + ".");
            }
            return true;
        }

        // Item not found
        sender.sendMessage(PREFIX + ChatColor.RED + "Unknown item ID: " + ChatColor.WHITE + itemId);
        sender.sendMessage(ChatColor.GRAY + "Use " + ChatColor.YELLOW + "/giveitem search <query>" 
                + ChatColor.GRAY + " to find items.");
        sender.sendMessage(ChatColor.GRAY + "Or use " + ChatColor.YELLOW + "/giveitem" 
                + ChatColor.GRAY + " to open the item GUI.");
        return true;
    }

    // ═════════════════════════════════════════════════════════════════════
    //  ITEM RESOLUTION
    // ═════════════════════════════════════════════════════════════════════

    /** Resolves a giveitem id for crate previews (clone safe for display). */
    public ItemStack resolvePreviewItem(String itemId) {
        if (itemId == null) return null;
        String id = itemId.toLowerCase().trim();
        if (id.startsWith("money_pouch_") && plugin.getMoneyPouchManager() != null) {
            ItemStack preview = plugin.getMoneyPouchManager().createPreviewPouch(id.substring("money_pouch_".length()));
            return preview != null ? preview : null;
        }
        ItemStack item = resolveItem(id);
        return item != null ? item.clone() : null;
    }

    /** Fresh giveitem stack for vault / bundle payouts (rolled pouches, not previews). */
    public ItemStack createItem(String itemId) {
        if (itemId == null || itemId.trim().isEmpty()) {
            return null;
        }
        ItemStack item = resolveItem(itemId.toLowerCase().trim());
        return item != null ? item.clone() : null;
    }

    /**
     * Gives an item to a player without admin permission checks or chat feedback.
     * Used by crate rewards and other automated payouts.
     *
     * @return true if the item id resolved and was given (or dropped at feet)
     */
    public boolean giveToPlayerSilent(Player target, String itemId) {
        if (target == null || itemId == null || itemId.trim().isEmpty()) return false;
        ItemStack item = resolveItem(itemId.toLowerCase().trim());
        if (item == null) return false;
        if (target.getInventory().firstEmpty() != -1) {
            target.getInventory().addItem(item);
        } else {
            target.getWorld().dropItemNaturally(target.getLocation(), item);
        }
        return true;
    }

    /** True when {@code giveitem <id> %player%} should use {@link #giveToPlayerSilent}. */
    public static boolean isSilentGiveItemCommand(String command) {
        if (command == null) return false;
        String trimmed = command.trim().toLowerCase();
        return trimmed.startsWith("giveitem ");
    }

    /** Extracts item id from {@code giveitem <id> %player%} (player arg ignored). */
    public static String extractGiveItemIdFromCommand(String command) {
        if (command == null) return null;
        String trimmed = command.trim().toLowerCase();
        if (!trimmed.startsWith("giveitem ")) return null;
        String[] parts = trimmed.split("\\s+");
        if (parts.length < 2) return null;
        return parts[1];
    }

    /**
     * Resolves an item ID string to an actual ItemStack.
     *
     * Priority:
     * 1. GUI-registered items (from AdminItemGUI categories)
     * 2. Set pieces (set_*)
     * 3. Hardcoded legacy items (switch statement)
     * 4. Pet items (pet_*)
     * 5. apex_* aliases used in crates.yml (e.g. apex_armandossword)
     */
    private ItemStack resolveItem(String type) {
        if (type == null || type.trim().isEmpty()) return null;
        type = type.toLowerCase().trim();

        ItemStack direct = resolveItemDirect(type);
        if (direct != null) return direct;

        if (type.startsWith("apex_")) {
            String stripped = type.substring(5);
            ItemStack aliased = resolveItemDirect(stripped);
            if (aliased == null) return null;
            if (plugin.getItemManager().isPremiumCrateWeaponId(type)) {
                return plugin.getItemManager().applyPremiumWeaponCustomEnchants(aliased);
            }
            return aliased;
        }
        return null;
    }

    private ItemStack resolveItemDirect(String type) {
        // Money pouches are always created fresh (rolled amount, ender chest item).
        ItemStack moneyPouch = resolveMoneyPouch(type);
        if (moneyPouch != null) {
            return moneyPouch;
        }

        // Random set / seasonal pieces before GUI clone — catalog icons are a single chestplate.
        if (type.startsWith("setp4u3_")) {
            ItemStack randomP4 = resolveSetP4U3RandomItem(type);
            if (randomP4 != null) {
                return randomP4;
            }
        } else if (type.startsWith("set_")) {
            ItemStack randomItem = resolveSetRandomItem(type);
            if (randomItem != null) {
                return randomItem;
            }
        }
        ItemStack seasonalPiece = resolveSeasonalSpecialPiece(type);
        if (seasonalPiece != null) {
            return seasonalPiece;
        }

        // ─── Priority 1: GUI Items ───────────────────────────────────────────
        ItemStack guiItem = gui.createGiveItem(type);
        if (guiItem != null) {
            return guiItem;
        }

        // ─── Priority 2: Named set pieces (P5U5 default, setp4u3_ = P4U3) ─
        if (type.startsWith("setp4u3_")) {
            return resolveSetP4U3Item(type);
        }
        if (type.startsWith("set_")) {
            return resolveSetItem(type);
        }

        // ─── Priority 3: Hardcoded Items ─────────────────────────────────────
        switch (type) {
            // ── Special Items ─────────────────────────────────────────────
            case "flare":
            case "koth":
                return plugin.getItemManager().getKothFlare();
            case "hardpointflare":
            case "hpflare":
            case "hardpoint_starter":
                return plugin.getItemManager().getHardpointFlare();
            case "stattrak":
                return plugin.getItemManager().getStatTrak();
            case "supplysignal":
                return plugin.getItemManager().getSupplySignal();
            case "adminhead":
                return plugin.getItemManager().createHead("Apex");

            // ── Kits & Tokens ─────────────────────────────────────────────
            case "apexpass":
            case "pass":
                return plugin.getItemManager().createApexPass();
            case "rename":
            case "token":
                return plugin.getItemManager().getRenameToken();
            case "enchant_removal":
            case "ceremoval":
            case "disenchant":
                return plugin.getItemManager().createEnchantRemovalToken();

            // ── Rank Redeems ──────────────────────────────────────────────
            case "redeemvanguard":
                return plugin.getItemManager().createRankNametag("Vanguard");
            case "redeemserpent":
                return plugin.getItemManager().createRankNametag("Serpent");
            case "redeemapex":
                return plugin.getItemManager().createRankNametag("APEX");
            case "redeemwarrior":
                return plugin.getItemManager().createRankNametag("Warrior");

            // ── Mystery Books ─────────────────────────────────────────────
            case "book_common":
                return plugin.getItemManager().getMysteryBook("Common");
            case "book_rare":
                return plugin.getItemManager().getMysteryBook("Rare");
            case "book_legendary":
                return plugin.getItemManager().getMysteryBook("Legendary");
            case "book_sharp5":
            case "book_sharpv":
                return plugin.getItemManager().getSharpnessVBook();
            case "book_prot4":
            case "book_prot1":
                return plugin.getItemManager().getProtectionIVBook();

            // ── Combat Items ──────────────────────────────────────────────
            case "combatweb":
                return plugin.getItemManager().getCombatWeb(4);
            case "rarecombatweb":
                return plugin.getItemManager().getRareCombatWeb(2);
            case "switch":
            case "switcher":
            case "switch_snowball":
            case "switchsnowball":
                return plugin.getItemManager().createSwitchSnowballs(8);
            case "web_breaker":
            case "webbreaker":
                return plugin.getItemManager().createWebBreaker();
            case "damagesword":
                return plugin.getItemManager().createDamageSword(3);
            case "damagesword_5":
                return plugin.getItemManager().createDamageSword(5);
            case "damagesword_10":
                return plugin.getItemManager().createDamageSword(
                        plugin.getItemManager().getWeaponDamageCapPercent());
            case "blackbeardsword":
            case "arsenalsword":
            case "arsenalblade":
                return plugin.getItemManager().createBlackbeardSword();
            case "immortalsword":
            case "dripsword":
            case "dripblade":
                return plugin.getItemManager().createImmortalSword();
            case "armandossword":
            case "titansword":
            case "titanblade":
                return plugin.getItemManager().createArmandosSword();
            case "corsairscleave":
            case "arsenalaxe":
                return plugin.getItemManager().createCorsairsCleave();
            case "warlordsfury":
            case "dripaxe":
                return plugin.getItemManager().createWarlordsFury();

            // ── Combat Potions ────────────────────────────────────────────
            case "pot_strength3":
            case "rage_serum":
                return plugin.getItemManager().createRageSerum();
            case "pot_strength2_burst":
            case "titan":
            case "titan_stimulant":
                return plugin.getItemManager().createTitanStimulant();
            case "pot_hyper":
            case "apex_stim":
                return plugin.getItemManager().createHyperPotion();
            case "poison_splash_0_33":
                return createSplashPotion(PotionType.POISON, false);
            case "poison_splash_1_20":
                return createSplashPotion(PotionType.POISON, true);
            case "slowness_splash_1_30":
                return createSplashPotion(PotionType.SLOWNESS, true);
            case "jump_boost_splash":
                return plugin.getItemManager().createJumpBoostSplash(1);

            // ── God Armor & Weapons ───────────────────────────────────────
            case "p5_iron_piece":
                return createRandomP5IronPiece();
            case "p4u3_piece":
                return plugin.getItemManager().createRandomP4U3Piece();
            case "p4u3_helmet":
                return plugin.getItemManager().createP4U3Armor(Material.DIAMOND_HELMET);
            case "p4u3_chestplate":
                return plugin.getItemManager().createP4U3Armor(Material.DIAMOND_CHESTPLATE);
            case "p4u3_leggings":
                return plugin.getItemManager().createP4U3Armor(Material.DIAMOND_LEGGINGS);
            case "p4u3_boots":
                return plugin.getItemManager().createP4U3Armor(Material.DIAMOND_BOOTS);
            case "p5u5_piece":
                return plugin.getItemManager().createRandomP5U5Piece();
            case "p5u5_helmet":
                return plugin.getItemManager().createP5U5Armor(Material.DIAMOND_HELMET);
            case "p5u5_chestplate":
                return plugin.getItemManager().createP5U5Armor(Material.DIAMOND_CHESTPLATE);
            case "p5u5_leggings":
                return plugin.getItemManager().createP5U5Armor(Material.DIAMOND_LEGGINGS);
            case "p5u5_boots":
                return plugin.getItemManager().createP5U5Armor(Material.DIAMOND_BOOTS);
            case "p5u5_sword":
                return createP5U5Sword();
            case "apex_god_bow":
                return plugin.getKitManager().createApexGodBow();

            // ── Loadout Vouchers ──────────────────────────────────────────
            case "voucher_serpent_monthly":
            case "voucher_serpent_weekly":
                return plugin.getItemManager().createLoadoutVoucher("Serpent Weekly Kit", "serpent_weekly");
            case "voucher_apex_monthly":
            case "voucher_apex_weekly":
                return plugin.getItemManager().createLoadoutVoucher("APEX Weekly Kit", "apex_weekly");
            case "voucher_special_kit":
                return plugin.getItemManager().createLoadoutVoucher("Special Kit", "special_kit");

            // ── Tag Vouchers ──────────────────────────────────────────────
            case "tag_voucher_og":
                return plugin.getItemManager().createTagVoucher("og", "OG");
            case "tag_voucher_legend":
                return plugin.getItemManager().createTagVoucher("legend", "LEGEND");
            case "tag_voucher_apex":
                return plugin.getItemManager().createTagVoucher("apex", "APEX");
            case "tag_voucher_god":
                return plugin.getItemManager().createTagVoucher("god", "GOD");
            case "tag_voucher_beta":
                return plugin.getItemManager().createTagVoucher("beta", "BETA");
            case "tag_voucher_rich":
                return plugin.getItemManager().createTagVoucher("rich", "RICH");
            case "tag_voucher_dev":
                return plugin.getItemManager().createTagVoucher("dev", "DEV");
            case "tag_voucher_owner":
                return plugin.getItemManager().createTagVoucher("owner", "OWNER");

            // ── Set Boxes ─────────────────────────────────────────────────
            case "spring_piece":
                return plugin.getItemManager().createRandomSeasonalSetPiece("Spring");
            case "easter_piece":
                return plugin.getItemManager().createRandomSeasonalSetPiece("Easter");
            case "setbox_spring":
                return plugin.getItemManager().createSpringSetBox();
            case "setbox_easter":
                return plugin.getItemManager().createEasterSetBox();

            // ── Economy Items ─────────────────────────────────────────────
            case "banknote_10k":
                return plugin.getItemManager().createBankNote(10000);
            case "xpbottle_5k":
                return plugin.getItemManager().createXPBottle(5000);
            case "vault_unlocker":
                return plugin.getItemManager().createPrivateVaultUnlocker();
            case "mobcoin_booster":
                return plugin.getItemManager().createMobcoinBooster();
            case "kill_money_booster":
            case "killmoney_booster":
                return plugin.getItemManager().createKillMoneyBooster();

            // ─────────────────────────────────────────────────────────────
            default:
                // ─── Priority 4: Pet Items ───────────────────────────────
                if (type.startsWith("pet_")) {
                    return resolvePetItem(type);
                }
                return null;
        }
    }

    private ItemStack resolveMoneyPouch(String type) {
        if (type == null || !type.startsWith("money_pouch_")) {
            return null;
        }
        if (plugin.getMoneyPouchManager() == null) {
            return null;
        }
        return plugin.getMoneyPouchManager().createPouch(type.substring("money_pouch_".length()));
    }

    private void stripAdminGuiLore(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore()) return;
        List<String> cleaned = new java.util.ArrayList<>();
        for (String line : meta.getLore()) {
            String plain = ChatColor.stripColor(line);
            if (plain != null && plain.toLowerCase().contains("left-click to receive item")) continue;
            if (plain != null && plain.toLowerCase().startsWith("id: ")) continue;
            cleaned.add(line);
        }
        meta.setLore(cleaned);
        item.setItemMeta(meta);
    }

    private ItemStack resolveSetP4U3Item(String type) {
        String remainder = type.substring("setp4u3_".length());
        SetKeyMatch match = matchSetKey(remainder);
        if (match == null || remainder.length() <= match.key.length() + 1) return null;
        String materialPart = remainder.substring(match.key.length() + 1).toUpperCase();
        return createNamedSetPiece(match.set, materialPart, true);
    }

    private ItemStack resolveSetP4U3RandomItem(String type) {
        String remainder = type.substring("setp4u3_".length());
        SetKeyMatch match = matchSetKey(remainder);
        if (match == null || !remainder.startsWith(match.key + "_random")) {
            return null;
        }
        return createRandomSetPiece(match.set, true);
    }

    private ItemStack resolveSetItem(String type) {
        String remainder = type.substring(4);
        SetKeyMatch match = matchSetKey(remainder);
        if (match == null || remainder.length() <= match.key.length() + 1) return null;
        String materialPart = remainder.substring(match.key.length() + 1).toUpperCase();
        return createNamedSetPiece(match.set, materialPart, false);
    }

    private ItemStack resolveSetRandomItem(String type) {
        String remainder = type.substring(4);
        SetKeyMatch match = matchSetKey(remainder);
        if (match == null || !remainder.startsWith(match.key + "_random")) {
            return null;
        }
        return createRandomSetPiece(match.set, false);
    }

    private ItemStack resolveSeasonalSpecialPiece(String type) {
        if (plugin.getItemManager() == null) return null;
        if ("spring_piece".equals(type)) {
            return plugin.getItemManager().createRandomSeasonalSetPiece("Spring");
        }
        if ("easter_piece".equals(type)) {
            return plugin.getItemManager().createRandomSeasonalSetPiece("Easter");
        }
        return null;
    }

    private ItemStack createNamedSetPiece(SetBonus set, String materialPart, boolean p4u3) {
        if (materialPart == null || materialPart.isEmpty() || materialPart.startsWith("RANDOM")) {
            return null;
        }
        Material mat = Material.matchMaterial(materialPart);
        if (mat == null) {
            mat = Material.matchMaterial("DIAMOND_" + materialPart);
        }
        if (mat == null) {
            return null;
        }
        if (p4u3) {
            return plugin.getItemManager().createSetPieceP4U3(set, mat);
        }
        return gui.createSetPiecePublic(set, mat);
    }

    private ItemStack createRandomSetPiece(SetBonus set, boolean p4u3) {
        List<Material> validPieces = gui.getValidSetPieces(set);
        if (validPieces.isEmpty()) {
            return null;
        }
        Material randomPiece = validPieces.get(ThreadLocalRandom.current().nextInt(validPieces.size()));
        if (p4u3) {
            return plugin.getItemManager().createSetPieceP4U3(set, randomPiece);
        }
        return gui.createSetPiecePublic(set, randomPiece);
    }

    private static SetKeyMatch matchSetKey(String remainder) {
        if (remainder == null || remainder.isEmpty()) return null;
        SetKeyMatch best = null;
        for (SetBonus set : SetBonus.values()) {
            String[] keys = set.getCommandKeys();
            for (int i = 0; i < keys.length; i++) {
                String key = keys[i];
                if (remainder.equals(key) || remainder.startsWith(key + "_")) {
                    if (best == null || key.length() > best.key.length()) {
                        best = new SetKeyMatch(set, key);
                    }
                }
            }
        }
        return best;
    }

    private static final class SetKeyMatch {
        final SetBonus set;
        final String key;

        SetKeyMatch(SetBonus set, String key) {
            this.set = set;
            this.key = key;
        }
    }

    private ItemStack resolvePetItem(String type) {
        if (plugin.getPetManager() == null) {
            return null;
        }

        try {
            String[] parts = type.split("_");
            if (parts.length < 3) {
                return null;
            }

            gg.theapex.core.pets.PetType petType = gg.theapex.core.pets.PetType.valueOf(parts[1].toUpperCase());
            int level = Integer.parseInt(parts[2]);
            if (level < 1 || level > 3) {
                return null;
            }

            return plugin.getPetManager().createPetItem(petType, level);
        } catch (Exception ex) {
            return null;
        }
    }

    private ItemStack createSplashPotion(PotionType type, boolean extended) {
        Potion potion = new Potion(type);
        potion.setSplash(true);
        potion.setHasExtendedDuration(extended);
        return potion.toItemStack(1);
    }

    private ItemStack createRandomP5IronPiece() {
        Material[] pieces = {
                Material.IRON_HELMET,
                Material.IRON_CHESTPLATE,
                Material.IRON_LEGGINGS,
                Material.IRON_BOOTS
        };
        return createP5IronArmor(pieces[ThreadLocalRandom.current().nextInt(pieces.length)]);
    }

    private ItemStack createP5IronArmor(Material type) {
        ItemStack piece = new ItemStack(type);
        piece.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.PROTECTION_ENVIRONMENTAL, 5);
        piece.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 5);
        ItemMeta meta = piece.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                    "&7Iron " + ironPieceLabel(type)));
            piece.setItemMeta(meta);
        }
        return piece;
    }

    private static String ironPieceLabel(Material type) {
        String name = type.name();
        if (name.endsWith("_HELMET")) return "Helmet";
        if (name.endsWith("_CHESTPLATE")) return "Chestplate";
        if (name.endsWith("_LEGGINGS")) return "Leggings";
        if (name.endsWith("_BOOTS")) return "Boots";
        return name.replace("IRON_", "").replace('_', ' ');
    }

    private ItemStack createP5U5Sword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        return sword;
    }

    // ═════════════════════════════════════════════════════════════════════
    //  HELPERS
    // ═════════════════════════════════════════════════════════════════════

    /**
     * Resolves the target player from command args.
     * If no player is specified and sender is a player, returns sender.
     */
    private Player resolveTarget(CommandSender sender, String[] args, int playerArgIndex) {
        if (args.length > playerArgIndex) {
            Player target = Bukkit.getPlayer(args[playerArgIndex]);
            if (target == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Player " + ChatColor.WHITE 
                        + args[playerArgIndex] + ChatColor.RED + " is not online.");
                return null;
            }
            return target;
        }

        if (sender instanceof Player) {
            return (Player) sender;
        }

        sender.sendMessage(PREFIX + ChatColor.RED + "Console must specify a target player.");
        return null;
    }

    private void sendWrappedItemIds(CommandSender sender, List<String> ids) {
        StringBuilder line = new StringBuilder();
        int count = 0;
        for (String id : ids) {
            if (line.length() > 0) {
                line.append(ChatColor.DARK_GRAY).append(", ");
            }
            line.append(ChatColor.GRAY).append(id);
            count++;

            if (count % 6 == 0) {
                sender.sendMessage(line.toString());
                line.setLength(0);
            }
        }
        if (line.length() > 0) {
            sender.sendMessage(line.toString());
        }
    }

    /**
     * Sends comprehensive help information about the GiveItem system.
     */
    private void sendHelp(CommandSender sender) {
        sender.sendMessage("");
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                "&8&m─────────────────────────────────"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                "  &6&lAPEX GIVEITEM &8• &7Admin Help"));
        sender.sendMessage("");
        sender.sendMessage(ChatColor.YELLOW + "/giveitem" 
                + ChatColor.GRAY + " - Open organized item GUI");
        sender.sendMessage(ChatColor.YELLOW + "/giveitem help" 
                + ChatColor.GRAY + " - Show this help menu");
        sender.sendMessage(ChatColor.YELLOW + "/giveitem categories" 
                + ChatColor.GRAY + " - List all item categories");
        sender.sendMessage(ChatColor.YELLOW + "/giveitem list <category>" 
                + ChatColor.GRAY + " - Show items in category");
        sender.sendMessage(ChatColor.YELLOW + "/giveitem search <query>" 
                + ChatColor.GRAY + " - Search for item IDs");
        sender.sendMessage(ChatColor.YELLOW + "/giveitem give <itemId> [player]" 
                + ChatColor.GRAY + " - Give item by ID");
        sender.sendMessage("");
        sender.sendMessage(ChatColor.GRAY + "Legacy format also supported: " 
                + ChatColor.DARK_GRAY + "/giveitem <itemId> [player]");
        sender.sendMessage(ChatColor.GRAY + "Pets: " + ChatColor.DARK_GRAY + "pet_<type>_1|2|3"
                + ChatColor.GRAY + " (e.g. " + ChatColor.WHITE + "pet_lion_2" + ChatColor.GRAY + ") — also in GUI » Pets.");
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                "&8&m─────────────────────────────────"));
        sender.sendMessage("");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(java.util.Arrays.asList("give", "help", "categories", "list", "search"));
            for (String cat : gui.getCategoryIds()) {
                for (String id : gui.getItemIdsByCategory(cat)) {
                    subs.add(id);
                }
            }
            return filter(args[0], subs);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            List<String> ids = new ArrayList<String>();
            for (String cat : gui.getCategoryIds()) {
                ids.addAll(gui.getItemIdsByCategory(cat));
            }
            return filter(args[1], ids);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("list")) {
            return filter(args[1], gui.getCategoryIds());
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            return matchPlayers(args[2]);
        }
        if (args.length == 2 && !args[0].equalsIgnoreCase("give") && !args[0].equalsIgnoreCase("list")
                && !args[0].equalsIgnoreCase("search") && !args[0].equalsIgnoreCase("help")
                && !args[0].equalsIgnoreCase("categories")) {
            return matchPlayers(args[1]);
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }

    private List<String> matchPlayers(String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
        }
        return out;
    }
}
