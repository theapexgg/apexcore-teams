package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.StackableItemUtil;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class ChatGameManager implements Listener {

    private final ApexCore plugin;

    private final AtomicBoolean activeGame              = new AtomicBoolean(false);
    private final AtomicReference<GameType> currentGame = new AtomicReference<>(null);
    private final AtomicReference<List<String>> currentAnswers = new AtomicReference<>(Collections.emptyList());
    private final AtomicBoolean isCaseSensitive         = new AtomicBoolean(false);
    private final AtomicReference<RewardTier> currentReward    = new AtomicReference<>(null);
    private final AtomicLong lastGameTime               = new AtomicLong(0L);

    private final AtomicReference<UUID> currentStreakHolder = new AtomicReference<>(null);
    private final AtomicInteger currentStreakCount          = new AtomicInteger(0);

    private BukkitTask schedulerTask;
    private BukkitTask timeoutTask;

    // ── Layout ────────────────────────────────────────────────────────────────
    // Blank lines separate blocks (no strikethrough rails — matches arena chat tone).
    private static final String INDENT   = "  ";

    // ── Words (unscramble — KitPvP / 1.8 flavour, one token each) ─────────────
    private static final String[] WORDS = {
            "Blockhit", "Strafing", "Knockback", "Velocity", "Combo",
            "Rodspam", "Pearl", "Quickdrop", "Gapple", "Rekit",
            "Outpost", "Warzone", "Bounty", "Duel", "Tournament",
            "Killstreak", "Leaderboard", "StatTrak", "Supply", "Envoy",
            "Sharpness", "Protection", "Feather", "Blaze", "Sugar",
            "Strength", "Resistance", "Regeneration", "Slowness", "Poison",
            "Fisherman", "Backpedal", "Skybridge", "Crit", "Sprint"
    };

    // ── Math (mental math — no calculators needed) ─────────────────────────────
    private static final String[][] MATH_QUESTIONS = {
            {"7 x 8", "56"},
            {"144 / 12", "12"},
            {"15 + 37", "52"},
            {"100 - 63", "37"},
            {"9^2", "81"},
            {"13 x 7", "91"},
            {"256 / 16", "16"},
            {"sqrt(169)", "13"},
            {"8^3", "512"},
            {"(12 + 8) x 5", "100"},
            {"200 - 87", "113"},
            {"18 x 6", "108"},
            {"3^3 + 4^2", "43"},
            {"(100 / 4) + 15", "40"},
            {"7 x 7 - 7", "42"},
            {"11 x 11", "121"},
            {"2^10", "1024"},
            {"50% of 240", "120"},
            {"17 + 28 + 5", "50"},
            {"999 - 333", "666"},
            {"25 x 4", "100"},
            {"14 x 5 - 10", "60"},
    };

    // ── Trivia (short typed answers; 1.8 PvP + Minecraft + server culture) ────
    private final Map<String, List<String>> TRIVIA_QUESTIONS;

    public ChatGameManager(ApexCore plugin) {
        this.plugin = plugin;

        Map<String, List<String>> t = new LinkedHashMap<>();

        // ── 1.8 combat & movement ───────────────────────────────────────────
        t.put("Sprint-tap to reset KB — usually called what tap?", Arrays.asList("w-tap", "wtap", "w tap"));
        t.put("Stop sprint right before a hit lands — that's a what-tap?", Arrays.asList("s-tap", "stap", "s tap"));
        t.put("Hitting while falling for bonus damage = landing a what?", Arrays.asList("crit", "crits", "critical", "criticals"));
        t.put("Vanilla 1.8: max Sharpness level on a sword?", Arrays.asList("5", "five"));
        t.put("Vanilla: max Protection level on armour?", Arrays.asList("4", "four"));
        t.put("Normal golden apple: Regeneration tier — I or II?", Arrays.asList("ii", "2", "two", "regen ii", "regen 2"));
        t.put("What throwable teleports you on landing?", Arrays.asList("ender pearl", "pearl"));
        t.put("Rod pull + melee — the rod is a what rod?", Arrays.asList("fishing", "fish"));
        t.put("Knockback sends you which way from the attacker?", Arrays.asList("away", "back", "backwards"));
        t.put("True or false chat: In vanilla 1.8, axes deal more raw damage than swords.", Arrays.asList("true", "t", "yes"));

        // ── World / items (still 1.8-accurate) ───────────────────────────────
        t.put("Nether bed click = instant boom. One word: what block?", Arrays.asList("bed", "beds"));
        t.put("Hardest natural block to mine in vanilla survival?", Arrays.asList("obsidian"));
        t.put("Default full health = how many half-hearts (number only)?", Arrays.asList("20", "twenty"));
        t.put("Which mob type drops ender pearls?", Arrays.asList("enderman", "endermen"));
        t.put("Classic branch-mining diamond layer — Y equals?", Arrays.asList("11", "12"));
        t.put("TNT is mainly made of sand and what?", Arrays.asList("gunpowder", "gun powder", "gp"));
        t.put("Enchant table needs lapis + what book item?", Arrays.asList("book", "books"));

        // ── Kit / server vocabulary (generic KitPvP, not other networks' IP) ─
        t.put("Three letters: timed hill control event.", Arrays.asList("koth"));
        t.put("Team-held capture sites on many Kit servers = ?", Arrays.asList("outpost", "outposts"));
        t.put("Price on a player's head = a ?", Arrays.asList("bounty"));
        t.put("1v1 arena queue — often just called a ?", Arrays.asList("duel"));
        t.put("After a death, grabbing a fresh kit is called a ?", Arrays.asList("rekit", "re-kit"));
        t.put("Chat + first correct wins these = ? games (one word).", Arrays.asList("chat"));
        t.put("Team shared storage GUI — one word.", Arrays.asList("vault"));
        t.put("Track kills on a weapon cosmetic — ?", Arrays.asList("stattrak", "stat trak"));

        // ── Chat / culture ────────────────────────────────────────────────────
        t.put("'GG' in chat means?", Arrays.asList("good game", "gg"));
        t.put("'AFK' means?", Arrays.asList("away from keyboard", "afk"));
        t.put("Opposite of buff — a negative effect is a ?", Arrays.asList("debuff"));
        t.put("When staff view someone's inv silently, common command (no slash).", Arrays.asList("invsee"));

        // ── Trickier but fair ─────────────────────────────────────────────────
        t.put("How many hearts is 20 HP? (number)", Arrays.asList("10", "ten"));
        t.put("Map control point that buffs your team while held — ?", Arrays.asList("outpost"));
        t.put("Snowball or egg in a duel — usually used for?", Arrays.asList("knockback", "kb", "combo"));

        this.TRIVIA_QUESTIONS = Collections.unmodifiableMap(t);

        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        startScheduler();
    }

    // ── Scheduler ─────────────────────────────────────────────────────────────

    private void startScheduler() {
        this.schedulerTask = new BukkitRunnable() {
            @Override public void run() {
                if (!plugin.isEnabled()) { cancel(); return; }
                if (activeGame.get()) return;
                int online = Bukkit.getOnlinePlayers().size();
                long timeSinceLast = System.currentTimeMillis() - lastGameTime.get();
                long interval = (online > 10) ? 600_000L : 1_200_000L;
                if (timeSinceLast >= interval) startRandomGame();
            }
        }.runTaskTimer(plugin, 1200L, 1200L);
    }

    public void shutdown() {
        if (schedulerTask != null) schedulerTask.cancel();
        if (timeoutTask   != null) timeoutTask.cancel();
        stopGame(false);
        currentStreakHolder.set(null);
        currentStreakCount.set(0);
    }

    // ── Start game ────────────────────────────────────────────────────────────

    public void startRandomGame() {
        if (!plugin.isEnabled() || !activeGame.compareAndSet(false, true)) return;

        GameType[] types = GameType.values();
        GameType gameType = types[ThreadLocalRandom.current().nextInt(types.length)];
        currentGame.set(gameType);
        isCaseSensitive.set(false);
        lastGameTime.set(System.currentTimeMillis());

        String questionLine;
        String answerForClick = "";
        boolean clickable = false;

        switch (gameType) {
            case UNSCRAMBLE: {
                String word = WORDS[ThreadLocalRandom.current().nextInt(WORDS.length)];
                currentAnswers.set(Collections.singletonList(word.toLowerCase()));
                questionLine  = cc(INDENT + "&7Unscramble: &e&l" + shuffleString(word).toUpperCase());
                answerForClick = word;
                clickable      = true;
                break;
            }
            case TYPE: {
                String code = generateRandomString(10);
                currentAnswers.set(Collections.singletonList(code));
                isCaseSensitive.set(true);
                questionLine = cc(INDENT + "&7Type exactly: &e&l" + code);
                break;
            }
            case MATH: {
                String[] entry = MATH_QUESTIONS[ThreadLocalRandom.current().nextInt(MATH_QUESTIONS.length)];
                currentAnswers.set(Collections.singletonList(entry[1]));
                questionLine = cc(INDENT + "&7Solve: &e&l" + entry[0] + " &8= &e&l?");
                break;
            }
            case TRIVIA: default: {
                List<String> keys = new ArrayList<>(TRIVIA_QUESTIONS.keySet());
                String q = keys.get(ThreadLocalRandom.current().nextInt(keys.size()));
                currentAnswers.set(TRIVIA_QUESTIONS.get(q));
                questionLine = cc(INDENT + "&7" + q);
                break;
            }
        }

        currentReward.set(generateRandomReward());
        RewardTier reward = currentReward.get();

        // ── Broadcast ─────────────────────────────────────────────────────────
        broadcast("");
        broadcast(cc(INDENT + "&e&l" + gameTypeTag(gameType)));
        broadcast(cc(INDENT + "&7Prize &8» ")
                + rewardWithClanPointsColored(reward, getChatGameClanPoints(1)));
        broadcast("");

        // Question line — legacy colors must use fromLegacyText (raw TextComponent breaks §).
        BaseComponent[] questionParts = TextComponent.fromLegacyText(questionLine);
        if (clickable) {
            for (BaseComponent part : questionParts) {
                part.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        new ComponentBuilder(ChatColor.YELLOW + "Click to paste into chat!").create()));
                part.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, answerForClick));
            }
        } else if (gameType == GameType.TYPE) {
            for (BaseComponent part : questionParts) {
                part.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        new ComponentBuilder(ChatColor.RED + "You must type this manually!").create()));
            }
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.spigot().sendMessage(questionParts);
        }

        broadcast("");
        broadcast(cc(INDENT + "&830s"));
        broadcast("");

        playSoundGlobally(Sound.NOTE_PLING, 1f, 1.5f);

        // ── Timeout ───────────────────────────────────────────────────────────
        timeoutTask = new BukkitRunnable() {
            @Override public void run() {
                if (!plugin.isEnabled() || !activeGame.compareAndSet(true, false)) return;
                String ans = currentAnswers.get().isEmpty() ? "?" : currentAnswers.get().get(0);

                broadcast("");
                broadcast(cc(INDENT + "&c&lTime's up"));
                broadcast(cc(INDENT + "&7Answer &8» &f" + ans));
                broadcast("");

                stopGame(true);
            }
        }.runTaskLater(plugin, 600L);
    }

    // ── Chat listener ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!activeGame.get()) return;

        List<String> answers = currentAnswers.get();
        if (answers.isEmpty()) return;

        String msg = ChatColor.stripColor(event.getMessage()).trim();
        boolean sensitive = isCaseSensitive.get();
        boolean matched = false;

        for (String ans : answers) {
            if (sensitive ? msg.equals(ans) : msg.equalsIgnoreCase(ans)) {
                matched = true; break;
            }
        }

        if (matched && activeGame.compareAndSet(true, false)) {
            event.setCancelled(true);
            long winTime = System.currentTimeMillis();
            Player winner = event.getPlayer();
            Bukkit.getScheduler().runTask(plugin, () -> processWinSync(winner, winTime));
        }
    }

    // ── Win processing ────────────────────────────────────────────────────────

    private void processWinSync(Player winner, long winTime) {
        if (winner == null || !winner.isOnline()) { stopGame(true); return; }

        stopGame(false);

        UUID id = winner.getUniqueId();
        int streak;
        if (id.equals(currentStreakHolder.get())) {
            streak = currentStreakCount.incrementAndGet();
        } else {
            currentStreakHolder.set(id);
            currentStreakCount.set(1);
            streak = 1;
        }

        RewardTier baseReward  = currentReward.get();
        RewardTier finalReward = (streak >= 2) ? upgradeReward(baseReward) : baseReward;

        double seconds = (winTime - lastGameTime.get()) / 1000.0;
        String timeStr = String.format("%.2f", seconds);

        giveReward(winner, finalReward);
        int progressionXp = plugin.getConfig().getInt("progression-xp.chat-game-win", 50);
        plugin.getPlayerDataManager().addProgressionXp(winner, progressionXp);

        double clanPoints = getChatGameClanPoints(streak);
        try {
            plugin.getClanManager().awardClanPoints(winner, clanPoints, true, false, "chat-game");
        } catch (Exception ignored) {}

        // Streak line — only shown if streak >= 2
        String streakLine = "";
        if (streak == 2) streakLine = cc(INDENT + "&7Streak &8» &e" + streak + "x");
        else if (streak == 3) streakLine = cc(INDENT + "&7Streak &8» &6" + streak + "x");
        else if (streak >= 4) streakLine = cc(INDENT + "&7Streak &8» &c" + streak + "x");

        broadcast("");
        broadcast(cc(INDENT + "&a&l" + winner.getName() + " &8» &f" + timeStr + "s"));
        broadcast(cc(INDENT + "&7Prize &8» ") + rewardWithClanPointsColored(finalReward, clanPoints));
        if (!streakLine.isEmpty()) broadcast(streakLine);
        broadcast("");

        winner.playSound(winner.getLocation(), Sound.LEVEL_UP, 1f, 1.8f);
    }

    // ── Reward logic ──────────────────────────────────────────────────────────

    private RewardTier upgradeReward(RewardTier base) {
        switch (base) {
            case MONEY_SMALL:  return RewardTier.MONEY_MEDIUM;
            case MONEY_MEDIUM: return RewardTier.MONEY_LARGE;
            case BOOK_COMMON:  return RewardTier.BOOK_RARE;
            default:           return base;
        }
    }

    private void giveReward(Player p, RewardTier reward) {
        ItemManager im = plugin.getItemManager();
        ItemStack item = null;

        switch (reward) {
            case MONEY_SMALL:   plugin.getEconomyManager().deposit(p, 250);  break;
            case MONEY_MEDIUM:  plugin.getEconomyManager().deposit(p, 500);  break;
            case MONEY_LARGE:   plugin.getEconomyManager().deposit(p, 1000); break;
            case BOOK_COMMON:   item = im.getMysteryBook("Common");           break;
            case BOOK_RARE:     item = im.getMysteryBook("Rare");             break;
            case SUPPLY_SIGNAL: item = im.getSupplySignal();                  break;
            case XP_BOTTLE:
                StackableItemUtil.giveToPlayer(p, StackableItemUtil.createVanillaStack(Material.EXP_BOTTLE, 64));
                break;
            case STATTRAK:      item = im.getStatTrak();                      break;
        }

        if (item != null) {
            if (p.getInventory().firstEmpty() != -1) {
                p.getInventory().addItem(item);
            } else {
                p.getWorld().dropItemNaturally(p.getLocation(), item);
                p.sendMessage(cc("&cInventory full - reward dropped at your feet."));
            }
        }
    }

    private RewardTier generateRandomReward() {
        double roll = ThreadLocalRandom.current().nextDouble();
        if (roll < 0.35) return RewardTier.MONEY_SMALL;
        if (roll < 0.60) return RewardTier.MONEY_MEDIUM;
        if (roll < 0.75) return RewardTier.XP_BOTTLE;
        if (roll < 0.85) return RewardTier.BOOK_COMMON;
        if (roll < 0.92) return RewardTier.MONEY_LARGE;
        if (roll < 0.97) return RewardTier.BOOK_RARE;
        if (roll < 0.99) return RewardTier.STATTRAK;
        return RewardTier.SUPPLY_SIGNAL;
    }

    // ── UX helpers ────────────────────────────────────────────────────────────

    private double getChatGameClanPoints(int streak) {
        double base = plugin.getClanManager().getConfiguredClanPoints("chat-game-win");
        if (base <= 0) base = 50;
        if (streak < 3) return base;
        double streakBonus = plugin.getClanManager().getConfiguredClanPoints("chat-game-win-streak");
        return streakBonus > 0 ? streakBonus : base * 2;
    }

    private String rewardColored(RewardTier tier) {
        switch (tier) {
            case MONEY_SMALL:   return cc("&f"    + tier.displayName);
            case MONEY_MEDIUM:  return cc("&a"    + tier.displayName);
            case MONEY_LARGE:   return cc("&a&l"  + tier.displayName);
            case XP_BOTTLE:     return cc("&b"    + tier.displayName);
            case BOOK_COMMON:   return cc("&7"    + tier.displayName);
            case BOOK_RARE:     return cc("&d"    + tier.displayName);
            case STATTRAK:      return cc("&e&l"  + tier.displayName);
            case SUPPLY_SIGNAL: return cc("&6&l"  + tier.displayName);
            default:            return tier.displayName;
        }
    }

    private String rewardWithClanPointsColored(RewardTier tier, double clanPoints) {
        return rewardColored(tier)
                + cc(" &8+ &a" + ClanManager.formatClanPoints(clanPoints) + " Team Points");
    }

    private String gameTypeTag(GameType type) {
        switch (type) {
            case UNSCRAMBLE: return "Unscramble";
            case TYPE:       return "Type it";
            case MATH:       return "Math";
            case TRIVIA:     return "Trivia";
            default:         return "Game";
        }
    }

    private void stopGame(boolean resetFlag) {
        if (resetFlag) activeGame.set(false);
        currentGame.set(null);
        currentAnswers.set(Collections.emptyList());
        if (timeoutTask != null) { timeoutTask.cancel(); timeoutTask = null; }
    }

    private void broadcast(String msg) {
        Bukkit.broadcastMessage(msg);
    }

    private void playSoundGlobally(Sound sound, float vol, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), sound, vol, pitch);
    }

    private String shuffleString(String input) {
        List<String> chars = Arrays.asList(input.split(""));
        Collections.shuffle(chars);
        StringBuilder sb = new StringBuilder();
        for (String c : chars) sb.append(c);
        String result = sb.toString();
        return result.equalsIgnoreCase(input) && input.length() > 1
                ? new StringBuilder(input).reverse().toString() : result;
    }

    private String generateRandomString(int length) {
        char[] pool = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
        char[] result = new char[length];
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < length; i++) result[i] = pool[r.nextInt(pool.length)];
        return new String(result);
    }

    private static String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    // ── Enums ─────────────────────────────────────────────────────────────────

    private enum GameType { UNSCRAMBLE, TYPE, MATH, TRIVIA }

    private enum RewardTier {
        MONEY_SMALL("$250"),
        MONEY_MEDIUM("$500"),
        MONEY_LARGE("$1,000"),
        BOOK_COMMON("Common Book"),
        BOOK_RARE("Rare Book"),
        SUPPLY_SIGNAL("Supply Signal"),
        XP_BOTTLE("64x XP Bottles"),
        STATTRAK("StatTrak Module");

        public final String displayName;
        RewardTier(String d) { this.displayName = d; }
    }
}
