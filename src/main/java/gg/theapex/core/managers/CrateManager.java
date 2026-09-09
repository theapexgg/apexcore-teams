package gg.theapex.core.managers;

import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.DecentHologramsAPI;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.cosmetics.Crate3DViewCosmetic;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.crates.CrateCosmeticType;
import gg.theapex.core.crates.CrateReward;
import gg.theapex.core.gui.CrateAdminGUI;
import gg.theapex.core.gui.CrateOpenGUI;
import gg.theapex.core.gui.CratePreviewGUI;
import gg.theapex.core.pets.PetManager;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.sets.SetBonus;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.Inventory;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

public class CrateManager {

    // ── Unique tag prefixed on every hologram stand's name ───────────────────
    // Invisible to players (§0§r renders as empty), but lets us identify OUR stands.
    private static final String HOLOGRAM_TAG = "§0§r";

    private final ApexCore plugin;
    private final Map<String, Crate>              crates          = new HashMap<>();
    private final Map<Location, String>           crateLocations  = new HashMap<>();
    private final Map<CrateCosmeticType, String>  loadedCosmetics = new HashMap<>();
    private CrateCosmeticType defaultCosmetic;

    private final Set<UUID>                            activeOpeners  = new HashSet<>();
    private final Map<Location, List<ArmorStand>>      crateHolograms = new HashMap<>();

    private static final int MAX_OPEN_LOG = 200;
    private static final int LOGS_PAGE_SIZE = 12;
    private final LinkedList<CrateOpenLogEntry> recentOpens = new LinkedList<>();
    private static final SimpleDateFormat OPEN_LOG_TIME = new SimpleDateFormat("HH:mm:ss");

    /** APEX crate named sets mint P5U5 (`set_*`). Live crates.yml keeps chance edits. */
    private static final int APEX_SET_TIER_SEED = 1;
    /** Boss / Premium Boss crates: P4U3 scraps + named pieces. Live file copies from jar once. */
    private static final int BOSS_LOOT_SEED = 1;
    /** Vote / Parkour Prot I books → Prot IV (P3 247 cannot use Prot I). */
    private static final int PROT_BOOK_SEED = 1;

    /** Soft idle FX at placed crates — Apex keeps its own 3D open show. */
    private BukkitTask ambientParticleTask;
    /** Startup holograms wait until DecentHolograms is actually running. */
    private BukkitTask hologramStartupTask;

    private File              cratesFile;
    private FileConfiguration cratesConfig;

    public CrateManager(ApexCore plugin) {
        this.plugin = plugin;
        createCratesFile();
        migrateApexSetTierIfNeeded();
        migrateBossCrateLootIfNeeded();
        migrateProt1BooksIfNeeded();
        killOrphanedHolograms(); // nuke world-saved stands BEFORE spawning new ones
        Crate3DViewCosmetic.cleanupOrphans();
        loadCosmetics();
        loadCrates();
        loadLocations(false); // clicks work immediately; holos wait for DH / loaded chunks
        startAmbientParticles();
        registerListeners();
        scheduleStartupHolograms();
    }

    public void shutdown() {
        cancelStartupHolograms();
        stopAmbientParticles();
        despawnAllHolograms();
    }

    // ── File setup ────────────────────────────────────────────────────────────

    private void createCratesFile() {
        cratesFile = new File(plugin.getDataFolder(), "crates.yml");
        if (!cratesFile.exists()) {
            cratesFile.getParentFile().mkdirs();
            plugin.saveResource("crates.yml", false);
        }
        cratesConfig = YamlConfiguration.loadConfiguration(cratesFile);
    }

