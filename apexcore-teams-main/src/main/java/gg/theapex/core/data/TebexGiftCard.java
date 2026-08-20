package gg.theapex.core.data;

/**
 * A Tebex Plugin API gift card bound to a player for in-game lookup.
 */
public final class TebexGiftCard {

    private final int id;
    private final String code;
    private final double amount;
    private double remaining;
    private final String currency;
    private final String note;
    private final long createdAt;
    private final String createdBy;
    private boolean voided;

    public TebexGiftCard(int id, String code, double amount, double remaining,
                         String currency, String note, long createdAt, String createdBy, boolean voided) {
        this.id = id;
        this.code = code != null ? code : "";
        this.amount = amount;
        this.remaining = remaining;
        this.currency = currency != null ? currency : "USD";
        this.note = note != null ? note : "";
        this.createdAt = createdAt;
        this.createdBy = createdBy != null ? createdBy : "system";
        this.voided = voided;
    }

    public int getId() { return id; }
    public String getCode() { return code; }
    public double getAmount() { return amount; }
    public double getRemaining() { return remaining; }
    public void setRemaining(double remaining) { this.remaining = Math.max(0D, remaining); }
    public String getCurrency() { return currency; }
    public String getNote() { return note; }
    public long getCreatedAt() { return createdAt; }
    public String getCreatedBy() { return createdBy; }
    public boolean isVoided() { return voided; }
    public void setVoided(boolean voided) { this.voided = voided; }
}
