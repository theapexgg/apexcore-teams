package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.PlayerVisibilityUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CombatManager implements Listener {

    private final ApexCore plugin;

    private final Map<UUID, Long> combatTags = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastAttackerMap = new ConcurrentHashMap<>();
    private final Set<String> blockedCommands = new HashSet<>();
    // FIX: ConcurrentHashMap.newKeySet() is faster + safer than Collections.synchronizedSet
    private final Set<UUID> kickedPlayers = ConcurrentHashMap.newKeySet();
    /** Set when a disconnect triggers combat-log death processing (skip fall pose). */
    private final Set<UUID> combatLogDeaths = ConcurrentHashMap.newKeySet();
    /** One-shot bypass for forced teleports (e.g. parkour finish → spawn). */
    private final Set<UUID> bypassNextTeleport = ConcurrentHashMap.newKeySet();

    private final Map<UUID, Long> actionBarPauseUntil = new ConcurrentHashMap<>();
    private final Map<UUID, String> actionBarOverrideMsg = new ConcurrentHashMap<>();

    private BukkitTask tagTickerTask;
    private static final long TAG_DURATION_MS = 15000L;
    private static final long SELF_TAG_DURATION_MS = 15000L;
    /** Bow boost (self-arrow): shorter than a real hit so rotations are not a 15s jail. */
    private static final long BOW_BOOST_SELF_TAG_MS = 10000L;

    public CombatManager(ApexCore plugin) {
        this.plugin = plugin;
        loadBlockedCommands();

        this.tagTickerTask = new BukkitRunnable() {
            @Override
            public void run() {
                updateCombatTags();
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    public void shutdown() {
        if (tagTickerTask != null) {
            tagTickerTask.cancel();
            tagTickerTask = null;
        }
        combatTags.clear();
        actionBarPauseUntil.clear();
        kickedPlayers.clear();
        combatLogDeaths.clear();
    }

    public void pushActionBarPriority(Player p, String msg, int durationTicks) {
        actionBarOverrideMsg.put(p.getUniqueId(), msg);
        actionBarPauseUntil.put(p.getUniqueId(), System.currentTimeMillis() + (durationTicks * 50L));
        TitleUtils.sendActionBar(p, msg);
    }

    public void tag(Player victim, Player attacker) {
        boolean isSelf = victim != null && victim.equals(attacker);
        tag(victim, attacker, isSelf ? SELF_TAG_DURATION_MS : TAG_DURATION_MS);
    }

    public void tag(Player victim, Player attacker, long durationMs) {
        if (victim == null || attacker == null || durationMs <= 0) return;
        if (victim.isDead() || attacker.isDead()) return;

        if (plugin.getEventManager().isPlayerInEvent(victim) || plugin.getEventManager().isPlayerInEvent(attacker)) {
            return;
        }
        if (plugin.getDuelManager() != null
                && (plugin.getDuelManager().isDuelBusy(victim) || plugin.getDuelManager().isDuelBusy(attacker))) {
            return;
        }
        if (plugin.getWagerManager() != null
                && (plugin.getWagerManager().isInWager(victim) || plugin.getWagerManager().isInWager(attacker))) {
            return;
        }
        if (plugin.getClanWarManager() != null && plugin.getClanWarManager().getFights() != null
                && (plugin.getClanWarManager().getFights().isInFight(victim)
                || plugin.getClanWarManager().getFights().isInFight(attacker))) {
            return;
        }

        long now = System.currentTimeMillis();
        boolean isSelf = victim.equals(attacker);

        long newExpiry = now + durationMs;

        if (isTagged(victim)) {
            long currentExpiry = combatTags.get(victim.getUniqueId());
            if (newExpiry <= currentExpiry) {
                if (!isSelf) lastAttackerMap.put(victim.getUniqueId(), attacker.getUniqueId());
                dismissFishingCaptcha(victim);
                if (!isSelf) dismissFishingCaptcha(attacker);
                return;
            }
        }

        if (!isTagged(victim)) {
            victim.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lCOMBAT &8» &7You are now in combat! Do not log out"));
        }
        combatTags.put(victim.getUniqueId(), newExpiry);
        cancelPlayerTeleports(victim);
        dismissFishingCaptcha(victim);
        if (!isSelf) cancelPlayerTeleports(attacker);

        if (!isSelf) {
            if (!isTagged(attacker)) {
                attacker.sendMessage(ChatColor.translateAlternateColorCodes('&', "&c&lCOMBAT &8» &7You are now in combat! Do not log out"));
            }
            combatTags.put(attacker.getUniqueId(), newExpiry);
            lastAttackerMap.put(victim.getUniqueId(), attacker.getUniqueId());
            dismissFishingCaptcha(attacker);
        }
    }

    private void dismissFishingCaptcha(Player player) {
        if (plugin.getFishingCaptchaListener() == null) return;
        plugin.getFishingCaptchaListener().dismissForCombat(player);
    }

    /**
     * Bow-boost disable zones: cancels self-arrow hits (no damage, no knockback boost)
     * inside configured WorldGuard regions (e.g. Mesa Special KoTH) and active boss zones.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSelfBowBoost(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player) || !(e.getDamager() instanceof Arrow)) return;
        Arrow arrow = (Arrow) e.getDamager();
        if (!(arrow.getShooter() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        if (!victim.equals(arrow.getShooter())) return;

        if (isBowBoostDisabledAt(victim)) {
            e.setCancelled(true);
            arrow.remove();
            TitleUtils.sendActionBar(victim, ChatColor.translateAlternateColorCodes('&',
                    "&cBow-boosting is disabled in this area."));
        }
    }

    /** True in configured no-bow-boost / no-knockback regions and active boss zones. */
    public boolean isCapKnockbackDisabled(Player player) {
        return isBowBoostDisabledAt(player);
    }

    private boolean isBowBoostDisabledAt(Player p) {
        // Active boss fights always disallow bow-boosting inside the zone.
        if (plugin.getBossManager() != null
                && plugin.getBossManager().isInsideActiveBossZone(p.getLocation())) {
            return true;
        }

        List<String> regions = new ArrayList<String>();
        regions.addAll(plugin.getConfig().getStringList("combat.no-bow-boost-regions"));
        regions.addAll(plugin.getConfig().getStringList("combat.no-knockback-regions"));
        if (regions.isEmpty()) return false;
        try {
            com.sk89q.worldguard.protection.managers.RegionManager rm =
                    com.sk89q.worldguard.bukkit.WGBukkit.getRegionManager(p.getWorld());
            if (rm == null) return false;
            for (com.sk89q.worldguard.protection.regions.ProtectedRegion region
                    : rm.getApplicableRegions(p.getLocation())) {
                for (String blocked : regions) {
                    if (region.getId().equalsIgnoreCase(blocked)) return true;
                }
            }
        } catch (Throwable ignored) {
            // WorldGuard missing/incompatible — don't break combat.
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = null;

        if (e.getDamager() instanceof EnderPearl) return;

        if (e.getDamager() instanceof Player) {
            attacker = (Player) e.getDamager();
        } else if (e.getDamager() instanceof Projectile) {
            Projectile proj = (Projectile) e.getDamager();
            if (proj.getShooter() instanceof Player) {
                attacker = (Player) proj.getShooter();
            }
        }

        if (attacker != null) {
            if (attacker.equals(victim) && e.getDamager() instanceof Arrow) {
                tag(victim, attacker, BOW_BOOST_SELF_TAG_MS);
                return;
            }
            tag(victim, attacker);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        clearTag(e.getEntity());
    }

    /**
     * Blocks command/plugin teleports while combat-tagged. Ender pearls are allowed.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (!isTagged(p)) return;
        if (isCombatTeleportExempt(p, e)) return;

        e.setCancelled(true);
        sendCombatTeleportDenied(p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!isTagged(e.getPlayer())) return;

        String message = e.getMessage().toLowerCase(Locale.ROOT);
        String command = normalizeCommandRoot(message);

        if (blockedCommands.contains(command)) {
            if (isClanCombatCommandExempt(command, message)) return;
            if (isSpectatorExitCommand(e.getPlayer(), command)) return;
            e.setCancelled(true);
            e.getPlayer().sendMessage(ChatColor.RED + "You cannot use this command while in combat!");
        }
    }

    /**
     * "/spawn", "/apexcore:spawn", "/ApexCore:EC foo" -> "/spawn" / "/ec"
     */
    private static String normalizeCommandRoot(String messageLower) {
        String token = messageLower.trim().split("\\s+")[0];
        if (token.isEmpty()) return token;
        if (token.charAt(0) != '/') {
            token = "/" + token;
        }
        int colon = token.indexOf(':');
        if (colon >= 0) {
            token = "/" + token.substring(colon + 1);
        }
        return token;
    }

    /**
     * Allow essential team communication/coordination mid-fight without opening
     * vault/bank/teleport-style exploits from the rest of /team.
     */
    private static boolean isClanCombatCommandExempt(String normalizedRoot, String messageLower) {
        if (!normalizedRoot.equals("/clan") && !normalizedRoot.equals("/team")
                && !normalizedRoot.equals("/c") && !normalizedRoot.equals("/f")) return false;
        String[] parts = messageLower.trim().split("\\s+");
        if (parts.length < 2) return false;
        String sub = parts[1];
        return sub.equals("ff") || sub.equals("friendlyfire")
                || sub.equals("chat") || sub.equals("c");
    }

    /** Dead/spectating players can still return to spawn while the tag lingers. */
    private boolean isSpectatorExitCommand(Player p, String command) {
        if (p == null || command == null) return false;
        EventManager em = plugin.getEventManager();
        boolean eventSpec = em != null && em.isPassiveSpectator(p);
        TournamentManager tm = plugin.getTournamentManager();
        boolean tourneySpec = tm != null && (tm.isSpectator(p) || tm.isMatchSpectator(p));
        DuelManager dm = plugin.getDuelManager();
        boolean duelSpec = dm != null && dm.isSpectating(p);
        if (!eventSpec && !tourneySpec && !duelSpec) return false;
        return command.equals("/spawn") || command.equals("/home") || command.equals("/hub")
                || command.equals("/event") || command.equals("/minigame") || command.equals("/mg")
                || command.equals("/leave") || command.equals("/unspec") || command.equals("/unspectate");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onKick(PlayerKickEvent e) {
        kickedPlayers.add(e.getPlayer().getUniqueId());
    }

    /**
     * LOWEST so combat-log death (and empty inventory) happen before JoinListener
     * snapshots the profile. Running after that save was a hitch + ghost + dupe:
     * full inv written, then setHealth(0) nested a whole PlayerDeathEvent into quit.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();

        if (kickedPlayers.contains(uuid)) {
            kickedPlayers.remove(uuid);
            clearTag(p);
            return;
        }

        boolean inProtectedMatch = plugin.getDuelManager() != null && plugin.getDuelManager().isDuelBusy(p);
        inProtectedMatch = inProtectedMatch || (plugin.getTournamentManager() != null && plugin.getTournamentManager().isFighting(p));

        if (isTagged(p) && !inProtectedMatch) {
            Bukkit.broadcastMessage(ChatColor.RED + p.getName() + " logged out in combat");
            combatLogDeaths.add(uuid);
            if (!p.isDead()) {
                p.setHealth(0.0);
            }
            PlayerVisibilityUtil.forceRemoveFromClients(p, Bukkit.getOnlinePlayers());
        }

        clearTag(p);
    }

    private void updateCombatTags() {
        if (combatTags.isEmpty()) return;

        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = combatTags.entrySet().iterator();

        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            UUID uuid = entry.getKey();
            Long expiry = entry.getValue();
            Player p = Bukkit.getPlayer(uuid);

            if (p == null || !p.isOnline()) {
                it.remove();
                lastAttackerMap.remove(uuid);
                continue;
            }

            if (actionBarPauseUntil.containsKey(uuid)) {
                if (actionBarPauseUntil.get(uuid) > now) {
                    String override = actionBarOverrideMsg.get(uuid);
                    if (override != null) TitleUtils.sendActionBar(p, override);
                    continue;
                } else {
                    actionBarPauseUntil.remove(uuid);
                    actionBarOverrideMsg.remove(uuid);
                }
            }

            if (now > expiry) {
                it.remove();
                lastAttackerMap.remove(uuid);
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&a&lCOMBAT &8» &aYou are no longer in combat"));
                p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 2f);
                // Deliver any vote rewards that were deferred while in combat
                if (plugin.getVoteManager() != null) {
                    plugin.getVoteManager().deliverDeferredVoteRewards(p);
                }
            }
            // Combat tag is shown on scoreboard — do not overwrite action bar here.
        }
    }

    public boolean isTagged(Player p) {
        if (p == null) return false;
        Long expiry = combatTags.get(p.getUniqueId());
        return expiry != null && expiry > System.currentTimeMillis();
    }

    public long getTagRemainingMillis(Player p) {
        if (p == null) return 0L;
        Long expiry = combatTags.get(p.getUniqueId());
        if (expiry == null) return 0L;
        return Math.max(0L, expiry - System.currentTimeMillis());
    }

    /** @return true if the player is combat-tagged and the action should be blocked */
    public boolean blockCombatTeleport(Player p) {
        if (p == null || !isTagged(p)) return false;
        sendCombatTeleportDenied(p);
        return true;
    }

    public void sendCombatTeleportDenied(Player p) {
        if (p == null) return;
        p.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&c&lCOMBAT &8» &cYou cannot teleport while in combat!"));
    }

    /** Allows the next {@link PlayerTeleportEvent} once (consumed on use). */
    public void allowNextTeleport(Player p) {
        if (p != null) bypassNextTeleport.add(p.getUniqueId());
    }

    private void cancelPlayerTeleports(Player p) {
        if (p == null) return;
        if (plugin.getKothManager() != null) {
            plugin.getKothManager().cancelPendingTeleport(p);
        }
    }

    private boolean isCombatTeleportExempt(Player p, PlayerTeleportEvent e) {
        if (bypassNextTeleport.remove(p.getUniqueId())) return true;
        if (p.hasPermission("apex.staff")) return true;
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(p)) return true;
        if (plugin.getEventManager() != null && plugin.getEventManager().isSpectating(p)) return true;
        // Death/respawn: tag is cleared on death; allow any respawn-related cause just in case
        PlayerTeleportEvent.TeleportCause cause = e.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.SPECTATE) return true;
        if (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return true;
        return false;
    }

    public void clearTag(Player p) {
        if (p == null) return;
        combatTags.remove(p.getUniqueId());
        lastAttackerMap.remove(p.getUniqueId());
        actionBarPauseUntil.remove(p.getUniqueId());
        actionBarOverrideMsg.remove(p.getUniqueId());
    }

    /** @return true if this death was caused by combat-logging on disconnect. */
    public boolean isCombatLogDeath(Player p) {
        return p != null && combatLogDeaths.contains(p.getUniqueId());
    }

    /**
     * @return true if this death was caused by combat-logging on disconnect; clears the flag.
     */
    public boolean consumeCombatLogDeath(Player p) {
        return p != null && combatLogDeaths.remove(p.getUniqueId());
    }

    /**
     * Kills a combat-tagged player for anticheat punishment, crediting their last attacker.
     * Does not use {@link #combatLogDeaths} — the victim stays online through a normal death.
     */
    public void applyCombatPunishmentDeath(Player victim) {
        if (victim == null || victim.isDead()) return;

        UUID attackerId = lastAttackerMap.get(victim.getUniqueId());
        Player attacker = attackerId != null ? Bukkit.getPlayer(attackerId) : null;
        if (attacker != null && attacker.isOnline() && !attacker.equals(victim)) {
            victim.damage(victim.getHealth(), attacker);
        } else {
            victim.setHealth(0.0);
        }
    }

    private void loadBlockedCommands() {
        blockedCommands.add("/spawn");
        blockedCommands.add("/home");
        blockedCommands.add("/clan");
        blockedCommands.add("/team");
        blockedCommands.add("/c");
        blockedCommands.add("/f");
        blockedCommands.add("/warp");
        blockedCommands.add("/koth");
        blockedCommands.add("/w");
        blockedCommands.add("/ec");
        blockedCommands.add("/echest");
        blockedCommands.add("/enderchest");
        blockedCommands.add("/pv");
        blockedCommands.add("/vaults");
        blockedCommands.add("/pvault");
        blockedCommands.add("/playervault");
        blockedCommands.add("/vault");
        blockedCommands.add("/fix");
        blockedCommands.add("/repair");
        blockedCommands.add("/outpost");
        blockedCommands.add("/outposts");
        blockedCommands.add("/ah");
        blockedCommands.add("/auction");
        blockedCommands.add("/auctions");
        blockedCommands.add("/shop");
        blockedCommands.add("/market");
        blockedCommands.add("/mobshop");
        blockedCommands.add("/trade");
        blockedCommands.add("/baltop");
        blockedCommands.add("/balancetop");
        blockedCommands.add("/gift");
        blockedCommands.add("/gifts");
        blockedCommands.add("/pay");
        blockedCommands.add("/givemoney");
        blockedCommands.add("/parkour");
        blockedCommands.add("/back");
        blockedCommands.add("/afk");
        blockedCommands.add("/hub");
        blockedCommands.add("/lobby");
        blockedCommands.add("/event");
        blockedCommands.add("/minigame");
        blockedCommands.add("/mg");
        blockedCommands.add("/kotl");
        blockedCommands.add("/hardpoint");
        blockedCommands.add("/hp");
        blockedCommands.add("/hardpointevent");
        blockedCommands.add("/boss");
        blockedCommands.add("/warboss");
        blockedCommands.add("/bossevent");
        blockedCommands.add("/duel");
        blockedCommands.add("/duels");
        blockedCommands.add("/1v1");
        blockedCommands.add("/trash");
    }
}