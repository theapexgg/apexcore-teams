package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.utils.VanillaXpUtil;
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

/**
 * Periodic chat games (unscramble / type-race / math / trivia).
 * Questions stay short and KitPvP-native — no essay prompts.
 */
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

    // ── Words (unscramble — one token each) ───────────────────────────────────
    private static final String[] WORDS = {
            "Blockhit", "Strafing", "Knockback", "Velocity", "Combo",
            "Rodspam", "Pearl", "Quickdrop", "Gapple", "Rekit",
            "Outpost", "Warzone", "Bounty", "Duel", "Tournament",
            "Killstreak", "Leaderboard", "StatTrak", "Supply", "Envoy",
            "Sharpness", "Protection", "Blaze", "Sugar", "Strength",
            "Resistance", "Regeneration", "Poison", "Backpedal", "Crit",
            "Hardpoint", "Citadel", "Conquest", "Bloodbath", "Airdrop"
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

    // ── Trivia: short prompts, short answers ─────────────────────────────────
    private final Map<String, List<String>> TRIVIA_QUESTIONS;

    public ChatGameManager(ApexCore plugin) {
        this.plugin = plugin;

        Map<String, List<String>> t = new LinkedHashMap<>();

        // Combat / 1.8
        t.put("What tap resets your knockback mid-fight?", Arrays.asList("w-tap", "wtap", "w tap"));
        t.put("What tap cancels sprint right before a hit?", Arrays.asList("s-tap", "stap", "s tap"));
        t.put("Falling hit for bonus damage — what's it called?", Arrays.asList("crit", "crits", "critical", "criticals"));
        t.put("Max Sharpness on a vanilla sword?", Arrays.asList("5", "five"));
        t.put("Max Protection on vanilla armour?", Arrays.asList("4", "four"));
        t.put("Normal golden apple regen — I or II?", Arrays.asList("ii", "2", "two", "regen ii", "regen 2"));
        t.put("What item teleports you when it lands?", Arrays.asList("ender pearl", "pearl", "enderpearl"));
        t.put("Rod + sword combo — what kind of rod?", Arrays.asList("fishing", "fish", "fishing rod"));
        t.put("In 1.8, do axes hit harder than swords? (true/false)", Arrays.asList("true", "t", "yes"));
        t.put("How many hearts is full health?", Arrays.asList("10", "ten"));
        t.put("Full health in half-hearts?", Arrays.asList("20", "twenty"));

        // Minecraft basics (still fair in chat)
        t.put("Click a bed in the Nether — what happens? (one word)", Arrays.asList("explode", "explosion", "boom", "dies", "death"));
        t.put("Hardest natural block to mine?", Arrays.asList("obsidian"));
        t.put("Which mob drops ender pearls?", Arrays.asList("enderman", "endermen"));
        t.put("Classic diamond mining Y level?", Arrays.asList("11", "12"));
        t.put("TNT needs sand and what?", Arrays.asList("gunpowder", "gun powder", "gp"));
        t.put("Enchanting table fuel item?", Arrays.asList("lapis", "lapis lazuli", "lapislazuli"));
        t.put("God apple is which golden apple?", Arrays.asList("enchanted", "notch", "god", "egapple", "enchanted golden apple"));

        // Apex / KitPvP vocab
        t.put("Three letters: hold the hill.", Arrays.asList("koth"));
        t.put("Team capture pads that buff you?", Arrays.asList("outpost", "outposts"));
        t.put("Money on someone's head?", Arrays.asList("bounty"));
        t.put("1v1 arena fight?", Arrays.asList("duel", "duels"));
        t.put("Grab a new kit after dying?", Arrays.asList("rekit", "re-kit"));
        t.put("Team shared chest storage?", Arrays.asList("vault"));
        t.put("Kill counter on a weapon?", Arrays.asList("stattrak", "stat trak", "stat-trak"));
        t.put("Rotating capture zones event?", Arrays.asList("hardpoint"));
        t.put("Weekend hold event — one word?", Arrays.asList("citadel"));
        t.put("Most-damage warzone race?", Arrays.asList("bloodbath"));
        t.put("Caches that fall into warzone?", Arrays.asList("envoy", "supply", "supply cache", "supply caches"));
        t.put("Marked player everyone hunts?", Arrays.asList("target"));
        t.put("Spendable team currency?", Arrays.asList("tokens", "token", "team tokens"));
        t.put("Top Team scoreboard currency?", Arrays.asList("points", "team points", "cp", "clan points"));

        // Potions / kits
        t.put("Speed II potion brew base?", Arrays.asList("sugar"));
        t.put("Strength potion ingredient?", Arrays.asList("blaze powder", "blaze", "blazepowder"));
        t.put("Fire Resistance ingredient?", Arrays.asList("magma cream", "magma"));
        t.put("Invis potion needs fermented what?", Arrays.asList("spider eye", "eye"));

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

        String instructionLine;
        String promptLine;
        String hoverExtra;

        switch (gameType) {
            case UNSCRAMBLE: {
                String word = WORDS[ThreadLocalRandom.current().nextInt(WORDS.length)];
                currentAnswers.set(Collections.singletonList(word.toLowerCase()));
                instructionLine = "&7Unscramble this word";
                promptLine = "&e" + shuffleString(word).toUpperCase();
                hoverExtra = "&7Unscramble the word.\n&8First correct answer in chat wins.";
                break;
            }
            case TYPE: {
                String code = generateRandomString(10);
                currentAnswers.set(Collections.singletonList(code));
                isCaseSensitive.set(true);
                instructionLine = "&7Type this code";
                promptLine = "&e" + code;
                hoverExtra = "&7Type this code exactly (case-sensitive).";
                break;
            }
            case MATH: {
                String[] entry = MATH_QUESTIONS[ThreadLocalRandom.current().nextInt(MATH_QUESTIONS.length)];
                currentAnswers.set(Collections.singletonList(entry[1]));
                instructionLine = "&7Solve this";
                promptLine = "&e" + entry[0] + " &8= &e?";
                hoverExtra = "&7Solve it.\n&8Type the number in chat.";
                break;
            }
            case TRIVIA: default: {
                List<String> keys = new ArrayList<>(TRIVIA_QUESTIONS.keySet());
                String q = keys.get(ThreadLocalRandom.current().nextInt(keys.size()));
                currentAnswers.set(TRIVIA_QUESTIONS.get(q));
                instructionLine = "&7Answer this question";
                promptLine = "&e" + q;
                hoverExtra = "&7Short answer in chat.\n&8First correct wins.";
                break;
            }
        }

        currentReward.set(generateRandomReward());
        RewardTier reward = currentReward.get();
        double clanPts = getChatGameClanPoints(1);
        String typeTag = gameTypeTag(gameType);

        // Centered stack: type / instruction / prompt / timer — prize on hover.
        String hover = "&e&l" + typeTag + "\n\n"
                + hoverExtra + "\n\n"
                + "&7Prize: " + rewardColoredRaw(reward)
                + " &7+ &a" + ClanManager.formatClanPoints(clanPts) + " Team Points";

        BroadcastUtil.centeredStackHover(
                "&e&l" + typeTag,
                hover,
                instructionLine,
                promptLine,
                "&7You have 30 seconds"
        );

        playSoundGlobally(Sound.NOTE_PLING, 1f, 1.5f);

        timeoutTask = new BukkitRunnable() {
            @Override public void run() {
                if (!plugin.isEnabled() || !activeGame.compareAndSet(true, false)) return;
                String ans = currentAnswers.get().isEmpty() ? "?" : currentAnswers.get().get(0);

                BroadcastUtil.centeredStack(
                        "&c&lTime's Up",
                        "&7The answer was &f" + ans + "&7."
                );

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
        VanillaXpUtil.awardFromConfig(plugin, winner, "vanilla-xp.chat-game-win");

        double clanPoints = getChatGameClanPoints(streak);
        try {
            plugin.getClanManager().awardClanPoints(winner, clanPoints, true, false, "chat-game");
        } catch (Exception ignored) {}

        String streakBody = null;
        if (streak == 2) streakBody = "&7Streak: &e" + streak + "x";
        else if (streak == 3) streakBody = "&7Streak: &6" + streak + "x";
        else if (streak >= 4) streakBody = "&7Streak: &c" + streak + "x";

        BroadcastUtil.centeredStack(
                "&e&lChat Game",
                "&a" + winner.getName() + " &7won in &f" + timeStr + "s&7.",
                "&7Prize: " + rewardColoredRaw(finalReward)
                        + " &7+ &a" + ClanManager.formatClanPoints(clanPoints) + " Team Points",
                streakBody
        );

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
        if (roll < 0.93) return RewardTier.MONEY_LARGE;
        if (roll < 0.98) return RewardTier.BOOK_RARE;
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

    /** Ampersand-coded colour for prize text inside BroadcastUtil lines. */
    private String rewardColoredRaw(RewardTier tier) {
        switch (tier) {
            case MONEY_SMALL:   return "&f" + tier.displayName;
            case MONEY_MEDIUM:  return "&a" + tier.displayName;
            case MONEY_LARGE:   return "&a&l" + tier.displayName;
            case XP_BOTTLE:     return "&b" + tier.displayName;
            case BOOK_COMMON:   return "&7" + tier.displayName;
            case BOOK_RARE:     return "&d" + tier.displayName;
            case SUPPLY_SIGNAL: return "&6&l" + tier.displayName;
            default:            return "&f" + tier.displayName;
        }
    }

    private String gameTypeTag(GameType type) {
        switch (type) {
            case UNSCRAMBLE: return "Unscramble";
            case TYPE:       return "Type Race";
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
        XP_BOTTLE("64x XP Bottles");

        public final String displayName;
        RewardTier(String d) { this.displayName = d; }
    }
}
