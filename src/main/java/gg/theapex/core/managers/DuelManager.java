package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.DuelArena;
import gg.theapex.core.duels.DuelBase;
import gg.theapex.core.duels.DuelResultGUI;
import gg.theapex.core.duels.DuelResultSnapshot;
import gg.theapex.core.duels.DuelState;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.MapUtils;
import gg.theapex.core.utils.Pair;
import gg.theapex.core.utils.PlayerVisibilityUtil;

import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.*;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DuelManager implements Listener {
    private final ApexCore plugin;

    private final List<DuelArena> activeArenas    = new ArrayList<>();
    private final List<DuelArena.Available> availableArenas = new ArrayList<>();
    private final Map<Player, Player>   duelRequests      = new ConcurrentHashMap<>();
    private final Map<Player, String>  pendingKits       = new ConcurrentHashMap<>(); // kit chosen per invite
    private final Map<Player, Double>   pendingWagers     = new ConcurrentHashMap<>(); // optional money wager

    // Rematch tracking: last opponent + kit after a duel ends
    private final Map<Player, Player>   rematchOpponents  = new ConcurrentHashMap<>();
    private final Map<Player, String>  rematchKits       = new ConcurrentHashMap<>();
    private final Map<Player, Double>   rematchWagers     = new ConcurrentHashMap<>();
    private final Map<Player, Player>   rematchRequests   = new ConcurrentHashMap<>(); // sender → receiver

    /** Players who disconnected mid-duel — must return to spawn on next join. */
    private final Set<UUID> pendingSpawnReturn = ConcurrentHashMap.newKeySet();

    /** Prevents {@link SpawnManager#teleportToSpawn} ↔ {@link DuelArena#leave} recursion during release. */
    private final Set<UUID> releasingFromDuel = ConcurrentHashMap.newKeySet();

    /** Jail/ban: leave teardown must not restore PvP stash onto the punished player. */
    private final Set<UUID> skipLeaveRestore = ConcurrentHashMap.newKeySet();

    /** Authoritative duel membership — prevents stale arena teardown from affecting a newer duel. */
    private final Map<UUID, DuelArena> activeDuelByPlayer = new ConcurrentHashMap<>();

    /**
     * Same-tick duel death sandbox. {@link #onDeath} runs at LOWEST and then
     * {@link DuelArena#letsLoot()} moves the arena to LOOTING before KillListener
     * (HIGHEST) / ClanListener (MONITOR) check {@link #isActiveFightDeath}.
     */
    private final Set<UUID> sandboxedDuelDeaths = ConcurrentHashMap.newKeySet();

    /** Post-duel frozen inventories — keyed by player UUID, 60s TTL. */
    private static final long RESULT_SNAPSHOT_TTL_MS = 60_000L;
    private final Map<UUID, DuelResultSnapshot> resultSnapshots = new ConcurrentHashMap<>();
    private final Map<String, UUID> resultSnapshotByName = new ConcurrentHashMap<>();

    private static final List<String> ALLOWED_COMMANDS = Arrays.asList(
            "/msg", "/tell", "/r", "/reply", "/w", "/report"
    );

    /** Exit commands allowed while watching a duel as an external spectator. */
    private static final List<String> SPECTATOR_EXIT_COMMANDS = Arrays.asList(
            "/leave", "/unspec", "/unspectate", "/spec", "/spectate",
            "/spactate", "/spawn", "/home", "/hub"
    );

    public DuelManager(ApexCore plugin) {
        this.plugin = plugin;
        loadArenas();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ── Arena loading ─────────────────────────────────────────────────────────

    public void loadArenas() {
        availableArenas.clear();
        if (plugin.getConfig().getConfigurationSection("duels.arenas") == null) {
            plugin.getLogger().warning("[DuelManager] No duel arenas found in config!");
            return;
        }
        for (String key : plugin.getConfig().getConfigurationSection("duels.arenas").getKeys(false)) {
            String path = "duels.arenas." + key;
            Location pos1 = parseConfigLoc(path + ".pos1");
            Location pos2 = parseConfigLoc(path + ".pos2");
            if (pos1 != null && pos2 != null) {
                availableArenas.add(new DuelArena.Available(new Pair<>(pos1, pos2), key));
            }
        }
        plugin.getLogger().info("[DuelManager] Loaded " + availableArenas.size() + " arenas.");
    }

    private Location parseConfigLoc(String path) {
        String s = plugin.getConfig().getString(path);
        if (s == null || s.equals("unset")) return null;
        try {
            String[] p = s.split(":");
            return new Location(Bukkit.getWorld(p[0]),
                    Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Float.parseFloat(p[4]),  Float.parseFloat(p[5]));
        } catch (Exception e) { return null; }
    }

    // ── Request system ────────────────────────────────────────────────────────

    public void sendRequest(Player sender, Player receiver, String kitId) {
        sendRequest(sender, receiver, kitId, 0);
    }

    public void sendRequest(Player sender, Player receiver, String kitId, double wager) {
        if (isDuelBusy(sender) || isDuelBusy(receiver)) {
            sender.sendMessage(ChatColor.RED + "✖ Cannot send a duel invite while a previous duel is still clearing.");
            return;
        }
        if (plugin.getWagerManager() != null
                && (plugin.getWagerManager().isInWager(sender) || plugin.getWagerManager().isInWager(receiver))) {
            sender.sendMessage(ChatColor.RED + "✖ Cannot duel during Ranked.");
            return;
        }
        if (plugin.getSeriesManager() != null
                && (plugin.getSeriesManager().isInSeries(sender) || plugin.getSeriesManager().isInSeries(receiver))) {
            sender.sendMessage(ChatColor.RED + "✖ Cannot duel mid-series.");
            return;
        }
        if (isDuelBlockedByTournament(sender, receiver)) return;
        if (isDuelBlockedByCombat(sender, receiver)) return;

        DuelKitManager kits = plugin.getDuelKitManager();
        if (!kits.isValidDuelKit(kitId)) {
            sender.sendMessage(ChatColor.RED + "✖ Invalid duel kit. Use /duel invite to pick a kit.");
            return;
        }
        kitId = kits.normalizeDuelKitId(kitId);

        duelRequests.put(sender, receiver);
        pendingKits.put(sender, kitId);
        if (wager > 0) pendingWagers.put(sender, wager);

        String wagerSuffix = wager > 0 ? ChatColor.GOLD + " (wager: $" + String.format("%.0f", wager) + ")" : "";
        String kitDisplay = plugin.getDuelKitManager().getDisplayName(kitId);

        // Notify sender
        sender.sendMessage(ChatColor.YELLOW + "✔ Duel invite sent to " + receiver.getName() + wagerSuffix);
        sender.sendMessage(ChatColor.GRAY + "  Kit: " + kitDisplay);

        // Notify receiver with clickable accept/deny buttons
        receiver.sendMessage("");
        receiver.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "DUEL INVITE " + ChatColor.GRAY + "from " + ChatColor.WHITE + sender.getName() + wagerSuffix);
        receiver.sendMessage(ChatColor.GRAY + "  Kit: " + kitDisplay);

        net.md_5.bungee.api.chat.TextComponent accept = new net.md_5.bungee.api.chat.TextComponent(ChatColor.GREEN + "" + ChatColor.BOLD + "[ACCEPT]");
        accept.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/duel accept"));
        accept.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                new net.md_5.bungee.api.chat.ComponentBuilder(ChatColor.GREEN + "Accept the duel!").create()));

        net.md_5.bungee.api.chat.TextComponent deny = new net.md_5.bungee.api.chat.TextComponent(ChatColor.RED + "" + ChatColor.BOLD + " [DENY]");
        deny.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, "/duel deny"));
        deny.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                new net.md_5.bungee.api.chat.ComponentBuilder(ChatColor.RED + "Deny the duel.").create()));

        net.md_5.bungee.api.chat.TextComponent line = new net.md_5.bungee.api.chat.TextComponent("  ");
        line.addExtra(accept);
        line.addExtra(deny);
        receiver.spigot().sendMessage(line);
        receiver.sendMessage("");

        // Auto-expire after 60s
        new BukkitRunnable() {
            @Override public void run() {
                if (duelRequests.containsKey(sender) && receiver.equals(duelRequests.get(sender))) {
                    duelRequests.remove(sender);
                    pendingKits.remove(sender);
                    pendingWagers.remove(sender);
                    if (sender.isOnline())   sender.sendMessage(ChatColor.RED + "✖ Your duel request to " + receiver.getName() + " expired.");
                    if (receiver.isOnline()) receiver.sendMessage(ChatColor.RED + "✖ Duel request from " + sender.getName() + " expired.");
                }
            }
        }.runTaskLater(plugin, 20L * 60);
    }

    // Legacy overload
    public void sendRequest(Player sender, Player receiver) {
        sendRequest(sender, receiver, DuelKitManager.DEFAULT_TOURNAMENT_KIT, 0);
    }

    // Wager helpers
    public void setPendingWager(Player sender, double wager) { pendingWagers.put(sender, wager); }
    public double getPendingWager(Player sender) { return pendingWagers.getOrDefault(sender, 0.0); }
    public void clearPendingWager(Player sender) { pendingWagers.remove(sender); }

    public boolean acceptRequest(Player receiver) {
        if (!isHaveRequest(receiver)) return false;
        Player sender = MapUtils.getKeyByValue(duelRequests, receiver);
        if (sender == null || !sender.isOnline()) return false;

        if (isDuelBusy(sender) || isDuelBusy(receiver)) {
            String msg = ChatColor.RED + "✖ Duel cancelled — a player is still tied to a previous duel.";
            sender.sendMessage(msg);
            receiver.sendMessage(msg);
            return false;
        }

        if (isDuelBlockedByTournament(sender, receiver, true)) return false;
        if (isDuelBlockedByCombat(sender, receiver, true)) return false;

        String kitId   = plugin.getDuelKitManager().normalizeDuelKitId(
                pendingKits.getOrDefault(sender, DuelKitManager.DEFAULT_TOURNAMENT_KIT));
        double  wager  = pendingWagers.getOrDefault(sender, 0.0);
        duelRequests.remove(sender);
        pendingKits.remove(sender);
        pendingWagers.remove(sender);

        // Validate wager on accept
        if (wager > 0) {
            double senderBal   = plugin.getEconomyManager().getBalance(sender);
            double receiverBal = plugin.getEconomyManager().getBalance(receiver);
            if (senderBal < wager) {
                sender.sendMessage(ChatColor.RED + "✖ Insufficient balance for wager ($" + String.format("%.0f", wager) + ").");
                receiver.sendMessage(ChatColor.RED + "✖ Duel wager cancelled (sender has insufficient funds).");
                wager = 0;
            } else if (receiverBal < wager) {
                receiver.sendMessage(ChatColor.RED + "✖ You don't have enough to cover the $" + String.format("%.0f", wager) + " wager.");
                sender.sendMessage(ChatColor.RED + "✖ " + receiver.getName() + " can't cover the wager. Duel cancelled.");
                return false;
            }
        }

        DuelArena.Available arena = getNextFreeArena();
        if (arena == null) {
            sender.sendMessage(ChatColor.RED + "✖ No duel arenas are currently available.");
            receiver.sendMessage(ChatColor.RED + "✖ No duel arenas are currently available.");
            return false;
        }

        DuelArena duelArena = arena.activate(sender, receiver, kitId);
        duelArena.setWager(wager);
        if (wager > 0 && !duelArena.holdWagers()) {
            duelArena.stop();
            String msg = ChatColor.RED + "✖ Duel cancelled — a player no longer has enough for the $"
                    + String.format("%.0f", wager) + " wager.";
            sender.sendMessage(msg);
            receiver.sendMessage(msg);
            return false;
        }
        duelArena.start();
        return true;
    }

    private DuelArena.Available getNextFreeArena() {
        for (DuelArena.Available arena : new ArrayList<>(availableArenas)) {
            boolean occupied = activeArenas.stream()
                    .anyMatch(active -> active.getArenaName().equalsIgnoreCase(arena.getArenaName()));
            if (!occupied) return arena;
        }
        return null;
    }

    private boolean isDuelBlockedByTournament(Player a, Player b) {
        return isDuelBlockedByTournament(a, b, false);
    }

    private boolean isDuelBlockedByTournament(Player a, Player b, boolean onAccept) {
        if (plugin.getTournamentManager() == null) return false;
        boolean inA = plugin.getTournamentManager().isInTournament(a);
        boolean inB = plugin.getTournamentManager().isInTournament(b);
        if (!inA && !inB) return false;

        if (onAccept) {
            if (inA && inB) {
                String both = ChatColor.RED + "✖ Duel cancelled — both players are in a tournament.";
                a.sendMessage(both);
                b.sendMessage(both);
            } else if (inA) {
                a.sendMessage(ChatColor.RED + "✖ You cannot duel while in a tournament.");
                b.sendMessage(ChatColor.RED + "✖ Duel cancelled — " + a.getName() + " is in a tournament.");
            } else {
                b.sendMessage(ChatColor.RED + "✖ You cannot accept a duel while in a tournament.");
                a.sendMessage(ChatColor.RED + "✖ " + b.getName() + " is in a tournament.");
            }
        } else {
            if (inA) {
                a.sendMessage(ChatColor.RED + "✖ You cannot duel while in a tournament.");
            }
            if (inB) {
                a.sendMessage(ChatColor.RED + "✖ " + b.getName() + " is in a tournament.");
            }
        }
        return true;
    }

    private boolean isDuelBlockedByCombat(Player a, Player b) {
        return isDuelBlockedByCombat(a, b, false);
    }

    /** When {@code onAccept} is true, pending invite is left intact on failure. */
    private boolean isDuelBlockedByCombat(Player a, Player b, boolean onAccept) {
        if (plugin.getCombatManager() == null) return false;
        boolean taggedA = plugin.getCombatManager().isTagged(a);
        boolean taggedB = plugin.getCombatManager().isTagged(b);
        if (!taggedA && !taggedB) return false;

        if (onAccept) {
            if (taggedA && taggedB) {
                String both = ChatColor.RED + "✖ Duel cancelled — both players are in combat.";
                a.sendMessage(both);
                b.sendMessage(both);
            } else if (taggedA) {
                a.sendMessage(ChatColor.RED + "✖ You cannot start a duel while in combat.");
                b.sendMessage(ChatColor.RED + "✖ Duel cancelled — " + a.getName() + " is in combat.");
            } else {
                b.sendMessage(ChatColor.RED + "✖ You cannot accept a duel while in combat.");
                a.sendMessage(ChatColor.RED + "✖ " + b.getName() + " cannot accept — they are in combat.");
            }
        } else {
            if (taggedA) {
                a.sendMessage(ChatColor.RED + "✖ You cannot send a duel invite while in combat.");
            }
            if (taggedB) {
                a.sendMessage(ChatColor.RED + "✖ " + b.getName() + " is in combat — try again later.");
            }
        }
        return true;
    }

    public boolean denyRequest(Player player) {
        if (isSentRequest(player)) {
            duelRequests.remove(player);
            pendingKits.remove(player);
            pendingWagers.remove(player);
            return true;
        }
        if (isHaveRequest(player)) {
            Player sender = MapUtils.getKeyByValue(duelRequests, player);
            if (sender != null) {
                duelRequests.remove(sender);
                pendingKits.remove(sender);
                pendingWagers.remove(sender);
            }
            return true;
        }
        return false;
    }

    public boolean isHaveRequest(Player receiver) { return duelRequests.containsValue(receiver); }
    public boolean isSentRequest(Player sender)   { return duelRequests.containsKey(sender); }

    // ── Arena queries ─────────────────────────────────────────────────────────

    /**
     * True while this player is still a duel participant (waiting, countdown, fight, or loot teardown).
     * LOOTING must count: {@link DuelArena#letsLoot()} flips to LOOTING during the death event,
     * before KitPvP kill tracking runs.
     */
    public boolean isInDuel(Player player) {
        DuelArena arena = getPlayerArena(player);
        if (arena == null || !arena.isParticipant(player)) return false;
        return arena.getState() != DuelState.AVAILABLE;
    }

    /** True when this death should be handled entirely by the duel system (no KitPvP stats / killstreak). */
    public boolean isActiveFightDeath(Player victim, Player killer) {
        return isSandboxedDuelParticipant(victim) || isSandboxedDuelParticipant(killer);
    }

    private boolean isSandboxedDuelParticipant(Player player) {
        if (player == null) return false;
        if (sandboxedDuelDeaths.contains(player.getUniqueId())) return true;
        return isDuelBusy(player);
    }

    private void markSandboxedDuelDeath(Player... players) {
        for (Player player : players) {
            if (player == null) continue;
            final UUID uuid = player.getUniqueId();
            sandboxedDuelDeaths.add(uuid);
            // Cover same-tick listeners plus 1.8 double-death that can land a tick later.
            Bukkit.getScheduler().runTaskLater(plugin, () -> sandboxedDuelDeaths.remove(uuid), 5L);
        }
    }

    /** Participant or spectator still associated with any non-idle arena phase (incl. LOOTING cleanup). */
    public boolean isDuelBusy(Player player) {
        if (player == null) return false;
        if (isSpectating(player)) return true;
        DuelArena arena = getPlayerArena(player);
        return arena != null && arena.isParticipant(player) && arena.getState() != DuelState.AVAILABLE;
    }

    public void bindPlayersToArena(DuelArena arena, Player... players) {
        if (arena == null || players == null) return;
        for (Player player : players) {
            if (player == null) continue;
            UUID uuid = player.getUniqueId();
            DuelArena previous = activeDuelByPlayer.get(uuid);
            if (previous != null && previous != arena) {
                previous.unbindPlayer(player);
            }
            activeDuelByPlayer.put(uuid, arena);
        }
    }

    public void unbindPlayerFromArena(Player player, DuelArena arena) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        if (arena == null) {
            activeDuelByPlayer.remove(uuid);
            return;
        }
        activeDuelByPlayer.remove(uuid, arena);
    }

    public void clearArenaBindings(DuelArena arena) {
        if (arena == null) return;
        activeDuelByPlayer.entrySet().removeIf(entry -> entry.getValue() == arena);
    }

    public boolean isSpectating(Player player) {
        for (DuelArena a : activeArenas) if (a.isSpectator(player)) return true;
        return false;
    }

    public DuelArena getPlayerArena(Player player) {
        if (player == null) return null;
        UUID uuid = player.getUniqueId();
        DuelArena tracked = activeDuelByPlayer.get(uuid);
        if (tracked != null && activeArenas.contains(tracked) && tracked.isParticipant(player)) {
            return tracked;
        }
        if (tracked != null) {
            activeDuelByPlayer.remove(uuid, tracked);
        }
        for (DuelArena a : activeArenas) {
            if (a.isParticipant(player)) {
                activeDuelByPlayer.put(uuid, a);
                return a;
            }
        }
        return null;
    }

    public DuelArena getArenaForSpectator(Player player) {
        for (DuelArena a : activeArenas) if (a.isSpectator(player)) return a;
        return null;
    }

    public boolean isReleasingFromDuel(UUID uuid) {
        return uuid != null && releasingFromDuel.contains(uuid);
    }

    public void markSkipLeaveRestore(UUID uuid) {
        if (uuid != null) skipLeaveRestore.add(uuid);
    }

    public boolean shouldSkipLeaveRestore(UUID uuid) {
        return uuid != null && skipLeaveRestore.contains(uuid);
    }

    public boolean consumeSkipLeaveRestore(UUID uuid) {
        return uuid != null && skipLeaveRestore.remove(uuid);
    }

    /**
     * Before jail: persist the pre-duel PvP stash and forfeit the match.
     *
     * @return true if a stash was transferred (caller should skip the live-inventory snapshot)
     */
    public boolean preparePlayerForPunishment(UUID uuid, Player online) {
        if (uuid == null) return false;

        Player player = online != null && online.isOnline() ? online : Bukkit.getPlayer(uuid);
        JailManager jail = plugin.getJailManager();
        InventoryManager im = plugin.getInventoryManager();

        DuelArena arena = null;
        if (player != null) {
            arena = getPlayerArena(player);
            if (arena == null) {
                arena = getArenaForSpectator(player);
            }
        }

        if (player != null && arena != null && arena.isParticipant(player)) {
            boolean transferred = persistParticipantStashToJail(uuid, arena.getParticipant(player), jail, im);
            markSkipLeaveRestore(uuid);

            DuelBase opponentBase = arena.getFirstBase().getPlayers().contains(player)
                    ? arena.getSecondBase()
                    : arena.getFirstBase();
            List<Player> opponents = new ArrayList<Player>(opponentBase.getPlayers());

            arena.leave(player, true);
            skipLeaveRestore.remove(uuid);

            for (Player opponent : opponents) {
                if (opponent != null && opponent.isOnline() && !opponent.equals(player)) {
                    opponent.sendMessage(ChatColor.GREEN + "✔ Opponent was punished. Duel ended in your favor.");
                }
            }
            return transferred;
        }

        if (player != null && arena != null && arena.isSpectator(player)) {
            boolean transferred = persistInventoryManagerToJail(uuid, jail, im);
            markSkipLeaveRestore(uuid);
            arena.leave(player, false);
            skipLeaveRestore.remove(uuid);
            return transferred;
        }

        return persistInventoryManagerToJail(uuid, jail, im);
    }

    private boolean persistParticipantStashToJail(UUID uuid, DuelBase base,
                                                JailManager jail, InventoryManager im) {
        boolean transferred = false;
        if (base != null) {
            ItemStack[][] loadout = new ItemStack[2][];
            if (base.takeSavedLoadout(uuid, loadout)) {
                if (jail != null) {
                    jail.persistPreJailItems(uuid, loadout[0], loadout[1]);
                    transferred = true;
                }
            }
        }
        if (!transferred) {
            transferred = persistInventoryManagerToJail(uuid, jail, im);
        } else if (im != null) {
            im.discardSavedInventory(uuid);
        }
        return transferred;
    }

    private boolean persistInventoryManagerToJail(UUID uuid, JailManager jail, InventoryManager im) {
        if (uuid == null || jail == null || im == null) return false;
        if (!im.hasSavedInventory(uuid)) return false;
        ItemStack[] contents = im.takeInventoryContents(uuid);
        ItemStack[] armor = im.takeArmorContents(uuid);
        if (contents == null && armor == null) return false;
        jail.persistPreJailItems(uuid, contents, armor);
        return true;
    }

    /**
     * Full teardown for a duel participant or external spectator.
     * Safe to call multiple times; re-entry guarded per player.
     */
    public void releasePlayerFromDuel(Player player, DuelArena arena, String message) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        if (!releasingFromDuel.add(uuid)) {
            if (arena != null && arena.isParticipant(player)) {
                arena.unbindPlayer(player);
            }
            return;
        }

        try {
            if (arena != null) {
                DuelArena tracked = activeDuelByPlayer.get(uuid);
                if (tracked != null && tracked != arena) {
                    // Scheduled cleanup from an old duel — unbind only; a newer duel owns restore/teleport.
                    arena.unbindPlayer(player);
                    return;
                }
            }

            boolean externalSpectator = arena != null
                    && arena.isSpectator(player) && !arena.isParticipant(player);
            DuelBase participantBase = arena != null ? arena.getParticipant(player) : null;

            if (externalSpectator) {
                arena.broadcastSpectatorLine(player, false);
            }

            if (arena != null) {
                arena.unbindPlayer(player);
            }

            if (plugin.getEventManager() != null) {
                plugin.getEventManager().markSkipNextRespawnKit(uuid);
            }

            Runnable finish = () -> finishReleasePlayerFromDuel(player, participantBase, externalSpectator, message);

            if (player.isDead()) {
                player.spigot().respawn();
                new BukkitRunnable() {
                    @Override public void run() { finish.run(); }
                }.runTaskLater(plugin, 1L);
            } else {
                finish.run();
            }
        } finally {
            releasingFromDuel.remove(uuid);
        }
    }

    private void finishReleasePlayerFromDuel(Player player, DuelBase participantBase,
                                             boolean externalSpectator, String message) {
        if (!player.isOnline()) return;

        if (participantBase != null) {
            participantBase.restoreState(player);
        }

        InventoryManager im = plugin.getInventoryManager();
        if (im.hasSavedInventory(player)) {
            im.restoreInventory(player);
        }

        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.clearTag(player);
            combat.allowNextTeleport(player);
        }

        player.setGameMode(GameMode.SURVIVAL);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setFireTicks(0);
        player.setAllowFlight(false);
        player.setFlying(false);

        for (Player other : Bukkit.getOnlinePlayers()) {
            PlayerVisibilityUtil.show(other, player);
            PlayerVisibilityUtil.show(player, other);
        }

        clearPendingSpawnReturn(player.getUniqueId());
        plugin.getSpawnManager().teleportToSpawnDirect(player);

        if (message != null && !message.isEmpty()) {
            player.sendMessage(message);
        } else if (externalSpectator) {
            player.sendMessage(ChatUtil.color("&7The duel has ended."));
        }
    }

    public void markPendingSpawnReturn(UUID uuid) {
        if (uuid != null) pendingSpawnReturn.add(uuid);
    }

    public void clearPendingSpawnReturn(UUID uuid) {
        if (uuid != null) pendingSpawnReturn.remove(uuid);
    }

    public void clearAllPendingSpawnReturns() {
        pendingSpawnReturn.clear();
    }

    /** Reconnect safety after disconnecting mid-duel (mirrors tournament stale-state cleanup). */
    public void releaseDisconnectedDuelist(Player p) {
        if (p == null || !p.isOnline()) return;

        if (plugin.getEventManager() != null) {
            plugin.getEventManager().markSkipNextRespawnKit(p.getUniqueId());
        }

        if (p.isDead()) {
            p.spigot().respawn();
            new BukkitRunnable() {
                @Override public void run() { finishReleaseDisconnectedDuelist(p); }
            }.runTaskLater(plugin, 1L);
        } else {
            finishReleaseDisconnectedDuelist(p);
        }
    }

    private void finishReleaseDisconnectedDuelist(Player p) {
        if (p == null || !p.isOnline()) return;

        InventoryManager im = plugin.getInventoryManager();
        if (im.hasSavedInventory(p)) {
            im.restoreInventory(p);
        }

        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.clearTag(p);
            combat.allowNextTeleport(p);
        }

        plugin.getSpawnManager().teleportToSpawn(p);
        p.setGameMode(GameMode.SURVIVAL);
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setAllowFlight(false);
        p.setFlying(false);

        for (Player other : Bukkit.getOnlinePlayers()) {
            PlayerVisibilityUtil.show(other, p);
            PlayerVisibilityUtil.show(p, other);
        }

        clearPendingSpawnReturn(p.getUniqueId());
        p.sendMessage(ChatColor.GRAY + "Returned to spawn after disconnecting from a duel.");
    }

    // ── Events ────────────────────────────────────────────────────────────────

    // ── Rematch ───────────────────────────────────────────────────────────────

    /** Record last duel info so both players can /duel rematch. */
    public void recordDuelEnd(Player p1, Player p2, String kitId, double wager) {
        rematchOpponents.put(p1, p2);
        rematchOpponents.put(p2, p1);
        rematchKits.put(p1, kitId);
        rematchKits.put(p2, kitId);
        if (wager > 0) { rematchWagers.put(p1, wager); rematchWagers.put(p2, wager); }
    }

    // ── Post-duel inventory snapshots ─────────────────────────────────────────

    public void storeResultSnapshots(DuelResultSnapshot winnerSnap, DuelResultSnapshot loserSnap) {
        if (winnerSnap != null) putResultSnapshot(winnerSnap);
        if (loserSnap != null) putResultSnapshot(loserSnap);
    }

    private void putResultSnapshot(DuelResultSnapshot snap) {
        resultSnapshots.put(snap.getUuid(), snap);
        resultSnapshotByName.put(snap.getName().toLowerCase(Locale.ROOT), snap.getUuid());
        final UUID uuid = snap.getUuid();
        final long created = snap.getCreatedAtMs();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            DuelResultSnapshot current = resultSnapshots.get(uuid);
            if (current != null && current.getCreatedAtMs() == created) {
                resultSnapshots.remove(uuid, current);
                resultSnapshotByName.remove(current.getName().toLowerCase(Locale.ROOT), uuid);
            }
        }, 20L * 60L); // 60 seconds
    }

    public DuelResultSnapshot getResultSnapshot(String name) {
        if (name == null || name.isEmpty()) return null;
        UUID uuid = resultSnapshotByName.get(name.toLowerCase(Locale.ROOT));
        if (uuid == null) return null;
        DuelResultSnapshot snap = resultSnapshots.get(uuid);
        if (snap == null) return null;
        if (System.currentTimeMillis() - snap.getCreatedAtMs() > RESULT_SNAPSHOT_TTL_MS) {
            resultSnapshots.remove(uuid, snap);
            resultSnapshotByName.remove(name.toLowerCase(Locale.ROOT), uuid);
            return null;
        }
        return snap;
    }

    public void openResultSnapshot(Player viewer, String name) {
        DuelResultSnapshot snap = getResultSnapshot(name);
        if (snap == null) {
            viewer.sendMessage(ChatUtil.color("&cThat duel inventory expired."));
            return;
        }
        DuelResultGUI.open(viewer, snap);
    }

    public Set<String> getResultSnapshotNames() {
        purgeExpiredSnapshots();
        Set<String> names = new HashSet<String>();
        for (DuelResultSnapshot snap : resultSnapshots.values()) {
            names.add(snap.getName());
        }
        return names;
    }

    private void purgeExpiredSnapshots() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, DuelResultSnapshot> entry : new ArrayList<>(resultSnapshots.entrySet())) {
            DuelResultSnapshot snap = entry.getValue();
            if (snap == null || now - snap.getCreatedAtMs() > RESULT_SNAPSHOT_TTL_MS) {
                resultSnapshots.remove(entry.getKey());
                if (snap != null) {
                    resultSnapshotByName.remove(snap.getName().toLowerCase(Locale.ROOT), entry.getKey());
                }
            }
        }
    }

    /**
     * Public result line with clickable names → {@code /duel view <name>}.
     */
    public void broadcastClickableResult(String winnerName, String loserName, String wagerSuffix) {
        TextComponent root = new TextComponent("");
        for (BaseComponent part : TextComponent.fromLegacyText(
                ChatUtil.color("&6&lDUELS &8» &r"))) {
            root.addExtra(part);
        }
        root.addExtra(clickableName(winnerName));
        for (BaseComponent part : TextComponent.fromLegacyText(ChatUtil.color(" &7defeated "))) {
            root.addExtra(part);
        }
        root.addExtra(clickableName(loserName));
        for (BaseComponent part : TextComponent.fromLegacyText(
                ChatUtil.color(" &7in a duel" + (wagerSuffix == null ? "" : wagerSuffix)))) {
            root.addExtra(part);
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            online.spigot().sendMessage(root);
        }
        Bukkit.getConsoleSender().sendMessage(root.toLegacyText());
    }

    private static TextComponent clickableName(String name) {
        TextComponent tc = new TextComponent(name);
        tc.setColor(net.md_5.bungee.api.ChatColor.WHITE);
        tc.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color("&eClick to view &f" + name + "&e's duel inventory")).create()));
        tc.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/duel view " + name));
        return tc;
    }

    /**
     * Send or accept a rematch request.
     * @return true if a rematch was initiated or requested
     */
    public boolean handleRematch(Player player) {
        Player opponent = rematchOpponents.get(player);
        if (opponent == null || !opponent.isOnline()) return false;
        if (isDuelBusy(player) || isDuelBusy(opponent)) {
            player.sendMessage(ChatColor.RED + "✖ Wait for the current duel to finish clearing before rematching.");
            return true;
        }

        String kitId = plugin.getDuelKitManager().normalizeDuelKitId(
                rematchKits.getOrDefault(player, DuelKitManager.DEFAULT_TOURNAMENT_KIT));
        double wager = rematchWagers.getOrDefault(player, 0.0);

        // If opponent has already requested a rematch with us, accept it.
        // (Map is sender → receiver, so for their request to target us,
        //  rematchRequests.get(opponent) must equal this player.)
        if (player.equals(rematchRequests.get(opponent))) {
            if (plugin.getCombatManager() != null
                    && (plugin.getCombatManager().isTagged(player) || plugin.getCombatManager().isTagged(opponent))) {
                String m = ChatColor.RED + "✖ Rematch cannot start — a player is in combat.";
                player.sendMessage(m);
                if (opponent.isOnline()) opponent.sendMessage(m);
                return true;
            }
            rematchRequests.remove(opponent);
            clearRematch(player);
            clearRematch(opponent);
            sendRequest(player, opponent, kitId, wager);
            return true;
        }

        // Send rematch request
        if (plugin.getCombatManager() != null) {
            if (plugin.getCombatManager().isTagged(player)) {
                player.sendMessage(ChatColor.RED + "✖ You cannot request a rematch while in combat.");
                return true;
            }
            if (plugin.getCombatManager().isTagged(opponent)) {
                player.sendMessage(ChatColor.RED + "✖ " + opponent.getName() + " is in combat — try again later.");
                return true;
            }
        }
        rematchRequests.put(player, opponent);
        player.sendMessage(ChatColor.YELLOW + "✔ Rematch request sent to " + opponent.getName() + ".");
        opponent.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "REMATCH REQUEST " + ChatColor.GRAY + "from " + ChatColor.WHITE + player.getName());
        opponent.sendMessage(ChatColor.GRAY + "  Run §e/duel rematch §7to accept.");

        // Expire rematch after 30s
        new BukkitRunnable() {
            @Override public void run() {
                if (rematchRequests.containsKey(player) && opponent.equals(rematchRequests.get(player))) {
                    rematchRequests.remove(player);
                    if (player.isOnline())   player.sendMessage(ChatColor.RED + "✖ Rematch request expired.");
                    if (opponent.isOnline()) opponent.sendMessage(ChatColor.RED + "✖ Rematch request from " + player.getName() + " expired.");
                }
            }
        }.runTaskLater(plugin, 20L * 30);
        return true;
    }

    private void clearRematch(Player p) {
        rematchOpponents.remove(p);
        rematchKits.remove(p);
        rematchWagers.remove(p);
        rematchRequests.remove(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        boolean stale = pendingSpawnReturn.contains(p.getUniqueId())
                || plugin.getInventoryManager().hasSavedInventory(p)
                || isDuelBusy(p);
        if (stale) {
            new BukkitRunnable() {
                @Override public void run() {
                    if (!p.isOnline()) return;
                    sweepStaleDuelState(p);
                    if (isDuelBusy(p)) {
                        DuelArena arena = getPlayerArena(p);
                        if (arena == null) arena = getArenaForSpectator(p);
                        releasePlayerFromDuel(p, arena,
                                ChatColor.GRAY + "Cleared stale duel state after reconnect.");
                    } else {
                        releaseDisconnectedDuelist(p);
                    }
                }
            }.runTaskLater(plugin, 1L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        duelRequests.remove(player);
        pendingKits.remove(player);
        pendingWagers.remove(player);
        rematchRequests.remove(player);
        duelRequests.values().removeIf(t -> t.equals(player));

        boolean wasInDuel = getPlayerArena(player) != null || isSpectating(player);
        if (wasInDuel) {
            markPendingSpawnReturn(player.getUniqueId());
        }

        for (DuelArena arena : new ArrayList<>(activeArenas)) {
            if (arena.isSpectator(player)) {
                arena.leave(player, false);
                break;
            }
        }
        DuelArena arena = getPlayerArena(player);
        if (arena != null) {
            DuelBase opponentBase = arena.getFirstBase().getPlayers().contains(player)
                    ? arena.getSecondBase()
                    : arena.getFirstBase();
            arena.leave(player, true);
            for (Player opponent : opponentBase.getPlayers()) {
                if (opponent != null && opponent.isOnline()) {
                    opponent.sendMessage(ChatColor.GREEN + "✔ Opponent disconnected. Duel ended in your favor.");
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player player = e.getPlayer();
        String message = e.getMessage().toLowerCase();
        String cmd = message.split(" ")[0];
        if (cmd.contains(":")) cmd = "/" + cmd.split(":")[1];

        // Fighting participants — tight allowlist only (+ post-duel inv view)
        if (isInDuel(player)) {
            for (String allowed : ALLOWED_COMMANDS) if (cmd.startsWith(allowed)) return;
            if (isDuelViewCommand(message, cmd)) return;
            e.setCancelled(true);
            player.sendMessage(ChatColor.RED + "✖ Commands disabled during duels!");
            return;
        }

        // External spectators — chat + leave spectate only
        if (!isSpectating(player)) return;
        for (String allowed : ALLOWED_COMMANDS) if (cmd.startsWith(allowed)) return;
        for (String allowed : SPECTATOR_EXIT_COMMANDS) if (cmd.startsWith(allowed)) return;
        if (isSpectatorLeaveDuelCommand(message, cmd)) return;
        if (isDuelViewCommand(message, cmd)) return;

        e.setCancelled(true);
        player.sendMessage(ChatUtil.color("&cLeave spectate first. &7(/leave)"));
    }

    /** `/duel spectate` (no target) and aliases leave spectate; other /duel subs stay blocked. */
    private static boolean isSpectatorLeaveDuelCommand(String messageLower, String root) {
        if (!root.equals("/duel") && !root.equals("/duels") && !root.equals("/1v1")) return false;
        String[] parts = messageLower.trim().split("\\s+");
        if (parts.length < 2) return false;
        return parts[1].equals("spectate") || parts[1].equals("spec");
    }

    /** Practice-style post-duel inventory — safe to open while spectating. */
    private static boolean isDuelViewCommand(String messageLower, String root) {
        if (!root.equals("/duel") && !root.equals("/duels") && !root.equals("/1v1")) return false;
        String[] parts = messageLower.trim().split("\\s+");
        return parts.length >= 2 && parts[1].equals("view");
    }

    /** True for anyone who should not dump kit/own items onto the arena floor. */
    private boolean shouldBlockItemDrops(Player player) {
        return isSpectating(player) || isInDuel(player);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        Player player = e.getPlayer();
        if (!shouldBlockItemDrops(player)) return;
        e.setCancelled(true);
        player.updateInventory();
    }

    /** Q in an open inventory and click-outside drops bypass PlayerDropItemEvent on some 1.8 paths. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrop(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player player = (Player) e.getWhoClicked();
        if (!shouldBlockItemDrops(player)) return;

        ClickType click = e.getClick();
        InventoryAction action = e.getAction();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP
                || action == InventoryAction.DROP_ALL_CURSOR
                || action == InventoryAction.DROP_ONE_CURSOR
                || action == InventoryAction.DROP_ALL_SLOT
                || action == InventoryAction.DROP_ONE_SLOT
                || e.getSlot() == -999) {
            e.setCancelled(true);
            player.updateInventory();
        }
    }

    @EventHandler
    public void onPickup(PlayerPickupItemEvent e) {
        Player player = e.getPlayer();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        if (isSpectating(player)) { e.setCancelled(true); return; }
        e.setCancelled(true);
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        if (isSpectating(e.getPlayer()) || isInDuel(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        if (isSpectating(e.getPlayer()) || isInDuel(e.getPlayer())) e.setCancelled(true);
    }

    /**
     * FIX: Only cancel BLOCK interactions, not air/entity.
     * Cancelling ALL PlayerInteractEvent prevents bow shooting (right-click air = bow draw).
     */
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player player = e.getPlayer();
        boolean inDuel = isInDuel(player);
        boolean spectating = isSpectating(player);

        if (!inDuel && !spectating) return;

        Action action = e.getAction();
        boolean isBlockInteraction = (action == Action.RIGHT_CLICK_BLOCK
                || action == Action.LEFT_CLICK_BLOCK);

        if (spectating) {
            e.setCancelled(true);
            return;
        }

        // During duels: block only true interactive blocks.
        // This keeps throwables usable when clicking the floor directly.
        if (inDuel && isBlockInteraction) {
            if (e.getClickedBlock() == null) return;

            ItemStack hand = player.getItemInHand();
            boolean holdingPotion = hand != null
                    && (hand.getType() == Material.POTION || hand.getType() == Material.GLASS_BOTTLE);
            if (holdingPotion) return;

            Material clicked = e.getClickedBlock().getType();
            if (clicked == Material.CHEST
                    || clicked == Material.TRAPPED_CHEST
                    || clicked == Material.ENDER_CHEST
                    || clicked == Material.WOODEN_DOOR
                    || clicked == Material.IRON_DOOR_BLOCK
                    || clicked == Material.FENCE_GATE
                    || clicked == Material.TRAP_DOOR
                    || clicked == Material.WOOD_BUTTON
                    || clicked == Material.STONE_BUTTON
                    || clicked == Material.LEVER
                    || clicked == Material.ANVIL
                    || clicked == Material.WORKBENCH
                    || clicked == Material.ENCHANTMENT_TABLE) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onDamageByEntity(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player && isSpectating((Player) e.getDamager())) e.setCancelled(true);
    }

    @EventHandler
    public void onTakeDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player player = (Player) e.getEntity();
        if (isSpectating(player)) {
            e.setCancelled(true);
            return;
        }
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        DuelState state = arena.getState();
        if (state == DuelState.AVAILABLE) return;
        if (state == DuelState.LOOTING) {
            e.setCancelled(true);
            return;
        }

        DuelBase base = arena.getParticipant(player);
        if (base != null && !base.getAlivePlayers().contains(player)) {
            e.setCancelled(true);
            return;
        }

        if (state != DuelState.FIGHTING) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player player = e.getEntity();
        if (isSpectating(player)) {
            DuelArena spectatorArena = getArenaForSpectator(player);
            releasePlayerFromDuel(player, spectatorArena,
                    ChatColor.GRAY + "Removed from duel spectate.");
            return;
        }

        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;

        DuelState state = arena.getState();
        if (state == DuelState.LOOTING) {
            // 1.8 can re-fire death after letsLoot() already ended the fight.
            markSandboxedDuelDeath(player, player.getKiller());
            e.getDrops().clear();
            e.setDroppedExp(0);
            return;
        }
        if (state != DuelState.FIGHTING) return;

        // Mark before letsLoot() so later death listeners still sandbox KitPvP stats.
        markSandboxedDuelDeath(player, player.getKiller());

        // KitPvP kill broadcast is suppressed for duels; DuelArena announces the result.

        // No duel mode should create transferable loot drops.
        e.getDrops().clear();

        e.setDroppedExp(0);

        DuelBase participant = arena.getParticipant(player);
        if (participant != null) participant.kill(player);
        if (participant != null && participant.isLost()) arena.letsLoot();
        // Loser stays on death screen until they click respawn; onRespawn() moves them to spectator.
    }

    /**
     * After the player clicks respawn on the death screen — never force {@code spigot().respawn()},
     * which skips the fall pose and snaps them upright before they vanish.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        Player player = e.getPlayer();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;

        DuelBase base = arena.getParticipant(player);
        if (base == null || base.getAlivePlayers().contains(player)) return;

        Location respawnAt = player.getLocation().clone();
        e.setRespawnLocation(respawnAt);

        new BukkitRunnable() {
            @Override public void run() {
                if (!player.isOnline()) return;

                if (arena.getState() == DuelState.FIGHTING || arena.getState() == DuelState.LOOTING) {
                    arena.spectate(player);
                }
            }
        }.runTaskLater(plugin, 1L);
    }

    /**
     * Cancel ender pearl teleports that would leave the arena: countdown / looting,
     * and pre-thrown pearls that land after FIGHTING starts.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        Player player = e.getPlayer();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        if (arena.getState() != DuelState.FIGHTING || !arena.isPearlLandingAllowed(e.getTo())) {
            e.setCancelled(true);
        }
    }

    /**
     * Cancel ender pearl launches for duel participants in WAITING, STARTING, or LOOTING
     * — matches pearl teleport rules so pearls are not consumed without teleporting.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileLaunch(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl)) return;
        if (!(e.getEntity().getShooter() instanceof Player)) return;
        Player player = (Player) e.getEntity().getShooter();
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        DuelState state = arena.getState();
        if (state == DuelState.WAITING || state == DuelState.STARTING || state == DuelState.LOOTING) {
            e.setCancelled(true);
            player.updateInventory();
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player player = e.getPlayer();
        if (!isInDuel(player)) return;
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        Location to = e.getTo(), from = e.getFrom();
        if (to == null || from == null) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()) return;
        DuelState state = arena.getState();
        if (state == DuelState.WAITING || state == DuelState.STARTING) {
            player.teleport(from);
        }
    }

    /** Clears orphaned duel associations (e.g. delayed task after rematch). */
    public void sweepStaleDuelState(Player player) {
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        DuelArena tracked = activeDuelByPlayer.get(uuid);
        if (tracked != null && (!activeArenas.contains(tracked) || !tracked.isParticipant(player))) {
            activeDuelByPlayer.remove(uuid, tracked);
        }
        DuelArena arena = getPlayerArena(player);
        if (arena == null) return;
        if (arena.getState() == DuelState.AVAILABLE || !arena.isParticipant(player)) {
            arena.unbindPlayer(player);
            clearArenaBindings(arena);
        }
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    public Map<Player, Player> getDuelRequests()             { return duelRequests; }
    public Map<Player, String> getPendingKits()             { return pendingKits; }
    public List<DuelArena.Available> getAvailableArenas()    { return availableArenas; }
    public List<DuelArena> getActiveArenas()                 { return activeArenas; }
}
