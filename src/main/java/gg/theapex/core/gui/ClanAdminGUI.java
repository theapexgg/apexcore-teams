package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.TeamTokenManager;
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
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Staff inspection GUI for a single team.
 * Open via: {@code plugin.getClanAdminGUI().open(staff, clan)}
 */
public class ClanAdminGUI implements Listener {

    private static final DecimalFormat DF = new DecimalFormat("0.00");
    private static final long INPUT_TIMEOUT_MS = 20_000L;

    private static final int SLOT_INFO = 4;
    private static final int SLOT_VAULT = 10;
    private static final int SLOT_STRIKE = 12;
    private static final int SLOT_RMSTRIKE = 14;
    private static final int SLOT_CLRSTRIKE = 16;
    private static final int SLOT_POINT_HIST = 19;
    private static final int SLOT_POINT_SUM = 20;
    private static final int SLOT_DISBAND = 22;
    private static final int SLOT_BANK_LOG = 24;
    private static final int SLOT_EDIT_BANK = 25;
    private static final int SLOT_POINTS = 28;
    private static final int SLOT_TOKENS = 29;
    private static final int SLOT_ANNOUNCE = 30;
    private static final int SLOT_RENAME = 32;
    private static final int SLOT_TRANSFER = 34;
    private static final int SLOT_BACK = 45;

    private static final int SUB_ADD = 11;
    private static final int SUB_TAKE = 13;
    private static final int SUB_SET = 15;
    private static final int SUB_RESET = 16;
    private static final int SUB_INFO = 4;
    private static final int SUB_BACK = 22;

    private enum PendingType {
        POINTS_ADD,
        POINTS_REMOVE,
        POINTS_SET,
        BANK_ADD,
        BANK_REMOVE,
        BANK_SET,
        TOKENS_ADD,
        TOKENS_REMOVE,
        TOKENS_SET,
        STRIKE,
        ANNOUNCE,
        RENAME,
        TRANSFER
    }

    private enum SubMenu {
        POINTS,
        BANK,
        TOKENS
    }

    private static final class PendingInput {
        final PendingType type;
        final String clanId;
        final long expiresAt;

        PendingInput(PendingType type, String clanId) {
            this.type = type;
            this.clanId = clanId;
            this.expiresAt = System.currentTimeMillis() + INPUT_TIMEOUT_MS;
        }

