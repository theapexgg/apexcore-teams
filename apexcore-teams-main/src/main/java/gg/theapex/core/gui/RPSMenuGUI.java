package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import gg.theapex.core.managers.RPSManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class RPSMenuGUI implements Listener {

    private final ApexCore plugin;
    private final RPSManager manager;
    private final DecimalFormat df = new DecimalFormat("#,##0");

    private final int[] innerSlots = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public RPSMenuGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getRPSManager();
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, ChatColor.DARK_GRAY + "High Stakes RPS");

        fillBorders(inv);

        // Stats Item
        double totalPot = manager.getActiveGames().stream().mapToDouble(RPSGame::getAmount).sum();
        inv.setItem(4, createItem(Material.BOOK, "&6&lHow to Play",
                "&71. Type &f/rps <amount> &7to start.",
                "&72. Select &8Rock&7, &fPaper&7, or &cScissors&7.",
                "&73. Wait for a challenger!",
                "",
                "&7Current Active Pot: &6$" + df.format(totalPot)
        ));

        // Refresh Button
        inv.setItem(49, createItem(Material.NETHER_STAR, "&a&lRefresh Menu", "&7Click to update the list."));

        // Games List
        List<RPSGame> games;
        // Thread-safe copy for iteration
        synchronized (manager.getActiveGames()) {
            games = new ArrayList<>(manager.getActiveGames());
        }

        games.sort((g1, g2) -> Double.compare(g2.getAmount(), g1.getAmount()));

        int slotIndex = 0;
        for (RPSGame game : games) {
            if (slotIndex >= innerSlots.length) break;
            inv.setItem(innerSlots[slotIndex], createGameIcon(game, player));
            slotIndex++;
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(ChatColor.DARK_GRAY + "High Stakes RPS")) return;
        event.setCancelled(true);

        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;

        Player player = (Player) event.getWhoClicked();
        ItemStack clicked = event.getCurrentItem();
        Material type = clicked.getType();

        // Refresh
        if (type == Material.NETHER_STAR) {
            open(player);
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);
            return;
        }

        // Join Game
        if (type == Material.SKULL_ITEM) {
            if (!clicked.hasItemMeta()) return;
            String creatorName = ((SkullMeta) clicked.getItemMeta()).getOwner();
            if (creatorName == null) return;

            // Self-Check
            if (creatorName.equals(player.getName())) {
                manager.cancelGame(player); // Click own head = cancel
                player.closeInventory();
                return;
            }

            // Find Game Object
            RPSGame targetGame = null;
            // Iterate safely
            synchronized (manager.getActiveGames()) {
                for (RPSGame game : manager.getActiveGames()) {
                    if (game.getCreatorName().equals(creatorName)) {
                        targetGame = game;
                        break;
                    }
                }
            }

            if (targetGame != null) {
                player.closeInventory();
                manager.joinGame(player, targetGame);
            } else {
                player.sendMessage(ChatColor.RED + "That game is no longer active.");
                open(player); // Refresh
            }
        }
    }

    private ItemStack createGameIcon(RPSGame game, Player viewer) {
        ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwner(game.getCreatorName());

        String betColor = (game.getAmount() >= 5000) ? "&d" : "&6";
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', betColor + "&l" + game.getCreatorName() + "'s Game"));

        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------");
        lore.add("&7Bet: " + betColor + "$" + df.format(game.getAmount()));
        lore.add("&7Status: &eWAITING FOR PLAYER");
        lore.add("&8&m------------------");

        if (game.getCreatorName().equals(viewer.getName())) {
            lore.add("&c&lYOU");
            lore.add("&7Click to cancel.");
        } else {
            lore.add("&6&lCLICK TO PLAY");
            lore.add("&7You will bet: &c$" + df.format(game.getAmount()));
        }

        meta.setLore(colorList(lore));
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorders(Inventory inv) {
        ItemStack glass = createGlass(7);
        int size = inv.getSize();
        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = size - 9; i < size; i++) inv.setItem(i, glass);
        for (int i = 9; i < size - 9; i += 9) {
            inv.setItem(i, glass);
            inv.setItem(i + 8, glass);
        }
    }

    private ItemStack createGlass(int durability) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) durability);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.setLore(colorList(Arrays.asList(lore)));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private List<String> colorList(List<String> list) {
        List<String> colored = new ArrayList<>();
        for (String s : list) colored.add(ChatColor.translateAlternateColorCodes('&', s));
        return colored;
    }
}
