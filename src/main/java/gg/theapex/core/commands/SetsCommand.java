package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ItemManager;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * /sets — browse legendary armor sets and synergy weapons (display-only GUI).
 */
public class SetsCommand implements CommandExecutor, Listener {

    public static final String GUI_MENU_TITLE = ChatUtil.color("&8▎ &c&lSETS &8▎ &7Catalog");

    private final ApexCore plugin;

    public SetsCommand(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        openCatalog((Player) sender);
        return true;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getView().getTopInventory().getHolder() instanceof SetsMenuHolder
                || GUI_MENU_TITLE.equals(e.getView().getTitle())) {
            e.setCancelled(true);
            if (e.getCurrentItem() != null && e.getCurrentItem().getType() != Material.AIR) {
                ((Player) e.getWhoClicked()).playSound(e.getWhoClicked().getLocation(), Sound.CLICK, 0.4f, 1.25f);
            }
        }
    }

    private void openCatalog(Player player) {
        Inventory inv = Bukkit.createInventory(new SetsMenuHolder(), 54, GUI_MENU_TITLE);
        fillFrame(inv);
        ItemManager items = plugin.getItemManager();

        inv.setItem(4, icon(Material.DIAMOND_CHESTPLATE, "&c&lLegendary Sets & Weapons",
                "&7Preview every PvP set bonus and",
                "&7standalone synergy weapons.",
                "&8",
                "&8┃ &7Wear &f4 matching &7pieces to activate.",
                "&8┃ &7PvP set % surges in fights.",
                "&8┃ &7Axes chip extra armor dura.",
                "&8"));

        inv.setItem(10, sectionLabel(Material.DIAMOND_SWORD, "&c&lPvP Damage Sets"));
        placeSetPreview(inv, 11, items, SetBonus.BLACKBEARD);
        placeSetPreview(inv, 12, items, SetBonus.BARBOSSA);
        placeSetPreview(inv, 13, items, SetBonus.IMMORTAL);

        inv.setItem(19, sectionLabel(Material.DIAMOND_CHESTPLATE, "&9&lDefensive Sets"));
        placeSetPreview(inv, 20, items, SetBonus.AETHER);
        placeSetPreview(inv, 21, items, SetBonus.OBLIVION);

        inv.setItem(28, sectionLabel(Material.FISHING_ROD, "&3&lEconomy Sets"));
        placeSetPreview(inv, 29, items, SetBonus.DAVY_JONES);
        placeSetPreview(inv, 30, items, SetBonus.ARMANDO);

        inv.setItem(37, sectionLabel(Material.GOLD_CHESTPLATE, "&6&lSeasonal Sets"));
        placeSetPreviewP4(inv, 38, items, SetBonus.SPRING);
        if (items != null) {
            inv.setItem(39, withCatalogFooter(
                    items.createSetPieceP4U3(SetBonus.EASTER, Material.DIAMOND_CHESTPLATE),
                    "&8Retired — no longer drops. " + SetBonus.EASTER.describeBonus(),
                    "&8Display only — &7existing pieces still work."));
        }

        inv.setItem(16, sectionLabel(Material.DIAMOND_AXE, "&4&lSynergy Weapons"));
        if (items != null) {
            inv.setItem(15, withCatalogFooter(items.createCorsairsCleave(),
                    "&7+2% PvP damage &8| &7Stacks with Arsenal."));
            inv.setItem(24, withCatalogFooter(items.createWarlordsFury(),
                    "&7+2% PvP &8| &7No Drip stack, no extra shred."));
            inv.setItem(25, withCatalogFooter(items.createBlackbeardSword(),
                    "&7+2% PvP damage &8| &7Stacks with Arsenal."));
            inv.setItem(33, withCatalogFooter(items.createImmortalSword(),
                    "&7+2% PvP damage &8| &7Stacks with Drip."));
            inv.setItem(34, withCatalogFooter(items.createArmandosSword(),
                    "&7Fire Aspect II &8| &7Pairs with Titan set."));
            inv.setItem(42, withCatalogFooter(items.createDamageSword(3),
                    "&7PvP Blade — +3% PvP (no set required)."));
            inv.setItem(43, withCatalogFooter(items.createDamageSword(5),
                    "&7PvP Blade — +5% PvP (capped; no set required)."));
        }

        inv.setItem(49, icon(Material.BOOK, "&e&lHow bonuses stack",
                "&7Full set bonus &fsurges &7in fights",
                "&7while you wear &f4 pieces &7of the",
                "&7same series — not every hit.",
                "",
                "&7Synergy swords/axes add their &f+%",
                "&7on top when you also wear the",
                "&7matching set (see weapon lore).",
                "&7Drip Axe does not stack."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.1f);
    }

    private void placeSetPreview(Inventory inv, int slot, ItemManager items, SetBonus set) {
        if (items == null) return;
        inv.setItem(slot, withCatalogFooter(
                items.createSetPiece(set, Material.DIAMOND_CHESTPLATE),
                set.describeBonus()));
    }

    private void placeSetPreviewP4(Inventory inv, int slot, ItemManager items, SetBonus set) {
        if (items == null) return;
        inv.setItem(slot, withCatalogFooter(
                items.createSetPieceP4U3(set, Material.DIAMOND_CHESTPLATE),
                set.describeBonus()));
    }

    private static ItemStack withCatalogFooter(ItemStack base, String summaryLine) {
        return withCatalogFooter(base, summaryLine, "&8Display only — &7obtain from crates & events.");
    }

    private static ItemStack withCatalogFooter(ItemStack base, String summaryLine, String obtainLine) {
        if (base == null) return icon(Material.BARRIER, "&cUnavailable");
        ItemStack copy = base.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta == null) return copy;

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatUtil.color(summaryLine));
        lore.add(ChatUtil.color(obtainLine));
        meta.setLore(lore);
        copy.setItemMeta(meta);
        return copy;
    }

    private static ItemStack sectionLabel(Material mat, String name) {
        ItemStack it = icon(mat, name, "&8Category header");
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static void fillFrame(Inventory inv) {
        ItemStack filler = pane((short) 7);
        ItemStack edge = pane((short) 15);
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, filler);
        }
        for (int i = 0; i < 9; i++) inv.setItem(i, edge);
        for (int i = 45; i < 54; i++) inv.setItem(i, edge);
        for (int r = 1; r <= 4; r++) {
            inv.setItem(r * 9, edge);
            inv.setItem(r * 9 + 8, edge);
        }
    }

    private static ItemStack pane(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    private static ItemStack icon(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lines = new ArrayList<>();
        for (String s : lore) {
            lines.add(ChatUtil.color(s));
        }
        meta.setLore(lines);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        it.setItemMeta(meta);
        return it;
    }

    public static final class SetsMenuHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
