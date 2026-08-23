package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.SupplyCacheManager;
import gg.theapex.core.managers.SupplyCacheManager.Profile;
import gg.theapex.core.managers.SupplyCacheManager.SupplyLootEntry;
import gg.theapex.core.managers.SupplyCacheManager.SupplyProfileData;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * APEX-themed admin console for supply caches (Envoy + Supply Signal).
 * Handler-routed via {@link InventoryHolder} subclasses.
 */
public class SupplyCacheAdminGUI implements Listener {

    private static final DecimalFormat DF = new DecimalFormat("0.#");

    public static final String MAIN_TITLE = color("&8\u00BB &6&lSUPPLY ADMIN &8\u00AB");
    public static final String PROFILE_PREFIX = color("&8\u00BB &6&lSUPPLY &8\u00AB &f");
    public static final String ENVOY_SETTINGS_TITLE = color("&8\u00BB &e&lENVOY SETTINGS &8\u00AB");
    public static final String SIGNAL_SETTINGS_TITLE = color("&8\u00BB &c&lSIGNAL SETTINGS &8\u00AB");
    public static final String TIER_LIST_PREFIX = color("&8\u00BB &b&lTIERS &8\u00AB &f");
    public static final String TIER_LOOT_PREFIX = color("&8\u00BB &d&lLOOT &8\u00AB &f");
    public static final String PREVIEW_PREFIX = color("&8\u00BB &a&lPREVIEW &8\u00AB &f");

    private static final int[] CENTER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ApexCore plugin;

