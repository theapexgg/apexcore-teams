package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.managers.EnchantSettings;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.CustomEnchantUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live CE admin console — {@code /ce editor}.
 * Hub (table chance, prices, bias) → tier list → per-enchant detail.
 */
public final class EnchantEditorGUI implements Listener {

    private static final DecimalFormat PCT = new DecimalFormat("0.##");
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0");

    private static final String TITLE_HUB = color("&8» &6&lCE EDITOR &8«");
    private static final String TITLE_LIST_PREFIX = color("&8» &6&lCE LIST &8« &7");
    private static final String TITLE_DETAIL_PREFIX = color("&8» &6&lCE &8« &f");

    private static final int[] LIST_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;
    private final Map<UUID, Map<ApexEnchant, Integer>> bookLevelCycle = new ConcurrentHashMap<UUID, Map<ApexEnchant, Integer>>();

    public EnchantEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ── Holders ──────────────────────────────────────────────────────────────

    public static final class HubHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static final class ListHolder implements InventoryHolder {
        private final int tier;
        private final Map<Integer, ApexEnchant> slotMap;
        public ListHolder(int tier, Map<Integer, ApexEnchant> slotMap) {
            this.tier = tier;
            this.slotMap = slotMap;
        }
        public int getTier() { return tier; }
        public ApexEnchant getEnchant(int slot) { return slotMap.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static final class DetailHolder implements InventoryHolder {
        private final ApexEnchant enchant;
        public DetailHolder(ApexEnchant enchant) { this.enchant = enchant; }
        public ApexEnchant getEnchant() { return enchant; }
        @Override public Inventory getInventory() { return null; }
    }

    // ── Open screens ─────────────────────────────────────────────────────────

    public void openHub(Player player) {
        EnchantSettings s = settings();
        if (s == null) {
            player.sendMessage(ApexTheme.prefix("&cEnchant settings are not loaded."));
            return;
        }
        Inventory inv = Bukkit.createInventory(new HubHolder(), 54, TITLE_HUB);
        fillFrame(inv);

        inv.setItem(10, simple(Material.ENCHANTMENT_TABLE, "&b&lTable CE Chance",
                "&7Chance a vanilla enchant stamps a CE.",
                "&7Full rate starts at displayed cost &f8",
                "&7(1.8 spawn tables cap there).",
                "&f8+: &a" + PCT.format(s.getCeOnVanillaChanceForCost(8) * 100.0D) + "%",
                "&f4–7: &a" + PCT.format(s.getCeOnVanillaChanceForCost(4) * 100.0D) + "%",
                "&f1–3: &a" + PCT.format(s.getCeOnVanillaChanceForCost(1) * 100.0D) + "%",
                "&7Blank gear: &a" + PCT.format(s.getTableStampChance(8, true) * 100.0D) + "% &7@ 8+",
                "",
                "&eL/R &7±1%   &eShift &7±5%"));

        inv.setItem(11, simple(Material.GOLDEN_APPLE, "&a&lBlank Gear Bonus",
                "&7Added when armor/weapon has no CE yet.",
                "&7Does not apply to books.",
                "&fCurrent: &a+" + PCT.format(s.getEmptyGearBonus() * 100.0D) + "%",
                "",
                "&eL/R &7±1%   &eShift &7±5%"));

        inv.setItem(12, simple(Material.EMERALD, "&a&lRarity Bias — Common",
                "&7Table roll bias for Common CEs.",
                "&fCurrent: &a" + s.getRarityBias(1),
                "",
                "&eL/R &7±1   &eShift &7±5"));
        inv.setItem(13, simple(Material.GOLD_INGOT, "&e&lRarity Bias — Rare",
                "&7Table roll bias for Rare CEs.",
                "&fCurrent: &e" + s.getRarityBias(2),
                "",
                "&eL/R &7±1   &eShift &7±5"));
        inv.setItem(14, simple(Material.DIAMOND, "&6&lRarity Bias — Legendary",
                "&7Table roll bias for Legendary CEs.",
                "&fCurrent: &6" + s.getRarityBias(3),
                "",
                "&eL/R &7±1   &eShift &7±5"));

        inv.setItem(16, simple(Material.IRON_SWORD, "&c&lCombat Type Divisor",
                "&7Weapon/Bow CEs / this, only when the",
                "&7pool also has utility CEs (books).",
                "&fCurrent: &c" + s.getCombatTypeDivisor(),
                "",
                "&eL/R &7±1"));

        inv.setItem(19, simple(Material.NETHER_STAR, "&d&lTable Pity",
                "&7Guaranteed CE after this many misses.",
                "&70 = off. Stock is 2 (3rd enchant).",
                "&fCurrent: &d" + (s.getPityMisses() <= 0 ? "off" : s.getPityMisses() + " misses"),
                "",
                "&eL/R &7±1"));

        inv.setItem(28, simple(Material.BOOK, "&a&lEnchanter — Common $",
                "&7Price for Common books.",
                "&fCurrent: &a$" + MONEY.format(s.getEnchanterPrice(1)),
                "",
                "&eL/R &7±100   &eShift &7±500"));
        inv.setItem(29, simple(Material.BOOK, "&e&lEnchanter — Rare $",
                "&7Price for Rare books.",
                "&fCurrent: &e$" + MONEY.format(s.getEnchanterPrice(2)),
                "",
                "&eL/R &7±100   &eShift &7±500"));
        inv.setItem(30, simple(Material.BOOK, "&6&lEnchanter — Legendary $",
                "&7Price for Legendary books.",
                "&fCurrent: &6$" + MONEY.format(s.getEnchanterPrice(3)),
                "",
                "&eL/R &7±100   &eShift &7±500"));

        inv.setItem(32, simple(Material.EXP_BOTTLE, "&b&lBook Level I Weight",
                "&7Relative odds for level I books.",
                "&fCurrent: &b" + s.getBookLevelWeight(1),
                "",
                "&eL/R &7±1   &eShift &7±5"));
        inv.setItem(33, simple(Material.EXP_BOTTLE, "&b&lBook Level II Weight",
                "&7Relative odds for level II books.",
                "&fCurrent: &b" + s.getBookLevelWeight(2),
                "",
                "&eL/R &7±1   &eShift &7±5"));
        inv.setItem(34, simple(Material.EXP_BOTTLE, "&b&lBook Level III Weight",
                "&7Relative odds for level III books.",
                "&fCurrent: &b" + s.getBookLevelWeight(3),
                "",
                "&eL/R &7±1   &eShift &7±5"));

        inv.setItem(40, simple(Material.ENCHANTED_BOOK, "&6&lBrowse Enchants",
                "&7Open Common / Rare / Legendary lists.",
                "&7Edit roll weights, procs, give books.",
                "",
                "&eClick to open"));

        inv.setItem(49, simple(Material.BARRIER, "&cClose", "&7Exit the CE editor."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.6f, 1.2f);
    }

    public void openList(Player player, int tier) {
        EnchantSettings s = settings();
        if (s == null) return;
        if (tier < 1 || tier > 3) tier = 1;

        Map<Integer, ApexEnchant> slotMap = new HashMap<Integer, ApexEnchant>();
        String tierName = tier == 1 ? "Common" : tier == 2 ? "Rare" : "Legendary";
        Inventory inv = Bukkit.createInventory(new ListHolder(tier, slotMap), 54,
                TITLE_LIST_PREFIX + tierName);
        fillFrame(inv);

        int totalTierWeight = 0;
        List<ApexEnchant> inTier = new ArrayList<ApexEnchant>();
        for (ApexEnchant ae : ApexEnchant.values()) {
            if (ae.getRarityTier() != tier) continue;
            if (ae.getWeight() <= 0) continue; // retired — hide from editor list
            inTier.add(ae);
            totalTierWeight += s.getRollWeight(ae);
        }

        int idx = 0;
        for (ApexEnchant ae : inTier) {
            if (idx >= LIST_SLOTS.length) break;
            int slot = LIST_SLOTS[idx++];
            slotMap.put(slot, ae);
            inv.setItem(slot, listIcon(ae, s, totalTierWeight));
        }

        inv.setItem(2, tab(Material.STAINED_GLASS_PANE, 5, "&a&lCOMMON", tier == 1));
        inv.setItem(4, tab(Material.STAINED_GLASS_PANE, 4, "&e&lRARE", tier == 2));
        inv.setItem(6, tab(Material.STAINED_GLASS_PANE, 1, "&6&lLEGENDARY", tier == 3));

        inv.setItem(45, simple(Material.ARROW, "&c« Hub", "&7Back to CE Editor hub."));
        inv.setItem(49, simple(Material.BOOK, "&e&lEnchant List",
                "&7Left &8» &7open detail",
                "&7Right &8» &7give next level",
                "&7Shift+Left &8» &7give max"));

        player.openInventory(inv);
    }

    public void openDetail(Player player, ApexEnchant ae) {
        EnchantSettings s = settings();
        if (s == null || ae == null) return;

        Inventory inv = Bukkit.createInventory(new DetailHolder(ae), 54,
                TITLE_DETAIL_PREFIX + ae.getDisplayName());
        fillFrame(inv);

        String color = ae.getRarity().getColor();
        List<String> infoLore = new ArrayList<String>();
        infoLore.add(ChatColor.GRAY + ae.getRarity().getDisplayName()
                + ChatColor.DARK_GRAY + " · " + ChatColor.GRAY + ae.getTypeDisplayName());
        infoLore.add("");
        infoLore.addAll(CustomEnchantUtil.descriptionBulletLines(ae));
        infoLore.add("");
        infoLore.add(ChatColor.GRAY + "Max level: " + ChatColor.WHITE + ae.getMaxLevel());
        inv.setItem(4, named(Material.ENCHANTED_BOOK, color + ChatColor.BOLD + ae.getDisplayName(), infoLore));

        int weight = s.getRollWeight(ae);
        inv.setItem(20, simple(Material.GOLD_NUGGET, "&e&lRoll Weight",
                "&7Controls how often this CE is picked.",
                "&fCurrent: &e" + weight + (weight <= 0 ? " &c(disabled rolls)" : ""),
                "&7Enum default: &f" + ae.getWeight(),
                "",
                "&eL/R &7±1   &eShift &7±5",
                "&eMiddle &7set to 0 (stop rolls)"));

        inv.setItem(22, simple(Material.BOOK, "&a&lGive Max Level",
                "&7Receive " + color + ae.getDisplayName(ae.getMaxLevel()),
                "",
                "&eLeft &8» &7give yourself",
                "&eShift+Left &8» &7all online admins"));
        inv.setItem(24, simple(Material.ENCHANTED_BOOK, "&b&lCycle Level Give",
                "&7Right-click cycles I → II → III.",
                "",
                "&eClick &8» &7give next level"));

        if (s.hasProcSettings(ae)) {
            EnchantSettings.ProcSettings proc = s.getProc(ae);
            inv.setItem(29, simple(Material.REDSTONE, "&c&lProc Chance Base",
                    "&7Base chance before level scaling.",
                    "&fCurrent: &c" + PCT.format(proc.chanceBase * 100.0D) + "%",
                    "&7At max: &f" + PCT.format(proc.chanceAt(ae.getMaxLevel()) * 100.0D) + "%",
                    "",
                    "&eL/R &7±0.5%   &eShift &7±2%"));
            inv.setItem(31, simple(Material.GLOWSTONE_DUST, "&6&lProc Chance / Level",
                    "&7Added per enchant level.",
                    "&fCurrent: &6+" + PCT.format(proc.chancePerLevel * 100.0D) + "%",
                    "",
                    "&eL/R &7±0.25%   &eShift &7±1%"));
            if (ae != ApexEnchant.MULTI_CATCH) {
                inv.setItem(33, simple(Material.WATCH, "&b&lProc Cooldown",
                        "&7Cooldown after a successful proc.",
                        "&fCurrent: &b" + formatMs(proc.cooldownMs),
                        "",
                        "&eL/R &7±0.5s   &eShift &7±2s"));
            }
        }

        inv.setItem(45, simple(Material.ARROW, "&c« Back",
                "&7Return to " + ae.getRarity().getDisplayName() + " list."));
        inv.setItem(49, simple(Material.BARRIER, "&cClose", "&7Exit the CE editor."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1.4f);
    }

    // ── Events ───────────────────────────────────────────────────────────────

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        bookLevelCycle.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null) return;
        InventoryHolder h = top.getHolder();
        if (h instanceof HubHolder || h instanceof ListHolder || h instanceof DetailHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Inventory top = e.getView().getTopInventory();
        if (top == null) return;
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof HubHolder || holder instanceof ListHolder || holder instanceof DetailHolder)) {
            return;
        }

        e.setCancelled(true);
        if (e.getClickedInventory() == null || !e.getClickedInventory().equals(top)) return;
        if (e.getRawSlot() >= top.getSize()) return;

        Player p = (Player) e.getWhoClicked();
        if (!p.hasPermission("apex.admin")) {
            p.closeInventory();
            return;
        }

        EnchantSettings s = settings();
        if (s == null) return;

        if (holder instanceof HubHolder) {
            handleHub(p, s, e.getRawSlot(), e.getClick());
        } else if (holder instanceof ListHolder) {
            handleList(p, s, (ListHolder) holder, e.getRawSlot(), e.getClick());
        } else if (holder instanceof DetailHolder) {
            handleDetail(p, s, (DetailHolder) holder, e.getRawSlot(), e.getClick());
        }
    }

