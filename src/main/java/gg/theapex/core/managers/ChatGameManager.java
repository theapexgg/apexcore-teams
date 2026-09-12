package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Periodic chat games. Prompts stay short and KitPvP-native.
 * Answers are never the exact chat line — Lunar can click-copy a line.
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
            "Hardpoint", "Citadel", "Bloodbath", "Airdrop"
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

    // ── Sequence (next number — distinct from equation math) ───────────────────
    private static final String[][] SEQUENCE_QUESTIONS = {
            {"2, 4, 8, 16, ?", "32"},
            {"1, 1, 2, 3, 5, ?", "8"},
            {"5, 10, 15, 20, ?", "25"},
            {"10, 9, 8, 7, ?", "6"},
            {"1, 4, 9, 16, ?", "25"},
            {"3, 6, 12, 24, ?", "48"},
            {"1, 3, 5, 7, ?", "9"},
            {"8, 6, 4, 2, ?", "0"},
            {"11, 22, 33, 44, ?", "55"},
            {"64, 32, 16, 8, ?", "4"},
            {"2, 3, 5, 8, 12, ?", "17"},
            {"100, 90, 80, 70, ?", "60"},
            {"1, 2, 4, 7, 11, ?", "16"},
            {"9, 18, 27, 36, ?", "45"},
            {"81, 27, 9, 3, ?", "1"},
    };

    // ── Colors (Stroop): ink code + written word, then accepted ink names ─────
    private static final String[] INK_CODES = {
            "&c", "&a", "&e", "&b", "&9", "&d", "&6"
    };
    private static final String[] INK_WORDS = {
            "RED", "GREEN", "YELLOW", "AQUA", "BLUE", "PINK", "GOLD"
    };
    private static final String[][] INK_ANSWERS = {
            {"red"},
            {"green", "lime"},
            {"yellow"},
            {"aqua", "cyan"},
            {"blue"},
            {"pink", "purple", "magenta"},
            {"gold", "orange"},
    };

    private static final String[] NUMBER_WORDS = {
            "zero", "one", "two", "three", "four", "five",
            "six", "seven", "eight", "nine", "ten"
    };

    // question, correct, wrong, wrong, wrong — options shuffle each roll
    private static final String[][] CHOICE_QUESTIONS = {
            {"Capital of France?", "Paris", "London", "Rome", "Madrid"},
            {"Capital of Japan?", "Tokyo", "Seoul", "Beijing", "Osaka"},
            {"Capital of Italy?", "Rome", "Milan", "Venice", "Naples"},
            {"Capital of Spain?", "Madrid", "Barcelona", "Lisbon", "Seville"},
            {"Largest ocean?", "Pacific", "Atlantic", "Indian", "Arctic"},
            {"How many continents?", "7", "5", "6", "8"},
            {"Everest is on which continent?", "Asia", "Africa", "Europe", "Australia"},
            {"Which country looks like a boot?", "Italy", "Spain", "Greece", "Mexico"},
            {"The Nile is in which continent?", "Africa", "Asia", "Europe", "Australia"},
            {"Red Planet?", "Mars", "Venus", "Jupiter", "Mercury"},
            {"Biggest planet in our solar system?", "Jupiter", "Saturn", "Earth", "Neptune"},
            {"H2O is what?", "Water", "Oxygen", "Salt", "Acid"},
            {"Boiling point of water (C)?", "100", "90", "80", "212"},
            {"How many planets in our solar system?", "8", "9", "7", "10"},
            {"Earth's natural satellite?", "Moon", "Sun", "Mars", "Titan"},
            {"What organ pumps blood?", "Heart", "Lungs", "Liver", "Brain"},
            {"Sun rises in the...?", "East", "West", "North", "South"},
            {"How many minutes in an hour?", "60", "30", "100", "24"},
            {"How many hours in a day?", "24", "12", "30", "48"},
            {"How many sides on a hexagon?", "6", "5", "8", "4"},
            {"How many zeros in one thousand?", "3", "2", "4", "1"},
            {"A decade is how many years?", "10", "5", "20", "100"},
            {"Strings on a standard guitar?", "6", "4", "5", "8"},
            {"Olympic flag — how many rings?", "5", "4", "6", "3"},
            {"Wheels on a unicycle?", "1", "2", "3", "0"},
            {"Days in a leap year?", "366", "365", "364", "360"},
            {"Fastest land animal?", "Cheetah", "Lion", "Horse", "Leopard"},
            {"What do pandas eat?", "Bamboo", "Fish", "Meat", "Grass"},
            {"Largest mammal?", "Blue Whale", "Elephant", "Shark", "Giraffe"},
            {"What do bees make?", "Honey", "Milk", "Silk", "Butter"},
            {"A baby cat is called a...?", "Kitten", "Puppy", "Cub", "Calf"},
            {"Raisins are dried...?", "Grapes", "Apples", "Plums", "Figs"},
            {"Tallest land animal?", "Giraffe", "Elephant", "Camel", "Moose"},
            {"What color is chlorophyll?", "Green", "Red", "Blue", "Yellow"},
            {"Gold's chemical symbol?", "Au", "Ag", "Fe", "Go"},
            {"Currency of Japan?", "Yen", "Won", "Yuan", "Euro"},
            {"Soccer players on the field per team?", "11", "10", "9", "12"},
            {"Who painted the Mona Lisa?", "Da Vinci", "Picasso", "Van Gogh", "Monet"},
            {"Light is faster than...?", "Sound", "Rockets", "Wifi", "Cheetahs"},
            {"Pikachu is which type?", "Electric", "Fire", "Water", "Grass"},
            {"Creepers drop what?", "Gunpowder", "Bone", "String", "Pearl"},
            {"Nether portal frame is...?", "Obsidian", "Bedrock", "Iron", "Netherrack"},
            {"The Ender Dragon lives in the...?", "End", "Nether", "Overworld", "Aether"},
            {"Which mob explodes?", "Creeper", "Zombie", "Slime", "Witch"},
            {"Pickaxe that can mine diamonds?", "Iron", "Wood", "Gold", "Stone"},
            {"Ghasts shoot...?", "Fireballs", "Arrows", "Snowballs", "Potions"},
            {"Max vanilla Sharpness?", "5", "4", "3", "6"},
            {"Max vanilla Protection?", "4", "5", "3", "2"},
            {"How many hearts is full health?", "10", "20", "5", "100"},
            {"What item teleports when it lands?", "Pearl", "Gapple", "Snowball", "Egg"},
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
                if (timeSinceLast >= interval && OnlinePopulation.allow(plugin, "CHAT-GAME")) {
                    startRandomGame();
                }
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
        String typeTag = gameTypeTag(gameType);

        String extraLine1 = null;
        String extraLine2 = null;

        switch (gameType) {
            case UNSCRAMBLE: {
                String word = WORDS[ThreadLocalRandom.current().nextInt(WORDS.length)];
                currentAnswers.set(Collections.singletonList(word.toLowerCase()));
                instructionLine = "&7Unscramble this word";
                promptLine = "&e" + shuffleString(word).toUpperCase();
                hoverExtra = "&7Unscramble the word.\n&8First correct answer in chat wins.";
                break;
            }
            case BACKWARDS: {
                String word = pickBackwardsWord();
                String reversed = new StringBuilder(word).reverse().toString();
                currentAnswers.set(Collections.singletonList(reversed.toLowerCase()));
                instructionLine = "&7Type this backwards";
                promptLine = "&e" + word.toUpperCase();
                hoverExtra = "&7Type the word reversed.\n&8First correct answer in chat wins.";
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
            case FILL: {
                String word = pickWordMinLength(6);
                currentAnswers.set(Collections.singletonList(word.toLowerCase()));
                instructionLine = "&7Fill in the blanks";
                promptLine = "&e" + blankLetters(word);
                hoverExtra = "&7Type the full word.\n&8First correct answer in chat wins.";
                break;
            }
            case DECODE: {
                String word = pickDecodeWord();
                currentAnswers.set(Collections.singletonList(word.toLowerCase()));
                instructionLine = "&7Decode this";
                promptLine = "&e" + leetEncode(word);
                hoverExtra = "&7Numbers are letters (4=A, 3=E, 0=O...).\n&8Type the real word.";
                break;
            }
            case SEQUENCE: {
                String[] entry = SEQUENCE_QUESTIONS[ThreadLocalRandom.current().nextInt(SEQUENCE_QUESTIONS.length)];
                currentAnswers.set(numberAnswers(entry[1]));
                instructionLine = "&7What comes next";
                promptLine = "&e" + entry[0];
                hoverExtra = "&7Type the next number.\n&8First correct answer in chat wins.";
                break;
            }
            case COLOR: {
                ThreadLocalRandom r = ThreadLocalRandom.current();
                int ink = r.nextInt(INK_CODES.length);
                int written = r.nextInt(INK_WORDS.length);
                if (written == ink) written = (written + 1) % INK_WORDS.length;
                currentAnswers.set(Arrays.asList(INK_ANSWERS[ink]));
                instructionLine = "&7Type the text color (not the word)";
                promptLine = INK_CODES[ink] + "&l" + INK_WORDS[written];
                hoverExtra = "&7Ink color — ignore the written word.\n&8First correct answer in chat wins.";
                break;
            }
            case COUNT: {
                String word = pickWordMinLength(6);
                String upper = word.toUpperCase();
                int[] counts = new int[26];
                for (int i = 0; i < upper.length(); i++) {
                    char c = upper.charAt(i);
                    if (c >= 'A' && c <= 'Z') counts[c - 'A']++;
                }
                char letter = 0;
                int freq = 0;
                for (int i = 0; i < 26; i++) {
                    if (counts[i] > freq) {
                        freq = counts[i];
                        letter = (char) ('A' + i);
                    }
                }
                if (freq >= 2) {
                    currentAnswers.set(numberAnswers(String.valueOf(freq)));
                    instructionLine = "&7How many &e" + letter + "&7's";
                    promptLine = "&e" + upper;
                    hoverExtra = "&7Count that letter.\n&8Type the number in chat.";
                } else {
                    int vowels = 0;
                    for (int i = 0; i < upper.length(); i++) {
                        char c = upper.charAt(i);
                        if (c == 'A' || c == 'E' || c == 'I' || c == 'O' || c == 'U') vowels++;
                    }
                    currentAnswers.set(numberAnswers(String.valueOf(vowels)));
                    instructionLine = "&7How many vowels";
                    promptLine = "&e" + upper;
                    hoverExtra = "&7A E I O U only.\n&8Type the number in chat.";
                }
                break;
            }
            case TOP_TEAM: {
                LivePrompt live = buildTopTeamPrompt();
                if (live == null) live = buildTriviaOrChoice();
                currentAnswers.set(live.answers);
                instructionLine = live.instruction;
                promptLine = live.prompt;
                hoverExtra = live.hover;
                typeTag = live.tag;
                extraLine1 = live.extra1;
                extraLine2 = live.extra2;
                break;
            }
            case TODAY: {
                LivePrompt live = buildTodayPrompt();
                currentAnswers.set(live.answers);
                instructionLine = live.instruction;
                promptLine = live.prompt;
                hoverExtra = live.hover;
                typeTag = live.tag;
                extraLine1 = live.extra1;
                extraLine2 = live.extra2;
                break;
            }
            case NOW: {
                LivePrompt live = buildNowPrompt();
                if (live == null) live = buildTodayPrompt();
                currentAnswers.set(live.answers);
                instructionLine = live.instruction;
                promptLine = live.prompt;
                hoverExtra = live.hover;
                typeTag = live.tag;
                extraLine1 = live.extra1;
                extraLine2 = live.extra2;
                break;
            }
            case TRIVIA: default: {
                LivePrompt live = buildTriviaOrChoice();
                currentAnswers.set(live.answers);
                instructionLine = live.instruction;
                promptLine = live.prompt;
                hoverExtra = live.hover;
                typeTag = live.tag;
                extraLine1 = live.extra1;
                extraLine2 = live.extra2;
                break;
            }
        }

        currentReward.set(generateRandomReward());
        RewardTier reward = currentReward.get();
        double clanPts = getChatGameClanPoints(1);

        // Centered stack: type / instruction / prompt / timer — prize on hover.
        String hover = "&e&l" + typeTag + "\n\n"
                + hoverExtra + "\n\n"
                + "&7Prize: " + rewardColoredRaw(reward);
        if (clanPts > 0) {
            hover += " &7+ &a" + ClanManager.formatClanPoints(clanPts) + " Team Points";
        }

        BroadcastUtil.centeredStackHover(
                "&e&l" + typeTag,
                hover,
                instructionLine,
                promptLine,
                extraLine1,
                extraLine2,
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

        String prizeLine = "&7Prize: " + rewardColoredRaw(finalReward);
        if (clanPoints > 0) {
            prizeLine += " &7+ &a" + ClanManager.formatClanPoints(clanPoints) + " Team Points";
        }
        BroadcastUtil.centeredStack(
                "&e&lChat Game",
                "&a" + winner.getName() + " &7won in &f" + timeStr + "s&7.",
                prizeLine,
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
        if (plugin.getClanManager() == null) return 0;
        if (!plugin.getClanManager().isTeamPointsEnabled()) return 0;
        double base = plugin.getClanManager().getConfiguredClanPoints("chat-game-win");
        if (base <= 0) return 0;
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
            case BACKWARDS:  return "Backwards";
            case MATH:       return "Math";
            case FILL:       return "Fill";
            case DECODE:     return "Decode";
            case SEQUENCE:   return "Sequence";
            case COLOR:      return "Colors";
            case COUNT:      return "Count";
            case TRIVIA:     return "Trivia";
            case TOP_TEAM:   return "Top Team";
            case TODAY:      return "Today";
            case NOW:        return "Now";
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

    private String pickWordMinLength(int min) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 24; attempt++) {
            String word = WORDS[r.nextInt(WORDS.length)];
            if (word.length() >= min) return word;
        }
        return "Knockback";
    }

    /** Longer words so reverse-typing stays a race; skip palindromes (paste would win). */
    private String pickBackwardsWord() {
        for (int attempt = 0; attempt < 24; attempt++) {
            String word = pickWordMinLength(6);
            String reversed = new StringBuilder(word).reverse().toString();
            if (!reversed.equalsIgnoreCase(word)) return word;
        }
        return "Knockback";
    }

    private String pickDecodeWord() {
        for (int attempt = 0; attempt < 24; attempt++) {
            String word = pickWordMinLength(6);
            if (leetEncode(word) != null) return word;
        }
        return "Knockback";
    }

    /** Keep first and last letter; blank 2–3 interior ones. */
    private String blankLetters(String word) {
        char[] chars = word.toUpperCase().toCharArray();
        int len = chars.length;
        int blanks = len >= 10 ? 3 : 2;
        List<Integer> slots = new ArrayList<Integer>();
        for (int i = 1; i < len - 1; i++) slots.add(i);
        Collections.shuffle(slots, ThreadLocalRandom.current());
        int n = Math.min(blanks, slots.size());
        for (int i = 0; i < n; i++) chars[slots.get(i)] = '_';
        return new String(chars);
    }

    /** Null if fewer than two leet swaps (too close to the real word / pasteable). */
    private String leetEncode(String word) {
        String src = word.toUpperCase();
        StringBuilder sb = new StringBuilder(src.length());
        int swaps = 0;
        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            char n = c;
            switch (c) {
                case 'A': n = '4'; break;
                case 'E': n = '3'; break;
                case 'I': n = '1'; break;
                case 'O': n = '0'; break;
                case 'S': n = '5'; break;
                case 'T': n = '7'; break;
                case 'B': n = '8'; break;
                default: break;
            }
            if (n != c) swaps++;
            sb.append(n);
        }
        return swaps >= 2 ? sb.toString() : null;
    }

    private List<String> numberAnswers(String digits) {
        List<String> out = new ArrayList<String>();
        out.add(digits);
        try {
            int n = Integer.parseInt(digits);
            if (n >= 0 && n < NUMBER_WORDS.length) out.add(NUMBER_WORDS[n]);
        } catch (NumberFormatException ignored) {}
        return out;
    }

    // ── Live prompts (Top Team / weekday / who is Target) ─────────────────────

    private LivePrompt buildTriviaOrChoice() {
        if (ThreadLocalRandom.current().nextInt(4) != 0) return buildChoicePrompt();
        return buildTriviaPrompt();
    }

    private LivePrompt buildTriviaPrompt() {
        List<String> keys = new ArrayList<>(TRIVIA_QUESTIONS.keySet());
        String q = keys.get(ThreadLocalRandom.current().nextInt(keys.size()));
        return new LivePrompt("Trivia",
                "&7Answer this question",
                "&e" + q,
                "&7Short answer in chat.\n&8First correct wins.",
                TRIVIA_QUESTIONS.get(q));
    }

    private LivePrompt buildChoicePrompt() {
        String[] row = CHOICE_QUESTIONS[ThreadLocalRandom.current().nextInt(CHOICE_QUESTIONS.length)];
        String question = row[0];
        String correct = row[1];
        List<String> opts = new ArrayList<String>();
        opts.add(row[1]);
        opts.add(row[2]);
        opts.add(row[3]);
        opts.add(row[4]);
        Collections.shuffle(opts, ThreadLocalRandom.current());
        int idx = 0;
        for (int i = 0; i < opts.size(); i++) {
            if (opts.get(i).equalsIgnoreCase(correct)) {
                idx = i;
                break;
            }
        }
        char letter = (char) ('A' + idx);
        List<String> answers = new ArrayList<String>();
        addAnswer(answers, letter + ") " + correct);
        addAnswer(answers, String.valueOf(letter));
        addAnswer(answers, letter + ")");
        addAnswer(answers, letter + ".");
        addAnswer(answers, correct);
        return new LivePrompt("Trivia",
                "&7Type A, B, C, or D",
                "&e" + question,
                "&7Pick the right letter. The word counts too.",
                answers,
                "&eA) &f" + opts.get(0) + "   &eB) &f" + opts.get(1),
                "&eC) &f" + opts.get(2) + "   &eD) &f" + opts.get(3));
    }

    private LivePrompt buildTopTeamPrompt() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        boolean weekly = r.nextBoolean();
        List<Clan> top = weekly ? topClansByWeekly(5) : topClansBySeason(5);
        if (top.isEmpty() && weekly) {
            top = topClansBySeason(5);
            weekly = false;
        }
        if (top.isEmpty()) return null;

        int idx = r.nextInt(top.size());
        Clan clan = top.get(idx);
        List<String> answers = clanAnswers(clan);
        if (answers.isEmpty()) return null;

        int rank = idx + 1;
        String instruction = weekly
                ? "&7Who is #" + rank + " this week?"
                : "&7Who is #" + rank + " Top Team?";
        return new LivePrompt("Top Team",
                instruction,
                "&eType the team name",
                "&7Name or tag counts.\n&8First correct answer in chat wins.",
                answers);
    }

    private LivePrompt buildTodayPrompt() {
        LocalDate today = LocalDate.now(serverZone());
        if (ThreadLocalRandom.current().nextBoolean()) {
            DayOfWeek dow = today.getDayOfWeek();
            return new LivePrompt("Today",
                    "&7What day is it today?",
                    "&eType the weekday",
                    "&7Server time.\n&8Saturday, Sat, etc.",
                    weekdayAnswers(dow));
        }
        Month month = today.getMonth();
        return new LivePrompt("Today",
                "&7What month is it?",
                "&eType the month",
                "&7Server time.\n&8August, Aug, etc.",
                monthAnswers(month));
    }

    private LivePrompt buildNowPrompt() {
        List<LivePrompt> pool = new ArrayList<LivePrompt>();

        TargetEventManager targets = plugin.getTargetEventManager();
        if (targets != null && targets.isActive() && targets.getCurrentTarget() != null) {
            Player marked = Bukkit.getPlayer(targets.getCurrentTarget());
            if (marked != null && marked.isOnline()) {
                pool.add(new LivePrompt("Target",
                        "&7Who is the Target right now?",
                        "&eType their name",
                        "&7The marked player.\n&8First correct answer in chat wins.",
                        nameAnswers(marked.getName())));
            }
        }

        LeaderboardManager boards = plugin.getLeaderboardManager();
        if (boards != null) {
            List<PlayerData> kills = boards.getTopKills();
            int n = Math.min(3, kills.size());
            for (int i = 0; i < n; i++) {
                PlayerData pd = kills.get(i);
                if (pd == null || pd.getName() == null || pd.getName().isEmpty()) continue;
                if ("Unknown".equalsIgnoreCase(pd.getName())) continue;
                int rank = i + 1;
                pool.add(new LivePrompt("Kills",
                        "&7Who is #" + rank + " in kills?",
                        "&eType their name",
                        "&7Season kill leaderboard.\n&8First correct answer in chat wins.",
                        nameAnswers(pd.getName())));
            }
        }

        Player streakHolder = null;
        int bestStreak = 0;
        if (plugin.getPlayerDataManager() != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                PlayerData pd = plugin.getPlayerDataManager().getData(p);
                if (pd == null) continue;
                if (pd.getCurrentStreak() > bestStreak) {
                    bestStreak = pd.getCurrentStreak();
                    streakHolder = p;
                }
            }
        }
        if (streakHolder != null && bestStreak >= 3) {
            pool.add(new LivePrompt("Streak",
                    "&7Highest killstreak right now?",
                    "&eType their name",
                    "&7Online players only.\n&8First correct answer in chat wins.",
                    nameAnswers(streakHolder.getName())));
        }

        if (pool.isEmpty()) return null;
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    private List<Clan> topClansBySeason(int limit) {
        List<Clan> out = new ArrayList<Clan>();
        List<ClanTopCache.CachedClan> cached = ClanTopCache.getTopClans();
        if (cached != null) {
            for (ClanTopCache.CachedClan c : cached) {
                if (c != null && c.clan != null) out.add(c.clan);
            }
        }
        if (out.isEmpty() && plugin.getClanManager() != null) {
            out.addAll(plugin.getClanManager().getAllClansSortedByPoints());
        }
        return clipNamedClans(out, limit);
    }

    private List<Clan> topClansByWeekly(int limit) {
        List<Clan> out = new ArrayList<Clan>();
        List<ClanTopCache.CachedClan> cached = ClanTopCache.getTopWeeklyClans();
        if (cached != null) {
            for (ClanTopCache.CachedClan c : cached) {
                if (c != null && c.clan != null
                        && plugin.getClanManager().getEffectiveWeeklyPoints(c.clan) > 0) out.add(c.clan);
            }
        }
        if (out.isEmpty() && plugin.getClanManager() != null) {
            List<Clan> sorted = new ArrayList<Clan>(plugin.getClanManager().getAllClans());
            sorted.sort((a, b) -> Double.compare(
                    plugin.getClanManager().getEffectiveWeeklyPoints(b),
                    plugin.getClanManager().getEffectiveWeeklyPoints(a)));
            for (Clan c : sorted) {
                if (plugin.getClanManager().getEffectiveWeeklyPoints(c) > 0) out.add(c);
            }
        }
        return clipNamedClans(out, limit);
    }

    private List<Clan> clipNamedClans(List<Clan> in, int limit) {
        List<Clan> out = new ArrayList<Clan>();
        for (Clan c : in) {
            if (c == null) continue;
            if (clanAnswers(c).isEmpty()) continue;
            out.add(c);
            if (out.size() >= limit) break;
        }
        return out;
    }

    private List<String> clanAnswers(Clan clan) {
        List<String> out = new ArrayList<String>();
        addAnswer(out, stripName(clan.getName()));
        String name = stripName(clan.getName());
        if (name != null) addAnswer(out, name.replace(" ", ""));
        String tag = stripName(clan.getTag());
        if (tag != null && tag.length() >= 2) addAnswer(out, tag);
        return out;
    }

    private List<String> nameAnswers(String name) {
        List<String> out = new ArrayList<String>();
        addAnswer(out, stripName(name));
        return out;
    }

    private List<String> weekdayAnswers(DayOfWeek day) {
        List<String> out = new ArrayList<String>();
        addAnswer(out, day.getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        addAnswer(out, day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
        switch (day) {
            case THURSDAY:  addAnswer(out, "thurs"); addAnswer(out, "thur"); break;
            case WEDNESDAY: addAnswer(out, "weds"); break;
            case SATURDAY:  addAnswer(out, "sat"); break;
            case SUNDAY:    addAnswer(out, "sun"); break;
            case TUESDAY:   addAnswer(out, "tues"); break;
            default: break;
        }
        return out;
    }

    private List<String> monthAnswers(Month month) {
        List<String> out = new ArrayList<String>();
        addAnswer(out, month.getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        addAnswer(out, month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
        if (month == Month.SEPTEMBER) addAnswer(out, "sept");
        return out;
    }

    private void addAnswer(List<String> out, String raw) {
        if (raw == null) return;
        String s = raw.trim();
        if (s.isEmpty()) return;
        for (int i = 0; i < out.size(); i++) {
            if (out.get(i).equalsIgnoreCase(s)) return;
        }
        out.add(s);
    }

    private String stripName(String s) {
        if (s == null) return null;
        return ChatColor.stripColor(s).trim();
    }

    private ZoneId serverZone() {
        String id = "Europe/Berlin";
        if (plugin.getConfig() != null) {
            id = plugin.getConfig().getString("team-sprints.timezone",
                    plugin.getConfig().getString("locked-airdrop.timezone", "Europe/Berlin"));
        }
        return ContestDailyScheduler.parseZone(id);
    }

    private static String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    // ── Enums ─────────────────────────────────────────────────────────────────

    private enum GameType { UNSCRAMBLE, BACKWARDS, MATH, FILL, DECODE, SEQUENCE, COLOR, COUNT, TRIVIA, TOP_TEAM, TODAY, NOW }

    private static final class LivePrompt {
        final String tag;
        final String instruction;
        final String prompt;
        final String hover;
        final List<String> answers;

        final String extra1;
        final String extra2;

        LivePrompt(String tag, String instruction, String prompt, String hover, List<String> answers) {
            this(tag, instruction, prompt, hover, answers, null, null);
        }

        LivePrompt(String tag, String instruction, String prompt, String hover, List<String> answers,
                   String extra1, String extra2) {
            this.tag = tag;
            this.instruction = instruction;
            this.prompt = prompt;
            this.hover = hover;
            this.answers = answers;
            this.extra1 = extra1;
            this.extra2 = extra2;
        }
    }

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