    public SupplyCacheAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class MainHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class ProfileHolder implements InventoryHolder {
        private final Profile profile;
        public ProfileHolder(Profile profile) { this.profile = profile; }
        public Profile getProfile() { return profile; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class EnvoySettingsHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class SignalSettingsHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class TierListHolder implements InventoryHolder {
        private final Profile profile;
        public TierListHolder(Profile profile) { this.profile = profile; }
        public Profile getProfile() { return profile; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class TierLootHolder implements InventoryHolder {
        private final Profile profile;
        private final String tier;
        private final Map<Integer, Integer> slotToIndex;
        public TierLootHolder(Profile profile, String tier, Map<Integer, Integer> slotToIndex) {
            this.profile = profile;
            this.tier = tier;
            this.slotToIndex = slotToIndex;
        }
        public Profile getProfile() { return profile; }
        public String getTier() { return tier; }
        public Integer getEntryIndex(int slot) { return slotToIndex.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PreviewHolder implements InventoryHolder {
        private final Profile profile;
        public PreviewHolder(Profile profile) { this.profile = profile; }
        public Profile getProfile() { return profile; }
        @Override public Inventory getInventory() { return null; }
    }

    public static void openMain(Player player) {
        SupplyCacheManager mgr = ApexCore.getInstance().getSupplyCacheManager();
        if (mgr == null) {
            player.sendMessage(color("&cSupply cache manager not loaded."));
            return;
        }

        Inventory inv = Bukkit.createInventory(new MainHolder(), 54, MAIN_TITLE);
        fillFrame(inv);

        SupplyCacheManager.EnvoySettings envoy = mgr.getEnvoySettings();
        inv.setItem(4, simpleItem(Material.BEACON, "&6&lSupply Cache Admin",
                "&7Configure timed Envoy drops",
                "&7and player Supply Signal loot.",
                "",
                "&7Envoy: " + (envoy.isEnabled() ? "&aON" : "&cOFF"),
                "&7Interval: &f" + envoy.getIntervalMinutes() + "m",
                "&7Region: &f" + envoy.getRegion()));

        inv.setItem(20, simpleItem(Material.ENDER_CHEST, "&e&lEnvoy Profile",
                "&7Warzone timed supply drops",
                "",
                "&eClick to manage!"));

        inv.setItem(24, simpleItem(Material.REDSTONE_TORCH_ON, "&c&lSignal Profile",
                "&7Player-placed supply flares",
                "",
                "&eClick to manage!"));

        inv.setItem(48, simpleItem(Material.EMERALD, "&a&lReload Config",
                "&7Re-read supply.yml",
                "",
                "&eClick to reload!"));

        inv.setItem(49, simpleItem(Material.TNT, "&6&lStart Envoy",
                "&7Force-start timed drops",
                "",
                "&eClick to start!"));

        inv.setItem(50, simpleItem(Material.BOOK, "&b&lEnvoy Status",
                "&7Running: &f" + (ApexCore.getInstance().getEnvoyManager() != null
                        && ApexCore.getInstance().getEnvoyManager().isEnvoyActive() ? "&aYES" : "&cNO"),
                "",
                "&7Use /envoy status for details"));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.8f, 1.2f);
    }

    public static void openProfile(Player player, Profile profile) {
        SupplyCacheManager mgr = ApexCore.getInstance().getSupplyCacheManager();
        SupplyProfileData data = mgr.getProfileData(profile);
        String name = profile == Profile.ENVOY ? "Envoy" : "Signal";

        Inventory inv = Bukkit.createInventory(new ProfileHolder(profile), 54, PROFILE_PREFIX + name);
        fillFrame(inv);

        inv.setItem(4, simpleItem(Material.PAPER, "&f&l" + name + " Profile",
                "&7Tier weights total &f1000&7 permille",
                "",
                "&7Edit tiers, settings, preview."));

        inv.setItem(20, simpleItem(Material.CHEST, "&d&lEdit Tier Weights & Loot",
                "&7Six loot tiers with weighted pools",
                "",
                "&eClick to open tier list!"));

        inv.setItem(22, simpleItem(Material.COMPASS, "&b&l" + (profile == Profile.ENVOY ? "Envoy" : "Signal") + " Settings",
                "&7Timings, counts, regions",
                "",
                "&eClick to edit!"));

        inv.setItem(24, simpleItem(Material.MAP, "&a&lPreview Rolls",
                "&7Simulate random cache loot",
                "",
                "&eClick to preview!"));

        inv.setItem(31, simpleItem(Material.GOLD_BLOCK, "&6&lSpawn Test Cache",
                "&7Spawns a punchable chest at your feet",
                "",
                "&eClick to spawn!"));

        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to main menu"));

        if (data != null) {
            int idx = 0;
            for (int i = 0; i < SupplyCacheManager.TIER_NAMES.length && idx < 6; i++) {
                String tier = SupplyCacheManager.TIER_NAMES[i];
                int w = data.getTierWeightPermille(tier);
                inv.setItem(28 + idx, simpleItem(Material.INK_SACK, "&7" + tierDisplay(i),
                        "&7Weight: &f" + w + " &7(" + DF.format(w / 10.0) + "%)",
                        "&7Entries: &f" + data.getTierEntries(tier).size()));
                idx++;
            }
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.5f, 1f);
    }

    public static void openEnvoySettings(Player player) {
        SupplyCacheManager mgr = ApexCore.getInstance().getSupplyCacheManager();
        SupplyCacheManager.EnvoySettings es = mgr.getEnvoySettings();

        Inventory inv = Bukkit.createInventory(new EnvoySettingsHolder(), 54, ENVOY_SETTINGS_TITLE);
        fillFrame(inv);

        inv.setItem(10, toggleItem(es.isEnabled(), "Envoy Enabled"));
        inv.setItem(12, adjustItem(Material.WATCH, "Interval (minutes)", String.valueOf(es.getIntervalMinutes()),
                "&7L/R ±1 &8| &7Shift ±5"));
        inv.setItem(14, adjustItem(Material.CHEST, "Chest count min", String.valueOf(es.getChestCountMin()), null));
        inv.setItem(16, adjustItem(Material.CHEST, "Chest count max", String.valueOf(es.getChestCountMax()), null));
        inv.setItem(20, adjustItem(Material.HOPPER, "Loot rolls min", String.valueOf(es.getLootRollsMin()), null));
        inv.setItem(22, adjustItem(Material.HOPPER, "Loot rolls max", String.valueOf(es.getLootRollsMax()), null));
        inv.setItem(24, adjustItem(Material.WATCH, "Duration (seconds)", String.valueOf(es.getDurationSeconds()), null));
        inv.setItem(30, simpleItem(Material.BANNER, "&e&lSpawn Region",
                "&7Current: &f" + es.getRegion(),
                "",
                "&7Edit via supply.yml for now"));
        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to Envoy profile"));

        player.openInventory(inv);
    }

    public static void openSignalSettings(Player player) {
        SupplyCacheManager mgr = ApexCore.getInstance().getSupplyCacheManager();
        SupplyCacheManager.SignalSettings ss = mgr.getSignalSettings();

        Inventory inv = Bukkit.createInventory(new SignalSettingsHolder(), 54, SIGNAL_SETTINGS_TITLE);
        fillFrame(inv);

        inv.setItem(10, adjustItem(Material.WATCH, "Drop delay (seconds)", String.valueOf(ss.getDropDelaySeconds()), null));
        inv.setItem(12, adjustItem(Material.IRON_FENCE, "Owner lock (seconds)", String.valueOf(ss.getOwnerLockSeconds()), null));
        inv.setItem(14, adjustItem(Material.WATCH, "Despawn (seconds)", String.valueOf(ss.getDespawnSeconds()), null));
        inv.setItem(16, adjustItem(Material.HOPPER, "Rolls min", String.valueOf(ss.getRollsMin()), null));
        inv.setItem(18, adjustItem(Material.HOPPER, "Rolls max", String.valueOf(ss.getRollsMax()), null));
        inv.setItem(22, simpleItem(Material.BARRIER, "&c&lBlocked Regions",
                "&7" + String.join(", ", ss.getBlockedRegions()),
                "",
                "&7Edit via supply.yml"));
        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to Signal profile"));

        player.openInventory(inv);
    }

    public static void openTierList(Player player, Profile profile) {
        SupplyCacheManager mgr = ApexCore.getInstance().getSupplyCacheManager();
        SupplyProfileData data = mgr.getProfileData(profile);
        String name = profile == Profile.ENVOY ? "Envoy" : "Signal";

        Inventory inv = Bukkit.createInventory(new TierListHolder(profile), 54, TIER_LIST_PREFIX + name);
        fillFrame(inv);

        inv.setItem(4, simpleItem(Material.BOOK, "&b&lTier Weights",
                "&7L/R: &f±1 permille (0.1%)",
                "&7Shift L/R: &f±10 permille (1%)",
                "&7Middle-click tier: &fedit loot pool"));

        for (int i = 0; i < SupplyCacheManager.TIER_NAMES.length; i++) {
            String tier = SupplyCacheManager.TIER_NAMES[i];
            int weight = data != null ? data.getTierWeightPermille(tier) : 0;
            int entries = data != null ? data.getTierEntries(tier).size() : 0;
            inv.setItem(CENTER_SLOTS[i], simpleItem(Material.INK_SACK, "&d" + tierDisplay(i),
                    "&7Permille: &f" + weight + " &7(" + DF.format(weight / 10.0) + "%)",
                    "&7Loot entries: &f" + entries,
                    "",
                    "&eMiddle-click &7\u2192 edit loot",
                    "&7L/R: adjust weight"));
        }

        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to profile"));

        player.openInventory(inv);
    }

    public static void openTierLoot(Player player, Profile profile, String tier) {
        SupplyCacheManager mgr = ApexCore.getInstance().getSupplyCacheManager();
        SupplyProfileData data = mgr.getProfileData(profile);
        Map<Integer, Integer> slotMap = new HashMap<>();
        String tierLabel = tierDisplay(tier);

        Inventory inv = Bukkit.createInventory(new TierLootHolder(profile, tier, slotMap), 54,
                TIER_LOOT_PREFIX + tierLabel);
        fillFrame(inv);

        List<SupplyLootEntry> entries = data != null ? data.getTierEntries(tier) : new ArrayList<>();
        for (int i = 0; i < entries.size() && i < CENTER_SLOTS.length; i++) {
            int slot = CENTER_SLOTS[i];
            slotMap.put(slot, i);
            inv.setItem(slot, mgr.buildEntryPreview(entries.get(i)));
        }

        inv.setItem(4, simpleItem(Material.BOOK, "&b&lHow to use",
                "&e\u2022 &7Click inventory item to ADD",
                "&e\u2022 &7L-click: &a+1 weight",
                "&e\u2022 &7R-click: &c-1 weight",
                "&e\u2022 &7Shift L/R: &a±10 weight",
                "&e\u2022 &7Drop (Q): remove entry"));

        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to tier list"));
        inv.setItem(49, simpleItem(Material.PAPER, "&e&lNormalise Weights",
                "&7Scale tier entry weights to 100",
                "",
                "&eClick to normalise!"));

        player.openInventory(inv);
    }

    public static void openPreview(Player player, Profile profile) {
        SupplyCacheManager mgr = ApexCore.getInstance().getSupplyCacheManager();
        String name = profile == Profile.ENVOY ? "Envoy" : "Signal";
        Inventory inv = Bukkit.createInventory(new PreviewHolder(profile), 54, PREVIEW_PREFIX + name);
        fillFrame(inv);

        List<ItemStack> rolls = mgr.previewRolls(profile, new Random(), 21);
        for (int i = 0; i < rolls.size() && i < CENTER_SLOTS.length; i++) {
            inv.setItem(CENTER_SLOTS[i], rolls.get(i));
        }

        inv.setItem(4, simpleItem(Material.EYE_OF_ENDER, "&a&lSimulated Rolls",
                "&7Read-only preview of 21 rolls",
                "",
                "&7Re-open to re-roll"));
        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to profile"));

        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!isSupplyAdminHolder(holder)) return;

        if (holder instanceof TierLootHolder) {
            TierLootHolder h = (TierLootHolder) holder;
            if (event.getClickedInventory() != null && event.getClickedInventory().equals(event.getView().getBottomInventory())) {
                ItemStack clicked = event.getCurrentItem();
                if (clicked != null && clicked.getType() != Material.AIR) {
                    event.setCancelled(true);
                    plugin.getSupplyCacheManager().addTierEntry(h.getProfile(), h.getTier(), clicked.clone());
                    player.sendMessage(color("&aAdded loot entry."));
                    openTierLoot(player, h.getProfile(), h.getTier());
                }
                return;
            }
        }

        event.setCancelled(true);
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(top)) return;

        if (holder instanceof MainHolder) handleMainClick(player, event);
        else if (holder instanceof ProfileHolder) handleProfileClick(player, event, (ProfileHolder) holder);
        else if (holder instanceof EnvoySettingsHolder) handleEnvoySettingsClick(player, event);
        else if (holder instanceof SignalSettingsHolder) handleSignalSettingsClick(player, event);
        else if (holder instanceof TierListHolder) handleTierListClick(player, event, (TierListHolder) holder);
        else if (holder instanceof TierLootHolder) handleTierLootClick(player, event, (TierLootHolder) holder);
        else if (holder instanceof PreviewHolder) handlePreviewClick(player, event, (PreviewHolder) holder);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (holder instanceof MainHolder || holder instanceof ProfileHolder
                || holder instanceof EnvoySettingsHolder || holder instanceof SignalSettingsHolder
                || holder instanceof TierListHolder || holder instanceof TierLootHolder
                || holder instanceof PreviewHolder) {
            event.setCancelled(true);
        }
    }

    private void handleMainClick(Player player, InventoryClickEvent event) {
        int slot = event.getSlot();
        if (slot == 20) openProfile(player, Profile.ENVOY);
        else if (slot == 24) openProfile(player, Profile.SIGNAL);
        else if (slot == 48) {
            plugin.getSupplyCacheManager().reload();
            player.sendMessage(color("&aReloaded supply.yml"));
            openMain(player);
        } else if (slot == 49) {
            if (plugin.getEnvoyManager() != null) {
                String err = plugin.getEnvoyManager().forceStart("admin-gui:" + player.getName());
                if (err != null) player.sendMessage(color("&c" + err));
                else player.sendMessage(color("&aSupply caches started."));
            }
        }
    }

    private void handleProfileClick(Player player, InventoryClickEvent event, ProfileHolder h) {
        int slot = event.getSlot();
        if (slot == 45) { openMain(player); return; }
        if (slot == 20) openTierList(player, h.getProfile());
        else if (slot == 22) {
            if (h.getProfile() == Profile.ENVOY) openEnvoySettings(player);
            else openSignalSettings(player);
        } else if (slot == 24) openPreview(player, h.getProfile());
        else if (slot == 31) {
            plugin.getSupplyCacheManager().spawnTestCache(player, h.getProfile());
        }
    }

    private void handleEnvoySettingsClick(Player player, InventoryClickEvent event) {
        SupplyCacheManager mgr = plugin.getSupplyCacheManager();
        if (event.getSlot() == 45) { openProfile(player, Profile.ENVOY); return; }

        ClickType type = event.getClick();
        int delta = type == ClickType.SHIFT_LEFT ? 5 : type == ClickType.SHIFT_RIGHT ? -5
                : type == ClickType.LEFT ? 1 : type == ClickType.RIGHT ? -1 : 0;

        switch (event.getSlot()) {
            case 10:
                mgr.setEnvoyEnabled(!mgr.getEnvoySettings().isEnabled());
                break;
            case 12:
                mgr.adjustEnvoyInterval(delta);
                break;
            case 14:
                mgr.adjustEnvoyChestCountMin(delta);
                break;
            case 16:
                mgr.adjustEnvoyChestCountMax(delta);
                break;
            case 20:
                mgr.adjustEnvoyLootRollsMin(delta);
                break;
            case 22:
                mgr.adjustEnvoyLootRollsMax(delta);
                break;
            case 24:
                mgr.adjustEnvoyDuration(delta * 30);
                break;
            default:
                return;
        }
        openEnvoySettings(player);
    }

    private void handleSignalSettingsClick(Player player, InventoryClickEvent event) {
        SupplyCacheManager mgr = plugin.getSupplyCacheManager();
        if (event.getSlot() == 45) { openProfile(player, Profile.SIGNAL); return; }

        ClickType type = event.getClick();
        int delta = type == ClickType.SHIFT_LEFT ? 5 : type == ClickType.SHIFT_RIGHT ? -5
                : type == ClickType.LEFT ? 1 : type == ClickType.RIGHT ? -1 : 0;

        switch (event.getSlot()) {
            case 10:
                mgr.adjustSignalDropDelay(delta);
                break;
            case 12:
                mgr.adjustSignalOwnerLock(delta);
                break;
            case 14:
                mgr.adjustSignalDespawn(delta * 10);
                break;
            case 16:
                mgr.adjustSignalRollsMin(delta);
                break;
            case 18:
                mgr.adjustSignalRollsMax(delta);
                break;
            default:
                return;
        }
        openSignalSettings(player);
    }

    private void handleTierListClick(Player player, InventoryClickEvent event, TierListHolder h) {
        if (event.getSlot() == 45) { openProfile(player, h.getProfile()); return; }

        int tierIndex = -1;
        for (int i = 0; i < CENTER_SLOTS.length && i < SupplyCacheManager.TIER_NAMES.length; i++) {
            if (event.getSlot() == CENTER_SLOTS[i]) {
                tierIndex = i;
                break;
            }
        }
        if (tierIndex < 0) return;

        String tier = SupplyCacheManager.TIER_NAMES[tierIndex];
        ClickType type = event.getClick();
        if (type == ClickType.MIDDLE) {
            openTierLoot(player, h.getProfile(), tier);
            return;
        }
        if (type == ClickType.LEFT || type == ClickType.RIGHT
                || type == ClickType.SHIFT_LEFT || type == ClickType.SHIFT_RIGHT) {
            int delta = type == ClickType.SHIFT_LEFT ? 10 : type == ClickType.SHIFT_RIGHT ? -10
                    : type == ClickType.LEFT ? 1 : -1;
            plugin.getSupplyCacheManager().adjustTierWeight(h.getProfile(), tier, delta);
            openTierList(player, h.getProfile());
            return;
        }
        openTierLoot(player, h.getProfile(), tier);
    }

    private void handleTierLootClick(Player player, InventoryClickEvent event, TierLootHolder h) {
        if (event.getSlot() == 45) { openTierList(player, h.getProfile()); return; }
        if (event.getSlot() == 49) {
            plugin.getSupplyCacheManager().normaliseTierEntryWeights(h.getProfile(), h.getTier());
            player.sendMessage(color("&aNormalised entry weights."));
            openTierLoot(player, h.getProfile(), h.getTier());
            return;
        }

        Integer idx = h.getEntryIndex(event.getSlot());
        if (idx == null) return;

        ClickType type = event.getClick();
        if (type == ClickType.DROP || type == ClickType.CONTROL_DROP) {
            plugin.getSupplyCacheManager().removeTierEntry(h.getProfile(), h.getTier(), idx);
            player.sendMessage(color("&cRemoved entry."));
            openTierLoot(player, h.getProfile(), h.getTier());
            return;
        }

        int delta = type == ClickType.SHIFT_LEFT ? 10 : type == ClickType.SHIFT_RIGHT ? -10
                : type == ClickType.LEFT ? 1 : type == ClickType.RIGHT ? -1 : 0;
        if (delta == 0) return;
        plugin.getSupplyCacheManager().adjustEntryWeight(h.getProfile(), h.getTier(), idx, delta);
        openTierLoot(player, h.getProfile(), h.getTier());
    }

    private void handlePreviewClick(Player player, InventoryClickEvent event, PreviewHolder h) {
        if (event.getSlot() == 45) openProfile(player, h.getProfile());
        else openPreview(player, h.getProfile());
    }

    private static String tierDisplay(int index) {
        return index >= 0 && index < SupplyCacheManager.TIER_DISPLAY.length
                ? SupplyCacheManager.TIER_DISPLAY[index] : "?";
    }

    private static String tierDisplay(String tierKey) {
        for (int i = 0; i < SupplyCacheManager.TIER_NAMES.length; i++) {
            if (SupplyCacheManager.TIER_NAMES[i].equals(tierKey)) return tierDisplay(i);
        }
        return tierKey;
    }

    private static void fillFrame(Inventory inv) {
        ItemStack gold = pane((short) 1);
        ItemStack black = pane((short) 15);
        ItemStack gray = pane((short) 7);
        for (int i = 0; i < 9; i++) inv.setItem(i, i % 2 == 0 ? gold : black);
        for (int i = 45; i < 54; i++) inv.setItem(i, i % 2 == 0 ? gold : black);
        for (int row = 1; row <= 4; row++) {
            inv.setItem(row * 9, gray);
            inv.setItem(row * 9 + 8, gray);
        }
        inv.setItem(0, gold);
        inv.setItem(8, gold);
        inv.setItem(45, gold);
        inv.setItem(53, gold);
    }

    private static ItemStack pane(short data) {
        return new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
    }

    private static ItemStack simpleItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        if (lore.length > 0) {
            List<String> lines = new ArrayList<>();
            for (String line : lore) lines.add(color(line));
            meta.setLore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack toggleItem(boolean on, String label) {
        return simpleItem(on ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                (on ? "&a" : "&c") + label,
                "&7Currently: " + (on ? "&aENABLED" : "&cDISABLED"),
                "",
                "&eClick to toggle!");
    }

    private static ItemStack adjustItem(Material mat, String label, String value, String hint) {
        List<String> lore = new ArrayList<>();
        lore.add(color("&7Current: &f" + value));
        lore.add("");
        lore.add(color("&7Left/Right: &f±1"));
        lore.add(color("&7Shift Left/Right: &f±5"));
        if (hint != null) lore.add(color(hint));
        return simpleItem(mat, "&e" + label, lore.toArray(new String[0]));
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static boolean isSupplyAdminHolder(InventoryHolder holder) {
        return holder instanceof MainHolder
                || holder instanceof ProfileHolder
                || holder instanceof EnvoySettingsHolder
                || holder instanceof SignalSettingsHolder
                || holder instanceof TierListHolder
                || holder instanceof TierLootHolder
                || holder instanceof PreviewHolder;
    }
}
