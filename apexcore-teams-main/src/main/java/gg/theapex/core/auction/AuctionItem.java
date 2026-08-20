package gg.theapex.core.auction;

import org.bukkit.inventory.ItemStack;
import java.util.UUID;

public class AuctionItem {

    private final UUID id;
    private final UUID seller;
    private final String sellerName;
    private final ItemStack item;
    private final double price;
    private final long expiry;

    public AuctionItem(UUID id, UUID seller, String sellerName, ItemStack item, double price, long expiry) {
        this.id = id;
        this.seller = seller;
        this.sellerName = sellerName;
        this.item = item;
        this.price = price;
        this.expiry = expiry;
    }

    public UUID getId() { return id; }
    public UUID getSeller() { return seller; }
    public String getSellerName() { return sellerName; }
    public ItemStack getItem() { return item; } // Note: Returns direct reference for performance in 1.8
    public double getPrice() { return price; }
    public long getExpiresAt() { return expiry; }

    public boolean isExpired() {
        return System.currentTimeMillis() > expiry;
    }
}