    public void saveConfig() {
        try {
            cratesConfig.save(cratesFile);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Live crates.yml is not overwritten from the jar. Rewrite APEX set grants from
     * {@code setp4u3_*} / {@code spring_piece} to {@code set_*} (P5U5) once.
     */
    private void migrateApexSetTierIfNeeded() {
        int current = cratesConfig.getInt("crates.apex.set-tier-seed", 0);
        if (current >= APEX_SET_TIER_SEED) {
            return;
        }
        List<Map<?, ?>> raw = cratesConfig.getMapList("crates.apex.rewards");
        if (raw != null && !raw.isEmpty()) {
            List<Map<String, Object>> rewritten = new ArrayList<Map<String, Object>>();
            boolean changed = false;
            for (Map<?, ?> row : raw) {
                Map<String, Object> copy = new LinkedHashMap<String, Object>();
                for (Map.Entry<?, ?> entry : row.entrySet()) {
                    if (entry.getKey() != null) {
                        copy.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }
                Object cmdsObj = copy.get("commands");
                if (cmdsObj instanceof List) {
                    List<?> cmds = (List<?>) cmdsObj;
                    List<String> next = new ArrayList<String>();
                    boolean rowChanged = false;
                    for (Object cmd : cmds) {
                        String original = String.valueOf(cmd);
                        String migrated = migrateApexSetCommand(original);
                        if (!migrated.equals(original)) {
                            rowChanged = true;
                        }
                        next.add(migrated);
                    }
                    if (rowChanged) {
                        copy.put("commands", next);
                        changed = true;
                    }
                }
                rewritten.add(copy);
            }
            if (changed) {
                cratesConfig.set("crates.apex.rewards", rewritten);
                plugin.getLogger().info("[Crates] APEX crate set pieces now mint P5U5.");
            }
        }
        cratesConfig.set("crates.apex.set-tier-seed", APEX_SET_TIER_SEED);
        saveConfig();
    }

    private static String migrateApexSetCommand(String command) {
        if (command == null || command.isEmpty()) {
            return command;
        }
        String migrated = command.replace("setp4u3_", "set_");
        String lower = migrated.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf("spring_piece");
        if (idx >= 0) {
            migrated = migrated.substring(0, idx) + "set_spring_random"
                    + migrated.substring(idx + "spring_piece".length());
        }
        return migrated;
    }

    /**
     * Live crates.yml is not overwritten from the jar. Copy Season 3 boss crate
     * tables (P4U3 scraps + named pieces) once.
     */
    private void migrateBossCrateLootIfNeeded() {
        int current = cratesConfig.getInt("crates.boss.s3-loot-seed", 0);
        if (current >= BOSS_LOOT_SEED) {
            return;
        }
        YamlConfiguration jar = loadJarCratesYaml();
        if (jar != null) {
            copyCrateLootFromJar(jar, "boss");
            copyCrateLootFromJar(jar, "boss-premium");
        }
        cratesConfig.set("crates.boss.s3-loot-seed", BOSS_LOOT_SEED);
        cratesConfig.set("crates.boss-premium.s3-loot-seed", BOSS_LOOT_SEED);
        saveConfig();
        plugin.getLogger().info("[Crates] boss s3-loot-seed " + current + " -> " + BOSS_LOOT_SEED
                + " (P4U3 scraps + named pieces on Boss / Premium Boss).");
    }

    /**
     * Prot I books do nothing on P3 247. Preview menus and crate rolls switch to Prot IV.
     */
    private void migrateProt1BooksIfNeeded() {
        int current = cratesConfig.getInt("enchant-book-seed", 0);
        if (current >= PROT_BOOK_SEED) {
            return;
        }
        ConfigurationSection root = cratesConfig.getConfigurationSection("crates");
        boolean dirty = false;
        if (root != null) {
            for (String crateId : root.getKeys(false)) {
                String path = "crates." + crateId + ".rewards";
                List<Map<?, ?>> rewards = cratesConfig.getMapList(path);
                if (rewards == null || rewards.isEmpty()) {
                    continue;
                }
                List<Map<String, Object>> next = new ArrayList<Map<String, Object>>();
                boolean crateDirty = false;
                for (Map<?, ?> raw : rewards) {
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    for (Map.Entry<?, ?> e : raw.entrySet()) {
                        if (e.getKey() != null) {
                            row.put(String.valueOf(e.getKey()), e.getValue());
                        }
                    }
                    Object name = row.get("name");
                    if (name instanceof String && ((String) name).contains("Protection I Book")) {
                        row.put("name", ((String) name).replace("Protection I Book", "Protection IV Book"));
                        crateDirty = true;
                    }
                    Object cmds = row.get("commands");
                    if (cmds instanceof List) {
                        List<?> list = (List<?>) cmds;
                        List<String> newCmds = new ArrayList<String>();
                        boolean cmdChanged = false;
                        for (Object c : list) {
                            String s = String.valueOf(c);
                            if (s.contains("book_prot1")) {
                                s = s.replace("book_prot1", "book_prot4");
                                cmdChanged = true;
                            }
                            newCmds.add(s);
                        }
                        if (cmdChanged) {
                            row.put("commands", newCmds);
                            crateDirty = true;
                        }
                    }
                    next.add(row);
                }
                if (crateDirty) {
                    cratesConfig.set(path, next);
                    dirty = true;
                }
            }
        }
        cratesConfig.set("enchant-book-seed", PROT_BOOK_SEED);
        saveConfig();
        if (dirty) {
            plugin.getLogger().info("[Crates] enchant-book-seed " + current + " -> " + PROT_BOOK_SEED
                    + " (Prot I books are now Prot IV).");
        }
    }

    private void copyCrateLootFromJar(YamlConfiguration jar, String crateId) {
        String path = "crates." + crateId;
        List<Map<?, ?>> rewards = jar.getMapList(path + ".rewards");
        if (rewards != null && !rewards.isEmpty()) {
            cratesConfig.set(path + ".rewards", rewards);
        }
        List<String> lore = jar.getStringList(path + ".key-lore");
        if (lore != null && !lore.isEmpty()) {
            cratesConfig.set(path + ".key-lore", lore);
        }
    }

    private YamlConfiguration loadJarCratesYaml() {
        InputStream in = plugin.getResource("crates.yml");
        if (in == null) {
            return null;
        }
        return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
    }

    // ── Cosmetics ─────────────────────────────────────────────────────────────

    public void loadCosmetics() {
        String defaultName = cratesConfig.getString("default-cosmetic", "gui");
        CrateCosmeticType def = CrateCosmeticType.byName(defaultName);
        if (def == null) {
            plugin.getLogger().warning("default-cosmetic value '" + defaultName + "' is invalid in crates.yml! Using 'gui'.");
            def = CrateCosmeticType.IN_GAME_UI;
        }
        this.defaultCosmetic = def;

        ConfigurationSection section = cratesConfig.getConfigurationSection("cosmetics");
        if (section == null) {
            plugin.getLogger().warning("No 'cosmetics' section found in crates.yml!");
            return;
        }

        loadedCosmetics.clear();
        for (String name : section.getKeys(false)) {
            CrateCosmeticType type = CrateCosmeticType.byName(name);
            if (type == null) continue;
            String permission = section.getString(name + ".permission");
            if (permission == null) continue;
            loadedCosmetics.put(type, permission);
        }

        plugin.getLogger().info("Loaded " + Math.max(loadedCosmetics.size(), 1) + " Crate Cosmetics");
    }

    // ── Listeners ─────────────────────────────────────────────────────────────

    private boolean listenersRegistered = false;

    public void registerListeners() {
        if (listenersRegistered) return;
        listenersRegistered = true;
        plugin.getServer().getPluginManager().registerEvents(new CrateAdminGUI(plugin), plugin);
        plugin.getServer().getPluginManager().registerEvents(new CrateHologramListener(), plugin);
        Crate3DViewCosmetic.register(plugin);
    }

    private final class CrateHologramListener implements Listener {
        @EventHandler
        public void onPluginEnable(PluginEnableEvent event) {
            if (!"DecentHolograms".equals(event.getPlugin().getName())) return;
            spawnAllCrateHolograms();
        }
    }

    // ── Crate loading ─────────────────────────────────────────────────────────

    public void loadCrates() {
        crates.clear();
        ConfigurationSection section = cratesConfig.getConfigurationSection("crates");
        if (section == null) {
            plugin.getLogger().warning("No 'crates' section found in crates.yml!");
            return;
        }

        for (String id : section.getKeys(false)) {
            String path = "crates." + id;

            String name       = color(cratesConfig.getString(path + ".name"));
            int glassColor    = cratesConfig.getInt(path + ".preview-glass");
            boolean hologramEnabled = cratesConfig.getBoolean(path + ".hologram-enabled", true);

            String cosmeticStr = cratesConfig.getString(path + ".cosmetic");
            CrateCosmeticType crateCosmetic = defaultCosmetic;
            if (cosmeticStr != null) {
                CrateCosmeticType parsed = CrateCosmeticType.byName(cosmeticStr);
                if (parsed != null) crateCosmetic = parsed;
            }

            List<String> hologramLines = colorList(cratesConfig.getStringList(path + ".hologram"));
            if (hologramLines.isEmpty()) {
                hologramLines.add(color("&b&l" + name.toUpperCase() + " CRATE"));
                hologramLines.add(color("&7(Right-Click to open)"));
            }

            String keyName      = color(cratesConfig.getString(path + ".key-name"));
            List<String> keyLore = colorList(cratesConfig.getStringList(path + ".key-lore"));
            ItemStack keyItem   = new ItemStack(Material.TRIPWIRE_HOOK);
            ItemMeta keyMeta    = keyItem.getItemMeta();
            keyMeta.setDisplayName(keyName);
            keyMeta.setLore(keyLore);
            keyMeta.addEnchant(Enchantment.DURABILITY, 1, true);
            keyMeta.addItemFlags(
                    ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES,
                    ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_POTION_EFFECTS,
                    ItemFlag.HIDE_DESTROYS, ItemFlag.HIDE_PLACED_ON);
            keyItem.setItemMeta(keyMeta);

            List<CrateReward> rewards = new ArrayList<>();
            for (Map<?, ?> map : cratesConfig.getMapList(path + ".rewards")) {
                String rName    = color((String) map.get("name"));
                double chance   = map.get("chance") instanceof Number ? ((Number) map.get("chance")).doubleValue() : 0.0;
                boolean broadcast = map.containsKey("broadcast") && (Boolean) map.get("broadcast");
                List<String> cmds     = map.containsKey("commands") ? (List<String>) map.get("commands") : new ArrayList<>();
                List<String> rawItems = map.containsKey("items")    ? (List<String>) map.get("items")    : new ArrayList<>();
                int globalAmount      = map.containsKey("amount")   ? ((Number) map.get("amount")).intValue() : 1;
                List<String> processedItems = processItems(rawItems, globalAmount);

                Material previewMat = null;
                ItemStack richPreview = null;
                if (map.containsKey("preview-material")) {
                    String rawPreview = String.valueOf(map.get("preview-material")).trim();
                    PreviewParseResult parsed = parsePreviewMaterial(rawPreview);
                    if (parsed != null) {
                        previewMat = parsed.material;
                        if (parsed.data != 0) {
                            richPreview = new ItemStack(parsed.material, 1, parsed.data);
                        }
                    } else {
                        plugin.getLogger().warning("[Crates] Unknown preview-material '" + rawPreview
                                + "' in reward '" + rName + "' — falling back to item/command icon.");
                    }
                }

                CrateReward reward = new CrateReward(rName, previewMat, chance, broadcast, cmds, processedItems, globalAmount);
                if (map.containsKey("max-drops")) {
                    reward.setMaxGlobalDrops(((Number) map.get("max-drops")).intValue());
                }
                if (richPreview != null) reward.setPreviewItem(richPreview);
                trySetPetPreview(reward);
                trySetSetPreview(reward);
                trySetGiveItemPreview(reward);
                rewards.add(reward);
            }

            int defaultMin = "apex".equalsIgnoreCase(id) ? 4 : 1;
            int defaultMax = "apex".equalsIgnoreCase(id) ? 6 : 1;
            int rewardsMin = cratesConfig.getInt(path + ".rewards-min", defaultMin);
            int rewardsMax = cratesConfig.getInt(path + ".rewards-max", defaultMax);

            crates.put(id, new Crate(id, name, keyItem, glassColor, rewards, hologramLines, hologramEnabled, crateCosmetic, rewardsMin, rewardsMax));
        }

        validateCrateTables();
    }

    /**
     * If any command in the reward is "pet give %player% <type> <level>" (or a legacy
     * "REPLACE_COMMAND_<type>_PET" placeholder), set a real PetManager-generated skull
     * as the preview item so the preview GUI shows the actual pet.
     */
    private void trySetPetPreview(CrateReward reward) {
        PetManager petManager = plugin.getPetManager();
        if (petManager == null) return;
        for (String cmd : reward.getCommands()) {
            String trimmed = cmd.trim();
            String lower = trimmed.toLowerCase();

            // ── Direct: "pet give %player%|<name> <type> <level>" ──
            if (lower.startsWith("pet give ")) {
                String[] parts = lower.split("\\s+");
                if (parts.length >= 4) {
                    String typeStr = parts[3];
                    int level = parts.length >= 5 ? parseIntSafe(parts[4], 1) : 1;
                    try {
                        PetType type = PetType.valueOf(typeStr.toUpperCase());
                        reward.setPreviewItem(petManager.createPetItem(type, level));
                        return;
                    } catch (IllegalArgumentException ignored) {}
                }
            }

            // ── Legacy placeholders: REPLACE_COMMAND_LION_PET / STRENGTH_PET / ...
            // (CrateOpenGUI.resolveCrateCommand expands these to "pet give <name> <type> 3")
            if (trimmed.toUpperCase().startsWith("REPLACE_COMMAND_")) {
                String token = trimmed.substring("REPLACE_COMMAND_".length()).trim().toUpperCase();
                int sp = token.indexOf(' ');
                if (sp > 0) token = token.substring(0, sp);
                PetType type = petTypeFromPlaceholder(token);
                if (type != null) {
                    reward.setPreviewItem(petManager.createPetItem(type, 3));
                    return;
                }
            }
        }
    }

    /**
     * If any command is {@code giveitem set_<id>_random} or {@code setp4u3_<id>_random},
     * creates a sample chestplate so the preview GUI shows set-bonus lore (title overridden
     * to "{ShortName} Piece" in {@link gg.theapex.core.gui.CratePreviewGUI}).
     */
    private void trySetSetPreview(CrateReward reward) {
        if (reward.getPreviewItem() != null) return; // already set (e.g. pet)
        ItemManager itemManager = plugin.getItemManager();
        if (itemManager == null || plugin.getSetBonusManager() == null) return;
        for (String cmd : reward.getCommands()) {
            SetBonus set = SetBonus.fromRandomSetCommand(cmd);
            if (set == null) continue;
            String lower = cmd.trim().toLowerCase();
            boolean p4u3 = lower.startsWith("giveitem setp4u3_");
            ItemStack sample = p4u3
                    ? itemManager.createSetPieceP4U3(set, Material.DIAMOND_CHESTPLATE)
                    : itemManager.createSetPiece(set, Material.DIAMOND_CHESTPLATE);
            reward.setPreviewItem(sample);
            return;
        }
    }

    private static PetType petTypeFromPlaceholder(String token) {
        switch (token) {
            case "LION_PET":
            case "STRENGTH_PET":
                return PetType.LION;
            case "RHINO_PET":
            case "ABSORPTION_PET":
                return PetType.RHINO;
            case "CHEETAH_PET":
            case "SPEED_PET":
                return PetType.CHEETAH;
            case "CAGE_PET":
                return PetType.CAGE;
            default:
                return null;
        }
    }

    private static int parseIntSafe(String s, int fallback) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return fallback; }
    }

    /**
     * Resolves {@code giveitem <id> %player%} rewards to the real item for preview / 3D animation.
     * Overwrites bare {@code preview-material} icons, but keeps pet/set stacks that already have rich lore.
     */
    private void trySetGiveItemPreview(CrateReward reward) {
        if (reward.getPreviewItem() != null && isRichPreviewStack(reward.getPreviewItem())) {
            return;
        }
        gg.theapex.core.commands.GiveItemCommand giveItem = plugin.getGiveItemCommand();
        if (giveItem == null) return;

        for (String cmd : reward.getCommands()) {
            String itemId = extractGiveItemId(cmd);
            if (itemId == null) continue;
            ItemStack preview = giveItem.resolvePreviewItem(itemId);
            if (preview != null && preview.getType() != Material.BEDROCK) {
                reward.setPreviewItem(preview);
                return;
            }
        }
    }

    private static boolean isRichPreviewStack(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        if (item.getType() == Material.SKULL_ITEM) return true;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        if (meta.hasLore() && meta.getLore() != null && meta.getLore().size() >= 2) return true;
        return meta.hasDisplayName() && !item.getEnchantments().isEmpty();
    }

    private static String extractGiveItemId(String command) {
        if (command == null) return null;
        String trimmed = command.trim().toLowerCase();
        if (!trimmed.startsWith("giveitem ")) return null;
        String[] parts = trimmed.split("\\s+");
        if (parts.length < 2) return null;
        String id = parts[1];
        if ("%player%".equals(id) && parts.length >= 3) {
            id = parts[2];
        }
        return id;
    }

    /**
     * Parses a preview-material string into a {@link Material} (+ optional sub-data) for use
     * in the crate preview GUI. Supports the following shapes, matching the formats already
     * used across crates.yml:
     *   - "DIAMOND_SWORD"                  → material only
     *   - "POTION 1 8270"                  → "<MATERIAL> [amount] <data>" (1.8 potion variants)
     *   - "POTION:8270"                    → "<MATERIAL>:<data>"
     *   - "383:91"                         → "<numeric-id>:<data>" (1.8 mob heads etc.)
     * Returns {@code null} when the input cannot be resolved to a real Material.
     */
    private PreviewParseResult parsePreviewMaterial(String raw) {
        if (raw == null) return null;
        String input = raw.trim();
        if (input.isEmpty()) return null;

        String[] parts = input.split("\\s+");
        String head = parts[0];

        Material material = null;
        short data = 0;

        if (head.contains(":")) {
            String[] split = head.split(":", 2);
            material = resolveMaterial(split[0]);
            data = parseShortSafe(split[1], (short) 0);
        } else {
            material = resolveMaterial(head);
        }

        if (material == null) return null;

        // "<MATERIAL> <amount> <data>"  →  data is the third token (1.8 item style)
        if (parts.length >= 3) {
            data = parseShortSafe(parts[2], data);
        } else if (parts.length == 2) {
            // "<MATERIAL> <data>" — only when token clearly looks like sub-data
            data = parseShortSafe(parts[1], data);
        }

        return new PreviewParseResult(material, data);
    }

    @SuppressWarnings("deprecation")
    private Material resolveMaterial(String token) {
        if (token == null) return null;
        String upper = token.toUpperCase();
        // 1.8 compatibility aliases used by modern-style config names.
        if (upper.equals("SPLASH_POTION")) upper = "POTION";
        if (upper.equals("ENDERCHEST")) upper = "ENDER_CHEST";
        Material mat = Material.matchMaterial(upper);
        if (mat != null) return mat;
        // Numeric ID support (legacy 1.8 IDs like "383" for MONSTER_EGG).
        try {
            int id = Integer.parseInt(token);
            return Material.getMaterial(id);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static short parseShortSafe(String s, short fallback) {
        try { return Short.parseShort(s); } catch (NumberFormatException e) { return fallback; }
    }

    private static final class PreviewParseResult {
        final Material material;
        final short data;
        PreviewParseResult(Material material, short data) { this.material = material; this.data = data; }
    }

    /**
     * Runtime sanity checks for reward configuration quality.
     * Logs warnings for malformed tables without crashing live usage.
     */
    private void validateCrateTables() {
        for (Crate crate : crates.values()) {
            double total = 0.0D;
            int badChanceCount = 0;
            for (CrateReward reward : crate.getRewards()) {
                if (reward.getChance() <= 0.0D) {
                    badChanceCount++;
                } else {
                    total += reward.getChance();
                }
            }

            if (badChanceCount > 0) {
                plugin.getLogger().warning("[Crates] " + crate.getId() + " has " + badChanceCount + " reward(s) with non-positive chance.");
            }
            // Some crate tables are intentionally under 100 to reserve "no roll" space
            // or are hand-tuned and not normalized. Warn only on clearly bad totals.
            if (total < 80.0D || total > 120.0D) {
                plugin.getLogger().warning("[Crates] " + crate.getId() + " total chance is " + String.format("%.2f", total)
                        + " (expected around 100.0 for clean balancing).");
            }
        }
    }

    private List<String> processItems(List<String> rawItems, int globalAmount) {
        List<String> processed = new ArrayList<>();
        for (String item : rawItems) {
            if (item.trim().isEmpty()) continue;
            if (item.equalsIgnoreCase("ENCHANTED_GOLDEN_APPLE")) {
                processed.add("GOLDEN_APPLE " + globalAmount);
            } else {
                String[] parts = item.split(" ");
                processed.add(parts.length == 1 ? item + " " + globalAmount : item);
            }
        }
        return processed;
    }

    // ── Unified reload ────────────────────────────────────────────────────────
    // ALL internal reload paths must go through here — never call
    // loadCrates() + loadLocations() separately from public methods.

    public void reload() {
        cancelStartupHolograms();
        loadCosmetics();
        loadCrates();
        loadLocations(true); // despawns old holograms + respawns fresh ones
        startAmbientParticles();
    }

    // ── Ambient particles (all crates except Apex) ────────────────────────────

    private void startAmbientParticles() {
        stopAmbientParticles();
        if (!hasAmbientParticleCrates()) return;

        ambientParticleTask = new BukkitRunnable() {
            double angle = 0;

            @Override
            public void run() {
                if (!hasAmbientParticleCrates()) {
                    cancel();
                    ambientParticleTask = null;
                    return;
                }

                for (Map.Entry<Location, String> entry : crateLocations.entrySet()) {
                    String crateId = entry.getValue();
                    if (crateId != null && crateId.equalsIgnoreCase("apex")) continue;

                    Location loc = entry.getKey();
                    if (loc == null || loc.getWorld() == null) continue;

                    Location center = loc.clone().add(0.5, 0.55, 0.5);
                    World world = center.getWorld();

                    // Twin white sparks orbit the block — quiet, no green.
                    // playEffect radius 28 already culls distant players.
                    for (int i = 0; i < 2; i++) {
                        double a = angle + i * Math.PI;
                        Location ring = center.clone().add(Math.cos(a) * 0.85, 0.1, Math.sin(a) * 0.85);
                        world.spigot().playEffect(ring, Effect.FIREWORKS_SPARK, 0, 0, 0f, 0f, 0f, 0.01f, 1, 28);
                    }
                }

                angle += Math.PI / 10;
            }
        }.runTaskTimer(plugin, 40L, 5L);
    }

    private boolean hasAmbientParticleCrates() {
        if (crateLocations.isEmpty()) return false;
        for (String crateId : crateLocations.values()) {
            if (crateId == null || !crateId.equalsIgnoreCase("apex")) return true;
        }
        return false;
    }

    private void stopAmbientParticles() {
        if (ambientParticleTask != null) {
            ambientParticleTask.cancel();
            ambientParticleTask = null;
        }
    }

    // ── Locations ─────────────────────────────────────────────────────────────

    private Location normalizeLocation(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    public void addLocation(Location loc, String crateId) {
        crateLocations.put(normalizeLocation(loc), crateId);
        saveLocations();
        spawnHologram(loc, getCrate(crateId));
        if (ambientParticleTask == null) startAmbientParticles();
    }

    public void removeLocation(Location loc) {
        crateLocations.remove(normalizeLocation(loc));
        saveLocations();
        despawnHologram(loc);
        if (!hasAmbientParticleCrates()) stopAmbientParticles();
    }

    public Crate getCrateAt(Location loc) {
        String id = crateLocations.get(normalizeLocation(loc));
        return id != null ? getCrate(id) : null;
    }

    private void saveLocations() {
        List<String> list = new ArrayList<>();
        for (Map.Entry<Location, String> entry : crateLocations.entrySet()) {
            Location loc = entry.getKey();
            if (loc.getWorld() == null) continue;
            list.add(loc.getWorld().getName() + "," + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ() + "," + entry.getValue());
        }
        cratesConfig.set("locations", list);
        saveConfig();
    }

    private void loadLocations(boolean spawnHologramsNow) {
        despawnAllHolograms();
        crateLocations.clear();
        if (!cratesConfig.contains("locations")) return;

        for (String s : cratesConfig.getStringList("locations")) {
            try {
                String[] parts = s.split(",");
                if (parts.length < 5) {
                    plugin.getLogger().warning("[Crates] Bad location entry: " + s);
                    continue;
                }
                org.bukkit.World w = org.bukkit.Bukkit.getWorld(parts[0]);
                if (w == null) {
                    plugin.getLogger().warning("[Crates] World not loaded for crate at " + s);
                    continue;
                }
                Location loc = new Location(w, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
                crateLocations.put(loc, parts[4]);
            } catch (Exception ex) {
                plugin.getLogger().warning("[Crates] Failed to load location '" + s + "': " + ex.getMessage());
            }
        }

        if (spawnHologramsNow) {
            spawnAllCrateHolograms();
        }
    }

    private void scheduleStartupHolograms() {
        cancelStartupHolograms();
        hologramStartupTask = plugin.getServer().getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                hologramStartupTask = null;
                spawnAllCrateHolograms();
            }
        }, 40L);
    }

    private void cancelStartupHolograms() {
        if (hologramStartupTask != null) {
            hologramStartupTask.cancel();
            hologramStartupTask = null;
        }
    }

    private void spawnAllCrateHolograms() {
        for (Map.Entry<Location, String> entry : crateLocations.entrySet()) {
            try {
                spawnHologram(entry.getKey(), getCrate(entry.getValue()));
            } catch (Exception ex) {
                plugin.getLogger().warning("[Crates] Hologram spawn failed: " + ex.getMessage());
            }
        }
    }

    // ── Holograms ─────────────────────────────────────────────────────────────

    public void spawnHologram(Location loc, Crate crate) {
        despawnHologram(loc); // always clean before spawning

        if (loc == null || loc.getWorld() == null) return;
        if (crate == null || !crate.isHologramEnabled()
                || crate.getHologram() == null || crate.getHologram().isEmpty()) return;

        ensureChunkLoaded(loc);

        List<String> lines = hologramLinesFor(crate);
        double yOffset = 1.2 + (lines.size() * 0.25);
        Location holoLoc = loc.clone().add(0.5, yOffset, 0.5);

        if (isDecentHologramsReady() && spawnDecentHologram(loc, holoLoc, lines)) {
            return;
        }

        spawnArmorStandHologram(loc, lines);
    }

    private List<String> hologramLinesFor(Crate crate) {
        List<String> lines = new ArrayList<String>(crate.getHologram());
        if (!useVirtualKeys() || !isPluginEnabled("PlaceholderAPI")) {
            return lines;
        }

        String countPh = "%apex_crate_keys_" + crate.getId() + "%";
        boolean hasKeys = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null) continue;
            if (line.contains("{keys}") || line.contains("{amount}")
                    || line.toLowerCase(Locale.ROOT).contains("apex_crate_keys")) {
                hasKeys = true;
                lines.set(i, line.replace("{keys}", countPh).replace("{amount}", countPh));
            }
        }
        if (!hasKeys) {
            String format = plugin.getConfig().getString("crates.virtual-keys.hologram-line",
                    "&7You have &f{amount} &7{word}");
            if (format != null && !format.trim().isEmpty()) {
                lines.add("%apex_crate_keys_line_" + crate.getId() + "%");
            }
        }
        return lines;
    }

