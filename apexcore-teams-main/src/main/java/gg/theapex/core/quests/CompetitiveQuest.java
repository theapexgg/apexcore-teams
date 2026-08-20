package gg.theapex.core.quests;

import gg.theapex.core.utils.ChatUtil;
import org.bson.Document;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Enhanced Quest system for competitive KitPvP.
 * Supports difficulty levels, monetary rewards, and experience.
 */
public class CompetitiveQuest {

    private final String id;
    /** {@link QuestTemplate} enum name for persistence. */
    private final String templateId;
    private final String name;
    private final String description;
    private final QuestType type;
    private final QuestDifficulty difficulty;
    private final int target;
    private int progress;
    private final double coinReward;
    private final int expReward;
    private final double clanPointReward;
    private final ItemStack itemReward; // Optional
    private final long startTime;
    private final long expiryTime; // For weekly quests
    private boolean rewardClaimed;

    public CompetitiveQuest(String id, String templateId, String name, String description, QuestType type,
                            QuestDifficulty difficulty, int baseTarget, double baseCoinReward,
                            int baseExpReward, double clanPointReward, ItemStack itemReward, long expiryTime) {
        this.id = id;
        this.templateId = templateId;
        this.name = name;
        this.description = description;
        this.type = type;
        this.difficulty = difficulty;
        this.target = (int) (baseTarget * difficulty.getTargetMultiplier());
        // Economy nerf: quest cash reduced 30% (Pass XP untouched).
        this.coinReward = baseCoinReward * difficulty.getRewardMultiplier() * 0.7;
        this.expReward = (int) (baseExpReward * difficulty.getRewardMultiplier());
        this.clanPointReward = clanPointReward;
        this.itemReward = itemReward;
        this.progress = 0;
        this.startTime = System.currentTimeMillis();
        this.expiryTime = expiryTime;
        this.rewardClaimed = false;
    }

    // Getters
    public String getId() {
        return id;
    }

