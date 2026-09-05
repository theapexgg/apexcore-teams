package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.CombatManager;
import gg.theapex.core.managers.DuelKitManager;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.managers.InventoryManager;
import gg.theapex.core.managers.MoneyPouchManager;
import gg.theapex.core.managers.SpawnManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GroundItemCleanupUtil;
import gg.theapex.core.utils.Pair;
import gg.theapex.core.utils.PlayerVisibilityUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DuelArena {
    private static final String PREFIX = "&6&lDUELS &8» &r";
    /** In-duel pearls must land this close to a spawn pad (pre-pearls from spawn are thousands away). */
    private static final double PEARL_ARENA_RANGE_SQ = 192.0 * 192.0;

    private final List<Player> spectators = new ArrayList<>();
    private final DuelBase firstBase;
    private final DuelBase secondBase;
    private DuelState state = DuelState.AVAILABLE;
    private double wager = 0;
    /** Total held from both duelists when the fight starts (2 * wager in 1v1). */
    private double wagerPot = 0;
    private BukkitTask waitingTask;
    private BukkitTask startingTask;
    private BukkitTask lootingTask;
    private final String arenaName;

    private final Set<Item> lootItems = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private long fightStartTime = -1;

    public DuelArena(DuelBase firstBase, DuelBase secondBase, String arenaName) {
        this.firstBase  = firstBase;
        this.secondBase = secondBase;
        this.arenaName  = arenaName;
    }

    public DuelBase getFirstBase()  { return firstBase; }
    public DuelBase getSecondBase() { return secondBase; }
    public Set<Item> getLootItems() { return lootItems; }

    // ── Entry point ───────────────────────────────────────────────────────────

    public void start() {
        prepareDuelists();
        firstBase.applyKit();
        secondBase.applyKit();
        letsStart();
    }

    // ── Prepare ───────────────────────────────────────────────────────────────

    public void prepareDuelists() {
        ApexCore core = ApexCore.getInstance();
        InventoryManager im = core.getInventoryManager();
        MoneyPouchManager pouches = core.getMoneyPouchManager();

        for (Player p : firstBase.getPlayers()) {
            if (pouches != null) pouches.stripFromInventory(p);
        }
        for (Player p : secondBase.getPlayers()) {
            if (pouches != null) pouches.stripFromInventory(p);
        }

        // Deep-clone snapshot BEFORE any manipulation — this is the restore source
        firstBase.saveState();
        secondBase.saveState();

        CombatManager combat = core.getCombatManager();
        firstBase.getPlayers().forEach(p -> {
            im.saveInventoryOnly(p); // backup only — does NOT clear
            if (combat != null) {
                combat.clearTag(p);
                combat.allowNextTeleport(p);
            }
            p.teleport(firstBase.getSpawnLocation());
            preparePlayer(p);
        });
        secondBase.getPlayers().forEach(p -> {
            im.saveInventoryOnly(p); // backup only — does NOT clear
            if (combat != null) {
                combat.clearTag(p);
                combat.allowNextTeleport(p);
            }
            p.teleport(secondBase.getSpawnLocation());
            preparePlayer(p);
        });
    }

    public void preparePlayer(Player player) {
        removeThrownPearls(player);
        player.setGameMode(GameMode.SURVIVAL);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setHealth(20);
        player.setFoodLevel(20);
        player.setSaturation(20);
        player.setFireTicks(0);
        player.getActivePotionEffects().forEach(e -> player.removePotionEffect(e.getType()));
        ApexCore core = ApexCore.getInstance();
        if (core != null && core.getItemManager() != null) {
            core.getItemManager().clearStimulantState(player.getUniqueId());
        }
        clearCraftingGrid(player);

        if (core != null && core.getCooldownManager() != null) {
            core.getCooldownManager().clearGodAppleCooldown(player);
        }
    }

    /**
     * Drops pearls thrown before the duel so they cannot land after kit apply and pull the
     * player out of the arena still wearing the duel loadout.
     */
    private void removeThrownPearls(Player player) {
        if (player == null) return;
        UUID id = player.getUniqueId();
        for (World world : Bukkit.getWorlds()) {
            for (EnderPearl pearl : world.getEntitiesByClass(EnderPearl.class)) {
                ProjectileSource shooter = pearl.getShooter();
                if (!(shooter instanceof Player)) continue;
                if (!id.equals(((Player) shooter).getUniqueId())) continue;
                pearl.remove();
            }
        }
    }

    /** True when a pearl landing is still inside this arena (not a pre-throw from spawn). */
    public boolean isPearlLandingAllowed(Location dest) {
        if (dest == null || dest.getWorld() == null) return false;
        return isNearSpawn(dest, firstBase.getSpawnLocation())
                || isNearSpawn(dest, secondBase.getSpawnLocation());
    }

    private static boolean isNearSpawn(Location dest, Location spawn) {
        if (spawn == null || spawn.getWorld() == null) return false;
        if (!dest.getWorld().equals(spawn.getWorld())) return false;
        return dest.distanceSquared(spawn) <= PEARL_ARENA_RANGE_SQ;
    }

    // ── Starting phase ────────────────────────────────────────────────────────

    public void letsStart() {
        // Close GUI first, then unregister listeners — order matters on 1.8
        firstBase.getPlayers().forEach(Player::closeInventory);
        secondBase.getPlayers().forEach(Player::closeInventory);

        if (firstBase.getOpponentPreview()  != null) firstBase.getOpponentPreview().unregister();
        if (secondBase.getOpponentPreview() != null) secondBase.getOpponentPreview().unregister();

        // Kit already applied in start().
        firstBase.applyKit();
        secondBase.applyKit();

        this.startingTask = new BukkitRunnable() {
            int index = 3;
            @Override public void run() {
                if (index <= 0) {
                    startingTask = null;
                    cancel();
                    letsFight();
                    return;
                }
                String sub = ChatUtil.color("&e&l" + index);
                allPlayers().forEach(p -> {
                    p.sendTitle(ChatUtil.color("&6&lStarting in"), sub);
                    p.playSound(p.getLocation(), Sound.NOTE_PIANO, 1f, 1f);
                });
                index--;
            }
        }.runTaskTimer(ApexCore.getInstance(), 0L, 20L);

        // Server-wide duel start announcement
        if (!firstBase.getPlayers().isEmpty() && !secondBase.getPlayers().isEmpty()) {
            String p1 = firstBase.getPlayers().get(0).getName();
            String p2 = secondBase.getPlayers().get(0).getName();
            Bukkit.broadcastMessage(ChatUtil.color(PREFIX + "&6" + p1 + " &7vs &6" + p2 + " &8— &7Duel started!"));
        }

        setState(DuelState.STARTING);
    }

    // ── Fight phase ───────────────────────────────────────────────────────────

    public void letsFight() {
        fightStartTime = System.currentTimeMillis();
        allPlayers().forEach(p -> {
            p.sendTitle(ChatUtil.color("&a&lFIGHT"), "");
            p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1f, 1f);
        });
        setState(DuelState.FIGHTING);
    }

    public int getFightDurationSeconds() {
        if (fightStartTime < 0) return 0;
        return (int) ((System.currentTimeMillis() - fightStartTime) / 1000L);
    }

    // ── Loot phase ────────────────────────────────────────────────────────────

    public void letsLoot() {
        if (state == DuelState.LOOTING || state == DuelState.AVAILABLE) return;

        DuelBase winnerBase = getWinner();
        DuelBase loserBase  = getLoser();

        settleWagerPayout(winnerBase, loserBase);

        // ── Duel W/L stats (separate from KitPvP K/D) ─────────────────────────
        ApexCore core = ApexCore.getInstance();
        if (core.getPlayerDataManager() != null) {
            if (winnerBase != null) {
                for (Player winner : winnerBase.getPlayers()) {
                    if (core.getPlayerDataManager().getData(winner) != null) {
                        core.getPlayerDataManager().getData(winner).addDuelWin();
                    }
                }
            }
            if (loserBase != null) {
                for (Player loser : loserBase.getPlayers()) {
                    if (core.getPlayerDataManager().getData(loser) != null) {
                        core.getPlayerDataManager().getData(loser).addDuelLoss();
                    }
                }
            }
        }

        // ── Record for rematch ────────────────────────────────────────────────
        if (winnerBase != null && loserBase != null) {
            List<Player> winners = new ArrayList<>(winnerBase.getPlayers());
            List<Player> losers  = new ArrayList<>(loserBase.getPlayers());
            if (!winners.isEmpty() && !losers.isEmpty()) {
                ApexCore.getInstance().getDuelManager().recordDuelEnd(
                        winners.get(0), losers.get(0), firstBase.getKitId(), wager);
            }
        }

        // Fight is over — clear combat tags so spawn TP at duel end is not blocked.
        CombatManager combat = core.getCombatManager();
        if (combat != null) {
            allPlayers().forEach(combat::clearTag);
        }

        // Snapshot inventories BEFORE winner heal/restore so pots/health are accurate.
        int duration = getFightDurationSeconds();
        Player winnerPlayer = (winnerBase != null && !winnerBase.getPlayers().isEmpty())
                ? winnerBase.getPlayers().get(0) : null;
        Player loserPlayer = (loserBase != null && !loserBase.getPlayers().isEmpty())
                ? loserBase.getPlayers().get(0) : null;
        if (winnerPlayer != null && loserPlayer != null) {
            DuelResultSnapshot winSnap = DuelResultSnapshot.capture(
                    winnerPlayer, true, loserPlayer.getName(), duration);
            DuelResultSnapshot loseSnap = DuelResultSnapshot.capture(
                    loserPlayer, false, winnerPlayer.getName(), duration);
            core.getDuelManager().storeResultSnapshots(winSnap, loseSnap);
        }

        if (winnerBase != null) {
            final String winSubtitle = ChatUtil.color(
                    wager > 0 ? "&a+$" + String.format("%.0f", getWagerPayoutDisplay()) + " earned!" : "&7Well played!");
            winnerBase.getPlayers().forEach(w -> {
                preparePlayer(w);
                w.sendTitle(ChatUtil.color("&6&lVICTORY"), winSubtitle);
                w.playSound(w.getLocation(), Sound.ENDERDRAGON_DEATH, 1f, 1f);
            });
        }

        if (loserBase != null) {
            final String loseSubtitle = wager > 0
                    ? ChatUtil.color("&c-$" + String.format("%.0f", wager) + " lost.")
                    : ChatUtil.color("&7Better luck next time.");
            loserBase.getPlayers().forEach(l -> {
                l.sendTitle(ChatUtil.color("&c&lDEFEAT"), loseSubtitle);
                l.playSound(l.getLocation(), Sound.BAT_DEATH, 1f, 1f);
            });
        }

        // Server-wide winner announcement (clickable names → /duel view) + XP
        if (winnerPlayer != null && loserPlayer != null) {
            String wagerStr = wager > 0 ? " &8(&a$" + String.format("%.0f", getWagerPayoutDisplay()) + "&8)" : "";
            core.getDuelManager().broadcastClickableResult(
                    winnerPlayer.getName(), loserPlayer.getName(), wagerStr);

            for (Player winner : winnerBase.getPlayers()) {
                int duelXp = core.getConfig().getInt("progression-xp.duel-win", 10);
                core.getPlayerDataManager().grantProfileXp(winner, duelXp);
                core.getPlayerDataManager().addApexXp(winner, duelXp);
            }
        }

        setState(DuelState.LOOTING);

        // Send winner to spawn immediately — loot pickup is disabled; stop() finishes loser cleanup.
        if (winnerBase != null) {
            for (Player w : new ArrayList<>(winnerBase.getPlayers())) {
                new BukkitRunnable() {
                    @Override public void run() {
                        if (w.isOnline() && isParticipant(w)) leave(w, false);
                    }
                }.runTaskLater(core, 1L);
            }
        }

        new BukkitRunnable() {
            @Override public void run() { stop(); }
        }.runTaskLater(core, 40L);
    }

    // ── Death loot registration (called from DuelManager.onDeath) ────────────

    /**
     * Snapshots entities near the death location BEFORE the drop tick,
     * then registers only NEW items as loot after 2 ticks.
     * Prevents pre-existing world items from being flagged as loot.
     *
     * @param deathLocation location where the player died
     */
    public void registerDeathLoot(Location deathLocation) {
        if (deathLocation.getWorld() == null) return;

        // Capture pre-existing items at this tick — before death drops appear
        final Set<Entity> preExisting = new HashSet<>(
                deathLocation.getWorld().getNearbyEntities(deathLocation, 5, 5, 5)
        );

        new BukkitRunnable() {
            @Override public void run() {
                for (Entity entity : deathLocation.getWorld().getNearbyEntities(deathLocation, 5, 5, 5)) {
                    if (entity instanceof Item && !preExisting.contains(entity)) {
                        lootItems.add((Item) entity);
                    }
                }
            }
        }.runTaskLater(ApexCore.getInstance(), 2L);
    }

    // ── Stop / cleanup ────────────────────────────────────────────────────────

    public void forceStop() {
        clearArenaCombatWebs();

        if (wagerPot > 0) {
            refundHeldWagers();
        }

        Set<Player> processed = new HashSet<>();

        DuelBase winner = getWinner();
        if (winner != null) {
            for (Player p : new ArrayList<>(winner.getPlayers())) {
                leave(p, false);
                processed.add(p);
            }
        }

        DuelBase loser = getLoser();
        if (loser != null) {
            for (Player p : new ArrayList<>(loser.getPlayers())) {
                if (!processed.contains(p)) leave(p, false);
                processed.add(p);
            }
        }

        for (Player p : new ArrayList<>(firstBase.getPlayers())) {
            if (!processed.contains(p)) leave(p, false);
        }
        for (Player p : new ArrayList<>(secondBase.getPlayers())) {
            if (!processed.contains(p)) leave(p, false);
        }

        for (Player s : new ArrayList<>(spectators)) {
            if (!processed.contains(s)) leave(s, false);
        }
        spectators.clear();
    }

    /** Timed combat webs only — map cobwebs are left alone. */
    private void clearArenaCombatWebs() {
        ApexCore core = ApexCore.getInstance();
        if (core == null || core.getCombatWebManager() == null) return;
        double radius = Math.sqrt(PEARL_ARENA_RANGE_SQ);
        Location a = firstBase.getSpawnLocation();
        Location b = secondBase.getSpawnLocation();
        if (a != null) core.getCombatWebManager().clearNearby(a, radius);
        if (b != null) core.getCombatWebManager().clearNearby(b, radius);
    }

    public void stop() {
        forceStop();
        release();
    }

    public void leave(Player player, boolean triggerRelease) {
        ApexCore core = ApexCore.getInstance();
        SpawnManager spawnManager = core.getSpawnManager();

        // ── External spectator ────────────────────────────────────────────────
        if (isSpectator(player) && !isParticipant(player)) {
            broadcastSpectatorLine(player, false);
            runLeaveCleanup(player, spawnManager, () -> {
                core.getInventoryManager().restoreInventory(player);
                player.setAllowFlight(false);
                player.setFlying(false);
                spectators.remove(player);
            }, false, null);
            return;
        }

        // ── Duel participant ──────────────────────────────────────────────────
        if (isParticipant(player)) {
            DuelBase base = getParticipant(player);
            boolean triggerStop = triggerRelease && state != DuelState.AVAILABLE;

            runLeaveCleanup(player, spawnManager, () -> {
                InventoryManager im = core.getInventoryManager();
                if (im.hasSavedInventory(player)) {
                    im.restoreInventory(player);
                }
            }, triggerStop, base);
        }
    }

    /**
     * Respawn-if-dead then restore + spawn TP (tournament/EventManager pattern).
     * {@link CombatManager} otherwise cancels PLUGIN teleports.
     */
    private void runLeaveCleanup(Player player, SpawnManager spawnManager, Runnable extra,
                                 boolean triggerStop, DuelBase base) {
        ApexCore core = ApexCore.getInstance();

        Runnable playerCleanup = () -> {
            if (!player.isOnline()) return;

            DuelManager dm = core.getDuelManager();
            boolean skipRestore = dm != null && dm.consumeSkipLeaveRestore(player.getUniqueId());

            if (skipRestore) {
                clearCraftingGrid(player);
                player.getActivePotionEffects().forEach(e -> player.removePotionEffect(e.getType()));
                player.setGameMode(GameMode.SURVIVAL);
                player.setAllowFlight(false);
                player.setFlying(false);
                PlayerVisibilityUtil.showToAll(player);
                return;
            }

            if (base != null) {
                base.restoreState(player);
            }

            exitToSpawn(player, spawnManager);
            clearCraftingGrid(player);
            player.setGameMode(GameMode.SURVIVAL);
            player.setHealth(player.getMaxHealth());
            player.setFoodLevel(20);
            player.setFireTicks(0);
            player.setAllowFlight(false);
            player.setFlying(false);

            PlayerVisibilityUtil.showToAll(player);

            if (extra != null) extra.run();
        };

        if (core.getEventManager() != null) {
            core.getEventManager().markSkipNextRespawnKit(player.getUniqueId());
        }

        if (triggerStop) {
            if (base != null) base.setLost(true);
            if (wagerPot > 0) {
                if (state == DuelState.FIGHTING) {
                    settleWagerPayout(getWinner(), getLoser());
                } else {
                    refundHeldWagers();
                }
            }
            stop();
            return;
        }

        DuelManager dm = core.getDuelManager();
        boolean skipRestore = dm != null && dm.shouldSkipLeaveRestore(player.getUniqueId());
        if (skipRestore || !player.isDead()) {
            playerCleanup.run();
        } else {
            player.spigot().respawn();
            new BukkitRunnable() {
                @Override public void run() { playerCleanup.run(); }
            }.runTaskLater(core, 1L);
        }
    }

    private void exitToSpawn(Player player, SpawnManager spawnManager) {
        ApexCore core = ApexCore.getInstance();
        if (core.getEventManager() != null) {
            core.getEventManager().markSkipNextRespawnKit(player.getUniqueId());
        }
        CombatManager combat = core.getCombatManager();
        if (combat != null) {
            combat.clearTag(player);
            combat.allowNextTeleport(player);
        }
        if (player.isOnline()) {
            spawnManager.teleportToSpawn(player);
            core.getDuelManager().clearPendingSpawnReturn(player.getUniqueId());
        }
    }

    public void unbindPlayer(Player player) {
        if (player == null) return;
        spectators.remove(player);
        firstBase.removePlayer(player);
        secondBase.removePlayer(player);
        DuelManager duelManager = ApexCore.getInstance().getDuelManager();
        if (duelManager != null) {
            duelManager.unbindPlayerFromArena(player, this);
        }
        for (Player other : Bukkit.getOnlinePlayers()) {
            PlayerVisibilityUtil.show(other, player);
            PlayerVisibilityUtil.show(player, other);
        }
    }

    private void clearCraftingGrid(Player player) {
        if (player == null || player.getOpenInventory() == null) return;
        if (player.getOpenInventory().getTopInventory() instanceof CraftingInventory) {
            CraftingInventory crafting = (CraftingInventory) player.getOpenInventory().getTopInventory();
            crafting.setMatrix(new ItemStack[]{null, null, null, null});
            crafting.setResult(null);
        }
        player.setItemOnCursor(null);
    }

    public void release() {
        DuelManager duelManager = ApexCore.getInstance().getDuelManager();
        List<Player> lingeringPlayers = new ArrayList<>(allPlayers());
        List<Player> lingeringSpectators = new ArrayList<>(spectators);
        spectators.clear();
        if (duelManager != null) {
            duelManager.clearArenaBindings(this);
        }

        for (Player p : lingeringPlayers) {
            unbindPlayer(p);
        }
        for (Player s : lingeringSpectators) {
            unbindPlayer(s);
        }

        if (waitingTask  != null) { waitingTask.cancel();  waitingTask  = null; }
        if (startingTask != null) { startingTask.cancel(); startingTask = null; }
        if (lootingTask  != null) { lootingTask.cancel();  lootingTask  = null; }

        // Cleanup arena loot/entities after duel ends so arenas don't accumulate dropped items.
        cleanupArenaItemsAround(firstBase.getSpawnLocation());
        cleanupArenaItemsAround(secondBase.getSpawnLocation());
        lootItems.clear();

        // cleanup() is safe — only unregisters listeners, does not touch inventory
        if (firstBase.getOpponentPreview()  != null) firstBase.getOpponentPreview().cleanup();
        if (secondBase.getOpponentPreview() != null) secondBase.getOpponentPreview().cleanup();

        duelManager.getActiveArenas().remove(this);
        Available available = new Available(
                new Pair<>(firstBase.getSpawnLocation(), secondBase.getSpawnLocation()), arenaName);
        if (duelManager.getAvailableArenas().stream()
                .noneMatch(a -> a.getBaseLocations().equals(available.getBaseLocations()))) {
            duelManager.getAvailableArenas().add(available);
        }

        state = DuelState.AVAILABLE;
    }

    private void cleanupArenaItemsAround(Location center) {
        if (center == null || center.getWorld() == null) return;
        GroundItemCleanupUtil.clearGroundItems(center, 50);
    }

    // ── Spectator ─────────────────────────────────────────────────────────────

    private Location getSpectatorLocation() {
        Location a = firstBase.getSpawnLocation();
        Location b = secondBase.getSpawnLocation();
        if (a == null || b == null || a.getWorld() == null) return null;
        double midX = (a.getX() + b.getX()) / 2;
        double midY = Math.max(a.getY(), b.getY()) + 5;
        double midZ = (a.getZ() + b.getZ()) / 2;
        return new Location(a.getWorld(), midX, midY, midZ, a.getYaw(), 0f);
    }

    public boolean spectate(Player player) {
        if (isSpectator(player)) return false;
        ApexCore core = ApexCore.getInstance();
        InventoryManager im = core.getInventoryManager();
        boolean external = !isParticipant(player);

        if (external) {
            Location specLoc = getSpectatorLocation();
            if (specLoc == null) return false;
        }

        allPlayers().forEach(p -> { if (!p.equals(player)) PlayerVisibilityUtil.hide(p, player); });

        // Only save+clear inventory for external spectators.
        // Participants (dead players) already have their snapshot in DuelBase.saveState()
        // — do NOT overwrite the IM backup or clear their live inventory here.
        if (external) {
            im.saveInventory(player); // saves AND clears — correct for externals
            player.setGameMode(GameMode.SPECTATOR);
        } else {
            // Participant entering spectate after death — just switch gamemode.
            // inventory is already empty from natural death drops; restore happens in leave()
            player.setGameMode(GameMode.SPECTATOR);
        }

        player.updateInventory();

        CombatManager combat = core.getCombatManager();
        if (combat != null) {
            combat.allowNextTeleport(player);
        }

        if (isParticipant(player)) {
            DuelBase winnerBase = getWinner();
            List<Player> targets = (winnerBase != null) ? winnerBase.getAlivePlayers() : new ArrayList<>();
            if (!targets.isEmpty()) player.teleport(targets.get(0).getLocation());
        } else {
            Location specLoc = getSpectatorLocation();
            if (specLoc == null) {
                im.restoreInventory(player);
                player.setGameMode(GameMode.SURVIVAL);
                return false;
            }
            player.teleport(specLoc);
            player.setAllowFlight(true);
            player.setFlying(true);
            player.setFallDistance(0.0f);
        }

        spectators.add(player);

        // Notify the spectator who they're watching
        String s1 = firstBase.getPlayers().isEmpty()  ? "?" : firstBase.getPlayers().get(0).getName();
        String s2 = secondBase.getPlayers().isEmpty() ? "?" : secondBase.getPlayers().get(0).getName();
        player.sendMessage(ChatUtil.color("&7You are now spectating &f" + s1 + " &7vs &f" + s2 + "&7."));

        // External watchers only — dead duelists auto-spectating stay silent
        if (external) {
            broadcastSpectatorLine(player, true);
        }

        return true;
    }

    /**
     * Tell fighters and other spectators that someone started/stopped watching.
     * Skips the subject and anyone offline.
     */
    public void broadcastSpectatorLine(Player subject, boolean joining) {
        if (subject == null) return;
        String line = ChatUtil.color(joining
                ? "&6" + subject.getName() + " &7is spectating..."
                : "&6" + subject.getName() + " &7stopped spectating.");
        Set<Player> recipients = new HashSet<>();
        recipients.addAll(allPlayers());
        recipients.addAll(spectators);
        for (Player p : recipients) {
            if (p != null && p.isOnline() && !p.equals(subject)) {
                p.sendMessage(line);
            }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    public List<Player> allPlayers() {
        List<Player> all = new ArrayList<>();
        all.addAll(firstBase.getPlayers());
        all.addAll(secondBase.getPlayers());
        return all;
    }

    /**
     * Escrows the wager from every participant before the fight begins.
     * @return false if any duelist cannot cover the wager (duel must not start)
     */
    public boolean holdWagers() {
        if (wager <= 0) return true;

        gg.theapex.core.managers.EconomyManager eco = ApexCore.getInstance().getEconomyManager();
        List<Player> participants = allPlayers();
        for (Player p : participants) {
            if (!eco.has(p, wager)) return false;
        }

        wagerPot = 0;
        for (Player p : participants) {
            eco.withdraw(p, wager);
            wagerPot += wager;
        }
        return true;
    }

    private void settleWagerPayout(DuelBase winnerBase, DuelBase loserBase) {
        if (wagerPot <= 0 || winnerBase == null || loserBase == null) return;

        gg.theapex.core.managers.EconomyManager eco = ApexCore.getInstance().getEconomyManager();
        double payout = wagerPot;
        wagerPot = 0;

        for (Player winner : winnerBase.getPlayers()) {
            eco.deposit(winner, payout, false);
            winner.sendMessage(ChatUtil.color("&6&l✦ WAGER WIN &8» &a+$" + String.format("%.0f", payout)
                    + " &7added to your balance!"));
        }
        for (Player loser : loserBase.getPlayers()) {
            loser.sendMessage(ChatUtil.color("&c&l✦ WAGER LOSS &8» &c-$" + String.format("%.0f", wager)
                    + " &7deducted from your balance."));
        }
    }

    private void refundHeldWagers() {
        if (wagerPot <= 0 || wager <= 0) return;

        gg.theapex.core.managers.EconomyManager eco = ApexCore.getInstance().getEconomyManager();
        for (Player p : allPlayers()) {
            eco.deposit(p, wager, false);
        }
        wagerPot = 0;
    }

    /** Pot size for titles/broadcasts (held pot, or 2x per-player stake if not yet settled). */
    private double getWagerPayoutDisplay() {
        if (wagerPot > 0) return wagerPot;
        return wager > 0 ? wager * 2 : 0;
    }

    public DuelBase getWinner() {
        if (firstBase.isLost())  return secondBase;
        if (secondBase.isLost()) return firstBase;
        return null;
    }

    public DuelBase getLoser() {
        if (firstBase.isLost())  return firstBase;
        if (secondBase.isLost()) return secondBase;
        return null;
    }

    public DuelBase getParticipant(Player player) {
        if (firstBase.getPlayers().contains(player))  return firstBase;
        if (secondBase.getPlayers().contains(player)) return secondBase;
        return null;
    }

    public boolean isParticipant(Player player) {
        return firstBase.getPlayers().contains(player) || secondBase.getPlayers().contains(player);
    }

    public boolean isSpectator(Player player) { return spectators.contains(player); }
    public DuelState getState()               { return state; }
    public void setState(DuelState state)     { this.state = state; }
    public String getArenaName()              { return arenaName; }
    public double getWager()                  { return wager; }
    public void setWager(double wager)        { this.wager = wager; }

    // ── Available ─────────────────────────────────────────────────────────────

    public static class Available {
        private final Pair<Location, Location> baseLocations;
        private final String arenaName;

        public Available(Pair<Location, Location> baseLocations, String arenaName) {
            this.baseLocations = baseLocations;
            this.arenaName = arenaName;
        }

        public Pair<Location, Location> getBaseLocations() { return baseLocations; }
        public String getArenaName()                       { return arenaName; }

        public DuelArena activate(Player sender, Player receiver, String kitId) {
            DuelManager dm = ApexCore.getInstance().getDuelManager();
            DuelBase first  = new DuelBase(sender,   baseLocations.getLeft());
            DuelBase second = new DuelBase(receiver, baseLocations.getRight());
            first.setKitId(kitId);
            second.setKitId(kitId);
            DuelArena arena = new DuelArena(first, second, arenaName);
            dm.getActiveArenas().add(arena);
            dm.getAvailableArenas().remove(this);
            dm.bindPlayersToArena(arena, sender, receiver);
            return arena;
        }

        public DuelArena activate(Player sender, Player receiver) {
            return activate(sender, receiver, DuelKitManager.DEFAULT_TOURNAMENT_KIT);
        }
    }
}