    private boolean spawnDecentHologram(Location crateLoc, Location holoLoc, List<String> lines) {
        String id = crateHoloId(crateLoc);
        try {
            if (DHAPI.getHologram(id) != null) {
                DHAPI.removeHologram(id);
            }
            DHAPI.createHologram(id, holoLoc, false, lines);
            return DHAPI.getHologram(id) != null;
        } catch (Exception e) {
            plugin.getLogger().warning("[Crates] Hologram spawn failed at "
                    + crateHoloId(crateLoc) + ": " + e.getMessage());
            try { DHAPI.removeHologram(id); } catch (Exception ignored) {}
            return false;
        }
    }

    private void spawnArmorStandHologram(Location loc, List<String> lines) {
        List<ArmorStand> stands = new ArrayList<ArmorStand>();
        double yOffset = 1.2 + (lines.size() * 0.25);
        Location spawnLoc = loc.clone().add(0.5, yOffset, 0.5);

        for (String line : lines) {
            if (line == null || isPlaceholderHologramLine(line)) continue;
            ArmorStand stand = spawnLoc.getWorld().spawn(spawnLoc, ArmorStand.class);
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setMarker(true);
            stand.setRemoveWhenFarAway(false);
            stand.setCustomName(HOLOGRAM_TAG + ChatColor.translateAlternateColorCodes('&', line));
            stand.setCustomNameVisible(true);
            stands.add(stand);
            spawnLoc.subtract(0, 0.25, 0);
        }

        crateHolograms.put(normalizeLocation(loc), stands);
    }

