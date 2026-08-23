package gg.theapex.core.quests;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Quest templates for generating randomized competitive quests.
 * <p>
 * Cash is tuned for combat economy: final payout ≈ base × difficulty.rewardMult × 0.7.
 * Easy ~$80–150, Normal ~$200–400, Hard ~$500–1k, Weekly ~$2–4.5k (before streak).
 * Rank-gated specials require {@code apex.rank.*} and only enter the roll pool for that rank.
 */
public enum QuestTemplate {

    // === EASY (base ~110–170 → ~$80–120) ===
    EASY_KILLS("Rookie Slayer", "Get %d kills", QuestType.KILL_PLAYERS, 5, 140, 35, null, null),
    EASY_FISH("Novice Fisher", "Catch %d fish", QuestType.CATCH_FISH, 10, 110, 30, null, null),
    EASY_MOBS("Mob Hunter", "Kill %d mobs", QuestType.KILL_GRINDING_MOBS, 25, 120, 32, null, null),
    EASY_SILVER("Silvermite Scavenger", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 20, 115, 32, null, null),
    EASY_EVENTS("Event Participant", "Join %d events", QuestType.PARTICIPATE_EVENTS, 2, 160, 35, null, null),
    EASY_COINS("Money Maker", "Earn $%d", QuestType.EARN_COINS, 1500, 130, 30, null, null),
    EASY_DAMAGE("Warmup Damage", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 75, 125, 35, null, null),
    EASY_CRATES("Key Opener", "Open %d crates", QuestType.OPEN_CRATES, 2, 130, 30, null, null),
    EASY_VOTES("Server Supporter", "Vote %d times", QuestType.VOTE_SERVER, 1, 110, 30, createReward(Material.EXP_BOTTLE, 8), null),

    // === NORMAL (base ~220–380 × 1.5 × 0.7 → ~$230–400) ===
    NORMAL_KILLS("Skilled Combatant", "Eliminate %d players", QuestType.KILL_PLAYERS, 15, 280, 45, createReward(Material.GOLDEN_APPLE, 8), null),
    NORMAL_KILLSTREAK("Streak Master", "Achieve %d killstreaks", QuestType.WIN_KILLSTREAKS, 4, 320, 50, null, null),
    NORMAL_BOW("Sharpshooter", "Get %d bow kills", QuestType.BOW_KILLS, 10, 260, 45, null, null),
    NORMAL_CLAN("Team Warrior", "Get %d kills for your team", QuestType.CLAN_KILLS, 20, 340, 55, null, null),
    NORMAL_FISH_SELL("Master Trader", "Sell fish worth $%d", QuestType.SELL_FISH, 12000, 280, 50, null, null),
    NORMAL_STARS("Star Collector", "Collect %d nether stars", QuestType.COLLECT_NETHERSTARS, 40, 290, 40, null, null),
    NORMAL_SILVER("Silver Slayer", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 40, 290, 52, null, null),
    NORMAL_DAMAGE("Damage Dealer", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 200, 300, 50, null, null),
    NORMAL_ENCHANTS("Gear Tuner", "Apply %d custom enchants", QuestType.APPLY_ENCHANTS, 5, 340, 50, createReward(Material.EXP_BOTTLE, 24), null),
    NORMAL_CRATES("Crate Grinder", "Open %d crates", QuestType.OPEN_CRATES, 6, 360, 52, null, null),
    NORMAL_VOTES("Community Regular", "Vote %d times", QuestType.VOTE_SERVER, 3, 300, 45, createReward(Material.GOLDEN_APPLE, 4), null),

