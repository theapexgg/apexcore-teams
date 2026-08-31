package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.StatsManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class EventStatsGUI implements Listener {

    private final StatsManager stats;

    public EventStatsGUI(ApexCore plugin) {
        this.stats = plugin.getStatsManager();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 45, ChatUtil.color("&8» &0Global Statistics"));
        drawBorder(inv);
        UUID uuid = p.getUniqueId();

        int wins   = stats.getStat(uuid, "wins");
        int deaths = stats.getStat(uuid, "deaths");
        double wlr = deaths > 0 ? (double) wins / deaths : wins;

        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(p.getName());
        meta.setDisplayName(ChatUtil.color("&a&l" + p.getName().toUpperCase()));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Competitive Profile Overview"));
        lore.add("");
        lore.add(ChatUtil.color(" &7Total Wins: &f" + wins));
        lore.add(ChatUtil.color(" &7Total Deaths: &f" + deaths));
        lore.add(ChatUtil.color(" &7Win/Loss Ratio: &e" + String.format("%.2f", wlr)));
        lore.add("");
        lore.add(ChatUtil.color(" &7Event Tokens: &6" + stats.getStat(uuid, "tokens") + " ⛃"));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        inv.setItem(4, skull);

        // TDM
        int tdmKills = stats.getStat(uuid, "tdm_kills");
        int tdmWins  = stats.getStat(uuid, "tdm_wins");
        inv.setItem(19, createItem(Material.DIAMOND_SWORD, "&b&lTeam Deathmatch",
                "&8Team-based combat records", "",
                " &8» &7Kills: &f" + tdmKills,
                " &8» &7Wins: &f" + tdmWins,
                " &8» &7KDR: &b" + kdr(tdmKills, deaths)));

        // FFA
        int ffaKills = stats.getStat(uuid, "ffa_kills");
        int ffaWins  = stats.getStat(uuid, "ffa_wins");
        inv.setItem(20, createItem(Material.IRON_SWORD, "&e&lFree For All",
                "&8Solo combat survival records", "",
                " &8» &7Kills: &f" + ffaKills,
                " &8» &7Wins: &f" + ffaWins,
                " &8» &7KDR: &e" + kdr(ffaKills, deaths)));

        // Sumo
        int sumoWins = stats.getStat(uuid, "sumo_wins");
        inv.setItem(21, createItem(Material.LEASH, "&d&lSumo Duels",
                "&8Arena knock-off records", "",
                " &8» &7Sumo Wins: &f" + sumoWins));

        // Spleef
        int spleefWins = stats.getStat(uuid, "spleef_wins");
        inv.setItem(22, createItem(Material.DIAMOND_SPADE, "&f&lSpleef Arena",
                "&8Snow-breaking survival records", "",
                " &8» &7Spleef Wins: &f" + spleefWins));

        // OITC — now uses oitc_kills + oitc_wins
        int oitcKills = stats.getStat(uuid, "oitc_kills");
        int oitcWins  = stats.getStat(uuid, "oitc_wins");
        inv.setItem(23, createItem(Material.BOW, "&c&lOne In The Chamber",
                "&8Instant kill records", "",
                " &8» &7OITC Kills: &f" + oitcKills,
                " &8» &7OITC Wins: &f" + oitcWins,
                " &8» &7KDR: &c" + kdr(oitcKills, deaths)));

        // Block Party — now uses blockparty_wins
        int bpWins = stats.getStat(uuid, "blockparty_wins");
        inv.setItem(24, createItem(Material.WOOL, "&d&lBlock Party", (short) 6,
                "&8Color matching records", "",
                " &8» &7BP Wins: &f" + bpWins));

        int relicWins = stats.getStat(uuid, "relic_wins");
        inv.setItem(25, createItem(Material.NETHER_STAR, "&6&lRelic",
                "&8Keep-away hold records", "",
                " &8» &7Relic Wins: &f" + relicWins));

        int hgKills = stats.getStat(uuid, "hungergames_kills");
        int hgWins = stats.getStat(uuid, "hungergames_wins");
        inv.setItem(28, createItem(Material.CHEST, "&6&lHunger Games",
                "&8Loot last-standing records", "",
                " &8» &7Kills: &f" + hgKills,
                " &8» &7Wins: &f" + hgWins));

        inv.setItem(40, createItem(Material.BOOK, "&6&lDATA INFO",
                "&7Stats are updated in real-time",
                "&7after every event conclusion."));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1.2f);
    }

    private String kdr(int kills, int deaths) {
        if (deaths <= 0) return String.valueOf((double) kills);
        return String.format("%.2f", (double) kills / deaths);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory().getTitle().equals(ChatUtil.color("&8» &0Global Statistics"))) {
            e.setCancelled(true);
            if (e.getCurrentItem() != null && e.getCurrentItem().getType() != Material.AIR) {
                ((Player) e.getWhoClicked()).playSound(e.getWhoClicked().getLocation(), Sound.CLICK, 1f, 2f);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null) return;
        if (!ChatUtil.color("&8» &0Global Statistics").equals(e.getView().getTitle())) return;
        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private void drawBorder(Inventory inv) {
        ItemStack dark = createItem(Material.STAINED_GLASS_PANE, " ", (short) 15);
        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, dark);
            }
        }
    }

    private ItemStack createItem(Material mat, String name, String... lore) {
        return createItem(mat, name, (short) 0, lore);
    }

    private ItemStack createItem(Material mat, String name, short data, String... lore) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta m = item.getItemMeta();
        m.setDisplayName(ChatUtil.color(name));
        List<String> list = new ArrayList<>();
        if (lore != null) for (String s : lore) list.add(ChatUtil.color(s));
        m.setLore(list);
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(m);
        return item;
    }
}
