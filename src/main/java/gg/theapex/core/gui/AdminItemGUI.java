package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.sets.SetBonus;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class AdminItemGUI implements Listener {

    private static final int[] ITEM_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    /** Top row (inside frame): category tabs left-to-right */
    private static final int[] CATEGORY_SLOTS = {1, 2, 3, 4, 5, 6, 7, 8};

    private final ApexCore plugin;
    private final String titlePrefix = ChatColor.DARK_RED + "" + ChatColor.BOLD + "Admin Items " + ChatColor.DARK_GRAY + "(";

    private final Map<UUID, Integer> viewerPages = new HashMap<>();
    private final Map<UUID, AdminCategory> viewerCategories = new HashMap<>();
    private final Map<UUID, Long> clickCooldown = new HashMap<>();

    private final List<AdminItem> registry = new ArrayList<>();
    private final Map<String, AdminItem> byCommandId = new HashMap<>();

    public AdminItemGUI(ApexCore plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        loadRegistry();
    }

    public void loadRegistry() {
        registry.clear();
        byCommandId.clear();

        registerItem(AdminCategory.COMBAT, plugin.getItemManager().getKothFlare(), "flare");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().getHardpointFlare(), "hardpointflare");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().getSupplySignal(), "supplysignal");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createArmandosSword(), "armandossword");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createBlackbeardSword(), "blackbeardsword");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createImmortalSword(), "immortalsword");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createDamageSword(3), "damagesword");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createDamageSword(5), "damagesword_5");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createDamageSword(
                plugin.getItemManager().getWeaponDamageCapPercent()), "damagesword_10");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createCorsairsCleave(), "corsairscleave");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createWarlordsFury(), "warlordsfury");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createDamageAxe(5), "damageaxe");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createDamageAxe(10), "damageaxe_10");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().applyPremiumWeaponCustomEnchants(
                plugin.getItemManager().createDamageAxe(10)), "apex_damageaxe_10");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createP4U3Armor(Material.DIAMOND_HELMET), "p4u3_helmet");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createP4U3Armor(Material.DIAMOND_CHESTPLATE), "p4u3_chestplate");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createP4U3Armor(Material.DIAMOND_LEGGINGS), "p4u3_leggings");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createP4U3Armor(Material.DIAMOND_BOOTS), "p4u3_boots");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createRandomP4U3Piece(), "p4u3_piece");
        registerItem(AdminCategory.COMBAT, plugin.getKitManager().createApexGodBow(), "apex_god_bow");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().getCombatWeb(8), "combatweb");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().getRareCombatWeb(4), "rarecombatweb");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createSwitchSnowballs(8), "switch_snowball");
        registerItem(AdminCategory.COMBAT, plugin.getItemManager().createWebBreaker(), "web_breaker");

        registerItem(AdminCategory.POTIONS, plugin.getItemManager().createRageSerum(), "pot_strength3");
        registerItem(AdminCategory.POTIONS, plugin.getItemManager().createTitanStimulant(), "pot_strength2_burst");
        registerItem(AdminCategory.POTIONS, plugin.getItemManager().createApexStim(), "pot_hyper");

        registerFullSet(SetBonus.BLACKBEARD, "blackbeard");
        registerFullSet(SetBonus.BARBOSSA, "barbossa");
        registerFullSet(SetBonus.DAVY_JONES, "davy_jones");
        registerFullSet(SetBonus.ARMANDO, "armando");
        registerFullSet(SetBonus.AETHER, "aether");
        registerFullSet(SetBonus.OBLIVION, "oblivion");
        registerFullSet(SetBonus.IMMORTAL, "immortal");
        registerFullSet(SetBonus.SPRING, "spring");
        registerFullSet(SetBonus.EASTER, "easter");

        registerFullSetP4U3(SetBonus.BLACKBEARD, "blackbeard");
        registerFullSetP4U3(SetBonus.BARBOSSA, "barbossa");
        registerFullSetP4U3(SetBonus.DAVY_JONES, "davy_jones");
        registerFullSetP4U3(SetBonus.ARMANDO, "armando");
        registerFullSetP4U3(SetBonus.AETHER, "aether");
        registerFullSetP4U3(SetBonus.OBLIVION, "oblivion");
        registerFullSetP4U3(SetBonus.IMMORTAL, "immortal");
        registerFullSetP4U3(SetBonus.SPRING, "spring");
        registerFullSetP4U3(SetBonus.EASTER, "easter");

        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createApexPass(), "apexpass");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().getStatTrak(), "stattrak");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().getRenameToken(), "rename");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createEnchantRemovalToken(), "enchant_removal");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createPrivateVaultUnlocker(), "vault_unlocker");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createMobcoinBooster(), "mobcoin_booster");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createKillMoneyBooster(), "kill_money_booster");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createTeamPointBooster(), "team_point_booster");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createTeamTokenBooster(), "team_token_booster");
        registerMoneyPouchItems();
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createBankNote(10000), "banknote_10k");
        registerItem(AdminCategory.UTILITIES, plugin.getItemManager().createXPBottle(5000), "xpbottle_5k");

        registerItem(AdminCategory.RANKS, plugin.getItemManager().createRankNametag("Warrior"), "redeemwarrior");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().createRankNametag("Vanguard"), "redeemvanguard");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().createRankNametag("Serpent"), "redeemserpent");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().createRankNametag("APEX"), "redeemapex");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().getMysteryBook("Common"), "book_common");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().getMysteryBook("Rare"), "book_rare");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().getMysteryBook("Legendary"), "book_legendary");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().getSharpnessVBook(), "book_sharp5");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().getProtectionIBook(), "book_prot1");
        registerItem(AdminCategory.RANKS, plugin.getItemManager().createHead("Apex"), "adminhead");

        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createLoadoutVoucher("Serpent Weekly Kit", "serpent_weekly"), "voucher_serpent_weekly");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createLoadoutVoucher("APEX Weekly Kit", "apex_weekly"), "voucher_apex_weekly");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createLoadoutVoucher("Special Kit", "special_kit"), "voucher_special_kit");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("og", "OG"), "tag_voucher_og");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("legend", "LEGEND"), "tag_voucher_legend");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("apex", "APEX"), "tag_voucher_apex");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("god", "GOD"), "tag_voucher_god");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("beta", "BETA"), "tag_voucher_beta");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("rich", "RICH"), "tag_voucher_rich");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("dev", "DEV"), "tag_voucher_dev");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createTagVoucher("owner", "OWNER"), "tag_voucher_owner");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createSpringSetBox(), "setbox_spring");
        registerItem(AdminCategory.VOUCHERS, plugin.getItemManager().createSpecialSetBox("Easter", 5, 5), "setbox_easter");
        registerItem(AdminCategory.VOUCHERS,
                plugin.getItemManager().createSetPieceP4U3(SetBonus.SPRING, Material.DIAMOND_CHESTPLATE),
                "spring_piece");
        registerItem(AdminCategory.VOUCHERS,
                plugin.getItemManager().createSetPieceP4U3(SetBonus.EASTER, Material.DIAMOND_CHESTPLATE),
                "easter_piece");

        if (plugin.getPetManager() != null) {
            for (PetType pet : PetType.values()) {
                if (pet == PetType.LION) continue; // retired S3 — activation refused, no giveitem id
                for (int lv = 1; lv <= 3; lv++) {
                    String id = "pet_" + pet.name().toLowerCase() + "_" + lv;
                    registerItem(AdminCategory.PETS, plugin.getPetManager().createPetItem(pet, lv), id);
                }
            }
        }
    }

    public List<Material> getValidSetPieces(SetBonus set) {
        List<Material> pieces = new ArrayList<>();
        pieces.add(Material.DIAMOND_HELMET);
        pieces.add(Material.DIAMOND_CHESTPLATE);
        pieces.add(Material.DIAMOND_LEGGINGS);
        pieces.add(Material.DIAMOND_BOOTS);
        return pieces;
    }

    private void registerFullSet(SetBonus set, String setId) {
        for (Material material : getValidSetPieces(set)) {
            registerItem(AdminCategory.SETS, createSetPiece(set, material), "set_" + setId + "_" + material.name().toLowerCase());
        }
        registerItem(AdminCategory.SETS, createSetPiece(set, Material.DIAMOND_CHESTPLATE),
                "set_" + setId + "_random");
    }

    private void registerFullSetP4U3(SetBonus set, String setId) {
        for (Material material : getValidSetPieces(set)) {
            registerItem(AdminCategory.SETS,
                    plugin.getItemManager().createSetPieceP4U3(set, material),
                    "setp4u3_" + setId + "_" + material.name().toLowerCase());
        }
        registerItem(AdminCategory.SETS,
                plugin.getItemManager().createSetPieceP4U3(set, Material.DIAMOND_CHESTPLATE),
                "setp4u3_" + setId + "_random");
    }

    private void registerMoneyPouchItems() {
        if (plugin.getMoneyPouchManager() == null) {
            return;
        }
        for (String tierId : plugin.getMoneyPouchManager().getTiers().keySet()) {
            String commandId = "money_pouch_" + tierId;
            ItemStack preview = plugin.getMoneyPouchManager().createPouch(tierId);
            if (preview != null) {
                registerItem(AdminCategory.UTILITIES, preview, commandId);
            } else {
                registerResolvableItem(AdminCategory.UTILITIES, commandId);
            }
        }
    }

    private void registerResolvableItem(AdminCategory category, String giveCommandId) {
        AdminItem entry = new AdminItem(category, null, giveCommandId.toLowerCase());
        registry.add(entry);
        byCommandId.put(giveCommandId.toLowerCase(), entry);
    }

    private void registerItem(AdminCategory category, ItemStack item, String giveCommandId) {
        if (item == null || item.getType() == Material.AIR) {
            return;
        }

        ItemStack clone = item.clone();
        ItemMeta meta = clone.getItemMeta();
        if (meta == null) {
            return;
        }

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(ChatColor.DARK_GRAY + "ID: " + giveCommandId.toLowerCase());
        lore.add(ChatColor.YELLOW + "Left-Click to receive item.");
        meta.setLore(lore);
        clone.setItemMeta(meta);

        registry.add(new AdminItem(category, clone, giveCommandId));
        byCommandId.put(giveCommandId.toLowerCase(), new AdminItem(category, clone, giveCommandId.toLowerCase()));
    }

    public void open(Player p) {
        open(p, 1, viewerCategories.getOrDefault(p.getUniqueId(), AdminCategory.ALL));
    }

    public void open(Player p, int page) {
        open(p, page, viewerCategories.getOrDefault(p.getUniqueId(), AdminCategory.ALL));
    }

    private void open(Player p, int page, AdminCategory category) {
        List<AdminItem> filtered = getItemsForCategory(category);
        int totalItems = filtered.size();
        int maxPages = (int) Math.ceil((double) totalItems / ITEM_SLOTS.length);
        if (maxPages == 0) {
            maxPages = 1;
        }

        if (page < 1) {
            page = 1;
        }
        if (page > maxPages) {
            page = maxPages;
        }

        viewerPages.put(p.getUniqueId(), page);
        viewerCategories.put(p.getUniqueId(), category);

        Inventory inv = Bukkit.createInventory(null, 54,
                titlePrefix + page + "/" + maxPages + ") " + ChatColor.DARK_GRAY + "[" + category.getDisplayName() + ChatColor.DARK_GRAY + "]");

        ItemStack border = createGuiItem(Material.STAINED_GLASS_PANE, 15, " ");
        ItemStack bg = createGuiItem(Material.STAINED_GLASS_PANE, 7, " ");

        for (int i = 0; i < 54; i++) {
            int row = i / 9;
            int col = i % 9;
            inv.setItem(i, (row == 0 || row == 5 || col == 0 || col == 8) ? border : bg);
        }

        drawCategoryButtons(inv, category);

        int startIndex = (page - 1) * ITEM_SLOTS.length;
        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            int itemIndex = startIndex + i;
            if (itemIndex >= filtered.size()) {
                break;
            }
            inv.setItem(ITEM_SLOTS[i], resolveDisplayItem(filtered.get(itemIndex)));
        }

        if (page > 1) {
            inv.setItem(45, createGuiItem(Material.ARROW, 0, ChatColor.GREEN + "<- Previous Page"));
        }

        if (page < maxPages) {
            inv.setItem(53, createGuiItem(Material.ARROW, 0, ChatColor.GREEN + "Next Page ->"));
        }

        inv.setItem(49, createGuiItem(Material.BOOK, 0, ChatColor.GOLD + "Admin Items",
                ChatColor.GRAY + "Category: " + ChatColor.YELLOW + ChatColor.stripColor(category.getDisplayName()),
                ChatColor.GRAY + "Total Items: " + ChatColor.YELLOW + totalItems,
                ChatColor.GRAY + "Current Page: " + ChatColor.YELLOW + page));

        p.openInventory(inv);
    }

    private void drawCategoryButtons(Inventory inv, AdminCategory current) {
        int n = Math.min(CATEGORY_SLOTS.length, AdminCategory.values().length);
        for (int i = 0; i < n; i++) {
            AdminCategory category = AdminCategory.values()[i];
            boolean selected = category == current;
            String name = (selected ? ChatColor.GREEN : ChatColor.YELLOW) + category.getDisplayName();

            inv.setItem(CATEGORY_SLOTS[i], createGuiItem(category.getIcon(), category.getData(), name,
                    ChatColor.GRAY + (selected ? "Selected" : "Click to view")));
        }
    }

    private List<AdminItem> getItemsForCategory(AdminCategory category) {
        if (category == AdminCategory.ALL) {
            List<AdminItem> all = new ArrayList<AdminItem>(registry);
            return all;
        }

        List<AdminItem> filtered = new ArrayList<AdminItem>();
        for (AdminItem item : registry) {
            if (item.getCategory() == category) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!e.getView().getTitle().startsWith(titlePrefix)) {
            return;
        }
        e.setCancelled(true);

        if (e.getClickedInventory() == null || e.getClickedInventory().getType() == InventoryType.PLAYER) {
            return;
        }
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) {
            return;
        }
        if (!(e.getWhoClicked() instanceof Player)) {
            return;
        }

        Player p = (Player) e.getWhoClicked();

        long now = System.currentTimeMillis();
        long last = clickCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now - last < 300L) {
            return;
        }
        clickCooldown.put(p.getUniqueId(), now);

        int slot = e.getSlot();
        int currentPage = viewerPages.getOrDefault(p.getUniqueId(), 1);
        AdminCategory currentCategory = viewerCategories.getOrDefault(p.getUniqueId(), AdminCategory.ALL);

        int catCount = Math.min(CATEGORY_SLOTS.length, AdminCategory.values().length);
        for (int i = 0; i < catCount; i++) {
            if (slot == CATEGORY_SLOTS[i]) {
                AdminCategory selected = AdminCategory.values()[i];
                p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
                open(p, 1, selected);
                return;
            }
        }

        if (slot == 45 && e.getCurrentItem().getType() == Material.ARROW) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
            open(p, currentPage - 1, currentCategory);
            return;
        }

        if (slot == 53 && e.getCurrentItem().getType() == Material.ARROW) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1f);
            open(p, currentPage + 1, currentCategory);
            return;
        }

        int indexWithinPage = getIndexFromSlot(slot);
        if (indexWithinPage == -1) {
            return;
        }

        List<AdminItem> filtered = getItemsForCategory(currentCategory);
        int registryIndex = ((currentPage - 1) * ITEM_SLOTS.length) + indexWithinPage;
        if (registryIndex < filtered.size()) {
            AdminItem clickedItem = filtered.get(registryIndex);
            ItemStack toGive = createGiveItem(clickedItem.getCommandId());
            if (toGive == null) {
                p.sendMessage(ChatColor.RED + "That item is unavailable right now.");
                return;
            }
            java.util.HashMap<Integer, ItemStack> leftover = p.getInventory().addItem(toGive);
            if (!leftover.isEmpty()) {
                for (ItemStack drop : leftover.values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), drop);
                }
                p.sendMessage(ChatColor.YELLOW + "Inventory full — item dropped at your feet.");
            }
            p.playSound(p.getLocation(), Sound.ITEM_PICKUP, 1f, 1.5f);
        }
    }

    private int getIndexFromSlot(int slot) {
        for (int i = 0; i < ITEM_SLOTS.length; i++) {
            if (ITEM_SLOTS[i] == slot) {
                return i;
            }
        }
        return -1;
    }

    private ItemStack createGuiItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }

        meta.setDisplayName(name);

        if (lore.length > 0) {
            List<String> lines = new ArrayList<String>();
            for (String line : lore) {
                lines.add(line);
            }
            meta.setLore(lines);
        }

        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createSetPiecePublic(SetBonus set, Material armorType) {
        return createSetPiece(set, armorType);
    }

    private ItemStack createSetPiece(SetBonus set, Material armorType) {
        return plugin.getItemManager().createSetPiece(set, armorType);
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        clickCooldown.remove(uuid);
        viewerPages.remove(uuid);
        viewerCategories.remove(uuid);
    }

    private enum AdminCategory {
        ALL(ChatColor.AQUA + "All", Material.COMPASS, 0),
        SETS(ChatColor.GREEN + "Sets", Material.DIAMOND_CHESTPLATE, 0),
        COMBAT(ChatColor.RED + "Combat", Material.DIAMOND_SWORD, 0),
        POTIONS(ChatColor.BLUE + "Potions", Material.POTION, 0),
        PETS(ChatColor.DARK_PURPLE + "Pets", Material.BONE, 0),
        UTILITIES(ChatColor.YELLOW + "Utility", Material.BLAZE_ROD, 0),
        RANKS(ChatColor.GOLD + "Ranks", Material.NAME_TAG, 0),
        VOUCHERS(ChatColor.LIGHT_PURPLE + "Vouchers", Material.PAPER, 0);

        private final String displayName;
        private final Material icon;
        private final int data;

        AdminCategory(String displayName, Material icon, int data) {
            this.displayName = displayName;
            this.icon = icon;
            this.data = data;
        }

        public String getDisplayName() {
            return displayName;
        }

        public Material getIcon() {
            return icon;
        }

        public int getData() {
            return data;
        }

        public String getId() {
            return name().toLowerCase();
        }
    }

    private static class AdminItem {
        private final AdminCategory category;
        private final ItemStack displayItem;
        private final String commandId;

        public AdminItem(AdminCategory category, ItemStack displayItem, String commandId) {
            this.category = category;
            this.displayItem = displayItem;
            this.commandId = commandId;
        }

        public AdminCategory getCategory() {
            return category;
        }

        public ItemStack getDisplayItem() {
            return displayItem;
        }

        public String getCommandId() {
            return commandId;
        }
    }

    public boolean hasItemId(String commandId) {
        return commandId != null && byCommandId.containsKey(commandId.toLowerCase());
    }

    public ItemStack createItemFromId(String commandId) {
        ItemStack giveItem = createGiveItem(commandId);
        if (giveItem == null) {
            return null;
        }
        return decorateWithAdminGuiLore(giveItem, commandId);
    }

    public ItemStack createGiveItem(String commandId) {
        if (commandId == null) {
            return null;
        }
        // _random catalog icons are chestplates; actual give rolls helm/chest/legs/boots.
        ItemStack rolledSet = rollRandomSetGiveItem(commandId);
        if (rolledSet != null) {
            return rolledSet;
        }
        ItemStack seasonal = rollSeasonalPieceGiveItem(commandId);
        if (seasonal != null) {
            return seasonal;
        }
        ItemStack dynamic = resolveDynamicItem(commandId);
        if (dynamic != null) {
            return stripAdminGuiLore(dynamic.clone());
        }
        AdminItem adminItem = byCommandId.get(commandId.toLowerCase());
        if (adminItem == null || adminItem.getDisplayItem() == null) {
            return null;
        }
        return stripAdminGuiLore(adminItem.getDisplayItem().clone());
    }

    /**
     * Rolls a random armor piece for {@code set_<id>_random} / {@code setp4u3_<id>_random}.
     * Catalog display still uses the registered chestplate icon.
     */
    private ItemStack rollRandomSetGiveItem(String commandId) {
        String id = commandId.toLowerCase(Locale.ROOT).trim();
        boolean p4u3 = id.startsWith("setp4u3_");
        if (!p4u3 && !id.startsWith("set_")) {
            return null;
        }
        if (!id.endsWith("_random")) {
            return null;
        }
        String remainder = p4u3 ? id.substring("setp4u3_".length()) : id.substring("set_".length());
        if (!remainder.endsWith("_random") || remainder.length() <= "_random".length()) {
            return null;
        }
        String setKey = remainder.substring(0, remainder.length() - "_random".length());
        SetBonus set = SetBonus.fromAlias(setKey);
        if (set == null) {
            return null;
        }
        List<Material> pieces = getValidSetPieces(set);
        if (pieces.isEmpty()) {
            return null;
        }
        Material piece = pieces.get(ThreadLocalRandom.current().nextInt(pieces.size()));
        if (p4u3) {
            return plugin.getItemManager().createSetPieceP4U3(set, piece);
        }
        return createSetPiece(set, piece);
    }

    private ItemStack rollSeasonalPieceGiveItem(String commandId) {
        if (commandId == null || plugin.getItemManager() == null) {
            return null;
        }
        String id = commandId.toLowerCase(Locale.ROOT).trim();
        if ("spring_piece".equals(id)) {
            return plugin.getItemManager().createRandomSeasonalSetPiece("Spring");
        }
        if ("easter_piece".equals(id)) {
            return plugin.getItemManager().createRandomSeasonalSetPiece("Easter");
        }
        return null;
    }

    private ItemStack resolveDisplayItem(AdminItem adminItem) {
        ItemStack dynamic = resolveDynamicItem(adminItem.getCommandId());
        if (dynamic != null) {
            return dynamic;
        }
        if (adminItem.getDisplayItem() != null) {
            return adminItem.getDisplayItem();
        }
        return createGuiItem(Material.BARRIER, 0, ChatColor.RED + "Unavailable",
                ChatColor.GRAY + "ID: " + adminItem.getCommandId());
    }

    private ItemStack resolveDynamicItem(String commandId) {
        if (commandId == null || !commandId.startsWith("money_pouch_")) {
            return null;
        }
        if (plugin.getMoneyPouchManager() == null) {
            return null;
        }
        ItemStack pouch = plugin.getMoneyPouchManager().createPouch(commandId.substring("money_pouch_".length()));
        if (pouch == null) {
            return null;
        }
        return decorateWithAdminGuiLore(pouch, commandId);
    }

    private ItemStack decorateWithAdminGuiLore(ItemStack item, String giveCommandId) {
        ItemStack clone = item.clone();
        ItemMeta meta = clone.getItemMeta();
        if (meta == null) {
            return clone;
        }

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(ChatColor.DARK_GRAY + "ID: " + giveCommandId.toLowerCase());
        lore.add(ChatColor.YELLOW + "Left-Click to receive item.");
        meta.setLore(lore);
        clone.setItemMeta(meta);
        return clone;
    }

    private ItemStack stripAdminGuiLore(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return item;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore()) {
            return item;
        }
        List<String> cleaned = new ArrayList<>();
        for (String line : meta.getLore()) {
            String plain = ChatColor.stripColor(line);
            if (plain != null && plain.toLowerCase().contains("left-click to receive item")) {
                continue;
            }
            if (plain != null && plain.toLowerCase().startsWith("id: ")) {
                continue;
            }
            cleaned.add(line);
        }
        meta.setLore(cleaned);
        item.setItemMeta(meta);
        return item;
    }

    public List<String> getCategoryIds() {
        List<String> categories = new ArrayList<>();
        for (AdminCategory category : AdminCategory.values()) {
            categories.add(category.getId());
        }
        return categories;
    }

    public List<String> getItemIdsByCategory(String categoryId) {
        if (categoryId == null) return new ArrayList<>();
        AdminCategory chosen = null;
        for (AdminCategory category : AdminCategory.values()) {
            if (category.getId().equalsIgnoreCase(categoryId)) {
                chosen = category;
                break;
            }
        }
        if (chosen == null) return new ArrayList<>();

        List<String> ids = new ArrayList<>();
        for (AdminItem item : registry) {
            if (chosen == AdminCategory.ALL || item.getCategory() == chosen) {
                ids.add(item.getCommandId());
            }
        }
        return ids;
    }
}
