package gg.theapex.core.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mongodb.client.model.ReplaceOptions;
import gg.theapex.core.ApexCore;
import gg.theapex.core.auction.AuctionItem;
import gg.theapex.core.utils.BukkitSerialization;
import org.bson.Document;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionManager {

    public static final double MAX_PRICE = 1_000_000_000.0;
    private static final ThreadLocal<DecimalFormat> INT_FORMAT = ThreadLocal.withInitial(() -> new DecimalFormat("#,##0"));
    private final ApexCore plugin;
    private final List<AuctionItem> activeAuctions = Collections.synchronizedList(new ArrayList<>());
    private final Map<UUID, List<ItemStack>> collectionBin = new ConcurrentHashMap<>();
    private final Gson gson;

    public AuctionManager(ApexCore plugin) {
        this.plugin = plugin;
        this.gson = new GsonBuilder().create();
        loadData();
        startExpiryTask();
    }

    public static String formatCurrency(double value) {
        return INT_FORMAT.get().format(value);
    }

    private void loadData() {
        CompletableFuture.runAsync(() -> {
            try {
                for (Document doc : plugin.getMongoManager().getAuctionCollection().find()) {
                    if (doc.containsKey("seller")) {
                        try {
                            AuctionItem item = new AuctionItem(
                                    UUID.fromString(doc.getString("_id")),
                                    UUID.fromString(doc.getString("seller")),
                                    doc.getString("name"),
                                    BukkitSerialization.itemStackArrayFromBase64(doc.getString("item"))[0],
                                    doc.getDouble("price"),
                                    doc.getLong("expiry")
                            );
                            activeAuctions.add(item);
                        } catch (Exception e) {
                            plugin.getLogger().warning("Failed to load auction: " + doc.toJson());
                        }
                    } else {
                        try {
                            UUID uuid = UUID.fromString(doc.getString("_id"));
                            List<String> itemsBase64 = (List<String>) doc.get("bin");
                            List<ItemStack> items = new ArrayList<>();
                            if (itemsBase64 != null) {
                                for (String s : itemsBase64) {
                                    items.add(BukkitSerialization.itemStackArrayFromBase64(s)[0]);
                                }
                            }
                            collectionBin.put(uuid, items);
                        } catch (Exception e) {
                            plugin.getLogger().warning("Failed to load bin for: " + doc.getString("_id"));
                        }
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    /**
     * Creates a new auction listing.
     *
     * @return true if the listing was accepted. Callers MUST check this
     *         before removing the item from the seller — previously we
     *         silently returned on bad price while the command removed
     *         the item, which could dupe/destroy it.
     */
    public boolean createAuction(Player p, ItemStack item, double price) {
        if (p == null || item == null || item.getType() == org.bukkit.Material.AIR) return false;
        if (Double.isNaN(price) || Double.isInfinite(price) || price > MAX_PRICE || price <= 0) return false;

        AuctionItem auction = new AuctionItem(
                UUID.randomUUID(),
                p.getUniqueId(),
                p.getName(),
                item.clone(),
                price,
                System.currentTimeMillis() + 172800000L // 48 Hours
        );

        activeAuctions.add(0, auction); // Add to top of list
        // Note: Item removal is handled by the calling command to prevent desync
        saveAuction(auction);

        if (plugin.getStaffLogManager() != null) {
            java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
            details.put("listingId", auction.getId().toString());
            details.put("price", auction.getPrice());
            details.put("item", gg.theapex.core.managers.StaffLogManager.formatItemStack(auction.getItem()));
            String summary = p.getName() + " listed " + details.get("item") + " for $" + formatCurrency(auction.getPrice());
            plugin.getStaffLogManager().append(
                    gg.theapex.core.stafflogs.StaffLogType.AUCTION_LIST,
                    p.getUniqueId(), p.getName(),
                    null, null,
                    summary, details);
        }
        return true;
    }

    private void saveAuction(AuctionItem item) {
        Document doc = new Document("_id", item.getId().toString())
                .append("seller", item.getSeller().toString())
                .append("name", item.getSellerName())
                .append("price", item.getPrice())
                .append("expiry", item.getExpiresAt())
                .append("item", BukkitSerialization.toBase64(new ItemStack[]{item.getItem()}));

        CompletableFuture.runAsync(() -> {
            plugin.getMongoManager().getAuctionCollection().replaceOne(
                    new Document("_id", item.getId().toString()),
                    doc,
                    new ReplaceOptions().upsert(true)
            );
        });
    }

    /**
     * Handles item purchase.
     *
     * Synchronised on the shared {@link #activeAuctions} monitor so exactly one
     * buyer can win a listing — the "remove from list" step is now atomic with
     * the price check. Without this, two GUI-clicks that arrive in the same
     * tick could both pass {@code contains}, both pay, and both try to take the
     * same item (dupe or seller-double-credit).
     */
    public void purchase(Player buyer, AuctionItem auction) {
        if (auction == null) return;

        // Atomic claim: whoever removes the listing first wins.
        boolean claimed;
        synchronized (activeAuctions) {
            if (!activeAuctions.contains(auction)) {
                buyer.sendMessage(ChatColor.RED + "This item is no longer available.");
                return;
            }
            if (auction.getSeller() != null && auction.getSeller().equals(buyer.getUniqueId())) {
                buyer.sendMessage(ChatColor.RED + "You can't buy your own auction. Use /ah to collect it.");
                return;
            }
            if (!plugin.getEconomyManager().has(buyer, auction.getPrice())) {
                buyer.sendMessage(ChatColor.RED + "You do not have enough money.");
                return;
            }
            claimed = activeAuctions.remove(auction);
        }

        if (!claimed) {
            buyer.sendMessage(ChatColor.RED + "This item was just purchased by someone else.");
            return;
        }

        // Transaction — listing is already off the market at this point.
        double price = auction.getPrice();
        double feePct = plugin.getConfig().getDouble("economy.auction-listing-fee-percent", 2.0);
        double saleFee = price * (feePct / 100.0);
        double sellerPayout = Math.max(0, price - saleFee);

        // Only pay the seller if the buyer's funds were actually taken — never assume
        // success from the has() check made moments earlier.
        if (!plugin.getEconomyManager().withdraw(buyer, price)) {
            buyer.sendMessage(ChatColor.RED + "Purchase failed: insufficient funds.");
            // Listing was already removed from the market above; refund it as a collection-bin claim isn't
            // possible here, so put the listing back so the seller isn't stuck with a vanished auction.
            synchronized (activeAuctions) {
                activeAuctions.add(auction);
            }
            return;
        }
        plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(auction.getSeller()), sellerPayout);

        // Give item
        if (buyer.getInventory().firstEmpty() != -1) {
            buyer.getInventory().addItem(auction.getItem());
        } else {
            addToCollectionBin(buyer.getUniqueId(), auction.getItem());
            buyer.sendMessage(ChatColor.YELLOW + "Inventory full! Item sent to Collection Bin.");
        }

        // Persist removal
        CompletableFuture.runAsync(() -> plugin.getMongoManager().getAuctionCollection().deleteOne(new Document("_id", auction.getId().toString())));

        // Notifications
        buyer.sendMessage(ChatColor.GREEN + "Purchased item for $" + formatCurrency(price));
        Player seller = Bukkit.getPlayer(auction.getSeller());
        if (seller != null) {
            if (saleFee > 0) {
                seller.sendMessage(ChatColor.GREEN + buyer.getName() + " bought your listing for $" + formatCurrency(price)
                        + ChatColor.GRAY + " (fee $" + formatCurrency(saleFee) + ", you received $" + formatCurrency(sellerPayout) + ")");
            } else {
                seller.sendMessage(ChatColor.GREEN + buyer.getName() + " bought your auction for $" + formatCurrency(sellerPayout));
            }
        }

        if (plugin.getStaffLogManager() != null) {
            java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
            details.put("listingId", auction.getId().toString());
            details.put("price", price);
            details.put("fee", saleFee);
            details.put("sellerPayout", sellerPayout);
            details.put("item", gg.theapex.core.managers.StaffLogManager.formatItemStack(auction.getItem()));
            String sellerName = auction.getSellerName() != null ? auction.getSellerName() : "Unknown";
            String summary = buyer.getName() + " bought " + details.get("item") + " from " + sellerName
                    + " for $" + formatCurrency(price);
            plugin.getStaffLogManager().append(
                    gg.theapex.core.stafflogs.StaffLogType.AUCTION_BUY,
                    buyer.getUniqueId(), buyer.getName(),
                    auction.getSeller(), sellerName,
                    summary, details);
        }
    }

    /**
     * Cancels an auction (or handles expiry).
     * Renamed from "cancelAuction" to "expireAuction" for compatibility.
     */
    public void expireAuction(AuctionItem auction) {
        if (activeAuctions.contains(auction)) {
            activeAuctions.remove(auction);
            addToCollectionBin(auction.getSeller(), auction.getItem());

            CompletableFuture.runAsync(() -> plugin.getMongoManager().getAuctionCollection().deleteOne(new Document("_id", auction.getId().toString())));

            Player seller = Bukkit.getPlayer(auction.getSeller());
            if (seller != null) {
                seller.sendMessage(ChatColor.YELLOW + "Your auction for " + auction.getItem().getType() + " has ended/cancelled.");
            }

            if (plugin.getStaffLogManager() != null) {
                java.util.Map<String, Object> details = new java.util.LinkedHashMap<String, Object>();
                details.put("listingId", auction.getId().toString());
                details.put("price", auction.getPrice());
                details.put("item", gg.theapex.core.managers.StaffLogManager.formatItemStack(auction.getItem()));
                String sellerName = auction.getSellerName() != null ? auction.getSellerName() : "Unknown";
                String summary = "Auction expired for " + sellerName + ": " + details.get("item");
                plugin.getStaffLogManager().append(
                        gg.theapex.core.stafflogs.StaffLogType.AUCTION_EXPIRE,
                        auction.getSeller(), sellerName,
                        null, null,
                        summary, details);
            }
        }
    }

    public void addToCollectionBin(UUID uuid, ItemStack item) {
        collectionBin.computeIfAbsent(uuid, k -> new ArrayList<>()).add(item);
        saveBin(uuid);
    }

    private void saveBin(UUID uuid) {
        List<String> itemsBase64 = new ArrayList<>();
        List<ItemStack> items = collectionBin.get(uuid);
        if (items != null) {
            items.forEach(i -> itemsBase64.add(BukkitSerialization.toBase64(new ItemStack[]{i})));
        }

        Document doc = new Document("_id", uuid.toString()).append("bin", itemsBase64);
        CompletableFuture.runAsync(() -> {
            plugin.getMongoManager().getAuctionCollection().replaceOne(
                    new Document("_id", uuid.toString()),
                    doc,
                    new ReplaceOptions().upsert(true)
            );
        });
    }

    public List<ItemStack> getCollectionBin(UUID uuid) {
        return collectionBin.getOrDefault(uuid, new ArrayList<>());
    }

    public Map<UUID, List<ItemStack>> getAllCollectionBins() {
        return new HashMap<>(collectionBin);
    }

    /** Removes matching items from a player's collection bin and persists to Mongo. */
    public int purgeCollectionBin(UUID uuid, java.util.function.Predicate<ItemStack> matcher) {
        if (uuid == null || matcher == null) return 0;
        List<ItemStack> bin = collectionBin.get(uuid);
        if (bin == null || bin.isEmpty()) return 0;

        int removed = 0;
        Iterator<ItemStack> it = bin.iterator();
        while (it.hasNext()) {
            ItemStack item = it.next();
            if (item != null && matcher.test(item)) {
                removed += Math.max(1, item.getAmount());
                it.remove();
            }
        }
        if (removed > 0) {
            saveBin(uuid);
        }
        return removed;
    }

    /** Removes matching items from every collection bin. */
    public int purgeAllCollectionBins(java.util.function.Predicate<ItemStack> matcher) {
        if (matcher == null) return 0;
        int total = 0;
        for (UUID uuid : new ArrayList<>(collectionBin.keySet())) {
            total += purgeCollectionBin(uuid, matcher);
        }
        return total;
    }

    // Maintained for backward compatibility if other classes use it
    public List<ItemStack> getCollectionItems(UUID uuid) {
        return getCollectionBin(uuid);
    }

    public boolean claimItem(Player p, ItemStack guiItem) {
        List<ItemStack> bin = collectionBin.get(p.getUniqueId());
        if (bin == null) return false;

        ItemStack found = bin.stream().filter(i -> i.isSimilar(guiItem)).findFirst().orElse(null);
        if (found == null) return false;

        if (p.getInventory().firstEmpty() == -1) {
            p.sendMessage(ChatColor.RED + "Inventory full!");
            return false;
        }

        p.getInventory().addItem(found);
        bin.remove(found);
        saveBin(p.getUniqueId());
        p.sendMessage(ChatColor.GREEN + "Item claimed!");
        return true;
    }

    public List<AuctionItem> getActiveAuctions() {
        return activeAuctions;
    }

    /** Empties a player's AH collection bin and persists to Mongo. Returns items removed. */
    public int clearCollectionBin(UUID uuid) {
        if (uuid == null) return 0;
        List<ItemStack> bin = collectionBin.get(uuid);
        int count = bin != null ? bin.size() : 0;
        if (count == 0) return 0;
        collectionBin.put(uuid, new ArrayList<ItemStack>());
        saveBin(uuid);
        return count;
    }

    /** Counts active listings owned by a player. */
    public int countListingsForSeller(UUID seller) {
        if (seller == null) return 0;
        int count = 0;
        synchronized (activeAuctions) {
            for (AuctionItem auction : activeAuctions) {
                if (seller.equals(auction.getSeller())) count++;
            }
        }
        return count;
    }

    /**
     * Removes all active listings for a seller.
     *
     * @param destroyItems when true, listing items are discarded instead of moved to the collection bin
     * @return number of listings removed
     */
    public int purgeListingsForSeller(UUID seller, boolean destroyItems) {
        if (seller == null) return 0;
        int removed = 0;
        synchronized (activeAuctions) {
            Iterator<AuctionItem> it = activeAuctions.iterator();
            while (it.hasNext()) {
                AuctionItem auction = it.next();
                if (!seller.equals(auction.getSeller())) continue;
                it.remove();
                removed++;
                if (!destroyItems) {
                    addToCollectionBin(seller, auction.getItem());
                }
                CompletableFuture.runAsync(() -> plugin.getMongoManager().getAuctionCollection()
                        .deleteOne(new Document("_id", auction.getId().toString())));
            }
        }
        return removed;
    }

    /** Clears runtime listings and collection bins (Mongo already wiped server-side). */
    public void clearAllForSeasonReset() {
        synchronized (activeAuctions) {
            activeAuctions.clear();
        }
        collectionBin.clear();
    }

    private void startExpiryTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                Iterator<AuctionItem> it = activeAuctions.iterator();
                while (it.hasNext()) {
                    AuctionItem a = it.next();
                    if (a.isExpired()) {
                        it.remove();
                        addToCollectionBin(a.getSeller(), a.getItem());
                        CompletableFuture.runAsync(() -> plugin.getMongoManager().getAuctionCollection().deleteOne(new Document("_id", a.getId().toString())));

                        Player seller = Bukkit.getPlayer(a.getSeller());
                        if (seller != null) {
                            seller.sendMessage(ChatColor.YELLOW + "Your auction expired and was moved to the Collection Bin.");
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 1200L, 1200L); // Check every 60 seconds
    }
}