        boolean expired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    public static final class InspectHolder implements InventoryHolder {
        private final String clanId;

        public InspectHolder(String clanId) {
            this.clanId = clanId;
        }

        public String getClanId() {
            return clanId;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class ActionHolder implements InventoryHolder {
        private final String clanId;
        private final SubMenu menu;

        public ActionHolder(String clanId, SubMenu menu) {
            this.clanId = clanId;
            this.menu = menu;
        }

        public String getClanId() {
            return clanId;
        }

        public SubMenu getMenu() {
            return menu;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final ApexCore plugin;
    private final Map<UUID, PendingInput> pending = new HashMap<UUID, PendingInput>();

    public ClanAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static boolean isClanAdminInventory(Inventory inventory) {
        if (inventory == null) return false;
        InventoryHolder holder = inventory.getHolder();
        return holder instanceof InspectHolder || holder instanceof ActionHolder;
    }

    public void open(Player staff, Clan clan) {
        Inventory inv = Bukkit.createInventory(new InspectHolder(clan.getId()), 54,
                GuiTitles.action("TEAM INSPECT", clan.getName()));

        fillFrame(inv);

        List<String> infoLore = new ArrayList<String>();
        infoLore.add(cc("&7&l&m----------------"));
        infoLore.add(cc("&7Tag: &f[" + clan.getTag() + "]"));
        infoLore.add(cc("&7Members: &f" + clan.getMembers().size() + "/" + clan.getMaxMembers()));
        ClanManager cm = plugin.getClanManager();
        infoLore.add(cc("&7Board: &e" + cm.formatBoardPoints(clan)));
        if (cm.getActiveStrikePenaltyPercent(clan) > 0) {
            infoLore.add(cc("&7Earned: &f" + DF.format(clan.getPoints())));
        }
        infoLore.add(cc("&7Tokens: &b" + clan.getTeamTokens()));
        infoLore.add(cc("&7Kills: &a" + clan.getKills() + "  &7Deaths: &c" + clan.getDeaths()));
        infoLore.add(cc("&7KDR: &f" + DF.format(clan.getKDR())));
        infoLore.add(cc("&7KoTH Wins: &6" + clan.getKothWins()));
        infoLore.add(cc("&7Balance: &a$" + DF.format(clan.getBalance())));
        infoLore.add(cc("&7Strikes: " + (clan.getStrikes() >= 2 ? "&c" : "&e") + clan.getStrikes()
                + "/" + cm.getStrikeMax()));
        if (clan.getAnnouncement() != null && !clan.getAnnouncement().isEmpty()) {
            infoLore.add(cc("&7MOTD: &f" + clan.getAnnouncement()));
        }
        infoLore.add(cc("&7&l&m----------------"));
        inv.setItem(SLOT_INFO, makeItem(Material.NETHER_STAR,
                cc("&6&l" + clan.getName().toUpperCase()), infoLore));

        inv.setItem(SLOT_VAULT, makeItem(Material.CHEST,
                cc("&6&lVIEW VAULT"),
                Collections.singletonList(cc("&7Click to silently open the team item vault."))));

        inv.setItem(SLOT_POINT_HIST, makeItem(Material.BOOK,
                cc("&6&lPOINT HISTORY"),
                Arrays.asList(cc("&7Full audit trail of team point changes."),
                        cc("&7Up to 5000 entries (newest first)."),
                        cc("&7Sources, amounts, players, timestamps."))));

        inv.setItem(SLOT_POINT_SUM, makeItem(Material.GOLD_NUGGET,
                cc("&e&lPOINT BREAKDOWN"),
                Arrays.asList(cc("&7Totals grouped by source."),
                        cc("&7Compare with current CP — pre-audit"),
                        cc("&7or season balance may not be in trail."))));

        inv.setItem(SLOT_BANK_LOG, makeItem(Material.GOLD_INGOT,
                cc("&a&lVIEW BANK LOG"),
                Arrays.asList(cc("&7Balance: &a$" + DF.format(clan.getBalance())),
                        cc("&7Click to view recent bank transactions."))));

        inv.setItem(SLOT_EDIT_BANK, makeItem(Material.EMERALD_BLOCK,
                cc("&2&lEDIT BANK"),
                Arrays.asList(cc("&7Balance: &a$" + DF.format(clan.getBalance())),
                        cc("&eClick &7to add, take, set, or reset."))));

        inv.setItem(SLOT_STRIKE, makeItem(Material.REDSTONE,
                cc("&c&lISSUE STRIKE"),
                Arrays.asList(cc("&7Left-click, then type a reason in chat."),
                        cc("&8Cheat jails already strike the tag. Use this"),
                        cc("&8for other roster offences, not the same cheater."),
                        cc("&8Standing tax: 1st=−20%, 2nd=−40%, 3rd=disband."))));

        inv.setItem(SLOT_RMSTRIKE, makeItem(Material.EMERALD,
                cc("&a&lREMOVE LAST STRIKE"),
                Arrays.asList(cc("&7Removes the most recent strike."),
                        cc("&7Restores that slice of points on the board."),
                        cc("&7Current: &e" + clan.getStrikes() + "/" + plugin.getClanManager().getStrikeMax()))));

        inv.setItem(SLOT_CLRSTRIKE, makeItem(Material.BARRIER,
                cc("&e&lCLEAR ALL STRIKES"),
                Collections.singletonList(cc("&7Clears all " + clan.getStrikes() + " strike(s)."))));

        inv.setItem(SLOT_DISBAND, makeItem(Material.TNT,
                cc("&4&lFORCE DISBAND"),
                Arrays.asList(cc("&cShift+Click to permanently disband this team."),
                        cc("&8This cannot be undone."))));

        inv.setItem(SLOT_POINTS, makeItem(Material.GOLD_BLOCK,
                cc("&6&lEDIT POINTS"),
                Arrays.asList(cc("&7Earned: &e" + DF.format(clan.getPoints())),
                        cc("&7Board: &e" + plugin.getClanManager().formatBoardPoints(clan)),
                        cc("&eClick &7to add, take, set, or reset."))));

        inv.setItem(SLOT_TOKENS, makeItem(Material.DIAMOND,
                cc("&b&lEDIT TOKENS"),
                Arrays.asList(cc("&7Tokens: &b" + clan.getTeamTokens()),
                        cc("&eClick &7to add, take, set, or reset."))));

        inv.setItem(SLOT_ANNOUNCE, makeItem(Material.SIGN,
                cc("&b&lSET ANNOUNCEMENT"),
                Arrays.asList(cc("&7Current: &f" + (clan.getAnnouncement() == null || clan.getAnnouncement().isEmpty()
                                ? "none" : clan.getAnnouncement())),
                        cc("&eClick &7then type the new MOTD in chat."))));

        inv.setItem(SLOT_RENAME, makeItem(Material.NAME_TAG,
                cc("&d&lRENAME TEAM"),
                Arrays.asList(cc("&7Current: &f" + clan.getName()),
                        cc("&eClick &7then type a new name (3-10 alphanumeric)."))));

        inv.setItem(SLOT_TRANSFER, makeItem(Material.GOLD_HELMET,
                cc("&e&lTRANSFER LEADERSHIP"),
                Arrays.asList(cc("&7Type an online member name in chat."),
                        cc("&8They must already be on this team."))));

        inv.setItem(SLOT_BACK, makeItem(Material.ARROW, cc("&c« Back"),
                Collections.singletonList(cc("&7Return to team browser."))));

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CLICK, 1f, 1.2f);
    }

    public void openPointsMenu(Player staff, Clan clan) {
        openActionMenu(staff, clan, SubMenu.POINTS);
    }

    public void openBankMenu(Player staff, Clan clan) {
        openActionMenu(staff, clan, SubMenu.BANK);
    }

    public void openTokensMenu(Player staff, Clan clan) {
        openActionMenu(staff, clan, SubMenu.TOKENS);
    }

    private void openActionMenu(Player staff, Clan clan, SubMenu menu) {
        String action;
        if (menu == SubMenu.POINTS) {
            action = "TEAM POINTS";
        } else if (menu == SubMenu.BANK) {
            action = "TEAM BANK";
        } else {
            action = "TEAM TOKENS";
        }
        Inventory inv = Bukkit.createInventory(new ActionHolder(clan.getId(), menu), 27,
                GuiTitles.action(action, clan.getName()));

        fillFrame(inv);

        String current;
        if (menu == SubMenu.POINTS) {
            current = "&7Earned: &e" + DF.format(clan.getPoints())
                    + "  &7Board: &e" + plugin.getClanManager().formatBoardPoints(clan);
        } else if (menu == SubMenu.BANK) {
            current = "&7Current: &a$" + DF.format(clan.getBalance());
        } else {
            current = "&7Current: &b" + clan.getTeamTokens() + " tokens";
        }

        inv.setItem(SUB_INFO, makeItem(Material.NETHER_STAR,
                cc("&6&l" + clan.getName().toUpperCase()),
                Arrays.asList(cc(current),
                        cc("&7Choose an action below."))));

        inv.setItem(SUB_ADD, makeItem(Material.EMERALD,
                cc("&a&lADD"),
                Arrays.asList(cc("&7Type an amount in chat to add."),
                        cc("&8Type &ccancel &8to abort."))));

        inv.setItem(SUB_TAKE, makeItem(Material.REDSTONE,
                cc("&c&lTAKE"),
                Arrays.asList(cc("&7Type an amount in chat to remove."),
                        cc("&8Type &ccancel &8to abort."))));

        inv.setItem(SUB_SET, makeItem(Material.GOLD_INGOT,
                cc("&e&lSET"),
                Arrays.asList(cc("&7Type an amount in chat to set exactly."),
                        cc("&8Type &ccancel &8to abort."))));

        String resetWhat = menu == SubMenu.POINTS ? "points"
                : (menu == SubMenu.BANK ? "balance" : "tokens");
        inv.setItem(SUB_RESET, makeItem(Material.TNT,
                cc("&4&lRESET"),
                Arrays.asList(cc("&7Sets " + resetWhat + " to &f0&7."),
                        cc("&cShift+Click &7to confirm."))));

        inv.setItem(SUB_BACK, makeItem(Material.ARROW, cc("&7« Back"),
                Collections.singletonList(cc("&7Return to team inspect."))));

        staff.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        InventoryHolder holder = e.getInventory().getHolder();
        if (!(holder instanceof InspectHolder) && !(holder instanceof ActionHolder)) return;

        e.setCancelled(true);
        if (e.getRawSlot() < 0 || e.getRawSlot() >= e.getInventory().getSize()) return;
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;
        if (!staff.hasPermission("apex.admin")) return;

        if (holder instanceof ActionHolder) {
            handleActionClick(staff, (ActionHolder) holder, e);
            return;
        }

        InspectHolder inspect = (InspectHolder) holder;
        Clan clan = plugin.getClanManager().getClanById(inspect.getClanId());
        if (clan == null) {
            staff.closeInventory();
            return;
        }

        int slot = e.getRawSlot();
        switch (slot) {
            case SLOT_BACK:
                if (plugin.getTeamAdminHubGUI() != null) {
                    plugin.getTeamAdminHubGUI().openBrowser(staff);
                } else {
                    staff.closeInventory();
                }
                break;

            case SLOT_VAULT:
                staff.closeInventory();
                Inventory vault = clan.getVault();
                if (plugin.getPetManager() != null) plugin.getPetManager().repairInventory(vault);
                staff.openInventory(vault);
                LogUtil.logAdminAction(staff.getName(), "team vault open (gui)", clan.getName());
                staff.sendMessage(ChatColor.GREEN + "✔ " + ChatColor.GRAY
                        + "Opened " + clan.getName() + "'s vault.");
                break;

            case SLOT_POINT_HIST:
                staff.closeInventory();
                new ClanPointHistoryGUI(plugin).open(staff, clan, 1);
                break;

            case SLOT_POINT_SUM:
                staff.closeInventory();
                new ClanPointHistoryGUI(plugin).openBreakdown(staff, clan);
                break;

            case SLOT_BANK_LOG:
                staff.closeInventory();
                staff.performCommand("clan admin bank " + clan.getName());
                break;

            case SLOT_EDIT_BANK:
                openBankMenu(staff, clan);
                break;

            case SLOT_POINTS:
                openPointsMenu(staff, clan);
                break;

            case SLOT_TOKENS:
                openTokensMenu(staff, clan);
                break;

            case SLOT_STRIKE:
                beginChatInput(staff, clan, PendingType.STRIKE,
                        ChatUtil.color("&6&lTEAM &8» &7Type the strike reason (or &ccancel&7):"));
                break;

            case SLOT_ANNOUNCE:
                beginChatInput(staff, clan, PendingType.ANNOUNCE,
                        ChatUtil.color("&6&lTEAM &8» &7Type the new announcement (or &ccancel&7):"),
                        ChatUtil.color("&8Current: &f" + (clan.getAnnouncement() == null || clan.getAnnouncement().isEmpty()
                                ? "none" : clan.getAnnouncement())));
                break;

            case SLOT_RENAME:
                beginChatInput(staff, clan, PendingType.RENAME,
                        ChatUtil.color("&6&lTEAM &8» &7Type the new team name (3-10 alphanumeric), or &ccancel&7:"),
                        ChatUtil.color("&8Current: &f" + clan.getName()));
                break;

            case SLOT_TRANSFER:
                beginChatInput(staff, clan, PendingType.TRANSFER,
                        ChatUtil.color("&6&lTEAM &8» &7Type an online member name to transfer leadership (or &ccancel&7):"));
                break;

            case SLOT_RMSTRIKE:
                if (clan.getStrikes() == 0) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "No strikes to remove.");
                    return;
                }
                clan.removeLastStrike();
                plugin.getClanManager().saveClan(clan);
                plugin.getClanManager().updateLeaderboard();
                staff.sendMessage(ChatColor.GREEN + "✔ Removed one strike. Now: "
                        + clan.getStrikes() + "/" + plugin.getClanManager().getStrikeMax());
                int tax = plugin.getClanManager().getActiveStrikePenaltyPercent(clan);
                if (tax > 0) {
                    staff.sendMessage(ChatColor.GRAY + "Standing board tax is now -" + tax + "%.");
                    clan.broadcast(ChatColor.GREEN + "✔ A strike has been removed by " + staff.getName()
                            + ChatColor.GRAY + " (point tax now -" + tax + "%).");
                } else {
                    staff.sendMessage(ChatColor.GRAY + "Standing point tax cleared.");
                    clan.broadcast(ChatColor.GREEN + "✔ A strike has been removed by " + staff.getName()
                            + ChatColor.GRAY + " (point tax cleared).");
                }
                open(staff, clan);
                break;

            case SLOT_CLRSTRIKE:
                int old = clan.getStrikes();
                clan.clearStrikes();
                plugin.getClanManager().saveClan(clan);
                plugin.getClanManager().updateLeaderboard();
                staff.sendMessage(ChatColor.GREEN + "✔ Cleared " + old + " strikes.");
                staff.sendMessage(ChatColor.GRAY + "Standing point tax cleared.");
                clan.broadcast(ChatColor.GREEN + "✔ All strikes cleared by " + staff.getName()
                        + ChatColor.GRAY + " (point tax cleared).");
                open(staff, clan);
                break;

            case SLOT_DISBAND:
                if (e.isShiftClick()) {
                    staff.closeInventory();
                    Bukkit.broadcastMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD
                            + "⚠ " + ChatColor.RED + "Team " + clan.getName()
                            + " has been force-disbanded by staff!");
                    plugin.getClanManager().disbandClan(clan);
                    staff.sendMessage(ChatColor.GREEN + "✔ Team disbanded.");
                    if (plugin.getTeamAdminHubGUI() != null) {
                        plugin.getTeamAdminHubGUI().openBrowser(staff);
                    }
                } else {
                    staff.sendMessage(ChatColor.RED + "Shift+Click to confirm disband.");
                }
                break;

            default:
                break;
        }
    }

