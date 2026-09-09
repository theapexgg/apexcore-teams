package gg.theapex.core.managers;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.enums.ApexEnchant;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemSinkUtil;
import gg.theapex.core.utils.SkullTextureUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.XPBottleUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class ItemManager implements Listener {

    private final ApexCore plugin;
    private final Set<UUID> renameSessions = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> specialPotionCooldowns = new ConcurrentHashMap<>();
    private static final long SPECIAL_POTION_COOLDOWN_MS = 8000L;
    private static final int TITAN_CHUG_TICKS = 20 * 60 * 5;
    private static final int RAGE_CHUG_TICKS = 20 * 60 * 7;
    private static final int APEX_CHUG_TICKS = 20 * 60 * 10;
    /** Regen IV + Res III window on Apex Stim. Strength still uses {@link #APEX_CHUG_TICKS}. */
    private static final int APEX_COCKTAIL_TICKS = 20 * 45;
    /**
     * Per-player baseline effects that existed before stimulant overrides.
     * Baselines are captured once per effect type and restored after the last
     * stimulant touching that type expires.
     */
    private final Map<UUID, Map<PotionEffectType, EffectSnapshot>> stimulantBaselines = new ConcurrentHashMap<>();
    /**
     * Per-player currently active stimulant effects (tokenized for overlap safety).
     */
    private final Map<UUID, Map<PotionEffectType, ActiveStimEffect>> activeStimEffects = new ConcurrentHashMap<>();
    private BukkitTask strengthCapTask;

    private static final Map<String, String> VOUCHER_KIT_MAP = new HashMap<>();
    static {
        VOUCHER_KIT_MAP.put("serpent_monthly", "serpentweekly");
        VOUCHER_KIT_MAP.put("apex_monthly", "apexweekly");
        VOUCHER_KIT_MAP.put("serpent_weekly", "serpentweekly");
        VOUCHER_KIT_MAP.put("apex_weekly", "apexweekly");
        VOUCHER_KIT_MAP.put("special_kit", "specialkit");
    }

    /** 1.8 double-fires interact, and spawn holograms also fire entity-interact. */
    private final Set<UUID> voucherRedeemedThisTick = ConcurrentHashMap.newKeySet();
    private final Set<UUID> stimRedeemedThisTick = ConcurrentHashMap.newKeySet();

    // --- SET BONUS CACHE ---
    private final Map<UUID, SetBonus> activeSetCache = new ConcurrentHashMap<>();

    public ItemManager(ApexCore plugin) {
        this.plugin = plugin;
        this.strengthCapTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    capStrengthToOne(p);
                }
            }
        }, 20L, 20L);
    }

    // =========================================================================
    //                                SET BONUS CACHE LOGIC
    // =========================================================================

    public SetBonus getActiveSet(Player p) {
        return activeSetCache.computeIfAbsent(p.getUniqueId(), k -> SetBonus.detectSet(p));
    }

    public void invalidateCache(UUID uuid) {
        activeSetCache.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorChangeClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;

        boolean isArmorSlot = e.getSlot() >= 5 && e.getSlot() <= 8;
        boolean isShiftClickArmor = e.isShiftClick() && e.getCurrentItem() != null && isArmorMaterial(e.getCurrentItem().getType());
        boolean isHotbarSwap = e.getAction().name().contains("HOTBAR");

        if (isArmorSlot || isShiftClickArmor || isHotbarSwap) {
            invalidateCache(e.getWhoClicked().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorEquipInteract(PlayerInteractEvent e) {
        if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            ItemStack hand = e.getItem();
            if (hand != null && isArmorMaterial(hand.getType())) {
                invalidateCache(e.getPlayer().getUniqueId());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArmorBreak(PlayerItemBreakEvent e) {
        if (isArmorMaterial(e.getBrokenItem().getType())) {
            invalidateCache(e.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        invalidateCache(e.getPlayer().getUniqueId());
        renameSessions.remove(e.getPlayer().getUniqueId());
        voucherRedeemedThisTick.remove(e.getPlayer().getUniqueId());
        stimRedeemedThisTick.remove(e.getPlayer().getUniqueId());
        specialPotionCooldowns.remove(e.getPlayer().getUniqueId());
        clearStimulantState(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent e) {
        clearStimulantState(e.getEntity().getUniqueId());
    }

    /**
     * Drop stimulant overlap tracking so a delayed restore cannot re-apply Strength
     * after the player has been stripped for a minigame / duel / tournament.
     */
    public void clearStimulantState(UUID uuid) {
        if (uuid == null) return;
        stimulantBaselines.remove(uuid);
        activeStimEffects.remove(uuid);
    }

    private boolean isArmorMaterial(Material type) {
        String name = type.name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") ||
                name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
    }

    public void shutdown() {
        if (strengthCapTask != null) {
            strengthCapTask.cancel();
            strengthCapTask = null;
        }
        activeSetCache.clear();
        renameSessions.clear();
        specialPotionCooldowns.clear();
        voucherRedeemedThisTick.clear();
        stimRedeemedThisTick.clear();
        stimulantBaselines.clear();
        activeStimEffects.clear();
    }

    // =========================================================================
    //                                ITEM BUILDERS
    // =========================================================================

    public ItemStack createSetPiece(SetBonus set, Material armorType) {
        return createSetPiece(set, armorType, 1);
    }

    public ItemStack createSetPiece(SetBonus set, Material armorType, int level) {
        return createSetPieceInternal(set, armorType, level, 5, 5);
    }

    /**
     * Set-upgrade output. New pieces mint P4U3. A donor that is already Prot V keeps Prot V
     * (and its Unbreaking) so live P5 is not stripped.
     */
    public ItemStack createUpgradedSetPiece(SetBonus set, Material armorType, int level, ItemStack donor) {
        int prot = 4;
        int unb = 3;
        if (donor != null) {
            int donorProt = donor.getEnchantmentLevel(Enchantment.PROTECTION_ENVIRONMENTAL);
            int donorUnb = donor.getEnchantmentLevel(Enchantment.DURABILITY);
            if (donorProt >= 5) {
                prot = donorProt;
                unb = Math.max(3, donorUnb);
            }
        }
        return createSetPieceInternal(set, armorType, level, prot, unb);
    }

    /** Standard spawn tier — Protection IV / Unbreaking III. */
    public ItemStack createSetPieceP4U3(SetBonus set, Material armorType) {
        return createSetPieceP4U3(set, armorType, 1);
    }

    public ItemStack createSetPieceP4U3(SetBonus set, Material armorType, int level) {
        return createSetPieceInternal(set, armorType, level, 4, 3);
    }

    /** Arsenal set piece at P4U3 (MobShop standard tier). */
    public ItemStack createBlackbeardSetPieceP4U3(Material armorType) {
        return createSetPieceP4U3(SetBonus.BLACKBEARD, armorType, 1);
    }

    private ItemStack createSetPieceInternal(SetBonus set, Material armorType, int level,
                                             int protectionLevel, int unbreakingLevel) {
        int safeLevel = Math.max(1, Math.min(3, level));
        ItemStack item = new ItemStack(armorType);
        ItemMeta meta = item.getItemMeta();
        String primary = set.getPrimaryColor();
        String accent = set.getAccentColor();

        // Piece-specific name (Helmet / Chestplate / Leggings / Boots)
        String pieceSuffix = "";
        String mName = armorType.name();
        if (mName.endsWith("_HELMET"))      pieceSuffix = " Helmet";
        else if (mName.endsWith("_CHESTPLATE")) pieceSuffix = " Chestplate";
        else if (mName.endsWith("_LEGGINGS"))   pieceSuffix = " Leggings";
        else if (mName.endsWith("_BOOTS"))      pieceSuffix = " Boots";

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                primary + "&l" + set.getShortName() + pieceSuffix));

        int effectivePercent = (int) Math.round(
                plugin.getSetBonusManager().getConfiguredSetPercent(set, safeLevel));

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Part of the " + primary + set.getName() + " &7Series"));
        lore.add("");
        switch (set.getType()) {
            case PVP_DAMAGE:
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + "+" + effectivePercent + "% &7PvP Damage &8· &7surges"));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Set Level: " + primary + "Lv" + safeLevel));
                break;
            case PVP_DAMAGE_COINS:
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + "+" + effectivePercent + "% &7PvP Damage &8· &7surges &8+ " + primary + "2x Kill Coins"));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Set Level: " + primary + "Lv" + safeLevel));
                break;
            case FISH_ECONOMY:
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + "+" + effectivePercent + "% &7Fishing Sell Price"));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Set Level: " + primary + "Lv" + safeLevel));
                break;
            case NETHERSTAR_ECONOMY:
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + "+" + effectivePercent + "% &7Nether Star Sell Price"));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Set Level: " + primary + "Lv" + safeLevel));
                break;
            case PVP_TAKEN_REDUCTION:
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + "-" + effectivePercent + "% &7Incoming PvP Damage &8· &7surges"));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Set Level: " + primary + "Lv" + safeLevel));
                break;
            case PVP_TUNING_MIRROR:
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + "+" + effectivePercent + "% &7PvP Damage &8· &7surges"));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + "-" + effectivePercent + "% &7Incoming PvP Damage &8· &7surges"));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Set Level: " + primary + "Lv" + safeLevel));
                break;
            case KILL_EFFECT:
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Full set: " + primary + set.describeKillEffect()));
                lore.add(ChatColor.translateAlternateColorCodes('&',
                        accent + "| &7Set Level: " + primary + "Lv" + safeLevel));
                break;
        }
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8Wear all 4 pieces to activate."));

        meta.setLore(lore);
        item.setItemMeta(meta);

        if (isArmorMaterial(armorType)) {
            item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.PROTECTION_ENVIRONMENTAL, protectionLevel);
            item.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, unbreakingLevel);
        }

        NBTItem nbt = new NBTItem(item);
        nbt.setString(SetBonusManager.TAG_SET, set.name());
        nbt.setInteger(SetBonusManager.TAG_SET_LEVEL, safeLevel);
        return nbt.getItem();
    }

    /**
     * {@link gg.theapex.core.gui.SetUpgradeGUI}: donor retains Apex custom enchants (lore lines read by
     * {@link gg.theapex.core.listeners.CombatEnchantListener#getEnchantLevel}) and vanilla enchant extras.
     * Protection / Unbreaking come from {@link #createUpgradedSetPiece} (P4U3 unless donor is already P5).
     */
    public ItemStack mergeDonorOntoUpgradedSetPiece(ItemStack upgraded, ItemStack donor) {
        if (upgraded == null || donor == null) return upgraded;

        Map<Enchantment, Integer> donorVanilla = donor.getEnchantments();
        for (Map.Entry<Enchantment, Integer> e : donorVanilla.entrySet()) {
            Enchantment en = e.getKey();
            if (en.equals(Enchantment.PROTECTION_ENVIRONMENTAL) || en.equals(Enchantment.DURABILITY)) {
                continue;
            }
            int donorLvl = e.getValue();
            int cur = upgraded.getEnchantmentLevel(en);
            if (donorLvl > cur) {
                upgraded.addUnsafeEnchantment(en, donorLvl);
            }
        }

        ItemMeta upMeta = upgraded.getItemMeta();
        if (upMeta == null) return upgraded;

        List<String> prepend = new ArrayList<>();
        java.util.Map<ApexEnchant, Integer> kept = new java.util.LinkedHashMap<>();
        java.util.Set<ApexEnchant> seen = new java.util.HashSet<>();
        final int CAP = 5;

        if (donor.hasItemMeta() && donor.getItemMeta().hasLore()) {
            for (String line : donor.getItemMeta().getLore()) {
                ApexEnchant ae = resolveApexEnchantFromGearLoreLine(line);
                if (ae != null) {
                    if (ae.getWeight() <= 0) continue; // retired
                    if (seen.contains(ae)) continue;
                    // Poison/Wither conflict
                    if (ae == ApexEnchant.POISON && kept.containsKey(ApexEnchant.WITHER)) continue;
                    if (ae == ApexEnchant.WITHER && kept.containsKey(ApexEnchant.POISON)) continue;
                    if (kept.size() >= CAP) continue;
                    int level = gg.theapex.core.utils.CustomEnchantUtil.getLevel(donor, ae);
                    if (level <= 0) level = 1;
                    kept.put(ae, level);
                    seen.add(ae);
                    continue;
                }
                String plain = ChatColor.stripColor(line);
                if (plain != null && (plain.trim().contains("StatTrak")
                        || plain.trim().startsWith("Kills:")
                        || plain.trim().startsWith("Last kill:"))) {
                    prepend.add(line);
                }
            }
        }

        // Apply custom enchants via util (lore + NBT), rarity-sorted
        List<ApexEnchant> ordered = new ArrayList<>(kept.keySet());
        ordered.sort((a, b) -> Integer.compare(b.getRarityTier(), a.getRarityTier()));
        for (ApexEnchant ae : ordered) {
            upgraded = gg.theapex.core.utils.CustomEnchantUtil.setLevel(upgraded, ae, kept.get(ae));
        }

        upMeta = upgraded.getItemMeta();
        if (upMeta == null) return upgraded;

        if (!prepend.isEmpty()) {
            List<String> merged = new ArrayList<>(prepend.size() + (upMeta.hasLore() ? upMeta.getLore().size() : 0) + 1);
            // Keep CE lore first (already written by setLevel), then StatTrak extras, then rest
            if (upMeta.hasLore()) merged.addAll(upMeta.getLore());
            merged.add("");
            merged.addAll(prepend);
            upMeta.setLore(merged);
            upgraded.setItemMeta(upMeta);
        }

        return upgraded;
    }

    /**
     * Recognizes Apex custom enchant lore lines on gear ({@link gg.theapex.core.listeners.AnvilListener} format).
     */
    private static ApexEnchant resolveApexEnchantFromGearLoreLine(String line) {
        return gg.theapex.core.utils.CustomEnchantUtil.parseNameLine(line);
    }

    /**
     * Rewrites S3 display names/colors on owned legendary set pieces and synergy
     * weapons. Internal NBT ids stay the same so bonuses still apply.
     */
    public void restylePlayerLegendaryGear(Player player) {
        if (player == null) return;
        restyleStoredContents(player.getInventory().getContents(), true, player);
        ItemStack[] armor = player.getInventory().getArmorContents();
        if (restyleArrayInPlace(armor)) {
            player.getInventory().setArmorContents(armor);
        }
        ItemStack[] ender = player.getEnderChest().getContents();
        if (restyleArrayInPlace(ender)) {
            player.getEnderChest().setContents(ender);
        }
    }

    public ItemStack restyleLegendaryGear(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return item;
        ItemStack asSet = restyleSetPieceIfStale(item);
        ItemStack result = (asSet != item) ? asSet : restyleSynergyWeaponIfStale(item);
        return stripUnrepairableFromLegendary(result);
    }

    /** Set armor / synergy weapons must stay repairable and anvil-combinable. */
    private ItemStack stripUnrepairableFromLegendary(ItemStack item) {
        if (item == null || !ItemSinkUtil.isUnrepairable(item)) return item;
        if (SetBonus.detectSetFromSinglePiece(item) == null && readSynergySet(item) == null) {
            return item;
        }
        ItemStack copy = item.clone();
        ItemSinkUtil.stripUnrepairableTag(copy);
        return copy;
    }

    private void restyleStoredContents(ItemStack[] contents, boolean writeBack, Player player) {
        if (!restyleArrayInPlace(contents)) return;
        if (writeBack && player != null) {
            player.getInventory().setContents(contents);
        }
    }

    private boolean restyleArrayInPlace(ItemStack[] contents) {
        if (contents == null) return false;
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack current = contents[i];
            if (current == null || current.getType() == Material.AIR) continue;
            ItemStack restyled = restyleLegendaryGear(current);
            if (restyled != current) {
                contents[i] = restyled;
                changed = true;
            }
        }
        return changed;
    }

    private ItemStack restyleSetPieceIfStale(ItemStack piece) {
        SetBonus set = SetBonus.detectSetFromSinglePiece(piece);
        if (set == null) return piece;

        int prot = piece.getEnchantmentLevel(Enchantment.PROTECTION_ENVIRONMENTAL);
        int unb = piece.getEnchantmentLevel(Enchantment.DURABILITY);
        if (prot <= 0) prot = 5;
        if (unb <= 0) unb = 5;

        int level = 1;
        try {
            NBTItem nbt = new NBTItem(piece);
            if (nbt.hasKey(SetBonusManager.TAG_SET_LEVEL)) {
                level = nbt.getInteger(SetBonusManager.TAG_SET_LEVEL);
            }
        } catch (Throwable ignored) { }
        if (level < 1 && piece.hasItemMeta() && piece.getItemMeta().hasLore()) {
            for (String line : piece.getItemMeta().getLore()) {
                String stripped = ChatColor.stripColor(line);
                if (stripped != null && stripped.toLowerCase(Locale.ROOT).contains("lv3")) level = 3;
                else if (stripped != null && stripped.toLowerCase(Locale.ROOT).contains("lv2") && level < 2) level = 2;
            }
        }

        ItemStack fresh = createSetPieceInternal(set, piece.getType(), level, prot, unb);
        if (sameStrippedName(piece, fresh)) return piece;

        ItemStack merged = mergeDonorOntoUpgradedSetPiece(fresh, piece);
        merged.setAmount(piece.getAmount());
        merged.setDurability(piece.getDurability());
        return merged;
    }

    private ItemStack restyleSynergyWeaponIfStale(ItemStack item) {
        SetBonus synergy = readSynergySet(item);
        if (synergy == null) return item;

        String typeName = item.getType().name();
        boolean axe = typeName.endsWith("_AXE") && !typeName.endsWith("_PICKAXE");
        ItemStack fresh;
        if (synergy == SetBonus.BLACKBEARD) {
            fresh = axe ? createCorsairsCleave() : createBlackbeardSword();
        } else if (synergy == SetBonus.IMMORTAL) {
            fresh = axe ? createWarlordsFury() : createImmortalSword();
        } else if (synergy == SetBonus.ARMANDO) {
            fresh = createArmandosSword();
        } else {
            return item;
        }

        if (sameStrippedName(item, fresh) && readPvpDamageBonus(item) == readPvpDamageBonus(fresh)) {
            return item;
        }

        ItemStack merged = mergeDonorOntoUpgradedSetPiece(fresh, item);
        merged.setAmount(item.getAmount());
        merged.setDurability(item.getDurability());
        return merged;
    }

    private SetBonus readSynergySet(ItemStack item) {
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_set_synergy")) {
                SetBonus byNbt = SetBonus.fromAlias(nbt.getString("apex_set_synergy"));
                if (byNbt != null) return byNbt;
            }
        } catch (Throwable ignored) { }

        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        if (name == null) return null;
        if (containsAny(name, "Arsenal Blade", "Arsenal Axe", "Raid Blade", "Raid Cleave",
                "Blackbeard's Blade", "Corsair's Cleave", "Blackbeard's Sword")) {
            return SetBonus.BLACKBEARD;
        }
        if (containsAny(name, "Drip Blade", "Drip Axe", "Sovereign Edge", "Sovereign Fury",
                "Immortal Sword", "Immortal's Sword", "Warlord's Fury")) {
            return SetBonus.IMMORTAL;
        }
        if (containsAny(name, "Titan Blade", "Starfall Blade", "Armando's Blade", "Armando's Sword")) {
            return SetBonus.ARMANDO;
        }
        return null;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (int i = 0; i < needles.length; i++) {
            if (haystack.contains(needles[i])) return true;
        }
        return false;
    }

    private static boolean sameStrippedName(ItemStack a, ItemStack b) {
        if (a == null || b == null || !a.hasItemMeta() || !b.hasItemMeta()) return false;
        String left = a.getItemMeta().hasDisplayName() ? ChatColor.stripColor(a.getItemMeta().getDisplayName()) : "";
        String right = b.getItemMeta().hasDisplayName() ? ChatColor.stripColor(b.getItemMeta().getDisplayName()) : "";
        return left != null && left.equals(right);
    }

    private int readPvpDamageBonus(ItemStack item) {
        if (item == null) return 0;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_pvp_damage_bonus")) {
                return nbt.getInteger("apex_pvp_damage_bonus");
            }
        } catch (Throwable ignored) { }
        return 0;
    }

    public ItemStack createHead(String owner) {
        return createPlayerHead(owner, null, null, false);
    }

    public ItemStack createHead(Player owner) {
        if (owner == null) return createPlayerHead("Steve", null, null, false);
        return createPlayerHead(owner.getName(), owner.getUniqueId(), owner, false);
    }

    public ItemStack createBountyHead(String owner) {
        return createPlayerHead(owner, null, null, true);
    }

    public ItemStack createBountyHead(Player owner) {
        if (owner == null) return createPlayerHead("Steve", null, null, true);
        return createPlayerHead(owner.getName(), owner.getUniqueId(), owner, true);
    }

    /**
     * Re-bake a Steve/unloaded {@code apex_player_head} when the owner is online.
     * {@code null} if this is not a head or the skin is already baked.
     */
    public ItemStack refreshHeadSkin(ItemStack item) {
        if (item == null || item.getType() != Material.SKULL_ITEM) return null;
        String owner;
        try {
            NBTItem nbt = new NBTItem(item);
            if (!nbt.getBoolean("apex_player_head")) return null;
            owner = nbt.getString("apex_head_owner");
        } catch (Throwable ignored) {
            return null;
        }
        if (owner == null || owner.isEmpty()) return null;
        if (item.getItemMeta() instanceof SkullMeta
                && SkullTextureUtil.hasBakedTexture((SkullMeta) item.getItemMeta())) {
            return null;
        }

        Player online = Bukkit.getPlayerExact(owner);
        if (online == null) return null;

        boolean bounty = false;
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
            bounty = name != null && name.startsWith("Head of ");
        }
        ItemStack fresh = createPlayerHead(owner, online.getUniqueId(), online, bounty);
        fresh.setAmount(item.getAmount());
        return fresh;
    }

    private ItemStack createPlayerHead(String owner, UUID uuid, Player online, boolean bounty) {
        double price = getConfiguredHeadSellPrice();
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        String texture = null;
        if (online != null) {
            SkullTextureUtil.Skin live = SkullTextureUtil.fromOnline(online);
            if (live != null && live.hasTexture()) {
                texture = live.texture;
            }
        }
        SkullTextureUtil.apply(meta, uuid, owner, texture);
        if (bounty) {
            meta.setDisplayName(ChatColor.RED.toString() + ChatColor.BOLD + "Head of " + owner);
        } else {
            meta.setDisplayName(ChatColor.GOLD + owner + "'s Head");
        }
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Value: " + ChatColor.GREEN + "$" + formatHeadPrice(price));
        lore.add(ChatColor.DARK_GRAY + "Right-click to sell");
        meta.setLore(lore);
        skull.setItemMeta(meta);
        ItemStack profileSource = skull.clone();

        try {
            NBTItem nbt = new NBTItem(skull);
            nbt.setBoolean("apex_player_head", true);
            nbt.setDouble("apex_head_value", price);
            nbt.setString("apex_head_owner", owner != null ? owner : "");
            ItemStack tagged = nbt.getItem();
            SkullTextureUtil.reapplyAfterMetaWrite(tagged, profileSource);
            return tagged;
        } catch (Throwable ignored) {
            return skull;
        }
    }

    public double getConfiguredHeadSellPrice() {
        return Math.max(0.0D, plugin.getConfig().getDouble("economy.head-sell-price", 50.0D));
    }

    public boolean isSellablePlayerHead(ItemStack item) {
        if (item == null || item.getType() != Material.SKULL_ITEM || item.getDurability() != 3) {
            return false;
        }
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_pet")) return false;
            if (nbt.getBoolean("apex_player_head")) return true;
        } catch (Throwable ignored) {
        }
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        return name != null && (name.endsWith("'s Head") || name.startsWith("Head of "));
    }

    public double getHeadSellPrice(ItemStack item) {
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_head_value")) {
                double tagged = nbt.getDouble("apex_head_value");
                if (Double.isFinite(tagged) && tagged > 0.0D) return tagged;
            }
        } catch (Throwable ignored) {
        }
        if (item != null && item.hasItemMeta() && item.getItemMeta().hasLore()) {
            for (String line : item.getItemMeta().getLore()) {
                String stripped = ChatColor.stripColor(line);
                if (stripped == null || !stripped.startsWith("Value: $")) continue;
                try {
                    double parsed = Double.parseDouble(stripped.substring("Value: $".length()).replace(",", "").trim());
                    if (Double.isFinite(parsed) && parsed > 0.0D) return parsed;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return getConfiguredHeadSellPrice();
    }

    public static String formatHeadPrice(double price) {
        if (price == Math.floor(price) && !Double.isInfinite(price)) {
            return String.format("%.0f", price);
        }
        return String.format("%.2f", price);
    }

    public ItemStack getClassUnlocker(String className) {
        String displayClass;
        if ("bard+".equalsIgnoreCase(className)) {
            displayClass = "Bard Plus";
        } else {
            displayClass = className.substring(0, 1).toUpperCase() + className.substring(1).toLowerCase();
        }
        ItemStack item = new ItemStack(Material.MAGMA_CREAM);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + displayClass + " Class Unlock");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to permanently unlock");
        lore.add(ChatColor.GRAY + "access to the " + ChatColor.YELLOW + displayClass + ChatColor.GRAY + " class.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getStatTrak() {
        ItemStack item = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "StatTrak™ Module");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Apply to a weapon to track kills.");
        lore.add(ChatColor.YELLOW + "Drag & Drop onto sword/axe/bow.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getRenameToken() {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "Rename Token");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to rename your held item.");
        lore.add(ChatColor.GRAY + "Supports color codes (&e, &a, etc).");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createEnchantRemovalToken() {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "" + ChatColor.BOLD + "Enchant Removal Token");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Strip one CE or vanilla enchant");
        lore.add(ChatColor.GRAY + "from a piece of gear.");
        lore.add(ChatColor.GRAY + "You get that enchant back as a book.");
        lore.add("");
        lore.add(ChatColor.YELLOW + "Drag & Drop onto an enchanted item.");
        meta.setLore(lore);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "enchant_removal");
        return nbt.getItem();
    }

    public boolean isEnchantRemovalToken(ItemStack item) {
        return hasApexItemType(item, "enchant_removal");
    }

    public ItemStack createSwitchSnowballs(int amount) {
        ItemStack item = new ItemStack(Material.SNOW_BALL, Math.max(1, Math.min(16, amount)));
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&b&lSwitch Snowball"));
        List<String> lore = new ArrayList<String>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Hit a player within &f10 blocks"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7to swap places."));
        lore.add("");
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Throw cooldown: &f10s"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "switch_snowball");
        return nbt.getItem();
    }

    public boolean isSwitchSnowball(ItemStack item) {
        return hasApexItemType(item, "switch_snowball");
    }

    public ItemStack createWebBreaker() {
        ItemStack item = new ItemStack(Material.SHEARS);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&e&lWeb Breaker"));
        List<String> lore = new ArrayList<String>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Clears nearby combat webs."));
        lore.add("");
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Right-click to cut."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "web_breaker");
        return nbt.getItem();
    }

    public boolean isWebBreaker(ItemStack item) {
        return hasApexItemType(item, "web_breaker");
    }

    public int getMobcoinBoosterItemSeconds() {
        return Math.max(1, plugin.getConfig().getInt("mobcoins.booster-item-seconds", 600));
    }

    public int getKillMoneyBoosterItemSeconds() {
        int seconds = plugin.getConfig().getInt("kill-money-booster.item-seconds", -1);
        if (seconds < 1) {
            seconds = plugin.getConfig().getInt("boosters.kill-money.item-seconds", 600);
        }
        return Math.max(1, seconds);
    }

    public ItemStack createMobcoinBooster() {
        int seconds = getMobcoinBoosterItemSeconds();
        ItemStack item = new ItemStack(Material.GOLD_NUGGET);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&lMobcoin Booster"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Doubles MobCoin earnings"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7while active &8(&ex2.0&8)"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Duration: &e" + formatBoosterDuration(seconds)));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &eRight-click to activate"));
        meta.setLore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "mobcoin_booster");
        nbt.setInteger("apex_mobcoin_booster_seconds", seconds);
        return nbt.getItem();
    }

    public boolean isMobcoinBooster(ItemStack item) {
        if (item == null || item.getType() != Material.GOLD_NUGGET || !item.hasItemMeta()) {
            return false;
        }
        try {
            NBTItem nbt = new NBTItem(item);
            if ("mobcoin_booster".equalsIgnoreCase(nbt.getString("apex_item_type"))) {
                return true;
            }
        } catch (Exception ignored) {
        }
        ItemMeta meta = item.getItemMeta();
        return meta.hasDisplayName()
                && ChatColor.stripColor(meta.getDisplayName()).equalsIgnoreCase("Mobcoin Booster");
    }

    public int getMobcoinBoosterSeconds(ItemStack item) {
        if (item == null) return getMobcoinBoosterItemSeconds();
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_mobcoin_booster_seconds")) {
                return Math.max(1, nbt.getInteger("apex_mobcoin_booster_seconds"));
            }
        } catch (Exception ignored) {
        }
        return getMobcoinBoosterItemSeconds();
    }

    // ─── S3 booster consumables ──────────────────────────────────────────────

    /** Personal 2x kill-money booster (capped at 2x total — never stacks with Mint). */
    public ItemStack createKillMoneyBooster() {
        int seconds = getKillMoneyBoosterItemSeconds();
        ItemStack item = new ItemStack(Material.BLAZE_POWDER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&l2x Kill Money Booster"));
        List<String> lore = new ArrayList<String>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Doubles kill-money payouts"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7while active &8(&ex2.0&8)"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Caps with Mint set"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Duration: &e" + formatBoosterDuration(seconds)));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &eRight-click to activate"));
        meta.setLore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "kill_money_booster");
        nbt.setInteger("apex_kill_money_booster_seconds", seconds);
        nbt.setInteger("apex_kill_booster_seconds", seconds);
        return nbt.getItem();
    }

    public boolean isKillMoneyBooster(ItemStack item) {
        return hasApexItemType(item, "kill_money_booster");
    }

    public int getKillMoneyBoosterSeconds(ItemStack item) {
        if (item == null) return getKillMoneyBoosterItemSeconds();
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_kill_money_booster_seconds")) {
                return Math.max(1, nbt.getInteger("apex_kill_money_booster_seconds"));
            }
            if (nbt.hasKey("apex_kill_booster_seconds")) {
                return Math.max(1, nbt.getInteger("apex_kill_booster_seconds"));
            }
        } catch (Exception ignored) {
        }
        return getKillMoneyBoosterItemSeconds();
    }

    /** Team-wide +X% team point booster — the "clutch before a Hardpoint" item. */
    public ItemStack createTeamPointBooster() {
        int percent = Math.max(1, plugin.getConfig().getInt("boosters.team-points.percent", 25));
        int minutes = Math.max(1, plugin.getConfig().getInt("boosters.team-points.minutes", 15));
        ItemStack item = new ItemStack(Material.EMERALD);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&b&lTeam Point Booster"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Your whole team earns"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &6+" + percent + "% team points &7for &e" + minutes + "m"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Pop it before a Hardpoint or KoTH."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &8One active per team at a time."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &eRight-click to activate"));
        meta.setLore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "team_point_booster");
        nbt.setInteger("apex_team_booster_percent", percent);
        nbt.setInteger("apex_team_booster_minutes", minutes);
        return nbt.getItem();
    }

    public boolean isTeamPointBooster(ItemStack item) {
        return hasApexItemType(item, "team_point_booster");
    }

    /** Team-wide 2x team token booster. */
    public ItemStack createTeamTokenBooster() {
        double mult = Math.max(1.1, plugin.getConfig().getDouble("boosters.team-tokens.multiplier", 2.0));
        int minutes = Math.max(1, plugin.getConfig().getInt("boosters.team-tokens.minutes", 15));
        ItemStack item = new ItemStack(Material.QUARTZ);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&b&lTeam Token Booster"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Your whole team earns"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &b" + (mult == Math.rint(mult) ? String.valueOf((int) mult) : String.valueOf(mult))
                + "x team tokens &7for &e" + minutes + "m"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Pop it before a token event."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &8One active per team at a time."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &eRight-click to activate"));
        meta.setLore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "team_token_booster");
        nbt.setDouble("apex_team_booster_multiplier", mult);
        nbt.setInteger("apex_team_booster_minutes", minutes);
        return nbt.getItem();
    }

    public boolean isTeamTokenBooster(ItemStack item) {
        return hasApexItemType(item, "team_token_booster");
    }

    private boolean hasApexItemType(ItemStack item, String type) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        try {
            return type.equalsIgnoreCase(new NBTItem(item).getString("apex_item_type"));
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String formatBoosterDuration(int seconds) {
        if (seconds >= 3600) {
            long hours = seconds / 3600L;
            long minutes = (seconds % 3600L) / 60L;
            return minutes > 0 ? hours + "h " + minutes + "m" : hours + "h";
        }
        if (seconds >= 60) return (seconds / 60) + "m";
        return seconds + "s";
    }

    /**
     * Items that cannot be renamed via anvils or {@link #handleRename} (Rename Token).
     */
    public boolean isRenameProtected(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) {
            return false;
        }

        try {
            if (new NBTItem(item).hasKey("apex_pet")) {
                return true;
            }
        } catch (Exception ignored) {
        }

        if (isSwitchSnowball(item) || isWebBreaker(item)) {
            return true;
        }

        ItemMeta meta = item.getItemMeta();
        if (!meta.hasDisplayName()) {
            return false;
        }

        String display = meta.getDisplayName();
        String stripped = ChatColor.stripColor(display).toLowerCase(Locale.ROOT);

        if (display.equals(ChatColor.AQUA + "" + ChatColor.BOLD + "Rename Token")) {
            return true;
        }

        if (plugin.getCrateManager() != null && plugin.getCrateManager().getCrateByKey(item) != null) {
            return true;
        }
        if (item.getType() == Material.TRIPWIRE_HOOK && stripped.contains("key")) {
            return true;
        }

        if (item.getType() == Material.PAPER && stripped.startsWith("bank note")) {
            return true;
        }

        if (item.getType() == Material.EXP_BOTTLE && XPBottleUtil.isValidXPNote(item)) {
            return true;
        }

        if (item.getType() == Material.NAME_TAG && meta.hasLore()) {
            List<String> lore = meta.getLore();
            if (!lore.isEmpty()) {
                String line0 = ChatColor.stripColor(lore.get(0)).toLowerCase(Locale.ROOT);
                if (line0.startsWith("redeemable for ")) {
                    return true;
                }
            }
        }

        if (item.getType() == Material.REDSTONE_TORCH_ON && meta.hasLore()
                && meta.getLore().contains(ChatColor.GRAY + "Consumable Event Starter.")) {
            return true;
        }

        if (item.getType() == Material.BOOK && stripped.contains("enchantment book")) {
            return true;
        }

        if (item.getType() == Material.ARMOR_STAND) {
            try {
                NBTItem nbt = new NBTItem(item);
                if ("loadout_voucher".equalsIgnoreCase(nbt.getString("apex_item_type"))) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }

        return false;
    }

    public ItemStack getSupplySignal() {
        ItemStack signal = new ItemStack(Material.REDSTONE_TORCH_ON);
        ItemMeta meta = signal.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Supply Signal");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Place on open ground in the warzone.");
        lore.add(ChatColor.GRAY + "Plate is the hit. Fight loot is scarce.");
        lore.add(ChatColor.GRAY + "You get 7s first claim.");
        meta.setLore(lore);
        signal.setItemMeta(meta);
        return signal;
    }

    public ItemStack createApexPass() {
        ItemStack pass = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = pass.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "APEX Battle Pass");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------");
        lore.add(ChatColor.GRAY + "Right-click to redeem");
        lore.add(ChatColor.YELLOW + "· " + ChatColor.BOLD + " APEX Battle Pass");
        meta.setLore(lore);
        pass.setItemMeta(meta);
        return pass;
    }

    public ItemStack getKothFlare() {
        ItemStack item = new ItemStack(Material.REDSTONE_TORCH_ON);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.DARK_RED + "" + ChatColor.BOLD + "KoTH Starter");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Consumable Event Starter.");
        lore.add(ChatColor.RED + "Right-Click to force start a KoTH!");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** KoTH Starter consumable — not Supply Signal flares. */
    public boolean isKothFlare(ItemStack item) {
        if (item == null || item.getType() != Material.REDSTONE_TORCH_ON || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta.hasLore()
                && meta.getLore().contains(ChatColor.GRAY + "Consumable Event Starter.");
    }

    public ItemStack getHardpointFlare() {
        ItemStack item = new ItemStack(Material.BLAZE_POWDER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Hardpoint Starter");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Consumable Event Starter.");
        lore.add(ChatColor.GOLD + "Right-Click to force start Hardpoint!");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** Hardpoint Starter consumable — not Supply Signal flares. */
    public boolean isHardpointFlare(ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_POWDER || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta.hasLore()
                && meta.getLore().contains(ChatColor.GOLD + "Right-Click to force start Hardpoint!");
    }

    /** Splash Instant Health II (1.8 data value). */
    public ItemStack createInstantHealthSplash(int amount) {
        int amt = Math.max(1, Math.min(64, amount));
        ItemStack potion = new ItemStack(Material.POTION, amt, (short) 16421);
        ItemMeta meta = potion.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lInstant Health II"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Splash potion — heal allies fast.");
        meta.setLore(lore);
        potion.setItemMeta(meta);
        return potion;
    }


    /** Splash Jump Boost II (1.8). Always amount 1. */
    @SuppressWarnings("deprecation")
    public ItemStack createJumpBoostSplash(int amount) {
        org.bukkit.potion.Potion potion = new org.bukkit.potion.Potion(
                org.bukkit.potion.PotionType.JUMP, 2, true, false);
        ItemStack stack = potion.toItemStack(1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&a&lJump Boost II Splash"));
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Splash potion — mobility in fights.");
            meta.setLore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Drinkable Strength I — vanilla 3:00 duration. */
    @SuppressWarnings("deprecation")
    public ItemStack createStrengthIPotion3Min() {
        org.bukkit.potion.Potion potion = new org.bukkit.potion.Potion(
                org.bukkit.potion.PotionType.STRENGTH, 1, false, false);
        ItemStack stack = potion.toItemStack(1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lStrength I &7(3:00)"));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Drinkable Strength I — vanilla extended 8:00 duration. */
    @SuppressWarnings("deprecation")
    public ItemStack createStrengthIPotion8Min() {
        org.bukkit.potion.Potion potion = new org.bukkit.potion.Potion(
                org.bukkit.potion.PotionType.STRENGTH, 1, false, true);
        ItemStack stack = potion.toItemStack(1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lStrength I &7(8:00)"));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Punch II bow for MobShop mid-tier combat. */
    public ItemStack createPunchIIBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        bow.addUnsafeEnchantment(Enchantment.ARROW_KNOCKBACK, 2);
        bow.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        ItemMeta meta = bow.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lPunch II Bow"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Knock enemies back at range.");
        meta.setLore(lore);
        bow.setItemMeta(meta);
        return bow;
    }

    /** Punch III bow — premium knockback bow. */
    public ItemStack createPunchIIIBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        bow.addUnsafeEnchantment(Enchantment.ARROW_KNOCKBACK, 3);
        bow.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        ItemMeta meta = bow.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&4&lPunch III Bow"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Maximum punch — extreme knockback.");
        meta.setLore(lore);
        bow.setItemMeta(meta);
        return bow;
    }

    /** Custom Knockback III sword sold in MobShop. */
    public ItemStack createPleaseLeaveSword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.KNOCKBACK, 3);
        sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lPlease Leave"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        lore.add(ChatColor.GRAY + "Knockback III — send them flying.");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        meta.setLore(lore);
        sword.setItemMeta(meta);
        return sword;
    }

    public ItemStack createBankNote(int amount) {
        ItemStack note = new ItemStack(Material.PAPER);
        ItemMeta meta = note.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Bank Note ($" + amount + ")");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to cash in.");
        lore.add(ChatColor.YELLOW + "Redeems for $" + amount + " instantly.");
        meta.setLore(lore);
        note.setItemMeta(meta);
        NBTItem nbt = new NBTItem(note);
        nbt.setString("apex_item_type", "bank_note");
        nbt.setInteger("apex_bank_note_amount", amount);
        return nbt.getItem();
    }

    public ItemStack createXPBottle(int xpAmount) {
        ItemStack bottle = new ItemStack(Material.EXP_BOTTLE);
        ItemMeta meta = bottle.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "XP Bottle (" + xpAmount + " XP)");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to convert to Experience.");
        lore.add(ChatColor.YELLOW + "Contains " + xpAmount + " Experience Levels.");
        lore.add("");
        lore.add(ChatColor.GRAY + "Crafted via /withdrawxp");
        meta.setLore(lore);
        bottle.setItemMeta(meta);
        return bottle;
    }

    // ----- Rage Serum — Strength I chug (7:00) -----
    public ItemStack createRageSerum() {
        return createStrengthChug("rage_serum", "&c&lRage Serum", "&c", "&4", RAGE_CHUG_TICKS, (short) 8265);
    }

    /** @deprecated use {@link #createRageSerum()} */
    public ItemStack createStrengthIIICombatPotion() { return createRageSerum(); }

    // ----- Titan Stimulant — Strength I chug (5:00) -----
    public ItemStack createTitanStimulant() {
        return createStrengthChug("titan", "&6&lTitan Stimulant", "&6", "&6", TITAN_CHUG_TICKS, (short) 8201);
    }

    /** @deprecated use {@link #createTitanStimulant()} */
    public ItemStack createStrengthIIBurstPotion() { return createTitanStimulant(); }

    // ----- Apex Stim — Strength I (10:00) + Regen IV / Res III (0:45) -----
    public ItemStack createApexStim() {
        ItemStack potion = new ItemStack(Material.POTION, 1, (short) 8257);
        ItemMeta meta = potion.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&d&lApex Stim"));
        meta.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| &cStrength &c1 &7(" + formatChugClock(APEX_CHUG_TICKS) + ")"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| &dRegen 4 &7+ &eRes 3 &7(" + formatChugClock(APEX_COCKTAIL_TICKS) + ")"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Right-click to stim"));
        meta.setLore(lore);
        potion.setItemMeta(meta);
        NBTItem nbt = new NBTItem(potion);
        nbt.setString("apex_item_type", "special_potion");
        nbt.setString("apex_special_potion", "apex_stim");
        return nbt.getItem();
    }

    private ItemStack createStrengthChug(String nbtType, String name, String labelColor, String valueColor,
                                         int durationTicks, short potionData) {
        ItemStack potion = new ItemStack(Material.POTION, 1, potionData);
        ItemMeta meta = potion.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        meta.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| " + labelColor + "Strength " + valueColor + "1"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| &7Duration: &f" + formatChugClock(durationTicks)));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Right-click to chug"));
        meta.setLore(lore);
        potion.setItemMeta(meta);
        NBTItem nbt = new NBTItem(potion);
        nbt.setString("apex_item_type", "special_potion");
        nbt.setString("apex_special_potion", nbtType);
        return nbt.getItem();
    }

    private static String formatChugClock(int ticks) {
        int sec = Math.max(0, ticks / 20);
        int min = sec / 60;
        int rem = sec % 60;
        return min + ":" + (rem < 10 ? "0" : "") + rem;
    }

    /** @deprecated use {@link #createApexStim()} */
    public ItemStack createHyperPotion() { return createApexStim(); }

    public ItemStack createLoadoutVoucher(String voucherName, String voucherId) {
        ItemStack voucher = new ItemStack(Material.ARMOR_STAND);
        ItemMeta meta = voucher.getItemMeta();
        String normalizedId = voucherId.toLowerCase();
        String mappedKit = VOUCHER_KIT_MAP.getOrDefault(normalizedId, normalizedId);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&l" + voucherName + " &eLoadout Voucher"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| &7Contains a &6full loadout&7."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| &7Armor, sword & extras fly to you."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Right-click to open."));
        meta.setLore(lore);
        voucher.setItemMeta(meta);
        NBTItem nbt = new NBTItem(voucher);
        nbt.setString("apex_item_type", "loadout_voucher");
        nbt.setString("apex_voucher_id", normalizedId);
        nbt.setString("apex_voucher_kit", mappedKit);
        return nbt.getItem();
    }

    /**
     * Creates a tag voucher item that unlocks a specific chat tag when right-clicked.
     * 
     * @param tagId The tag ID to unlock (e.g. "og", "legend", "apex")
     * @param displayName The display name for the voucher (e.g. "OG Tag")
     * @return ItemStack voucher identified via NBT ({@code apex_tag_id})
     */
    public ItemStack createTagVoucher(String tagId, String displayName) {
        ItemStack voucher = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = voucher.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', 
                "&6&lAPEX &8» &e" + displayName + " &6Tag Voucher"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Unlocks the &e" + displayName + " &7tag!"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Use &f/tags &7to equip after unlocking."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m─────────────────"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &eRight-click to redeem"));
        meta.setLore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        voucher.setItemMeta(meta);
        NBTItem nbt = new NBTItem(voucher);
        nbt.setString("apex_item_type", "tag_voucher");
        nbt.setString("apex_tag_id", tagId.toLowerCase());
        return nbt.getItem();
    }

    public ItemStack createPrivateVaultUnlocker() {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "Private Vault Unlocker");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to unlock +1 private vault.");
        lore.add(ChatColor.GRAY + "Maximum total vaults: " + ChatColor.YELLOW + "6");
        meta.setLore(lore);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", "vault_unlocker");
        nbt.setInteger("apex_vault_unlock_amount", 1);
        return nbt.getItem();
    }

    public ItemStack createSpecialSetBox(String setName, int protectionLevel, int unbreakingLevel) {
        ItemStack box = new ItemStack(Material.CHEST);
        ItemMeta meta = box.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&6&l" + setName + " &eSet Box"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| &7Contains the &6" + setName + " Set&7."));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&e| &7Provides a full set of armor pieces"));
        lore.add(ChatColor.translateAlternateColorCodes('&',
                "&e| &8[P" + protectionLevel + " U" + unbreakingLevel + "]"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "&7Right-click to open."));
        meta.setLore(lore);
        box.setItemMeta(meta);
        NBTItem nbt = new NBTItem(box);
        nbt.setString("apex_item_type", "special_set_box");
        nbt.setString("apex_set_box_name", setName.toLowerCase());
        nbt.setInteger("apex_set_box_prot", protectionLevel);
        nbt.setInteger("apex_set_box_unb", unbreakingLevel);
        return nbt.getItem();
    }

    /** Spring Set Box — Protection IV, Unbreaking III */
    public ItemStack createSpringSetBox() {
        return createSpecialSetBox("Spring", 4, 3);
    }

    /** Easter Set Box — Protection IV, Unbreaking III */
    public ItemStack createEasterSetBox() {
        return createSpecialSetBox("Easter", 4, 3);
    }

    private static final Material[] SEASONAL_ARMOR_PIECES = {
            Material.DIAMOND_HELMET,
            Material.DIAMOND_CHESTPLATE,
            Material.DIAMOND_LEGGINGS,
            Material.DIAMOND_BOOTS
    };

    /** Single seasonal set piece. Known seasons use real NBT; new drops default to P4U3. */
    public ItemStack createSeasonalSetPiece(String setName, Material armorType, int protectionLevel, int unbreakingLevel) {
        SetBonus set = SetBonus.fromAlias(setName);
        if (set != null) {
            return createSetPieceInternal(set, armorType, 1, protectionLevel, unbreakingLevel);
        }

        String capitalName = setName.substring(0, 1).toUpperCase() + setName.substring(1).toLowerCase(Locale.ROOT);
        String pieceLabel = armorType.name().replace("DIAMOND_", "").toLowerCase(Locale.ROOT).replace('_', ' ');

        ItemStack armorPiece = new ItemStack(armorType);
        ItemMeta meta = armorPiece.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                "&6&l" + capitalName + " &e" + capitalizeWords(pieceLabel)));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&',
                "&7Part of the &6" + capitalName + " &7Series"));
        lore.add("");
        lore.add(ChatColor.translateAlternateColorCodes('&',
                "&e| &7Protection &f" + protectionLevel + " &8| &7Unbreaking &f" + unbreakingLevel));
        lore.add(ChatColor.translateAlternateColorCodes('&',
                "&e| &7Seasonal special armor piece"));
        meta.setLore(lore);
        armorPiece.setItemMeta(meta);

        armorPiece.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, protectionLevel);
        armorPiece.addUnsafeEnchantment(Enchantment.DURABILITY, unbreakingLevel);
        return armorPiece;
    }

    public ItemStack createRandomSeasonalSetPiece(String setName) {
        Material piece = SEASONAL_ARMOR_PIECES[ThreadLocalRandom.current().nextInt(SEASONAL_ARMOR_PIECES.length)];
        return createSeasonalSetPiece(setName, piece, 4, 3);
    }

    public ItemStack createRandomP5U5Piece() {
        Material piece = SEASONAL_ARMOR_PIECES[ThreadLocalRandom.current().nextInt(SEASONAL_ARMOR_PIECES.length)];
        return createP5U5Armor(piece);
    }

    public ItemStack createRandomP4U3Piece() {
        Material piece = SEASONAL_ARMOR_PIECES[ThreadLocalRandom.current().nextInt(SEASONAL_ARMOR_PIECES.length)];
        return createP4U3Armor(piece);
    }

    public ItemStack createP3U3Armor(Material type) {
        return namedProtArmor(type, 3, 3, "&bDiamond ");
    }

    /** Mergeable shop catch-up blade — Sharp III, not Starter-tagged. */
    public ItemStack createSharpIIISword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 3);
        ItemMeta meta = sword.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&bDiamond Sword"));
            sword.setItemMeta(meta);
        }
        return sword;
    }

    /** Mergeable shop catch-up bow — Power III. */
    public ItemStack createPowerIIIBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        bow.addUnsafeEnchantment(Enchantment.ARROW_DAMAGE, 3);
        ItemMeta meta = bow.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&bBow"));
            bow.setItemMeta(meta);
        }
        return bow;
    }

    public ItemStack createP4U3Armor(Material type) {
        return namedProtArmor(type, 4, 3, "&bDiamond ");
    }

    public ItemStack createP5U5Armor(Material type) {
        return namedProtArmor(type, 5, 5, "&b&lDiamond ");
    }

    private ItemStack namedProtArmor(Material type, int prot, int unb, String namePrefix) {
        ItemStack piece = new ItemStack(type);
        piece.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, prot);
        piece.addUnsafeEnchantment(Enchantment.DURABILITY, unb);
        ItemMeta meta = piece.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                    namePrefix + armorPieceLabel(type)));
            piece.setItemMeta(meta);
        }
        return piece;
    }

    private static String armorPieceLabel(Material type) {
        String name = type.name();
        if (name.endsWith("_HELMET")) return "Helmet";
        if (name.endsWith("_CHESTPLATE")) return "Chestplate";
        if (name.endsWith("_LEGGINGS")) return "Leggings";
        if (name.endsWith("_BOOTS")) return "Boots";
        return capitalizeWords(name.replace("DIAMOND_", "").replace("IRON_", "").replace('_', ' ').toLowerCase(Locale.ROOT));
    }

    private static String capitalizeWords(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String[] parts = raw.split(" ");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(parts[i].substring(0, 1).toUpperCase(Locale.ROOT));
            if (parts[i].length() > 1) {
                out.append(parts[i].substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return out.toString();
    }

    public ItemStack getCombatWeb(int amount) {
        ItemStack item = new ItemStack(Material.WEB, amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.RED + "Web");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-click to place.");
        lore.add(ChatColor.GRAY + "4s delay. Lasts 2s.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getRareCombatWeb(int amount) {
        ItemStack item = new ItemStack(Material.WEB, amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lWeb Field"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Places a 3x3.");
        lore.add(ChatColor.GRAY + "9s delay. Lasts 2s.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack getMysteryBook(String tier) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        String color = "&f";
        if (tier.equalsIgnoreCase("Rare")) color = "&b";
        if (tier.equalsIgnoreCase("Legendary")) color = "&6";

        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', color + "&l" + tier + " Enchantment Book"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Right-Click to reveal a random");
        lore.add(ChatColor.GRAY + tier + " tier enchantment.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** Vanilla stored-enchant book (anvil-appliable on 1.8). */
    public ItemStack createVanillaEnchantBook(Enchantment ench, int level, String name) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta raw = book.getItemMeta();
        if (!(raw instanceof EnchantmentStorageMeta)) return book;
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) raw;
        meta.addStoredEnchant(ench, level, true);
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        book.setItemMeta(meta);
        return book;
    }

    public ItemStack getSharpnessVBook() {
        return createVanillaEnchantBook(Enchantment.DAMAGE_ALL, 5, "&cSharpness V Book");
    }

    public ItemStack getProtectionIVBook() {
        return createVanillaEnchantBook(Enchantment.PROTECTION_ENVIRONMENTAL, 4, "&bProtection IV Book");
    }

    public ItemStack createRankNametag(String rank) {
        ItemStack nametag = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = nametag.getItemMeta();
        String lower = rank.toLowerCase();

        switch (lower) {
            case "serpent": meta.setDisplayName(ChatColor.GREEN + "" + ChatColor.BOLD + "SERPENT RANK (30d)"); break;
            case "vanguard": meta.setDisplayName(ChatColor.WHITE + "" + ChatColor.BOLD + "VANGUARD RANK (30d)"); break;
            case "apex": meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "APEX RANK (30d)"); break;
            default: meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + rank.toUpperCase() + " RANK (30d)"); break;
        }

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Redeemable for " + ChatColor.BOLD + rank.toUpperCase() + ChatColor.GRAY + " Rank");
        lore.add(ChatColor.YELLOW + "Duration: " + ChatColor.WHITE + "30 Days");
        lore.add("");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------------");
        lore.add(ChatColor.GRAY + "Right-click to activate!");
        meta.setLore(lore);
        nametag.setItemMeta(meta);
        return nametag;
    }

    public ItemStack createDamageSword(int percentBonus) {
        percentBonus = Math.min(getWeaponDamageCapPercent(), Math.max(0, percentBonus));
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "PvP Blade " + ChatColor.GRAY + "(+" + percentBonus + "%)");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
        lore.add(ChatColor.GRAY + "Special Ability:");
        lore.add(ChatColor.GOLD + "+" + percentBonus + "% PvP Damage");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
        meta.setLore(lore);
        sword.setItemMeta(meta);
        NBTItem nbt = new NBTItem(sword);
        nbt.setInteger("apex_pvp_damage_bonus", percentBonus);
        return nbt.getItem();
    }

    public ItemStack createDamageAxe(int percentBonus) {
        percentBonus = Math.min(getWeaponDamageCapPercent(), Math.max(0, percentBonus));
        ItemStack axe = new ItemStack(Material.DIAMOND_AXE);
        axe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5);
        axe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        ItemMeta meta = axe.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "PvP Axe "
                + ChatColor.GRAY + "(+" + percentBonus + "%)");
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
        lore.add(ChatColor.GRAY + "Special Ability:");
        lore.add(ChatColor.GOLD + "+" + percentBonus + "% PvP Damage");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------");
        meta.setLore(lore);
        axe.setItemMeta(meta);
        NBTItem nbt = new NBTItem(axe);
        nbt.setInteger("apex_pvp_damage_bonus", percentBonus);
        return nbt.getItem();
    }

    /** Synergy blade for {@link SetBonus#BLACKBEARD} (Arsenal). */
    public ItemStack createBlackbeardSword() {
        int pct = plugin.getConfig().getInt("combat-balance.synergy-weapons.blackbeard-percent", 2);
        return createSetSynergyDamageSword(
                SetBonus.BLACKBEARD.getPrimaryColor() + "&lArsenal Blade",
                SetBonus.BLACKBEARD.getAccentColor(), pct, SetBonus.BLACKBEARD);
    }

    /** Synergy blade for {@link SetBonus#IMMORTAL} (Drip). */
    public ItemStack createImmortalSword() {
        int pct = plugin.getConfig().getInt("combat-balance.synergy-weapons.immortal-percent", 2);
        return createSetSynergyDamageSword(
                SetBonus.IMMORTAL.getPrimaryColor() + "&lDrip Blade",
                SetBonus.IMMORTAL.getAccentColor(), pct, SetBonus.IMMORTAL);
    }

    public boolean isImmortalSynergyWeapon(ItemStack item) {
        return readSynergySet(item) == SetBonus.IMMORTAL;
    }

    public boolean isImmortalSynergyAxe(ItemStack item) {
        if (item == null) return false;
        String n = item.getType().name();
        return n.endsWith("_AXE") && !n.endsWith("_PICKAXE") && isImmortalSynergyWeapon(item);
    }

    public boolean isImmortalSynergyBlade(ItemStack item) {
        return item != null && item.getType().name().endsWith("_SWORD") && isImmortalSynergyWeapon(item);
    }

    public boolean isTitanSynergyWeapon(ItemStack item) {
        return readSynergySet(item) == SetBonus.ARMANDO;
    }

    private ItemStack createSetSynergyDamageSword(String displayName, String accentColor,
                                                  int percentBonus, SetBonus synergySet) {
        percentBonus = Math.min(getWeaponDamageCapPercent(), Math.max(0, percentBonus));
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', displayName));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        lore.add(ChatColor.translateAlternateColorCodes('&', accentColor + "&lLegendary Weapon"));
        lore.add("");
        lore.add(ChatColor.GRAY + "Passive:");
        lore.add(ChatColor.translateAlternateColorCodes('&',
                accentColor + "+" + percentBonus + "% &7Damage Increase"));
        lore.add("");
        lore.add(ChatColor.GRAY + "Synergy:");
        lore.add(ChatColor.translateAlternateColorCodes('&',
                accentColor + "Stacks with " + synergySet.getName()));
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        meta.setLore(lore);
        sword.setItemMeta(meta);
        NBTItem nbt = new NBTItem(sword);
        nbt.setInteger("apex_pvp_damage_bonus", percentBonus);
        nbt.setString("apex_set_synergy", synergySet.name());
        return nbt.getItem();
    }

    /** Sharp 5 axe — Arsenal synergy. */
    public ItemStack createCorsairsCleave() {
        int pct = plugin.getConfig().getInt("combat-balance.synergy-weapons.blackbeard-percent", 2);
        return createSetSynergyDamageAxe(
                SetBonus.BLACKBEARD.getPrimaryColor() + "&lArsenal Axe",
                SetBonus.BLACKBEARD.getAccentColor(), pct, SetBonus.BLACKBEARD, true);
    }

    /** Sharp 5 axe — Drip themed; does not stack with the Drip set. */
    public ItemStack createWarlordsFury() {
        int pct = plugin.getConfig().getInt("combat-balance.synergy-weapons.immortal-percent", 2);
        return createSetSynergyDamageAxe(
                SetBonus.IMMORTAL.getPrimaryColor() + "&lDrip Axe",
                SetBonus.IMMORTAL.getAccentColor(), pct, SetBonus.IMMORTAL, false);
    }

    private ItemStack createSetSynergyDamageAxe(String displayName, String accentColor,
                                                int percentBonus, SetBonus synergySet,
                                                boolean stacksWithSet) {
        percentBonus = Math.min(getWeaponDamageCapPercent(), Math.max(0, percentBonus));
        ItemStack axe = new ItemStack(Material.DIAMOND_AXE);
        axe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5);
        axe.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        ItemMeta meta = axe.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', displayName));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        lore.add(ChatColor.translateAlternateColorCodes('&', accentColor + "&lLegendary Weapon"));
        lore.add("");
        lore.add(ChatColor.GRAY + "Passive:");
        lore.add(ChatColor.translateAlternateColorCodes('&',
                accentColor + "+" + percentBonus + "% &7Damage Increase"));
        lore.add("");
        lore.add(ChatColor.GRAY + "Synergy:");
        lore.add(ChatColor.translateAlternateColorCodes('&', stacksWithSet
                ? accentColor + "Stacks with " + synergySet.getName()
                : accentColor + "Does not stack with " + synergySet.getName()));
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        meta.setLore(lore);
        axe.setItemMeta(meta);
        NBTItem nbt = new NBTItem(axe);
        nbt.setInteger("apex_pvp_damage_bonus", percentBonus);
        nbt.setString("apex_set_synergy", synergySet.name());
        return nbt.getItem();
    }

    public ItemStack createArmandosSword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DAMAGE_ALL, 5);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.DURABILITY, 3);
        sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.FIRE_ASPECT, 2);
        ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                SetBonus.ARMANDO.getPrimaryColor() + "&lTitan Blade"));
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        lore.add(ChatColor.translateAlternateColorCodes('&',
                SetBonus.ARMANDO.getAccentColor() + "&lLegendary Weapon"));
        lore.add("");
        lore.add(ChatColor.GRAY + "Passive:");
        lore.add(ChatColor.GREEN + "20% increased chance for Double Netherstar Drops");
        lore.add("");
        lore.add(ChatColor.GRAY + "Synergy:");
        lore.add(ChatColor.translateAlternateColorCodes('&',
                SetBonus.ARMANDO.getAccentColor() + "Stacks with " + SetBonus.ARMANDO.getName()));
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        meta.setLore(lore);
        sword.setItemMeta(meta);
        NBTItem nbt = new NBTItem(sword);
        nbt.setString("apex_set_synergy", SetBonus.ARMANDO.name());
        return nbt.getItem();
    }

    private static final ApexEnchant[] PREMIUM_WEAPON_CUSTOMS = {
            ApexEnchant.LIFE_LEECH,
            ApexEnchant.PLASMA,
            ApexEnchant.THUNDERSTRIKE
    };

    /** APEX crate +10% sword/axe — max-tier custom weapon enchants (see crates.yml). */
    public boolean isPremiumCrateWeaponId(String itemId) {
        return itemId != null && (
                "apex_damagesword_10".equalsIgnoreCase(itemId)
                        || "apex_damageaxe_10".equalsIgnoreCase(itemId));
    }

    /**
     * Applies max-tier custom weapon enchants (lore format matches {@link gg.theapex.core.listeners.AnvilListener}).
     */
    public ItemStack applyPremiumWeaponCustomEnchants(ItemStack weapon) {
        if (weapon == null) return null;
        String type = weapon.getType().name();
        if (!type.endsWith("_SWORD") && !type.endsWith("_AXE")) return weapon;

        ItemStack result = weapon.clone();
        ItemMeta meta = result.getItemMeta();
        if (meta == null) return result;

        List<String> enchantLines = new ArrayList<>();
        for (ApexEnchant ae : PREMIUM_WEAPON_CUSTOMS) {
            enchantLines.add(customEnchantLoreColor(ae) + ae.getDisplayName(ae.getMaxLevel()));
        }

        List<String> extra = gg.theapex.core.utils.CustomEnchantUtil.extractNonEnchantLore(result);

        List<String> newLore = new ArrayList<>(enchantLines);
        newLore.addAll(extra);
        meta.setLore(newLore);
        result.setItemMeta(meta);
        for (ApexEnchant ae : PREMIUM_WEAPON_CUSTOMS) {
            result = gg.theapex.core.utils.CustomEnchantUtil.setLevel(result, ae, ae.getMaxLevel());
        }
        return result;
    }

    private static String customEnchantLoreColor(ApexEnchant ae) {
        switch (ae.getRarityTier()) {
            case 1: return ChatColor.GREEN.toString();
            case 2: return ChatColor.YELLOW.toString();
            case 3: return ChatColor.GOLD.toString();
            default: return ChatColor.GRAY.toString();
        }
    }

    // =========================================================================
    //                                LISTENERS
    // =========================================================================

    /**
     * Block vanilla drink finish so leftover bottle data cannot overlay (or delete) stim effects.
     * Instant redeem is {@link #tryRedeemSpecialPotion}; this is the fallback if a drink still completes.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpecialPotionConsume(PlayerItemConsumeEvent e) {
        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.POTION) return;
        if (resolveSpecialPotionType(item, item.getItemMeta()) == null) return;

        e.setCancelled(true);
        Player p = e.getPlayer();
        if (stimRedeemedThisTick.contains(p.getUniqueId())) {
            p.updateInventory();
            return;
        }
        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() != Material.POTION) {
            p.updateInventory();
            return;
        }
        tryRedeemSpecialPotion(p, hand);
    }

    /**
     * Leftover Strength II / III drinks become Strength I after vanilla applies.
     * Stimulants are handled above (already Strength I).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVanillaStrengthTwoConsume(PlayerItemConsumeEvent e) {
        ItemStack item = e.getItem();
        if (!isVanillaStrengthAboveOne(item)) return;

        final Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                capStrengthToOne(p);
            }
        }, 1L);
    }

    /** Convert leftover Strength II/III bottles in hand before drink or splash throw. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeldStrengthTwoInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack hand = e.getItem();
        ItemStack converted = downgradeVanillaStrengthPotion(hand);
        if (converted != hand && converted != null) {
            e.getPlayer().setItemInHand(converted);
            e.getPlayer().updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStrengthSplash(PotionSplashEvent e) {
        ItemStack thrown = e.getPotion() != null ? e.getPotion().getItem() : null;
        if (!isVanillaStrengthAboveOne(thrown)) return;
        for (LivingEntity entity : e.getAffectedEntities()) {
            if (!(entity instanceof Player)) continue;
            final Player p = (Player) entity;
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override
                public void run() {
                    capStrengthToOne(p);
                }
            }, 1L);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickupStrengthTwo(PlayerPickupItemEvent e) {
        ItemStack stack = e.getItem().getItemStack();
        ItemStack converted = downgradeVanillaStrengthPotion(stack);
        if (converted != stack) {
            e.getItem().setItemStack(converted);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoinCapStrength(PlayerJoinEvent e) {
        final Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!p.isOnline()) return;
                convertStrengthPotionsInInventory(p);
                capStrengthToOne(p);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryStrengthTwo(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!isPotion(e.getCurrentItem()) && !isPotion(e.getCursor())) return;
        final Player p = (Player) e.getWhoClicked();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!p.isOnline()) return;
                convertStrengthPotionsInInventory(p);
            }
        });
    }

    /**
     * Loadout vouchers are armor stands. Spawn {@code use}/{@code build} deny
     * cancels the click for players (staff bypass WorldGuard), and aiming at
     * NPCs/holograms fires entity-interact instead. Redeem through both.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onLoadoutVoucherInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player p = e.getPlayer();
        ItemStack hand = e.getItem();
        if (hand == null || hand.getType() == Material.AIR) {
            hand = p.getItemInHand();
        }
        if (!tryRedeemLoadoutVoucher(p, hand)) return;

        e.setCancelled(true);
        e.setUseItemInHand(Event.Result.DENY);
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            e.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onLoadoutVoucherEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        ItemStack hand = p.getItemInHand();
        if (tryRedeemSpecialPotion(p, hand)) {
            e.setCancelled(true);
            return;
        }
        if (!tryRedeemLoadoutVoucher(p, hand)) return;
        e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player p = e.getPlayer();
        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) return;

        if (hand.getType() == Material.POTION && tryRedeemSpecialPotion(p, hand)) {
            e.setCancelled(true);
            e.setUseItemInHand(Event.Result.DENY);
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
                e.setUseInteractedBlock(Event.Result.DENY);
            }
            return;
        }

        if (!hand.hasItemMeta() || !hand.getItemMeta().hasDisplayName()) return;

        ItemMeta meta = hand.getItemMeta();
        String name = ChatColor.stripColor(meta.getDisplayName());

        // Apex Pass
        if (hand.getType() == Material.BLAZE_ROD && meta.getDisplayName().equals(ChatColor.GOLD + "" + ChatColor.BOLD + "APEX Battle Pass")) {
            e.setCancelled(true);
            handleApexPass(p, hand);
            return;
        }

        // Rank Nametag
        if (hand.getType() == Material.NAME_TAG && meta.hasLore()) {
            List<String> lore = meta.getLore();
            if (!lore.isEmpty()) {
                String line0 = ChatColor.stripColor(lore.get(0));
                if (line0.startsWith("Redeemable for ")) {
                    e.setCancelled(true);
                    String rankPart = line0.substring("Redeemable for ".length());
                    String rank = rankPart.split(" Rank")[0].trim().toLowerCase();
                    handleRankNametag(p, hand, rank);
                    return;
                }
            }
        }

        // Bank Note (STRICT LORE VALIDATION REQUIRED)
        if (hand.getType() == Material.PAPER && name.startsWith("Bank Note ($")) {
            if (!meta.hasLore() || !ChatColor.stripColor(meta.getLore().get(0)).equals("Right-click to cash in.")) return;
            e.setCancelled(true);
            handleBankNote(p, hand);
            return;
        }

        // Rename Token
        if (hand.getType() == Material.PAPER && meta.getDisplayName().equals(ChatColor.AQUA + "" + ChatColor.BOLD + "Rename Token")) {
            e.setCancelled(true);
            startRenameSession(p);
            p.sendMessage(ChatColor.YELLOW + "Now switch to the item you want to rename and chat the name!");
            return;
        }

        // Mobcoin Booster
        if (isMobcoinBooster(hand)) {
            e.setCancelled(true);
            if (plugin.getMobCoinManager() == null) {
                p.sendMessage(ChatColor.RED + "MobCoin boosters are unavailable right now.");
                return;
            }
            int seconds = getMobcoinBoosterSeconds(hand);
            consumeItem(p, hand);
            plugin.getMobCoinManager().extendPersonalBooster(p, seconds);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            return;
        }

        // 2x Kill Money Booster (personal)
        if (isKillMoneyBooster(hand)) {
            e.setCancelled(true);
            if (plugin.getKillMoneyBoosterManager() == null) {
                p.sendMessage(ChatColor.RED + "Kill-money boosters are unavailable right now.");
                return;
            }
            int seconds = getKillMoneyBoosterSeconds(hand);
            consumeItem(p, hand);
            plugin.getKillMoneyBoosterManager().activate(p, seconds);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lBooster &8» &7Kill money doubled for &e" + formatBoosterDuration(seconds) + "&7."));
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            return;
        }

        // Team Point Booster (whole team)
        if (isTeamPointBooster(hand)) {
            e.setCancelled(true);
            if (plugin.getClanBoosterManager() == null) {
                p.sendMessage(ChatColor.RED + "Boosters are unavailable right now.");
                return;
            }
            if (plugin.getClanBoosterManager().activateTeamPointBooster(p, hand)) {
                consumeItem(p, hand);
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
            }
            return;
        }

        // Team Token Booster (whole team)
        if (isTeamTokenBooster(hand)) {
            e.setCancelled(true);
            if (plugin.getClanBoosterManager() == null) {
                p.sendMessage(ChatColor.RED + "Boosters are unavailable right now.");
                return;
            }
            if (plugin.getClanBoosterManager().activateTeamTokenBooster(p, hand)) {
                consumeItem(p, hand);
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
            }
            return;
        }

        // KoTH Flare
        if (isKothFlare(hand)) {
            e.setCancelled(true);
            if (plugin.getKothManager().isRunning()) {
                p.sendMessage(ChatColor.RED + "A KoTH is already running!");
                return;
            }
            consumeItem(p, hand);
            plugin.getKothManager().startKoth();
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&', "&6&lKing of The Hill &8» &e" + p.getName() + " &7used a &6KoTH Starter &7to force start KoTH!"));
            p.playSound(p.getLocation(), Sound.FIREWORK_LAUNCH, 1f, 1f);
            return;
        }

        // Hardpoint Flare
        if (isHardpointFlare(hand)) {
            e.setCancelled(true);
            if (plugin.getHardpointManager() == null) {
                p.sendMessage(ApexTypography.channelLine("HARDPOINT",
                        "&cUnavailable right now."));
                return;
            }
            if (plugin.getHardpointManager().isActive()) {
                p.sendMessage(ApexTypography.channelLine("HARDPOINT",
                        "&cA Hardpoint is already live."));
                return;
            }
            consumeItem(p, hand);
            plugin.getHardpointManager().startEvent(p);
            Bukkit.broadcastMessage(ApexTypography.channelLine("HARDPOINT",
                    "&e" + p.getName() + " &7used a Hardpoint Starter"));
            p.playSound(p.getLocation(), Sound.FIREWORK_LAUNCH, 1f, 1f);
            return;
        }


        // Mystery Books
        if (hand.getType() == Material.BOOK && name.contains("Enchantment Book")) {
            e.setCancelled(true);
            int tierInt = 1;
            if (name.contains("Rare")) tierInt = 2;
            if (name.contains("Legendary")) tierInt = 3;

            consumeItem(p, hand);
            ItemStack book = plugin.getEnchantManager().getCustomBook(tierInt);
            if (p.getInventory().firstEmpty() != -1) {
                p.getInventory().addItem(book);
            } else {
                p.getWorld().dropItemNaturally(p.getLocation(), book);
                p.sendMessage(ChatColor.RED + "Inventory full! Book dropped.");
            }
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            p.sendMessage(ChatColor.GREEN + "You revealed a Tier " + tierInt + " Custom Book!");
            return;
        }

        // Class Unlocker
        if (hand.getType() == Material.MAGMA_CREAM && name.endsWith("Class Unlock")) {
            e.setCancelled(true);
            String className = name.split(" ")[0];
            handleClassUnlock(p, hand, className);
            return;
        }

        // XP bottles — handled by XPBottleListener (must block vanilla throw separately)

        // Private vault unlocker
        if (hand.getType() == Material.PAPER && meta.hasLore()) {
            boolean isUnlocker = false;
            try {
                NBTItem nbt = new NBTItem(hand);
                isUnlocker = "vault_unlocker".equalsIgnoreCase(nbt.getString("apex_item_type"));
            } catch (Exception ignored) {}
            if (!isUnlocker && meta.getLore().contains(ChatColor.DARK_GRAY + "VaultUnlocker:+1")) {
                isUnlocker = true;
            }

            if (isUnlocker) {
                e.setCancelled(true);
                if (grantVaultUnlock(p)) {
                    consumeItem(p, hand);
                    p.sendMessage(ChatColor.GREEN + "Unlocked +1 private vault access.");
                    p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.4f);
                } else {
                    p.sendMessage(ChatColor.RED + "You already have max private vaults unlocked.");
                    p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                }
                return;
            }
        }

        // Special set boxes
        if (hand.getType() == Material.CHEST && meta.hasLore()) {
            try {
                NBTItem nbt = new NBTItem(hand);
                if ("special_set_box".equalsIgnoreCase(nbt.getString("apex_item_type"))) {
                    String setName = nbt.getString("apex_set_box_name");
                    int prot = nbt.getInteger("apex_set_box_prot");
                    int unbreaking = nbt.getInteger("apex_set_box_unb");
                    if (setName != null && !setName.isEmpty() && prot > 0 && unbreaking > 0) {
                        e.setCancelled(true);
                        final String finalSetName = setName;
                        final int finalProt = prot;
                        final int finalUnb = unbreaking;
                        consumeItem(p, hand);
                        playSetBoxAnimation(p);
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (!p.isOnline()) return;
                            grantSeasonalArmorSet(p, finalSetName, finalProt, finalUnb);
                            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                                    "&8» &6&l" + finalSetName + " Set &7armor pieces &edelivered&7!"));
                            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                                    "&6" + p.getName() + " &7opened the &6&l" + finalSetName + " Set Box&7!"));
                        }, 18L);
                        return;
                    }
                }
            } catch (Exception ignored) {}

            String setBoxData = null;
            for (String line : meta.getLore()) {
                if (ChatColor.stripColor(line).startsWith("SpecialSetBox:")) {
                    setBoxData = ChatColor.stripColor(line);
                    break;
                }
            }

            if (setBoxData != null) {
                String payload = setBoxData.substring("SpecialSetBox:".length());
                String[] parts = payload.split(":");
                if (parts.length != 3) {
                    p.sendMessage(ChatColor.RED + "Invalid set box data.");
                    return;
                }

                String setName = parts[0];
                int prot;
                int unbreaking;
                try {
                    prot = Integer.parseInt(parts[1]);
                    unbreaking = Integer.parseInt(parts[2]);
                } catch (NumberFormatException ex) {
                    p.sendMessage(ChatColor.RED + "Invalid set box enchant values.");
                    return;
                }

                e.setCancelled(true);
                final String finalSetName2 = setName;
                final int finalProt2 = prot;
                final int finalUnb2 = unbreaking;
                consumeItem(p, hand);
                playSetBoxAnimation(p);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!p.isOnline()) return;
                    grantSeasonalArmorSet(p, finalSetName2, finalProt2, finalUnb2);
                    p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            "&8» &6&l" + finalSetName2 + " Set &7armor pieces &edelivered&7!"));
                    Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                            "&6" + p.getName() + " &7opened the &6&l" + finalSetName2 + " Set Box&7!"));
                }, 18L);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        ItemStack module = e.getCursor();
        ItemStack weapon = e.getCurrentItem();

        if (isEnchantRemovalToken(module)) {
            if (e.getClickedInventory() == null
                    || !e.getClickedInventory().equals(p.getInventory())) {
                return;
            }
            // Allow placing the token into empty slots / rearranging inventory.
            if (weapon == null || weapon.getType() == Material.AIR) {
                return;
            }
            e.setCancelled(true);

            if (weapon.getType() == Material.ENCHANTED_BOOK
                    || isEnchantRemovalToken(weapon)
                    || !gg.theapex.core.gui.EnchantRemovalGUI.hasRemovableEnchants(weapon)) {
                p.sendMessage(ChatUtil.channel("Enchant") + ChatUtil.color("&cThat item has no enchants to remove."));
                return;
            }

            final int slot = e.getSlot();
            if (module.getAmount() > 1) {
                module.setAmount(module.getAmount() - 1);
            } else {
                e.setCursor(new ItemStack(Material.AIR));
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) {
                    return;
                }
                ItemStack live = p.getInventory().getItem(slot);
                if (live == null || !gg.theapex.core.gui.EnchantRemovalGUI.hasRemovableEnchants(live)) {
                    Map<Integer, ItemStack> left = p.getInventory().addItem(createEnchantRemovalToken());
                    left.values().forEach(stack ->
                            p.getWorld().dropItemNaturally(p.getLocation(), stack));
                    p.sendMessage(ChatUtil.channel("Enchant") + ChatUtil.color("&cThat item has no enchants to remove."));
                    return;
                }
                if (plugin.getEnchantRemovalGUI() != null) {
                    plugin.getEnchantRemovalGUI().open(p, slot, live);
                } else {
                    Map<Integer, ItemStack> left = p.getInventory().addItem(createEnchantRemovalToken());
                    left.values().forEach(stack ->
                            p.getWorld().dropItemNaturally(p.getLocation(), stack));
                }
            });
            return;
        }

        if (module != null && module.getType() == Material.NAME_TAG && module.hasItemMeta() &&
                ChatColor.stripColor(module.getItemMeta().getDisplayName()).equals("StatTrak™ Module")) {

            if (weapon != null && isValidWeapon(weapon.getType())) {
                e.setCancelled(true);

                ItemMeta meta = weapon.getItemMeta();
                List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();

                if (hasStatTrak(weapon)) {
                    p.sendMessage(ChatColor.RED + "Weapon already has StatTrak™!");
                    return;
                }

                appendStatTrakLore(lore);
                meta.setLore(lore);
                weapon.setItemMeta(meta);

                if (module.getAmount() > 1) {
                    module.setAmount(module.getAmount() - 1);
                } else {
                    e.setCursor(new ItemStack(Material.AIR)); // SAFE CURSOR WIPE
                }

                p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 2f);
                p.sendMessage(ChatColor.GOLD + "✓ StatTrak™ Module applied!");

                Bukkit.getScheduler().runTask(plugin, p::updateInventory);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        if (renameSessions.remove(uuid)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> handleRename(e.getPlayer(), e.getMessage()));
        }
    }

    // =========================================================================
    //                                LOGIC
    // =========================================================================

    private void handleRankNametag(Player p, ItemStack hand, String rank) {
        if (!rank.matches("^[a-zA-Z0-9_]+$")) {
            p.sendMessage(ChatColor.RED + "Invalid rank data on nametag.");
            return;
        }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + p.getName() + " parent addtemp " + rank + " 30d replace");
        consumeItem(p, hand);
        p.sendMessage(ChatColor.GREEN + "§a✦ Redeemed §6" + rank.toUpperCase() + " §aRank for 30 Days!");
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
        Bukkit.broadcastMessage(ChatColor.GRAY + "§7" + p.getName() + " §6redeemed §l" + rank.toUpperCase() + "§6 (30d)!");
    }

    private void handleApexPass(Player p, ItemStack hand) {
        UUID uuid = p.getUniqueId();
        if (plugin.getPlayerDataManager().hasApexPlus(uuid)) {
            p.sendMessage(ChatColor.RED + "You already own APEX Pass!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }
        consumeItem(p, hand);
        plugin.getPlayerDataManager().setApexPlus(uuid, true);
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------\n&6&l  CONGRATULATIONS!\n&e  You have unlocked &lAPEX+ PASS\n&7  Type &e/pass &7to claim rewards!\n&8&m----------------------------"));
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
    }

    private void handleClassUnlock(Player p, ItemStack hand, String className) {
        if (!className.matches("^[a-zA-Z0-9_]+$")) {
            p.sendMessage(ChatColor.RED + "Invalid class unlocker.");
            return;
        }
        String permissionNode = "apex.class." + className.toLowerCase();
        if (p.hasPermission(permissionNode)) {
            p.sendMessage(ChatColor.RED + "You already have the " + className + " class unlocked!");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }
        consumeItem(p, hand);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + p.getName() + " permission set " + permissionNode + " true");
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6&lUNLOCKED! &eYou now have access to the &6" + className + " &eclass."));
        p.playSound(p.getLocation(), Sound.WITHER_SHOOT, 0.5f, 1.5f);
    }

    public boolean isRenameSession(Player p) {
        return renameSessions.contains(p.getUniqueId());
    }

    public void startRenameSession(Player p) {
        if (renameSessions.contains(p.getUniqueId())) {
            p.sendMessage(ChatColor.RED + "Already renaming!");
            return;
        }
        renameSessions.add(p.getUniqueId());
        p.sendMessage(ChatColor.GREEN + "✓ Hold your target item and type its new name in chat!");
        p.sendMessage(ChatColor.GRAY + "(& codes work) Type 'cancel' to abort.");
    }

    public void handleRename(Player p, String msg) {
        if (msg.trim().equalsIgnoreCase("cancel")) {
            p.sendMessage(ChatColor.RED + "Rename cancelled.");
            return;
        }

        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            p.sendMessage(ChatColor.RED + "Hold the item you want to rename!");
            return;
        }

        if (isRenameProtected(hand)) {
            p.sendMessage(ChatColor.RED + "That item cannot be renamed.");
            renameSessions.add(p.getUniqueId());
            return;
        }

        if (!takeRenameToken(p)) {
            p.sendMessage(ChatColor.RED + "No Rename Token found in your inventory!");
            return;
        }

        // getItemMeta() always returns a usable meta for any non-AIR item;
        // hasItemMeta() only checks for *custom* meta so must NOT be used as a gate here.
        ItemMeta meta = hand.getItemMeta();
        if (meta == null) {
            p.sendMessage(ChatColor.RED + "That item cannot be renamed.");
            return;
        }
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', msg));
        hand.setItemMeta(meta);
        p.sendMessage(ChatColor.GREEN + "✓ Item renamed to: " + ChatColor.translateAlternateColorCodes('&', msg));
        p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.2f);
    }

    private boolean takeRenameToken(Player p) {
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item != null && item.getType() == Material.PAPER && item.hasItemMeta() &&
                    item.getItemMeta().hasDisplayName() &&
                    item.getItemMeta().getDisplayName().equals(ChatColor.AQUA + "" + ChatColor.BOLD + "Rename Token")) {

                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    p.getInventory().setItem(i, new ItemStack(Material.AIR)); // SAFE WIPE
                }
                p.updateInventory();
                return true;
            }
        }
        return false;
    }

    private void handleBankNote(Player p, ItemStack hand) {
        String name = ChatColor.stripColor(hand.getItemMeta().getDisplayName());
        try {
            String amountStr = name.split("\\$")[1].replace(")", "").trim();
            int amount = Integer.parseInt(amountStr.split(" ")[0]);
            plugin.getEconomyManager().deposit(p, amount);
            consumeItem(p, hand);
            p.sendMessage(ChatColor.GREEN + "✓ Cashed $" + amount + " Bank Note!");
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        } catch (Exception ex) {
            p.sendMessage(ChatColor.RED + "Invalid Bank Note data.");
        }
    }

    private void grantSeasonalArmorSet(Player p, String setName, int protectionLevel, int unbreakingLevel) {
        Material[] pieces = {
                Material.DIAMOND_HELMET,
                Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_BOOTS
        };

        SetBonus set = SetBonus.fromAlias(setName);
        for (int i = 0; i < pieces.length; i++) {
            ItemStack armorPiece;
            if (set != null) {
                armorPiece = createSetPieceInternal(set, pieces[i], 1, protectionLevel, unbreakingLevel);
            } else {
                String capitalName = setName.substring(0, 1).toUpperCase() + setName.substring(1).toLowerCase();
                armorPiece = createSeasonalSetPiece(capitalName, pieces[i], protectionLevel, unbreakingLevel);
            }

            if (p.getInventory().firstEmpty() != -1) {
                p.getInventory().addItem(armorPiece);
            } else {
                p.getWorld().dropItemNaturally(p.getLocation(), armorPiece);
            }
        }
    }

    private boolean isValidWeapon(Material type) {
        String name = type.name();
        return name.endsWith("_SWORD") || name.endsWith("_AXE") || type == Material.BOW;
    }

    /** Instant stim redeem. Returns true when this click was a special potion (consumed or blocked). */
    private boolean tryRedeemSpecialPotion(Player p, ItemStack hand) {
        if (p == null || hand == null || hand.getType() != Material.POTION) return false;
        ItemMeta meta = hand.hasItemMeta() ? hand.getItemMeta() : null;
        String potionType = resolveSpecialPotionType(hand, meta);
        if (potionType == null) return false;

        UUID uuid = p.getUniqueId();
        if (stimRedeemedThisTick.contains(uuid)) return true;
        stimRedeemedThisTick.add(uuid);
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                stimRedeemedThisTick.remove(uuid);
            }
        });

        String blocked = stimBlockedReason(p);
        if (blocked != null) {
            p.sendMessage(blocked);
            p.updateInventory();
            return true;
        }

        long now = System.currentTimeMillis();
        long cooldownUntil = specialPotionCooldowns.getOrDefault(uuid, 0L);
        if (cooldownUntil > now) {
            long left = (cooldownUntil - now + 999L) / 1000L;
            p.sendMessage(ChatColor.RED + "Special potions are on cooldown for " + left + "s.");
            p.updateInventory();
            return true;
        }

        applySpecialPotionEffects(p, potionType);
        specialPotionCooldowns.put(uuid, now + SPECIAL_POTION_COOLDOWN_MS);
        consumeItem(p, hand);
        stripVanillaDrinkEffects(p, potionType);
        return true;
    }

    private static boolean isApexStimType(String potionType) {
        return "hyper".equals(potionType) || "apex_stim".equals(potionType);
    }

    private String resolveSpecialPotionType(ItemStack item, ItemMeta meta) {
        try {
            NBTItem nbt = new NBTItem(item);
            if ("special_potion".equalsIgnoreCase(nbt.getString("apex_item_type"))) {
                String type = nbt.getString("apex_special_potion");
                // New names
                if ("rage_serum".equals(type) || "titan".equals(type) || "apex_stim".equals(type)) return type;
                // Legacy NBT names (backward compat)
                if ("strength3".equals(type) || "strength2".equals(type) || "hyper".equals(type)) return type;
            }
        } catch (Exception ignored) {}

        // Legacy lore fallback
        if (meta != null && meta.hasLore()) {
            List<String> lore = meta.getLore();
            if (lore.contains(ChatColor.DARK_GRAY + "SpecialPotion:strength3")) return "strength3";
            if (lore.contains(ChatColor.DARK_GRAY + "SpecialPotion:strength2")) return "strength2";
            if (lore.contains(ChatColor.DARK_GRAY + "SpecialPotion:hyper")) return "hyper";
        }
        return null;
    }

    private void applySpecialPotionEffects(Player p, String potionType) {
        int ticks = chugTicksFor(potionType);
        if (ticks <= 0) return;
        applyStimulantEffect(p, PotionEffectType.INCREASE_DAMAGE, 0, ticks);
        if (isApexStimType(potionType)) {
            applyStimulantEffect(p, PotionEffectType.REGENERATION, 3, APEX_COCKTAIL_TICKS);
            applyStimulantEffect(p, PotionEffectType.DAMAGE_RESISTANCE, 2, APEX_COCKTAIL_TICKS);
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8[&d&lApex Stim&8] &dRegen IV &7+ &eRes III &7for &f" + formatChugClock(APEX_COCKTAIL_TICKS)
                            + "&7, &cStrength I &7for &f" + formatChugClock(ticks) + "&7."));
        } else if ("strength3".equals(potionType) || "rage_serum".equals(potionType)) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8[&c&lRage Serum&8] &cStrength I &7for &f" + formatChugClock(ticks) + "&7."));
        } else {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8[&6&lTitan Stimulant&8] &6Strength I &7for &f" + formatChugClock(ticks) + "&7."));
        }
        p.playSound(p.getLocation(), Sound.DRINK, 1f, 1.0f);
    }

    private static int chugTicksFor(String potionType) {
        if ("strength3".equals(potionType) || "rage_serum".equals(potionType)) return RAGE_CHUG_TICKS;
        if ("hyper".equals(potionType) || "apex_stim".equals(potionType)) return APEX_CHUG_TICKS;
        if ("strength2".equals(potionType) || "titan".equals(potionType)) return TITAN_CHUG_TICKS;
        return 0;
    }

    /**
     * Vanilla bottle data still applies a 3:00 Strength or Regen overlay.
     * Re-assert stim effects next tick. Leftover Apex bottles used to lose Regen / Res here.
     */
    private void stripVanillaDrinkEffects(Player p, final String potionType) {
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || isInStrippedCombatMode(p)) {
                    if (p.isOnline()) clearStimulantState(p.getUniqueId());
                    return;
                }
                int ticks = chugTicksFor(potionType);
                if (ticks > 0) {
                    applyStimulantEffect(p, PotionEffectType.INCREASE_DAMAGE, 0, ticks);
                }
                if (isApexStimType(potionType)) {
                    applyStimulantEffect(p, PotionEffectType.REGENERATION, 3, APEX_COCKTAIL_TICKS);
                    applyStimulantEffect(p, PotionEffectType.DAMAGE_RESISTANCE, 2, APEX_COCKTAIL_TICKS);
                    p.removePotionEffect(PotionEffectType.SLOW);
                }
            }
        }, 1L);
    }

    /** Vanilla Strength II/III drink or splash. Stimulants are not this. */
    private boolean isVanillaStrengthAboveOne(ItemStack item) {
        if (item == null || item.getType() != Material.POTION) return false;
        ItemMeta meta = item.hasItemMeta() ? item.getItemMeta() : null;
        if (resolveSpecialPotionType(item, meta) != null) return false;
        short data = item.getDurability();
        if (data == 8233 || data == 16425) return true;
        try {
            Potion potion = Potion.fromItemStack(item);
            return potion != null
                    && potion.getType() == PotionType.STRENGTH
                    && potion.getLevel() > 1;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Leftover Strength II/III bottles become Strength I (same splash / extended flags).
     * Returns the same instance when no change is needed.
     */
    public ItemStack downgradeVanillaStrengthPotion(ItemStack item) {
        if (!isVanillaStrengthAboveOne(item)) return item;
        boolean splash = false;
        boolean extended = false;
        try {
            Potion old = Potion.fromItemStack(item);
            if (old != null) {
                splash = old.isSplash();
                try {
                    extended = old.hasExtendedDuration();
                } catch (IllegalArgumentException ignored) {
                    extended = false;
                }
            } else {
                splash = item.getDurability() >= 16384;
            }
        } catch (Exception ignored) {
            splash = item.getDurability() >= 16384;
        }
        Potion neu = new Potion(PotionType.STRENGTH, 1, splash, extended);
        ItemStack out = neu.toItemStack(item.getAmount());
        if (item.hasItemMeta()) {
            ItemMeta src = item.getItemMeta();
            ItemMeta dest = out.getItemMeta();
            if (src != null && dest != null && src.hasDisplayName()) {
                dest.setDisplayName(src.getDisplayName());
                out.setItemMeta(dest);
            }
        }
        return out;
    }

    /** Strength never applies above I. Amplifier 1+ becomes amplifier 0 for the remaining duration. */
    public void capStrengthToOne(LivingEntity entity) {
        if (entity == null) return;
        PotionEffect effect = getCurrentEffect(entity, PotionEffectType.INCREASE_DAMAGE);
        if (effect == null || effect.getAmplifier() < 1) return;
        entity.removePotionEffect(PotionEffectType.INCREASE_DAMAGE);
        entity.addPotionEffect(new PotionEffect(
                PotionEffectType.INCREASE_DAMAGE,
                effect.getDuration(),
                0,
                effect.isAmbient()), true);
    }

    private void convertStrengthPotionsInInventory(Player p) {
        if (p == null || !p.isOnline()) return;
        PlayerInventory inv = p.getInventory();
        ItemStack[] contents = inv.getContents();
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack next = downgradeVanillaStrengthPotion(contents[i]);
            if (next != contents[i]) {
                contents[i] = next;
                changed = true;
            }
        }
        if (changed) inv.setContents(contents);

        ItemStack[] armor = inv.getArmorContents();
        boolean armorChanged = false;
        for (int i = 0; i < armor.length; i++) {
            ItemStack next = downgradeVanillaStrengthPotion(armor[i]);
            if (next != armor[i]) {
                armor[i] = next;
                armorChanged = true;
            }
        }
        if (armorChanged) inv.setArmorContents(armor);

        ItemStack cursor = p.getItemOnCursor();
        ItemStack convertedCursor = downgradeVanillaStrengthPotion(cursor);
        if (convertedCursor != cursor) {
            p.setItemOnCursor(convertedCursor);
        }
    }

    private static boolean isPotion(ItemStack item) {
        return item != null && item.getType() == Material.POTION;
    }

    /**
     * Applies stimulant effects in an overlap-safe way:
     * - captures the pre-stimulant effect once,
     * - avoids weaker stimulants downgrading stronger active ones,
     * - restores old effects when the final active stimulant window ends.
     */
    private void applyStimulantEffect(Player player, PotionEffectType type, int amplifier, int durationTicks) {
        if (player == null || !player.isOnline() || player.isDead() || isInStrippedCombatMode(player)) {
            if (player != null) clearStimulantState(player.getUniqueId());
            return;
        }
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        long expiresAt = now + (durationTicks * 50L);

        Map<PotionEffectType, EffectSnapshot> baselineMap =
                stimulantBaselines.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        Map<PotionEffectType, ActiveStimEffect> activeMap =
                activeStimEffects.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());

        // Capture baseline exactly once per type while any stimulant override is active.
        baselineMap.computeIfAbsent(type, t -> snapshotCurrentEffect(player, type));

        ActiveStimEffect current = activeMap.get(type);
        if (current != null && current.expiresAtMs > now) {
            if (current.amplifier > amplifier) {
                return; // weaker stimulant should not lower a currently stronger stimulant effect
            }
            if (current.amplifier == amplifier && current.expiresAtMs >= expiresAt) {
                return; // no improvement in amp or duration
            }
        }

        String token = UUID.randomUUID().toString();
        activeMap.put(type, new ActiveStimEffect(amplifier, expiresAt, token));
        player.addPotionEffect(new PotionEffect(type, durationTicks, amplifier), true);

        long delay = Math.max(1L, durationTicks + 2L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> restoreStimulantBaseline(player, type, token), delay);
    }

    private String stimBlockedReason(Player p) {
        if (p == null) return null;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(p)) {
            return ChatUtil.color("&6&lSTIM &8» &cNot in a duel.");
        }
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isInTournament(p)) {
            return ChatUtil.color("&6&lSTIM &8» &cNot in a tournament.");
        }
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(p)
                && !plugin.getEventManager().isServerLmsEvent()) {
            return ChatUtil.color("&6&lSTIM &8» &cNot in a mini game.");
        }
        return null;
    }

    private boolean isInStrippedCombatMode(Player player) {
        if (player == null) return false;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(player)) return true;
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isInTournament(player)) return true;
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(player)
                && !plugin.getEventManager().isServerLmsEvent()) return true;
        return false;
    }

    private EffectSnapshot snapshotCurrentEffect(Player player, PotionEffectType type) {
        PotionEffect existing = getCurrentEffect(player, type);
        if (existing == null) return EffectSnapshot.none();
        return EffectSnapshot.of(existing.getAmplifier(), existing.getDuration(), System.currentTimeMillis());
    }

    private PotionEffect getCurrentEffect(LivingEntity entity, PotionEffectType type) {
        for (PotionEffect effect : entity.getActivePotionEffects()) {
            if (effect.getType().equals(type)) return effect;
        }
        return null;
    }

    private void restoreStimulantBaseline(Player player, PotionEffectType type, String token) {
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        Map<PotionEffectType, ActiveStimEffect> activeMap = activeStimEffects.get(uuid);
        if (activeMap == null) return;

        ActiveStimEffect active = activeMap.get(type);
        if (active == null || !active.token.equals(token)) {
            return; // stale task from prior overlap window
        }

        if (isInStrippedCombatMode(player)) {
            clearStimulantState(uuid);
            return;
        }

        activeMap.remove(type);
        if (activeMap.isEmpty()) activeStimEffects.remove(uuid);

        Map<PotionEffectType, EffectSnapshot> baselineMap = stimulantBaselines.get(uuid);
        if (baselineMap == null) return;
        EffectSnapshot baseline = baselineMap.remove(type);
        if (baselineMap.isEmpty()) stimulantBaselines.remove(uuid);
        if (baseline == null || !baseline.present) return;

        long elapsedMs = System.currentTimeMillis() - baseline.capturedAtMs;
        int remainingTicks = (int) Math.max(0L, baseline.originalDurationTicks - (elapsedMs / 50L));
        if (remainingTicks > 0) {
            int amp = baseline.amplifier;
            if (type.equals(PotionEffectType.INCREASE_DAMAGE) && amp > 0) amp = 0;
            player.addPotionEffect(new PotionEffect(type, remainingTicks, amp), true);
        } else {
            player.removePotionEffect(type);
        }
    }

    private static final class ActiveStimEffect {
        private final int amplifier;
        private final long expiresAtMs;
        private final String token;

        private ActiveStimEffect(int amplifier, long expiresAtMs, String token) {
            this.amplifier = amplifier;
            this.expiresAtMs = expiresAtMs;
            this.token = token;
        }
    }

    private static final class EffectSnapshot {
        private final boolean present;
        private final int amplifier;
        private final int originalDurationTicks;
        private final long capturedAtMs;

        private EffectSnapshot(boolean present, int amplifier, int originalDurationTicks, long capturedAtMs) {
            this.present = present;
            this.amplifier = amplifier;
            this.originalDurationTicks = originalDurationTicks;
            this.capturedAtMs = capturedAtMs;
        }

        private static EffectSnapshot none() {
            return new EffectSnapshot(false, 0, 0, 0L);
        }

        private static EffectSnapshot of(int amplifier, int durationTicks, long capturedAtMs) {
            return new EffectSnapshot(true, amplifier, durationTicks, capturedAtMs);
        }
    }

    private String resolveVoucherKit(ItemStack item, String loreVoucherId) {
        try {
            NBTItem nbt = new NBTItem(item);
            if ("loadout_voucher".equalsIgnoreCase(nbt.getString("apex_item_type"))) {
                String voucherId = nbt.getString("apex_voucher_id");
                String mapped = nbt.getString("apex_voucher_kit");
                if (voucherId != null && voucherId.equalsIgnoreCase(loreVoucherId) && mapped != null) {
                    return VOUCHER_KIT_MAP.getOrDefault(voucherId.toLowerCase(), mapped.toLowerCase());
                }
            }
        } catch (Exception ignored) {}
        return VOUCHER_KIT_MAP.get(loreVoucherId.toLowerCase());
    }

    /**
     * @return true if this is a loadout voucher (caller should cancel the click)
     */
    private boolean tryRedeemLoadoutVoucher(Player p, ItemStack hand) {
        if (p == null || hand == null || hand.getType() != Material.ARMOR_STAND) return false;

        boolean isVoucher = false;
        String voucherId = null;
        String mappedKit = null;

        try {
            NBTItem nbtCheck = new NBTItem(hand);
            if ("loadout_voucher".equalsIgnoreCase(nbtCheck.getString("apex_item_type"))) {
                isVoucher = true;
                voucherId = nbtCheck.getString("apex_voucher_id");
                mappedKit = VOUCHER_KIT_MAP.getOrDefault(
                        voucherId != null ? voucherId.toLowerCase() : "",
                        nbtCheck.getString("apex_voucher_kit"));
            }
        } catch (Exception ignored) {}

        ItemMeta meta = hand.hasItemMeta() ? hand.getItemMeta() : null;
        if (!isVoucher && meta != null && meta.hasLore()) {
            for (String line : meta.getLore()) {
                String stripped = ChatColor.stripColor(line);
                if (stripped.startsWith("LoadoutVoucher:")) {
                    isVoucher = true;
                    voucherId = stripped.substring("LoadoutVoucher:".length()).trim().toLowerCase();
                    mappedKit = VOUCHER_KIT_MAP.get(voucherId);
                    break;
                }
            }
        }

        if (!isVoucher) return false;

        UUID uuid = p.getUniqueId();
        if (!voucherRedeemedThisTick.add(uuid)) return true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> voucherRedeemedThisTick.remove(uuid), 2L);

        if (voucherId == null || !voucherId.matches("^[a-z0-9_]+$")) {
            p.sendMessage(ChatColor.RED + "Invalid voucher data.");
            return true;
        }
        if (mappedKit == null) {
            p.sendMessage(ChatColor.RED + "This voucher is no longer valid.");
            return true;
        }

        final String finalKit = mappedKit;
        final String finalVoucherId = voucherId;
        String rawName = (meta != null && meta.hasDisplayName()) ? meta.getDisplayName() : "Loadout Voucher";
        final String displayName = ChatColor.stripColor(rawName);

        if (!plugin.getKitManager().canRedeemVoucherKit(p, finalKit)) {
            p.sendMessage(ChatColor.RED + "This voucher references an unknown kit. Contact staff for a refund.");
            return true;
        }

        consumeItem(p, hand);
        playVoucherAnimation(p);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            boolean redeemed = plugin.getKitManager().claimVoucherKit(p, finalKit);
            if (!redeemed) {
                try {
                    String refundName = displayName.replace(" Loadout Voucher", "");
                    ItemStack refund = createLoadoutVoucher(refundName, finalVoucherId);
                    if (refund != null) {
                        Map<Integer, ItemStack> leftover = p.getInventory().addItem(refund);
                        for (ItemStack left : leftover.values()) {
                            p.getWorld().dropItemNaturally(p.getLocation(), left);
                        }
                    }
                } catch (Exception ignored) {}
                p.sendMessage(ChatColor.RED + "Could not redeem voucher right now — your voucher has been refunded.");
                return;
            }
            p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&8» &6&l" + displayName + " &7has been &eopened&7!"));
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6" + p.getName() + " &7claimed a &6&l" + displayName + "&7!"));
        }, 15L);
        return true;
    }

    /**
     * Plays cinematic audio for the Loadout Voucher opening sequence.
     * Sound 1 (0t)  – chest lid creaking open
     * Sound 2 (10t) – small blast as contents burst out
     * Sound 3 (20t) – triumphant level-up + firework launch
     */
    private void playVoucherAnimation(Player p) {
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 0.7f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            p.playSound(p.getLocation(), Sound.EXPLODE, 0.5f, 1.8f);
        }, 10L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
            p.playSound(p.getLocation(), Sound.FIREWORK_LAUNCH, 0.8f, 1.2f);
        }, 20L);
    }

    /** Plays cinematic audio for the Special Set Box opening sequence. */
    private void playSetBoxAnimation(Player p) {
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 0.6f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            p.playSound(p.getLocation(), Sound.EXPLODE, 0.4f, 1.6f);
            p.playSound(p.getLocation(), Sound.FIREWORK_BLAST2, 0.6f, 1.0f);
        }, 12L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        }, 22L);
    }

    private boolean grantVaultUnlock(Player player) {
        int total = plugin.getVaultManager().getTotalUnlockedVaults(player);
        if (total >= 6) return false;

        // First missing bonus permission node grants +1.
        for (int i = 1; i <= 6; i++) {
            String perm = "apex.vault.bonus." + i;
            if (!player.hasPermission(perm)) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        "lp user " + player.getName() + " permission set " + perm + " true");
                return true;
            }
        }
        return false;
    }

    private void consumeItem(Player p, ItemStack item) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
            p.setItemInHand(item);
        } else {
            p.setItemInHand(new ItemStack(Material.AIR)); // PREVENTS 1.8 GHOST ITEMS
        }
        Bukkit.getScheduler().runTask(plugin, p::updateInventory); // PREVENTS DESYNC
    }

    public boolean hasStatTrak(ItemStack weapon) {
        if (weapon == null || !weapon.hasItemMeta() || !weapon.getItemMeta().hasLore()) return false;
        for (String line : weapon.getItemMeta().getLore()) {
            String stripped = ChatColor.stripColor(line);
            if (stripped == null) continue;
            if (stripped.startsWith("Kills:") || stripped.startsWith("StatTrak™ Kills:")) return true;
        }
        return false;
    }

    public int getStatTrakKillCount(ItemStack weapon) {
        if (weapon == null || !weapon.hasItemMeta() || !weapon.getItemMeta().hasLore()) return -1;
        for (String line : weapon.getItemMeta().getLore()) {
            Integer parsed = parseStatTrakKillLine(ChatColor.stripColor(line));
            if (parsed != null) return parsed;
        }
        return -1;
    }

    public void incrementStatTrak(ItemStack weapon, String victimName) {
        if (weapon == null || !weapon.hasItemMeta() || !weapon.getItemMeta().hasLore()) return;

        ItemMeta meta = weapon.getItemMeta();
        List<String> lore = new ArrayList<>(meta.getLore());
        boolean updated = false;
        int kills = 0;
        boolean foundKillsLine = false;

        for (int i = 0; i < lore.size(); i++) {
            String stripped = ChatColor.stripColor(lore.get(i));
            Integer parsed = parseStatTrakKillLine(stripped);
            if (parsed == null) continue;

            kills = parsed + 1;
            lore.set(i, formatStatTrakKillsLine(kills));
            foundKillsLine = true;
            updated = true;
            break;
        }

        if (!foundKillsLine) {
            appendStatTrakLore(lore);
            kills = 1;
            for (int i = 0; i < lore.size(); i++) {
                if (ChatColor.stripColor(lore.get(i)).startsWith("Kills:")) {
                    lore.set(i, formatStatTrakKillsLine(kills));
                    updated = true;
                    break;
                }
            }
        }

        if (updated) {
            setStatTrakLastKillLine(lore, victimName);
            meta.setLore(lore);
            weapon.setItemMeta(meta);
        }
    }

    private void appendStatTrakLore(List<String> lore) {
        lore.add("");
        lore.add(ChatColor.GOLD + "" + ChatColor.BOLD + "StatTrak™");
        lore.add(formatStatTrakKillsLine(0));
        lore.add(formatStatTrakLastKillLine(null));
    }

    private String formatStatTrakKillsLine(int kills) {
        return ChatColor.GRAY + "Kills: " + ChatColor.WHITE + kills;
    }

    private String formatStatTrakLastKillLine(String victimName) {
        if (victimName == null || victimName.isEmpty()) {
            return ChatColor.GRAY + "Last kill: " + ChatColor.DARK_GRAY + "—";
        }
        return ChatColor.GRAY + "Last kill: " + ChatColor.WHITE + victimName;
    }

    private void setStatTrakLastKillLine(List<String> lore, String victimName) {
        boolean found = false;
        for (int i = 0; i < lore.size(); i++) {
            String stripped = ChatColor.stripColor(lore.get(i));
            if (stripped != null && stripped.startsWith("Last kill:")) {
                lore.set(i, formatStatTrakLastKillLine(victimName));
                found = true;
                break;
            }
        }
        if (!found) {
            lore.add(formatStatTrakLastKillLine(victimName));
        }
    }

    private Integer parseStatTrakKillLine(String stripped) {
        if (stripped == null) return null;
        if (stripped.startsWith("Kills:") || stripped.startsWith("StatTrak™ Kills:")) {
            try {
                return Integer.parseInt(stripped.split(":")[1].trim().replace(",", ""));
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    public int getWeaponDamageCapPercent() {
        return Math.max(1, plugin.getConfig().getInt("combat-balance.weapon-damage-cap-percent", 7));
    }
}
