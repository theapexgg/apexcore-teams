package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.ItemSinkUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.Potion;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class KitManager {

    private final ApexCore plugin;
    private final Map<String, Kit> kitMap = new ConcurrentHashMap<>();
    private final List<Kit> allKits = new ArrayList<>();
    private final Set<UUID> claiming = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<UUID, String> kitReminderSignature = new ConcurrentHashMap<>();
    private BukkitTask kitReminderTask;

    /**
     * Players who have already received their always-on (247/default) kit this life.
     * Cleared when autoEquipRespawnKit runs (i.e. on respawn), marking the start of a new life.
     */
    private final Set<UUID> claimedDefaultThisLife = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());

    // ── GUI titles & layout (player-facing) ───────────────────────────────────
    public static final String HUB_TITLE      = ChatUtil.color("&8&l✦ &6&lKits &8&l✦");
    public static final String PREVIEW_PREFIX = ChatUtil.color("&8Preview » &f");

    private static final String GUI_DIVIDER = ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "--------------------";

    private static final int HUB_SLOT_HEADER = 4;
    private static final int HUB_SLOT_FREE   = 20;
    private static final int HUB_SLOT_RANK  = 22;
    private static final int HUB_SLOT_SPECIAL = 24;
    private static final int HUB_SLOT_PLAYER = 40;
    private static final int HUB_SLOT_FOOTER = 49;

    /** Special Kits sub-menu: class, seasonal, and exclusive loadouts. */
    private static final List<String> SPECIAL_KIT_IDS = Arrays.asList(
            "easter", "summer", "partner"
    );

    private static final ItemStack FILLER_DARK;
    private static final ItemStack FILLER_BORDER;
    private static final ItemStack FILLER_ACCENT;

    static {
        FILLER_DARK = makeStaticGlass((short) 15, " ");
        FILLER_BORDER = makeStaticGlass((short) 7, " ");
        FILLER_ACCENT = makeStaticGlass((short) 4, " ");
    }

    private static final int SUB_SLOT_HEADER = 4;
    private static final int SUB_SLOT_BACK   = 49;
    private static final int SUB_SLOT_HINT   = 53;

    // ── Messaging prefix ──────────────────────────────────────────────────────
    private static final String PREFIX = ChatUtil.channel("KITS");

    /** Paid rank tiers (low → high). Higher tiers inherit all kits below. */
    private static final String[] RANK_TIER_PERMS = {
            "apex.rank.warrior", "apex.rank.vanguard", "apex.rank.serpent", "apex.rank.apex"
    };
    private static final String[][] RANK_TIER_KITS = {
            {"warrior247", "warriordaily", "warriorweekly"},
            {"vanguard247", "vanguarddaily", "vanguardweekly"},
            {"serpent247", "serpentdaily", "serpentweekly"},
            {"apex247", "apexdaily", "apexweekly"},
    };

    /** Bump when default/rank/special seed loadouts change so live kits.yml migrates. */
    private static final int KIT_SEED_VERSION = 14;

    private static final String[] REMOVED_MONTHLY_KIT_IDS = {
            "defaultmonthly", "warriormonthly", "vanguardmonthly", "serpentmonthly", "apexmonthly"
    };

    private static final String[] MANAGED_SEED_KIT_IDS = {
            "default", "defaultdaily", "defaultweekly",
            "warrior247", "warriordaily", "warriorweekly",
            "vanguard247", "vanguarddaily", "vanguardweekly",
            "serpent247", "serpentdaily", "serpentweekly",
            "apex247", "apexdaily", "apexweekly",
            "specialkit", "easter", "summer", "partner"
    };

    // ── First-login loadout (held separately — not in the kit menu) ───────────
    private KitLoadout firstLoginLoadout;

    private File kitsFile;
    private FileConfiguration kitsConfig;

    public KitManager(ApexCore plugin) {
        this.plugin = plugin;
        buildFirstLoginLoadout();
        ensureKitsFile();
        loadKitsFromConfig();
        if (kitMap.isEmpty()) {
            seedDefaultKits();
            saveAllKitsToConfig();
            writeSeedVersion();
            plugin.getLogger().info("Seeded default kits to kits.yml (seed-version " + KIT_SEED_VERSION + ")");
        } else {
            migrateSeedIfNeeded();
        }
        startKitReminderTask();
    }

    public void shutdown() {
        if (kitReminderTask != null) {
            kitReminderTask.cancel();
            kitReminderTask = null;
        }
        kitReminderSignature.clear();
        claimedDefaultThisLife.clear();
    }

    /** Returns true for always-on (no-timer) kits that are gated once-per-life. */
    private boolean isAlwaysOnKit(String id) {
        return isStarterKitId(id);
    }

    /** 24/7 / default kits — their gear is tagged as Starter (un-mergeable in anvils). */
    static boolean isStarterKitId(String id) {
        if (id == null) return false;
        String lower = id.toLowerCase(Locale.ROOT);
        return "default".equals(lower) || lower.endsWith("247");
    }

    // ==========================================================================
    // FIRST-LOGIN KIT
    // ==========================================================================

    private void buildFirstLoginLoadout() {
        // One-time welcome — diamond P3U3 + Sharp III so first join can fight the mix floor.
        // Tagged Starter (no anvil merge). Respawn kits are also full diamond.
        firstLoginLoadout = new KitLoadout()
                .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                .bow(bow(2, 0, 0))
                .extra(gapple(24), carrots(32), arrows(40), fishrod(), enderPearl(4), speed(2, 2),
                        instantHeal(8), expBottle(16));
    }

    public void giveFirstLoginKit(Player p) {
        firstLoginLoadout.equip(p);
        gg.theapex.core.utils.ItemSinkUtil.tagStarterGear(p);
        claimedDefaultThisLife.add(p.getUniqueId());

        boolean quiet = plugin.getConfig().getBoolean("onboarding.enabled", true)
                && plugin.getConfig().getBoolean("onboarding.suppress-kit-chat", true);
        if (!quiet) {
            p.sendMessage(ChatUtil.color("&8&m----------------------------------"));
            p.sendMessage(ChatUtil.color("  &6&lTHE APEX &8» &fWelcome"));
            p.sendMessage(ChatUtil.color(""));
            p.sendMessage(ChatUtil.color("  &7Welcome loadout equipped &8— &fDiamond P3 U3"));
            p.sendMessage(ChatUtil.color("  &8» &7Diamond Sharp III &8· &7Power II &8— &7upgrade via &e/shop"));
            p.sendMessage(ChatUtil.color("  &8» &7Respawn kit: &e/kit"));
            p.sendMessage(ChatUtil.color("&8&m----------------------------------"));
        }
        TitleUtils.sendTitle(p, "&6&lTHE APEX", "&7Diamond P3 U3 ready", 10, 50, 12);
        p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.6f, 1f);
    }

    // ==========================================================================
    // RESPAWN KIT
    // ==========================================================================

    /** Returns the ID of the best kit this player can use without cooldown gating. */
    public String getBestRespawnKitId(Player p) {
        if (p.hasPermission("apex.rank.apex"))      return "apex247";
        if (p.hasPermission("apex.rank.serpent"))   return "serpent247";
        if (p.hasPermission("apex.rank.vanguard"))  return "vanguard247";
        if (p.hasPermission("apex.rank.warrior"))   return "warrior247";
        return "default";
    }

    /**
     * Silently clears the inventory and equips the player's best respawn kit.
     * Does NOT consume cooldown and fires no GUI messages — purely a respawn restore.
     */
    public void autoEquipRespawnKit(Player p) {
        if (!p.isOnline()) return;
        EventManager em = plugin.getEventManager();
        if (em != null) {
            java.util.UUID uuid = p.getUniqueId();
            if (em.isPlayerInEvent(p) || em.hasStashedInventory(uuid) || em.shouldSuppressRespawnKit(uuid)) {
                return;
            }
        }
        if (plugin.getWagerManager() != null && plugin.getWagerManager().shouldKeepRankedKit(p)) {
            return;
        }
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        Kit kit = getKit(getBestRespawnKitId(p));
        if (kit != null) kit.applyFresh(p);
        claimedDefaultThisLife.remove(p.getUniqueId());
        claimedDefaultThisLife.add(p.getUniqueId());
    }

    // ==========================================================================
    // KIT CONFIG (kits.yml)
    // ==========================================================================

    private void ensureKitsFile() {
        kitsFile = new File(plugin.getDataFolder(), "kits.yml");
        if (!kitsFile.exists()) {
            plugin.saveResource("kits.yml", false);
        }
        kitsConfig = YamlConfiguration.loadConfiguration(kitsFile);
    }

    public void reloadFromConfig() {
        kitsConfig = YamlConfiguration.loadConfiguration(kitsFile);
        kitMap.clear();
        allKits.clear();
        loadKitsFromConfig();
        if (kitMap.isEmpty()) {
            seedDefaultKits();
            saveAllKitsToConfig();
            writeSeedVersion();
        } else {
            migrateSeedIfNeeded();
        }
    }

    private void writeSeedVersion() {
        if (kitsConfig == null) return;
        kitsConfig.set("seed-version", KIT_SEED_VERSION);
        saveKitsFile();
    }

    /**
     * When seed-version lags the JAR, rewrite managed default/rank/special loadouts
     * and drop removed monthly kit IDs. Custom admin-created kits are preserved.
     */
    private void migrateSeedIfNeeded() {
        if (kitsConfig == null) return;
        int current = kitsConfig.getInt("seed-version", 0);
        if (current >= KIT_SEED_VERSION) return;

        plugin.getLogger().info("Migrating kits.yml seed-version " + current + " -> " + KIT_SEED_VERSION);

        for (int i = 0; i < REMOVED_MONTHLY_KIT_IDS.length; i++) {
            String id = REMOVED_MONTHLY_KIT_IDS[i];
            Kit removed = kitMap.remove(id);
            if (removed != null) allKits.remove(removed);
            kitsConfig.set("kits." + id, null);
        }

        for (int i = 0; i < MANAGED_SEED_KIT_IDS.length; i++) {
            String id = MANAGED_SEED_KIT_IDS[i];
            Kit removed = kitMap.remove(id);
            if (removed != null) allKits.remove(removed);
            kitsConfig.set("kits." + id, null);
        }

        seedDefaultKits();
        saveAllKitsToConfig();
        writeSeedVersion();
    }

    private void loadKitsFromConfig() {
        if (kitsConfig == null) return;
        if (!kitsConfig.isConfigurationSection("kits")) return;
        for (String id : kitsConfig.getConfigurationSection("kits").getKeys(false)) {
            String base = "kits." + id + ".";
            String display = kitsConfig.getString(base + "display-name", id);
            String desc = kitsConfig.getString(base + "description", "");
            String iconName = kitsConfig.getString(base + "icon", "CHEST");
            Material icon;
            try {
                icon = Material.valueOf(iconName.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                icon = Material.CHEST;
            }
            long cooldown = kitsConfig.getLong(base + "cooldown-seconds", 0L);
            String perm = kitsConfig.getString(base + "permission");
            if (perm != null && perm.trim().isEmpty()) perm = null;
            int levelReq = kitsConfig.getInt(base + "level-req", 0);
            boolean menuVisible = kitsConfig.getBoolean(base + "menu-visible", true);

            String contentsData = kitsConfig.getString(base + "contents", "");
            String armorData = kitsConfig.getString(base + "armor", "");
            ItemStack[] contents = BukkitSerialization.itemStackArrayFromBase64(contentsData);
            ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(armorData);
            KitLoadout loadout = KitLoadout.fromArrays(contents, armor);
            registerKit(new Kit(id, ChatUtil.color(display), desc, icon, cooldown, perm, levelReq, menuVisible, loadout));
        }
    }

    public void saveAllKitsToConfig() {
        kitsConfig.set("kits", null);
        for (Kit kit : allKits) {
            saveKitToConfig(kit);
        }
        saveKitsFile();
    }

    private void saveKitToConfig(Kit kit) {
        if (kit == null || kitsConfig == null) return;
        String base = "kits." + kit.getId() + ".";
        kitsConfig.set(base + "display-name", toConfigColor(kit.getDisplayName()));
        kitsConfig.set(base + "description", kit.getDescription());
        kitsConfig.set(base + "icon", kit.getIcon().name());
        kitsConfig.set(base + "cooldown-seconds", kit.getCooldownSeconds());
        kitsConfig.set(base + "permission", kit.getPermission() == null ? "" : kit.getPermission());
        kitsConfig.set(base + "level-req", kit.getLevelReq());
        kitsConfig.set(base + "menu-visible", kit.isMenuVisible());
        KitLoadout loadout = kit.getLoadout();
        if (loadout != null) {
            kitsConfig.set(base + "contents", BukkitSerialization.toBase64(loadout.toStorageContents()));
            kitsConfig.set(base + "armor", BukkitSerialization.toBase64(loadout.toStorageArmor()));
        }
    }

    private void saveKitsFile() {
        try {
            kitsConfig.save(kitsFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save kits.yml: " + e.getMessage());
        }
    }

    public void saveKitLoadout(String kitId, ItemStack[] contents, ItemStack[] armor) {
        Kit kit = getKit(kitId);
        if (kit == null) return;
        kit.loadout = KitLoadout.fromArrays(contents, armor);
        saveKitToConfig(kit);
        saveKitsFile();
    }

    public void createKit(String kitId, String displayName, ItemStack[] contents, ItemStack[] armor) {
        String id = kitId.toLowerCase(Locale.ROOT);
        KitLoadout loadout = KitLoadout.fromArrays(contents, armor);
        Kit kit = new Kit(id, ChatUtil.color(displayName), "Custom kit.", Material.DIAMOND_SWORD,
                86400L, null, 0, true, loadout);
        registerKit(kit);
        saveKitToConfig(kit);
        saveKitsFile();
    }

    public void deleteKit(String kitId) {
        if (kitId == null) return;
        String id = kitId.toLowerCase(Locale.ROOT);
        Kit removed = kitMap.remove(id);
        if (removed == null) return;
        allKits.remove(removed);
        kitsConfig.set("kits." + id, null);
        saveKitsFile();
    }

    public void updateKitMetadata(String kitId, String displayName, String description, Material icon,
                                  long cooldownSeconds, String permission, int levelReq, boolean menuVisible) {
        Kit kit = getKit(kitId);
        if (kit == null) return;
        kit.displayName = ChatUtil.color(displayName);
        kit.description = description;
        kit.icon = icon != null ? icon : Material.CHEST;
        kit.cooldownSeconds = cooldownSeconds;
        kit.permission = permission;
        kit.levelReq = levelReq;
        kit.menuVisible = menuVisible;
        saveKitToConfig(kit);
        saveKitsFile();
    }

    public void toggleMenuVisible(String kitId) {
        Kit kit = getKit(kitId);
        if (kit == null) return;
        kit.menuVisible = !kit.menuVisible;
        saveKitToConfig(kit);
        saveKitsFile();
    }

    public boolean isValidNewKitId(String id) {
        if (id == null || id.isEmpty()) return false;
        if (!id.matches("[a-z0-9_]+")) return false;
        return getKit(id) == null;
    }

    public List<String> getEditableKitIds() {
        List<String> ids = new ArrayList<String>();
        for (Kit kit : allKits) {
            ids.add(kit.getId());
        }
        ids.sort(String.CASE_INSENSITIVE_ORDER);
        return ids;
    }

    public ItemStack[] getKitContents(String kitId) {
        Kit kit = getKit(kitId);
        if (kit == null || kit.getLoadout() == null) {
            return DuelKitManager.normalizeContents(new ItemStack[36]);
        }
        return kit.getLoadout().toStorageContents();
    }

    public ItemStack[] getKitArmor(String kitId) {
        Kit kit = getKit(kitId);
        if (kit == null || kit.getLoadout() == null) {
            return DuelKitManager.normalizeArmor(new ItemStack[4]);
        }
        return kit.getLoadout().toStorageArmor();
    }

    // ==========================================================================
    // KIT REGISTRATION (seed defaults when kits.yml is empty / seed-version bump)
    // ==========================================================================

    // Ladder: full diamond (armor + sword) on every cadence. Spawn/247 is P3 mix;
    // weeklies are P3/P4 mix. Paid weeklies still spike util (pearls / Speed II / XP / heals).
    // God apples stay in /shop. P5 not from /kit. Special sets stay crates/events.
    // Monthly kits removed. 247 gear stays Starter-tagged (no anvil merge).
    private void seedDefaultKits() {

        // ── Free kits ──────────────────────────────────────────────────────────
        reg("default", "&7Default", "&7Diamond P3 U3 + Sharp II.\n&7Starter respawn kit.",
                Material.DIAMOND_SWORD, 10, null, 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(bow(2, 0, 0))
                        .extra(gapple(24), carrots(32), arrows(40), fishrod(), enderPearl(4), speed(2, 2),
                                instantHeal(8), expBottle(16)));

        reg("defaultdaily", "&aDaily Kit", "&7Pearls, heals, XP, gapples.\n&7Free once per &e24h&7. No extra armor.",
                Material.GOLDEN_APPLE, 86400, null, 0,
                new KitLoadout()
                        .extra(gapple(16), enderPearl(8), speed(2, 2), instantHeal(8), expBottle(16)));

        reg("defaultweekly", "&aWeekly Kit", "&7P3/P4 mix, Common, Prot I, Sharp V.\n&7Free once per &e7 days&7.",
                Material.DIAMOND_HELMET, 604800, null, 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 0, 0))
                        .extra(gapple(24), carrots(32), arrows(40), fishrod(), enderPearl(8), speed(2, 4),
                                instantHeal(8), expBottle(32), mysteryBook("Common"), prot1Book(), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 4, 3)));

        // ── Warrior ───────────────────────────────────────────────────────────
        reg("warrior247", "&6Warrior &7Default", "&7Diamond P3 U3 + Sharp II.\n&7Always-on rank kit.",
                Material.DIAMOND_CHESTPLATE, 10, "apex.rank.warrior", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(bow(2, 0, 0))
                        .extra(gapple(28), carrots(32), arrows(40), fishrod(), enderPearl(6), speed(2, 2),
                                instantHeal(8), expBottle(20)));

        reg("warriordaily", "&6Warrior &7Daily", "&7P3 U2 + Common, Prot I, Sharp V.\n&7Cooldown: &e24h&7.",
                Material.DIAMOND_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 2))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 2))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 2))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 2))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(bow(2, 0, 0))
                        .extra(gapple(24), carrots(32), arrows(40), fishrod(), enderPearl(4), speed(2, 3),
                                instantHeal(6), expBottle(24), mysteryBook("Common"), prot1Book(), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 3, 3)));

        reg("warriorweekly", "&6Warrior &7Weekly", "&7P3/P4 mix + Common, Sharp V.\n&7Cooldown: &e7 days&7.",
                Material.DIAMOND_CHESTPLATE, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 1, 0))
                        .extra(gapple(32), carrots(32), arrows(48), fishrod(), enderPearl(16), speed(2, 6),
                                instantHeal(8), expBottle(64), mysteryBook("Common"), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 4, 3)));

        // ── Vanguard ──────────────────────────────────────────────────────────
        reg("vanguard247", "&dVanguard &7Default", "&7Diamond P3 U3 + Sharp II.\n&7Always-on rank kit.",
                Material.DIAMOND_HELMET, 10, "apex.rank.vanguard", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(bow(2, 0, 0))
                        .extra(gapple(24), carrots(32), arrows(48), fishrod(), enderPearl(6), speed(2, 3),
                                instantHeal(5), expBottle(12)));

        reg("vanguarddaily", "&dVanguard &7Daily", "&7P3 U3 + Common, Prot I, Sharp V.\n&7Cooldown: &e24h&7.",
                Material.DIAMOND_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(bow(3, 0, 0))
                        .extra(gapple(28), carrots(32), arrows(48), fishrod(), enderPearl(6), speed(2, 4),
                                instantHeal(6), expBottle(32), mysteryBook("Common"), prot1Book(), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 3, 3)));

        reg("vanguardweekly", "&dVanguard &7Weekly", "&7P3/P4 mix + Common/Rare, Sharp V.\n&7Cooldown: &e7 days&7.",
                Material.DIAMOND_CHESTPLATE, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(4, 1, 0))
                        .extra(gapple(40), carrots(32), arrows(48), fishrod(), enderPearl(16), speed(2, 6),
                                instantHeal(10), expBottle(64), mysteryBook("Common"), mysteryBook("Rare"), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 4, 3)));

        // ── Serpent ───────────────────────────────────────────────────────────
        reg("serpent247", "&aSerpent &7Default", "&7Diamond P3 U3 + Power III.\n&7Always-on rank kit.",
                Material.DIAMOND_CHESTPLATE, 10, "apex.rank.serpent", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 2, 0, 0))
                        .bow(bow(3, 0, 0))
                        .extra(gapple(28), carrots(32), arrows(48), fishrod(), enderPearl(6), speed(2, 3),
                                instantHeal(6), expBottle(16)));

        reg("serpentdaily", "&aSerpent &7Daily", "&7P3 U3 + Common, Prot I, Sharp V.\n&7Cooldown: &e24h&7.",
                Material.DIAMOND_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 0, 0))
                        .extra(gapple(32), carrots(32), arrows(48), fishrod(), enderPearl(8), speed(2, 4),
                                instantHeal(8), expBottle(40), mysteryBook("Common"), prot1Book(), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 3, 3)));

        reg("serpentweekly", "&aSerpent &7Weekly", "&7P3/P4 mix + books, Sharp V.\n&7Cooldown: &e7 days&7.",
                Material.DIAMOND_CHESTPLATE, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(4, 1, 1))
                        .extra(gapple(48), carrots(32), arrows(64), fishrod(), enderPearl(16), speed(2, 6),
                                instantHeal(10), expBottle(64), mysteryBook("Common"), mysteryBook("Common"),
                                mysteryBook("Rare"), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 4, 3)));

        // ── Apex ──────────────────────────────────────────────────────────────
        reg("apex247", "&cAPEX &7Default", "&7P3 U3 mix (chest P4) + Sharp III.\n&7Always-on rank kit.",
                Material.DIAMOND_CHESTPLATE, 10, "apex.rank.apex", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 0, 0))
                        .extra(gapple(32), carrots(32), arrows(48), fishrod(), enderPearl(6), speed(2, 3),
                                instantHeal(6), expBottle(24)));

        reg("apexdaily", "&cAPEX &7Daily", "&7P3 U3 + Common, Prot I, Sharp V.\n&7Cooldown: &e24h&7.",
                Material.DIAMOND_HELMET, 86400, "apex.donator.daily", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 3, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 3, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 1, 0))
                        .extra(gapple(32), carrots(32), arrows(48), fishrod(), enderPearl(8), speed(2, 5),
                                instantHeal(8), expBottle(48), mysteryBook("Common"), prot1Book(), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 3, 3)));

        // Ceiling: P3/P4 mix (3x P4 + helm P3) + biggest util dump on long weekly CD.
        reg("apexweekly", "&cAPEX &7Weekly", "&7P4 mix + Common/Rare, Sharp V.\n&7Cooldown: &e7 days&7.",
                Material.DIAMOND_SWORD, 604800, "apex.donator.weekly", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3))
                        .chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3))
                        .boots(armor(Material.DIAMOND_BOOTS, 4, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 1))
                        .bow(bow(4, 2, 1))
                        .extra(gapple(48), carrots(48), arrows(64), fishrod(), enderPearl(16), speed(2, 8),
                                instantHeal(12), expBottle(64), mysteryBook("Common"), mysteryBook("Rare"), sharp5Book(),
                                armor(Material.DIAMOND_CHESTPLATE, 4, 3)));

        // ── Special Kit (loadout voucher only — not in /kit menu) ─────────────
        // Same P3/P4 mix as weeklies.
        regHidden("specialkit", "&6&lSpecial &7Kit",
                "&7Voucher loadout.\n&7P3/P4 mix + Sharp III.",
                Material.GOLDEN_CARROT, 604800, "apex.kit.voucher.special", 0,
                new KitLoadout()
                        .helm(specialArmor(Material.DIAMOND_HELMET, 3, 3, "Helmet"))
                        .chest(specialArmor(Material.DIAMOND_CHESTPLATE, 4, 3, "Chestplate"))
                        .legs(specialArmor(Material.DIAMOND_LEGGINGS, 4, 3, "Leggings"))
                        .boots(specialArmor(Material.DIAMOND_BOOTS, 3, 3, "Boots"))
                        .weapon(specialWeapon(Material.DIAMOND_SWORD, 3, 2))
                        .bow(specialBow(4, 2, 2))
                        .extra(gapple(32), carrots(32), arrows(48), fishrod(), enderPearl(12), speed(2, 5),
                                instantHeal(8), expBottle(48)));

        // ── Seasonal / exclusive special kits (P3/P4 mix, long CD) ────────────
        reg("easter", "&a&lEaster Kit", "&7P3/P4 mix seasonal.\n&7Cooldown: &e7 days&7.",
                Material.EGG, 604800, "apex.kit.easter", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3)).chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3)).boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 1, 2))
                        .extra(gapple(24), carrots(32), arrows(48), fishrod(), enderPearl(8), speed(2, 4),
                                instantHeal(6), expBottle(32)));

        reg("summer", "&e&lSummer Kit", "&7P3/P4 mix seasonal.\n&7Cooldown: &e7 days&7.",
                Material.MELON, 604800, "apex.kit.summer", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3)).chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3)).boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(3, 1, 2))
                        .extra(gapple(24), carrots(32), arrows(48), fishrod(), enderPearl(8), speed(2, 4),
                                instantHeal(6), expBottle(32)));

        reg("partner", "&d&lPartner Kit", "&7P3/P4 mix partner kit.\n&7Cooldown: &e7 days&7.",
                Material.NETHER_STAR, 604800, "apex.kit.partner", 0,
                new KitLoadout()
                        .helm(armor(Material.DIAMOND_HELMET, 3, 3)).chest(armor(Material.DIAMOND_CHESTPLATE, 4, 3))
                        .legs(armor(Material.DIAMOND_LEGGINGS, 4, 3)).boots(armor(Material.DIAMOND_BOOTS, 3, 3))
                        .weapon(weapon(Material.DIAMOND_SWORD, 3, 0, 0))
                        .bow(bow(4, 2, 2))
                        .extra(gapple(32), carrots(32), arrows(48), fishrod(), enderPearl(12), speed(2, 5),
                                instantHeal(8), expBottle(48)));
    }

    /** One-call registration helper (seed / in-memory). */
    private void reg(String id, String display, String desc, Material icon,
                     long cooldown, String perm, int levelReq, KitLoadout loadout) {
        registerKit(new Kit(id, ChatUtil.color(display), desc, icon, cooldown, perm, levelReq, true, loadout));
    }

    private void regHidden(String id, String display, String desc, Material icon,
                           long cooldown, String perm, int levelReq, KitLoadout loadout) {
        registerKit(new Kit(id, ChatUtil.color(display), desc, icon, cooldown, perm, levelReq, false, loadout));
    }

    private void registerKit(Kit kit) {
        kitMap.put(kit.getId(), kit);
        allKits.add(kit);
    }

    public Kit getKit(String id) {
        return id != null ? kitMap.get(id.toLowerCase()) : null;
    }

    // ==========================================================================
    // HUB GUI
    // ==========================================================================

    public void openHubGUI(Player p) {
        Inventory gui = Bukkit.createInventory(new HubGUIHolder(), 54, HUB_TITLE);
        PlayerData data = plugin.getPlayerDataManager().getData(p.getUniqueId());
        int level = (data != null) ? data.getProfileLevel() : 0;

        fillBorders(gui);
        gui.setItem(HUB_SLOT_HEADER, buildHubHeader(p));

        int freeReady = countReadyInCategory(p, "free");
        int rankReady = countReadyInCategory(p, "rank");
        int specialReady = countReadyInCategory(p, "special");

        gui.setItem(HUB_SLOT_FREE, buildHubCategoryItem(p, "free", Material.DIAMOND_SWORD,
                "&f&lStarter & Rewards",
                "Diamond starter plus free weekly set.",
                "&7Everyone can use these.",
                freeReady, true));

        boolean hasRank = getRankPermission(p) != null;
        if (hasRank) {
            gui.setItem(HUB_SLOT_RANK, buildHubCategoryItem(p, "rank", Material.DIAMOND_CHESTPLATE,
                    "&e&lRank Kits",
                    "Diamond kits — paid weeklies dump util (P3/P4 mix).",
                    "&aUnlocked &8— &f" + ChatColor.stripColor(getRankLabel(p)),
                    rankReady, true));
        } else {
            gui.setItem(HUB_SLOT_RANK, buildHubCategoryItem(p, "rank", Material.DIAMOND_CHESTPLATE,
                    "&7Rank Kits",
                    "Preview rank loadouts before you buy.",
                    "&7Browse locked kits &8— &fstore.theapex.gg",
                    rankReady, false));
        }

        boolean specialUnlocked = hasAnySpecialKitAccess(p);
        if (specialUnlocked) {
            gui.setItem(HUB_SLOT_SPECIAL, buildHubCategoryItem(p, "special", Material.ENDER_CHEST,
                    "&d&lSpecial Kits",
                    "Class loadouts, seasonal events, and partner gear.",
                    "&aUnlocked &8— &f" + countUnlockedSpecialKits(p) + "/" + SPECIAL_KIT_IDS.size() + " available",
                    specialReady, true));
        } else {
            gui.setItem(HUB_SLOT_SPECIAL, buildHubCategoryItem(p, "special", Material.ENDER_CHEST,
                    "&7Special Kits",
                    "Class loadouts, seasonal events, and partner gear.",
                    "&7Browse locked kits &8— &franks, events, partners",
                    specialReady, false));
        }

        Kit bestKit = getKit(getBestRespawnKitId(p));
        String bestKitName = bestKit != null ? ChatColor.stripColor(bestKit.getDisplayName()) : "Default";
        int totalReady = freeReady + rankReady + specialReady;
        List<String> playerLore = new ArrayList<String>();
        playerLore.add(GUI_DIVIDER);
        playerLore.add("&7Level &8» &e" + level);
        playerLore.add("&7Rank &8» &f" + getRankDisplay(p));
        playerLore.add("&7Respawn kit &8» &f" + bestKitName);
        playerLore.add("");
        if (totalReady > 0) {
            playerLore.add("&a" + totalReady + " kit" + (totalReady == 1 ? "" : "s") + " ready to claim!");
            if (freeReady > 0) playerLore.add("&8│ &7Starter: &a" + freeReady);
            if (rankReady > 0) playerLore.add("&8│ &7Rank: &a" + rankReady);
            if (specialReady > 0) playerLore.add("&8│ &7Special: &a" + specialReady);
        } else {
            playerLore.add("&7No timed kits ready right now.");
        }
        playerLore.add(GUI_DIVIDER);

        gui.setItem(HUB_SLOT_PLAYER, new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setSkullOwner(p.getName())
                .setName("&6&l" + p.getName())
                .setLore(playerLore)
                .build());

        gui.setItem(HUB_SLOT_FOOTER, buildHubFooter());

        p.openInventory(gui);
        sound(p, Sound.CHEST_OPEN);
    }

    private ItemStack buildHubHeader(Player p) {
        List<String> lore = new ArrayList<>();
        lore.add(GUI_DIVIDER);
        lore.add("&7Pick a category, then click a kit to claim.");
        lore.add("&7Right-click any kit to &fpreview &7gear first.");
        lore.add("");
        lore.add("&6&lTips");
        lore.add("&8│ &7Timed kits show when they are ready.");
        lore.add("&8│ &7Higher ranks unlock more loadouts below yours.");
        lore.add("&8│ &7You cannot open this menu in combat.");
        lore.add(GUI_DIVIDER);
        return new ItemBuilder(Material.NETHER_STAR).addGlow()
                .setName("&6&l✦ &e&lYour Kits &6&l✦")
                .setLore(lore)
                .build();
    }

    private ItemStack buildHubFooter() {
        return new ItemBuilder(Material.BOOK)
                .setName("&6&lHow to use")
                .setLore(
                        GUI_DIVIDER,
                        "&e1. &7Choose &fStarter&7, &fRank&7, or &fSpecial&7.",
                        "&e2. &7Left-click a kit to &aequip&7.",
                        "&e3. &7Right-click to &fpreview &7before equipping.",
                        "",
                        "&7Shortcut: &f/kit <name>",
                        GUI_DIVIDER
                ).build();
    }

    private boolean hasAnySpecialKitAccess(Player p) {
        return p.hasPermission("apex.kit.special")
                || p.hasPermission("apex.kit.easter")
                || p.hasPermission("apex.kit.summer")
                || p.hasPermission("apex.kit.partner");
    }

    private int countUnlockedSpecialKits(Player p) {
        int count = 0;
        for (String id : SPECIAL_KIT_IDS) {
            Kit kit = getKit(id);
            if (kit != null && hasKitPermission(p, kit)) count++;
        }
        return count;
    }

    private ItemStack buildHubCategoryItem(Player p, String category, Material mat, String name,
                                           String line1, String line2, int readyCount, boolean unlocked) {
        ItemBuilder b = new ItemBuilder(mat).setName(name);
        List<String> lore = new ArrayList<String>();
        lore.add(GUI_DIVIDER);
        lore.add(ChatUtil.color("&7" + line1));
        lore.add(ChatUtil.color(line2));
        lore.add("");
        if (unlocked) {
            lore.add(ChatUtil.color("&a&l✔ Unlocked"));
        } else {
            lore.add(ChatUtil.color("&c&l✘ Locked"));
        }
        if (readyCount > 0) {
            lore.add(ChatUtil.color("&a" + readyCount + " ready to claim!"));
            b.addGlow();
        } else if (!unlocked && ("rank".equals(category) || "special".equals(category))) {
            lore.add(ChatUtil.color("&7Click to browse locked kits."));
        } else if (!unlocked) {
            lore.add(ChatUtil.color("&7Available via ranks or crates."));
        }
        lore.add("");
        lore.add(ChatUtil.color("&eClick to browse!"));
        lore.add(GUI_DIVIDER);
        b.setLore(lore);
        return b.build();
    }

    private int countReadyInCategory(Player p, String category) {
        int ready = 0;
        for (String id : getKitIdsForCategory(p, category)) {
            Kit kit = getKit(id);
            if (kit == null) continue;
            if (!hasKitPermission(p, kit)) continue;
            if (isKitOnCooldown(p, kit.getId())) continue;
            if (kit.getCooldownSeconds() <= 0 && !isTimedRewardKit(id)) continue;
            ready++;
        }
        return ready;
    }

    private boolean isTimedRewardKit(String id) {
        if (id == null) return false;
        String lower = id.toLowerCase(Locale.ROOT);
        return lower.contains("weekly") || lower.contains("daily")
                || "easter".equals(lower) || "summer".equals(lower) || "partner".equals(lower);
    }

    private List<String> getKitIdsForCategory(Player p, String category) {
        switch (category.toLowerCase(Locale.ROOT)) {
            case "free":
                return Arrays.asList("default", "defaultdaily", "defaultweekly");
            case "rank":
            case "donator":
                return getRankKitIds(p);
            case "special":
                return new ArrayList<String>(SPECIAL_KIT_IDS);
            default:
                return Collections.emptyList();
        }
    }

    // ==========================================================================
    // SUB GUI
    // ==========================================================================

    public void openSubGUI(Player p, String category) {
        String cat = category.toLowerCase(Locale.ROOT);
        String title;
        List<String> kitIds;

        switch (cat) {
            case "free":
                title = ChatUtil.color("&8» &fStarter Kits");
                kitIds = Arrays.asList("default", "defaultdaily", "defaultweekly");
                break;
            case "rank":
            case "donator":
                title = buildRankTitle(p);
                kitIds = getRankKitIds(p);
                break;
            case "special":
                title = ChatUtil.color("&8» &dSpecial Kits");
                kitIds = new ArrayList<String>(SPECIAL_KIT_IDS);
                break;
            default:
                return;
        }

        Map<Integer, String> slotMap = new HashMap<Integer, String>(kitIds.size() * 2);
        Inventory gui = Bukkit.createInventory(new SubGUIHolder(category, slotMap), 54, title);
        fillBorders(gui);

        gui.setItem(SUB_SLOT_HEADER, buildSubHeader(p, cat));
        if ("rank".equals(cat) || "donator".equals(cat)) {
            layoutGroupedKits(gui, slotMap, p, kitIds);
        } else if ("special".equals(cat)) {
            layoutSpecialKits(gui, slotMap, p, kitIds);
        } else {
            layoutSimpleKits(gui, slotMap, p, kitIds, cat);
        }

        gui.setItem(SUB_SLOT_BACK, new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setName("&c&l« Back")
                .setLore(GUI_DIVIDER, "&7Return to the kit menu.", GUI_DIVIDER)
                .build());
        gui.setItem(SUB_SLOT_HINT, new ItemBuilder(Material.PAPER)
                .setName("&7Controls")
                .setLore(
                        GUI_DIVIDER,
                        "&eLeft-click &7— equip kit",
                        "&7Right-click &7— preview loadout",
                        GUI_DIVIDER
                ).build());

        p.openInventory(gui);
        sound(p, Sound.CLICK);
    }

    private ItemStack buildSubHeader(Player p, String category) {
        String titleLine;
        String subtitle;
        switch (category) {
            case "free":
                titleLine = "&fStarter Kits";
                subtitle = "&7Diamond starter and free weekly set.";
                break;
            case "rank":
            case "donator":
                titleLine = "&6Rank Kits";
                if (getRankTier(p) < 0) {
                    subtitle = "&7Diamond always-on, daily & weekly &8— &fstore.theapex.gg";
                } else {
                    subtitle = "&7Your rank kits &8— &7always-on, daily, weekly";
                }
                break;
            case "special":
                titleLine = "&dSpecial Kits";
                subtitle = "&7Class loadouts, seasonal events, and partner gear.";
                break;
            default:
                titleLine = "&7Kits";
                subtitle = "&7Select a kit below.";
        }
        Material headerIcon = "special".equals(category) ? Material.ENDER_CHEST : Material.CHEST;
        return new ItemBuilder(headerIcon)
                .setName("&6&l" + titleLine)
                .setLore(GUI_DIVIDER, subtitle, GUI_DIVIDER)
                .build();
    }

    private void layoutSimpleKits(Inventory gui, Map<Integer, String> slotMap, Player p,
                                  List<String> kitIds, String category) {
        String sectionName = "free".equals(category) ? "&fFree Rewards" : "&6Class Loadouts";
        List<String> sorted = sortKitIdsForDisplay(kitIds, p);
        gui.setItem(13, buildSectionLabel(sectionName));
        int[] slots = getSlotsForCount(sorted.size());
        for (int i = 0; i < sorted.size() && i < slots.length; i++) {
            String kid = sorted.get(i);
            Kit k = getKit(kid);
            if (k == null) continue;
            gui.setItem(slots[i], buildKitDisplayItem(k, p));
            slotMap.put(slots[i], kid);
        }
    }

    private void layoutGroupedKits(Inventory gui, Map<Integer, String> slotMap, Player p, List<String> kitIds) {
        String[][] sections = {
                {"&eAlways On", "always"},
                {"&bDaily", "daily"},
                {"&aWeekly", "weekly"}
        };
        int row = 1;
        for (String[] section : sections) {
            List<String> sectionIds = filterKitIdsBySection(kitIds, section[1]);
            if (sectionIds.isEmpty()) continue;
            List<String> sorted = sortKitIdsForDisplay(sectionIds, p);
            int rowBase = row * 9;
            if (row > 4) break;
            gui.setItem(rowBase + 1, buildSectionLabel(section[0]));
            int col = 2;
            for (String kid : sorted) {
                if (col > 7) {
                    row++;
                    rowBase = row * 9;
                    col = 2;
                }
                if (row > 4) break;
                Kit k = getKit(kid);
                if (k == null) continue;
                int slot = rowBase + col;
                gui.setItem(slot, buildKitDisplayItem(k, p));
                slotMap.put(slot, kid);
                col++;
            }
            row++;
        }
    }

    private void layoutSpecialKits(Inventory gui, Map<Integer, String> slotMap, Player p, List<String> kitIds) {
        String[][] sections = {
                {"&6Class Loadouts", "class", "4"},
                {"&aSeasonal", "seasonal", "5"},
                {"&dExclusive", "exclusive", "2"}
        };
        int row = 1;
        for (String[] section : sections) {
            List<String> sectionIds = filterSpecialKitIdsBySection(kitIds, section[1]);
            if (sectionIds.isEmpty()) continue;
            List<String> sorted = sortKitIdsForDisplay(sectionIds, p);
            int rowBase = row * 9;
            if (row > 4) break;
            gui.setItem(rowBase + 1, buildSectionLabel(section[0], Short.parseShort(section[2])));
            int col = 2;
            for (String kid : sorted) {
                if (col > 7) {
                    row++;
                    rowBase = row * 9;
                    col = 2;
                }
                if (row > 4) break;
                Kit k = getKit(kid);
                if (k == null) continue;
                int slot = rowBase + col;
                gui.setItem(slot, buildKitDisplayItem(k, p));
                slotMap.put(slot, kid);
                col++;
            }
            row++;
        }
    }

    private List<String> filterSpecialKitIdsBySection(List<String> kitIds, String section) {
        List<String> out = new ArrayList<String>();
        for (String id : kitIds) {
            String lower = id.toLowerCase(Locale.ROOT);
            switch (section) {
                case "class":
                    // Class kits removed (Bard retired) — keep section empty
                    break;
                case "seasonal":
                    if ("easter".equals(lower) || "summer".equals(lower)) out.add(id);
                    break;
                case "exclusive":
                    if ("partner".equals(lower)) out.add(id);
                    break;
                default:
                    break;
            }
        }
        return out;
    }

    private List<String> filterKitIdsBySection(List<String> kitIds, String section) {
        List<String> out = new ArrayList<>();
        for (String id : kitIds) {
            String lower = id.toLowerCase(Locale.ROOT);
            switch (section) {
                case "weekly":
                    if (lower.contains("weekly")) out.add(id);
                    break;
                case "daily":
                    if (lower.contains("daily")) out.add(id);
                    break;
                case "always":
                default:
                    if (!lower.contains("weekly") && !lower.contains("daily") && !lower.contains("monthly")) {
                        out.add(id);
                    }
                    break;
            }
        }
        return out;
    }

    private List<String> sortKitIdsForDisplay(List<String> kitIds, Player p) {
        List<String> sorted = new ArrayList<>(kitIds);
        sorted.sort((a, b) -> {
            int pa = kitDisplayPriority(a, p);
            int pb = kitDisplayPriority(b, p);
            if (pa != pb) return Integer.compare(pa, pb);
            Kit ka = getKit(a);
            Kit kb = getKit(b);
            String na = ka != null ? ChatColor.stripColor(ka.getDisplayName()) : a;
            String nb = kb != null ? ChatColor.stripColor(kb.getDisplayName()) : b;
            return na.compareToIgnoreCase(nb);
        });
        return sorted;
    }

    /** Lower = shown first (ready, then cooldown, then locked). */
    private int kitDisplayPriority(String kitId, Player p) {
        Kit kit = getKit(kitId);
        if (kit == null) return 3;
        if (!hasKitPermission(p, kit)) return 2;
        if (isKitOnCooldown(p, kit.getId())) return 1;
        return 0;
    }

    private ItemStack buildSectionLabel(String name) {
        return buildSectionLabel(name, (short) 7);
    }

    private ItemStack buildSectionLabel(String name, short glassColor) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, glassColor)
                .setName(name)
                .setLore("&7Kits in this group")
                .build();
    }

    private String buildRankTitle(Player p) {
        String rankLabel;
        if (p.hasPermission("apex.rank.apex"))          rankLabel = "&6APEX";
        else if (p.hasPermission("apex.rank.serpent"))  rankLabel = "&aSerpent";
        else if (p.hasPermission("apex.rank.vanguard")) rankLabel = "&dVanguard";
        else if (p.hasPermission("apex.rank.warrior")) rankLabel = "&bWarrior";
        else return ChatUtil.color("&8» &6Rank Kits &8— &7Preview");
        return ChatUtil.color("&8» &6Rank Kits &8— " + rankLabel);
    }

    private List<String> getRankKitIds(Player p) {
        int tier = getRankTier(p);
        if (tier < 0) {
            // No rank — locked preview of every exclusive kit
            List<String> preview = new ArrayList<>();
            for (int i = RANK_TIER_KITS.length - 1; i >= 0; i--) {
                preview.addAll(Arrays.asList(RANK_TIER_KITS[i]));
            }
            return preview;
        }
        List<String> ids = new ArrayList<>();
        for (int i = 0; i <= tier; i++) {
            ids.addAll(Arrays.asList(RANK_TIER_KITS[i]));
        }
        return ids;
    }

    /** Highest paid rank tier, or -1 if none. */
    private int getRankTier(Player p) {
        for (int i = RANK_TIER_PERMS.length - 1; i >= 0; i--) {
            if (p.hasPermission(RANK_TIER_PERMS[i])) return i;
        }
        return -1;
    }

    /**
     * Rank kits inherit downward (Serpent may claim Warrior/Vanguard kits).
     * {@code apex.donator.daily} / {@code apex.donator.weekly} are shared node names on
     * timed kits — gate by kit id + rank tier, not "any rank sees every weekly kit".
     */
    private boolean hasKitPermission(Player p, Kit kit) {
        if (kit == null || kit.getPermission() == null) return true;
        String perm = kit.getPermission();
        if ("apex.donator.daily".equals(perm)) {
            return canClaimDonatorDailyKit(p, kit.getId());
        }
        if ("apex.donator.weekly".equals(perm)) {
            return canClaimDonatorWeeklyKit(p, kit.getId());
        }
        for (int i = 0; i < RANK_TIER_PERMS.length; i++) {
            if (RANK_TIER_PERMS[i].equals(perm)) {
                return getRankTier(p) >= i;
            }
        }
        if ("bard".equals(kit.getId()) || "bardplus".equals(kit.getId())) {
            return false; // retired class kits
        }
        return p.hasPermission(perm);
    }

    /** Lowest paid rank tier required for a timed kit id (0=Warrior … 3=APEX). Free kits return -1. */
    private int getMinRankTierForKitId(String kitId) {
        if (kitId == null) return Integer.MAX_VALUE;
        String id = kitId.toLowerCase(Locale.ROOT);
        if (id.startsWith("warrior")) return 0;
        if (id.startsWith("vanguard")) return 1;
        if (id.startsWith("serpent")) return 2;
        if (id.startsWith("apex")) return 3;
        return -1;
    }

    private boolean canClaimDonatorDailyKit(Player p, String kitId) {
        if ("default".equals(kitId) || kitId == null) return true;
        int required = getMinRankTierForKitId(kitId);
        if (required < 0) return true;
        int tier = getRankTier(p);
        if (tier >= required) return true;
        return p.hasPermission("apex.donator.daily");
    }

    private boolean canClaimDonatorWeeklyKit(Player p, String kitId) {
        if ("defaultweekly".equals(kitId)) return true;
        int required = getMinRankTierForKitId(kitId);
        if (required < 0) return true;
        int tier = getRankTier(p);
        if (tier >= required) return true;
        return p.hasPermission("apex.donator.weekly");
    }

    private int[] getSlotsForCount(int count) {
        if (count == 1) return new int[]{22};
        if (count == 2) return new int[]{21, 23};
        if (count == 3) return new int[]{20, 22, 24};
        if (count <= 4) return new int[]{20, 21, 23, 24};
        if (count <= 7) return new int[]{20, 21, 22, 23, 24, 30, 32};
        return new int[]{19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
    }

    // ==========================================================================
    // CLICK HANDLER
    // ==========================================================================

    public void handleKitClick(Player p, int slot, ClickType clickType, InventoryHolder holder) {
        if (holder instanceof HubGUIHolder) {
            switch (slot) {
                case HUB_SLOT_FREE:    openSubGUI(p, "free"); break;
                case HUB_SLOT_RANK:    openSubGUI(p, "rank"); break;
                case HUB_SLOT_SPECIAL: openSubGUI(p, "special"); break;
            }
            return;
        }

        if (holder instanceof SubGUIHolder) {
            SubGUIHolder sub = (SubGUIHolder) holder;
            if (slot == SUB_SLOT_BACK || slot == SUB_SLOT_HINT) {
                if (slot == SUB_SLOT_BACK) openHubGUI(p);
                return;
            }
            String kitId = sub.getKitId(slot);
            if (kitId == null) return;
            Kit kit = getKit(kitId);
            if (kit == null) return;
            if (clickType == ClickType.RIGHT && kit.hasPreview()) {
                openPreviewGUI(p, kit, sub.getCategory());
                sound(p, Sound.CLICK);
                return;
            }
            attemptClaimKit(p, kit);
            return;
        }

        if (holder instanceof PreviewGUIHolder) {
            PreviewGUIHolder ph = (PreviewGUIHolder) holder;
            if (slot == 45) {
                // Back button — return to sub/admin depending on origin.
                if ("admin".equals(ph.getFromCategory())) {
                    if (p.hasPermission("apex.admin")) {
                        plugin.getKitEditorGUIHandler().openList(p);
                    } else {
                        p.closeInventory();
                    }
                } else {
                    openSubGUI(p, ph.getFromCategory());
                }
                return;
            }
            if (slot == 49) {
                // Claim button — only works from player-facing preview.
                if ("admin".equals(ph.getFromCategory())) return;
                Kit kit = findKitByPreviewTitle(p);
                if (kit != null) attemptClaimKit(p, kit);
            }
            return;
        }
    }

    /**
     * Resolves the kit a player is currently previewing by matching the
     * inventory title against known kit display names. Used so the claim
     * button on the preview screen can find its target without adding
     * another field to {@link PreviewGUIHolder}.
     */
    private Kit findKitByPreviewTitle(Player p) {
        if (p.getOpenInventory() == null) return null;
        String title = p.getOpenInventory().getTitle();
        if (title == null) return null;
        String stripped = ChatColor.stripColor(title);
        for (Kit kit : allKits) {
            if (stripped.contains(ChatColor.stripColor(kit.getDisplayName()))) return kit;
        }
        return null;
    }

    // ==========================================================================
    // KIT CLAIM
    // ==========================================================================

    /**
     * @return true if the kit was added to inventory, false if blocked by
     *         permission/level/cooldown/reentry — callers should use this to
     *         decide whether to consume/refund vouchers.
     */
    private boolean attemptClaimKit(Player p, Kit kit) {
        UUID uuid = p.getUniqueId();
        if (!claiming.add(uuid)) return false;
        try {
            boolean hasPerm = hasKitPermission(p, kit);
            if (!hasPerm) {
                p.sendMessage(PREFIX + ChatUtil.color("&cThis kit requires a rank. &7Visit &fstore.theapex.gg"));
                TitleUtils.sendTitle(p, "&c&lLOCKED", "&7Rank required", 10, 40, 10);
                sound(p, Sound.ANVIL_BREAK);
                return false;
            }

            if (isAlwaysOnKit(kit.getId()) && claimedDefaultThisLife.contains(uuid)) {
                p.sendMessage(PREFIX + ChatUtil.color("&eYou already claimed your kit this life. &7It refreshes on respawn."));
                TitleUtils.sendTitle(p, "&e&lONCE PER LIFE", "&7Refreshes on respawn", 10, 40, 10);
                sound(p, Sound.ANVIL_BREAK);
                return false;
            }

            if (isKitOnCooldown(p, kit.getId())) {
                long left = getCooldownSecondsLeft(p, kit.getId());
                String time = formatTime(left);
                p.sendMessage(PREFIX + ChatUtil.color("&eCooldown: &f" + time + " &7remaining."));
                TitleUtils.sendTitle(p, "&e&lCOOLDOWN", "&7" + time + " remaining", 10, 40, 10);
                sound(p, Sound.ANVIL_BREAK);
                return false;
            }

            p.setItemOnCursor(null);
            kit.applyVoucher(p);
            setKitCooldown(p, kit.getId(), kit.getCooldownSeconds());
            if (isAlwaysOnKit(kit.getId())) claimedDefaultThisLife.add(uuid);

            p.sendMessage(PREFIX + ChatUtil.color("&aAdded &f" + kit.getDisplayName() + " &ato your inventory."));
            TitleUtils.sendTitle(p, "&a&lCLAIMED", "&f" + ChatColor.stripColor(kit.getDisplayName()), 10, 40, 10);
            sound(p, Sound.LEVEL_UP);
            p.closeInventory();
            kitReminderSignature.remove(uuid);
            if (plugin.getAnalyticsManager() != null) {
                plugin.getAnalyticsManager().recordKitClaim();
            }
            return true;
        } finally {
            claiming.remove(uuid);
        }
    }

    /**
     * Returns true if the kit would currently succeed if claimed
     * (no permission/level/cooldown blocks). Used by voucher redemption
     * so we can validate before consuming the voucher item.
     */
    public boolean canClaimKit(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        if (kit == null) return false;
        if (!hasKitPermission(p, kit)) return false;
        if (isKitOnCooldown(p, kit.getId())) return false;
        if (isAlwaysOnKit(kit.getId()) && claimedDefaultThisLife.contains(p.getUniqueId())) return false;
        return true;
    }

    /**
     * Voucher-aware eligibility check. Loadout vouchers are rare "gear
     * packages" — the only thing that should stop them is a missing kit id.
     * Rank, level, and cooldown are explicitly NOT checked here.
     */
    public boolean canRedeemVoucherKit(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        return kit != null;
    }

    /**
     * External entry point — used by admin commands, etc.
     *
     * Returns the REAL success of the kit claim so the caller can consume or
     * refund vouchers based on the outcome. Honors permission/level/cooldown.
     */
    public boolean claimKitByExternal(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        if (kit == null) {
            p.sendMessage(PREFIX + ChatUtil.color("&cKit &f" + kitId + " &cnot found."));
            return false;
        }
        return attemptClaimKit(p, kit);
    }

    /**
     * Loadout-voucher redemption path. Unlike a normal kit claim, this
     * BYPASSES the permission/level/cooldown gates — a loadout voucher is
     * a rare "gear package" item; if the player holds one, they've already
     * paid for the privilege. We just hand over the contents.
     *
     * <p>Still honors the reentry guard so rapid double-click can't dupe.
     *
     * @return true if items were actually applied.
     */
    public boolean claimVoucherKit(Player p, String kitId) {
        if (p == null || kitId == null) return false;
        Kit kit = getKit(kitId.trim().toLowerCase());
        if (kit == null) {
            p.sendMessage(PREFIX + ChatUtil.color("&cKit &f" + kitId + " &cnot found."));
            return false;
        }
        UUID uuid = p.getUniqueId();
        if (!claiming.add(uuid)) return false;
        try {
            p.setItemOnCursor(null);
            kit.applyVoucher(p);
            // Deliberately NOT calling setKitCooldown — voucher redemption
            // is independent of the rank-kit cooldown ladder. A player can
            // still claim their normal rank kit on its own schedule.
            p.sendMessage(PREFIX + ChatUtil.color("&aAdded &f" + kit.getDisplayName() + " &ato your inventory."));
            TitleUtils.sendTitle(p, "&a&lCLAIMED", "&f" + ChatColor.stripColor(kit.getDisplayName()), 10, 40, 10);
            sound(p, Sound.LEVEL_UP);
            p.closeInventory();
            return true;
        } finally {
            claiming.remove(uuid);
        }
    }

    // ==========================================================================
    // KIT DISPLAY ITEM
    // ==========================================================================

    private ItemStack buildKitDisplayItem(Kit kit, Player p) {
        boolean hasPerm     = hasKitPermission(p, kit);
        boolean locked      = !hasPerm;
        boolean onCd        = !locked && isKitOnCooldown(p, kit.getId());
        boolean usedThisLife = !locked && !onCd
                && isAlwaysOnKit(kit.getId())
                && claimedDefaultThisLife.contains(p.getUniqueId());

        ItemStack item = new ItemStack(kit.getIcon());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String cleanName = ChatColor.stripColor(kit.getDisplayName());
        if (locked)         meta.setDisplayName(ChatUtil.color("&c" + cleanName + " &8[Locked]"));
        else if (onCd || usedThisLife) meta.setDisplayName(ChatUtil.color("&e" + cleanName));
        else                meta.setDisplayName(ChatUtil.color("&a" + cleanName));

        List<String> lore = new ArrayList<>();
        if (kit.getDescription() != null) {
            for (String line : kit.getDescription().split("\n")) {
                lore.add(ChatUtil.color(line));
            }
            lore.add("");
        }

        if (locked) {
            lore.add(ChatUtil.color("&cNeeds rank &8— &fstore.theapex.gg"));
        } else if (usedThisLife) {
            lore.add(ChatUtil.color("&eClaimed &8— &7refreshes on respawn"));
        } else if (onCd) {
            long left = getCooldownSecondsLeft(p, kit.getId());
            lore.add(ChatUtil.color("&eReady in &f" + formatTime(left)));
        } else {
            lore.add(ChatUtil.color("&aReady to claim"));
        }

        if (!locked && !onCd && !usedThisLife) lore.add(ChatUtil.color("&eLeft-click &7to claim"));
        if (kit.hasPreview()) lore.add(ChatUtil.color("&7Right-click &7to preview"));

        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_POTION_EFFECTS);
        item.setItemMeta(meta);
        return item;
    }

    // ==========================================================================
    // PREVIEW GUI
    // ==========================================================================

    public void openPreviewGUI(Player p, Kit kit, String fromCategory) {
        String title = PREVIEW_PREFIX + ChatColor.stripColor(kit.getDisplayName());
        // Bukkit truncates titles over 32 chars on 1.8.
        if (title.length() > 32) title = title.substring(0, 32);

        Inventory inv = Bukkit.createInventory(new PreviewGUIHolder(fromCategory), 54, title);

        // ── APEX-themed border (gold accents + dark frame) ────────────────────
        ItemStack gold  = glass((short) 4,  " ");  // orange/gold
        ItemStack black = glass((short) 15, " ");
        ItemStack gray  = glass((short) 7,  " ");
        for (int i = 0; i < 54; i++) {
            boolean corner = i == 0 || i == 8 || i == 45 || i == 53;
            boolean topBottom = i < 9 || i >= 45;
            boolean sideEdge = (i % 9 == 0 || i % 9 == 8);
            if (corner) inv.setItem(i, gold);
            else if (topBottom) inv.setItem(i, black);
            else if (sideEdge)  inv.setItem(i, gray);
        }

        // ── Header banner ─────────────────────────────────────────────────────
        inv.setItem(4, new ItemBuilder(kit.getIcon()).addGlow()
                .setName("&6&l" + ChatColor.stripColor(kit.getDisplayName()))
                .setLore(buildHeaderLore(p, kit))
                .build());

        // ── Loadout pieces (array-mode kits.yml + legacy seed builders) ───────
        KitLoadout lo = kit.getLoadout();
        PreviewPieces pieces = lo != null ? lo.toPreviewPieces() : PreviewPieces.EMPTY;

        // ── Mannequin (armor stack, col 1) ────────────────────────────────────
        inv.setItem(10, armorOrPlaceholder(pieces.helm,  Material.IRON_HELMET,     "Helmet"));
        inv.setItem(19, armorOrPlaceholder(pieces.chest, Material.IRON_CHESTPLATE, "Chestplate"));
        inv.setItem(28, armorOrPlaceholder(pieces.legs,  Material.IRON_LEGGINGS,   "Leggings"));
        inv.setItem(37, armorOrPlaceholder(pieces.boots, Material.IRON_BOOTS,      "Boots"));

        // ── Weapons column (col 3) ────────────────────────────────────────────
        if (pieces.weapon != null) inv.setItem(21, pieces.weapon.clone());
        if (pieces.bow != null)    inv.setItem(30, pieces.bow.clone());
        inv.setItem(12, new ItemBuilder(Material.WOOD_SWORD)
                .setName("&e&lGear")
                .setLore(ChatUtil.color("&7Weapon and bow"))
                .build());

        // ── Extras grid (right side — enough slots for a laid-out kit inv) ───
        int[] extraSlots = {
                15, 16,
                22, 23, 24, 25,
                29, 31, 32, 33, 34,
                38, 39, 40, 41, 42, 43
        };
        int count = Math.min(pieces.extras.size(), extraSlots.length);
        for (int i = 0; i < count; i++) {
            inv.setItem(extraSlots[i], pieces.extras.get(i).clone());
        }
        inv.setItem(14, new ItemBuilder(Material.CHEST)
                .setName("&e&lExtras")
                .setLore(ChatUtil.color("&7Potions, food, arrows, and more"))
                .build());

        // ── Status / claim footer ─────────────────────────────────────────────
        inv.setItem(49, buildClaimButton(p, kit));
        inv.setItem(45, new ItemBuilder(Material.ARROW)
                .setName("&c&l« Back to list")
                .setLore(ChatUtil.color("&7Return to the kit category"))
                .build());

        p.openInventory(inv);
        sound(p, Sound.CHEST_OPEN);
    }

    private List<String> buildHeaderLore(Player p, Kit kit) {
        List<String> lore = new ArrayList<>();
        lore.add(GUI_DIVIDER);
        long cd = kit.getCooldownSeconds();
        if (cd <= 0) {
            lore.add(ChatUtil.color("&7Cooldown: &aNone"));
        } else {
            lore.add(ChatUtil.color("&7Cooldown: &e" + formatCooldown(cd)));
        }
        if (kit.getPermission() != null) {
            boolean has = hasKitPermission(p, kit);
            lore.add(ChatUtil.color("&7Access: " + (has ? "&aUnlocked" : "&cRank required")));
        }
        long left = getCooldownSecondsLeft(p, kit.getId());
        boolean usedThisLife = hasKitPermission(p, kit) && left <= 0
                && isAlwaysOnKit(kit.getId())
                && claimedDefaultThisLife.contains(p.getUniqueId());
        if (usedThisLife) {
            lore.add(ChatUtil.color("&7Status: &eClaimed &8— &7refreshes on respawn"));
        } else if (left > 0) {
            lore.add(ChatUtil.color("&7Status: &eReady in " + formatCooldown(left)));
        } else if (hasKitPermission(p, kit)) {
            lore.add(ChatUtil.color("&7Status: &aReady to claim"));
        } else {
            lore.add(ChatUtil.color("&7Status: &cLocked"));
        }
        lore.add(GUI_DIVIDER);
        return lore;
    }

    private ItemStack buildClaimButton(Player p, Kit kit) {
        boolean permOk = hasKitPermission(p, kit);
        boolean cdOk   = !isKitOnCooldown(p, kit.getId());
        boolean usedThisLife = permOk && cdOk
                && isAlwaysOnKit(kit.getId())
                && claimedDefaultThisLife.contains(p.getUniqueId());

        if (permOk && cdOk && !usedThisLife) {
            return new ItemBuilder(Material.EMERALD_BLOCK).addGlow()
                    .setName("&a&lClaim Kit")
                    .setLore(ChatUtil.color("&7Adds items to your inventory."),
                             ChatUtil.color("&7Does not clear what you have."),
                             "",
                             ChatUtil.color("&eClick to claim!"))
                    .build();
        }
        if (!permOk) {
            return new ItemBuilder(Material.REDSTONE_BLOCK)
                    .setName("&c&lRank Locked")
                    .setLore(ChatUtil.color("&7Purchase a rank at"),
                             ChatUtil.color("&fstore.theapex.gg"))
                    .build();
        }
        if (usedThisLife) {
            return new ItemBuilder(Material.GOLD_BLOCK)
                    .setName("&e&lClaimed This Life")
                    .setLore(ChatUtil.color("&7Your 24/7 kit refreshes on respawn."))
                    .build();
        }
        long left = getCooldownSecondsLeft(p, kit.getId());
        return new ItemBuilder(Material.REDSTONE_BLOCK)
                .setName("&c&lOn Cooldown")
                .setLore(ChatUtil.color("&7Ready in &f" + formatCooldown(left)))
                .build();
    }

    private ItemStack armorOrPlaceholder(ItemStack piece, Material placeholder, String label) {
        if (piece != null && piece.getType() != Material.AIR) return piece.clone();
        ItemStack glassPane = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 7);
        ItemMeta meta = glassPane.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatUtil.color("&8" + label + " slot"));
            meta.setLore(Arrays.asList(ChatUtil.color("&7Not included in this kit.")));
            glassPane.setItemMeta(meta);
        }
        return glassPane;
    }

    private String formatCooldown(long seconds) {
        if (seconds <= 0) return "Ready";
        if (seconds < 60)           return seconds + "s";
        if (seconds < 3600)         return (seconds / 60) + "m " + (seconds % 60) + "s";
        if (seconds < 86400)        return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
        return (seconds / 86400) + "d " + ((seconds % 86400) / 3600) + "h";
    }

    // ==========================================================================
    // ADMIN BROWSER (staff-only paginated inspector)
    // ==========================================================================

    public void openAdminGUI(Player staff, int page) {
        plugin.getKitEditorGUIHandler().openList(staff);
    }

    private String toConfigColor(String colored) {
        if (colored == null) return "";
        return colored.replace('\u00A7', '&');
    }

    public Player getNearestLookedAtPlayer(Player staff) {
        org.bukkit.util.Vector look = staff.getLocation().getDirection().normalize();
        org.bukkit.Location eye = staff.getEyeLocation();
        Player best = null;
        double bestDot = 0.95;
        for (Player other : eye.getWorld().getPlayers()) {
            if (other.equals(staff)) continue;
            if (other.getLocation().distanceSquared(eye) > 30 * 30) continue;
            org.bukkit.util.Vector toOther = other.getLocation().add(0, 1, 0).toVector().subtract(eye.toVector()).normalize();
            double dot = look.dot(toOther);
            if (dot > bestDot) { bestDot = dot; best = other; }
        }
        return best;
    }

    // ==========================================================================
    // INVENTORY HOLDERS
    // ==========================================================================

    public static class HubGUIHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class SubGUIHolder implements InventoryHolder {
        private final String category;
        private final Map<Integer, String> slotToKit;
        public SubGUIHolder(String cat, Map<Integer, String> map) { this.category = cat; this.slotToKit = map; }
        public String getCategory()         { return category; }
        public String getKitId(int slot)    { return slotToKit.get(slot); }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PreviewGUIHolder implements InventoryHolder {
        private final String fromCategory;
        public PreviewGUIHolder(String from)    { this.fromCategory = from; }
        public String getFromCategory()          { return fromCategory; }
        @Override public Inventory getInventory() { return null; }
    }

    // ==========================================================================
    // KIT CLASS
    // ==========================================================================

    public static class Kit {
        private final String id;
        String displayName;
        String description;
        String permission;
        long cooldownSeconds;
        int levelReq;
        Material icon;
        boolean menuVisible;
        KitLoadout loadout;

        Kit(String id, String display, String desc, Material icon,
            long cooldown, String perm, int levelReq, boolean menuVisible, KitLoadout loadout) {
            this.id              = id.toLowerCase(Locale.ROOT);
            this.displayName     = display;
            this.description     = desc;
            this.icon            = icon;
            this.cooldownSeconds = cooldown;
            this.permission      = perm;
            this.levelReq        = levelReq;
            this.menuVisible     = menuVisible;
            this.loadout         = loadout;
        }

        public void apply(Player p)           { applyFresh(p); }
        public void applyVoucher(Player p) {
            if (loadout == null) return;
            loadout.equipVoucher(p, KitManager.isStarterKitId(id));
        }
        public void applyFresh(Player p) {
            if (loadout == null) return;
            loadout.equip(p);
            // 24/7 kit gear is tagged as Starter so it can't be merged in anvils.
            if (KitManager.isStarterKitId(id)) {
                ItemSinkUtil.tagStarterGear(p);
            }
        }
        public void fillPreview(Inventory inv) { if (loadout != null) loadout.fillPreview(inv); }

        public String getId()              { return id; }
        public String getDisplayName()     { return displayName; }
        public String getDescription()     { return description; }
        public String getPermission()      { return permission; }
        public long getCooldownSeconds()   { return cooldownSeconds; }
        public Material getIcon()          { return icon; }
        public int getLevelReq()           { return levelReq; }
        public boolean isMenuVisible()     { return menuVisible; }
        public boolean hasPreview()        { return loadout != null; }
        public KitLoadout getLoadout()     { return loadout; }
    }

    // ==========================================================================
    // KIT LOADOUT — single definition drives both equip and preview
    // ==========================================================================

    /** Resolved pieces for the themed /kit preview GUI (works for array + legacy). */
    static final class PreviewPieces {
        static final PreviewPieces EMPTY = new PreviewPieces();
        ItemStack helm, chest, legs, boots, weapon, bow;
        final List<ItemStack> extras = new ArrayList<ItemStack>();
    }

    public static class KitLoadout {
        private boolean arrayMode;
        private ItemStack[] contents;
        private ItemStack[] armor;

        // Legacy builder fields (seed defaults only)
        ItemStack helm, chest, legs, boots;
        ItemStack weapon, bow;
        final List<ItemStack> extras = new ArrayList<ItemStack>();

        static KitLoadout fromArrays(ItemStack[] contents, ItemStack[] armor) {
            KitLoadout loadout = new KitLoadout();
            loadout.arrayMode = true;
            loadout.contents = DuelKitManager.normalizeContents(contents);
            loadout.armor = DuelKitManager.normalizeArmor(armor);
            return loadout;
        }

        /**
         * Builds the items shown in {@link KitManager#openPreviewGUI}.
         * Kits loaded from kits.yml are array-mode (legacy helm/weapon/extras are null),
         * so this always resolves armor + inventory from storage arrays when needed.
         */
        PreviewPieces toPreviewPieces() {
            PreviewPieces out = new PreviewPieces();
            ItemStack[] armorArr = toStorageArmor();
            if (armorArr != null && armorArr.length >= 4) {
                out.boots = armorArr[0];
                out.legs = armorArr[1];
                out.chest = armorArr[2];
                out.helm = armorArr[3];
            }
            if (!arrayMode) {
                out.weapon = weapon;
                out.bow = bow;
                for (ItemStack extra : extras) {
                    if (extra != null && extra.getType() != Material.AIR) {
                        out.extras.add(extra);
                    }
                }
                return out;
            }
            ItemStack[] inv = toStorageContents();
            if (inv == null) return out;
            for (int i = 0; i < inv.length; i++) {
                ItemStack item = inv[i];
                if (item == null || item.getType() == Material.AIR) continue;
                if (out.weapon == null && isPreviewWeapon(item)) {
                    out.weapon = item;
                } else if (out.bow == null && item.getType() == Material.BOW) {
                    out.bow = item;
                } else {
                    out.extras.add(item);
                }
            }
            return out;
        }

        private static boolean isPreviewWeapon(ItemStack item) {
            String name = item.getType().name();
            return name.endsWith("_SWORD") || name.endsWith("_AXE");
        }

        ItemStack[] toStorageContents() {
            if (arrayMode && contents != null) {
                return cloneItemArray(contents);
            }
            Inventory inv = Bukkit.createInventory(null, 36);
            layoutContents(inv);
            return inv.getContents();
        }

        ItemStack[] toStorageArmor() {
            if (arrayMode && armor != null) {
                return cloneItemArray(armor);
            }
            return new ItemStack[] {
                    boots != null ? boots.clone() : null,
                    legs != null ? legs.clone() : null,
                    chest != null ? chest.clone() : null,
                    helm != null ? helm.clone() : null
            };
        }

        private static ItemStack[] cloneItemArray(ItemStack[] src) {
            ItemStack[] out = new ItemStack[src.length];
            for (int i = 0; i < src.length; i++) {
                out[i] = src[i] == null ? null : StackableItemUtil.withoutEnchantedGoldenApple(src[i].clone());
            }
            return out;
        }

        public KitLoadout helm(ItemStack i)   { this.helm = i;   return this; }
        public KitLoadout chest(ItemStack i)  { this.chest = i;  return this; }
        public KitLoadout legs(ItemStack i)   { this.legs = i;   return this; }
        public KitLoadout boots(ItemStack i)  { this.boots = i;  return this; }
        public KitLoadout weapon(ItemStack i) { this.weapon = i; return this; }
        public KitLoadout bow(ItemStack i)    { this.bow = i;    return this; }

        public KitLoadout extra(ItemStack... items) {
            for (ItemStack i : items) {
                if (i != null && i.getType() != Material.AIR) extras.add(i);
            }
            return this;
        }

        public KitLoadout armor(ItemStack h, ItemStack c, ItemStack l, ItemStack b) {
            return helm(h).chest(c).legs(l).boots(b);
        }

        void equip(Player p) {
            if (arrayMode) {
                equipArrays(p, false, true);
            } else {
                equipLayout(p, false, true);
            }
        }

        void equipVoucher(Player p, boolean tagStarter) {
            PlayerInventory inv = p.getInventory();
            ItemStack[] kitArmor = toStorageArmor();
            if (kitArmor != null) {
                ItemStack[] worn = inv.getArmorContents();
                boolean armorChanged = false;
                for (int i = 0; i < Math.min(4, kitArmor.length); i++) {
                    ItemStack piece = prepareGive(kitArmor[i], tagStarter);
                    if (piece == null) continue;
                    if (i < worn.length && !hasItem(worn[i])) {
                        worn[i] = piece;
                        armorChanged = true;
                    } else {
                        giveOrDrop(p, piece);
                    }
                }
                if (armorChanged) inv.setArmorContents(worn);
            }

            ItemStack[] stored = toStorageContents();
            if (stored != null) {
                for (int i = 0; i < stored.length; i++) {
                    ItemStack item = prepareGive(stored[i], tagStarter);
                    if (item != null) giveOrDrop(p, item);
                }
            }
            p.updateInventory();
        }

        private static ItemStack prepareGive(ItemStack item, boolean tagStarter) {
            if (!hasItem(item)) return null;
            ItemStack clone = StackableItemUtil.withoutEnchantedGoldenApple(item.clone());
            if (tagStarter && ItemSinkUtil.isDurableGear(clone)) {
                ItemSinkUtil.applyStarterTag(clone);
            }
            return clone;
        }

        private static void giveOrDrop(Player p, ItemStack item) {
            if (!hasItem(item)) return;
            Map<Integer, ItemStack> overflow = p.getInventory().addItem(item);
            for (ItemStack left : overflow.values()) {
                if (hasItem(left)) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
            }
        }

        private void equipArrays(Player p, boolean preserveArmor, boolean clearInventory) {
            PlayerInventory inv = p.getInventory();
            if (clearInventory) {
                inv.clear();
                inv.setArmorContents(new ItemStack[4]);
            }
            if (!preserveArmor || !hasAnyArmorEquipped(inv)) {
                inv.setArmorContents(cloneItemArray(armor));
            }
            ItemStack[] stored = cloneItemArray(contents);
            for (int i = 0; i < Math.min(36, stored.length); i++) {
                inv.setItem(i, stored[i]);
            }
            p.updateInventory();
        }

        private void equipLayout(Player p, boolean preserveArmor, boolean clearInventory) {
            PlayerInventory inv = p.getInventory();
            if (clearInventory) {
                inv.clear();
                inv.setArmorContents(new ItemStack[4]);
            }

            boolean wearArmor = !preserveArmor || !hasAnyArmorEquipped(inv);
            if (wearArmor) {
                if (helm  != null) inv.setHelmet(helm.clone());
                if (chest != null) inv.setChestplate(chest.clone());
                if (legs  != null) inv.setLeggings(legs.clone());
                if (boots != null) inv.setBoots(boots.clone());
            }

            layoutContents(inv);
            p.updateInventory();
        }

        /**
         * Spawn hotbar: sword, gapples, bow, rod, then health pots for the rest.
         * Arrows, steak, leftover pots, and misc sit in inventory. Pearls stay on
         * the hotbar after the rod when a kit actually has them.
         */
        private void layoutContents(Inventory inv) {
            List<ItemStack> heals = new ArrayList<ItemStack>();
            List<ItemStack> speeds = new ArrayList<ItemStack>();
            List<ItemStack> godAppleStacks = new ArrayList<ItemStack>();
            List<ItemStack> books = new ArrayList<ItemStack>();
            List<ItemStack> misc = new ArrayList<ItemStack>();
            ItemStack[] gappleRef = new ItemStack[1];
            ItemStack[] foodRef = new ItemStack[1];
            ItemStack[] arrowRef = new ItemStack[1];
            ItemStack[] rodRef = new ItemStack[1];
            ItemStack[] pearlRef = new ItemStack[1];
            ItemStack[] expRef = new ItemStack[1];

            for (ItemStack extra : extras) {
                categorizeExtra(extra, heals, speeds, godAppleStacks, books, misc,
                        gappleRef, foodRef, arrowRef, rodRef, pearlRef, expRef);
            }
            ItemStack gappleStack = gappleRef[0];
            ItemStack food = foodRef[0];
            ItemStack arrowStack = arrowRef[0];
            ItemStack rod = rodRef[0];
            ItemStack pearlStack = pearlRef[0];
            ItemStack expStack = expRef[0];

            List<ItemStack> hotbar = new ArrayList<ItemStack>(9);
            appendHotbar(hotbar, weapon);
            if (gappleStack != null) {
                appendHotbar(hotbar, gappleStack);
            } else if (!godAppleStacks.isEmpty()) {
                appendHotbar(hotbar, godAppleStacks.remove(0));
            }
            appendHotbar(hotbar, bow);
            appendHotbar(hotbar, rod);
            appendHotbar(hotbar, pearlStack);

            int healIdx = 0;
            while (healIdx < heals.size() && hotbar.size() < 9) {
                appendHotbar(hotbar, heals.get(healIdx++));
            }

            for (int i = 0; i < hotbar.size(); i++) {
                inv.setItem(i, hotbar.get(i).clone());
            }

            int nextSlot = 9;
            nextSlot = placeStackInInventory(inv, nextSlot, arrowStack);
            nextSlot = placeStackInInventory(inv, nextSlot, food);
            for (; healIdx < heals.size(); healIdx++) {
                nextSlot = placeStackInInventory(inv, nextSlot, heals.get(healIdx));
            }
            for (int speedIdx = 0; speedIdx < speeds.size(); speedIdx++) {
                nextSlot = placeStackInInventory(inv, nextSlot, speeds.get(speedIdx));
            }
            for (ItemStack god : godAppleStacks) {
                nextSlot = placeStackInInventory(inv, nextSlot, god);
            }
            if (expStack != null) {
                nextSlot = placeStackInInventory(inv, nextSlot, expStack);
            }
            for (ItemStack book : books) {
                nextSlot = placeStackInInventory(inv, nextSlot, book);
            }
            for (ItemStack m : misc) {
                nextSlot = placeStackInInventory(inv, nextSlot, m);
            }
        }

        private static void appendHotbar(List<ItemStack> hotbar, ItemStack item) {
            if (item != null && item.getType() != Material.AIR && hotbar.size() < 9) {
                hotbar.add(item);
            }
        }

        private static boolean isInventorySlotEmpty(Inventory inv, int slot) {
            ItemStack cur = inv.getItem(slot);
            return cur == null || cur.getType() == Material.AIR;
        }

        private static int placeStackInInventory(Inventory inv, int startSlot, ItemStack stack) {
            if (stack == null) return startSlot;
            for (int slot = startSlot; slot < 36; slot++) {
                if (isInventorySlotEmpty(inv, slot)) {
                    inv.setItem(slot, stack.clone());
                    return slot + 1;
                }
            }
            return 36;
        }

        private static void categorizeExtra(ItemStack item,
                                            List<ItemStack> heals,
                                            List<ItemStack> speeds,
                                            List<ItemStack> godAppleStacks,
                                            List<ItemStack> books,
                                            List<ItemStack> misc,
                                            ItemStack[] gappleOut,
                                            ItemStack[] foodOut,
                                            ItemStack[] arrowOut,
                                            ItemStack[] rodOut,
                                            ItemStack[] pearlOut,
                                            ItemStack[] expOut) {
            if (item == null || item.getType() == Material.AIR) return;

            if (item.getType() == Material.POTION) {
                expandPotions(item, heals, speeds);
                return;
            }
            if (item.getType() == Material.GOLDEN_APPLE) {
                ItemStack apple = StackableItemUtil.withoutEnchantedGoldenApple(item);
                if (gappleOut[0] == null) {
                    gappleOut[0] = apple.clone();
                } else {
                    godAppleStacks.add(apple.clone());
                }
                return;
            }
            if ((item.getType() == Material.GOLDEN_CARROT || item.getType() == Material.COOKED_BEEF)
                    && foodOut[0] == null) {
                foodOut[0] = item.clone();
                return;
            }
            if (item.getType() == Material.ARROW && arrowOut[0] == null) {
                arrowOut[0] = item.clone();
                return;
            }
            if (item.getType() == Material.FISHING_ROD && rodOut[0] == null) {
                rodOut[0] = item.clone();
                return;
            }
            if (item.getType() == Material.ENDER_PEARL) {
                if (pearlOut[0] == null) {
                    pearlOut[0] = item.clone();
                } else {
                    pearlOut[0].setAmount(pearlOut[0].getAmount() + item.getAmount());
                }
                return;
            }
            if (item.getType() == Material.EXP_BOTTLE) {
                if (expOut[0] == null) {
                    expOut[0] = item.clone();
                } else {
                    expOut[0].setAmount(expOut[0].getAmount() + item.getAmount());
                }
                return;
            }
            if (item.getType() == Material.BOOK || item.getType() == Material.ENCHANTED_BOOK) {
                books.add(item.clone());
                return;
            }
            misc.add(item.clone());
        }

        private static void expandPotions(ItemStack item, List<ItemStack> heals, List<ItemStack> speeds) {
            if (item.getType() != Material.POTION) return;
            PotionType type;
            try {
                type = Potion.fromItemStack(item).getType();
            } catch (Exception e) {
                miscFallback(item, heals, speeds);
                return;
            }
            int amount = Math.max(1, item.getAmount());
            ItemStack single = item.clone();
            single.setAmount(1);
            List<ItemStack> target;
            if (type == PotionType.INSTANT_HEAL) {
                target = heals;
            } else if (type == PotionType.SPEED) {
                target = speeds;
            } else {
                for (int i = 0; i < amount; i++) {
                    heals.add(single.clone());
                }
                return;
            }
            for (int i = 0; i < amount; i++) {
                target.add(single.clone());
            }
        }

        private static void miscFallback(ItemStack item, List<ItemStack> heals, List<ItemStack> speeds) {
            heals.add(item.clone());
        }

        private static boolean isSlotEmpty(PlayerInventory inv, int slot) {
            ItemStack cur = inv.getItem(slot);
            return cur == null || cur.getType() == Material.AIR;
        }

        private static int placeStack(PlayerInventory inv, int startSlot, ItemStack stack) {
            if (stack == null) return startSlot;
            for (int slot = startSlot; slot < 36; slot++) {
                if (isSlotEmpty(inv, slot)) {
                    inv.setItem(slot, stack.clone());
                    return slot + 1;
                }
            }
            return 36;
        }

        void fillPreview(Inventory inv) {
            // Legacy slot layout kept for any caller that still uses fillPreview directly.
            PreviewPieces pieces = toPreviewPieces();
            if (pieces.helm != null)   inv.setItem(12, pieces.helm.clone());
            if (pieces.chest != null)  inv.setItem(21, pieces.chest.clone());
            if (pieces.legs != null)   inv.setItem(30, pieces.legs.clone());
            if (pieces.boots != null)  inv.setItem(39, pieces.boots.clone());
            if (pieces.weapon != null) inv.setItem(14, pieces.weapon.clone());
            if (pieces.bow != null)    inv.setItem(23, pieces.bow.clone());
            int[] extraSlots = {28, 29, 31, 32, 33, 34, 41, 42};
            int count = Math.min(pieces.extras.size(), extraSlots.length);
            for (int i = 0; i < count; i++) {
                inv.setItem(extraSlots[i], pieces.extras.get(i).clone());
            }
        }

        private static boolean hasAnyArmorEquipped(PlayerInventory inv) {
            return hasItem(inv.getHelmet())
                    || hasItem(inv.getChestplate())
                    || hasItem(inv.getLeggings())
                    || hasItem(inv.getBoots());
        }

        private static boolean hasItem(ItemStack item) {
            return item != null && item.getType() != Material.AIR;
        }
    }

    // ==========================================================================
    // COOLDOWN
    // ==========================================================================

    private boolean isKitOnCooldown(Player p, String kitId) {
        long end = plugin.getPlayerDataManager().getKitCooldown(p.getUniqueId(), kitId);
        return System.currentTimeMillis() < end;
    }

    // ==========================================================================
    // KIT AVAILABILITY REMINDERS
    // ==========================================================================

    private void startKitReminderTask() {
        if (!plugin.getConfig().getBoolean("kits.reminder.enabled", true)) return;
        long intervalSec = plugin.getConfig().getLong("kits.reminder.check-interval-seconds", 60L);
        long intervalTicks = Math.max(20L, intervalSec * 20L);
        kitReminderTask = new BukkitRunnable() {
            @Override
            public void run() {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    checkAndNotifyAvailableKits(online, false);
                }
            }
        }.runTaskTimer(plugin, intervalTicks, intervalTicks);
    }

    /**
     * Notifies the player when weekly (and rank weekly/daily) kits are off cooldown.
     *
     * @param onJoin when true, always sends if any kit is ready (login reminder)
     */
    public void checkAndNotifyAvailableKits(Player p, boolean onJoin) {
        if (p == null || !p.isOnline()) return;
        if (!plugin.getConfig().getBoolean("kits.reminder.enabled", true)) return;

        List<String> ready = collectReadyTimedKitNames(p);
        if (ready.isEmpty()) {
            kitReminderSignature.remove(p.getUniqueId());
            return;
        }

        String signature = String.join("|", ready);
        if (!onJoin && signature.equals(kitReminderSignature.get(p.getUniqueId()))) {
            return;
        }
        kitReminderSignature.put(p.getUniqueId(), signature);
        sendKitAvailabilityReminder(p, ready);
    }

    public void clearKitReminderState(UUID uuid) {
        if (uuid != null) kitReminderSignature.remove(uuid);
    }

    /**
     * Timed kits the player can see in /kit (free weekly + inherited rank weeklies).
     */
    private List<String> getVisibleTimedKitIds(Player p) {
        List<String> ids = new ArrayList<>();
        ids.add("defaultdaily");
        ids.add("defaultweekly");
        for (String kitId : getRankKitIds(p)) {
            String lower = kitId.toLowerCase(Locale.ROOT);
            if (lower.endsWith("weekly") || lower.endsWith("daily")) {
                ids.add(kitId);
            }
        }
        return ids;
    }

    private List<String> collectReadyTimedKitNames(Player p) {
        List<String> names = new ArrayList<>();
        for (String kitId : getVisibleTimedKitIds(p)) {
            Kit kit = getKit(kitId);
            if (kit == null) continue;
            if (!hasKitPermission(p, kit)) continue;
            if (isKitOnCooldown(p, kit.getId())) continue;
            names.add(ChatColor.stripColor(kit.getDisplayName()));
        }
        return names;
    }

    private void sendKitAvailabilityReminder(Player p, List<String> readyKits) {
        int count = readyKits.size();
        String kitWord = count == 1 ? "kit" : "kits";
        p.sendMessage(ChatUtil.channel("KITS")
                + ChatUtil.color("&7You have &f" + count + " &7" + kitWord + " ready to claim."));
        p.sendMessage(ChatUtil.color("&7Open &e/kits &7to claim them."));
        sound(p, Sound.NOTE_PLING);
    }

    /** APEX crate / weekly-kit god bow — Power V, Punch II, Flame, Infinity, Unbreaking V. */
    public ItemStack createApexGodBow() {
        return apexGodBow();
    }

    private void setKitCooldown(Player p, String kitId, long seconds) {
        if (seconds <= 0) return;
        long expiry = System.currentTimeMillis() + (seconds * 1000L);
        plugin.getPlayerDataManager().setKitCooldown(p.getUniqueId(), kitId, expiry);
        plugin.getPlayerDataManager().flushAsync(p.getUniqueId());
    }

    private long getCooldownSecondsLeft(Player p, String kitId) {
        long end = plugin.getPlayerDataManager().getKitCooldown(p.getUniqueId(), kitId);
        return Math.max(0L, (end - System.currentTimeMillis()) / 1000L);
    }

    // ==========================================================================
    // GUI HELPERS
    // ==========================================================================

    private void fillBorders(Inventory inv) {
        int size = inv.getSize();
        int lastRow = size - 9;
        for (int i = 0; i < size; i++) {
            if (i < 9 || i >= lastRow) {
                boolean isCorner = (i == 0 || i == 8 || i == lastRow || i == lastRow + 8);
                inv.setItem(i, isCorner ? FILLER_ACCENT.clone() : FILLER_BORDER.clone());
            } else if (i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, FILLER_BORDER.clone());
            } else {
                inv.setItem(i, FILLER_DARK.clone());
            }
        }
    }

    private static ItemStack makeStaticGlass(short data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatUtil.color(name));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack glass(short data, String name) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) { meta.setDisplayName(ChatUtil.color(name)); item.setItemMeta(meta); }
        return item;
    }

    // ==========================================================================
    // RANK UTILS
    // ==========================================================================

    private String getRankPermission(Player p) {
        int tier = getRankTier(p);
        return tier >= 0 ? RANK_TIER_PERMS[tier] : null;
    }

    private String getRankLabel(Player p) {
        if (p.hasPermission("apex.rank.apex"))      return "&6&lAPEX";
        if (p.hasPermission("apex.rank.serpent"))   return "&a&lSERPENT";
        if (p.hasPermission("apex.rank.vanguard"))  return "&d&lVANGUARD";
        if (p.hasPermission("apex.rank.warrior"))   return "&b&lWARRIOR";
        return "&7PLAYER";
    }

    private String getRankDisplay(Player p) {
        if (p.hasPermission("apex.rank.apex"))      return ChatUtil.color("&6APEX");
        if (p.hasPermission("apex.rank.serpent"))   return ChatUtil.color("&aSerpent");
        if (p.hasPermission("apex.rank.vanguard"))  return ChatUtil.color("&dVanguard");
        if (p.hasPermission("apex.rank.warrior"))   return ChatUtil.color("&bWarrior");
        return ChatUtil.color("&7Player");
    }

    // ==========================================================================
    // ITEM BUILDERS (shared by loadout definitions)
    // ==========================================================================

    private ItemStack armor(Material mat, int prot, int dura) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (prot > 0) meta.addEnchant(Enchantment.PROTECTION_ENVIRONMENTAL, prot, true);
        if (dura > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack plainArmor(Material mat) {
        return new ItemStack(mat);
    }

    private ItemStack weapon(Material mat, int sharp, int fire, int dura) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (sharp > 0) meta.addEnchant(Enchantment.DAMAGE_ALL, sharp, true);
        if (fire  > 0) meta.addEnchant(Enchantment.FIRE_ASPECT, fire, true);
        if (dura  > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack bow(int power, int punch, int dura) {
        return bow(power, punch, dura, false);
    }

    private ItemStack bow(int power, int punch, int dura, boolean flame) {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (power > 0) meta.addEnchant(Enchantment.ARROW_DAMAGE, power, true);
        if (punch > 0) meta.addEnchant(Enchantment.ARROW_KNOCKBACK, punch, true);
        if (flame)     meta.addEnchant(Enchantment.ARROW_FIRE, 1, true);
        meta.addEnchant(Enchantment.ARROW_INFINITE, 1, true);
        if (dura  > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack bowNoInf(int power, int punch, int dura) {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (power > 0) meta.addEnchant(Enchantment.ARROW_DAMAGE, power, true);
        if (punch > 0) meta.addEnchant(Enchantment.ARROW_KNOCKBACK, punch, true);
        if (dura  > 0) meta.addEnchant(Enchantment.DURABILITY, dura, true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack apexGodBow() {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(ChatUtil.color("&5&lAPEX God Bow"));
        meta.addEnchant(Enchantment.ARROW_DAMAGE, 5, true);
        meta.addEnchant(Enchantment.ARROW_KNOCKBACK, 2, true);
        meta.addEnchant(Enchantment.ARROW_FIRE, 1, true);
        meta.addEnchant(Enchantment.ARROW_INFINITE, 1, true);
        meta.addEnchant(Enchantment.DURABILITY, 5, true);
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        lore.add(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "Crate / Premium BP Exclusive");
        lore.add(ChatColor.GRAY + "Not available in rank kits.");
        lore.add(ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + "------------------------");
        meta.setLore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack specialArmor(Material mat, int prot, int unb, String pieceLabel) {
        ItemStack item = armor(mat, prot, unb);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(ChatUtil.color("&6&lSpecial &e" + pieceLabel));
        meta.setLore(Collections.singletonList(ChatUtil.color(
                "&7Voucher loadout &8— &eP" + prot + " &7Unb &e" + unb)));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack specialWeapon(Material mat, int sharp, int unb) {
        ItemStack item = weapon(mat, sharp, 0, unb);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(ChatUtil.color("&6&lSpecial &eBlade"));
        meta.setLore(Collections.singletonList(ChatUtil.color("&7Sharpness " + sharp + " — voucher reward")));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack specialBow(int power, int punch, int unb) {
        ItemStack item = bow(power, punch, unb);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setDisplayName(ChatUtil.color("&6&lSpecial &eBow"));
        meta.setLore(Collections.singletonList(ChatUtil.color(
                "&7Power " + power + ", Punch " + punch + " &8— &7voucher reward")));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack bunnyArmor(Material mat, String pieceLabel) {
        return specialArmor(mat, 2, 2, pieceLabel);
    }

    private ItemStack bunnySword() {
        return specialWeapon(Material.DIAMOND_SWORD, 3, 2);
    }

    private ItemStack gapple(int n)  { return StackableItemUtil.createGoldenApple(n); }
    private ItemStack mysteryBook(String tier) {
        return plugin.getItemManager().getMysteryBook(tier);
    }
    private ItemStack vanillaBook(Enchantment ench, int level, String name) {
        return plugin.getItemManager().createVanillaEnchantBook(ench, level, name);
    }
    private ItemStack prot1Book() {
        return vanillaBook(Enchantment.PROTECTION_ENVIRONMENTAL, 1, "&bProtection I Book");
    }
    private ItemStack sharp5Book() {
        return vanillaBook(Enchantment.DAMAGE_ALL, 5, "&cSharpness V Book");
    }
    private ItemStack enderPearl(int n) {
        return StackableItemUtil.createVanillaStack(Material.ENDER_PEARL, n);
    }
    private ItemStack expBottle(int n) {
        return StackableItemUtil.createVanillaStack(Material.EXP_BOTTLE, n);
    }
    private ItemStack carrots(int n) { return new ItemStack(Material.GOLDEN_CARROT, n); }
    private ItemStack arrows(int n)  { return new ItemStack(Material.ARROW, n); }
    private ItemStack fishrod()      { return new ItemStack(Material.FISHING_ROD); }

    /** Speed pot; {@code count} = how many separate pots to give (one per slot). */
    private ItemStack speed(int level, int count) {
        Potion p = new Potion(PotionType.SPEED);
        p.setLevel(level);
        p.setHasExtendedDuration(false);
        ItemStack stack = p.toItemStack(1);
        stack.setAmount(Math.max(1, count));
        return stack;
    }

    /** Splash heal; {@code count} = how many separate pots to give (one per slot). */
    private ItemStack instantHeal(int count) {
        ItemStack stack = plugin.getItemManager().createInstantHealthSplash(1);
        stack.setAmount(Math.max(1, count));
        return stack;
    }

    // ==========================================================================
    // MISC
    // ==========================================================================

    private String formatTime(long seconds) {
        if (seconds <= 0) return "0s";
        long d = seconds / 86400; seconds %= 86400;
        long h = seconds / 3600;  seconds %= 3600;
        long m = seconds / 60;    seconds %= 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (d == 0 && h == 0) sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    private void sound(Player p, Sound s) {
        try { p.playSound(p.getLocation(), s, 1f, 1f); } catch (Exception ignored) {}
    }
}
