package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelKitManager;
import gg.theapex.core.managers.KitManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;

public class KitEditorGUIHandler implements Listener {

    private static final long CONFIRM_MS = 30_000L;
    private static final String PREFIX = ChatUtil.channel("KITS");

    private final ApexCore plugin;
    private final KitManager kitManager;

    private final Map<UUID, String> pendingDelete = new HashMap<UUID, String>();
    private final Map<UUID, Long> pendingDeleteExpiry = new HashMap<UUID, Long>();
    private final Set<UUID> awaitingKitId = new HashSet<UUID>();
    private final Set<UUID> awaitingDisplayName = new HashSet<UUID>();
    private final Map<UUID, String> pendingCreateId = new HashMap<UUID, String>();
    private final Map<UUID, String> pendingCreateDisplayName = new HashMap<UUID, String>();

    private enum MetaField { DISPLAY, DESCRIPTION, ICON, COOLDOWN, PERMISSION }
    private final Map<UUID, MetaField> awaitingMetaField = new HashMap<UUID, MetaField>();
    private final Map<UUID, String> metaEditKitId = new HashMap<UUID, String>();

    public KitEditorGUIHandler(ApexCore plugin) {
        this.plugin = plugin;
        this.kitManager = plugin.getKitManager();
    }

    public void openList(Player player) {
        clearChatState(player.getUniqueId());
        new KitEditorGUI(plugin).open(player);
    }

