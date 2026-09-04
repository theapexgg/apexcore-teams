package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Locale;

/**
 * APEX Team War Series — 5v5 / 10v10 bracket + arena fights.
 *
 * <pre>
 * State machine:
 *  IDLE → REGISTRATION → BRACKET_READY → RUNNING → ENDED
 *                                                     ↑
 *                                               PAUSED (pauses in-place)
 * </pre>
 *
 * Staff: open → register → seed → start arena matches (auto wipe) → end.
 */
public class ClanWarManager {

    public enum CWState { IDLE, REGISTRATION, BRACKET_READY, RUNNING, PAUSED, ENDED }

    // ── Constants ─────────────────────────────────────────────────────────────

    private static final int POINTS_PER_WIN   = 100;
    private static final int POINTS_CHAMPION  = 500;
    private static final int POINTS_RUNNER_UP = 250;
    private static final int POINTS_THIRD     = 100;

    private static final String HEADER = "§8§m                                                       ";
    private static final String PREFIX = "§6§l⚔ TEAM WAR §8»";

    // ── State ─────────────────────────────────────────────────────────────────

    private final ApexCore plugin;
    private final ClanWarFightManager fights;

    private CWState state        = CWState.IDLE;
    private CWState preState     = CWState.IDLE; // state before pause
    private int     teamSize     = 5;
    private String  seasonName   = "Season 1";
    private String  prizeInfo    = "$100 PayPal Prize + 500 Team Points";
    private String  prizeDetails = "Staff will contact the winning team via Discord.";
    private String  activeKitId  = DuelKitManager.OWN_ITEMS_ID;

    // Registered clans — tag (lowercase) → confirmed roster UUIDs
    private final Map<String, List<UUID>> registeredClans = new LinkedHashMap<>();
    // Captain fight slate for the next arena match (tag → selected UUIDs)
    private final Map<String, LinkedHashSet<UUID>> fightSlates = new ConcurrentHashMap<String, LinkedHashSet<UUID>>();
    // Current round bracket pairs
    private final List<String[]> bracket = new ArrayList<>();
    // Win-count per clan in this season
    private final Map<String, Integer> bracketWins = new HashMap<>();
    // Season accumulated points per clan
    private final Map<String, Integer> seasonPoints = new LinkedHashMap<>();
    // Round number (1 = first round)
    private int currentRound = 0;

    // ── Constructor ───────────────────────────────────────────────────────────

    public ClanWarManager(ApexCore plugin) {
        this.plugin = plugin;
        this.fights = new ClanWarFightManager(plugin, this);
        loadSeasonData();
        loadActiveKitFromConfig();
    }

    public ClanWarFightManager getFights() {
        return fights;
    }

    public void shutdown() {
        if (fights != null) fights.shutdown();
    }

    // ── Season lifecycle ──────────────────────────────────────────────────────