    private void handleHub(Player p, EnchantSettings s, int slot, ClickType click) {
        boolean shift = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT;
        boolean right = click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT;
        int sign = right ? -1 : 1;

        switch (slot) {
            case 10:
                s.adjustCeOnVanillaChance(sign * (shift ? 0.05D : 0.01D));
                openHub(p);
                ping(p);
                break;
            case 11:
                s.adjustEmptyGearBonus(sign * (shift ? 0.05D : 0.01D));
                openHub(p);
                ping(p);
                break;
            case 12:
                s.adjustRarityBias(1, sign * (shift ? 5 : 1));
                openHub(p);
                ping(p);
                break;
            case 13:
                s.adjustRarityBias(2, sign * (shift ? 5 : 1));
                openHub(p);
                ping(p);
                break;
            case 14:
                s.adjustRarityBias(3, sign * (shift ? 5 : 1));
                openHub(p);
                ping(p);
                break;
            case 16:
                s.adjustCombatTypeDivisor(sign);
                openHub(p);
                ping(p);
                break;
            case 19:
                s.adjustPityMisses(sign);
                openHub(p);
                ping(p);
                break;
            case 28:
                s.adjustEnchanterPrice(1, sign * (shift ? 500 : 100));
                openHub(p);
                ping(p);
                break;
            case 29:
                s.adjustEnchanterPrice(2, sign * (shift ? 500 : 100));
                openHub(p);
                ping(p);
                break;
            case 30:
                s.adjustEnchanterPrice(3, sign * (shift ? 500 : 100));
                openHub(p);
                ping(p);
                break;
            case 32:
                s.adjustBookLevelWeight(1, sign * (shift ? 5 : 1));
                openHub(p);
                ping(p);
                break;
            case 33:
                s.adjustBookLevelWeight(2, sign * (shift ? 5 : 1));
                openHub(p);
                ping(p);
                break;
            case 34:
                s.adjustBookLevelWeight(3, sign * (shift ? 5 : 1));
                openHub(p);
                ping(p);
                break;
            case 40:
                openList(p, 1);
                break;
            case 49:
                p.closeInventory();
                break;
            default:
                break;
        }
    }

