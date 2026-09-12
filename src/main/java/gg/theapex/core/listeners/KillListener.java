package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.DeathRespawnUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.StatTrakKillMessages;
import gg.theapex.core.utils.VanillaXpUtil;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.projectiles.ProjectileSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class KillListener implements Listener {

    private final ApexCore plugin;
    private final Map<UUID, Map<UUID, AssistRecord>> assistMap = new ConcurrentHashMap<>();
    /** Players who already earned one WIN_KILLSTREAKS tick this life (first reach of 5). */
    private final Set<UUID> killStreakQuestCredited = ConcurrentHashMap.newKeySet();
    /**
     * Dedup guard: 1.8 can fire PlayerDeathEvent twice for one death when setHealth(0)
     * races a damage kill (combat-log, jail, admin kill). One entry per victim death;
     * repeats inside the window are dropped so kill messages/rewards never double up.
     */
    private final Map<UUID, Long> recentlyProcessedDeaths = new ConcurrentHashMap<>();
    private static final long DEATH_DEDUP_WINDOW_MS = 1000L;

    public KillListener(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::cleanupAssistMap, 600L, 600L);
    }

    // ─────────────────────────────────────────────
    // DAMAGE TRACKING (for assists + fallback killer)
    // ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;

        assistMap.computeIfAbsent(victim.getUniqueId(), k -> new ConcurrentHashMap<>())
                .compute(attacker.getUniqueId(), (uuid, rec) -> {
                    if (rec == null) return new AssistRecord(event.getFinalDamage(), System.currentTimeMillis());
                    rec.totalDamage += event.getFinalDamage();
                    rec.lastHitAt = System.currentTimeMillis();
                    return rec;
                });
    }

    private Player resolveAttacker(Object damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) {
            ProjectileSource src = ((Projectile) damager).getShooter();
            if (src instanceof Player) return (Player) src;
        }
        return null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        assistMap.remove(uuid);
        killStreakQuestCredited.remove(uuid);
        recentlyProcessedDeaths.remove(uuid);
        if (plugin.getKillFarmGuard() != null) {
            plugin.getKillFarmGuard().onPlayerQuit(uuid);
        }
    }

    // ─────────────────────────────────────────────
    // DEATH HANDLER
    // ─────────────────────────────────────────────

    /**
     * Stamp minigame deaths at LOWEST while the victim is still on the roster.
     * Red Rover (and similar) can endEvent/leaveEvent at NORMAL on the wiping kill,
     * which would otherwise miss KillListener's HIGHEST sandbox and reset KS.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void stampMinigameDeath(PlayerDeathEvent event) {
        EventManager em = plugin.getEventManager();
        if (em == null) return;
        Player victim = event.getEntity();
        if (em.isPlayerInEvent(victim)) {
            em.markMinigameDeath(victim);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();

        // Drop duplicate PlayerDeathEvents for the same death (see recentlyProcessedDeaths).
        long now = System.currentTimeMillis();
        Long lastProcessed = recentlyProcessedDeaths.put(victim.getUniqueId(), now);
        if (lastProcessed != null && (now - lastProcessed) < DEATH_DEDUP_WINDOW_MS) {
            event.setDeathMessage(null);
            return;
        }

        Player killer = resolveDeathKiller(victim);
        int victimStreakBeforeDeath = plugin.getPlayerDataManager() != null
                ? plugin.getPlayerDataManager().getStreak(victim.getUniqueId())
                : 0;

        event.setDeathMessage(null);
        event.setDroppedExp(0);
        event.setKeepLevel(true);

        // ── TARGET EVENT HOOK ────────────────────────────────
        // Must run before the event guard so handleTargetDeath clears currentTarget
        // before the victim respawns at spawn (which would otherwise trigger the
        // safezone-cancel branch and cause an immediate 10-second retry).
        if (plugin.getTargetEventManager() != null
                && plugin.getTargetEventManager().isActive()
                && plugin.getTargetEventManager().isTarget(victim)) {
            plugin.getTargetEventManager().handleTargetDeath(victim, killer);
        }
        // ─────────────────────────────────────────────────────

        // ── EVENT GUARD ──────────────────────────────────────
        // Mini-game deaths are fully sandboxed: no stats, no killstreak,
        // no lightning, no drops. Each event class handles its own logic.
        // LMS and live Hunger Games keep ground bags.
        EventManager em = plugin.getEventManager();
        boolean lmsDeath = em != null && em.isEventRunning() && em.isServerLmsEvent() && em.isMinigameDeath(victim);
        boolean hgDeath = em != null && em.isLiveHungerGames() && em.isMinigameDeath(victim);
        if (em != null && em.isMinigameDeath(victim)) {
            if (!lmsDeath && !hgDeath) {
                event.getDrops().clear();
            }
            event.setKeepLevel(true);
            if (plugin.getKillDeathHistoryManager() != null) {
                plugin.getKillDeathHistoryManager().logDeath(victim, killer, "EVENT", false, victimStreakBeforeDeath, -1);
            }
            assistMap.remove(victim.getUniqueId());
            return;
        }
        // ─────────────────────────────────────────────────────

        // ── DUEL GUARD ───────────────────────────────────────
        // Duel fight deaths are fully sandboxed: no stats, killstreak, lightning, or KitPvP broadcast.
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isActiveFightDeath(victim, killer)) {
            event.getDrops().clear();
            if (plugin.getKillDeathHistoryManager() != null) {
                plugin.getKillDeathHistoryManager().logDeath(victim, killer, "DUEL", false, victimStreakBeforeDeath, -1);
            }
            assistMap.remove(victim.getUniqueId());
            return;
        }
        if (plugin.getWagerManager() != null && plugin.getWagerManager().isInWager(victim)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            if (plugin.getKillDeathHistoryManager() != null) {
                plugin.getKillDeathHistoryManager().logDeath(victim, killer, "RANKED", false, victimStreakBeforeDeath, -1);
            }
            assistMap.remove(victim.getUniqueId());
            return;
        }
        if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(victim)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            if (plugin.getKillDeathHistoryManager() != null) {
                plugin.getKillDeathHistoryManager().logDeath(victim, killer, "SERIES", false, victimStreakBeforeDeath, -1);
            }
            assistMap.remove(victim.getUniqueId());
            return;
        }
        if (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                && plugin.getClanWarManager().getFights().isInFight(victim)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            if (plugin.getKillDeathHistoryManager() != null) {
                plugin.getKillDeathHistoryManager().logDeath(victim, killer, "CLANWAR", false, victimStreakBeforeDeath, -1);
            }
            assistMap.remove(victim.getUniqueId());
            return;
        }
        // ─────────────────────────────────────────────────────

        // Lightning effect at death location (visual only — no fire/damage)
        // Only runs for live KitPvP deaths, not mini-game deaths or combat-log quit.
        boolean combatLogDeath = plugin.getCombatManager() != null
                && plugin.getCombatManager().isCombatLogDeath(victim);
        if (!combatLogDeath && victim.getWorld() != null) {
            victim.getWorld().strikeLightningEffect(victim.getLocation());
        }
        // ─────────────────────────────────────────────────────

        boolean inDuel = plugin.getDuelManager() != null
                && (plugin.getDuelManager().isActiveFightDeath(victim, killer)
                || plugin.getDuelManager().isDuelBusy(victim)
                || (killer != null && plugin.getDuelManager().isDuelBusy(killer)));
        boolean inTournament = plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(victim);

        if (!inDuel && !inTournament) {
            handleExperiencePreserve(victim, event);
            handleVictim(victim);
            if (plugin.getMobCoinManager() != null) {
                plugin.getMobCoinManager().applyDeathPenalty(victim);
            }
        }

        int statTrakKills = -1;
        boolean countKill = false;
        double killerMoney = 0;
        if (killer != null && !killer.equals(victim)) {
            if (!inDuel && !inTournament) {
                countKill = plugin.getKillFarmGuard() == null
                        || plugin.getKillFarmGuard().shouldCountKill(killer, victim);

                if (countKill) {
                    handleKillerStats(killer);
                    int flatVanillaXp = handleVanillaKillRewards(killer);
                    handleCustomDrops(killer, event);
                    killerMoney = handleImmediateRewards(killer, victim);
                    handleDeathTax(killer, victim);
                    handleAssistPayout(killer, victim, killerMoney, flatVanillaXp);
                    statTrakKills = handleStatTrakAndSetBonuses(killer, victim, killerMoney, true);
                    if (plugin.getSetBonusManager() != null) {
                        plugin.getSetBonusManager().tryProcKillEffect(killer);
                    }
                    if (plugin.getKillFarmGuard() != null) {
                        plugin.getKillFarmGuard().recordCountedKill(killer.getUniqueId(), victim.getUniqueId());
                    }
                    if (plugin.getAnalyticsManager() != null) {
                        plugin.getAnalyticsManager().recordCountedKill(killer.getUniqueId());
                    }
                } else {
                    statTrakKills = handleStatTrakAndSetBonuses(killer, victim, 0, false);
                }
            } else {
                statTrakKills = handleStatTrakAndSetBonuses(killer, victim, 0, false);
            }
        }

        if (plugin.getKillDeathHistoryManager() != null) {
            String context = inTournament ? "TOURNAMENT" : (inDuel ? "DUEL" : "KITPVP");
            plugin.getKillDeathHistoryManager().logDeath(victim, killer, context, countKill, victimStreakBeforeDeath, statTrakKills);
        }

        broadcastKillMessage(victim, killer, statTrakKills, killerMoney);
        event.setDeathMessage(null);

        if (countKill && !inDuel && killer != null && !killer.equals(victim) && victimStreakBeforeDeath >= 5) {
            String streakFormatted = victimStreakBeforeDeath >= 1000
                    ? ChatColor.RED + "" + ChatColor.BOLD + victimStreakBeforeDeath
                    : ChatColor.YELLOW + "" + victimStreakBeforeDeath;
            Bukkit.broadcastMessage(ApexTheme.prefix(
                    "&f" + killer.getName() + " &7ended &f" + victim.getName()
                            + "&7's " + streakFormatted + ChatColor.GRAY + " killstreak."));
        }

        if (countKill && !inDuel && killer != null && !killer.equals(victim) && plugin.getCompetitiveQuestManager() != null) {
            if (victimStreakBeforeDeath >= 5) {
                plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.END_KILLSTREAK, 1);
            }
            tryClanAssassinationQuest(killer, victim);
        }

        // Team Challenges reuse the same anti-farm countKill gate — no new kill-path queries.
        if (countKill && !inDuel && killer != null && !killer.equals(victim)
                && plugin.getTeamChallengeManager() != null) {
            plugin.getTeamChallengeManager().onEligibleKill(killer, victim);
        }

        assistMap.remove(victim.getUniqueId());
    }

    /** Ensures nearby clients receive the death-fall pose (status packet). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathPose(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        boolean combatLog = plugin.getCombatManager() != null && plugin.getCombatManager().isCombatLogDeath(victim);
        if (combatLog || !victim.isOnline()) {
            // Combat-log / already disconnecting: skip fall pose (duplicate deaths would hang a corpse).
            return;
        }
        DeathRespawnUtil.playDeathAnimation(plugin, victim);
    }

    // ─────────────────────────────────────────────
    // FALLBACK KILLER RESOLUTION
    // ─────────────────────────────────────────────

    /** Same killer credit as {@link #onPlayerDeath}: vanilla killer, then assist fallback. */
    public Player resolveDeathKiller(Player victim) {
        Player killer = victim.getKiller();
        if (killer == null) killer = resolveKillerFromAssists(victim);
        return killer;
    }

    private Player resolveKillerFromAssists(Player victim) {
        Map<UUID, AssistRecord> attackers = assistMap.get(victim.getUniqueId());
        if (attackers == null || attackers.isEmpty()) return null;

        long now = System.currentTimeMillis();
        UUID bestId = null;
        long bestTime = 0;

        for (Map.Entry<UUID, AssistRecord> entry : attackers.entrySet()) {
            AssistRecord rec = entry.getValue();
            if ((now - rec.lastHitAt) < 15000 && rec.lastHitAt > bestTime) {
                // Only count if this attacker is still online
                Player candidate = Bukkit.getPlayer(entry.getKey());
                if (candidate != null && candidate.isOnline()) {
                    bestTime = rec.lastHitAt;
                    bestId = entry.getKey();
                }
            }
        }
        return bestId != null ? Bukkit.getPlayer(bestId) : null;
    }

    // ─────────────────────────────────────────────
    // VANILLA XP — preserve on death, grant on kill
    // ─────────────────────────────────────────────

    private void handleExperiencePreserve(Player victim, PlayerDeathEvent event) {
        event.setDroppedExp(0);
        event.setKeepLevel(plugin.getConfig().getBoolean("vanilla-xp.death-keep-xp", true));
    }

    private int handleVanillaKillRewards(Player killer) {
        int min = plugin.getConfig().getInt("vanilla-xp.pvp-kill.flat-min", 5);
        int max = plugin.getConfig().getInt("vanilla-xp.pvp-kill.flat-max", 12);
        return VanillaXpUtil.award(plugin, killer, min, max);
    }

    private void maybeDropKillExpBottles(Player killer, PlayerDeathEvent event) {
        if (!VanillaXpUtil.isEnabled(plugin)) return;

        double chance = plugin.getConfig().getDouble("vanilla-xp.pvp-kill.exp-bottle-chance",
                plugin.getConfig().getDouble("progression-xp.kill-exp-bottle-chance", 0.2));
        if (chance <= 0 || ThreadLocalRandom.current().nextDouble() >= chance) return;

        int min = plugin.getConfig().getInt("vanilla-xp.pvp-kill.exp-bottle-min",
                plugin.getConfig().getInt("progression-xp.kill-exp-bottle-min", 2));
        int max = plugin.getConfig().getInt("vanilla-xp.pvp-kill.exp-bottle-max",
                plugin.getConfig().getInt("progression-xp.kill-exp-bottle-max", 4));
        if (max < min) max = min;
        int count = min >= max ? min : min + ThreadLocalRandom.current().nextInt(max - min + 1);
        if (count <= 0) return;

        event.getDrops().add(StackableItemUtil.createVanillaStack(Material.EXP_BOTTLE, count));
    }

    // ─────────────────────────────────────────────
    // VICTIM HANDLING
    // ─────────────────────────────────────────────

    private void handleVictim(Player victim) {
        if (plugin.getPlayerDataManager() == null) return;
        killStreakQuestCredited.remove(victim.getUniqueId());
        plugin.getPlayerDataManager().addDeath(victim);
        plugin.getPlayerDataManager().setLastLocation(victim.getUniqueId(), victim.getLocation());
    }

    // ─────────────────────────────────────────────
    // KILLER STATS + BATTLE PASS
    // ─────────────────────────────────────────────

    private void handleKillerStats(Player killer) {
        if (plugin.getPlayerDataManager() == null) return;

        plugin.getPlayerDataManager().addKill(killer);

        int minXp = plugin.getConfig().getInt("progression-xp.kill-min", 10);
        int maxXp = plugin.getConfig().getInt("progression-xp.kill-max", 18);
        if (maxXp < minXp) {
            maxXp = minXp;
        }
        int passXp = ThreadLocalRandom.current().nextInt(minXp, maxXp + 1);

        PlayerData killerData = plugin.getPlayerDataManager().getData(killer);
        if (killerData != null) {
            int streak = killerData.getCurrentStreak();
            if (streak == 5 && plugin.getCompetitiveQuestManager() != null
                    && killStreakQuestCredited.add(killer.getUniqueId())) {
                plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.WIN_KILLSTREAKS, 1);
            }
            int streakEvery = Math.max(1, plugin.getConfig().getInt("progression-xp.streak-bonus-every", 5));
            int streakBonus = Math.max(0, plugin.getConfig().getInt("progression-xp.streak-bonus-amount", 50));
            if (streak > 0 && streak % streakEvery == 0 && streakBonus > 0) {
                passXp += streakBonus;
                killer.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        "&6&lSTREAK BONUS! &e+" + streakBonus + " Battle Pass XP"));
            }
            handleKillstreakMilestones(killer, streak);
            awardTeamTokensForKillstreak(killer, streak);
            plugin.getPlayerDataManager().grantProfileXp(killer, passXp);
        }

        plugin.getPlayerDataManager().addApexXp(killer, passXp);
    }

    /**
     * Team Tokens at high streak milestones (100–1000 step 100).
     * Only reachable via counted KitPvP kills ({@code handleKillerStats}).
     */
    private void awardTeamTokensForKillstreak(Player killer, int streak) {
        if (killer == null || streak < 100 || streak > 1000 || streak % 100 != 0) return;
        if (plugin.getTeamTokenManager() == null || plugin.getClanManager() == null) return;

        Clan clan = plugin.getClanManager().getClanByPlayer(killer);
        if (clan == null) return;

        int amount = plugin.getConfig().getInt("team-tokens.streak-milestones." + streak, 0);
        if (amount <= 0) return;

        plugin.getTeamTokenManager().award(
                clan, amount, "streak-" + streak, killer.getName(), streak + " killstreak");
    }

    // ─────────────────────────────────────────────
    // CUSTOM DROPS (grind star + crate key)
    // ─────────────────────────────────────────────

    private void handleCustomDrops(Player killer, PlayerDeathEvent event) {
        if (plugin.getGrindingMobManager() != null && ThreadLocalRandom.current().nextInt(100) < 7) {
            boolean alreadyStar = false;
            for (ItemStack drop : event.getDrops()) {
                if (plugin.getGrindingMobManager().isGrindNetherStar(drop)) {
                    alreadyStar = true;
                    break;
                }
            }
            if (!alreadyStar) {
                event.getDrops().add(plugin.getGrindingMobManager().createGrindNetherStarReward(1));
            }
        }

        if (plugin.getCrateManager() != null && ThreadLocalRandom.current().nextInt(100) < 3) {
            plugin.getCrateManager().giveKey(killer, "kill", 1);
        }

        maybeDropKillExpBottles(killer, event);
    }

    // ─────────────────────────────────────────────
    // DEATH TAX (dollar sink — half burned, half to killer)
    // ─────────────────────────────────────────────

    private void handleDeathTax(Player killer, Player victim) {
        if (plugin.getEconomyManager() == null || killer == null || victim == null) return;
        // Config 0 = disabled — players keep money on death.
        double percent = plugin.getConfig().getDouble("economy.death-tax-percent", 0D);
        if (percent <= 0D) return;
        if (percent > 100D) percent = 100D;

        double balance = plugin.getEconomyManager().getBalance(victim);
        if (balance <= 0D) return;

        double tax = balance * (percent / 100.0D);
        double maxTax = plugin.getConfig().getDouble("economy.death-tax-max", 2500.0D);
        if (maxTax > 0D && tax > maxTax) tax = maxTax;
        if (!Double.isFinite(tax) || tax < 0.01D) return;

        if (!plugin.getEconomyManager().withdraw(victim, tax)) return;

        double killerShare = plugin.getConfig().getDouble("economy.death-tax-killer-share", 0.5D);
        if (killerShare < 0D) killerShare = 0D;
        if (killerShare > 1D) killerShare = 1D;
        double toKiller = tax * killerShare;
        // Remainder is burned (not deposited) — intentional sink.
        if (toKiller > 0D) {
            plugin.getEconomyManager().deposit(killer, toKiller);
        }
    }

    // ─────────────────────────────────────────────
    // IMMEDIATE REWARDS (coins + clan + quest)
    // ─────────────────────────────────────────────

    private double handleImmediateRewards(Player killer, Player victim) {
        double min = plugin.getConfig().getDouble("economy.min-reward", 20.0);
        double max = plugin.getConfig().getDouble("economy.max-reward", 20.0);
        double reward;
        if (max <= min) {
            reward = min;
        } else {
            // Java 8: bounded double via [0,1)
            reward = min + (max - min) * ThreadLocalRandom.current().nextDouble();
        }
        if (killer.hasPermission("apex.rank.apex")) reward *= 1.25;

        if (plugin.getOutpostManager() != null) {
            double coinBoost = plugin.getOutpostManager().getCoinBoost(killer);
            if (coinBoost > 0) reward *= (1.0 + coinBoost / 100.0);
        }

        if (plugin.getKillMoneyBoosterManager() != null
                && plugin.getKillMoneyBoosterManager().isActive(killer)) {
            reward *= 2.0;
        }

        if (plugin.getEconomyManager() != null) plugin.getEconomyManager().deposit(killer, reward);

        if (plugin.getClanManager() != null) {
            Clan kClan = plugin.getClanManager().getClanByPlayer(killer);
            if (kClan != null) {
                Clan vClan = plugin.getClanManager().getClanByPlayer(victim);
                if (vClan == null || vClan != kClan) {
                    kClan.addKill();
                    plugin.getClanManager().saveClanDeferred(kClan);
                }
            }
        }

        applyCompetitiveQuestKillRewards(killer, victim);

        if (plugin.getMobCoinManager() != null) {
            plugin.getMobCoinManager().awardPvpKillMobCoins(killer);
        }

        return reward;
    }

    private void applyCompetitiveQuestKillRewards(Player killer, Player victim) {
        if (plugin.getCompetitiveQuestManager() == null) return;
        plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.KILL_PLAYERS, 1);
        if (wasBowKill(victim, killer)) {
            plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.BOW_KILLS, 1);
        }
        if (plugin.getClanManager() != null) {
            Clan kClan = plugin.getClanManager().getClanByPlayer(killer);
            if (kClan != null) {
                plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.CLAN_KILLS, 1);
            }
        }
        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().addClanMissionKillProgress(killer);
        }
    }

    private boolean wasBowKill(Player victim, Player killer) {
        EntityDamageEvent d = victim.getLastDamageCause();
        if (!(d instanceof EntityDamageByEntityEvent)) return false;
        EntityDamageByEntityEvent ed = (EntityDamageByEntityEvent) d;
        if (!(ed.getDamager() instanceof Arrow)) return false;
        ProjectileSource s = ((Arrow) ed.getDamager()).getShooter();
        return s instanceof Player && killer.equals(s);
    }

    private void tryClanAssassinationQuest(Player killer, Player victim) {
        if (plugin.getClanManager() == null || plugin.getCompetitiveQuestManager() == null) return;
        Clan killerClan = plugin.getClanManager().getClanByPlayer(killer);
        Clan victimClan = plugin.getClanManager().getClanByPlayer(victim);
        if (killerClan == null || victimClan == null) return;
        if (killerClan.getId().equals(victimClan.getId())) return;
        plugin.getCompetitiveQuestManager().addProgress(killer, QuestType.CLAN_ASSASSINATION, 1);
    }

    // ─────────────────────────────────────────────
    // ASSIST PAYOUT (33% of killer reward)
    // ─────────────────────────────────────────────

    private void handleAssistPayout(Player killer, Player victim, double killerMoney, int flatVanillaXp) {
        Map<UUID, AssistRecord> attackers = assistMap.get(victim.getUniqueId());
        if (attackers == null || plugin.getEconomyManager() == null) return;

        double assistPercent = plugin.getConfig().getDouble("vanilla-xp.pvp-kill.assist-percent", 0.25);
        long now = System.currentTimeMillis();
        attackers.forEach((id, rec) -> {
            if (id.equals(killer.getUniqueId()) || (now - rec.lastHitAt) > 15000) return;
            Player assister = Bukkit.getPlayer(id);
            if (assister != null && assister.isOnline()) {
                double assistReward = killerMoney * 0.33;
                plugin.getEconomyManager().deposit(assister, assistReward);
                if (plugin.getPlayerDataManager() != null) {
                    plugin.getPlayerDataManager().addAssist(assister);
                }
                assister.sendMessage(ApexTheme.prefix(
                        "&7Assist &8· &a+$" + String.format("%.2f", assistReward)));

                if (flatVanillaXp > 0 && assistPercent > 0) {
                    int assistXp = Math.max(1, (int) Math.round(flatVanillaXp * assistPercent));
                    VanillaXpUtil.awardFlat(plugin, assister, assistXp);
                }
            }
        });
    }

    // ─────────────────────────────────────────────
    // STATTRAK + SET BONUSES
    // ─────────────────────────────────────────────

    private int handleStatTrakAndSetBonuses(Player killer, Player victim, double baseReward, boolean applyEconomyBonuses) {
        ItemStack weapon = killer.getItemInHand();
        int updatedStatTrakKills = -1;

        if (weapon != null && plugin.getItemManager().hasStatTrak(weapon)) {
            plugin.getItemManager().incrementStatTrak(weapon, victim.getName());
            Bukkit.getScheduler().runTask(plugin, killer::updateInventory);
            updatedStatTrakKills = plugin.getItemManager().getStatTrakKillCount(weapon);

            if (updatedStatTrakKills > 0) {
                int kills = updatedStatTrakKills;
                if (kills == 10 || kills == 25 || kills == 50 || kills == 100
                        || kills == 250 || kills == 500 || kills == 1000) {
                    ItemMeta updatedMeta = weapon.getItemMeta();
                    String weaponName = updatedMeta != null && updatedMeta.hasDisplayName()
                            ? ChatColor.stripColor(updatedMeta.getDisplayName())
                            : weapon.getType().name().replace("_", " ").toLowerCase();

                    Bukkit.broadcastMessage(ChatColor.GOLD + "" + ChatColor.BOLD +
                            ChatColor.YELLOW + killer.getName() +
                            ChatColor.GRAY + " reached " + ChatColor.GOLD + kills + " kills " +
                            ChatColor.GRAY + "with their " + ChatColor.WHITE + weaponName + ChatColor.GRAY + "!");
                    killer.playSound(killer.getLocation(), org.bukkit.Sound.LEVEL_UP, 1f, 2f);
                }
            }
        }

        // BARBOSSA set bonus: double coin reward (does not stack with the 2x kill-money booster)
        boolean boosterActive = plugin.getKillMoneyBoosterManager() != null
                && plugin.getKillMoneyBoosterManager().isActive(killer);
        if (applyEconomyBonuses && !boosterActive && plugin.getSetBonusManager() != null
                && plugin.getEconomyManager() != null) {
            SetBonus set = plugin.getSetBonusManager().getActiveSet(killer);
            if (set == SetBonus.BARBOSSA) {
                plugin.getEconomyManager().deposit(killer, baseReward);
                double effectivePercent = plugin.getSetBonusManager().getEffectivePercentBonus(killer);
                double extraUpgradePercent = Math.max(0.0D, effectivePercent - set.getBasePercentPoints());
                if (extraUpgradePercent > 0.0D) {
                    plugin.getEconomyManager().deposit(killer, baseReward * (extraUpgradePercent / 100.0D));
                }
                killer.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "[BARBOSSA] " +
                        ChatColor.YELLOW + "Doubled coin reward!");
            }
        }
        return updatedStatTrakKills;
    }

    private String resolveKillWeaponName(Player killer) {
        ItemStack weapon = killer.getItemInHand();
        if (weapon == null || weapon.getType() == null) return "fists";
        if (weapon.hasItemMeta() && weapon.getItemMeta().hasDisplayName()) {
            return ChatColor.stripColor(weapon.getItemMeta().getDisplayName());
        }
        return weapon.getType().name().toLowerCase().replace('_', ' ');
    }

    // ─────────────────────────────────────────────────────────────
    // KILLSTREAK MILESTONE TABLE  (Season 2)
    // ─────────────────────────────────────────────────────────────
    // Milestone set used for exact matches; post-1000 every 100 handled below.
    private static final java.util.Set<Integer> STREAK_MILESTONES = new java.util.LinkedHashSet<>(
            java.util.Arrays.asList(5, 10, 25, 50, 75, 100, 150, 200, 300, 500, 750, 1000));

    private void handleKillstreakMilestones(Player killer, int streak) {
        if (streak <= 0) return;

        boolean isMilestone = STREAK_MILESTONES.contains(streak)
                || (streak > 1000 && streak % 100 == 0);
        if (!isMilestone) return;

        double cash = 0;
        int killKeys = 0;
        String[] tagIds = null;
        boolean autoBounty = false;

        switch (streak) {
            case 5:    cash = 200;   killKeys = 0; break;
            case 10:   cash = 500;   killKeys = 1; break;
            case 25:   cash = 1_500; killKeys = 1; break;
            case 50:   cash = 3_000; killKeys = 1; autoBounty = true; break;
            case 75:   cash = 5_000; killKeys = 1; break;
            case 100:  cash = 5_000; killKeys = 1; tagIds = new String[]{"sugar"}; break;
            case 150:  cash = 5_000; killKeys = 1; break;
            case 200:  cash = 5_000; killKeys = 2; break;
            case 300:  cash = 5_000; killKeys = 2; break;
            case 500:  cash = 5_000; killKeys = 3; tagIds = new String[]{"ez"}; break;
            case 750:  cash = 5_000; killKeys = 3; break;
            case 1000: cash = 5_000; killKeys = 3; tagIds = new String[]{"67", "hof2"}; break;
            default:
                if (streak > 1000 && streak % 100 == 0) { cash = 5_000; killKeys = 1; }
                break;
        }

        // Award cash
        if (cash > 0 && plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(killer, cash);
        }

        // Award kill keys
        if (killKeys > 0 && plugin.getCrateManager() != null) {
            plugin.getCrateManager().giveKey(killer, "kill", killKeys);
        }

        // Auto-bounty at 50 ($500 server-funded, no tax)
        if (autoBounty && plugin.getBountyManager() != null) {
            plugin.getBountyManager().addServerBounty(killer, 500.0, false);
        }

        // Tag grants
        if (tagIds != null && plugin.getChatTagManager() != null) {
            for (String tagId : tagIds) {
                plugin.getChatTagManager().unlockTagViaVoucher(killer, tagId);
            }
        }

        broadcastStreak(killer, streak, cash, killKeys, autoBounty, tagIds);

        StringBuilder rewardLine = new StringBuilder();
        rewardLine.append(ApexTheme.prefix("&7Streak reward: "));
        if (cash > 0) rewardLine.append(ChatColor.GREEN).append("$").append(String.format("%.0f", cash));
        if (killKeys > 0) rewardLine.append(ChatColor.GRAY).append(" + ")
                .append(ChatColor.YELLOW).append(killKeys).append("x Kill Key").append(killKeys > 1 ? "s" : "");
        if (autoBounty) rewardLine.append(ChatColor.GRAY).append(" + ").append(ChatColor.RED).append("$500 Bounty placed on you!");
        if (tagIds != null) rewardLine.append(ChatColor.GRAY).append(" + ").append(ChatColor.AQUA).append("Tag(s) unlocked!");
        killer.sendMessage(rewardLine.toString());
        killer.playSound(killer.getLocation(), org.bukkit.Sound.LEVEL_UP, 0.9f, 1.65f);
    }

    private void broadcastKillMessage(Player victim, Player killer, int statTrakKills, double killerMoney) {
        if (plugin.getDuelManager() != null
                && (plugin.getDuelManager().isDuelBusy(victim)
                || (killer != null && plugin.getDuelManager().isDuelBusy(killer)))) {
            return;
        }
        if (plugin.getTournamentManager() != null
                && (plugin.getTournamentManager().isInActiveMatch(victim)
                || (killer != null && plugin.getTournamentManager().isInActiveMatch(killer)))) {
            return;
        }
        if (killer != null && !killer.equals(victim)) {
            if (killerMoney > 0) {
                String template = plugin.getConfig().getString("economy.kill-message",
                        "&6&l» &7You killed &e%victim% &7and received &a$%amount%&7.");
                killer.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        template
                                .replace("%victim%", victim.getName())
                                .replace("%amount%", String.format("%.2f", killerMoney))));
            }
            if (statTrakKills > 0) {
                StatTrakKillMessages.broadcast(victim, killer, killer.getItemInHand(), statTrakKills);
            } else {
                String feed;
                if (wasBowKill(victim, killer)) {
                    feed = ApexTheme.prefix("&f" + killer.getName() + " &7shot &f" + victim.getName() + "&7.");
                } else {
                    feed = ApexTheme.prefix("&f" + killer.getName() + " &7killed &f" + victim.getName()
                            + " &7with &f" + resolveKillWeaponName(killer) + "&7.");
                }
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!online.equals(killer)) {
                        online.sendMessage(feed);
                    }
                }
                Bukkit.getConsoleSender().sendMessage(feed);
            }
        } else {
            Bukkit.broadcastMessage(ApexTheme.prefix("&f" + victim.getName() + " &7died."));
        }
    }

    private void broadcastStreak(Player killer, int streak, double cash, int killKeys,
                                 boolean autoBounty, String[] tagIds) {
        StringBuilder hover = new StringBuilder("&7Milestone reward");
        if (cash > 0) hover.append("\n&a+$").append(String.format("%.0f", cash));
        if (killKeys > 0) hover.append("\n&e+").append(killKeys).append(" Kill Key")
                .append(killKeys > 1 ? "s" : "");
        if (autoBounty) hover.append("\n&c$500 server bounty");
        if (tagIds != null) hover.append("\n&bTag unlock");

        BroadcastUtil.centeredStackHover(
                "&6&l" + streak + " KILLSTREAK",
                hover.toString(),
                "&f" + killer.getName() + " &7is on a &6" + streak + " &7killstreak!"
        );
    }

    // ─────────────────────────────────────────────
    // ASSIST MAP CLEANUP (runs async every 30s)
    // ─────────────────────────────────────────────

    private void cleanupAssistMap() {
        long now = System.currentTimeMillis();
        assistMap.entrySet().removeIf(entry -> {
            entry.getValue().values().removeIf(r -> (now - r.lastHitAt) > 15000);
            return entry.getValue().isEmpty();
        });
        recentlyProcessedDeaths.values().removeIf(t -> (now - t) > DEATH_DEDUP_WINDOW_MS);
    }

    private static class AssistRecord {
        double totalDamage;
        long lastHitAt;
        AssistRecord(double dmg, long time) { this.totalDamage = dmg; this.lastHitAt = time; }
    }
}
