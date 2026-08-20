package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.CoinflipGame;
import gg.theapex.core.managers.CoinflipManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class CoinflipGUI implements Listener, InventoryHolder {

    public static final String TITLE = ChatColor.DARK_GRAY + "High Stakes Coinflip";
    private final ApexCore plugin;
    private final CoinflipManager manager;
    private final DecimalFormat df = new DecimalFormat("#,##0");
    private Inventory inventory;

    private final int[] innerSlots = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public CoinflipGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getCoinflipManager();
    }

    public void open(Player player) {
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        fillBackground(inventory);

        double totalPot = manager.getActiveGames().stream().mapToDouble(CoinflipGame::getAmount).sum();
        inventory.setItem(4, createItem(Material.BOOK, "&e&lHow to Play",
                "&8&m------------------",
                " &f1. Type &6/cf <amount> <heads|tails> &fto host.",
                " &f2. Click a head to challenge.",
                " &f3. Winner takes all!",
                "",
                " &fItem mode: &6/cf item",
                "",
                " &7Current Active Pot: &a$" + df.format(totalPot),
                "&8&m------------------"
        ));

        inventory.setItem(48, createItem(Material.NETHER_STAR, "&a&lREFRESH", "&7Click to update list."));

        List<CoinflipGame> games = new ArrayList<>(manager.getActiveGames());
        games.sort((g1, g2) -> Double.compare(g2.getAmount(), g1.getAmount()));

        int slotIndex = 0;
        for (CoinflipGame game : games) {
            if (slotIndex >= innerSlots.length) break;
            inventory.setItem(innerSlots[slotIndex], createGameIcon(game, player));
            slotIndex++;
        }

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    @Override
    public Inventory getInventory() {
        return this.inventory;
    }

    public void updateContents(Inventory inv, Player viewer) {
        // Clear old skulls safely
        for (int slot : innerSlots) {
            inv.setItem(slot, new ItemStack(Material.AIR));
        }

        double totalPot = manager.getActiveGames().stream().mapToDouble(CoinflipGame::getAmount).sum();
        inv.setItem(4, createItem(Material.BOOK, "&e&lHow to Play",
                "&8&m------------------",
                " &f1. Type &6/cf <amount> <heads|tails> &fto host.",
                " &f2. Click a head to challenge.",
                " &f3. Winner takes all!",
                "",
                " &fItem mode: &6/cf item",
                "",
                " &7Current Active Pot: &a$" + df.format(totalPot),
                "&8&m------------------"
        ));

        List<CoinflipGame> games = new ArrayList<>(manager.getActiveGames());
        games.sort((g1, g2) -> Double.compare(g2.getAmount(), g1.getAmount()));

        int slotIndex = 0;
        for (CoinflipGame game : games) {
            if (slotIndex >= innerSlots.length) break;
            inv.setItem(innerSlots[slotIndex], createGameIcon(game, viewer));
            slotIndex++;
        }

        viewer.updateInventory(); // Forces the Spigot 1.8 client packet to align without dropping cursor
    }

    private ItemStack createGameIcon(CoinflipGame game, Player viewer) {
        ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwner(game.getCreatorName());

        String betColor = (game.getAmount() >= 100000) ? "&d" : "&a";
        String side = game.isCreatorHeads() ? "&eHeads" : "&6Tails";

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', betColor + "&l" + game.getCreatorName()));

        List<String> lore = new ArrayList<>();
        lore.add("&8&m------------------");
        lore.add(" &fWager &8» " + betColor + "$" + df.format(game.getAmount()));
        lore.add(" &fSide &8» " + side);
        lore.add("&8&m------------------");

        if (game.getCreatorName().equals(viewer.getName())) {
            lore.add("&c&lCLICK TO CANCEL");
        } else {
            lore.add("&e&lCLICK TO CHALLENGE");
        }

        meta.setLore(colorList(lore));
        item.setItemMeta(meta);
        return item;
    }

    private void fillBackground(Inventory inv) {
        ItemStack gray = createGlass(7);
        ItemStack black = createGlass(15);
        int size = inv.getSize();

        for (int i = 0; i < size; i++) inv.setItem(i, gray);
        int[] borders = {0,1,2,3,4,5,6,7,8, 9,17, 18,26, 27,35, 36,44, 45,46,47,48,49,50,51,52,53};
        for (int slot : borders) inv.setItem(slot, black);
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
