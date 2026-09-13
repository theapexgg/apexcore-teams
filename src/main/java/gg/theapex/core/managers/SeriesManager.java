package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.npc.CustomNPC;
import gg.theapex.core.npc.NPCManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.SpawnRegionUtil;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Series — the only team ladder and the only cash path.
 *
 * Weekday: 4v4, own kit with Apex specials, first-to-2 rounds. One counted
 * series per rolling 20h, max 5 a week, one counted series per opponent tag
 * per week, minimum 3 counted to make Sunday. Counted wins pay Kill keys to
 * the four who played; tag streaks 3 and 5 pay an Event key each, once.
 *
 * Sunday ~21:00 Europe/Berlin: top 8 by the week board. Money Sunday every
 * second week ($300 cash / $100 credit / $50 credit, staff pays on the
 * existing /giftcard path); off-week Sunday is the title night plus keys.
 *
 * Kit: snapshot at match start, refilled every round and at the end — the
 * snapshot is a copy, dying on the pad never deletes the FFA loadout.
 * Stack caps: ~8 webs, 2 Web Field, 4 switch snowballs. No god apples,
 * no event flares, no P5 trophy pieces.
 */
public class SeriesManager implements Listener {

    private final ApexCore plugin;
    private File file;
    private FileConfiguration data;

    // ── Arena ───────────────────────────────────────────────────────────────
    private Location spawnA;
    private Location spawnB;
    private Location specSpawn;
    private String arenaRegion = "";

    // ── Queue / challenge ───────────────────────────────────────────────────
    private final Map<String, QueueEntry> queue = new ConcurrentHashMap<String, QueueEntry>();
    private final Map<String, Challenge> challenges = new ConcurrentHashMap<String, Challenge>();
    private final Map<String, Long> seriesLockUntil = new ConcurrentHashMap<String, Long>();
    private final Map<UUID, FamilyCache> familyCache = new ConcurrentHashMap<UUID, FamilyCache>();

    // ── Week board ──────────────────────────────────────────────────────────
    private long weekStart;
    private final Map<String, WeekClanData> weekData = new ConcurrentHashMap<String, WeekClanData>();
    private final Map<UUID, WeekKeys> weekKeys = new ConcurrentHashMap<UUID, WeekKeys>();
    private List<String> lastWeekLines = new ArrayList<String>();

    // ── Sunday ──────────────────────────────────────────────────────────────
    private boolean sundaySeeded;
    private final List<String> sundayField = new ArrayList<String>();
    private final Map<String, Integer> sundayLosses = new HashMap<String, Integer>();
    /** "auto" | "money" | "off" — staff override for the biweekly parity. */
    private String prizeOverride = "auto";
    private boolean manualFreeze;
    private String sundayChampionId;
    private List<String> lastSundayPodium = new ArrayList<String>();
    private boolean lastSundayMoney;
    private long lastSundayAt;

    // ── Live match ──────────────────────────────────────────────────────────
    private SeriesMatch live;
    private final Set<UUID> outsideSpecs = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Set<UUID> keepKitUntilRespawn = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    /** Fighters who ended a match dead or offline — refill lands on respawn/join. [0]=contents, [1]=armor. */
    private final Map<UUID, ItemStack[][]> pendingRestore = new ConcurrentHashMap<UUID, ItemStack[][]>();
    private BukkitTask tickTask;

