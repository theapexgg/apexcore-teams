package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.HiddenItemLore;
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
    /** owner UUID -> viewer UUID. Blocks player /ec vs staff offline EC at the same time. */
    private final ConcurrentMap<UUID, UUID> chestLocks = new ConcurrentHashMap<UUID, UUID>();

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
                spillEnderOverflow(player, raw, size);
            } catch (Exception ignored) {
                endSession(player.getUniqueId());
                return;
            }
        }

        if (plugin.getPetManager() != null) {
            plugin.getPetManager().repairInventory(inv);
        }
        HiddenItemLore.sanitizeInventory(inv);

        persistEnderChest(player.getUniqueId(), inv, size);
        openSizes.put(player.getUniqueId(), size);
        player.openInventory(inv);
    }

    /** Rank shrink used to drop slots 27–53. Extra rows go to inventory / ground. */
    private void spillEnderOverflow(Player player, ItemStack[] raw, int size) {
        if (player == null || raw == null || raw.length <= size) return;
        boolean any = false;
        for (int i = size; i < raw.length; i++) {
            ItemStack extra = raw[i];
            if (extra == null || extra.getType() == Material.AIR) continue;
            any = true;
            HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(extra);
            for (ItemStack drop : leftover.values()) {
                if (drop == null || drop.getType() == Material.AIR) continue;
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }
        if (any) {
            player.sendMessage(ChatUtil.channel("EC") + ChatUtil.color(
                    "&7Your chest is smaller now. Extra items went to your inventory."));
        }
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
        persistIfOpen(event.getPlayer(), true);
    }

    /**
     * Writes an open custom ender chest into PlayerData. Autosave must pass
     * {@code endSession=false} so the live GUI stays locked.
     */
    public void persistIfOpen(Player player, boolean endSession) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        Integer size = openSizes.get(uuid);
        if (size != null) {
            try {
                if (TITLE.equals(player.getOpenInventory().getTitle())) {
                    persistEnderChest(uuid, player.getOpenInventory().getTopInventory(), size);
                }
            } catch (Exception ignored) {
            }
        }
        if (endSession) {
            openSizes.remove(uuid);
            endSession(uuid);
        }
    }

    public void flushOpenChests(boolean endSessions) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            persistIfOpen(player, endSessions);
        }
    }

    public boolean tryLockChest(UUID ownerId, UUID viewerId) {
        if (ownerId == null || viewerId == null) return false;
        UUID existing = chestLocks.putIfAbsent(ownerId, viewerId);
        return existing == null || existing.equals(viewerId);
    }

    public void unlockChest(UUID ownerId, UUID viewerId) {
        if (ownerId == null || viewerId == null) return;
        chestLocks.remove(ownerId, viewerId);
    }

    public boolean isChestLocked(UUID ownerId) {
        return ownerId != null && chestLocks.containsKey(ownerId);
    }

    private void persistEnderChest(UUID uuid, Inventory inventory, int size) {
        if (inventory == null) return;
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        if (data == null) return;

        HiddenItemLore.sanitizeInventory(inventory);
        ItemStack[] contents = inventory.getContents();
        ItemStack[] truncated = new ItemStack[size];
        System.arraycopy(contents, 0, truncated, 0, Math.min(contents.length, size));
        data.setEnderChestData(BukkitSerialization.toBase64(truncated));
        plugin.getPlayerDataManager().saveDataDirectly(data);
    }

    private boolean tryBeginSession(Player player) {
        UUID uuid = player.getUniqueId();
        if (OPEN_CHESTS.containsKey(uuid)) {
            player.sendMessage(ChatColor.RED + "You already have an ender chest open.");
            return false;
        }
        if (!tryLockChest(uuid, uuid)) {
            player.sendMessage(ChatColor.RED + "Your ender chest is already open.");
            return false;
        }
        OPEN_CHESTS.put(uuid, true);
        return true;
    }

    private void endSession(UUID uuid) {
        OPEN_CHESTS.remove(uuid);
        unlockChest(uuid, uuid);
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
