package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.FishingManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles the anti-autofish captcha system.
 *
 * Trigger logic (balanced for legitimate players):
 *  - First captcha triggers between 40-60 catches (random).
 *  - After a correct answer, the next trigger is 50-80 catches away.
 *  - If a captcha goes unanswered for 30 seconds → fishing ban (10 min).
 *  - Three failed answers in a row → fishing ban (10 min).
 *
 * This is intentionally lenient enough for real players who are actively
 * watching the screen, while still catching bots that never respond.
 */
public class FishingCaptchaListener implements Listener {

    // ── Config ─────────────────────────────────────────────────────────────
    private static final int  TRIGGER_MIN        = 40;    // catches before first captcha
    private static final int  TRIGGER_MAX        = 60;
    private static final int  RETRIGGER_MIN      = 50;    // catches between subsequent captchas
    private static final int  RETRIGGER_MAX      = 80;
    private static final int  TIMEOUT_SECONDS    = 30;    // seconds to answer before auto-ban
    private static final int  MAX_WRONG_ANSWERS  = 3;     // wrong answers before ban
    private static final long BAN_DURATION_MS    = 10L * 60 * 1000; // 10 minutes

    private static final String PREFIX    = ChatUtil.color("&b&lFISHING &8» &f");
    private static final String SEPARATOR = ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");

    // ── State ─────────────────────────────────────────────────────────────
    private final ApexCore       plugin;
    private final FishingManager fishingManager;

    /**
     * UUID → pending captcha code.
     * Set when a captcha is triggered; removed on correct answer or ban.
     */
    private final Map<UUID, String>  pendingCaptchas = new ConcurrentHashMap<>();

    /**
     * UUID → catches since last captcha (or since joining).
     * Incremented by handleCatch(), checked against the threshold map.
     */
    private final Map<UUID, Integer> catchCounter    = new ConcurrentHashMap<>();

    /**
     * UUID → threshold at which the NEXT captcha triggers.
     * Randomised per-player so bots cannot time themselves to the interval.
     */
    private final Map<UUID, Integer> triggerThreshold = new ConcurrentHashMap<>();

    /**
     * UUID → wrong answer count for the CURRENT captcha challenge.
     * Reset on correct answer or new captcha.
     */
    private final Map<UUID, Integer> wrongAnswers    = new ConcurrentHashMap<>();

    /**
     * UUID → Bukkit task ID of the timeout runnable.
     * Cancelled on correct answer; fires a ban if it elapses.
     */
    private final Map<UUID, Integer> timeoutTasks    = new ConcurrentHashMap<>();

    // ─────────────────────────────────────────────────────────────────────

    public FishingCaptchaListener(ApexCore plugin) {
        this.plugin        = plugin;
        this.fishingManager = plugin.getFishingManager();
    }

    // ── Public API (called by FishingManager.handleCatch) ─────────────────

    /**
     * Called from the main thread every time a player lands a fish.
     * Increments their counter and triggers a captcha when the threshold is hit.
     */
    public void onFishCaught(Player player) {
        // If a captcha is already pending, don't give more fish
        if (pendingCaptchas.containsKey(player.getUniqueId())) return;

        UUID  uuid  = player.getUniqueId();
        int   count = catchCounter.merge(uuid, 1, Integer::sum);
        int   limit = triggerThreshold.computeIfAbsent(uuid, k -> nextThreshold(true));

        if (count >= limit) {
            catchCounter.put(uuid, 0);
            triggerThreshold.put(uuid, nextThreshold(false));
            triggerCaptcha(player);
        }
    }

    /**
     * Clears all per-player captcha state when a player disconnects.
     * Called by onQuit() and can be called externally if needed.
     */
    public void clearPlayer(UUID uuid) {
        cancelTimeout(uuid);
        pendingCaptchas.remove(uuid);
        catchCounter.remove(uuid);
        triggerThreshold.remove(uuid);
        wrongAnswers.remove(uuid);
    }

    // ── Listeners ─────────────────────────────────────────────────────────

