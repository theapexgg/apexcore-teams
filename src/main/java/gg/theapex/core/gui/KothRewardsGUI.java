package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.managers.KothRewards;
import gg.theapex.core.managers.KothRewards.Tier;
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
 * Admin GUI for KoTH and Citadel #1/#2/#3 rewards.
 */
public class KothRewardsGUI implements Listener {

    public static final String HUB_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lKoTH &8» &6Rewards");
    public static final String EDIT_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lKoTH &8» &6Edit Payouts");

    private static final int HUB_SIZE = 45;
    private static final int EDIT_SIZE = 54;

    private static final int HUB_SNOW = 10;
    private static final int HUB_END = 12;
    private static final int HUB_DINOSAUR = 14;
    private static final int HUB_MESA = 16;
    private static final int HUB_CITADEL = 22;
    private static final int HUB_CLASH = 24;
    private static final int HUB_BACK = 40;

    private static final int[] TIER_SLOTS = {10, 13, 16};
    private static final int MONEY_MINUS_BIG = 19;
    private static final int MONEY_MINUS = 20;
    private static final int MONEY_DISPLAY = 21;
    private static final int MONEY_PLUS = 22;
    private static final int MONEY_PLUS_BIG = 23;
    private static final int MIN_KEYS_MINUS = 28;
    private static final int MIN_KEYS_DISPLAY = 29;
    private static final int MIN_KEYS_PLUS = 30;
    private static final int MAX_KEYS_MINUS = 32;
    private static final int MAX_KEYS_DISPLAY = 33;
    private static final int MAX_KEYS_PLUS = 34;
    private static final int CLAN_MINUS = 37;
    private static final int CLAN_DISPLAY = 38;
    private static final int CLAN_PLUS = 39;
    private static final int KEY_TYPE = 41;
    private static final int EDIT_BACK = 45;
    private static final int EDIT_SAVE = 49;

    private static final String[] RANK_NAMES = {"#1", "#2", "#3"};
    private static final Material[] RANK_MATS = {Material.GOLD_BLOCK, Material.IRON_BLOCK, Material.COAL_BLOCK};

    private final ApexCore plugin;
    private final Map<UUID, EditSession> sessions = new HashMap<>();
    private final Map<UUID, Boolean> returnToSetup = new HashMap<>();

    public KothRewardsGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openHub(Player player) {
        openHub(player, false);
    }