    private void handleList(Player p, EnchantSettings s, ListHolder holder, int slot, ClickType click) {
        if (slot == 45) {
            openHub(p);
            return;
        }
        if (slot == 2) { openList(p, 1); return; }
        if (slot == 4) { openList(p, 2); return; }
        if (slot == 6) { openList(p, 3); return; }

        ApexEnchant ae = holder.getEnchant(slot);
        if (ae == null) return;

        if (click == ClickType.LEFT) {
            openDetail(p, ae);
            return;
        }
        if (click == ClickType.SHIFT_LEFT) {
            plugin.getEnchantManager().giveBook(p, ae, ae.getMaxLevel());
            cycle(p).put(ae, ae.getMaxLevel());
            p.sendMessage(ApexTheme.prefix("&aGave " + ae.getRarity().getColor()
                    + ae.getDisplayName(ae.getMaxLevel())));
            ping(p);
            return;
        }
        if (click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT) {
            Map<ApexEnchant, Integer> cycle = cycle(p);
            int last = cycle.getOrDefault(ae, 0);
            int next = (last % ae.getMaxLevel()) + 1;
            plugin.getEnchantManager().giveBook(p, ae, next);
            cycle.put(ae, next);
            p.sendMessage(ApexTheme.prefix("&aGave " + ae.getRarity().getColor()
                    + ae.getDisplayName(next)));
            ping(p);
        }
    }

