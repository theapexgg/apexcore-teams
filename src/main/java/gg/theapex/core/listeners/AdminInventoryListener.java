package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.inventory.InvSeeHolder;
import gg.theapex.core.stafflogs.StaffLogType;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class AdminInventoryListener implements Listener {

    private final ApexCore plugin;
    /** Viewer -> target UUID (ender chest). */
    private final Map<UUID, UUID> offlineEnderEditors = new HashMap<>();
    /** Viewer -> touched invsee slots (0-39) for online invsee sessions. */
    private final Map<UUID, Set<Integer>> onlineInvSeeTouchedSlots = new HashMap<>();
    /** Viewer -> baseline target snapshot at online invsee open (0-39). */
    private final Map<UUID, ItemStack[]> onlineInvSeeBaselines = new HashMap<>();
    /** Viewer -> target name for online/offline audit entries. */
    private final Map<UUID, String> invSeeTargetNames = new HashMap<>();
    /** Viewer -> baseline target snapshot at offline invsee open (0-39). */
    private final Map<UUID, ItemStack[]> offlineInvSeeBaselines = new HashMap<>();

    public AdminInventoryListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openOnlineInventory(Player admin, Player target) {
        InvSeeHolder holder = new InvSeeHolder(target.getUniqueId(), true);
        Inventory inv = Bukkit.createInventory(holder, InvSeeHolder.SIZE, invSeeTitle(true, target.getName()));
        fillFromPlayer(inv, target);
        fillUnusedInvSeeSlots(inv);
        clearOnlineInvSeeState(admin.getUniqueId());
        if (canEditInvSee(admin)) {
            onlineInvSeeTouchedSlots.put(admin.getUniqueId(), new HashSet<>());
            onlineInvSeeBaselines.put(admin.getUniqueId(), snapshotTarget(target));
            invSeeTargetNames.put(admin.getUniqueId(), target.getName());
        }
        admin.openInventory(inv);
        if (canEditInvSee(admin)) {
            admin.sendMessage(ChatUtil.channel("INVSEE") + ChatUtil.color("&7Viewing &f" + target.getName()
                    + "&7's inventory &8(&7editable&8)."));
        } else {
            admin.sendMessage(ChatUtil.channel("INVSEE") + ChatUtil.color("&7Viewing &f" + target.getName()
                    + "&7's inventory &8(&7view-only&8)."));
        }
    }

    public void openOfflineInventory(Player admin, UUID targetId, String targetName) {
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(targetId, targetName);
        if (data == null) {
            admin.sendMessage(ChatColor.RED + "Could not load data for " + targetName);
            return;
        }

        InvSeeHolder holder = new InvSeeHolder(targetId, false);
        Inventory inv = Bukkit.createInventory(holder, InvSeeHolder.SIZE, invSeeTitle(false, targetName));

        if (data.getInventoryData() != null) {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(data.getInventoryData());
            if (items != null) {
                for (int i = 0; i < Math.min(items.length, 36); i++) {
                    if (items[i] != null) inv.setItem(i, items[i]);
                }
            }
        }

        if (data.getArmorData() != null) {
            ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(data.getArmorData());
            if (armor != null) {
                for (int i = 0; i < Math.min(armor.length, 4); i++) {
                    if (armor[i] != null) inv.setItem(InvSeeHolder.ARMOR_START + i, armor[i]);
                }
            }
        }

        fillUnusedInvSeeSlots(inv);

        if (canEditInvSee(admin)) {
            offlineInvSeeBaselines.put(admin.getUniqueId(), snapshotInventoryGui(inv));
            invSeeTargetNames.put(admin.getUniqueId(), targetName);
        }

        admin.openInventory(inv);
        if (canEditInvSee(admin)) {
            admin.sendMessage(ChatUtil.channel("INVSEE") + ChatUtil.color("&7Viewing &f" + targetName
                    + "&7's saved inventory"));
        } else {
            admin.sendMessage(ChatUtil.channel("INVSEE") + ChatUtil.color("&7Viewing &f" + targetName
                    + "&7's saved inventory"));
        }
    }

    public void openOfflineEnderChest(Player admin, UUID targetId, String targetName, int size) {
        Player online = Bukkit.getPlayer(targetId);
        if (online != null && online.isOnline()) {
            admin.sendMessage(ChatColor.RED + "That player is online. Wait until they close their ender chest.");
            return;
        }
        if (plugin.getEnderChestCommand() != null
                && !plugin.getEnderChestCommand().tryLockChest(targetId, admin.getUniqueId())) {
            admin.sendMessage(ChatColor.RED + "That ender chest is already open.");
            return;
        }

        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(targetId, targetName);
        if (data == null) {
            if (plugin.getEnderChestCommand() != null) {
                plugin.getEnderChestCommand().unlockChest(targetId, admin.getUniqueId());
            }
            admin.sendMessage(ChatColor.RED + "Could not load data.");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, size, ChatColor.LIGHT_PURPLE + "Offline EC: " + targetName);

        if (data.getEnderChestData() != null) {
            ItemStack[] items = BukkitSerialization.itemStackArrayFromBase64(data.getEnderChestData());
            ItemStack[] resized = new ItemStack[size];
            System.arraycopy(items, 0, resized, 0, Math.min(items.length, size));
            inv.setContents(resized);
        }

        offlineEnderEditors.put(admin.getUniqueId(), targetId);
        admin.openInventory(inv);
        admin.sendMessage(ChatColor.YELLOW + "Editing offline Ender Chest. Close to save.");
    }

    /** Matches other Apex GUIs; 1.8 titles cap at 32 chars so long names are trimmed. */
    private static String invSeeTitle(boolean online, String playerName) {
        String name = playerName == null || playerName.isEmpty() ? "Unknown" : playerName;
        if (name.length() > 16) {
            name = name.substring(0, 14) + "..";
        }
        if (online) {
            return ChatUtil.color("&8» &b&lInventory &8— &f" + name);
        }
        return ChatUtil.color("&8» &c&lOffline &8— &f" + name);
    }

    private static void fillFromPlayer(Inventory inv, Player target) {
        ItemStack[] contents = target.getInventory().getContents();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = (i < contents.length) ? contents[i] : null;
            inv.setItem(i, cloneOrNull(stack));
        }
        ItemStack[] armor = target.getInventory().getArmorContents();
        for (int i = 0; i < 4; i++) {
            ItemStack stack = (i < armor.length) ? armor[i] : null;
            inv.setItem(InvSeeHolder.ARMOR_START + i, cloneOrNull(stack));
        }
    }

    private static void fillUnusedInvSeeSlots(Inventory inv) {
        if (inv == null) return;
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.DARK_GRAY + " ");
            pane.setItemMeta(meta);
        }
        for (int i = 40; i < Math.min(InvSeeHolder.SIZE, inv.getSize()); i++) {
            inv.setItem(i, pane);
        }
    }

    private static boolean isPaddingSlot(int rawSlot, int topSize) {
        return rawSlot >= 40 && rawSlot < topSize && rawSlot < InvSeeHolder.SIZE;
    }

    private static void applyTouchedGuiToPlayer(Inventory inv, Player target, Set<Integer> touchedSlots) {
        if (touchedSlots == null || touchedSlots.isEmpty()) return;
        PlayerInventory tInv = target.getInventory();
        for (Integer slot : touchedSlots) {
            if (slot == null) continue;
            int s = slot;
            if (s < 0 || s >= 40) continue;
            if (s < 36) {
                tInv.setItem(s, cloneOrNull(inv.getItem(s)));
            } else {
                ItemStack[] armor = tInv.getArmorContents();
                armor[s - InvSeeHolder.ARMOR_START] = cloneOrNull(inv.getItem(s));
                tInv.setArmorContents(armor);
            }
        }
        target.updateInventory();
    }

    private static boolean canEditInvSee(Player player) {
        return player.isOp() || player.hasPermission("apex.admin") || player.hasPermission("apex.staff");
    }

    private static ItemStack cloneOrNull(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return null;
        return stack.clone();
    }

    private static boolean isInvSeeTop(Inventory top) {
        return top != null && top.getHolder() instanceof InvSeeHolder;
    }

    private static ItemStack[] snapshotTarget(Player target) {
        ItemStack[] snapshot = new ItemStack[40];
        ItemStack[] contents = target.getInventory().getContents();
        for (int i = 0; i < 36; i++) {
            snapshot[i] = cloneOrNull(i < contents.length ? contents[i] : null);
        }
        ItemStack[] armor = target.getInventory().getArmorContents();
        for (int i = 0; i < 4; i++) {
            snapshot[InvSeeHolder.ARMOR_START + i] = cloneOrNull(i < armor.length ? armor[i] : null);
        }
        return snapshot;
    }

    private static boolean stackEquals(ItemStack a, ItemStack b) {
        if (a == null || a.getType() == Material.AIR) a = null;
        if (b == null || b.getType() == Material.AIR) b = null;
        if (a == null || b == null) return a == b;
        return a.equals(b);
    }

    private void clearOnlineInvSeeState(UUID viewerId) {
        onlineInvSeeTouchedSlots.remove(viewerId);
        onlineInvSeeBaselines.remove(viewerId);
        offlineInvSeeBaselines.remove(viewerId);
        invSeeTargetNames.remove(viewerId);
    }

    private Set<Integer> touchedSlotsFor(UUID viewerId) {
        return onlineInvSeeTouchedSlots.computeIfAbsent(viewerId, ignored -> new HashSet<>());
    }

    private static boolean isManagedSlot(int rawSlot, int topSize) {
        return rawSlot >= 0 && rawSlot < topSize && rawSlot < 40;
    }

    private boolean markClickTouchedSlots(InventoryClickEvent e, UUID viewerId, int topSize) {
        if (e.getRawSlot() < 0) return false;
        Set<Integer> touched = touchedSlotsFor(viewerId);
        int before = touched.size();
        if (e.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR) {
            for (int i = 0; i < Math.min(topSize, 40); i++) touched.add(i);
            return touched.size() > before;
        }
        if (isManagedSlot(e.getRawSlot(), topSize)) {
            touched.add(e.getRawSlot());
        } else {
            // Complex click actions can mutate multiple top slots; conservatively mark all.
            switch (e.getAction()) {
                case MOVE_TO_OTHER_INVENTORY:
                    for (int i = 0; i < Math.min(topSize, 40); i++) touched.add(i);
                    break;
                default:
                    break;
            }
        }
        return touched.size() > before;
    }

    private static ItemStack[] snapshotInventoryGui(Inventory inv) {
        ItemStack[] snapshot = new ItemStack[40];
        if (inv == null) return snapshot;
        for (int i = 0; i < Math.min(40, inv.getSize()); i++) {
            snapshot[i] = cloneOrNull(inv.getItem(i));
        }
        return snapshot;
    }

    private void logInvSeeChanges(Player admin, UUID targetId, String targetName, ItemStack[] before, ItemStack[] after) {
        if (plugin.getStaffLogManager() == null || admin == null || before == null || after == null) return;
        List<String> changes = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            ItemStack b = i < before.length ? before[i] : null;
            ItemStack a = i < after.length ? after[i] : null;
            if (stackEquals(b, a)) continue;
            String action = (b == null || b.getType() == Material.AIR) ? "ADDED"
                    : (a == null || a.getType() == Material.AIR) ? "REMOVED" : "CHANGED";
            changes.add("slot=" + i + " " + action + " before=" + describeItem(b) + " after=" + describeItem(a));
        }
        if (changes.isEmpty()) return;
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("changes", changes);
        details.put("changeCount", changes.size());
        details.put("targetOnline", Bukkit.getPlayer(targetId) != null);
        plugin.getStaffLogManager().append(StaffLogType.INVSEE, admin.getUniqueId(), admin.getName(),
                targetId, targetName, admin.getName() + " edited " + targetName + "'s inventory (" + changes.size() + " change(s))", details);
    }

    private static String describeItem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return "AIR";
        StringBuilder sb = new StringBuilder(item.getType().name()).append(":").append(item.getDurability()).append("x").append(item.getAmount());
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            sb.append(" name=").append(item.getItemMeta().getDisplayName().replace('§', '&'));
        }
        return sb.toString();
    }

    private boolean hasUntouchedDivergence(UUID viewerId, Player target) {
        ItemStack[] baseline = onlineInvSeeBaselines.get(viewerId);
        if (baseline == null || baseline.length < 40) return false;
        Set<Integer> touched = onlineInvSeeTouchedSlots.get(viewerId);
        ItemStack[] current = snapshotTarget(target);
        for (int slot = 0; slot < 40; slot++) {
            if (touched != null && touched.contains(slot)) continue;
            if (!stackEquals(baseline[slot], current[slot])) {
                return true;
            }
        }
        return false;
    }

    @EventHandler
    public void onInvSeeClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player viewer = (Player) e.getWhoClicked();
        Inventory top = e.getView().getTopInventory();
        if (!isInvSeeTop(top)) return;
        InvSeeHolder holder = (InvSeeHolder) top.getHolder();

        if (!canEditInvSee(viewer)) {
            e.setCancelled(true);
            if (holder.isOnline()) {
                Player target = Bukkit.getPlayer(holder.getTargetId());
                if (target == null || !target.isOnline()) {
                    viewer.sendMessage(ChatColor.RED + "Target went offline.");
                    viewer.closeInventory();
                }
            }
            return;
        }

        if (isPaddingSlot(e.getRawSlot(), top.getSize())) {
            e.setCancelled(true);
            return;
        }

        if (!holder.isOnline()) return; // Offline invsee edits are saved on close for trusted staff.

        Player target = Bukkit.getPlayer(holder.getTargetId());
        if (target == null || !target.isOnline()) {
            e.setCancelled(true);
            viewer.sendMessage(ChatColor.RED + "Target went offline.");
            viewer.closeInventory();
            return;
        }

        if (!markClickTouchedSlots(e, viewer.getUniqueId(), top.getSize())) return;
        Set<Integer> touchedSlots = new HashSet<>(touchedSlotsFor(viewer.getUniqueId()));

        // Sync online target inventory after click mutations are applied.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!viewer.isOnline()) return;
            if (!viewer.getOpenInventory().getTopInventory().equals(top)) return;
            applyTouchedGuiToPlayer(top, target, touchedSlots);
        });
    }

    @EventHandler
    public void onInvSeeDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player viewer = (Player) e.getWhoClicked();
        Inventory top = e.getView().getTopInventory();
        if (!isInvSeeTop(top)) return;
        if (!canEditInvSee(viewer)) {
            e.setCancelled(true);
            return;
        }

        InvSeeHolder holder = (InvSeeHolder) top.getHolder();

        boolean touchesTop = false;
        int topSize = top.getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize) {
                touchesTop = true;
                break;
            }
        }
        if (!touchesTop) return;
        for (int raw : e.getRawSlots()) {
            if (isPaddingSlot(raw, topSize)) {
                e.setCancelled(true);
                return;
            }
        }

        if (!holder.isOnline()) return; // Offline edits are applied on close for staff.

        Set<Integer> touched = touchedSlotsFor(viewer.getUniqueId());
        for (int raw : e.getRawSlots()) {
            if (isManagedSlot(raw, topSize)) touched.add(raw);
        }
        Set<Integer> touchedSnapshot = new HashSet<>(touched);

        Player target = Bukkit.getPlayer(holder.getTargetId());
        if (target == null || !target.isOnline()) {
            e.setCancelled(true);
            viewer.sendMessage(ChatColor.RED + "Target went offline.");
            viewer.closeInventory();
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!viewer.isOnline()) return;
            if (!viewer.getOpenInventory().getTopInventory().equals(top)) return;
            applyTouchedGuiToPlayer(top, target, touchedSnapshot);
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        Player admin = (Player) e.getPlayer();
        Inventory top = e.getInventory();
        if (top != null && top.getHolder() instanceof InvSeeHolder) {
            persistInvSeeOnClose(admin, top, true);
        } else {
            clearOnlineInvSeeState(admin.getUniqueId());
        }
        persistOfflineEnderChest(admin, top, true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player admin = event.getPlayer();
        persistOpenOfflineInventories(admin, true);
    }

    /** Autosave/disable: write staff offline invsee/EC into PlayerData without dropping the lock. */
    public void flushOpenEditors(boolean closeSessions) {
        for (Player admin : Bukkit.getOnlinePlayers()) {
            persistOpenOfflineInventories(admin, closeSessions);
        }
    }

    public void persistOpenOfflineInventories(Player admin, boolean closeSession) {
        if (admin == null) return;
        Inventory top = null;
        try {
            top = admin.getOpenInventory().getTopInventory();
        } catch (Exception ignored) {
        }
        if (top != null && top.getHolder() instanceof InvSeeHolder) {
            persistInvSeeOnClose(admin, top, closeSession);
        }
        persistOfflineEnderChest(admin, top, closeSession);
    }

    private void persistInvSeeOnClose(Player admin, Inventory top, boolean closeSession) {
        if (!canEditInvSee(admin)) {
            if (closeSession) clearOnlineInvSeeState(admin.getUniqueId());
            return;
        }
        InvSeeHolder holder = (InvSeeHolder) top.getHolder();
        UUID adminId = admin.getUniqueId();
        if (holder.isOnline()) {
            Player target = Bukkit.getPlayer(holder.getTargetId());
            if (target != null && target.isOnline()) {
                Set<Integer> touched = onlineInvSeeTouchedSlots.get(adminId);
                if (touched != null && !touched.isEmpty()) {
                    if (closeSession && hasUntouchedDivergence(adminId, target)) {
                        admin.sendMessage(ChatColor.YELLOW + "Target inventory changed while viewing; preserving untouched slots.");
                    }
                    applyTouchedGuiToPlayer(top, target, touched);
                    if (closeSession) {
                        logInvSeeChanges(admin, holder.getTargetId(), invSeeTargetNames.getOrDefault(adminId, target.getName()),
                                onlineInvSeeBaselines.get(adminId), snapshotTarget(target));
                    }
                }
            }
        } else {
            PlayerData data = plugin.getPlayerDataManager().getOrLoadData(holder.getTargetId(), null);
            if (data != null) {
                ItemStack[] mainContents = new ItemStack[36];
                for (int i = 0; i < 36; i++) mainContents[i] = top.getItem(i);
                ItemStack[] armorContents = new ItemStack[4];
                for (int i = 0; i < 4; i++) armorContents[i] = top.getItem(InvSeeHolder.ARMOR_START + i);
                data.setInventoryData(BukkitSerialization.toBase64(mainContents));
                data.setArmorData(BukkitSerialization.toBase64(armorContents));
                if (closeSession) {
                    plugin.getPlayerDataManager().saveDataDirectly(data);
                    logInvSeeChanges(admin, holder.getTargetId(), invSeeTargetNames.getOrDefault(adminId, data.getName()),
                            offlineInvSeeBaselines.get(adminId), snapshotInventoryGui(top));
                    admin.sendMessage(ChatColor.GREEN + "Offline inventory saved.");
                }
            }
        }
        if (closeSession) clearOnlineInvSeeState(adminId);
    }

    private void persistOfflineEnderChest(Player admin, Inventory inventory, boolean closeSession) {
        UUID adminId = admin.getUniqueId();
        UUID targetId = offlineEnderEditors.get(adminId);
        if (targetId == null) return;

        boolean looksLikeEc = inventory != null && inventory.getTitle() != null
                && inventory.getTitle().startsWith(ChatColor.LIGHT_PURPLE + "Offline EC:");
        if (looksLikeEc) {
            PlayerData data = plugin.getPlayerDataManager().getOrLoadData(targetId, null);
            if (data != null) {
                data.setEnderChestData(BukkitSerialization.toBase64(inventory.getContents()));
                if (closeSession) {
                    plugin.getPlayerDataManager().saveDataDirectly(data);
                    admin.sendMessage(ChatColor.GREEN + "Offline Ender Chest saved.");
                }
            }
        }
        if (closeSession) {
            offlineEnderEditors.remove(adminId);
            if (plugin.getEnderChestCommand() != null) {
                plugin.getEnderChestCommand().unlockChest(targetId, adminId);
            }
        }
    }
}
