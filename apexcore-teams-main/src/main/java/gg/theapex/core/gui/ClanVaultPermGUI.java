package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.ClanVaultPermission;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.GuiTitles;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * GUI for configuring per-role vault permissions.
 * Open via: /team vaultperms  (Leader only)
 *
 * Layout (27-slot):
 *   Row 1 header: RECRUIT | MEMBER | CAPTAIN | (LEADER always full access)
 *   Row 2: VIEW toggles
 *   Row 3: DEPOSIT toggles
 *   Row 4: WITHDRAW toggles
 *
 * Register in main class:
 *   ClanVaultPermGUI vaultPermGui = new ClanVaultPermGUI(plugin);
 *   getServer().getPluginManager().registerEvents(vaultPermGui, plugin);
 *
 * Add to ClanCommand switch:
 *   case "vaultperms": handleVaultPerms(p, clan); break;
 *
 *   private void handleVaultPerms(Player p, Clan clan) {
 *       if (!checkClan(p, clan)) return;
 *       if (!clan.isLeader(p.getUniqueId())) { p.sendMessage(ERROR_PREFIX + "Leader only."); return; }
 *       new ClanVaultPermGUI(plugin).open(p, clan);
 *   }
 */
public class ClanVaultPermGUI implements Listener {

    private static final String TITLE = GuiTitles.action("VAULT PERMS");

    private final ApexCore plugin;

    // Role columns (slot offsets in a 9-wide inv)
    private static final int COL_RECRUIT  = 1;
    private static final int COL_MEMBER   = 3;
    private static final int COL_CAPTAIN  = 5;
    private static final int COL_LEADER   = 7; // read-only, always green

    public ClanVaultPermGUI(ApexCore plugin) { this.plugin = plugin; }

    public void open(Player p, Clan clan) {
        Inventory inv = Bukkit.createInventory(null, 36, TITLE);

        // Row 0 – headers
        inv.setItem(COL_RECRUIT,  header("&7&lRECRUIT",  Material.LEATHER_CHESTPLATE));
        inv.setItem(COL_MEMBER,   header("&f&lMEMBER",   Material.CHAINMAIL_CHESTPLATE));
        inv.setItem(COL_CAPTAIN,  header("&6&lCAPTAIN",  Material.GOLD_CHESTPLATE));
        inv.setItem(COL_LEADER,   header("&c&lLEADER",   Material.DIAMOND_CHESTPLATE));

        // Rows 1-3 – VIEW / DEPOSIT / WITHDRAW toggles
        buildRow(inv, clan, ClanVaultPermission.VIEW,     9,  "VIEW");
        buildRow(inv, clan, ClanVaultPermission.DEPOSIT,  18, "DEPOSIT");
        buildRow(inv, clan, ClanVaultPermission.WITHDRAW, 27, "WITHDRAW");

        p.openInventory(inv);
    }

    private void buildRow(Inventory inv, Clan clan, ClanVaultPermission perm, int rowStart, String label) {
        ClanRole[] editableRoles = {ClanRole.RECRUIT, ClanRole.MEMBER, ClanRole.CAPTAIN};
        int[] cols = {COL_RECRUIT, COL_MEMBER, COL_CAPTAIN};

        for (int i = 0; i < editableRoles.length; i++) {
            boolean enabled = clan.hasVaultPermission(editableRoles[i], perm);
            inv.setItem(rowStart + cols[i], toggleItem(label, editableRoles[i], enabled));
        }
        // Leader always full access – static green
        inv.setItem(rowStart + COL_LEADER, toggleItem(label, ClanRole.LEADER, true));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (!e.getView().getTitle().equals(TITLE)) return;
        e.setCancelled(true);

        Player p = (Player) e.getWhoClicked();
        Clan clan = plugin.getClanManager().getClanByPlayer(p);
        if (clan == null || !clan.isLeader(p.getUniqueId())) return;

        int slot = e.getRawSlot();
        if (slot < 9 || slot >= 36) return; // header row or outside

        // Determine perm row
        ClanVaultPermission perm;
        if      (slot < 18) perm = ClanVaultPermission.VIEW;
        else if (slot < 27) perm = ClanVaultPermission.DEPOSIT;
        else                perm = ClanVaultPermission.WITHDRAW;

        // Determine role column
        int col = slot % 9;
        ClanRole role;
        if      (col == COL_RECRUIT) role = ClanRole.RECRUIT;
        else if (col == COL_MEMBER)  role = ClanRole.MEMBER;
        else if (col == COL_CAPTAIN) role = ClanRole.CAPTAIN;
        else return; // leader col – read-only

        boolean current = clan.hasVaultPermission(role, perm);
        clan.setVaultPermission(role, perm, !current);
        plugin.getClanManager().saveClan(clan);

        // Refresh
        open(p, clan);
        p.sendMessage(ChatColor.GRAY + role.name() + " " + perm.name() + " → "
                + (!current ? ChatColor.GREEN + "ALLOWED" : ChatColor.RED + "DENIED"));
    }

    private ItemStack toggleItem(String permLabel, ClanRole role, boolean enabled) {
        Material mat = enabled ? Material.EMERALD : Material.NETHER_BRICK;
        // 1.8 compat: use INK_SACK with data 10 (lime) or 8 (gray)
        ItemStack item = new ItemStack(Material.INK_SACK, 1, enabled ? (short) 10 : (short) 8);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName((enabled ? ChatColor.GREEN : ChatColor.RED)
                + (enabled ? "✔ " : "✖ ") + permLabel);
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "Role: " + ChatColor.WHITE + role.name());
        lore.add(ChatColor.GRAY + "Status: " + (enabled ? ChatColor.GREEN + "Allowed" : ChatColor.RED + "Denied"));
        lore.add("");
        lore.add(ChatColor.YELLOW + "Click to toggle.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack header(String name, Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }
}
