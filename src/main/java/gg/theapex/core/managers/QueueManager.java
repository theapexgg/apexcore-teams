package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.events.GameEvent;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

public class QueueManager {

    private static final int COUNTDOWN_SECONDS = 60;
    private static final int[] COUNTDOWN_MARKS = {60, 30, 15, 10, 5, 4, 3, 2, 1};

    private final ApexCore plugin;
    private BukkitRunnable task;
    private int countdown = COUNTDOWN_SECONDS;
    private boolean isCounting = false;

    public QueueManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void forceStart() {
        if (plugin.getEventManager().getCurrentEvent() == null) return;
        this.countdown = 5;
        if (!isCounting) {
            startCountdown();
        }
        ApexTheme.line("&6&lMINIGAME &8| &e&lFORCE START &8— &7match begins in &f5 &7seconds");
    }

    public void onPlayerJoin(Player p) {
        if (plugin.getEventManager().isEventRunning()) return;
        int current = plugin.getEventManager().getPlayers().size();
        int max = maxPlayers();
        ApexTheme.line("&6&lMINIGAME &8| &a+ &f" + p.getName()
                + " &7joined &8(&f" + current + "&7/&f" + max + "&8)");
        checkStart();
    }

    public void onPlayerLeave(Player p) {
        if (plugin.getEventManager().isEventRunning()) return;
        if (plugin.getEventManager().getCurrentEvent() == null) return;
        int current = plugin.getEventManager().getPlayers().size();
        int max = maxPlayers();
        ApexTheme.line("&6&lMINIGAME &8| &c- &f" + p.getName()
                + " &7left &8(&f" + current + "&7/&f" + max + "&8)");
        if (current < requiredPlayers() && isCounting) {
            cancelCountdown("Not enough players in the lobby.");
        }
    }

    private void checkStart() {
        if (isCounting || plugin.getEventManager().isEventRunning()) return;
        if (plugin.getEventManager().getPlayers().size() >= requiredPlayers()) {
            startCountdown();
        }
    }

    private void startCountdown() {
        this.isCounting = true;
        if (countdown <= 0 || countdown > COUNTDOWN_SECONDS) {
            this.countdown = COUNTDOWN_SECONDS;
        }

        task = new BukkitRunnable() {
            @Override
            public void run() {
                int playerCount = plugin.getEventManager().getPlayers().size();
                if (playerCount < requiredPlayers()) {
                    cancelCountdown("A player left the lobby.");
                    return;
                }

                if (countdown <= 0) {
                    plugin.getEventManager().startEvent();
                    resetQueue();
                    return;
                }

                if (shouldAnnounceCountdown(countdown)) {
                    plugin.getEventManager().announceMinigameCountdown(countdown);
                }

                countdown--;
            }
        };
        task.runTaskTimer(plugin, 0L, 20L);
    }

    private static boolean shouldAnnounceCountdown(int seconds) {
        for (int mark : COUNTDOWN_MARKS) {
            if (seconds == mark) return true;
        }
        return false;
    }

    private void cancelCountdown(String reason) {
        if (task != null) task.cancel();
        task = null;
        isCounting = false;
        countdown = COUNTDOWN_SECONDS;

        plugin.getEventManager().announceMinigameCountdownCancelled(reason);
    }

    public void resetQueue() {
        if (task != null) task.cancel();
        task = null;
        isCounting = false;
        countdown = COUNTDOWN_SECONDS;
    }

    public boolean isCounting() {
        return isCounting;
    }

    public int getCountdownSeconds() {
        return Math.max(0, countdown);
    }

    private int requiredPlayers() {
        GameEvent event = plugin.getEventManager().getCurrentEvent();
        if (event == null) return 2;
        return Math.max(2, event.getMinPlayers());
    }

    private int maxPlayers() {
        GameEvent event = plugin.getEventManager().getCurrentEvent();
        if (event == null) return 100;
        return event.getMaxPlayers();
    }
}
