package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.commands.GiveItemCommand;
import gg.theapex.core.managers.MoneyPouchManager;
import gg.theapex.core.pets.PetManager;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.BroadcastUtil;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.HiddenItemLore;
import gg.theapex.core.utils.StackableItemUtil;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class CrateOpenGUI implements Listener {

    // FIX: Title constant — matches isCrateTitle pattern exactly
    public static final String TITLE_PREFIX = ChatColor.translateAlternateColorCodes('&', "&f&lOPENING &8» &4&l");

    private static final Map<UUID, RollingSession> activeSessions = new HashMap<>();

    /**
     * Starts the in-game crate roll GUI. Returns false if the open could not start
     * (caller should not consume a key).
     */
    public static boolean begin(Player p, Crate crate) {
        abortStaleSession(p, false);

        if (crate.getRewards() == null || crate.getRewards().isEmpty()) {
            p.sendMessage(ChatColor.RED + "This crate has no rewards configured.");
            return false;
        }

        if (activeSessions.containsKey(p.getUniqueId())) {
            ApexCore.getInstance().getLogger().warning("[CRATE] Blocked duplicate open for " + p.getName());
            return false;
        }

        ApexCore.getInstance().getLogger().info("[CRATE] " + p.getName() + " opened " + crate.getDisplayName());

        final int keySlot = p.getInventory().getHeldItemSlot();
        RollingSession session = new RollingSession(p, crate, keySlot);
        activeSessions.put(p.getUniqueId(), session);
        session.start();
        return true;
    }

    /** @deprecated Use {@link #begin(Player, Crate)} via CrateManager */
    public static void open(Player p, Crate crate, ItemStack key) {
        begin(p, crate);
    }

    public static boolean hasActiveSession(Player p) {
        return p != null && activeSessions.containsKey(p.getUniqueId());
    }

    /**
     * Clears a stuck or finished roll session without awarding (used before a fresh open).
     */
    public static void abortStaleSession(Player p, boolean awardIfInProgress) {
        if (p == null) return;
        RollingSession session = activeSessions.remove(p.getUniqueId());
        if (session == null) return;
        session.cancel();
        if (awardIfInProgress && !session.finished) {
            session.forceFinish();
        } else {
            session.finished = true;
            session.closingNaturally = true;
        }
        ApexCore.getInstance().getCrateManager().removeOpener(p);
    }

    // Only force-finish when the OPENING inventory itself is closed (not preview / other GUIs).
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        Player p = (Player) e.getPlayer();
        RollingSession session = activeSessions.get(p.getUniqueId());
        if (session == null || session.finished || session.closingNaturally) return;
        if (e.getInventory() == null || e.getInventory() != session.inv) return;

        ApexCore.getInstance().getLogger().info("[CRATE] " + p.getName() + " force-closed crate session");
        session.forceFinish();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        RollingSession session = activeSessions.remove(p.getUniqueId());
        if (session != null && !session.finished) {
            session.forceFinish();
        }
    }

    // ── RollingSession ────────────────────────────────────────────────────────

    private static class RollingSession extends BukkitRunnable {
        private final Player p;
        private final Crate crate;
        private final int keySlot;
        private final Inventory inv;
        private final List<CrateReward> rollItems = new ArrayList<>();
        private int ticks = 0;
        boolean finished = false;
        boolean closingNaturally = false; // FIX: prevents onClose double-trigger
        private int glassIndex = 0;
        private final int[] glassColors = {15, 7, 8, 7};

        public RollingSession(Player p, Crate crate, int keySlot) {
            this.p = p;
            this.crate = crate;
            this.keySlot = keySlot;
            this.inv = Bukkit.createInventory(null, 27, TITLE_PREFIX + crate.getDisplayName());
            generateRollItems();
            updateGlass();
            inv.setItem(4, getPointer());
            inv.setItem(22, getPointer());
            refreshRollRow();
        }

        private void refreshRollRow() {
            if (rollItems.isEmpty()) return;
            double totalWeight = crate.getTotalChance();
            for (int i = 0; i < 9; i++) {
                if (i < rollItems.size()) {
                    inv.setItem(9 + i, CratePreviewGUI.createSmartRewardDisplay(rollItems.get(i), totalWeight));
                }
            }
        }

        public void start() {
            p.openInventory(inv);
            p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
            this.runTaskTimer(ApexCore.getInstance(), 0L, 1L);
        }

        @Override
        public void run() {
            if (finished || !p.isOnline()) {
                if (!finished) forceFinish();
                return;
            }

            ticks++;
            int period = 1;
            if (ticks > 45) period = 2;
            if (ticks > 70) period = 3;
            if (ticks > 90) period = 5;
            if (ticks > 100) period = 8;
            if (ticks > 120) {
                finish();
                return;
            }

            if (ticks % period == 0) {
                shiftItems();
                float pitch = 2.0f - ((float) ticks / 100f);
                if (pitch < 0.6f) pitch = 0.6f;
                p.playSound(p.getLocation(), Sound.CLICK, 0.4f, pitch);
            }

            if (ticks % 3 == 0) updateGlass();
        }

        private void shiftItems() {
            if (rollItems.isEmpty()) return;
            CrateReward first = rollItems.remove(0);
            rollItems.add(first);
            refreshRollRow();
        }

        private void finish() {
            if (finished) return;
            finished = true;
            this.cancel();

            flashBorder(5);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1f);
            p.playSound(p.getLocation(), Sound.EXPLODE, 0.6f, 1.5f);

            if (crate.getId().equalsIgnoreCase("apex")) {
                handleApexRewards();
            } else {
                CrateReward winner = pickDisplayWinner();
                if (winner != null) {
                    ApexCore.getInstance().getLogger().info("[CRATE-WIN] " + p.getName() + " won " + winner.getName());
                    giveReward(p, winner, crate);
                    recordOpen(p, crate, winner);
                } else {
                    p.sendMessage(ChatColor.RED + "Crate roll failed — contact staff if this persists.");
                    ApexCore.getInstance().getLogger().warning("[CRATE] No winner for " + p.getName() + " on " + crate.getId());
                }
            }

            ApexCore.getInstance().getCrateManager().awardCrateOpenXp(p);

            // FIX: mark closing naturally BEFORE scheduling close — prevents onClose forceFinish
            closingNaturally = true;
            new BukkitRunnable() {
                @Override
                public void run() {
                    // FIX: remove session BEFORE closing inventory
                    activeSessions.remove(p.getUniqueId());
                    ApexCore.getInstance().getCrateManager().removeOpener(p);
                    if (p.isOnline()) p.closeInventory();
                }
            }.runTaskLater(ApexCore.getInstance(), 40L);

            // FIX: consume key on main thread immediately after reward

        }

        public void forceFinish() {
            if (finished) return;
            finished = true;
            this.cancel();

            if (crate.getId().equalsIgnoreCase("apex")) {
                handleApexRewards();
            } else {
                CrateReward winner = pickDisplayWinner();
                if (winner != null) {
                    ApexCore.getInstance().getLogger().info("[CRATE-FORCE] " + p.getName() + " force-won " + winner.getName());
                    giveReward(p, winner, crate);
                    recordOpen(p, crate, winner);
                } else {
                    ApexCore.getInstance().getLogger().warning("[CRATE-FORCE] No winner for " + p.getName() + " on " + crate.getId());
                }
            }

            ApexCore.getInstance().getCrateManager().awardCrateOpenXp(p);


            activeSessions.remove(p.getUniqueId());
            ApexCore.getInstance().getCrateManager().removeOpener(p);
        }

        private void handleApexRewards() {
            List<CrateReward> apexWinners = rollApexWinners(crate);
            int rewardCount = apexWinners.size();

            StringBuilder log = new StringBuilder("[APEX-CRATE] " + p.getName() + " won " + rewardCount + " rewards: ");
            for (CrateReward r : apexWinners) log.append(r.getName()).append(", ");
            ApexCore.getInstance().getLogger().info(log.toString());

            sendApexRewardLines(p, crate, apexWinners);
            broadcastApexOpen(p, apexWinners);
            recordOpen(p, crate, apexWinners);
        }

        private CrateReward pickDisplayWinner() {
            if (rollItems.isEmpty()) return getRandomReward();
            return rollItems.get(Math.min(4, rollItems.size() - 1));
        }

        private void generateRollItems() {
            rollItems.clear();
            for (int i = 0; i < 150; i++) {
                CrateReward reward = getRandomReward();
                if (reward != null) rollItems.add(reward);
            }
        }

        private CrateReward getRandomReward() {
            return pickWeightedReward(crate);
        }

        private void updateGlass() {
            glassIndex = (glassIndex + 1) % glassColors.length;
            ItemStack glass = createGlass(glassColors[glassIndex]);
            for (int i = 0; i < 9; i++) if (i != 4) inv.setItem(i, glass);
            for (int i = 18; i < 27; i++) if (i != 22) inv.setItem(i, glass);
        }

        private void flashBorder(int data) {
            ItemStack glass = createGlass(data);
            for (int i = 0; i < 9; i++) if (i != 4) inv.setItem(i, glass);
            for (int i = 18; i < 27; i++) if (i != 22) inv.setItem(i, glass);
        }

        private ItemStack getPointer() {
            ItemStack item = new ItemStack(Material.HOPPER);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatColor.GREEN + "▼ REWARD ▼");
            item.setItemMeta(meta);
            return item;
        }

        private ItemStack createGlass(int data) {
            ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) data);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
            return item;
        }
    }

    // ── Shared Helpers ────────────────────────────────────────────────────────

    // FIX: consumeKey uses the real inventory slot captured before animation
    public static void consumeKey(Player p, int keySlot) {
        ItemStack held = p.getInventory().getItem(keySlot);
        if (held != null && held.getType() != Material.AIR) {
            if (held.getAmount() > 1) {
                held.setAmount(held.getAmount() - 1);
            } else {
                p.getInventory().setItem(keySlot, new ItemStack(Material.AIR));
            }
            p.updateInventory();
        }
    }

    public static void giveRewardSilent(Player p, CrateReward reward) {
        giveRewardSilent(p, reward, null);
    }

    public static void giveRewardSilent(Player p, CrateReward reward, Crate crate) {
        if (reward == null) return;
        if (reward.getItems() != null && !reward.getItems().isEmpty()) {
            int multiplier = reward.getAmount();
            for (String itemStr : reward.getItems()) {
                ItemStack baseItem = resolveCrateRewardItem(itemStr);
                // Skip items that failed to parse (BEDROCK fallback or null) — log for admin review.
                if (baseItem == null || baseItem.getType() == Material.BEDROCK) {
                    Bukkit.getLogger().warning("[Crates] Failed to parse item '" + itemStr
                            + "' in reward '" + reward.getName() + "' for " + p.getName() + " — skipped.");
                    continue;
                }
                if (isUnstackable(baseItem)) {
                    for (int i = 0; i < multiplier; i++) {
                        safeGive(p, HiddenItemLore.sanitize(baseItem.clone()));
                    }
                } else {
                    ItemStack give = HiddenItemLore.sanitize(baseItem.clone());
                    give.setAmount(baseItem.getAmount() * multiplier);
                    safeGive(p, give);
                }
            }
        }
        if (reward.getCommands() != null) {
            GiveItemCommand giveItem = ApexCore.getInstance().getGiveItemCommand();
            for (String cmd : reward.getCommands()) {
                for (String resolved : resolveCrateCommand(cmd, p.getName())) {
                    if (trySilentPetGive(p, resolved)) {
                        continue;
                    }
                    if (giveItem != null && GiveItemCommand.isSilentGiveItemCommand(resolved)) {
                        String itemId = GiveItemCommand.extractGiveItemIdFromCommand(resolved);
                        if (itemId != null && giveItem.giveToPlayerSilent(p, itemId)) {
                            continue;
                        }
                        Bukkit.getLogger().warning("[Crates] Failed silent giveitem '"
                                + itemId + "' for " + p.getName() + " — falling back to dispatch.");
                    }
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);
                }
            }
        }
    }

    /** Parses crate item strings; upgrades legacy serialized money pouches to real NBT pouches. */
    private static ItemStack resolveCrateRewardItem(String itemStr) {
        ItemStack parsed = ApexCore.getInstance().getCrateManager().parseItem(itemStr);
        if (parsed == null) return null;

        MoneyPouchManager pouches = ApexCore.getInstance().getMoneyPouchManager();
        if (pouches != null && parsed.getType() == Material.ENDER_CHEST && parsed.hasItemMeta()
                && parsed.getItemMeta().hasDisplayName()) {
            String tierId = moneyPouchTierFromDisplayName(parsed.getItemMeta().getDisplayName());
            if (tierId != null) {
                ItemStack real = pouches.createPouch(tierId);
                if (real != null) return real;
            }
        }
        return parsed;
    }

    private static String moneyPouchTierFromDisplayName(String displayName) {
        if (displayName == null) return null;
        String plain = ChatColor.stripColor(displayName).trim().toLowerCase();
        if (plain.contains("small") && plain.contains("money pouch")) return "small";
        if (plain.contains("medium") && plain.contains("money pouch")) return "medium";
        if (plain.contains("large") && plain.contains("money pouch")) return "large";
        return null;
    }

    private static List<String> resolveCrateCommand(String raw, String playerName) {
        if (raw == null || raw.trim().isEmpty()) return Collections.emptyList();
        String command = raw.replace("%player%", playerName).trim();
        if (!command.startsWith("REPLACE_COMMAND_")) {
            return Collections.singletonList(command);
        }

        // Tolerate trailing args (e.g. legacy "REPLACE_COMMAND_LION_PET %player%"):
        // only the first whitespace-separated token after the prefix identifies the placeholder.
        String token = command.substring("REPLACE_COMMAND_".length()).trim().toUpperCase();
        int spaceIdx = token.indexOf(' ');
        if (spaceIdx > 0) token = token.substring(0, spaceIdx);
        List<String> out = new ArrayList<>();
        switch (token) {
            case "STORE_VOUCHER_5":
                out.add("eco give " + playerName + " 5000");
                break;
            case "POISON_1_20":
                out.add("giveitem poison_splash_1_20 " + playerName);
                break;
            case "POISON_0_33":
                out.add("giveitem poison_splash_0_33 " + playerName);
                break;
            case "SLOWNESS_1_30":
                out.add("giveitem slowness_splash_1_30 " + playerName);
                break;
            case "BLACKBEARD_SET_PIECE":
                out.add("giveitem set_blackbeard_random " + playerName);
                break;
            case "BARBOSSA_SET_PIECE":
                out.add("giveitem set_barbossa_random " + playerName);
                break;
            case "DAVY_JONES_SET_PIECE":
                out.add("giveitem set_davy_jones_random " + playerName);
                break;
            case "ARMANDO_SET_PIECE":
                out.add("giveitem set_armando_random " + playerName);
                break;
            case "ENHANCED_SWORD_5":
                out.add("giveitem damagesword " + playerName);
                break;
            case "ENHANCED_SWORD_10":
                out.add("giveitem damagesword_5 " + playerName);
                break;
            case "ARMANDO_SWORD":
                out.add("giveitem armandossword " + playerName);
                break;
            case "LION_PET":
            case "STRENGTH_PET":
                out.add("pet give " + playerName + " lion 3");
                break;
            case "RHINO_PET":
            case "ABSORPTION_PET":
                out.add("pet give " + playerName + " rhino 3");
                break;
            case "CHEETAH_PET":
            case "SPEED_PET":
                out.add("pet give " + playerName + " cheetah 3");
                break;
            case "CAGE_PET":
                out.add("pet give " + playerName + " cage 3");
                break;
            case "2X_LEGENDARY_BOOKS":
                out.add("giveitem book_legendary " + playerName);
                out.add("giveitem book_legendary " + playerName);
                break;
            case "5X_LEGENDARY_BOOKS":
                for (int i = 0; i < 5; i++) out.add("giveitem book_legendary " + playerName);
                break;
            case "BARD_SET":
                // Bard retired — grant a legendary book instead of a class token
                out.add("giveitem book_legendary " + playerName);
                break;
            case "P5U5_PIECE":
                out.add("giveitem p4u3_piece " + playerName);
                break;
            case "SHARP5_U5_SWORD":
                out.add("giveitem p5u5_sword " + playerName);
                break;
            case "FULL_P5U5_SET":
                out.add("giveitem p4u3_helmet " + playerName);
                out.add("giveitem p4u3_chestplate " + playerName);
                out.add("giveitem p4u3_leggings " + playerName);
                out.add("giveitem p4u3_boots " + playerName);
                break;
            case "WARRIOR_RANK":
                out.add("giveitem redeemwarrior " + playerName);
                break;
            case "GIFT_CARD_VOUCHER":
                out.add("eco give " + playerName + " 10000");
                break;
            case "FULL_P5U5_GODSWORD_BUNDLE":
                out.add("giveitem p4u3_helmet " + playerName);
                out.add("giveitem p4u3_chestplate " + playerName);
                out.add("giveitem p4u3_leggings " + playerName);
                out.add("giveitem p4u3_boots " + playerName);
                out.add("giveitem p5u5_sword " + playerName);
                break;
            default:
                // Leave unknown placeholders visible in logs for admin follow-up.
                Bukkit.getLogger().warning("[Crates] Unknown placeholder command token: " + token);
                break;
        }
        return out;
    }

    public static void giveReward(Player p, CrateReward reward, Crate crate) {
        giveRewardSilent(p, reward, crate);

        p.sendMessage("");
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6&lCRATE REWARD"));
        p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&7You won &f" + reward.getName()));
        p.sendMessage("");

        if (reward.isBroadcast()) {
            BroadcastUtil.inlineChannel("CRATES",
                    "&f" + p.getName() + " &7won " + reward.getName()
                            + " &7from a " + crate.getDisplayName() + " &7crate");
        }
    }

    public static void recordOpen(Player player, Crate crate, CrateReward reward) {
        if (reward == null) return;
        recordOpen(player, crate, Collections.singletonList(reward));
    }

    public static void recordOpen(Player player, Crate crate, List<CrateReward> rewards) {
        ApexCore.getInstance().getCrateManager().recordOpen(player, crate, rewards);
    }

    /**
     * Awards a crate reward immediately without opening the rolling inventory.
     * Used for fast-opening keys while sneaking.
     */
    public static void giveInstantReward(Player p, Crate crate) {
        if (p == null || crate == null || crate.getRewards() == null || crate.getRewards().isEmpty()) return;

        if (crate.getId().equalsIgnoreCase("apex")) {
            List<CrateReward> apexWinners = rollApexWinners(crate);
            if (apexWinners.isEmpty()) return;
            int rewardCount = apexWinners.size();

            StringBuilder log = new StringBuilder("[APEX-CRATE-INSTANT] " + p.getName() + " won " + rewardCount + " rewards: ");
            for (CrateReward r : apexWinners) log.append(r.getName()).append(", ");
            ApexCore.getInstance().getLogger().info(log.toString());

            sendApexRewardLines(p, crate, apexWinners);
            broadcastApexOpen(p, apexWinners);
            recordOpen(p, crate, apexWinners);
        } else {
            CrateReward winner = pickWeightedReward(crate);
            if (winner != null) {
                ApexCore.getInstance().getLogger().info("[CRATE-INSTANT] " + p.getName() + " won " + winner.getName());
                giveReward(p, winner, crate);
                recordOpen(p, crate, winner);
            }
        }

        ApexCore.getInstance().getCrateManager().awardCrateOpenXp(p);
        activeSessions.remove(p.getUniqueId());
        ApexCore.getInstance().getCrateManager().removeOpener(p);
    }

    /** APEX crate: rewards-min to rewards-max from crates.yml (default 4-6). */
    public static int rollApexRewardCount(Crate crate) {
        int min = 4;
        int max = 6;
        if (crate != null) {
            min = Math.max(1, crate.getRewardsMin());
            max = Math.max(min, crate.getRewardsMax());
        }
        if (max == min) return min;
        return min + ThreadLocalRandom.current().nextInt(max - min + 1);
    }

    public static List<CrateReward> rollApexWinners(Crate crate) {
        List<CrateReward> rewards = new ArrayList<>();
        if (crate == null || crate.getRewards() == null || crate.getRewards().isEmpty()) {
            return rewards;
        }

        int needed = rollApexRewardCount(crate);
        Set<Integer> usedIndexes = new HashSet<>();
        int maxAttempts = crate.getRewards().size() * 4;
        int attempts = 0;
        while (rewards.size() < needed && attempts < maxAttempts) {
            attempts++;
            CrateReward rolled = pickWeightedReward(crate);
            if (rolled == null) break;
            int idx = crate.getRewards().indexOf(rolled);
            if (!usedIndexes.contains(idx) || attempts > maxAttempts / 2) {
                usedIndexes.add(idx);
                rewards.add(rolled);
            }
        }
        return rewards;
    }

    private static CrateReward pickWeightedReward(Crate crate) {
        if (crate == null || crate.getRewards() == null || crate.getRewards().isEmpty()) return null;
        // Map-wide drop caps: capped rewards are excluded from the roll.
        List<CrateReward> pool = ApexCore.getInstance().getCrateManager().getEligibleRewards(crate);
        if (pool.isEmpty()) return null;
        double totalWeight = 0.0;
        for (CrateReward reward : pool) totalWeight += reward.getChance();
        if (totalWeight <= 0) return pool.get(0);
        double r = ThreadLocalRandom.current().nextDouble() * totalWeight;
        double current = 0.0;
        for (CrateReward reward : pool) {
            current += reward.getChance();
            if (r < current) return reward;
        }
        return pool.get(pool.size() - 1);
    }

    private static boolean isUnstackable(ItemStack item) {
        String name = item.getType().name();
        return name.endsWith("SWORD") || name.endsWith("AXE") || name.endsWith("BOOTS")
                || name.endsWith("LEGGINGS") || name.endsWith("CHESTPLATE") || name.endsWith("HELMET")
                || item.getType() == Material.ENCHANTED_BOOK;
    }

    private static void sendApexRewardLines(Player p, Crate crate, List<CrateReward> winners) {
        int rewardCount = winners.size();
        p.sendMessage("");
        p.sendMessage(ChatUtil.color("&5&lAPEX CRATE OPENED"));
        p.sendMessage(ChatUtil.color("&7You received &f" + rewardCount + " rewards&7:"));
        for (CrateReward winner : winners) {
            giveRewardSilent(p, winner, crate);
            p.sendMessage(ChatUtil.color("  " + ApexTypography.SEP_META.trim() + " &f" + winner.getName()));
        }
        p.sendMessage("");
    }

    private static void broadcastApexOpen(Player p, List<CrateReward> winners) {
        boolean shouldBroadcast = false;
        for (CrateReward reward : winners) {
            if (reward.isBroadcast()) {
                shouldBroadcast = true;
                break;
            }
        }
        if (!shouldBroadcast) return;
        BroadcastUtil.inlineChannel("CRATES",
                "&f" + p.getName() + " &7opened an &5&lAPEX &7crate"
                        + ApexTypography.SEP_META + "&f" + winners.size() + " &7rewards");
    }

    /**
     * Gives pet crate rewards through PetManager + {@link #safeGive} so a full inventory
     * drops the skull at the player's feet instead of vanishing inside {@code /pet give}.
     *
     * @return true when the command was a pet give (even if Lion is refused)
     */
    private static boolean trySilentPetGive(Player p, String resolved) {
        if (resolved == null) return false;
        String trimmed = resolved.trim();
        if (!trimmed.toLowerCase(Locale.ROOT).startsWith("pet give ")) return false;

        String[] parts = trimmed.split("\\s+");
        if (parts.length < 4) return false;

        PetManager pets = ApexCore.getInstance().getPetManager();
        if (pets == null) return false;

        try {
            PetType type = PetType.valueOf(parts[3].toUpperCase(Locale.ROOT));
            if (type == PetType.LION) {
                Bukkit.getLogger().warning("[Crates] Refused retired Lion pet for " + p.getName());
                return true;
            }
            int level = 1;
            if (parts.length >= 5) {
                level = Integer.parseInt(parts[4]);
            }
            if (level < 1) level = 1;
            if (level > 3) level = 3;
            ItemStack pet = pets.createPetItem(type, level);
            if (pet == null) return false;
            safeGive(p, pet);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void safeGive(Player p, ItemStack item) {
        item = HiddenItemLore.sanitize(item);
        if (StackableItemUtil.isStackableVanillaMaterial(item.getType())) {
            StackableItemUtil.giveToPlayer(p, item);
            return;
        }
        if (p.getInventory().firstEmpty() != -1) {
            p.getInventory().addItem(item);
        } else {
            p.getWorld().dropItemNaturally(p.getLocation(), item);
        }
    }
}
