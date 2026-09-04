package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Premium staff hub for {@code /team admin}: browse/inspect teams, bundles,
 * force join/kick, and search — without typing long subcommands.
 */
public final class TeamAdminHubGUI implements Listener {

    private static final DecimalFormat DF = new DecimalFormat("0.00");
    private static final long INPUT_TIMEOUT_MS = 20_000L;

    private static final int[] CENTER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final int HUB_INFO = 4;
    private static final int HUB_INSPECT = 20;
    private static final int HUB_SEARCH = 22;
    private static final int HUB_BUNDLES = 24;
    private static final int HUB_FORCE_JOIN = 30;
    private static final int HUB_FORCE_KICK = 32;
    private static final int HUB_HELP = 49;

    private final ApexCore plugin;
    private final Map<UUID, PendingInput> pending = new HashMap<UUID, PendingInput>();
    private final Map<UUID, UUID> forceJoinTarget = new HashMap<UUID, UUID>();

    public TeamAdminHubGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static boolean isTeamAdminHubInventory(Inventory inventory) {
        if (inventory == null) {
            return false;
        }
        InventoryHolder holder = inventory.getHolder();
        return holder instanceof HubHolder
                || holder instanceof BrowserHolder
                || holder instanceof PlayerPickerHolder;
    }

    // ── Holders ──────────────────────────────────────────────────────────────

    public static final class HubHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class BrowserHolder implements InventoryHolder {
        private final int page;
        private final BrowserMode mode;
        private final Map<Integer, String> slotToClanId = new HashMap<Integer, String>();

        public BrowserHolder(int page, BrowserMode mode) {
            this.page = page;
            this.mode = mode;
        }

        public int getPage() {
            return page;
        }

        public BrowserMode getMode() {
            return mode;
        }

        public void map(int slot, String clanId) {
            slotToClanId.put(slot, clanId);
        }

