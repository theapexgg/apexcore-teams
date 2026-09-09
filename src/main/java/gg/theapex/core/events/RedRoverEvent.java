package gg.theapex.core.events;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ChatUtil;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Red Rover Event
 *
 * Flow:
 *  1. Staff hosts via /event admin  →  EventManager sends /event join broadcast
 *  2. Players join lobby via /event join
 *  3. Staff starts → 2 captains randomly chosen
 *  4. DRAFT PHASE: captains alternate picks using clickable chat
 *     - Current captain picks via /event pick <player>
 *     - 30-second timer per pick; auto-pick on timeout
 *  5. FIGHT PHASE: teams battle until one team is fully eliminated
 *  6. Winner announced, event ends
 */
public class RedRoverEvent extends GameEvent implements Listener {

    // ── Draft phase state ─────────────────────────────────────────────────────
    public enum RRPhase { WAITING, DRAFT, FIGHTING, ENDED }

    private RRPhase phase = RRPhase.WAITING;
    private UUID captainRed;
    private UUID captainBlue;
    private final Set<UUID> teamRed  = new LinkedHashSet<>();
    private final Set<UUID> teamBlue = new LinkedHashSet<>();
    private final List<UUID> draftPool = new ArrayList<>();  // undrafted players
    private boolean redPicksTurn = true;  // true = red picks, false = blue picks

    // ── Combat tracking ───────────────────────────────────────────────────────
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Set<UUID> deadPlayers = new HashSet<>();

    // ── Locations ─────────────────────────────────────────────────────────────
    private final Location redSpawn;
    private final Location blueSpawn;
    private final Location lobbySpawn;
    private final Location specSpawn;

    private BukkitTask draftPickTimer;
    private BukkitTask fightTimer;
    private int fightTimeLeft = FIGHT_TIME_SECONDS;
    private int draftSecondsLeft = DRAFT_PICK_SECONDS;
    private boolean ended = false;

    private static final int DRAFT_PICK_SECONDS = 30;
    private static final int FIGHT_TIME_SECONDS = 300; // 5 min max

    // ─────────────────────────────────────────────────────────────────────────