    private void handleActionClick(Player staff, ActionHolder holder, InventoryClickEvent e) {
        Clan clan = plugin.getClanManager().getClanById(holder.getClanId());
        if (clan == null) {
            staff.closeInventory();
            return;
        }

        SubMenu menu = holder.getMenu();
        int slot = e.getRawSlot();

        if (slot == SUB_BACK) {
            open(staff, clan);
            return;
        }

        if (slot == SUB_ADD) {
            PendingType type = menu == SubMenu.POINTS ? PendingType.POINTS_ADD
                    : (menu == SubMenu.BANK ? PendingType.BANK_ADD : PendingType.TOKENS_ADD);
            beginChatInput(staff, clan, type,
                    ChatUtil.color("&6&lTEAM &8» &7Type an amount to &aadd&7 (or &ccancel&7):"));
            return;
        }
        if (slot == SUB_TAKE) {
            PendingType type = menu == SubMenu.POINTS ? PendingType.POINTS_REMOVE
                    : (menu == SubMenu.BANK ? PendingType.BANK_REMOVE : PendingType.TOKENS_REMOVE);
            beginChatInput(staff, clan, type,
                    ChatUtil.color("&6&lTEAM &8» &7Type an amount to &ctake&7 (or &ccancel&7):"));
            return;
        }
        if (slot == SUB_SET) {
            PendingType type = menu == SubMenu.POINTS ? PendingType.POINTS_SET
                    : (menu == SubMenu.BANK ? PendingType.BANK_SET : PendingType.TOKENS_SET);
            beginChatInput(staff, clan, type,
                    ChatUtil.color("&6&lTEAM &8» &7Type the amount to &eset&7 (or &ccancel&7):"));
            return;
        }
        if (slot == SUB_RESET) {
            if (!e.isShiftClick()) {
                staff.sendMessage(ChatColor.RED + "Shift+Click to confirm reset.");
                return;
            }
            if (menu == SubMenu.POINTS) {
                double before = clan.getPoints();
                if (before != 0) {
                    plugin.getClanManager().modifyCompetitivePoints(
                            clan, -before, false, "admin-reset", staff.getName(), "reset");
                }
                LogUtil.logAdminAction(staff.getName(), "team points reset", clan.getName() + " -> 0");
                staff.sendMessage(ChatColor.GREEN + "✔ " + clan.getName() + " points reset to 0.");
            } else if (menu == SubMenu.BANK) {
                plugin.getClanManager().modifyBankBalance(clan, "set", 0, staff.getName());
                LogUtil.logAdminAction(staff.getName(), "team bank reset", clan.getName() + " -> 0");
                staff.sendMessage(ChatColor.GREEN + "✔ " + clan.getName() + " bank reset to $0.");
            } else {
                TeamTokenManager tokens = plugin.getTeamTokenManager();
                if (tokens == null) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Team Tokens unavailable.");
                    open(staff, clan);
                    return;
                }
                tokens.adminModify(clan, "set", 0, staff.getName());
                LogUtil.logAdminAction(staff.getName(), "team tokens reset", clan.getName() + " -> 0");
                staff.sendMessage(ChatColor.GREEN + "✔ " + clan.getName() + " tokens reset to 0.");
            }
            open(staff, clan);
        }
    }