    // === HARD (base ~400–750 × 2.0 × 0.7 → ~$560–1050) ===
    HARD_KILLS("Elite Assassin", "Eliminate %d enemies", QuestType.KILL_PLAYERS, 30, 500, 70, createReward(Material.DIAMOND_SWORD, 1, Enchantment.DAMAGE_ALL, 3), null),
    HARD_KILLSTREAKS("Unstoppable", "Achieve %d high killstreaks", QuestType.WIN_KILLSTREAKS, 8, 600, 75, null, null),
    HARD_END_STREAKS("Streak Ender", "End %d enemy killstreaks", QuestType.END_KILLSTREAK, 6, 550, 72, null, null),
    HARD_CLAN_ASSASSIN("Rival Slayer", "Get %d rival team kills", QuestType.CLAN_ASSASSINATION, 12, 700, 85, createReward(Material.NETHER_STAR, 3), null),
    HARD_KOTH("Hill Dominator", "Win %d KOTH events", QuestType.WIN_KOTH, 1, 750, 80, null, null),
    HARD_HARDPOINT("Point Controller", "Win %d Hardpoint events", QuestType.WIN_HARDPOINT, 1, 750, 80, null, null),
    HARD_TOP_3("Champion", "Place top 3 in %d events", QuestType.PLACE_TOP_3, 2, 680, 78, null, null),
    HARD_DAMAGE("Devastator", "Deal %d hearts of damage", QuestType.DEAL_DAMAGE, 400, 620, 75, createReward(Material.GOLDEN_APPLE, 16), null),
    HARD_BOSS_DMG("Boss Breaker", "Deal %d hearts to world bosses", QuestType.DEAL_BOSS_DAMAGE, 150, 650, 80, null, null),
    HARD_STARS("Netherstar Hoarder", "Collect %d nether stars", QuestType.COLLECT_NETHERSTARS, 80, 580, 70, null, null),
    HARD_SILVER("Silver Annihilator", "Kill %d silvermites", QuestType.KILL_SILVERMITES, 80, 580, 70, createReward(Material.GOLDEN_APPLE, 6), null),
    HARD_ENCHANTS("Master Enchanter", "Apply %d custom enchants", QuestType.APPLY_ENCHANTS, 10, 640, 80, createReward(Material.EXP_BOTTLE, 64), null),
    HARD_CRATES("Reward Hunter", "Open %d crates", QuestType.OPEN_CRATES, 10, 560, 72, createReward(Material.GOLDEN_APPLE, 8), null),

    // Rank specials (Hard pool) — only roll if player has the permission
    SPECIAL_VANGUARD_KOTH("Vanguard Crest", "Win %d KOTH as Vanguard", QuestType.WIN_KOTH, 1, 850, 90, createReward(Material.GOLDEN_APPLE, 8), "apex.rank.vanguard"),
    SPECIAL_SERPENT_POINT("Serpent Strike", "Win %d Hardpoint as Serpent", QuestType.WIN_HARDPOINT, 1, 850, 90, createReward(Material.NETHER_STAR, 2), "apex.rank.serpent"),
    SPECIAL_APEX_BOSS("Apex Execution", "Deal %d boss hearts as Apex", QuestType.DEAL_BOSS_DAMAGE, 250, 900, 95, createReward(Material.DIAMOND, 8), "apex.rank.apex"),

