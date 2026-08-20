package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.StoredDuelKit;
import gg.theapex.core.managers.DuelKitManager;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMessages;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class TournamentKitEditorGUIHandler implements Listener {

    private static final long CONFIRM_MS = 30_000L;

    private final ApexCore plugin;
    private final DuelKitManager kitManager;
    private final TournamentManager tournamentManager;

    private final Map<UUID, String> pendingDelete = new HashMap<>();
    private final Map<UUID, Long> pendingDeleteExpiry = new HashMap<>();
    private final Map<UUID, String> pendingReset = new HashMap<>();
    private final Map<UUID, Long> pendingResetExpiry = new HashMap<>();
    private final Set<UUID> awaitingKitId = new HashSet<>();
    private final Set<UUID> awaitingDisplayName = new HashSet<>();
    private final Map<UUID, String> pendingCreateId = new HashMap<>();
    private final Map<UUID, String> pendingCreateDisplayName = new HashMap<>();

    public TournamentKitEditorGUIHandler(ApexCore plugin) {
        this.plugin = plugin;
        this.kitManager = plugin.getDuelKitManager();
        this.tournamentManager = plugin.getTournamentManager();
    }

    public void openList(Player player) {
        clearChatState(player.getUniqueId());
        new TournamentKitEditorGUI(plugin).open(player);
    }

    public void openLoadoutEditor(Player player, String kitId, boolean creatingNew) {
        StoredDuelKit kit = kitManager.resolve(kitId);
        boolean builtin = !kit.isCustom() && DuelKitManager.enumFromId(kitId) != null;
        TournamentKitLoadoutGUI gui = new TournamentKitLoadoutGUI(kitId, creatingNew, false);
        Inventory inv = gui.createInventory(kit.getContents(), kit.getArmor(), builtin);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public void openPreview(Player player, String kitId) {
        StoredDuelKit kit = kitManager.resolve(kitId);
        boolean builtin = !kit.isCustom() && DuelKitManager.enumFromId(kitId) != null;
        TournamentKitLoadoutGUI gui = new TournamentKitLoadoutGUI(kitId, false, true);
        Inventory inv = gui.createInventory(kit.getContents(), kit.getArmor(), builtin);
        player.openInventory(inv);
    }

    // ── List GUI clicks ───────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onListClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof TournamentKitEditorGUI)) return;

        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        TournamentKitEditorGUI gui = (TournamentKitEditorGUI) holder;
        int slot = e.getRawSlot();
        int topSize = e.getView().getTopInventory().getSize();
        if (slot < 0 || slot >= topSize) return;

        if (slot == 45) {
            if (gui.prevPage()) gui.render(p);
            return;
        }
        if (slot == 53) {
            if (gui.nextPage()) gui.render(p);
            return;
        }
        if (slot == 49) {
            p.closeInventory();
            awaitingKitId.add(p.getUniqueId());
            TournamentMessages.send(p, "&7Type the new kit id in chat (&ccancel&7 to abort):");
            TournamentMessages.send(p, "&7Use lowercase letters, numbers, underscores.");
            return;
        }
        if (slot == 51) {
            kitManager.load();
            TournamentMessages.send(p, "&aKits reloaded from config.");
            gui.render(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.5f);
            return;
        }

        String kitId = gui.getKitAtSlot(slot);
        if (kitId == null) return;

        ClickType click = e.getClick();
        InventoryAction action = e.getAction();
        boolean shift = e.isShiftClick()
                || click == ClickType.SHIFT_LEFT
                || click == ClickType.SHIFT_RIGHT
                || action == InventoryAction.MOVE_TO_OTHER_INVENTORY;

        if (shift) {
            handleShiftListClick(p, gui, kitId);
            return;
        }

        if (click == ClickType.RIGHT) {
            p.closeInventory();
            openPreview(p, kitId);
            return;
        }

        if (click == ClickType.LEFT || click == ClickType.NUMBER_KEY) {
            p.closeInventory();
            openLoadoutEditor(p, kitId, false);
        }
    }

    private void handleShiftListClick(Player p, TournamentKitEditorGUI gui, String kitId) {
        if (kitManager.isCustom(kitId)) {
            if (tournamentManager.isActive()
                    && kitId.equalsIgnoreCase(tournamentManager.getActiveKitId())) {
                TournamentMessages.send(p, "&cCannot delete kit — active tournament is using it.");
                return;
            }
            UUID uid = p.getUniqueId();
            if (isDeleteConfirmPending(uid, kitId)) {
                clearDeletePending(uid);
                kitManager.deleteCustomKit(kitId);
                TournamentMessages.send(p, "&aDeleted custom kit &f" + kitId);
                gui.render(p);
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 0.5f);
                return;
            }
            pendingDelete.put(uid, kitId);
            pendingDeleteExpiry.put(uid, System.currentTimeMillis() + CONFIRM_MS);
            TournamentMessages.send(p, "&cDelete custom kit &f" + kitId + "&c?");
            TournamentMessages.send(p, "&7Confirm: shift-click again, type &fyes&7, or &f/t yes&7.");
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 0.8f);
            return;
        }

        UUID uid = p.getUniqueId();
        if (!kitManager.hasOverride(kitId)) {
            TournamentMessages.send(p, "&7Kit &f" + kitId + " &7has no override to reset.");
            return;
        }
        if (isResetConfirmPending(uid, kitId)) {
            clearResetPending(uid);
            kitManager.resetOverride(kitId);
            TournamentMessages.send(p, "&aReset &f" + kitId + " &ato default loadout.");
            gui.render(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.2f);
            return;
        }
        pendingReset.put(uid, kitId);
        pendingResetExpiry.put(uid, System.currentTimeMillis() + CONFIRM_MS);
        TournamentMessages.send(p, "&eReset override for &f" + kitId + "&e?");
        TournamentMessages.send(p, "&7Confirm: shift-click again or type &fyes&7.");
    }

    // ── Loadout GUI clicks ────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoadoutClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof TournamentKitLoadoutGUI)) return;

        Player p = (Player) e.getWhoClicked();
        TournamentKitLoadoutGUI gui = (TournamentKitLoadoutGUI) holder;
        int rawSlot = e.getRawSlot();
        int topSize = e.getView().getTopInventory().getSize();

        if (rawSlot >= 0 && rawSlot < topSize) {
            if (gui.isReadOnly()) {
                e.setCancelled(true);
                if (rawSlot == TournamentKitLoadoutGUI.SLOT_CANCEL) {
                    p.closeInventory();
                    scheduleReopenList(p);
                }
                return;
            }
            if (TournamentKitLoadoutGUI.isControlSlot(rawSlot)) {
                e.setCancelled(true);
                handleControlClick(p, gui, rawSlot);
                return;
            }
            if (!TournamentKitLoadoutGUI.isEditableSlot(rawSlot)) {
                e.setCancelled(true);
            }
            return;
        }

        if (gui.isReadOnly()) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoadoutDrag(InventoryDragEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof TournamentKitLoadoutGUI)) return;
        TournamentKitLoadoutGUI gui = (TournamentKitLoadoutGUI) holder;
        if (gui.isReadOnly()) {
            e.setCancelled(true);
            return;
        }
        int topSize = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize && !TournamentKitLoadoutGUI.isEditableSlot(raw)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onLoadoutClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        InventoryHolder holder = e.getInventory().getHolder();
        if (!(holder instanceof TournamentKitLoadoutGUI)) return;
        // No auto-save on close — explicit save only.
    }

    private void handleControlClick(Player p, TournamentKitLoadoutGUI gui, int slot) {
        Inventory top = p.getOpenInventory().getTopInventory();
        String kitId = gui.getKitId();

        if (slot == TournamentKitLoadoutGUI.SLOT_SAVE) {
            ItemStack[] contents = DuelKitManager.extractLoadoutFromEditor(top);
            ItemStack[] armor = kitManager.extractArmorFromEditor(top);
            if (gui.isCreatingNew()) {
                String displayName = pendingCreateDisplayName.remove(p.getUniqueId());
                pendingCreateId.remove(p.getUniqueId());
                if (displayName == null) displayName = kitId;
                kitManager.createCustomKit(kitId, displayName, contents, armor);
                TournamentMessages.send(p, "&aCreated custom kit &f" + kitId);
            } else {
                kitManager.saveLoadout(kitId, contents, armor);
                TournamentMessages.send(p, "&aSaved kit &f" + kitId);
                if (tournamentManager.isActive()) {
                    TournamentMessages.send(p, "&7Active tournament matches keep current gear until next match.");
                }
            }
            p.closeInventory();
            scheduleReopenList(p);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
            return;
        }

        if (slot == TournamentKitLoadoutGUI.SLOT_RESET) {
            kitManager.resetOverride(kitId);
            TournamentMessages.send(p, "&aReset &f" + kitId + " &ato default.");
            p.closeInventory();
            scheduleReopenList(p);
            return;
        }

        if (slot == TournamentKitLoadoutGUI.SLOT_CANCEL) {
            pendingCreateId.remove(p.getUniqueId());
            pendingCreateDisplayName.remove(p.getUniqueId());
            p.closeInventory();
            scheduleReopenList(p);
            return;
        }

        if (slot == TournamentKitLoadoutGUI.SLOT_COPY) {
            ItemStack[] playerContents = p.getInventory().getContents();
            ItemStack[] playerArmor = p.getInventory().getArmorContents();
            for (int i = 0; i < 36; i++) {
                ItemStack item = i < playerContents.length ? playerContents[i] : null;
                top.setItem(i, item == null ? null : item.clone());
            }
            for (int i = 0; i < 4; i++) {
                ItemStack item = i < playerArmor.length ? playerArmor[i] : null;
                top.setItem(TournamentKitLoadoutGUI.ARMOR_START + i, item == null ? null : item.clone());
            }
            p.updateInventory();
            TournamentMessages.send(p, "&7Copied your inventory into the editor.");
            p.playSound(p.getLocation(), Sound.ITEM_PICKUP, 1f, 1f);
        }
    }

    // ── Chat flow ─────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        UUID uid = p.getUniqueId();
        String raw = e.getMessage();
        if (raw == null) return;

        if (awaitingKitId.contains(uid)) {
            e.setCancelled(true);
            awaitingKitId.remove(uid);
            String input = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "");
            if (input.equals("cancel") || input.isEmpty()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    TournamentMessages.send(p, "&7Cancelled.");
                    scheduleReopenList(p);
                });
                return;
            }
            if (!kitManager.isValidNewKitId(input)) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    TournamentMessages.send(p, "&cInvalid or duplicate kit id: &f" + input);
                    scheduleReopenList(p);
                });
                return;
            }
            pendingCreateId.put(uid, input);
            awaitingDisplayName.add(uid);
            Bukkit.getScheduler().runTask(plugin, () ->
                    TournamentMessages.send(p, "&7Display name for &f" + input + "&7 (&ccancel&7 to abort):"));
            return;
        }

        if (awaitingDisplayName.contains(uid)) {
            e.setCancelled(true);
            awaitingDisplayName.remove(uid);
            String input = raw.trim();
            if (input.equalsIgnoreCase("cancel") || input.isEmpty()) {
                pendingCreateId.remove(uid);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    TournamentMessages.send(p, "&7Cancelled.");
                    scheduleReopenList(p);
                });
                return;
            }
            String kitId = pendingCreateId.remove(uid);
            if (kitId == null) {
                Bukkit.getScheduler().runTask(plugin, () -> scheduleReopenList(p));
                return;
            }
            pendingCreateDisplayName.put(uid, input);
            Bukkit.getScheduler().runTask(plugin, () -> openLoadoutEditor(p, kitId, true));
            return;
        }

        if (!pendingDelete.containsKey(uid) && !pendingReset.containsKey(uid)) return;

        if (isCancelMessage(raw)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                clearDeletePending(uid);
                clearResetPending(uid);
                TournamentMessages.send(p, "&7Kit action cancelled.");
                scheduleReopenList(p);
            });
            return;
        }

        if (!isConfirmMessage(raw)) return;

        e.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> confirmPendingDelete(p));
    }

    public boolean confirmPendingDelete(Player p) {
        UUID uid = p.getUniqueId();
        String kitId = pendingDelete.get(uid);
        if (kitId != null && isDeleteConfirmPending(uid, kitId)) {
            if (tournamentManager.isActive()
                    && kitId.equalsIgnoreCase(tournamentManager.getActiveKitId())) {
                TournamentMessages.send(p, "&cCannot delete — active tournament uses this kit.");
                clearDeletePending(uid);
                return false;
            }
            clearDeletePending(uid);
            kitManager.deleteCustomKit(kitId);
            TournamentMessages.send(p, "&aDeleted custom kit &f" + kitId);
            scheduleReopenList(p);
            return true;
        }

        String resetId = pendingReset.get(uid);
        if (resetId != null && isResetConfirmPending(uid, resetId)) {
            clearResetPending(uid);
            kitManager.resetOverride(resetId);
            TournamentMessages.send(p, "&aReset &f" + resetId + " &ato default.");
            scheduleReopenList(p);
            return true;
        }

        return false;
    }

    public boolean cancelPendingAction(Player p) {
        UUID uid = p.getUniqueId();
        if (!pendingDelete.containsKey(uid) && !pendingReset.containsKey(uid)
                && !awaitingKitId.contains(uid) && !awaitingDisplayName.contains(uid)
                && !pendingCreateId.containsKey(uid)) {
            return false;
        }
        clearChatState(uid);
        TournamentMessages.send(p, "&7Kit editor action cancelled.");
        scheduleReopenList(p);
        return true;
    }

    public boolean hasPendingAction(UUID uid) {
        return pendingDelete.containsKey(uid) || pendingReset.containsKey(uid)
                || awaitingKitId.contains(uid) || awaitingDisplayName.contains(uid);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        clearChatState(e.getPlayer().getUniqueId());
    }

    private void clearChatState(UUID uid) {
        pendingDelete.remove(uid);
        pendingDeleteExpiry.remove(uid);
        pendingReset.remove(uid);
        pendingResetExpiry.remove(uid);
        awaitingKitId.remove(uid);
        awaitingDisplayName.remove(uid);
        pendingCreateId.remove(uid);
        pendingCreateDisplayName.remove(uid);
    }

    private void scheduleReopenList(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) openList(p);
        }, 2L);
    }

    private boolean isDeleteConfirmPending(UUID uid, String kitId) {
        if (!pendingDelete.containsKey(uid)) return false;
        Long expiry = pendingDeleteExpiry.get(uid);
        if (expiry != null && System.currentTimeMillis() > expiry) {
            clearDeletePending(uid);
            return false;
        }
        return kitId.equalsIgnoreCase(pendingDelete.get(uid));
    }

    private boolean isResetConfirmPending(UUID uid, String kitId) {
        if (!pendingReset.containsKey(uid)) return false;
        Long expiry = pendingResetExpiry.get(uid);
        if (expiry != null && System.currentTimeMillis() > expiry) {
            clearResetPending(uid);
            return false;
        }
        return kitId.equalsIgnoreCase(pendingReset.get(uid));
    }

    private void clearDeletePending(UUID uid) {
        pendingDelete.remove(uid);
        pendingDeleteExpiry.remove(uid);
    }

    private void clearResetPending(UUID uid) {
        pendingReset.remove(uid);
        pendingResetExpiry.remove(uid);
    }

    private static boolean isConfirmMessage(String raw) {
        String m = raw.trim().toLowerCase(Locale.ROOT);
        if (m.startsWith("/")) return false;
        m = m.replaceAll("[^a-z]", "");
        return m.equals("yes") || m.equals("y") || m.equals("confirm") || m.equals("ok");
    }

    private static boolean isCancelMessage(String raw) {
        String m = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return m.equals("cancel") || m.equals("no") || m.equals("abort");
    }
}
