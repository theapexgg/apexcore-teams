package gg.theapex.core.managers;

import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.gui.WagerQueueGUI;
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
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Team Wager — own-kit 3v3 / 4v4 / 5v5. Keep items. Last standing.
 * Team Points are the qualify gate and match chip. Weekly $ is the map sprint board.
 */
public class WagerManager implements Listener {

    public static final int ELO_START = 1000;

    private final ApexCore plugin;
    private final WagerQueueGUI gui;
    private File file;
    private FileConfiguration data;

    private Location spawnA;
    private Location spawnB;
    private Location specSpawn;
    private String arenaRegion = "";

    private final Map<UUID, Draft> drafts = new ConcurrentHashMap<UUID, Draft>();
    private final Map<String, QueueEntry> queue = new ConcurrentHashMap<String, QueueEntry>();
    private final Map<String, Challenge> challenges = new ConcurrentHashMap<String, Challenge>();
    private final Map<String, Long> clanCooldownUntil = new ConcurrentHashMap<String, Long>();
    private final Map<String, Long> pairCooldownUntil = new ConcurrentHashMap<String, Long>();
    private final Map<String, List<Long>> pairWinAt = new ConcurrentHashMap<String, List<Long>>();
    private final Map<UUID, ItemStack[]> deathContents = new ConcurrentHashMap<UUID, ItemStack[]>();
    private final Map<UUID, ItemStack[]> deathArmor = new ConcurrentHashMap<UUID, ItemStack[]>();
    private final Set<UUID> keepKitUntilRespawn = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Map<UUID, FamilyCache> familyCache = new ConcurrentHashMap<UUID, FamilyCache>();
    private final List<MatchRecord> history = new ArrayList<MatchRecord>();

    private WagerMatch live;
    private BukkitTask tickTask;

