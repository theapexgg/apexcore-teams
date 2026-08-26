package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class RepairManager {

    private final ApexCore plugin;
    private final Map<UUID, RepairData> usageMap = new HashMap<>();

    // Permissions (highest matching rank wins)
    private static final String PERM_APEX = "apex.rank.apex";
    private static final String PERM_SERPENT = "apex.rank.serpent";
    private static final String PERM_VANGUARD = "apex.rank.vanguard";
    private static final String PERM_WARRIOR = "apex.rank.warrior";

    private static final long CONFIRM_WINDOW_MS = 15_000L;
    private static final long REPAIR_SKIP_CONFIRM_MS = 20_000L;
    private final Map<UUID, Long> fixConfirmations = new HashMap<>();
    /** After a successful repair, skip the confirm prompt until this timestamp. */
    private final Map<UUID, Long> repairSkipConfirmUntil = new HashMap<>();

    public RepairManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * Attempts to repair the item in the player's hand.
     * Handles validation, costs, and the rolling 12-hour free-repair allowance.
     */
    public boolean fixHand(Player p) {
        return fixHand(p, true);
    }

    /**
     * @param playCompletionSound false when an anvil animation supplies its own sounds
     */
    public boolean fixHand(Player p, boolean playCompletionSound) {
        ItemStack item = p.getItemInHand();

        // 1. Validation
        if (item == null || item.getType() == Material.AIR) {
            msg(p, "&cYou are not holding an item.");
            return false;
        }
        if (!isRepairable(item)) {
            msg(p, "&cThis item cannot be repaired.");
            return false;
        }
        if (gg.theapex.core.utils.ItemSinkUtil.isUnrepairable(item)) {
            msg(p, "&cThis item is &7Unrepairable &c— it cannot be fixed.");
            return false;
        }
        if (item.getDurability() == 0) {
            msg(p, "&cThis item is already fully repaired.");
            return false;
        }

        // 2. Data & Limits
        RepairData data = getData(p.getUniqueId());
        checkReset(data); // Check if day has rolled over

        int limit = getMaxFreeRepairs(p);
        int cost = getRepairCost(p);
        boolean isFree = data.used < limit;

        // 3. Payment Logic
        if (!isFree) {
            if (!plugin.getEconomyManager().has(p, cost)) {
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                msg(p, "&cYou have used your free repairs for this 12-hour period.");
                msg(p, "&cRepair Cost: &e$" + cost + " &7(Insufficient Funds)");
                return false;
            }
            plugin.getEconomyManager().withdraw(p, cost);
        } else {
            data.used++; // Only increment usage if it was a free repair
        }

        // 4. Execution
        item.setDurability((short) 0);
        if (playCompletionSound) {
            p.playSound(p.getLocation(), Sound.ANVIL_USE, 1f, 1.2f);
        }

        // 5. Premium Feedback
        if (isFree) {
            msg(p, "&e&lREPAIR &8» &7Item repaired for &a&lFREE&7. (&f" + (limit - data.used) + "&7/&f" + limit + " &7left this period)");
        } else {
            msg(p, "&e&lREPAIR &8» &7Item repaired for &c$" + cost + "&7.");
        }
        return true;
    }

    // --- Data Access for Command ---

    public int getRepairCost(Player p) {
        if (p.hasPermission(PERM_APEX)) return 300;
        if (p.hasPermission(PERM_SERPENT)) return 350;
        if (p.hasPermission(PERM_VANGUARD)) return 400;
        if (p.hasPermission(PERM_WARRIOR)) return 450;
        return 500; // Default (no rank)
    }

    public int getMaxFreeRepairs(Player p) {
        if (p.hasPermission(PERM_APEX)) return 6;
        if (p.hasPermission(PERM_SERPENT)) return 4;
        if (p.hasPermission(PERM_VANGUARD)) return 2;
        if (p.hasPermission(PERM_WARRIOR)) return 1;
        return 0; // Default (no rank)
    }

    /**
     * Shared {@code /fix} + anvil shift-right-click flow with confirm step.
     *
     * @param viaAnvil when true, confirm prompt mentions the anvil instead of only /fix
     * @return true if handled (including confirm prompt)
     */
    public boolean handleFixRequest(Player p, boolean viaAnvil) {
        if (p == null || !p.isOnline()) return true;

        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            msg(p, "&cYou cannot repair while in combat.");
            return true;
        }

        ItemStack item = p.getItemInHand();
        if (item == null || item.getType() == Material.AIR) {
            msg(p, "&cYou are not holding an item.");
            return true;
        }

        UUID uuid = p.getUniqueId();
        long now = System.currentTimeMillis();

        Long skipUntil = repairSkipConfirmUntil.get(uuid);
        if (skipUntil != null && now < skipUntil) {
            if (fixHand(p)) {
                repairSkipConfirmUntil.put(uuid, now + REPAIR_SKIP_CONFIRM_MS);
            }
            return true;
        }
        repairSkipConfirmUntil.remove(uuid);

        Long timestamp = fixConfirmations.get(uuid);

        if (timestamp == null || (now - timestamp > CONFIRM_WINDOW_MS)) {
            int limit = getMaxFreeRepairs(p);
            int used = getUsedFreeRepairs(p);
            int cost = getRepairCost(p);
            int remaining = Math.max(0, limit - used);

            p.sendMessage("");
            p.sendMessage(ChatColor.YELLOW + "  Confirm Repair?");

            if (remaining > 0) {
                p.sendMessage(ChatColor.GRAY + "  Cost: " + ChatColor.GREEN + "FREE " + ChatColor.GRAY + "("
                        + ChatColor.WHITE + remaining + ChatColor.GRAY + "/" + ChatColor.WHITE + limit
                        + ChatColor.GRAY + " remaining this 12-hour period)");
            } else {
                p.sendMessage(ChatColor.GRAY + "  Cost: " + ChatColor.RED + "$" + cost + ChatColor.GRAY + " (Free repairs used for this period)");
            }

            if (viaAnvil) {
                p.sendMessage(ChatColor.GRAY + "  Shift + right-click the anvil again or type " + ChatColor.GOLD + "/fix"
                        + ChatColor.GRAY + " to confirm.");
            } else {
                p.sendMessage(ChatColor.GRAY + "  Type " + ChatColor.GOLD + "/fix" + ChatColor.GRAY + " again to confirm.");
            }
            p.sendMessage("");

            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.5f);
            fixConfirmations.put(uuid, now);
            return true;
        }

        fixConfirmations.remove(uuid);
        if (fixHand(p)) {
            repairSkipConfirmUntil.put(uuid, now + REPAIR_SKIP_CONFIRM_MS);
        }
        return true;
    }

    public int getUsedFreeRepairs(Player p) {
        RepairData data = getData(p.getUniqueId());
        checkReset(data);
        return data.used;
    }

    public int getRemainingFreeRepairs(Player p) {
        int total = getMaxFreeRepairs(p);
        int used = getUsedFreeRepairs(p);
        return Math.max(0, total - used);
    }

    // --- Internals ---

    private void checkReset(RepairData data) {
        if (System.currentTimeMillis() > data.resetTime) {
            data.used = 0;
            // Reset timer triggers on next interaction, setting a new rolling 12-hour window.
            data.resetTime = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(12);
        }
    }

    private RepairData getData(UUID uuid) {
        return usageMap.computeIfAbsent(uuid, k -> new RepairData());
    }

    private boolean isRepairable(ItemStack item) {
        Material type = item.getType();
        return type.getMaxDurability() > 0 && !type.isBlock();
    }

    private void msg(Player p, String msg) {
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', msg));
    }

    // Simple Data Class (Consider persisting this to Flatfile/MySQL on disable)
    private static class RepairData {
        int used = 0;
        long resetTime = 0;
    }
}
