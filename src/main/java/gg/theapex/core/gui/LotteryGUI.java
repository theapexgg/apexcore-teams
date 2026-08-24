package gg.theapex.core.gui;

import gg.theapex.core.lottery.LotteryManager;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.Arrays;
import java.util.List;

public class LotteryGUI implements InventoryHolder {

    public static final String TITLE = GuiTitles.action("LOTTERY");

    private final LotteryManager manager;
    private final Player viewer;
    private final Inventory inventory;
    private final DecimalFormat df = new DecimalFormat("#,###.##");

    public LotteryGUI(LotteryManager manager, Player viewer) {
        this.manager = manager;
        this.viewer = viewer;
        this.inventory = Bukkit.createInventory(this, 27, TITLE);
        initializeItems();
    }

    private void initializeItems() {
        double cost = manager.getTicketPrice();
        int maxTickets = manager.getMaxTicketsPerPlayer();
        int currentTickets = manager.getTicketsBought(viewer.getUniqueId());
        int remaining = maxTickets - currentTickets;

        int totalServerTickets = manager.getTotalTickets();
        double currentChance = totalServerTickets == 0 ? 0.0 : ((double) currentTickets / totalServerTickets) * 100.0;

        // Buy 1 Ticket
        inventory.setItem(11, createGuiItem(Material.PAPER, 0, "&a&lBuy 1 Ticket",
                "&7Cost: &c$" + df.format(cost),
                "",
                "&eClick to purchase!"
        ));

        // Buy 10 Tickets
        inventory.setItem(13, createGuiItem(Material.PAPER, 0, "&a&lBuy 10 Tickets",
                "&7Cost: &c$" + df.format(cost * 10),
                "",
                "&eClick to purchase!"
        ));

        // Buy Max Tickets
        double maxCost = remaining * cost;
        inventory.setItem(15, createGuiItem(Material.EMERALD, 0, "&a&lBuy Max Tickets",
                "&7Remaining allowance: &f" + remaining,
                "&7Total Cost: &c$" + df.format(maxCost),
                "",
                remaining > 0 ? "&eClick to max out!" : "&cYou hit the ticket limit!"
        ));

        // General Info / Status
        long secondsLeft = (manager.getNextDrawMillis() - System.currentTimeMillis()) / 1000;
        inventory.setItem(22, createGuiItem(Material.BEACON, 0, "&6&lLOTTERY",
                "&a$" + df.format(manager.getPot()) + " &7draws in &e" + formatTime(secondsLeft),
                "&f" + totalServerTickets + " &7" + (totalServerTickets == 1 ? "entry" : "entries"),
                "",
                "&7Your entries &f" + currentTickets + "/" + maxTickets
                        + " &8· &e" + String.format("%.1f", currentChance) + "%",
                "",
                "&7Last winner &8· &f" + manager.getLastWinnerName()
                        + " &8· &a$" + df.format(manager.getLastWinnerAmount())
        ));

        // Fill background with Black Stained Glass Panes (Durability 15 for black in 1.8.x)
        ItemStack filler = createGuiItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) {
                inventory.setItem(i, filler);
            }
        }
    }

    private ItemStack createGuiItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            List<String> loreList = Arrays.asList(lore);
            loreList.replaceAll(s -> ChatColor.translateAlternateColorCodes('&', s));
            meta.setLore(loreList);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String formatTime(long seconds) {
        if (seconds < 0) seconds = 0;
        long m = seconds / 60;
        long s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void open(Player player) {
        player.openInventory(getInventory());
    }
}
