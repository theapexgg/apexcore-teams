package gg.theapex.core.managers;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import gg.theapex.core.ApexCore;
import gg.theapex.core.auction.AuctionItem;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.GiftManager.GiftEntry;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Server-wide KoTH Starter flare audit and purge across persistent storage.
 */
public class KothFlareScanner {

    public enum FlareSource {
        ONLINE("Online"),
        SAVED_INV("Saved inv"),
        SAVED_ARMOR("Saved armor"),
        ENDER_CHEST("Ender"),
        PV_1("PV1"), PV_2("PV2"), PV_3("PV3"), PV_4("PV4"), PV_5("PV5"), PV_6("PV6"),
        GIFT("Gifts"),
        AH_BIN("AH bin"),
        AH_LISTING("AH listing"),
        CLAN_VAULT("Clan vault"),
        JAIL_BACKUP("Jail backup"),
        STAFF_BACKUP("Staff backup"),
        ROLLBACK_BACKUP("Rollback");

        private final String label;

        FlareSource(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static FlareSource pv(int vaultId) {
            switch (vaultId) {
                case 1: return PV_1;
                case 2: return PV_2;
                case 3: return PV_3;
                case 4: return PV_4;
                case 5: return PV_5;
                case 6: return PV_6;
                default: return null;
            }
        }
    }

    public static final class ScanResult {
        private final Map<UUID, PlayerAggregate> byPlayer = new HashMap<>();
        private final Map<FlareSource, Integer> bySource = new EnumMap<>(FlareSource.class);
        private int rollbackFlares;
        private int rollbackSnapshots;

        void add(UUID uuid, String name, FlareSource source, int count) {
            if (count <= 0) return;
            bySource.merge(source, count, Integer::sum);
            byPlayer.computeIfAbsent(uuid, k -> new PlayerAggregate(uuid, name)).add(source, count);
        }

        void addRollback(int flares, int snapshots) {
            rollbackFlares += flares;
            rollbackSnapshots += snapshots;
            if (flares > 0) {
                bySource.merge(FlareSource.ROLLBACK_BACKUP, flares, Integer::sum);
            }
        }

        public int getTotalFlares() {
            return bySource.values().stream().mapToInt(Integer::intValue).sum();
        }

        public int getPlayersAffected() {
            return byPlayer.size();
        }

        public Map<FlareSource, Integer> getBySource() {
            return bySource;
        }

        public List<PlayerAggregate> getTopPlayers(int limit) {
            return byPlayer.values().stream()
                    .sorted((a, b) -> Integer.compare(b.getTotal(), a.getTotal()))
                    .limit(limit)
                    .collect(Collectors.toList());
        }

        public int getRollbackFlares() {
            return rollbackFlares;
        }

        public int getRollbackSnapshots() {
            return rollbackSnapshots;
        }
    }

    public static final class PlayerAggregate {
        private final UUID uuid;
        private String name;
        private final Map<FlareSource, Integer> sources = new EnumMap<>(FlareSource.class);

        PlayerAggregate(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name != null ? name : uuid.toString();
        }

        void add(FlareSource source, int count) {
            sources.merge(source, count, Integer::sum);
        }

        void mergeName(String better) {
            if (better != null && !better.isEmpty()) name = better;
        }

        public UUID getUuid() {
            return uuid;
        }

        public String getName() {
            return name;
        }

        public int getTotal() {
            return sources.values().stream().mapToInt(Integer::intValue).sum();
        }

        public String formatBreakdown() {
            return sources.entrySet().stream()
                    .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                    .map(e -> e.getKey().getLabel() + ": " + e.getValue())
                    .collect(Collectors.joining(", "));
        }
    }

    public static final class ClearResult {
        public int onlineRemoved;
        public int giftRemoved;
        public int ahBinRemoved;
        public int mongoFieldsUpdated;
        public int mongoItemsRemoved;
        public int playersTouched;
    }

    private final ApexCore plugin;