    private boolean isPlaceholderHologramLine(String line) {
        String stripped = ChatColor.stripColor(line);
        return stripped != null && stripped.toLowerCase(Locale.ROOT).contains("%apex_crate_keys");
    }

    private String crateHoloId(Location loc) {
        Location n = normalizeLocation(loc);
        String world = "world";
        if (n.getWorld() != null && n.getWorld().getName() != null) {
            world = n.getWorld().getName().replaceAll("[^A-Za-z0-9_-]", "_");
        }
        return "apex_crate_" + world + "_" + n.getBlockX() + "_" + n.getBlockY() + "_" + n.getBlockZ();
    }

    private boolean isPluginEnabled(String name) {
        return Bukkit.getPluginManager().isPluginEnabled(name);
    }

    private boolean isDecentHologramsReady() {
        if (!isPluginEnabled("DecentHolograms")) return false;
        try {
            return DecentHologramsAPI.isRunning();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void ensureChunkLoaded(Location loc) {
        World world = loc.getWorld();
        if (world == null) return;
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            world.loadChunk(cx, cz);
        }
    }

    public void despawnHologram(Location loc) {
        List<ArmorStand> stands = crateHolograms.remove(normalizeLocation(loc));
        if (stands != null) {
            for (ArmorStand stand : stands) {
                if (stand != null && stand.isValid()) stand.remove();
            }
        }
        removeDecentHologram(loc);
    }

    public void despawnAllHolograms() {
        for (List<ArmorStand> stands : crateHolograms.values()) {
            for (ArmorStand stand : stands) {
                if (stand != null && stand.isValid()) stand.remove();
            }
        }
        crateHolograms.clear();
        for (Location loc : new ArrayList<Location>(crateLocations.keySet())) {
            removeDecentHologram(loc);
        }
    }

    private void removeDecentHologram(Location loc) {
        if (!isDecentHologramsReady()) return;
        try { DHAPI.removeHologram(crateHoloId(loc)); } catch (Exception ignored) {}
    }

    /**
     * Removes world-persisted hologram stands left over from previous server sessions.
     * Only removes stands tagged with HOLOGRAM_TAG — never touches other plugins' entities.
     */
    private void killOrphanedHolograms() {
        for (org.bukkit.World world : plugin.getServer().getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (stand.isCustomNameVisible()
                        && stand.getCustomName() != null
                        && stand.getCustomName().startsWith(HOLOGRAM_TAG)) {
                    stand.remove();
                }
            }
        }
    }

