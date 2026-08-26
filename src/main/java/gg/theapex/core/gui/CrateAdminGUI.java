package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateCosmeticType;
import gg.theapex.core.crates.CrateReward;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * APEX-themed admin console for crates.
 *
 * Navigation is handler-routed via {@link InventoryHolder} subclasses — never
 * by title matching — so admins can rename crates without breaking the flow.
 *
 * Screens
 *  - {@link MainHolder}      main paginated crate list + global actions
 *  - {@link CrateHolder}     settings for one crate
 *  - {@link RewardsHolder}   per-reward editor with fine-grained controls
 *  - {@link LocationsHolder} list of physical crate locations
 */
public class CrateAdminGUI implements Listener {

    private static final DecimalFormat df = new DecimalFormat("0.##");

    // Legacy constants some external code still references — retained as
    // harmless display strings.
    public static final String MAIN_TITLE      = color("&8\u00BB &6&lCRATE ADMIN &8\u00AB");
    public static final String SETTINGS_PREFIX = color("&8\u00BB &6&lCRATE &8\u00AB &f");
    public static final String EDIT_PREFIX     = color("&8\u00BB &c&lREWARDS &8\u00AB &f");
    public static final String LOCS_PREFIX     = color("&8\u00BB &b&lLOCATIONS &8\u00AB &f");

    private final ApexCore plugin;

    public CrateAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ── Inventory holders ────────────────────────────────────────────────────

