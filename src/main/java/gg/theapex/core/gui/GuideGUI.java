package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.commands.GuideCommand;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTypography;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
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
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * Interactive server guide — hub plus topic detail pages.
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
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.00");
    private static final DecimalFormat KD = new DecimalFormat("0.00");

    public GuideGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public enum Topic {
        WARZONE("warzone", "&cWarzone", Material.DIAMOND_SWORD, (short) 0,
                new String[] {
                        GuiTypography.section("Fight & earn"),
                        GuiTypography.row("Spawn", "&e/spawn &7— safe area"),
                        GuiTypography.row("Gold", "&aPlayer kills &7pay cash"),
                        GuiTypography.row("Combat tag", "&cNo escape commands while tagged"),
                        "",
                        GuiTypography.section("Gear up"),
                        GuiTypography.row("Shop", "&e/shop"),
                        GuiTypography.row("Auctions", "&e/ah"),
                        GuiTypography.row("Repair", "&e/fix"),
                },
                "/spawn", "/shop"),
        TEAMS("teams", "&eTeams", Material.GOLD_HELMET, (short) 0,
                new String[] {
                        GuiTypography.section("Your roster"),
                        GuiTypography.row("Menu", "&e/team"),
                        GuiTypography.row("Create", "&e/team create <name>"),
                        GuiTypography.row("Vault", "&e/team vault &7— shared storage"),
                        GuiTypography.row("Top", "&e/team top &7— season ladder"),
                        "",
                        GuiTypography.section("Progress"),
                        GuiTypography.row("Tokens", "&6Earn from events &7— spend on upgrades"),
                        GuiTypography.row("Upgrades", "&e/team upgrades"),
                        GuiTypography.row("Challenges", "&e/team challenges"),
                },
                "/team", "/team top"),
        ECONOMY("economy", "&6Economy", Material.GOLD_INGOT, (short) 0,
                new String[] {
                        GuiTypography.section("Spend & trade"),
                        GuiTypography.row("Shop", "&e/shop"),
                        GuiTypography.row("Auctions", "&e/ah &7— list with shift-click"),
                        GuiTypography.row("Trade", "&e/trade <player>"),
                        GuiTypography.row("Pay", "&e/pay <player> <amount>"),
                        "",
                        GuiTypography.section("Side grinds"),
                        GuiTypography.row("Fishing", "&bFish Merchant NPC &7in fishing zone"),
                        GuiTypography.row("MobCoins", "&e/mobshop"),
                        GuiTypography.row("Coinflip", "&e/cf"),
                },
                "/shop", "/ah"),
        EVENTS("events", "&6Events", Material.BEACON, (short) 0,
                new String[] {
                        GuiTypography.section("Warzone schedule"),
                        GuiTypography.row("KoTH / Citadel", "&e/koth"),
                        GuiTypography.row("Hardpoint", "&7rotating cap zones"),
                        GuiTypography.row("Target", "&7marked bounty in warzone"),
                        GuiTypography.row("Bloodbath", "&7top damage wins"),
                        GuiTypography.row("Supply", "&7envoy caches in warzone"),
                        "",
                        GuiTypography.section("More"),
                        GuiTypography.row("Bosses", "&e/boss"),
                        GuiTypography.row("Minigames", "&e/event"),
                        GuiTypography.row("Tournament", "&e/tournament"),
                },
                "/koth", "/boss"),
        PROGRESSION("progression", "&bProgression", Material.ENCHANTMENT_TABLE, (short) 0,
                new String[] {
                        GuiTypography.section("Loadouts"),
                        GuiTypography.row("Kits", "&e/kit &7— iron free kits; diamond on weekly ranks"),
                        GuiTypography.row("Rewards", "&e/rewards &7— daily login track"),
                        GuiTypography.row("Battle pass", "&e/pass"),
                        GuiTypography.row("Quests", "&e/quests"),
                        "",
                        GuiTypography.section("Power"),
                        GuiTypography.row("Enchants", "&e/enchants"),
                        GuiTypography.row("Outposts", "&e/outpost &7— team buffs"),
                        GuiTypography.row("Pets", "&e/pet"),
                        GuiTypography.row("Crates", "&7physical blocks + keys"),
                },
                "/kit", "/rewards"),
        SOCIAL("social", "&dLinks", Material.PAPER, (short) 0,
                new String[] {
                        GuiTypography.section("Community"),
                        GuiTypography.row("Discord", "&9discord.gg/theapex"),
                        GuiTypography.row("Store", "&fstore.theapex.gg"),
                        GuiTypography.row("Vote", "&e/vote"),
                        GuiTypography.row("Rules", "&e/rules"),
                        "",
                        GuiTypography.section("Stats"),
                        GuiTypography.row("Profile", "&e/stats"),
                        GuiTypography.row("Leaderboards", "&e/stats &7menu"),
                        GuiTypography.row("Report", "&e/report"),
                },
                null, null);

        final String id;
        final String titleColor;
        final Material icon;
        final short data;
        final String[] lines;
        final String action1;
        final String action2;

        Topic(String id, String titleColor, Material icon, short data, String[] lines,
              String action1, String action2) {
            this.id = id;
            this.titleColor = titleColor;
            this.icon = icon;
            this.data = data;
            this.lines = lines;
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

    /** Legacy title check for GUIListener. */
    public static boolean isHubTitle(String title) {
        return HUB_TITLE.equals(title) || GuideCommand.GUI_MENU_TITLE.equals(title);
    }

    public boolean isGuideTitle(String title) {
        if (title == null) return false;
        return isHubTitle(title) || title.startsWith(ChatUtil.color("&8Guide &8» &7"));
    }

    public void openHub(Player player) {
        HubHolder holder = new HubHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, HUB_TITLE);
        fillFrame(inv);

        inv.setItem(SLOT_PLAYER, buildPlayerCard(player));

        inv.setItem(SLOT_ONBOARDING, topicHubIcon(
                Material.BOOK_AND_QUILL, "&a&lNew Player Tour",
                "&7Interactive walkthrough",
                "&7for your first session.",
                "",
                GuiTypography.note("Click to start")));

        Topic[] topics = Topic.values();
        for (int i = 0; i < topics.length && i < HUB_TOPIC_SLOTS.length; i++) {
            Topic topic = topics[i];
            inv.setItem(HUB_TOPIC_SLOTS[i], topicHubIcon(topic));
        }

        inv.setItem(31, topicHubIcon(Material.COMPASS, "&f&lQuick Start",
                GuiTypography.row("1", "&7Diamond armor is already on you"),
                GuiTypography.row("2", "Walk ahead from spawn and &cdrop down"),
                GuiTypography.row("3", "&e/shop &7with kill gold"),
                GuiTypography.row("4", "&e/team &7when you are ready"),
                "",
                GuiTypography.note("New? Run &e/guide start&7.")));

        inv.setItem(SLOT_RULES, topicHubIcon(Material.BOOK, "&c&lRules",
                "&7Network policies and team strikes.",
                "",
                GuiTypography.note("Click to open &e/rules")));

        inv.setItem(49, topicHubIcon(Material.NETHER_STAR, "&6&lLinks",
                GuiTypography.row("Discord", "&9discord.gg/theapex"),
                GuiTypography.row("Store", "&fstore.theapex.gg"),
                GuiTypography.row("Site", "&ftheapex.gg")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.15f, 1.35f);
    }

    public void openTopic(Player player, Topic topic) {
        DetailHolder holder = new DetailHolder(topic);
        String plain = capitalize(topic.id);
        Inventory inv = Bukkit.createInventory(holder, 45,
                ChatUtil.color("&8Guide &8» &7" + plain));

        fillFrameSmall(inv);

        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color(GuiTypography.DIV));
        for (String line : topic.lines) {
            if (line == null || line.isEmpty()) {
                lore.add("");
            } else {
                lore.add(ChatUtil.color(line));
            }
        }
        lore.add(ChatUtil.color(GuiTypography.DIV));

        ItemStack book = new ItemStack(topic.icon, 1, topic.data);
        ItemMeta meta = book.getItemMeta();
        meta.setDisplayName(ChatUtil.color(topic.titleColor + "&l " + capitalize(topic.id)));
        meta.setLore(lore);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        book.setItemMeta(meta);
        inv.setItem(13, book);

        if (topic.action1 != null) {
            inv.setItem(SLOT_DETAIL_ACTION, actionButton("Try " + topic.action1, topic.action1));
        }
        if (topic.action2 != null) {
            inv.setItem(SLOT_DETAIL_ACTION_2, actionButton("Try " + topic.action2, topic.action2));
        }

        inv.setItem(SLOT_BACK, button(Material.ARROW, "&eBack", "&7Return to guide hub"));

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
        if (slot == SLOT_DETAIL_ACTION || slot == SLOT_DETAIL_ACTION_2) {
            String cmd = readActionCommand(event.getCurrentItem());
            if (cmd != null && !cmd.isEmpty()) {
                player.closeInventory();
                player.performCommand(cmd.startsWith("/") ? cmd.substring(1) : cmd);
            }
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

        String clanLine = GuiTypography.row("Team", "&7—");
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan != null) {
            String tag = clan.getTag();
            if (tag != null && !tag.isEmpty()) {
                clanLine = GuiTypography.row("Team", "&f[" + tag.toUpperCase() + "] " + clan.getName());
            } else {
                clanLine = GuiTypography.row("Team", "&f" + clan.getName());
            }
        }

        List<String> lore = GuiTypography.frame(
                GuiTypography.row("Balance", "&a$" + MONEY.format(bal)),
                GuiTypography.row("Kills", "&f" + kills),
                GuiTypography.row("Deaths", "&f" + deaths),
                GuiTypography.row("KDR", "&e" + KD.format(kdr)),
                clanLine,
                "",
                GuiTypography.note("Updated each time you open /guide")
        );
        sm.setLore(lore);
        skull.setItemMeta(sm);
        return skull;
    }

    private ItemStack topicHubIcon(Topic topic) {
        return topicHubIcon(topic.icon, topic.titleColor + "&l " + capitalize(topic.id),
                topic.lines.length > 0 ? topic.lines[0] : "",
                topic.lines.length > 2 ? topic.lines[2] : "",
                "",
                GuiTypography.note("Click for details"));
    }

    private ItemStack topicHubIcon(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<String>();
        for (String line : loreLines) {
            if (line == null || line.isEmpty()) {
                lore.add("");
            } else {
                lore.add(ChatUtil.color(line));
            }
        }
        meta.setLore(lore);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack actionButton(String name, String command) {
        ItemStack item = button(Material.HOPPER, name, "&7Click to run");
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta.getLore();
        if (lore == null) lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&0action:" + command));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String readActionCommand(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasLore()) return null;
        for (String line : item.getItemMeta().getLore()) {
            if (line != null && line.contains("action:")) {
                int idx = line.lastIndexOf("action:");
                return line.substring(idx + "action:".length()).trim();
            }
        }
        return null;
    }

    private static ItemStack button(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lines = new ArrayList<String>();
        for (String s : lore) {
            lines.add(ChatUtil.color(s));
        }
        meta.setLore(lines);
        it.setItemMeta(meta);
        return it;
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

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
