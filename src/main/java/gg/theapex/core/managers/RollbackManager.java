package gg.theapex.core.managers;

import com.google.gson.Gson;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.ReplaceOptions;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.InventoryBackup;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.StackableItemUtil;
import org.bukkit.Material;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class RollbackManager {

    public static final String TYPE_DEATH = "DEATH";
    public static final String TYPE_PLAYER_SNAPSHOT = "PLAYER_SNAPSHOT";
    public static final String TYPE_SERVER_SNAPSHOT = "SERVER_SNAPSHOT";
    public static final int MAX_ROLLBACK_HOURS = 12;
    public static final int MAX_SERVER_ROLLBACK_HOURS = 24;

    private final ApexCore plugin;
    private final Gson gson;
    private final SimpleDateFormat logDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    private boolean globalAutoRollback;
    private boolean globalPreventDrops;

    public RollbackManager(ApexCore plugin) {
        this.plugin = plugin;
        this.gson = new Gson();
        this.globalAutoRollback = plugin.getConfig().getBoolean("rollback.auto-rollback", false);
        this.globalPreventDrops = plugin.getConfig().getBoolean("rollback.prevent-drops", false);
        startHourlySnapshots();
    }

    private MongoCollection<Document> backups() {
        return plugin.getMongoManager().getInventoryCollection();
    }

    private MongoCollection<Document> players() {
        return plugin.getMongoManager().getPlayerCollection();
    }

    private void startHourlySnapshots() {
        boolean enabled = plugin.getConfig().getBoolean("rollback.hourly-snapshots-enabled", true);
        if (!enabled) return;
        long delay = Math.max(20L, plugin.getConfig().getLong("rollback.hourly-snapshot-start-delay-ticks", 20L * 60L * 5L));
        long period = 20L * 60L * 60L;
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            try {
                createServerSnapshot("AUTO_HOURLY", "CONSOLE");
                pruneOldSnapshots();
            } catch (Exception ex) {
                plugin.getLogger().warning("[Rollback] Hourly snapshot failed: " + ex.getMessage());
            }
        }, delay, period);
    }

    public void createDeathBackup(Player player, String reason, boolean dropped) {
        createDeathBackup(player, reason, dropped, null, null, false, 0);
    }

    public void createDeathBackup(Player player, String reason, boolean dropped,
                                  String killerName, UUID killerUuid,
                                  boolean gapOnCooldown, double gapCooldownRemaining) {
        createDeathBackup(player, reason, dropped, killerName, killerUuid, gapOnCooldown, gapCooldownRemaining,
                player.getInventory().getContents(), player.getInventory().getArmorContents(), true);
    }

    public void createDeathBackup(Player player, String reason, boolean dropped,
                                  String killerName, UUID killerUuid,
                                  boolean gapOnCooldown, double gapCooldownRemaining,
                                  ItemStack[] contents, ItemStack[] armor, boolean allowAutoRollback) {
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        String invBase64 = BukkitSerialization.toBase64(contents);
        String armorBase64 = BukkitSerialization.toBase64(armor);
        long now = System.currentTimeMillis();
        String id = shortId();

        Document doc = buildSnapshotDocument(id, uuid, name, TYPE_DEATH, reason, now, invBase64, armorBase64, null, dropped, null, null)
                .append("deathMetaRecorded", true)
                .append("killerName", killerName)
                .append("killerUuid", killerUuid != null ? killerUuid.toString() : null)
                .append("gapOnCooldown", gapOnCooldown)
                .append("gapCooldownRemaining", gapCooldownRemaining);

        String killerLog = killerName != null ? killerName : "none";
        String gapLog = gapOnCooldown ? "yes(" + String.format("%.1f", gapCooldownRemaining) + "s)" : "no";

        CompletableFuture.runAsync(() -> {
            backups().insertOne(doc);
            trimPlayerBackups(uuid, plugin.getConfig().getInt("rollback.max-player-backups", 150));
            logAction("SYSTEM", "created death backup " + id + " for " + name + " reason=" + reason
                    + " dropped=" + dropped + " killer=" + killerLog + " gapCooldown=" + gapLog, false);
        });

        if (globalAutoRollback && allowAutoRollback) {
            restoreBackup(player, invBase64, armorBase64, ChatColor.GREEN + "Your inventory has been automatically restored.");
        }
    }

    public CompletableFuture<String> createPlayerSnapshot(OfflinePlayer target, String reason, String staffName) {
        return CompletableFuture.supplyAsync(() -> {
            Document doc = buildCurrentSnapshot(target, TYPE_PLAYER_SNAPSHOT, reason, staffName, null);
            backups().insertOne(doc);
            logAction(staffName, "created player snapshot " + doc.getString("_id") + " for " + targetName(target) + " reason=" + reason);
            return doc.getString("_id");
        });
    }

    public CompletableFuture<Integer> createServerSnapshot(String reason, String staffName) {
        return CompletableFuture.supplyAsync(() -> {
            String batchId = "srv-" + System.currentTimeMillis() + "-" + shortId();
            int count = 0;
            Set<String> onlineDone = new HashSet<>();

            for (Player online : Bukkit.getOnlinePlayers()) {
                Document snap = buildCurrentSnapshot(online, TYPE_SERVER_SNAPSHOT, reason, staffName, batchId);
                backups().insertOne(snap);
                onlineDone.add(online.getUniqueId().toString());
                count++;
            }

            for (Document profile : players().find()) {
                String id = profile.getString("_id");
                if (id == null || onlineDone.contains(id)) continue;
                try {
                    UUID uuid = UUID.fromString(id);
                    String name = profile.getString("name");
                    OfflinePlayer off = Bukkit.getOfflinePlayer(uuid);
                    Document snap = buildSnapshotFromProfile(off, name, TYPE_SERVER_SNAPSHOT, reason, staffName, batchId, profile);
                    backups().insertOne(snap);
                    count++;
                } catch (IllegalArgumentException ignored) {}
            }

            boolean notifyStaff = staffName != null && !"CONSOLE".equalsIgnoreCase(staffName)
                    && !"AUTO_HOURLY".equals(reason) && !reason.startsWith("PRE_");
            logAction(staffName, "created server snapshot " + batchId + " profiles=" + count + " reason=" + reason, notifyStaff);
            return count;
        });
    }

    private Document buildCurrentSnapshot(OfflinePlayer target, String type, String reason, String staffName, String batchId) {
        Player online = target.getPlayer();
        UUID uuid = target.getUniqueId();
        String name = targetName(target);
        Document profile = players().find(Filters.eq("_id", uuid.toString())).first();
        if (profile == null) {
            profile = new Document("_id", uuid.toString()).append("name", name);
        } else {
            profile = new Document(profile);
        }

        String inv;
        String armor;
        String ender;
        if (online != null && online.isOnline()) {
            inv = BukkitSerialization.toBase64(online.getInventory().getContents());
            armor = BukkitSerialization.toBase64(online.getInventory().getArmorContents());
            ender = BukkitSerialization.toBase64(online.getEnderChest().getContents());
            profile.put("inventoryDataPvp", inv);
            profile.put("armorDataPvp", armor);
            profile.put("enderChestData", ender);
            profile.put("name", online.getName());
        } else {
            inv = firstString(profile, "inventoryDataPvp", "inventory");
            armor = firstString(profile, "armorDataPvp", "armorData");
            ender = profile.getString("enderChestData");
        }

        return buildSnapshotDocument(shortId(), uuid, name, type, reason, System.currentTimeMillis(), inv, armor, ender, false, profile, batchId)
                .append("staff", staffName)
                .append("balance", getBalance(target))
                .append("rankPrimary", getPrimaryGroup(target))
                .append("rankGroups", getGroups(target));
    }

    private Document buildSnapshotFromProfile(OfflinePlayer target, String fallbackName, String type, String reason, String staffName, String batchId, Document profile) {
        UUID uuid = target.getUniqueId();
        String name = (fallbackName == null || fallbackName.trim().isEmpty()) ? targetName(target) : fallbackName;
        Document copy = new Document(profile);
        return buildSnapshotDocument(shortId(), uuid, name, type, reason, System.currentTimeMillis(),
                firstString(copy, "inventoryDataPvp", "inventory"),
                firstString(copy, "armorDataPvp", "armorData"),
                copy.getString("enderChestData"), false, copy, batchId)
                .append("staff", staffName)
                .append("balance", getBalance(target))
                .append("rankPrimary", getPrimaryGroup(target))
                .append("rankGroups", getGroups(target));
    }

    private Document buildSnapshotDocument(String id, UUID uuid, String name, String type, String reason, long now,
                                           String invBase64, String armorBase64, String enderBase64, boolean dropped,
                                           Document profile, String batchId) {
        Document doc = new Document("_id", id)
                .append("owner", uuid.toString())
                .append("ownerUuid", uuid.toString())
                .append("ownerName", name)
                .append("snapshotType", type)
                .append("timestamp", now)
                .append("deathReason", reason == null ? type : reason)
                .append("reason", reason == null ? type : reason)
                .append("inventoryData", invBase64)
                .append("armorData", armorBase64)
                .append("enderChestData", enderBase64)
                .append("itemsDropped", dropped);
        if (profile != null) doc.append("playerDocument", profile);
        if (batchId != null) doc.append("serverBatchId", batchId);
        return doc;
    }

    private String firstString(Document doc, String first, String second) {
        String v = doc.getString(first);
        if (v == null || v.isEmpty()) v = doc.getString(second);
        return v;
    }

    /** Counts rollback snapshots owned by a player. */
    public long countBackupsForPlayer(UUID uuid) {
        if (uuid == null || backups() == null) return 0;
        return backups().countDocuments(Filters.eq("owner", uuid.toString()));
    }

    /** Deletes all rollback snapshots for a player. Returns deleted count. */
    public long deleteAllBackupsForPlayer(UUID uuid) {
        if (uuid == null || backups() == null) return 0;
        return backups().deleteMany(Filters.eq("owner", uuid.toString())).getDeletedCount();
    }

    private void trimPlayerBackups(UUID uuid, int max) {
        long count = backups().countDocuments(Filters.eq("owner", uuid.toString()));
        while (count > max) {
            Document oldest = backups().find(Filters.eq("owner", uuid.toString())).sort(Sorts.ascending("timestamp")).first();
            if (oldest == null) break;
            backups().deleteOne(Filters.eq("_id", oldest.getString("_id")));
            count--;
        }
    }

    private void pruneOldSnapshots() {
        int hours = plugin.getConfig().getInt("rollback.keep-snapshots-hours", 72);
        long before = System.currentTimeMillis() - Math.max(24, hours) * 60L * 60L * 1000L;
        backups().deleteMany(Filters.and(
                Filters.in("snapshotType", TYPE_PLAYER_SNAPSHOT, TYPE_SERVER_SNAPSHOT),
                Filters.lt("timestamp", before)
        ));
    }

    private void restoreBackup(Player player, String invData, String armorData, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (invData != null) player.getInventory().setContents(BukkitSerialization.itemStackArrayFromBase64(invData));
            if (armorData != null) player.getInventory().setArmorContents(BukkitSerialization.itemStackArrayFromBase64(armorData));
            player.updateInventory();
            if (message != null && !message.isEmpty()) player.sendMessage(message);
        });
    }

    public void restoreBackup(Player staff, Player target, String backupId) {
        restoreBackupAdvanced(staff, target, backupId, false, false, false, true);
    }

    public void giveBackupItemsToStaff(Player staff, OfflinePlayer target, String backupId) {
        CompletableFuture.runAsync(() -> {
            Document doc = backups().find(Filters.eq("_id", backupId)).first();
            if (doc == null) {
                syncMsg(staff, ChatColor.RED + "Backup data not found.");
                return;
            }
            if (!target.getUniqueId().toString().equals(doc.getString("owner"))) {
                syncMsg(staff, ChatColor.RED + "That backup does not belong to " + targetName(target) + ".");
                return;
            }

            ItemStack[] contents = BukkitSerialization.itemStackArrayFromBase64(doc.getString("inventoryData"));
            ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(doc.getString("armorData"));

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!staff.isOnline()) return;

                int given = 0;
                if (contents != null) {
                    for (ItemStack item : contents) {
                        if (item != null && item.getType() != Material.AIR) {
                            StackableItemUtil.giveToPlayer(staff, item.clone());
                            given++;
                        }
                    }
                }
                if (armor != null) {
                    for (ItemStack item : armor) {
                        if (item != null && item.getType() != Material.AIR) {
                            StackableItemUtil.giveToPlayer(staff, item.clone());
                            given++;
                        }
                    }
                }

                if (given == 0) {
                    staff.sendMessage(ChatColor.RED + "That backup has no items to give.");
                    staff.playSound(staff.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                    return;
                }

                String name = targetName(target);
                logAction(staff.getName(), "claimed backup " + backupId + " items from " + name + " to self");
                staff.sendMessage(ChatColor.GREEN + "Received " + given + " item stack(s) from backup #" + backupId + " (" + name + ").");
                staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            });
        });
    }

    public void restoreBackupAdvanced(CommandSender staff, OfflinePlayer target, String backupId,
                                      boolean restoreProfile, boolean restoreBalance, boolean restoreRanks, boolean createSafetyBackup) {
        CompletableFuture.runAsync(() -> {
            Document doc = backups().find(Filters.eq("_id", backupId)).first();
            if (doc == null) {
                syncMsg(staff, ChatColor.RED + "Backup data not found.");
                return;
            }
            if (!target.getUniqueId().toString().equals(doc.getString("owner"))) {
                syncMsg(staff, ChatColor.RED + "That backup does not belong to " + targetName(target) + ".");
                return;
            }
            if (createSafetyBackup) {
                backups().insertOne(buildCurrentSnapshot(target, TYPE_PLAYER_SNAPSHOT, "PRE_RESTORE_SAFETY", staff.getName(), null));
            }
            boolean isDeath = TYPE_DEATH.equals(doc.getString("snapshotType"));
            if (isDeath) {
                applyInventoryArmorOnly(target, doc);
                logAction(staff.getName(), "restored " + targetName(target) + " inventory+armor from death backup " + backupId);
                syncMsg(staff, ChatColor.GREEN + "Restored " + targetName(target) + "'s inventory and armor from backup #" + backupId + ".");
            } else {
                applySnapshot(target, doc, restoreProfile, restoreBalance, restoreRanks);
                logAction(staff.getName(), "restored " + targetName(target) + " from backup " + backupId + " profile=" + restoreProfile + " balance=" + restoreBalance + " ranks=" + restoreRanks);
                syncMsg(staff, ChatColor.GREEN + "Restored " + targetName(target) + " from backup #" + backupId + ".");
            }
            if (staff instanceof Player) {
                Player p = (Player) staff;
                Bukkit.getScheduler().runTask(plugin, () -> p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f));
            }
        });
    }

    public CompletableFuture<Document> restorePlayerToHours(CommandSender staff, OfflinePlayer target, int hours) {
        return CompletableFuture.supplyAsync(() -> {
            int safeHours = clampHours(hours);
            long cutoff = System.currentTimeMillis() - safeHours * 60L * 60L * 1000L;
            Document snap = findLatestSnapshotBefore(target.getUniqueId(), cutoff);
            if (snap == null) return null;
            backups().insertOne(buildCurrentSnapshot(target, TYPE_PLAYER_SNAPSHOT, "PRE_TIME_ROLLBACK_SAFETY", staff.getName(), null));
            applySnapshot(target, snap, true, true, true);
            logAction(staff.getName(), "rolled back player " + targetName(target) + " to " + safeHours + "h ago using snapshot " + snap.getString("_id"));
            return snap;
        });
    }

    public CompletableFuture<Integer> rollbackServerToHours(CommandSender staff, int hours) {
        return CompletableFuture.supplyAsync(() -> {
            int safeHours = clampServerHours(hours);
            long cutoff = System.currentTimeMillis() - safeHours * 60L * 60L * 1000L;
            String safetyBatch = "pre-server-rollback-" + System.currentTimeMillis();
            createServerSnapshot("PRE_SERVER_ROLLBACK_SAFETY", staff.getName()).join();

            Set<String> restored = new HashSet<>();
            int count = 0;
            for (Document snap : backups().find(Filters.and(
                    Filters.in("snapshotType", TYPE_SERVER_SNAPSHOT, TYPE_PLAYER_SNAPSHOT),
                    Filters.lte("timestamp", cutoff)
            )).sort(Sorts.descending("timestamp"))) {
                String owner = snap.getString("owner");
                if (owner == null || restored.contains(owner)) continue;
                try {
                    UUID uuid = UUID.fromString(owner);
                    OfflinePlayer target = Bukkit.getOfflinePlayer(uuid);
                    applySnapshot(target, snap, true, true, true);
                    restored.add(owner);
                    count++;
                } catch (IllegalArgumentException ignored) {}
            }
            logAction(staff.getName(), "SERVER rollback to " + safeHours + "h ago restoredProfiles=" + count + " safetyBatch=" + safetyBatch);
            return count;
        });
    }

    private Document findLatestSnapshotBefore(UUID uuid, long cutoff) {
        return backups().find(Filters.and(
                Filters.eq("owner", uuid.toString()),
                Filters.lte("timestamp", cutoff),
                Filters.in("snapshotType", TYPE_PLAYER_SNAPSHOT, TYPE_SERVER_SNAPSHOT, TYPE_DEATH)
        )).sort(Sorts.descending("timestamp")).first();
    }

    private void applyInventoryArmorOnly(OfflinePlayer target, Document snap) {
        Player online = target.getPlayer();
        if (online == null || !online.isOnline()) return;
        restoreBackup(online, snap.getString("inventoryData"), snap.getString("armorData"),
                ChatColor.YELLOW + "Your inventory and armor were restored by staff rollback.");
    }

    @SuppressWarnings("unchecked")
    private void applySnapshot(OfflinePlayer target, Document snap, boolean restoreProfile, boolean restoreBalance, boolean restoreRanks) {
        UUID uuid = target.getUniqueId();
        Document profile = (Document) snap.get("playerDocument");
        if (restoreProfile && profile != null) {
            Document copy = new Document(profile);
            copy.put("_id", uuid.toString());
            if (copy.getString("name") == null) copy.put("name", targetName(target));
            players().replaceOne(Filters.eq("_id", uuid.toString()), copy, new ReplaceOptions().upsert(true));
            plugin.getPlayerDataManager().loadProfile(uuid, copy.getString("name"));
        }

        Player online = target.getPlayer();
        if (online != null && online.isOnline()) {
            String inv = snap.getString("inventoryData");
            String armor = snap.getString("armorData");
            String ender = snap.getString("enderChestData");
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    if (inv != null) online.getInventory().setContents(BukkitSerialization.itemStackArrayFromBase64(inv));
                    if (armor != null) online.getInventory().setArmorContents(BukkitSerialization.itemStackArrayFromBase64(armor));
                    if (ender != null) online.getEnderChest().setContents(BukkitSerialization.itemStackArrayFromBase64(ender));
                    online.updateInventory();
                    online.sendMessage(ChatColor.YELLOW + "Your profile was restored by staff rollback.");
                } catch (Exception ex) {
                    plugin.getLogger().warning("[Rollback] Live inventory restore failed for " + online.getName() + ": " + ex.getMessage());
                }
            });
        }

        if (restoreBalance && snap.containsKey("balance")) {
            setBalance(target, number(snap.get("balance")).doubleValue());
        }
        if (restoreRanks) {
            Object groups = snap.get("rankGroups");
            if (groups instanceof List) {
                restoreGroups(target, (List<String>) groups);
            }
        }
    }

    public CompletableFuture<List<InventoryBackup>> getBackups(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            List<InventoryBackup> list = new ArrayList<>();
            for (Document doc : backups().find(Filters.eq("owner", uuid.toString())).sort(Sorts.descending("timestamp"))) {
                list.add(toInventoryBackup(doc));
            }
            return list;
        });
    }

    public CompletableFuture<InventoryBackup> getBackup(String backupId) {
        return CompletableFuture.supplyAsync(() -> {
            Document doc = backups().find(Filters.eq("_id", backupId)).first();
            if (doc == null) return null;
            return toInventoryBackup(doc);
        });
    }

    public CompletableFuture<List<Document>> getRecentLogs(int limit) {
        return CompletableFuture.supplyAsync(() -> {
            List<Document> out = new ArrayList<>();
            for (Document doc : backups().find(Filters.eq("snapshotType", "ROLLBACK_LOG")).sort(Sorts.descending("timestamp")).limit(limit)) {
                out.add(doc);
            }
            return out;
        });
    }

    private InventoryBackup toInventoryBackup(Document doc) {
        String id = doc.getString("_id");
        UUID owner = UUID.fromString(doc.getString("owner"));
        String name = doc.getString("ownerName");
        String inv = doc.getString("inventoryData");
        String armor = doc.getString("armorData");
        long time = number(doc.get("timestamp")).longValue();
        String reason = doc.getString("deathReason");
        boolean dropped = doc.getBoolean("itemsDropped", false);
        boolean deathMetaRecorded = doc.getBoolean("deathMetaRecorded", false);
        String killerName = doc.getString("killerName");
        UUID killerUuid = null;
        String killerUuidStr = doc.getString("killerUuid");
        if (killerUuidStr != null && !killerUuidStr.isEmpty()) {
            try {
                killerUuid = UUID.fromString(killerUuidStr);
            } catch (IllegalArgumentException ignored) {}
        }
        boolean gapOnCooldown = doc.getBoolean("gapOnCooldown", false);
        double gapCooldownRemaining = number(doc.get("gapCooldownRemaining")).doubleValue();
        return new InventoryBackup(id, owner, name, inv, armor, time, reason, dropped,
                deathMetaRecorded, killerName, killerUuid, gapOnCooldown, gapCooldownRemaining);
    }

    private Number number(Object o) {
        if (o instanceof Number) return (Number) o;
        try { return Double.parseDouble(String.valueOf(o)); } catch (Exception ignored) { return 0; }
    }

    private int clampHours(int hours) {
        return Math.max(1, Math.min(MAX_ROLLBACK_HOURS, hours));
    }

    private int clampServerHours(int hours) {
        return Math.max(1, Math.min(MAX_SERVER_ROLLBACK_HOURS, hours));
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private String targetName(OfflinePlayer target) {
        if (target == null) return "Unknown";
        String name = target.getName();
        return name == null || name.trim().isEmpty() ? target.getUniqueId().toString() : name;
    }

    private double getBalance(OfflinePlayer target) {
        try {
            Object econ = plugin.getEconomyManager() != null ? plugin.getEconomyManager().getEconomy() : null;
            if (econ == null) return 0D;
            Object value = econ.getClass().getMethod("getBalance", OfflinePlayer.class).invoke(econ, target);
            return value instanceof Number ? ((Number) value).doubleValue() : 0D;
        } catch (Throwable ignored) {
            Player p = target.getPlayer();
            return p != null && plugin.getEconomyManager() != null ? plugin.getEconomyManager().getBalance(p) : 0D;
        }
    }

    private void setBalance(OfflinePlayer target, double wanted) {
        try {
            Object econ = plugin.getEconomyManager() != null ? plugin.getEconomyManager().getEconomy() : null;
            if (econ == null) return;
            double current = getBalance(target);
            if (current > 0) econ.getClass().getMethod("withdrawPlayer", OfflinePlayer.class, double.class).invoke(econ, target, current);
            if (wanted > 0) econ.getClass().getMethod("depositPlayer", OfflinePlayer.class, double.class).invoke(econ, target, wanted);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Rollback] Could not restore balance for " + targetName(target) + ": " + t.getMessage());
        }
    }

    private Object permissionProvider() {
        try {
            Class<?> permClass = Class.forName("net.milkbowl.vault.permission.Permission");
            Object rsp = Bukkit.getServicesManager().getRegistration(permClass);
            if (rsp == null) return null;
            return rsp.getClass().getMethod("getProvider").invoke(rsp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String getPrimaryGroup(OfflinePlayer target) {
        Object perm = permissionProvider();
        if (perm == null) return null;
        try {
            return (String) perm.getClass().getMethod("getPrimaryGroup", String.class, OfflinePlayer.class).invoke(perm, null, target);
        } catch (Throwable ignored) {}
        Player p = target.getPlayer();
        if (p != null) {
            try { return (String) perm.getClass().getMethod("getPrimaryGroup", Player.class).invoke(perm, p); } catch (Throwable ignored) {}
        }
        return null;
    }

    private List<String> getGroups(OfflinePlayer target) {
        List<String> list = new ArrayList<>();
        Object perm = permissionProvider();
        if (perm == null) return list;
        try {
            String[] groups = (String[]) perm.getClass().getMethod("getPlayerGroups", String.class, OfflinePlayer.class).invoke(perm, null, target);
            if (groups != null) for (String g : groups) if (g != null && !g.trim().isEmpty()) list.add(g);
            return list;
        } catch (Throwable ignored) {}
        Player p = target.getPlayer();
        if (p != null) {
            try {
                String[] groups = (String[]) perm.getClass().getMethod("getPlayerGroups", Player.class).invoke(perm, p);
                if (groups != null) for (String g : groups) if (g != null && !g.trim().isEmpty()) list.add(g);
            } catch (Throwable ignored) {}
        }
        String primary = getPrimaryGroup(target);
        if (list.isEmpty() && primary != null) list.add(primary);
        return list;
    }

    private void restoreGroups(OfflinePlayer target, List<String> wantedGroups) {
        Object perm = permissionProvider();
        if (perm == null || wantedGroups == null) return;
        try {
            List<String> current = getGroups(target);
            for (String group : current) {
                try { perm.getClass().getMethod("playerRemoveGroup", String.class, OfflinePlayer.class, String.class).invoke(perm, null, target, group); } catch (Throwable ignored) {}
            }
            for (String group : wantedGroups) {
                if (group == null || group.trim().isEmpty()) continue;
                try { perm.getClass().getMethod("playerAddGroup", String.class, OfflinePlayer.class, String.class).invoke(perm, null, target, group); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[Rollback] Could not restore rank/groups for " + targetName(target) + ": " + t.getMessage());
        }
    }

    private void logAction(String staff, String action) {
        logAction(staff, action, true);
    }

    private void logAction(String staff, String action, boolean notifyStaff) {
        long now = System.currentTimeMillis();
        String actor = staff == null ? "UNKNOWN" : staff;
        String line = "[" + logDate.format(new Date(now)) + "] " + actor + " - " + action;
        plugin.getLogger().info("[Rollback] " + actor + " - " + action);
        try {
            File dir = new File(plugin.getDataFolder(), "logs");
            if (!dir.exists()) dir.mkdirs();
            try (PrintWriter out = new PrintWriter(new FileWriter(new File(dir, "rollback.log"), true))) {
                out.println(line);
            }
        } catch (Exception ignored) {}
        try {
            backups().insertOne(new Document("_id", "log-" + now + "-" + shortId())
                    .append("snapshotType", "ROLLBACK_LOG")
                    .append("timestamp", now)
                    .append("staff", actor)
                    .append("action", action));
        } catch (Exception ignored) {}
        if (plugin.getStaffLogManager() != null) {
            plugin.getStaffLogManager().appendRollback(actor, action);
        }
        if (!notifyStaff) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("apex.rollback.alerts") || p.hasPermission("apex.admin.rollback")) {
                p.sendMessage(ChatColor.DARK_RED + "Rollback " + ChatColor.GRAY + "» " + ChatColor.RED + actor + ChatColor.GRAY + " - " + action);
            }
        }
    }

    private void syncMsg(CommandSender sender, String message) {
        Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(message));
    }

    public boolean isGlobalAutoRollback() { return globalAutoRollback; }
    public void setGlobalAutoRollback(boolean val) {
        this.globalAutoRollback = val;
        plugin.getConfig().set("rollback.auto-rollback", val);
        plugin.saveConfig();
    }

    public boolean isGlobalPreventDrops() { return globalPreventDrops; }
    public void setGlobalPreventDrops(boolean val) {
        this.globalPreventDrops = val;
        plugin.getConfig().set("rollback.prevent-drops", val);
        plugin.saveConfig();
    }
}