    private void handleDetail(Player p, EnchantSettings s, DetailHolder holder, int slot, ClickType click) {
        ApexEnchant ae = holder.getEnchant();
        boolean shift = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT;
        boolean right = click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT;
        int sign = right ? -1 : 1;

        if (slot == 45) {
            openList(p, ae.getRarityTier());
            return;
        }
        if (slot == 49) {
            p.closeInventory();
            return;
        }

        if (slot == 20) {
            if (click == ClickType.MIDDLE) {
                s.setRollWeight(ae, 0);
            } else {
                s.adjustRollWeight(ae, sign * (shift ? 5 : 1));
            }
            openDetail(p, ae);
            ping(p);
            return;
        }

        if (slot == 22) {
            if (click == ClickType.SHIFT_LEFT) {
                int count = 0;
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.hasPermission("apex.admin")) {
                        plugin.getEnchantManager().giveBook(online, ae, ae.getMaxLevel());
                        count++;
                    }
                }
                p.sendMessage(ApexTheme.prefix("&aGave " + ae.getDisplayName(ae.getMaxLevel())
                        + " &ato " + count + " admin(s)."));
            } else if (click == ClickType.LEFT) {
                plugin.getEnchantManager().giveBook(p, ae, ae.getMaxLevel());
                cycle(p).put(ae, ae.getMaxLevel());
                p.sendMessage(ApexTheme.prefix("&aGave " + ae.getRarity().getColor()
                        + ae.getDisplayName(ae.getMaxLevel())));
            }
            ping(p);
            return;
        }

