package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class RankChatColorGUI implements Listener {

    public static final String TITLE = ChatColor.DARK_GRAY + "Chat Color";

    private static final int[] COLOR_SLOTS = {10, 11, 12, 13, 14, 15, 16};

    private final ApexCore plugin;
    private final List<ColorChoice> choices = new ArrayList<ColorChoice>();

    public RankChatColorGUI(ApexCore plugin) {
        this.plugin = plugin;
        seedChoices();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        fillBorder(inv);

        List<ColorChoice> visible = visibleChoices(player);
        for (int i = 0; i < visible.size() && i < COLOR_SLOTS.length; i++) {
            inv.setItem(COLOR_SLOTS[i], buildChoiceItem(visible.get(i), player));
        }

        inv.setItem(22, buildResetItem());
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getView() == null || !TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);

        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot >= event.getInventory().getSize()) return;

        if (slot == 22) {
            plugin.getPlayerDataManager().setChatColor(player.getUniqueId(), "&f");
            plugin.getPlayerDataManager().saveData(player.getUniqueId());
            player.sendMessage(ChatColor.GREEN + "Chat color reset to default.");
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
            open(player);
            return;
        }

        ColorChoice choice = choiceAt(player, slot);
        if (choice == null) return;
        if (choice.staffOnly && !isStaff(player)) return;

        plugin.getPlayerDataManager().setChatColor(player.getUniqueId(), choice.legacyCode);
        plugin.getPlayerDataManager().saveData(player.getUniqueId());
        player.sendMessage(ChatColor.GREEN + "Chat color set to " + ChatColor.translateAlternateColorCodes('&', choice.legacyCode + choice.name) + ChatColor.GREEN + ".");
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        open(player);
    }

    private void fillBorder(Inventory inv) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = pane.getItemMeta();
        meta.setDisplayName(" ");
        pane.setItemMeta(meta);
        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i > 17 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, pane);
        }
    }

    private ItemStack buildChoiceItem(ColorChoice choice, Player player) {
        ItemStack item = new ItemStack(Material.INK_SACK, 1, choice.dyeData);
        ItemMeta meta = item.getItemMeta();

        String selected = plugin.getPlayerDataManager().getChatColor(player.getUniqueId());
        boolean active = choice.legacyCode.equalsIgnoreCase(selected);

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', choice.legacyCode + choice.name));
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Preview: " + ChatColor.translateAlternateColorCodes('&', choice.legacyCode + "This is your chat color"),
                "",
                active ? ChatColor.GREEN + "" + ChatColor.BOLD + "SELECTED" : ChatColor.YELLOW + "Click to select"
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildResetItem() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "Reset to Default");
        item.setItemMeta(meta);
        return item;
    }

    private List<ColorChoice> visibleChoices(Player player) {
        List<ColorChoice> visible = new ArrayList<ColorChoice>();
        boolean staff = isStaff(player);
        for (int i = 0; i < choices.size(); i++) {
            ColorChoice choice = choices.get(i);
            if (choice.staffOnly && !staff) continue;
            visible.add(choice);
        }
        return visible;
    }

    private ColorChoice choiceAt(Player player, int slot) {
        List<ColorChoice> visible = visibleChoices(player);
        for (int i = 0; i < visible.size() && i < COLOR_SLOTS.length; i++) {
            if (COLOR_SLOTS[i] == slot) return visible.get(i);
        }
        return null;
    }

    private void seedChoices() {
        choices.add(new ColorChoice("Green", "&a", (short) 10));
        choices.add(new ColorChoice("Aqua", "&b", (short) 12));
        choices.add(new ColorChoice("Gold", "&6", (short) 14));
        choices.add(new ColorChoice("Yellow", "&e", (short) 11));
        choices.add(new ColorChoice("Red", "&c", (short) 1, true));
        choices.add(new ColorChoice("Light Purple", "&d", (short) 9));
        choices.add(new ColorChoice("White", "&f", (short) 15));
    }

    private static boolean isStaff(Player player) {
        return player.hasPermission("apex.staff") || player.hasPermission("apex.admin");
    }

    private static class ColorChoice {
        private final String name;
        private final String legacyCode;
        private final short dyeData;
        private final boolean staffOnly;

        private ColorChoice(String name, String legacyCode, short dyeData) {
            this(name, legacyCode, dyeData, false);
        }

        private ColorChoice(String name, String legacyCode, short dyeData, boolean staffOnly) {
            this.name = name;
            this.legacyCode = legacyCode;
            this.dyeData = dyeData;
            this.staffOnly = staffOnly;
        }
    }
}
