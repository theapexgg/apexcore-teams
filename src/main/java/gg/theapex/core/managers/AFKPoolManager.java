package gg.theapex.core.managers;

import com.sk89q.worldedit.bukkit.WorldEditPlugin;
import com.sk89q.worldedit.bukkit.selections.Selection;
import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.gui.AFKPoolRewardAdminGUI;
import gg.theapex.core.gui.AFKPoolRewardsGUI;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * WorldEdit-defined water regions that award one editable reward every interval.
 */
public final class AFKPoolManager implements Listener {

    private static final String PREFIX = "&b&lAFK POOL &8» &r";

    private final ApexCore plugin;
    private final AFKPoolRewardTable rewardTable;
    private final File regionsFile;
    private final Map<String, PoolRegion> pools =
            new LinkedHashMap<String, PoolRegion>();
    private final Map<UUID, Progress> progress =
            new LinkedHashMap<UUID, Progress>();

    private YamlConfiguration regionsConfig;
    private BukkitTask tickTask;

    public AFKPoolManager(ApexCore plugin) {
        this.plugin = plugin;
        this.regionsFile = new File(plugin.getDataFolder(), "afk-pools.yml");
        this.rewardTable = new AFKPoolRewardTable(plugin);

        loadRegions();
        Bukkit.getPluginManager().registerEvents(
                new AFKPoolRewardAdminGUI(plugin), plugin);
        Bukkit.getPluginManager().registerEvents(
                new AFKPoolRewardsGUI(), plugin);
        startTicker();
    }

    public AFKPoolRewardTable getRewardTable() {
        return rewardTable;
    }

    public Location getAfkSpawnLocation() {
        String worldName = plugin.getConfig().getString("afk-pool.spawn.world", "");
        if (worldName == null || worldName.isEmpty()) return null;
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        return new Location(world,
                plugin.getConfig().getDouble("afk-pool.spawn.x"),
                plugin.getConfig().getDouble("afk-pool.spawn.y"),
                plugin.getConfig().getDouble("afk-pool.spawn.z"),
                (float) plugin.getConfig().getDouble("afk-pool.spawn.yaw"),
                (float) plugin.getConfig().getDouble("afk-pool.spawn.pitch"));
    }

    public void setAfkSpawnLocation(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        plugin.getConfig().set("afk-pool.spawn.world", loc.getWorld().getName());
        plugin.getConfig().set("afk-pool.spawn.x", loc.getX());
        plugin.getConfig().set("afk-pool.spawn.y", loc.getY());
        plugin.getConfig().set("afk-pool.spawn.z", loc.getZ());
        plugin.getConfig().set("afk-pool.spawn.yaw", (double) loc.getYaw());
        plugin.getConfig().set("afk-pool.spawn.pitch", (double) loc.getPitch());
        plugin.saveConfig();
    }

    public Collection<String> getPoolNames() {
        return Collections.unmodifiableCollection(
                new ArrayList<String>(pools.keySet()));
    }

    public boolean claimSelection(Player player, String requestedName) {
        String name = normalizeName(requestedName);
        if (name == null) {
            player.sendMessage(color(PREFIX
                    + "&cNames may only contain letters, numbers, _ and -."));
            return false;
        }

        Plugin candidate = Bukkit.getPluginManager().getPlugin("WorldEdit");
        if (!(candidate instanceof WorldEditPlugin) || !candidate.isEnabled()) {
            player.sendMessage(color(PREFIX + "&cWorldEdit is not available."));
            return false;
        }

        Selection selection;
        try {
            selection = ((WorldEditPlugin) candidate).getSelection(player);
        } catch (Throwable throwable) {
            player.sendMessage(color(PREFIX
                    + "&cCould not read your WorldEdit selection."));
            plugin.getLogger().warning("[AFK Pool] WorldEdit selection failed: "
                    + throwable.getMessage());
            return false;
        }

        if (selection == null
                || selection.getMinimumPoint() == null
                || selection.getMaximumPoint() == null) {
            player.sendMessage(color(PREFIX
                    + "&cMake a complete WorldEdit cuboid selection first."));
            return false;
        }

        Location minimum = selection.getMinimumPoint();
        Location maximum = selection.getMaximumPoint();
        if (minimum.getWorld() == null || maximum.getWorld() == null
                || !minimum.getWorld().equals(maximum.getWorld())) {
            player.sendMessage(color(PREFIX
                    + "&cThe selection must be inside one world."));
            return false;
        }

        PoolRegion region = new PoolRegion(
                name,
                minimum.getWorld().getName(),
                Math.min(minimum.getBlockX(), maximum.getBlockX()),
                Math.min(minimum.getBlockY(), maximum.getBlockY()),
                Math.min(minimum.getBlockZ(), maximum.getBlockZ()),
                Math.max(minimum.getBlockX(), maximum.getBlockX()),
                Math.max(minimum.getBlockY(), maximum.getBlockY()),
                Math.max(minimum.getBlockZ(), maximum.getBlockZ()));

        pools.put(name, region);
        saveRegions();
        player.sendMessage(color(PREFIX + "&aClaimed pool &f" + name
                + " &ain world &f" + region.worldName + "&a."));
        player.sendMessage(color(PREFIX
                + "&7The timer only runs while a player is inside this selection and in water."));
        return true;
    }