    /**
     * Intercepts chat at LOWEST priority so the captcha answer is consumed
     * before any other chat plugins (anti-spam, format, etc.) see it.
     *
     * The event fires on an async thread — we cancel it immediately to hide
     * the message from chat, then schedule the answer check back on the main
     * thread because FishingManager's maps are not thread-safe.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID   uuid   = player.getUniqueId();

        if (!pendingCaptchas.containsKey(uuid)) return;

        // Suppress the message from public chat regardless of outcome.
        event.setCancelled(true);

        final String answer = event.getMessage();

        Bukkit.getScheduler().runTask(plugin, () -> {
            // Re-check on main thread — player may have disconnected in the meantime.
            if (!pendingCaptchas.containsKey(uuid) || !player.isOnline()) return;
            handleAnswer(player, answer);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        clearPlayer(event.getPlayer().getUniqueId());
    }

    // ── Internal Logic ─────────────────────────────────────────────────────

    private void triggerCaptcha(Player player) {
        UUID   uuid = player.getUniqueId();
        String code = generateCode();

        pendingCaptchas.put(uuid, code);
        wrongAnswers.put(uuid, 0);

        // Prevent fishing while captcha is pending
        fishingManager.setCaptchaActive(uuid, true);

        player.sendMessage(SEPARATOR);
        player.sendMessage(PREFIX + ChatUtil.color("&e&lVERIFICATION REQUIRED"));
        player.sendMessage(PREFIX + ChatUtil.color(
                "&fType the following code in chat to continue fishing:"));
        player.sendMessage(PREFIX + ChatUtil.color("&a&l» " + code + " «"));
        player.sendMessage(PREFIX + ChatUtil.color(
                "&7You have &f" + TIMEOUT_SECONDS + " seconds &7to respond."));
        player.sendMessage(SEPARATOR);

        // Start the timeout countdown
        int taskId = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!pendingCaptchas.containsKey(uuid)) return; // already answered
            punish(player, "did not answer the captcha in time");
        }, TIMEOUT_SECONDS * 20L).getTaskId();

        timeoutTasks.put(uuid, taskId);
    }

    private void handleAnswer(Player player, String answer) {
        UUID   uuid     = player.getUniqueId();
        String expected = pendingCaptchas.get(uuid);
        if (expected == null) return;

        if (expected.equalsIgnoreCase(answer.trim())) {
            // ── Correct ───────────────────────────────────────────────────
            cancelTimeout(uuid);
            pendingCaptchas.remove(uuid);
            wrongAnswers.remove(uuid);
            fishingManager.setCaptchaActive(uuid, false);

            player.sendMessage(SEPARATOR);
            player.sendMessage(PREFIX + ChatUtil.color(
                    "&a&l✔ PASSED &7— You may continue fishing!"));
            player.sendMessage(SEPARATOR);

        } else {
            // ── Wrong answer ──────────────────────────────────────────────
            int wrong = wrongAnswers.merge(uuid, 1, Integer::sum);

            if (wrong >= MAX_WRONG_ANSWERS) {
                punish(player, "failed the captcha " + MAX_WRONG_ANSWERS + " times");
            } else {
                int remaining = MAX_WRONG_ANSWERS - wrong;
                player.sendMessage(PREFIX + ChatUtil.color(
                        "&c&l✗ WRONG &7— Try again! &8(&c"
                                + remaining + " attempt" + (remaining == 1 ? "" : "s")
                                + " left&8)"));
            }
        }
    }

    /**
     * Bans the player from fishing for BAN_DURATION_MS and clears all state.
     * The reason string is included in the broadcast for staff visibility.
     */
    private void punish(Player player, String reason) {
        UUID uuid = player.getUniqueId();
        cancelTimeout(uuid);
        pendingCaptchas.remove(uuid);
        wrongAnswers.remove(uuid);
        fishingManager.setCaptchaActive(uuid, false);
        fishingManager.banPlayer(uuid, BAN_DURATION_MS);

        int banMinutes = (int) (BAN_DURATION_MS / 60_000);
        player.sendMessage(SEPARATOR);
        player.sendMessage(PREFIX + ChatUtil.color(
                "&c&l✗ FISHING BANNED &7— " + reason + "."));
        player.sendMessage(PREFIX + ChatUtil.color(
                "&fBan duration: &c" + banMinutes + " minutes."));
        player.sendMessage(SEPARATOR);

        // Staff-visible log in console — not broadcast to avoid finger-pointing
        plugin.getLogger().info("[FishingCaptcha] " + player.getName()
                + " was fishing-banned (" + reason + ").");
    }

    private void cancelTimeout(UUID uuid) {
        Integer taskId = timeoutTasks.remove(uuid);
        if (taskId != null) Bukkit.getScheduler().cancelTask(taskId);
    }

    // ── Code Generator ─────────────────────────────────────────────────────

    /**
     * Generates a 5-character alphanumeric code.
     * Excludes visually ambiguous characters (0, O, I, l, 1)
     * so players on small screens can read it easily.
     */
    private static String generateCode() {
        final String POOL = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        StringBuilder sb  = new StringBuilder(5);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 5; i++) sb.append(POOL.charAt(r.nextInt(POOL.length())));
        return sb.toString();
    }

    /**
     * Returns the next random catch threshold.
     *
     * @param isFirst true for the first-ever trigger (slightly sooner window),
     *                false for re-triggers after a correct answer (wider window).
     */
    private static int nextThreshold(boolean isFirst) {
        int min = isFirst ? TRIGGER_MIN    : RETRIGGER_MIN;
        int max = isFirst ? TRIGGER_MAX    : RETRIGGER_MAX;
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }
}
