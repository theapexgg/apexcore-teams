package gg.theapex.core.lottery;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class LotteryManager {

    private final ApexCore plugin;

    private final Map<UUID, Integer> ticketsByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerNameCache  = new ConcurrentHashMap<>();
    private final Map<UUID, Long>   buyCooldowns     = new ConcurrentHashMap<>();

    private double pot;
    private long drawAtMillis;
    private BukkitRunnable task;
    private final DecimalFormat df = new DecimalFormat("#,###.##");

    private String lastWinnerName   = "None";
    private double lastWinnerAmount = 0.0;

    // -----------------------------------------------------------------------
    // INIT
    // -----------------------------------------------------------------------

    public LotteryManager(ApexCore plugin) {
        this.plugin = plugin;
        this.pot    = plugin.getConfig().getDouble("lottery.starting-pot", 1750);
        scheduleNextDraw();
        startTask();
    }

    private void scheduleNextDraw() {
        long minutes  = plugin.getConfig().getLong("lottery.interval-minutes", 144);
        drawAtMillis  = System.currentTimeMillis() + (minutes * 60 * 1000L);
    }

    // -----------------------------------------------------------------------
    // TASK
    // -----------------------------------------------------------------------

    private void startTask() {
        if (task != null) task.cancel();

        task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.getConfig().getBoolean("lottery.enabled", true)) { cancel(); return; }

                long timeLeft   = drawAtMillis - System.currentTimeMillis();
                if (timeLeft <= 0) { drawWinner(); return; }

                long secondsLeft = timeLeft / 1000L;

                if (secondsLeft == 900 || secondsLeft == 600 || secondsLeft == 300 || secondsLeft == 60) {
                    announcePotStatus(secondsLeft);
                } else if (secondsLeft == 30 || secondsLeft == 10) {
                    if (secondsLeft <= 5) playSoundGlobally(Sound.CLICK, 1f, 1f);
                    announceCountdown(secondsLeft);
                }
            }
        };
        task.runTaskTimer(plugin, 0L, 20L);
    }

    // -----------------------------------------------------------------------
    // ANNOUNCEMENTS
    // -----------------------------------------------------------------------

    /**
     * Full pot-status announcement (15m / 10m / 5m / 1m marks).
     * Matches {@link gg.theapex.core.gui.LotteryGUI} status lore layout.
     */
    private void announcePotStatus(long secondsLeft) {
        int totalTickets = getTotalTickets();

        ApexTheme.announce(
                "&6&lLottery",
                "&7Pot &8» &a$" + df.format(pot),
                "&7Draw &8» &e" + formatTime(secondsLeft),
                "&7Entries &8» &f" + totalTickets,
                "&7Buy &8» &e/lottery"
        );
    }

    /** Compact countdown (30s and 10s). */
    private void announceCountdown(long secondsLeft) {
        int totalTickets = getTotalTickets();

        ApexTheme.announce(
                "&6&lLottery &8» &c" + secondsLeft + "s",
                "&7Pot &8» &a$" + df.format(pot),
                "&7Entries &8» &f" + totalTickets
        );
    }

    /** Winner announcement. */
    private void announceWinner(String winnerName, double prize, int winnerTickets, int totalTickets) {
        double chancePercent = (double) winnerTickets / totalTickets * 100.0;
        long secondsLeft = Math.max(0, (drawAtMillis - System.currentTimeMillis()) / 1000);

        ApexTheme.announce(
                "&6&lLottery",
                "&f" + winnerName,
                "&7Prize &8» &a$" + df.format(prize),
                "&7Chance &8» &e" + String.format("%.1f", chancePercent) + "% &8| &f"
                        + winnerTickets + "/" + totalTickets,
                "&7Next &8» &e" + formatTime(secondsLeft)
        );
    }

    /** No entries — pot rolls over. */
    private void announceRollover() {
        long secondsLeft = Math.max(0, (drawAtMillis - System.currentTimeMillis()) / 1000);

        ApexTheme.announce(
                "&6&lLottery",
                "&7No entries",
                "&7Pot &8» &a$" + df.format(pot) + " &8| &7next &e" + formatTime(secondsLeft)
        );
    }

    private static String formatTime(long seconds) {
        if (seconds < 0) seconds = 0;
        long m = seconds / 60;
        long s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }

    // -----------------------------------------------------------------------
    // BUY TICKETS
    // -----------------------------------------------------------------------

    public void buyTickets(Player p, int requested) {
        UUID uuid = p.getUniqueId();

        long now = System.currentTimeMillis();
        if (buyCooldowns.getOrDefault(uuid, 0L) > now) return;
        buyCooldowns.put(uuid, now + 500L);

        int maxTickets     = getMaxTicketsPerPlayer();
        int currentTickets = getTicketsBought(uuid);
        int remaining      = maxTickets - currentTickets;

        if (remaining <= 0) {
            sendStatusMessage(p,
                    "&cTicket cap reached.",
                    "&7Your Entries: &f" + currentTickets + "/" + maxTickets);
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        int toBuy       = Math.min(requested, remaining);
        double priceEach = getTicketPrice();
        double totalCost = priceEach * toBuy;

        if (!plugin.getEconomyManager().has(p, totalCost)) {
            sendStatusMessage(p,
                    "&cInsufficient funds.",
                    "&7Cost: &c$" + df.format(totalCost),
                    "&7Tickets: &f" + toBuy);
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        plugin.getEconomyManager().withdraw(p, totalCost);
        playerNameCache.put(uuid, p.getName());
        ticketsByPlayer.merge(uuid, toBuy, Integer::sum);
        pot += totalCost;

        int yourTickets = getTicketsBought(uuid);
        int totalTickets = getTotalTickets();
        double chance = totalTickets == 0 ? 0.0 : ((double) yourTickets / totalTickets) * 100.0;
        long secondsLeft = Math.max(0, (drawAtMillis - System.currentTimeMillis()) / 1000);

        sendStatusMessage(p,
                "&aPurchased &f" + toBuy + " &7ticket" + (toBuy == 1 ? "" : "s") + " &7for &a$" + df.format(totalCost),
                "&7Current Pot: &a$" + df.format(pot),
                "&7Drawing in: &e" + formatTime(secondsLeft),
                "",
                "&7Your Entries: &f" + yourTickets + "/" + maxTickets,
                "&7Your Win Chance: &e" + String.format("%.1f", chance) + "%");
        p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
    }

    // -----------------------------------------------------------------------
    // DRAW
    // -----------------------------------------------------------------------

    public void drawWinner() {
        int totalTickets = getTotalTickets();

        if (totalTickets <= 0) {
            scheduleNextDraw();
            announceRollover();
            startTask();
            return;
        }

        int  winningTicket = ThreadLocalRandom.current().nextInt(totalTickets) + 1;
        UUID winnerUUID    = null;
        int  cumulative    = 0;

        for (Map.Entry<UUID, Integer> entry : ticketsByPlayer.entrySet()) {
            cumulative += entry.getValue();
            if (cumulative >= winningTicket) {
                winnerUUID = entry.getKey();
                break;
            }
        }

        if (winnerUUID != null) {
            String winnerName    = playerNameCache.getOrDefault(winnerUUID, "Unknown");
            int    winnerTickets = ticketsByPlayer.get(winnerUUID);

            lastWinnerName   = winnerName;
            lastWinnerAmount = pot;

            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(winnerUUID), pot, true);
            scheduleNextDraw();
            announceWinner(winnerName, pot, winnerTickets, totalTickets);
            playSoundGlobally(Sound.LEVEL_UP, 1f, 0.8f);
        } else {
            scheduleNextDraw();
            announceRollover();
        }

        ticketsByPlayer.clear();
        playerNameCache.clear();
        pot = plugin.getConfig().getDouble("lottery.starting-pot", 1750);
        startTask();
    }

    // -----------------------------------------------------------------------
    // HELPERS
    // -----------------------------------------------------------------------

    /** Personal message block — same layout/colors as GUI status lore. */
    private void sendStatusMessage(Player p, String... lines) {
        p.sendMessage("");
        p.sendMessage(ChatUtil.color("  &6&lLottery"));
        for (String line : lines) {
            if (line == null || line.isEmpty()) {
                p.sendMessage("");
            } else {
                p.sendMessage(ChatUtil.color("  " + line));
            }
        }
        p.sendMessage("");
    }

    private void playSoundGlobally(Sound sound, float volume, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), sound, volume, pitch);
    }

    // -----------------------------------------------------------------------
    // PUBLIC API
    // -----------------------------------------------------------------------

    public int    getMaxTicketsPerPlayer() { return plugin.getConfig().getInt("lottery.max-tickets-per-player", 50); }
    public double getTicketPrice()         { return plugin.getConfig().getDouble("lottery.ticket-price", 500.0); }
    public int    getTicketsBought(UUID u) { return ticketsByPlayer.getOrDefault(u, 0); }
    public double getPot()                 { return pot; }
    public int    getTotalTickets()        { return ticketsByPlayer.values().stream().mapToInt(Integer::intValue).sum(); }
    public long   getNextDrawMillis()      { return drawAtMillis; }
    public String getLastWinnerName()      { return lastWinnerName; }
    public double getLastWinnerAmount()    { return lastWinnerAmount; }
    public void   shutdown()               { if (task != null) task.cancel(); }

    /** Removes a player's lottery tickets without refund. Returns tickets removed. */
    public int removeTickets(UUID uuid) {
        if (uuid == null) return 0;
        Integer removed = ticketsByPlayer.remove(uuid);
        playerNameCache.remove(uuid);
        buyCooldowns.remove(uuid);
        return removed != null ? removed : 0;
    }

    /** Clears ticket state and pot after a map season reset (no economy refunds). */
    public void resetForMapSeason() {
        ticketsByPlayer.clear();
        playerNameCache.clear();
        buyCooldowns.clear();
        pot = plugin.getConfig().getDouble("lottery.starting-pot", 1750);
        lastWinnerName = "None";
        lastWinnerAmount = 0.0;
        scheduleNextDraw();
    }
}