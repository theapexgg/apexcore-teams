package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.commands.GuideCommand;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * /help /guide hub and topic pages.
 */
public final class GuideGUI implements Listener {

    public static final String HUB_TITLE = ChatUtil.color("&8Guide &8» &6The Apex");

    private static final int SLOT_PLAYER = 4;
    private static final int SLOT_RULES = 40;
    private static final int SLOT_ONBOARDING = 10;
    private static final int SLOT_BACK = 40;

    private static final int[] HUB_TOPIC_SLOTS = {11, 12, 13, 14, 15, 16};
    private static final int SLOT_DETAIL_ACTION = 22;
    private static final int SLOT_DETAIL_ACTION_2 = 24;

    private final ApexCore plugin;
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0");
    private static final DecimalFormat KD = new DecimalFormat("0.00");

    public GuideGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public enum Topic {
        WARZONE("Warzone", "&c", Material.DIAMOND_SWORD,
                new String[] {
                        "&7Kills pay gold.",
                        "&7Drop in from spawn."
                },
                new String[] {
                        "&7Spawn is safe. The map is not.",
                        "&7Combat tag blocks /spawn.",
                        "",
                        "&e/spawn",
                        "&e/shop",
                        "&e/ah",
                        "&e/fix"
                },
                "/spawn", "/shop"),
        TEAMS("Teams", "&e", Material.GOLD_HELMET,
                new String[] {
                        "&7Share a vault.",
                        "&7Fight for /team top."
                },
                new String[] {
                        "&e/team",
                        "&e/team create <name>",
                        "&e/tv",
                        "&e/team vault",
                        "&e/team top",
                        "&e/team upgrades"
                },
                "/team", "/team top"),
        ECONOMY("Shop", "&6", Material.GOLD_INGOT,
                new String[] {
                        "&7Spend kill gold here.",
                        "&e/shop &8· &e/ah"
                },
                new String[] {
                        "&e/shop &7books, food, pots",
                        "&e/ah &7player listings",
                        "&e/trade <player>",
                        "&e/pay <player> <amount>",
                        "&e/fix",
                        "&e/mobshop"
                },
                "/shop", "/ah"),
        EVENTS("Events", "&6", Material.BEACON,
                new String[] {
                        "&7KoTH, Hardpoint, Boss, Supply.",
                        "&7Minigames: Relic, Hunger Games."
                },
                new String[] {
                        "&7When chat says it's live:",
                        "&e/koth",
                        "&e/boss &7team damage war",
                        "&e/event &7Relic, HG, OITC",
                        "&e/tournament"
                },
                "/koth", "/boss"),
        PROGRESSION("Kits", "&b", Material.ENCHANTMENT_TABLE,
                new String[] {
                        "&7Iron always-on kits.",
                        "&7Diamond on daily & weekly."
                },
                new String[] {
                        "&e/kit",
                        "&e/rewards",
                        "&e/pass",
                        "&e/quests",
                        "&e/enchants",
                        "&e/outpost",
                        "&e/pet"
                },
                "/kit", "/rewards"),
        SOCIAL("Discord", "&d", Material.PAPER,
                new String[] {
                        "&9discord.gg/theapex",
                        "&fstore.theapex.gg"
                },
                new String[] {
                        "&9discord.gg/theapex",
                        "&fstore.theapex.gg",
                        "&ftheapex.gg",
                        "",
                        "&e/vote",
                        "&e/rules",
                        "&e/stats",
                        "&e/report"
                },
                null, null);

        final String name;
        final String color;
        final Material icon;
        final String[] hub;
        final String[] detail;
        final String action1;
        final String action2;

        Topic(String name, String color, Material icon, String[] hub, String[] detail,
              String action1, String action2) {
            this.name = name;
            this.color = color;
            this.icon = icon;
            this.hub = hub;
            this.detail = detail;
            this.action1 = action1;
            this.action2 = action2;
        }
    }

    public static final class HubHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class DetailHolder implements InventoryHolder {
        final Topic topic;