    public boolean removePool(String requestedName) {
        String name = requestedName == null
                ? "" : requestedName.toLowerCase(Locale.ENGLISH);
        if (pools.remove(name) == null) return false;

        saveRegions();
        for (Map.Entry<UUID, Progress> entry :
                new ArrayList<Map.Entry<UUID, Progress>>(progress.entrySet())) {
            if (name.equals(entry.getValue().poolName)) {
                progress.remove(entry.getKey());
            }
        }
        return true;
    }

    public void reload() {
        plugin.reloadConfig();
        rewardTable.load();
        loadRegions();
        progress.clear();
    }

    public int getRewardSeconds() {
        return Math.max(
                1, plugin.getConfig().getInt("afk-pool.reward-seconds",
                        AFKPoolRewardTable.DEFAULT_REWARD_SECONDS));
    }

    public void setRewardSeconds(int seconds) {
        int safeSeconds = Math.max(1, seconds);
        plugin.getConfig().set("afk-pool.reward-seconds", safeSeconds);
        plugin.saveConfig();

        for (Progress current : progress.values()) {
            current.seconds = 0;
        }
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        progress.clear();
        saveRegions();
    }

    private void startTicker() {
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                tick();
            }
        }, 20L, 20L);
    }

    private void tick() {
        if (!plugin.getConfig().getBoolean("afk-pool.enabled", true)) {
            progress.clear();
            return;
        }

        int rewardSeconds = getRewardSeconds();

        for (Player player : Bukkit.getOnlinePlayers()) {
            PoolRegion pool = findPool(player.getLocation());
            boolean eligible = pool != null && isInWater(player);
            UUID uuid = player.getUniqueId();
            Progress current = progress.get(uuid);

            if (!eligible) {
                if (current != null) {
                    progress.remove(uuid);
                    restoreActionBar(player);
                    if (plugin.getConfig().getBoolean(
                            "afk-pool.messages.leave", true)) {
                        player.sendMessage(color(PREFIX
                                + "&7Timer paused because you left the water pool."));
                    }
                }
                continue;
            }

            if (current == null || !pool.name.equals(current.poolName)) {
                current = new Progress(pool.name);
                progress.put(uuid, current);
                if (plugin.getConfig().getBoolean(
                        "afk-pool.messages.enter", true)) {
                    player.sendMessage(color(PREFIX + "&aTimer started! &7Stay in the water for &f"
                            + formatDuration(rewardSeconds) + " &7to receive a reward."));
                }
            }

            current.seconds++;
            if (current.seconds >= rewardSeconds) {
                current.seconds -= rewardSeconds;
                reward(player);
            }

            showTimer(player, rewardSeconds - current.seconds);
        }
    }

    private void showTimer(final Player player, final int remainingSeconds) {
        if (!plugin.getConfig().getBoolean(
                "afk-pool.actionbar.enabled", true)) return;

        /*
         * Pool also refreshes this action bar every second. Rendering one tick
         * later makes the combined text win consistently regardless of plugin
         * enable order.
         */
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (!player.isOnline()
                        || !progress.containsKey(player.getUniqueId())
                        || !plugin.getConfig().getBoolean(
                                "afk-pool.actionbar.enabled", true)) return;

                PoolActionBar poolBar = PoolActionBarBridge.read(player);
                if (poolBar != null && poolBar.exclusive) {
                    ActionBar.send(player, poolBar.text);
                    return;
                }

                String timer = plugin.getConfig().getString(
                        "afk-pool.actionbar.format", "&fAFK Pool: &b%time%")
                        .replace("%time%", formatTime(remainingSeconds));
                String text = poolBar == null || poolBar.text.isEmpty()
                        ? timer : poolBar.text + " &7┃ " + timer;
                ActionBar.send(player, text);
            }
        }, 1L);
    }

    private void restoreActionBar(Player player) {
        if (!plugin.getConfig().getBoolean(
                "afk-pool.actionbar.enabled", true)) return;

        PoolActionBar poolBar = PoolActionBarBridge.read(player);
        ActionBar.send(player, poolBar == null ? "" : poolBar.text);
    }

    private String formatTime(int totalSeconds) {
        int safeSeconds = Math.max(0, totalSeconds);
        return String.format(Locale.ENGLISH, "%02d:%02d",
                safeSeconds / 60, safeSeconds % 60);
    }

    private String formatDuration(int totalSeconds) {
        int remaining = Math.max(0, totalSeconds);
        int hours = remaining / 3600;
        remaining %= 3600;
        int minutes = remaining / 60;
        int seconds = remaining % 60;
        if (hours > 0 && minutes > 0) return hours + "h " + minutes + "m";
        if (hours > 0) return hours + "h";
        if (minutes > 0 && seconds > 0) return minutes + "m " + seconds + "s";
        if (minutes > 0) return minutes + "m";
        return seconds + "s";
    }

    private void reward(Player player) {
        AFKPoolRewardTable.Entry entry = rewardTable.roll();
        if (entry == null) {
            player.sendMessage(color(PREFIX
                    + "&cNo AFK Pool rewards have been configured yet."));
            return;
        }

        if (entry.isCrateKey()) {
            if (!tryGrantCrateKey(player, entry.getCrateKeyId(), entry.getCrateKeyAmount())) {
                AFKPoolRewardTable.Entry filler = rewardTable.rollFiller();
                if (filler == null) {
                    player.sendMessage(color(PREFIX
                            + "&7Daily key cap reached — no filler reward available."));
                    return;
                }
                giveItemReward(player, filler.getItem());
                recordAfkClaim(player);
                return;
            }
            recordAfkClaim(player);
            return;
        }

        giveItemReward(player, entry.getItem());
        recordAfkClaim(player);
    }

    /**
     * @return true if the key was granted; false if the daily cap blocked it
     */
    private boolean tryGrantCrateKey(Player player, String crateId, int amount) {
        CrateManager crates = plugin.getCrateManager();
        if (crates == null || crates.getCrate(crateId) == null) return false;

        ensureAfkDay(player);
        int cap = plugin.getConfig().getInt("afk-pool.daily-key-caps." + crateId, -1);
        PlayerData data = plugin.getPlayerDataManager() == null
                ? null : plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (cap >= 0 && data != null) {
            int already = data.getAfkPoolKeysToday(crateId);
            if (already + amount > cap) {
                return false;
            }
            data.addAfkPoolKeyToday(crateId, amount);
        }

        crates.giveKey(player, crateId, amount, true);
        Crate crate = crates.getCrate(crateId);
        String label = crate != null ? crate.getDisplayName() + " Key" : crateId + " Key";
        player.sendMessage(color(PREFIX + "&aYou received &f"
                + amount + "x " + label + "&a!"));
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1.0F, 1.25F);
        return true;
    }

    private void giveItemReward(Player player, ItemStack reward) {
        ItemStack live = toLiveReward(reward);
        if (live == null || live.getType() == Material.AIR) return;

        Map<Integer, ItemStack> overflow = player.getInventory().addItem(live);
        for (ItemStack item : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }

        player.sendMessage(color(PREFIX + "&aYou received &f"
                + live.getAmount() + "x " + displayName(live) + "&a!"));
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 1.0F, 1.25F);
    }

    /**
     * Serialized table items are display-only. Pouches need a rolled cash NBT
     * amount, and Titan Stimulant needs special-potion NBT or it becomes a
     * vanilla 3-minute Strength drink.
     */
    private ItemStack toLiveReward(ItemStack reward) {
        if (reward == null || reward.getType() == Material.AIR) return reward;
        ItemMeta meta = reward.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return reward;

        String plain = ChatColor.stripColor(meta.getDisplayName()).trim().toLowerCase(Locale.ROOT);
        if (plain.isEmpty()) return reward;

        if (reward.getType() == Material.ENDER_CHEST) {
            String tier = null;
            if (plain.contains("small") && plain.contains("money pouch")) tier = "small";
            else if (plain.contains("medium") && plain.contains("money pouch")) tier = "medium";
            else if (plain.contains("large") && plain.contains("money pouch")) tier = "large";
            if (tier != null && plugin.getMoneyPouchManager() != null) {
                ItemStack pouch = plugin.getMoneyPouchManager().createPouch(tier);
                if (pouch != null) return pouch;
            }
        }

        ItemManager items = plugin.getItemManager();
        if (items == null) return reward;

        int amount = Math.max(1, reward.getAmount());
        if (reward.getType() == Material.POTION) {
            if (plain.contains("instant health")) {
                return items.createInstantHealthSplash(amount);
            }
            if (plain.contains("titan stimulant")) {
                ItemStack stim = items.createTitanStimulant();
                stim.setAmount(amount);
                return stim;
            }
            if (plain.contains("rage serum")) {
                ItemStack stim = items.createRageSerum();
                stim.setAmount(amount);
                return stim;
            }
            if (plain.contains("apex stim")) {
                ItemStack stim = items.createApexStim();
                stim.setAmount(amount);
                return stim;
            }
        }
        if (reward.getType() == Material.BOOK
                && (plain.contains("enchantment book") || plain.contains("mystery book"))) {
            if (plain.contains("legendary")) return items.getMysteryBook("Legendary");
            if (plain.contains("rare")) return items.getMysteryBook("Rare");
            return items.getMysteryBook("Common");
        }
        if (reward.getType() == Material.WEB
                && (plain.equals("web") || plain.equals("combat web"))) {
            return items.getCombatWeb(amount);
        }
        if (reward.getType() == Material.PAPER && plain.contains("rename token")) {
            return items.getRenameToken();
        }
        if (reward.getType() == Material.REDSTONE_TORCH_ON && plain.contains("supply signal")) {
            return items.getSupplySignal();
        }

        return reward;
    }

    private void recordAfkClaim(Player player) {
        if (plugin.getPlayerDataManager() == null) return;
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) return;
        ensureAfkDay(player);
        data.setAfkPoolRewardsToday(data.getAfkPoolRewardsToday() + 1);
    }

    private void ensureAfkDay(Player player) {
        if (plugin.getPlayerDataManager() == null) return;
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) return;
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
                .format(new java.util.Date());
        if (!today.equals(data.getAfkPoolRewardDay())) {
            data.setAfkPoolRewardDay(today);
            data.setAfkPoolRewardsToday(0);
            data.clearAfkPoolKeysToday();
        }
    }

    private PoolRegion findPool(Location location) {
        if (location == null || location.getWorld() == null) return null;
        for (PoolRegion pool : pools.values()) {
            if (pool.contains(location)) return pool;
        }
        return null;
    }

    private boolean isInWater(Player player) {
        Location feet = player.getLocation();
        return isWater(feet.getBlock().getType())
                || isWater(feet.clone().subtract(0.0D, 0.5D, 0.0D).getBlock().getType())
                || isWater(player.getEyeLocation().getBlock().getType());
    }

    private boolean isWater(Material material) {
        return material == Material.WATER || material == Material.STATIONARY_WATER;
    }

    private void loadRegions() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        regionsConfig = YamlConfiguration.loadConfiguration(regionsFile);
        pools.clear();

        ConfigurationSection root = regionsConfig.getConfigurationSection("pools");
        if (root == null) return;

        for (String key : root.getKeys(false)) {
            String base = "pools." + key + ".";
            String world = regionsConfig.getString(base + "world", "");
            if (world.isEmpty()) continue;

            PoolRegion region = new PoolRegion(
                    key.toLowerCase(Locale.ENGLISH),
                    world,
                    regionsConfig.getInt(base + "min.x"),
                    regionsConfig.getInt(base + "min.y"),
                    regionsConfig.getInt(base + "min.z"),
                    regionsConfig.getInt(base + "max.x"),
                    regionsConfig.getInt(base + "max.y"),
                    regionsConfig.getInt(base + "max.z"));
            pools.put(region.name, region);
        }
    }

    private void saveRegions() {
        if (regionsConfig == null) {
            regionsConfig = new YamlConfiguration();
        }

        regionsConfig.set("pools", null);
        for (PoolRegion pool : pools.values()) {
            String base = "pools." + pool.name + ".";
            regionsConfig.set(base + "world", pool.worldName);
            regionsConfig.set(base + "min.x", pool.minX);
            regionsConfig.set(base + "min.y", pool.minY);
            regionsConfig.set(base + "min.z", pool.minZ);
            regionsConfig.set(base + "max.x", pool.maxX);
            regionsConfig.set(base + "max.y", pool.maxY);
            regionsConfig.set(base + "max.z", pool.maxZ);
        }

        try {
            regionsConfig.save(regionsFile);
        } catch (IOException exception) {
            plugin.getLogger().severe("[AFK Pool] Could not save afk-pools.yml: "
                    + exception.getMessage());
        }
    }

    private String normalizeName(String requestedName) {
        if (requestedName == null) return null;
        String name = requestedName.trim().toLowerCase(Locale.ENGLISH);
        return name.matches("[a-z0-9_-]{1,32}") ? name : null;
    }

    private String displayName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return meta.getDisplayName();
        }

        String[] words = item.getType().name().toLowerCase(Locale.ENGLISH).split("_");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (result.length() > 0) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }

    private static String color(String text) {
        return ChatUtil.color(text);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        progress.remove(event.getPlayer().getUniqueId());
    }

    private static final class Progress {
        private final String poolName;
        private int seconds;

        private Progress(String poolName) {
            this.poolName = poolName;
        }
    }

    /**
     * Reads Pool's action-bar state without making Pool a required dependency.
     * This lets Apex append its timer while leaving Pool's own status intact.
     */
    private static final class PoolActionBarBridge {

        private static PoolActionBar read(Player player) {
            Plugin pool = Bukkit.getPluginManager().getPlugin("Pool");
            if (pool == null || !pool.isEnabled()) return null;

            try {
                Object essentialsManager = invoke(pool, "getEssentialsManager");
                Object data = invoke(essentialsManager, "get",
                        new Class<?>[]{UUID.class}, player.getUniqueId());
                if (data == null) return null;

                if (booleanValue(invoke(data, "isFrozen"))) {
                    return new PoolActionBar("&4&lYOU ARE NOW FROZEN!", true);
                }

                if (!booleanValue(invoke(data, "isStaffMode"))) {
                    return new PoolActionBar("", false);
                }

                Object coreApi = invoke(pool, "getCoreAPI");
                Object profileManager = invoke(coreApi, "getProfileManager");
                Object profile = invoke(profileManager, "getProfile",
                        new Class<?>[]{UUID.class}, player.getUniqueId());
                if (profile == null) return new PoolActionBar("", false);

                Object chatChannel = invoke(profile, "getChatChannel");
                String displayName = String.valueOf(
                        invoke(chatChannel, "getDisplayName"));
                boolean vanished = booleanValue(invoke(data, "isVanish"));

                return new PoolActionBar(
                        "&fChat Mode: " + displayName
                                + " &7┃ &fStaff Mode: &a✔"
                                + " &7┃ &fVanish: "
                                + (vanished ? "&a✔" : "&c✘"),
                        false);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static Object invoke(Object target, String methodName)
                throws Exception {
            return target.getClass().getMethod(methodName).invoke(target);
        }

        private static Object invoke(
                Object target,
                String methodName,
                Class<?>[] parameterTypes,
                Object... arguments) throws Exception {
            return target.getClass().getMethod(methodName, parameterTypes)
                    .invoke(target, arguments);
        }

        private static boolean booleanValue(Object value) {
            return Boolean.TRUE.equals(value);
        }
    }

    private static final class PoolActionBar {
        private final String text;
        private final boolean exclusive;

        private PoolActionBar(String text, boolean exclusive) {
            this.text = text;
            this.exclusive = exclusive;
        }
    }

    private static final class PoolRegion {
        private final String name;
        private final String worldName;
        private final int minX;
        private final int minY;
        private final int minZ;
        private final int maxX;
        private final int maxY;
        private final int maxZ;

        private PoolRegion(
                String name,
                String worldName,
                int minX,
                int minY,
                int minZ,
                int maxX,
                int maxY,
                int maxZ) {
            this.name = name;
            this.worldName = worldName;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }

        private boolean contains(Location location) {
            World world = location.getWorld();
            if (world == null || !world.getName().equals(worldName)) return false;

            int x = location.getBlockX();
            int y = location.getBlockY();
            int z = location.getBlockZ();
            return x >= minX && x <= maxX
                    && y >= minY && y <= maxY
                    && z >= minZ && z <= maxZ;
        }
    }
}
