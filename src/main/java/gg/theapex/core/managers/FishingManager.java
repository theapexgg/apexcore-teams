package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.FishingContest;
import gg.theapex.core.util.ContestDailyScheduler;
import gg.theapex.core.util.OnlinePopulation;
import gg.theapex.core.quests.QuestType;
import gg.theapex.core.listeners.FishingCaptchaListener;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import de.tr7zw.changeme.nbtapi.NBTItem;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class FishingManager {

    /** Fish tier for sell pricing, team points, and weekly challenges. */
    public enum FishTier {
        COMMON, UNCOMMON, RARE, SUPER_RARE, LEGENDARY;

        public boolean isRareOrBetter() {
            return this == RARE || this == SUPER_RARE || this == LEGENDARY;
        }
    }

    // ── Constants ─────────────────────────────────────────────────────────────
    /** Arena / captcha / anti-AFK — not the scheduled fishing contest. */
    private static final String FISHING_ARENA_PREFIX = ChatUtil.color("&b&lFISHING &8» &f");
    /** Fish Merchant NPC sell flow only. */
    private static final String FISH_MERCHANT_PREFIX = ChatUtil.color("&3&lFISH MERCHANT &8» &f");
    private static final String WORTH_PREFIX = "§7Worth: §a$"; // §7Worth: §a$

    /** Base drop-chance thresholds (cumulative from 0%). */
    private static final double TIER_LEGENDARY  = 0.5;
    private static final double TIER_SUPER_RARE = 3.0;
    private static final double TIER_RARE       = 13.0;
    private static final double TIER_UNCOMMON   = 35.0;
    // Everything above TIER_UNCOMMON is Common.

    // ── State ─────────────────────────────────────────────────────────────────
    private final ApexCore plugin;
    private FishingContest contest;
    private ContestDailyScheduler dailyScheduler;

    /** Rarity of the most recent {@link #rollFishingCatch} roll, consumed by {@link #handleCatch}. */
    public enum CatchTier { COMMON, UNCOMMON, RARE, SUPER_RARE, LEGENDARY, SPECIAL }
    private CatchTier lastCatchTier = CatchTier.COMMON;

    /**
     * UUID → unban timestamp (epoch ms).
     * Players are unbanned automatically when their timestamp elapses.
     */
    private final Map<UUID, Long>    bannedPlayers  = new HashMap<>();

    /**
     * UUID → expected captcha answer (case-insensitive).
     * Removed on correct answer; player is kicked from fish handling if present.
     */
    private final Map<UUID, String>  activeCaptchas = new HashMap<>();

    /**
     * UUID → consecutive catches without a captcha trigger.
     * Incremented on every catch; reset on successful captcha or manual reset.
     */
    private final Map<UUID, Integer> captchaStreaks = new HashMap<>();

    // ── Limited-time fishing bonus: +1 team point per catch ──────────────────
    /** Epoch ms when the bonus expires (0 = inactive). */
    private long fishingBonusExpiry = 0;
    private static final String BONUS_PREFIX = ChatUtil.color("&a&lFISHING BONUS &8» &f");

    /**
     * Start a limited-time bonus: every fish caught grants +1 team point.
     * @param durationSeconds duration of the bonus (e.g. 120 = 2 min, 300 = 5 min)
     */
    public void startFishingBonus(int durationSeconds, org.bukkit.command.CommandSender broadcaster) {
        fishingBonusExpiry = System.currentTimeMillis() + (durationSeconds * 1000L);
        String durationStr = durationSeconds >= 60
                ? (durationSeconds / 60) + " minute(s)"
                : durationSeconds + " second(s)";
        Bukkit.broadcastMessage(BONUS_PREFIX + "§e+1 Team Point §7for every fish caught for the next §a" + durationStr + "§7!");
        Bukkit.broadcastMessage(BONUS_PREFIX + "§7Cast your rods — limited time only!");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), org.bukkit.Sound.NOTE_PLING, 1f, 1.5f);
        }
        // Auto-expire announcement
        new BukkitRunnable() {
            @Override public void run() {
                if (isFishingBonusActive()) return; // already expired or restarted
                Bukkit.broadcastMessage(BONUS_PREFIX + "§cThe fishing bonus has ended!");
            }
        }.runTaskLater(plugin, durationSeconds * 20L);
    }

    public boolean isFishingBonusActive() {
        return fishingBonusExpiry > System.currentTimeMillis();
    }

    // ─────────────────────────────────────────────────────────────────────────

    /** Editable rare loot table (/fishing loot). */
    private final FishingRareLootTable rareLootTable;

    public FishingManager(ApexCore plugin) {
        this.plugin = plugin;
        this.rareLootTable = new FishingRareLootTable(plugin);
        plugin.getServer().getPluginManager().registerEvents(
                new gg.theapex.core.gui.FishingLootAdminGUI(plugin), plugin);
        startAutomatedSchedule();
    }

    public FishingRareLootTable getRareLootTable() { return rareLootTable; }

    // ── Automated Schedule ────────────────────────────────────────────────────

    private void startAutomatedSchedule() {
        String base = "events.fishingcontest";
        if (!plugin.getConfig().getBoolean(base + ".enabled",
                plugin.getConfig().getBoolean("fishingcontest.enabled", true))) return;

        int duration = plugin.getConfig().getInt(base + ".duration",
                plugin.getConfig().getInt("fishingcontest.duration", 300));
        List<String> times = plugin.getConfig().getStringList(base + ".daily-times");
        if (times.isEmpty()) {
            times = Arrays.asList("12:00", "16:00", "20:00", "00:00");
        }
        ZoneId zone = ContestDailyScheduler.parseZone(
                plugin.getConfig().getString(base + ".timezone", "Europe/Berlin"));

        dailyScheduler = new ContestDailyScheduler(plugin, zone,
                ContestDailyScheduler.parseTimes(times),
                () -> {
                    if (OnlinePopulation.allow(plugin, "FISHING")) startContest(duration);
                });
        dailyScheduler.start();
    }

    // ── Contest Control ───────────────────────────────────────────────────────

    /**
     * Starts a new FishingContest with the given duration.
     * No-ops if a contest is already active.
     *
     * @param duration Length of the contest in seconds.
     */
    public void startContest(int duration) {
        if (contest != null && contest.isActive()) return;
        contest = new FishingContest(plugin, duration);
        contest.start();
    }

    public FishingContest getFishingContest() { return contest; }

    public boolean isContestActive() {
        return contest != null && contest.isActive();
    }

    /** Seconds until the next scheduled contest, {@code 0} if live, or {@link Long#MAX_VALUE} if unscheduled. */
    public long getSecondsUntilNextContest() {
        if (isContestActive()) return 0L;
        if (dailyScheduler == null) return Long.MAX_VALUE;
        long ms = dailyScheduler.millisUntilNext();
        if (ms == Long.MAX_VALUE) return Long.MAX_VALUE;
        return Math.max(1L, (ms + 999L) / 1000L);
    }

    public void shutdown() {
        if (dailyScheduler != null) dailyScheduler.stop();
        if (contest != null && contest.isActive()) contest.stop();
    }

    // ── Catch Handler ─────────────────────────────────────────────────────────

    /**
     * Entry point called by FishingListener on every CAUGHT_FISH event.
     * Updates the active contest and increments the captcha streak counter.
     */


    // ── Sell Fish ─────────────────────────────────────────────────────────────

    /**
     * Sells all RAW_FISH items in the player's inventory that carry a
     * §7Worth: §a$<value> lore line.  Applies the DAVY JONES set bonus (+20%).
     */
    public void sellFish(Player player) {
        double total = 0;
        int    sold  = 0;
        ItemStack[] contents = player.getInventory().getContents();

        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType() != Material.RAW_FISH || !item.hasItemMeta()) continue;
            ItemMeta meta = item.getItemMeta();
            if (!meta.hasLore()) continue;

            double value = parseWorthFromLore(meta.getLore());
            if (value > 0) {
                total += value * item.getAmount();
                sold  += item.getAmount();
                player.getInventory().setItem(i, null);
            }
        }

        if (sold == 0) {
            player.sendMessage(FISH_MERCHANT_PREFIX + ChatUtil.color(
                    "&cNothing to sell. &7Bring fish thats been caught here in the arena."));
            return;
        }

        // DAVY JONES set bonus (upgrade-aware)
        boolean davy = plugin.getSetBonusManager().getActiveSet(player) == SetBonus.DAVY_JONES;
        double davyPercent = davy ? plugin.getSetBonusManager().getEffectivePercentBonus(player) : 0.0D;
        if (davy) total *= (1.0D + (davyPercent / 100.0D));

        plugin.getEconomyManager().deposit(player, total);

        if (plugin.getCompetitiveQuestManager() != null) {
            int sellProgress = (int) Math.min(Math.round(total), 1_000_000);
            plugin.getCompetitiveQuestManager().addProgress(player, QuestType.SELL_FISH, Math.max(1, sellProgress));
        }

        String money = String.format("%,.2f", total);
        player.sendMessage("");
        player.sendMessage(ChatUtil.color("  &3&lFISH MERCHANT &8— &fSale complete"));
        player.sendMessage(ChatUtil.color("  &7Sold &e" + sold + " &7fish for &a$" + money + "&7."));
        if (davy) {
            player.sendMessage(ChatUtil.color(
                    "  &b&lLeviathan &8· &7Sell bonus &f+" + (int) davyPercent + "% &7applied to this payout."));
        }
        player.sendMessage("");
        player.updateInventory();

        if (plugin.getCommandLogManager() != null) {
            plugin.getCommandLogManager().appendSynthetic(player,
                    "fish sell " + sold + "x fish -> $" + money);
        }
    }

    /**
     * Parses the §7Worth: §a$<value> lore line written by buildFish().
     * Returns 0.0 on parse failure or if the line is absent.
     */
    private double parseWorthFromLore(List<String> lore) {
        for (String line : lore) {
            if (line != null && line.startsWith(WORTH_PREFIX)) {
                try {
                    return Double.parseDouble(line.substring(WORTH_PREFIX.length()).trim());
                } catch (NumberFormatException ignored) {}
            }
        }
        return 0;
    }

    public void handleCatch(Player player) {
        handleCatch(player, null);
    }

    public void handleCatch(Player player, ItemStack caughtLoot) {
        awardVanillaCatchXp(player, 1);

        int progressionXp = plugin.getConfig().getInt("progression-xp.fishing-catch", 4);
        plugin.getPlayerDataManager().addProgressionXp(player, progressionXp);
        if (plugin.getStatsManager() != null) {
            plugin.getStatsManager().addStat(player.getUniqueId(), "fish_caught", 1);
        }

        if (contest != null && contest.isActive()) {
            contest.addFish(player);
        }

        FishingCaptchaListener captchaListener = plugin.getFishingCaptchaListener();
        if (captchaListener != null) {
            captchaListener.onFishCaught(player);
        }

        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().addProgress(player, QuestType.CATCH_FISH, 1);
        }

        FishTier tier = resolveFishTier(caughtLoot);
        if (plugin.getClanManager() != null) {
            plugin.getClanManager().maybeAwardClanPoints(player, "fishing-catch", true);
            awardFishTierClanPoints(player, tier, true);
        }

        // Weekly team challenge progress (FISH_CATCHES / RARE_FISH).
        if (plugin.getTeamChallengeManager() != null) {
            plugin.getTeamChallengeManager().onFishCatch(player,
                    tier != null && tier.isRareOrBetter());
        }

        // MobCoins: silvermite kills only (see config silvermite.mobcoins).

        // Limited-time fishing bonus: +1 team point per catch
        if (isFishingBonusActive()) {
            gg.theapex.core.data.Clan clan = plugin.getClanManager().getClanByPlayer(player);
            if (clan != null) {
                plugin.getClanManager().modifyCompetitivePoints(clan, 1, false,
                        "fishing-bonus", player.getName(), "limited-time fishing bonus");
                gg.theapex.core.utils.TitleUtils.sendActionBar(player,
                        ChatUtil.color("&a+1 Team Point &7(Fishing Bonus)"));
            }
        }
    }

    /**
     * Credits the normal rarity Team Points for a fish generated by
     * Multi-Catch. It intentionally does not count as another cast for captcha,
     * contest, quest, or progression purposes.
     *
     * @return Team Points actually applied after active multipliers
     */
    public double awardMultiCatchTierPoints(Player player,
                                            ItemStack bonusFish) {
        return awardFishTierClanPoints(
                player, resolveFishTier(bonusFish), false);
    }

    private double awardFishTierClanPoints(Player player, FishTier tier,
                                           boolean notify) {
        if (player == null || tier == null || !tier.isRareOrBetter()
                || plugin.getClanManager() == null) {
            return 0D;
        }

        String pointKey;
        switch (tier) {
            case RARE:
                pointKey = "fishing-rare";
                break;
            case SUPER_RARE:
                pointKey = "fishing-super-rare";
                break;
            case LEGENDARY:
                pointKey = "fishing-legendary";
                break;
            default:
                return 0D;
        }

        double awarded = plugin.getClanManager().awardClanPoints(
                player, pointKey, true);
        if (notify && awarded > 0D) {
            TitleUtils.sendActionBar(player, ChatUtil.color(
                    "&6+" + formatPointAmount(awarded)
                            + " Team Points &7("
                            + tier.name().replace('_', ' ') + " fish)"));
        }
        return awarded;
    }

    private static String formatPointAmount(double amount) {
        if (Math.abs(amount - Math.rint(amount)) < 0.001D) {
            return String.valueOf((long) Math.rint(amount));
        }
        return String.format(Locale.US, "%.1f", amount);
    }

    /** Reads {@code apex_fish_tier} NBT or lore from a caught fish item. */
    public FishTier resolveFishTier(ItemStack item) {
        if (item == null || item.getType() != Material.RAW_FISH || !item.hasItemMeta()) {
            return FishTier.COMMON;
        }
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey("apex_fish_tier")) {
                return FishTier.valueOf(nbt.getString("apex_fish_tier"));
            }
        } catch (Exception ignored) {
        }
        if (!item.getItemMeta().hasLore()) return FishTier.COMMON;
        for (String line : item.getItemMeta().getLore()) {
            String plain = ChatColor.stripColor(line).toLowerCase(Locale.ROOT);
            if (plain.contains("legendary catch")) return FishTier.LEGENDARY;
            if (plain.contains("super rare catch")) return FishTier.SUPER_RARE;
            if (plain.contains("rare catch")) return FishTier.RARE;
            if (plain.contains("uncommon catch")) return FishTier.UNCOMMON;
        }
        return FishTier.COMMON;
    }

    /** Minecraft vanilla XP (green bar) per fish landed in the fishing arena. */
    public void awardVanillaCatchXp(Player player, int fishCount) {
        if (player == null || fishCount <= 0) return;
        if (!plugin.getConfig().getBoolean("fishing.vanilla-xp.enabled", true)) return;

        int min = Math.max(0, plugin.getConfig().getInt("fishing.vanilla-xp.min", 4));
        int max = Math.max(min, plugin.getConfig().getInt("fishing.vanilla-xp.max", 16));
        int total = 0;
        for (int i = 0; i < fishCount; i++) {
            total += min + ThreadLocalRandom.current().nextInt(max - min + 1);
        }
        if (total > 0) {
            player.giveExp(total);
        }
    }

    // ── Anti-AFK / Captcha ────────────────────────────────────────────────────

    public boolean isBanned(Player player) {
        Long until = bannedPlayers.get(player.getUniqueId());
        if (until == null) return false;
        if (until <= System.currentTimeMillis()) {
            bannedPlayers.remove(player.getUniqueId()); // auto-expire
            return false;
        }
        return true;
    }

    public void setCaptchaActive(UUID uuid, boolean active) {
        if (active) {
            activeCaptchas.put(uuid, "PENDING");
        } else {
            activeCaptchas.remove(uuid);
        }
    }

    public void banPlayer(UUID uuid, long durationMs) {
        bannedPlayers.put(uuid, System.currentTimeMillis() + durationMs);
    }

    /** Returns milliseconds remaining on a fishing ban, or 0 if not banned. */
    public long getBanTimeLeft(Player player) {
        Long until = bannedPlayers.get(player.getUniqueId());
        return (until != null) ? Math.max(0, until - System.currentTimeMillis()) : 0;
    }

    public boolean isCaptchaActive(Player player) {
        return activeCaptchas.containsKey(player.getUniqueId());
    }

    public void checkCaptchaAnswer(Player player, String message) {
        String expected = activeCaptchas.get(player.getUniqueId());
        if (expected == null) return;

        if (expected.equalsIgnoreCase(message)) {
            activeCaptchas.remove(player.getUniqueId());
            captchaStreaks.remove(player.getUniqueId());
            player.sendMessage(FISHING_ARENA_PREFIX + ChatUtil.color(
                    "&a&lCAPTCHA PASSED &8» &7You may continue fishing."));
        } else {
            player.sendMessage(FISHING_ARENA_PREFIX + ChatUtil.color(
                    "&c&lWRONG &8» &7Incorrect — try again!"));
        }
    }

    /** Resets a player's captcha streak (e.g. after a legitimate break from fishing). */
    public void resetStreak(Player player) {
        captchaStreaks.remove(player.getUniqueId());
    }

    // ── Loot Generation ───────────────────────────────────────────────────────

    /**
     * Public entrypoint for fishing catches.
     *
     * Season 3: fishing is chill money + consumables. P3+/Sharp V stays on
     * crates, anvil, and shop — not the rod. Order: rare table, then a small
     * special roll ({@code fishing.special-loot.chance-percent}), else fish.
     */
    public ItemStack rollFishingCatch(Player player, int looterLevel) {
        ItemStack rarePull = rareLootTable != null ? rareLootTable.maybeRoll() : null;
        if (rarePull != null) {
            player.sendMessage(FISHING_ARENA_PREFIX + ChatUtil.color(
                    "&d&lRARE PULL &8» &7You fished up something special!"));
            player.playSound(player.getLocation(), org.bukkit.Sound.LEVEL_UP, 1f, 1.6f);
            return rarePull;
        }

        double specialChance = plugin.getConfig().getDouble("fishing.special-loot.chance-percent", 4.0);
        if (ThreadLocalRandom.current().nextDouble(100.0) < specialChance) {
            return rollSpecialCatch(player);
        }

        return getRegularFishLoot(looterLevel);
    }

    /**
     * Weighted specials inside the special-loot chance gate.
     * No diamond armor/weapons — those belong on the rare table at weekly-kit power.
     */
    private ItemStack rollSpecialCatch(Player player) {
        int w = ThreadLocalRandom.current().nextInt(100);
        if (w < 40) {
            return createInstantHealthSplash();
        }
        if (w < 58) {
            if (plugin.getItemManager() != null) {
                return plugin.getItemManager().createStrengthIPotion8Min();
            }
            return createInstantHealthSplash();
        }
        if (w < 78) {
            return new ItemStack(Material.GOLDEN_APPLE, 2);
        }
        if (w < 88) {
            return new ItemStack(Material.COOKED_BEEF, 8);
        }
        if (w < 94) {
            giveKeyReward(player, "vote", "&bVote Key");
            return null;
        }
        if (w < 97) {
            giveKeyReward(player, "kill", "&eKill Key");
            return null;
        }
        return new ItemStack(Material.WEB, 2);
    }

    public ItemStack getRegularFishLoot(int looterLevel) {
        // Fish-only table. Looter gently shifts toward better fish tiers.
        // Base cutoffs: common 70%, uncommon 20%, rare 7%, super rare 2.5%, legendary 0.5%.
        double shift = Math.max(0, looterLevel) * 1.5; // max +4.5% at L3
        double commonCutoff = Math.max(45.0, 70.0 - shift);
        double uncommonCutoff = commonCutoff + 20.0;
        double rareCutoff = uncommonCutoff + Math.min(10.0, 7.0 + shift * 0.7);
        double superRareCutoff = Math.min(99.5, rareCutoff + Math.min(4.0, 2.5 + shift * 0.2));

        double roll = ThreadLocalRandom.current().nextDouble(100.0);
        if (roll < commonCutoff)    { lastCatchTier = CatchTier.COMMON;     return getCommonFish(); }
        if (roll < uncommonCutoff)  { lastCatchTier = CatchTier.UNCOMMON;   return getUncommonFish(); }
        if (roll < rareCutoff)      { lastCatchTier = CatchTier.RARE;       return getRareFish(); }
        if (roll < superRareCutoff) { lastCatchTier = CatchTier.SUPER_RARE; return getSuperRareFish(); }
        lastCatchTier = CatchTier.LEGENDARY;
        return getLegendaryFish();
    }

    /**
     * Backward-compatible aliases.
     */
    public ItemStack getFishingLoot() {
        return getRegularFishLoot(0);
    }

    /**
     * Rolls loot with upward-shifted tier thresholds based on Looter enchant level.
     *
     * Looter I:   rare+ threshold +5%,  uncommon +5%
     * Looter II:  rare+ threshold +10%, uncommon +10%
     * Looter III: rare+ threshold +15%, uncommon +15%
     *
     * Legendary threshold is unchanged — it stays prestigious at 0.5%.
     */
    public ItemStack getFishingLootWithBonus(int looterLevel) {
        return getRegularFishLoot(looterLevel);
    }

    private ItemStack rollLoot(double legendary, double superRare, double rare, double uncommon) {
        double roll = ThreadLocalRandom.current().nextDouble() * 100.0;
        if (roll < legendary)  return getLegendaryLoot();
        if (roll < superRare)  return getSuperRareLoot();
        if (roll < rare)       return getRareLoot();
        if (roll < uncommon)   return getUncommonLoot();
        return getCommonLoot();
    }

    private ItemStack createInstantHealthSplash() {
        ItemStack pot = new ItemStack(Material.POTION, 1, (short) 16421); // splash instant health II
        PotionMeta pm = (PotionMeta) pot.getItemMeta();
        pm.setDisplayName(ChatUtil.color("&d&lInstant Health II"));
        pm.addCustomEffect(new PotionEffect(PotionEffectType.HEAL, 1, 1), true);
        pm.setLore(Arrays.asList(
                ChatUtil.color("&8"),
                ChatUtil.color("&5&l✦ &5Very Rare Special Catch"),
                ChatUtil.color("&7Caught from the lakes")
        ));
        pot.setItemMeta(pm);
        return pot;
    }

    private ItemStack createSharpWeapon(Material type) {
        return createSharpWeapon(type, 5);
    }

    private ItemStack createSharpWeapon(Material type, int sharpnessLevel) {
        ItemStack item = new ItemStack(type);
        item.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, sharpnessLevel);
        ItemMeta meta = item.getItemMeta();
        meta.setLore(Arrays.asList(
                ChatUtil.color("&8"),
                ChatUtil.color("&5&l✦ &5Extremely Rare Special Catch"),
                ChatUtil.color("&7Hooked from deep waters.")
        ));
        item.setItemMeta(meta);
        return item;
    }

    /** Sharp V only — one of the four standard combat variants. */
    private ItemStack rollSalvagedSword(Random r) {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
        int roll = r.nextInt(4);
        if (roll == 1) sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 2);
        else if (roll == 2) sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        else if (roll == 3) {
            sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 2);
            sword.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        }
        return sword;
    }

    private ItemStack createProtArmor(Material type, String name) {
        ItemStack item = new ItemStack(type);
        item.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 4);
        item.addUnsafeEnchantment(Enchantment.DURABILITY, 3);
        boolean broken = ThreadLocalRandom.current().nextBoolean(); // 50%
        if (broken) {
            short max = type.getMaxDurability();
            int damage = (int) Math.round(max * ThreadLocalRandom.current().nextDouble(0.55, 0.90));
            item.setDurability((short) Math.min(max - 1, Math.max(1, damage)));
        }
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&8"),
                ChatUtil.color("&6&l✦ &6Legendary Special Catch"),
                ChatUtil.color(broken ? "&cCondition: Broken" : "&aCondition: Clean"),
                ChatUtil.color("&7Pulled from the special fishing table.")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private void giveKeyReward(Player player, String crateId, String keyName) {
        if (plugin.getCrateManager() == null) return;
        plugin.getCrateManager().giveKey(player, crateId, 1);
        player.sendMessage(FISHING_ARENA_PREFIX + ChatUtil.color("&aSpecial catch! &fYou received " + keyName + "&f."));
    }

    private void giveItemManagerSpecial(Player player) {
        boolean executed = Bukkit.dispatchCommand(
                Bukkit.getConsoleSender(),
                "giveitem give voucher_special_kit " + player.getName()
        );
        if (!executed) {
            // Fallback if command aliasing changes
            player.getInventory().addItem(plugin.getItemManager().createLoadoutVoucher("Special Kit", "special_kit"));
        }
        player.sendMessage(FISHING_ARENA_PREFIX + ChatUtil.color("&dMythic catch! &fItemManager special awarded."));
    }

    // ── Fish Item Builder ─────────────────────────────────────────────────────

    /**
     * Builds a RAW_FISH ItemStack with display name, rarity line, flavor text,
     * and a §7Worth: §a$<price> lore line that sellFish() can parse.
     */
    private ItemStack buildFish(String displayName, String rarityLine,
                                String flavorText, int minPrice, int maxPrice, FishTier tier) {
        double mul = Math.max(0.25, plugin.getConfig().getDouble("economy.fishing-sell-multiplier", 1.0D));
        int lo = (int) Math.round(minPrice * mul);
        int hi = (int) Math.round(maxPrice * mul);
        if (hi < lo) hi = lo;
        int price = ThreadLocalRandom.current().nextInt(lo, hi + 1);
        ItemStack fish = new ItemStack(Material.RAW_FISH);
        ItemMeta  meta = fish.getItemMeta();
        meta.setDisplayName(ChatUtil.color(displayName));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8"));
        lore.add(ChatUtil.color(rarityLine));
        lore.add(ChatUtil.color("&7" + flavorText));
        lore.add(ChatUtil.color("&8"));
        lore.add(WORTH_PREFIX + price);
        meta.setLore(lore);
        fish.setItemMeta(meta);
        if (tier != null) {
            NBTItem nbt = new NBTItem(fish);
            nbt.setString("apex_fish_tier", tier.name());
            fish = nbt.getItem();
        }
        return fish;
    }

    // ── Loot Tiers ────────────────────────────────────────────────────────────

    private ItemStack getCommonLoot() {
        String[][] fish = {
                {"&7Murky Bass",    "A common catch."},
                {"&7Soggy Carp",    "Smells like the riverbank."},
                {"&7Mud Flounder",  "Caked in silt."},
                {"&7Pale Gudgeon",  "Hardly worth the bait."},
                {"&7River Dace",    "Small and unimpressive."}
        };
        String[] pick = fish[ThreadLocalRandom.current().nextInt(fish.length)];
        return buildFish(pick[0], "&7Common Catch", pick[1], 20, 42, FishTier.COMMON);
    }

    private ItemStack getCommonFish() {
        String[][] fish = {
                {"&7Murky Bass",    "A common catch."},
                {"&7Soggy Carp",    "Smells like the riverbank."},
                {"&7Mud Flounder",  "Caked in silt."},
                {"&7Pale Gudgeon",  "Hardly worth the bait."},
                {"&7River Dace",    "Small and unimpressive."}
        };
        String[] pick = fish[ThreadLocalRandom.current().nextInt(fish.length)];
        return buildFish(pick[0], "&7Common Catch", pick[1], 20, 42, FishTier.COMMON);
    }

    private ItemStack getUncommonLoot() {
        ThreadLocalRandom r   = ThreadLocalRandom.current();
        int roll              = r.nextInt(3);
        if (roll == 0) {
            String[][] fish = {
                    {"&aShimmering Trout", "Glimmers in the sunlight."},
                    {"&aGolden Perch",     "Faintly golden scales."},
                    {"&aSpotted Dace",     "Quick and elusive."}
            };
            String[] pick = fish[r.nextInt(fish.length)];
            return buildFish(pick[0], "&a&l✦ &aUncommon Catch", pick[1], 42, 85, FishTier.UNCOMMON);
        } else if (roll == 1) {
            ItemStack armor = getRandomDiamondArmor();
            applyWear(armor);
            return applyGearLore(armor, "&a&l✦ &aSalvaged Gear", "Dragged up from the lakebed.");
        } else {
            ItemStack sword = rollSalvagedSword(r);
            applyWear(sword);
            return applyGearLore(sword, "&a&l✦ &aSalvaged Blade", "Still has an edge.");
        }
    }

    private ItemStack getUncommonFish() {
        String[][] fish = {
                {"&aShimmering Trout", "Glimmers in the sunlight."},
                {"&aGolden Perch",     "Faintly golden scales."},
                {"&aSpotted Dace",     "Quick and elusive."}
        };
        String[] pick = fish[ThreadLocalRandom.current().nextInt(fish.length)];
        return buildFish(pick[0], "&a&l✦ &aUncommon Catch", pick[1], 42, 85, FishTier.UNCOMMON);
    }

    private ItemStack getRareLoot() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int roll            = r.nextInt(4);
        if (roll == 0) {
            String[][] fish = {
                    {"&bDeep Sea Tuna",  "Hauled from the dark depths."},
                    {"&bCrystal Salmon", "Scales like polished glass."},
                    {"&bLantern Eel",    "Faintly bioluminescent."}
            };
            String[] pick = fish[r.nextInt(fish.length)];
            return buildFish(pick[0], "&b&l✦ &bRare Catch", pick[1], 85, 145, FishTier.RARE);
        } else if (roll == 1) {
            return plugin.getItemManager().getCombatWeb(1);
        } else if (roll == 2) {
            ItemStack pot = new ItemStack(Material.POTION, 1, (short) 16388);
            PotionMeta pm = (PotionMeta) pot.getItemMeta();
            pm.setDisplayName(ChatUtil.color("&aSplash Poison II"));
            pm.addCustomEffect(new PotionEffect(PotionEffectType.POISON, 20 * 30, 1), true);
            List<String> lore = new ArrayList<>();
            lore.add(ChatUtil.color("&8"));
            lore.add(ChatUtil.color("&b&l✦ &bRare Find"));
            lore.add(ChatUtil.color("&7Bubbled up from the deep."));
            lore.add(ChatUtil.color("&8"));
            pm.setLore(lore);
            pot.setItemMeta(pm);
            return pot;
        } else {
            ItemStack armor = getRandomDiamondArmor();
            armor.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, r.nextInt(2) + 1);
            applyWear(armor);
            return applyGearLore(armor, "&b&l✦ &bEnchanted Salvage", "Enchantments still intact.");
        }
    }

    private ItemStack getRareFish() {
        String[][] fish = {
                {"&bDeep Sea Tuna",  "Hauled from the dark depths."},
                {"&bCrystal Salmon", "Scales like polished glass."},
                {"&bLantern Eel",    "Faintly bioluminescent."}
        };
        String[] pick = fish[ThreadLocalRandom.current().nextInt(fish.length)];
        return buildFish(pick[0], "&b&l✦ &bRare Catch", pick[1], 85, 145, FishTier.RARE);
    }

    private ItemStack getSuperRareLoot() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int roll            = r.nextInt(8);
        if (roll == 0) {
            String[][] fish = {
                    {"&dAbyssal Eel",     "It stared back."},
                    {"&dPhantom Grouper", "Near-translucent scales."},
                    {"&dVoid Snapper",    "Smells like the abyss."}
            };
            String[] pick = fish[r.nextInt(fish.length)];
            return buildFish(pick[0], "&d&l✦ &dSuper Rare Catch", pick[1], 140, 240, FishTier.SUPER_RARE);
        } else if (roll == 1) {
            return plugin.getItemManager().getRareCombatWeb(2);
        } else if (roll == 2) {
            ItemStack armor = getRandomDiamondArmor();
            armor.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, r.nextInt(2) + 2);
            armor.addUnsafeEnchantment(Enchantment.DURABILITY, r.nextInt(2) + 1);
            applyWear(armor);
            return applyGearLore(armor, "&d&l✦ &dDeep Salvage", "Reinforced by the deep.");
        } else if (roll == 7) {
            ItemStack pot = new ItemStack(Material.POTION, 1, (short) 8233);
            PotionMeta pm = (PotionMeta) pot.getItemMeta();
            pm.setDisplayName(ChatUtil.color("&cStrength II &7(0:45)"));
            List<String> lore = new ArrayList<>();
            lore.add(ChatUtil.color("&8"));
            lore.add(ChatUtil.color("&d&l✦ &dSuper Rare Find"));
            lore.add(ChatUtil.color("&7Somehow still potent."));
            lore.add(ChatUtil.color("&8"));
            pm.setLore(lore);
            pot.setItemMeta(pm);
            return pot;
        } else {
            return getSuperRareFish();
        }
    }

    private ItemStack getSuperRareFish() {
        String[][] fish = {
                {"&dAbyssal Eel",     "It stared back."},
                {"&dPhantom Grouper", "Near-translucent scales."},
                {"&dVoid Snapper",    "Smells like the abyss."}
        };
        String[] pick = fish[ThreadLocalRandom.current().nextInt(fish.length)];
        return buildFish(pick[0], "&d&l✦ &dSuper Rare Catch", pick[1], 140, 240, FishTier.SUPER_RARE);
    }

    private ItemStack getLegendaryLoot() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int roll            = r.nextInt(5);
        if (roll == 0) {
            String[][] fish = {
                    {"&6&lAncient Leviathan", "Something ancient and immense."},
                    {"&6&lCursed Marlin",     "The line almost snapped."},
                    {"&6&lGilded Titan",      "Scales like hammered gold."}
            };
            String[] pick = fish[r.nextInt(fish.length)];
            return buildFish(pick[0], "&6&l✦ LEGENDARY CATCH", pick[1], 330, 720, FishTier.LEGENDARY);
        } else if (roll == 1) {
            ItemStack axe  = new ItemStack(Material.DIAMOND_AXE);
            ItemMeta  meta = axe.getItemMeta();
            meta.setDisplayName(ChatUtil.color("&4&lSkullcrusher"));
            List<String> lore = new ArrayList<>();
            lore.add(ChatUtil.color("&8"));
            lore.add(ChatUtil.color("&6&l✦ LEGENDARY FIND"));
            lore.add(ChatUtil.color("&7Dragged up from the lakebed."));
            lore.add(ChatUtil.color("&8"));
            meta.setLore(lore);
            axe.setItemMeta(meta);
            axe.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 5);
            axe.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 2);
            applyWear(axe);
            return axe;
        } else if (roll == 2) {
            return plugin.getItemManager().getRareCombatWeb(3);
        } else if (roll == 3) {
            ItemStack armor = getRandomDiamondArmor();
            armor.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, r.nextInt(2) + 3);
            armor.addUnsafeEnchantment(Enchantment.DURABILITY, r.nextInt(2) + 2);
            applyWear(armor);
            return applyGearLore(armor, "&6&l✦ LEGENDARY SALVAGE", "Ancient, but still powerful.");
        } else {
            ItemStack boots = new ItemStack(Material.DIAMOND_BOOTS);
            boots.addUnsafeEnchantment(Enchantment.DEPTH_STRIDER, r.nextInt(2) + 2);
            boots.addUnsafeEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, r.nextInt(2) + 1);
            applyWear(boots);
            return applyGearLore(boots, "&6&l✦ LEGENDARY SALVAGE", "Made for the deep.");
        }
    }

    private ItemStack getLegendaryFish() {
        String[][] fish = {
                {"&6&lAncient Leviathan", "Something ancient and immense."},
                {"&6&lCursed Marlin",     "The line almost snapped."},
                {"&6&lGilded Titan",      "Scales like hammered gold."}
        };
        String[] pick = fish[ThreadLocalRandom.current().nextInt(fish.length)];
        return buildFish(pick[0], "&6&l✦ LEGENDARY CATCH", pick[1], 330, 720, FishTier.LEGENDARY);
    }

    // ── Item Helpers ──────────────────────────────────────────────────────────

    /**
     * Applies realistic wear (durability damage) to a gear item.
     * 5% chance of pristine condition; otherwise 10-50% durability remaining.
     */
    private void applyWear(ItemStack item) {
        short max = item.getType().getMaxDurability();
        if (max <= 0) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (r.nextInt(100) < 5) {
            item.setDurability((short) 0);
        } else {
            double remaining = r.nextDouble(0.10, 0.50);
            item.setDurability((short) (max - (int) (max * remaining)));
        }
    }

    /**
     * Prepends a rarity + flavor lore block to a gear item.
     * Existing enchant lore is preserved below the header.
     */
    private ItemStack applyGearLore(ItemStack item, String rarityLine, String flavorText) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        List<String> existing = meta.hasLore() ? meta.getLore() : new ArrayList<>();
        List<String> header   = new ArrayList<>();
        header.add(ChatUtil.color("&8"));
        header.add(ChatUtil.color(rarityLine));
        header.add(ChatUtil.color("&7" + flavorText));
        header.addAll(existing);
        meta.setLore(header);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack getRandomDiamondArmor() {
        Material[] pieces = {
                Material.DIAMOND_HELMET,
                Material.DIAMOND_CHESTPLATE,
                Material.DIAMOND_LEGGINGS,
                Material.DIAMOND_BOOTS
        };
        return new ItemStack(pieces[ThreadLocalRandom.current().nextInt(pieces.length)]);
    }
}
