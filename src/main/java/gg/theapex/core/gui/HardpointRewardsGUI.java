package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.HardpointManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Admin GUI for Hardpoint #1 / #2 / #3 / MVP payouts.
 */
public class HardpointRewardsGUI implements Listener {

    public static final String TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lHP &8» &6Payouts");

    private static final int SIZE = 54;

    private static final String[] TIERS = {"first", "second", "third", "mvp"};
    private static final String[] TIER_LABELS = {"#1", "#2", "#3", "MVP"};
    private static final Material[] TIER_MATS = {
            Material.GOLD_BLOCK, Material.IRON_BLOCK, Material.COAL_BLOCK, Material.DIAMOND
    };

    private static final int[] TIER_SLOTS = {10, 12, 14, 16};

    private static final int MONEY_MINUS_BIG = 19;
    private static final int MONEY_MINUS = 20;
    private static final int MONEY_DISPLAY = 21;
    private static final int MONEY_PLUS = 22;
    private static final int MONEY_PLUS_BIG = 23;

    private static final int KEY_MINUS = 28;
    private static final int KEY_DISPLAY = 29;
    private static final int KEY_PLUS = 30;
    private static final int KEY_TYPE = 32;

    private static final int CLAN_MINUS = 37;
    private static final int CLAN_DISPLAY = 38;
    private static final int CLAN_PLUS = 39;
    private static final int TOKEN_MINUS = 41;
    private static final int TOKEN_DISPLAY = 42;
    private static final int TOKEN_PLUS = 43;

    private static final int EDIT_BACK = 45;
    private static final int EDIT_SAVE = 49;

    private static final String[] KEY_CYCLE = {"event", "kill", "vote", "koth", "apex", "parkour"};

    private final ApexCore plugin;
    private final Map<UUID, EditSession> sessions = new HashMap<UUID, EditSession>();

