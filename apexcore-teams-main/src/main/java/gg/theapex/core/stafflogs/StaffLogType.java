package gg.theapex.core.stafflogs;

import org.bukkit.Material;

import java.util.Locale;

public enum StaffLogType {

    TRADE("Trade", Material.EMERALD, "Economy"),
    GIFT_SEND("Gift Send", Material.GOLD_INGOT, "Social"),
    GIFT_CLAIM("Gift Claim", Material.GOLD_NUGGET, "Social"),
    AUCTION_LIST("Auction List", Material.SIGN, "Economy"),
    AUCTION_BUY("Auction Buy", Material.GOLD_BLOCK, "Economy"),
    AUCTION_EXPIRE("Auction Expire", Material.BARRIER, "Economy"),
    CRATE_OPEN("Crate Open", Material.ENDER_CHEST, "Rewards"),
    PV_VAULT("Personal Vault", Material.ENDER_CHEST, "Storage"),
    CLAN_VAULT("Team Vault", Material.CHEST, "Team"),
    CLAN_BANK("Team Bank", Material.DOUBLE_PLANT, "Team"),
    CLAN_TOKENS("Team Tokens", Material.NETHER_STAR, "Team"),
    ADMIN("Admin Action", Material.COMMAND_MINECART, "Staff"),
    INVSEE("InvSee Edit", Material.CHEST, "Staff"),
    COMMAND("Command", Material.PAPER, "Staff"),
    ROLLBACK("Rollback", Material.TNT, "Staff");

    private final String displayName;
    private final Material icon;
    private final String category;

    StaffLogType(String displayName, Material icon, String category) {
        this.displayName = displayName;
        this.icon = icon;
        this.category = category;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getIcon() {
        return icon;
    }

    public String getCategory() {
        return category;
    }

    public boolean isSensitive() {
        return this == ADMIN || this == ROLLBACK || this == INVSEE;
    }

    public static StaffLogType fromAlias(String raw) {
        if (raw == null) return null;
        String key = raw.trim().toLowerCase(Locale.ENGLISH);
        if (key.isEmpty()) return null;

        switch (key) {
            case "trade":
            case "trades":
                return TRADE;
            case "gift":
            case "gifts":
            case "gift_send":
            case "giftsend":
                return GIFT_SEND;
            case "gift_claim":
            case "giftclaim":
                return GIFT_CLAIM;
            case "auction":
            case "ah":
            case "auction_list":
            case "list":
                return AUCTION_LIST;
            case "auction_buy":
            case "buy":
            case "purchase":
                return AUCTION_BUY;
            case "auction_expire":
            case "expire":
                return AUCTION_EXPIRE;
            case "crate":
            case "crates":
                return CRATE_OPEN;
            case "pv":
            case "vault":
            case "pv_vault":
                return PV_VAULT;
            case "clan_vault":
            case "clanvault":
                return CLAN_VAULT;
            case "clan_bank":
            case "clanbank":
            case "bank":
                return CLAN_BANK;
            case "clan_tokens":
            case "clantokens":
            case "tokens":
            case "token":
                return CLAN_TOKENS;
            case "admin":
                return ADMIN;
            case "invsee":
            case "inventory":
            case "inventory_edit":
                return INVSEE;
            case "command":
            case "commands":
            case "cmd":
                return COMMAND;
            case "rollback":
                return ROLLBACK;
            default:
                try {
                    return valueOf(key.toUpperCase(Locale.ENGLISH));
                } catch (IllegalArgumentException ex) {
                    return null;
                }
        }
    }
}
