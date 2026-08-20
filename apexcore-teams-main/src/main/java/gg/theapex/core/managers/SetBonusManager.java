package gg.theapex.core.managers;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ActionBar;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SetBonusManager implements Listener {

    private final ApexCore plugin;
    private final ConcurrentHashMap<UUID, ActiveSetData> activeSetCache = new ConcurrentHashMap<>();

    public static final String TAG_SET = SetBonus.NBT_TAG_SET;
    public static final String TAG_SET_LEVEL = SetBonus.NBT_TAG_SET_LEVEL;

    public SetBonusManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public SetBonus getActiveSet(Player p) {
        ActiveSetData data = getActiveSetData(p);
        return data != null ? data.getSet() : null;
    }

    public ActiveSetData getActiveSetData(Player p) {
        if (p == null) return null;
        return activeSetCache.computeIfAbsent(p.getUniqueId(), k -> detectSetData(p));
    }

    public int getActiveSetLevel(Player p) {
        ActiveSetData data = getActiveSetData(p);
        return data != null ? data.getLevel() : 0;
    }

    public double getEffectivePercentBonus(Player p) {
        ActiveSetData data = getActiveSetData(p);
        if (data == null) return 0.0D;
        return getConfiguredSetPercent(data.getSet(), data.getLevel());
    }

    /** Base + level scaling from combat-balance.set-bonuses (PvP sets only). */
    public double getConfiguredSetPercent(SetBonus set, int level) {
        int safeLevel = Math.max(1, Math.min(3, level));
        double base = getConfiguredBasePercent(set);
        double perLevel = plugin.getConfig().getDouble(
                "combat-balance.set-bonuses.level-bonus-percent-per-level", 0.5D);
        return base + (safeLevel - 1) * perLevel;
    }

    public double getConfiguredBasePercent(SetBonus set) {
        if (set == null) return 0.0D;
        switch (set.getType()) {
            case PVP_DAMAGE:
            case PVP_DAMAGE_COINS:
            case PVP_TAKEN_REDUCTION:
            case PVP_TUNING_MIRROR:
                String key = "combat-balance.set-bonuses." + set.name().toLowerCase() + "-percent";
                if (plugin.getConfig().contains(key)) {
                    return plugin.getConfig().getDouble(key);
                }
                break;
            default:
                break;
        }
        return set.getBasePercentPoints();
    }

    public double getDrCapMultiplier() {
        double pct = plugin.getConfig().getDouble("combat-balance.set-bonuses.dr-cap-percent", 10.0D);
        return Math.max(0.0D, pct) / 100.0D;
    }

    public double getEffectiveMultiplier(Player p) {
        return getEffectivePercentBonus(p) / 100.0D;
    }

    private ActiveSetData detectSetData(Player p) {
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (armor == null || armor.length != 4) return null;

        SetBonus detectedSet = null;
        int lowestLevel = Integer.MAX_VALUE;

        for (ItemStack piece : armor) {
            if (piece == null || piece.getType() == Material.AIR) return null;

            SetPieceData pieceData = readSetPieceData(piece);
            if (pieceData == null) return null;

            if (detectedSet == null) {
                detectedSet = pieceData.set;
                lowestLevel = pieceData.level;
                continue;
            }

            if (pieceData.set != detectedSet) {
                return null;
            }
            lowestLevel = Math.min(lowestLevel, pieceData.level);
        }

        if (detectedSet == null || lowestLevel == Integer.MAX_VALUE) return null;
        return new ActiveSetData(detectedSet, Math.max(1, Math.min(3, lowestLevel)));
    }

    private SetPieceData readSetPieceData(ItemStack piece) {
        try {
            NBTItem nbt = new NBTItem(piece);
            if (nbt.hasKey(TAG_SET)) {
                String setKey = nbt.getString(TAG_SET);
                SetBonus set = parseSet(setKey);
                if (set == null) return null;
                int level = nbt.hasKey(TAG_SET_LEVEL) ? nbt.getInteger(TAG_SET_LEVEL) : 1;
                return new SetPieceData(set, Math.max(1, Math.min(3, level)));
            }
        } catch (Exception ignored) {}

        // Legacy fallback: old lore/display-name based pieces keep their visible level.
        SetBonus legacy = SetBonus.detectSetFromSinglePiece(piece);
        return legacy != null ? new SetPieceData(legacy, readLegacySetLevel(piece)) : null;
    }

    private int readLegacySetLevel(ItemStack piece) {
        if (piece == null || !piece.hasItemMeta()) return 1;

        org.bukkit.inventory.meta.ItemMeta meta = piece.getItemMeta();
        if (meta.hasLore()) {
            for (String line : meta.getLore()) {
                int level = parseLevelText(line);
                if (level > 0) return level;
            }
        }

        if (meta.hasDisplayName()) {
            int level = parseLevelText(meta.getDisplayName());
            if (level > 0) return level;
        }

        return 1;
    }

    private int parseLevelText(String raw) {
        if (raw == null) return 0;
        String stripped = org.bukkit.ChatColor.stripColor(raw).toLowerCase();
        if (!stripped.contains("level") && !stripped.contains("lv")) return 0;
        if (stripped.contains("3")) return 3;
        if (stripped.contains("2")) return 2;
        if (stripped.contains("1")) return 1;
        return 0;
    }

    private SetBonus parseSet(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        for (SetBonus set : SetBonus.values()) {
            if (set.name().equalsIgnoreCase(raw) || set.getName().equalsIgnoreCase(raw)) {
                return set;
            }
        }
        return null;
    }

    /**
     * Invalidates the cache and schedules a re-check 1 tick later.
     * This is required in 1.8 because InventoryClick/Interact events fire
     * BEFORE the item is actually moved into the armor slot.
     */
    public void reevaluateSet(Player p) {
        UUID uuid = p.getUniqueId();
        ActiveSetData oldSet = activeSetCache.get(uuid);

        // Remove old cache
        activeSetCache.remove(uuid);

        // Wait 1 tick for the inventory update to finish processing
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;

            ActiveSetData newSet = detectSetData(p);

            // If the set changed, send notification
            if (!Objects.equals(oldSet, newSet)) {
                if (newSet != null) {
                    activeSetCache.put(uuid, newSet);
                    ActionBar.send(p, "&6&l" + newSet.getSet().getName()
                            + " &8[&eLv" + newSet.getLevel() + "&8] &e✦ &7Set Active");
                    p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
                } else if (oldSet != null) {
                    ActionBar.send(p, "&7" + oldSet.getSet().getName()
                            + " &8[&eLv" + oldSet.getLevel() + "&8] &c✗ &7Set Deactivated");
                    p.playSound(p.getLocation(), Sound.ITEM_BREAK, 1f, 0.5f);
                }
            } else if (newSet != null) {
                // Just recache it if it was the same but we wiped it
                activeSetCache.put(uuid, newSet);
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorChangeClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;

        boolean isArmorSlot = e.getSlot() >= 5 && e.getSlot() <= 8;
        boolean isShiftClickArmor = e.isShiftClick() && e.getCurrentItem() != null && isArmorMaterial(e.getCurrentItem().getType());
        boolean isHotbarSwap = e.getAction().name().contains("HOTBAR");

        if (isArmorSlot || isShiftClickArmor || isHotbarSwap) {
            reevaluateSet((Player) e.getWhoClicked());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorEquipInteract(PlayerInteractEvent e) {
        if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            ItemStack hand = e.getItem();
            if (hand != null && isArmorMaterial(hand.getType())) {
                reevaluateSet(e.getPlayer());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArmorBreak(PlayerItemBreakEvent e) {
        if (isArmorMaterial(e.getBrokenItem().getType())) {
            reevaluateSet(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent e) {
        UUID uuid = e.getEntity().getUniqueId();
        ActiveSetData oldSet = activeSetCache.remove(uuid);
        if (oldSet != null) {
            ActionBar.send(e.getEntity(), "&7" + oldSet.getSet().getName()
                    + " &8[&eLv" + oldSet.getLevel() + "&8] &c✗ &7Set Deactivated");
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent e) {
        // Evaluate on join so they get the action bar if they log in with a set
        Bukkit.getScheduler().runTaskLater(plugin, () -> reevaluateSet(e.getPlayer()), 5L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        activeSetCache.remove(e.getPlayer().getUniqueId());
    }

    private boolean isArmorMaterial(Material type) {
        String name = type.name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") ||
                name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
    }

    public void shutdown() {
        activeSetCache.clear();
    }

    private static class SetPieceData {
        private final SetBonus set;
        private final int level;

        private SetPieceData(SetBonus set, int level) {
            this.set = set;
            this.level = level;
        }
    }

    public static class ActiveSetData {
        private final SetBonus set;
        private final int level;

        public ActiveSetData(SetBonus set, int level) {
            this.set = set;
            this.level = level;
        }

        public SetBonus getSet() {
            return set;
        }

        public int getLevel() {
            return level;
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof ActiveSetData)) return false;
            ActiveSetData other = (ActiveSetData) obj;
            return set == other.set && level == other.level;
        }

        @Override
        public int hashCode() {
            return Objects.hash(set, level);
        }
    }
}
