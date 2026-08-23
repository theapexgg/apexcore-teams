package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.block.Action;
import org.bukkit.block.Block;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class EnderChestCommand implements CommandExecutor, Listener {

    private static final String TITLE = ChatColor.GOLD + "Enderchest";
    public static final ConcurrentMap<UUID, Boolean> OPEN_CHESTS = new ConcurrentHashMap<>();

    private final ApexCore plugin;
    private final Map<UUID, Integer> openSizes = new HashMap<>();

    public EnderChestCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;

        Player player = (Player) sender;
        if (!tryBeginSession(player)) return true;

        openCustomEnderChest(player);

        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnderChestInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.ENDER_CHEST) return;
        // Locked airdrop ender chests explode loot on click — never open EC.
        if (plugin.getLockedAirdropManager() != null
                && plugin.getLockedAirdropManager().isAirdropBlock(clicked)) {
            event.setCancelled(true);
            return;
        }

        event.setCancelled(true);
        if (!tryBeginSession(event.getPlayer())) return;
        openCustomEnderChest(event.getPlayer());
    }

    private void openCustomEnderChest(Player player) {
        int size = getEnderChestSize(player);
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) {
            player.sendMessage(ChatColor.RED + "Could not load your profile data.");
            endSession(player.getUniqueId());
            return;
        }

        Inventory inv = Bukkit.createInventory(null, size, TITLE);
        if (data.getEnderChestData() != null) {
            try {
                ItemStack[] raw = BukkitSerialization.itemStackArrayFromBase64(data.getEnderChestData());
                ItemStack[] resized = new ItemStack[size];
                System.arraycopy(raw, 0, resized, 0, Math.min(raw.length, size));
                inv.setContents(resized);
            } catch (Exception ignored) {
                endSession(player.getUniqueId());
                return;
            }
        }

        openSizes.put(player.getUniqueId(), size);
        player.openInventory(inv);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (!TITLE.equals(event.getView().getTitle())) return;

        Integer size = openSizes.remove(uuid);
        endSession(uuid);
        if (size == null) return;

        persistEnderChest(uuid, event.getInventory(), size);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (OPEN_CHESTS.containsKey(uuid)) {
            Integer size = openSizes.get(uuid);
            if (size != null && TITLE.equals(player.getOpenInventory().getTitle())) {
                persistEnderChest(uuid, player.getOpenInventory().getTopInventory(), size);
            }
        }

        openSizes.remove(uuid);
        endSession(uuid);
    }

    private void persistEnderChest(UUID uuid, Inventory inventory, int size) {
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        if (data == null) return;

        ItemStack[] contents = inventory.getContents();
        ItemStack[] truncated = new ItemStack[size];
        System.arraycopy(contents, 0, truncated, 0, Math.min(contents.length, size));
        data.setEnderChestData(BukkitSerialization.toBase64(truncated));
        plugin.getPlayerDataManager().saveDataDirectly(data);
    }

    private boolean tryBeginSession(Player player) {
        UUID uuid = player.getUniqueId();
        if (OPEN_CHESTS.putIfAbsent(uuid, true) != null) {
            player.sendMessage(ChatColor.RED + "You already have an ender chest open.");
            return false;
        }
        return true;
    }

    private void endSession(UUID uuid) {
        OPEN_CHESTS.remove(uuid);
    }

    private int getEnderChestSize(Player player) {
        if (player.hasPermission("apex.rank.apex")
                || player.hasPermission("apex.rank.serpent")
                || player.hasPermission("apex.rank.vanguard")
                || player.hasPermission("apex.rank.warrior")) {
            return 54;
        }
        return 27;
    }
}