    public KothFlareScanner(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void runScan(CommandSender sender, boolean full) {
        if (!sender.hasPermission("apex.koth.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return;
        }

        sender.sendMessage(ChatUtil.color("&e&lKoTH Flare Scan &8» &7Starting..."));
        Set<UUID> onlineIds = new HashSet<>();
        ScanResult result = new ScanResult();

        for (Player p : Bukkit.getOnlinePlayers()) {
            onlineIds.add(p.getUniqueId());
            int n = countInList(collectLiveStacks(p), plugin.getItemManager()::isKothFlare);
            result.add(p.getUniqueId(), p.getName(), FlareSource.ONLINE, n);
        }
        sender.sendMessage(ChatUtil.color("&7Online pass complete (&f" + onlineIds.size() + " &7players)."));

        if (!full) {
            scanGifts(result);
            scanAh(result);
            deliverReport(sender, result, false);
            LogUtil.logAdminAction(sender.getName(), "KothFlareScanQuick", "total=" + result.getTotalFlares());
            return;
        }

        sender.sendMessage(ChatUtil.color("&7Scanning gifts, AH, Mongo players/clans, rollback backups..."));

        new BukkitRunnable() {
            @Override
            public void run() {
                scanGifts(result);
                scanAh(result);
                scanMongoPlayers(onlineIds, result);
                scanMongoClanPendingRewards(result);
                scanRollbackBackups(result);

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        scanLoadedClanVaults(result);
                        deliverReport(sender, result, true);
                        LogUtil.logAdminAction(sender.getName(), "KothFlareScanFull", "total=" + result.getTotalFlares());
                    }
                }.runTask(plugin);
            }
        }.runTaskAsynchronously(plugin);
    }

    public void runClear(CommandSender sender, String targetArg) {
        if (!sender.hasPermission("apex.koth.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return;
        }
        if (targetArg == null || targetArg.trim().isEmpty()) {
            sender.sendMessage(ChatUtil.color("&cUsage: /koth clearflares <player|*>"));
            return;
        }

        boolean all = targetArg.equalsIgnoreCase("*");
        UUID singleUuid = null;
        String singleName = null;

        if (!all) {
            singleUuid = plugin.getPlayerDataManager().resolveStoredUuidByName(targetArg);
            if (singleUuid == null) {
                sender.sendMessage(ChatUtil.color("&cUnknown player: &f" + targetArg));
                return;
            }
            singleName = targetArg;
            OfflinePlayer off = Bukkit.getOfflinePlayer(singleUuid);
            if (off.getName() != null) singleName = off.getName();
        }

        sender.sendMessage(ChatUtil.color("&e&lKoTH Flare Purge &8» &7Removing flares..."));
        final UUID targetUuid = singleUuid;
        final String targetName = singleName;
        final boolean purgeAll = all;

        ClearResult syncResult = new ClearResult();
        if (purgeAll) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                syncResult.onlineRemoved += stripLiveInventory(p);
                syncResult.playersTouched++;
            }
            GiftManager.GiftPurgeResult gifts = plugin.getGiftManager()
                    .purgeMatchingItems(plugin.getItemManager()::isKothFlare, true);
            syncResult.giftRemoved = gifts.getItemsRemoved();
            syncResult.ahBinRemoved = plugin.getAuctionManager().purgeAllCollectionBins(plugin.getItemManager()::isKothFlare);
        } else {
            Player online = Bukkit.getPlayer(targetUuid);
            if (online != null) {
                syncResult.onlineRemoved = stripLiveInventory(online);
                syncResult.playersTouched = 1;
            }
            syncResult.giftRemoved = plugin.getGiftManager()
                    .purgeMatchingItemsForReceiver(targetUuid, plugin.getItemManager()::isKothFlare, true)
                    .getItemsRemoved();
            syncResult.ahBinRemoved = plugin.getAuctionManager()
                    .purgeCollectionBin(targetUuid, plugin.getItemManager()::isKothFlare);
        }

        final int syncOnline = syncResult.onlineRemoved;
        final int syncGifts = syncResult.giftRemoved;
        final int syncAh = syncResult.ahBinRemoved;

