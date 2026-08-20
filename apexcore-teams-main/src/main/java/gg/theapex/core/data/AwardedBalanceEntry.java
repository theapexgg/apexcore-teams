package gg.theapex.core.data;

/**
 * A single staff-awarded balance record shown in the AC (/apexcoins) menu.
 * Examples: "$10 Gift Card", "$300 Season Map Voucher".
 */
public final class AwardedBalanceEntry {

    private final String label;
    private final double usdValue;
    private final long   grantedAt;
    private final String source;

    public AwardedBalanceEntry(String label, double usdValue, long grantedAt, String source) {
        this.label     = label;
        this.usdValue  = usdValue;
        this.grantedAt = grantedAt;
        this.source    = source != null ? source : "";
    }

    public String getLabel()    { return label; }
    public double getUsdValue() { return usdValue; }
    public long   getGrantedAt(){ return grantedAt; }
    public String getSource()   { return source; }
}
