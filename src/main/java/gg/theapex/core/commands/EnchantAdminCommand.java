package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class EnchantAdminCommand implements CommandExecutor, Listener {

    private final ApexCore plugin;

    /** Last level given per enchant via right-click cycle (0 = next give will be I). */
    private final Map<UUID, Map<ApexEnchant, Integer>> adminBookLevelCycle = new ConcurrentHashMap<>();

    // GUI titles per tier page
    private static final String TITLE_COMMON     = ChatColor.DARK_RED + "" + ChatColor.BOLD + "CE Admin » Common";
    private static final String TITLE_RARE       = ChatColor.DARK_RED + "" + ChatColor.BOLD + "CE Admin » Rare";
    private static final String TITLE_LEGENDARY  = ChatColor.DARK_RED + "" + ChatColor.BOLD + "CE Admin » Legendary";
    private static final String TITLE_NAV        = ChatColor.DARK_RED + "" + ChatColor.BOLD + "CE Admin » Select Tier";

    public EnchantAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    // =========================================================
    // COMMAND ENTRY
    // =========================================================
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        // /ce give <player> <enchant> <level>
        if (args.length >= 4 && args[0].equalsIgnoreCase("give")) {
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) { p.sendMessage(ChatColor.RED + "Player not found."); return true; }

            ApexEnchant selected = resolveEnchant(args[2]);
            if (selected == null) { p.sendMessage(ChatColor.RED + "Invalid enchant. Use enum name or display name."); return true; }

            int level;
            try { level = Integer.parseInt(args[3]); } catch (NumberFormatException e) {
                p.sendMessage(ChatColor.RED + "Level must be a number."); return true;
            }
            level = Math.max(1, Math.min(level, selected.getMaxLevel()));

            giveBook(target, selected, level);
            p.sendMessage(ChatColor.GREEN + "✔ Gave " + selected.getRarity().getColor()
                    + selected.getDisplayName(level) + ChatColor.GREEN + " to " + target.getName());
            return true;
        }

        // /ce gui  OR  /ce  (no args)
        openNavMenu(p);
        return true;
    }

    // =========================================================
    // NAV MENU (tier selector)
    // =========================================================
    private void openNavMenu(Player p) {
        Inventory nav = Bukkit.createInventory(null, 27, TITLE_NAV);

        // Fill border
        ItemStack border = makeItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 0; i < 27; i++) nav.setItem(i, border);

        nav.setItem(11, makeItem(Material.BOOK, 0,
                ChatColor.GREEN + "" + ChatColor.BOLD + "Common Enchants",
                ChatColor.GRAY + "Click to browse",
                ChatColor.GRAY + "common-tier books"));

        nav.setItem(13, makeItem(Material.BOOK, 0,
                ChatColor.YELLOW + "" + ChatColor.BOLD + "Rare Enchants",
                ChatColor.GRAY + "Click to browse",
                ChatColor.GRAY + "rare-tier books"));

        nav.setItem(15, makeItem(Material.BOOK, 0,
                ChatColor.GOLD + "" + ChatColor.BOLD + "Legendary Enchants",
                ChatColor.GRAY + "Click to browse",
                ChatColor.GRAY + "legendary-tier books"));

        p.openInventory(nav);
    }

    // =========================================================
    // TIER PAGES
    // =========================================================
    private void openTierPage(Player p, int tier) {
        String title = tier == 1 ? TITLE_COMMON : tier == 2 ? TITLE_RARE : TITLE_LEGENDARY;
        Inventory inv = Bukkit.createInventory(null, 54, title);

        // Fill border
        ItemStack border = makeItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 45; i < 54; i++) inv.setItem(i, border);

        // Back button
        inv.setItem(49, makeItem(Material.ARROW, 0, ChatColor.RED + "← Back to Tier Select"));

        // Fill enchants for this tier
        int slot = 0;
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.getRarityTier() != tier) continue;
            if (ae.getWeight() <= 0) continue;
            if (slot >= 45) break;
            inv.setItem(slot++, buildAdminBook(ae));
        }

        p.openInventory(inv);
    }

    // =========================================================
    // GUI CLICK HANDLER
    // =========================================================
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        adminBookLevelCycle.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onAdminClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getInventory().getTitle();
        if (title == null) return;

        Player p = (Player) e.getWhoClicked();

        // --- NAV MENU ---
        if (title.equals(TITLE_NAV)) {
            e.setCancelled(true);
            if (e.getRawSlot() >= e.getInventory().getSize()) return;
            if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.STAINED_GLASS_PANE) return;

            int slot = e.getRawSlot();
            if (slot == 11) openTierPage(p, 1);
            else if (slot == 13) openTierPage(p, 2);
            else if (slot == 15) openTierPage(p, 3);
            return;
        }

        // --- TIER PAGES ---
        boolean isTierPage = title.equals(TITLE_COMMON) || title.equals(TITLE_RARE) || title.equals(TITLE_LEGENDARY);
        if (!isTierPage) return;
        e.setCancelled(true);
        if (e.getRawSlot() >= e.getInventory().getSize()) return;

        // Back button
        if (e.getRawSlot() == 49) {
            openNavMenu(p);
            return;
        }

        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.getType() != Material.ENCHANTED_BOOK) return;
        if (!clicked.hasItemMeta() || !clicked.getItemMeta().hasDisplayName()) return;

        // Resolve which enchant was clicked
        ApexEnchant target = resolveEnchantFromBook(clicked);
        if (target == null) return;

        // LEFT CLICK  → give max level
        // RIGHT CLICK → cycle through levels (give L1 → L2 → L3)
        // SHIFT+LEFT  → give to all online admins
        if (e.getClick() == ClickType.LEFT) {
            giveBook(p, target, target.getMaxLevel());
            bookLevelCycle(p).put(target, target.getMaxLevel());
            p.sendMessage(ChatColor.GREEN + "✔ Received " + target.getRarity().getColor()
                    + target.getDisplayName(target.getMaxLevel()));

        } else if (e.getClick() == ClickType.RIGHT) {
            // Cycle I → II → III → I (preview books have no roman suffix; do not read level from GUI item)
            Map<ApexEnchant, Integer> cycle = bookLevelCycle(p);
            int last = cycle.getOrDefault(target, 0);
            int nextLevel = (last % target.getMaxLevel()) + 1;
            giveBook(p, target, nextLevel);
            cycle.put(target, nextLevel);
            p.sendMessage(ChatColor.GREEN + "✔ Received " + target.getRarity().getColor()
                    + target.getDisplayName(nextLevel));


        } else if (e.getClick() == ClickType.SHIFT_LEFT) {
            int count = 0;
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.hasPermission("apex.admin")) {
                    giveBook(online, target, target.getMaxLevel());
                    count++;
                }
            }
            p.sendMessage(ChatColor.GREEN + "✔ Distributed " + target.getDisplayName(target.getMaxLevel())
                    + ChatColor.GREEN + " to " + count + " admin(s) online.");
        }
    }

    // =========================================================
    // HELPERS
    // =========================================================

    private Map<ApexEnchant, Integer> bookLevelCycle(Player p) {
        return adminBookLevelCycle.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
    }

    /** Gives a secure enchant book directly to a player's inventory (drops on full). */
    public void giveBook(Player p, ApexEnchant enchant, int level) {
        ItemStack book = plugin.getEnchantManager().createSecureBook(enchant, level);
        if (p.getInventory().firstEmpty() == -1) {
            p.getWorld().dropItemNaturally(p.getLocation(), book);
        } else {
            p.getInventory().addItem(book);
        }
    }

    /** Resolve an ApexEnchant by enum name or display name (case-insensitive). */
    private ApexEnchant resolveEnchant(String input) {
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.name().equalsIgnoreCase(input)
                    || ae.getName().equalsIgnoreCase(input)
                    || ae.getDisplayName().replaceAll("\\s+", "").equalsIgnoreCase(input)) {
                return ae;
            }
        }
        return null;
    }

    /** Resolve ApexEnchant from a book's display name. */
    private ApexEnchant resolveEnchantFromBook(ItemStack book) {
        String raw = ChatColor.stripColor(book.getItemMeta().getDisplayName()).trim();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (raw.startsWith(ae.getDisplayName())) return ae;
        }
        return null;
    }

    /** Builds an admin info book (shows all levels in lore). */
    private ItemStack buildAdminBook(ApexEnchant enchant) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        String color = enchant.getRarity().getColor();
        meta.setDisplayName(color + "" + ChatColor.BOLD + enchant.getDisplayName());

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add(ChatColor.GRAY + "" + enchant.getRarity().getDisplayName()
                + ChatColor.DARK_GRAY + " · " + ChatColor.GRAY + enchant.getTypeDisplayName());
        lore.add("");
        for (String line : enchant.getDescriptionLines()) {
            lore.add(ChatColor.YELLOW + line);
        }
        lore.add("");
        for (int lvl = 1; lvl <= enchant.getMaxLevel(); lvl++) {
            lore.add(ChatColor.GRAY + "T" + lvl + ": " + ChatColor.WHITE + enchant.getDisplayName(lvl));
        }
        lore.add(ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add("");
        lore.add(ChatColor.GREEN + "Left Click " + ChatColor.GRAY + "» Give max level");
        lore.add(ChatColor.YELLOW + "Right Click " + ChatColor.GRAY + "» Pick level");
        lore.add(ChatColor.AQUA + "Shift+Left " + ChatColor.GRAY + "» Give all admins");

        meta.setLore(lore);
        book.setItemMeta(meta);
        return book;
    }

    private ItemStack makeItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore.length > 0) {
            List<String> l = new ArrayList<>();
            for (String s : lore) l.add(s);
            meta.setLore(l);
        }
        item.setItemMeta(meta);
        return item;
    }
}