    public void openHub(Player player, boolean returnToSetupOnBack) {
        sessions.remove(player.getUniqueId());
        returnToSetup.put(player.getUniqueId(), returnToSetupOnBack);

        KothManager km = plugin.getKothManager();
        Inventory inv = Bukkit.createInventory(null, HUB_SIZE, HUB_TITLE);
        fillGlass(inv, HUB_SIZE);

        inv.setItem(HUB_SNOW, icon(Material.BEACON, "&e&lSnow KoTH Rewards",
                "&7Overworld hill payouts",
                "",
                "&8#1 &7" + km.getSnowRewards().getFirst().formatShort(),
                "&8#2 &7" + km.getSnowRewards().getSecond().formatShort(),
                "&8#3 &7" + km.getSnowRewards().getThird().formatShort(),
                "",
                "&aClick to edit"));
        inv.setItem(HUB_END, icon(Material.ENDER_STONE, "&b&lEnd KoTH Rewards",
                "&7The End hill payouts",
                "",
                "&8#1 &7" + km.getEndRewards().getFirst().formatShort(),
                "&8#2 &7" + km.getEndRewards().getSecond().formatShort(),
                "&8#3 &7" + km.getEndRewards().getThird().formatShort(),
                "",
                "&bClick to edit"));
        inv.setItem(HUB_CITADEL, icon(Material.GOLD_BLOCK, "&6&lCitadel Rewards",
                "&7Weekend Citadel hold payouts",
                "",
                "&8#1 &7" + km.getCitadelRewards().getFirst().formatShort(),
                "&8#2 &7" + km.getCitadelRewards().getSecond().formatShort(),
                "&8#3 &7" + km.getCitadelRewards().getThird().formatShort(),
                "",
                "&6Click to edit"));
        inv.setItem(HUB_CLASH, icon(Material.DIAMOND_SWORD, "&d&lClash Rewards",
                "&7Short warzone hill payouts",
                "",
                "&8#1 &7" + km.getClashRewards().getFirst().formatShort(),
                "&8#2 &7" + km.getClashRewards().getSecond().formatShort(),
                "&8#3 &7" + km.getClashRewards().getThird().formatShort(),
                "",
                "&dClick to edit"));
        inv.setItem(HUB_DINOSAUR, icon(Material.MONSTER_EGG, "&2&lDinosaur KoTH Rewards",
                "&7Dinosaur hill payouts",
                "",
                "&8#1 &7" + km.getDinosaurRewards().getFirst().formatShort(),
                "&8#2 &7" + km.getDinosaurRewards().getSecond().formatShort(),
                "&8#3 &7" + km.getDinosaurRewards().getThird().formatShort(),
                "",
                "&2Click to edit"));
        inv.setItem(HUB_MESA, icon(Material.RED_SANDSTONE, "&c&lMesa KoTH Rewards",
                "&7Mesa hill payouts",
                "",
                "&8#1 &7" + km.getMesaRewards().getFirst().formatShort(),
                "&8#2 &7" + km.getMesaRewards().getSecond().formatShort(),
                "&8#3 &7" + km.getMesaRewards().getThird().formatShort(),
                "",
                "&cClick to edit"));
        inv.setItem(HUB_BACK, icon(Material.ARROW, "&7&lBack",
                returnToSetupOnBack ? "&7Return to &f/koth setup" : "&7Close"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.1f);
    }

    public void openEditor(Player player, KothRewards.Mode mode) {
        EditSession session = new EditSession();
        session.mode = mode;
        session.draft = plugin.getKothManager().getRewards(mode).copy();
        session.selectedRank = 0;
        sessions.put(player.getUniqueId(), session);
        renderEditor(player, session);
    }

    private void renderEditor(Player player, EditSession session) {
        Tier tier = session.draft.tier(session.selectedRank);
        Inventory inv = Bukkit.createInventory(null, EDIT_SIZE, EDIT_TITLE);
        fillGlass(inv, EDIT_SIZE);

        for (int i = 0; i < TIER_SLOTS.length; i++) {
            boolean selected = session.selectedRank == i;
            ItemStack stack = icon(RANK_MATS[i],
                    (selected ? "&a&l" : "&7&l") + RANK_NAMES[i] + " &8— &f" + session.draft.tier(i).formatShort(),
                    selected ? "&aEditing this tier" : "&7Click to select");
            if (selected) {
                ItemMeta meta = stack.getItemMeta();
                meta.addEnchant(Enchantment.DURABILITY, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                stack.setItemMeta(meta);
            }
            inv.setItem(TIER_SLOTS[i], stack);
        }

        inv.setItem(MONEY_MINUS_BIG, icon(Material.REDSTONE_BLOCK, "&c&l-$1,000"));
        inv.setItem(MONEY_MINUS, icon(Material.GOLD_NUGGET, "&6&l-$100"));
        inv.setItem(MONEY_DISPLAY, icon(Material.GOLD_BLOCK, "&e&l$" + formatMoney(tier.getMoney()),
                "&7Team bank / solo balance"));
        inv.setItem(MONEY_PLUS, icon(Material.GOLD_INGOT, "&a&l+$100"));
        inv.setItem(MONEY_PLUS_BIG, icon(Material.EMERALD_BLOCK, "&a&l+$1,000"));

        inv.setItem(MIN_KEYS_MINUS, icon(new ItemStack(Material.WOOL, 1, (short) 14), "&cMin keys -1"));
        inv.setItem(MIN_KEYS_DISPLAY, icon(Material.TRIPWIRE_HOOK, "&eMin keys: &f" + tier.getMinKeys()));
        inv.setItem(MIN_KEYS_PLUS, icon(new ItemStack(Material.WOOL, 1, (short) 5), "&aMin keys +1"));
        inv.setItem(MAX_KEYS_MINUS, icon(new ItemStack(Material.WOOL, 1, (short) 14), "&cMax keys -1"));
        inv.setItem(MAX_KEYS_DISPLAY, icon(Material.TRIPWIRE_HOOK, "&eMax keys: &f" + tier.getMaxKeys(),
                "&7Random between min–max when different"));
        inv.setItem(MAX_KEYS_PLUS, icon(new ItemStack(Material.WOOL, 1, (short) 5), "&aMax keys +1"));

        inv.setItem(CLAN_MINUS, icon(Material.REDSTONE, "&c&l-500 Pts"));
        inv.setItem(CLAN_DISPLAY, icon(Material.NETHER_STAR, "&6&l" + (int) tier.getClanPoints() + " Team Pts"));
        inv.setItem(CLAN_PLUS, icon(Material.EMERALD, "&a&l+500 Pts"));

        inv.setItem(KEY_TYPE, icon(Material.ENDER_CHEST, "&b&lKey type: &f" + tier.getKeyType(),
                "&7Click to cycle crate key id",
                "&8(koth, conquest, event, basic, rare)"));

        String modeLabel;
        if (session.mode == KothRewards.Mode.CITADEL) {
            modeLabel = "Citadel";
        } else if (session.mode == KothRewards.Mode.CLASH) {
            modeLabel = "Clash";
        } else if (session.mode == KothRewards.Mode.END) {
            modeLabel = "End KoTH";
        } else if (session.mode == KothRewards.Mode.DINOSAUR) {
            modeLabel = "Dinosaur KoTH";
        } else if (session.mode == KothRewards.Mode.MESA) {
            modeLabel = "Mesa KoTH";
        } else {
            modeLabel = "Snow KoTH";
        }
        inv.setItem(4, icon(Material.PAPER, "&6&lEditing &f" + modeLabel,
                "&7Tier &f" + RANK_NAMES[session.selectedRank]));

        inv.setItem(EDIT_BACK, icon(Material.ARROW, "&7&lBack", "&7Discard changes"));
        inv.setItem(EDIT_SAVE, icon(Material.EMERALD_BLOCK, "&a&lSave all tiers",
                "&7Write to &fconfig.yml"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.35f, 1.25f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        String title = e.getView().getTitle();
        if (!HUB_TITLE.equals(title) && !EDIT_TITLE.equals(title)) return;
        e.setCancelled(true);
        if (e.getRawSlot() >= e.getView().getTopInventory().getSize()) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.koth.admin")) {
            player.closeInventory();
            return;
        }

        if (HUB_TITLE.equals(title)) {
            handleHubClick(player, e.getRawSlot());
        } else {
            handleEditClick(player, e.getRawSlot());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        sessions.remove(id);
        returnToSetup.remove(id);
    }

    private void handleHubClick(Player player, int slot) {
        if (slot == HUB_BACK) {
            boolean toSetup = Boolean.TRUE.equals(returnToSetup.remove(player.getUniqueId()));
            player.closeInventory();
            if (toSetup) plugin.getKothSetupGUI().open(player);
            return;
        }
        if (slot == HUB_SNOW) {
            openEditor(player, KothRewards.Mode.SNOW);
            return;
        }
        if (slot == HUB_END) {
            openEditor(player, KothRewards.Mode.END);
            return;
        }
        if (slot == HUB_DINOSAUR) {
            openEditor(player, KothRewards.Mode.DINOSAUR);
            return;
        }
        if (slot == HUB_MESA) {
            openEditor(player, KothRewards.Mode.MESA);
            return;
        }
        if (slot == HUB_CITADEL) {
            openEditor(player, KothRewards.Mode.CITADEL);
            return;
        }
        if (slot == HUB_CLASH) {
            openEditor(player, KothRewards.Mode.CLASH);
        }
    }

    private void handleEditClick(Player player, int slot) {
        EditSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }

        if (slot == EDIT_BACK) {
            sessions.remove(player.getUniqueId());
            openHub(player, Boolean.TRUE.equals(returnToSetup.get(player.getUniqueId())));
            return;
        }
        if (slot == EDIT_SAVE) {
            plugin.getKothManager().saveRewards(session.mode, session.draft);
            String savedLabel;
            if (session.mode == KothRewards.Mode.CITADEL) {
                savedLabel = "Citadel";
            } else if (session.mode == KothRewards.Mode.CLASH) {
                savedLabel = "Clash";
            } else if (session.mode == KothRewards.Mode.END) {
                savedLabel = "End KoTH";
            } else if (session.mode == KothRewards.Mode.DINOSAUR) {
                savedLabel = "Dinosaur KoTH";
            } else if (session.mode == KothRewards.Mode.MESA) {
                savedLabel = "Mesa KoTH";
            } else {
                savedLabel = "Snow KoTH";
            }
            player.sendMessage(ChatColor.GREEN + "Saved " + savedLabel + " reward tiers to config.");
            sessions.remove(player.getUniqueId());
            openHub(player, Boolean.TRUE.equals(returnToSetup.get(player.getUniqueId())));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.5f, 1.4f);
            return;
        }

        for (int i = 0; i < TIER_SLOTS.length; i++) {
            if (TIER_SLOTS[i] == slot) {
                session.selectedRank = i;
                renderEditor(player, session);
                return;
            }
        }

        Tier tier = session.draft.tier(session.selectedRank);
        if (slot == MONEY_MINUS_BIG) tier.adjustMoney(-1000);
        else if (slot == MONEY_MINUS) tier.adjustMoney(-100);
        else if (slot == MONEY_PLUS) tier.adjustMoney(100);
        else if (slot == MONEY_PLUS_BIG) tier.adjustMoney(1000);
        else if (slot == MIN_KEYS_MINUS) tier.adjustMinKeys(-1);
        else if (slot == MIN_KEYS_PLUS) tier.adjustMinKeys(1);
        else if (slot == MAX_KEYS_MINUS) tier.adjustMaxKeys(-1);
        else if (slot == MAX_KEYS_PLUS) tier.adjustMaxKeys(1);
        else if (slot == CLAN_MINUS) tier.adjustClanPoints(-500);
        else if (slot == CLAN_PLUS) tier.adjustClanPoints(500);
        else if (slot == KEY_TYPE) tier.cycleKeyType();
        else return;

        renderEditor(player, session);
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
        List<String> lines = new ArrayList<>();
        for (String line : lore) {
            lines.add(ChatColor.translateAlternateColorCodes('&', line));
        }
        meta.setLore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack icon(Material mat, String name) {
        return icon(mat, name, new String[0]);
    }

    private void fillGlass(Inventory inv, int size) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        for (int i = 0; i < size; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, glass);
        }
    }

    private static final class EditSession {
        KothRewards.Mode mode;
        KothRewards.Set draft;
        int selectedRank;
    }
}
