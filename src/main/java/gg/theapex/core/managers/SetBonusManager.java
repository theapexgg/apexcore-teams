package gg.theapex.core.managers;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ChatUtil;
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
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class SetBonusManager implements Listener {

    private final ApexCore plugin;
    private final ConcurrentHashMap<UUID, ActiveSetData> activeSetCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> killEffectCooldownUntil = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> pvpSurgeUntil = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> pvpSurgeCooldownUntil = new ConcurrentHashMap<>();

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
        if (set == null || set.getType() == SetBonus.SetType.KILL_EFFECT) return 0.0D;
        int safeLevel = Math.max(1, Math.min(3, level));
        double base = getConfiguredBasePercent(set);
        double perLevel = plugin.getConfig().getDouble(
                "combat-balance.set-bonuses.level-bonus-percent-per-level", 0.5D);
        return base + (safeLevel - 1) * perLevel;
    }

    public double getConfiguredBasePercent(SetBonus set) {
        if (set == null || set.getType() == SetBonus.SetType.KILL_EFFECT) return 0.0D;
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

    public static boolean isPvpSurgeSet(SetBonus set) {
        if (set == null) return false;
        SetBonus.SetType type = set.getType();
        return type == SetBonus.SetType.PVP_DAMAGE
                || type == SetBonus.SetType.PVP_DAMAGE_COINS
                || type == SetBonus.SetType.PVP_TAKEN_REDUCTION
                || type == SetBonus.SetType.PVP_TUNING_MIRROR;
    }

    /**
     * PvP set % is a short surge, not every hit. True if the window is already
     * up, or this hit starts one. Economy sets and kill effects are unchanged.
     */
    public boolean allowPvpSetPercentThisHit(Player p) {
        if (p == null || !p.isOnline()) return false;
        SetBonus set = getActiveSet(p);
        if (!isPvpSurgeSet(set)) return false;

        long now = System.currentTimeMillis();
        UUID id = p.getUniqueId();
        Long until = pvpSurgeUntil.get(id);
        if (until != null && until > now) return true;

        Long cooldownUntil = pvpSurgeCooldownUntil.get(id);
        if (cooldownUntil != null && cooldownUntil > now) return false;

        double chance = plugin.getConfig().getDouble("combat-balance.set-bonuses.pvp-surge-chance", 0.25D);
        if (chance <= 0.0D) return false;
        if (ThreadLocalRandom.current().nextDouble() >= chance) return false;

        long durationMs = plugin.getConfig().getLong("combat-balance.set-bonuses.pvp-surge-duration-ms", 2500L);
        long cooldownMs = plugin.getConfig().getLong("combat-balance.set-bonuses.pvp-surge-cooldown-ms", 6000L);
        if (durationMs < 1L) durationMs = 1L;
        pvpSurgeUntil.put(id, now + durationMs);
        pvpSurgeCooldownUntil.put(id, now + Math.max(durationMs, cooldownMs));
        ActionBar.send(p, set.getPrimaryColor() + "&l" + set.getShortName() + " &8» &aSurge");
        p.playSound(p.getLocation(), Sound.ORB_PICKUP, 0.7f, 1.35f);
        return true;
    }

    /** Live seasonal set from {@code seasonal-sets.current} (Spring unless config is invalid). */
    public SetBonus getCurrentSeasonalSet() {
        String raw = plugin.getConfig().getString("seasonal-sets.current", "SPRING");
        SetBonus set = SetBonus.fromAlias(raw);
        if (set == null || set.getType() != SetBonus.SetType.KILL_EFFECT) {
            return SetBonus.SPRING;
        }
        return set;
    }

    /**
     * Potion on a counted KitPvP kill for {@link SetBonus.SetType#KILL_EFFECT}.
     * Respects {@code seasonal-sets.kill-effect-cooldown-ms}. Does not add PvP %.
     */
    public boolean tryProcKillEffect(Player killer) {
        if (killer == null || !killer.isOnline()) return false;
        SetBonus set = getActiveSet(killer);
        if (set == null || set.getType() != SetBonus.SetType.KILL_EFFECT) return false;

        long now = System.currentTimeMillis();
        long cooldownMs = plugin.getConfig().getLong("seasonal-sets.kill-effect-cooldown-ms", 8000L);
        Long until = killEffectCooldownUntil.get(killer.getUniqueId());
        if (until != null && until > now) return false;

        String path = "seasonal-sets." + set.name().toLowerCase(Locale.ROOT);
        PotionEffectType type = PotionEffectType.getByName(
                plugin.getConfig().getString(path + ".effect", defaultKillEffectName(set)));
        if (type == null) return false;

        int amplifier = plugin.getConfig().getInt(path + ".amplifier", defaultKillEffectAmplifier(set));
        int duration = plugin.getConfig().getInt(path + ".duration-ticks", defaultKillEffectDuration(set));
        int perLevel = plugin.getConfig().getInt("seasonal-sets.duration-ticks-per-level", 10);
        int level = Math.max(1, Math.min(3, getActiveSetLevel(killer)));
        duration += (level - 1) * perLevel;
        if (duration < 1) duration = 1;

        PotionEffect existing = findActiveEffect(killer, type);
        if (existing != null) {
            if (existing.getAmplifier() > amplifier) return false;
            if (existing.getAmplifier() == amplifier && existing.getDuration() >= duration) return false;
        }

        killer.addPotionEffect(new PotionEffect(type, duration, amplifier), true);
        killEffectCooldownUntil.put(killer.getUniqueId(), now + Math.max(0L, cooldownMs));
        killer.sendMessage(ChatUtil.color(
                set.getPrimaryColor() + set.getShortName() + " &8» &a" + killEffectProcLabel(type, amplifier)));
        return true;
    }

    private static PotionEffect findActiveEffect(Player player, PotionEffectType type) {
        if (player == null || type == null) return null;
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect != null && type.equals(effect.getType())) {
                return effect;
            }
        }
        return null;
    }

    private static String defaultKillEffectName(SetBonus set) {
        return set == SetBonus.EASTER ? "SATURATION" : "REGENERATION";
    }

    private static int defaultKillEffectAmplifier(SetBonus set) {
        return set == SetBonus.EASTER ? 0 : 1;
    }

    private static int defaultKillEffectDuration(SetBonus set) {
        return set == SetBonus.EASTER ? 1 : 60;
    }

    private static String killEffectProcLabel(PotionEffectType type, int amplifier) {
        if (PotionEffectType.REGENERATION.equals(type)) {
            return amplifier <= 0 ? "Regen" : "Regen II";
        }
        if (PotionEffectType.SATURATION.equals(type)) {
            return "Sat";
        }
        return type.getName();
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
        return SetBonus.fromAlias(raw);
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
        pvpSurgeUntil.remove(uuid);
        pvpSurgeCooldownUntil.remove(uuid);
        if (oldSet != null) {
            ActionBar.send(e.getEntity(), "&7" + oldSet.getSet().getName()
                    + " &8[&eLv" + oldSet.getLevel() + "&8] &c✗ &7Set Deactivated");
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = e.getPlayer();
            if (!p.isOnline()) return;
            if (plugin.getItemManager() != null) {
                plugin.getItemManager().restylePlayerLegendaryGear(p);
            }
            reevaluateSet(p);
        }, 5L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        activeSetCache.remove(uuid);
        killEffectCooldownUntil.remove(uuid);
        pvpSurgeUntil.remove(uuid);
        pvpSurgeCooldownUntil.remove(uuid);
    }

    private boolean isArmorMaterial(Material type) {
        String name = type.name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") ||
                name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
    }

    public void shutdown() {
        activeSetCache.clear();
        killEffectCooldownUntil.clear();
        pvpSurgeUntil.clear();
        pvpSurgeCooldownUntil.clear();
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
