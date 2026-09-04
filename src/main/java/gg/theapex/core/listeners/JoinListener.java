package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.HiddenItemLore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.UUID;

public class JoinListener implements Listener {

    private final ApexCore plugin;

    public JoinListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ==========================================
    // PRE-LOGIN — runs on async thread.
    // MongoDB read happens here, not on main thread.
    // Kit cooldowns (weekly/daily) are loaded
    // before the player ever spawns in.
    // ==========================================
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            plugin.getPlayerDataManager().loadProfile(e.getUniqueId(), e.getName());
            if (e.getAddress() != null) {
                String ip = e.getAddress().getHostAddress();
                if (plugin.getAltManager() != null) {
                    plugin.getAltManager().recordLogin(e.getUniqueId(), e.getName(), ip);
                }
                if (plugin.getParkourManager() != null) {
                    plugin.getParkourManager().loadIpClaims(ip);
                }
            }
        }
    }

    // ==========================================
    // JOIN — main thread, data already loaded on pre-login.
    // Never call loadProfile here — that blocks the tick on Mongo.
    // ==========================================
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();

        // Pre-login miss (offline-mode race, reload mid-login). Kick instead of
        // hanging the server thread on a sync find — they rejoin and load async.
        if (plugin.getPlayerDataManager().getData(uuid) == null) {
            plugin.getLogger().warning("[Join] Profile missing for " + p.getName()
                    + " — kicking (no main-thread Mongo load).");
            p.kickPlayer(ChatUtil.color(
                    "&cProfile still loading&7. Rejoin in a moment."));
            return;
        }

        if (plugin.getCrateManager() != null
                && plugin.getCrateManager().useVirtualKeys()
                && plugin.getPlayerDataManager().consumeFreshPostWipeProfile(uuid)) {
            plugin.getCrateManager().forfeitPhysicalKeys(p);
        }

        plugin.getPlayerDataManager().applyPrestigeAttributes(p);

        if (plugin.getNicknameManager() != null) {
            plugin.getNicknameManager().applyFromStorage(p);
        }

        // Crash-recovery: if this player's staff-mode inventory backup is
        // still on disk, it means the server died mid-session and their
        // real gear never got restored. Restore from the persisted backup
        // before any other listener can touch their inventory.
        if (plugin.getStaffManager() != null) {
            try { plugin.getStaffManager().restoreCrashBackup(p); } catch (Exception ignored) {}
        }

        HiddenItemLore.sanitizePlayer(p);
        stripLegacyNightVision(p);

        // First-login — starter kit + welcome (see hasPlayed + Mongo returning cache).
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        boolean firstJoin = data != null
                && !data.hasPlayed()
                && !plugin.getPlayerDataManager().hasPlayedBefore(uuid);

        if (data != null) {
            long now = System.currentTimeMillis();
            long firstPlayed = p.getFirstPlayed();
            if (data.getFirstJoinAt() <= 0L) {
                if (firstPlayed > 0L) data.setFirstJoinAt(firstPlayed);
                else if (firstJoin) data.setFirstJoinAt(now);
            }
            data.setLastJoinAt(now);
        }

        if (plugin.getAnalyticsManager() != null) {
            plugin.getAnalyticsManager().recordJoin(uuid, firstJoin);
        }

        if (firstJoin) {
            e.setJoinMessage("");
            data.setHasPlayed(true);
            // Persist the flag immediately so a crash before quit can't
            // retrigger the starter kit on the next login.
            plugin.getPlayerDataManager().saveData(uuid);
            // Defer one tick so the player is fully spawned before we touch inventory
            org.bukkit.scheduler.BukkitRunnable firstJoinTask = new org.bukkit.scheduler.BukkitRunnable() {
                @Override public void run() {
                    if (p.isOnline()) plugin.getKitManager().giveFirstLoginKit(p);
                }
            };
            firstJoinTask.runTaskLater(plugin, 2L);
        } else if (data != null) {
            plugin.getPlayerDataManager().saveData(uuid);
        }

        // Flush any KoTH/event keys that were queued while this player was offline
        if (plugin.getEventManager() != null) {
            plugin.getEventManager().givePendingEventKeys(p);
        }
        if (plugin.getCompetitiveQuestManager() != null) {
            plugin.getCompetitiveQuestManager().applyPendingKothQuestProgress(p);
        }
        if (plugin.getVoteManager() != null) {
            plugin.getVoteManager().checkPending(p);
            plugin.getVoteManager().tryGrantWarriorGift(p);
        }

        // Weekly / daily kit availability reminder (after profile + cooldowns are loaded)
        if (plugin.getKitManager() != null) {
            long delay = plugin.getConfig().getLong("kits.reminder.join-delay-ticks", 40L);
            org.bukkit.scheduler.BukkitRunnable kitReminderTask = new org.bukkit.scheduler.BukkitRunnable() {
                @Override public void run() {
                    if (p.isOnline()) plugin.getKitManager().checkAndNotifyAvailableKits(p, true);
                }
            };
            kitReminderTask.runTaskLater(plugin, delay);
        }

        // Sidebar — assign immediately so players don't wait for the periodic refresh cycle
        if (plugin.getBoardTask() != null) {
            org.bukkit.scheduler.BukkitRunnable boardTask = new org.bukkit.scheduler.BukkitRunnable() {
                @Override public void run() {
                    if (p.isOnline()) plugin.getBoardTask().updatePlayer(p);
                }
            };
            boardTask.runTaskLater(plugin, 1L);
        }

        // Inject NPC visibility packets for this player
        plugin.getNPCManager().inject(p);

        // Refresh tab-list team prefix + nametag colour — deferred so TAB has the TabPlayer
        org.bukkit.scheduler.BukkitRunnable nametagTask = new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline()) return;
                Clan clan = plugin.getClanManager() != null
                        ? plugin.getClanManager().getClanByPlayer(p) : null;
                NametagHook.update(p, clan);
            }
        };
        nametagTask.runTaskLater(plugin, 5L);

        // Lunar Client (Apollo): re-broadcast every team tag so this viewer —
        // registered with Apollo only after login — receives existing overrides.
        // Also re-apply Target glow if an event is mid-flight.
        org.bukkit.scheduler.BukkitRunnable lunarTask = new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline()) return;
                gg.theapex.core.hooks.LunarNametagHook.refreshAll();
                gg.theapex.core.hooks.LunarTargetHook.refreshCurrent();
                gg.theapex.core.hooks.LunarStaffHook.refreshAll();
            }
        };
        lunarTask.runTaskLater(plugin, 40L);

        if (firstJoin) {
            if (plugin.getConfig().getBoolean("messages.first-join-broadcast-enabled", true)) {
                broadcastFirstJoin(p);
            }
            sendFirstJoinWelcome(p);
            scheduleOnboardingOpen(p);
        } else if (plugin.getOnboardingGUI() != null
                && plugin.getOnboardingGUI().needsOnboarding(p)
                && plugin.getConfig().getBoolean("onboarding.prompt-returning", false)) {
            p.sendMessage(ChatUtil.channel("GUIDE")
                    + ChatUtil.color("&e/guide start"));
        } else {
            p.sendMessage(ChatUtil.color("&8"));
            p.sendMessage(ChatUtil.color("&8&l             &6&lThe APEX"));
            p.sendMessage(ChatUtil.color("&8"));
            p.sendMessage(ChatUtil.color("&8&l┃    &7Welcome back, &f" + p.getName() + "&7!"));
            p.sendMessage(ChatUtil.color("&8&l┃    &8» &7Discord: &fdiscord.gg/theapex"));
            p.sendMessage(ChatUtil.color("&8&l┃    &8» &7Store: &fstore.theapex.gg"));
            p.sendMessage(ChatUtil.color(""));
            p.sendMessage(ChatUtil.color("&8"));
        }


    }

    private void sendFirstJoinWelcome(Player p) {
        p.sendMessage(ChatUtil.channel("GUIDE")
                + ChatUtil.color("&7Welcome. Tour opened."));
        p.sendMessage(ChatUtil.color("&e/guide &7if you skip it."));
    }

    private void scheduleOnboardingOpen(Player p) {
        if (plugin.getOnboardingGUI() == null
                || !plugin.getConfig().getBoolean("onboarding.enabled", true)
                || !plugin.getConfig().getBoolean("onboarding.auto-open", true)) {
            return;
        }
        long delay = plugin.getConfig().getLong("onboarding.auto-open-delay-ticks", 80L);
        new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline()) return;
                if (!plugin.getOnboardingGUI().needsOnboarding(p)) return;
                plugin.getOnboardingGUI().open(p, 0);
            }
        }.runTaskLater(plugin, delay);
    }

    private void broadcastFirstJoin(Player p) {
        UUID uuid = p.getUniqueId();
        int joinNum = plugin.getPlayerDataManager().getPendingFirstJoinNumber(uuid);
        String template = plugin.getConfig().getString(
                "messages.first-join-broadcast",
                "&7%player% &7has joined &6APEX &7for the first time! &8(#%number%)");
        String msg = template.replace("%player%", p.getName());
        if (joinNum > 0) {
            msg = msg.replace("%number%", formatJoinNumber(joinNum));
        } else {
            msg = msg.replace(" (#%number%)", "").replace(" (#number)", "");
        }
        String colored = ChatUtil.color(msg);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("apex.staff")) {
                online.sendMessage(colored);
            }
        }
        Bukkit.getConsoleSender().sendMessage(colored);
        plugin.getPlayerDataManager().clearPendingFirstJoinNumber(uuid);
    }

    private static String formatJoinNumber(int n) {
        return NumberFormat.getIntegerInstance(Locale.US).format(n);
    }

    // ==========================================
    // QUIT — inventory snapshot on main, Mongo write async via unloadData.
    // ==========================================
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        UUID uuid = player.getUniqueId();
        // Vault / /ec / staff EC must land in PlayerData before unloadData.
        plugin.persistOpenItemStores(player, true);
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        if (data != null) data.setLastSeenAt(System.currentTimeMillis());
        plugin.getPlayerDataManager().saveInventoryToData(player);
        if (plugin.getKitManager() != null) {
            plugin.getKitManager().clearKitReminderState(uuid);
        }
        plugin.getPlayerDataManager().unloadData(uuid);
        plugin.getBackManager().unload(uuid);
    }

    /**
     * Drop leftover {@code /nv} / staff Better View (very long duration).
     * Vanilla night-vision potions are at most 8 minutes.
     */
    public static void stripLegacyNightVision(Player player) {
        if (player == null || !player.isOnline()) return;
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.getType().equals(PotionEffectType.NIGHT_VISION) && effect.getDuration() > 20 * 60 * 10) {
                player.removePotionEffect(PotionEffectType.NIGHT_VISION);
                return;
            }
        }
    }
}