        new BukkitRunnable() {
            @Override
            public void run() {
                ClearResult mongoResult = purgeAll
                        ? purgeAllMongoPlayerStorage()
                        : purgeMongoPlayerStorage(targetUuid, targetName);

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        int total = syncOnline + syncGifts + syncAh + mongoResult.mongoItemsRemoved;
                        sender.sendMessage(ChatUtil.color("&8&m─────────────────────────────"));
                        sender.sendMessage(ChatUtil.color("&6&lKoTH Flare Purge &8» &aDone"));
                        sender.sendMessage(ChatUtil.color(" &7Removed: &f" + total + " &7flare(s)"));
                        sender.sendMessage(ChatUtil.color(" &7Online: &f" + syncOnline
                                + " &8| &7Gifts: &f" + syncGifts
                                + " &8| &7AH bin: &f" + syncAh
                                + " &8| &7Mongo items: &f" + mongoResult.mongoItemsRemoved
                                + " &8(&f" + mongoResult.mongoFieldsUpdated + " &7fields&8)"));
                        sender.sendMessage(ChatUtil.color("&8&m─────────────────────────────"));
                        LogUtil.logAdminAction(sender.getName(), "KothFlareClear",
                                purgeAll ? "*" : targetName + " total=" + total);
                    }
                }.runTask(plugin);
            }
        }.runTaskAsynchronously(plugin);
    }

    private void deliverReport(CommandSender sender, ScanResult result, boolean full) {
        sender.sendMessage(ChatUtil.color("&8&m─────────────────────────────"));
        sender.sendMessage(ChatUtil.color("&6&lKoTH Flare Scan &8» &7Results"
                + (full ? " &8(full)" : " &8(quick)")));

        if (result.getTotalFlares() == 0) {
            sender.sendMessage(ChatUtil.color(" &7No KoTH flares found in any storage."));
            sender.sendMessage(ChatUtil.color("&8&m─────────────────────────────"));
            return;
        }

        sender.sendMessage(ChatUtil.color(" &7Total: &c" + result.getTotalFlares()
                + " &7flare(s) across &f" + result.getPlayersAffected() + " &7profile(s)"));

        for (FlareSource source : FlareSource.values()) {
            int n = result.getBySource().getOrDefault(source, 0);
            if (n > 0 && source != FlareSource.ROLLBACK_BACKUP) {
                sender.sendMessage(ChatUtil.color(" &8- &7" + source.getLabel() + ": &f" + n));
            }
        }
        if (full && result.getRollbackFlares() > 0) {
            sender.sendMessage(ChatUtil.color(" &8- &7Rollback backups: &f" + result.getRollbackFlares()
                    + " &7in &f" + result.getRollbackSnapshots() + " &7snapshot(s)"));
        }

        List<PlayerAggregate> top = result.getTopPlayers(15);
        sender.sendMessage(ChatUtil.color(""));
        sender.sendMessage(ChatUtil.color(" &7Top holders:"));
        for (PlayerAggregate agg : top) {
            sender.sendMessage(ChatUtil.color("  &f" + agg.getName() + " &8— &c" + agg.getTotal()
                    + " &8(&7" + agg.formatBreakdown() + "&8)"));
        }
        if (result.getPlayersAffected() > top.size()) {
            int more = result.getPlayersAffected() - top.size();
            sender.sendMessage(ChatUtil.color("  &7... and " + more + " more — use &f/player <name> pending"));
        }
        sender.sendMessage(ChatUtil.color("&8&m─────────────────────────────"));
    }

    private void scanGifts(ScanResult result) {
        for (String key : plugin.getGiftManager().getAllReceiverKeys()) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            String name = resolveName(uuid);
            for (GiftEntry entry : plugin.getGiftManager().listGifts(uuid)) {
                int n = countInStacks(entry.getContents(), plugin.getItemManager()::isKothFlare);
                result.add(uuid, name, FlareSource.GIFT, n);
            }
        }
    }

    private void scanAh(ScanResult result) {
        AuctionManager am = plugin.getAuctionManager();
        for (Map.Entry<UUID, List<ItemStack>> e : am.getAllCollectionBins().entrySet()) {
            int n = countInList(e.getValue(), plugin.getItemManager()::isKothFlare);
            if (n > 0) {
                result.add(e.getKey(), resolveName(e.getKey()), FlareSource.AH_BIN, n);
            }
        }
        for (AuctionItem auction : am.getActiveAuctions()) {
            ItemStack item = auction.getItem();
            if (plugin.getItemManager().isKothFlare(item)) {
                int amt = Math.max(1, item.getAmount());
                result.add(auction.getSeller(), auction.getSellerName(), FlareSource.AH_LISTING, amt);
            }
        }
    }

    private void scanMongoPlayers(Set<UUID> onlineIds, ScanResult result) {
        MongoCollection<Document> collection = plugin.getMongoManager().getPlayerCollection();
        if (collection == null) return;

        try (MongoCursor<Document> cursor = collection.find().iterator()) {
            while (cursor.hasNext()) {
                Document doc = cursor.next();
                String idStr = doc.getString("_id");
                if (idStr == null) continue;
                UUID uuid;
                try {
                    uuid = UUID.fromString(idStr);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                String name = doc.getString("name");
                if (name == null || name.isEmpty()) name = uuid.toString();

                if (!onlineIds.contains(uuid)) {
                    String inv = doc.getString("inventoryDataPvp");
                    if (inv == null || inv.isEmpty()) inv = doc.getString("inventory");
                    scanBase64Stacks(uuid, name, inv, FlareSource.SAVED_INV, result);
                    scanBase64Stacks(uuid, name, doc.getString("armorDataPvp"), FlareSource.SAVED_ARMOR, result);
                }

                scanBase64Stacks(uuid, name, doc.getString("enderChestData"), FlareSource.ENDER_CHEST, result);
                scanBase64Stacks(uuid, name, doc.getString("jailInventoryBackup"), FlareSource.JAIL_BACKUP, result);
                scanBase64Stacks(uuid, name, doc.getString("staffInventoryBackup"), FlareSource.STAFF_BACKUP, result);
                scanBase64Stacks(uuid, name, doc.getString("staffArmorBackup"), FlareSource.STAFF_BACKUP, result);

                Document vc = doc.get("vaultContents", Document.class);
                if (vc != null) {
                    for (String k : vc.keySet()) {
                        try {
                            int vaultId = Integer.parseInt(k);
                            FlareSource src = FlareSource.pv(vaultId);
                            if (src == null) continue;
                            String serialized = vc.getString(k);
                            ItemStack[] stacks = VaultManager.deserializeVaultContents(serialized);
                            int n = countInStacks(stacks, plugin.getItemManager()::isKothFlare);
                            result.add(uuid, name, src, n);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
        }
    }

    private void scanMongoClanPendingRewards(ScanResult result) {
        MongoCollection<Document> collection = plugin.getMongoManager().getClanCollection();
        if (collection == null) return;

        try (MongoCursor<Document> cursor = collection.find().iterator()) {
            while (cursor.hasNext()) {
                Document doc = cursor.next();
                String clanName = doc.getString("name");
                if (clanName == null) clanName = doc.getString("_id");
                UUID pseudo = UUID.nameUUIDFromBytes(("clan:" + doc.getString("_id")).getBytes());

                List<String> pending = doc.getList("pendingRewards", String.class);
                if (pending == null) continue;
                int n = 0;
                for (String b64 : pending) {
                    n += countInBase64(b64, plugin.getItemManager()::isKothFlare);
                }
                if (n > 0) {
                    result.add(pseudo, "Clan:" + clanName + " (pending)", FlareSource.CLAN_VAULT, n);
                }
            }
        }
    }

    /** Loaded team vaults live in memory (vaultBase64 is Gson-transient). */
    private void scanLoadedClanVaults(ScanResult result) {
        for (Clan clan : plugin.getClanManager().getAllClans()) {
            int n = countInStacks(clan.getVault().getContents(), plugin.getItemManager()::isKothFlare);
            if (n > 0) {
                UUID pseudo = UUID.nameUUIDFromBytes(("clan:" + clan.getId()).getBytes());
                result.add(pseudo, "Clan:" + clan.getName(), FlareSource.CLAN_VAULT, n);
            }
        }
    }

    private void scanRollbackBackups(ScanResult result) {
        MongoCollection<Document> collection = plugin.getMongoManager().getInventoryCollection();
        if (collection == null) return;

        int flares = 0;
        int snapshots = 0;
        try (MongoCursor<Document> cursor = collection.find().iterator()) {
            while (cursor.hasNext()) {
                Document doc = cursor.next();
                int inSnap = 0;
                inSnap += countInBase64(doc.getString("inventoryData"), plugin.getItemManager()::isKothFlare);
                inSnap += countInBase64(doc.getString("armorData"), plugin.getItemManager()::isKothFlare);
                if (inSnap > 0) {
                    snapshots++;
                    flares += inSnap;
                }
            }
        }
        result.addRollback(flares, snapshots);
    }

    private ClearResult purgeAllMongoPlayerStorage() {
        ClearResult r = new ClearResult();
        MongoCollection<Document> collection = plugin.getMongoManager().getPlayerCollection();
        if (collection == null) return r;

        try (MongoCursor<Document> cursor = collection.find().iterator()) {
            while (cursor.hasNext()) {
                Document doc = cursor.next();
                String idStr = doc.getString("_id");
                if (idStr == null) continue;
                UUID uuid;
                try {
                    uuid = UUID.fromString(idStr);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                String name = doc.getString("name");
                ClearResult one = purgeMongoPlayerStorage(uuid, name);
                r.mongoItemsRemoved += one.mongoItemsRemoved;
                r.mongoFieldsUpdated += one.mongoFieldsUpdated;
                if (one.mongoItemsRemoved > 0) r.playersTouched++;
            }
        }
        return r;
    }

    private ClearResult purgeMongoPlayerStorage(UUID uuid, String fallbackName) {
        ClearResult r = new ClearResult();
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(uuid, fallbackName);
        if (data == null) return r;

        boolean changed = false;

        PurgeField pf = purgeBase64Field(data.getInventoryData());
        if (pf.changed) {
            data.setInventoryData(pf.serialized);
            changed = true;
            r.mongoFieldsUpdated++;
        }
        r.mongoItemsRemoved += pf.removed;

        pf = purgeBase64Field(data.getArmorData());
        if (pf.changed) {
            data.setArmorData(pf.serialized);
            changed = true;
            r.mongoFieldsUpdated++;
        }
        r.mongoItemsRemoved += pf.removed;

        pf = purgeBase64Field(data.getEnderChestData());
        if (pf.changed) {
            data.setEnderChestData(pf.serialized);
            changed = true;
            r.mongoFieldsUpdated++;
        }
        r.mongoItemsRemoved += pf.removed;

        pf = purgeBase64Field(data.getJailInventoryBackup());
        if (pf.changed) {
            data.setJailInventoryBackup(pf.serialized);
            changed = true;
            r.mongoFieldsUpdated++;
        }
        r.mongoItemsRemoved += pf.removed;

        pf = purgeBase64Field(data.getStaffInventoryBackup());
        if (pf.changed) {
            data.setStaffInventoryBackup(pf.serialized);
            changed = true;
            r.mongoFieldsUpdated++;
        }
        r.mongoItemsRemoved += pf.removed;

        pf = purgeBase64Field(data.getStaffArmorBackup());
        if (pf.changed) {
            data.setStaffArmorBackup(pf.serialized);
            changed = true;
            r.mongoFieldsUpdated++;
        }
        r.mongoItemsRemoved += pf.removed;

        for (int vaultId = 1; vaultId <= 6; vaultId++) {
            String vc = data.getVaultContents(vaultId);
            if (vc == null || vc.isEmpty()) continue;
            ItemStack[] stacks = VaultManager.deserializeVaultContents(vc);
            PurgeStacks ps = purgeStacks(stacks);
            if (ps.removed > 0) {
                data.setVaultContents(vaultId, VaultManager.serializeVaultContents(ps.stacks));
                changed = true;
                r.mongoFieldsUpdated++;
                r.mongoItemsRemoved += ps.removed;
            }
        }

        if (changed) {
            plugin.getPlayerDataManager().saveDataDirectly(data);
            r.playersTouched = 1;
        }
        return r;
    }

    private static final class PurgeField {
        String serialized;
        int removed;
        boolean changed;
    }

    private static final class PurgeStacks {
        ItemStack[] stacks;
        int removed;
    }

    private PurgeField purgeBase64Field(String b64) {
        PurgeField pf = new PurgeField();
        pf.serialized = b64;
        if (b64 == null || b64.isEmpty()) return pf;
        try {
            ItemStack[] stacks = BukkitSerialization.itemStackArrayFromBase64(b64);
            PurgeStacks ps = purgeStacks(stacks);
            if (ps.removed > 0) {
                pf.removed = ps.removed;
                pf.changed = true;
                pf.serialized = BukkitSerialization.toBase64(ps.stacks);
            }
        } catch (Exception ignored) {
        }
        return pf;
    }

    private PurgeStacks purgeStacks(ItemStack[] stacks) {
        PurgeStacks ps = new PurgeStacks();
        if (stacks == null) {
            ps.stacks = new ItemStack[0];
            return ps;
        }
        ItemStack[] out = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) {
            ItemStack item = stacks[i];
            if (item != null && plugin.getItemManager().isKothFlare(item)) {
                ps.removed += Math.max(1, item.getAmount());
                out[i] = null;
            } else {
                out[i] = item;
            }
        }
        ps.stacks = out;
        return ps;
    }

    private void scanBase64Stacks(UUID uuid, String name, String b64, FlareSource source, ScanResult result) {
        int n = countInBase64(b64, plugin.getItemManager()::isKothFlare);
        result.add(uuid, name, source, n);
    }

    private int countInBase64(String b64, java.util.function.Predicate<ItemStack> matcher) {
        if (b64 == null || b64.isEmpty()) return 0;
        try {
            return countInStacks(BukkitSerialization.itemStackArrayFromBase64(b64), matcher);
        } catch (Exception e) {
            return 0;
        }
    }

    static int countInStacks(ItemStack[] stacks, java.util.function.Predicate<ItemStack> matcher) {
        if (stacks == null) return 0;
        int total = 0;
        for (ItemStack item : stacks) {
            if (item == null || item.getType() == Material.AIR) continue;
            if (matcher.test(item)) total += Math.max(1, item.getAmount());
        }
        return total;
    }

    static int countInList(List<ItemStack> items, java.util.function.Predicate<ItemStack> matcher) {
        if (items == null) return 0;
        int total = 0;
        for (ItemStack item : items) {
            if (item == null || item.getType() == Material.AIR) continue;
            if (matcher.test(item)) total += Math.max(1, item.getAmount());
        }
        return total;
    }

    private List<ItemStack> collectLiveStacks(Player p) {
        List<ItemStack> all = new ArrayList<>();
        Collections.addAll(all, p.getInventory().getContents());
        Collections.addAll(all, p.getInventory().getArmorContents());
        ItemStack cursor = p.getItemOnCursor();
        if (cursor != null) all.add(cursor);
        return all;
    }

    private int stripLiveInventory(Player p) {
        int removed = 0;
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item != null && plugin.getItemManager().isKothFlare(item)) {
                removed += Math.max(1, item.getAmount());
                contents[i] = null;
            }
        }
        p.getInventory().setContents(contents);

        ItemStack[] armor = p.getInventory().getArmorContents();
        for (int i = 0; i < armor.length; i++) {
            ItemStack item = armor[i];
            if (item != null && plugin.getItemManager().isKothFlare(item)) {
                removed += Math.max(1, item.getAmount());
                armor[i] = null;
            }
        }
        p.getInventory().setArmorContents(armor);

        if (plugin.getItemManager().isKothFlare(p.getItemOnCursor())) {
            removed += Math.max(1, p.getItemOnCursor().getAmount());
            p.setItemOnCursor(null);
        }
        p.updateInventory();
        return removed;
    }

    private String resolveName(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        OfflinePlayer off = Bukkit.getOfflinePlayer(uuid);
        if (off.getName() != null) return off.getName();
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        if (data != null && data.getName() != null) return data.getName();
        return uuid.toString();
    }
}