    public String getTemplateId() {
        return templateId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public QuestType getType() {
        return type;
    }

    public QuestDifficulty getDifficulty() {
        return difficulty;
    }

    public int getTarget() {
        return target;
    }

    public int getProgress() {
        return progress;
    }

    public double getCoinReward() {
        return coinReward;
    }

    public int getExpReward() {
        return expReward;
    }

    public double getClanPointReward() {
        return clanPointReward;
    }

    public ItemStack getItemReward() {
        return itemReward;
    }

    public long getStartTime() {
        return startTime;
    }

    public long getExpiryTime() {
        return expiryTime;
    }

    public boolean isRewardClaimed() {
        return rewardClaimed;
    }

    public void setRewardClaimed(boolean rewardClaimed) {
        this.rewardClaimed = rewardClaimed;
    }

    public Document toPersistenceDocument() {
        return new Document("tpl", templateId)
                .append("diff", difficulty.name())
                .append("prg", progress)
                .append("exp", expiryTime)
                .append("clm", rewardClaimed);
    }

    public void addProgress(int amount) {
        this.progress = Math.min(this.progress + amount, this.target);
    }

    public void setProgress(int progress) {
        this.progress = Math.min(progress, this.target);
    }

    public boolean isCompleted() {
        return progress >= target;
    }

    public boolean isExpired() {
        return expiryTime > 0 && System.currentTimeMillis() > expiryTime;
    }

    public int getProgressPercentage() {
        return (int) ((progress / (double) target) * 100);
    }

    /**
     * Compact lore meter — ASCII colons (same idea as {@code BoardTask} outpost meter):
     * difficulty-colored (or green when complete) filled segment, dark gray track.
     */
    public String getProgressBar() {
        return buildProgressMeter(12);
    }

    /**
     * Shorter meter for scoreboards / PlaceholderAPI lines (~8 blocks).
     */
    public String getProgressBarCompact() {
        return buildProgressMeter(8);
    }

    private String buildProgressMeter(int segments) {
        int t = Math.max(1, target);
        final boolean done = isCompleted() || progress >= t;
        int filled;
        if (done) {
            filled = segments;
        } else if (progress <= 0) {
            filled = 0;
        } else {
            filled = (int) Math.floor((progress / (double) t) * segments);
            if (filled == 0) filled = 1;
            if (filled >= segments) filled = segments - 1;
        }

        ChatColor hi = done ? ChatColor.GREEN : difficulty.getColor();
        ChatColor lo = ChatColor.DARK_GRAY;

        StringBuilder sb = new StringBuilder(segments * 3 + 8);
        sb.append(ChatColor.DARK_GRAY).append("\u00BB ");
        if (filled > 0) {
            sb.append(hi);
            for (int i = 0; i < filled; i++) sb.append(':');
        }
        if (filled < segments) {
            sb.append(lo);
            for (int i = filled; i < segments; i++) sb.append(':');
        }
        return sb.toString();
    }

    /**
     * Gets formatted display for GUI
     */
    public String getFormattedProgress() {
        return ChatColor.WHITE + "" + progress + ChatColor.GRAY + "/" + ChatColor.WHITE + target;
    }

    /**
     * Gets time remaining for weekly quests
     */
    public String getTimeRemaining() {
        if (expiryTime <= 0) return "";

        long remaining = expiryTime - System.currentTimeMillis();
        if (remaining <= 0) return ChatColor.RED + "EXPIRED";

        long hours = remaining / (1000 * 60 * 60);
        long minutes = (remaining % (1000 * 60 * 60)) / (1000 * 60);

        if (hours > 24) {
            long days = hours / 24;
            return ChatColor.YELLOW.toString() + days + "d " + (hours % 24) + "h";
        } else if (hours > 0) {
            return ChatColor.YELLOW.toString() + hours + "h " + minutes + "m";
        } else {
            return ChatColor.RED.toString() + minutes + "m";
        }
    }

    /**
     * Lore lines for quest GUI — cash and Pass XP respect streak multiplier; team points and items do not.
     */
    public List<String> getRewardLoreLines(double streakMult) {
        List<String> lines = new ArrayList<>();
        boolean hasAny = false;

        if (coinReward > 0) {
            hasAny = true;
            double coins = coinReward * streakMult;
            String line = "&7 • &a$" + String.format(Locale.US, "%,.0f", coins);
            if (streakMult > 1.0001) {
                line += " &8(&7+$" + String.format(Locale.US, "%,.0f", coinReward)
                        + " &8x &f" + String.format(Locale.US, "%.2f", streakMult) + "&8)";
            }
            lines.add(ChatUtil.color(line));
        }

        if (expReward > 0) {
            hasAny = true;
            int xp = (int) Math.round(expReward * streakMult);
            String line = "&7 • &b" + xp + " Pass XP";
            if (streakMult > 1.0001) {
                line += " &8(&7+" + expReward + " &8x &f" + String.format(Locale.US, "%.2f", streakMult) + "&8)";
            }
            lines.add(ChatUtil.color(line));
        }

        if (clanPointReward > 0) {
            hasAny = true;
            lines.add(ChatUtil.color("&7 • &6" + formatClanPointAmount(clanPointReward) + " Team Points"));
        }

        String itemLabel = formatItemRewardLabel();
        if (itemLabel != null) {
            hasAny = true;
            lines.add(ChatUtil.color("&7 • &d" + itemLabel));
        }

        if (!hasAny) {
            lines.add(ChatUtil.color("&7 • &8None"));
        }
        return lines;
    }

    /** Single-line reward summary for scoreboard / PlaceholderAPI. */
    public String getRewardSummary(double streakMult) {
        List<String> parts = new ArrayList<>();
        if (coinReward > 0) {
            parts.add("&a$" + String.format(Locale.US, "%,.0f", coinReward * streakMult));
        }
        if (expReward > 0) {
            parts.add("&b" + (int) Math.round(expReward * streakMult) + " Pass XP");
        }
        if (clanPointReward > 0) {
            parts.add("&6" + formatClanPointAmount(clanPointReward) + " CP");
        }
        String itemLabel = formatItemRewardLabel();
        if (itemLabel != null) {
            parts.add("&d" + itemLabel);
        }
        if (parts.isEmpty()) {
            return ChatUtil.color("&8None");
        }
        return ChatUtil.color(String.join(ChatUtil.color(" &8| "), parts));
    }

    public String formatItemRewardLabel() {
        if (itemReward == null || itemReward.getType() == Material.AIR) {
            return null;
        }
        ItemStack stack = itemReward;
        String name = stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()
                ? ChatColor.stripColor(stack.getItemMeta().getDisplayName())
                : ChatUtil.formatMaterial(stack.getType().name());

        StringBuilder sb = new StringBuilder();
        sb.append(stack.getAmount()).append("x ").append(name);

        if (stack.getEnchantments() != null && !stack.getEnchantments().isEmpty()) {
            for (Map.Entry<Enchantment, Integer> entry : stack.getEnchantments().entrySet()) {
                sb.append(" &8(").append(formatEnchantName(entry.getKey()))
                        .append(" ").append(toRoman(entry.getValue())).append(')');
            }
        }
        return sb.toString();
    }

    private static String formatEnchantName(Enchantment enchant) {
        if (enchant == null) return "Enchant";
        String key = enchant.getName();
        if (key == null) return "Enchant";
        return ChatUtil.formatMaterial(key);
    }

    private static String toRoman(int level) {
        switch (level) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(level);
        }
    }

    private static String formatClanPointAmount(double points) {
        if (Math.abs(points - Math.rint(points)) < 0.0001) {
            return String.format(Locale.US, "%,.0f", points);
        }
        return String.format(Locale.US, "%,.1f", points);
    }
}


