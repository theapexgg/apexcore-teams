package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMatch;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * Tournament spectate picker — shows all active matches as clickable items.
 * Players click a match to teleport there in spectator mode.
 * One GUI instance is created fresh per open() call.
 */
public class TournamentSpectateGUI implements InventoryHolder, Listener {

    public static final String TITLE = ChatUtil.color("&6&lTournament &8✦ &7Spectate");

    private final ApexCore plugin;
    private final TournamentManager tm;
    private Inventory inventory;
    private boolean eventsRegistered = false;

    // Slot → match mapping for this render
    private final Map<Integer, TournamentMatch> slotToMatch = new HashMap<>();
    private int leaveSlot = -1;

    public TournamentSpectateGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
    }

    // ── Open ──────────────────────────────────────────────────────────────────

    public void open(Player player) {
        slotToMatch.clear();

        Set<TournamentMatch> uniqueMatches = new LinkedHashSet<>(
                plugin.getTournamentManager().getActiveMatches().values());

        // Size: always a multiple of 9, minimum 27 (3 rows)
        int rows = Math.max(3, (int) Math.ceil((uniqueMatches.size() + 9) / 9.0));
        rows = Math.min(rows, 6);
        this.inventory = Bukkit.createInventory(this, rows * 9, TITLE);

        // ── Border / decorations ──────────────────────────────────────────────
        fillBorder(inventory);

        // ── Header info ───────────────────────────────────────────────────────
        inventory.setItem(4, makeItem(Material.BOOK,
                ChatColor.GOLD + "" + ChatColor.BOLD + "Spectate a Match",
                ChatColor.GRAY + "Click any match below to spectate.",
                ChatColor.GRAY + "Active: " + ChatColor.WHITE + uniqueMatches.size() + " match(es)",
                ChatColor.DARK_GRAY + "Tip: " + ChatColor.GRAY + "Use " + ChatColor.WHITE + "/t leave "
                        + ChatColor.GRAY + "to stop spectating."));

        if (uniqueMatches.isEmpty()) {
            inventory.setItem(22, makeItem(Material.BARRIER,
                    ChatColor.RED + "" + ChatColor.BOLD + "No Active Matches",
                    ChatColor.GRAY + "There are no fights in progress right now.",
                    ChatColor.GRAY + "Check back once brackets start!"));
        } else {
            // Place matches starting at slot 10 (skip border)
            int[] innerSlots = buildInnerSlots(rows);
            int idx = 0;
            for (TournamentMatch match : uniqueMatches) {
                if (idx >= innerSlots.length) break;
                int slot = innerSlots[idx];
                inventory.setItem(slot, buildMatchItem(match, idx + 1));
                slotToMatch.put(slot, match);
                idx++;
            }
        }

        leaveSlot = inventory.getSize() - 5;
        inventory.setItem(leaveSlot, makeItem(Material.BED,
                ChatColor.RED + "" + ChatColor.BOLD + "Stop Spectating",
                ChatColor.GRAY + "Return to spawn with your inventory.",
                ChatColor.GRAY + "Also: " + ChatColor.WHITE + "/t leave "
                        + ChatColor.GRAY + "or " + ChatColor.WHITE + "/t spectate"));

        if (!eventsRegistered) {
            Bukkit.getPluginManager().registerEvents(this, plugin);
            eventsRegistered = true;
        }
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1.1f);
    }

    // ── Click handler ─────────────────────────────────────────────────────────

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getInventory().getHolder() != this) return;
        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= inventory.getSize()) return;

        ItemStack clicked = e.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) return;

        if (slot == leaveSlot) {
            p.closeInventory();
            if (tm.isSpectator(p)) {
                tm.removeSpectator(p);
            }
            return;
        }

        // Match item
        TournamentMatch match = slotToMatch.get(slot);
        if (match == null) return;

        p.closeInventory();

        // Teleport to arena in spectator mode
        String arenaName = match.getArenaName();
        Location[] locs = plugin.getTournamentManager().getArenaLocations(arenaName);
        if (locs == null || locs[0] == null) {
            TournamentMessages.error(p, "Could not find that arena.");
            return;
        }

        tm.setSpectatorAtMatch(p, match);
        p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 0.6f, 1.5f);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() == this) {
            eventsRegistered = false;
        }
    }

    @Override
    public Inventory getInventory() { return inventory; }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ItemStack buildMatchItem(TournamentMatch match, int number) {
        long elapsed = (System.currentTimeMillis() - match.getStartTime()) / 1000;
        String time = elapsed < 60 ? elapsed + "s" : (elapsed / 60) + "m " + (elapsed % 60) + "s";

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "▸ " + ChatColor.YELLOW + "Match #" + number);
        lore.add("");
        lore.add(ChatColor.RED + "" + ChatColor.BOLD + "🗡 " + match.getTeamA().getName()
                + (match.isBO3() ? ChatColor.GRAY + " [" + match.getWins().getOrDefault(match.getTeamA(), 0) + "]" : ""));
        lore.add(ChatColor.GRAY + "        vs");
        lore.add(ChatColor.AQUA + "" + ChatColor.BOLD + "🗡 " + match.getTeamB().getName()
                + (match.isBO3() ? ChatColor.GRAY + " [" + match.getWins().getOrDefault(match.getTeamB(), 0) + "]" : ""));
        lore.add("");
        lore.add(ChatColor.GRAY + "Arena: " + ChatColor.WHITE + match.getArenaName());
        lore.add(ChatColor.GRAY + "Duration: " + ChatColor.WHITE + time);
        lore.add(ChatColor.GRAY + "Format: " + ChatColor.WHITE + (match.isBO3() ? "Best of 3" : "Best of 1"));
        lore.add("");
        lore.add(ChatColor.GREEN + "▶ Click to spectate this fight");

        ItemStack item = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + match.getTeamA().getName()
                + ChatColor.DARK_GRAY + " vs " + ChatColor.GOLD + "" + ChatColor.BOLD + match.getTeamB().getName());
        meta.setLore(lore);
        item.setItemMeta(meta);
        item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 1);
        org.bukkit.inventory.meta.ItemMeta flagMeta = item.getItemMeta();
        flagMeta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(flagMeta);
        return item;
    }

    private ItemStack makeItem(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        List<String> lore = new ArrayList<>();
        for (String line : loreLines) lore.add(ChatColor.GRAY + line);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder(Inventory inv) {
        ItemStack border = glassBorder();
        int size = inv.getSize();
        // Top and bottom rows
        for (int i = 0; i < 9; i++) inv.setItem(i, border);
        for (int i = size - 9; i < size; i++) inv.setItem(i, border);
        // Left and right columns
        for (int i = 9; i < size - 9; i += 9) { inv.setItem(i, border); inv.setItem(i + 8, border); }
    }

    private ItemStack glassBorder() {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 7);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        return glass;
    }

    private int[] buildInnerSlots(int rows) {
        List<Integer> slots = new ArrayList<>();
        for (int row = 1; row < rows - 1; row++) {
            for (int col = 1; col < 8; col++) {
                slots.add(row * 9 + col);
            }
        }
        int[] arr = new int[slots.size()];
        for (int i = 0; i < slots.size(); i++) arr[i] = slots.get(i);
        return arr;
    }
}
