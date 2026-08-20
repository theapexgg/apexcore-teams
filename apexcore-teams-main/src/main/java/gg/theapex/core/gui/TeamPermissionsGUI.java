package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.TeamPermission;
import gg.theapex.core.data.Clan;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Leader-only team permission editor.
 * Page 1 = management/bank, page 2 = vault.
 * Open with {@code /team perms}.
 */
public class TeamPermissionsGUI implements Listener {

    public static final String TITLE = ChatColor.DARK_GRAY + "" + ChatColor.BOLD + "Team Permissions";

    private static final int COL_RECRUIT = 2;
    private static final int COL_MEMBER = 4;
    private static final int COL_CAPTAIN = 6;
    private static final int COL_LEADER = 8;

    private static final TeamPermission[] PAGE_MANAGE = {
            TeamPermission.INVITE,
            TeamPermission.KICK,
            TeamPermission.BANK_DEPOSIT,
            TeamPermission.BANK_WITHDRAW
    };

    private static final TeamPermission[] PAGE_VAULT = {
            TeamPermission.VAULT_VIEW,
            TeamPermission.VAULT_DEPOSIT,
            TeamPermission.VAULT_WITHDRAW
    };

    private static final int SLOT_PAGE_MANAGE = 45;
    private static final int SLOT_PAGE_VAULT = 53;

    private final ApexCore plugin;
    /** Shared across command-constructed and event-registered instances. */
    private static final Map<UUID, Integer> PAGE_BY_PLAYER = new ConcurrentHashMap<UUID, Integer>();