    // ── Admin operations ──────────────────────────────────────────────────────

    public void giveKey(Player p, String crateId, int amount) {
        giveKey(p, crateId, amount, false);
    }

    /**
     * Credits keys to a UUID. Online players take the normal {@link #giveKey(Player, String, int, boolean)}
     * path; offline players get virtual keys in Mongo (no physical items).
     */
    public void giveKey(UUID uuid, String crateId, int amount, boolean silent) {
        if (uuid == null) return;
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            giveKey(online, crateId, amount, silent);
            return;
        }
        if (!useVirtualKeys() || plugin.getPlayerDataManager() == null) return;
        Crate crate = getCrate(crateId);
        if (crate == null) return;
        plugin.getPlayerDataManager().addVirtualCrateKeys(uuid, crate.getId(), Math.max(1, amount));
    }

    /**
     * @param silent when true, credits the key without the crates chat line
     *               (callers that print their own message should pass true).
     */
    public void giveKey(Player p, String crateId, int amount, boolean silent) {
        Crate crate = getCrate(crateId);
        if (crate == null) {
            if (!silent) p.sendMessage(ChatColor.RED + "Invalid crate.");
            return;
        }
        int safeAmount = Math.max(1, amount);
        if (useVirtualKeys()) {
            plugin.getPlayerDataManager().addVirtualCrateKeys(p.getUniqueId(), crate.getId(), safeAmount);
            if (!silent) {
                p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&b&lCRATES &8» &aReceived &fx" + safeAmount + " &aVirtual " + crate.getDisplayName() + " &aKey(s)."));
            }
            return;
        }
        ItemStack key = crate.getKeyItem().clone();
        key.setAmount(safeAmount);
        if (p.getInventory().firstEmpty() != -1) p.getInventory().addItem(key);
        else p.getWorld().dropItemNaturally(p.getLocation(), key);
        if (!silent) {
            p.sendMessage(ChatColor.GREEN + "Received x" + safeAmount + " " + crate.getDisplayName() + " Key!");
        }
    }

    public boolean useVirtualKeys() {
        return plugin.getConfig().getBoolean("crates.virtual-keys.enabled", true);
    }

    public int getVirtualKeyBalance(Player player, Crate crate) {
        if (player == null || crate == null || plugin.getPlayerDataManager() == null) return 0;
        return plugin.getPlayerDataManager().getVirtualCrateKeys(player.getUniqueId(), crate.getId());
    }

    public int getVirtualKeyBalance(Player player, String crateId) {
        return getVirtualKeyBalance(player, getCrate(crateId));
    }

    /** Per-player crate hologram line, e.g. "You have 2 keys". */
    public String formatVirtualKeyHologramLine(Player player, String crateId) {
        int amount = getVirtualKeyBalance(player, crateId);
        String word = amount == 1 ? "key" : "keys";
        String format = plugin.getConfig().getString("crates.virtual-keys.hologram-line",
                "&7You have &f{amount} &7{word}");
        if (format == null || format.trim().isEmpty()) {
            format = "&7You have &f{amount} &7{word}";
        }
        return format.replace("{amount}", String.valueOf(amount)).replace("{word}", word);
    }

    public int convertPhysicalKeys(Player player, Crate crate) {
        if (player == null || crate == null) return 0;
        int converted = 0;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (!isKey(stack, crate)) continue;
            converted += Math.max(1, stack.getAmount());
            contents[i] = null;
        }
        if (converted > 0) {
            player.getInventory().setContents(contents);
            player.updateInventory();
            plugin.getPlayerDataManager().addVirtualCrateKeys(player.getUniqueId(), crate.getId(), converted);
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&b&lCRATES &8» &7Converted &f" + converted + " &7physical key(s) into virtual keys."));
        }
        return converted;
    }

    /** Strips physical crate keys from inventory and ender chest without crediting virtual balances. */
    public int forfeitPhysicalKeys(Player player) {
        if (player == null) return 0;
        ItemStack[] contents = player.getInventory().getContents();
        int removed = forfeitPhysicalKeysInContents(contents);
        if (removed > 0) {
            player.getInventory().setContents(contents);
            player.updateInventory();
        }
        ItemStack[] ender = player.getEnderChest().getContents();
        int enderRemoved = forfeitPhysicalKeysInContents(ender);
        if (enderRemoved > 0) {
            player.getEnderChest().setContents(ender);
        }
        return removed + enderRemoved;
    }

    private int forfeitPhysicalKeysInContents(ItemStack[] contents) {
        if (contents == null) return 0;
        int removed = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() == Material.AIR) continue;
            if (!isAnyCrateKey(stack)) continue;
            removed += Math.max(1, stack.getAmount());
            contents[i] = null;
        }
        return removed;
    }

    private boolean isAnyCrateKey(ItemStack stack) {
        for (Crate crate : crates.values()) {
            if (isKey(stack, crate)) return true;
        }
        return false;
    }

    /**
     * When virtual keys are enabled, credits physical crate keys in loot as virtual balances
     * and returns only non-key items for dropping or giving.
     */
    public List<ItemStack> separatePhysicalKeysFromLoot(Player player, List<ItemStack> loot) {
        if (player == null || loot == null || !useVirtualKeys() || plugin.getPlayerDataManager() == null) {
            return loot;
        }
        List<ItemStack> kept = new ArrayList<ItemStack>();
        for (ItemStack stack : loot) {
            if (stack == null || stack.getType() == Material.AIR) continue;
            boolean credited = false;
            for (Crate crate : crates.values()) {
                if (isKey(stack, crate)) {
                    int amount = Math.max(1, stack.getAmount());
                    plugin.getPlayerDataManager().addVirtualCrateKeys(player.getUniqueId(), crate.getId(), amount);
                    credited = true;
                    break;
                }
            }
            if (!credited) kept.add(stack);
        }
        return kept;
    }

    public void toggleHologram(String crateId) {
        boolean current = cratesConfig.getBoolean("crates." + crateId + ".hologram-enabled", true);
        cratesConfig.set("crates." + crateId + ".hologram-enabled", !current);
        saveConfig();
        reload(); // ✅ single path — never double-spawn
    }

    public void cycleCosmetic(String crateId) {
        Crate crate = getCrate(crateId);
        if (crate == null) return;
        CrateCosmeticType[] types = CrateCosmeticType.values();
        int currentIndex = 0;
        for (int i = 0; i < types.length; i++) {
            if (types[i] == crate.getCosmeticType()) { currentIndex = i; break; }
        }
        cratesConfig.set("crates." + crateId + ".cosmetic", types[(currentIndex + 1) % types.length].getName());
        saveConfig();
        reload(); // ✅ consistent with toggleHologram
    }

    // ── Map-wide drop caps ────────────────────────────────────────────────────

    /** Cap presets cycled by the admin GUI (0 = unlimited). */
    private static final int[] MAX_DROPS_PRESETS = {0, 1, 3, 5, 10, 25, 50};

    private static String rewardCountKey(String crateId, CrateReward reward) {
        String plain = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&',
                reward.getName() == null ? "reward" : reward.getName()));
        return "drop-counts." + crateId + "." + plain.toLowerCase().replaceAll("[^a-z0-9]+", "_");
    }

    /** How many times this reward has dropped this map. */
    public int getRewardDropCount(Crate crate, CrateReward reward) {
        return cratesConfig.getInt(rewardCountKey(crate.getId(), reward), 0);
    }

    /** True when the reward has a cap and it has been reached map-wide. */
    public boolean isRewardCapped(Crate crate, CrateReward reward) {
        return reward.getMaxGlobalDrops() > 0
                && getRewardDropCount(crate, reward) >= reward.getMaxGlobalDrops();
    }

    /** Rewards still eligible to drop; falls back to the full table if all are capped. */
    public List<CrateReward> getEligibleRewards(Crate crate) {
        List<CrateReward> eligible = new ArrayList<>();
        for (CrateReward reward : crate.getRewards()) {
            if (!isRewardCapped(crate, reward)) eligible.add(reward);
        }
        return eligible.isEmpty() ? crate.getRewards() : eligible;
    }

    private void incrementRewardDropCount(Crate crate, CrateReward reward) {
        if (reward.getMaxGlobalDrops() <= 0) return;
        String key = rewardCountKey(crate.getId(), reward);
        cratesConfig.set(key, cratesConfig.getInt(key, 0) + 1);
        saveConfig();
    }

    /** Cycles the reward's map-wide cap through the presets (admin GUI). */
    public void cycleRewardMaxDrops(String crateId, int index) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        if (index < 0 || index >= list.size()) return;
        Map<String, Object> reward = new LinkedHashMap<>((Map<String, Object>) list.get(index));
        int current = reward.containsKey("max-drops") ? ((Number) reward.get("max-drops")).intValue() : 0;
        int next = MAX_DROPS_PRESETS[0];
        for (int i = 0; i < MAX_DROPS_PRESETS.length; i++) {
            if (MAX_DROPS_PRESETS[i] == current) {
                next = MAX_DROPS_PRESETS[(i + 1) % MAX_DROPS_PRESETS.length];
                break;
            }
        }
        if (next <= 0) {
            reward.remove("max-drops");
        } else {
            reward.put("max-drops", next);
        }
        list.set(index, reward);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates();
    }

    /** Admin reset for map-wide drop counters (new map/season). */
    public void resetRewardDropCounts(String crateId) {
        cratesConfig.set("drop-counts." + crateId, null);
        saveConfig();
    }

    public void updateRewardChance(String crateId, int index, double change) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        if (index < 0 || index >= list.size()) return;
        Map<String, Object> reward = new LinkedHashMap<>((Map<String, Object>) list.get(index));
        double chance = reward.containsKey("chance") ? ((Number) reward.get("chance")).doubleValue() : 0.0;
        chance = Math.max(0.0, Math.round((chance + change) * 100.0) / 100.0);
        reward.put("chance", chance);
        list.set(index, reward);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates(); // rewards-only change — no need to reload holograms
    }

    public void setRewardChance(String crateId, int index, double value) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        if (index < 0 || index >= list.size()) return;
        Map<String, Object> reward = new LinkedHashMap<>((Map<String, Object>) list.get(index));
        double safe = Math.max(0.0, Math.round(value * 100.0) / 100.0);
        reward.put("chance", safe);
        list.set(index, reward);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates();
    }

    public void duplicateCrateReward(String crateId, int index) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        if (index < 0 || index >= list.size()) return;
        Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) list.get(index));
        Object name = copy.get("name");
        if (name != null) copy.put("name", String.valueOf(name) + " &7(Copy)");
        list.add(index + 1, copy);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates();
    }

    public void cyclePreviewGlass(String crateId, int direction) {
        String path = "crates." + crateId + ".preview-glass";
        int current = cratesConfig.getInt(path, 15);
        int next = current + (direction >= 0 ? 1 : -1);
        if (next > 15) next = 0;
        if (next < 0) next = 15;
        cratesConfig.set(path, next);
        saveConfig();
        loadCrates();
    }

    public void addCrateReward(String crateId, ItemStack item) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        Map<String, Object> newReward = new LinkedHashMap<>();
        String itemName = item.hasItemMeta() && item.getItemMeta().hasDisplayName()
                ? item.getItemMeta().getDisplayName() : item.getType().name();
        newReward.put("name", itemName.replace("§", "&"));
        newReward.put("chance", 10.0);
        newReward.put("broadcast", false);
        newReward.put("items", Collections.singletonList(itemToString(item)));
        list.add(newReward);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates();
    }

    public void removeCrateReward(String crateId, int index) {
        List<Map<?, ?>> list = cratesConfig.getMapList("crates." + crateId + ".rewards");
        if (index < 0 || index >= list.size()) return;
        list.remove(index);
        cratesConfig.set("crates." + crateId + ".rewards", list);
        saveConfig();
        loadCrates();
    }

    // ── Item serialization ────────────────────────────────────────────────────

    public String itemToString(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return "";
        StringBuilder sb = new StringBuilder();

        if (item.getType() == Material.GOLDEN_APPLE && item.getDurability() == 1) {
            sb.append("ENCHANTED_GOLDEN_APPLE");
        } else {
            sb.append(item.getType().name());
            if (item.getDurability() != 0) sb.append(":").append(item.getDurability());
        }

        sb.append(" ").append(item.getAmount());

        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta.hasDisplayName())
                sb.append(" name:").append(meta.getDisplayName().replace("§", "&").replace(" ", "_"));
            if (meta.hasLore()) {
                sb.append(" lore:");
                List<String> lore = meta.getLore();
                for (int i = 0; i < lore.size(); i++) {
                    sb.append(lore.get(i).replace("§", "&").replace(" ", "_"));
                    if (i < lore.size() - 1) sb.append("|");
                }
            }
            if (meta.hasEnchants()) {
                for (Map.Entry<Enchantment, Integer> entry : meta.getEnchants().entrySet())
                    sb.append(" ").append(entry.getKey().getName()).append(":").append(entry.getValue());
            }
        }
        return sb.toString();
    }

    public ItemStack parseItem(String str) {
        try {
            if (str == null || str.trim().isEmpty()) return null;
            String[] args = str.split(" ");
            if (args.length == 0) return null;

            String matName = args[0].toUpperCase();
            if (matName.equals("ENCHANTED_GOLDEN_APPLE")) {
                int amt = args.length > 1 ? Integer.parseInt(args[1]) : 1;
                return StackableItemUtil.createGoldenApple(amt);
            }

            Material mat = Material.matchMaterial(matName);
            short explicitData = 0;
            boolean hasExplicitData = false;

            if (mat == null && args[0].contains(":")) {
                String[] split = args[0].split(":");
                mat = Material.matchMaterial(split[0]);
                try { explicitData = Short.parseShort(split[1]); hasExplicitData = true; }
                catch (NumberFormatException ignored) {}
            }

            if (mat == null) {
                plugin.getLogger().warning("[Crates] Unknown material in parseItem: '" + args[0] + "' (raw: '" + str + "')");
                return null;
            }

            int amount  = args.length > 1 ? Integer.parseInt(args[1]) : 1;
            short data  = explicitData;
            int startIndex = 2;

            if (!hasExplicitData && args.length > 2 && args[2].matches("\\d+") && !args[2].contains(":")) {
                data = Short.parseShort(args[2]);
                startIndex = 3;
            }

            ItemStack item  = new ItemStack(mat, amount, data);
            ItemMeta meta   = item.getItemMeta();
            List<String> loreLines = new ArrayList<>();

            for (int i = startIndex; i < args.length; i++) {
                String arg = args[i];
                if (arg.toLowerCase().startsWith("name:")) {
                    meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', arg.substring(5).replace("_", " ")));
                } else if (arg.toLowerCase().startsWith("lore:")) {
                    for (String line : arg.substring(5).replace("_", " ").split("\\|"))
                        loreLines.add(ChatColor.translateAlternateColorCodes('&', line));
                } else if (arg.contains(":")) {
                    try {
                        String[] ench = arg.split(":");
                        Enchantment e = getEnchantment(ench[0]);
                        if (e != null) meta.addEnchant(e, Integer.parseInt(ench[1]), true);
                    } catch (Exception ignored) {}
                }
            }

            if (!loreLines.isEmpty()) meta.setLore(loreLines);
            item.setItemMeta(meta);
            if (mat == Material.POTION && plugin.getItemManager() != null) {
                item = plugin.getItemManager().downgradeVanillaStrengthPotion(item);
            }
            return StackableItemUtil.withoutEnchantedGoldenApple(StackableItemUtil.normalize(item));

        } catch (Exception e) {
            plugin.getLogger().warning("[Crates] parseItem failed for '" + str + "': " + e.getMessage());
            return null;
        }
    }

    private Enchantment getEnchantment(String name) {
        name = name.toLowerCase();
        switch (name) {
            case "sharpness":             return Enchantment.DAMAGE_ALL;
            case "protection":            return Enchantment.PROTECTION_ENVIRONMENTAL;
            case "fire_protection":       return Enchantment.PROTECTION_FIRE;
            case "feather_falling":       return Enchantment.PROTECTION_FALL;
            case "blast_protection":      return Enchantment.PROTECTION_EXPLOSIONS;
            case "projectile_protection": return Enchantment.PROTECTION_PROJECTILE;
            case "respiration":           return Enchantment.OXYGEN;
            case "aqua_affinity":         return Enchantment.WATER_WORKER;
            case "thorns":                return Enchantment.THORNS;
            case "unbreaking":            return Enchantment.DURABILITY;
            case "efficiency":            return Enchantment.DIG_SPEED;
            case "silk_touch":            return Enchantment.SILK_TOUCH;
            case "fortune":               return Enchantment.LOOT_BONUS_BLOCKS;
            case "power":                 return Enchantment.ARROW_DAMAGE;
            case "punch":                 return Enchantment.ARROW_KNOCKBACK;
            case "flame":                 return Enchantment.ARROW_FIRE;
            case "infinity":
            case "infinite":              return Enchantment.ARROW_INFINITE;
            case "luck":
            case "luck_of_the_sea":       return Enchantment.LUCK;
            case "lure":                  return Enchantment.LURE;
            case "depth_strider":         return Enchantment.DEPTH_STRIDER;
            case "fire_aspect":           return Enchantment.FIRE_ASPECT;
            case "looting":               return Enchantment.LOOT_BONUS_MOBS;
            case "knockback":             return Enchantment.KNOCKBACK;
            default:                      return Enchantment.getByName(name.toUpperCase());
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private List<String> colorList(List<String> list) {
        if (list == null) return new ArrayList<>();
        List<String> colored = new ArrayList<>();
        for (String s : list) colored.add(color(s));
        return colored;
    }

    public boolean isCrateTitle(String title) {
        for (Crate crate : crates.values()) {
            if ((CrateOpenGUI.TITLE_PREFIX + crate.getDisplayName()).equals(title)) return true;
        }
        return false;
    }

    public boolean isKey(ItemStack item, Crate crate) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        return item.getItemMeta().getDisplayName().equals(crate.getKeyItem().getItemMeta().getDisplayName());
    }

    public boolean isOpening(Player player) { return activeOpeners.contains(player.getUniqueId()); }
    public void addOpener(Player player)    { activeOpeners.add(player.getUniqueId()); }
    public void removeOpener(Player player) { activeOpeners.remove(player.getUniqueId()); }

    // ── Open / Preview ────────────────────────────────────────────────────────

    public void open(Player player, Crate crate, ItemStack key) {
        if (player == null || crate == null) return;
        final boolean skipAnimation = player.isSneaking();

        // Let preview close finish before starting a roll (fixes F6/ESC → open race on 1.8).
        if (isPreviewOpen(player)) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> open(player, crate, key), 1L);
            return;
        }

        if (isOpening(player)) {
            if (CrateOpenGUI.hasActiveSession(player)) {
                if (skipAnimation) {
                    CrateOpenGUI.abortStaleSession(player, true);
                } else {
                    player.sendMessage(ChatColor.RED + "Please wait until your current crate animation finishes!");
                    return;
                }
            }
            removeOpener(player);
            CrateOpenGUI.abortStaleSession(player, false);
        }

        final boolean virtualKeys = useVirtualKeys();
        if (virtualKeys) {
            if (plugin.getConfig().getBoolean("crates.virtual-keys.auto-convert-physical", true)) {
                convertPhysicalKeys(player, crate);
            }
            int balance = getVirtualKeyBalance(player, crate);
            if (balance <= 0) {
                player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&b&lCRATES &8» &cYou need a virtual " + crate.getDisplayName() + " &ckey to open this. &7Balance: &f0"));
                return;
            }
        } else {
            ItemStack held = player.getItemInHand();
            if (!isKey(held, crate)) {
                player.sendMessage(ChatColor.RED + "You must hold a "
                        + crate.getDisplayName() + ChatColor.RED + " Key to open this!");
                return;
            }
        }

        final int keySlot = player.getInventory().getHeldItemSlot();
        CrateCosmeticType handler = crate.getCosmeticType() != null
                ? crate.getCosmeticType()
                : (defaultCosmetic != null ? defaultCosmetic : CrateCosmeticType.IN_GAME_UI);

        addOpener(player);
        if (virtualKeys && !plugin.getPlayerDataManager().removeVirtualCrateKeys(player.getUniqueId(), crate.getId(), 1)) {
            removeOpener(player);
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATES &8» &cYou do not have a virtual key for this crate."));
            return;
        }

        boolean started;
        if (skipAnimation) {
            CrateOpenGUI.giveInstantReward(player, crate);
            started = true;
        } else if (handler == CrateCosmeticType.IN_GAME_UI) {
            started = CrateOpenGUI.begin(player, crate);
        } else {
            handler.open(player, crate, null);
            started = isOpening(player);
        }

        if (!started) {
            removeOpener(player);
            if (virtualKeys) {
                plugin.getPlayerDataManager().addVirtualCrateKeys(player.getUniqueId(), crate.getId(), 1);
            }
            player.sendMessage(ChatColor.RED + "Could not start crate animation. Your key was not used.");
            return;
        }

        if (!virtualKeys) {
            CrateOpenGUI.consumeKey(player, keySlot);
        }
    }

    public boolean isPreviewOpen(Player player) {
        if (player == null || !player.isOnline()) return false;
        Inventory top = player.getOpenInventory().getTopInventory();
        return CratePreviewGUI.isPreviewInventory(top);
    }

    public void awardCrateOpenXp(Player player) {
        if (player == null) return;
        int progressionXp = plugin.getConfig().getInt("progression-xp.crate-open", 32);
        plugin.getPlayerDataManager().addProgressionXp(player, progressionXp);
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(player, QuestType.OPEN_CRATES, 1);
        }
    }

    /** Records a completed crate open for {@code /crate logs}. */
    public void recordOpen(Player player, Crate crate, List<CrateReward> rewards) {
        if (player == null || crate == null || rewards == null || rewards.isEmpty()) return;

        // Map-wide drop cap counters (only counts rewards that have a cap set).
        for (CrateReward reward : rewards) {
            if (reward != null) incrementRewardDropCount(crate, reward);
        }

        List<String> rewardLabels = new ArrayList<>();
        for (CrateReward reward : rewards) {
            if (reward == null) continue;
            String name = reward.getName();
            if (name == null || name.isEmpty()) continue;
            rewardLabels.add(ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', name)));
        }
        if (rewardLabels.isEmpty()) return;

        if (plugin.getAnalyticsManager() != null) {
            plugin.getAnalyticsManager().recordCrateOpen();
        }

        synchronized (recentOpens) {
            recentOpens.addFirst(new CrateOpenLogEntry(
                    System.currentTimeMillis(),
                    player.getUniqueId(),
                    player.getName(),
                    crate.getId(),
                    crate.getDisplayName(),
                    rewardLabels));
            while (recentOpens.size() > MAX_OPEN_LOG) {
                recentOpens.removeLast();
            }
        }

        if (plugin.getStaffLogManager() != null) {
            java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
            details.put("crateId", crate.getId());
            details.put("crateName", crate.getDisplayName());
            details.put("rewards", String.join(", ", rewardLabels));
            String summary = player.getName() + " opened " + crate.getDisplayName();
            plugin.getStaffLogManager().append(
                    gg.theapex.core.stafflogs.StaffLogType.CRATE_OPEN,
                    player.getUniqueId(), player.getName(),
                    null, null,
                    summary, details);
        }
    }

    public List<CrateOpenLogEntry> getRecentOpens() {
        synchronized (recentOpens) {
            return new ArrayList<>(recentOpens);
        }
    }

    public int getOpenLogsPageSize() {
        return LOGS_PAGE_SIZE;
    }

    public String formatOpenLogTime(long epochMs) {
        return OPEN_LOG_TIME.format(new Date(epochMs));
    }

    public static String summarizeRewards(List<String> rewards) {
        if (rewards == null || rewards.isEmpty()) return "Unknown";
        if (rewards.size() == 1) return rewards.get(0);
        if (rewards.size() <= 3) {
            return rewards.size() + " rewards (" + String.join(", ", rewards) + ")";
        }
        return rewards.size() + " rewards (" + rewards.get(0) + ", " + rewards.get(1)
                + ", +" + (rewards.size() - 2) + " more)";
    }

    public static final class CrateOpenLogEntry {
        private final long timestampMs;
        private final UUID playerUuid;
        private final String playerName;
        private final String crateId;
        private final String crateDisplayName;
        private final List<String> rewardNames;

        public CrateOpenLogEntry(long timestampMs, UUID playerUuid, String playerName,
                                 String crateId, String crateDisplayName, List<String> rewardNames) {
            this.timestampMs = timestampMs;
            this.playerUuid = playerUuid;
            this.playerName = playerName;
            this.crateId = crateId;
            this.crateDisplayName = crateDisplayName;
            this.rewardNames = Collections.unmodifiableList(new ArrayList<>(rewardNames));
        }

        public long getTimestampMs() { return timestampMs; }
        public UUID getPlayerUuid() { return playerUuid; }
        public String getPlayerName() { return playerName; }
        public String getCrateId() { return crateId; }
        public String getCrateDisplayName() { return crateDisplayName; }
        public List<String> getRewardNames() { return rewardNames; }
    }

    /**
     * Call once after PetManager has been initialised to back-fill pet skull previews
     * for any crate rewards whose command pattern was already parsed at load time.
     */
    public void refreshPetPreviews() {
        for (Crate crate : crates.values()) {
            for (CrateReward reward : crate.getRewards()) {
                if (reward.getPreviewItem() == null) {
                    trySetPetPreview(reward);
                    trySetSetPreview(reward);
                    trySetGiveItemPreview(reward);
                }
            }
        }
    }

    public void preview(Player player, Crate crate) {
        if (player.getOpenInventory() != null
                && player.getOpenInventory().getTopInventory() != null
                && player.getOpenInventory().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING)
            return;
        CratePreviewGUI.open(player, crate);
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    public Crate getCrate(String id) {
        if (id == null) return null;
        Crate crate = crates.get(id);
        if (crate != null) return crate;
        crate = crates.get(id.toLowerCase());
        if (crate != null) return crate;
        for (Map.Entry<String, Crate> entry : crates.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(id)) return entry.getValue();
        }
        return null;
    }
    public Collection<Crate> getCrates()           { return crates.values(); }
    public Map<CrateCosmeticType, String> getLoadedCosmetics() { return loadedCosmetics; }
    public CrateCosmeticType getDefaultCosmetic()  { return defaultCosmetic; }
    public Map<Location, String> getCrateLocations() { return crateLocations; }

    public Crate getCrateByKey(ItemStack item) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK
                || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        for (Crate crate : crates.values()) {
            if (crate.getKeyItem() == null || crate.getKeyItem().getItemMeta() == null) continue;
            if (item.getItemMeta().getDisplayName().equals(crate.getKeyItem().getItemMeta().getDisplayName()))
                return crate;
        }
        return null;
    }
}