    public SeriesManager(ApexCore plugin) {
        this.plugin = plugin;
        loadData();
        ensureWeekCurrent();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                tick();
            }
        }, 20L, 20L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (live != null) {
            endMatch(null, "Server reload", true, false);
        }
        queue.clear();
        saveData();
    }

    // ── Copy ────────────────────────────────────────────────────────────────

    public String prefix() {
        return ChatUtil.channel("SERIES");
    }

    public void msg(CommandSender sender, String body) {
        sender.sendMessage(prefix() + ChatUtil.color(body));
    }

    // ── Config ──────────────────────────────────────────────────────────────

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("series.enabled", true);
    }

    public int getSlateSize() {
        return Math.max(2, plugin.getConfig().getInt("series.slate-size", 4));
    }

    public int getRoundsToWin() {
        return Math.max(1, plugin.getConfig().getInt("series.rounds-to-win", 2));
    }

    public int getFinalRoundsToWin() {
        return Math.max(getRoundsToWin(), plugin.getConfig().getInt("series.final-rounds-to-win", 3));
    }

    public int getRoundSeconds() {
        return Math.max(60, plugin.getConfig().getInt("series.round-seconds", 300));
    }

    private TimeZone tz() {
        String id = plugin.getConfig().getString("series.timezone", "Europe/Berlin");
        return TimeZone.getTimeZone(id == null ? "Europe/Berlin" : id);
    }

    private long hoursMs(String key, long def) {
        return Math.max(0L, plugin.getConfig().getLong("series." + key, def)) * 3600_000L;
    }

    private long daysMs(String key, long def) {
        return Math.max(0L, plugin.getConfig().getLong("series." + key, def)) * 86_400_000L;
    }

    public boolean isArenaReady() {
        return spawnA != null && spawnB != null && specSpawn != null
                && spawnA.getWorld() != null && spawnB.getWorld() != null && specSpawn.getWorld() != null;
    }

    public boolean isInSeries(Player p) {
        return p != null && live != null && live.contains(p.getUniqueId());
    }

    public boolean isInSeries(UUID uuid) {
        return uuid != null && live != null && live.contains(uuid);
    }

    /** True while a Series death/end still holds their kit (skip spawn auto-kit). */
    public boolean shouldKeepSeriesKit(Player p) {
        return p != null && (isInSeries(p) || keepKitUntilRespawn.contains(p.getUniqueId()));
    }

    /** Specials stay ON on the pads — webs place for live fighters inside the arena. */
    public boolean isWebPlacementAllowed(Player p, Location loc) {
        return isInSeries(p) && live != null && !live.betweenRounds && !live.paused
                && !live.eliminated.contains(p.getUniqueId()) && inArena(loc);
    }

    /** Apex specials (webs / switch / pets) are ON inside a live Series round. */
    public boolean isLiveArenaLocation(Location loc) {
        return live != null && !live.betweenRounds && !live.paused && inArena(loc);
    }

    /** True while this fighter is in a live round — false between rounds or after elimination. */
    public boolean isRoundLive(Player p) {
        return isInSeries(p) && live != null && !live.betweenRounds && !live.paused
                && !live.eliminated.contains(p.getUniqueId());
    }

    /**
     * One cage per player per round on the pads — five pets can't chain.
     * Returns false when this fighter already burned their cage this round.
     */
    public boolean canUseCageThisRound(Player p) {
        if (live == null || !live.contains(p.getUniqueId())) return true;
        return isRoundLive(p) && !live.cageUsed.contains(p.getUniqueId());
    }

    /** Called once the cage actually lands — a whiffed activation doesn't burn the round. */
    public void markCageUsed(Player p) {
        if (live != null && live.contains(p.getUniqueId())) {
            live.cageUsed.add(p.getUniqueId());
        }
    }

    public SeriesMatch getLive() {
        return live;
    }

    // ── Week clock ──────────────────────────────────────────────────────────

    /** Monday 00:00 in the Series timezone. */
    public long currentWeekStart() {
        Calendar cal = Calendar.getInstance(tz());
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        int dow = cal.get(Calendar.DAY_OF_WEEK); // SUNDAY=1 .. SATURDAY=7
        int back = (dow == Calendar.SUNDAY) ? 6 : dow - Calendar.MONDAY;
        cal.add(Calendar.DAY_OF_MONTH, -back);
        return cal.getTimeInMillis();
    }

    private void ensureWeekCurrent() {
        long start = currentWeekStart();
        if (start == weekStart) return;
        // Order matters: bump the epoch first — archiveWeek reads the old
        // maps via computeStandings(), which must not re-enter this method.
        boolean archive = weekStart > 0L;
        weekStart = start;
        if (archive) {
            archiveWeek();
        }
        weekData.clear();
        weekKeys.clear();
        sundaySeeded = false;
        sundayField.clear();
        sundayLosses.clear();
        sundayChampionId = null;
        prizeOverride = "auto";
        manualFreeze = false;
        saveData();
    }

    private void archiveWeek() {
        lastWeekLines = new ArrayList<String>();
        List<Standing> standings = computeStandings();
        for (int i = 0; i < standings.size() && i < 8; i++) {
            Standing s = standings.get(i);
            lastWeekLines.add(s.name + " " + s.wins + "W-" + (s.counted - s.wins) + "L");
        }
    }

    /** Money Sunday every second week, anchored to a Monday date in config. */
    public boolean isMoneyWeek() {
        if ("money".equalsIgnoreCase(prizeOverride)) return true;
        if ("off".equalsIgnoreCase(prizeOverride)) return false;
        String anchor = plugin.getConfig().getString("series.money-week-anchor", "2026-09-28");
        long anchorMs;
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
            fmt.setTimeZone(tz());
            anchorMs = fmt.parse(anchor).getTime();
        } catch (Exception e) {
            return (currentWeekStart() / 604_800_000L) % 2L == 0L;
        }
        long diffWeeks = Math.round((currentWeekStart() - anchorMs) / 604_800_000.0D);
        return diffWeeks % 2L == 0L;
    }

    /** Sunday slates freeze at 20:00 in the Series timezone. */
    public boolean isSlateFrozen() {
        if (manualFreeze) return true;
        Calendar cal = Calendar.getInstance(tz());
        int freezeHour = plugin.getConfig().getInt("series.sunday-freeze-hour", 20);
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                && cal.get(Calendar.HOUR_OF_DAY) >= freezeHour;
    }

    /** Counted series run Monday 00:00 through Saturday night board close. */
    public boolean isCountedWindowOpen() {
        Calendar cal = Calendar.getInstance(tz());
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        if (dow == Calendar.SUNDAY) return false;
        if (dow == Calendar.SATURDAY) {
            int close = plugin.getConfig().getInt("series.saturday-close-hour", 23);
            return cal.get(Calendar.HOUR_OF_DAY) < close;
        }
        return true;
    }

    public String formatSundayLabel() {
        return isMoneyWeek()
                ? "Money Sunday &8» &f$300 / $100 / $50"
                : "Sunday final &8» &fTitle + keys";
    }

    // ── Slate ───────────────────────────────────────────────────────────────

    public void slateShow(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) {
            msg(p, "&cJoin a team first.");
            return;
        }
        List<UUID> slate = clan.getSeriesSlate();
        msg(p, "&7Slate &8(&f" + slate.size() + "&7/&f" + getSlateSize() + "&8)"
                + (isSlateFrozen() ? " &8· &cfrozen until the final" : ""));
        if (slate.isEmpty()) {
            msg(p, "&8No fighters picked. &7/series slate add <player>");
            return;
        }
        for (UUID id : slate) {
            Player online = Bukkit.getPlayer(id);
            msg(p, "  &8- &f" + nameOf(id) + (online != null ? " &a(online)" : " &7(offline)"));
        }
    }

    public void slateAdd(Player p, String name) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        String block = slateEditReason(p, clan);
        if (block != null) {
            msg(p, block);
            return;
        }
        UUID target = memberByName(clan, name);
        if (target == null) {
            msg(p, "&cThat player is not on your roster.");
            return;
        }
        List<UUID> slate = clan.getSeriesSlate();
        if (slate.contains(target)) {
            msg(p, "&7Already on the slate.");
            return;
        }
        if (slate.size() >= getSlateSize()) {
            msg(p, "&cSlate is full (" + getSlateSize() + "). Remove someone first.");
            return;
        }
        long tenureMs = hoursMs("roster-tenure-hours", 24L);
        if (tenureMs > 0L && !clan.isLeader(target) && !clan.hasRosterTenure(target, tenureMs)) {
            msg(p, "&c" + nameOf(target) + " &7needs more time on the roster.");
            return;
        }
        for (Clan other : plugin.getClanManager().getAllClans()) {
            if (other.getId().equals(clan.getId())) continue;
            if (other.getSeriesSlate().contains(target)) {
                msg(p, "&cThey are already slated for another tag this week.");
                return;
            }
        }
        slate.add(target);
        clan.setSeriesSlate(slate);
        plugin.getClanManager().saveClan(clan);
        msg(p, "&a" + nameOf(target) + " &7added to the slate &8(&f" + slate.size() + "&7/&f" + getSlateSize() + "&8)&7.");
    }

    public void slateRemove(Player p, String name) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        String block = slateEditReason(p, clan);
        if (block != null) {
            msg(p, block);
            return;
        }
        UUID target = memberByName(clan, name);
        if (target == null) {
            msg(p, "&cThat player is not on your roster.");
            return;
        }
        List<UUID> slate = clan.getSeriesSlate();
        if (!slate.remove(target)) {
            msg(p, "&7They are not on the slate.");
            return;
        }
        clan.setSeriesSlate(slate);
        plugin.getClanManager().saveClan(clan);
        msg(p, "&c" + nameOf(target) + " &7dropped from the slate &8(&f" + slate.size() + "&7/&f" + getSlateSize() + "&8)&7.");
    }

    private String slateEditReason(Player p, Clan clan) {
        if (clan == null) return "&cJoin a team first.";
        if (!clan.isCaptain(p.getUniqueId())) return "&cLeader or captains set the slate.";
        if (isSlateFrozen()) return "&cSlates are frozen until after the Sunday final.";
        if (live != null && (live.clanA.equals(clan.getId()) || live.clanB.equals(clan.getId()))) {
            return "&cNo rotating mid-fight.";
        }
        if (queue.containsKey(clan.getId())) return "&cLeave the queue before rotating the slate.";
        return null;
    }

    private UUID memberByName(Clan clan, String name) {
        if (clan == null || name == null || name.trim().isEmpty()) return null;
        for (UUID id : clan.getMembers().keySet()) {
            if (name.equalsIgnoreCase(nameOf(id))) return id;
        }
        Player online = Bukkit.getPlayer(name);
        if (online != null && clan.getMembers().containsKey(online.getUniqueId())) {
            return online.getUniqueId();
        }
        return null;
    }

    // ── Gates ───────────────────────────────────────────────────────────────

    public String canFight(Player p, Clan clan) {
        if (!isEnabled()) return "&cSeries opens with the new map.";
        if (clan == null) return "&cJoin a team first.";
        if (!isArenaReady()) return "&cSeries pads are not set yet.";
        if (live != null) return "&cA series is already live. &7/series spec";
        if (plugin.getEventManager() != null && plugin.getEventManager().isPlayerInEvent(p)) {
            return "&cLeave the event first.";
        }
        if (plugin.getDuelManager() != null && plugin.getDuelManager().isInDuel(p)) {
            return "&cFinish your duel first.";
        }
        if (plugin.getTournamentManager() != null && plugin.getTournamentManager().isInTournament(p)) {
            return "&cLeave the tournament first.";
        }
        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            return "&cYou are combat tagged.";
        }
        if (!SpawnRegionUtil.isInSpawn(p)) return "&cQueue from spawn.";
        Long lock = seriesLockUntil.get(clan.getId());
        if (lock != null && lock.longValue() > System.currentTimeMillis()) {
            long mins = Math.max(1L, (lock.longValue() - System.currentTimeMillis()) / 60_000L);
            return "&cYour team dodged a ready check. Locked " + mins + "m.";
        }
        long clanAgeMs = hoursMs("min-clan-age-hours", 24L);
        if (clanAgeMs > 0L && clan.getCreatedAt() > 0L
                && System.currentTimeMillis() - clan.getCreatedAt() < clanAgeMs) {
            return "&cYour team is too new for Series.";
        }
        return null;
    }

    /** Null when a series between these two would count this week. */
    public String countedReason(Clan a, Clan b) {
        if (!isCountedWindowOpen()) return "Board is closed until Monday.";
        ensureWeekCurrent();
        int max = plugin.getConfig().getInt("series.max-counted-per-week", 5);
        long cdMs = hoursMs("counted-cooldown-hours", 20L);
        long now = System.currentTimeMillis();
        WeekClanData da = weekOf(a.getId());
        WeekClanData db = weekOf(b.getId());
        if (da.counted >= max) return a.getName() + " played all " + max + " counted series this week.";
        if (db.counted >= max) return b.getName() + " played all " + max + " counted series this week.";
        if (cdMs > 0L && now - da.lastCountedAt < cdMs) {
            return a.getName() + " counted again in " + fmtHours(da.lastCountedAt + cdMs - now) + ".";
        }
        if (cdMs > 0L && now - db.lastCountedAt < cdMs) {
            return b.getName() + " counted again in " + fmtHours(db.lastCountedAt + cdMs - now) + ".";
        }
        if (da.opponents.contains(b.getId())) {
            return "These tags already played a counted series this week.";
        }
        return null;
    }

    private String fmtHours(long ms) {
        long mins = Math.max(1L, ms / 60_000L);
        if (mins < 60L) return mins + "m";
        return (mins / 60L) + "h " + (mins % 60L) + "m";
    }

    /** Slate integrity — bans, tenure, alt families, live same-IP dupes. */
    private String slateReason(Clan clan, Set<UUID> roster) {
        if (clan == null || roster == null) return "&cInvalid slate.";
        long tenureMs = hoursMs("roster-tenure-hours", 24L);
        for (UUID id : roster) {
            if (isBanned(id)) {
                return "&c" + nameOf(id) + " &7cannot play Series.";
            }
            if (tenureMs > 0L && !clan.isLeader(id) && !clan.hasRosterTenure(id, tenureMs)) {
                return "&c" + nameOf(id) + " &7needs more time on the roster.";
            }
            for (UUID linked : familyOf(id)) {
                if (linked.equals(id)) continue;
                if (isBanned(linked)) {
                    return "&cA linked account of &f" + nameOf(id) + " &7is banned.";
                }
            }
        }
        List<UUID> ids = new ArrayList<UUID>(roster);
        for (int i = 0; i < ids.size(); i++) {
            Set<UUID> fam = familyOf(ids.get(i));
            for (int j = i + 1; j < ids.size(); j++) {
                if (fam.contains(ids.get(j))) {
                    return "&cTwo fighters on this slate share an account family.";
                }
            }
        }
        Map<String, UUID> liveIps = new HashMap<String, UUID>();
        for (UUID id : roster) {
            String ip = ipOf(Bukkit.getPlayer(id));
            if (ip == null || AltManager.isIgnoredIp(ip)) continue;
            UUID other = liveIps.put(ip, id);
            if (other != null) {
                return "&cTwo fighters on this slate share an account family.";
            }
        }
        return null;
    }

    private boolean pairAlts(Set<UUID> a, Set<UUID> b) {
        if (ipsOverlap(a, b)) return true;
        for (UUID id : a) {
            Set<UUID> fam = familyOf(id);
            for (UUID other : b) {
                if (fam.contains(other)) return true;
            }
        }
        return false;
    }

    private Set<UUID> familyOf(UUID uuid) {
        FamilyCache cached = familyCache.get(uuid);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.at < 60_000L) {
            return cached.family;
        }
        Set<UUID> family = new HashSet<UUID>();
        family.add(uuid);
        AltManager alts = plugin.getAltManager();
        if (alts != null) {
            long lookback = daysMs("alt-lookback-days", 14L);
            family.addAll(alts.getLinkedUuids(uuid, lookback));
        }
        familyCache.put(uuid, new FamilyCache(family, now));
        return family;
    }

    private boolean isBanned(UUID uuid) {
        return plugin.getPunishmentManager() != null
                && plugin.getPunishmentManager().hasActiveBanOrBlacklist(uuid);
    }

    /** Staff on the slate cannot take Money Sunday cash. */
    private boolean slateHasStaff(Set<UUID> roster) {
        for (UUID id : roster) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.hasPermission("apex.staff")) return true;
        }
        return false;
    }

    // ── Queue / challenge ───────────────────────────────────────────────────

    /** Resolves the clan's slate; must be exactly slate-size and all online. */
    private Set<UUID> resolveSlate(Player captain, Clan clan, boolean loud) {
        List<UUID> slate = clan.getSeriesSlate();
        if (slate.size() != getSlateSize()) {
            if (loud) msg(captain, "&cPick " + getSlateSize() + " fighters first. &7/series slate add <player>");
            return null;
        }
        for (UUID id : slate) {
            Player online = Bukkit.getPlayer(id);
            if (online == null || !online.isOnline()) {
                if (loud) msg(captain, "&c" + nameOf(id) + " &7is offline. Rotate the slate or wait.");
                return null;
            }
        }
        return new LinkedHashSet<UUID>(slate);
    }

    public void queue(Player captain) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        String block = canFight(captain, clan);
        if (block != null) {
            msg(captain, block);
            return;
        }
        if (!clan.isCaptain(captain.getUniqueId())) {
            msg(captain, "&cLeader or captains queue the series.");
            return;
        }
        if (queue.containsKey(clan.getId())) {
            msg(captain, "&7Already queued. &f/series leave &7to pull out.");
            return;
        }
        Set<UUID> slate = resolveSlate(captain, clan, true);
        if (slate == null) return;
        for (UUID id : slate) {
            Player member = Bukkit.getPlayer(id);
            String memberBlock = canFight(member, clan);
            if (memberBlock != null) {
                msg(captain, "&c" + member.getName() + " &7cannot queue. " + memberBlock);
                return;
            }
        }
        String slateBlock = slateReason(clan, slate);
        if (slateBlock != null) {
            msg(captain, slateBlock);
            return;
        }
        QueueEntry entry = new QueueEntry(clan.getId(), slate);
        entry.ready.add(captain.getUniqueId());
        entry.queuedAt = System.currentTimeMillis();
        queue.put(clan.getId(), entry);

        for (UUID id : slate) {
            if (id.equals(captain.getUniqueId())) continue;
            Player member = Bukkit.getPlayer(id);
            if (member == null) continue;
            TextComponent line = new TextComponent(prefix() + ChatUtil.color(
                    "&e" + clan.getName() + " &7is queuing a series. "));
            TextComponent btn = new TextComponent(ChatUtil.color("&a&l[READY]"));
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/series ready"));
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatUtil.color("&aClick to ready")).create()));
            line.addExtra(btn);
            member.spigot().sendMessage(line);
        }
        msg(captain, "&aQueued. &7Waiting on ready. Counted or practice is called when a match is found.");
        tryMatch();
    }

    public void leaveQueue(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) return;
        QueueEntry entry = queue.remove(clan.getId());
        if (entry == null) {
            Challenge ch = challenges.remove(clan.getId());
            if (ch != null) {
                msg(p, "&7Challenge cancelled.");
            } else {
                msg(p, "&cYou are not in queue.");
            }
            return;
        }
        if (entry.isFullyReady()) {
            long lockMs = Math.max(0L, plugin.getConfig().getLong("series.ready-dodge-lock-minutes", 30L)) * 60_000L;
            if (lockMs > 0L) {
                seriesLockUntil.put(clan.getId(), Long.valueOf(System.currentTimeMillis() + lockMs));
                saveData();
                msg(p, "&cDodged after ready — Series locked 30m.");
                return;
            }
        }
        msg(p, "&7Left the Series queue.");
    }

    public void ready(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) {
            msg(p, "&cJoin a team first.");
            return;
        }
        QueueEntry entry = queue.get(clan.getId());
        if (entry == null || !entry.selected.contains(p.getUniqueId())) {
            msg(p, "&cYou are not on the Series slate.");
            return;
        }
        entry.ready.add(p.getUniqueId());
        msg(p, "&aReady.");
        tryMatch();
    }

    public void challenge(Player captain, String tag) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        String block = canFight(captain, clan);
        if (block != null) {
            msg(captain, block);
            return;
        }
        if (!clan.isCaptain(captain.getUniqueId())) {
            msg(captain, "&cLeader or captains challenge.");
            return;
        }
        Clan target = findClan(tag);
        if (target == null) {
            msg(captain, "&cTeam not found.");
            return;
        }
        if (target.getId().equals(clan.getId())) {
            msg(captain, "&cPick another team.");
            return;
        }
        Set<UUID> slate = resolveSlate(captain, clan, true);
        if (slate == null) return;
        String slateBlock = slateReason(clan, slate);
        if (slateBlock != null) {
            msg(captain, slateBlock);
            return;
        }
        Challenge ch = new Challenge(clan.getId(), target.getId(), slate,
                System.currentTimeMillis() + 60_000L);
        challenges.put(target.getId(), ch);
        String countBlock = countedReason(clan, target);
        msg(captain, "&aChallenged &f" + target.getName() + "&7. "
                + (countBlock == null ? "&aCounts on the board." : "&7Practice — " + countBlock));
        for (Player online : target.getOnlineMembers()) {
            if (!target.isCaptain(online.getUniqueId())) continue;
            TextComponent line = new TextComponent(prefix() + ChatUtil.color(
                    "&f" + clan.getName() + " &7calls you out. "
                            + (countBlock == null ? "&aCounted series. " : "&7Practice. ")));
            TextComponent yes = new TextComponent(ChatUtil.color("&a&l[ACCEPT]"));
            yes.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/series accept"));
            TextComponent no = new TextComponent(ChatUtil.color(" &c&l[DENY]"));
            no.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/series deny"));
            line.addExtra(yes);
            line.addExtra(no);
            online.spigot().sendMessage(line);
        }
    }

    public void accept(Player captain) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        if (clan == null || !clan.isCaptain(captain.getUniqueId())) {
            msg(captain, "&cLeader or captains accept.");
            return;
        }
        Challenge ch = challenges.get(clan.getId());
        if (ch == null || ch.expiresAt < System.currentTimeMillis()) {
            challenges.remove(clan.getId());
            msg(captain, "&cNo challenge.");
            return;
        }
        String block = canFight(captain, clan);
        if (block != null) {
            msg(captain, block);
            return;
        }
        Clan challenger = plugin.getClanManager().getClanById(ch.fromClanId);
        if (challenger == null) {
            challenges.remove(clan.getId());
            msg(captain, "&cThat team is gone.");
            return;
        }
        Set<UUID> slate = resolveSlate(captain, clan, true);
        if (slate == null) return;
        String ourSlate = slateReason(clan, slate);
        if (ourSlate != null) {
            msg(captain, ourSlate);
            return;
        }
        String theirSlate = slateReason(challenger, ch.roster);
        if (theirSlate != null) {
            msg(captain, "&cTheir slate cannot fight. " + theirSlate);
            return;
        }
        if (pairAlts(slate, ch.roster)) {
            msg(captain, "&cToo much account overlap between the slates.");
            return;
        }
        if (resolveOnline(ch.roster).size() != ch.roster.size()) {
            msg(captain, "&cTheir slate is not fully online.");
            return;
        }
        if (!startMatch(challenger, ch.roster, clan, slate, false, false)) {
            msg(captain, "&cSeries could not start.");
            return;
        }
        challenges.remove(clan.getId());
    }

    public void deny(Player captain) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        if (clan == null) return;
        Challenge ch = challenges.remove(clan.getId());
        if (ch == null) {
            msg(captain, "&cNo challenge.");
            return;
        }
        msg(captain, "&7Denied.");
        Clan from = plugin.getClanManager().getClanById(ch.fromClanId);
        if (from != null) {
            for (Player online : from.getOnlineMembers()) {
                msg(online, "&c" + clan.getName() + " &7denied the challenge.");
            }
        }
    }

    /**
     * Similar records queue together first: fewest board-wins gap, then
     * whoever waited longest.
     */
    private void tryMatch() {
        if (live != null || !isArenaReady()) return;
        List<QueueEntry> ready = new ArrayList<QueueEntry>();
        for (QueueEntry entry : queue.values()) {
            if (entry.isFullyReady()) ready.add(entry);
        }
        for (int i = 0; i < ready.size(); i++) {
            QueueEntry a = ready.get(i);
            Clan clanA = plugin.getClanManager().getClanById(a.clanId);
            if (clanA == null) continue;
            String aBlock = slateReason(clanA, a.selected);
            if (aBlock != null) {
                dropQueue(a.clanId, aBlock);
                continue;
            }
            QueueEntry best = null;
            int bestDiff = Integer.MAX_VALUE;
            for (int j = 0; j < ready.size(); j++) {
                if (i == j) continue;
                QueueEntry b = ready.get(j);
                Clan clanB = plugin.getClanManager().getClanById(b.clanId);
                if (clanB == null) continue;
                if (slateReason(clanB, b.selected) != null) continue;
                if (pairAlts(a.selected, b.selected)) continue;
                int diff = Math.abs(weekOf(clanA.getId()).wins - weekOf(clanB.getId()).wins);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = b;
                }
            }
            if (best == null) continue;
            Clan clanB = plugin.getClanManager().getClanById(best.clanId);
            if (clanB == null) continue;
            if (!startMatch(clanA, a.selected, clanB, best.selected, false, false)) {
                continue;
            }
            return;
        }
    }

    // ── Match engine ────────────────────────────────────────────────────────

    private boolean startMatch(Clan a, Set<UUID> rosterA, Clan b, Set<UUID> rosterB,
                               boolean sundayMatch, boolean sundayFinal) {
        if (!isArenaReady() || live != null) return false;
        List<Player> aPlayers = resolveOnline(rosterA);
        List<Player> bPlayers = resolveOnline(rosterB);
        if (aPlayers.size() != rosterA.size() || bPlayers.size() != rosterB.size()) {
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&cSeries cancelled — a fighter went offline."));
            return false;
        }
        queue.remove(a.getId());
        queue.remove(b.getId());
        challenges.remove(a.getId());
        challenges.remove(b.getId());

        boolean counted = !sundayMatch && countedReason(a, b) == null;
        int roundsToWin = sundayFinal ? getFinalRoundsToWin() : getRoundsToWin();

        live = new SeriesMatch(a.getId(), b.getId(),
                new LinkedHashSet<UUID>(rosterA), new LinkedHashSet<UUID>(rosterB),
                counted, sundayMatch, sundayFinal, roundsToWin, System.currentTimeMillis());

        for (Player p : aPlayers) snapshotKit(p);
        for (Player p : bPlayers) snapshotKit(p);

        startRound();

        String kind = sundayFinal ? "SUNDAY FINAL" : (sundayMatch ? "SUNDAY" : (counted ? "COUNTED" : "PRACTICE"));
        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&a" + a.getName()
                + " &7vs &a" + b.getName() + " &8· &fFirst to " + roundsToWin
                + " &8(&e" + kind + "&8)"));
        for (Player p : aPlayers) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.5f, 1.4f);
            msg(p, "&aOwn kit, specials on. Kit refills every round.");
            hideAllSpecsFrom(p);
        }
        for (Player p : bPlayers) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.5f, 1.4f);
            msg(p, "&aOwn kit, specials on. Kit refills every round.");
            hideAllSpecsFrom(p);
        }
        if (!counted && !sundayMatch) {
            broadcastToMatch("&7Practice series — no board, no keys.");
        }
        return true;
    }

    private void startRound() {
        if (live == null) return;
        live.betweenRounds = false;
        live.eliminated.clear();
        live.cageUsed.clear();
        live.roundEndsAt = System.currentTimeMillis() + getRoundSeconds() * 1000L;
        List<Player> aPlayers = resolveOnline(live.rosterA);
        List<Player> bPlayers = resolveOnline(live.rosterB);
        // Anyone still on the death screen gets pulled through so the pad TP lands.
        for (Player p : aPlayers) if (p.isDead()) p.spigot().respawn();
        for (Player p : bPlayers) if (p.isDead()) p.spigot().respawn();
        for (Player p : aPlayers) applySnapshot(p);
        for (Player p : bPlayers) applySnapshot(p);
        scatter(aPlayers, spawnA);
        scatter(bPlayers, spawnB);
        int round = live.scoreA + live.scoreB + 1;
        broadcastToMatch("&eRound " + round + " &8· &f" + live.scoreA + " &7- &f" + live.scoreB);
    }

    private void scatter(List<Player> players, Location base) {
        int i = 0;
        for (Player p : players) {
            Location pad = base.clone().add((i % 3) - 1, 0, (i / 3) - 1);
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(p.getMaxHealth());
            p.setFoodLevel(20);
            p.setSaturation(10f);
            p.setFireTicks(0);
            p.teleport(pad);
            p.closeInventory();
            i++;
        }
    }

    private void broadcastToMatch(String body) {
        if (live == null) return;
        Set<UUID> everyone = new HashSet<UUID>(live.rosterA);
        everyone.addAll(live.rosterB);
        everyone.addAll(outsideSpecs);
        for (UUID id : everyone) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) msg(p, body);
        }
    }

    private void endRound(String winnerClanId) {
        if (live == null || live.betweenRounds) return;
        if (winnerClanId == null) {
            broadcastToMatch("&7Round void — rerun.");
            scheduleNextRound();
            return;
        }
        boolean aWon = winnerClanId.equals(live.clanA);
        if (aWon) live.scoreA++;
        else live.scoreB++;
        Clan winner = plugin.getClanManager().getClanById(winnerClanId);
        broadcastToMatch("&a" + (winner != null ? winner.getName() : "?") + " &7takes the round &8· &f"
                + live.scoreA + " &7- &f" + live.scoreB);
        if (live.scoreA >= live.roundsToWin) {
            endMatch(live.clanA, "Series", false, true);
        } else if (live.scoreB >= live.roundsToWin) {
            endMatch(live.clanB, "Series", false, true);
        } else {
            scheduleNextRound();
        }
    }

    private void scheduleNextRound() {
        if (live == null) return;
        live.betweenRounds = true;
        live.nextRoundAt = System.currentTimeMillis() + 5_000L;
        // Park everyone on their pads while the next round loads.
        for (UUID id : live.allFighters()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) continue;
            p.setGameMode(GameMode.SURVIVAL);
            Location pad = live.rosterA.contains(id) ? spawnA : spawnB;
            if (pad != null) p.teleport(pad);
        }
    }

    private void endMatch(String winnerClanId, String reason, boolean voided, boolean keysEligible) {
        SeriesMatch match = live;
        if (match == null) return;
        live = null;

        Clan a = plugin.getClanManager().getClanById(match.clanA);
        Clan b = plugin.getClanManager().getClanById(match.clanB);

        Set<UUID> everyone = new HashSet<UUID>(match.rosterA);
        everyone.addAll(match.rosterB);
        keepKitUntilRespawn.addAll(everyone);

        for (UUID id : everyone) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline() && p.isDead()) p.spigot().respawn();
            if (p == null || !p.isOnline() || p.isDead()) {
                // Refill lands when they respawn or log back in.
                ItemStack[] sc = match.snapContents.get(id);
                ItemStack[] sa = match.snapArmor.get(id);
                if (sc != null || sa != null) {
                    pendingRestore.put(id, new ItemStack[][]{sc, sa});
                }
                continue;
            }
            applySnapshotTo(match, p);
            p.setGameMode(GameMode.SURVIVAL);
            p.setAllowFlight(false);
            p.setFlying(false);
            if (plugin.getSpawnManager() != null) {
                plugin.getSpawnManager().teleportToSpawn(p);
            }
        }
        for (UUID id : new ArrayList<UUID>(outsideSpecs)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                unspec(p);
            } else {
                outsideSpecs.remove(id);
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                for (UUID id : everyone) {
                    keepKitUntilRespawn.remove(id);
                }
            }
        }, 600L);

        if (voided || winnerClanId == null) {
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&7Series called off &8· &f" + reason));
            return;
        }

        boolean winnerIsA = winnerClanId.equals(match.clanA);
        Clan winner = winnerIsA ? a : b;
        Clan loser = winnerIsA ? b : a;
        int scoreW = winnerIsA ? match.scoreA : match.scoreB;
        int scoreL = winnerIsA ? match.scoreB : match.scoreA;
        if (winner == null || loser == null) return;

        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&a" + winner.getName()
                + " &7beats &c" + loser.getName() + " &8· &f" + scoreW + " &7- &f" + scoreL
                + (match.sundayMatch ? " &8(&eSunday&8)" : (match.counted ? "" : " &8(&7practice&8)"))));

        if (match.sundayMatch) {
            recordSundayResult(winner, loser);
            return;
        }
        if (match.counted) {
            recordCountedResult(winner, loser, scoreW, scoreL,
                    winnerIsA ? match.rosterA : match.rosterB, keysEligible);
        }
    }

    private void recordCountedResult(Clan winner, Clan loser, int scoreW, int scoreL,
                                     Set<UUID> winnerRoster, boolean keysEligible) {
        ensureWeekCurrent();
        long now = System.currentTimeMillis();
        WeekClanData dw = weekOf(winner.getId());
        WeekClanData dl = weekOf(loser.getId());
        dw.counted++;
        dl.counted++;
        dw.wins++;
        dw.roundsFor += scoreW;
        dw.roundsAgainst += scoreL;
        dl.roundsFor += scoreL;
        dl.roundsAgainst += scoreW;
        dw.lastCountedAt = now;
        dl.lastCountedAt = now;
        dw.opponents.add(loser.getId());
        dl.opponents.add(winner.getId());
        dw.beaten.add(loser.getId());
        dw.streak++;
        dl.streak = 0;

        if (keysEligible) {
            awardWinKeys(winner, dw, winnerRoster);
        } else {
            broadcastClan(winner, "&7Series on the board, no keys — they walked.");
        }
        saveData();
        refreshBoards();
    }

    private void awardWinKeys(Clan winner, WeekClanData dw, Set<UUID> roster) {
        CrateManager crates = plugin.getCrateManager();
        if (crates == null) return;
        int killCap = plugin.getConfig().getInt("series.kill-keys-per-player-week", 5);
        int eventCap = plugin.getConfig().getInt("series.event-keys-per-player-week", 2);
        for (UUID id : roster) {
            WeekKeys wk = keysOf(id);
            if (wk.kill < killCap) {
                wk.kill++;
                crates.giveKey(id, "kill", 1, true);
                Player p = Bukkit.getPlayer(id);
                if (p != null) msg(p, "&a+1 Kill key &8(&f" + wk.kill + "&7/&f" + killCap + " &7this week&8)");
            }
        }
        boolean hitThree = dw.streak >= 3 && !dw.streak3Paid;
        boolean hitFive = dw.streak >= 5 && !dw.streak5Paid;
        if (hitThree || hitFive) {
            if (hitThree) dw.streak3Paid = true;
            if (hitFive) dw.streak5Paid = true;
            for (UUID id : roster) {
                WeekKeys wk = keysOf(id);
                if (wk.event >= eventCap) continue;
                wk.event++;
                crates.giveKey(id, "event", 1, true);
                Player p = Bukkit.getPlayer(id);
                if (p != null) msg(p, "&6+1 Event key &7— tag streak " + dw.streak + ".");
            }
            broadcastClan(winner, "&6Streak " + dw.streak + " &7— Event keys paid.");
        }
    }

    private void broadcastClan(Clan clan, String body) {
        if (clan == null) return;
        for (Player p : clan.getOnlineMembers()) {
            msg(p, body);
        }
    }

    // ── Kit snapshot + caps ─────────────────────────────────────────────────

    private void snapshotKit(Player p) {
        if (live == null) return;
        ItemStack[] contents = cloneItems(p.getInventory().getContents());
        ItemStack[] armor = cloneItems(p.getInventory().getArmorContents());
        List<String> trims = new ArrayList<String>();
        applyCaps(contents, trims);
        applyCaps(armor, trims);
        live.snapContents.put(p.getUniqueId(), contents);
        live.snapArmor.put(p.getUniqueId(), armor);
        if (!trims.isEmpty()) {
            msg(p, "&7Pad rules trimmed: &f" + joinStrings(trims));
        }
    }

    private void applySnapshot(Player p) {
        applySnapshotTo(live, p);
    }

    private void applySnapshotTo(SeriesMatch match, Player p) {
        if (match == null || p == null) return;
        ItemStack[] contents = match.snapContents.get(p.getUniqueId());
        ItemStack[] armor = match.snapArmor.get(p.getUniqueId());
        if (contents == null && armor == null) return;
        if (contents != null) p.getInventory().setContents(cloneItems(contents));
        if (armor != null) p.getInventory().setArmorContents(cloneItems(armor));
        p.updateInventory();
    }

    /**
     * Series pad stack caps — webs ~8, Web Field 2, switch snowballs 4.
     * God apples, event flares and P5+ trophy pieces stay in the bank.
     */
    private void applyCaps(ItemStack[] items, List<String> trims) {
        if (items == null) return;
        int webCap = plugin.getConfig().getInt("series.caps.web", 8);
        int rareCap = plugin.getConfig().getInt("series.caps.web-field", 2);
        int switchCap = plugin.getConfig().getInt("series.caps.switch-snowball", 4);
        int webSeen = 0;
        int rareSeen = 0;
        int switchSeen = 0;
        ItemManager itemManager = plugin.getItemManager();
        for (int i = 0; i < items.length; i++) {
            ItemStack it = items[i];
            if (it == null || it.getType() == Material.AIR) continue;

            // God apples stay in the bank.
            if (it.getType() == Material.GOLDEN_APPLE && it.getDurability() == 1) {
                items[i] = null;
                addTrim(trims, "god apples");
                continue;
            }
            // Event flares are for the open world.
            if (itemManager != null && (itemManager.isKothFlare(it) || itemManager.isHardpointFlare(it))) {
                items[i] = null;
                addTrim(trims, "flares");
                continue;
            }
            // Leftover P5 trophies do not touch the pads.
            if (isArmor(it.getType())
                    && it.getEnchantmentLevel(Enchantment.PROTECTION_ENVIRONMENTAL) >= 5) {
                items[i] = null;
                addTrim(trims, "P5 pieces");
                continue;
            }
            if (it.getType() == Material.WEB) {
                boolean rare = isWebField(it);
                if (rare) {
                    int room = rareCap - rareSeen;
                    if (room <= 0) {
                        items[i] = null;
                        addTrim(trims, "Web Field");
                        continue;
                    }
                    if (it.getAmount() > room) {
                        it.setAmount(room);
                        addTrim(trims, "Web Field");
                    }
                    rareSeen += it.getAmount();
                } else {
                    int room = webCap - webSeen;
                    if (room <= 0) {
                        items[i] = null;
                        addTrim(trims, "webs");
                        continue;
                    }
                    if (it.getAmount() > room) {
                        it.setAmount(room);
                        addTrim(trims, "webs");
                    }
                    webSeen += it.getAmount();
                }
                continue;
            }
            if (itemManager != null && itemManager.isSwitchSnowball(it)) {
                int room = switchCap - switchSeen;
                if (room <= 0) {
                    items[i] = null;
                    addTrim(trims, "switch snowballs");
                    continue;
                }
                if (it.getAmount() > room) {
                    it.setAmount(room);
                    addTrim(trims, "switch snowballs");
                }
                switchSeen += it.getAmount();
            }
        }
    }

    private void addTrim(List<String> trims, String label) {
        if (!trims.contains(label)) trims.add(label);
    }

    private boolean isWebField(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return false;
        ItemMeta meta = it.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return false;
        String name = org.bukkit.ChatColor.stripColor(meta.getDisplayName());
        return name != null && name.toLowerCase(Locale.ROOT).contains("web field");
    }

    private boolean isArmor(Material type) {
        if (type == null) return false;
        String n = type.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE")
                || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    private String joinStrings(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append("&7, &f");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    // ── Standings ───────────────────────────────────────────────────────────

    public List<Standing> getStandings() {
        ensureWeekCurrent();
        return computeStandings();
    }

    private List<Standing> computeStandings() {
        List<Standing> out = new ArrayList<Standing>();
        for (Map.Entry<String, WeekClanData> e : weekData.entrySet()) {
            Clan clan = plugin.getClanManager().getClanById(e.getKey());
            if (clan == null) continue;
            WeekClanData d = e.getValue();
            if (d.counted <= 0) continue;
            out.add(new Standing(clan.getId(), clan.getName(), d.wins, d.counted,
                    d.roundsFor, d.roundsAgainst));
        }
        Collections.sort(out, new java.util.Comparator<Standing>() {
            @Override
            public int compare(Standing x, Standing y) {
                int cmp = Integer.compare(y.wins, x.wins);
                if (cmp != 0) return cmp;
                cmp = Integer.compare(y.roundDiff(), x.roundDiff());
                if (cmp != 0) return cmp;
                WeekClanData dx = weekData.get(x.clanId);
                WeekClanData dy = weekData.get(y.clanId);
                if (dx != null && dx.beaten.contains(y.clanId)) return -1;
                if (dy != null && dy.beaten.contains(x.clanId)) return 1;
                return x.name.compareToIgnoreCase(y.name);
            }
        });
        return out;
    }

    public int getStandingPlace(Clan clan) {
        if (clan == null) return -1;
        List<Standing> standings = getStandings();
        for (int i = 0; i < standings.size(); i++) {
            if (standings.get(i).clanId.equals(clan.getId())) return i + 1;
        }
        return -1;
    }

    public String getWeekRecord(Clan clan) {
        if (clan == null) return "0W-0L";
        WeekClanData d = weekData.get(clan.getId());
        if (d == null) return "0W-0L";
        return d.wins + "W-" + (d.counted - d.wins) + "L";
    }

    public int getCountedPlayed(Clan clan) {
        if (clan == null) return 0;
        WeekClanData d = weekData.get(clan.getId());
        return d == null ? 0 : d.counted;
    }

    public int getMinCountedForSunday() {
        return Math.max(1, plugin.getConfig().getInt("series.min-counted-for-sunday", 3));
    }

    /** Tags with enough counted series, in board order. */
    public List<Standing> sundayQualifiers() {
        List<Standing> out = new ArrayList<Standing>();
        int min = getMinCountedForSunday();
        for (Standing s : getStandings()) {
            if (s.counted >= min) out.add(s);
        }
        return out;
    }

    public List<String> getLastWeekLines() {
        return lastWeekLines;
    }

    public List<String> getLastSundayPodium() {
        return lastSundayPodium;
    }

    public boolean wasLastSundayMoney() {
        return lastSundayMoney;
    }

    public void sendTop(CommandSender sender) {
        List<Standing> standings = getStandings();
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------"));
        sender.sendMessage(ChatUtil.color("  &6&lSERIES &7— this week"));
        sender.sendMessage(ChatUtil.color("  &7" + formatSundayLabel()));
        sender.sendMessage("");
        if (standings.isEmpty()) {
            sender.sendMessage(ChatUtil.color("  &7No counted series yet."));
        } else {
            int shown = Math.min(8, standings.size());
            for (int i = 0; i < shown; i++) {
                Standing s = standings.get(i);
                sender.sendMessage(ChatUtil.color("  &e#" + (i + 1) + " &f" + s.name
                        + " &8[&7" + s.wins + "W-" + (s.counted - s.wins) + "L &8· &7RD "
                        + (s.roundDiff() >= 0 ? "+" : "") + s.roundDiff() + "&8]"));
            }
        }
        sender.sendMessage("");
        sender.sendMessage(ChatUtil.color("  &7Min &f" + getMinCountedForSunday()
                + " &7counted to make Sunday. Top 8 fight."));
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------"));
    }

    // ── Panel ───────────────────────────────────────────────────────────────

    public void openPanel(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        p.sendMessage(ChatUtil.color("&8&m----------------------------------"));
        p.sendMessage(ChatUtil.color("  &6&lSERIES &7— the ladder that pays"));
        p.sendMessage(ChatUtil.color("  &74v4 &8· &7own kit, specials on &8· &7first to " + getRoundsToWin()));
        p.sendMessage(ChatUtil.color("  &7" + formatSundayLabel()));
        p.sendMessage("");
        if (clan != null) {
            WeekClanData d = weekData.get(clan.getId());
            int played = d == null ? 0 : d.counted;
            int max = plugin.getConfig().getInt("series.max-counted-per-week", 5);
            int place = getStandingPlace(clan);
            p.sendMessage(ChatUtil.color("  &7" + clan.getName() + " &8» &f" + getWeekRecord(clan)
                    + " &8· &7" + played + "/" + max + " counted"
                    + (place > 0 ? " &8· &7#" + place : "")));
            if (played < getMinCountedForSunday()) {
                p.sendMessage(ChatUtil.color("  &7Need &f" + (getMinCountedForSunday() - played)
                        + " &7more counted to make Sunday."));
            }
            p.sendMessage("");
        }
        TextComponent row = new TextComponent(ChatUtil.color("  "));
        row.addExtra(button("&a&l[QUEUE]", "/series queue", "&aQueue your slate"));
        row.addExtra(new TextComponent(" "));
        row.addExtra(button("&e&l[SLATE]", "/series slate", "&eView your 4"));
        row.addExtra(new TextComponent(" "));
        row.addExtra(button("&b&l[BOARD]", "/series top", "&bWeek standings"));
        if (live != null) {
            row.addExtra(new TextComponent(" "));
            row.addExtra(button("&d&l[SPEC]", "/series spec", "&dWatch the live series"));
        }
        p.spigot().sendMessage(row);
        p.sendMessage(ChatUtil.color("&8&m----------------------------------"));
    }

    private TextComponent button(String label, String command, String hover) {
        TextComponent btn = new TextComponent(ChatUtil.color(label));
        btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color(hover)).create()));
        return btn;
    }

    // ── Spectate / forfeit ──────────────────────────────────────────────────

    public void spec(Player p) {
        if (live == null) {
            msg(p, "&cNo live series.");
            return;
        }
        if (isInSeries(p)) {
            msg(p, "&cYou are fighting it.");
            return;
        }
        if (specSpawn == null) {
            msg(p, "&cSpectator pad is not set.");
            return;
        }
        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(p)) {
            msg(p, "&cYou are combat tagged.");
            return;
        }
        outsideSpecs.add(p.getUniqueId());
        if (plugin.getInventoryManager() != null) {
            plugin.getInventoryManager().saveInventory(p);
        }
        if (plugin.getCombatManager() != null) plugin.getCombatManager().allowNextTeleport(p);
        p.teleport(specSpawn);
        // Hidden from fighters, FFA kit stashed — same idea as duel spec.
        p.setGameMode(GameMode.SPECTATOR);
        hideSpecFromFighters(p);
        msg(p, "&7Watching. &f/series spec &7or &f/leave &7to exit.");
    }

    public void unspec(Player p) {
        if (!outsideSpecs.remove(p.getUniqueId())) return;
        showSpecToFighters(p);
        p.setGameMode(GameMode.SURVIVAL);
        if (plugin.getInventoryManager() != null && plugin.getInventoryManager().hasSavedInventory(p)) {
            plugin.getInventoryManager().restoreInventory(p);
        }
        if (plugin.getSpawnManager() != null) {
            if (plugin.getCombatManager() != null) plugin.getCombatManager().allowNextTeleport(p);
            plugin.getSpawnManager().teleportToSpawn(p);
        }
        msg(p, "&7Back to spawn.");
    }

    @SuppressWarnings("deprecation")
    private void hideSpecFromFighters(Player spec) {
        if (live == null || spec == null) return;
        for (UUID id : live.allFighters()) {
            Player fighter = Bukkit.getPlayer(id);
            if (fighter != null && fighter.isOnline()) fighter.hidePlayer(spec);
        }
    }

    @SuppressWarnings("deprecation")
    private void showSpecToFighters(Player spec) {
        if (spec == null) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.showPlayer(spec);
        }
    }

    @SuppressWarnings("deprecation")
    private void hideAllSpecsFrom(Player fighter) {
        if (fighter == null) return;
        for (UUID id : outsideSpecs) {
            Player spec = Bukkit.getPlayer(id);
            if (spec != null && spec.isOnline()) fighter.hidePlayer(spec);
        }
    }

    public boolean isOutsideSpec(UUID uuid) {
        return outsideSpecs.contains(uuid);
    }

    /** Captain concedes the live series. Board win for the other side, no keys. */
    public void forfeitOwn(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null || live == null) {
            msg(p, "&cNo live series.");
            return;
        }
        if (!clan.isCaptain(p.getUniqueId())) {
            msg(p, "&cLeader or captains forfeit.");
            return;
        }
        if (live.clanA.equals(clan.getId())) {
            endMatch(live.clanB, "Forfeit", false, false);
        } else if (live.clanB.equals(clan.getId())) {
            endMatch(live.clanA, "Forfeit", false, false);
        } else {
            msg(p, "&cYour team is not in this series.");
        }
    }

    // ── Sunday ──────────────────────────────────────────────────────────────

    public void seedSunday(CommandSender staff) {
        ensureWeekCurrent();
        List<Standing> qualified = sundayQualifiers();
        if (qualified.size() < 4) {
            msg(staff, "&cOnly " + qualified.size() + " tags qualified (need 4). Skip the week or lower the bar.");
            return;
        }
        int field = qualified.size() >= 8 ? 8 : 4;
        sundayField.clear();
        sundayLosses.clear();
        sundayChampionId = null;
        for (int i = 0; i < field; i++) {
            sundayField.add(qualified.get(i).clanId);
            sundayLosses.put(qualified.get(i).clanId, Integer.valueOf(0));
        }
        sundaySeeded = true;
        manualFreeze = true;
        saveData();
        boolean money = isMoneyWeek();
        Bukkit.broadcastMessage(prefix() + ChatUtil.color(money
                ? "&6&lMONEY SUNDAY &7— top " + field + " locked in. &f$300 / $100 / $50"
                : "&e&lSUNDAY FINAL &7— top " + field + " locked in. Title night."));
        for (int i = 0; i < field; i++) {
            Clan c = plugin.getClanManager().getClanById(sundayField.get(i));
            if (c != null) {
                Bukkit.broadcastMessage(prefix() + ChatUtil.color("&7Seed &f#" + (i + 1) + " &8» &a" + c.getName()));
            }
        }
        List<Standing> standby = qualified.size() > field
                ? qualified.subList(field, Math.min(qualified.size(), field + 2))
                : Collections.<Standing>emptyList();
        for (Standing s : standby) {
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&7Standby &8» &f" + s.name));
        }
        if (money) {
            for (String clanId : sundayField) {
                Clan c = plugin.getClanManager().getClanById(clanId);
                if (c != null && slateHasStaff(new HashSet<UUID>(c.getSeriesSlate()))) {
                    msg(staff, "&c" + c.getName() + " &7has staff on the slate — no cash for that seat.");
                }
            }
        }
    }

    public void startSundayMatch(CommandSender staff, String tagA, String tagB, boolean isFinal) {
        if (!sundaySeeded) {
            msg(staff, "&cSeed the bracket first. &7/series seed");
            return;
        }
        Clan a = findClan(tagA);
        Clan b = findClan(tagB);
        if (a == null || b == null) {
            msg(staff, "&cTeam not found.");
            return;
        }
        if (!sundayField.contains(a.getId()) || !sundayField.contains(b.getId())) {
            msg(staff, "&cBoth teams must be in the Sunday field.");
            return;
        }
        if (isEliminated(a.getId()) || isEliminated(b.getId())) {
            msg(staff, "&cOne of those teams is already out.");
            return;
        }
        if (live != null) {
            msg(staff, "&cA series is already live.");
            return;
        }
        Set<UUID> slateA = sundaySlate(a, staff);
        Set<UUID> slateB = sundaySlate(b, staff);
        if (slateA == null || slateB == null) return;
        if (!startMatch(a, slateA, b, slateB, true, isFinal || remainingSundayTeams() == 2)) {
            msg(staff, "&cSeries could not start.");
        }
    }

    private Set<UUID> sundaySlate(Clan clan, CommandSender staff) {
        List<UUID> slate = clan.getSeriesSlate();
        if (slate.size() != getSlateSize()) {
            msg(staff, "&c" + clan.getName() + " &7has no full slate.");
            return null;
        }
        for (UUID id : slate) {
            Player online = Bukkit.getPlayer(id);
            if (online == null || !online.isOnline()) {
                msg(staff, "&c" + clan.getName() + " &7slate member &f" + nameOf(id) + " &7is offline.");
                return null;
            }
        }
        Set<UUID> set = new LinkedHashSet<UUID>(slate);
        String block = slateReason(clan, set);
        if (block != null) {
            msg(staff, block);
            return null;
        }
        return set;
    }

    private int maxSundayLosses() {
        return isMoneyWeek() ? 2 : 1; // double-elim on Money Sunday, single-elim off-week
    }

    private boolean isEliminated(String clanId) {
        Integer losses = sundayLosses.get(clanId);
        return losses != null && losses.intValue() >= maxSundayLosses();
    }

    private int remainingSundayTeams() {
        int n = 0;
        for (String id : sundayField) {
            if (!isEliminated(id)) n++;
        }
        return n;
    }

    private void recordSundayResult(Clan winner, Clan loser) {
        Integer prev = sundayLosses.get(loser.getId());
        int losses = (prev == null ? 0 : prev.intValue()) + 1;
        sundayLosses.put(loser.getId(), Integer.valueOf(losses));
        if (losses >= maxSundayLosses()) {
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&c" + loser.getName() + " &7is out."));
        } else {
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&7" + loser.getName()
                    + " &7drops to the lower bracket."));
        }
        saveData();
        if (remainingSundayTeams() == 1) {
            crownChampion(winner);
        }
    }

    private void crownChampion(Clan champion) {
        sundayChampionId = champion.getId();
        boolean money = isMoneyWeek();
        lastSundayPodium = new ArrayList<String>();
        lastSundayPodium.add(champion.getName());
        // Runner-up = eliminated last; approximate by loss order isn't tracked,
        // so staff podium copy uses the bracket. Champion is what the boards show.
        lastSundayMoney = money;
        lastSundayAt = System.currentTimeMillis();
        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&6&l" + champion.getName().toUpperCase(Locale.ROOT)
                + " &e&lTAKE SUNDAY" + (money ? " &8· &f$300 on the line-up" : " &8· &fTitle night")));
        if (money) {
            notifyStaff("&6Money Sunday done. Pay the podium on /giftcard — $300 / $100 / $50. Staff slates get no cash.");
        } else {
            CrateManager crates = plugin.getCrateManager();
            if (crates != null) {
                for (UUID id : champion.getSeriesSlate()) {
                    crates.giveKey(id, "event", 1, true);
                }
                broadcastClan(champion, "&6Champion keys paid — 1 Event key each.");
            }
        }
        saveData();
        refreshBoards();
    }

    public void skipWeek(CommandSender staff) {
        sundaySeeded = false;
        sundayField.clear();
        sundayLosses.clear();
        manualFreeze = false;
        saveData();
        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&7Thin week — no Sunday final. Counted wins still paid keys."));
        msg(staff, "&aWeek marked as skipped.");
    }

    public void setPrizeOverride(CommandSender staff, String mode) {
        if (!"auto".equalsIgnoreCase(mode) && !"money".equalsIgnoreCase(mode) && !"off".equalsIgnoreCase(mode)) {
            msg(staff, "&cUse auto, money, or off.");
            return;
        }
        prizeOverride = mode.toLowerCase(Locale.ROOT);
        saveData();
        msg(staff, "&aPrize mode &f" + prizeOverride + " &8» &7" + formatSundayLabel());
    }

    public void staffForfeit(CommandSender staff, String tag) {
        Clan clan = findClan(tag);
        if (clan == null) {
            msg(staff, "&cTeam not found.");
            return;
        }
        if (live != null && (live.clanA.equals(clan.getId()) || live.clanB.equals(clan.getId()))) {
            String winner = live.clanA.equals(clan.getId()) ? live.clanB : live.clanA;
            endMatch(winner, "Staff forfeit", false, false);
            msg(staff, "&aLive series forfeited against " + clan.getName() + ".");
            return;
        }
        if (sundaySeeded && sundayField.contains(clan.getId())) {
            sundayLosses.put(clan.getId(), Integer.valueOf(maxSundayLosses()));
            saveData();
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&c" + clan.getName() + " &7no-show — out of Sunday."));
            if (remainingSundayTeams() == 1) {
                for (String id : sundayField) {
                    if (!isEliminated(id)) {
                        Clan champ = plugin.getClanManager().getClanById(id);
                        if (champ != null) crownChampion(champ);
                        break;
                    }
                }
            }
            return;
        }
        msg(staff, "&cThat team is not in a live series or the Sunday field.");
    }

    public void staffWin(CommandSender staff, String tag) {
        if (live == null) {
            msg(staff, "&cNo live series.");
            return;
        }
        Clan clan = findClan(tag);
        if (clan == null || (!live.clanA.equals(clan.getId()) && !live.clanB.equals(clan.getId()))) {
            msg(staff, "&cThat team is not in the live series.");
            return;
        }
        endMatch(clan.getId(), "Staff ruling", false, true);
        msg(staff, "&aSeries awarded to " + clan.getName() + ".");
    }

    public void cancelLive(CommandSender staff) {
        if (live == null) {
            msg(staff, "&cNo live series.");
            return;
        }
        endMatch(null, "Staff cancelled", true, false);
        msg(staff, "&aSeries cancelled — nothing recorded.");
    }

    public void pauseLive(CommandSender staff) {
        if (live == null) {
            msg(staff, "&cNo live series.");
            return;
        }
        if (live.paused) {
            msg(staff, "&cAlready paused.");
            return;
        }
        live.paused = true;
        live.pausedRemainingMs = Math.max(0L, live.roundEndsAt - System.currentTimeMillis());
        broadcastToMatch("&ePaused by staff.");
        msg(staff, "&aSeries paused. &7/series resume");
    }

    public void resumeLive(CommandSender staff) {
        if (live == null) {
            msg(staff, "&cNo live series.");
            return;
        }
        if (!live.paused) {
            msg(staff, "&cNot paused.");
            return;
        }
        live.paused = false;
        if (!live.betweenRounds) {
            live.roundEndsAt = System.currentTimeMillis() + live.pausedRemainingMs;
        }
        live.pausedRemainingMs = 0L;
        broadcastToMatch("&aResumed.");
        msg(staff, "&aSeries resumed.");
    }

    /** Force the next round — ends the live round by timer rules, or starts immediately if parked. */
    public void forceNextRound(CommandSender staff) {
        if (live == null) {
            msg(staff, "&cNo live series.");
            return;
        }
        if (live.paused) {
            msg(staff, "&cResume first. &7/series resume");
            return;
        }
        if (live.betweenRounds) {
            live.nextRoundAt = 0L;
            startRound();
            msg(staff, "&aNext round forced.");
            return;
        }
        finishRoundByTimer();
        msg(staff, "&aRound closed.");
    }

    /** Re-apply the match-start snapshot (pad bug / inventory desync). */
    public void restoreSnapshot(CommandSender staff, String playerName) {
        if (live == null) {
            msg(staff, "&cNo live series.");
            return;
        }
        if (playerName == null || playerName.isEmpty()) {
            for (UUID id : live.allFighters()) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) applySnapshot(p);
            }
            msg(staff, "&aSnapshots re-applied to the field.");
            return;
        }
        Player target = Bukkit.getPlayer(playerName);
        if (target == null || !target.isOnline() || !live.contains(target.getUniqueId())) {
            msg(staff, "&cThat fighter is not in the live series.");
            return;
        }
        applySnapshot(target);
        msg(staff, "&aRestored &f" + target.getName() + "&a's pad kit.");
        msg(target, "&aYour Series kit was restored.");
    }

    public void sendBracket(CommandSender staff) {
        ensureWeekCurrent();
        if (!sundaySeeded || sundayField.isEmpty()) {
            msg(staff, "&cNo Sunday bracket seeded. &7/series seed");
            return;
        }
        msg(staff, "&6&lSUNDAY BRACKET &8» &7" + formatSundayLabel()
                + " &8· &f" + (isMoneyWeek() ? "double-elim" : "single-elim"));
        int seed = 1;
        for (String id : sundayField) {
            Clan c = plugin.getClanManager().getClanById(id);
            Integer losses = sundayLosses.get(id);
            int L = losses == null ? 0 : losses.intValue();
            String state = isEliminated(id) ? "&cOUT" : (L > 0 ? "&e" + L + "L" : "&aIN");
            msg(staff, "&7#" + seed + " &f" + (c != null ? c.getName() : id) + " &8» " + state);
            seed++;
        }
        List<Standing> standby = sundayQualifiers();
        int shown = 0;
        for (Standing s : standby) {
            if (sundayField.contains(s.clanId)) continue;
            if (shown >= 2) break;
            msg(staff, "&7Standby &8» &f" + s.name);
            shown++;
        }
        if (sundayChampionId != null) {
            Clan champ = plugin.getClanManager().getClanById(sundayChampionId);
            msg(staff, "&6Champion &8» &f" + (champ != null ? champ.getName() : "?"));
        }
    }

    /** Pull the next standby (or a named tag) into the Sunday field after a no-show. */
    public void advanceStandby(CommandSender staff, String tag) {
        if (!sundaySeeded) {
            msg(staff, "&cSeed first. &7/series seed");
            return;
        }
        Clan incoming;
        if (tag != null && !tag.isEmpty()) {
            incoming = findClan(tag);
            if (incoming == null) {
                msg(staff, "&cTeam not found.");
                return;
            }
        } else {
            incoming = null;
            for (Standing s : sundayQualifiers()) {
                if (!sundayField.contains(s.clanId)) {
                    incoming = plugin.getClanManager().getClanById(s.clanId);
                    break;
                }
            }
            if (incoming == null) {
                msg(staff, "&cNo standby left.");
                return;
            }
        }
        if (sundayField.contains(incoming.getId())) {
            msg(staff, "&cAlready in the field.");
            return;
        }
        // Prefer replacing an eliminated seat; otherwise append if under 8.
        String replace = null;
        for (String id : sundayField) {
            if (isEliminated(id)) {
                replace = id;
                break;
            }
        }
        if (replace != null) {
            int idx = sundayField.indexOf(replace);
            sundayField.set(idx, incoming.getId());
            sundayLosses.remove(replace);
            sundayLosses.put(incoming.getId(), Integer.valueOf(0));
        } else if (sundayField.size() < 8) {
            sundayField.add(incoming.getId());
            sundayLosses.put(incoming.getId(), Integer.valueOf(0));
        } else {
            msg(staff, "&cField is full and nobody is out. Forfeit a no-show first.");
            return;
        }
        saveData();
        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&a" + incoming.getName()
                + " &7steps into Sunday from standby."));
        msg(staff, "&a" + incoming.getName() + " &7is in.");
    }

    public void openHostPanel(Player staff) {
        msg(staff, "&6&lSERIES HOST");
        msg(staff, "&7" + formatSundayLabel() + (sundaySeeded ? " &8· &aseeded" : " &8· &cnot seeded"));
        if (live != null) {
            Clan a = plugin.getClanManager().getClanById(live.clanA);
            Clan b = plugin.getClanManager().getClanById(live.clanB);
            msg(staff, "&7Live &8» &f" + (a != null ? a.getName() : "?")
                    + " &7" + live.scoreA + "-" + live.scoreB + " &f"
                    + (b != null ? b.getName() : "?")
                    + (live.paused ? " &ePAUSED" : ""));
        } else {
            msg(staff, "&7Live &8» &fnone");
        }
        TextComponent row = new TextComponent("");
        row.addExtra(button("&a&l[SEED]", "/series seed", "&aLock the Sunday field"));
        row.addExtra(new TextComponent(ChatUtil.color(" ")));
        row.addExtra(button("&e&l[BRACKET]", "/series bracket", "&eShow seeds + losses"));
        row.addExtra(new TextComponent(ChatUtil.color(" ")));
        row.addExtra(button("&b&l[STATUS]", "/series status", "&bWeek + pads"));
        row.addExtra(new TextComponent(ChatUtil.color(" ")));
        row.addExtra(button("&6&l[PRIZE]", "/series prize auto", "&6Reset prize to auto"));
        staff.spigot().sendMessage(row);
        TextComponent row2 = new TextComponent("");
        row2.addExtra(button("&a&l[RESUME]", "/series resume", "&aUnpause"));
        row2.addExtra(new TextComponent(ChatUtil.color(" ")));
        row2.addExtra(button("&e&l[PAUSE]", "/series pause", "&eFreeze the clock"));
        row2.addExtra(new TextComponent(ChatUtil.color(" ")));
        row2.addExtra(button("&d&l[NEXT]", "/series next", "&dForce next round"));
        row2.addExtra(new TextComponent(ChatUtil.color(" ")));
        row2.addExtra(button("&c&l[CANCEL]", "/series cancel", "&cVoid the live series"));
        staff.spigot().sendMessage(row2);
    }

    public void resetCooldown(CommandSender staff, String tag) {
        Clan clan = findClan(tag);
        if (clan == null) {
            msg(staff, "&cTeam not found.");
            return;
        }
        WeekClanData d = weekData.get(clan.getId());
        if (d != null) d.lastCountedAt = 0L;
        seriesLockUntil.remove(clan.getId());
        saveData();
        msg(staff, "&aCooldowns cleared for " + clan.getName() + ".");
    }

    public void setFreeze(CommandSender staff, boolean frozen) {
        manualFreeze = frozen;
        saveData();
        msg(staff, frozen ? "&aSlates frozen." : "&aSlates unfrozen.");
    }

    public void sendStatus(CommandSender staff) {
        msg(staff, "&7Week board &8» &f" + getStandings().size() + " &7tags on it");
        msg(staff, "&7" + formatSundayLabel());
        msg(staff, "&7Queue &8» &f" + queue.size() + " &7· Challenges &8» &f" + challenges.size());
        msg(staff, "&7Live &8» " + (live == null ? "&fnone"
                : "&f" + clanName(live.clanA) + " " + live.scoreA + "-" + live.scoreB + " " + clanName(live.clanB)
                + (live.sundayMatch ? " (Sunday)" : (live.counted ? " (counted)" : " (practice)"))));
        if (sundaySeeded) {
            StringBuilder sb = new StringBuilder();
            for (String id : sundayField) {
                if (sb.length() > 0) sb.append("&7, ");
                sb.append(isEliminated(id) ? "&c" : "&a").append(clanName(id));
                Integer l = sundayLosses.get(id);
                sb.append(" &8(").append(l == null ? 0 : l.intValue()).append("L)");
            }
            msg(staff, "&7Sunday field &8» " + sb);
        }
        msg(staff, isArenaReady() ? "&aPads ready." : "&cPads not set. /series setspawn a|b|spec");
    }

    private String clanName(String clanId) {
        Clan clan = plugin.getClanManager().getClanById(clanId);
        return clan == null ? "?" : clan.getName();
    }

    // ── Staff arena / NPC ───────────────────────────────────────────────────

    public void sendArenaInfo(CommandSender sender) {
        msg(sender, "&7Pad A: " + fmtLoc(spawnA));
        msg(sender, "&7Pad B: " + fmtLoc(spawnB));
        msg(sender, "&7Spec: " + fmtLoc(specSpawn));
        msg(sender, "&7Region: &f" + (arenaRegion == null || arenaRegion.isEmpty() ? "none" : arenaRegion));
        msg(sender, isArenaReady() ? "&aPads are ready." : "&cPads are not set.");
    }

    public void setSpawn(Player staff, String which) {
        Location loc = staff.getLocation();
        if ("a".equals(which) || "1".equals(which)) {
            spawnA = loc.clone();
        } else if ("b".equals(which) || "2".equals(which)) {
            spawnB = loc.clone();
        } else if ("spec".equals(which) || "spectator".equals(which)) {
            specSpawn = loc.clone();
        } else {
            msg(staff, "&cUse a, b, or spec.");
            return;
        }
        saveData();
        msg(staff, "&aSet Series pad &f" + which + "&a.");
    }

    public void setArenaRegion(Player staff, String regionId) {
        if (regionId == null || regionId.trim().isEmpty()) {
            String standing = regionAt(staff.getLocation());
            if (standing == null) {
                msg(staff, "&cStand in a WorldGuard region or name it.");
                return;
            }
            arenaRegion = standing;
        } else {
            arenaRegion = regionId.trim();
        }
        saveData();
        msg(staff, "&aSeries region &f" + arenaRegion + "&a.");
    }

    public void setNpc(Player staff) {
        NPCManager npcs = plugin.getNPCManager();
        if (npcs == null) {
            msg(staff, "&cNPC manager missing.");
            return;
        }
        npcs.createNPC("Series", staff.getLocation());
        CustomNPC npc = npcs.getNPC("Series");
        if (npc == null) {
            for (CustomNPC cand : npcs.getAllNPCs()) {
                if (cand.getDisplayName() != null && cand.getDisplayName().equalsIgnoreCase("Series")) {
                    npc = cand;
                    break;
                }
            }
        }
        if (npc != null && (npc.getCommands() == null || npc.getCommands().isEmpty())) {
            npc.addCommand("series");
            npcs.saveData();
        }
        msg(staff, "&aSeries NPC placed. Right-click opens the panel.");
    }

    // ── Tick ────────────────────────────────────────────────────────────────

    private void tick() {
        ensureWeekCurrent();
        long now = System.currentTimeMillis();
        int idleMs = plugin.getConfig().getInt("series.queue-idle-seconds", 180) * 1000;
        int readyMs = plugin.getConfig().getInt("series.ready-seconds", 60) * 1000;
        for (QueueEntry entry : new ArrayList<QueueEntry>(queue.values())) {
            if (now - entry.queuedAt > readyMs && !entry.isFullyReady()) {
                queue.remove(entry.clanId);
                Clan clan = plugin.getClanManager().getClanById(entry.clanId);
                if (clan != null) {
                    for (Player p : clan.getOnlineMembers()) {
                        msg(p, "&cQueue cancelled — the slate did not ready in time.");
                    }
                }
                continue;
            }
            if (now - entry.queuedAt > idleMs) {
                queue.remove(entry.clanId);
                Clan clan = plugin.getClanManager().getClanById(entry.clanId);
                if (clan != null) {
                    for (Player p : clan.getOnlineMembers()) {
                        msg(p, "&cQueue timed out.");
                    }
                }
            }
        }
        for (Map.Entry<String, Challenge> e : new ArrayList<Map.Entry<String, Challenge>>(challenges.entrySet())) {
            if (e.getValue().expiresAt < now) challenges.remove(e.getKey());
        }
        if (live == null) return;
        if (live.paused) return;
        if (live.betweenRounds) {
            if (now >= live.nextRoundAt) {
                startRound();
            }
            return;
        }
        if (now >= live.roundEndsAt) {
            finishRoundByTimer();
            return;
        }
        checkRoundWipe();
        if (live == null) return;
        if (arenaRegion != null && !arenaRegion.isEmpty()) {
            for (UUID id : new ArrayList<UUID>(live.alive())) {
                Player p = Bukkit.getPlayer(id);
                if (p == null || !p.isOnline()) continue;
                if (!inArena(p.getLocation())) {
                    Location pad = live.rosterA.contains(id) ? spawnA : spawnB;
                    if (pad != null) p.teleport(pad);
                }
            }
            // Specs are in spectator gamemode — keep the noclip on the pad, not scouting the warzone.
            for (UUID id : new ArrayList<UUID>(outsideSpecs)) {
                Player p = Bukkit.getPlayer(id);
                if (p == null || !p.isOnline()) continue;
                if (!inArena(p.getLocation()) && specSpawn != null) {
                    p.teleport(specSpawn);
                }
            }
            if (specSpawn != null && specSpawn.getWorld() != null) {
                for (Player p : specSpawn.getWorld().getPlayers()) {
                    if (isInSeries(p) || outsideSpecs.contains(p.getUniqueId())) continue;
                    if (p.hasPermission("apex.series.admin")) continue;
                    if (inArena(p.getLocation()) && plugin.getSpawnManager() != null) {
                        plugin.getSpawnManager().teleportToSpawn(p);
                        msg(p, "&cStay off the Series pads. &7/series spec &7to watch.");
                    }
                }
            }
        }
    }

    private void finishRoundByTimer() {
        if (live == null) return;
        int aliveA = countAlive(live.rosterA);
        int aliveB = countAlive(live.rosterB);
        if (aliveA > aliveB) {
            endRound(live.clanA);
        } else if (aliveB > aliveA) {
            endRound(live.clanB);
        } else {
            double hpA = remainingHp(live.rosterA);
            double hpB = remainingHp(live.rosterB);
            if (hpA > hpB) endRound(live.clanA);
            else if (hpB > hpA) endRound(live.clanB);
            else endRound(null);
        }
    }

    private void checkRoundWipe() {
        if (live == null || live.betweenRounds) return;
        int aliveA = countAlive(live.rosterA);
        int aliveB = countAlive(live.rosterB);
        if (aliveA <= 0 && aliveB <= 0) {
            endRound(null);
        } else if (aliveA <= 0) {
            endRound(live.clanB);
        } else if (aliveB <= 0) {
            endRound(live.clanA);
        }
    }

    private int countAlive(Set<UUID> roster) {
        if (live == null) return 0;
        int n = 0;
        long now = System.currentTimeMillis();
        for (UUID id : roster) {
            if (live.eliminated.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                n++;
                continue;
            }
            Long until = live.disconnected.get(id);
            if (until != null && until.longValue() > now) n++;
        }
        return n;
    }

    private double remainingHp(Set<UUID> roster) {
        double hp = 0;
        for (UUID id : roster) {
            if (live.eliminated.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) hp += p.getHealth();
        }
        return hp;
    }

    private void eliminate(Player p) {
        if (live == null) return;
        live.eliminated.add(p.getUniqueId());
        keepKitUntilRespawn.add(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (live == null || !live.contains(p.getUniqueId())) return;
                applySnapshot(p);
                p.setGameMode(GameMode.SPECTATOR);
                if (specSpawn != null) p.teleport(specSpawn);
            }
        }, 1L);
        checkRoundWipe();
    }

    /**
     * A whole side walked. 0-0 / 1-0 voids the series; leading 2-0+ when they
     * quit awards the board win but no keys.
     */
    private void handleAbandon(String abandonedClanId) {
        if (live == null) return;
        boolean aLeft = abandonedClanId.equals(live.clanA);
        int leaderScore = aLeft ? live.scoreB : live.scoreA;
        String other = aLeft ? live.clanB : live.clanA;
        if (leaderScore >= 2) {
            endMatch(other, "Opponents left", false, false);
        } else {
            endMatch(null, "Disconnect — series void", true, false);
        }
    }

    // ── Events ──────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (live == null) return;
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = resolveAttacker(e);
        boolean victimIn = isInSeries(victim);
        boolean attackerIn = attacker != null && isInSeries(attacker);
        if (!victimIn && !attackerIn) return;
        if (!victimIn || !attackerIn) {
            e.setCancelled(true);
            return;
        }
        if (live.paused
                || live.betweenRounds
                || live.eliminated.contains(victim.getUniqueId())
                || live.eliminated.contains(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        boolean sameA = live.rosterA.contains(attacker.getUniqueId()) && live.rosterA.contains(victim.getUniqueId());
        boolean sameB = live.rosterB.contains(attacker.getUniqueId()) && live.rosterB.contains(victim.getUniqueId());
        if (sameA || sameB) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLethal(EntityDamageEvent e) {
        if (live == null) return;
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        if (!isInSeries(p) || live.eliminated.contains(p.getUniqueId())) return;
        if (p.getHealth() - e.getFinalDamage() > 0.0D) return;
        // Snapshot already exists; nothing extra needed. Kept for parity/debug.
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!isInSeries(p) || live == null || live.eliminated.contains(p.getUniqueId())) return;
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setDeathMessage(null);
        keepKitUntilRespawn.add(p.getUniqueId());
        eliminate(p);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        boolean inMatch = live != null && live.contains(p.getUniqueId());
        boolean holdKit = keepKitUntilRespawn.contains(p.getUniqueId());
        if (!inMatch && !holdKit) return;
        if (inMatch && specSpawn != null) e.setRespawnLocation(specSpawn);
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (live != null && live.contains(p.getUniqueId())) {
                    applySnapshot(p);
                    if (live.eliminated.contains(p.getUniqueId())) {
                        p.setGameMode(GameMode.SPECTATOR);
                        if (specSpawn != null) p.teleport(specSpawn);
                    }
                    return;
                }
                applyPendingRestore(p);
            }
        }, 1L);
    }

    private void applyPendingRestore(Player p) {
        ItemStack[][] snap = pendingRestore.remove(p.getUniqueId());
        if (snap == null) return;
        if (snap[0] != null) p.getInventory().setContents(cloneItems(snap[0]));
        if (snap[1] != null) p.getInventory().setArmorContents(cloneItems(snap[1]));
        p.updateInventory();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (live == null || !live.contains(p.getUniqueId())) {
            if (pendingRestore.containsKey(p.getUniqueId())) {
                Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                    @Override
                    public void run() {
                        if (p.isOnline()) applyPendingRestore(p);
                    }
                }, 2L);
            }
            return;
        }
        live.disconnected.remove(p.getUniqueId());
        final UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (live == null || !live.contains(id)) return;
                Player back = Bukkit.getPlayer(id);
                if (back == null || !back.isOnline()) return;
                applySnapshot(back);
                if (live.eliminated.contains(id)) {
                    back.setGameMode(GameMode.SPECTATOR);
                    if (specSpawn != null) back.teleport(specSpawn);
                    return;
                }
                Location pad = live.rosterA.contains(id) ? spawnA : spawnB;
                if (pad != null) back.teleport(pad);
                back.setGameMode(GameMode.SURVIVAL);
            }
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (outsideSpecs.remove(p.getUniqueId())) {
            // Don't let a spec relog into spectator gamemode at the pad.
            showSpecToFighters(p);
            p.setGameMode(GameMode.SURVIVAL);
            if (plugin.getInventoryManager() != null && plugin.getInventoryManager().hasSavedInventory(p)) {
                plugin.getInventoryManager().restoreInventory(p);
            }
            if (plugin.getSpawnManager() != null) {
                plugin.getSpawnManager().teleportToSpawn(p);
            }
        }
        if (live != null && live.contains(p.getUniqueId()) && !live.eliminated.contains(p.getUniqueId())) {
            final UUID id = p.getUniqueId();
            int graceSecs = plugin.getConfig().getInt("series.reconnect-seconds", 30);
            live.disconnected.put(id, System.currentTimeMillis() + graceSecs * 1000L);
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override
                public void run() {
                    if (live == null) return;
                    Long until = live.disconnected.get(id);
                    if (until == null) return;
                    Player back = Bukkit.getPlayer(id);
                    if (back != null && back.isOnline()) return;
                    live.eliminated.add(id);
                    live.disconnected.remove(id);
                    String side = live.rosterA.contains(id) ? live.clanA : live.clanB;
                    if (allGone(live.rosterA.contains(id) ? live.rosterA : live.rosterB)) {
                        handleAbandon(side);
                        return;
                    }
                    checkRoundWipe();
                }
            }, graceSecs * 20L);
        }
    }

    private boolean allGone(Set<UUID> roster) {
        for (UUID id : roster) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) return false;
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (live == null || arenaRegion == null || arenaRegion.isEmpty()) return;
        if (e.getTo() == null) return;
        if (e.getFrom().getBlockX() == e.getTo().getBlockX()
                && e.getFrom().getBlockY() == e.getTo().getBlockY()
                && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        Player p = e.getPlayer();
        if (!isInSeries(p) || live.eliminated.contains(p.getUniqueId())) return;
        if (!inArena(e.getTo())) {
            e.setTo(live.rosterA.contains(p.getUniqueId()) ? spawnA : spawnB);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (live == null) return;
        Player p = e.getPlayer();
        if (!isInSeries(p)) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.UNKNOWN) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        if (live.eliminated.contains(p.getUniqueId())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!isInSeries(p) || live == null) return;
        String msg = e.getMessage().toLowerCase();
        if (msg.startsWith("/spawn") || msg.startsWith("/home") || msg.startsWith("/warp")
                || msg.startsWith("/kit") || msg.startsWith("/tp ") || msg.startsWith("/tpa")
                || msg.startsWith("/event") || msg.startsWith("/duel")) {
            e.setCancelled(true);
            msg(p, "&cFinish the series.");
        }
    }

    // ── Boards ──────────────────────────────────────────────────────────────

    private void refreshBoards() {
        if (plugin.getClanTopNPCManager() != null) {
            plugin.getClanTopNPCManager().scheduleRefresh();
        }
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private WeekClanData weekOf(String clanId) {
        WeekClanData d = weekData.get(clanId);
        if (d == null) {
            d = new WeekClanData();
            weekData.put(clanId, d);
        }
        return d;
    }

    private WeekKeys keysOf(UUID uuid) {
        WeekKeys k = weekKeys.get(uuid);
        if (k == null) {
            k = new WeekKeys();
            weekKeys.put(uuid, k);
        }
        return k;
    }

    private Clan findClan(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        Clan byName = plugin.getClanManager().getClanByName(raw);
        if (byName != null) return byName;
        for (Clan clan : plugin.getClanManager().getAllClans()) {
            if (clan.getTag() != null && clan.getTag().equalsIgnoreCase(raw)) return clan;
            if (clan.getName() != null && clan.getName().equalsIgnoreCase(raw)) return clan;
        }
        return null;
    }

    private List<Player> resolveOnline(Set<UUID> ids) {
        List<Player> out = new ArrayList<Player>();
        for (UUID id : ids) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    private boolean ipsOverlap(Set<UUID> a, Set<UUID> b) {
        Set<String> ips = new HashSet<String>();
        for (UUID id : a) {
            String ip = ipOf(Bukkit.getPlayer(id));
            if (ip != null && !AltManager.isIgnoredIp(ip)) ips.add(ip);
        }
        for (UUID id : b) {
            String ip = ipOf(Bukkit.getPlayer(id));
            if (ip != null && !AltManager.isIgnoredIp(ip) && ips.contains(ip)) return true;
        }
        return false;
    }

    private String ipOf(Player p) {
        if (p == null || p.getAddress() == null || p.getAddress().getAddress() == null) return null;
        return p.getAddress().getAddress().getHostAddress();
    }

    private boolean inArena(Location loc) {
        if (arenaRegion == null || arenaRegion.isEmpty() || loc == null || loc.getWorld() == null) return true;
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) return true;
        try {
            RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
            if (rm == null) return true;
            ApplicableRegionSet set = rm.getApplicableRegions(loc);
            for (ProtectedRegion region : set) {
                if (region.getId().equalsIgnoreCase(arenaRegion)) return true;
            }
        } catch (Throwable ignored) {
            return true;
        }
        return false;
    }

    private String regionAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) return null;
        try {
            RegionManager rm = WGBukkit.getRegionManager(loc.getWorld());
            if (rm == null) return null;
            ApplicableRegionSet set = rm.getApplicableRegions(loc);
            for (ProtectedRegion region : set) {
                if (!"spawn".equalsIgnoreCase(region.getId()) && !"__global__".equalsIgnoreCase(region.getId())) {
                    return region.getId();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void dropQueue(String clanId, String reason) {
        queue.remove(clanId);
        Clan clan = plugin.getClanManager().getClanById(clanId);
        if (clan == null) return;
        for (Player p : clan.getOnlineMembers()) {
            msg(p, reason);
        }
    }

    private void notifyStaff(String body) {
        String line = prefix() + ChatUtil.color(body);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("apex.staff")) online.sendMessage(line);
        }
        Bukkit.getConsoleSender().sendMessage(line);
    }

    private String nameOf(UUID uuid) {
        if (uuid == null) return "Unknown";
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        if (plugin.getClanManager() != null) {
            Clan clan = plugin.getClanManager().getClanByPlayer(uuid);
            if (clan != null) {
                String cached = clan.getCachedMemberName(uuid);
                if (cached != null && !cached.isEmpty()) return cached;
            }
        }
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : uuid.toString().substring(0, 8);
    }

    private String fmtLoc(Location loc) {
        if (loc == null || loc.getWorld() == null) return "&cunset";
        return "&f" + loc.getWorld().getName() + " " + loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ();
    }

    private ItemStack[] cloneItems(ItemStack[] src) {
        if (src == null) return new ItemStack[0];
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            out[i] = src[i] == null ? null : src[i].clone();
        }
        return out;
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player) return (Player) e.getDamager();
        if (e.getDamager() instanceof Projectile) {
            ProjectileSource src = ((Projectile) e.getDamager()).getShooter();
            if (src instanceof Player) return (Player) src;
        }
        return null;
    }

    /** Disband/reform dodging voids the tag's week. */
    public void onClanDisbanded(Clan clan) {
        if (clan == null) return;
        weekData.remove(clan.getId());
        queue.remove(clan.getId());
        challenges.remove(clan.getId());
        if (sundayField.remove(clan.getId())) {
            sundayLosses.remove(clan.getId());
        }
        saveData();
    }

    /** Cheat jail — void the banned player's tag wins this week. */
    public void onPlayerBanned(UUID uuid) {
        if (uuid == null) return;
        Clan clan = plugin.getClanManager() != null ? plugin.getClanManager().getClanByPlayer(uuid) : null;
        if (clan == null) return;
        WeekClanData d = weekData.get(clan.getId());
        if (d == null || d.wins <= 0) return;
        d.wins = 0;
        d.streak = 0;
        saveData();
        refreshBoards();
        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&c" + clan.getName()
                + " &7board wins voided — a slate account was banned."));
    }

    // ── Persistence ─────────────────────────────────────────────────────────

    private void loadData() {
        file = new File(plugin.getDataFolder(), "series.yml");
        if (!file.exists()) {
            try {
                file.createNewFile();
            } catch (IOException ignored) {
            }
        }
        data = YamlConfiguration.loadConfiguration(file);
        spawnA = readLoc("arena.a");
        spawnB = readLoc("arena.b");
        specSpawn = readLoc("arena.spec");
        arenaRegion = data.getString("arena.region", "");
        if (arenaRegion == null) arenaRegion = "";

        weekStart = data.getLong("week.start", 0L);
        if (data.isConfigurationSection("week.clans")) {
            for (String key : data.getConfigurationSection("week.clans").getKeys(false)) {
                String base = "week.clans." + key + ".";
                WeekClanData d = new WeekClanData();
                d.counted = data.getInt(base + "counted", 0);
                d.wins = data.getInt(base + "wins", 0);
                d.roundsFor = data.getInt(base + "rf", 0);
                d.roundsAgainst = data.getInt(base + "ra", 0);
                d.lastCountedAt = data.getLong(base + "last", 0L);
                d.streak = data.getInt(base + "streak", 0);
                d.streak3Paid = data.getBoolean(base + "s3", false);
                d.streak5Paid = data.getBoolean(base + "s5", false);
                d.opponents.addAll(data.getStringList(base + "opponents"));
                d.beaten.addAll(data.getStringList(base + "beaten"));
                weekData.put(key, d);
            }
        }
        if (data.isConfigurationSection("week.keys")) {
            for (String key : data.getConfigurationSection("week.keys").getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    WeekKeys k = new WeekKeys();
                    k.kill = data.getInt("week.keys." + key + ".kill", 0);
                    k.event = data.getInt("week.keys." + key + ".event", 0);
                    weekKeys.put(id, k);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        long now = System.currentTimeMillis();
        if (data.isConfigurationSection("locks")) {
            for (String key : data.getConfigurationSection("locks").getKeys(false)) {
                long until = data.getLong("locks." + key, 0L);
                if (until > now) seriesLockUntil.put(key, Long.valueOf(until));
            }
        }
        sundaySeeded = data.getBoolean("sunday.seeded", false);
        sundayField.addAll(data.getStringList("sunday.field"));
        if (data.isConfigurationSection("sunday.losses")) {
            for (String key : data.getConfigurationSection("sunday.losses").getKeys(false)) {
                sundayLosses.put(key, Integer.valueOf(data.getInt("sunday.losses." + key, 0)));
            }
        }
        prizeOverride = data.getString("sunday.prize-override", "auto");
        manualFreeze = data.getBoolean("sunday.manual-freeze", false);
        sundayChampionId = data.getString("sunday.champion", null);
        lastSundayPodium = new ArrayList<String>(data.getStringList("last-sunday.podium"));
        lastSundayMoney = data.getBoolean("last-sunday.money", false);
        lastSundayAt = data.getLong("last-sunday.at", 0L);
        lastWeekLines = new ArrayList<String>(data.getStringList("last-week"));
    }

    private void saveData() {
        if (data == null) return;
        writeLoc("arena.a", spawnA);
        writeLoc("arena.b", spawnB);
        writeLoc("arena.spec", specSpawn);
        data.set("arena.region", arenaRegion);

        data.set("week", null);
        data.set("week.start", Long.valueOf(weekStart));
        for (Map.Entry<String, WeekClanData> e : weekData.entrySet()) {
            String base = "week.clans." + e.getKey() + ".";
            WeekClanData d = e.getValue();
            data.set(base + "counted", Integer.valueOf(d.counted));
            data.set(base + "wins", Integer.valueOf(d.wins));
            data.set(base + "rf", Integer.valueOf(d.roundsFor));
            data.set(base + "ra", Integer.valueOf(d.roundsAgainst));
            data.set(base + "last", Long.valueOf(d.lastCountedAt));
            data.set(base + "streak", Integer.valueOf(d.streak));
            data.set(base + "s3", Boolean.valueOf(d.streak3Paid));
            data.set(base + "s5", Boolean.valueOf(d.streak5Paid));
            data.set(base + "opponents", new ArrayList<String>(d.opponents));
            data.set(base + "beaten", new ArrayList<String>(d.beaten));
        }
        for (Map.Entry<UUID, WeekKeys> e : weekKeys.entrySet()) {
            data.set("week.keys." + e.getKey() + ".kill", Integer.valueOf(e.getValue().kill));
            data.set("week.keys." + e.getKey() + ".event", Integer.valueOf(e.getValue().event));
        }
        data.set("locks", null);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : seriesLockUntil.entrySet()) {
            if (e.getValue() != null && e.getValue().longValue() > now) {
                data.set("locks." + e.getKey(), e.getValue());
            }
        }
        data.set("sunday", null);
        data.set("sunday.seeded", Boolean.valueOf(sundaySeeded));
        data.set("sunday.field", new ArrayList<String>(sundayField));
        for (Map.Entry<String, Integer> e : sundayLosses.entrySet()) {
            data.set("sunday.losses." + e.getKey(), e.getValue());
        }
        data.set("sunday.prize-override", prizeOverride);
        data.set("sunday.manual-freeze", Boolean.valueOf(manualFreeze));
        data.set("sunday.champion", sundayChampionId);
        data.set("last-sunday.podium", lastSundayPodium);
        data.set("last-sunday.money", Boolean.valueOf(lastSundayMoney));
        data.set("last-sunday.at", Long.valueOf(lastSundayAt));
        data.set("last-week", lastWeekLines);
        try {
            data.save(file);
        } catch (IOException ignored) {
        }
    }

    private Location readLoc(String path) {
        if (data == null || !data.contains(path + ".world")) return null;
        String w = data.getString(path + ".world");
        World world = w == null ? null : Bukkit.getWorld(w);
        if (world == null) return null;
        return new Location(world,
                data.getDouble(path + ".x"),
                data.getDouble(path + ".y"),
                data.getDouble(path + ".z"),
                (float) data.getDouble(path + ".yaw"),
                (float) data.getDouble(path + ".pitch"));
    }

    private void writeLoc(String path, Location loc) {
        if (loc == null || loc.getWorld() == null) {
            data.set(path, null);
            return;
        }
        data.set(path + ".world", loc.getWorld().getName());
        data.set(path + ".x", loc.getX());
        data.set(path + ".y", loc.getY());
        data.set(path + ".z", loc.getZ());
        data.set(path + ".yaw", (double) loc.getYaw());
        data.set(path + ".pitch", (double) loc.getPitch());
    }

    // ── Data classes ────────────────────────────────────────────────────────

    public static final class QueueEntry {
        public final String clanId;
        public final Set<UUID> selected;
        public final Set<UUID> ready = new HashSet<UUID>();
        public long queuedAt;

        QueueEntry(String clanId, Set<UUID> selected) {
            this.clanId = clanId;
            this.selected = selected;
        }

        public boolean isFullyReady() {
            return ready.containsAll(selected);
        }
    }

    public static final class Challenge {
        public final String fromClanId;
        public final String toClanId;
        public final Set<UUID> roster;
        public final long expiresAt;

        Challenge(String fromClanId, String toClanId, Set<UUID> roster, long expiresAt) {
            this.fromClanId = fromClanId;
            this.toClanId = toClanId;
            this.roster = roster;
            this.expiresAt = expiresAt;
        }
    }

    public static final class SeriesMatch {
        public final String clanA;
        public final String clanB;
        public final Set<UUID> rosterA;
        public final Set<UUID> rosterB;
        public final boolean counted;
        public final boolean sundayMatch;
        public final boolean sundayFinal;
        public final int roundsToWin;
        public final long startedAt;
        public int scoreA;
        public int scoreB;
        public boolean betweenRounds;
        public long nextRoundAt;
        public long roundEndsAt;
        public boolean paused;
        public long pausedRemainingMs;
        public final Set<UUID> eliminated = new HashSet<UUID>();
        public final Set<UUID> cageUsed = new HashSet<UUID>();
        public final Map<UUID, Long> disconnected = new HashMap<UUID, Long>();
        public final Map<UUID, ItemStack[]> snapContents = new HashMap<UUID, ItemStack[]>();
        public final Map<UUID, ItemStack[]> snapArmor = new HashMap<UUID, ItemStack[]>();

        SeriesMatch(String clanA, String clanB, Set<UUID> rosterA, Set<UUID> rosterB,
                    boolean counted, boolean sundayMatch, boolean sundayFinal,
                    int roundsToWin, long startedAt) {
            this.clanA = clanA;
            this.clanB = clanB;
            this.rosterA = rosterA;
            this.rosterB = rosterB;
            this.counted = counted;
            this.sundayMatch = sundayMatch;
            this.sundayFinal = sundayFinal;
            this.roundsToWin = roundsToWin;
            this.startedAt = startedAt;
        }

        public boolean contains(UUID uuid) {
            return rosterA.contains(uuid) || rosterB.contains(uuid);
        }

        Set<UUID> allFighters() {
            Set<UUID> out = new HashSet<UUID>(rosterA);
            out.addAll(rosterB);
            return out;
        }

        Set<UUID> alive() {
            Set<UUID> out = allFighters();
            out.removeAll(eliminated);
            return out;
        }
    }

    public static final class Standing {
        public final String clanId;
        public final String name;
        public final int wins;
        public final int counted;
        public final int roundsFor;
        public final int roundsAgainst;

        Standing(String clanId, String name, int wins, int counted, int roundsFor, int roundsAgainst) {
            this.clanId = clanId;
            this.name = name;
            this.wins = wins;
            this.counted = counted;
            this.roundsFor = roundsFor;
            this.roundsAgainst = roundsAgainst;
        }

        public int roundDiff() {
            return roundsFor - roundsAgainst;
        }
    }

    private static final class WeekClanData {
        int counted;
        int wins;
        int roundsFor;
        int roundsAgainst;
        long lastCountedAt;
        int streak;
        boolean streak3Paid;
        boolean streak5Paid;
        final Set<String> opponents = new HashSet<String>();
        final Set<String> beaten = new HashSet<String>();
    }

    private static final class WeekKeys {
        int kill;
        int event;
    }

    private static final class FamilyCache {
        final Set<UUID> family;
        final long at;

        FamilyCache(Set<UUID> family, long at) {
            this.family = family;
            this.at = at;
        }
    }
}