    // === WEEKLY (base ~1000–2100 × 3.0 × 0.7 → ~$2.1k–$4.4k) ===
    // Kill / grind / crate / vote templates stay for in-progress persistence but are not re-rolled
    // (2k Team Points was alt-farmable). New weeklies are contested events + completionist.
    WEEKLY_KILLS("Legendary Warrior", "Eliminate %d players this week", QuestType.KILL_PLAYERS, 150, 1400, 250, createReward(Material.DIAMOND_CHESTPLATE, 1, Enchantment.PROTECTION_ENVIRONMENTAL, 4), null),
    WEEKLY_CLAN("Team Champion", "Get %d team kills this week", QuestType.CLAN_KILLS, 100, 1600, 300, createReward(Material.NETHER_STAR, 5), null),
    WEEKLY_DAMAGE("Apex Predator", "Deal %d hearts this week", QuestType.DEAL_DAMAGE, 3500, 1700, 350, null, null),
    WEEKLY_BOSS("Boss Hunter", "Deal %d boss hearts this week", QuestType.DEAL_BOSS_DAMAGE, 800, 1800, 350, null, null),
    WEEKLY_STARS("Star Magnate", "Collect %d stars this week", QuestType.COLLECT_NETHERSTARS, 150, 1500, 250, createReward(Material.NETHER_STAR, 5), null),
    WEEKLY_SILVER("Silvermite Sweep", "Kill %d silvermites this week", QuestType.KILL_SILVERMITES, 200, 1400, 240, null, null),
    WEEKLY_EVENTS("Event Legend", "Join %d events this week", QuestType.PARTICIPATE_EVENTS, 12, 1900, 400, null, null),
    WEEKLY_KOTH("Hill Legend", "Win %d KOTH this week", QuestType.WIN_KOTH, 2, 2000, 400, null, null),
    WEEKLY_HARDPOINT("Point Legend", "Win %d Hardpoint this week", QuestType.WIN_HARDPOINT, 2, 2000, 400, null, null),
    WEEKLY_COINS("Tycoon", "Earn $%d this week", QuestType.EARN_COINS, 50000, 1800, 300, createReward(Material.GOLD_INGOT, 32), null),
    WEEKLY_COMPLETE("Completionist", "Complete %d quests this week", QuestType.COMPLETE_QUESTS, 18, 2100, 500, createReward(Material.DIAMOND, 16), null),
    WEEKLY_VOTES("Apex Ambassador", "Vote %d times this week", QuestType.VOTE_SERVER, 14, 1200, 200, createReward(Material.EMERALD, 16), null),
    WEEKLY_CRATES("Vault Breaker", "Open %d crates this week", QuestType.OPEN_CRATES, 35, 1600, 250, createReward(Material.GOLDEN_APPLE, 16), null),
    WEEKLY_SPECIAL_APEX("Apex Dominion", "Deal %d boss hearts this week", QuestType.DEAL_BOSS_DAMAGE, 1200, 2200, 450, createReward(Material.DIAMOND, 24), "apex.rank.apex");

    private final String name;
    private final String descriptionFormat;
    private final QuestType type;
    private final int baseTarget;
    private final double baseCoinReward;
    private final int baseExpReward;
    private final ItemStack itemReward;
    private final String requiredPermission;

    QuestTemplate(String name, String descriptionFormat, QuestType type, int baseTarget,
                  double baseCoinReward, int baseExpReward, ItemStack itemReward, String requiredPermission) {
        this.name = name;
        this.descriptionFormat = descriptionFormat;
        this.type = type;
        this.baseTarget = baseTarget;
        this.baseCoinReward = baseCoinReward;
        this.baseExpReward = baseExpReward;
        this.itemReward = itemReward;
        this.requiredPermission = requiredPermission;
    }

    public CompetitiveQuest createQuest(QuestDifficulty difficulty, long expiryTime, double clanPointReward) {
        String id = name().toLowerCase() + "_" + System.currentTimeMillis();
        String description = String.format(descriptionFormat,
                (int) (baseTarget * difficulty.getTargetMultiplier()));

        return new CompetitiveQuest(
                id,
                name(),
                name,
                description,
                type,
                difficulty,
                baseTarget,
                baseCoinReward,
                baseExpReward,
                clanPointReward,
                itemReward != null ? itemReward.clone() : null,
                expiryTime
        );
    }

    public CompetitiveQuest restoreFromPersistence(QuestDifficulty difficulty, int progress, long expiryTime,
                                                   double clanPointReward) {
        CompetitiveQuest q = createQuest(difficulty, expiryTime, clanPointReward);
        q.setProgress(Math.min(progress, q.getTarget()));
        return q;
    }

