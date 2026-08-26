package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Pool-style death inventory refund storage and menus.
 */
public class RefundManager implements Listener {

    private static final long REFUND_LIFETIME = TimeUnit.DAYS.toMillis(2L);
    private static final long SAVE_DEBOUNCE_TICKS = 20L;
    private static final long SHUTDOWN_SAVE_TIMEOUT_SECONDS = 15L;
    private static final int REFUNDS_PER_PAGE = 18;
    private static final SimpleDateFormat DATE_FORMAT =
            new SimpleDateFormat("MM/dd/yyyy HH:mma");

    private final ApexCore plugin;
    private final File dataFile;
    private final Map<UUID, List<RefundSnapshot>> refunds = new HashMap<>();
    private final BukkitTask cleanupTask;
    private final ExecutorService saveExecutor;
    private BukkitTask pendingSaveTask;
    private boolean shuttingDown;

    public RefundManager(ApexCore plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data/refunds.yml");
        this.saveExecutor = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "ApexCore-Refund-IO");
            thread.setDaemon(true);
            return thread;
        });
        loadData();
        this.cleanupTask = Bukkit.getScheduler().runTaskTimer(
                plugin, this::cleanupExpired, 6000L, 6000L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        String reason = event.getDeathMessage();
        if (reason != null) {
            reason = ChatColor.stripColor(reason);
            int idx = reason.indexOf(player.getName());
            if (idx == 0) {
                reason = reason.substring(player.getName().length()).trim();
            }
        }
        refunds.computeIfAbsent(player.getUniqueId(), ignored -> new ArrayList<>())
                .add(new RefundSnapshot(player, reason));
        saveData();
    }

    public void openRefundMenu(Player staff, OfflinePlayer target) {
        openRefundMenu(staff, target.getUniqueId(), safeName(target), 0);
    }

    private void openRefundMenu(Player staff, UUID targetId,
                                String targetName, int requestedPage) {
        boolean removed = removeExpired(targetId);
        if (removed) saveData();

        List<RefundSnapshot> snapshots = new ArrayList<>(
                refunds.getOrDefault(targetId, Collections.emptyList()));
        snapshots.sort(Comparator.comparingLong(RefundSnapshot::getTimestamp)
                .reversed());

        int pages = Math.max(1,
                (snapshots.size() + REFUNDS_PER_PAGE - 1) / REFUNDS_PER_PAGE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        RefundMenuHolder holder = new RefundMenuHolder(
                targetId, targetName, page);
        Inventory inventory = Bukkit.createInventory(holder, 36,
                ChatUtil.color("&6Refund: &f" + targetName));

        ItemStack filler = new ItemBuilder(
                Material.STAINED_GLASS_PANE, 1, (short) 15)
                .setName("&7").build();
        for (int slot = 0; slot < 9; slot++) inventory.setItem(slot, filler);
        for (int slot = 27; slot < 36; slot++) inventory.setItem(slot, filler);

        if (page > 0) {
            inventory.setItem(0, new ItemBuilder(Material.ARROW)
                    .setName("&6&lPrevious Page")
                    .setLore("&8Apex Refunds", "",
                            "&7Click to view page &f" + page + "&7.")
                    .build());
        }
        if (page + 1 < pages) {
            inventory.setItem(8, new ItemBuilder(Material.ARROW)
                    .setName("&6&lNext Page")
                    .setLore("&8Apex Refunds", "",
                            "&7Click to view page &f" + (page + 2) + "&7.")
                    .build());
        }

        int from = page * REFUNDS_PER_PAGE;
        int to = Math.min(snapshots.size(), from + REFUNDS_PER_PAGE);
        for (int index = from; index < to; index++) {
            RefundSnapshot snapshot = snapshots.get(index);
            int slot = 9 + (index - from);
            holder.snapshotsBySlot.put(slot, snapshot);
            Location location = snapshot.getLocation();
            String world = location.getWorld() == null
                    ? "Unknown" : location.getWorld().getName();
            List<String> lore = new ArrayList<>();
            if (snapshot.getDeathReason() != null
                    && !snapshot.getDeathReason().isEmpty()) {
                lore.add("&7Death: &f" + snapshot.getDeathReason());
            }
            lore.add("&7Location: &f" + world + "&8, &f"
                    + location.getBlockX() + ", "
                    + location.getBlockY() + ", "
                    + location.getBlockZ());
            lore.add("&7Expires in: &e"
                    + formatDuration(snapshot.getExpireAt()
                    - System.currentTimeMillis()));
            lore.add("");
            if (snapshot.wasRefunded()) {
                lore.add("&7Last refunded by: &a"
                        + snapshot.getLastRefundedBy());
                lore.add("&7Refund count: &f"
                        + snapshot.getRefundCount());
            } else {
                lore.add("&7Status: &eReady to refund");
            }
            lore.add("");
            lore.add("&eLeft-click &7to refund the inventory.");
            lore.add("&eMiddle-click &7to teleport to the location.");
            lore.add("&eRight-click &7to inspect the items.");

            ItemBuilder entry = new ItemBuilder(Material.BOOK)
                    .setName((snapshot.wasRefunded()
                            ? "&a&lRefunded &8• &f"
                            : "&6&lRefund &8• &f")
                            + DATE_FORMAT.format(
                            new Date(snapshot.getTimestamp())))
                    .setLore(lore);
            if (snapshot.wasRefunded()) entry.addGlow();
            inventory.setItem(slot, entry.build());
        }

        if (snapshots.isEmpty()) {
            inventory.setItem(13, new ItemBuilder(Material.BARRIER)
                    .setName("&c&lNo Refunds Available")
                    .setLore("&8Apex Refunds", "",
                            "&7No unexpired death inventories",
                            "&7were found for this player.")
                    .build());
        }

        staff.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryHolder rawHolder = event.getInventory().getHolder();
        if (rawHolder instanceof RefundMenuHolder) {
            handleRefundMenuClick(event, (RefundMenuHolder) rawHolder);
            return;
        }
        if (rawHolder instanceof RefundInspectHolder) {
            handleInspectClick(event, (RefundInspectHolder) rawHolder);
        }
    }

    private void handleRefundMenuClick(InventoryClickEvent event,
                                       RefundMenuHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();

        if (slot == 0 && holder.page > 0) {
            openRefundMenu(staff, holder.targetId,
                    holder.targetName, holder.page - 1);
            return;
        }
        if (slot == 8) {
            int size = refunds.getOrDefault(holder.targetId,
                    Collections.emptyList()).size();
            if ((holder.page + 1) * REFUNDS_PER_PAGE < size) {
                openRefundMenu(staff, holder.targetId,
                        holder.targetName, holder.page + 1);
            }
            return;
        }

        RefundSnapshot snapshot = holder.snapshotsBySlot.get(slot);
        if (snapshot == null || snapshot.isExpired()) return;

        if (event.getClick() == ClickType.LEFT) {
            restore(staff, holder, snapshot);
        } else if (event.getClick() == ClickType.MIDDLE) {
            Location location = snapshot.getLocation();
            if (location.getWorld() == null) {
                staff.sendMessage(ChatUtil.color(
                        "&8[&6Refund&8] &cThe refund location's world is not loaded."));
                return;
            }
            staff.teleport(location);
            staff.closeInventory();
        } else if (event.getClick() == ClickType.RIGHT) {
            openInspectMenu(staff, holder.targetId,
                    holder.targetName, snapshot);
        }
    }

    private void restore(Player staff, RefundMenuHolder holder,
                         RefundSnapshot snapshot) {
        Player target = Bukkit.getPlayer(holder.targetId);
        if (target == null) {
            staff.sendMessage(ChatUtil.color("&8[&6Refund&8] &f"
                    + holder.targetName + " &cmust be online."));
            return;
        }
        if (plugin.getStaffManager().isInStaffMode(target)) {
            staff.sendMessage(ChatUtil.color("&8[&6Refund&8] &f"
                    + target.getName() + " &cis currently in staff mode."));
            return;
        }
        if (!isInventoryClear(target)) {
            staff.sendMessage(ChatUtil.color("&8[&6Refund&8] &cCannot refund &f"
                    + target.getName() + "&c. Their inventory, hotbar, and armor"
                    + " must be empty."));
            return;
        }

        List<RefundSnapshot> targetRefunds = refunds.get(holder.targetId);
        if (targetRefunds == null || !targetRefunds.contains(snapshot)) return;

        target.getInventory().setArmorContents(snapshot.getArmor());
        target.getInventory().setContents(snapshot.getContents());
        target.updateInventory();
        snapshot.markRefunded(staff.getName());
        saveData();

        staff.sendMessage(ChatUtil.color("&8[&6Refund&8] &aRestored &f"
                + target.getName() + "&a's inventory."));
        target.sendMessage(ChatUtil.color("&8[&6Refund&8] &aYour inventory"
                + " was restored by &f" + staff.getName() + "&a."));
        openRefundMenu(staff, holder.targetId,
                holder.targetName, holder.page);
    }

    private boolean isInventoryClear(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) return false;
        }
        for (ItemStack item : player.getInventory().getArmorContents()) {
            if (item != null && item.getType() != Material.AIR) return false;
        }
        return true;
    }

    private void openInspectMenu(Player staff, UUID targetId,
                                 String targetName,
                                 RefundSnapshot snapshot) {
        RefundInspectHolder holder = new RefundInspectHolder(
                targetId, targetName);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                ChatUtil.color("&8APEX &6Refund Preview"));
        ItemStack blackPane = new ItemBuilder(
                Material.STAINED_GLASS_PANE, 1, (short) 15)
                .setName("&7").build();
        for (int slot = 0; slot < 9; slot++) inventory.setItem(slot, blackPane);
        for (int slot = 45; slot < 54; slot++) inventory.setItem(slot, blackPane);

        ItemStack[] armor = snapshot.getArmor();
        for (int slot = 0; slot < 4; slot++) {
            ItemStack piece = armor[slot];
            inventory.setItem(slot, piece != null
                    && piece.getType() != Material.AIR
                    ? piece.clone()
                    : new ItemStack(Material.STAINED_GLASS_PANE,
                    1, (short) 14));
        }

        ItemStack[] contents = snapshot.getContents();
        for (int slot = 0; slot < contents.length && slot < 36; slot++) {
            ItemStack item = contents[slot];
            inventory.setItem(slot + 9,
                    item == null ? null : item.clone());
        }
        inventory.setItem(49, new ItemBuilder(Material.REDSTONE)
                .setName("&c&lBack")
                .setLore("&8Apex Refunds", "",
                        "&7Click to return to the refund history.")
                .build());
        staff.openInventory(inventory);
    }

    private void handleInspectClick(InventoryClickEvent event,
                                    RefundInspectHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getRawSlot() != 49) return;
        holder.closedByMenu = true;
        openRefundMenu((Player) event.getWhoClicked(), holder.targetId,
                holder.targetName, 0);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        InventoryHolder rawHolder = event.getInventory().getHolder();
        if (!(rawHolder instanceof RefundInspectHolder)) return;
        RefundInspectHolder holder = (RefundInspectHolder) rawHolder;
        if (holder.closedByMenu || !plugin.isEnabled()) return;
        Player player = (Player) event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                openRefundMenu(player, holder.targetId,
                        holder.targetName, 0);
            }
        }, 1L);
    }

    public void shutdown() {
        if (cleanupTask != null) cleanupTask.cancel();
        shuttingDown = true;
        if (pendingSaveTask != null) {
            pendingSaveTask.cancel();
            pendingSaveTask = null;
        }
        cleanupExpired();

        PersistenceState finalState = capturePersistenceState();
        Future<?> finalSave;
        try {
            finalSave = saveExecutor.submit(
                    () -> writePersistenceState(finalState));
        } catch (RejectedExecutionException ex) {
            plugin.getLogger().severe(
                    "Could not queue the final refund data save: "
                            + ex.getMessage());
            return;
        }

        saveExecutor.shutdown();
        try {
            finalSave.get(SHUTDOWN_SAVE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            plugin.getLogger().warning(
                    "Interrupted while waiting for refund data to save.");
        } catch (ExecutionException ex) {
            plugin.getLogger().severe(
                    "Could not complete the final refund data save: "
                            + ex.getCause());
        } catch (TimeoutException ex) {
            plugin.getLogger().warning(
                    "Timed out waiting for refund data to save.");
        }
    }

    private void cleanupExpired() {
        boolean changed = false;
        Iterator<Map.Entry<UUID, List<RefundSnapshot>>> iterator =
                refunds.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, List<RefundSnapshot>> entry = iterator.next();
            if (entry.getValue().removeIf(RefundSnapshot::isExpired)) {
                changed = true;
            }
            if (entry.getValue().isEmpty()) iterator.remove();
        }
        if (changed) saveData();
    }

    private boolean removeExpired(UUID targetId) {
        List<RefundSnapshot> snapshots = refunds.get(targetId);
        if (snapshots == null) return false;
        boolean changed = snapshots.removeIf(RefundSnapshot::isExpired);
        if (snapshots.isEmpty()) refunds.remove(targetId);
        return changed;
    }

    private void loadData() {
        if (!dataFile.exists()) return;
        YamlConfiguration config =
                YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection players =
                config.getConfigurationSection("players");
        if (players == null) return;

        for (String uuidText : players.getKeys(false)) {
            try {
                UUID playerId = UUID.fromString(uuidText);
                ConfigurationSection entries = players
                        .getConfigurationSection(uuidText);
                if (entries == null) continue;
                List<RefundSnapshot> loaded = new ArrayList<>();
                for (String key : entries.getKeys(false)) {
                    String path = "players." + uuidText + "." + key;
                    long timestamp = config.getLong(path + ".timestamp");
                    long expireAt = config.getLong(path + ".expire-at");
                    Location location = readLocation(config,
                            path + ".location");
                    if (location == null || expireAt <= 0L) continue;

                    String contentsBase64 = config.getString(
                            path + ".contents-base64");
                    ItemStack[] contents = decodeItems(
                            contentsBase64, 36);
                    if (contents == null) {
                        contents = readItems(config,
                                path + ".contents", 36);
                        contentsBase64 = null;
                    }

                    String armorBase64 = config.getString(
                            path + ".armor-base64");
                    ItemStack[] armor = decodeItems(armorBase64, 4);
                    if (armor == null) {
                        armor = readItems(config,
                                path + ".armor", 4);
                        armorBase64 = null;
                    }

                    RefundSnapshot snapshot = new RefundSnapshot(
                            location, contents, armor,
                            timestamp, expireAt,
                            config.getString(path + ".death-reason"),
                            config.getString(path + ".last-refunded-by"),
                            config.getInt(path + ".refund-count"),
                            contentsBase64, armorBase64);
                    if (!snapshot.isExpired()) loaded.add(snapshot);
                }
                if (!loaded.isEmpty()) refunds.put(playerId, loaded);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning(
                        "Skipped invalid refund owner UUID: " + uuidText);
            }
        }
    }

    private ItemStack[] decodeItems(String encoded, int expectedSize) {
        if (encoded == null || encoded.trim().isEmpty()) return null;
        ItemStack[] decoded =
                BukkitSerialization.itemStackArrayFromBase64(encoded);
        if (decoded.length != expectedSize) {
            plugin.getLogger().warning(
                    "Skipped invalid encoded refund inventory (expected "
                            + expectedSize + " slots, found "
                            + decoded.length + ").");
            return null;
        }
        return decoded;
    }

    public void saveData() {
        if (shuttingDown) return;
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, this::saveData);
            return;
        }
        if (pendingSaveTask != null) return;

        pendingSaveTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingSaveTask = null;
            submitSave(capturePersistenceState());
        }, SAVE_DEBOUNCE_TICKS);
    }

    private void submitSave(PersistenceState state) {
        try {
            saveExecutor.execute(() -> writePersistenceState(state));
        } catch (RejectedExecutionException ex) {
            if (!shuttingDown) {
                plugin.getLogger().severe(
                        "Could not queue refund data save: "
                                + ex.getMessage());
            }
        }
    }

    private PersistenceState capturePersistenceState() {
        long now = System.currentTimeMillis();
        Map<String, List<PersistedRefundSnapshot>> players =
                new LinkedHashMap<>();
        for (Map.Entry<UUID, List<RefundSnapshot>> entry
                : refunds.entrySet()) {
            List<PersistedRefundSnapshot> snapshots = new ArrayList<>();
            for (RefundSnapshot snapshot : entry.getValue()) {
                if (snapshot.getExpireAt() <= now) continue;
                snapshots.add(new PersistedRefundSnapshot(snapshot));
            }
            if (!snapshots.isEmpty()) {
                players.put(entry.getKey().toString(), snapshots);
            }
        }
        return new PersistenceState(players);
    }

    private void writePersistenceState(PersistenceState state) {
        File parent = dataFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            plugin.getLogger().warning(
                    "Could not create refund data directory.");
            return;
        }

        YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<String, List<PersistedRefundSnapshot>> entry
                : state.players.entrySet()) {
            int index = 0;
            for (PersistedRefundSnapshot snapshot : entry.getValue()) {
                String path = "players." + entry.getKey() + "." + index++;
                config.set(path + ".timestamp", snapshot.timestamp);
                config.set(path + ".expire-at", snapshot.expireAt);
                config.set(path + ".location.world", snapshot.worldName);
                config.set(path + ".location.x", snapshot.x);
                config.set(path + ".location.y", snapshot.y);
                config.set(path + ".location.z", snapshot.z);
                config.set(path + ".location.yaw", snapshot.yaw);
                config.set(path + ".location.pitch", snapshot.pitch);
                config.set(path + ".contents-base64",
                        snapshot.contentsBase64);
                config.set(path + ".armor-base64",
                        snapshot.armorBase64);
                config.set(path + ".death-reason",
                        snapshot.deathReason);
                config.set(path + ".last-refunded-by",
                        snapshot.lastRefundedBy);
                config.set(path + ".refund-count",
                        snapshot.refundCount);
            }
        }

        java.nio.file.Path target = dataFile.toPath();
        java.nio.file.Path temporary = target.resolveSibling(
                dataFile.getName() + ".tmp");
        try {
            Files.write(temporary,
                    config.saveToString().getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(temporary, target,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, target,
                        StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            plugin.getLogger().severe(
                    "Could not save refund data: " + ex.getMessage());
        }
    }

    private Location readLocation(YamlConfiguration config, String path) {
        String worldName = config.getString(path + ".world");
        World world = worldName == null ? null : Bukkit.getWorld(worldName);
        return new Location(world,
                config.getDouble(path + ".x"),
                config.getDouble(path + ".y"),
                config.getDouble(path + ".z"),
                (float) config.getDouble(path + ".yaw"),
                (float) config.getDouble(path + ".pitch"));
    }

    private ItemStack[] readItems(YamlConfiguration config, String path,
                                  int expectedSize) {
        List<?> list = config.getList(path);
        ItemStack[] result = new ItemStack[expectedSize];
        if (list == null) return result;
        for (int index = 0;
             index < list.size() && index < expectedSize; index++) {
            Object value = list.get(index);
            if (value instanceof ItemStack) {
                result[index] = ((ItemStack) value).clone();
            }
        }
        return result;
    }

    private String safeName(OfflinePlayer target) {
        String name = target.getName();
        return name == null ? target.getUniqueId().toString() : name;
    }

    private String formatDuration(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        long days = seconds / 86400L;
        long hours = (seconds % 86400L) / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        if (days > 0L) return days + "d " + hours + "h";
        if (hours > 0L) return hours + "h " + minutes + "m";
        return Math.max(1L, minutes) + "m";
    }

    private static ItemStack[] cloneItems(ItemStack[] source,
                                          int expectedSize) {
        ItemStack[] result = new ItemStack[expectedSize];
        if (source == null) return result;
        for (int index = 0;
             index < source.length && index < expectedSize; index++) {
            result[index] = source[index] == null
                    ? null : source[index].clone();
        }
        return result;
    }

    private static class PersistenceState {
        private final Map<String, List<PersistedRefundSnapshot>> players;

        private PersistenceState(
                Map<String, List<PersistedRefundSnapshot>> players) {
            Map<String, List<PersistedRefundSnapshot>> immutable =
                    new LinkedHashMap<>();
            for (Map.Entry<String, List<PersistedRefundSnapshot>> entry
                    : players.entrySet()) {
                immutable.put(entry.getKey(),
                        Collections.unmodifiableList(
                                new ArrayList<>(entry.getValue())));
            }
            this.players = Collections.unmodifiableMap(immutable);
        }
    }

    private static class PersistedRefundSnapshot {
        private final String worldName;
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;
        private final long timestamp;
        private final long expireAt;
        private final String contentsBase64;
        private final String armorBase64;
        private final String deathReason;
        private final String lastRefundedBy;
        private final int refundCount;

        private PersistedRefundSnapshot(RefundSnapshot snapshot) {
            Location location = snapshot.location;
            this.worldName = location.getWorld() == null
                    ? null : location.getWorld().getName();
            this.x = location.getX();
            this.y = location.getY();
            this.z = location.getZ();
            this.yaw = location.getYaw();
            this.pitch = location.getPitch();
            this.timestamp = snapshot.timestamp;
            this.expireAt = snapshot.expireAt;
            this.contentsBase64 = snapshot.contentsBase64;
            this.armorBase64 = snapshot.armorBase64;
            this.deathReason = snapshot.deathReason;
            this.lastRefundedBy = snapshot.lastRefundedBy;
            this.refundCount = snapshot.refundCount;
        }
    }

    private static class RefundSnapshot {
        private final Location location;
        private final ItemStack[] contents;
        private final ItemStack[] armor;
        private final String contentsBase64;
        private final String armorBase64;
        private final long timestamp;
        private final long expireAt;
        private final String deathReason;
        private String lastRefundedBy;
        private int refundCount;

        private RefundSnapshot(Player player, String deathReason) {
            this(player.getLocation().clone(),
                    player.getInventory().getContents(),
                    player.getInventory().getArmorContents(),
                    System.currentTimeMillis(),
                    System.currentTimeMillis() + REFUND_LIFETIME,
                    deathReason, null, 0);
        }

        private RefundSnapshot(Location location, ItemStack[] contents,
                               ItemStack[] armor, long timestamp,
                               long expireAt, String deathReason,
                               String lastRefundedBy, int refundCount) {
            this(location, contents, armor, timestamp, expireAt,
                    deathReason, lastRefundedBy, refundCount, null, null);
        }

        private RefundSnapshot(Location location, ItemStack[] contents,
                               ItemStack[] armor, long timestamp,
                               long expireAt, String deathReason,
                               String lastRefundedBy, int refundCount,
                               String contentsBase64,
                               String armorBase64) {
            this.location = location.clone();
            this.contents = cloneItems(contents, 36);
            this.armor = cloneItems(armor, 4);
            this.contentsBase64 = contentsBase64 == null
                    ? BukkitSerialization.toBase64(this.contents)
                    : contentsBase64;
            this.armorBase64 = armorBase64 == null
                    ? BukkitSerialization.toBase64(this.armor)
                    : armorBase64;
            this.timestamp = timestamp;
            this.expireAt = expireAt;
            this.deathReason = deathReason;
            this.lastRefundedBy = lastRefundedBy == null
                    || lastRefundedBy.trim().isEmpty()
                    ? null : lastRefundedBy;
            this.refundCount = this.lastRefundedBy == null
                    ? 0 : Math.max(1, refundCount);
        }

        private Location getLocation() {
            return location.clone();
        }

        private ItemStack[] getContents() {
            return cloneItems(contents, 36);
        }

        private ItemStack[] getArmor() {
            return cloneItems(armor, 4);
        }

        private long getTimestamp() {
            return timestamp;
        }

        private long getExpireAt() {
            return expireAt;
        }

        private String getDeathReason() {
            return deathReason;
        }

        private boolean wasRefunded() {
            return lastRefundedBy != null;
        }

        private String getLastRefundedBy() {
            return lastRefundedBy;
        }

        private int getRefundCount() {
            return refundCount;
        }

        private void markRefunded(String staffName) {
            this.lastRefundedBy = staffName;
            this.refundCount++;
        }

        private boolean isExpired() {
            return System.currentTimeMillis() > expireAt;
        }
    }

    private static class RefundMenuHolder implements InventoryHolder {
        private final UUID targetId;
        private final String targetName;
        private final int page;
        private final Map<Integer, RefundSnapshot> snapshotsBySlot =
                new HashMap<>();

        private RefundMenuHolder(UUID targetId, String targetName,
                                 int page) {
            this.targetId = targetId;
            this.targetName = targetName;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private static class RefundInspectHolder implements InventoryHolder {
        private final UUID targetId;
        private final String targetName;
        private boolean closedByMenu;

        private RefundInspectHolder(UUID targetId, String targetName) {
            this.targetId = targetId;
            this.targetName = targetName;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