    public void openLoadoutEditor(Player player, String kitId, boolean creatingNew) {
        KitManager.Kit kit = kitManager.getKit(kitId);
        ItemStack[] contents = kitManager.getKitContents(kitId);
        ItemStack[] armor = kitManager.getKitArmor(kitId);
        KitLoadoutEditorGUI gui = new KitLoadoutEditorGUI(kitId, creatingNew, false);
        Inventory inv = gui.createInventory(contents, armor);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public void openPreview(Player player, String kitId) {
        ItemStack[] contents = kitManager.getKitContents(kitId);
        ItemStack[] armor = kitManager.getKitArmor(kitId);
        KitLoadoutEditorGUI gui = new KitLoadoutEditorGUI(kitId, false, true);
        Inventory inv = gui.createInventory(contents, armor);
        player.openInventory(inv);
    }

    public void openSettings(Player player, String kitId) {
        KitManager.Kit kit = kitManager.getKit(kitId);
        if (kit == null) return;
        KitSettingsGUI gui = new KitSettingsGUI(kitId);
        player.openInventory(gui.createInventory(kit));
        player.playSound(player.getLocation(), Sound.CLICK, 1f, 1f);
    }

    // ── List GUI ──────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onListClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof KitEditorGUI)) return;

        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        KitEditorGUI gui = (KitEditorGUI) holder;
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
            msg(p, "&7Type the new kit id in chat (&ccancel&7 to abort):");
            msg(p, "&7Use lowercase letters, numbers, underscores.");
            return;
        }
        if (slot == 51) {
            kitManager.reloadFromConfig();
            msg(p, "&aKits reloaded from &fkits.yml&a.");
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

        if (shift && click == ClickType.SHIFT_RIGHT) {
            p.closeInventory();
            openSettings(p, kitId);
            return;
        }

        if (shift) {
            handleShiftDelete(p, gui, kitId);
            return;
        }

        if (click == ClickType.MIDDLE) {
            Player target = kitManager.getNearestLookedAtPlayer(p);
            if (target == null) {
                msg(p, "&cNo player in your line of sight within 30 blocks.");
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            kitManager.claimVoucherKit(target, kitId);
            msg(p, "&aGave &f" + kitId + " &ato &f" + target.getName() + "&a.");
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

    private void handleShiftDelete(Player p, KitEditorGUI gui, String kitId) {
        UUID uid = p.getUniqueId();
        if (isDeleteConfirmPending(uid, kitId)) {
            clearDeletePending(uid);
            kitManager.deleteKit(kitId);
            msg(p, "&aDeleted kit &f" + kitId);
            gui.render(p);
            p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 0.5f);
            return;
        }
        pendingDelete.put(uid, kitId);
        pendingDeleteExpiry.put(uid, System.currentTimeMillis() + CONFIRM_MS);
        msg(p, "&cDelete kit &f" + kitId + "&c?");
        msg(p, "&7Confirm: shift-click again or type &fyes&7.");
        p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 0.8f);
    }

    // ── Loadout GUI ───────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoadoutClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof KitLoadoutEditorGUI)) return;

        Player p = (Player) e.getWhoClicked();
        KitLoadoutEditorGUI gui = (KitLoadoutEditorGUI) holder;
        int rawSlot = e.getRawSlot();
        int topSize = e.getView().getTopInventory().getSize();

        if (rawSlot >= 0 && rawSlot < topSize) {
            if (gui.isReadOnly()) {
                e.setCancelled(true);
                if (rawSlot == KitLoadoutEditorGUI.SLOT_CANCEL) {
                    p.closeInventory();
                    scheduleReopenList(p);
                }
                return;
            }
            if (KitLoadoutEditorGUI.isControlSlot(rawSlot)) {
                e.setCancelled(true);
                handleLoadoutControl(p, gui, rawSlot);
                return;
            }
            if (!KitLoadoutEditorGUI.isEditableSlot(rawSlot)) {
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
        if (!(holder instanceof KitLoadoutEditorGUI)) return;
        KitLoadoutEditorGUI gui = (KitLoadoutEditorGUI) holder;
        if (gui.isReadOnly()) {
            e.setCancelled(true);
            return;
        }
        int topSize = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize && !KitLoadoutEditorGUI.isEditableSlot(raw)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    // ── Settings GUI ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSettingsClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(holder instanceof KitSettingsGUI)) return;

        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        KitSettingsGUI gui = (KitSettingsGUI) holder;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getView().getTopInventory().getSize()) return;

        if (slot == KitSettingsGUI.SLOT_BACK) {
            p.closeInventory();
            scheduleReopenList(p);
            return;
        }

        if (slot == KitSettingsGUI.SLOT_MENU) {
            kitManager.toggleMenuVisible(gui.getKitId());
            KitManager.Kit kit = kitManager.getKit(gui.getKitId());
            if (kit != null) {
                p.openInventory(new KitSettingsGUI(gui.getKitId()).createInventory(kit));
            }
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.2f);
            return;
        }

        MetaField field = null;
        if (slot == KitSettingsGUI.SLOT_DISPLAY) field = MetaField.DISPLAY;
        else if (slot == KitSettingsGUI.SLOT_DESC) field = MetaField.DESCRIPTION;
        else if (slot == KitSettingsGUI.SLOT_ICON) field = MetaField.ICON;
        else if (slot == KitSettingsGUI.SLOT_COOLDOWN) field = MetaField.COOLDOWN;
        else if (slot == KitSettingsGUI.SLOT_PERM) field = MetaField.PERMISSION;

        if (field != null) {
            p.closeInventory();
            metaEditKitId.put(p.getUniqueId(), gui.getKitId());
            awaitingMetaField.put(p.getUniqueId(), field);
            msg(p, metaPrompt(field));
        }
    }

    private String metaPrompt(MetaField field) {
        switch (field) {
            case DISPLAY: return "&7New display name (&ccancel&7 to abort):";
            case DESCRIPTION: return "&7New description — use \\n for lines (&ccancel&7):";
            case ICON: return "&7Material name for icon (&ccancel&7):";
            case COOLDOWN: return "&7Cooldown in seconds (&ccancel&7):";
            case PERMISSION: return "&7Permission node, or &fnone&7 (&ccancel&7):";
            default: return "";
        }
    }