    public static CompetitiveQuest fromPersistenceDocument(org.bson.Document d, double clanPointReward) {
        if (d == null || !d.containsKey("tpl")) return null;
        try {
            QuestTemplate tpl = QuestTemplate.valueOf(d.getString("tpl"));
            QuestDifficulty diff = QuestDifficulty.valueOf(d.getString("diff"));
            long exp = 0L;
            if (d.get("exp") instanceof Number) {
                exp = ((Number) d.get("exp")).longValue();
            }
            int prg = d.getInteger("prg", 0);
            CompetitiveQuest quest = tpl.restoreFromPersistence(diff, prg, exp, clanPointReward);
            // Backward compatibility: absent "clm" means legacy completed quests already rewarded.
            boolean claimed = d.containsKey("clm")
                    ? d.getBoolean("clm", false)
                    : prg >= quest.getTarget();
            quest.setRewardClaimed(claimed);
            return quest;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static ItemStack createReward(Material mat, int amount) {
        return new ItemStack(mat, amount);
    }

    private static ItemStack createReward(Material mat, int amount, Enchantment ench, int level) {
        ItemStack item = new ItemStack(mat, amount);
        item.addUnsafeEnchantment(ench, level);
        return item;
    }

    public static QuestTemplate[] getTemplates(QuestDifficulty difficulty) {
        switch (difficulty) {
            case EASY:
                return new QuestTemplate[]{EASY_KILLS, EASY_FISH, EASY_MOBS, EASY_SILVER, EASY_EVENTS, EASY_COINS,
                        EASY_DAMAGE, EASY_CRATES, EASY_VOTES};
            case NORMAL:
                return new QuestTemplate[]{NORMAL_KILLS, NORMAL_KILLSTREAK, NORMAL_BOW, NORMAL_CLAN,
                        NORMAL_FISH_SELL, NORMAL_STARS, NORMAL_SILVER, NORMAL_DAMAGE, NORMAL_ENCHANTS, NORMAL_CRATES, NORMAL_VOTES};
            case HARD:
                return new QuestTemplate[]{HARD_KILLS, HARD_KILLSTREAKS, HARD_END_STREAKS, HARD_CLAN_ASSASSIN,
                        HARD_KOTH, HARD_HARDPOINT, HARD_TOP_3, HARD_DAMAGE, HARD_BOSS_DMG, HARD_STARS, HARD_SILVER,
                        HARD_ENCHANTS, HARD_CRATES, SPECIAL_VANGUARD_KOTH, SPECIAL_SERPENT_POINT, SPECIAL_APEX_BOSS};
            case WEEKLY:
                return new QuestTemplate[]{WEEKLY_EVENTS, WEEKLY_KOTH, WEEKLY_HARDPOINT, WEEKLY_BOSS,
                        WEEKLY_COMPLETE, WEEKLY_SPECIAL_APEX};
            default:
                return new QuestTemplate[]{EASY_KILLS};
        }
    }

    public static boolean isClanGated(QuestType type) {
        return type == QuestType.CLAN_KILLS || type == QuestType.CLAN_ASSASSINATION;
    }

    public boolean canReceive(Player player) {
        if (requiredPermission == null || requiredPermission.isEmpty()) return true;
        return player != null && player.hasPermission(requiredPermission);
    }

    public boolean isRankGated() {
        return requiredPermission != null && !requiredPermission.isEmpty();
    }

    public String getRequiredPermission() {
        return requiredPermission;
    }

    public static QuestTemplate getRandom(QuestDifficulty difficulty) {
        return getRandom(difficulty, null, true);
    }

    public static QuestTemplate getRandom(QuestDifficulty difficulty, boolean inClan) {
        return getRandom(difficulty, null, inClan);
    }

    public static QuestTemplate getRandom(QuestDifficulty difficulty, Player player, boolean inClan) {
        QuestTemplate[] all = getTemplates(difficulty);
        List<QuestTemplate> pool = new ArrayList<>();
        for (QuestTemplate tpl : all) {
            if (!inClan && isClanGated(tpl.getType())) continue;
            if (!tpl.canReceive(player)) continue;
            pool.add(tpl);
        }
        if (pool.isEmpty()) {
            for (QuestTemplate tpl : all) {
                if (isClanGated(tpl.getType())) continue;
                if (tpl.isRankGated()) continue;
                pool.add(tpl);
            }
        }
        if (pool.isEmpty()) {
            return all[ThreadLocalRandom.current().nextInt(all.length)];
        }
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    public String getName() { return name; }

    public QuestType getType() { return type; }
}
