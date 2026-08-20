package gg.theapex.core.clans;

/**
 * Per-role team permissions editable by the Leader via {@code /team perms}.
 * Leader always has every permission.
 */
public enum TeamPermission {

    INVITE("Invite", "Invite players to the team"),
    KICK("Kick", "Kick members below your rank"),
    BANK_DEPOSIT("Bank Deposit", "Deposit money into the team bank"),
    BANK_WITHDRAW("Bank Withdraw", "Withdraw money from the team bank"),
    VAULT_VIEW("Vault View", "Open the team vault"),
    VAULT_DEPOSIT("Vault Deposit", "Put items into the team vault"),
    VAULT_WITHDRAW("Vault Withdraw", "Take items from the team vault");

    private final String displayName;
    private final String description;

    TeamPermission(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String getDisplayName() { return displayName; }
    public String getDescription() { return description; }

    /** Maps vault-facing team perms onto the legacy vault permission enum. */
    public ClanVaultPermission toVaultPermission() {
        switch (this) {
            case VAULT_VIEW: return ClanVaultPermission.VIEW;
            case VAULT_DEPOSIT: return ClanVaultPermission.DEPOSIT;
            case VAULT_WITHDRAW: return ClanVaultPermission.WITHDRAW;
            default: return null;
        }
    }

    public boolean isVaultPermission() {
        return toVaultPermission() != null;
    }
}