    public static class MainHolder implements InventoryHolder {
        private final int page;
        private final Map<Integer, String> slotToCrate;
        public MainHolder(int page, Map<Integer, String> map) { this.page = page; this.slotToCrate = map; }
        public int getPage() { return page; }
        public String getCrateId(int slot) { return slotToCrate.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static class CrateHolder implements InventoryHolder {
        private final String crateId;
        public CrateHolder(String crateId) { this.crateId = crateId; }
        public String getCrateId() { return crateId; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class RewardsHolder implements InventoryHolder {
        private final String crateId;
        private final int page;
        private final Map<Integer, Integer> slotToReward;
        public RewardsHolder(String crateId, int page, Map<Integer, Integer> map) { this.crateId = crateId; this.page = page; this.slotToReward = map; }
        public String getCrateId() { return crateId; }
        public int getPage() { return page; }
        public Integer getRewardIndex(int slot) { return slotToReward.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static class LocationsHolder implements InventoryHolder {
        private final String crateId;
        private final Map<Integer, Location> slotToLoc;
        public LocationsHolder(String crateId, Map<Integer, Location> map) { this.crateId = crateId; this.slotToLoc = map; }
        public String getCrateId() { return crateId; }
        public Location getLocation(int slot) { return slotToLoc.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    // ── Screen rendering ─────────────────────────────────────────────────────

    private static final int[] CENTER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    /** Reward editor loot grid — no glass; bottom row stays chrome. */
    private static final int[] REWARD_EDITOR_SLOTS = lootSlots(45);

    private static int[] lootSlots(int count) {
        int[] slots = new int[count];
        for (int i = 0; i < count; i++) {
            slots[i] = i;
        }
        return slots;
    }

    public static void openMainMenu(Player player) {
        openMainMenu(player, 1);
    }

    public static void openMainMenu(Player player, int page) {
        List<Crate> crates = new ArrayList<Crate>(ApexCore.getInstance().getCrateManager().getCrates());
        int perPage = CENTER_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(crates.size() / (double) perPage));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;
        int start = (page - 1) * perPage;
        int end   = Math.min(start + perPage, crates.size());

        Map<Integer, String> slotMap = new HashMap<Integer, String>();
        Inventory inv = Bukkit.createInventory(new MainHolder(page, slotMap), 54,
                MAIN_TITLE + color(" &7p") + page);

        fillFrame(inv);

        for (int i = start; i < end; i++) {
            Crate crate = crates.get(i);
            int slot = CENTER_SLOTS[i - start];
            slotMap.put(slot, crate.getId());
            inv.setItem(slot, buildCrateListIcon(crate));
        }

        // Global actions
        if (page > 1) {
            inv.setItem(48, simpleItem(Material.ARROW, "&e\u00AB Previous", "&7Page " + (page - 1)));
        }
        inv.setItem(49, buildInfoBook("APEX CRATE ADMIN",
                "&7Total crates: &f" + crates.size(),
                "&7Page: &f" + page + "/" + totalPages,
                "",
                "&6Left-click &7a crate to manage it.",
                "&6Shift-left-click &7to give 64 keys."));
        if (page < totalPages) {
            inv.setItem(50, simpleItem(Material.ARROW, "&e\u00BB Next", "&7Page " + (page + 1)));
        }

        // Reload all crates
        inv.setItem(45, simpleItem(Material.REDSTONE, "&c&lReload Crates",
                "&7Re-reads crates.yml and respawns holograms."));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    public static void openCrateSettings(Player player, Crate crate) {
        Inventory inv = Bukkit.createInventory(new CrateHolder(crate.getId()), 54,
                SETTINGS_PREFIX + ChatColor.stripColor(color(crate.getDisplayName())));
        fillFrame(inv);

        // Kit-card overview (top-center)
        ItemStack icon = new ItemStack(Material.CHEST);
        ItemMeta meta = icon.getItemMeta();
        meta.setDisplayName(color(crate.getDisplayName()));
        List<String> lore = new ArrayList<String>();
        lore.add("");
        lore.add(color("&7ID: &f" + crate.getId()));
        lore.add(color("&7Rewards: &f" + crate.getRewards().size()));
        lore.add(color("&7Cosmetic: &f" + crate.getCosmeticType().getName()));
        lore.add(color("&7Hologram: " + (crate.isHologramEnabled() ? "&aENABLED" : "&cDISABLED")));
        lore.add(color("&7Locations: &f" + countLocations(crate.getId())));
        lore.add("");
        lore.add(color("&7Glass color: &f" + crate.getGlassColor()));
        double totalChance = 0;
        for (CrateReward r : crate.getRewards()) if (r.getChance() > 0) totalChance += r.getChance();
        lore.add(color("&7Total chance: " + (totalChance > 95 && totalChance < 105 ? "&a" : "&e") + df.format(totalChance) + "%"));
        meta.setLore(lore);
        icon.setItemMeta(meta);
        inv.setItem(4, icon);

        // Actions grid
        inv.setItem(20, simpleItem(Material.DIAMOND, "&b&lEdit Rewards",
                "&7Rewards on this crate: &f" + crate.getRewards().size(),
                "",
                "&eClick to edit rewards!"));

        inv.setItem(22, simpleItem(Material.NAME_TAG, "&6&lToggle Hologram",
                "&7Status: " + (crate.isHologramEnabled() ? "&aENABLED" : "&cDISABLED"),
                "",
                "&eClick to toggle!"));

        inv.setItem(24, simpleItem(Material.FIREWORK, "&d&lCycle Cosmetic",
                "&7Current: &f" + crate.getCosmeticType().getName(),
                "",
                "&eClick to cycle!"));

        inv.setItem(29, simpleItem(Material.TRIPWIRE_HOOK, "&e&lGive Keys",
                "&7Click: &f1 key",
                "&7Shift-click: &f64 keys",
                "",
                "&eClick to claim!"));

        inv.setItem(31, simpleItem(Material.EYE_OF_ENDER, "&a&lPreview Crate",
                "&7See rewards exactly as a player would.",
                "",
                "&eClick to preview!"));

        inv.setItem(33, simpleItem(Material.COMPASS, "&b&lManage Locations",
                "&7Crate blocks placed in the world: &f" + countLocations(crate.getId()),
                "",
                "&eClick to view/remove!",
                "&eShift-click &7to add your &e" + "target block."));

        inv.setItem(35, simpleItem(Material.STAINED_GLASS_PANE, "&3&lPreview Glass",
                "&7Current data: &f" + crate.getGlassColor(),
                "",
                "&eLeft-click &7→ next color",
                "&eRight-click &7→ previous color"));

        // Footer
        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to crate list"));
        inv.setItem(49, simpleItem(Material.REDSTONE, "&c&lReload this crate",
                "&7Forces a config re-read."));

        player.openInventory(inv);
    }

    public static void openRewardEditor(Player player, Crate crate) {
        openRewardEditor(player, crate, 1);
    }

    public static void openRewardEditor(Player player, Crate crate, int page) {
        if (crate == null) return;
        Map<Integer, Integer> slotMap = new HashMap<Integer, Integer>();
        List<CrateReward> rewards = crate.getRewards();
        int totalPages = Math.max(1, (int) Math.ceil(rewards.size() / (double) REWARD_EDITOR_SLOTS.length));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        Inventory inv = Bukkit.createInventory(new RewardsHolder(crate.getId(), page, slotMap), 54,
                EDIT_PREFIX + ChatColor.stripColor(color(crate.getDisplayName())) + color(" &7p") + page);

        int start = (page - 1) * REWARD_EDITOR_SLOTS.length;
        int end = Math.min(start + REWARD_EDITOR_SLOTS.length, rewards.size());
        for (int i = start; i < end; i++) {
            int slot = REWARD_EDITOR_SLOTS[i - start];
            slotMap.put(slot, i);
            inv.setItem(slot, buildRewardIcon(crate, rewards.get(i)));
        }

        // Help / instruction panel — bottom row so it does not steal a loot cell
        inv.setItem(46, simpleItem(Material.BOOK, "&b&lReward Editor",
                "",
                "&e• &7Left-click &fa reward: &a+0.1",
                "&e• &7Shift+Left &f: &a+1",
                "&e• &7Double-click &f: &a+5",
                "&e• &7Right-click &f: &c-0.1",
                "&e• &7Shift+Right &f: &c-1",
                "&e• &7Middle-click &f: toggle broadcast",
                "&e• &7Number key &f1-9: set value",
                "&e• &7Q &f: remove",
                "&e• &7Ctrl+Q &f: duplicate",
                "",
                "&7Click any item in your inventory",
                "&7to add it as a new reward."));

        inv.setItem(45, simpleItem(Material.ARROW, "&c« Back", "&7Return to crate settings"));
        if (page > 1) {
            inv.setItem(48, simpleItem(Material.ARROW, "&e« Previous", "&7Page " + (page - 1) + "/" + totalPages));
        }
        inv.setItem(49, simpleItem(Material.PAPER, "&e&lAuto-normalise",
                "&7Rewards: &f" + rewards.size(),
                "&7Page: &f" + page + "/" + totalPages,
                "",
                "&7Scale all roll values to total &a100",
                "&eClick to normalise!"));
        if (page < totalPages) {
            inv.setItem(50, simpleItem(Material.ARROW, "&eNext »", "&7Page " + (page + 1) + "/" + totalPages));
        }

        player.openInventory(inv);
    }

    public static void openLocationsMenu(Player player, Crate crate) {
        Map<Integer, Location> slotMap = new HashMap<Integer, Location>();
        Inventory inv = Bukkit.createInventory(new LocationsHolder(crate.getId(), slotMap), 54,
                LOCS_PREFIX + ChatColor.stripColor(color(crate.getDisplayName())));
        fillFrame(inv);

        int idx = 0;
        for (Map.Entry<Location, String> entry : ApexCore.getInstance().getCrateManager().getCrateLocations().entrySet()) {
            if (!entry.getValue().equals(crate.getId())) continue;
            if (idx >= CENTER_SLOTS.length) break;
            int slot = CENTER_SLOTS[idx++];
            slotMap.put(slot, entry.getKey());

            Location l = entry.getKey();
            List<String> lore = Arrays.asList(
                    color("&7World: &f" + (l.getWorld() != null ? l.getWorld().getName() : "?")),
                    color("&7X: &f" + l.getBlockX()),
                    color("&7Y: &f" + l.getBlockY()),
                    color("&7Z: &f" + l.getBlockZ()),
                    "",
                    color("&eClick &7\u2192 teleport"),
                    color("&eShift-click &7\u2192 remove"));
            inv.setItem(slot, simpleItem(Material.BEACON, "&b&lLocation #" + idx, lore.toArray(new String[0])));
        }

        inv.setItem(4, simpleItem(Material.ENDER_PEARL, "&a&lAdd Location",
                "&7Stand on a block & shift-click",
                "&7to register that block as a crate.",
                "",
                "&eShift-click to add your feet!"));

        inv.setItem(45, simpleItem(Material.ARROW, "&c\u00AB Back", "&7Return to crate settings"));

        player.openInventory(inv);
    }

    // ── Click router ─────────────────────────────────────────────────────────

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;

        Inventory top = event.getView().getTopInventory();
        if (top == null) return;
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof MainHolder || holder instanceof CrateHolder
                || holder instanceof RewardsHolder || holder instanceof LocationsHolder)) return;

        Player player = (Player) event.getWhoClicked();
        boolean inTop = event.getClickedInventory() != null && event.getClickedInventory().equals(top);

        // Only the rewards screen allows clicking the bottom inventory (to add items).
        if (!inTop) {
            if (holder instanceof RewardsHolder) {
                event.setCancelled(true);
                ItemStack clicked = event.getCurrentItem();
                if (clicked == null || clicked.getType() == Material.AIR) return;
                String crateId = ((RewardsHolder) holder).getCrateId();
                plugin.getCrateManager().addCrateReward(crateId, clicked);
                player.sendMessage(color("&aAdded reward to &f" + crateId));
                player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1f, 1.8f);
                openRewardEditor(player, plugin.getCrateManager().getCrate(crateId));
            } else {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);

        if (holder instanceof MainHolder)      handleMainClick(player, event, (MainHolder) holder);
        else if (holder instanceof CrateHolder) handleCrateClick(player, event, (CrateHolder) holder);
        else if (holder instanceof RewardsHolder) handleRewardClick(player, event, (RewardsHolder) holder);
        else if (holder instanceof LocationsHolder) handleLocationsClick(player, event, (LocationsHolder) holder);
    }

    private void handleMainClick(Player player, InventoryClickEvent event, MainHolder h) {
        int slot = event.getSlot();
        if (slot == 48 && h.getPage() > 1) { openMainMenu(player, h.getPage() - 1); return; }
        if (slot == 50) { openMainMenu(player, h.getPage() + 1); return; }
        if (slot == 45) {
            // Reload
            try {
                java.lang.reflect.Method m = plugin.getCrateManager().getClass().getDeclaredMethod("reload");
                m.setAccessible(true);
                m.invoke(plugin.getCrateManager());
            } catch (Throwable t) {
                // Fallback — re-run the two publicly-reachable pieces.
                plugin.getCrateManager().loadCosmetics();
                plugin.getCrateManager().loadCrates();
            }
            player.sendMessage(color("&aReloaded crates.yml"));
            player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.6f, 1.2f);
            openMainMenu(player, h.getPage());
            return;
        }

        String id = h.getCrateId(slot);
        if (id == null) return;
        Crate crate = plugin.getCrateManager().getCrate(id);
        if (crate == null) return;

        if (event.getClick() == ClickType.SHIFT_LEFT) {
            plugin.getCrateManager().giveKey(player, id, 64);
            return;
        }
        openCrateSettings(player, crate);
    }

    private void handleCrateClick(Player player, InventoryClickEvent event, CrateHolder h) {
        String crateId = h.getCrateId();
        Crate crate = plugin.getCrateManager().getCrate(crateId);
        if (crate == null) { player.closeInventory(); return; }

        int slot = event.getSlot();

        if (slot == 45) { openMainMenu(player); return; }
        if (slot == 49) {
            plugin.getCrateManager().loadCrates();
            player.sendMessage(color("&aReloaded &f" + crateId));
            openCrateSettings(player, plugin.getCrateManager().getCrate(crateId));
            return;
        }

        switch (slot) {
            case 20:
                openRewardEditor(player, crate); return;
            case 22:
                plugin.getCrateManager().toggleHologram(crateId);
                openCrateSettings(player, plugin.getCrateManager().getCrate(crateId));
                return;
            case 24:
                plugin.getCrateManager().cycleCosmetic(crateId);
                openCrateSettings(player, plugin.getCrateManager().getCrate(crateId));
                return;
            case 29:
                int amount = event.getClick() == ClickType.SHIFT_LEFT || event.getClick() == ClickType.SHIFT_RIGHT ? 64 : 1;
                plugin.getCrateManager().giveKey(player, crateId, amount);
                return;
            case 31:
                player.closeInventory();
                plugin.getCrateManager().preview(player, crate);
                return;
            case 33:
                if (event.getClick() == ClickType.SHIFT_LEFT || event.getClick() == ClickType.SHIFT_RIGHT) {
                    Location feet = player.getLocation().getBlock().getLocation();
                    plugin.getCrateManager().addLocation(feet, crateId);
                    player.sendMessage(color("&aAdded crate location at your feet."));
                    openLocationsMenu(player, crate);
                } else {
                    openLocationsMenu(player, crate);
                }
                return;
            case 35:
                plugin.getCrateManager().cyclePreviewGlass(crateId, event.getClick() == ClickType.RIGHT ? -1 : 1);
                openCrateSettings(player, plugin.getCrateManager().getCrate(crateId));
                return;
            default:
                break;
        }
    }

    private void handleRewardClick(Player player, InventoryClickEvent event, RewardsHolder h) {
        String crateId = h.getCrateId();
        Crate crate = plugin.getCrateManager().getCrate(crateId);
        if (crate == null) { player.closeInventory(); return; }

        int slot = event.getSlot();

        if (slot == 45) { openCrateSettings(player, crate); return; }
        if (slot == 46) return;
        if (slot == 48 && h.getPage() > 1) { openRewardEditor(player, crate, h.getPage() - 1); return; }
        if (slot == 50) { openRewardEditor(player, crate, h.getPage() + 1); return; }
        if (slot == 49) {
            normaliseChances(crateId);
            player.sendMessage(color("&aNormalised reward roll values to 100."));
            openRewardEditor(player, plugin.getCrateManager().getCrate(crateId), h.getPage());
            return;
        }

        Integer rewardIdx = h.getRewardIndex(slot);
        if (rewardIdx == null) return;

        ClickType type = event.getClick();
        if (type == ClickType.CONTROL_DROP) {
            plugin.getCrateManager().duplicateCrateReward(crateId, rewardIdx);
            player.sendMessage(color("&aDuplicated reward #" + (rewardIdx + 1)));
            openRewardEditor(player, plugin.getCrateManager().getCrate(crateId), h.getPage());
            return;
        }
        if (type == ClickType.DROP) {
            plugin.getCrateManager().removeCrateReward(crateId, rewardIdx);
            player.sendMessage(color("&cRemoved reward #" + (rewardIdx + 1)));
            openRewardEditor(player, plugin.getCrateManager().getCrate(crateId), h.getPage());
            return;
        }
        if (type == ClickType.MIDDLE) {
            toggleBroadcast(crateId, rewardIdx);
            openRewardEditor(player, plugin.getCrateManager().getCrate(crateId), h.getPage());
            return;
        }
        if (type == ClickType.NUMBER_KEY) {
            plugin.getCrateManager().setRewardChance(crateId, rewardIdx, event.getHotbarButton() + 1.0);
        } else if (type == ClickType.DOUBLE_CLICK) {
            // Cycles the map-wide drop cap presets (0/1/3/5/10/25/50).
            plugin.getCrateManager().cycleRewardMaxDrops(crateId, rewardIdx);
            Crate updated = plugin.getCrateManager().getCrate(crateId);
            if (updated != null && rewardIdx < updated.getRewards().size()) {
                int cap = updated.getRewards().get(rewardIdx).getMaxGlobalDrops();
                player.sendMessage(color("&7Map-wide drop cap: "
                        + (cap > 0 ? "&e" + cap : "&aUnlimited")));
            }
        } else if (type == ClickType.SHIFT_LEFT) {
            plugin.getCrateManager().updateRewardChance(crateId, rewardIdx, 1.0);
        } else if (type == ClickType.SHIFT_RIGHT) {
            plugin.getCrateManager().updateRewardChance(crateId, rewardIdx, -1.0);
        } else if (type == ClickType.LEFT) {
            plugin.getCrateManager().updateRewardChance(crateId, rewardIdx, 0.1);
        } else if (type == ClickType.RIGHT) {
            plugin.getCrateManager().updateRewardChance(crateId, rewardIdx, -0.1);
        }
        openRewardEditor(player, plugin.getCrateManager().getCrate(crateId), h.getPage());
    }

    private void handleLocationsClick(Player player, InventoryClickEvent event, LocationsHolder h) {
        String crateId = h.getCrateId();
        Crate crate = plugin.getCrateManager().getCrate(crateId);
        if (crate == null) { player.closeInventory(); return; }
        int slot = event.getSlot();

        if (slot == 45) { openCrateSettings(player, crate); return; }
        if (slot == 4) {
            if (event.getClick() == ClickType.SHIFT_LEFT || event.getClick() == ClickType.SHIFT_RIGHT) {
                Location feet = player.getLocation().getBlock().getLocation();
                plugin.getCrateManager().addLocation(feet, crateId);
                player.sendMessage(color("&aAdded crate location at your feet."));
                openLocationsMenu(player, crate);
            }
            return;
        }

        Location loc = h.getLocation(slot);
        if (loc == null) return;

        if (event.getClick() == ClickType.SHIFT_LEFT || event.getClick() == ClickType.SHIFT_RIGHT) {
            plugin.getCrateManager().removeLocation(loc);
            player.sendMessage(color("&cRemoved crate location."));
            openLocationsMenu(player, crate);
        } else {
            player.closeInventory();
            player.teleport(loc.clone().add(0.5, 1.0, 0.5));
            player.sendMessage(color("&aTeleported to crate location."));
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static ItemStack buildCrateListIcon(Crate crate) {
        List<String> lore = new ArrayList<String>();
        lore.add("");
        lore.add(color("&7ID: &f" + crate.getId()));
        lore.add(color("&7Rewards: &f" + crate.getRewards().size()));
        lore.add(color("&7Cosmetic: &f" + crate.getCosmeticType().getName()));
        lore.add(color("&7Hologram: " + (crate.isHologramEnabled() ? "&aENABLED" : "&cDISABLED")));
        lore.add("");
        lore.add(color("&6Left-click &7\u2192 manage"));
        lore.add(color("&6Shift-left &7\u2192 give 64 keys"));
        return simpleItem(Material.CHEST, crate.getDisplayName(), lore.toArray(new String[0]));
    }

    private static ItemStack buildRewardIcon(Crate crate, CrateReward reward) {
        ItemStack icon = CratePreviewGUI.createSmartRewardDisplay(reward).clone();
        ItemMeta meta = icon.getItemMeta();
        if (meta == null) return icon;
        List<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        lore.add("");
        lore.add(color("&8&m----------------------"));
        lore.add(color("&6&lEDITOR"));
        lore.add(color("&7Roll value: &e" + df.format(reward.getChance())));
        lore.add(color("&7Broadcast: " + (reward.isBroadcast() ? "&aON" : "&cOFF")));
        if (reward.getCommands() != null && !reward.getCommands().isEmpty()) {
            lore.add(color("&7Commands: &f" + reward.getCommands().size()));
        }
        if (reward.getItems() != null && !reward.getItems().isEmpty()) {
            lore.add(color("&7Item grants: &f" + reward.getItems().size()
                    + (reward.getAmount() > 1 ? " &8(x" + reward.getAmount() + ")" : "")));
        }
        if (reward.getMaxGlobalDrops() > 0) {
            int dropped = ApexCore.getInstance().getCrateManager().getRewardDropCount(crate, reward);
            lore.add(color("&7Map cap: &e" + dropped + "&7/&e" + reward.getMaxGlobalDrops()
                    + (dropped >= reward.getMaxGlobalDrops() ? " &c(capped)" : "")));
        } else {
            lore.add(color("&7Map cap: &aUnlimited"));
        }
        lore.add("");
        lore.add(color("&eLeft &7+0.1  &eShift+Left &7+1"));
        lore.add(color("&cRight &7-0.1  &cShift+Right &7-1"));
        lore.add(color("&b1-9 &7set value  &dMiddle &7broadcast"));
        lore.add(color("&6Double-click &7map drop cap"));
        lore.add(color("&cQ &7remove  &aCtrl+Q &7duplicate"));
        lore.add(color("&8YAML: name / lore / commands / giveitem"));
        meta.setLore(lore);
        icon.setItemMeta(meta);
        return icon;
    }

    private static ItemStack simpleItem(Material mat, String displayName, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(displayName));
        if (lore != null && lore.length > 0) {
            List<String> translated = new ArrayList<String>();
            for (String l : lore) translated.add(color(l));
            meta.setLore(translated);
        }
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack buildInfoBook(String title, String... lines) {
        return simpleItem(Material.BOOK, "&6&l" + title, lines);
    }

    private static void fillFrame(Inventory inv) {
        ItemStack gold  = glassPane((short) 1);   // orange (gold-ish)
        ItemStack black = glassPane((short) 15);
        ItemStack gray  = glassPane((short) 7);
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            boolean top = i < 9;
            boolean bot = i >= size - 9;
            boolean side = i % 9 == 0 || i % 9 == 8;
            boolean corner = i == 0 || i == 8 || i == size - 9 || i == size - 1;
            if (corner) inv.setItem(i, gold);
            else if (top || bot) inv.setItem(i, black);
            else if (side) inv.setItem(i, gray);
        }
    }

    private static ItemStack glassPane(short data) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = it.getItemMeta();
        if (m != null) { m.setDisplayName(" "); it.setItemMeta(m); }
        return it;
    }

    private static int countLocations(String crateId) {
        int n = 0;
        for (String id : ApexCore.getInstance().getCrateManager().getCrateLocations().values()) {
            if (id.equals(crateId)) n++;
        }
        return n;
    }

    private void toggleBroadcast(String crateId, int idx) {
        java.util.List<java.util.Map<?, ?>> list = ApexCore.getInstance().getCrateManager()
                .getClass() == null ? Collections.<java.util.Map<?, ?>>emptyList() : null;
        // Load config directly through manager's public API (we added saveConfig; rewards live under crates.<id>.rewards)
        org.bukkit.configuration.file.FileConfiguration cfg = null;
        try {
            java.lang.reflect.Field f = plugin.getCrateManager().getClass().getDeclaredField("cratesConfig");
            f.setAccessible(true);
            cfg = (org.bukkit.configuration.file.FileConfiguration) f.get(plugin.getCrateManager());
        } catch (Throwable t) { return; }
        if (cfg == null) return;

        @SuppressWarnings("unchecked")
        java.util.List<java.util.Map<?, ?>> rewards = cfg.getMapList("crates." + crateId + ".rewards");
        if (idx < 0 || idx >= rewards.size()) return;

        java.util.Map<String, Object> entry = new java.util.LinkedHashMap<String, Object>((java.util.Map<String, Object>) rewards.get(idx));
        boolean current = entry.containsKey("broadcast") && Boolean.TRUE.equals(entry.get("broadcast"));
        entry.put("broadcast", !current);
        rewards.set(idx, entry);
        cfg.set("crates." + crateId + ".rewards", rewards);
        plugin.getCrateManager().saveConfig();
        plugin.getCrateManager().loadCrates();
    }

    private void normaliseChances(String crateId) {
        org.bukkit.configuration.file.FileConfiguration cfg;
        try {
            java.lang.reflect.Field f = plugin.getCrateManager().getClass().getDeclaredField("cratesConfig");
            f.setAccessible(true);
            cfg = (org.bukkit.configuration.file.FileConfiguration) f.get(plugin.getCrateManager());
        } catch (Throwable t) { return; }
        if (cfg == null) return;

        @SuppressWarnings("unchecked")
        java.util.List<java.util.Map<?, ?>> rewards = cfg.getMapList("crates." + crateId + ".rewards");
        if (rewards.isEmpty()) return;

        double total = 0;
        for (java.util.Map<?, ?> r : rewards) {
            Object c = r.get("chance");
            if (c instanceof Number) total += ((Number) c).doubleValue();
        }
        if (total <= 0) return;

        double scale = 100.0 / total;
        for (int i = 0; i < rewards.size(); i++) {
            java.util.Map<String, Object> e = new java.util.LinkedHashMap<String, Object>((java.util.Map<String, Object>) rewards.get(i));
            Object c = e.get("chance");
            double v = c instanceof Number ? ((Number) c).doubleValue() : 0;
            double scaled = Math.round(v * scale * 100.0) / 100.0;
            e.put("chance", scaled);
            rewards.set(i, e);
        }
        cfg.set("crates." + crateId + ".rewards", rewards);
        plugin.getCrateManager().saveConfig();
        plugin.getCrateManager().loadCrates();
    }

    private static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }
}
