package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.HiddenItemLore;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class VaultManager {
    private final ApexCore plugin;
    private final Map<UUID, Integer> openVaults = new HashMap<>();
    private final Map<UUID, UUID> adminViewers = new HashMap<>();
    /** ownerId:vaultId -> viewer holding the session (prevents concurrent PV overwrite dupes) */
    private final Map<String, UUID> vaultSessions = new HashMap<>();
    /** Viewer currently loading a vault (async). Blocks spam-click stale-copy dupes. */
    private final Set<UUID> pendingOpens = new HashSet<UUID>();

    // APEX Standard: All vaults are exactly 54 slots (6 rows)
    private static final int VAULT_SIZE = 54;

    public VaultManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /**
     * Paid ranks use {@code apex.rank.*} (same as /kit, /ec, /fix).
     * {@code apex.vault.*} still works for store vouchers / legacy nodes.
     */
    public int getMaxVaults(Player player) {
        if (hasVaultTier(player, "apex")) return 6;
        if (hasVaultTier(player, "serpent")) return 5;
        if (hasVaultTier(player, "vanguard")) return 4;
        if (hasVaultTier(player, "warrior")) return 3;
        if (player.hasPermission("apex.vault.vip")) return 2;
        return 1;
    }

    private static boolean hasVaultTier(Player player, String tier) {
        return player.hasPermission("apex.vault." + tier)
                || player.hasPermission("apex.rank." + tier);
    }

    public boolean canAccessVault(Player player, int vaultId) {
        if (vaultId < 1 || vaultId > 6) {
            player.sendMessage(ChatColor.RED + "Invalid Vault ID. Available: 1-6.");
            return false;
        }

        if (hasOpenOrPendingVault(player)) {
            player.sendMessage(ChatColor.RED + "Close your current vault first!");
            return false;
        }

        int max = getTotalUnlockedVaults(player);
        if (vaultId > max) {
            player.sendMessage(ChatColor.RED + "§cYou need a higher rank to access Vault #" + vaultId);
            player.sendMessage(ChatColor.GRAY + "Your limit is " + max + " vaults. Upgrade at store.theapex.gg!");
            return false;
        }

        String cdKey = "vault_" + vaultId;
        if (plugin.getCooldownManager().hasCooldown(player, cdKey)) {
            long remaining = plugin.getCooldownManager().getCooldownRemaining(player, cdKey);
            player.sendMessage(ChatColor.RED + "Vault is cooling down: " + remaining + "s");
            return false;
        }
        return true;
    }

    public void openVault(Player player, int vaultId) {
        if (!canAccessVault(player, vaultId)) return;
        loadAndOpen(player, player.getUniqueId(), vaultId, false);
    }

    public void openOtherVault(Player admin, OfflinePlayer target, int vaultId) {
        String targetName = target.getName() != null ? target.getName() : target.getUniqueId().toString();
        openOtherVault(admin, target.getUniqueId(), targetName, vaultId);
    }

    public void openOtherVault(Player admin, UUID targetId, String targetName, int vaultId) {
        if (!isStaff(admin)) {
            admin.sendMessage(ChatColor.RED + "Staff only.");
            return;
        }
        if (!admin.hasPermission("apex.admin.vault")) {
            admin.sendMessage(ChatColor.RED + "No permission to view other vaults.");
            return;
        }
        admin.sendMessage(ChatColor.YELLOW + "Opening Vault #" + vaultId + " of " + targetName + "...");
        LogUtil.logAdminAction(admin.getName(), "InvSee Vault #" + vaultId, targetName);
        loadAndOpen(admin, targetId, vaultId, true);
    }

    /**
     * Calculates total vaults: Base Rank + Voucher Permissions (Cap at 6)
     */
    public int getTotalUnlockedVaults(Player player) {
        int base = getMaxVaults(player); // from previous code
        int bonus = 0;

        // Vouchers add permission nodes: apex.vault.bonus.1, apex.vault.bonus.2, etc.
        for (int i = 1; i <= 6; i++) {
            if (player.hasPermission("apex.vault.bonus." + i)) bonus++;
        }

        return Math.min(6, base + bonus);
    }

    public boolean hasOpenOrPendingVault(Player player) {
        if (player == null) return false;
        UUID id = player.getUniqueId();
        return openVaults.containsKey(id) || pendingOpens.contains(id);
    }

    private void loadAndOpen(Player viewer, UUID targetId, int vaultId, boolean isAdminView) {
        UUID viewerId = viewer.getUniqueId();
        if (!pendingOpens.add(viewerId)) {
            viewer.sendMessage(ChatColor.RED + "Close your current vault first!");
            return;
        }
        if (!tryAcquireVaultSession(targetId, vaultId, viewerId)) {
            pendingOpens.remove(viewerId);
            viewer.sendMessage(ChatColor.RED + "This vault is currently open by another player. Try again later.");
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Inventory vaultInv;
            try {
                vaultInv = loadVault(targetId, vaultId, viewer.getName());
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () -> abortPendingOpen(viewerId, targetId, vaultId));
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                pendingOpens.remove(viewerId);
                if (!ownsSession(targetId, vaultId, viewerId)) return;
                if (!viewer.isOnline()) {
                    releaseVaultSession(targetId, vaultId, viewerId);
                    return;
                }
                if (openVaults.containsKey(viewerId)) return;
                if (plugin.getPetManager() != null) {
                    plugin.getPetManager().repairInventory(vaultInv);
                }
                HiddenItemLore.sanitizeInventory(vaultInv);
                viewer.openInventory(vaultInv);
                openVaults.put(viewerId, vaultId);
                if (isAdminView) {
                    adminViewers.put(viewerId, targetId);
                }
            });
        });
    }

    private void abortPendingOpen(UUID viewerId, UUID targetId, int vaultId) {
        pendingOpens.remove(viewerId);
        releaseVaultSession(targetId, vaultId, viewerId);
    }

    public Inventory loadVault(UUID ownerId, int vaultId, String viewerName) {
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(ownerId, null);
        Inventory inv = Bukkit.createInventory(null, VAULT_SIZE, ChatColor.GOLD + "Vault #" + vaultId);

        if (data == null) return inv;

        String serialized = data.getVaultContents(vaultId);
        if (serialized != null) {
            try {
                ItemStack[] contents = deserializeInventory(serialized);

                // Legacy migration: If player had a 27-slot vault, it safely drops into the 54-slot UI
                if (contents.length < VAULT_SIZE) {
                    ItemStack[] resized = new ItemStack[VAULT_SIZE];
                    System.arraycopy(contents, 0, resized, 0, contents.length);
                    contents = resized;
                }

                inv.setContents(contents);
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to load vault " + vaultId + " for " + ownerId);
            }
        }
        return inv;
    }

    public static boolean isVaultTitle(String title) {
        return title != null && title.startsWith(ChatColor.GOLD + "Vault #");
    }

    public boolean isAdminViewer(Player player) {
        return player != null && adminViewers.containsKey(player.getUniqueId());
    }

    public void saveVault(Player viewer, int vaultId, Inventory inv) {
        persistVault(viewer, vaultId, inv, true);
    }

    /**
     * Writes open vault GUIs into PlayerData. Pass {@code closeSessions=true} on quit /
     * plugin disable. Autosave must pass false so another player cannot open the same
     * vault while this GUI is still on screen.
     */
    public void flushOpenVaults(boolean closeSessions) {
        java.util.List<UUID> viewers = new java.util.ArrayList<UUID>(openVaults.keySet());
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) {
                persistOpenIfAny(viewer, closeSessions);
            } else if (closeSessions) {
                forceCloseVault(viewerId);
            }
        }
    }

    public void persistOpenIfAny(Player viewer, boolean closeSession) {
        if (viewer == null) return;
        Integer vaultId = openVaults.get(viewer.getUniqueId());
        if (vaultId == null) return;
        Inventory top = null;
        try {
            if (isVaultTitle(viewer.getOpenInventory().getTitle())) {
                top = viewer.getOpenInventory().getTopInventory();
            }
        } catch (Exception ignored) {
        }
        if (top == null) {
            if (closeSession) forceCloseVault(viewer);
            return;
        }
        persistVault(viewer, vaultId, top, closeSession);
    }

    private void persistVault(Player viewer, int vaultId, Inventory inv, boolean closeSession) {
        UUID viewerId = viewer.getUniqueId();
        UUID targetId = viewerId;
        boolean isAdmin = false;

        if (closeSession) {
            if (adminViewers.containsKey(viewerId)) {
                targetId = adminViewers.remove(viewerId);
                isAdmin = true;
            }
        } else {
            UUID adminTarget = adminViewers.get(viewerId);
            if (adminTarget != null) {
                targetId = adminTarget;
                isAdmin = true;
            }
        }

        PlayerData data = plugin.getPlayerDataManager().getData(targetId);
        if (data == null) {
            if (closeSession) {
                openVaults.remove(viewerId);
                releaseVaultSession(targetId, vaultId, viewerId);
            }
            return;
        }

        ItemStack[] contents = inv.getContents();
        if (countItems(contents) > VAULT_SIZE * 64) {
            plugin.getLogger().warning("§cVault item count exploit detected: " + viewer.getName());
            if (closeSession) {
                openVaults.remove(viewerId);
                releaseVaultSession(targetId, vaultId, viewerId);
            }
            return; // Drop the save, prevent dupe/stacking exploits
        }

        data.setVaultContents(vaultId, serializeInventory(contents));
        data.setVaultHash(vaultId, hashInventory(contents));

        if (closeSession && !isAdmin) {
            data.setVaultLastAccess(vaultId, System.currentTimeMillis());
            plugin.getCooldownManager().applyCooldown(viewer, "vault_" + vaultId, getCooldownSeconds(viewer));
        }

        if (closeSession) {
            plugin.getPlayerDataManager().saveDataDirectly(data);
            openVaults.remove(viewerId);
            releaseVaultSession(targetId, vaultId, viewerId);
            String targetName = Bukkit.getOfflinePlayer(targetId).getName();
            LogUtil.logVault(targetName, vaultId, "Saved (Modified by " + viewer.getName() + ")");
        }
    }

    private int getCooldownSeconds(Player p) {
        if (hasVaultTier(p, "apex") || p.hasPermission("apex.vault.bypass")) return 0;
        if (hasVaultTier(p, "serpent")) return 1;
        if (hasVaultTier(p, "vanguard")) return 2;
        if (hasVaultTier(p, "warrior") || p.hasPermission("apex.vault.vip")) return 3;
        return 5;
    }

    public void forceCloseVault(Player player) {
        if (player == null) return;
        forceCloseVault(player.getUniqueId());
    }

    private void forceCloseVault(UUID viewerId) {
        pendingOpens.remove(viewerId);
        Integer vaultId = openVaults.remove(viewerId);
        UUID ownerId = adminViewers.remove(viewerId);
        if (ownerId == null) ownerId = viewerId;
        if (vaultId != null) releaseVaultSession(ownerId, vaultId, viewerId);
        releaseSessionsHeldBy(viewerId);
    }

    private static String vaultSessionKey(UUID ownerId, int vaultId) {
        return ownerId + ":" + vaultId;
    }

    private boolean ownsSession(UUID ownerId, int vaultId, UUID viewerId) {
        return viewerId.equals(vaultSessions.get(vaultSessionKey(ownerId, vaultId)));
    }

    private boolean tryAcquireVaultSession(UUID ownerId, int vaultId, UUID viewerId) {
        String key = vaultSessionKey(ownerId, vaultId);
        if (vaultSessions.containsKey(key)) return false;
        vaultSessions.put(key, viewerId);
        return true;
    }

    private void releaseVaultSession(UUID ownerId, int vaultId, UUID viewerId) {
        String key = vaultSessionKey(ownerId, vaultId);
        UUID holder = vaultSessions.get(key);
        if (viewerId.equals(holder)) vaultSessions.remove(key);
    }

    private void releaseSessionsHeldBy(UUID viewerId) {
        java.util.Iterator<Map.Entry<String, UUID>> it = vaultSessions.entrySet().iterator();
        while (it.hasNext()) {
            if (viewerId.equals(it.next().getValue())) it.remove();
        }
    }

    // --- SERIALIZATION & HASHING (Unchanged but optimized) ---
    private String serializeInventory(ItemStack[] contents) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             BukkitObjectOutputStream oos = new BukkitObjectOutputStream(baos)) {
            oos.writeInt(contents.length);
            for (ItemStack item : contents) oos.writeObject(item);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) { return null; }
    }

    private ItemStack[] deserializeInventory(String data) {
        return deserializeVaultContents(data);
    }

    /** Shared PV vault deserialization (used by admin flare scanner). */
    public static ItemStack[] deserializeVaultContents(String data) {
        if (data == null || data.isEmpty()) return new ItemStack[0];
        try (ByteArrayInputStream bais = new ByteArrayInputStream(Base64.getDecoder().decode(data));
             BukkitObjectInputStream ois = new BukkitObjectInputStream(bais)) {
            int size = ois.readInt();
            ItemStack[] contents = new ItemStack[size];
            for (int i = 0; i < size; i++) contents[i] = (ItemStack) ois.readObject();
            return contents;
        } catch (Exception e) {
            return new ItemStack[0];
        }
    }

    public static String serializeVaultContents(ItemStack[] contents) {
        if (contents == null) return null;
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             BukkitObjectOutputStream oos = new BukkitObjectOutputStream(baos)) {
            oos.writeInt(contents.length);
            for (ItemStack item : contents) oos.writeObject(item);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    private String hashInventory(ItemStack[] contents) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            for (ItemStack item : contents) {
                if (item != null) {
                    md.update(item.getType().toString().getBytes());
                    md.update(Integer.toString(item.getAmount()).getBytes());
                }
            }
            return String.format("%032x", new BigInteger(1, md.digest()));
        } catch (Exception e) { return ""; }
    }

    private int countItems(ItemStack[] contents) {
        int count = 0;
        for (ItemStack item : contents) if (item != null) count += item.getAmount();
        return count;
    }

    private static boolean isStaff(Player player) {
        return player.hasPermission("apex.staff") || player.hasPermission("apex.admin");
    }
}