        public String getClanId(int slot) {
            return slotToClanId.get(slot);
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class PlayerPickerHolder implements InventoryHolder {
        private final int page;
        private final PickerMode mode;
        private final Map<Integer, UUID> slotToPlayer = new HashMap<Integer, UUID>();

        public PlayerPickerHolder(int page, PickerMode mode) {
            this.page = page;
            this.mode = mode;
        }

        public int getPage() {
            return page;
        }

        public PickerMode getMode() {
            return mode;
        }

        public void map(int slot, UUID uuid) {
            slotToPlayer.put(slot, uuid);
        }

        public UUID getPlayer(int slot) {
            return slotToPlayer.get(slot);
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public enum BrowserMode {
        INSPECT,
        FORCE_JOIN_PICK
    }

    public enum PickerMode {
        FORCE_JOIN,
        FORCE_KICK
    }

    private enum PendingType {
        SEARCH_TEAM
    }

    private static final class PendingInput {
        final PendingType type;
        final long expiresAt;

        PendingInput(PendingType type) {
            this.type = type;
            this.expiresAt = System.currentTimeMillis() + INPUT_TIMEOUT_MS;
        }

        boolean expired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    // ── Open screens ─────────────────────────────────────────────────────────

    public void openHub(Player staff) {
        if (!staff.hasPermission("apex.admin")) {
            staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "No permission.");
            return;
        }

        Inventory inv = Bukkit.createInventory(new HubHolder(), 54, GuiTitles.action("TEAM ADMIN"));
        fillFrame(inv);

        ClanManager cm = plugin.getClanManager();
        List<Clan> clans = cm.getAllClansSortedByPoints();
        int onlineInTeams = 0;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (cm.getClanByPlayer(online) != null) {
                onlineInTeams++;
            }
        }

        inv.setItem(HUB_INFO, named(Material.NETHER_STAR, "&6&lAPEX TEAM ADMIN",
                "&7&l&m----------------",
                "&7Teams: &f" + clans.size(),
                "&7Online in teams: &f" + onlineInTeams,
                "",
                "&7Click a tile below to manage.",
                "&8Strikes: 3rd = auto-disband."));

        inv.setItem(HUB_INSPECT, named(Material.COMPASS, "&6&lINSPECT TEAMS",
                "&7Browse every team sorted by points.",
                "&7Open the full inspect panel.",
                "",
                "&6Left-click &7→ team list"));

        inv.setItem(HUB_SEARCH, named(Material.NAME_TAG, "&e&lSEARCH TEAM",
                "&7Jump straight to a team by name.",
                "",
                "&6Click &7→ type name in chat"));

        inv.setItem(HUB_BUNDLES, named(Material.CHEST, "&d&lTEAM BUNDLES",
                "&7Create, edit, give, and reset claims.",
                "",
                "&6Click &7→ bundles console"));

        inv.setItem(HUB_FORCE_JOIN, named(Material.EMERALD, "&a&lFORCE JOIN",
                "&7Move an online player into a team.",
                "",
                "&6Click &7→ pick player → pick team"));

        inv.setItem(HUB_FORCE_KICK, named(Material.BARRIER, "&c&lFORCE KICK",
                "&7Remove an online player from their team.",
                "",
                "&6Click &7→ pick player",
                "&eShift-click &7on skull to confirm"));

        inv.setItem(HUB_HELP, named(Material.BOOK, "&e&lHow to use",
                "&7Inspect → click a team → full tools",
                "&7(points, bank, tokens, strikes, vault…)",
                "",
                "&7Typed shortcuts still work:",
                "&f/team admin inspect <team>",
                "&f/team admin points <team> …"));

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);
    }

    public void openBrowser(Player staff) {
        openBrowser(staff, 1, BrowserMode.INSPECT);
    }

    public void openBrowser(Player staff, int page, BrowserMode mode) {
        if (!staff.hasPermission("apex.admin")) {
            return;
        }

        List<Clan> clans = plugin.getClanManager().getAllClansSortedByPoints();
        int perPage = CENTER_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(clans.size() / (double) perPage));
        if (page < 1) {
            page = 1;
        }
        if (page > totalPages) {
            page = totalPages;
        }

        String title = mode == BrowserMode.FORCE_JOIN_PICK
                ? GuiTitles.action("PICK TEAM")
                : GuiTitles.action("TEAMS", "p" + page);
        BrowserHolder holder = new BrowserHolder(page, mode);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        fillFrame(inv);

        int start = (page - 1) * perPage;
        int end = Math.min(start + perPage, clans.size());
        for (int i = start; i < end; i++) {
            Clan clan = clans.get(i);
            int slot = CENTER_SLOTS[i - start];
            holder.map(slot, clan.getId());
            inv.setItem(slot, buildTeamIcon(clan, mode));
        }

        inv.setItem(45, named(Material.ARROW, "&c« Back",
                mode == BrowserMode.FORCE_JOIN_PICK
                        ? "&7Return to player picker."
                        : "&7Return to Team Admin hub."));

        if (page > 1) {
            inv.setItem(48, named(Material.ARROW, "&e« Previous", "&7Page " + (page - 1)));
        }
        inv.setItem(49, named(Material.BOOK, "&6&lTeam Browser",
                "&7Total teams: &f" + clans.size(),
                "&7Page: &f" + page + "/" + totalPages,
                "",
                mode == BrowserMode.FORCE_JOIN_PICK
                        ? "&6Left-click &7a team to force-join into."
                        : "&6Left-click &7→ inspect",
                mode == BrowserMode.INSPECT ? "&eShift-click &7→ open vault" : null,
                mode == BrowserMode.INSPECT ? "&6Name tag &7→ search by name" : null));
        if (page < totalPages) {
            inv.setItem(50, named(Material.ARROW, "&eNext »", "&7Page " + (page + 1)));
        }

        if (mode == BrowserMode.INSPECT) {
            inv.setItem(53, named(Material.NAME_TAG, "&e&lSearch",
                    "&7Type a team name in chat."));
        }

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1.2f);
    }

    public void openPlayerPicker(Player staff, PickerMode mode) {
        openPlayerPicker(staff, mode, 1);
    }

    public void openPlayerPicker(Player staff, PickerMode mode, int page) {
        if (!staff.hasPermission("apex.admin")) {
            return;
        }

        List<Player> players = new ArrayList<Player>();
        ClanManager cm = plugin.getClanManager();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (mode == PickerMode.FORCE_KICK) {
                if (cm.getClanByPlayer(online) != null) {
                    players.add(online);
                }
            } else {
                players.add(online);
            }
        }

