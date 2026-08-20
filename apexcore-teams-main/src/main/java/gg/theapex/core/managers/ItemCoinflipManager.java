package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.ItemCoinflipGame;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

public class ItemCoinflipManager {

    public static final String GUI_TITLE = ChatColor.DARK_GRAY + "Item Coinflip";
    private static final int[] GAME_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};

    private final ApexCore plugin;
    private final AtomicInteger idGen = new AtomicInteger(1);
    private final Map<Integer, ItemCoinflipGame> games = new ConcurrentHashMap<>();

    public ItemCoinflipManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openGui(Player player) {
        Inventory inv = Bukkit.createInventory(new ItemCoinflipHolder(), 27, GUI_TITLE);
        ItemStack filler = guiItem(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }
        inv.setItem(4, guiItem(Material.BOOK, 0, ChatColor.GOLD + "Item Coinflip",
                ChatColor.GRAY + "Create with held item:",
                ChatColor.YELLOW + "/cf item create",
                "",
                ChatColor.GRAY + "Join by clicking an offer."));

        List<ItemCoinflipGame> list = new ArrayList<>(games.values());
        list.sort(Comparator.comparingLong(ItemCoinflipGame::getCreatedAt).reversed());
        for (int i = 0; i < Math.min(GAME_SLOTS.length, list.size()); i++) {
            ItemCoinflipGame game = list.get(i);
            ItemStack display = game.getWagerItem().clone();
            ItemStack held = player.getItemInHand();
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<String>();
                lore.add("");
                lore.add(ChatColor.GRAY + "Host: " + ChatColor.YELLOW + game.getCreatorName());
                lore.add(ChatColor.GRAY + "Game ID: " + ChatColor.YELLOW + game.getId());
                lore.add(ChatColor.GRAY + "Required: " + ChatColor.YELLOW + formatItem(game.getWagerItem()));
                lore.add("");
                lore.add(ChatColor.GOLD + "Preview Check:");
                lore.addAll(buildPreviewComparisonLore(held, game.getWagerItem()));
                lore.add("");
                lore.add(ChatColor.GREEN + "Click to challenge");
                meta.setLore(lore);
                display.setItemMeta(meta);
            }
            inv.setItem(GAME_SLOTS[i], display);
        }
        player.openInventory(inv);
    }

    public void createGame(Player creator) {
        if (hasGame(creator.getUniqueId())) {
            creator.sendMessage(ChatColor.RED + "You already have an active item coinflip.");
            return;
        }

        ItemStack hand = creator.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            creator.sendMessage(ChatColor.RED + "Hold the item stack you want to wager.");
            return;
        }

        ItemStack wager = hand.clone();
        creator.setItemInHand(null);
        creator.updateInventory();

        int id = idGen.getAndIncrement();
        games.put(id, new ItemCoinflipGame(id, creator.getUniqueId(), creator.getName(), wager));

        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&lITEM CF &8» &e" + creator.getName() + " &7created an item coinflip with &f"
                        + formatItem(wager) + "&7. &e/cf item"));
    }

    public void cancelOwnGame(Player creator) {
        ItemCoinflipGame game = getOwnGame(creator.getUniqueId());
        if (game == null) {
            creator.sendMessage(ChatColor.RED + "You don't have an active item coinflip.");
            return;
        }
        games.remove(game.getId());
        giveOrDrop(creator, game.getWagerItem());
        creator.sendMessage(ChatColor.YELLOW + "Cancelled your item coinflip and refunded item.");
    }

    public void joinFirstAvailable(Player challenger) {
        for (ItemCoinflipGame game : games.values()) {
            if (!game.getCreator().equals(challenger.getUniqueId())) {
                joinById(challenger, game.getId());
                return;
            }
        }
        challenger.sendMessage(ChatColor.RED + "No item coinflip offers available.");
    }

    public void joinById(Player challenger, int id) {
        ItemCoinflipGame game = games.remove(id);
        if (game == null) {
            challenger.sendMessage(ChatColor.RED + "That item coinflip is no longer available.");
            return;
        }
        if (game.getCreator().equals(challenger.getUniqueId())) {
            games.put(id, game);
            challenger.sendMessage(ChatColor.RED + "You cannot join your own item coinflip.");
            return;
        }

        ItemStack hand = challenger.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            games.put(id, game);
            challenger.sendMessage(ChatColor.RED + "Hold any item stack in your hand to wager.");
            return;
        }

        Player creator = Bukkit.getPlayer(game.getCreator());
        if (creator == null || !creator.isOnline()) {
            games.put(id, game);
            challenger.sendMessage(ChatColor.RED + "Host is offline.");
            return;
        }

        ItemStack challengerWager = hand.clone();
        challenger.setItemInHand(null);
        challenger.updateInventory();

        Player winner = ThreadLocalRandom.current().nextBoolean() ? creator : challenger;
        Player loser = winner.equals(creator) ? challenger : creator;

        giveOrDrop(winner, game.getWagerItem());
        giveOrDrop(winner, challengerWager);

        String winMsg = ChatColor.translateAlternateColorCodes('&',
                "&a&lITEM CF WIN &8» &7You won &f" + formatItem(game.getWagerItem()) + " &7and &f" + formatItem(challengerWager));
        winner.sendMessage(winMsg);
        loser.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&c&lITEM CF LOSS &8» &7You lost your wager to &f" + winner.getName()));
        winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);
        loser.playSound(loser.getLocation(), Sound.VILLAGER_NO, 1f, 1f);

        Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                "&6&lITEM CF &8» &e" + winner.getName() + " &7won against &c" + loser.getName() + "&7."));
    }

    public void shutdown() {
        for (ItemCoinflipGame game : games.values()) {
            Player creator = Bukkit.getPlayer(game.getCreator());
            if (creator != null && creator.isOnline()) {
                giveOrDrop(creator, game.getWagerItem());
            } else {
                Bukkit.getWorlds().get(0).dropItemNaturally(Bukkit.getWorlds().get(0).getSpawnLocation(), game.getWagerItem());
            }
        }
        games.clear();
    }

    public int getGameIdFromSlot(int slot) {
        List<ItemCoinflipGame> list = new ArrayList<>(games.values());
        list.sort(Comparator.comparingLong(ItemCoinflipGame::getCreatedAt).reversed());
        for (int i = 0; i < Math.min(GAME_SLOTS.length, list.size()); i++) {
            if (GAME_SLOTS[i] == slot) {
                return list.get(i).getId();
            }
        }
        return -1;
    }

    public boolean isItemCoinflipHolder(InventoryHolder holder) {
        return holder instanceof ItemCoinflipHolder;
    }

    private boolean hasGame(UUID creator) {
        return getOwnGame(creator) != null;
    }

    private ItemCoinflipGame getOwnGame(UUID creator) {
        for (ItemCoinflipGame g : games.values()) {
            if (g.getCreator().equals(creator)) return g;
        }
        return null;
    }

    private List<String> buildPreviewComparisonLore(ItemStack offered, ItemStack expected) {
        List<String> lines = new ArrayList<>();
        if (offered == null || offered.getType() == Material.AIR) {
            lines.add(ChatColor.RED + "- Hold your wager in hand");
            lines.add(ChatColor.RED + "- Current: empty hand");
            return lines;
        }

        List<String> diffs = getDiffReasons(offered, expected);
        if (diffs.isEmpty()) {
            lines.add(ChatColor.GREEN + "- Exact match: YES");
            lines.add(ChatColor.GREEN + "- You can join with this item");
        } else {
            lines.add(ChatColor.YELLOW + "- Exact match: NO (allowed)");
            lines.add(ChatColor.YELLOW + "- Wagers can be different items");
            lines.add(ChatColor.GRAY + "- Comparison (for awareness):");
            for (int i = 0; i < Math.min(diffs.size(), 3); i++) {
                lines.add(ChatColor.GRAY + "  * " + diffs.get(i));
            }
        }
        return lines;
    }

    private List<String> getDiffReasons(ItemStack offered, ItemStack expected) {
        List<String> diffs = new ArrayList<>();
        if (offered.getType() != expected.getType()) {
            diffs.add("Type mismatch");
        }
        if (offered.getAmount() != expected.getAmount()) {
            diffs.add("Amount mismatch (" + offered.getAmount() + " vs " + expected.getAmount() + ")");
        }
        if (offered.getDurability() != expected.getDurability()) {
            diffs.add("Durability/data mismatch");
        }

        ItemMeta offeredMeta = offered.getItemMeta();
        ItemMeta expectedMeta = expected.getItemMeta();
        String offeredName = offeredMeta != null && offeredMeta.hasDisplayName() ? offeredMeta.getDisplayName() : "";
        String expectedName = expectedMeta != null && expectedMeta.hasDisplayName() ? expectedMeta.getDisplayName() : "";
        if (!offeredName.equals(expectedName)) {
            diffs.add("Display name mismatch");
        }

        List<String> offeredLore = offeredMeta != null && offeredMeta.hasLore() ? offeredMeta.getLore() : Collections.<String>emptyList();
        List<String> expectedLore = expectedMeta != null && expectedMeta.hasLore() ? expectedMeta.getLore() : Collections.<String>emptyList();
        if (!offeredLore.equals(expectedLore)) {
            diffs.add("Lore mismatch");
        }

        if (!offered.getEnchantments().equals(expected.getEnchantments())) {
            diffs.add("Enchantments mismatch");
        }

        return diffs;
    }

    private void giveOrDrop(Player p, ItemStack stack) {
        HashMap<Integer, ItemStack> overflow = p.getInventory().addItem(stack.clone());
        for (ItemStack item : overflow.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), item);
        }
    }

    private ItemStack guiItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore.length > 0) meta.setLore(Arrays.asList(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    private String formatItem(ItemStack item) {
        return item.getAmount() + "x " + item.getType().name().toLowerCase().replace('_', ' ');
    }

    public static class ItemCoinflipHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