    private void beginChatInput(Player staff, Clan clan, PendingType type, String... lines) {
        pending.put(staff.getUniqueId(), new PendingInput(type, clan.getId()));
        staff.closeInventory();
        for (String line : lines) {
            if (line != null) staff.sendMessage(line);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        PendingInput input = pending.get(e.getPlayer().getUniqueId());
        if (input == null) return;

        e.setCancelled(true);
        Player staff = e.getPlayer();
        String message = e.getMessage().trim();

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
        final PendingType type = input.type;
        final String clanId = input.clanId;

        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!staff.isOnline()) return;
                if (message.equalsIgnoreCase("cancel")) {
                    staff.sendMessage(ChatColor.GRAY + "Cancelled.");
                    Clan clan = plugin.getClanManager().getClanById(clanId);
                    if (clan != null) open(staff, clan);
                    return;
                }
                applyPending(staff, clanId, type, message);
            }
        });
    }

    private void applyPending(Player staff, String clanId, PendingType type, String message) {
        Clan clan = plugin.getClanManager().getClanById(clanId);
        if (clan == null) {
            staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Team no longer exists.");
            return;
        }

        ClanManager cm = plugin.getClanManager();

        switch (type) {
            case POINTS_ADD:
            case POINTS_REMOVE:
            case POINTS_SET:
            case BANK_ADD:
            case BANK_REMOVE:
            case BANK_SET: {
                double amount;
                try {
                    amount = Double.parseDouble(message);
                } catch (NumberFormatException ex) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Invalid amount.");
                    reopenAction(staff, clan, type);
                    return;
                }
                if (amount < 0) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Amount must be positive.");
                    reopenAction(staff, clan, type);
                    return;
                }

                if (type == PendingType.POINTS_ADD || type == PendingType.POINTS_REMOVE || type == PendingType.POINTS_SET) {
                    double delta;
                    String source;
                    String op;
                    if (type == PendingType.POINTS_ADD) {
                        delta = amount;
                        source = "admin-add";
                        op = "add";
                    } else if (type == PendingType.POINTS_REMOVE) {
                        delta = -amount;
                        source = "admin-remove";
                        op = "remove";
                    } else {
                        delta = amount - clan.getPoints();
                        source = "admin-set";
                        op = "set";
                    }
                    cm.modifyCompetitivePoints(clan, delta, false, source, staff.getName(), op + " " + amount);
                    LogUtil.logAdminAction(staff.getName(), "team points " + op, clan.getName() + " -> " + clan.getPoints());
                    staff.sendMessage(ChatColor.GREEN + "✔ " + clan.getName() + " earned points updated to "
                            + DF.format(clan.getPoints()) + ChatColor.GRAY + " (board "
                            + plugin.getClanManager().formatBoardPoints(clan) + ").");
                } else {
                    String op = type == PendingType.BANK_ADD ? "add"
                            : (type == PendingType.BANK_REMOVE ? "remove" : "set");
                    cm.modifyBankBalance(clan, op, amount, staff.getName());
                    LogUtil.logAdminAction(staff.getName(), "team bank " + op, clan.getName() + " -> " + clan.getBalance());
                    staff.sendMessage(ChatColor.GREEN + "✔ " + clan.getName() + " bank updated to $" + DF.format(clan.getBalance()));
                }
                open(staff, clan);
                break;
            }

            case TOKENS_ADD:
            case TOKENS_REMOVE:
            case TOKENS_SET: {
                int amount;
                try {
                    amount = Integer.parseInt(message);
                } catch (NumberFormatException ex) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Invalid amount.");
                    reopenAction(staff, clan, type);
                    return;
                }
                if (amount < 0) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Amount must be positive.");
                    reopenAction(staff, clan, type);
                    return;
                }
                TeamTokenManager tokens = plugin.getTeamTokenManager();
                if (tokens == null) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Team Tokens unavailable.");
                    open(staff, clan);
                    return;
                }
                String op = type == PendingType.TOKENS_ADD ? "add"
                        : (type == PendingType.TOKENS_REMOVE ? "remove" : "set");
                int balance = tokens.adminModify(clan, op, amount, staff.getName());
                if (balance < 0) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "Failed to modify tokens.");
                    open(staff, clan);
                    return;
                }
                LogUtil.logAdminAction(staff.getName(), "team tokens " + op, clan.getName() + " -> " + balance);
                staff.sendMessage(ChatColor.GREEN + "✔ " + clan.getName() + " now has " + ChatColor.AQUA
                        + balance + ChatColor.GRAY + " Team Tokens.");
                open(staff, clan);
                break;
            }

            case STRIKE: {
                if (cm.isDuplicateCheatStaffStrike(clan, message)) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY
                            + "Cheat jails already strike that tag. Don't stack another for the same cheater.");
                    open(staff, clan);
                    break;
                }
                ClanManager.StrikeIssueResult result = cm.issueStrike(staff, clan, message);
                staff.sendMessage(ChatColor.GREEN + "✔ Issued strike to " + clan.getName()
                        + ". They now have " + result.getCurrentStrikes() + " strikes.");
                if (!result.isDisbanded() && result.getPenaltyPercent() > 0) {
                    staff.sendMessage(ChatColor.GRAY + "Standing -" + result.getPenaltyPercent()
                            + "% on the board. Board: "
                            + ClanManager.formatClanPoints(cm.getEffectivePoints(clan))
                            + " (earned " + ClanManager.formatClanPoints(clan.getPoints()) + ").");
                }
                if (!result.isDisbanded()) {
                    open(staff, clan);
                } else if (plugin.getTeamAdminHubGUI() != null) {
                    plugin.getTeamAdminHubGUI().openBrowser(staff);
                }
                break;
            }

            case ANNOUNCE: {
                clan.setAnnouncement(message);
                cm.saveClan(clan);
                LogUtil.logAdminAction(staff.getName(), "team announce", clan.getName());
                staff.sendMessage(ChatColor.GREEN + "✔ Announcement set for " + clan.getName() + ".");
                clan.broadcast(ChatColor.GOLD + "Team announcement updated by staff.");
                open(staff, clan);
                break;
            }

            case RENAME: {
                if (!message.matches("[a-zA-Z0-9]{3,10}")) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY
                            + "Name must be 3-10 alphanumeric characters.");
                    beginChatInput(staff, clan, PendingType.RENAME,
                            ChatUtil.color("&6&lTEAM &8» &7Type the new team name (or &ccancel&7):"));
                    return;
                }
                String oldName = clan.getName();
                if (!cm.renameClan(clan, message)) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "That name is unavailable.");
                    beginChatInput(staff, clan, PendingType.RENAME,
                            ChatUtil.color("&6&lTEAM &8» &7Type the new team name (or &ccancel&7):"));
                    return;
                }
                LogUtil.logAdminAction(staff.getName(), "team rename", oldName + " -> " + message);
                staff.sendMessage(ChatColor.GREEN + "✔ Renamed " + oldName + " to " + message + ".");
                open(staff, clan);
                break;
            }

            case TRANSFER: {
                Player target = Bukkit.getPlayerExact(message);
                if (target == null || !clan.getMembers().containsKey(target.getUniqueId())) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY
                            + "Online team member not found.");
                    beginChatInput(staff, clan, PendingType.TRANSFER,
                            ChatUtil.color("&6&lTEAM &8» &7Type an online member name (or &ccancel&7):"));
                    return;
                }
                if (target.getUniqueId().equals(clan.getLeader())) {
                    staff.sendMessage(ChatColor.RED + "✖ " + ChatColor.GRAY + "They are already the leader.");
                    open(staff, clan);
                    return;
                }
                cm.transferLeadership(clan, target.getUniqueId());
                LogUtil.logAdminAction(staff.getName(), "team transfer",
                        clan.getName() + " -> " + target.getName());
                staff.sendMessage(ChatColor.GREEN + "✔ Leadership transferred to " + target.getName() + ".");
                clan.broadcast(ChatColor.GOLD + target.getName() + " is now the team leader.");
                open(staff, clan);
                break;
            }

            default:
                break;
        }
    }

    private void reopenAction(Player staff, Clan clan, PendingType type) {
        if (type == PendingType.POINTS_ADD || type == PendingType.POINTS_REMOVE || type == PendingType.POINTS_SET) {
            openPointsMenu(staff, clan);
        } else if (type == PendingType.BANK_ADD || type == PendingType.BANK_REMOVE || type == PendingType.BANK_SET) {
            openBankMenu(staff, clan);
        } else {
            openTokensMenu(staff, clan);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
    }

    private ItemStack makeItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillFrame(Inventory inv) {
        ItemStack gold = glass((short) 1);
        ItemStack black = glass((short) 15);
        ItemStack gray = glass((short) 7);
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

    private ItemStack glass(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
