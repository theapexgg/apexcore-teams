package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.hooks.NametagHook;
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

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Serpent / APEX: recolor the IGN (tab + chat). Red is Admin and is not offered.
 */
public class RankColorGUI implements Listener {

    public static final String TITLE = ChatColor.DARK_GRAY + "Rank Color";

    private final ApexCore plugin;
    private final Map<Integer, ColorChoice> slotChoices = new HashMap<Integer, ColorChoice>();

    public RankColorGUI(ApexCore plugin) {
        this.plugin = plugin;
        seedChoices();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        fillBorder(inv);

        for (Map.Entry<Integer, ColorChoice> entry : slotChoices.entrySet()) {
            inv.setItem(entry.getKey(), buildChoiceItem(entry.getValue(), player));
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
            plugin.getPlayerDataManager().setRankColor(player.getUniqueId(), "");
            plugin.getPlayerDataManager().saveData(player.getUniqueId());
            refreshName(player);
            player.sendMessage(ChatColor.GREEN + "Name color reset to your rank default.");
            player.playSound(player.getLocation(), Sound.CLICK, 1f, 1.2f);
            open(player);
            return;
        }

        ColorChoice choice = slotChoices.get(slot);
        if (choice == null) return;

        plugin.getPlayerDataManager().setRankColor(player.getUniqueId(), choice.legacyCode);
        plugin.getPlayerDataManager().saveData(player.getUniqueId());
        refreshName(player);
        player.sendMessage(ChatColor.GREEN + "Name color set to "
                + ChatColor.translateAlternateColorCodes('&', choice.legacyCode + player.getName())
                + ChatColor.GREEN + ".");
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
        open(player);
    }

    private void refreshName(Player player) {
        Clan clan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(player)
                : null;
        NametagHook.update(player, clan);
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

        String selected = plugin.getPlayerDataManager().getRankColor(player.getUniqueId());
        boolean active = choice.legacyCode.equalsIgnoreCase(selected);

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', choice.legacyCode + choice.name));
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Preview: " + ChatColor.translateAlternateColorCodes('&',
                        choice.legacyCode + player.getName()),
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
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Use your rank's default name color."
        ));
        item.setItemMeta(meta);
        return item;
    }

    private void seedChoices() {
        slotChoices.put(10, new ColorChoice("Green", "&a", (short) 10));
        slotChoices.put(11, new ColorChoice("Aqua", "&b", (short) 12));
        slotChoices.put(12, new ColorChoice("Gold", "&6", (short) 14));
        slotChoices.put(13, new ColorChoice("Yellow", "&e", (short) 11));
        slotChoices.put(14, new ColorChoice("Light Purple", "&d", (short) 9));
        slotChoices.put(15, new ColorChoice("White", "&f", (short) 15));
    }

    private static class ColorChoice {
        private final String name;
        private final String legacyCode;
        private final short dyeData;

        private ColorChoice(String name, String legacyCode, short dyeData) {
            this.name = name;
            this.legacyCode = legacyCode;
            this.dyeData = dyeData;
        }
    }
}