        int perPage = CENTER_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(players.size() / (double) perPage));
        if (page < 1) {
            page = 1;
        }
        if (page > totalPages) {
            page = totalPages;
        }

        String title = mode == PickerMode.FORCE_JOIN
                ? GuiTitles.action("FORCE JOIN")
                : GuiTitles.action("FORCE KICK");
        PlayerPickerHolder holder = new PlayerPickerHolder(page, mode);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        fillFrame(inv);

        int start = (page - 1) * perPage;
        int end = Math.min(start + perPage, players.size());
        for (int i = start; i < end; i++) {
            Player target = players.get(i);
            int slot = CENTER_SLOTS[i - start];
            holder.map(slot, target.getUniqueId());
            inv.setItem(slot, buildPlayerSkull(target, mode));
        }

        inv.setItem(45, named(Material.ARROW, "&c« Back", "&7Return to Team Admin hub."));
        if (page > 1) {
            inv.setItem(48, named(Material.ARROW, "&e« Previous", "&7Page " + (page - 1)));
        }
        inv.setItem(49, named(Material.BOOK, "&6&l" + (mode == PickerMode.FORCE_JOIN ? "Pick Player" : "Kick Player"),
                "&7Online listed: &f" + players.size(),
                "&7Page: &f" + page + "/" + totalPages,
                "",
                mode == PickerMode.FORCE_JOIN
                        ? "&6Left-click &7→ then pick a team"
                        : "&eShift-click &7→ confirm force kick"));
        if (page < totalPages) {
            inv.setItem(50, named(Material.ARROW, "&eNext »", "&7Page " + (page + 1)));
        }

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1.2f);
    }

    // ── Clicks ───────────────────────────────────────────────────────────────

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof HubHolder)
                && !(holder instanceof BrowserHolder)
                && !(holder instanceof PlayerPickerHolder)) {
            return;
        }

        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getInventory().getSize()) {
            return;
        }
        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) {
            return;
        }

        Player staff = (Player) event.getWhoClicked();
        if (!staff.hasPermission("apex.admin")) {
            staff.closeInventory();
            return;
        }

        if (holder instanceof HubHolder) {
            handleHubClick(staff, event.getRawSlot());
            return;
        }
        if (holder instanceof BrowserHolder) {
            handleBrowserClick(staff, (BrowserHolder) holder, event);
            return;
        }
        handlePickerClick(staff, (PlayerPickerHolder) holder, event);
    }

    private void handleHubClick(Player staff, int slot) {
        switch (slot) {
            case HUB_INSPECT:
                openBrowser(staff, 1, BrowserMode.INSPECT);
                break;
            case HUB_SEARCH:
                beginSearch(staff);
                break;
            case HUB_BUNDLES:
                if (plugin.getTeamBundlesAdminGUI() != null) {
                    plugin.getTeamBundlesAdminGUI().openMain(staff, true);
                } else {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Bundles GUI unavailable.");
                }
                break;
            case HUB_FORCE_JOIN:
                forceJoinTarget.remove(staff.getUniqueId());
                openPlayerPicker(staff, PickerMode.FORCE_JOIN);
                break;
            case HUB_FORCE_KICK:
                openPlayerPicker(staff, PickerMode.FORCE_KICK);
                break;
            default:
                break;
        }
    }

    private void handleBrowserClick(Player staff, BrowserHolder holder, InventoryClickEvent event) {
        int slot = event.getRawSlot();
        BrowserMode mode = holder.getMode();

        if (slot == 45) {
            if (mode == BrowserMode.FORCE_JOIN_PICK) {
                openPlayerPicker(staff, PickerMode.FORCE_JOIN);
            } else {
                openHub(staff);
            }
            return;
        }
        if (slot == 48 && holder.getPage() > 1) {
            openBrowser(staff, holder.getPage() - 1, mode);
            return;
        }
        if (slot == 50) {
            openBrowser(staff, holder.getPage() + 1, mode);
            return;
        }
        if (slot == 53 && mode == BrowserMode.INSPECT) {
            beginSearch(staff);
            return;
        }
        if (slot == 49) {
            return;
        }

        String clanId = holder.getClanId(slot);
        if (clanId == null) {
            return;
        }
        Clan clan = plugin.getClanManager().getClanById(clanId);
        if (clan == null) {
            staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Team no longer exists.");
            openBrowser(staff, holder.getPage(), mode);
            return;
        }

        if (mode == BrowserMode.FORCE_JOIN_PICK) {
            UUID targetId = forceJoinTarget.remove(staff.getUniqueId());
            if (targetId == null) {
                staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "No player selected.");
                openHub(staff);
                return;
            }
            Player target = Bukkit.getPlayer(targetId);
            if (target == null || !target.isOnline()) {
                staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Player offline.");
                openHub(staff);
                return;
            }
            ClanManager cm = plugin.getClanManager();
            Clan current = cm.getClanByPlayer(target);
            if (current != null) {
                cm.leaveClan(target, current);
            }
            cm.joinClan(target, clan);
            LogUtil.logAdminAction(staff.getName(), "clan forcejoin (gui)",
                    target.getName() + " -> " + clan.getName());
            staff.sendMessage(ChatColor.GREEN + "✔ " + ChatColor.GRAY
                    + "Forced " + target.getName() + " into " + clan.getName());
            staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 0.7f, 1.2f);
            openHub(staff);
            return;
        }

        // INSPECT mode
        if (event.isShiftClick()) {
            staff.closeInventory();
            Inventory vault = clan.getVault();
            if (plugin.getPetManager() != null) plugin.getPetManager().repairInventory(vault);
            staff.openInventory(vault);
            LogUtil.logAdminAction(staff.getName(), "team vault open (gui)", clan.getName());
            staff.sendMessage(ChatColor.GREEN + "✔ " + ChatColor.GRAY
                    + "Opened " + clan.getName() + "'s vault.");
            return;
        }

        openInspect(staff, clan);
    }

    private void handlePickerClick(Player staff, PlayerPickerHolder holder, InventoryClickEvent event) {
        int slot = event.getRawSlot();
        PickerMode mode = holder.getMode();

        if (slot == 45) {
            forceJoinTarget.remove(staff.getUniqueId());
            openHub(staff);
            return;
        }
        if (slot == 48 && holder.getPage() > 1) {
            openPlayerPicker(staff, mode, holder.getPage() - 1);
            return;
        }
        if (slot == 50) {
            openPlayerPicker(staff, mode, holder.getPage() + 1);
            return;
        }
        if (slot == 49) {
            return;
        }

        UUID targetId = holder.getPlayer(slot);
        if (targetId == null) {
            return;
        }
        Player target = Bukkit.getPlayer(targetId);
        if (target == null || !target.isOnline()) {
            staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Player offline.");
            openPlayerPicker(staff, mode, holder.getPage());
            return;
        }

        if (mode == PickerMode.FORCE_JOIN) {
            forceJoinTarget.put(staff.getUniqueId(), target.getUniqueId());
            openBrowser(staff, 1, BrowserMode.FORCE_JOIN_PICK);
            return;
        }

        // FORCE_KICK — require shift-click
        if (!event.isShiftClick()) {
            staff.sendMessage(ChatColor.RED + "Shift+Click to confirm force kick.");
            return;
        }
        Clan clan = plugin.getClanManager().getClanByPlayer(target);
        if (clan == null) {
            staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Player is not in a team.");
            openPlayerPicker(staff, mode, holder.getPage());
            return;
        }
        if (clan.isLeader(target.getUniqueId())) {
            staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY
                    + "Cannot force-kick the leader. Transfer leadership first "
                    + "(inspect → Transfer).");
            openPlayerPicker(staff, mode, holder.getPage());
            return;
        }
        if (!plugin.getClanManager().kickMember(target.getUniqueId(), clan)) {
            staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Could not kick that player.");
            openPlayerPicker(staff, mode, holder.getPage());
            return;
        }
        LogUtil.logAdminAction(staff.getName(), "clan forcekick (gui)",
                target.getName() + " from " + clan.getName());
        staff.sendMessage(ChatColor.GREEN + "✔ " + ChatColor.GRAY
                + "Force-kicked " + target.getName() + " from " + clan.getName());
        staff.playSound(staff.getLocation(), Sound.ORB_PICKUP, 0.8f, 0.8f);
        openPlayerPicker(staff, mode, holder.getPage());
    }

    private void openInspect(Player staff, Clan clan) {
        ClanAdminGUI gui = plugin.getClanAdminGUI();
        if (gui != null) {
            gui.open(staff, clan);
        } else {
            new ClanAdminGUI(plugin).open(staff, clan);
        }
    }

    private void beginSearch(Player staff) {
        pending.put(staff.getUniqueId(), new PendingInput(PendingType.SEARCH_TEAM));
        staff.closeInventory();
        staff.sendMessage(ChatUtil.color("&6&lTEAM &8» &7Type a team name to inspect (or &ccancel&7):"));
    }

    // ── Chat / quit / drag ───────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        PendingInput input = pending.get(event.getPlayer().getUniqueId());
        if (input == null) {
            return;
        }

        event.setCancelled(true);
        final Player staff = event.getPlayer();
        final String message = event.getMessage().trim();

        if (input.expired()) {
            pending.remove(staff.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Input timed out.");
                }
            });
            return;
        }

        pending.remove(staff.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!staff.isOnline()) {
                    return;
                }
                if (message.equalsIgnoreCase("cancel")) {
                    staff.sendMessage(ChatColor.GRAY + "Cancelled.");
                    openHub(staff);
                    return;
                }
                Clan clan = plugin.getClanManager().getClanByName(message);
                if (clan == null) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Team not found.");
                    beginSearch(staff);
                    return;
                }
                openInspect(staff, clan);
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (isTeamAdminHubInventory(event.getInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        pending.remove(id);
        forceJoinTarget.remove(id);
    }

    // ── Item builders ────────────────────────────────────────────────────────

    private ItemStack buildTeamIcon(Clan clan, BrowserMode mode) {
        List<String> lore = new ArrayList<String>();
        lore.add(cc("&7&l&m----------------"));
        lore.add(cc("&7Tag: &f[" + clan.getTag() + "]"));
        lore.add(cc("&7Members: &f" + clan.getMembers().size() + "/" + clan.getMaxMembers()));
        lore.add(cc("&7Board: &e" + plugin.getClanManager().formatBoardPoints(clan)));
        lore.add(cc("&7Bank: &a$" + DF.format(clan.getBalance())));
        lore.add(cc("&7Tokens: &b" + clan.getTeamTokens()));
        lore.add(cc("&7Strikes: " + (clan.getStrikes() >= 2 ? "&c" : "&e") + clan.getStrikes() + "/3"));
        lore.add(cc("&7&l&m----------------"));
        if (mode == BrowserMode.FORCE_JOIN_PICK) {
            lore.add(cc("&6Left-click &7to force-join here"));
        } else {
            lore.add(cc("&6Left-click &7→ inspect"));
            lore.add(cc("&eShift-click &7→ open vault"));
        }
        return named(Material.PAPER, "&6&l" + clan.getName(), lore.toArray(new String[lore.size()]));
    }

    private ItemStack buildPlayerSkull(Player target, PickerMode mode) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(target.getName());
        meta.setDisplayName(cc("&e" + target.getName()));

        List<String> lore = new ArrayList<String>();
        Clan clan = plugin.getClanManager().getClanByPlayer(target);
        lore.add(cc("&7&l&m----------------"));
        if (clan != null) {
            lore.add(cc("&7Team: &f" + clan.getName() + " &7[" + clan.getTag() + "]"));
        } else {
            lore.add(cc("&7Team: &8none"));
        }
        lore.add(cc("&7&l&m----------------"));
        if (mode == PickerMode.FORCE_JOIN) {
            lore.add(cc("&6Left-click &7→ pick destination team"));
        } else {
            lore.add(cc("&eShift-click &7→ force kick"));
        }
        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    private static void fillFrame(Inventory inv) {
        ItemStack gold = glassPane((short) 1);
        ItemStack black = glassPane((short) 15);
        ItemStack gray = glassPane((short) 7);
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            boolean top = i < 9;
            boolean bot = i >= size - 9;
            boolean side = i % 9 == 0 || i % 9 == 8;
            boolean corner = i == 0 || i == 8 || i == size - 9 || i == size - 1;
            if (corner) {
                inv.setItem(i, gold);
            } else if (top || bot) {
                inv.setItem(i, black);
            } else if (side) {
                inv.setItem(i, gray);
            }
        }
    }

    private static ItemStack glassPane(short data) {
        ItemStack it = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setDisplayName(" ");
            it.setItemMeta(m);
        }
        return it;
    }

    private ItemStack named(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(cc(name));
        if (loreLines != null && loreLines.length > 0) {
            List<String> lore = new ArrayList<String>();
            for (String line : loreLines) {
                if (line == null) {
                    continue;
                }
                if (line.isEmpty()) {
                    lore.add(" ");
                } else {
                    lore.add(cc(line));
                }
            }
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