    public HardpointRewardsGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        open(player, false);
    }

    public void open(Player player, boolean returnToEditor) {
        EditSession session = new EditSession();
        session.returnToEditor = returnToEditor;
        session.selected = 0;
        HardpointManager hm = plugin.getHardpointManager();
        for (int i = 0; i < TIERS.length; i++) {
            session.drafts[i] = TierDraft.load(hm, TIERS[i]);
        }
        sessions.put(player.getUniqueId(), session);
        render(player, session);
    }

    private void render(Player player, EditSession session) {
        TierDraft tier = session.drafts[session.selected];
        Inventory inv = Bukkit.createInventory(null, SIZE, TITLE);
        fillGlass(inv);

        for (int i = 0; i < TIER_SLOTS.length; i++) {
            boolean selected = session.selected == i;
            ItemStack stack = icon(TIER_MATS[i],
                    (selected ? "&a&l" : "&7&l") + TIER_LABELS[i] + " &8— &f" + session.drafts[i].formatShort(),
                    selected ? "&aEditing this tier" : "&7Click to select");
            if (selected) {
                ItemMeta meta = stack.getItemMeta();
                meta.addEnchant(Enchantment.DURABILITY, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                stack.setItemMeta(meta);
            }
            inv.setItem(TIER_SLOTS[i], stack);
        }

        inv.setItem(4, icon(Material.PAPER, "&6&lEditing &f" + TIER_LABELS[session.selected],
                "&7Hardpoint " + (session.selected == 3 ? "MVP (personal)" : "team placement")));

        inv.setItem(MONEY_MINUS_BIG, icon(Material.REDSTONE_BLOCK, "&c&l-$1,000"));
        inv.setItem(MONEY_MINUS, icon(Material.GOLD_NUGGET, "&6&l-$100"));
        inv.setItem(MONEY_DISPLAY, icon(Material.GOLD_BLOCK, "&e&l$" + formatMoney(tier.money),
                "&7Split across online team members"));
        inv.setItem(MONEY_PLUS, icon(Material.GOLD_INGOT, "&a&l+$100"));
        inv.setItem(MONEY_PLUS_BIG, icon(Material.EMERALD_BLOCK, "&a&l+$1,000"));

        inv.setItem(KEY_MINUS, icon(new ItemStack(Material.WOOL, 1, (short) 14), "&cKeys -1"));
        inv.setItem(KEY_DISPLAY, icon(Material.TRIPWIRE_HOOK, "&eKeys: &f" + tier.keyCount));
        inv.setItem(KEY_PLUS, icon(new ItemStack(Material.WOOL, 1, (short) 5), "&aKeys +1"));
        inv.setItem(KEY_TYPE, icon(Material.ENDER_CHEST, "&b&lKey type: &f" + tier.key,
                "&7Click to cycle crate key id"));

        inv.setItem(CLAN_MINUS, icon(Material.REDSTONE, "&c&l-25 Pts"));
        inv.setItem(CLAN_DISPLAY, icon(Material.NETHER_STAR, "&6&l" + tier.clanPoints + " Team Pts"));
        inv.setItem(CLAN_PLUS, icon(Material.EMERALD, "&a&l+25 Pts"));

        inv.setItem(TOKEN_MINUS, icon(new ItemStack(Material.INK_SACK, 1, (short) 1), "&cMobCoins -5"));
        inv.setItem(TOKEN_DISPLAY, icon(Material.GOLD_NUGGET, "&6&l" + tier.tokens + " MobCoins",
                "&7hardpoint.rewards.*.tokens"));
        inv.setItem(TOKEN_PLUS, icon(new ItemStack(Material.INK_SACK, 1, (short) 10), "&aMobCoins +5"));

        inv.setItem(EDIT_BACK, icon(Material.ARROW, "&7&lBack", "&7Discard changes"));
        inv.setItem(EDIT_SAVE, icon(Material.EMERALD_BLOCK, "&a&lSave all tiers",
                "&7Write to &fconfig.yml"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.35f, 1.25f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!TITLE.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        if (e.getRawSlot() >= e.getView().getTopInventory().getSize()) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.admin")) {
            player.closeInventory();
            return;
        }

        EditSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        if (slot == EDIT_BACK) {
            boolean toEditor = session.returnToEditor;
            sessions.remove(player.getUniqueId());
            if (toEditor) {
                plugin.getHardpointEditorGUI().open(player);
            } else {
                player.closeInventory();
            }
            return;
        }
        if (slot == EDIT_SAVE) {
            HardpointManager hm = plugin.getHardpointManager();
            for (int i = 0; i < TIERS.length; i++) {
                TierDraft d = session.drafts[i];
                hm.saveReward(TIERS[i], d.money, d.clanPoints, d.key, d.keyCount, d.tokens);
            }
            player.sendMessage(ChatColor.GREEN + "Saved Hardpoint reward tiers to config.");
            boolean toEditor = session.returnToEditor;
            sessions.remove(player.getUniqueId());
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.4f);
            if (toEditor) {
                plugin.getHardpointEditorGUI().open(player);
            } else {
                player.closeInventory();
            }
            return;
        }

        for (int i = 0; i < TIER_SLOTS.length; i++) {
            if (TIER_SLOTS[i] == slot) {
                session.selected = i;
                render(player, session);
                return;
            }
        }

        TierDraft tier = session.drafts[session.selected];
        if (slot == MONEY_MINUS_BIG) tier.money = Math.max(0, tier.money - 1000);
        else if (slot == MONEY_MINUS) tier.money = Math.max(0, tier.money - 100);
        else if (slot == MONEY_PLUS) tier.money += 100;
        else if (slot == MONEY_PLUS_BIG) tier.money += 1000;
        else if (slot == KEY_MINUS) tier.keyCount = Math.max(0, tier.keyCount - 1);
        else if (slot == KEY_PLUS) tier.keyCount++;
        else if (slot == KEY_TYPE) tier.cycleKey();
        else if (slot == CLAN_MINUS) tier.clanPoints = Math.max(0, tier.clanPoints - 25);
        else if (slot == CLAN_PLUS) tier.clanPoints += 25;
        else if (slot == TOKEN_MINUS) tier.tokens = Math.max(0, tier.tokens - 5);
        else if (slot == TOKEN_PLUS) tier.tokens += 5;
        else return;

        render(player, session);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        sessions.remove(e.getPlayer().getUniqueId());
    }

    private static String formatMoney(double amount) {
        return String.format(Locale.US, "%,.0f", amount);
    }

    private ItemStack icon(Material mat, String name, String... lore) {
        return icon(new ItemStack(mat, 1), name, lore);
    }

    private ItemStack icon(ItemStack stack, String name, String... lore) {
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lines = new ArrayList<String>();
        for (String line : lore) {
            lines.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        meta.setLore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    private void fillGlass(Inventory inv) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        for (int i = 0; i < SIZE; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, glass);
        }
    }

    private static final class EditSession {
        private final TierDraft[] drafts = new TierDraft[TIERS.length];
        private int selected;
        private boolean returnToEditor;
    }

    private static final class TierDraft {
        private double money;
        private int clanPoints;
        private String key;
        private int keyCount;
        private int tokens;

        private static TierDraft load(HardpointManager hm, String tier) {
            TierDraft d = new TierDraft();
            d.money = hm.getPlugin().getConfig().getDouble("hardpoint.rewards." + tier + ".money", 0);
            d.clanPoints = hm.getPlugin().getConfig().getInt("hardpoint.rewards." + tier + ".clan-points", 0);
            d.key = hm.getPlugin().getConfig().getString("hardpoint.rewards." + tier + ".key", "event");
            if (d.key == null || d.key.trim().isEmpty()) d.key = "event";
            d.keyCount = hm.getPlugin().getConfig().getInt("hardpoint.rewards." + tier + ".key-count", 0);
            d.tokens = hm.getPlugin().getConfig().getInt("hardpoint.rewards." + tier + ".tokens", 0);
            return d;
        }

        private void cycleKey() {
            int idx = 0;
            for (int i = 0; i < KEY_CYCLE.length; i++) {
                if (KEY_CYCLE[i].equalsIgnoreCase(key)) {
                    idx = (i + 1) % KEY_CYCLE.length;
                    break;
                }
            }
            key = KEY_CYCLE[idx];
        }

        private String formatShort() {
            return "$" + formatMoney(money)
                    + "  " + clanPoints + " pts"
                    + "  " + keyCount + "x " + key;
        }
    }
}
