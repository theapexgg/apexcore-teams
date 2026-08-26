package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.hooks.LunarStaffHook;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.PlayerVisibilityUtil;
import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class StaffManager {

    private final ApexCore plugin;
    private final FreezeHistoryStore freezeHistory;

    private final Set<UUID>              staffMode        = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<UUID>              vanished         = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<UUID>              frozen           = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<UUID, ItemStack[][]> savedInventories = new ConcurrentHashMap<>();
    private final Map<UUID, GameMode>    savedGamemodes   = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean>     savedFlyState    = new ConcurrentHashMap<>();

    public StaffManager(ApexCore plugin) {
        this.plugin = plugin;
        this.freezeHistory = new FreezeHistoryStore(plugin);

        // Pool may still own the staff-mode state, but Apex owns the styled
        // hotbar. Re-apply only changed slots after Pool refreshes its items
        // (for example, after toggling vanish) to avoid visual flicker.
        Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                if (!isPoolStaffModeOwner()) {
                    if (staffMode.isEmpty()) return;
                    for (UUID uuid : staffMode) {
                        Player online = Bukkit.getPlayer(uuid);
                        if (online != null && online.isOnline()) {
                            syncPoolStaffHotbar(online);
                        }
                    }
                    return;
                }
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (isInStaffMode(online)) {
                        syncPoolStaffHotbar(online);
                    }
                }
            }
        }, 1L, 10L);
    }

    public boolean isPoolStaffModeOwner() {
        return false;
    }

    private Plugin getPoolPlugin() {
        Plugin pool = Bukkit.getPluginManager().getPlugin("Pool");
        return pool != null && pool.isEnabled() ? pool : null;
    }

    private Object getPoolData(UUID uuid) throws Exception {
        Plugin pool = getPoolPlugin();
        if (pool == null) return null;
        Object manager = pool.getClass().getMethod("getEssentialsManager").invoke(pool);
        return manager.getClass().getMethod("get", UUID.class).invoke(manager, uuid);
    }

    private boolean getPoolFlag(UUID uuid, String methodName) {
        try {
            Object data = getPoolData(uuid);
            return data != null && Boolean.TRUE.equals(
                    data.getClass().getMethod(methodName).invoke(data));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean setPoolFrozen(Player target, boolean frozenState) {
        try {
            Object data = getPoolData(target.getUniqueId());
            if (data == null) return false;
            data.getClass().getMethod(
                    "setFrozenLocation", org.bukkit.Location.class)
                    .invoke(data, frozenState
                            ? target.getLocation().clone() : null);
            return true;
        } catch (Throwable throwable) {
            plugin.getLogger().warning("[StaffMode] Could not update Pool freeze state for "
                    + target.getName() + ": " + throwable.getMessage());
            return false;
        }
    }

    private boolean invokePoolStaffHandler(
            String methodName, Player player, boolean silent) {
        try {
            Plugin pool = getPoolPlugin();
            if (pool == null) return false;
            Object handler = pool.getClass().getMethod("getStaffHandler").invoke(pool);
            handler.getClass().getMethod(
                    methodName, Player.class, boolean.class)
                    .invoke(handler, player, silent);
            return true;
        } catch (Throwable throwable) {
            plugin.getLogger().warning("[StaffMode] Could not call Pool "
                    + methodName + " for " + player.getName() + ": "
                    + throwable.getMessage());
            return false;
        }
    }

    private void syncPoolStaffHotbar(Player player) {
        boolean changed = false;
        changed |= setStaffSlot(player, 0, StaffItems.ZOOM.build());
        changed |= setStaffSlot(player, 1, StaffItems.INVENTORY_VIEWER.build());
        changed |= setStaffSlot(player, 2, StaffItems.FREEZE.build());
        changed |= setStaffSlot(player, 3, null);
        changed |= setStaffSlot(player, 4, StaffItems.STAFF_MENU.build());
        changed |= setStaffSlot(player, 5, null);
        changed |= setStaffSlot(player, 6, StaffItems.BETTER_VIEW.build());
        changed |= setStaffSlot(player, 7, StaffItems.RANDOM_TP.build());
        changed |= setStaffSlot(player, 8,
                isVanished(player)
                        ? StaffItems.VANISH_ON.build()
                        : StaffItems.VANISH_OFF.build());
        if (changed) player.updateInventory();
    }

    private boolean setStaffSlot(Player player, int slot, ItemStack desired) {
        ItemStack current = player.getInventory().getItem(slot);
        boolean alreadyCorrect = desired == null
                ? current == null
                : current != null && current.isSimilar(desired);
        if (alreadyCorrect) return false;
        player.getInventory().setItem(slot, desired);
        return true;
    }
    private void schedulePoolStaffHotbar(final Player player) {
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (player.isOnline() && isInStaffMode(player)) {
                    syncPoolStaffHotbar(player);
                }
            }
        }, 2L);
    }

    // ─────────────────────────────────────────────
    // STAFF MODE
    // ─────────────────────────────────────────────

    public void toggleStaffMode(Player player) {
        if (isInStaffMode(player)) disableStaffMode(player);
        else enableStaffMode(player);
    }

    public void enableStaffMode(Player player) {
        if (isPoolStaffModeOwner()) {
            if (!isInStaffMode(player)) {
                UUID uuid = player.getUniqueId();
                savedGamemodes.put(uuid, player.getGameMode());
                savedFlyState.put(uuid, player.getAllowFlight());

                boolean invoked = invokePoolStaffHandler(
                        "staffMode", player, true);
                if (invoked && isInStaffMode(player)) {
                    schedulePoolStaffHotbar(player);
                    player.sendMessage(ChatUtil.color(
                            "&8[&6Staff Mode&8] &aEnabled&7. &fVanish and flight are active."));
                    broadcastToStaff(ChatUtil.color(
                            "&8[&6Staff&8] &f" + player.getName()
                                    + " &7entered staff mode."), player);
                } else {
                    savedGamemodes.remove(uuid);
                    savedFlyState.remove(uuid);
                }
            }
            return;
        }

        if (staffMode.contains(player.getUniqueId())) return;
        staffMode.add(player.getUniqueId());

        ItemStack[] contents = player.getInventory().getContents().clone();
        ItemStack[] armor    = player.getInventory().getArmorContents().clone();
        savedInventories.put(player.getUniqueId(), new ItemStack[][] { contents, armor });
        savedGamemodes.put(player.getUniqueId(), player.getGameMode());
        savedFlyState.put(player.getUniqueId(), player.getAllowFlight());

        // Persisted, crash-safe backup. If the server dies mid-session the
        // player's real inventory on disk is the cleared staff loadout; the
        // PlayerData snapshot is the only way to give them their gear back.
        persistInventoryBackup(player, contents, armor);

        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.setGameMode(GameMode.CREATIVE);
        giveStaffItems(player);

        if (!vanished.contains(player.getUniqueId())) enableVanish(player, false);

        player.setAllowFlight(true);
        player.setFlying(true);

        LunarStaffHook.applyStaffTag(player);

        // Immediately reveal invisible players to this staff member (NMS)
        // and force their Apollo nametags visible — don't wait for the tick.
        // Also enable scoreboard team visibility (canSeeFriendlyInvisibles +
        // NameTagVisibility.ALWAYS) mirroring Pool/FFA's approach.
        gg.theapex.core.utils.StaffVisibilityUtil.revealAllTo(player);
        gg.theapex.core.utils.StaffVisibilityUtil.enableStaffScoreboard(player);
        LunarStaffHook.refreshAll();

        player.sendMessage(ChatUtil.color(
                "&8[&6Staff Mode&8] &aEnabled&7. &fVanish and flight are active."));
        broadcastToStaff(ChatUtil.color(
                "&8[&6Staff&8] &f" + player.getName()
                        + " &7entered staff mode."), player);
    }

    public void disableStaffMode(Player player) {
        if (isPoolStaffModeOwner()) {
            if (isInStaffMode(player)) {
                UUID uuid = player.getUniqueId();
                boolean invoked = invokePoolStaffHandler(
                        "unstaffMode", player, true);
                if (invoked && !isInStaffMode(player)) {
                    GameMode savedGM = savedGamemodes.remove(uuid);
                    Boolean savedFly = savedFlyState.remove(uuid);
                    if (savedGM != null) player.setGameMode(savedGM);
                    if (savedFly != null) player.setAllowFlight(savedFly);

                    player.sendMessage(ChatUtil.color(
                            "&8[&6Staff Mode&8] &cDisabled&7. &fInventory and game mode restored."));
                    broadcastToStaff(ChatUtil.color(
                            "&8[&6Staff&8] &f" + player.getName()
                                    + " &7left staff mode."), player);
                }
            }
            return;
        }

        staffMode.remove(player.getUniqueId());

        ItemStack[][] saved = savedInventories.remove(player.getUniqueId());
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        if (saved != null) {
            player.getInventory().setContents(saved[0]);
            player.getInventory().setArmorContents(saved[1]);
        }
        player.updateInventory();

        // In-memory restore succeeded; safe to clear the disk backup.
        clearInventoryBackup(player);

        GameMode savedGM  = savedGamemodes.remove(player.getUniqueId());
        Boolean  savedFly = savedFlyState.remove(player.getUniqueId());
        if (savedGM  != null) player.setGameMode(savedGM);
        if (savedFly != null) player.setAllowFlight(savedFly);
        else player.setAllowFlight(false);

        player.removePotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION);

        if (vanished.contains(player.getUniqueId())) disableVanish(player, false);

        LunarStaffHook.clearStaffTag(player);

        // Restore scoreboard team settings so invisible players are hidden again
        gg.theapex.core.utils.StaffVisibilityUtil.disableStaffScoreboard(player);

        player.sendMessage(ChatUtil.color(
                "&8[&6Staff Mode&8] &cDisabled&7. &fInventory and game mode restored."));
        broadcastToStaff(ChatUtil.color(
                "&8[&6Staff&8] &f" + player.getName()
                        + " &7left staff mode."), player);
    }

    // ─────────────────────────────────────────────
    // VANISH
    // ─────────────────────────────────────────────

    public void toggleVanish(Player player) {
        if (isPoolStaffModeOwner()) {
            if (isVanished(player)) {
                invokePoolStaffHandler("unvanish", player, false);
            } else {
                invokePoolStaffHandler("vanish", player, false);
            }
            schedulePoolStaffHotbar(player);
            return;
        }

        if (vanished.contains(player.getUniqueId())) disableVanish(player, true);
        else enableVanish(player, true);
    }

    public void enableVanish(Player player, boolean message) {
        if (isPoolStaffModeOwner()) {
            invokePoolStaffHandler("vanish", player, !message);
            schedulePoolStaffHotbar(player);
            return;
        }

        vanished.add(player.getUniqueId());
        player.setMetadata("vanished", new FixedMetadataValue(plugin, true));
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.hasPermission("apex.staff.see")) PlayerVisibilityUtil.hideAndDestroy(online, player);
        }
        applyTabVanish(player, true);
        // Refresh Lunar staff tag to show [VANISH] indicator to other staff
        if (staffMode.contains(player.getUniqueId())) {
            LunarStaffHook.applyStaffTag(player);
        }
        updateLocalVanishItem(player);
        if (message) {
            player.sendMessage(ChatUtil.color("&8[&bVANISH&8] &aYou are now invisible."));
            broadcastToStaff(ChatUtil.color("&8[&bVANISH&8] &7" + player.getName() + " &fvanished."), player);
        }
    }

    public void disableVanish(Player player, boolean message) {
        if (isPoolStaffModeOwner()) {
            invokePoolStaffHandler("unvanish", player, !message);
            schedulePoolStaffHotbar(player);
            return;
        }

        vanished.remove(player.getUniqueId());
        player.removeMetadata("vanished", plugin);
        PlayerVisibilityUtil.showToAll(player);
        applyTabVanish(player, false);
        // Refresh Lunar staff tag to remove [VANISH] indicator
        if (staffMode.contains(player.getUniqueId())) {
            LunarStaffHook.applyStaffTag(player);
        }
        updateLocalVanishItem(player);
        if (message) {
            player.sendMessage(ChatUtil.color("&8[&bVANISH&8] &cYou are now visible."));
            broadcastToStaff(ChatUtil.color("&8[&bVANISH&8] &7" + player.getName() + " &fis now visible."), player);
        }
    }

    public void applyVanishToNewPlayer(Player newPlayer) {
        // Immediate hide+destroy — catches players already spawned on the client
        for (UUID uuid : vanished) {
            Player v = Bukkit.getPlayer(uuid);
            if (v != null && !newPlayer.hasPermission("apex.staff.see")) PlayerVisibilityUtil.hideAndDestroy(newPlayer, v);
        }
        // Deferred re-hide — on 1.8.8 the server may send entity spawn packets
        // for existing players *after* PlayerJoinEvent fires, so the immediate
        // hide can miss them. Re-apply 10 ticks later to ensure the vanished
        // player stays hidden.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!newPlayer.isOnline()) return;
            for (UUID uuid : vanished) {
                Player v = Bukkit.getPlayer(uuid);
                if (v != null && !newPlayer.hasPermission("apex.staff.see")) {
                    PlayerVisibilityUtil.hideAndDestroy(newPlayer, v);
                }
            }
        }, 10L);
        // Also update this new player's TAB entry after a short delay (TAB needs to have registered them)
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (UUID uuid : vanished) {
                Player v = Bukkit.getPlayer(uuid);
                if (v != null) applyTabVanish(v, true);
            }
        }, 5L);
    }

    /**
     * Hides or shows a vanished staff member in neznamy TAB's tab list and nametag.
     * For non-staff viewers: clears their suffix so the player appears anonymous;
     * on unvanish: restores clan-based suffix via NametagHook.
     * TAB's own vanish support (metadata "vanished" = true) handles tab list entry visibility
     * if the TAB config has vanish integration enabled.
     */
    private void applyTabVanish(Player player, boolean vanishing) {
        try {
            if (TabAPI.getInstance() == null) return;
            TabPlayer tabPlayer = TabAPI.getInstance().getPlayer(player.getUniqueId());
            if (tabPlayer == null) return;

            if (TabAPI.getInstance().getNameTagManager() != null) {
                if (vanishing) {
                    TabAPI.getInstance().getNameTagManager().setSuffix(tabPlayer, "");
                } else {
                    // Restore the normal suffix for all viewers
                    Clan clan = plugin.getClanManager() != null
                            ? plugin.getClanManager().getClanByPlayer(player) : null;
                    NametagHook.update(player, clan);
                }
            }
        } catch (NoClassDefFoundError | Exception ignored) {}
    }

    // ─────────────────────────────────────────────
    // FREEZE
    // ─────────────────────────────────────────────

    public void freezePlayer(Player target, Player staff) {
        if (isFrozen(target)) {
            staff.sendMessage(ChatUtil.color("&8[&b&lFREEZE&8] &c"
                    + target.getName() + " is already frozen!"));
            return;
        }

        if (isPoolStaffModeOwner()) {
            if (setPoolFrozen(target, true)) {
                freezeHistory.recordFreeze(target, staff);
                target.sendMessage(ChatUtil.color(
                        "&eYou are now &cfrozen&e. You may not continue playing!"));
                staff.sendMessage(ChatUtil.color("&eYou have &cfrozen &e"
                        + target.getName() + "!"));
                LunarStaffHook.applyFreeze(target);
            }
            return;
        }

        frozen.add(target.getUniqueId());
        freezeHistory.recordFreeze(target, staff);

        LunarStaffHook.applyFreeze(target);

        target.sendMessage(ChatUtil.color("&8&m                                        "));
        target.sendMessage(ChatUtil.color("  &c&l⚠ YOU HAVE BEEN FROZEN ⚠"));
        target.sendMessage(ChatUtil.color(""));
        target.sendMessage(ChatUtil.color("  &7Join our Discord immediately for assistance."));
        target.sendMessage(ChatUtil.color("  &7Logging out will result in a &c&lBAN&7."));
        target.sendMessage(ChatUtil.color(""));
        target.sendMessage(ChatUtil.color("  &fDiscord: &bdiscord.gg/theapex"));
        target.sendMessage(ChatUtil.color("&8&m                                        "));

        staff.sendMessage(ChatUtil.color("&8[&b&lFREEZE&8] &aFroze &f" + target.getName() + "&a."));
        broadcastToStaff(ChatUtil.color("&8[&b&lFREEZE&8] &7" + staff.getName() + " &ffroze &7" + target.getName()), staff);
    }

    public void unfreezePlayer(Player target, Player staff) {
        if (isPoolStaffModeOwner()) {
            if (!isFrozen(target)) {
                staff.sendMessage(ChatUtil.color("&c" + target.getName()
                        + " is not frozen."));
                return;
            }
            if (setPoolFrozen(target, false)) {
                target.sendMessage(ChatUtil.color(
                        "&eYou are now &aunfrozen&e. You may continue playing!"));
                staff.sendMessage(ChatUtil.color("&eYou have &aunfrozen &e"
                        + target.getName() + "!"));
                LunarStaffHook.clearFreeze(target);
            }
            return;
        }

        if (!frozen.contains(target.getUniqueId())) {
            staff.sendMessage(ChatUtil.color("&8[&b&lFREEZE&8] &c" + target.getName() + " is not frozen!"));
            return;
        }
        frozen.remove(target.getUniqueId());
        LunarStaffHook.clearFreeze(target);
        target.sendMessage(ChatUtil.color("&8[&b&lFREEZE&8] &aYou have been unfrozen."));
        staff.sendMessage(ChatUtil.color("&8[&b&lFREEZE&8] &aUnfroze &f" + target.getName() + "&a."));
        broadcastToStaff(ChatUtil.color("&8[&b&lFREEZE&8] &7" + staff.getName() + " &funfroze &7" + target.getName()), staff);
    }

    public boolean isFrozen(Player p) {
        return isPoolStaffModeOwner()
                ? getPoolFlag(p.getUniqueId(), "isFrozen")
                : frozen.contains(p.getUniqueId());
    }

    public boolean isFrozen(UUID u) {
        return isPoolStaffModeOwner()
                ? getPoolFlag(u, "isFrozen")
                : frozen.contains(u);
    }

    public long getLastFreezeTimestamp(UUID uuid) {
        FreezeHistoryStore.FreezeRecord record = freezeHistory.get(uuid);
        return record == null ? 0L : record.getTimestamp();
    }

    public String getLastFreezeStaff(UUID uuid) {
        FreezeHistoryStore.FreezeRecord record = freezeHistory.get(uuid);
        return record == null ? "Unknown" : record.getStaffName();
    }


    // ─────────────────────────────────────────────
    // APEX STAFF ITEMS LAYOUT
    // ─────────────────────────────────────────────
    // Slot 0: Zoom (Compass)
    // Slot 1: Inventory Viewer (Book)
    // Slot 2: Freeze Player (Packed Ice)
    // Slot 3: Empty
    // Slot 4: Staff Menu (Nether Star)
    // Slot 5: Empty
    // Slot 6: Better View (White Carpet)
    // Slot 7: Random Teleport (Clock)
    // Slot 8: Vanish Enabled/Disabled (Dye)

    private void giveStaffItems(Player player) {
        player.getInventory().clear();
        player.getInventory().setItem(0, StaffItems.ZOOM.build());
        player.getInventory().setItem(1, StaffItems.INVENTORY_VIEWER.build());
        player.getInventory().setItem(2, StaffItems.FREEZE.build());
        player.getInventory().setItem(4, StaffItems.STAFF_MENU.build());
        player.getInventory().setItem(6, StaffItems.BETTER_VIEW.build());
        player.getInventory().setItem(7, StaffItems.RANDOM_TP.build());
        player.getInventory().setItem(8,
                isVanished(player)
                        ? StaffItems.VANISH_ON.build()
                        : StaffItems.VANISH_OFF.build());
        player.updateInventory();
    }
    private void updateLocalVanishItem(Player player) {
        if (isPoolStaffModeOwner() || !staffMode.contains(player.getUniqueId())) return;
        player.getInventory().setItem(8,
                vanished.contains(player.getUniqueId())
                        ? StaffItems.VANISH_ON.build()
                        : StaffItems.VANISH_OFF.build());
        player.updateInventory();
    }
    public void refreshStaffTools(Player player) {
        if (!isInStaffMode(player)) return;
        if (isPoolStaffModeOwner()) {
            syncPoolStaffHotbar(player);
        } else {
            giveStaffItems(player);
        }
        player.sendMessage(ChatUtil.color("&8[&eSTAFF&8] &aStaff tools refreshed."));
    }

    public boolean teleportToRandomPlayer(Player staff) {
        List<Player> targets = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.equals(staff)) continue;
            if (isInStaffMode(online)) continue;
            targets.add(online);
        }
        if (targets.isEmpty()) return false;
        Player target = targets.get(new Random().nextInt(targets.size()));
        staff.teleport(target.getLocation());
        staff.sendMessage(ChatUtil.color("&8[&d&lRANDOM TP&8] &7Teleported to &f" + target.getName() + "&7."));
        return true;
    }

    // ─────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────

    public void broadcastToStaff(String message, Player exclude) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("apex.staff.see") && !online.equals(exclude)) {
                online.sendMessage(message);
            }
        }
    }

    public boolean isInStaffMode(Player p) {
        return isPoolStaffModeOwner()
                ? getPoolFlag(p.getUniqueId(), "isStaffMode")
                : staffMode.contains(p.getUniqueId());
    }

    public boolean isVanished(Player p) {
        return isPoolStaffModeOwner()
                ? getPoolFlag(p.getUniqueId(), "isVanish")
                : vanished.contains(p.getUniqueId());
    }

    public boolean isVanished(UUID u) {
        return isPoolStaffModeOwner()
                ? getPoolFlag(u, "isVanish")
                : vanished.contains(u);
    }

    // Called from PlayerQuitEvent
    public void handleQuit(Player player) {
        UUID uuid = player.getUniqueId();

        // Pool restores its inventory on quit but hard-codes Survival.
        // Reapply the state captured before staff mode after Pool finishes.
        if (isPoolStaffModeOwner()) {
            GameMode savedGM = savedGamemodes.remove(uuid);
            Boolean savedFly = savedFlyState.remove(uuid);
            if (savedGM != null) player.setGameMode(savedGM);
            if (savedFly != null) player.setAllowFlight(savedFly);
        }

        // Restore inventory silently so it persists on disk
        if (staffMode.contains(uuid)) {
            ItemStack[][] saved = savedInventories.remove(uuid);
            if (saved != null) {
                player.getInventory().setContents(saved[0]);
                player.getInventory().setArmorContents(saved[1]);
            }
            // Restore the gamemode too so next login doesn't keep them in
            // creative with no tools.
            GameMode savedGM  = savedGamemodes.remove(uuid);
            Boolean  savedFly = savedFlyState.remove(uuid);
            if (savedGM != null) player.setGameMode(savedGM);
            if (savedFly != null) player.setAllowFlight(savedFly);

            staffMode.remove(uuid);
            // Inventory was restored in-memory -> disk snapshot will contain
            // the real inventory. The persisted backup is now stale.
            clearInventoryBackup(player);
        }

        if (vanished.contains(uuid)) {
            vanished.remove(uuid);
            PlayerVisibilityUtil.showToAll(player);
        }

        // Clear Lunar staff tag on quit
        LunarStaffHook.clearStaffTag(player);

        // Frozen → Jail (not ban) on quit
        if (frozen.contains(uuid)) {
            frozen.remove(uuid);
            LunarStaffHook.clearFreeze(uuid);
            plugin.getJailManager().jailPlayer(uuid); // Uses YOUR existing jailPlayer()
            broadcastToStaff(
                    ChatUtil.color("&8[&b&lFREEZE&8] &c" + player.getName()
                            + " &fdisconnected while frozen &8— &csent to jail."),
                    null
            );
        }
    }

    /**
     * Called on login after PlayerData is loaded. If the server crashed while
     * the player was in staff mode, the real inventory on disk is empty —
     * restore it from the persisted PlayerData snapshot.
     *
     * @return true if a crash-recovery restore happened.
     */
    public boolean restoreCrashBackup(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null || !data.isStaffModePersisted()) return false;

        String invB64   = data.getStaffInventoryBackup();
        String armorB64 = data.getStaffArmorBackup();
        boolean restored = false;
        try {
            if (invB64 != null && !invB64.isEmpty()) {
                ItemStack[] contents = BukkitSerialization.itemStackArrayFromBase64(invB64);
                if (contents != null) { player.getInventory().setContents(contents); restored = true; }
            }
            if (armorB64 != null && !armorB64.isEmpty()) {
                ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(armorB64);
                if (armor != null) { player.getInventory().setArmorContents(armor); restored = true; }
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("[StaffManager] Crash-recovery restore failed for "
                    + player.getName() + ": " + ex.getMessage());
        }
        clearInventoryBackup(player);
        if (restored) {
            player.sendMessage(ChatUtil.color("&8[&eSTAFF&8] &7Your inventory was restored from a &6crash-safe backup&7."));
            plugin.getLogger().info("[StaffManager] Restored crash-safe inventory backup for " + player.getName());
        }
        return restored;
    }

    private void persistInventoryBackup(Player player, ItemStack[] contents, ItemStack[] armor) {
        try {
            PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
            if (data == null) return;
            data.setStaffInventoryBackup(BukkitSerialization.toBase64(contents));
            data.setStaffArmorBackup(BukkitSerialization.toBase64(armor));
            data.setStaffModePersisted(true);
            // Immediate flush — we MUST have this on disk before the next
            // crash window, otherwise the backup is useless.
            plugin.getPlayerDataManager().saveData(player.getUniqueId());
        } catch (Exception ex) {
            plugin.getLogger().warning("[StaffManager] Failed to persist inventory backup for "
                    + player.getName() + ": " + ex.getMessage());
        }
    }

    private void clearInventoryBackup(Player player) {
        try {
            PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
            if (data == null) return;
            data.setStaffInventoryBackup(null);
            data.setStaffArmorBackup(null);
            data.setStaffModePersisted(false);
            plugin.getPlayerDataManager().saveData(player.getUniqueId());
        } catch (Exception ignored) {}
    }
}