    /**
     * Open registration for a new Team War Series season.
     */
    public void openRegistration(int size, String name, String prize, CommandSender admin) {
        if (state != CWState.IDLE && state != CWState.ENDED) {
            admin.sendMessage(PREFIX + " §cA war series is already active. Use §e/cw end §cto close it.");
            return;
        }
        if (fights != null) fights.cancelAll("New registration");
        this.teamSize    = (size == 10) ? 10 : 5;
        this.seasonName  = name;
        this.prizeInfo   = prize;
        this.state       = CWState.REGISTRATION;
        this.currentRound = 0;
        registeredClans.clear();
        fightSlates.clear();
        bracket.clear();
        bracketWins.clear();
        loadActiveKitFromConfig();

        admin.sendMessage(PREFIX + " §7Registration opened — §e" + name + " §8(" + teamSize + "v" + teamSize + ")§7.");
        admin.sendMessage(PREFIX + " §7Fight kit: §f" + kitDisplayName());

        // ── Server-wide announcement ──────────────────────────────────────────
        Bukkit.broadcastMessage(HEADER);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("        §6§l⚔  A P E X  §8— §e§l" + name.toUpperCase() + " §6§lTEAM WAR SERIES");
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("  §7Format: §f§l" + teamSize + "v" + teamSize + " §7bracket-style tournament");
        Bukkit.broadcastMessage("  §7Prize:  §f§l" + prizeInfo);
        Bukkit.broadcastMessage("  §8» §7Team Points awarded for all placements!");
        Bukkit.broadcastMessage("  §8» §7Representing your team? Register now.");
        Bukkit.broadcastMessage("");

        // Clickable register button
        TextComponent registerBtn = new TextComponent("         §a§l[ ▶  REGISTER YOUR CLAN  ◀ ]");
        registerBtn.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/clanwar register "));
        registerBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder("§aClick to register your team!")
                        .append("\n§7Command: §e/clanwar register <teamTag>").create()));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(registerBtn);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.8f, 1.2f);
        }

        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(HEADER);
    }

    /**
     * Register a team for the current season.
     */
    public void registerClan(String clanTag, List<UUID> roster, CommandSender registrar) {
        if (state != CWState.REGISTRATION) {
            registrar.sendMessage(PREFIX + " §cTeam War registration is not open.");
            return;
        }
        if (roster.size() < teamSize) {
            registrar.sendMessage(PREFIX + " §cRoster must have at least §e" + teamSize
                    + " §cplayers. Submitted: " + roster.size() + ".");
            return;
        }
        String tag = clanTag.toLowerCase();
        if (registeredClans.containsKey(tag)) {
            registrar.sendMessage(PREFIX + " §c" + clanTag.toUpperCase() + " §cis already registered.");
            return;
        }
        registeredClans.put(tag, new ArrayList<>(roster));
        seasonPoints.putIfAbsent(tag, 0);
        registrar.sendMessage(PREFIX + " §a✔ §e" + clanTag.toUpperCase()
                + " §7has been registered! §8(" + registeredClans.size() + " teams total)");
        broadcastAll(PREFIX + " §e§l" + clanTag.toUpperCase()
                + " §7has entered the arena for §f" + seasonName + "§7!");
    }

    /**
     * Seed the bracket from registered clans and broadcast it.
     */
    public void seedBracket(CommandSender admin) {
        if (state != CWState.REGISTRATION) {
            admin.sendMessage(PREFIX + " §cRegistration must be open to seed a bracket.");
            return;
        }
        if (registeredClans.size() < 2) {
            admin.sendMessage(PREFIX + " §cNeed at least 2 registered teams. Currently: " + registeredClans.size());
            return;
        }
        currentRound = 1;
        state = CWState.BRACKET_READY;
        buildNewRound(new ArrayList<>(registeredClans.keySet()), admin);
        admin.sendMessage(PREFIX + " §7Bracket seeded for §e" + registeredClans.size() + " §7teams. Round 1 ready.");
    }

    /**
     * Pause the running Team War. No results can be reported while paused.
     */
    public void pause(CommandSender admin) {
        if (state == CWState.PAUSED) {
            admin.sendMessage(PREFIX + " §cAlready paused.");
            return;
        }
        if (state != CWState.RUNNING && state != CWState.BRACKET_READY) {
            admin.sendMessage(PREFIX + " §cCannot pause in state: " + state.name());
            return;
        }
        preState = state;
        state = CWState.PAUSED;
        if (fights != null) fights.cancelAll("War paused");
        admin.sendMessage(PREFIX + " §e⏸ Team War Series is now §6PAUSED§7.");
        broadcastAll(PREFIX + " §6⏸ The Team War Series has been §e§lPAUSED §8— §7Please stand by.");
    }

    /**
     * Resume from a paused state.
     */
    public void resume(CommandSender admin) {
        if (state != CWState.PAUSED) {
            admin.sendMessage(PREFIX + " §cTeam War is not paused.");
            return;
        }
        state = preState;
        admin.sendMessage(PREFIX + " §a▶ Team War Series §7resumed. State: §f" + state.name());
        broadcastAll(PREFIX + " §a▶ The Team War Series has §a§lRESUMED §8— §7Matches continue!");
        for (Player p : Bukkit.getOnlinePlayers())
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 0.8f, 1.5f);
    }

    /**
     * Forfeit (remove) a team from the current bracket, awarding a bye to their opponent if any.
     */
    public void forfeitClan(String clanTag, CommandSender admin) {
        String tag = clanTag.toLowerCase();
        if (!registeredClans.containsKey(tag)) {
            admin.sendMessage(PREFIX + " §c" + clanTag + " §cis not registered.");
            return;
        }
        // Find if they have a pending bracket match — award bye to opponent
        String opponent = null;
        for (String[] pair : bracket) {
            if (pair[0].equalsIgnoreCase(tag)) { opponent = pair[1]; break; }
            if (pair[1].equalsIgnoreCase(tag)) { opponent = pair[0]; break; }
        }
        if (fights != null && opponent != null) {
            fights.cancelLive(admin, tag, opponent);
        }
        // Remove from bracket
        bracket.removeIf(pair -> pair[0].equalsIgnoreCase(tag) || pair[1].equalsIgnoreCase(tag));
        registeredClans.remove(tag);
        fightSlates.remove(tag);

        admin.sendMessage(PREFIX + " §e§l" + clanTag.toUpperCase() + " §7forfeited and removed from the bracket.");
        broadcastAll(PREFIX + " §c§l" + clanTag.toUpperCase()
                + " §7has been §cforfeited §7from the Team War Series.");

        if (opponent != null) {
            // Award bye win
            bracketWins.put(opponent, bracketWins.getOrDefault(opponent, 0) + 1);
            seasonPoints.put(opponent, seasonPoints.getOrDefault(opponent, 0) + POINTS_PER_WIN);
            awardClanPoints(opponent, POINTS_PER_WIN, "clanwar-win");
            broadcastAll(PREFIX + " §e§l" + opponent.toUpperCase()
                    + " §7receives a BYE — §a+" + POINTS_PER_WIN + " Team Points");
        }
        checkBracketProgress(admin);
    }

    /**
     * Record a match win and optionally advance the bracket.
     */
    public void reportMatchWin(String winnerTag, String loserTag, CommandSender admin) {
        if (state == CWState.PAUSED) {
            admin.sendMessage(PREFIX + " §cTeam War is paused. Resume first.");
            return;
        }
        if (state != CWState.BRACKET_READY && state != CWState.RUNNING) {
            admin.sendMessage(PREFIX + " §cNo active bracket.");
            return;
        }
        state = CWState.RUNNING;
        String w = winnerTag.toLowerCase(), l = loserTag.toLowerCase();
        if (!registeredClans.containsKey(w)) {
            admin.sendMessage(PREFIX + " §cWinner team §e" + winnerTag + " §cnot found in bracket.");
            return;
        }
        if (!registeredClans.containsKey(l)) {
            admin.sendMessage(PREFIX + " §cLoser team §e" + loserTag + " §cnot found in bracket.");
            return;
        }
        if (!hasBracketMatch(w, l)) {
            admin.sendMessage(PREFIX + " §cThat match is not in the current bracket.");
            return;
        }
        if (fights != null) {
            fights.dismissLive(w, l);
        }

        bracketWins.put(w, bracketWins.getOrDefault(w, 0) + 1);
        seasonPoints.put(w, seasonPoints.getOrDefault(w, 0) + POINTS_PER_WIN);
        awardClanPoints(w, POINTS_PER_WIN, "clanwar-win");

        Bukkit.broadcastMessage(HEADER);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("  §6§lTEAM WAR RESULT §8— §7Round " + currentRound);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("  §a§l✔  " + winnerTag.toUpperCase() + " §7advances! §8(+" + POINTS_PER_WIN + " Team Points)");
        Bukkit.broadcastMessage("  §c§l✖  " + loserTag.toUpperCase() + " §7is eliminated.");
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(HEADER);

        for (Player p : Bukkit.getOnlinePlayers())
            p.playSound(p.getLocation(), Sound.FIREWORK_BLAST, 0.7f, 1.2f);

        // Remove loser
        registeredClans.remove(l);
        bracket.removeIf(pair ->
                (pair[0].equalsIgnoreCase(w) && pair[1].equalsIgnoreCase(l)) ||
                (pair[0].equalsIgnoreCase(l) && pair[1].equalsIgnoreCase(w)));

        admin.sendMessage(PREFIX + " §7Win recorded: §e" + winnerTag.toUpperCase()
                + " §7def. §c" + loserTag.toUpperCase() + " §8| Remaining in bracket: "
                + registeredClans.size());
        checkBracketProgress(admin);
    }

    /**
     * Manually advance to the next bracket round (e.g., after all matches in current round complete).
     */
    public void advanceRound(CommandSender admin) {
        if (state != CWState.RUNNING && state != CWState.BRACKET_READY) {
            admin.sendMessage(PREFIX + " §cCannot advance round in state: " + state.name());
            return;
        }
        if (bracket.isEmpty() && registeredClans.size() >= 2) {
            currentRound++;
            buildNewRound(new ArrayList<>(registeredClans.keySet()), admin);
            admin.sendMessage(PREFIX + " §7Advanced to Round §e" + currentRound
                    + " §7with §e" + registeredClans.size() + " §7teams.");
        } else if (!bracket.isEmpty()) {
            admin.sendMessage(PREFIX + " §cThere are still §e" + bracket.size()
                    + " §cmatches pending in Round " + currentRound + ".");
        } else {
            admin.sendMessage(PREFIX + " §cNot enough teams remaining to advance.");
        }
    }

    /**
     * End the season, announce champion, award points, print leaderboard.
     */
    public void endSeason(String championTag, CommandSender admin) {
        if (fights != null) fights.cancelAll("Season ended");
        state = CWState.ENDED;
        fightSlates.clear();

        if (championTag != null) {
            awardClanPoints(championTag, POINTS_CHAMPION, "clanwar-champion");
            seasonPoints.put(championTag.toLowerCase(),
                    seasonPoints.getOrDefault(championTag.toLowerCase(), 0) + POINTS_CHAMPION);
        }

        // Sorted standings for podium display
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(seasonPoints.entrySet());
        sorted.sort(Map.Entry.<String, Integer>comparingByValue().reversed());

        Bukkit.broadcastMessage(HEADER);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("        §6§l★  A P E X  C L A N  W A R  —  S E A S O N  E N D");
        Bukkit.broadcastMessage("");
        if (championTag != null) {
            Bukkit.broadcastMessage("  §e§l            ⚔  CHAMPIONS:  " + championTag.toUpperCase() + "  ⚔");
            Bukkit.broadcastMessage("");
        }
        Bukkit.broadcastMessage("  §7Season: §f" + seasonName + "  §8|  §7Prize: §f§l" + prizeInfo);
        Bukkit.broadcastMessage("  §7" + prizeDetails);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("  §6§lFINAL STANDINGS:");
        int rank = 1;
        for (Map.Entry<String, Integer> e : sorted) {
            if (rank > 5) break;
            String medal = rank == 1 ? "§6§l🥇" : rank == 2 ? "§7§l🥈" : rank == 3 ? "§c§l🥉" : "§8 #" + rank;
            Bukkit.broadcastMessage("   " + medal + " §f" + e.getKey().toUpperCase()
                    + " §8— §e" + e.getValue() + " pts");
            rank++;
        }
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(HEADER);

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.FIREWORK_LAUNCH, 1f, 1f);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 0.8f);
        }

        if (admin != null) {
            admin.sendMessage(PREFIX + " §7Season ended. Saved to config.");
        }
        saveSeasonData();
    }

    // ── Internal bracket logic ─────────────────────────────────────────────────

    private void buildNewRound(List<String> clans, CommandSender admin) {
        Collections.shuffle(clans);
        bracket.clear();
        for (int i = 0; i < clans.size(); i += 2) {
            if (i + 1 < clans.size()) {
                bracket.add(new String[]{clans.get(i), clans.get(i + 1)});
            } else {
                // Odd clan out → automatic bye
                bracketWins.put(clans.get(i), bracketWins.getOrDefault(clans.get(i), 0) + 1);
                if (admin != null)
                    admin.sendMessage(PREFIX + " §7BYE auto-awarded to: §e" + clans.get(i).toUpperCase());
                broadcastAll(PREFIX + " §e" + clans.get(i).toUpperCase()
                        + " §7receives a §fBYE §7for Round " + currentRound + ".");
            }
        }
        broadcastBracket();
    }

    private void checkBracketProgress(CommandSender admin) {
        if (registeredClans.size() <= 1) {
            String champion = registeredClans.isEmpty() ? null
                    : registeredClans.keySet().iterator().next();
            endSeason(champion, admin);
            return;
        }
        // If current round's bracket is exhausted, announce next round is ready
        if (bracket.isEmpty()) {
            admin.sendMessage(PREFIX + " §7Round §e" + currentRound
                    + " §7complete. §e" + registeredClans.size()
                    + " §7teams remaining. Use §f/cw advance §7to begin Round "
                    + (currentRound + 1) + ".");
        }
    }

    private void broadcastBracket() {
        Bukkit.broadcastMessage(HEADER);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("   §6§l⚔  " + seasonName.toUpperCase()
                + " §8— §e§lROUND " + currentRound + " BRACKET");
        Bukkit.broadcastMessage("");
        for (int i = 0; i < bracket.size(); i++) {
            String[] m = bracket.get(i);
            Bukkit.broadcastMessage("   §7Match " + (i + 1) + ":  §e§l" + m[0].toUpperCase()
                    + "  §7vs  §6§l" + m[1].toUpperCase());
        }
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage("  §7Prize: §f§l" + prizeInfo);
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(HEADER);
        for (Player p : Bukkit.getOnlinePlayers())
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
    }

    // ── Season leaderboard ─────────────────────────────────────────────────────

    public void sendLeaderboard(CommandSender sender, int limit) {
        sender.sendMessage(HEADER);
        sender.sendMessage("  §6§l⚔  " + seasonName + " §8— §eSeason Standings");
        sender.sendMessage("");
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(seasonPoints.entrySet());
        sorted.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
        int rank = 1;
        for (Map.Entry<String, Integer> e : sorted) {
            if (rank > limit) break;
            String prefix = rank == 1 ? "§6§l#1 " : rank == 2 ? "§7§l#2 " : rank == 3 ? "§c§l#3 " : "§8#" + rank + " ";
            sender.sendMessage("  " + prefix + "§f" + e.getKey().toUpperCase() + " §8— §e" + e.getValue() + " pts");
            rank++;
        }
        if (sorted.isEmpty()) sender.sendMessage("  §7No season data yet.");
        sender.sendMessage("");
        sender.sendMessage("  §7Prize: §f§l" + prizeInfo);
        sender.sendMessage(HEADER);
    }

    // ── Persistence ──────────────────────────────────────────────────────────

    private void loadSeasonData() {
        if (!plugin.getConfig().isConfigurationSection("clanwar.season")) return;
        seasonName = plugin.getConfig().getString("clanwar.season.name", "Season 1");
        prizeInfo  = plugin.getConfig().getString("clanwar.season.prize", "$100 PayPal Prize + 500 Team Points");
        plugin.getConfig().getMapList("clanwar.season.points").forEach(row -> {
            if (row.containsKey("clan") && row.containsKey("pts")) {
                try {
                    seasonPoints.put(row.get("clan").toString().toLowerCase(),
                            Integer.parseInt(row.get("pts").toString()));
                } catch (NumberFormatException ignored) {}
            }
        });
    }

    private void saveSeasonData() {
        plugin.getConfig().set("clanwar.season.name", seasonName);
        plugin.getConfig().set("clanwar.season.prize", prizeInfo);
        List<Map<String, Object>> rows = new ArrayList<>();
        seasonPoints.forEach((clan, pts) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("clan", clan);
            row.put("pts", pts);
            rows.add(row);
        });
        plugin.getConfig().set("clanwar.season.points", rows);
        plugin.saveConfig();
    }

    /**
     * Full reset for a new map season: idle bracket state + remove persisted clanwar.season from config.
     */
    public void hardResetForNewMapSeason() {
        if (fights != null) fights.cancelAll("Map season reset");
        state = CWState.IDLE;
        preState = CWState.IDLE;
        teamSize = 5;
        seasonName = "Season 1";
        prizeInfo = "$100 PayPal Prize + 500 Team Points";
        prizeDetails = "Staff will contact the winning team via Discord.";
        activeKitId = DuelKitManager.OWN_ITEMS_ID;
        registeredClans.clear();
        fightSlates.clear();
        bracket.clear();
        bracketWins.clear();
        seasonPoints.clear();
        currentRound = 0;
        plugin.getConfig().set("clanwar.season", null);
        plugin.getConfig().set("clanwar.active-kit", activeKitId);
        plugin.saveConfig();
    }

    // ── Kit mode ──────────────────────────────────────────────────────────────

    public String getActiveKitId() {
        return activeKitId;
    }

    public String kitDisplayName() {
        if (plugin.getDuelKitManager() == null) return activeKitId;
        return plugin.getDuelKitManager().getDisplayName(activeKitId);
    }

    public void setKit(String kitId, CommandSender admin) {
        if (plugin.getDuelKitManager() == null || !plugin.getDuelKitManager().isValidKit(kitId)) {
            admin.sendMessage(PREFIX + " §cUnknown kit. Use §eown_items §cor a Kit Editor id.");
            return;
        }
        this.activeKitId = plugin.getDuelKitManager().normalizeId(kitId);
        plugin.getConfig().set("clanwar.active-kit", activeKitId);
        plugin.saveConfig();
        admin.sendMessage(PREFIX + " §7Fight kit set to §f" + kitDisplayName() + "§7.");
        broadcastAll(PREFIX + " §7Season kit: §f" + kitDisplayName());
    }

    public void cycleKit(CommandSender admin) {
        List<String> ids = new ArrayList<String>();
        ids.add(DuelKitManager.OWN_ITEMS_ID);
        if (plugin.getDuelKitManager() != null) {
            ids.addAll(plugin.getDuelKitManager().getSelectableKitIds());
        }
        int idx = 0;
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i).equalsIgnoreCase(activeKitId)) {
                idx = (i + 1) % ids.size();
                break;
            }
        }
        setKit(ids.get(idx), admin);
    }

    private void loadActiveKitFromConfig() {
        String raw = plugin.getConfig().getString("clanwar.active-kit", DuelKitManager.OWN_ITEMS_ID);
        if (plugin.getDuelKitManager() != null && plugin.getDuelKitManager().isValidKit(raw)) {
            activeKitId = plugin.getDuelKitManager().normalizeId(raw);
        } else {
            activeKitId = DuelKitManager.OWN_ITEMS_ID;
        }
    }

    // ── Fight roster / slate ──────────────────────────────────────────────────

    public void markRunning() {
        if (state == CWState.BRACKET_READY) state = CWState.RUNNING;
    }

    public boolean hasBracketMatch(String tagA, String tagB) {
        if (tagA == null || tagB == null) return false;
        for (String[] pair : bracket) {
            if (pair[0].equalsIgnoreCase(tagA) && pair[1].equalsIgnoreCase(tagB)) return true;
            if (pair[0].equalsIgnoreCase(tagB) && pair[1].equalsIgnoreCase(tagA)) return true;
        }
        return false;
    }

    /**
     * Captain locks the next fight slate. With no names: first {@code teamSize} online roster.
     * With names: exactly {@code teamSize} online registered members.
     */
    public void setFightReady(Player captain, String[] playerNames) {
        Clan clan = plugin.getClanManager().getClanByPlayer(captain);
        if (clan == null) {
            captain.sendMessage(PREFIX + " §cYou are not on a team.");
            return;
        }
        if (!clan.isLeader(captain.getUniqueId())) {
            captain.sendMessage(PREFIX + " §cOnly the team leader can lock the fight slate.");
            return;
        }
        String tag = clan.getName().toLowerCase(Locale.ROOT);
        List<UUID> registered = registeredClans.get(tag);
        if (registered == null) {
            captain.sendMessage(PREFIX + " §cYour team is not registered for this war.");
            return;
        }
        if (state != CWState.BRACKET_READY && state != CWState.RUNNING) {
            captain.sendMessage(PREFIX + " §cNo active bracket.");
            return;
        }

        LinkedHashSet<UUID> slate = new LinkedHashSet<UUID>();
        if (playerNames == null || playerNames.length == 0) {
            for (UUID id : registered) {
                if (slate.size() >= teamSize) break;
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) slate.add(id);
            }
        } else {
            for (String name : playerNames) {
                Player p = Bukkit.getPlayerExact(name);
                if (p == null || !p.isOnline()) {
                    captain.sendMessage(PREFIX + " §cPlayer §e" + name + " §cis not online.");
                    return;
                }
                if (!registered.contains(p.getUniqueId())) {
                    captain.sendMessage(PREFIX + " §e" + p.getName() + " §cis not on the war roster.");
                    return;
                }
                slate.add(p.getUniqueId());
            }
        }
        if (slate.size() != teamSize) {
            captain.sendMessage(PREFIX + " §cNeed exactly §e" + teamSize
                    + " §conline fighters. Locked: §f" + slate.size() + "§c.");
            return;
        }
        fightSlates.put(tag, slate);
        StringBuilder names = new StringBuilder();
        for (UUID id : slate) {
            Player p = Bukkit.getPlayer(id);
            if (names.length() > 0) names.append("§7, ");
            names.append("§f").append(p != null ? p.getName() : id.toString().substring(0, 8));
        }
        captain.sendMessage(PREFIX + " §aFight slate locked §8(" + teamSize + ")§7: " + names);
        for (UUID id : slate) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline() && !p.equals(captain)) {
                p.sendMessage(PREFIX + " §7You're on the fight slate for §e" + clan.getName().toUpperCase() + "§7.");
            }
        }
    }

    public List<UUID> resolveFightRoster(String tag) {
        String key = tag.toLowerCase(Locale.ROOT);
        LinkedHashSet<UUID> slate = fightSlates.get(key);
        if (slate != null && !slate.isEmpty()) {
            return new ArrayList<UUID>(slate);
        }
        List<UUID> registered = registeredClans.get(key);
        List<UUID> out = new ArrayList<UUID>();
        if (registered == null) return out;
        for (UUID id : registered) {
            if (out.size() >= teamSize) break;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) out.add(id);
        }
        return out;
    }

    /**
     * @return color-coded block reason, or null if OK
     */
    public String validateFightRoster(String tag, List<UUID> roster) {
        String key = tag.toLowerCase(Locale.ROOT);
        List<UUID> registered = registeredClans.get(key);
        if (registered == null) return "&c" + tag.toUpperCase() + " is not registered.";
        if (roster == null || roster.size() != teamSize) {
            return "&c" + tag.toUpperCase() + " needs exactly &e" + teamSize
                    + " &conline fighters (&f" + (roster == null ? 0 : roster.size()) + "&c).";
        }
        for (UUID id : roster) {
            if (!registered.contains(id)) {
                return "&cFight slate has a player not on " + tag.toUpperCase() + "'s roster.";
            }
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) {
                return "&c" + tag.toUpperCase() + " slate is not fully online.";
            }
        }
        return null;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void awardClanPoints(String clanTag, int pts, String source) {
        Clan clan = plugin.getClanManager().getClanByName(clanTag);
        if (clan != null) {
            plugin.getClanManager().modifyCompetitivePoints(clan, pts, false, source, "system", "Team War Series");
        }
    }

    private void broadcastAll(String msg) { Bukkit.broadcastMessage(msg); }

    public void setPrizeInfo(String prize) { this.prizeInfo = prize; }

    // ── Getters ───────────────────────────────────────────────────────────────

    public CWState getState()                           { return state; }
    public String getSeasonName()                       { return seasonName; }
    public int getTeamSize()                            { return teamSize; }
    public String getPrizeInfo()                        { return prizeInfo; }
    public int getCurrentRound()                        { return currentRound; }
    public Map<String, List<UUID>> getRegisteredClans() { return registeredClans; }
    public List<String[]> getBracket()                  { return bracket; }
    public Map<String, Integer> getSeasonPoints()       { return seasonPoints; }
    public Map<String, Integer> getBracketWins()        { return bracketWins; }
}