        DetailHolder(Topic topic) {
            this.topic = topic;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static boolean isHubTitle(String title) {
        return HUB_TITLE.equals(title) || GuideCommand.GUI_MENU_TITLE.equals(title);
    }

    public boolean isGuideTitle(String title) {
        if (title == null) return false;
        return isHubTitle(title) || title.startsWith(ChatUtil.color("&8Guide &8» &7"));
    }

    public void openHub(Player player) {
        Inventory inv = Bukkit.createInventory(new HubHolder(), 54, HUB_TITLE);
        fillFrame(inv);

        inv.setItem(SLOT_PLAYER, buildPlayerCard(player));

        inv.setItem(SLOT_ONBOARDING, icon(Material.BOOK_AND_QUILL, "&a&lTour",
                "&7Spawn, shop, first fight."));

        Topic[] topics = Topic.values();
        for (int i = 0; i < topics.length && i < HUB_TOPIC_SLOTS.length; i++) {
            Topic topic = topics[i];
            inv.setItem(HUB_TOPIC_SLOTS[i], icon(topic.icon, topic.color + "&l" + topic.name, topic.hub));
        }

        inv.setItem(31, icon(Material.COMPASS, "&f&lQuick start",
                "&71. You're in diamond",
                "&72. Walk forward and &cdrop",
                "&73. &e/shop &7with kill gold",
                "&74. &e/team &7when you want"));

        inv.setItem(SLOT_RULES, icon(Material.BOOK, "&c&lRules",
                "&7Don't cheat. Don't abuse.",
                "&e/rules"));

        inv.setItem(49, icon(Material.NETHER_STAR, "&6&lLinks",
                "&9discord.gg/theapex",
                "&fstore.theapex.gg"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.35f, 1.2f);
    }

    public void openTopic(Player player, Topic topic) {
        Inventory inv = Bukkit.createInventory(new DetailHolder(topic), 45,
                ChatUtil.color("&8Guide &8» &7" + topic.name));

        fillFrameSmall(inv);

        inv.setItem(13, icon(topic.icon, topic.color + "&l" + topic.name, topic.detail));

        if (topic.action1 != null) {
            inv.setItem(SLOT_DETAIL_ACTION, icon(Material.CHEST, "&e" + topic.action1, "&7Open"));
        }
        if (topic.action2 != null) {
            inv.setItem(SLOT_DETAIL_ACTION_2, icon(Material.CHEST, "&e" + topic.action2, "&7Open"));
        }

        inv.setItem(SLOT_BACK, icon(Material.ARROW, "&eBack", "&7Guide"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.35f, 1.2f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        Inventory top = event.getView().getTopInventory();

        if (top.getHolder() instanceof HubHolder) {
            handleHubClick(event, player);
            return;
        }
        if (top.getHolder() instanceof DetailHolder) {
            handleDetailClick(event, player, (DetailHolder) top.getHolder());
        }
    }

    private void handleHubClick(InventoryClickEvent event, Player player) {
        event.setCancelled(true);
        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;
        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);

        int slot = event.getSlot();
        if (slot == SLOT_ONBOARDING) {
            player.closeInventory();
            plugin.getOnboardingGUI().open(player, 0);
            return;
        }
        if (slot == SLOT_RULES && plugin.getRulesGUI() != null) {
            player.closeInventory();
            plugin.getRulesGUI().openHub(player);
            return;
        }
        Topic topic = hubSlotTopic(slot);
        if (topic != null) {
            openTopic(player, topic);
        }
    }

    private void handleDetailClick(InventoryClickEvent event, Player player, DetailHolder holder) {
        event.setCancelled(true);
        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) return;
        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);

        int slot = event.getSlot();
        if (slot == SLOT_BACK) {
            openHub(player);
            return;
        }
        String cmd = null;
        if (slot == SLOT_DETAIL_ACTION) cmd = holder.topic.action1;
        if (slot == SLOT_DETAIL_ACTION_2) cmd = holder.topic.action2;
        if (cmd != null && !cmd.isEmpty()) {
            player.closeInventory();
            player.performCommand(cmd.startsWith("/") ? cmd.substring(1) : cmd);
        }
    }

    private Topic hubSlotTopic(int slot) {
        for (int i = 0; i < HUB_TOPIC_SLOTS.length; i++) {
            if (HUB_TOPIC_SLOTS[i] == slot && i < Topic.values().length) {
                return Topic.values()[i];
            }
        }
        return null;
    }

    private ItemStack buildPlayerCard(Player p) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta sm = (SkullMeta) skull.getItemMeta();
        sm.setOwner(p.getName());
        sm.setDisplayName(ChatUtil.color("&f&l" + p.getName()));

        double bal = plugin.getEconomyManager().getBalance(p);
        PlayerData d = plugin.getPlayerDataManager().getData(p);
        int kills = d != null ? d.getKills() : 0;
        int deaths = d != null ? d.getDeaths() : 0;
        double kdr = deaths <= 0 ? kills : (double) kills / Math.max(1, deaths);

        String team = "&7Solo";
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan != null) {
            String tag = clan.getTag();
            if (tag != null && !tag.isEmpty()) {
                team = "&f[" + tag.toUpperCase() + "] " + clan.getName();
            } else {
                team = "&f" + clan.getName();
            }
        }

        sm.setLore(lore(
                "&a$" + MONEY.format(bal),
                "&f" + kills + " &7kills &8· &f" + deaths + " &7deaths",
                "&e" + KD.format(kdr) + " &7kdr",
                team
        ));
        skull.setItemMeta(sm);
        return skull;
    }

    private static ItemStack icon(Material mat, String name, String... lines) {
        ItemStack item = new ItemStack(mat, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        meta.setLore(lore(lines));
        item.setItemMeta(meta);
        return item;
    }

    private static List<String> lore(String... lines) {
        List<String> out = new ArrayList<String>();
        if (lines == null) return out;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line == null || line.isEmpty()) {
                out.add("");
            } else {
                out.add(ChatUtil.color(line));
            }
        }
        return out;
    }

    private void fillFrame(Inventory inv) {
        ItemStack filler = pane((short) 7);
        ItemStack edge = pane((short) 15);
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);
        for (int i = 0; i < 9; i++) inv.setItem(i, edge);
        for (int i = inv.getSize() - 9; i < inv.getSize(); i++) inv.setItem(i, edge);
        for (int r = 1; r <= 4; r++) {
            inv.setItem(r * 9, edge);
            inv.setItem(r * 9 + 8, edge);
        }
    }

    private void fillFrameSmall(Inventory inv) {
        ItemStack filler = pane((short) 7);
        ItemStack edge = pane((short) 15);
        for (int i = 0; i < 45; i++) inv.setItem(i, filler);
        for (int i = 0; i < 9; i++) inv.setItem(i, edge);
        for (int i = 36; i < 45; i++) inv.setItem(i, edge);
        for (int r = 1; r <= 3; r++) {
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
}