    private void handleLoadoutControl(Player p, KitLoadoutEditorGUI gui, int slot) {
        Inventory top = p.getOpenInventory().getTopInventory();
        String kitId = gui.getKitId();

        if (slot == KitLoadoutEditorGUI.SLOT_SAVE) {
            ItemStack[] contents = DuelKitManager.extractLoadoutFromEditor(top);
            ItemStack[] armor = plugin.getDuelKitManager().extractArmorFromEditor(top);
            if (gui.isCreatingNew()) {
                String displayName = pendingCreateDisplayName.remove(p.getUniqueId());
                pendingCreateId.remove(p.getUniqueId());
                if (displayName == null) displayName = kitId;
                kitManager.createKit(kitId, displayName, contents, armor);
                msg(p, "&aCreated kit &f" + kitId);
            } else {
                kitManager.saveKitLoadout(kitId, contents, armor);
                msg(p, "&aSaved kit &f" + kitId);
            }
            p.closeInventory();
            scheduleReopenList(p);
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.2f);
            return;
        }

        if (slot == KitLoadoutEditorGUI.SLOT_META) {
            p.closeInventory();
            openSettings(p, kitId);
            return;
        }

        if (slot == KitLoadoutEditorGUI.SLOT_CANCEL) {
            pendingCreateId.remove(p.getUniqueId());
            pendingCreateDisplayName.remove(p.getUniqueId());
            p.closeInventory();
            scheduleReopenList(p);
            return;
        }