    public RedRoverEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName    = mapName;
        this.redSpawn   = manager.getLocation("redrover", mapName, "team1");
        this.blueSpawn  = manager.getLocation("redrover", mapName, "team2");
        this.lobbySpawn = manager.getLocation("redrover", mapName, "lobby");
        this.specSpawn  = manager.getLocation("redrover", mapName, "spectator");
    }

    @Override public String getName() { return "Red Rover"; }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    public void onStart() {
        Set<UUID> joined = manager.getPlayers();
        if (joined.size() < 3) { manager.endEvent("Not enough players (need ≥ 3)."); return; }

        ended = false;
        phase = RRPhase.DRAFT;
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // Teleport all players to lobby
        for (UUID uid : joined) {
            Player p = Bukkit.getPlayer(uid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20);
            p.setFoodLevel(20);
            if (lobbySpawn != null) p.teleport(lobbySpawn);
        }

        // Randomly select 2 captains
        List<UUID> pool = new ArrayList<>(joined);
        Collections.shuffle(pool);
        captainRed  = pool.remove(0);
        captainBlue = pool.remove(0);
        teamRed.add(captainRed);
        teamBlue.add(captainBlue);
        draftPool.addAll(pool);

        Player cRed  = Bukkit.getPlayer(captainRed);
        Player cBlue = Bukkit.getPlayer(captainBlue);
        String redName  = cRed  != null ? cRed.getName()  : "?";
        String blueName = cBlue != null ? cBlue.getName() : "?";

        Bukkit.broadcastMessage("§8§m                                          ");
        Bukkit.broadcastMessage("        §c§l⚑  RED ROVER  §8—  §9§l⚑  BLUE ROVER");
        Bukkit.broadcastMessage(" ");
        Bukkit.broadcastMessage("  §c§lRed Captain: §f"  + redName);
        Bukkit.broadcastMessage("  §9§lBlue Captain: §f" + blueName);
        Bukkit.broadcastMessage(" ");
        Bukkit.broadcastMessage("  §7" + draftPool.size() + " players entering the draft...");
        Bukkit.broadcastMessage("§8§m                                          ");

        for (UUID uid : joined) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) p.playSound(p.getLocation(), Sound.ENDERDRAGON_GROWL, 1f, 0.8f);
        }

        // Small delay then begin draft
        new BukkitRunnable() {
            @Override public void run() { beginNextPick(); }
        }.runTaskLater(plugin, 60L);
    }

    // ── Draft logic ───────────────────────────────────────────────────────────

    /** Announce the next pick turn or transition to fight if pool is empty. */
    private void beginNextPick() {
        if (draftPool.isEmpty()) {
            startFight();
            return;
        }

        // Cancel previous timer
        if (draftPickTimer != null) draftPickTimer.cancel();

        UUID captainUid = redPicksTurn ? captainRed : captainBlue;
        Player captain = Bukkit.getPlayer(captainUid);
        String teamColor = redPicksTurn ? "§c§l" : "§9§l";
        String teamLabel = redPicksTurn ? "RED" : "BLUE";
        String captainName = captain != null ? captain.getName() : "?";

        Bukkit.broadcastMessage("§8§m                                          ");
        Bukkit.broadcastMessage("  " + teamColor + teamLabel + " §7picks next!  §8— §7Captain: §f" + captainName);
        Bukkit.broadcastMessage("  §7Remaining: §f" + draftPool.size() + " §7player(s)");
        Bukkit.broadcastMessage(" ");

        // Display clickable pick list
        if (captain != null && captain.isOnline()) {
            captain.sendMessage("  §eYour turn! Pick a player:");
            for (UUID uid : new ArrayList<>(draftPool)) {
                Player pick = Bukkit.getPlayer(uid);
                if (pick == null) continue;
                TextComponent line = new TextComponent("  §8» ");
                TextComponent btn = new TextComponent("§e§l[" + pick.getName() + "]");
                btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/event pick " + pick.getName()));
                btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        new ComponentBuilder(ChatUtil.color("§aClick to draft §e" + pick.getName())).create()));
                line.addExtra(btn);
                captain.spigot().sendMessage(line);
            }
        }
        Bukkit.broadcastMessage("§8§m                                          ");

        // Auto-pick timer
        draftSecondsLeft = DRAFT_PICK_SECONDS;
        draftPickTimer = new BukkitRunnable() {
            @Override public void run() {
                if (draftSecondsLeft <= 0) {
                    cancel();
                    // Auto-pick first available
                    if (!draftPool.isEmpty()) {
                        UUID auto = draftPool.get(0);
                        Player autoPlayer = Bukkit.getPlayer(auto);
                        Bukkit.broadcastMessage("§6§lRED ROVER §8» §7Auto-pick: §f" + (autoPlayer != null ? autoPlayer.getName() : "?"));
                        draftPlayer(captainUid, auto);
                    }
                    return;
                }
                if (draftSecondsLeft == 10 && captain != null && captain.isOnline()) {
                    captain.sendMessage("§c⚠ §710 seconds left to pick!");
                }
                draftSecondsLeft--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    /**
     * Called when a captain selects a player.
     * @param captainUid  The captain making the pick
     * @param targetUid   The player being drafted
     */
    public boolean draftPlayer(UUID captainUid, UUID targetUid) {
        if (phase != RRPhase.DRAFT) return false;

        // Validate it's this captain's turn
        UUID expectedCaptain = redPicksTurn ? captainRed : captainBlue;
        if (!captainUid.equals(expectedCaptain)) return false;

        if (!draftPool.remove(targetUid)) return false;

        if (draftPickTimer != null) { draftPickTimer.cancel(); draftPickTimer = null; }

        Player target = Bukkit.getPlayer(targetUid);
        String targetName = target != null ? target.getName() : "?";
        String teamColor  = redPicksTurn ? "§c§l" : "§9§l";
        String teamLabel  = redPicksTurn ? "Red" : "Blue";

        if (redPicksTurn) teamRed.add(targetUid);
        else              teamBlue.add(targetUid);

        Bukkit.broadcastMessage("  " + teamColor + teamLabel + " §7drafted: §f" + targetName
                + " §8(" + (redPicksTurn ? teamRed.size() : teamBlue.size()) + " on team)");

        // Switch turns
        redPicksTurn = !redPicksTurn;

        // Schedule next pick
        new BukkitRunnable() {
            @Override public void run() { beginNextPick(); }
        }.runTaskLater(plugin, 20L);
        return true;
    }

    // ── Fight phase ───────────────────────────────────────────────────────────

    private void startFight() {
        if (draftPickTimer != null) { draftPickTimer.cancel(); draftPickTimer = null; }

        // Guard: if either team is entirely empty (all drafted members went
        // offline during the draft), forfeit immediately rather than spawning
        // a one-sided "fight" that would instantly end on first death.
        int redOnline  = countOnline(teamRed);
        int blueOnline = countOnline(teamBlue);
        if (redOnline == 0 && blueOnline == 0) { endEvent("Draw"); return; }
        if (redOnline == 0)  { endEvent("Blue Team"); return; }
        if (blueOnline == 0) { endEvent("Red Team");  return; }

        phase = RRPhase.FIGHTING;

        // Announce teams
        Bukkit.broadcastMessage("§8§m                                          ");
        Bukkit.broadcastMessage("  §c§l⚑ RED TEAM §8(" + teamRed.size() + ")§7:");
        teamRed.forEach(uid -> {
            Player p = Bukkit.getPlayer(uid);
            Bukkit.broadcastMessage("    §8» §f" + (p != null ? p.getName() : uid.toString().substring(0, 8)));
        });
        Bukkit.broadcastMessage("  §9§l⚑ BLUE TEAM §8(" + teamBlue.size() + ")§7:");
        teamBlue.forEach(uid -> {
            Player p = Bukkit.getPlayer(uid);
            Bukkit.broadcastMessage("    §8» §f" + (p != null ? p.getName() : uid.toString().substring(0, 8)));
        });
        Bukkit.broadcastMessage("§8§m                                          ");

        // Teleport + equip both teams
        for (UUID uid : teamRed) {
            Player p = Bukkit.getPlayer(uid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            if (redSpawn != null) p.teleport(redSpawn);
            applyKit(p, true);
        }
        for (UUID uid : teamBlue) {
            Player p = Bukkit.getPlayer(uid);
            if (p == null) continue;
            p.setGameMode(GameMode.SURVIVAL);
            if (blueSpawn != null) p.teleport(blueSpawn);
            applyKit(p, false);
        }

        // Countdown to fight
        new BukkitRunnable() {
            int tick = 3;
            @Override public void run() {
                if (tick <= 0) {
                    cancel();
                    broadcastAll(ChatUtil.color("&a&lFIGHT!"), "");
                    broadcastSound(Sound.ENDERDRAGON_GROWL, 1f, 1f);
                    return;
                }
                broadcastTitle(ChatUtil.color("&e&l" + tick), ChatUtil.color("&7Get ready..."));
                broadcastSound(Sound.NOTE_PIANO, 1f, 1f);
                tick--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        // Fight time-limit with periodic countdown broadcasts.
        fightTimeLeft = FIGHT_TIME_SECONDS;
        fightTimer = new BukkitRunnable() {
            @Override public void run() {
                if (ended || phase != RRPhase.FIGHTING) { cancel(); return; }
                if (fightTimeLeft == 180 || fightTimeLeft == 60 || fightTimeLeft == 30
                        || fightTimeLeft == 10 || fightTimeLeft == 5) {
                    Bukkit.broadcastMessage(ChatUtil.color("&6&lRED ROVER &8» &7"
                            + formatTime(fightTimeLeft) + " &7remaining!"));
                }
                if (fightTimeLeft <= 0) {
                    int redAlive  = getAliveCount(teamRed);
                    int blueAlive = getAliveCount(teamBlue);
                    String winner = redAlive == blueAlive ? "Draw"
                            : (redAlive > blueAlive ? "Red Team" : "Blue Team");
                    Bukkit.broadcastMessage(ChatUtil.color("&6&lRED ROVER &8» &7Time limit reached! &e"
                            + winner + " &7wins by numbers!"));
                    endEvent(winner);
                    cancel();
                    return;
                }
                fightTimeLeft--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void applyKit(Player p, boolean isRedTeam) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        p.setHealth(20);
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));

        // Color-coded armor (red = leather dyed, blue = chainmail)
        if (isRedTeam) {
            inv.setHelmet(makeArmor(org.bukkit.Material.LEATHER_HELMET, "§c§lRed Rover Helm", java.awt.Color.RED));
            inv.setChestplate(makeArmor(org.bukkit.Material.LEATHER_CHESTPLATE, "§c§lRed Rover Chest", java.awt.Color.RED));
            inv.setLeggings(makeArmor(org.bukkit.Material.LEATHER_LEGGINGS, "§c§lRed Rover Legs", java.awt.Color.RED));
            inv.setBoots(makeArmor(org.bukkit.Material.LEATHER_BOOTS, "§c§lRed Rover Boots", java.awt.Color.RED));
        } else {
            inv.setHelmet(makeArmor(org.bukkit.Material.LEATHER_HELMET, "§9§lBlue Rover Helm", java.awt.Color.BLUE));
            inv.setChestplate(makeArmor(org.bukkit.Material.LEATHER_CHESTPLATE, "§9§lBlue Rover Chest", java.awt.Color.BLUE));
            inv.setLeggings(makeArmor(org.bukkit.Material.LEATHER_LEGGINGS, "§9§lBlue Rover Legs", java.awt.Color.BLUE));
            inv.setBoots(makeArmor(org.bukkit.Material.LEATHER_BOOTS, "§9§lBlue Rover Boots", java.awt.Color.BLUE));
        }

        ItemStack sword = new ItemStack(org.bukkit.Material.IRON_SWORD);
        org.bukkit.inventory.meta.ItemMeta meta = sword.getItemMeta();
        meta.setDisplayName(isRedTeam ? "§c§lRover Blade" : "§9§lRover Blade");
        sword.setItemMeta(meta);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 1);
        inv.setItem(0, sword);
        inv.setItem(1, new ItemStack(org.bukkit.Material.GOLDEN_APPLE, 8));
        p.updateInventory();
    }

    private ItemStack makeArmor(org.bukkit.Material mat, String name, java.awt.Color color) {
        ItemStack item = new ItemStack(mat);
        org.bukkit.inventory.meta.LeatherArmorMeta meta = (org.bukkit.inventory.meta.LeatherArmorMeta) item.getItemMeta();
        meta.setDisplayName(name);
        meta.setColor(org.bukkit.Color.fromRGB(color.getRed(), color.getGreen(), color.getBlue()));
        item.setItemMeta(meta);
        return item;
    }

    // ── Friendly fire ─────────────────────────────────────────────────────────

    /**
     * Teammates cannot damage each other during the fight phase. Red Rover is
     * strictly two-team PvP — friendly fire would make matches feel broken
     * (especially in the opening seconds where spawns are close together).
     */
    @EventHandler
    public void onFriendlyFire(EntityDamageByEntityEvent e) {
        if (phase != RRPhase.FIGHTING) return;
        if (!(e.getEntity() instanceof Player) || !(e.getDamager() instanceof Player)) return;
        Player victim  = (Player) e.getEntity();
        Player damager = (Player) e.getDamager();
        if (!manager.isPlayerInEvent(victim) || !manager.isPlayerInEvent(damager)) return;

        boolean sameTeam =
                (teamRed.contains(victim.getUniqueId())  && teamRed.contains(damager.getUniqueId())) ||
                (teamBlue.contains(victim.getUniqueId()) && teamBlue.contains(damager.getUniqueId()));
        if (sameTeam && !victim.equals(damager)) {
            e.setCancelled(true);
            damager.sendMessage(ChatUtil.color("&c&l! &7Friendly fire is disabled."));
        }
    }

    // ── Death / quit ──────────────────────────────────────────────────────────

    /**
     * No-op override. The global {@code EventListener.onDeath} calls this
     * method at MONITOR priority; all death logic (kill tracking, spectate,
     * win-check) is consolidated in the {@code @EventHandler onDeath} handler
     * below to prevent double-counting.
     */
    @Override
    public void onPlayerDeath(Player p) { /* handled by @EventHandler onDeath */ }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        final Player p = e.getEntity();
        if (!manager.isPlayerInEvent(p)) return;
        if (phase != RRPhase.FIGHTING) return;

        e.setDeathMessage(null);
        e.getDrops().clear();
        e.setDroppedExp(0);

        deadPlayers.add(p.getUniqueId());

        // Attribute kill (ignore self-damage & teammates, handled via friendly fire guard)
        Player killer = p.getKiller();
        if (killer != null && !killer.equals(p) && manager.isPlayerInEvent(killer)) {
            boolean sameTeam =
                    (teamRed.contains(killer.getUniqueId())  && teamRed.contains(p.getUniqueId())) ||
                    (teamBlue.contains(killer.getUniqueId()) && teamBlue.contains(p.getUniqueId()));
            if (!sameTeam) {
                kills.merge(killer.getUniqueId(), 1, Integer::sum);
                plugin.getStatsManager().addStat(killer.getUniqueId(), "redrover_kills", 1);
            }
        }
        plugin.getStatsManager().addStat(p.getUniqueId(), "redrover_deaths", 1);

        // Win check
        checkTeamWipe();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!deadPlayers.contains(p.getUniqueId())) return;
        if (ended || !manager.isEventRunning()) return;
        if (specSpawn == null) return;

        Location spec = specSpawn.clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (ended) return;
            manager.applyEliminatedSpectator(p, spec);
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!manager.isPlayerInEvent(p)) return;
        UUID uid = p.getUniqueId();

        if (phase == RRPhase.DRAFT) {
            draftPool.remove(uid);

            // If a CAPTAIN quits mid-draft, forfeit their team — the draft
            // cannot continue without a picker, and auto-picking for an
            // offline captain leaves an empty/orphaned team.
            if (uid.equals(captainRed) || uid.equals(captainBlue)) {
                String winner = uid.equals(captainRed) ? "Blue Team" : "Red Team";
                Bukkit.broadcastMessage(ChatUtil.color("&6&lRED ROVER &8» &7" + p.getName()
                        + " &7(captain) disconnected — &e" + winner + " &7wins by forfeit!"));
                endEvent(winner);
                return;
            }

            // Any other draftee quitting: continue; if pool is empty we can
            // still proceed to the fight.
            if (draftPool.isEmpty()) {
                if (draftPickTimer != null) { draftPickTimer.cancel(); draftPickTimer = null; }
                startFight();
            }
            return;
        }

        if (phase == RRPhase.FIGHTING) {
            deadPlayers.add(uid);
            checkTeamWipe();
        }
    }

    @Override
    public void onPlayerQuit(Player p) {
        // Handled by @EventHandler above
    }

    /** Ends the match the moment either team has zero alive members. */
    private void checkTeamWipe() {
        if (ended) return;
        boolean redOut  = getAliveCount(teamRed)  == 0;
        boolean blueOut = getAliveCount(teamBlue) == 0;
        if (redOut && blueOut) endEvent("Draw");
        else if (redOut)       endEvent("Blue Team");
        else if (blueOut)      endEvent("Red Team");
    }

    // ── End ───────────────────────────────────────────────────────────────────

    private void endEvent(String winnerLabel) {
        if (ended) return;
        ended = true;
        phase = RRPhase.ENDED;

        if (draftPickTimer != null) { draftPickTimer.cancel(); draftPickTimer = null; }
        if (fightTimer != null) { fightTimer.cancel(); fightTimer = null; }

        Set<UUID> winners = winnerLabel.toLowerCase().contains("red") ? teamRed
                : winnerLabel.toLowerCase().contains("blue") ? teamBlue
                : Collections.emptySet();
        EventManager.MinigameWinReward rewardPerWinner = EventManager.MinigameWinReward.NONE;
        for (UUID uuid : winners) {
            Player winner = Bukkit.getPlayer(uuid);
            plugin.getStatsManager().addStat(uuid, "wins", 1);
            plugin.getStatsManager().addStat(uuid, "redrover_wins", 1);
            if (winner != null) rewardPerWinner = manager.giveToken(winner, 1);
        }

        java.util.List<String> extraLines = new java.util.ArrayList<>();
        kills.entrySet().stream()
                .sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed())
                .limit(3)
                .forEach(e -> {
                    Player p = Bukkit.getPlayer(e.getKey());
                    String name = p != null ? p.getName() : "?";
                    extraLines.add("&7Top kills: &e" + name + " &8— &f" + e.getValue());
                });

        if (!winners.isEmpty()) {
            manager.announceTeamMinigameWin(
                    "&6&l✦ RED ROVER — &e" + winnerLabel.toUpperCase() + " WINS!",
                    null,
                    1, rewardPerWinner,
                    extraLines.toArray(new String[0]));
        } else {
            Bukkit.broadcastMessage("§8§m                                          ");
            Bukkit.broadcastMessage("        §6§l✦  RED ROVER RESULTS  ✦");
            Bukkit.broadcastMessage("          §e§lWINNER: §f" + winnerLabel.toUpperCase());
            for (String line : extraLines) {
                Bukkit.broadcastMessage(ChatUtil.color("  " + line));
            }
            Bukkit.broadcastMessage("§8§m                                          ");
        }

        broadcastTitle(ChatUtil.color("&6&l" + winnerLabel), ChatUtil.color("&7Red Rover ended!"));
        broadcastSound(Sound.FIREWORK_LAUNCH, 1f, 1.2f);

        // Defer past PlayerDeathEvent. A same-tick endEvent leaveEvent() races
        // KillListener (HIGHEST) / bounty / clan and counts the wiping kill as KitPvP.
        final String endReason = winnerLabel + " wins!";
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                manager.endEvent(endReason);
            }
        }, 3L);
    }

    @Override
    public void onStop() {
        if (draftPickTimer != null) { draftPickTimer.cancel(); draftPickTimer = null; }
        if (fightTimer     != null) { fightTimer.cancel();     fightTimer     = null; }
        HandlerList.unregisterAll(this);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private int getAliveCount(Set<UUID> team) {
        int alive = 0;
        for (UUID uid : team) if (!deadPlayers.contains(uid) && Bukkit.getPlayer(uid) != null) alive++;
        return alive;
    }

    /** Team members currently online (used pre-fight to detect full-team quits). */
    private int countOnline(Set<UUID> team) {
        int n = 0;
        for (UUID uid : team) if (Bukkit.getPlayer(uid) != null) n++;
        return n;
    }

    private static String formatTime(int seconds) {
        return seconds >= 60
                ? (seconds / 60) + "m " + (seconds % 60) + "s"
                : seconds + "s";
    }

    private void broadcastAll(String title, String sub) {
        for (UUID uid : getAllParticipants()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) p.sendTitle(title, sub);
        }
    }

    private void broadcastTitle(String title, String sub) { broadcastAll(title, sub); }

    private void broadcastSound(Sound sound, float vol, float pitch) {
        for (UUID uid : getAllParticipants()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) p.playSound(p.getLocation(), sound, vol, pitch);
        }
    }

    private Set<UUID> getAllParticipants() {
        Set<UUID> all = new HashSet<>();
        all.addAll(teamRed);
        all.addAll(teamBlue);
        return all;
    }

    // ── Getters for EventCommand ──────────────────────────────────────────────

    public RRPhase getPhase()              { return phase; }
    public UUID getCaptainRed()            { return captainRed; }
    public UUID getCaptainBlue()           { return captainBlue; }
    public boolean isRedPicksTurn()        { return redPicksTurn; }
    public List<UUID> getDraftPool()       { return Collections.unmodifiableList(draftPool); }
    public Set<UUID> getTeamRed()          { return Collections.unmodifiableSet(teamRed); }
    public Set<UUID> getTeamBlue()         { return Collections.unmodifiableSet(teamBlue); }
    public String getTeamLabel(UUID uid)   { return teamRed.contains(uid) ? "§cRed" : teamBlue.contains(uid) ? "§9Blue" : "§7None"; }

    public int getAliveOnTeam(String team) {
        return getAliveCount("red".equals(team) ? teamRed : teamBlue);
    }

    public List<String> getAliveNames(String team) {
        Set<UUID> roster = "red".equals(team) ? teamRed : teamBlue;
        List<String> names = new ArrayList<String>();
        for (UUID uid : roster) {
            if (deadPlayers.contains(uid)) continue;
            Player p = Bukkit.getPlayer(uid);
            names.add(p != null ? p.getName() : "?");
        }
        return names;
    }

    public List<String> getDraftNames() {
        List<String> names = new ArrayList<String>();
        for (UUID uid : draftPool) {
            Player p = Bukkit.getPlayer(uid);
            names.add(p != null ? p.getName() : "?");
        }
        return names;
    }

    public int getTeamKills(String team) {
        Set<UUID> roster = "red".equals(team) ? teamRed : teamBlue;
        int n = 0;
        for (UUID u : roster) {
            n += kills.getOrDefault(u, 0);
        }
        return n;
    }

    public String getTeamKey(UUID uuid) {
        if (uuid == null) return null;
        if (teamRed.contains(uuid)) return "red";
        if (teamBlue.contains(uuid)) return "blue";
        return null;
    }

    public int getFightTimeLeft() {
        return Math.max(0, fightTimeLeft);
    }

    public int getDraftSecondsLeft() {
        return Math.max(0, draftSecondsLeft);
    }

    public int getPlayerKills(UUID uuid) {
        return uuid == null ? 0 : kills.getOrDefault(uuid, 0);
    }
}