    public WagerManager(ApexCore plugin) {
        this.plugin = plugin;
        this.gui = new WagerQueueGUI(plugin, this);
        loadData();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(gui, plugin);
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
            endMatch(null, "Server reload", true);
        }
        for (QueueEntry entry : new ArrayList<QueueEntry>(queue.values())) {
            refundIfEscrowed(entry);
        }
        queue.clear();
        saveData();
    }

    public WagerQueueGUI getGui() {
        return gui;
    }

    public String prefix() {
        return ChatUtil.channel("WAGER");
    }

    public void msg(CommandSender sender, String body) {
        sender.sendMessage(prefix() + ChatUtil.color(body));
    }

    public int getMinPoints() {
        return plugin.getConfig().getInt("team-wagers.min-points", 500);
    }

    public int getMinSize() {
        return Math.max(1, plugin.getConfig().getInt("team-wagers.min-size", 3));
    }

    public int getMaxSize() {
        return Math.max(getMinSize(), plugin.getConfig().getInt("team-wagers.max-size", 5));
    }

    public int getDefaultStake() {
        return plugin.getConfig().getInt("team-wagers.default-stake", 500);
    }

    public List<Integer> getStakes() {
        List<Integer> raw = plugin.getConfig().getIntegerList("team-wagers.stakes");
        List<Integer> out = new ArrayList<Integer>();
        if (raw != null) {
            for (Integer n : raw) {
                if (n != null && n > 0) out.add(n);
            }
        }
        if (out.isEmpty()) {
            out.add(Integer.valueOf(250));
            out.add(Integer.valueOf(500));
            out.add(Integer.valueOf(1000));
        }
        return out;
    }

    public int getEloK() {
        return Math.max(1, plugin.getConfig().getInt("team-wagers.elo-k", 32));
    }

    public int getMatchSeconds() {
        return Math.max(60, plugin.getConfig().getInt("team-wagers.match-seconds", 480));
    }

    public boolean isArenaReady() {
        return spawnA != null && spawnB != null && specSpawn != null
                && spawnA.getWorld() != null && spawnB.getWorld() != null && specSpawn.getWorld() != null;
    }

    public boolean isInWager(Player p) {
        return p != null && live != null && live.contains(p.getUniqueId());
    }

    public boolean isInWager(UUID uuid) {
        return uuid != null && live != null && live.contains(uuid);
    }

    /** True while a Ranked death/end is still holding their kit (skip spawn auto-kit). */
    public boolean shouldKeepRankedKit(Player p) {
        return p != null && (isInWager(p) || keepKitUntilRespawn.contains(p.getUniqueId()));
    }

    public WagerMatch getLive() {
        return live;
    }

    public Draft getOrCreateDraft(Player p, Clan clan) {
        Draft d = drafts.get(p.getUniqueId());
        if (d == null || !d.clanId.equals(clan.getId())) {
            d = new Draft(clan.getId(), getDefaultStake());
            d.selected.add(p.getUniqueId());
            drafts.put(p.getUniqueId(), d);
        }
        return d;
    }

    public Draft getDraft(UUID uuid) {
        return drafts.get(uuid);
    }

    public QueueEntry getQueue(Clan clan) {
        return clan == null ? null : queue.get(clan.getId());
    }

    public List<Clan> getRankedTop(int limit) {
        if (plugin.getClanManager() == null) return Collections.emptyList();
        List<Clan> all = new ArrayList<Clan>();
        for (Clan clan : plugin.getClanManager().getAllClans()) {
            if (clan.getWagerWins() > 0 || clan.getWagerLosses() > 0
                    || clan.getWagerElo() != ELO_START) {
                all.add(clan);
            }
        }
        Collections.sort(all, new Comparator<Clan>() {
            @Override
            public int compare(Clan a, Clan b) {
                int cmp = Integer.compare(b.getWagerElo(), a.getWagerElo());
                if (cmp != 0) return cmp;
                return Integer.compare(b.getWagerWins(), a.getWagerWins());
            }
        });
        if (all.size() > limit) return all.subList(0, limit);
        return all;
    }

    public int getRankedPlace(Clan clan) {
        if (clan == null) return -1;
        List<Clan> top = getRankedTop(256);
        for (int i = 0; i < top.size(); i++) {
            if (top.get(i).getId().equals(clan.getId())) return i + 1;
        }
        return -1;
    }

    public void openGui(Player p) {
        gui.open(p);
    }

    public void toggleMember(Player captain, UUID memberId) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        if (clan == null || !clan.isCaptain(captain.getUniqueId())) return;
        if (!clan.getMembers().containsKey(memberId)) return;
        Draft d = getOrCreateDraft(captain, clan);
        if (memberId.equals(captain.getUniqueId())) return;
        if (d.selected.contains(memberId)) {
            d.selected.remove(memberId);
        } else {
            if (d.selected.size() >= getMaxSize()) {
                msg(captain, "&cRoster is full (" + getMaxSize() + ").");
                return;
            }
            d.selected.add(memberId);
        }
    }

    public void cycleStake(Player captain) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        if (clan == null || !clan.isCaptain(captain.getUniqueId())) return;
        Draft d = getOrCreateDraft(captain, clan);
        List<Integer> stakes = getStakes();
        int idx = stakes.indexOf(Integer.valueOf(d.stake));
        if (idx < 0) idx = 0;
        d.stake = stakes.get((idx + 1) % stakes.size()).intValue();
    }

    public String canFight(Player p, Clan clan) {
        if (clan == null) return "&cJoin a team first.";
        if (clan.getPoints() + 0.001D < getMinPoints()) {
            return "&cNeed " + getMinPoints() + " Team Points to play Ranked.";
        }
        if (!isArenaReady()) return "&cArena is not set.";
        if (live != null) return "&cA Ranked match is already live.";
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
        Long until = clanCooldownUntil.get(clan.getId());
        if (until != null && until.longValue() > System.currentTimeMillis()) {
            return "&cYour team is on cooldown.";
        }
        long clanAgeMs = hoursMs("min-clan-age-hours", 24L);
        if (clanAgeMs > 0L && clan.getCreatedAt() > 0L
                && System.currentTimeMillis() - clan.getCreatedAt() < clanAgeMs) {
            return "&cYour team is too new for Ranked.";
        }
        return null;
    }

    public void confirmQueue(Player captain) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        String block = canFight(captain, clan);
        if (block != null) {
            msg(captain, block);
            return;
        }
        if (!clan.isCaptain(captain.getUniqueId())) {
            msg(captain, "&cCaptains queue Ranked.");
            return;
        }
        Draft d = getOrCreateDraft(captain, clan);
        if (d.selected.size() < getMinSize() || d.selected.size() > getMaxSize()) {
            msg(captain, "&cPick " + getMinSize() + " to " + getMaxSize() + " fighters.");
            return;
        }
        if (clan.getPoints() + 0.001D < d.stake) {
            msg(captain, "&cNot enough Team Points for a " + d.stake + " stake.");
            return;
        }
        List<Player> roster = resolveOnline(d.selected);
        if (roster.size() != d.selected.size()) {
            msg(captain, "&cEveryone on the slate must be online.");
            return;
        }
        for (Player member : roster) {
            String memberBlock = canFight(member, clan);
            if (memberBlock != null) {
                msg(captain, "&c" + member.getName() + " &7cannot queue. " + memberBlock);
                return;
            }
        }
        String slateBlock = slateReason(clan, d.selected);
        if (slateBlock != null) {
            msg(captain, slateBlock);
            return;
        }
        QueueEntry entry = new QueueEntry(clan.getId(), d.stake, new LinkedHashSet<UUID>(d.selected));
        entry.ready.add(captain.getUniqueId());
        entry.queuedAt = System.currentTimeMillis();
        queue.put(clan.getId(), entry);

        String size = entry.selected.size() + "v" + entry.selected.size();
        for (Player member : roster) {
            if (member.getUniqueId().equals(captain.getUniqueId())) continue;
            TextComponent line = new TextComponent(prefix() + ChatUtil.color(
                    "&e" + clan.getName() + " &7is queuing &f" + size + "&7. "));
            TextComponent btn = new TextComponent(ChatUtil.color("&a&l[READY]"));
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/team wager ready"));
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ChatUtil.color("&aClick to ready")).create()));
            line.addExtra(btn);
            member.spigot().sendMessage(line);
        }
        msg(captain, "&aQueued &f" + size + " &7for &e" + d.stake + " Pts&7. Waiting on ready.");
        tryMatch();
        gui.refreshViewers(clan);
    }

    public void ready(Player p) {
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null) {
            msg(p, "&cJoin a team first.");
            return;
        }
        QueueEntry entry = queue.get(clan.getId());
        if (entry == null || !entry.selected.contains(p.getUniqueId())) {
            msg(p, "&cYou are not on the Ranked slate.");
            return;
        }
        entry.ready.add(p.getUniqueId());
        msg(p, "&aReady.");
        tryMatch();
        gui.refreshViewers(clan);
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
        msg(p, "&7Left Ranked queue.");
        gui.refreshViewers(clan);
    }

    public void challenge(Player captain, String tag) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        String block = canFight(captain, clan);
        if (block != null) {
            msg(captain, block);
            return;
        }
        if (!clan.isCaptain(captain.getUniqueId())) {
            msg(captain, "&cCaptains challenge.");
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
        if (target.getPoints() + 0.001D < getMinPoints()) {
            msg(captain, "&c" + target.getName() + " is not Ranked yet.");
            return;
        }
        Draft d = getOrCreateDraft(captain, clan);
        if (d.selected.size() < getMinSize() || d.selected.size() > getMaxSize()) {
            msg(captain, "&cPick " + getMinSize() + " to " + getMaxSize() + " fighters first.");
            return;
        }
        if (clan.getPoints() + 0.001D < d.stake) {
            msg(captain, "&cNot enough Team Points for a " + d.stake + " stake.");
            return;
        }
        if (target.getPoints() + 0.001D < d.stake) {
            msg(captain, "&cThey cannot cover that stake.");
            return;
        }
        String slateBlock = slateReason(clan, d.selected);
        if (slateBlock != null) {
            msg(captain, slateBlock);
            return;
        }
        String pairBlock = pairReason(clan, d.selected, target, null);
        if (pairBlock != null) {
            msg(captain, pairBlock);
            return;
        }
        Challenge ch = new Challenge(clan.getId(), target.getId(), new LinkedHashSet<UUID>(d.selected),
                d.stake, System.currentTimeMillis() + 60_000L);
        challenges.put(target.getId(), ch);
        msg(captain, "&aChallenged &f" + target.getName() + " &7to &f" + d.selected.size()
                + "v" + d.selected.size() + " &7for &e" + d.stake + " Pts&7.");
        for (Player online : target.getOnlineMembers()) {
            if (!target.isCaptain(online.getUniqueId())) continue;
            TextComponent line = new TextComponent(prefix() + ChatUtil.color(
                    "&f" + clan.getName() + " &7challenged you &f" + d.selected.size()
                            + "v" + d.selected.size() + " &7for &e" + d.stake + " Pts&7. "));
            TextComponent yes = new TextComponent(ChatUtil.color("&a&l[ACCEPT]"));
            yes.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/team wager accept"));
            TextComponent no = new TextComponent(ChatUtil.color(" &c&l[DENY]"));
            no.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/team wager deny"));
            line.addExtra(yes);
            line.addExtra(no);
            online.spigot().sendMessage(line);
        }
    }

    public void accept(Player captain) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        if (clan == null || !clan.isCaptain(captain.getUniqueId())) {
            msg(captain, "&cCaptains accept.");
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
        Draft d = getOrCreateDraft(captain, clan);
        if (d.selected.size() != ch.roster.size()) {
            msg(captain, "&cPick the same size (" + ch.roster.size() + ").");
            return;
        }
        Clan challenger = plugin.getClanManager().getClanById(ch.fromClanId);
        if (challenger == null) {
            challenges.remove(clan.getId());
            msg(captain, "&cThat team is gone.");
            return;
        }
        String ourSlate = slateReason(clan, d.selected);
        if (ourSlate != null) {
            msg(captain, ourSlate);
            return;
        }
        String theirSlate = slateReason(challenger, ch.roster);
        if (theirSlate != null) {
            msg(captain, "&cTheir slate cannot fight. " + theirSlate);
            return;
        }
        String pairBlock = pairReason(challenger, ch.roster, clan, d.selected);
        if (pairBlock != null) {
            msg(captain, pairBlock);
            return;
        }
        if (clan.getPoints() + 0.001D < ch.stake) {
            msg(captain, "&cNot enough Team Points for a " + ch.stake + " stake.");
            return;
        }
        List<Player> roster = resolveOnline(d.selected);
        if (roster.size() != d.selected.size()) {
            msg(captain, "&cEveryone on the slate must be online.");
            return;
        }
        for (Player member : roster) {
            String memberBlock = canFight(member, clan);
            if (memberBlock != null) {
                msg(captain, "&c" + member.getName() + " &7cannot fight. " + memberBlock);
                return;
            }
        }
        if (resolveOnline(ch.roster).size() != ch.roster.size()) {
            msg(captain, "&cTheir slate is not fully online.");
            return;
        }
        if (!startMatch(challenger, ch.roster, clan, d.selected, ch.stake)) {
            msg(captain, "&cMatch could not start.");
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

    public void sendTop(CommandSender sender, int limit) {
        int n = Math.min(10, Math.max(1, limit));
        List<Clan> top = getRankedTop(n);
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------"));
        sender.sendMessage(ChatUtil.color("  &6&lTEAM WAGER"));
        sender.sendMessage(ChatUtil.color("  &7Record only. Weekly $ is the map board."));
        sender.sendMessage("");
        if (top.isEmpty()) {
            sender.sendMessage(ChatUtil.color("  &7No fights yet."));
        } else {
            for (int i = 0; i < top.size(); i++) {
                Clan c = top.get(i);
                sender.sendMessage(ChatUtil.color("  &e#" + (i + 1) + " &f" + c.getName()
                        + " &8[&7" + c.getWagerRecord() + "&8]"));
            }
        }
        sender.sendMessage(ChatUtil.color("&8&m----------------------------------"));
    }

    public void sendArenaInfo(CommandSender sender) {
        msg(sender, "&7Spawn A: " + fmtLoc(spawnA));
        msg(sender, "&7Spawn B: " + fmtLoc(spawnB));
        msg(sender, "&7Spec: " + fmtLoc(specSpawn));
        msg(sender, "&7Region: &f" + (arenaRegion == null || arenaRegion.isEmpty() ? "none" : arenaRegion));
        msg(sender, isArenaReady() ? "&aArena is ready." : "&cArena is not set.");
    }

    public void setSpawn(Player staff, String which) {
        Location loc = staff.getLocation();
        if ("a".equals(which) || "1".equals(which) || "attack".equals(which)) {
            spawnA = loc.clone();
        } else if ("b".equals(which) || "2".equals(which) || "defend".equals(which)) {
            spawnB = loc.clone();
        } else if ("spec".equals(which) || "spectator".equals(which)) {
            specSpawn = loc.clone();
        } else {
            msg(staff, "&cUse a, b, or spec.");
            return;
        }
        saveData();
        msg(staff, "&aSet spawn &f" + which + "&a.");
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
        msg(staff, "&aArena region &f" + arenaRegion + "&a.");
    }

    public void setNpc(Player staff) {
        NPCManager npcs = plugin.getNPCManager();
        if (npcs == null) {
            msg(staff, "&cNPC manager missing.");
            return;
        }
        npcs.createNPC("Ranked", staff.getLocation());
        CustomNPC npc = npcs.getNPC("Ranked");
        if (npc == null) {
            for (CustomNPC cand : npcs.getAllNPCs()) {
                if (cand.getDisplayName() != null && cand.getDisplayName().equalsIgnoreCase("Ranked")) {
                    npc = cand;
                    break;
                }
            }
        }
        if (npc != null && (npc.getCommands() == null || npc.getCommands().isEmpty())) {
            npc.addCommand("team wager");
            npcs.saveData();
        }
        msg(staff, "&aRanked NPC placed. Right-click opens the queue.");
    }

    public void cancelLive(CommandSender staff) {
        if (live == null) {
            msg(staff, "&cNo live match.");
            return;
        }
        endMatch(null, "Staff cancelled", true);
        msg(staff, "&aMatch cancelled. Stakes refunded.");
    }

    public void reverseLast(CommandSender staff) {
        MatchRecord rec = latestOpenRecord();
        if (rec == null) {
            msg(staff, "&cNo match to reverse.");
            return;
        }
        if (!reverseRecord(rec, "Staff reverse", true)) {
            msg(staff, "&cCould not reverse that match.");
            return;
        }
        msg(staff, "&aLast Ranked result reversed.");
    }

    public void onPlayerBanned(UUID uuid) {
        if (uuid == null) return;
        long window = hoursMs("ban-unwind-hours", 48L);
        long cutoff = window <= 0L ? 0L : System.currentTimeMillis() - window;
        int undone = 0;
        for (MatchRecord rec : new ArrayList<MatchRecord>(history)) {
            if (rec.reversed) continue;
            if (rec.endedAt < cutoff) continue;
            if (!rec.winnerRoster.contains(uuid)) continue;
            if (reverseRecord(rec, "Ban unwind", false)) undone++;
        }
        if (undone <= 0) return;
        String name = nameOf(uuid);
        notifyStaff("&eRanked &7undid &f" + undone + " &7win" + (undone == 1 ? "" : "s")
                + " after &f" + name + " &7was banned.");
        Bukkit.broadcastMessage(prefix() + ChatUtil.color(
                "&c" + name + " &7banned. Ranked wins with them on the slate were reversed."));
    }

    public void resetSeasonElo() {
        if (plugin.getClanManager() == null) return;
        for (Clan clan : plugin.getClanManager().getAllClans()) {
            clan.resetWagerSeason();
            plugin.getClanManager().saveClan(clan);
        }
        clanCooldownUntil.clear();
        pairCooldownUntil.clear();
        pairWinAt.clear();
        saveData();
    }

    // ── Matchmaking ─────────────────────────────────────────────────────────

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
                if (a.selected.size() != b.selected.size()) continue;
                if (a.stake != b.stake) continue;
                Clan clanB = plugin.getClanManager().getClanById(b.clanId);
                if (clanB == null) continue;
                if (slateReason(clanB, b.selected) != null) continue;
                if (onPairCooldown(clanA, clanB)) continue;
                if (pairWinCapped(clanA, clanB)) continue;
                if (pairAlts(a.selected, b.selected)) continue;
                int diff = Math.abs(clanA.getWagerElo() - clanB.getWagerElo());
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = b;
                }
            }
            if (best == null) continue;
            Clan clanB = plugin.getClanManager().getClanById(best.clanId);
            if (clanB == null) continue;
            int stake = Math.min(a.stake, best.stake);
            if (!startMatch(clanA, a.selected, clanB, best.selected, stake)) {
                continue;
            }
            return;
        }
    }

    private boolean startMatch(Clan a, Set<UUID> rosterA, Clan b, Set<UUID> rosterB, int stake) {
        if (!isArenaReady()) return false;
        List<Player> aPlayers = resolveOnline(rosterA);
        List<Player> bPlayers = resolveOnline(rosterB);
        if (aPlayers.size() != rosterA.size() || bPlayers.size() != rosterB.size()) {
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&cMatch cancelled — a fighter went offline."));
            return false;
        }
        plugin.getClanManager().modifyCompetitivePoints(a, -stake, false,
                "wager-escrow", "system", "Ranked stake");
        plugin.getClanManager().modifyCompetitivePoints(b, -stake, false,
                "wager-escrow", "system", "Ranked stake");

        queue.remove(a.getId());
        queue.remove(b.getId());
        challenges.remove(a.getId());
        challenges.remove(b.getId());

        live = new WagerMatch(a.getId(), b.getId(), new LinkedHashSet<UUID>(rosterA),
                new LinkedHashSet<UUID>(rosterB), stake, System.currentTimeMillis());
        live.endsAt = System.currentTimeMillis() + getMatchSeconds() * 1000L;

        scatter(aPlayers, spawnA);
        scatter(bPlayers, spawnB);

        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&a" + a.getName()
                + " &7vs &a" + b.getName() + " &8(&f" + rosterA.size() + "v" + rosterB.size()
                + " Ranked&8)"));
        for (Player p : aPlayers) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.5f, 1.4f);
            msg(p, "&aFight. Own kit. Last team standing.");
        }
        for (Player p : bPlayers) {
            p.playSound(p.getLocation(), Sound.WITHER_SPAWN, 0.5f, 1.4f);
            msg(p, "&aFight. Own kit. Last team standing.");
        }
        return true;
    }

    private void scatter(List<Player> players, Location base) {
        int i = 0;
        for (Player p : players) {
            Location pad = base.clone().add((i % 3) - 1, 0, (i / 3) - 1);
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(pad);
            p.closeInventory();
            i++;
        }
    }

    private void endMatch(Clan winner, String reason, boolean refund) {
        WagerMatch match = live;
        if (match == null) return;
        live = null;

        Clan a = plugin.getClanManager().getClanById(match.clanA);
        Clan b = plugin.getClanManager().getClanById(match.clanB);
        Set<UUID> everyone = new HashSet<UUID>(match.rosterA);
        everyone.addAll(match.rosterB);
        everyone.addAll(match.spectators);
        keepKitUntilRespawn.addAll(everyone);

        for (UUID id : everyone) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) continue;
            restoreInv(p);
            p.setGameMode(GameMode.SURVIVAL);
            p.setAllowFlight(false);
            p.setFlying(false);
            if (plugin.getSpawnManager() != null) {
                plugin.getSpawnManager().teleportToSpawn(p);
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                for (UUID id : everyone) {
                    deathContents.remove(id);
                    deathArmor.remove(id);
                    keepKitUntilRespawn.remove(id);
                }
            }
        }, 60L);

        if (refund || winner == null) {
            if (a != null) {
                plugin.getClanManager().modifyCompetitivePoints(a, match.stake, false,
                        "wager-refund", "system", reason);
            }
            if (b != null) {
                plugin.getClanManager().modifyCompetitivePoints(b, match.stake, false,
                        "wager-refund", "system", reason);
            }
            Bukkit.broadcastMessage(prefix() + ChatUtil.color("&7Match called off &8· &f" + reason));
            return;
        }

        Clan loser = winner.getId().equals(match.clanA) ? b : a;
        if (a == null || b == null || loser == null) return;

        int pot = match.stake * 2;
        plugin.getClanManager().modifyCompetitivePoints(winner, pot, false,
                "wager-win", "system", "Ranked win vs " + loser.getName());

        int winnerChange = eloDelta(winner.getWagerElo(), loser.getWagerElo(), true);
        int loserChange = eloDelta(loser.getWagerElo(), winner.getWagerElo(), false);
        winner.setWagerElo(winner.getWagerElo() + winnerChange);
        loser.setWagerElo(loser.getWagerElo() + loserChange);
        winner.setWagerWins(winner.getWagerWins() + 1);
        loser.setWagerLosses(loser.getWagerLosses() + 1);
        plugin.getClanManager().saveClan(winner);
        plugin.getClanManager().saveClan(loser);

        Set<UUID> winnerRoster = winner.getId().equals(match.clanA) ? match.rosterA : match.rosterB;
        Set<UUID> loserRoster = winner.getId().equals(match.clanA) ? match.rosterB : match.rosterA;
        MatchRecord rec = new MatchRecord(UUID.randomUUID().toString(), System.currentTimeMillis(),
                winner.getId(), loser.getId(), match.stake, winnerChange, loserChange,
                new LinkedHashSet<UUID>(winnerRoster), new LinkedHashSet<UUID>(loserRoster));
        history.add(0, rec);
        trimHistory();
        recordPairWin(winner, loser, rec.endedAt);
        markCooldowns(a, b);
        saveData();

        long elapsed = Math.max(0L, rec.endedAt - match.startedAt);
        int shortSecs = plugin.getConfig().getInt("team-wagers.short-match-seconds", 20);
        if (shortSecs > 0 && elapsed < shortSecs * 1000L) {
            notifyStaff("&eRanked &7" + winner.getName() + " vs " + loser.getName()
                    + " ended in &f" + (elapsed / 1000L) + "s&7. Check it.");
        }

        Bukkit.broadcastMessage(prefix() + ChatUtil.color("&a" + winner.getName()
                + " &7beats &c" + loser.getName()
                + " &8· &e+" + match.stake + " Pts"));
    }

    private int eloDelta(int self, int opp, boolean win) {
        double expected = 1.0D / (1.0D + Math.pow(10.0D, (opp - self) / 400.0D));
        double score = win ? 1.0D : 0.0D;
        return (int) Math.round(getEloK() * (score - expected));
    }

    private void markCooldowns(Clan a, Clan b) {
        long now = System.currentTimeMillis();
        long clanMs = plugin.getConfig().getLong("team-wagers.clan-cooldown-hours", 2L) * 3600_000L;
        long pairMs = plugin.getConfig().getLong("team-wagers.pair-cooldown-hours", 12L) * 3600_000L;
        clanCooldownUntil.put(a.getId(), now + clanMs);
        clanCooldownUntil.put(b.getId(), now + clanMs);
        pairCooldownUntil.put(pairKey(a, b), now + pairMs);
        saveData();
    }

    private boolean onPairCooldown(Clan a, Clan b) {
        Long until = pairCooldownUntil.get(pairKey(a, b));
        return until != null && until.longValue() > System.currentTimeMillis();
    }

    private boolean pairWinCapped(Clan a, Clan b) {
        int cap = plugin.getConfig().getInt("team-wagers.pair-win-cap", 2);
        if (cap <= 0) return false;
        return pairWinsInWindow(pairKey(a, b)) >= cap;
    }

    private String pairReason(Clan a, Set<UUID> rosterA, Clan b, Set<UUID> rosterB) {
        if (onPairCooldown(a, b)) return "&cYou already fought them recently.";
        if (pairWinCapped(a, b)) return "&cYou already took enough wins off that team this week.";
        if (rosterA != null && rosterB != null && pairAlts(rosterA, rosterB)) {
            return "&cToo much account overlap.";
        }
        return null;
    }

    private String slateReason(Clan clan, Set<UUID> roster) {
        if (clan == null || roster == null) return "&cInvalid slate.";
        long tenureMs = hoursMs("roster-tenure-hours", 24L);
        for (UUID id : roster) {
            if (isBanned(id)) {
                return "&c" + nameOf(id) + " &7cannot play Ranked.";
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

    private long hoursMs(String key, long def) {
        return Math.max(0L, plugin.getConfig().getLong("team-wagers." + key, def)) * 3600_000L;
    }

    private long daysMs(String key, long def) {
        return Math.max(0L, plugin.getConfig().getLong("team-wagers." + key, def)) * 86_400_000L;
    }

    private int pairWinsInWindow(String key) {
        prunePairWins(key);
        List<Long> times = pairWinAt.get(key);
        return times == null ? 0 : times.size();
    }

    private void recordPairWin(Clan winner, Clan loser, long at) {
        String key = pairKey(winner, loser);
        List<Long> times = pairWinAt.get(key);
        if (times == null) {
            times = new ArrayList<Long>();
            pairWinAt.put(key, times);
        }
        times.add(Long.valueOf(at));
        prunePairWins(key);
    }

    private void prunePairWins(String key) {
        List<Long> times = pairWinAt.get(key);
        if (times == null) return;
        long window = hoursMs("pair-win-window-hours", 168L);
        if (window <= 0L) return;
        long cutoff = System.currentTimeMillis() - window;
        Iterator<Long> it = times.iterator();
        while (it.hasNext()) {
            if (it.next().longValue() < cutoff) it.remove();
        }
        if (times.isEmpty()) pairWinAt.remove(key);
    }

    private void removePairWin(Clan a, Clan b, long at) {
        String key = pairKey(a, b);
        List<Long> times = pairWinAt.get(key);
        if (times == null) return;
        Long best = null;
        long bestDiff = Long.MAX_VALUE;
        for (Long t : times) {
            long d = Math.abs(t.longValue() - at);
            if (d < bestDiff) {
                bestDiff = d;
                best = t;
            }
        }
        if (best != null) times.remove(best);
        if (times.isEmpty()) pairWinAt.remove(key);
    }

    private MatchRecord latestOpenRecord() {
        for (MatchRecord rec : history) {
            if (!rec.reversed) return rec;
        }
        return null;
    }

    private boolean reverseRecord(MatchRecord rec, String reason, boolean fromStaff) {
        if (rec == null || rec.reversed) return false;
        Clan winner = plugin.getClanManager().getClanById(rec.winnerId);
        Clan loser = plugin.getClanManager().getClanById(rec.loserId);
        if (winner == null || loser == null) return false;
        String actor = fromStaff ? "staff" : "system";
        plugin.getClanManager().modifyCompetitivePoints(winner, -rec.stake, false,
                "wager-reverse", actor, reason);
        plugin.getClanManager().modifyCompetitivePoints(loser, rec.stake, false,
                "wager-reverse", actor, reason);
        winner.setWagerElo(winner.getWagerElo() - rec.winnerEloDelta);
        loser.setWagerElo(loser.getWagerElo() - rec.loserEloDelta);
        winner.setWagerWins(Math.max(0, winner.getWagerWins() - 1));
        loser.setWagerLosses(Math.max(0, loser.getWagerLosses() - 1));
        plugin.getClanManager().saveClan(winner);
        plugin.getClanManager().saveClan(loser);
        rec.reversed = true;
        pairCooldownUntil.remove(pairKey(winner, loser));
        clanCooldownUntil.remove(winner.getId());
        clanCooldownUntil.remove(loser.getId());
        removePairWin(winner, loser, rec.endedAt);
        saveData();
        String line = "&c" + winner.getName() + " vs " + loser.getName()
                + " &7Ranked result undone &8· &f" + reason;
        winner.broadcast(prefix() + ChatUtil.color(line));
        loser.broadcast(prefix() + ChatUtil.color(line));
        return true;
    }

    private void trimHistory() {
        int limit = Math.max(10, plugin.getConfig().getInt("team-wagers.history-limit", 50));
        while (history.size() > limit) {
            history.remove(history.size() - 1);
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

    private String pairKey(Clan a, Clan b) {
        if (a.getId().compareTo(b.getId()) < 0) return a.getId() + ":" + b.getId();
        return b.getId() + ":" + a.getId();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        int idleMs = plugin.getConfig().getInt("team-wagers.queue-idle-seconds", 180) * 1000;
        int readyMs = plugin.getConfig().getInt("team-wagers.ready-seconds", 60) * 1000;
        for (QueueEntry entry : new ArrayList<QueueEntry>(queue.values())) {
            if (now - entry.queuedAt > readyMs && !entry.isFullyReady()) {
                Set<UUID> drop = new HashSet<UUID>(entry.selected);
                drop.removeAll(entry.ready);
                entry.selected.removeAll(drop);
                for (UUID id : drop) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p.isOnline()) msg(p, "&cDropped — not ready in time.");
                }
                if (entry.selected.size() < getMinSize()) {
                    queue.remove(entry.clanId);
                    Clan clan = plugin.getClanManager().getClanById(entry.clanId);
                    if (clan != null) {
                        for (Player p : clan.getOnlineMembers()) {
                            msg(p, "&cQueue cancelled — not enough ready.");
                        }
                        gui.refreshViewers(clan);
                    }
                    continue;
                }
            }
            if (now - entry.queuedAt > idleMs) {
                queue.remove(entry.clanId);
                Clan clan = plugin.getClanManager().getClanById(entry.clanId);
                if (clan != null) {
                    for (Player p : clan.getOnlineMembers()) {
                        msg(p, "&cQueue timed out.");
                    }
                    gui.refreshViewers(clan);
                }
            }
        }
        for (Map.Entry<String, Challenge> e : new ArrayList<Map.Entry<String, Challenge>>(challenges.entrySet())) {
            if (e.getValue().expiresAt < now) challenges.remove(e.getKey());
        }
        if (live == null) return;
        if (now >= live.endsAt) {
            finishByTimer();
            return;
        }
        checkWipe();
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
            for (Player p : specSpawn.getWorld().getPlayers()) {
                if (isInWager(p)) continue;
                if (inArena(p.getLocation()) && plugin.getSpawnManager() != null) {
                    plugin.getSpawnManager().teleportToSpawn(p);
                    msg(p, "&cStay out of the Ranked arena.");
                }
            }
        }
    }

    private void finishByTimer() {
        if (live == null) return;
        int aliveA = countAlive(live.rosterA);
        int aliveB = countAlive(live.rosterB);
        if (aliveA > aliveB) {
            endMatch(plugin.getClanManager().getClanById(live.clanA), "Time", false);
        } else if (aliveB > aliveA) {
            endMatch(plugin.getClanManager().getClanById(live.clanB), "Time", false);
        } else {
            double hpA = remainingHp(live.rosterA);
            double hpB = remainingHp(live.rosterB);
            if (hpA > hpB) {
                endMatch(plugin.getClanManager().getClanById(live.clanA), "Time", false);
            } else if (hpB > hpA) {
                endMatch(plugin.getClanManager().getClanById(live.clanB), "Time", false);
            } else {
                endMatch(null, "Draw", true);
            }
        }
    }

    private void checkWipe() {
        if (live == null) return;
        int aliveA = countAlive(live.rosterA);
        int aliveB = countAlive(live.rosterB);
        if (aliveA <= 0 && aliveB <= 0) {
            endMatch(null, "Draw", true);
        } else if (aliveA <= 0) {
            endMatch(plugin.getClanManager().getClanById(live.clanB), "Wipe", false);
        } else if (aliveB <= 0) {
            endMatch(plugin.getClanManager().getClanById(live.clanA), "Wipe", false);
        }
    }

    private int countAlive(Set<UUID> roster) {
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
        live.spectators.add(p.getUniqueId());
        keepKitUntilRespawn.add(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                restoreInv(p);
                if (live == null || !live.contains(p.getUniqueId())) return;
                p.setGameMode(GameMode.SPECTATOR);
                if (specSpawn != null) p.teleport(specSpawn);
            }
        }, 1L);
        checkWipe();
    }

    // ── Combat ──────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (live == null) return;
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = resolveAttacker(e);
        boolean victimIn = isInWager(victim);
        boolean attackerIn = attacker != null && isInWager(attacker);
        if (!victimIn && !attackerIn) return;
        if (!victimIn || !attackerIn) {
            e.setCancelled(true);
            return;
        }
        if (live.eliminated.contains(victim.getUniqueId()) || live.eliminated.contains(attacker.getUniqueId())) {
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
        if (!isInWager(p) || live.eliminated.contains(p.getUniqueId())) return;
        if (p.getHealth() - e.getFinalDamage() > 0.0D) return;
        snapshotInv(p, null);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!isInWager(p) || live == null || live.eliminated.contains(p.getUniqueId())) return;
        e.setKeepInventory(true);
        snapshotInv(p, e);
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setDeathMessage(null);
        keepKitUntilRespawn.add(p.getUniqueId());
        eliminate(p);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        boolean ranked = live != null && live.contains(p.getUniqueId());
        boolean holdKit = keepKitUntilRespawn.contains(p.getUniqueId());
        if (!ranked && !holdKit) return;
        if (ranked && specSpawn != null) e.setRespawnLocation(specSpawn);
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                restoreInv(p);
                if (live != null && live.eliminated.contains(p.getUniqueId())) {
                    p.setGameMode(GameMode.SPECTATOR);
                    if (specSpawn != null) p.teleport(specSpawn);
                }
            }
        }, 1L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (live == null || !live.contains(p.getUniqueId())) return;
        live.disconnected.remove(p.getUniqueId());
        final UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (live == null || !live.contains(id)) return;
                Player back = Bukkit.getPlayer(id);
                if (back == null || !back.isOnline()) return;
                restoreInv(back);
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
        drafts.remove(p.getUniqueId());
        if (live != null && live.contains(p.getUniqueId()) && !live.eliminated.contains(p.getUniqueId())) {
            live.disconnected.put(p.getUniqueId(), System.currentTimeMillis()
                    + plugin.getConfig().getInt("team-wagers.reconnect-seconds", 30) * 1000L);
            Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                @Override
                public void run() {
                    if (live == null) return;
                    Long until = live.disconnected.get(p.getUniqueId());
                    if (until == null) return;
                    Player back = Bukkit.getPlayer(p.getUniqueId());
                    if (back != null && back.isOnline()) return;
                    live.eliminated.add(p.getUniqueId());
                    live.disconnected.remove(p.getUniqueId());
                    checkWipe();
                }
            }, plugin.getConfig().getInt("team-wagers.reconnect-seconds", 30) * 20L);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (live == null || arenaRegion == null || arenaRegion.isEmpty()) return;
        if (e.getTo() == null) return;
        if (e.getFrom().getBlockX() == e.getTo().getBlockX()
                && e.getFrom().getBlockY() == e.getTo().getBlockY()
                && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        Player p = e.getPlayer();
        if (!isInWager(p) || live.eliminated.contains(p.getUniqueId())) return;
        if (!inArena(e.getTo())) {
            e.setTo(live.rosterA.contains(p.getUniqueId()) ? spawnA : spawnB);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (live == null) return;
        Player p = e.getPlayer();
        if (!isInWager(p)) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.UNKNOWN) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        if (live.eliminated.contains(p.getUniqueId())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!isInWager(p) || live == null) return;
        String msg = e.getMessage().toLowerCase();
        if (msg.startsWith("/spawn") || msg.startsWith("/home") || msg.startsWith("/warp")
                || msg.startsWith("/kit") || msg.startsWith("/tp ") || msg.startsWith("/tpa")
                || msg.startsWith("/event") || msg.startsWith("/duel")) {
            e.setCancelled(true);
            msg(p, "&cFinish the fight.");
        }
    }

    // ── Inventory keep ─────────────────────────────────────────────────────

    private void snapshotInv(Player p, PlayerDeathEvent death) {
        ItemStack[] contents = cloneItems(p.getInventory().getContents());
        ItemStack[] armor = cloneItems(p.getInventory().getArmorContents());
        if (isEmpty(contents) && isEmpty(armor) && death != null && death.getDrops() != null) {
            contents = packDrops(death.getDrops());
        }
        if (isEmpty(contents) && isEmpty(armor)) {
            if (deathContents.containsKey(p.getUniqueId())) return;
            return;
        }
        deathContents.put(p.getUniqueId(), contents);
        deathArmor.put(p.getUniqueId(), armor);
    }

    private void restoreInv(Player p) {
        if (p == null) return;
        ItemStack[] contents = deathContents.get(p.getUniqueId());
        ItemStack[] armor = deathArmor.get(p.getUniqueId());
        if (contents == null && armor == null) return;
        if (!isEmpty(p.getInventory().getContents()) && !isEmpty(p.getInventory().getArmorContents())) {
            return;
        }
        if (contents != null) p.getInventory().setContents(cloneItems(contents));
        if (armor != null) p.getInventory().setArmorContents(cloneItems(armor));
        p.updateInventory();
    }

    private boolean isEmpty(ItemStack[] items) {
        if (items == null) return true;
        for (int i = 0; i < items.length; i++) {
            ItemStack it = items[i];
            if (it != null && it.getType() != Material.AIR && it.getAmount() > 0) return false;
        }
        return true;
    }

    private ItemStack[] packDrops(java.util.Collection<ItemStack> drops) {
        ItemStack[] out = new ItemStack[36];
        int i = 0;
        for (ItemStack it : drops) {
            if (it == null || it.getType() == Material.AIR) continue;
            if (i >= out.length) break;
            out[i++] = it.clone();
        }
        return out;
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

    // ── Helpers ─────────────────────────────────────────────────────────────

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

    private void refundIfEscrowed(QueueEntry entry) {
        // Queue does not escrow; nothing to refund.
    }

    private void dropQueue(String clanId, String reason) {
        queue.remove(clanId);
        Clan clan = plugin.getClanManager().getClanById(clanId);
        if (clan == null) return;
        for (Player p : clan.getOnlineMembers()) {
            msg(p, reason);
        }
        gui.refreshViewers(clan);
    }

    private String fmtLoc(Location loc) {
        if (loc == null || loc.getWorld() == null) return "&cunset";
        return "&f" + loc.getWorld().getName() + " " + loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ();
    }

    // ── Persistence ────────────────────────────────────────────────────────

    private void loadData() {
        file = new File(plugin.getDataFolder(), "team-wagers.yml");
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
        arenaRegion = data.getString("arena.region", plugin.getConfig().getString("team-wagers.arena-region", ""));
        if (arenaRegion == null) arenaRegion = "";
        long now = System.currentTimeMillis();
        if (data.isConfigurationSection("cooldowns.clans")) {
            for (String key : data.getConfigurationSection("cooldowns.clans").getKeys(false)) {
                long until = data.getLong("cooldowns.clans." + key, 0L);
                if (until > now) clanCooldownUntil.put(key, Long.valueOf(until));
            }
        }
        if (data.isConfigurationSection("cooldowns.pairs")) {
            for (String key : data.getConfigurationSection("cooldowns.pairs").getKeys(false)) {
                long until = data.getLong("cooldowns.pairs." + key, 0L);
                if (until > now) pairCooldownUntil.put(key, Long.valueOf(until));
            }
        }
        if (data.isConfigurationSection("pair-wins")) {
            for (String key : data.getConfigurationSection("pair-wins").getKeys(false)) {
                List<Long> times = new ArrayList<Long>();
                for (Object o : data.getList("pair-wins." + key, Collections.emptyList())) {
                    if (o instanceof Number) times.add(Long.valueOf(((Number) o).longValue()));
                }
                if (!times.isEmpty()) pairWinAt.put(key, times);
                prunePairWins(key);
            }
        }
        history.clear();
        for (Map<?, ?> row : data.getMapList("history")) {
            MatchRecord rec = MatchRecord.fromMap(row);
            if (rec != null) history.add(rec);
        }
        trimHistory();
    }

    private void saveData() {
        if (data == null) return;
        writeLoc("arena.a", spawnA);
        writeLoc("arena.b", spawnB);
        writeLoc("arena.spec", specSpawn);
        data.set("arena.region", arenaRegion);
        data.set("cooldowns", null);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : clanCooldownUntil.entrySet()) {
            if (e.getValue() != null && e.getValue().longValue() > now) {
                data.set("cooldowns.clans." + e.getKey(), e.getValue());
            }
        }
        for (Map.Entry<String, Long> e : pairCooldownUntil.entrySet()) {
            if (e.getValue() != null && e.getValue().longValue() > now) {
                data.set("cooldowns.pairs." + e.getKey(), e.getValue());
            }
        }
        data.set("pair-wins", null);
        for (Map.Entry<String, List<Long>> e : pairWinAt.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) {
                data.set("pair-wins." + e.getKey(), e.getValue());
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (MatchRecord rec : history) {
            rows.add(rec.toMap());
        }
        data.set("history", rows);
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

    public static final class Draft {
        public final String clanId;
        public final Set<UUID> selected = new LinkedHashSet<UUID>();
        public int stake;

        Draft(String clanId, int stake) {
            this.clanId = clanId;
            this.stake = stake;
        }
    }

    public static final class QueueEntry {
        public final String clanId;
        public final int stake;
        public final Set<UUID> selected;
        public final Set<UUID> ready = new HashSet<UUID>();
        public long queuedAt;

        QueueEntry(String clanId, int stake, Set<UUID> selected) {
            this.clanId = clanId;
            this.stake = stake;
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
        public final int stake;
        public final long expiresAt;

        Challenge(String fromClanId, String toClanId, Set<UUID> roster, int stake, long expiresAt) {
            this.fromClanId = fromClanId;
            this.toClanId = toClanId;
            this.roster = roster;
            this.stake = stake;
            this.expiresAt = expiresAt;
        }
    }

    public static final class WagerMatch {
        public final String clanA;
        public final String clanB;
        public final Set<UUID> rosterA;
        public final Set<UUID> rosterB;
        public final Set<UUID> eliminated = new HashSet<UUID>();
        public final Set<UUID> spectators = new HashSet<UUID>();
        public final Map<UUID, Long> disconnected = new HashMap<UUID, Long>();
        public final int stake;
        public final long startedAt;
        public long endsAt;

        WagerMatch(String clanA, String clanB, Set<UUID> rosterA, Set<UUID> rosterB, int stake, long startedAt) {
            this.clanA = clanA;
            this.clanB = clanB;
            this.rosterA = rosterA;
            this.rosterB = rosterB;
            this.stake = stake;
            this.startedAt = startedAt;
        }

        boolean contains(UUID uuid) {
            return rosterA.contains(uuid) || rosterB.contains(uuid) || spectators.contains(uuid);
        }

        public int standing(Set<UUID> roster) {
            int n = 0;
            for (UUID id : roster) {
                if (eliminated.contains(id)) continue;
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) n++;
            }
            return n;
        }

        Set<UUID> alive() {
            Set<UUID> out = new HashSet<UUID>(rosterA);
            out.addAll(rosterB);
            out.removeAll(eliminated);
            return out;
        }
    }

    private static final class FamilyCache {
        final Set<UUID> family;
        final long at;

        FamilyCache(Set<UUID> family, long at) {
            this.family = family;
            this.at = at;
        }
    }

    private static final class MatchRecord {
        final String id;
        final long endedAt;
        final String winnerId;
        final String loserId;
        final int stake;
        final int winnerEloDelta;
        final int loserEloDelta;
        final Set<UUID> winnerRoster;
        final Set<UUID> loserRoster;
        boolean reversed;

        MatchRecord(String id, long endedAt, String winnerId, String loserId, int stake,
                    int winnerEloDelta, int loserEloDelta, Set<UUID> winnerRoster, Set<UUID> loserRoster) {
            this.id = id;
            this.endedAt = endedAt;
            this.winnerId = winnerId;
            this.loserId = loserId;
            this.stake = stake;
            this.winnerEloDelta = winnerEloDelta;
            this.loserEloDelta = loserEloDelta;
            this.winnerRoster = winnerRoster;
            this.loserRoster = loserRoster;
        }

        Map<String, Object> toMap() {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", id);
            row.put("ended", Long.valueOf(endedAt));
            row.put("winner", winnerId);
            row.put("loser", loserId);
            row.put("stake", Integer.valueOf(stake));
            row.put("winner-elo", Integer.valueOf(winnerEloDelta));
            row.put("loser-elo", Integer.valueOf(loserEloDelta));
            row.put("winner-roster", uuidStrings(winnerRoster));
            row.put("loser-roster", uuidStrings(loserRoster));
            row.put("reversed", Boolean.valueOf(reversed));
            return row;
        }

        static MatchRecord fromMap(Map<?, ?> row) {
            if (row == null) return null;
            String winner = String.valueOf(row.get("winner"));
            String loser = String.valueOf(row.get("loser"));
            if (winner == null || loser == null || "null".equals(winner) || "null".equals(loser)) return null;
            String id = row.get("id") != null ? String.valueOf(row.get("id")) : UUID.randomUUID().toString();
            MatchRecord rec = new MatchRecord(
                    id,
                    asLong(row.get("ended")),
                    winner,
                    loser,
                    (int) asLong(row.get("stake")),
                    (int) asLong(row.get("winner-elo")),
                    (int) asLong(row.get("loser-elo")),
                    parseUuids(row.get("winner-roster")),
                    parseUuids(row.get("loser-roster")));
            Object rev = row.get("reversed");
            rec.reversed = Boolean.TRUE.equals(rev)
                    || (rev != null && "true".equalsIgnoreCase(String.valueOf(rev)));
            return rec;
        }

        private static List<String> uuidStrings(Set<UUID> ids) {
            List<String> out = new ArrayList<String>();
            if (ids == null) return out;
            for (UUID id : ids) out.add(id.toString());
            return out;
        }

        private static Set<UUID> parseUuids(Object raw) {
            Set<UUID> out = new LinkedHashSet<UUID>();
            if (!(raw instanceof List)) return out;
            for (Object o : (List<?>) raw) {
                if (o == null) continue;
                try {
                    out.add(UUID.fromString(String.valueOf(o)));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return out;
        }

        private static long asLong(Object o) {
            if (o instanceof Number) return ((Number) o).longValue();
            if (o == null) return 0L;
            try {
                return Long.parseLong(String.valueOf(o));
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
    }
}