        if (slot == KitLoadoutEditorGUI.SLOT_COPY) {
            ItemStack[] playerContents = p.getInventory().getContents();
            ItemStack[] playerArmor = p.getInventory().getArmorContents();
            for (int i = 0; i < 36; i++) {
                ItemStack item = i < playerContents.length ? playerContents[i] : null;
                top.setItem(i, item == null ? null : item.clone());
            }
            for (int i = 0; i < 4; i++) {
                ItemStack item = i < playerArmor.length ? playerArmor[i] : null;
                top.setItem(KitLoadoutEditorGUI.ARMOR_START + i, item == null ? null : item.clone());
            }
            p.updateInventory();
            msg(p, "&7Copied your inventory into the editor.");
            p.playSound(p.getLocation(), Sound.ITEM_PICKUP, 1f, 1f);
        }
    }

    // ── Chat ──────────────────────────────────────────────────────────────────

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
                    msg(p, "&7Cancelled.");
                    scheduleReopenList(p);
                });
                return;
            }
            if (!kitManager.isValidNewKitId(input)) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    msg(p, "&cInvalid or duplicate kit id: &f" + input);
                    scheduleReopenList(p);
                });
                return;
            }
            pendingCreateId.put(uid, input);
            awaitingDisplayName.add(uid);
            Bukkit.getScheduler().runTask(plugin, () ->
                    msg(p, "&7Display name for &f" + input + "&7 (&ccancel&7 to abort):"));
            return;
        }

        if (awaitingDisplayName.contains(uid)) {
            e.setCancelled(true);
            awaitingDisplayName.remove(uid);
            String input = raw.trim();
            if (input.equalsIgnoreCase("cancel") || input.isEmpty()) {
                pendingCreateId.remove(uid);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    msg(p, "&7Cancelled.");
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

        if (awaitingMetaField.containsKey(uid)) {
            e.setCancelled(true);
            MetaField field = awaitingMetaField.remove(uid);
            String kitId = metaEditKitId.remove(uid);
            String input = raw.trim();
            if (input.equalsIgnoreCase("cancel") || kitId == null) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    msg(p, "&7Cancelled.");
                    openSettings(p, kitId != null ? kitId : "");
                });
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> applyMetaEdit(p, kitId, field, input));
            return;
        }

        if (!pendingDelete.containsKey(uid)) return;

        if (isCancelMessage(raw)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                clearDeletePending(uid);
                msg(p, "&7Delete cancelled.");
                scheduleReopenList(p);
            });
            return;
        }

        if (!isConfirmMessage(raw)) return;

        e.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            String kitId = pendingDelete.get(uid);
            if (kitId != null && isDeleteConfirmPending(uid, kitId)) {
                clearDeletePending(uid);
                kitManager.deleteKit(kitId);
                msg(p, "&aDeleted kit &f" + kitId);
            }
            scheduleReopenList(p);
        });
    }

    private void applyMetaEdit(Player p, String kitId, MetaField field, String input) {
        KitManager.Kit kit = kitManager.getKit(kitId);
        if (kit == null) {
            msg(p, "&cKit not found.");
            scheduleReopenList(p);
            return;
        }
        switch (field) {
            case DISPLAY:
                kitManager.updateKitMetadata(kitId, input, kit.getDescription(), kit.getIcon(),
                        kit.getCooldownSeconds(), kit.getPermission(), kit.getLevelReq(), kit.isMenuVisible());
                break;
            case DESCRIPTION:
                kitManager.updateKitMetadata(kitId, kit.getDisplayName(), input.replace("\\n", "\n"),
                        kit.getIcon(), kit.getCooldownSeconds(), kit.getPermission(), kit.getLevelReq(), kit.isMenuVisible());
                break;
            case ICON:
                Material mat;
                try {
                    mat = Material.valueOf(input.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    msg(p, "&cUnknown material: &f" + input);
                    openSettings(p, kitId);
                    return;
                }
                kitManager.updateKitMetadata(kitId, kit.getDisplayName(), kit.getDescription(), mat,
                        kit.getCooldownSeconds(), kit.getPermission(), kit.getLevelReq(), kit.isMenuVisible());
                break;
            case COOLDOWN:
                try {
                    long cd = Long.parseLong(input.replaceAll("[^0-9]", ""));
                    kitManager.updateKitMetadata(kitId, kit.getDisplayName(), kit.getDescription(), kit.getIcon(),
                            cd, kit.getPermission(), kit.getLevelReq(), kit.isMenuVisible());
                } catch (NumberFormatException ex) {
                    msg(p, "&cInvalid number.");
                    openSettings(p, kitId);
                    return;
                }
                break;
            case PERMISSION:
                String perm = input.equalsIgnoreCase("none") ? null : input;
                kitManager.updateKitMetadata(kitId, kit.getDisplayName(), kit.getDescription(), kit.getIcon(),
                        kit.getCooldownSeconds(), perm, kit.getLevelReq(), kit.isMenuVisible());
                break;
            default:
                break;
        }
        msg(p, "&aUpdated &f" + kitId + "&a.");
        openSettings(p, kitId);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        clearChatState(e.getPlayer().getUniqueId());
    }

    private void scheduleReopenList(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (p.isOnline()) openList(p);
            }
        }, 1L);
    }

    private void clearChatState(UUID uid) {
        awaitingKitId.remove(uid);
        awaitingDisplayName.remove(uid);
        pendingCreateId.remove(uid);
        pendingCreateDisplayName.remove(uid);
        awaitingMetaField.remove(uid);
        metaEditKitId.remove(uid);
        clearDeletePending(uid);
    }

    private boolean isDeleteConfirmPending(UUID uid, String kitId) {
        Long exp = pendingDeleteExpiry.get(uid);
        return kitId.equals(pendingDelete.get(uid)) && exp != null && System.currentTimeMillis() < exp;
    }

    private void clearDeletePending(UUID uid) {
        pendingDelete.remove(uid);
        pendingDeleteExpiry.remove(uid);
    }

    private static boolean isConfirmMessage(String raw) {
        String m = raw.trim().toLowerCase(Locale.ROOT);
        return m.equals("yes") || m.equals("y") || m.equals("confirm") || m.equals("ok");
    }

    private static boolean isCancelMessage(String raw) {
        String m = raw.trim().toLowerCase(Locale.ROOT);
        return m.equals("cancel") || m.equals("no") || m.equals("n");
    }

    private void msg(Player p, String message) {
        p.sendMessage(PREFIX + ChatUtil.color(message));
    }
}
