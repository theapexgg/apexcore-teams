package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.FishingCaptchaGUI;
import gg.theapex.core.gui.FishingCaptchaGUI.CaptchaColor;
import gg.theapex.core.managers.FishingManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anti-autofish colour-click GUI.
 *
 *  - First check after 40-60 catches.
 *  - After a pass, next check is 50-80 catches later.
 *  - Menu opens ~0.75s after the catch so the reel click does not close it.
 *  - Short close grace after open: accidental close reopens; after grace,
 *    closing / timeout / 3 wrong colours / disconnect → 10 minute fishing ban.
 *  - Combat tag closes the menu immediately with no fishing ban.
 */
public class FishingCaptchaListener implements Listener {

    private static final int  TRIGGER_MIN        = 40;
    private static final int  TRIGGER_MAX        = 60;
    private static final int  RETRIGGER_MIN      = 50;
    private static final int  RETRIGGER_MAX      = 80;
    private static final int  TIMEOUT_SECONDS    = 30;
    private static final int  MAX_WRONG_ANSWERS  = 3;
    private static final long BAN_DURATION_MS    = 10L * 60 * 1000;

    /** Delay before the menu appears so the reel click finishes first (~0.75s). */
    private static final long OPEN_DELAY_TICKS   = 15L;
    /** Accidental close within this window reopens instead of fishing-ban (~2s). */
    private static final long CLOSE_GRACE_MS     = 2000L;
    /** Ignore wool clicks briefly after each open (~0.5s leftover reel click). */
    private static final long CLICK_GRACE_MS     = 500L;

    private static final String PREFIX = ChatUtil.color("&b&lFISHING &8» &f");

    private final ApexCore plugin;
    private final FishingManager fishingManager;
    private final FishingCaptchaGUI gui;

    /** UUID → colour they must click. */
    private final Map<UUID, CaptchaColor> pendingCaptchas = new ConcurrentHashMap<UUID, CaptchaColor>();
    private final Map<UUID, Integer> catchCounter = new ConcurrentHashMap<UUID, Integer>();
    private final Map<UUID, Integer> triggerThreshold = new ConcurrentHashMap<UUID, Integer>();
    private final Map<UUID, Integer> wrongAnswers = new ConcurrentHashMap<UUID, Integer>();
    private final Map<UUID, Integer> timeoutTasks = new ConcurrentHashMap<UUID, Integer>();
    private final Map<UUID, Integer> openTasks = new ConcurrentHashMap<UUID, Integer>();
    /** Epoch ms when the menu was last shown (for close / click grace). */
    private final Map<UUID, Long> openedAtMs = new ConcurrentHashMap<UUID, Long>();
    private final Set<UUID> closeWarned = ConcurrentHashMap.newKeySet();

    public FishingCaptchaListener(ApexCore plugin) {
        this.plugin = plugin;
        this.fishingManager = plugin.getFishingManager();
        this.gui = new FishingCaptchaGUI(plugin);
        plugin.getServer().getPluginManager().registerEvents(this.gui, plugin);
    }

    /**
     * Called from the main thread every time a player lands a fish.
     */
    public void onFishCaught(Player player) {
        if (pendingCaptchas.containsKey(player.getUniqueId())) return;

        UUID uuid = player.getUniqueId();
        int count = catchCounter.merge(uuid, 1, Integer::sum);
        int limit = triggerThreshold.computeIfAbsent(uuid, k -> nextThreshold(true));

        if (count >= limit) {
            if (isCombatTagged(player)) return;
            catchCounter.put(uuid, 0);
            triggerThreshold.put(uuid, nextThreshold(false));
            triggerCaptcha(player);
        }
    }

    public void clearPlayer(UUID uuid) {
        cancelTimeout(uuid);
        cancelOpen(uuid);
        pendingCaptchas.remove(uuid);
        catchCounter.remove(uuid);
        triggerThreshold.remove(uuid);
        wrongAnswers.remove(uuid);
        openedAtMs.remove(uuid);
        closeWarned.remove(uuid);
    }

