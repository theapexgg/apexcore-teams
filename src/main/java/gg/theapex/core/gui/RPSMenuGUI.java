package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import gg.theapex.core.managers.RPSManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class RPSMenuGUI implements Listener, InventoryHolder {

    public static final String TITLE = ChatColor.DARK_GRAY + "Rock, Paper, Scissor";

    private static final double MIN_BET = 100D;
    private static final double MAX_BET = 1_000_000D;
    private static final long CUSTOM_TIMEOUT_MS = 20_000L;

    private static final int[] INNER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private static final int[] HOST_SLOTS = {37, 38, 39, 40, 41, 42, 43};
    private static final double[] HOST_AMOUNTS = {100, 1000, 5000, 10000, 50000, 100000};
    private static final int SLOT_CUSTOM = 43;
    private static final int SLOT_REFRESH = 48;
    private static final int SLOT_HOWTO = 4;

    private final ApexCore plugin;
    private final RPSManager manager;
    private final DecimalFormat df = new DecimalFormat("#,##0");
    private Inventory inventory;

    private final Map<UUID, Long> awaitingCustom = new HashMap<UUID, Long>();

    public RPSMenuGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.manager = plugin.getRPSManager();
    }

    public void open(Player player) {
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        fillBackground(inventory);
        updateContents(inventory, player);
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    @Override
    public Inventory getInventory() {
        return this.inventory;
    }

    public void updateContents(Inventory inv, Player viewer) {
        for (int slot : INNER_SLOTS) {
            inv.setItem(slot, new ItemStack(Material.AIR));
        }

        double totalPot = 0;
        for (RPSGame g : manager.getActiveGames()) {
            totalPot += g.getAmount();
        }

        double housePct = plugin.getConfig().getDouble("economy.gambling-house-percent", 3.0);
        inv.setItem(SLOT_HOWTO, createItem(Material.BOOK, "&e&lHow to Play",
                "&8&m------------------",
                " &f1. Click a chip below to host,",
                "    or type &6/rps <amount>&f.",
                " &f2. Challenger clicks your head.",
                " &f3. Pick Rock, Paper, or Scissors.",
                "",
                " &7House cut: &c" + df.format(housePct) + "%",
                " &7Active pot: &a$" + df.format(totalPot),
                "&8&m------------------"
        ));

        inv.setItem(SLOT_REFRESH, createItem(Material.NETHER_STAR, "&a&lREFRESH", "&7Click to update list."));

        placeHostChips(inv);

        List<RPSGame> games = new ArrayList<RPSGame>(manager.getActiveGames());
        games.sort(new java.util.Comparator<RPSGame>() {
            @Override
            public int compare(RPSGame g1, RPSGame g2) {
                return Double.compare(g2.getAmount(), g1.getAmount());
            }
        });

        int slotIndex = 0;
        for (RPSGame game : games) {
            if (slotIndex >= INNER_SLOTS.length) break;
            inv.setItem(INNER_SLOTS[slotIndex], createGameIcon(game, viewer));
            slotIndex++;
        }

        viewer.updateInventory();
    }

    private void placeHostChips(Inventory inv) {
        Material[] mats = {
                Material.IRON_INGOT,
                Material.GOLD_INGOT,
                Material.GOLD_INGOT,
                Material.EMERALD,
                Material.DIAMOND,
                Material.DIAMOND
        };
        for (int i = 0; i < HOST_AMOUNTS.length; i++) {
            double amt = HOST_AMOUNTS[i];
            String color = amt >= 100000 ? "&d" : (amt >= 10000 ? "&a" : "&e");
            inv.setItem(HOST_SLOTS[i], createItem(mats[i], color + "&l$" + df.format(amt),
                    "&7Host a wager for this amount.",
                    "",
                    "&eClick to create"
            ));
        }
        inv.setItem(SLOT_CUSTOM, createItem(Material.PAPER, "&6&lCustom Amount",
                "&7Type any wager in chat.",
                "&7Min &f$" + df.format(MIN_BET) + " &7· Max &f$" + df.format(MAX_BET),
                "",
                "&eClick to enter amount"
        ));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof RPSMenuGUI)) return;
        event.setCancelled(true);

        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) return;

        Player player = (Player) event.getWhoClicked();
        int slot = event.getSlot();

        if (slot == SLOT_REFRESH || clicked.getType() == Material.NETHER_STAR) {
            updateContents(event.getView().getTopInventory(), player);
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);
            return;
        }

        if (slot == SLOT_CUSTOM) {
            beginCustomAmount(player);
            return;
        }

        for (int i = 0; i < HOST_AMOUNTS.length; i++) {
            if (slot == HOST_SLOTS[i]) {
                if (manager.getRunningGameFor(player) != null) {
                    player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cFinish your current game first."));
                    return;
                }
                manager.createGame(player, HOST_AMOUNTS[i]);
                updateContents(event.getView().getTopInventory(), player);
                player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }
        }

        if (clicked.getType() == Material.SKULL_ITEM) {
            if (!clicked.hasItemMeta()) return;
            String creatorName = ((SkullMeta) clicked.getItemMeta()).getOwner();
            if (creatorName == null) return;

            if (creatorName.equals(player.getName())) {
                manager.cancelGame(player);
                updateContents(event.getView().getTopInventory(), player);
                player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);
                return;
            }

            RPSGame targetGame = null;
            for (RPSGame game : manager.getActiveGames()) {
                if (game.getCreatorName().equals(creatorName)) {
                    targetGame = game;
                    break;
                }
            }

            if (targetGame != null) {
                player.closeInventory();
                manager.joinGame(player, targetGame);
            } else {
                player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cThat game is no longer active."));
                updateContents(event.getView().getTopInventory(), player);
            }
        }
    }

    private void beginCustomAmount(Player player) {
        if (manager.getRunningGameFor(player) != null) {
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cFinish your current game first."));
            return;
        }
        awaitingCustom.put(player.getUniqueId(), System.currentTimeMillis() + CUSTOM_TIMEOUT_MS);
        player.closeInventory();
        player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color(
                "&7Type a wager (&f$" + df.format(MIN_BET) + "&7–&f$" + df.format(MAX_BET)
                        + "&7) or &fcancel&7."));
        player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);

        final UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                Long deadline = awaitingCustom.get(uuid);
                if (deadline == null) return;
                if (System.currentTimeMillis() < deadline) return;
                awaitingCustom.remove(uuid);
                Player p = Bukkit.getPlayer(uuid);
                if (p != null && p.isOnline()) {
                    p.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cTimed out. No wager created."));
                }
            }
        }, (CUSTOM_TIMEOUT_MS / 50L) + 5L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        Long deadline = awaitingCustom.get(player.getUniqueId());
        if (deadline == null) return;

        event.setCancelled(true);

        if (System.currentTimeMillis() > deadline) {
            awaitingCustom.remove(player.getUniqueId());
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cTimed out. No wager created."));
            return;
        }

        String input = event.getMessage().trim();
        if (input.equalsIgnoreCase("cancel")) {
            awaitingCustom.remove(player.getUniqueId());
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cCancelled."));
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    if (player.isOnline()) open(player);
                }
            });
            return;
        }

        double amount;
        try {
            amount = Double.parseDouble(input.replace(",", "").replace("$", ""));
        } catch (NumberFormatException ex) {
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color(
                    "&cInvalid amount. Type a number or &fcancel&c."));
            return;
        }

        if (!Double.isFinite(amount) || amount < MIN_BET) {
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color(
                    "&cMinimum bet is &f$" + df.format(MIN_BET) + "&c."));
            return;
        }
        if (amount > MAX_BET) {
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color(
                    "&cMaximum bet is &f$" + df.format(MAX_BET) + "&c."));
            return;
        }

        awaitingCustom.remove(player.getUniqueId());
        final double createAmount = amount;
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!player.isOnline()) return;
                if (manager.getRunningGameFor(player) != null) {
                    player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cFinish your current game first."));
                    return;
                }
                manager.createGame(player, createAmount);
                open(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        awaitingCustom.remove(event.getPlayer().getUniqueId());
    }

    private ItemStack createGameIcon(RPSGame game, Player viewer) {
        ItemStack item = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwner(game.getCreatorName());

        String betColor = (game.getAmount() >= 100000) ? "&d" : "&a";
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                betColor + "&l" + game.getCreatorName()));

        List<String> lore = new ArrayList<String>();
        lore.add("&8&m------------------");
        lore.add(" &fWager &8» " + betColor + "$" + df.format(game.getAmount()));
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
        int[] borders = {
                0, 1, 2, 3, 4, 5, 6, 7, 8,
                9, 17, 18, 26, 27, 35, 36, 44,
                45, 46, 47, 48, 49, 50, 51, 52, 53
        };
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
        List<String> colored = new ArrayList<String>();
        for (String s : list) colored.add(ChatColor.translateAlternateColorCodes('&', s));
        return colored;
    }
}
