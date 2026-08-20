package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamPermission;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.StaffLogManager;
import gg.theapex.core.stafflogs.StaffLogType;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class ClanVaultLogListener implements Listener {

    private final ApexCore plugin;
    private final Map<String, ItemStack[]> openSnapshots = new HashMap<String, ItemStack[]>();

    public ClanVaultLogListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVaultClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        Clan clan = resolveClanFromTitle(event.getView().getTitle());
        if (clan == null) return;
        if (isStaffForeignVault(player, clan)) return;

        boolean topClick = event.getRawSlot() < event.getView().getTopInventory().getSize();
        InventoryAction action = event.getAction();

        boolean movingIntoVault = false;
        boolean movingOutOfVault = false;

        if (topClick) {
            // Clicking vault slots
            if (action == InventoryAction.PLACE_ALL || action == InventoryAction.PLACE_ONE
                    || action == InventoryAction.PLACE_SOME || action == InventoryAction.SWAP_WITH_CURSOR) {
                movingIntoVault = event.getCursor() != null && event.getCursor().getType() != org.bukkit.Material.AIR;
                movingOutOfVault = event.getCurrentItem() != null && event.getCurrentItem().getType() != org.bukkit.Material.AIR
                        && action == InventoryAction.SWAP_WITH_CURSOR;
            }
            if (action == InventoryAction.PICKUP_ALL || action == InventoryAction.PICKUP_HALF
                    || action == InventoryAction.PICKUP_ONE || action == InventoryAction.PICKUP_SOME
                    || action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                movingOutOfVault = event.getCurrentItem() != null && event.getCurrentItem().getType() != org.bukkit.Material.AIR;
            }
            if (action == InventoryAction.HOTBAR_SWAP || action == InventoryAction.HOTBAR_MOVE_AND_READD) {
                movingOutOfVault = true;
                movingIntoVault = true;
            }
        } else if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
            // Shift-click from player inv into vault
            movingIntoVault = true;
        }

        if (event.getClick() == ClickType.NUMBER_KEY && topClick) {
            movingOutOfVault = true;
            movingIntoVault = true;
        }

        if (movingIntoVault && !clan.hasTeamPermission(player.getUniqueId(), TeamPermission.VAULT_DEPOSIT)) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "No permission to deposit into the team vault.");
            return;
        }
        if (movingOutOfVault && !clan.hasTeamPermission(player.getUniqueId(), TeamPermission.VAULT_WITHDRAW)) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "No permission to withdraw from the team vault.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVaultDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        Clan clan = resolveClanFromTitle(event.getView().getTitle());
        if (clan == null) return;
        if (isStaffForeignVault(player, clan)) return;

        int topSize = event.getView().getTopInventory().getSize();
        boolean touchesVault = false;
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                touchesVault = true;
                break;
            }
        }
        if (!touchesVault) return;

        if (!clan.hasTeamPermission(player.getUniqueId(), TeamPermission.VAULT_DEPOSIT)) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "No permission to deposit into the team vault.");
        }
    }

    private boolean isStaffForeignVault(Player player, Clan clan) {
        Clan own = plugin.getClanManager().getClanByPlayer(player);
        boolean foreign = own == null || !own.getId().equals(clan.getId());
        return foreign && player.hasPermission("apex.admin");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        Clan clan = resolveClan(event.getInventory(), event.getView().getTitle());
        if (clan == null) return;

        Inventory inv = event.getInventory();
        openSnapshots.put(snapshotKey(player.getUniqueId(), clan.getId()), cloneContents(inv));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        Clan clan = resolveClan(event.getInventory(), event.getView().getTitle());
        if (clan == null) return;

        String key = snapshotKey(player.getUniqueId(), clan.getId());
        ItemStack[] before = openSnapshots.remove(key);
        if (before == null) return;

        ItemStack[] after = cloneContents(event.getInventory());
        Map<String, Integer> deposited = diff(before, after, true);
        Map<String, Integer> withdrawn = diff(before, after, false);

        if (deposited.isEmpty() && withdrawn.isEmpty()) {
            return;
        }

        clan.saveVaultState();
        plugin.getClanManager().saveClan(clan);

        String summary = player.getName() + " modified team vault " + clan.getName();
        Map<String, Object> details = new LinkedHashMap<String, Object>();
        details.put("clanId", clan.getId());
        details.put("clanName", clan.getName());
        if (!deposited.isEmpty()) details.put("deposited", formatMap(deposited));
        if (!withdrawn.isEmpty()) details.put("withdrawn", formatMap(withdrawn));

        StaffLogManager logs = plugin.getStaffLogManager();
        if (logs != null) {
            logs.append(StaffLogType.CLAN_VAULT,
                    player.getUniqueId(), player.getName(),
                    null, clan.getName(),
                    summary, details);
        }
    }

    private Clan resolveClanFromTitle(String title) {
        if (title == null) return null;
        // Preferred: InventoryHolder on the open inventory (caller should use holder when possible)
        String stripped = ChatColor.stripColor(title);
        if (stripped == null) return null;

        String marker = "TEAM VAULT » ";
        if (stripped.startsWith(marker)) {
            String clanName = stripped.substring(marker.length()).trim();
            // Strip truncation ellipsis if present
            if (clanName.endsWith("…")) {
                clanName = clanName.substring(0, clanName.length() - 1);
            }
            Clan exact = plugin.getClanManager().getClanByName(clanName);
            if (exact != null) return exact;
            for (Clan clan : plugin.getClanManager().getAllClans()) {
                if (clan.getName() != null && clan.getName().startsWith(clanName)) {
                    return clan;
                }
            }
            return null;
        }

        // Legacy title (pre-polish)
        String legacyPrefix = "Team Vault: ";
        if (stripped.startsWith(legacyPrefix)) {
            return plugin.getClanManager().getClanByName(stripped.substring(legacyPrefix.length()).trim());
        }
        return null;
    }

    private Clan resolveClan(Inventory inventory, String title) {
        if (inventory != null && inventory.getHolder() instanceof Clan.VaultHolder) {
            Clan.VaultHolder holder = (Clan.VaultHolder) inventory.getHolder();
            Clan byId = plugin.getClanManager().getClanById(holder.getClanId());
            if (byId != null) return byId;
        }
        return resolveClanFromTitle(title);
    }

    private static String snapshotKey(UUID player, String clanId) {
        return player.toString() + ":" + clanId;
    }

    private static ItemStack[] cloneContents(Inventory inv) {
        ItemStack[] out = new ItemStack[inv.getSize()];
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            out[i] = item == null ? null : item.clone();
        }
        return out;
    }

    private static Map<String, Integer> diff(ItemStack[] before, ItemStack[] after, boolean deposits) {
        Map<String, Integer> beforeCounts = countStacks(before);
        Map<String, Integer> afterCounts = countStacks(after);
        Map<String, Integer> result = new LinkedHashMap<String, Integer>();

        for (Map.Entry<String, Integer> entry : beforeCounts.entrySet()) {
            String key = entry.getKey();
            int delta = afterCounts.getOrDefault(key, 0) - entry.getValue();
            if (deposits && delta > 0) result.put(key, delta);
            if (!deposits && delta < 0) result.put(key, -delta);
        }

        if (deposits) {
            for (Map.Entry<String, Integer> entry : afterCounts.entrySet()) {
                if (!beforeCounts.containsKey(entry.getKey())) {
                    result.put(entry.getKey(), entry.getValue());
                }
            }
        }

        return result;
    }

    private static Map<String, Integer> countStacks(ItemStack[] stacks) {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (ItemStack stack : stacks) {
            if (stack == null || stack.getType() == org.bukkit.Material.AIR) continue;
            String materialKey = stack.getType().name();
            counts.put(materialKey, counts.getOrDefault(materialKey, 0) + stack.getAmount());
        }
        return counts;
    }

    private static String formatMap(Map<String, Integer> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(entry.getValue()).append("x ").append(entry.getKey());
        }
        return sb.toString();
    }
}