    public boolean hasPending(UUID uuid) {
        return pendingCaptchas.containsKey(uuid);
    }

    /**
     * Correct / wrong wool click from {@link FishingCaptchaGUI}.
     */
    public void onCaptchaClick(Player player, CaptchaColor picked) {
        UUID uuid = player.getUniqueId();
        CaptchaColor expected = pendingCaptchas.get(uuid);
        if (expected == null) return;

        Long opened = openedAtMs.get(uuid);
        if (opened != null && System.currentTimeMillis() - opened < CLICK_GRACE_MS) {
            return;
        }

        if (picked == expected) {
            pass(player);
            return;
        }

        int wrong = wrongAnswers.merge(uuid, 1, Integer::sum);

        if (wrong >= MAX_WRONG_ANSWERS) {
            punish(player, "clicked the wrong colour " + MAX_WRONG_ANSWERS + " times");
            return;
        }

        int remaining = MAX_WRONG_ANSWERS - wrong;
        player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
        player.sendMessage(PREFIX + ChatUtil.color(
                "&cWrong colour. &7" + remaining + " attempt" + (remaining == 1 ? "" : "s") + " left."));
    }

    /**
     * Inventory closed while a check is still pending.
     * During close grace → reopen; after grace → fishing ban.
     * Combat-tagged closes are dismissed without a ban (see {@link #dismissForCombat}).
     */
    public void onCaptchaClosed(Player player) {
        UUID uuid = player.getUniqueId();
        if (!pendingCaptchas.containsKey(uuid)) return;

        if (isCombatTagged(player)) {
            dismissForCombat(player);
            return;
        }

        Long opened = openedAtMs.get(uuid);
        if (opened != null && System.currentTimeMillis() - opened < CLOSE_GRACE_MS) {
            if (closeWarned.add(uuid)) {
                player.sendMessage(PREFIX + ChatUtil.color(
                        "&eMenu closed too fast &7— click the colour."));
            }
            final CaptchaColor target = pendingCaptchas.get(uuid);
            if (target == null) return;
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    if (!player.isOnline() || !pendingCaptchas.containsKey(uuid)) return;
                    if (isCombatTagged(player)) {
                        dismissForCombat(player);
                        return;
                    }
                    openMenu(player, target);
                }
            });
            return;
        }

        punish(player, "left the colour check");
    }

    /**
     * Combat tag while a colour check is pending — close the menu, no fishing ban.
     * Called from {@link gg.theapex.core.managers.CombatManager} when they enter combat.
     */
    public void dismissForCombat(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        if (!pendingCaptchas.containsKey(uuid)) return;

        cancelTimeout(uuid);
        cancelOpen(uuid);
        pendingCaptchas.remove(uuid);
        wrongAnswers.remove(uuid);
        openedAtMs.remove(uuid);
        closeWarned.remove(uuid);
        fishingManager.setCaptchaActive(uuid, false);

        if (player.isOnline() && FishingCaptchaGUI.isViewing(player)) {
            player.closeInventory();
        }
        if (player.isOnline()) {
            player.sendMessage(PREFIX + ChatUtil.color(
                    "&7Verification closed &8— &7you were combat tagged."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDrop(PlayerDropItemEvent event) {
        if (!pendingCaptchas.containsKey(event.getPlayer().getUniqueId())) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (pendingCaptchas.containsKey(player.getUniqueId())) {
            punish(player, "disconnected during the colour check");
        }
        clearPlayer(player.getUniqueId());
    }

    private void triggerCaptcha(final Player player) {
        final UUID uuid = player.getUniqueId();
        final CaptchaColor target = CaptchaColor.random();

        pendingCaptchas.put(uuid, target);
        wrongAnswers.put(uuid, 0);
        openedAtMs.remove(uuid);
        closeWarned.remove(uuid);
        fishingManager.setCaptchaActive(uuid, true);

        player.sendMessage(PREFIX + ChatUtil.color(
                "&eVerification &7— click the " + target.chatCode() + "&l" + target.displayName()
                        + " &7wool. &cLeave the menu and you can't fish."));
        player.sendMessage(PREFIX + ChatUtil.color(
                "&7You have &f" + TIMEOUT_SECONDS + "s&7."));

        cancelOpen(uuid);
        int openTaskId = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                openTasks.remove(uuid);
                if (!player.isOnline() || !pendingCaptchas.containsKey(uuid)) return;
                if (isCombatTagged(player)) {
                    dismissForCombat(player);
                    return;
                }
                openMenu(player, target);
            }
        }, OPEN_DELAY_TICKS).getTaskId();
        openTasks.put(uuid, openTaskId);

        int taskId = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (!pendingCaptchas.containsKey(uuid)) return;
                punish(player, "did not finish the colour check in time");
            }
        }, TIMEOUT_SECONDS * 20L).getTaskId();

        timeoutTasks.put(uuid, taskId);
    }

    private void openMenu(Player player, CaptchaColor target) {
        gui.open(player, target);
        openedAtMs.put(player.getUniqueId(), System.currentTimeMillis());
    }

    private void pass(Player player) {
        UUID uuid = player.getUniqueId();
        cancelTimeout(uuid);
        cancelOpen(uuid);
        pendingCaptchas.remove(uuid);
        wrongAnswers.remove(uuid);
        openedAtMs.remove(uuid);
        closeWarned.remove(uuid);
        fishingManager.setCaptchaActive(uuid, false);

        player.closeInventory();
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.7f, 1.4f);
        player.sendMessage(PREFIX + ChatUtil.color("&aPassed &7— keep fishing."));
    }

    private void punish(Player player, String reason) {
        UUID uuid = player.getUniqueId();
        if (!pendingCaptchas.containsKey(uuid)) {
            return;
        }

        cancelTimeout(uuid);
        cancelOpen(uuid);
        pendingCaptchas.remove(uuid);
        wrongAnswers.remove(uuid);
        openedAtMs.remove(uuid);
        closeWarned.remove(uuid);
        fishingManager.setCaptchaActive(uuid, false);
        fishingManager.banPlayer(uuid, BAN_DURATION_MS);

        if (player.isOnline() && FishingCaptchaGUI.isViewing(player)) {
            player.closeInventory();
        }

        int banMinutes = (int) (BAN_DURATION_MS / 60_000);
        if (player.isOnline()) {
            player.playSound(player.getLocation(), Sound.ANVIL_LAND, 0.6f, 0.8f);
            player.sendMessage(PREFIX + ChatUtil.color(
                    "&cFishing banned &7— " + reason + "."));
            player.sendMessage(PREFIX + ChatUtil.color(
                    "&7Duration: &c" + banMinutes + " minutes&7."));
        }

        plugin.getLogger().info("[FishingCaptcha] " + player.getName()
                + " was fishing-banned (" + reason + ").");
    }

    private void cancelTimeout(UUID uuid) {
        Integer taskId = timeoutTasks.remove(uuid);
        if (taskId != null) Bukkit.getScheduler().cancelTask(taskId);
    }

    private void cancelOpen(UUID uuid) {
        Integer taskId = openTasks.remove(uuid);
        if (taskId != null) Bukkit.getScheduler().cancelTask(taskId);
    }

    private boolean isCombatTagged(Player player) {
        return plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player);
    }

    private static int nextThreshold(boolean isFirst) {
        int min = isFirst ? TRIGGER_MIN : RETRIGGER_MIN;
        int max = isFirst ? TRIGGER_MAX : RETRIGGER_MAX;
        return java.util.concurrent.ThreadLocalRandom.current().nextInt(min, max + 1);
    }
}
