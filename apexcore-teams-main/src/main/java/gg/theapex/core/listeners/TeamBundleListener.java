package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.TeamBundleManager;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Team bundles live in the team vault. Members click them there to claim;
 * they cannot be withdrawn or placed as ender chests.
 */
public class TeamBundleListener implements Listener {

    private final ApexCore plugin;

    public TeamBundleListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onVaultClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }
        TeamBundleManager manager = plugin.getTeamBundleManager();
        if (manager == null || !manager.isEnabled()) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        Clan clan = resolveClan(event.getView().getTopInventory(), event.getView().getTitle());
        if (clan == null) {
            return;
        }

        boolean topClick = event.getRawSlot() >= 0
                && event.getRawSlot() < event.getView().getTopInventory().getSize();
        if (!topClick) {
            return;
        }

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean staffForeign = isStaffForeignVault(player, clan);

        if (!manager.isTeamBundle(current)) {
            return;
        }

        // Staff browsing a foreign vault may move bundles freely.
        if (staffForeign) {
            return;
        }

        InventoryAction action = event.getAction();
        boolean claimClick = (event.getClick() == ClickType.LEFT || event.getClick() == ClickType.RIGHT)
                && (cursor == null || cursor.getType() == org.bukkit.Material.AIR)
                && (action == InventoryAction.PICKUP_ALL
                || action == InventoryAction.PICKUP_HALF
                || action == InventoryAction.PICKUP_ONE
                || action == InventoryAction.PICKUP_SOME);

        event.setCancelled(true);

        if (claimClick) {
            manager.tryClaimFromVault(player, clan, event.getView().getTopInventory(),
                    event.getRawSlot(), current);
            return;
        }

        player.sendMessage(ChatColor.RED
                + "Team bundles cannot be withdrawn. Left-click to claim when enough members are online.");
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onVaultDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }
        TeamBundleManager manager = plugin.getTeamBundleManager();
        if (manager == null || !manager.isEnabled()) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        Clan clan = resolveClan(event.getView().getTopInventory(), event.getView().getTitle());
        if (clan == null || isStaffForeignVault(player, clan)) {
            return;
        }

        Inventory top = event.getView().getTopInventory();
        int topSize = top.getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < topSize) {
                ItemStack inSlot = top.getItem(raw);
                if (manager.isTeamBundle(inSlot) || manager.isTeamBundle(event.getOldCursor())) {
                    event.setCancelled(true);
                    player.sendMessage(ChatColor.RED + "Team bundles cannot be moved. Click to claim.");
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        TeamBundleManager manager = plugin.getTeamBundleManager();
        if (manager == null || !manager.isEnabled()) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || item.getType() == org.bukkit.Material.AIR) {
            item = event.getPlayer().getItemInHand();
        }
        if (!manager.isTeamBundle(item)) {
            return;
        }
        event.setCancelled(true);
        event.setUseItemInHand(Event.Result.DENY);
        if (action == Action.RIGHT_CLICK_BLOCK) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }
        event.getPlayer().sendMessage(ChatColor.RED
                + "Team bundles must be claimed from the team vault (/team vault).");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        TeamBundleManager manager = plugin.getTeamBundleManager();
        if (manager == null || !manager.isEnabled()) {
            return;
        }
        ItemStack item = event.getItemInHand();
        if (item != null && manager.isTeamBundle(item)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "You cannot place a team bundle.");
        }
    }

    private boolean isStaffForeignVault(Player player, Clan clan) {
        Clan own = plugin.getClanManager().getClanByPlayer(player);
        boolean foreign = own == null || !own.getId().equals(clan.getId());
        return foreign && player.hasPermission("apex.admin");
    }

    private Clan resolveClan(Inventory inventory, String title) {
        if (inventory != null && inventory.getHolder() instanceof Clan.VaultHolder) {
            Clan.VaultHolder holder = (Clan.VaultHolder) inventory.getHolder();
            Clan byId = plugin.getClanManager().getClanById(holder.getClanId());
            if (byId != null) {
                return byId;
            }
        }
        return resolveClanFromTitle(title);
    }

    private Clan resolveClanFromTitle(String title) {
        if (title == null) {
            return null;
        }
        String stripped = ChatColor.stripColor(title);
        if (stripped == null) {
            return null;
        }

        String marker = "TEAM VAULT » ";
        if (stripped.startsWith(marker)) {
            String clanName = stripped.substring(marker.length()).trim();
            if (clanName.endsWith("…")) {
                clanName = clanName.substring(0, clanName.length() - 1);
            }
            Clan exact = plugin.getClanManager().getClanByName(clanName);
            if (exact != null) {
                return exact;
            }
            for (Clan clan : plugin.getClanManager().getAllClans()) {
                if (clan.getName() != null && clan.getName().startsWith(clanName)) {
                    return clan;
                }
            }
            return null;
        }

        String legacyPrefix = "Team Vault: ";
        if (stripped.startsWith(legacyPrefix)) {
            return plugin.getClanManager().getClanByName(stripped.substring(legacyPrefix.length()).trim());
        }
        return null;
    }
}