        if (slot == 24) {
            Map<ApexEnchant, Integer> cycle = cycle(p);
            int last = cycle.getOrDefault(ae, 0);
            int next = (last % ae.getMaxLevel()) + 1;
            plugin.getEnchantManager().giveBook(p, ae, next);
            cycle.put(ae, next);
            p.sendMessage(ApexTheme.prefix("&aGave " + ae.getRarity().getColor()
                    + ae.getDisplayName(next)));
            ping(p);
            return;
        }

        if (!s.hasProcSettings(ae)) return;

        if (slot == 29) {
            s.adjustProcChanceBase(ae, sign * (shift ? 0.02D : 0.005D));
            openDetail(p, ae);
            ping(p);
            return;
        }
        if (slot == 31) {
            s.adjustProcChancePerLevel(ae, sign * (shift ? 0.01D : 0.0025D));
            openDetail(p, ae);
            ping(p);
            return;
        }
        if (slot == 33 && ae != ApexEnchant.MULTI_CATCH) {
            s.adjustProcCooldownMs(ae, sign * (shift ? 2000L : 500L));
            openDetail(p, ae);
            ping(p);
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private EnchantSettings settings() {
        return plugin.getEnchantSettings();
    }

    private Map<ApexEnchant, Integer> cycle(Player p) {
        Map<ApexEnchant, Integer> map = bookLevelCycle.get(p.getUniqueId());
        if (map == null) {
            map = new HashMap<ApexEnchant, Integer>();
            bookLevelCycle.put(p.getUniqueId(), map);
        }
        return map;
    }

    private static void ping(Player p) {
        p.playSound(p.getLocation(), Sound.CLICK, 0.4f, 1.6f);
    }

    private static String formatMs(long ms) {
        if (ms <= 0L) return "none";
        double sec = ms / 1000.0D;
        if (sec == Math.rint(sec)) return String.format("%.0fs", sec);
        return String.format("%.1fs", sec);
    }

    private ItemStack listIcon(ApexEnchant ae, EnchantSettings s, int tierTotal) {
        int w = s.getRollWeight(ae);
        double pct = tierTotal > 0 ? (w * 100.0D / tierTotal) : 0.0D;
        String color = ae.getRarity().getColor();
        List<String> lore = new ArrayList<String>();
        lore.add("");
        lore.addAll(CustomEnchantUtil.descriptionBulletLines(ae));
        lore.add("");
        lore.add(ChatColor.GRAY + "Roll weight: " + ChatColor.YELLOW + w
                + (w <= 0 ? ChatColor.RED + " (off)" : ChatColor.DARK_GRAY + " (" + PCT.format(pct) + "%)"));
        if (s.hasProcSettings(ae)) {
            EnchantSettings.ProcSettings proc = s.getProc(ae);
            lore.add(ChatColor.GRAY + "Proc @ max: " + ChatColor.RED
                    + PCT.format(proc.chanceAt(ae.getMaxLevel()) * 100.0D) + "%");
        }
        lore.add("");
        lore.add(ChatColor.GREEN + "Left " + ChatColor.GRAY + "» edit");
        lore.add(ChatColor.YELLOW + "Right " + ChatColor.GRAY + "» give level");
        lore.add(ChatColor.AQUA + "Shift+Left " + ChatColor.GRAY + "» give max");
        return named(Material.ENCHANTED_BOOK, color + ChatColor.BOLD + ae.getDisplayName(), lore);
    }

    private static ItemStack tab(Material mat, int data, String name, boolean active) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        List<String> lore = new ArrayList<String>();
        lore.add(active ? ChatColor.GREEN + "▶ Viewing" : ChatColor.GRAY + "Click to browse");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static void fillFrame(Inventory inv) {
        ItemStack pane = glass();
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
    }

    private static ItemStack glass() {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack simple(Material mat, String name, String... loreLines) {
        List<String> lore = new ArrayList<String>();
        if (loreLines != null) {
            for (String line : loreLines) lore.add(color(line));
        }
        return named(mat, color(name), lore);
    }

    private static ItemStack named(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore != null && !lore.isEmpty()) meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
