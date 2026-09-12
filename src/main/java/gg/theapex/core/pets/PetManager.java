package gg.theapex.core.pets;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.CombatManager;
import gg.theapex.core.util.PetUseRegionUtil;
import gg.theapex.core.utils.AbsorptionUtil;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.SkullTextureUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PetManager implements Listener {

    /**
     * 1.9+ dual wield: {@link Player#getItemInHand()} is main-hand only. Pet clicks must read the
     * interacting hand (or fall back to the other hand) or right-click pets silently do nothing.
     */
    private static final Method INTERACT_GET_HAND;
    private static final Method INV_GET_OFF_HAND;
    private static final Method INV_SET_OFF_HAND;

    static {
        Method gh = null, go = null, so = null;
        try {
            gh = PlayerInteractEvent.class.getMethod("getHand");
        } catch (Throwable ignored) {
        }
        try {
            go = org.bukkit.inventory.PlayerInventory.class.getMethod("getItemInOffHand");
            so = org.bukkit.inventory.PlayerInventory.class.getMethod("setItemInOffHand", ItemStack.class);
        } catch (Throwable ignored) {
        }
        INTERACT_GET_HAND = gh;
        INV_GET_OFF_HAND = go;
        INV_SET_OFF_HAND = so;
    }

    private static boolean isOffHandInteract(PlayerInteractEvent event) {
        if (INTERACT_GET_HAND == null) return false;
        try {
            Object h = INTERACT_GET_HAND.invoke(event);
            return h != null && "OFF_HAND".equals(h.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static ItemStack getOffHandItem(Player p) {
        if (INV_GET_OFF_HAND == null) return null;
        try {
            return (ItemStack) INV_GET_OFF_HAND.invoke(p.getInventory());
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Stack for the hand this interact targets (1.8: always main). */
    private static ItemStack primaryInteractStack(PlayerInteractEvent event, Player p) {
        if (isOffHandInteract(event)) {
            ItemStack off = getOffHandItem(p);
            // Do not fall through to main hand: that would mis-tag the slot as off-hand and corrupt items.
            if (off == null || off.getType() == Material.AIR) {
                return new ItemStack(Material.AIR);
            }
            return off;
        }
        return p.getItemInHand();
    }

    /** Find a combat pet in either hand; {@code offHand} is where to write durability back. */
    private HeldPet findHeldPet(PlayerInteractEvent event, Player p) {
        boolean offPrimary = isOffHandInteract(event);
        ItemStack a = primaryInteractStack(event, p);
        HeldPet fromA = petOrRepair(p, a, offPrimary);
        if (fromA != null) return fromA;

        ItemStack b = offPrimary ? p.getItemInHand() : getOffHandItem(p);
        return petOrRepair(p, b, !offPrimary);
    }

    private HeldPet petOrRepair(Player p, ItemStack stack, boolean offHand) {
        if (isPetStack(stack)) return new HeldPet(stack, offHand);
        ItemStack repaired = repairStack(stack);
        if (repaired != null && isPetStack(repaired)) {
            setPetSlot(p, offHand, repaired);
            return new HeldPet(repaired, offHand);
        }
        return null;
    }

    private static void setPetSlot(Player p, boolean offHand, ItemStack stack) {
        if (offHand && INV_SET_OFF_HAND != null) {
            try {
                INV_SET_OFF_HAND.invoke(p.getInventory(), stack);
                return;
            } catch (Throwable ignored) {
            }
        }
        p.setItemInHand(stack);
    }

    private static boolean isPetStack(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return false;
        try {
            return new NBTItem(stack).hasKey("apex_pet");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final class HeldPet {
        final ItemStack stack;
        final boolean offHand;

        HeldPet(ItemStack stack, boolean offHand) {
            this.stack = stack;
            this.offHand = offHand;
        }
    }

    private final ApexCore plugin;

    private final Map<UUID, Map<PetType, Long>> cooldowns   = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveCage>          activeCages = new ConcurrentHashMap<>();
    private final Map<UUID, Long>                cageVictimImmunityUntil = new ConcurrentHashMap<>();

    private final Map<UUID, UUID> lastHitTargets = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastHitTimes   = new ConcurrentHashMap<>();

    private static final long   LAST_HIT_EXPIRY_MS       = 30_000L;
    private static final double CAGE_RANGE_BLOCKS         = 20.0;
    /** Cage footprint is 5×5×5; centers within this block gap share space. */
    private static final int    CAGE_BOX_HALF_EXTENT          = 2;
    private static final int    CAGE_BOX_HEIGHT               = 4;
    private static final int    CAGE_CENTER_SEARCH_RADIUS     = 2;
    private static final double DURABILITY_WARN_THRESHOLD     = 0.25;
    private static final Pattern LEVEL_PATTERN = Pattern.compile("(?i)lvl\\s*(\\d+)");
    private static final Pattern LORE_LEVEL_PATTERN = Pattern.compile("(?i)level:\\s*(\\d+)");
    private static final Pattern DURABILITY_PATTERN = Pattern.compile("(?i)durability:\\s*(\\d+)\\s*/");

    public PetManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    // ── Item generation ───────────────────────────────────────────────────────

    public ItemStack createPetItem(PetType type, int level) {
        return createPetItem(type, level, type.getMaxUses(level));
    }

    @SuppressWarnings("deprecation")
    public ItemStack createPetItem(PetType type, int level, int uses) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta  = (SkullMeta) skull.getItemMeta();
        applyPetSkullMeta(meta, type);
        meta.setDisplayName(ChatUtil.color(
                type.getDisplayColor() + "&l" + type.name() + " Pet &8| &7Lvl " + level));
        meta.setLore(buildLore(type, level, uses));
        skull.setItemMeta(meta);

        // NBT last — 1.8 setItemMeta after NBT strips custom tags (same as CE books).
        NBTItem nbt = new NBTItem(skull);
        nbt.setString("apex_pet", type.name());
        nbt.setInteger("apex_pet_lvl", level);
        nbt.setInteger("apex_pet_uses", uses);
        nbt.setInteger("apex_pet_max_uses", type.getMaxUses(level));
        return nbt.getItem();
    }

    /**
     * Bake the skin into the skull so 1.8 clients do not wait on a Mojang username
     * lookup ({@code setOwner} was showing Steve once the account renamed or NBT-API
     * cloned the item before the texture arrived).
     */
    private static void applyPetSkullMeta(SkullMeta meta, PetType type) {
        if (meta == null || type == null) return;
        SkullTextureUtil.apply(meta, type.getSkullId(), type.getSkullOwner(), type.getSkullTexture());
    }

    public static final class RepairCounts {
        public int refreshed;
        public int legacy;
        public int heads;

        public int pets() {
            return refreshed + legacy;
        }

        public int total() {
            return refreshed + legacy + heads;
        }
    }

    /** Rewrite existing pet items so baked skins apply on login. Also migrates lore-only pets. */
    public void refreshPlayerPets(Player player) {
        repairPlayerPets(player);
    }

    public RepairCounts repairPlayerPets(Player player) {
        RepairCounts counts = new RepairCounts();
        if (player == null) return counts;

        PlayerInventory inv = player.getInventory();
        ItemStack[] storage = inv.getContents();
        if (repairContents(storage, counts)) {
            inv.setContents(storage);
        }

        ItemStack[] armor = inv.getArmorContents();
        if (repairContents(armor, counts)) {
            inv.setArmorContents(armor);
        }

        Inventory ender = player.getEnderChest();
        if (ender != null) {
            repairInventory(ender, counts);
        }

        repairPersistedEnderChest(player, counts);
        player.updateInventory();
        return counts;
    }

    public int repairInventory(Inventory inventory) {
        RepairCounts counts = new RepairCounts();
        repairInventory(inventory, counts);
        return counts.total();
    }

    public void repairInventory(Inventory inventory, RepairCounts counts) {
        if (inventory == null) return;
        ItemStack[] contents = inventory.getContents();
        if (repairContents(contents, counts)) {
            inventory.setContents(contents);
        }
    }

    /**
     * Held pet with NBT restored / skin rebaked / lore lookalike migrated.
     * {@code null} if the hand is not a pet. Never replaces a working pet with a non-pet stack.
     */
    public ItemStack resolvePetInHand(Player player) {
        if (player == null) return null;
        ItemStack hand = player.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) return null;

        if (isPetStack(hand)) {
            ItemStack repaired = refreshPetStack(hand);
            if (repaired == null) return hand;
            if (!isPetStack(repaired)) return hand;
            player.setItemInHand(repaired);
            player.updateInventory();
            return repaired;
        }

        if (isLegacyPetLookalike(hand)) {
            ItemStack migrated = migrateLegacyPet(hand);
            if (migrated != null && isPetStack(migrated)) {
                migrated.setAmount(hand.getAmount());
                player.setItemInHand(migrated);
                player.updateInventory();
                return migrated;
            }
        }
        return null;
    }

    /**
     * Held pet with NBT restored / skin rebaked. {@code null} if the hand is not a pet.
     */
    public ItemStack ensureRepairedPetInHand(Player player) {
        return resolvePetInHand(player);
    }

    @EventHandler
    public void onJoinRefreshPets(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!player.isOnline()) return;
                RepairCounts counts = repairPlayerPets(player);
                if (counts.legacy > 0) {
                    player.sendMessage(ChatUtil.color(
                            "&6&lPET &8» &aRestored &f" + counts.legacy
                                    + " &apet item(s) that lost their data."));
                }
            }
        });
    }

    /**
     * Rebuild NBT pets, migrate lore-only lookalikes, and bake Steve player heads
     * when the owner is online. {@code null} if the stack does not need a rewrite.
     */
    public ItemStack repairStack(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return null;

        if (isPetStack(stack)) {
            ItemStack fresh = refreshPetStack(stack);
            // Never replace a tagged pet with a stack that lost apex_pet.
            if (fresh != null && !isPetStack(fresh)) return null;
            return fresh;
        }

        if (isLegacyPetLookalike(stack)) {
            ItemStack migrated = migrateLegacyPet(stack);
            if (migrated != null) {
                migrated.setAmount(stack.getAmount());
            }
            if (migrated != null && !isPetStack(migrated)) return null;
            return migrated;
        }

        if (plugin.getItemManager() != null) {
            return plugin.getItemManager().refreshHeadSkin(stack);
        }
        return null;
    }

    private boolean repairContents(ItemStack[] contents, RepairCounts counts) {
        if (contents == null) return false;
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack original = contents[i];
            if (original == null || original.getType() == Material.AIR) continue;

            boolean legacy = !isPetStack(original) && isLegacyPetLookalike(original);
            boolean pet = isPetStack(original);
            ItemStack repaired = repairStack(original);
            if (repaired == null) continue;

            contents[i] = repaired;
            changed = true;
            if (legacy) {
                counts.legacy++;
            } else if (pet) {
                boolean missingSkin = !(original.getItemMeta() instanceof SkullMeta)
                        || !SkullTextureUtil.hasBakedTexture((SkullMeta) original.getItemMeta());
                if (missingSkin) counts.refreshed++;
            } else {
                counts.heads++;
            }
        }
        return changed;
    }

    private void repairPersistedEnderChest(Player player, RepairCounts counts) {
        if (plugin.getPlayerDataManager() == null) return;
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null || data.getEnderChestData() == null || data.getEnderChestData().isEmpty()) {
            return;
        }
        try {
            ItemStack[] stacks = BukkitSerialization.itemStackArrayFromBase64(data.getEnderChestData());
            if (!repairContents(stacks, counts)) return;
            data.setEnderChestData(BukkitSerialization.toBase64(stacks));
            plugin.getPlayerDataManager().saveDataDirectly(data);
        } catch (Exception ignored) {
        }
    }

    /**
     * Rebuild a pet stack when NBT type/level/uses are invalid or the skin is unloaded.
     * {@code null} if the stack is already healthy (no rewrite needed).
     */
    public ItemStack refreshPetStack(ItemStack stack) {
        if (!isPetStack(stack)) return null;
        NBTItem nbt = new NBTItem(stack);
        String rawType = nbt.getString("apex_pet");
        PetType type = parsePetType(rawType);
        if (type == null) {
            type = parseTypeFromMeta(stack);
        }
        if (type == null) return null;

        int level = nbt.getInteger("apex_pet_lvl");
        boolean levelInvalid = level < 1 || level > 3;
        if (levelInvalid) {
            Integer parsed = parseLevel(stack);
            level = parsed != null ? parsed : 1;
        }
        level = Math.max(1, Math.min(3, level));

        boolean missingUses = !nbt.hasKey("apex_pet_uses");
        int uses = missingUses ? type.getMaxUses(level) : nbt.getInteger("apex_pet_uses");

        boolean typeMismatch = !type.name().equalsIgnoreCase(rawType);
        boolean missingSkin = !(stack.getItemMeta() instanceof SkullMeta)
                || !SkullTextureUtil.hasBakedTexture((SkullMeta) stack.getItemMeta());

        if (!missingSkin && !levelInvalid && !missingUses && !typeMismatch) {
            return null;
        }

        ItemStack fresh = createPetItem(type, level, uses);
        if (!isPetStack(fresh)) return null;
        fresh.setAmount(stack.getAmount());
        return fresh;
    }

    public boolean isLegacyPetLookalike(ItemStack item) {
        if (item == null || item.getType() != Material.SKULL_ITEM) return false;
        try {
            if (new NBTItem(item).hasKey("apex_pet")) return false;
        } catch (Exception ignored) {
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;

        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                String plain = ChatColor.stripColor(line);
                if (plain != null && plain.trim().equalsIgnoreCase("Combat Pet")) {
                    return true;
                }
            }
        }

        if (meta.hasDisplayName()) {
            String name = ChatColor.stripColor(meta.getDisplayName());
            if (name != null) {
                String lower = name.toLowerCase();
                return lower.contains(" pet ") && lower.contains("lvl");
            }
        }
        return false;
    }

    public ItemStack migrateLegacyPet(ItemStack item) {
        if (!isLegacyPetLookalike(item)) return null;

        PetType type = parseTypeFromMeta(item);
        Integer level = parseLevel(item);
        if (type == null || level == null) return null;

        int clampedLevel = Math.max(1, Math.min(3, level));
        int maxUses = type.getMaxUses(clampedLevel);
        int uses = parseUses(item, maxUses);
        return createPetItem(type, clampedLevel, uses);
    }

    private static PetType parsePetType(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            return PetType.valueOf(raw.trim().toUpperCase());
        } catch (Exception ignored) {
            return null;
        }
    }

    private PetType parseTypeFromMeta(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return null;
        String display = ChatColor.stripColor(meta.getDisplayName());
        if (display == null) return null;
        String upper = display.toUpperCase();

        for (PetType type : PetType.values()) {
            if (upper.contains(type.name() + " PET")) {
                return type;
            }
        }
        // Crate / legacy display aliases
        if (upper.contains("SPEED PET")) return PetType.CHEETAH;
        if (upper.contains("ABSORPTION PET")) return PetType.RHINO;
        if (upper.contains("STRENGTH PET")) return PetType.LION;
        return null;
    }

    private Integer parseLevel(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;

        if (meta.hasDisplayName()) {
            String display = ChatColor.stripColor(meta.getDisplayName());
            if (display != null) {
                Matcher m = LEVEL_PATTERN.matcher(display);
                if (m.find()) {
                    try {
                        return Integer.parseInt(m.group(1));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }

        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                String plain = ChatColor.stripColor(line);
                if (plain == null) continue;
                Matcher m = LORE_LEVEL_PATTERN.matcher(plain);
                if (m.find()) {
                    try {
                        return Integer.parseInt(m.group(1));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return null;
    }

    private int parseUses(ItemStack item, int defaultUses) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore() || meta.getLore() == null) {
            return defaultUses;
        }

        List<String> lore = meta.getLore();
        for (String line : lore) {
            String plain = ChatColor.stripColor(line);
            if (plain == null) continue;

            Matcher m = DURABILITY_PATTERN.matcher(plain);
            if (m.find()) {
                try {
                    int parsed = Integer.parseInt(m.group(1));
                    return Math.max(0, Math.min(defaultUses, parsed));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        for (String line : lore) {
            String plain = ChatColor.stripColor(line);
            if (plain != null && plain.toUpperCase().contains("BROKEN")) {
                return 0;
            }
        }
        return defaultUses;
    }

    private List<String> buildLore(PetType type, int level, int uses) {
        int maxUses = type.getMaxUses(level);
        boolean broken = (uses <= 0);

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Combat Pet"));
        lore.add("");
        lore.add(ChatUtil.color("&7Level: &f" + level + " &8/ 3"));
        lore.add(ChatUtil.color(type.getDescription(level)));
        lore.add(ChatUtil.color("&7Cooldown: &f" + type.getCooldownSeconds(level) + "s"));
        lore.add("");

        if (broken) {
            lore.add(ChatUtil.color("&c&lBROKEN &8- &7Repair: &6$" + String.format("%,d", type.getRepairCost(level))));
        } else {
            String durColor = uses <= (int)(maxUses * 0.25) ? "&c"
                    : uses <= (int)(maxUses * 0.50) ? "&e"
                    : "&a";
            lore.add(ChatUtil.color("&7Durability: " + durColor + uses + " &8/ &f" + maxUses));
        }

        lore.add("");

        if (broken) {
            lore.add(ChatUtil.color("&c&lBROKEN &8- Use &e/pet repair &cto fix."));
        } else {
            lore.add(ChatUtil.color("&eRight-Click to activate!"));
        }

        if (level < 3) {
            lore.add(ChatUtil.color("&7Use &e/pet upgrade &7to level up."));
        } else {
            lore.add(ChatUtil.color("&a&lMAX LEVEL"));
        }

        return lore;
    }

    // ── Upgrade ───────────────────────────────────────────────────────────────

    public boolean upgradePetInHand(Player player) {
        ItemStack hand = player.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cHold your pet item to upgrade it."));
            return false;
        }
        ItemStack pet = resolvePetInHand(player);
        if (pet == null) {
            player.sendMessage(ChatUtil.color("&cThat is not a pet item."));
            return false;
        }
        NBTItem nbt = new NBTItem(pet);
        int level = nbt.getInteger("apex_pet_lvl");
        if (level >= 3) {
            player.sendMessage(ChatUtil.color("&cYour pet is already max level!"));
            return false;
        }
        PetType type = PetType.valueOf(nbt.getString("apex_pet"));
        int newLevel = level + 1;
        player.setItemInHand(createPetItem(type, newLevel));
        player.sendMessage(ChatUtil.color(
                "&6&lPET &8» &aYour &l" + type.name() + " Pet &aupgraded to &eLvl " + newLevel
                        + " &8(Durability reset to &f" + type.getMaxUses(newLevel) + "&8)"));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1f);
        return true;
    }

    // ── Pet repair ────────────────────────────────────────────────────────────

    public void openRepairGUI(Player player) {
        plugin.getPetRepairGUI().open(player);
    }

    // ── Activation ────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPetUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        HeldPet held = findHeldPet(event, player);
        if (held == null) return;

        NBTItem nbt = new NBTItem(held.stack);
        if (!nbt.hasKey("apex_pet")) return;

        if (!player.hasPermission("apex.pet.useanywhere")
                && PetUseRegionUtil.checkAndNotifyBlocked(plugin, player)) {
            event.setCancelled(true);
            return;
        }

        event.setCancelled(true);

        PetType type  = PetType.valueOf(nbt.getString("apex_pet"));
        int     level = nbt.getInteger("apex_pet_lvl");
        int     uses  = nbt.hasKey("apex_pet_uses")
                ? nbt.getInteger("apex_pet_uses")
                : type.getMaxUses(level);

        // S3: Lion is retired — Strength-on-demand warped every fight it touched.
        // Old items stay in inventories as trophies but can no longer activate.
        if (type == PetType.LION) {
            player.sendMessage(ChatUtil.color("&6&lPET &8» &cThe Lion pet was retired in Season 3. "
                    + "&7Keep it as a trophy."));
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }

        if (uses <= 0) {
            String petDisplayName = type.name().charAt(0) + type.name().substring(1).toLowerCase();
            TitleUtils.sendActionBar(player, ChatUtil.color(
                    "&c&l✗ " + petDisplayName + " Pet is broken &8— &7Use &e/pet repair &7to fix"));
            player.sendMessage(ChatUtil.color("&c&lBROKEN &8» &7Your &c" + petDisplayName
                    + " Pet&7 is out of uses. Run &e/pet repair &7to restore it."));
            player.sendMessage(ChatUtil.color("&7Repair cost: &6$"
                    + String.format("%,d", type.getRepairCost(level))));
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }

        boolean cooldownBypass = plugin.getCooldownManager().hasPetCooldownBypass(player);

        if (!cooldownBypass && isOnCooldown(player, type)) {
            long left = getCooldownLeft(player, type);
            player.sendMessage(ChatUtil.color(
                    "&8[&c!&8] &c" + type.name() + " pet on cooldown: &l" + left + "s"));
            return;
        }

        boolean success;
        switch (type) {
            case CAGE:  success = executeCagePet(player, level);       break;
            case RHINO: success = executeRhinoPet(player, level);      break;
            default:    success = executeBuffPet(player, type, level); break;
        }

        if (success) {
            if (!cooldownBypass) {
                setCooldown(player, type, type.getCooldownSeconds(level));
            }
            consumeUse(player, type, level, uses - 1, held.offHand);
            player.sendMessage(ChatUtil.color(
                    "&6&lPET &8» &aActivated &l" + type.name() + " &apet!"));
            playBuffPetActivationFx(player, type);
        }
    }

    private void playBuffPetActivationFx(Player player, PetType type) {
        if (plugin.getConfig().getBoolean("pets.activation-particles", true)) {
            type.playActivationParticles(player);
            player.playSound(
                    player.getLocation(),
                    type.getActivationSound(),
                    type.getActivationSoundVolume(),
                    type.getActivationSoundPitch());
        } else {
            player.playSound(player.getLocation(), Sound.BAT_TAKEOFF, 1f, 1.2f);
        }
    }

    private void consumeUse(Player player, PetType type, int level, int newUses, boolean petInOffHand) {
        int maxUses = type.getMaxUses(level);
        setPetSlot(player, petInOffHand, createPetItem(type, level, newUses));

        if (newUses <= 0) {
            player.sendMessage(ChatUtil.color(
                    "&c&lPET &8» &cYour &l" + type.name() + " Pet &cis now &lBROKEN&c! Use &e/pet repair&c."));
            player.playSound(player.getLocation(), Sound.ITEM_BREAK, 1f, 1f);
        } else if (newUses <= (int)(maxUses * DURABILITY_WARN_THRESHOLD)) {
            player.sendMessage(ChatUtil.color(
                    "&e&lPET &8» &eWarning: &f" + newUses + " &euses remaining on your &l"
                            + type.name() + " Pet&e!"));
        }
    }

    /**
     * Executes a buff pet (Lion = Strength, Cheetah = Speed).
     *
     * FIX: After the pet effect expires, re-apply the Bard passive for that
     * effect type if the player is still an active Bard. This prevents Lion
     * from permanently removing Bard Strength and Cheetah from removing
     * Bard Speed II.
     */
    private boolean executeBuffPet(Player player, PetType type, int level) {
        int durationTicks        = type.getDurationSeconds(level) * 20;
        PotionEffectType effectType = type.getEffectType();

        // ── Snapshot whatever is currently active for this effect type ──────────
        // This captures Speed II from a potion, Bard Speed, EnchantTask Speed, etc.
        PotionEffect previousEffect = getActiveEffect(player, effectType);

        // Only skip if the player already has a STRICTLY stronger tier (e.g. Speed IV vs Cheetah III).
        // Equal tier (kit Strength II + Lion II) should still refresh / apply the pet window.
        if (previousEffect != null
                && previousEffect.getAmplifier() > type.getAmplifier(level)) {
            player.sendMessage(ChatUtil.color(
                    "&e&lPET &8» &eYou already have a stronger " + effectType.getName() + " effect active!"));
            return false;
        }

        // Apply pet effect — stronger, so it overrides
        player.removePotionEffect(effectType);
        player.addPotionEffect(
                new PotionEffect(effectType, durationTicks, type.getAmplifier(level), false, true),
                true);

        // ── Restore previous effect (or Bard passive) when pet expires ──────────
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) return;

                // Check what's currently active — if something stronger was applied
                // during the pet's duration (e.g. another pot), don't touch it
                PotionEffect current = getActiveEffect(player, effectType);
                if (current != null && current.getAmplifier() > type.getAmplifier(level)) return;

                // Remove the pet's effect
                player.removePotionEffect(effectType);

                // Minigame / duel / tournament already stripped PvP buffs — don't put them back.
                if (isInTemporaryCombatMode(player)) return;

                // ── Priority 1: restore the pre-pet effect if it still has time left ──
                if (previousEffect != null) {
                    // Recalculate remaining duration: subtract how long the pet ran
                    int remainingTicks = previousEffect.getDuration() - durationTicks;
                    if (remainingTicks > 0) {
                        player.addPotionEffect(
                                new PotionEffect(
                                        effectType,
                                        remainingTicks,
                                        previousEffect.getAmplifier(),
                                        previousEffect.isAmbient(),
                                        previousEffect.hasParticles()
                                ), true);
                        return; // restored the original — done
                    }
                    // If remainingTicks <= 0, the potion would have expired naturally anyway
                }

                // ── Priority 2: EnchantTask passives (AutoSpeed/JumpBoost) ─────────
                // These are re-applied on armor change + a slow EnchantTask fallback,
                // so no explicit restore needed here — they'll kick back in within 1s.
            }
        }.runTaskLater(plugin, durationTicks + 2L);

        return true;
    }

    /**
     * Returns the currently active PotionEffect of the given type, or null.
     */
    private PotionEffect getActiveEffect(Player player, PotionEffectType type) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.getType().equals(type)) return effect;
        }
        return null;
    }

    private boolean isInTemporaryCombatMode(Player player) {
        if (player == null) return false;
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(player)) return true;
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(player)) return true;
        return plugin.getTournamentManager() != null && plugin.getTournamentManager().isInTournament(player);
    }

    private boolean executeRhinoPet(Player player, int level) {
        int ticks = PetType.RHINO.getDurationSeconds(level) * 20;
        float absorptionHp = rhinoAbsorptionHp(level);

        // Apply absorption via NMS only — the Absorption potion effect leaves stale HP in 1.8.9
        // when removed, which causes normal gapples to restore Rhino-tier hearts afterward.
        player.removePotionEffect(PotionEffectType.ABSORPTION);
        AbsorptionUtil.clearAbsorptionHearts(player);
        AbsorptionUtil.setAbsorptionHearts(player, absorptionHp);

        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;
                AbsorptionUtil.clearAbsorptionHearts(player);
            }
        }.runTaskLater(plugin, ticks + 1L);
        return true;
    }

    /** Matches PetType descriptions: 3 / 4 / 5 golden hearts at levels 1 / 2 / 3. */
    private static float rhinoAbsorptionHp(int level) {
        switch (level) {
            case 1:  return 6.0F;
            case 2:  return 8.0F;
            default: return 10.0F;
        }
    }

    // ── Last-hit tracking ─────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        if (!(event.getEntity()  instanceof Player)) return;
        Player attacker = (Player) event.getDamager();
        Player victim   = (Player) event.getEntity();
        if (attacker.equals(victim)) return;
        lastHitTargets.put(attacker.getUniqueId(), victim.getUniqueId());
        lastHitTimes.put(attacker.getUniqueId(), System.currentTimeMillis());
    }

    private Player getCageTarget(Player user) {
        UUID targetUUID = lastHitTargets.get(user.getUniqueId());
        if (targetUUID != null) {
            Long hitTime = lastHitTimes.get(user.getUniqueId());
            if (hitTime != null && System.currentTimeMillis() - hitTime <= LAST_HIT_EXPIRY_MS) {
                Player lastHit = Bukkit.getPlayer(targetUUID);
                if (lastHit != null && lastHit.isOnline()
                        && lastHit.getWorld().equals(user.getWorld())
                        && lastHit.getLocation().distance(user.getLocation()) <= CAGE_RANGE_BLOCKS
                        && !isSameClan(user, lastHit)) {
                    // Immune last-hit fails closed — do not fall through to nearest.
                    return lastHit;
                }
            }
        }

        Player nearest = null;
        double nearestDist = CAGE_RANGE_BLOCKS;
        for (Entity e : user.getNearbyEntities(CAGE_RANGE_BLOCKS, CAGE_RANGE_BLOCKS, CAGE_RANGE_BLOCKS)) {
            if (!(e instanceof Player) || e.equals(user)) continue;
            Player candidate = (Player) e;
            if (isSameClan(user, candidate)) continue;
            if (isCageImmune(candidate.getUniqueId())) continue;
            if (getCageInvolvingPlayer(candidate.getUniqueId()) != null) continue;
            double dist = candidate.getLocation().distance(user.getLocation());
            if (dist < nearestDist) {
                nearestDist = dist;
                nearest = candidate;
            }
        }
        return nearest;
    }

    // ── Cage pet ──────────────────────────────────────────────────────────────

    private boolean executeCagePet(Player user, int level) {
        if (activeCages.containsKey(user.getUniqueId())) {
            user.sendMessage(ChatUtil.color("&cYou already have an active cage!"));
            return false;
        }

        // Series pads: one cage per player per round — five pets can't chain.
        if (plugin.getSeriesManager() != null && !plugin.getSeriesManager().canUseCageThisRound(user)) {
            user.sendMessage(ChatUtil.color("&6&lCAGE &8» &7One cage a round on the pads."));
            return false;
        }

        if (getCageInvolvingPlayer(user.getUniqueId()) != null) {
            user.sendMessage(ChatUtil.color("&cYou cannot use a cage while inside an active cage!"));
            return false;
        }

        Player target = getCageTarget(user);
        if (target == null) {
            user.sendMessage(ChatUtil.color("&cNo valid target found within &f"
                    + (int) CAGE_RANGE_BLOCKS + " blocks&c. Hit an enemy first!"));
            return false;
        }

        if (isSameClan(user, target)) {
            user.sendMessage(ChatUtil.color("&6&lCAGE &8» &7You cannot cage a teammate."));
            return false;
        }

        if (getCageInvolvingPlayer(target.getUniqueId()) != null) {
            user.sendMessage(ChatUtil.color("&cThat player is already trapped in a cage!"));
            return false;
        }

        boolean cooldownBypass = plugin.getCooldownManager() != null
                && plugin.getCooldownManager().hasPetCooldownBypass(user);
        if (!cooldownBypass && isCageImmune(target.getUniqueId())) {
            user.sendMessage(ChatUtil.color("&6&lCAGE &8» &f" + target.getName()
                    + " &7can't be caged for &f" + getCageImmunityLeftSeconds(target.getUniqueId()) + "s&7."));
            return false;
        }

        if (!user.hasPermission("apex.pet.useanywhere")
                && PetUseRegionUtil.isActivationBlocked(plugin, target.getLocation())) {
            user.sendMessage(ChatUtil.color(
                    "&c&lPET &8» &7You cannot cage players in &fspawn &7or other safe zones."));
            return false;
        }

        Block floorBlock = target.getLocation().clone().subtract(0, 0.01, 0).getBlock();
        int floorY = floorBlock.getY();

        Location center = findCageCenter(target.getLocation(), floorY);
        if (center == null) {
            user.sendMessage(ChatUtil.color(
                    "&c&lCAGE &8» &7Not enough open space nearby — try a clearer area."));
            return false;
        }

        if (plugin.getSeriesManager() != null) {
            plugin.getSeriesManager().markCageUsed(user);
        }

        World world = center.getWorld();
        CageBlockPlan blockPlan = collectCageBlocks(world, center);

        for (Map.Entry<Block, Material> entry : blockPlan.placements.entrySet()) {
            entry.getKey().setType(entry.getValue());
        }
        List<BlockState> savedStates = blockPlan.savedStates;

        double cx = center.getBlockX() + 0.5;
        double cy = floorY + 1.05;
        double cz = center.getBlockZ() + 0.5;

        Location userDest = new Location(world, cx + 1.0, cy, cz, user.getLocation().getYaw(), 0);
        Location targetDest = new Location(world, cx - 1.0, cy, cz, target.getLocation().getYaw(), 0);

        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.allowNextTeleport(user);
        }
        user.teleport(userDest);
        if (combat != null) {
            combat.allowNextTeleport(target);
        }
        target.teleport(targetDest);

        world.playSound(center.clone().add(0.5, 1, 0.5), Sound.ANVIL_LAND, 1f, 0.8f);
        world.playEffect(center.clone().add(0, 2, 0), Effect.SMOKE, 4);

        user.sendMessage(ChatUtil.color(
                "&6&lCAGE &8» &aYou trapped &f" + target.getName() + " &ain a cage!"));
        target.sendMessage(ChatUtil.color(
                "&6&lCAGE &8» &c" + user.getName() + " &chas trapped you in a cage!"));

        ActiveCage cage = new ActiveCage(user.getUniqueId(), target.getUniqueId(),
                savedStates, center, PetType.CAGE.getCageDurationTicks(level));
        activeCages.put(user.getUniqueId(), cage);
        setCageVictimImmunity(target.getUniqueId(), PetType.getCageVictimImmunitySeconds());

        new BukkitRunnable() {
            @Override public void run() {
                if (cage.restored) { cancel(); return; }

                cage.ticksLeft -= 20;
                int left = cage.ticksLeft / 20;

                // FIX: Removed chat countdown messages — sounds only
                if (left == 10 || (left <= 5 && left > 0)) {
                    world.playSound(center, Sound.NOTE_PLING, 0.5f, left <= 5 ? 1.5f : 1.0f);
                }

                if (cage.ticksLeft <= 0) {
                    cancel();
                    destroyCage(user, target, cage);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);

        return true;
    }

    @SuppressWarnings("deprecation")
    private static Material getMaterialForPos(int x, int y, int z) {
        boolean isFloor   = (y == 0);
        boolean isCeiling = (y == 4);
        boolean isOuter   = (Math.abs(x) == 2 || Math.abs(z) == 2);

        if (isFloor || isCeiling) return Material.OBSIDIAN;
        if (isOuter)              return Material.IRON_FENCE;
        return null;
    }

    // ── Cage pearl containment ────────────────────────────────────────────────
    // Block new pearls while caged; pearls already in flight (pre-pearls) still land normally.

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCagedPearlInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.ENDER_PEARL) return;

        Player player = event.getPlayer();
        if (getCageInvolvingPlayer(player.getUniqueId()) == null) return;

        event.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCagedPearlLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof EnderPearl)) return;
        if (!(event.getEntity().getShooter() instanceof Player)) return;

        Player shooter = (Player) event.getEntity().getShooter();
        if (getCageInvolvingPlayer(shooter.getUniqueId()) == null) return;

        event.setCancelled(true);
    }

    private void destroyCage(Player user, Player target, ActiveCage cage) {
        cage.restore();
        activeCages.remove(cage.ownerId);

        ejectFromSolids(user, cage.center);
        ejectFromSolids(target, cage.center);

        World world = cage.center.getWorld();
        if (world != null) {
            world.playSound(cage.center, Sound.EXPLODE, 0.6f, 1.5f);
            world.playEffect(cage.center.clone().add(0, 2, 0), Effect.SMOKE, 8);
        }
        if (user   != null && user.isOnline())
            user.sendMessage(ChatUtil.color("&6&lCAGE &8» &7Your cage has expired."));
        if (target != null && target.isOnline())
            target.sendMessage(ChatUtil.color("&6&lCAGE &8» &7The cage has been removed."));
    }

    public void cleanupAllCages() {
        for (ActiveCage cage : activeCages.values()) cage.restore();
        activeCages.clear();
    }

    /** Owner or victim of an active cage pet trap. */
    public boolean isPlayerInCage(UUID playerId) {
        return getCageInvolvingPlayer(playerId) != null;
    }

    /** Owner or victim of any non-expired cage. */
    private ActiveCage getCageInvolvingPlayer(UUID playerId) {
        for (ActiveCage cage : activeCages.values()) {
            if (cage.restored) continue;
            if (cage.ownerId.equals(playerId) || cage.targetId.equals(playerId)) return cage;
        }
        return null;
    }

    /** True if a new 5×5×5 cage at {@code center} would intersect an existing cage's blocks. */
    private boolean wouldOverlapActiveCage(Location center) {
        if (center.getWorld() == null) return false;
        for (ActiveCage existing : activeCages.values()) {
            if (existing.restored) continue;
            if (!existing.center.getWorld().equals(center.getWorld())) continue;
            if (cageBoxesOverlap(center, existing.center)) return true;
        }
        return false;
    }

    private static boolean cageBoxesOverlap(Location a, Location b) {
        int dx = Math.abs(a.getBlockX() - b.getBlockX());
        int dy = Math.abs(a.getBlockY() - b.getBlockY());
        int dz = Math.abs(a.getBlockZ() - b.getBlockZ());
        return dx <= CAGE_BOX_HALF_EXTENT * 2
                && dy <= CAGE_BOX_HEIGHT
                && dz <= CAGE_BOX_HALF_EXTENT * 2;
    }

    /** True when every interior cell (3×3×3, y=1–3) is air or otherwise passable. */
    private static boolean isCageInteriorClear(World world, Location center) {
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();
        for (int y = 1; y <= 3; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (isCageObstructing(world.getBlockAt(bx + x, by + y, bz + z).getType())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Both duel stand spots (±1 on X at y=1–2) must not be bedrock. */
    private static boolean isCageStandClear(World world, Location center) {
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();
        for (int standX : new int[]{-1, 1}) {
            for (int y = 1; y <= 2; y++) {
                Material type = world.getBlockAt(bx + standX, by + y, bz).getType();
                if (type == Material.BEDROCK || isCageObstructing(type)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** True when interior obstructions can be cleared and stand spots are usable after clearing. */
    private static boolean canPlaceCageWithClearing(World world, Location center) {
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();

        for (int y = 1; y <= 3; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (world.getBlockAt(bx + x, by + y, bz + z).getType() == Material.BEDROCK) {
                        return false;
                    }
                }
            }
        }

        for (int standX : new int[]{-1, 1}) {
            for (int y = 1; y <= 2; y++) {
                if (world.getBlockAt(bx + standX, by + y, bz).getType() == Material.BEDROCK) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Search near the target for a cage center: prefer naturally clear interiors,
     * then fall back to centers where obstructions can be cleared.
     */
    private Location findCageCenter(Location targetLoc, int floorY) {
        World world = targetLoc.getWorld();
        if (world == null) return null;

        int baseX = targetLoc.getBlockX();
        int baseZ = targetLoc.getBlockZ();
        List<int[]> offsets = buildCageCenterOffsets();

        for (int[] off : offsets) {
            Location center = new Location(world, baseX + off[0], floorY, baseZ + off[1]);
            if (wouldOverlapActiveCage(center)) continue;
            if (isCageInteriorClear(world, center) && isCageStandClear(world, center)) {
                return center;
            }
        }

        for (int[] off : offsets) {
            Location center = new Location(world, baseX + off[0], floorY, baseZ + off[1]);
            if (wouldOverlapActiveCage(center)) continue;
            if (canPlaceCageWithClearing(world, center)) {
                return center;
            }
        }
        return null;
    }

    private static List<int[]> buildCageCenterOffsets() {
        List<int[]> offsets = new ArrayList<int[]>();
        offsets.add(new int[]{0, 0});
        for (int r = 1; r <= CAGE_CENTER_SEARCH_RADIUS; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    offsets.add(new int[]{dx, dz});
                }
            }
        }
        return offsets;
    }

    private static CageBlockPlan collectCageBlocks(World world, Location center) {
        CageBlockPlan plan = new CageBlockPlan();
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();

        for (int y = 0; y <= 4; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    Material mat = getMaterialForPos(x, y, z);
                    if (mat == null) continue;
                    Block block = world.getBlockAt(bx + x, by + y, bz + z);
                    if (block.getType() == Material.BEDROCK) continue;
                    plan.queue(block, mat);
                }
            }
        }

        for (int y = 1; y <= 3; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    Block block = world.getBlockAt(bx + x, by + y, bz + z);
                    if (block.getType() == Material.BEDROCK) continue;
                    if (isCageObstructing(block.getType())) {
                        plan.queue(block, Material.AIR);
                    }
                }
            }
        }
        return plan;
    }

    private static boolean isCageObstructing(Material type) {
        if (type == null || type == Material.AIR) return false;
        if (type == Material.IRON_FENCE || type == Material.FENCE || type == Material.NETHER_FENCE) {
            return true;
        }
        String name = type.name();
        if (name.contains("FENCE") || name.contains("WALL") || name.contains("VINE")) {
            return true;
        }
        return type.isSolid();
    }

    private void ejectFromSolids(Player player, Location cageCenter) {
        if (player == null || !player.isOnline() || cageCenter.getWorld() == null) return;
        if (!isPlayerInsideSolid(player)) return;

        World world = cageCenter.getWorld();
        int cx = cageCenter.getBlockX();
        int cy = cageCenter.getBlockY();
        int cz = cageCenter.getBlockZ();

        int[][] standOffsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {0, 0}};
        for (int y = 1; y <= 3; y++) {
            for (int[] offset : standOffsets) {
                Location candidate = new Location(
                        world, cx + offset[0] + 0.5, cy + y + 0.05, cz + offset[1] + 0.5,
                        player.getLocation().getYaw(), 0f);
                if (isSafeStand(candidate)) {
                    safeTeleport(player, candidate);
                    return;
                }
            }
        }

        Location above = new Location(
                world, cx + 0.5, cy + 5, cz + 0.5, player.getLocation().getYaw(), 0f);
        safeTeleport(player, above);
    }

    private void safeTeleport(Player player, Location destination) {
        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.allowNextTeleport(player);
        }
        player.teleport(destination);
    }

    private static boolean isPlayerInsideSolid(Player player) {
        Block feet = player.getLocation().getBlock();
        Block head = feet.getRelative(BlockFace.UP);
        return isCageObstructing(feet.getType()) || isCageObstructing(head.getType());
    }

    private static boolean isSafeStand(Location loc) {
        Block feet = loc.getBlock();
        Block head = feet.getRelative(BlockFace.UP);
        Block below = feet.getRelative(BlockFace.DOWN);
        return !isCageObstructing(feet.getType())
                && !isCageObstructing(head.getType())
                && below.getType().isSolid();
    }

    private static class CageBlockPlan {
        final List<BlockState> savedStates = new ArrayList<BlockState>();
        final Map<Block, Material> placements = new LinkedHashMap<Block, Material>();
        final Set<Block> queued = new HashSet<Block>();

        void queue(Block block, Material material) {
            if (!queued.contains(block)) {
                queued.add(block);
                savedStates.add(block.getState());
            }
            placements.put(block, material);
        }
    }

    // ── ActiveCage ────────────────────────────────────────────────────────────

    private static class ActiveCage {
        final UUID             ownerId;
        final UUID             targetId;
        final List<BlockState> savedStates;
        final Location         center;
        int                    ticksLeft;
        volatile boolean       restored = false;

        ActiveCage(UUID ownerId, UUID targetId,
                   List<BlockState> savedStates, Location center, int ticksLeft) {
            this.ownerId     = ownerId;
            this.targetId    = targetId;
            this.savedStates = savedStates;
            this.center      = center;
            this.ticksLeft   = ticksLeft;
        }

        synchronized void restore() {
            if (restored) return;
            restored = true;
            for (BlockState state : savedStates) state.update(true, false);
        }
    }

    // ── Cooldowns ─────────────────────────────────────────────────────────────

    public boolean isOnCooldown(Player player, PetType type) {
        Map<PetType, Long> pMap = cooldowns.get(player.getUniqueId());
        if (pMap == null) return false;
        Long expiry = pMap.get(type);
        return expiry != null && System.currentTimeMillis() < expiry;
    }

    public long getCooldownLeft(Player player, PetType type) {
        Map<PetType, Long> pMap = cooldowns.get(player.getUniqueId());
        if (pMap == null) return 0;
        Long expiry = pMap.get(type);
        return expiry == null ? 0 : Math.max(0L, (expiry - System.currentTimeMillis()) / 1000L);
    }

    public void setCooldown(Player player, PetType type, int seconds) {
        cooldowns.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>())
                .put(type, System.currentTimeMillis() + (seconds * 1000L));
    }

    public void clearCooldowns(Player player) {
        cooldowns.remove(player.getUniqueId());
        cageVictimImmunityUntil.remove(player.getUniqueId());
    }

    private boolean isSameClan(Player a, Player b) {
        if (a == null || b == null || plugin.getClanManager() == null) return false;
        Clan clanA = plugin.getClanManager().getClanByPlayer(a);
        if (clanA == null) return false;
        Clan clanB = plugin.getClanManager().getClanByPlayer(b);
        return clanB != null && clanA.getId().equals(clanB.getId());
    }

    private boolean isCageImmune(UUID playerId) {
        Long expiry = cageVictimImmunityUntil.get(playerId);
        if (expiry == null) return false;
        if (System.currentTimeMillis() >= expiry) {
            cageVictimImmunityUntil.remove(playerId);
            return false;
        }
        return true;
    }

    private long getCageImmunityLeftSeconds(UUID playerId) {
        Long expiry = cageVictimImmunityUntil.get(playerId);
        if (expiry == null) return 0L;
        return Math.max(0L, (expiry - System.currentTimeMillis()) / 1000L);
    }

    private void setCageVictimImmunity(UUID playerId, int seconds) {
        cageVictimImmunityUntil.put(playerId, System.currentTimeMillis() + (seconds * 1000L));
    }
}
