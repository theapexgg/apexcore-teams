package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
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
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * /help, /guide, /wiki, /info — network-style guide (InvadedLands / Snapcraft inspired layout).
 */
public class GuideCommand implements CommandExecutor, Listener {

    /** Must match {@link gg.theapex.core.listeners.GUIListener} protection entry. */
    public static final String GUI_MENU_TITLE = ChatUtil.color("&8▎ &6&lTHE APEX &8▎ &7Guide");
    private static final int SLOT_RANKS = 39;
    private static final int SLOT_RULES = 41;

    private final ApexCore plugin;
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.00");
    private static final DecimalFormat KD = new DecimalFormat("0.00");

    public static final class GuideMenuHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public GuideCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        openGuideMenu((Player) sender);
        return true;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof GuideMenuHolder
                || GUI_MENU_TITLE.equals(e.getView().getTitle()))) {
            return;
        }
        e.setCancelled(true);
        Player player = (Player) e.getWhoClicked();
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);
        if (e.getSlot() == SLOT_RANKS) {
            player.closeInventory();
            player.performCommand("ranks");
            return;
        }
        if (e.getSlot() == SLOT_RULES && plugin.getRulesGUI() != null) {
            plugin.getRulesGUI().openHub(player);
        }
    }

    private void openGuideMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new GuideMenuHolder(), 54, GUI_MENU_TITLE);
        fillFrame(inv);

        inv.setItem(4, icon(Material.NETHER_STAR, "&6&lTHE APEX",
                "&7Competitive KitPvP network.",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Use this menu as a quick reference.",
                "&7Aliases: &f/help &7· &f/guide &7· &f/wiki"));

        inv.setItem(13, buildPlayerCard(p));

        inv.setItem(19, icon(Material.COMPASS, "&a&lSTART HERE",
                "&7New to the server? Do this first:",
                "",
                "&8┃ &f1. &7Grab a kit: &e/kit",
                "&8┃ &f2. &7Use &e/spawn &7then fight in the &cwarzone &7for gold",
                "&8┃ &f3. &7Gear up: &e/shop &7· &e/ah &7· &e/fix",
                "&8┃ &f4. &7Team up: &e/team &7(create / vault / top)",
                "&8┃ &f5. &7Rewards: &e/rewards &7· &e/pass &7· &e/vote",
                "",
                "&8▸ &7Staff / appeals: &9/discord"));

        inv.setItem(20, icon(Material.GOLD_INGOT, "&6&lEconomy",
                "&7Gold from kills, events, fishing & more.",
                "",
                "&8┃ &e/shop &7— server shop",
                "&8┃ &e/ah &7— player auctions",
                "&8┃ &e/baltop &7— richest players"));

        inv.setItem(21, icon(Material.EMERALD, "&a&lMarket",
                "&7Buy gear and sell loot.",
                "",
                "&8┃ &fShift-click &7listings in &e/ah",
                "&8┃ &7Fish rare drops → sell or use"));

        inv.setItem(22, icon(Material.FISHING_ROD, "&b&lFishing",
                "&7Cast in any water except spawn.",
                "&8┃ &7Sell fish: &bFish Merchant NPC &8(&7only at NPC&8)",
                "&8┃ &e/fc &7— fishing contest (scheduled)",
                "&8┃ &7Keys, books & gear can drop from catches"));

        inv.setItem(23, icon(Material.BANNER, (short) 1, "&e&lTeams",
                "&7Build your team — roster, vault, season ladder.",
                "",
                "&8┃ &e/team &7— main menu",
                "&8┃ &e/team top &7— season standings"));

        inv.setItem(24, icon(Material.SKULL_ITEM, (short) 3, "&c&lCombat & Bounties",
                "&7Bounties, heads, duels & teams.",
                "",
                "&8┃ &e/bounty &7— open menu (or &e/bounty <player> <amt>&7)",
                "&8┃ &7Minimum bounty: &c$500",
                "&8┃ &e/duel &7· &e/ct &7(combat tag)",
                "&8┃ &7Head drops from kills — sell where configured"));

        inv.setItem(25, icon(Material.BEACON, "&3&lOutposts",
                "&7Capture plates in the warzone.",
                "&8┃ &7Buffs for your team when held",
                "&8┃ &7Held sites drop after &f1 hour"));

        inv.setItem(28, icon(Material.CHEST, "&6&lSupply Caches",
                "&7Timed caches drop in the warzone envoy region.",
                "&8┃ &7Punch to claim — or use a &6Supply Signal &7flare",
                "&8┃ &7Fight supplies, keys, and mid-tier gear"));

        inv.setItem(29, icon(Material.GOLD_SWORD, "&e&lKoTH & Minigames",
                "&7Scheduled PvP events & server games.",
                "",
                "&8┃ &e/koth &7— King of the Hill",
                "&8┃ &e/event &7— mini games (staff / auto)",
                "&8┃ &e/tournament"));

        inv.setItem(30, icon(Material.PAPER, "&c&lBounties",
                "&8┃ &e/bounty &7— open GUI &8(&7no args&8)",
                "&8┃ &e/bounty <player> <amount> &7— set ($500+)",
                "&8┃ &e/bounties &7— alias / same family"));

        inv.setItem(31, icon(Material.ENDER_CHEST, "&5&lStorage & Trade",
                "&8┃ &e/pv &7— personal vaults",
                "&8┃ &e/ec &7— ender chest",
                "&8┃ &e/trade <player> &7— safe trade window"));

        inv.setItem(32, icon(Material.DOUBLE_PLANT, "&d&lCoinflip / RPS",
                "&8┃ &e/cf &7· &e/coinflip &7— heads/tails & item CF",
                "&8┃ &e/rps &7— rock paper scissors wagers"));

        inv.setItem(33, icon(Material.TRIPWIRE_HOOK, "&6&lCrates & Keys",
                "&7Open crate blocks with a matching key.",
                "&8┃ &e/keys &7— your crate key balances",
                "&8┃ &c/crate &7is &4admin &7— players do not use it to open"));

        inv.setItem(34, icon(Material.GOLD_NUGGET, "&e&lMobCoins",
                "&7Earn from grinding / PvE routes on the network.",
                "&8┃ &e/mobcoins &7· &e/mc &7— balance & info",
                "&8┃ &e/mobshop &7— spend MobCoins"));

        inv.setItem(42, icon(Material.BOOK_AND_QUILL, "&f&lStats & Enchants",
                "&8┃ &e/stats &7— your stats & leaderboards",
                "&8┃ &e/enchants &7— browse custom enchants (roll them by enchanting!)",
                "&8┃ &e/ce recycle &7— dump leftover books for XP levels",
                "&8┃ &e/shop &7— last-resort CE books if you need one now"));

        inv.setItem(37, icon(Material.RED_ROSE, "&d&lGifts & Grind",
                "&8┃ &e/gift <player> &7— place items, send bundle",
                "&8┃ &e/gifts &7— claim inbox",
                "&8┃ &6Star Merchant NPC &7— sell grind nether stars"));

        inv.setItem(38, icon(Material.WATCH, "&7&lOther",
                "&8┃ &e/quests &7— dailies & team missions",
                "&8┃ &e/lottery &7· &e/nightvision",
                "&8┃ &e/vote &7· &e/namemc &7(reward) · &e/outpost"));

        inv.setItem(SLOT_RANKS, icon(Material.GOLD_CHESTPLATE, "&6&lRanks & Perks",
                "&7Commands and features for each rank.",
                "",
                "&8┃ &7Your rank is highlighted.",
                "&8┃ &e/ranks &7· &e/perks",
                "",
                "&8▸ &7Click to open"));

        inv.setItem(SLOT_RULES, icon(Material.BOOK, "&c&lNetwork Rules",
                "&7Server policies & punishments.",
                "",
                "&8┃ &7Combat, exploits, chat, teams…",
                "&8┃ &7Team strike system explained",
                "",
                "&8▸ &7Click to open &e/rules"));

        inv.setItem(40, icon(Material.BOOK, "&6&lLinks",
                "&9Discord &8┃ &fdiscord.gg/theapex",
                "&6Store &8┃ &f/store &7· &fstore.theapex.gg",
                "&aSite &8┃ &ftheapex.gg"));

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.15f, 1.4f);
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

        String clanLine = "&8┃ &7Team: &7—";
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan != null) {
            String tag = clan.getTag();
            if (tag != null && !tag.isEmpty()) {
                clanLine = "&8┃ &7Team: &f[" + tag.toUpperCase() + "] &7" + clan.getName();
            } else {
                clanLine = "&8┃ &7Team: &f" + clan.getName();
            }
        }

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatUtil.color("&8┃ &7Balance: &a$" + MONEY.format(bal)));
        lore.add(ChatUtil.color("&8┃ &7Kills: &f" + kills + " &8┃ &7Deaths: &f" + deaths));
        lore.add(ChatUtil.color("&8┃ &7KDR: &e" + KD.format(kdr)));
        lore.add(ChatUtil.color(clanLine));
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatUtil.color("&7This card updates each time you open /help."));
        sm.setLore(lore);
        skull.setItemMeta(sm);
        return skull;
    }

    private void fillFrame(Inventory inv) {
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
        return icon(mat, (short) 0, name, lore);
    }

    private static ItemStack icon(Material mat, short data, String name, String... lore) {
        ItemStack it = new ItemStack(mat, 1, data);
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
}