    public TeamPermissionsGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, Clan clan) {
        Integer page = PAGE_BY_PLAYER.get(player.getUniqueId());
        open(player, clan, page != null ? page : 0);
    }

    public void open(Player player, Clan clan, int page) {
        if (page < 0) page = 0;
        if (page > 1) page = 1;
        PAGE_BY_PLAYER.put(player.getUniqueId(), page);

        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        ItemStack soft = pane((short) 7, " ");
        ItemStack hard = pane((short) 15, " ");
        for (int i = 0; i < 54; i++) inv.setItem(i, soft);
        for (int s : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 17, 18, 26, 27, 35, 36, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53}) {
            inv.setItem(s, hard);
        }

        inv.setItem(0, infoItem(Material.BOOK,
                page == 0 ? "&e&lManagement & Bank" : "&e&lVault Access",
                "&7Toggle what each rank can do.",
                "&7Leader always has full access.",
                "",
                "&aLime &7= allowed   &8/   &cGray &7= denied",
                "",
                "&8Use the bottom arrows to switch pages."));

        inv.setItem(COL_RECRUIT, roleHeader("&7&lRECRUIT", Material.LEATHER_CHESTPLATE));
        inv.setItem(COL_MEMBER, roleHeader("&f&lMEMBER", Material.CHAINMAIL_CHESTPLATE));
        inv.setItem(COL_CAPTAIN, roleHeader("&6&lCAPTAIN", Material.GOLD_CHESTPLATE));
        inv.setItem(COL_LEADER, roleHeader("&c&lLEADER", Material.DIAMOND_CHESTPLATE));

        TeamPermission[] rows = page == 0 ? PAGE_MANAGE : PAGE_VAULT;
        for (int r = 0; r < rows.length; r++) {
            int rowStart = 9 + (r * 9);
            TeamPermission perm = rows[r];
            inv.setItem(rowStart, labelItem(perm));
            putToggle(inv, clan, perm, ClanRole.RECRUIT, rowStart + COL_RECRUIT);
            putToggle(inv, clan, perm, ClanRole.MEMBER, rowStart + COL_MEMBER);
            putToggle(inv, clan, perm, ClanRole.CAPTAIN, rowStart + COL_CAPTAIN);
            inv.setItem(rowStart + COL_LEADER, lockedOn(perm, ClanRole.LEADER));
        }

        inv.setItem(SLOT_PAGE_MANAGE, navItem(Material.ARROW, "&e« Management / Bank", page == 0));
        inv.setItem(49, infoItem(Material.EMPTY_MAP, "&fPage " + (page + 1) + "/2",
                page == 0 ? "&7Invite, kick, bank deposit/withdraw." : "&7Vault view / deposit / withdraw."));
        inv.setItem(SLOT_PAGE_VAULT, navItem(Material.ARROW, "&eVault Access »", page == 1));

        player.openInventory(inv);
    }

    private void putToggle(Inventory inv, Clan clan, TeamPermission perm, ClanRole role, int slot) {
        inv.setItem(slot, toggleItem(perm, role, clan.hasTeamPermission(role, perm), true));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!TITLE.equals(event.getView().getTitle())) return;
        event.setCancelled(true);

        Player player = (Player) event.getWhoClicked();
        Clan clan = plugin.getClanManager().getClanByPlayer(player);
        if (clan == null || !clan.isLeader(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Leader only.");
            return;
        }

        int slot = event.getRawSlot();
        if (slot == SLOT_PAGE_MANAGE) {
            open(player, clan, 0);
            return;
        }
        if (slot == SLOT_PAGE_VAULT) {
            open(player, clan, 1);
            return;
        }

        Integer storedPage = PAGE_BY_PLAYER.get(player.getUniqueId());
        int page = storedPage != null ? storedPage : 0;
        TeamPermission[] rows = page == 0 ? PAGE_MANAGE : PAGE_VAULT;

        if (slot < 9 || slot >= 45) return;
        int row = (slot / 9) - 1;
        if (row < 0 || row >= rows.length) return;
        TeamPermission perm = rows[row];

        int col = slot % 9;
        ClanRole role;
        if (col == COL_RECRUIT) role = ClanRole.RECRUIT;
        else if (col == COL_MEMBER) role = ClanRole.MEMBER;
        else if (col == COL_CAPTAIN) role = ClanRole.CAPTAIN;
        else return;

        boolean next = !clan.hasTeamPermission(role, perm);
        clan.setTeamPermission(role, perm, next);
        plugin.getClanManager().saveClan(clan);
        open(player, clan, page);
        player.sendMessage(ChatColor.GRAY + role.name() + " " + perm.getDisplayName() + " → "
                + (next ? ChatColor.GREEN + "ALLOWED" : ChatColor.RED + "DENIED"));
    }

    private ItemStack toggleItem(TeamPermission perm, ClanRole role, boolean enabled, boolean clickable) {
        ItemStack item = new ItemStack(Material.INK_SACK, 1, enabled ? (short) 10 : (short) 8);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName((enabled ? ChatColor.GREEN + "✔ " : ChatColor.RED + "✘ ")
                + ChatColor.WHITE + perm.getDisplayName());
        List<String> lore = new ArrayList<String>();
        lore.add(ChatColor.DARK_GRAY + role.name());
        lore.add("");
        lore.add(ChatColor.GRAY + perm.getDescription());
        lore.add("");
        lore.add(ChatColor.GRAY + "Status: "
                + (enabled ? ChatColor.GREEN + "Allowed" : ChatColor.RED + "Denied"));
        if (clickable) {
            lore.add("");
            lore.add(ChatColor.YELLOW + "Click to toggle.");
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack lockedOn(TeamPermission perm, ClanRole role) {
        ItemStack item = toggleItem(perm, role, true, false);
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        lore.add(ChatColor.DARK_GRAY + "Leader always has this.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack labelItem(TeamPermission perm) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + perm.getDisplayName());
        List<String> lore = new ArrayList<String>();
        lore.add(ChatColor.GRAY + perm.getDescription());
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack navItem(Material mat, String name, boolean current) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        List<String> lore = new ArrayList<String>();
        lore.add(current ? ChatColor.GREEN + "Current page" : ChatColor.YELLOW + "Click to open");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack roleHeader(String name, Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack infoItem(Material mat, String title, String... lines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', title));
        List<String> lore = new ArrayList<String>();
        for (String line : lines) lore.add(ChatColor.translateAlternateColorCodes('&', line));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack pane(short data, String name) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        g.setItemMeta(m);
        return g;
    }
}
