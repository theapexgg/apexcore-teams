package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.Accolade;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.TeamPermission;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.gui.ClanAdminGUI;
import gg.theapex.core.gui.ClanContributionsGUI;
import gg.theapex.core.gui.ClanPointHistoryGUI;
import gg.theapex.core.gui.ClanTopGUI;
import gg.theapex.core.gui.ClanUpgradeGUI;
import gg.theapex.core.gui.TeamPermissionsGUI;
import gg.theapex.core.managers.ClanBoosterManager;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.OutpostManager;
import gg.theapex.core.managers.TeamTokenManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.text.SimpleDateFormat;
import java.util.*;

public class ClanCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;
    private final ClanManager clanManager;

    private final String PRIMARY = ChatColor.GOLD.toString();
    private final String ACCENT = ChatColor.YELLOW.toString();
    private final String TEXT = ChatColor.GRAY.toString();
    private final String VALUE = ChatColor.WHITE.toString();
    private final String ERROR_PREFIX = ChatColor.RED + "X " + ChatColor.GRAY;
    private final String SUCCESS_PREFIX = ChatColor.GREEN + "+ " + ChatColor.GRAY;

    private final String LINE = ChatColor.GRAY + "" + ChatColor.BOLD + "" + ChatColor.STRIKETHROUGH + "  ----------------------------------------  ";

    public ClanCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.clanManager = plugin.getClanManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length == 0) {
            sendHelp(p);
            return true;
        }

        String sub = args[0].toLowerCase();
        Clan clan = clanManager.getClanByPlayer(p);

        switch (sub) {
            case "create": handleCreate(p, args); break;
            case "disband": handleDisband(p, clan); break;
            case "invite": handleInvite(p, clan, args); break;
            case "join": handleJoin(p, args); break;
            case "leave": handleLeave(p, clan); break;
            case "kick": handleKick(p, clan, args); break;
            case "bank": handleBank(p, clan); break;
            case "deposit":
            case "d": handleDeposit(p, clan, args); break;
            case "withdraw":
            case "w": handleWithdraw(p, clan, args); break;
            case "info":
            case "who":
            case "show":
                handleInfo(p, args.length > 1 ? args[1] : null, clan);
                break;
            case "vault":
            case "v":
                handleVault(p, clan);
                break;
            case "perms":
            case "permissions":
            case "vaultperms":
                handlePerms(p, clan);
                break;
            case "upgrade":
            case "upgrades":
                if (checkClan(p, clan)) new ClanUpgradeGUI(plugin).open(p, clan);
                break;
            case "tokens":
            case "token":
                handleTokens(p, clan, args);
                break;
            case "challenges":
            case "challenge":
                if (checkClan(p, clan)) new gg.theapex.core.gui.TeamChallengeGUI(plugin).open(p, clan);
                break;
            case "contributions":
            case "contribution":
            case "contrib":
                handleContributions(p, clan);
                break;
            case "accolades":
            case "accolade":
                handleAccolades(p, args.length > 1 ? args[1] : null, clan);
                break;
            case "ff":
            case "friendlyfire": handleFriendlyFire(p, clan); break;
            case "promote": handlePromote(p, clan, args); break;
            case "demote": handleDemote(p, clan, args); break;
            case "leader":
            case "transfer": handleLeader(p, clan, args); break;
            case "chat":
            case "c": handleChat(p, clan, args); break;
            case "top":
            case "list":
                ClanTopGUI.open(p);
                break;
            case "wager":
            case "ranked":
                handleWager(p, args);
                break;
            case "admin":
                handleAdmin(p, args);
                break;

            default: sendHelp(p); break;
        }
        return true;
    }

    private void handleWager(Player p, String[] args) {
        gg.theapex.core.managers.WagerManager wm = plugin.getWagerManager();
        if (wm == null) {
            p.sendMessage(ERROR_PREFIX + "Ranked is not loaded.");
            return;
        }
        if (args.length < 2) {
            wm.openGui(p);
            return;
        }
        String sub = args[1].toLowerCase();
        switch (sub) {
            case "queue":
                wm.openGui(p);
                if (clanManager.getClanByPlayer(p) != null
                        && clanManager.getClanByPlayer(p).isCaptain(p.getUniqueId())) {
                    wm.confirmQueue(p);
                }
                break;
            case "leave":
                wm.leaveQueue(p);
                break;
            case "ready":
                wm.ready(p);
                break;
            case "challenge":
                if (args.length < 3) {
                    wm.msg(p, "&cUsage: /team wager challenge <team>");
                    return;
                }
                wm.challenge(p, args[2]);
                break;
            case "accept":
                wm.accept(p);
                break;
            case "deny":
                wm.deny(p);
                break;
            case "top":
            case "status":
                wm.sendTop(p, 10);
                break;
            case "setspawn":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage(ERROR_PREFIX + "No permission.");
                    return;
                }
                if (args.length < 3) {
                    wm.msg(p, "&cUsage: /team wager setspawn a|b|spec");
                    return;
                }
                wm.setSpawn(p, args[2].toLowerCase());
                break;
            case "setarena":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage(ERROR_PREFIX + "No permission.");
                    return;
                }
                wm.setArenaRegion(p, args.length > 2 ? args[2] : null);
                break;
            case "setnpc":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage(ERROR_PREFIX + "No permission.");
                    return;
                }
                wm.setNpc(p);
                break;
            case "arenainfo":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage(ERROR_PREFIX + "No permission.");
                    return;
                }
                wm.sendArenaInfo(p);
                break;
            case "cancel":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage(ERROR_PREFIX + "No permission.");
                    return;
                }
                wm.cancelLive(p);
                break;
            case "reverse":
                if (!p.hasPermission("apex.admin")) {
                    p.sendMessage(ERROR_PREFIX + "No permission.");
                    return;
                }
                wm.reverseLast(p);
                break;
            default:
                wm.openGui(p);
                break;
        }
    }

    private void handleAdmin(Player p, String[] args) {
        if (!p.hasPermission("apex.admin")) {
            p.sendMessage(ERROR_PREFIX + "No permission.");
            return;
        }
        if (args.length < 2) {
            if (plugin.getTeamAdminHubGUI() != null) {
                plugin.getTeamAdminHubGUI().openHub(p);
            } else {
                p.sendMessage(ERROR_PREFIX + "Team Admin GUI unavailable.");
            }
            return;
        }

        String action = args[1].toLowerCase();

       
        if (action.equals("inspect")) {
            if (args.length < 3) { p.sendMessage(ChatColor.GRAY + "Usage: /team admin inspect <teamName>"); return; }
            Clan c = plugin.getClanManager().getClanByName(args[2]);
            if (c == null) { p.sendMessage(ChatColor.RED + "Team not found."); return; }
            if (plugin.getClanAdminGUI() != null) {
                plugin.getClanAdminGUI().open(p, c);
            } else {
                new ClanAdminGUI(plugin).open(p, c);
            }
            return;
        }

        if (action.equals("list")) {
            handleAdminList(p, args);
            return;
        }

        if (action.equals("history")) {
            handleAdminHistory(p, args);
            return;
        }

        if (action.equals("summary")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /team admin summary <team>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Team not found."); return; }
            handleAdminSummary(p, c);
            return;
        }

        if (action.equals("bank")) {
            handleAdminBank(p, args);
            return;
        }

        if (action.equals("forcejoin")) {
            if (args.length < 4) { p.sendMessage(ERROR_PREFIX + "Usage: /team admin forcejoin <player> <team>"); return; }
            Player t = Bukkit.getPlayer(args[2]);
            if (t == null) { p.sendMessage(ERROR_PREFIX + "Player offline."); return; }
            Clan c = clanManager.getClanByName(args[3]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Team not found."); return; }

            if (clanManager.getClanByPlayer(t) != null) clanManager.leaveClan(t, clanManager.getClanByPlayer(t));
            clanManager.joinClan(t, c);
            LogUtil.logAdminAction(p.getName(), "clan forcejoin", t.getName() + " -> " + c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Forced " + t.getName() + " into " + c.getName());
        }
        else if (action.equals("forcekick")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /team admin forcekick <player>"); return; }
            Player t = Bukkit.getPlayer(args[2]);
            if (t == null) { p.sendMessage(ERROR_PREFIX + "Player offline."); return; }
            Clan c = clanManager.getClanByPlayer(t);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Player is not in a team."); return; }
            if (c.isLeader(t.getUniqueId())) {
                p.sendMessage(ERROR_PREFIX + "Cannot force-kick the leader. Transfer leadership first "
                        + "(/team admin inspect → Transfer).");
                return;
            }

            clanManager.kickMember(t.getUniqueId(), c);
            LogUtil.logAdminAction(p.getName(), "clan forcekick", t.getName() + " from " + c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Force-kicked " + t.getName() + " from " + c.getName());
        }
        else if (action.equals("disband")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /team admin disband <team>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Team not found."); return; }

            clanManager.disbandClan(c);
            LogUtil.logAdminAction(p.getName(), "clan disband", c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Admin force-disbanded team " + c.getName());
        }
        else if (action.equals("points")) {
            if (args.length < 5) { p.sendMessage(ERROR_PREFIX + "Usage: /team admin points <team> <add/remove/set> <amount>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Team not found."); return; }

            double amount;
            try { amount = Double.parseDouble(args[4]); } catch (Exception e) { p.sendMessage(ERROR_PREFIX + "Invalid amount."); return; }

            String op = args[3].toLowerCase();
            double delta;
            String source;
            if (op.equals("add")) {
                delta = amount;
                source = "admin-add";
            } else if (op.equals("remove")) {
                delta = -amount;
                source = "admin-remove";
            } else if (op.equals("set")) {
                delta = amount - c.getPoints();
                source = "admin-set";
            } else {
                p.sendMessage(ERROR_PREFIX + "Use add, remove, or set.");
                return;
            }

            clanManager.modifyCompetitivePoints(c, delta, false, source, p.getName(), op + " " + amount);
            LogUtil.logAdminAction(p.getName(), "team points " + op, c.getName() + " -> " + c.getPoints());
            p.sendMessage(SUCCESS_PREFIX + c.getName() + " earned points set to "
                    + ClanManager.formatClanPoints(c.getPoints())
                    + " (board " + clanManager.formatBoardPoints(c) + ").");
        }
        else if (action.equals("tokens") || action.equals("token")) {
            if (args.length < 5) { p.sendMessage(ERROR_PREFIX + "Usage: /team admin tokens <team> <add/remove/set> <amount>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Team not found."); return; }

            TeamTokenManager tokens = plugin.getTeamTokenManager();
            if (tokens == null) { p.sendMessage(ERROR_PREFIX + "Team Tokens are unavailable."); return; }

            int amount;
            try { amount = Integer.parseInt(args[4]); } catch (Exception e) { p.sendMessage(ERROR_PREFIX + "Invalid amount."); return; }

            String op = args[3].toLowerCase();
            int balance = tokens.adminModify(c, op, amount, p.getName());
            if (balance < 0) { p.sendMessage(ERROR_PREFIX + "Use add, remove, or set."); return; }

            LogUtil.logAdminAction(p.getName(), "team tokens " + op, c.getName() + " -> " + balance);
            p.sendMessage(SUCCESS_PREFIX + c.getName() + " now has " + ChatColor.AQUA + balance
                    + ChatColor.GRAY + " Team Tokens.");
        }
         else if (action.equals("vault")) {
            if (args.length < 3) { p.sendMessage(ERROR_PREFIX + "Usage: /team admin vault <team>"); return; }
            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) { p.sendMessage(ERROR_PREFIX + "Team not found."); return; }
            p.openInventory(repairVault(c.getVault()));
            LogUtil.logAdminAction(p.getName(), "team vault open", c.getName());
            p.sendMessage(SUCCESS_PREFIX + "Silently opened " + c.getName() + "'s vault.");
        } else if (action.equals("bundles") || action.equals("bundle")) {
            handleAdminBundles(p, args);
        } else if (action.equalsIgnoreCase("strike")) {
            if (args.length < 4) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin strike <team> <reason>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Team not found.");
                return;
            }

            // Build reason string
            StringBuilder reasonBuilder = new StringBuilder();
            for (int i = 3; i < args.length; i++) {
                reasonBuilder.append(args[i]);
                if (i < args.length - 1) reasonBuilder.append(" ");
            }
            String reason = reasonBuilder.toString();

            if (clanManager.isDuplicateCheatStaffStrike(c, reason)) {
                p.sendMessage(ERROR_PREFIX + "Cheat jails already strike that tag. Don't stack another for the same cheater.");
                return;
            }

            ClanManager.StrikeIssueResult result = clanManager.issueStrike(p, c, reason);

            p.sendMessage(SUCCESS_PREFIX + "Issued strike to " + c.getName()
                    + ". They now have " + result.getCurrentStrikes() + " strikes.");

            if (result.isDisbanded()) {
                return;
            }

            if (result.getPenaltyPercent() > 0) {
                p.sendMessage(SUCCESS_PREFIX + "Standing -" + result.getPenaltyPercent()
                        + "% Team Points on the board. Board: "
                        + ClanManager.formatClanPoints(clanManager.getEffectivePoints(c))
                        + " (earned " + ClanManager.formatClanPoints(c.getPoints()) + ").");
            }
        }
        else if (action.equalsIgnoreCase("removestrike")) {
            if (args.length < 3) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin removestrike <team>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Team not found.");
                return;
            }

            if (c.getStrikes() == 0) {
                p.sendMessage(ERROR_PREFIX + "Team has no strikes.");
                return;
            }

            c.removeLastStrike();
            clanManager.saveClan(c);
            clanManager.updateLeaderboard();

            p.sendMessage(SUCCESS_PREFIX + "Removed one strike from " + c.getName() + ". They now have " + c.getStrikes() + " strikes.");
            int tax = clanManager.getActiveStrikePenaltyPercent(c);
            if (tax > 0) {
                p.sendMessage(SUCCESS_PREFIX + "Standing board tax is now -" + tax + "%. Board: "
                        + clanManager.formatBoardPoints(c)
                        + " (earned " + ClanManager.formatClanPoints(c.getPoints()) + ").");
            } else {
                p.sendMessage(SUCCESS_PREFIX + "Standing point tax cleared. Board shows earned points.");
            }
            LogUtil.logAdminAction(p.getName(), "clan removestrike", c.getName());
            for (Player member : c.getOnlineMembers()) {
                member.sendMessage(ChatColor.GREEN + "+ A strike has been removed from your team by " + p.getName() + ".");
                member.sendMessage(ChatColor.GRAY + "Current Strikes: " + ChatColor.YELLOW + c.getStrikes() + "/" + clanManager.getStrikeMax());
                if (tax > 0) {
                    member.sendMessage(ChatColor.GRAY + "Point tax is now " + ChatColor.YELLOW + "-" + tax + "%"
                            + ChatColor.GRAY + " on the board.");
                } else {
                    member.sendMessage(ChatColor.GRAY + "Point tax cleared. The board shows your earned total.");
                }
            }
        }
        else if (action.equalsIgnoreCase("clearstrikes")) {
            if (args.length < 3) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin clearstrikes <team>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Team not found.");
                return;
            }

            int oldStrikes = c.getStrikes();
            c.clearStrikes();
            clanManager.saveClan(c);
            clanManager.updateLeaderboard();

            p.sendMessage(SUCCESS_PREFIX + "Cleared all " + oldStrikes + " strikes from " + c.getName() + ".");
            p.sendMessage(SUCCESS_PREFIX + "Standing point tax cleared. Board shows earned points.");
            LogUtil.logAdminAction(p.getName(), "clan clearstrikes", c.getName());
            for (Player member : c.getOnlineMembers()) {
                member.sendMessage(ChatColor.GREEN + "+ All strikes have been cleared from your team by " + p.getName() + ".");
                member.sendMessage(ChatColor.GRAY + "Point tax cleared. The board shows your earned total.");
            }
        }
        else if (action.equalsIgnoreCase("strikeinfo")) {
            if (args.length < 3) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin strikeinfo <team>");
                return;
            }

            Clan c = clanManager.getClanByName(args[2]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Team not found.");
                return;
            }

            p.sendMessage(LINE);
            p.sendMessage("         " + ChatColor.RED + ChatColor.BOLD + c.getName().toUpperCase() + " STRIKES");
            p.sendMessage("");
            p.sendMessage(TEXT + "  Current Strikes: " + (c.getStrikes() >= 2 ? ChatColor.RED : ChatColor.YELLOW) + c.getStrikes() + "/" + clanManager.getStrikeMax());
            p.sendMessage("");

            if (c.getStrikeRecords().isEmpty()) {
                p.sendMessage(ChatColor.GRAY + "  No strike history.");
            } else {
                p.sendMessage(TEXT + "  Strike History:");
                java.text.SimpleDateFormat dateFormat = new java.text.SimpleDateFormat("MM/dd HH:mm");
                for (String record : c.getStrikeRecords()) {
                    try {
                        String[] parts = Clan.parseStrikeRecord(record);
                        if (parts == null) {
                            p.sendMessage(ChatColor.GRAY + "  [Invalid Record]");
                            continue;
                        }
                        long timestamp = Long.parseLong(parts[0]);
                        String admin = parts[1];
                        String reason = parts.length > 2 ? parts[2] : "No reason";
                        String date = dateFormat.format(new java.util.Date(timestamp));
                        p.sendMessage(ChatColor.GRAY + "  [" + date + "] " + ChatColor.YELLOW + admin + ChatColor.DARK_GRAY + " » " + ChatColor.WHITE + reason);
                    } catch (Exception e) {
                        p.sendMessage(ChatColor.GRAY + "  [Invalid Record]");
                    }
                }
            }
            p.sendMessage(LINE);
        }
        else if (action.equalsIgnoreCase("unlock")) {
            if (args.length < 3) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin unlock <player> [team]");
                return;
            }
            org.bukkit.OfflinePlayer target = Bukkit.getOfflinePlayer(args[2]);
            if (target == null || target.getUniqueId() == null) {
                p.sendMessage(ERROR_PREFIX + "Player not found.");
                return;
            }
            Clan lockClan = null;
            if (args.length >= 4) {
                lockClan = clanManager.getClanByName(args[3]);
                if (lockClan == null) {
                    p.sendMessage(ERROR_PREFIX + "Team not found.");
                    return;
                }
            }
            int removed = clanManager.unlockCheatRejoin(target.getUniqueId(), lockClan);
            String who = target.getName() != null ? target.getName() : args[2];
            if (removed <= 0) {
                p.sendMessage(ERROR_PREFIX + who + " has no cheat rejoin lock"
                        + (lockClan != null ? " for " + lockClan.getName() : "") + ".");
                return;
            }
            LogUtil.logAdminAction(p.getName(), "clan unlock", who
                    + (lockClan != null ? " -> " + lockClan.getName() : " (all)"));
            p.sendMessage(SUCCESS_PREFIX + "Cleared rejoin lock for " + who
                    + (lockClan != null ? " on " + lockClan.getName() : "") + ".");
        }

    }

    private void handleCreate(Player p, String[] args) {
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /team create <name>"); return; }
        if (clanManager.getClanByPlayer(p) != null) { p.sendMessage(ERROR_PREFIX + "You are already in a team."); return; }

        String name = args[1];
        if (!name.matches("[a-zA-Z0-9]{3,10}")) {
            p.sendMessage(ERROR_PREFIX + "Name must be 3-10 alphanumeric characters.");
            return;
        }

        if (clanManager.createClan(p, name) != null) {
            p.sendMessage("");
            p.sendMessage(LINE);
            p.sendMessage(" " + ChatColor.GOLD + ChatColor.BOLD + "CLAN CREATED");
            p.sendMessage("");
            p.sendMessage(ChatColor.GRAY + "  You are now the leader of " + ChatColor.GOLD + ChatColor.BOLD + name.toUpperCase());
            p.sendMessage(ChatColor.GRAY + "  Use " + ChatColor.YELLOW + "/team invite <player>" + ChatColor.GRAY + " to recruit members.");
            p.sendMessage("");
            p.sendMessage(LINE);
        } else {
            p.sendMessage(ERROR_PREFIX + "Name unavailable.");
        }
    }

    private void handleInvite(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.hasTeamPermission(p.getUniqueId(), TeamPermission.INVITE)) {
            p.sendMessage(ERROR_PREFIX + "No permission to invite.");
            return;
        }
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /team invite <player>"); return; }
        if (clan.getMembers().size() >= clan.getMaxMembers()) { p.sendMessage(ERROR_PREFIX + "Team is full."); return; }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) { p.sendMessage(ERROR_PREFIX + "Player not found."); return; }
        if (clanManager.getClanByPlayer(target) != null) { p.sendMessage(ERROR_PREFIX + "Player is already in a team."); return; }
        if (clanManager.isCheatRejoinLocked(target.getUniqueId(), clan)) {
            p.sendMessage(ERROR_PREFIX + "They cannot rejoin this team this season.");
            return;
        }

        clanManager.invitePlayer(target.getUniqueId(), clan);
        p.sendMessage(SUCCESS_PREFIX + "Invited " + VALUE + target.getName() + TEXT + ".");

        target.sendMessage("");
        target.sendMessage(LINE);
        target.sendMessage(" " + PRIMARY + ChatColor.BOLD + "CLAN INVITE");
        target.sendMessage("");
        target.sendMessage(TEXT + "  You have been invited to join " + ChatColor.GOLD + ChatColor.BOLD + clan.getName());
        target.sendMessage(TEXT + "  Members: " + VALUE + clan.getMembers().size() + TEXT + "/" + VALUE + clan.getMaxMembers());
        target.sendMessage("");

        TextComponent acceptBtn = new TextComponent(ChatColor.GREEN + "" + ChatColor.BOLD + "  [ACCEPT]");
        acceptBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(ChatColor.GRAY + "Click to join " + clan.getName()).create()));
        acceptBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/team join " + clan.getName()));

        target.spigot().sendMessage(acceptBtn);
        target.sendMessage("");
        target.sendMessage(LINE);
    }

    private void handleJoin(Player p, String[] args) {
        if (clanManager.getClanByPlayer(p) != null) {
            p.sendMessage(ERROR_PREFIX + "Leave your team first.");
            return;
        }

        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Specify a team name.");
            return;
        }

        Clan target = clanManager.getClanByName(args[1]);
        if (target == null || !clanManager.hasInvite(p.getUniqueId(), target)) {
            p.sendMessage(ERROR_PREFIX + "No active invite found.");
            return;
        }

        if (target.getMembers().size() >= target.getMaxMembers()) {
            p.sendMessage(ERROR_PREFIX + "Team is full.");
            return;
        }
        if (clanManager.isCheatRejoinLocked(p.getUniqueId(), target)) {
            p.sendMessage(ERROR_PREFIX + "You cannot rejoin this team this season.");
            return;
        }

        clanManager.joinClan(p, target);

        target.broadcast(LINE);
        target.broadcast(" " + ChatColor.GREEN + ChatColor.BOLD + "+ " + ACCENT + p.getName() + ChatColor.GRAY + " has joined the team!");
        target.broadcast(LINE);
        p.sendMessage("");
        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.GREEN + ChatColor.BOLD + "TEAM JOINED");
        p.sendMessage(ChatColor.GRAY + "  Welcome to " + ChatColor.GOLD + ChatColor.BOLD + target.getName().toUpperCase());
        p.sendMessage("");
        p.sendMessage(LINE);
    }

    private void handleInfo(Player p, String targetName, Clan selfClan) {
        Clan clan;
        if (targetName == null) {
            clan = selfClan;
        } else {
            // Try by team name first, then fall back to looking up the team of a player by that name.
            clan = clanManager.getClanByName(targetName);
            if (clan == null) {
                Player target = Bukkit.getPlayerExact(targetName);
                if (target != null) {
                    clan = clanManager.getClanByPlayer(target);
                } else {
                    // Offline player lookup — search by cached member name across all clans.
                    for (Clan c : clanManager.getAllClans()) {
                        for (UUID mid : c.getMembers().keySet()) {
                            String cached = c.getCachedMemberName(mid);
                            if (targetName.equalsIgnoreCase(cached)) {
                                clan = c;
                                break;
                            }
                        }
                        if (clan != null) break;
                    }
                }
            }
        }
        if (clan == null) { p.sendMessage(ERROR_PREFIX + "Team or player not found."); return; }

        int online = clan.getOnlineMembers().size();
        int total = clan.getMembers().size();
        String weeklyRank = resolveClanWeeklyRank(clan);
        String seasonRank = resolveClanRank(clan);
        String kdrStr = String.format("%.2f", clan.getKDR());
        List<String> heldOutposts = listHeldOutpostNames(clan);

        sendInfoHeaderRail(p, clan, online, total, weeklyRank);

        boolean ownTeam = selfClan != null && selfClan.getId().equals(clan.getId());
        ClanManager.MemberPointSummary contribSummary = null;
        if (ownTeam) {
            long weekEpoch = 0L;
            if (plugin.getTeamSprintManager() != null) {
                weekEpoch = plugin.getTeamSprintManager().getCurrentEpochMs();
            }
            contribSummary = clanManager.summarizeMemberPointHistory(clan, weekEpoch, true);
        }

        sendInfoLabeledMembers(p, "Leader: ", Collections.singletonList(clan.getLeader()), clan, contribSummary);
        sendInfoLabeledMembers(p, "Captains: ", membersWithRole(clan, ClanRole.CAPTAIN), clan, contribSummary);
        sendInfoLabeledMembers(p, "Members: ", membersWithRole(clan, ClanRole.MEMBER), clan, contribSummary);

        sendInfoBalanceLine(p, clan);
        sendInfoPointsLine(p, clan, seasonRank, ownTeam);
        sendInfoTokensLine(p, clan, selfClan);
        sendInfoOutpostsLine(p, heldOutposts);
        sendInfoStatsLine(p, clan, kdrStr);

        p.sendMessage(LINE);
    }

    /** Top rail: {@code ---------- Valhalla [5/12] · #1 ----------} with nametag-colored name. */
    private void sendInfoHeaderRail(Player p, Clan clan, int online, int total, String weeklyRank) {
        String nameColor = (clan.getNametagColorCode() != null && !clan.getNametagColorCode().isEmpty())
                ? clan.getNametagColorFormatted()
                : ChatColor.GOLD.toString();

        String metaLegacy = ChatColor.GRAY + " [" + ChatColor.WHITE + online + ChatColor.GRAY + "/"
                + ChatColor.WHITE + total + ChatColor.GRAY + "] "
                + ChatColor.DARK_GRAY + "· " + ChatColor.YELLOW + "#" + weeklyRank;
        String nameLegacy = nameColor + clan.getName();
        int middlePx = ChatUtil.pxWidth(nameLegacy + metaLegacy);
        int targetPx = ChatUtil.pxWidth(LINE.trim());
        int dashPx = ChatUtil.pxWidth(ChatColor.GRAY.toString() + ChatColor.BOLD + ChatColor.STRIKETHROUGH + "-");
        if (dashPx < 1) dashPx = 5;
        int padPx = Math.max(0, targetPx - middlePx - ChatUtil.pxWidth("  "));
        int leftCount = Math.max(2, (padPx / 2) / dashPx);
        int rightCount = Math.max(2, (padPx - (leftCount * dashPx)) / dashPx);

        TextComponent line = new TextComponent("");
        line.addExtra(railDashSegment(leftCount));
        line.addExtra(new TextComponent(" "));

        TextComponent nameComp = new TextComponent(clan.getName());
        ChatColor bukkitColor = ChatColor.getByChar(
                clan.getNametagColorCode() != null && !clan.getNametagColorCode().isEmpty()
                        ? clan.getNametagColorCode().charAt(0) : '6');
        if (bukkitColor == null) bukkitColor = ChatColor.GOLD;
        nameComp.setColor(bukkitColor.asBungee());
        nameComp.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color(buildNameHover(p, clan))).create()));
        if (p.hasPermission("apex.admin") && plugin.getClanAdminGUI() != null) {
            nameComp.setClickEvent(new ClickEvent(
                    ClickEvent.Action.RUN_COMMAND, "/team admin inspect " + clan.getName()));
        } else if (!clan.getAccolades().isEmpty()) {
            nameComp.setClickEvent(new ClickEvent(
                    ClickEvent.Action.RUN_COMMAND, "/team accolades " + clan.getName()));
        }
        line.addExtra(nameComp);

        TextComponent meta = legacyComponent(metaLegacy);
        line.addExtra(meta);
        line.addExtra(new TextComponent(" "));
        line.addExtra(railDashSegment(rightCount));

        p.spigot().sendMessage(line);
    }

    private TextComponent railDashSegment(int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) sb.append('-');
        TextComponent dash = new TextComponent(sb.toString());
        dash.setColor(net.md_5.bungee.api.ChatColor.GRAY);
        dash.setBold(true);
        dash.setStrikethrough(true);
        return dash;
    }

    private TextComponent legacyComponent(String legacy) {
        TextComponent root = new TextComponent("");
        for (BaseComponent part : TextComponent.fromLegacyText(legacy)) {
            root.addExtra(part);
        }
        return root;
    }

    private String buildNameHover(Player viewer, Clan clan) {
        StringBuilder hover = new StringBuilder();
        String tag = clan.getDisplayTag();
        if (tag != null && !tag.isEmpty()) {
            hover.append("&7Tag &8· &f").append(tag);
        } else {
            hover.append("&7Tag &8· &8None");
        }
        hover.append("\n&7Roster cap &8· &f").append(clan.getMaxMembers());
        if (clan.getCreatedAt() > 0L) {
            String founded = new SimpleDateFormat("MMM d, yyyy").format(new Date(clan.getCreatedAt()));
            hover.append("\n&7Founded &8· &f").append(founded);
        }
        if (clan.getNametagColorCode() != null && !clan.getNametagColorCode().isEmpty()) {
            hover.append("\n&7Nametag &8· ").append(clan.getNametagColorFormatted()).append("Unlocked");
        }
        if (!clan.getAccolades().isEmpty()) {
            hover.append("\n&7Accolades &8· &f");
            boolean first = true;
            for (String id : clan.getAccolades()) {
                if (!first) hover.append("&7, &f");
                first = false;
                Accolade a = Accolade.fromId(id);
                hover.append(a != null ? a.getDisplayName() : id);
            }
            if (!(viewer.hasPermission("apex.admin") && plugin.getClanAdminGUI() != null)) {
                hover.append("\n&8Click for /team accolades");
            }
        }
        if (viewer.hasPermission("apex.admin") && plugin.getClanAdminGUI() != null) {
            hover.append("\n&6Staff &8· &eClick to inspect");
        }
        return hover.toString();
    }

    private void sendInfoLabeledMembers(Player p, String label, List<UUID> ids, Clan clan,
                                        ClanManager.MemberPointSummary contribSummary) {
        TextComponent line = new TextComponent(ChatColor.YELLOW + label);
        if (ids == null || ids.isEmpty() || (ids.size() == 1 && ids.get(0) == null)) {
            line.addExtra(new TextComponent(TEXT + "None"));
            p.spigot().sendMessage(line);
            return;
        }

        List<UUID> sorted = new ArrayList<UUID>(ids);
        sorted.sort(new Comparator<UUID>() {
            @Override
            public int compare(UUID a, UUID b) {
                return getInfoMemberName(clan, a).compareToIgnoreCase(getInfoMemberName(clan, b));
            }
        });

        boolean first = true;
        for (UUID id : sorted) {
            if (id == null) continue;
            if (!first) {
                TextComponent sep = new TextComponent(", ");
                sep.setColor(net.md_5.bungee.api.ChatColor.DARK_GRAY);
                line.addExtra(sep);
            }
            first = false;
            line.addExtra(buildInfoMemberComponent(clan, id, contribSummary));
        }
        if (first) {
            line.addExtra(new TextComponent(TEXT + "None"));
        }
        p.spigot().sendMessage(line);
    }

    private TextComponent buildInfoMemberComponent(Clan clan, UUID id,
                                                   ClanManager.MemberPointSummary contribSummary) {
        String name = getInfoMemberName(clan, id);
        Player online = Bukkit.getPlayer(id);
        boolean isOnline = online != null && online.isOnline();

        TextComponent comp = new TextComponent(name);
        comp.setColor(isOnline ? net.md_5.bungee.api.ChatColor.GREEN : net.md_5.bungee.api.ChatColor.GRAY);
        comp.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color(
                        buildMemberHover(id, isOnline, online, contribSummary))).create()));
        return comp;
    }

    private String buildMemberHover(UUID id, boolean isOnline, Player online,
                                    ClanManager.MemberPointSummary contribSummary) {
        StringBuilder hover = new StringBuilder();
        if (isOnline) {
            if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(online)) {
                hover.append("&aOnline &8· &cCombat tagged");
            } else {
                hover.append("&aOnline");
            }
        } else {
            long lastSeen = 0L;
            if (plugin.getPlayerDataManager() != null) {
                PlayerData data = plugin.getPlayerDataManager().getData(id);
                if (data != null) lastSeen = data.getLastSeenAt();
            }
            if (lastSeen <= 0L) {
                long played = Bukkit.getOfflinePlayer(id).getLastPlayed();
                if (played > 0L) lastSeen = played;
            }
            if (lastSeen <= 0L) {
                hover.append("&7Offline");
            } else {
                hover.append("&7Last seen &8· &f").append(formatRelativeAgo(lastSeen));
            }
        }
        if (contribSummary != null) {
            hover.append("\n&bThis week &8· &e")
                    .append(ClanManager.formatClanPoints(contribSummary.getMember(id)));
        }
        return hover.toString();
    }

    private String formatRelativeAgo(long epochMs) {
        long secs = Math.max(0L, (System.currentTimeMillis() - epochMs) / 1000L);
        if (secs < 60L) return secs + "s ago";
        if (secs < 3600L) return (secs / 60L) + "m ago";
        if (secs < 86400L) return (secs / 3600L) + "h ago";
        return (secs / 86400L) + "d ago";
    }

    private void sendInfoBalanceLine(Player p, Clan clan) {
        String face = ChatColor.YELLOW + "Balance: " + ChatColor.GOLD + "$"
                + String.format("%,.0f", clan.getBalance());
        int vaultSlots = Math.max(0, clan.getVaultLevel() * 9);
        String hover = "&7Bank cap &8· &f$" + String.format("%,d", clanManager.getBankCapacity(clan))
                + "\n&7Vault &8· &f" + vaultSlots + " slots";
        sendLegacyInteractive(p, face, hover, null);
    }

    private void sendInfoPointsLine(Player p, Clan clan, String seasonRank, boolean ownTeam) {
        StringBuilder face = new StringBuilder();
        face.append(ChatColor.YELLOW).append("Points: ")
                .append(ChatColor.GOLD).append(clanManager.formatBoardPoints(clan))
                .append(ChatColor.GRAY).append(" (#").append(ChatColor.WHITE).append(seasonRank)
                .append(ChatColor.GRAY).append(")");

        ClanBoosterManager boosters = plugin.getClanBoosterManager();
        if (boosters != null) {
            String booster = boosters.describeActivePointBooster(clan);
            if (booster != null) {
                face.append(ChatColor.DARK_GRAY).append(" · ")
                        .append(ChatColor.AQUA).append(booster);
            }
        }

        StringBuilder hover = new StringBuilder();
        hover.append("&7Weekly &8· &f")
                .append(ClanManager.formatClanPoints(clanManager.getEffectiveWeeklyPoints(clan)))
                .append(" pts");
        int taxPct = clanManager.getActiveStrikePenaltyPercent(clan);
        if (taxPct > 0) {
            hover.append("\n&7Strike tax &8· &c-").append(taxPct)
                    .append("% &7on the board");
        } else {
            hover.append("\n&7Strike tax &8· &aNone");
        }
        ClickEvent click;
        if (ownTeam) {
            hover.append("\n&8Click for /team contributions");
            click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/team contributions");
        } else {
            hover.append("\n&8Click for /team top");
            click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/team top");
        }
        sendLegacyInteractive(p, face.toString(), hover.toString(), click);
    }

    private void sendInfoTokensLine(Player p, Clan clan, Clan selfClan) {
        String face = ChatColor.AQUA + "Tokens: " + ChatColor.WHITE + clan.getTeamTokens();
        ClickEvent click = null;
        if (selfClan != null && selfClan.getId().equals(clan.getId())) {
            click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/team upgrades");
        }
        sendLegacyInteractive(p, face, "&7Spend on /team upgrades", click);
    }

    private void sendInfoOutpostsLine(Player p, List<String> held) {
        StringBuilder face = new StringBuilder();
        face.append(ChatColor.YELLOW).append("Outposts: ");
        if (held == null || held.isEmpty()) {
            face.append(ChatColor.GRAY).append("None");
        } else {
            ChatColor listColor = held.size() >= 3 ? ChatColor.GOLD : ChatColor.WHITE;
            for (int i = 0; i < held.size(); i++) {
                if (i > 0) face.append(ChatColor.DARK_GRAY).append(", ");
                face.append(listColor).append(held.get(i));
            }
        }
        String hover = held != null && held.size() >= 3
                ? "&6Dominance &8· &f" + held.size() + " outposts held"
                : "&73+ outposts is dominance";
        sendLegacyInteractive(p, face.toString(), hover, null);
    }

    private void sendInfoStatsLine(Player p, Clan clan, String kdrStr) {
        String face = ChatColor.GREEN + "Stats: " + ChatColor.WHITE + clan.getKills()
                + ChatColor.GRAY + " Kills / " + ChatColor.RED + clan.getDeaths()
                + ChatColor.GRAY + " Deaths / " + ChatColor.GOLD + kdrStr
                + ChatColor.GRAY + " KDR";
        String ff = clan.isFriendlyFire() ? "&cOn" : "&aOff";
        String strikesColor = clan.getStrikes() >= 2 ? "&c"
                : (clan.getStrikes() == 1 ? "&e" : "&a");
        String hover = "&7KoTH &8· &f" + clan.getKothWins()
                + "\n&7FF &8· " + ff
                + "\n&7Strikes &8· " + strikesColor + clan.getStrikes() + "/" + clanManager.getStrikeMax()
                + (clan.getStrikes() > 0
                ? "\n&8Cheat jail on the roster, or staff for other offences."
                : "\n&8Cheat jail on the roster strikes the tag.");
        sendLegacyInteractive(p, face, hover, null);
    }

    /** Apply hover/click to every legacy fragment so 1.8 clients pick it up. */
    private void sendLegacyInteractive(Player p, String legacy, String hoverAmpersand, ClickEvent click) {
        BaseComponent[] parts = TextComponent.fromLegacyText(legacy);
        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color(hoverAmpersand)).create());
        for (BaseComponent part : parts) {
            part.setHoverEvent(hover);
            if (click != null) part.setClickEvent(click);
        }
        p.spigot().sendMessage(parts);
    }

    private List<String> listHeldOutpostNames(Clan clan) {
        List<String> names = new ArrayList<String>();
        OutpostManager om = plugin.getOutpostManager();
        if (om == null || clan == null) return names;
        for (Outpost op : om.getAllOutposts()) {
            if (op == null || op.isHidden()) continue;
            Clan owner = om.getOutpostOwner(op.getId());
            if (owner != null && owner.getId().equals(clan.getId())) {
                names.add(op.getDisplayName());
            }
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private List<UUID> membersWithRole(Clan clan, ClanRole role) {
        List<UUID> members = new ArrayList<UUID>();
        for (UUID id : clan.getMembers().keySet()) {
            if (clan.getRole(id) == role) {
                members.add(id);
            }
        }
        return members;
    }

    private void handlePromote(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan) || !clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team promote <player>");
            return;
        }

        UUID targetId = getMemberByName(clan, args[1]);
        if (targetId == null || clan.isCaptain(targetId)) {
            p.sendMessage(ERROR_PREFIX + "Not a valid member.");
            return;
        }

        String targetName = clan.getCachedMemberName(targetId);
        if (targetName == null) targetName = Bukkit.getOfflinePlayer(targetId).getName();
        if (targetName == null) targetName = args[1];

        clan.setRank(targetId, "CAPTAIN");
        clanManager.saveClan(clan);

        clan.broadcast(LINE);
        clan.broadcast(" " + ChatColor.GREEN + ChatColor.BOLD + "PROMOTION");
        clan.broadcast(ChatColor.GRAY + "  " + ChatColor.GOLD + targetName + ChatColor.GRAY + " has been promoted to " + ChatColor.YELLOW + "Captain" + ChatColor.GRAY + "!");
        clan.broadcast(LINE);

        Player promoted = Bukkit.getPlayer(targetId);
        if (promoted != null && promoted.isOnline() && !promoted.equals(p)) {
            promoted.sendMessage("");
            promoted.sendMessage(LINE);
            promoted.sendMessage(" " + ChatColor.GREEN + ChatColor.BOLD + "PROMOTED");
            promoted.sendMessage(ChatColor.GRAY + "  You have been promoted to " + ChatColor.YELLOW + "Captain" + ChatColor.GRAY + " in " + ChatColor.GOLD + clan.getName().toUpperCase());
            promoted.sendMessage("");
            promoted.sendMessage(LINE);
        }
    }

    private void handleDemote(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan) || !clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team demote <player>");
            return;
        }

        UUID targetId = getMemberByName(clan, args[1]);
        if (targetId == null || !clan.isCaptain(targetId)) {
            p.sendMessage(ERROR_PREFIX + "Not a captain.");
            return;
        }

        String targetName = clan.getCachedMemberName(targetId);
        if (targetName == null) targetName = Bukkit.getOfflinePlayer(targetId).getName();
        if (targetName == null) targetName = args[1];

        clan.setRank(targetId, "MEMBER");
        clanManager.saveClan(clan);

        clan.broadcast(LINE);
        clan.broadcast(" " + ChatColor.RED + ChatColor.BOLD + "DEMOTION");
        clan.broadcast(ChatColor.GRAY + "  " + ChatColor.GOLD + targetName + ChatColor.GRAY + " has been demoted to " + ChatColor.YELLOW + "Member" + ChatColor.GRAY + ".");
        clan.broadcast(LINE);

        Player demoted = Bukkit.getPlayer(targetId);
        if (demoted != null && demoted.isOnline() && !demoted.equals(p)) {
            demoted.sendMessage("");
            demoted.sendMessage(LINE);
            demoted.sendMessage(" " + ChatColor.RED + ChatColor.BOLD + "DEMOTED");
            demoted.sendMessage(ChatColor.GRAY + "  You have been demoted to " + ChatColor.YELLOW + "Member" + ChatColor.GRAY + " in " + ChatColor.GOLD + clan.getName().toUpperCase());
            demoted.sendMessage("");
            demoted.sendMessage(LINE);
        }
    }

    private void handleLeader(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team leader <player>");
            return;
        }

        UUID targetId = getMemberByName(clan, args[1]);
        if (targetId == null) {
            p.sendMessage(ERROR_PREFIX + "Member not found.");
            return;
        }
        if (targetId.equals(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "You are already the leader.");
            return;
        }

        String targetName = clan.getCachedMemberName(targetId);
        if (targetName == null) targetName = Bukkit.getOfflinePlayer(targetId).getName();
        if (targetName == null) targetName = args[1];

        clanManager.transferLeadership(clan, targetId);

        clan.broadcast(LINE);
        clan.broadcast(" " + ChatColor.GOLD + ChatColor.BOLD + "NEW LEADER");
        clan.broadcast(ChatColor.GRAY + "  " + ChatColor.GOLD + targetName + ChatColor.GRAY + " is now the team leader.");
        clan.broadcast(LINE);

        Player newLeader = Bukkit.getPlayer(targetId);
        if (newLeader != null && newLeader.isOnline()) {
            newLeader.sendMessage("");
            newLeader.sendMessage(LINE);
            newLeader.sendMessage(" " + ChatColor.GOLD + ChatColor.BOLD + "YOU ARE LEADER");
            newLeader.sendMessage(ChatColor.GRAY + "  " + ChatColor.GOLD + p.getName() + ChatColor.GRAY + " transferred leadership of "
                    + ChatColor.GOLD + clan.getName().toUpperCase() + ChatColor.GRAY + " to you.");
            newLeader.sendMessage("");
            newLeader.sendMessage(LINE);
        }
    }

    private void handleChat(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team chat <message>");
            return;
        }

        StringBuilder message = new StringBuilder();
        for (int i = 1; i < args.length; i++) {
            message.append(args[i]).append(" ");
        }
        String body = message.toString().trim();
        if (plugin.getChatFilterManager() != null) {
            String filtered = plugin.getChatFilterManager().processOrDeny(p, body);
            if (filtered == null) return;
            body = filtered;
        }

        String formattedMessage = ChatColor.DARK_AQUA + "[Team] " + ChatColor.AQUA + p.getName() + ChatColor.DARK_GRAY + " » " + ChatColor.WHITE + body;
        for (Player member : clan.getOnlineMembers()) {
            member.sendMessage(formattedMessage);
        }
    }

    private void handleFriendlyFire(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (!clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }

        clan.setFriendlyFire(!clan.isFriendlyFire());
        clanManager.saveClan(clan);

        String status = clan.isFriendlyFire() ? ChatColor.RED + "ENABLED" : ChatColor.GREEN + "DISABLED";
        clan.broadcast(SUCCESS_PREFIX + "Friendly Fire: " + status);
        p.sendMessage(SUCCESS_PREFIX + "Friendly Fire toggled " + status.toLowerCase() + ".");
    }

    private void handleDisband(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (!clan.isLeader(p.getUniqueId())) { p.sendMessage(ERROR_PREFIX + "Leader only."); return; }
        String clanName = clan.getName();
        clan.broadcast(LINE);
        clan.broadcast(" " + ChatColor.RED + ChatColor.BOLD + "TEAM DISBANDED");
        clan.broadcast(ChatColor.GRAY + "  " + clanName + " has been disbanded by " + ChatColor.RED + p.getName());
        clan.broadcast(LINE);
        clanManager.disbandClan(clan);
    }

    private void handleLeave(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Transfer leadership first. /team leader <player>");
            return;
        }

        String clanName = clan.getName();
        clanManager.leaveClan(p, clan);

        for (Player member : clan.getOnlineMembers()) {
            member.sendMessage(LINE);
            member.sendMessage(" " + ChatColor.RED + ChatColor.BOLD + "- " + ACCENT + p.getName() + ChatColor.GRAY + " has left the team.");
            member.sendMessage(LINE);
        }
        p.sendMessage("");
        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.YELLOW + ChatColor.BOLD + "TEAM LEFT");
        p.sendMessage(ChatColor.GRAY + "  You have left " + ChatColor.GOLD + clanName.toUpperCase());
        p.sendMessage("");
        p.sendMessage(LINE);
    }

    private void handleKick(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.hasTeamPermission(p.getUniqueId(), TeamPermission.KICK)) {
            p.sendMessage(ERROR_PREFIX + "No permission to kick.");
            return;
        }
        if (args.length < 2) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team kick <player>");
            return;
        }

        UUID targetId = getMemberByName(clan, args[1]);
        if (targetId == null) {
            p.sendMessage(ERROR_PREFIX + "Member not found.");
            return;
        }

        if (clan.isLeader(targetId)) {
            p.sendMessage(ERROR_PREFIX + "Cannot kick leader.");
            return;
        }
        if (clan.isCaptain(targetId) && !clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Cannot kick captain.");
            return;
        }

        String kickedName = clan.getCachedMemberName(targetId);
        if (kickedName == null) kickedName = args[1];
        clanManager.kickMember(targetId, clan);

        for (Player member : clan.getOnlineMembers()) {
            if (member.equals(p)) continue;
            member.sendMessage(LINE);
            member.sendMessage(" " + ChatColor.RED + ChatColor.BOLD + "- " + ACCENT + kickedName + ChatColor.GRAY + " was kicked from the team.");
            member.sendMessage(LINE);
        }
        p.sendMessage("");
        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.RED + ChatColor.BOLD + "MEMBER KICKED");
        p.sendMessage(ChatColor.GRAY + "  You kicked " + ChatColor.RED + kickedName + ChatColor.GRAY + " from the team.");
        p.sendMessage("");
        p.sendMessage(LINE);

        Player kicked = Bukkit.getPlayer(targetId);
        if (kicked != null && kicked.isOnline()) {
            kicked.sendMessage("");
            kicked.sendMessage(LINE);
            kicked.sendMessage(" " + ChatColor.RED + ChatColor.BOLD + "YOU WERE KICKED");
            kicked.sendMessage(ChatColor.GRAY + "  You have been removed from " + ChatColor.GOLD + clan.getName().toUpperCase());
            kicked.sendMessage("");
            kicked.sendMessage(LINE);
        }
    }

    private void handleAdminList(Player p, String[] args) {
        int page = 1;
        if (args.length >= 3) {
            try {
                page = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                p.sendMessage(ERROR_PREFIX + "Invalid page number.");
                return;
            }
        }
        if (page < 1) page = 1;

        List<Clan> sorted = clanManager.getAllClansSortedByPoints();
        int pageSize = 10;
        int totalPages = Math.max(1, (sorted.size() + pageSize - 1) / pageSize);
        if (page > totalPages) page = totalPages;

        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.RED + ChatColor.BOLD + "CLAN LIST " + ChatColor.GRAY
                + "(page " + page + "/" + totalPages + ")");
        p.sendMessage("");

        int from = (page - 1) * pageSize;
        int to = Math.min(sorted.size(), from + pageSize);
        if (from >= sorted.size()) {
            p.sendMessage(ChatColor.ITALIC + " No teams found.");
        } else {
            for (int i = from; i < to; i++) {
                Clan c = sorted.get(i);
                p.sendMessage(TEXT + " #" + (i + 1) + " " + VALUE + c.getName()
                        + TEXT + " — " + ChatColor.GOLD + clanManager.formatBoardPoints(c) + " CP"
                        + TEXT + " — " + ChatColor.GREEN + "$" + String.format("%.2f", c.getBalance()));
            }
        }
        p.sendMessage("");
        p.sendMessage(TEXT + "Use " + ACCENT + "/team admin inspect <team>" + TEXT + " for details.");
        p.sendMessage(LINE);
    }

    private void handleAdminHistory(Player p, String[] args) {
        if (args.length < 3) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team admin history <team> [page|filter <source>]");
            return;
        }
        Clan c = clanManager.getClanByName(args[2]);
        if (c == null) {
            p.sendMessage(ERROR_PREFIX + "Team not found.");
            return;
        }

        int page = 1;
        String filter = null;
        if (args.length >= 5 && args[3].equalsIgnoreCase("filter")) {
            filter = args[4].toLowerCase();
        } else if (args.length >= 4) {
            try {
                page = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                p.sendMessage(ERROR_PREFIX + "Invalid page number.");
                return;
            }
        }

        int pageSize = 10;
        List<String> entries = clanManager.getPointHistoryPage(c, page, pageSize, filter);
        int totalPages = clanManager.getPointHistoryPageCount(c, pageSize, filter);

        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.GOLD + ChatColor.BOLD + c.getName().toUpperCase() + " POINT HISTORY "
                + ChatColor.GRAY + "(page " + page + "/" + totalPages + ")");
        if (filter != null) {
            p.sendMessage(TEXT + " Filter: " + ACCENT + filter);
        }
        p.sendMessage("");

        if (entries.isEmpty()) {
            p.sendMessage(ChatColor.ITALIC + " No point history found.");
        } else {
            for (String entry : entries) {
                p.sendMessage(" " + ClanManager.formatPointHistoryLine(entry));
            }
        }
        p.sendMessage(LINE);
    }

    private void handleAdminSummary(Player p, Clan c) {
        Map<String, Double> totals = clanManager.summarizePointHistory(c);
        p.sendMessage(LINE);
        p.sendMessage(" " + ChatColor.GOLD + ChatColor.BOLD + c.getName().toUpperCase() + " POINT SUMMARY");
        p.sendMessage("");
        p.sendMessage(TEXT + " Board: " + ChatColor.GOLD + clanManager.formatBoardPoints(c));
        p.sendMessage(TEXT + " Earned: " + ChatColor.GOLD + ClanManager.formatClanPoints(c.getPoints()));
        p.sendMessage("");

        if (totals.isEmpty()) {
            p.sendMessage(ChatColor.ITALIC + " No audited point history yet.");
        } else {
            double net = 0;
            for (Map.Entry<String, Double> e : totals.entrySet()) {
                double val = e.getValue();
                net += val;
                ChatColor color = val >= 0 ? ChatColor.GOLD : ChatColor.RED;
                p.sendMessage(TEXT + " " + ACCENT + e.getKey() + TEXT + ": "
                        + color + ClanManager.formatClanPoints(val) + " CP");
            }
            p.sendMessage("");
            p.sendMessage(TEXT + " Net from history: " + ChatColor.GOLD + ClanManager.formatClanPoints(net) + " CP");
        }
        p.sendMessage(LINE);
    }

    private void handleAdminBank(Player p, String[] args) {
        if (args.length < 3) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team admin bank <team> [add/remove/set <amount>]");
            return;
        }
        Clan c = clanManager.getClanByName(args[2]);
        if (c == null) {
            p.sendMessage(ERROR_PREFIX + "Team not found.");
            return;
        }

        if (args.length == 3) {
            p.sendMessage(LINE);
            p.sendMessage(" " + PRIMARY + ChatColor.BOLD + c.getName().toUpperCase() + " BANK (ADMIN)");
            p.sendMessage("");
            p.sendMessage(TEXT + " Balance: " + ChatColor.GREEN + "$" + String.format("%.2f", c.getBalance()));
            p.sendMessage("");
            p.sendMessage(TEXT + " " + ChatColor.UNDERLINE + "Recent Transactions");

            List<String> logs = new ArrayList<>(c.getBankLogs());
            Collections.reverse(logs);
            if (logs.isEmpty()) {
                p.sendMessage(ChatColor.ITALIC + " No bank transactions found.");
            } else {
                logs.stream().limit(10).forEach(log -> p.sendMessage(" " + log));
            }
            p.sendMessage("");
            p.sendMessage(TEXT + "Edit: " + ACCENT + "/team admin bank " + c.getName() + " <add/remove/set> <amount>");
            p.sendMessage(LINE);
            return;
        }

        if (args.length < 5) {
            p.sendMessage(ERROR_PREFIX + "Usage: /team admin bank <team> <add/remove/set> <amount>");
            return;
        }

        Double amount = parseAmount(args[4]);
        if (amount == null || amount < 0) {
            p.sendMessage(ERROR_PREFIX + "Invalid amount.");
            return;
        }

        String op = args[3].toLowerCase();
        if (!op.equals("add") && !op.equals("remove") && !op.equals("set")) {
            p.sendMessage(ERROR_PREFIX + "Use add, remove, or set.");
            return;
        }

        clanManager.modifyBankBalance(c, op, amount, p.getName());
        LogUtil.logAdminAction(p.getName(), "team bank " + op, c.getName() + " -> $" + String.format("%.2f", c.getBalance()));
        p.sendMessage(SUCCESS_PREFIX + c.getName() + " bank balance is now "
                + ChatColor.GREEN + "$" + String.format("%.2f", c.getBalance()));
    }

    private void handleAdminBundles(Player p, String[] args) {
        gg.theapex.core.managers.TeamBundleManager bundles = plugin.getTeamBundleManager();
        if (bundles == null) {
            p.sendMessage(ERROR_PREFIX + "Team Bundles are unavailable.");
            return;
        }

        if (args.length < 3) {
            if (plugin.getTeamBundlesAdminGUI() != null) {
                plugin.getTeamBundlesAdminGUI().openMain(p);
            } else {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin bundles <give|list|info|resetclaim|reload|editor>");
            }
            return;
        }

        String sub = args[2].toLowerCase(Locale.ROOT);
        if (sub.equals("editor") || sub.equals("edit") || sub.equals("gui")) {
            if (plugin.getTeamBundlesAdminGUI() != null) {
                plugin.getTeamBundlesAdminGUI().openMain(p);
            }
            return;
        }
        if (sub.equals("reload")) {
            bundles.reload();
            p.sendMessage(SUCCESS_PREFIX + "Reloaded team-bundles from config.");
            return;
        }
        if (sub.equals("list")) {
            p.sendMessage(LINE);
            p.sendMessage(" " + PRIMARY + ChatColor.BOLD + "TEAM BUNDLES");
            p.sendMessage("");
            if (bundles.getBundles().isEmpty()) {
                p.sendMessage(ChatColor.ITALIC + " No bundles configured.");
            } else {
                for (gg.theapex.core.managers.TeamBundleManager.BundleDefinition def : bundles.getBundles().values()) {
                    p.sendMessage(ACCENT + " " + def.getId() + TEXT + " — "
                            + ChatColor.translateAlternateColorCodes('&', def.getDisplayName())
                            + TEXT + " (" + def.getRewards().size() + " rewards)");
                }
            }
            p.sendMessage(LINE);
            return;
        }
        if (sub.equals("info")) {
            if (args.length < 4) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin bundles info <bundleId>");
                return;
            }
            gg.theapex.core.managers.TeamBundleManager.BundleDefinition def = bundles.getBundle(args[3]);
            if (def == null) {
                p.sendMessage(ERROR_PREFIX + "Unknown bundle.");
                return;
            }
            p.sendMessage(LINE);
            p.sendMessage(" " + PRIMARY + ChatColor.BOLD + def.getId().toUpperCase(Locale.ROOT));
            p.sendMessage(TEXT + " Display: " + ChatColor.translateAlternateColorCodes('&', def.getDisplayName()));
            p.sendMessage(TEXT + " Min online: " + VALUE + bundles.getMinOnlinePercent() + "%");
            p.sendMessage(TEXT + " Rewards:");
            for (String reward : def.getRewards()) {
                p.sendMessage(ACCENT + "  • " + TEXT + reward);
            }
            p.sendMessage(LINE);
            return;
        }
        if (sub.equals("give")) {
            if (args.length < 5) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin bundles give <team> <bundleId>");
                return;
            }
            Clan c = clanManager.getClanByName(args[3]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Team not found.");
                return;
            }
            if (bundles.getBundle(args[4]) == null) {
                p.sendMessage(ERROR_PREFIX + "Unknown bundle id.");
                return;
            }
            if (bundles.giveToTeam(c, args[4], p)) {
                LogUtil.logAdminAction(p.getName(), "team bundle give", c.getName() + " <- " + args[4].toLowerCase(Locale.ROOT));
            }
            return;
        }
        if (sub.equals("resetclaim") || sub.equals("unclaim")) {
            if (args.length < 5) {
                p.sendMessage(ERROR_PREFIX + "Usage: /team admin bundles resetclaim <team> <bundleId>");
                return;
            }
            Clan c = clanManager.getClanByName(args[3]);
            if (c == null) {
                p.sendMessage(ERROR_PREFIX + "Team not found.");
                return;
            }
            if (bundles.resetClaim(c, args[4])) {
                LogUtil.logAdminAction(p.getName(), "team bundle resetclaim", c.getName() + " / " + args[4].toLowerCase(Locale.ROOT));
                p.sendMessage(SUCCESS_PREFIX + "Reset claim for " + c.getName() + " on " + args[4].toLowerCase(Locale.ROOT) + ".");
            } else {
                p.sendMessage(ERROR_PREFIX + "No claim recorded for that team/bundle.");
            }
            return;
        }

        p.sendMessage(ERROR_PREFIX + "Usage: /team admin bundles [give|list|info|resetclaim|reload|editor]");
    }

    private void handleBank(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;

        int capacity = clanManager.getBankCapacity(clan);
        double room = clanManager.getBankDepositRoom(clan);

        p.sendMessage(LINE);
        p.sendMessage(" " + PRIMARY + ChatColor.BOLD + clan.getName().toUpperCase() + " BANK");
        p.sendMessage("");
        p.sendMessage(TEXT + " Balance: " + ChatColor.GREEN + "$" + String.format("%,.2f", clan.getBalance())
                + TEXT + " / " + VALUE + "$" + String.format("%,d", capacity));
        if (room <= 0) {
            p.sendMessage(TEXT + " Capacity: " + ChatColor.RED + "FULL"
                    + TEXT + " — buy &eBank Storage &7in /team upgrades");
        } else {
            p.sendMessage(TEXT + " Deposit room: " + ChatColor.GREEN + "$" + String.format("%,.2f", room));
        }
        p.sendMessage("");
        p.sendMessage(TEXT + " " + ChatColor.UNDERLINE + "Recent Transactions");

        if (clan.getLogs() == null || clan.getLogs().isEmpty()) {
            p.sendMessage(ChatColor.ITALIC + " No transactions found.");
        } else {
            List<String> logs = new ArrayList<>(clan.getBankLogs());
            Collections.reverse(logs);
            logs.stream().limit(10).forEach(log -> p.sendMessage(" " + log));
        }
        p.sendMessage(LINE);
    }

    private void handleVault(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (!clan.hasTeamPermission(p.getUniqueId(), TeamPermission.VAULT_VIEW)) {
            p.sendMessage(ERROR_PREFIX + "No permission to view the team vault.");
            return;
        }
        p.openInventory(repairVault(clan.getVault()));
    }

    private Inventory repairVault(Inventory vault) {
        if (vault != null && plugin.getPetManager() != null) {
            plugin.getPetManager().repairInventory(vault);
        }
        return vault;
    }

    private void handlePerms(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (!clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }
        new TeamPermissionsGUI(plugin).open(p, clan);
    }

    private void handleContributions(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        ClanContributionsGUI.open(p, clan, ClanContributionsGUI.Mode.WEEKLY);
    }

    private void handleDeposit(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.hasTeamPermission(p.getUniqueId(), TeamPermission.BANK_DEPOSIT)) {
            p.sendMessage(ERROR_PREFIX + "No permission to deposit.");
            return;
        }
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /team deposit <amount>"); return; }

        Double amount = parseAmount(args[1]);
        if (amount == null || amount <= 0) { p.sendMessage(ERROR_PREFIX + "Invalid amount."); return; }

        if (plugin.getEconomyManager().getBalance(p) < amount) {
            p.sendMessage(ERROR_PREFIX + "Insufficient funds.");
            return;
        }

        double room = clanManager.getBankDepositRoom(clan);
        if (room <= 0) {
            p.sendMessage(ERROR_PREFIX + "Team bank is full ($"
                    + String.format("%,d", clanManager.getBankCapacity(clan))
                    + "). Buy Bank Storage in /team upgrades.");
            return;
        }
        if (amount > room) {
            p.sendMessage(ERROR_PREFIX + "Only $" + String.format("%,.2f", room)
                    + " deposit room left (cap $"
                    + String.format("%,d", clanManager.getBankCapacity(clan)) + ").");
            return;
        }

        plugin.getEconomyManager().withdraw(p, amount);
        clan.deposit(amount, p.getName());
        clanManager.saveClan(clan);

        p.sendMessage(SUCCESS_PREFIX + "Deposited " + ChatColor.GREEN + "$" + String.format("%,.2f", amount)
                + TEXT + " (" + VALUE + "$" + String.format("%,.2f", clan.getBalance())
                + TEXT + "/" + VALUE + "$" + String.format("%,d", clanManager.getBankCapacity(clan)) + TEXT + ")");
    }

    private void handleWithdraw(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;
        if (!clan.hasTeamPermission(p.getUniqueId(), TeamPermission.BANK_WITHDRAW)) {
            p.sendMessage(ERROR_PREFIX + "No permission to withdraw.");
            return;
        }
        if (args.length < 2) { p.sendMessage(ERROR_PREFIX + "Usage: /team withdraw <amount>"); return; }

        Double amount = parseAmount(args[1]);
        if (amount == null || amount <= 0) { p.sendMessage(ERROR_PREFIX + "Invalid amount."); return; }

        if (clan.getBalance() < amount) {
            p.sendMessage(ERROR_PREFIX + "Team does not have enough funds.");
            return;
        }

        if (clan.withdraw(amount, p.getName())) {
            plugin.getEconomyManager().deposit(p, amount);
            clanManager.saveClan(clan);
            p.sendMessage(SUCCESS_PREFIX + "Withdrew " + ChatColor.RED + "$" + String.format("%,.2f", amount));
        }
    }

    private Double parseAmount(String str) {
        try {
            double val = Double.parseDouble(str);
            // Critical: Block NaN and Infinity from corrupting Vault/MongoDB
            if (Double.isNaN(val) || Double.isInfinite(val)) return null;

            // Truncate to exactly 2 decimal places to prevent micro-transaction rounding exploits
            return Math.floor(val * 100.0) / 100.0;
        } catch (NumberFormatException e) {
            return null;
        }
    }


    private void sendHelp(Player p) {
        p.sendMessage("");
        p.sendMessage(ChatUtil.channel("TEAM") + ChatUtil.color("&7Help Menu"));
        p.sendMessage("");

        sendHelpLine(p, "create", "/team create <name>", "/team create ", "Start a team.", false);
        sendHelpLine(p, "invite", "/team invite <player>", "/team invite ", "Invite a player.", false);
        sendHelpLine(p, "join", "/team join <team>", "/team join ", "Accept a pending invite.", false);
        sendHelpLine(p, "leave", "/team leave", "/team leave", "Leave your team.", true);
        sendHelpLine(p, "kick", "/team kick <player>", "/team kick ", "Kick a member.", false);
        sendHelpLine(p, "info", "/team info [name]", "/team info ", "View team info.", false);
        sendHelpLine(p, "top", "/team top", "/team top", "Season standings.", true);
        sendHelpLine(p, "wager", "/team wager", "/team wager", "Keep-kit teamfights.", true);
        sendHelpLine(p, "chat", "/team chat <msg>", "/team chat ", "Message your roster.", false);
        sendHelpLine(p, "bank", "/team bank", "/team bank", "View the team bank.", true);
        sendHelpLine(p, "deposit", "/team deposit <amount>", "/team deposit ", "Deposit gold.", false);
        sendHelpLine(p, "withdraw", "/team withdraw <amount>", "/team withdraw ", "Withdraw gold.", false);
        sendHelpLine(p, "vault", "/team vault", "/team vault", "Open the team vault.", true);
        sendHelpLine(p, "upgrades", "/team upgrades", "/team upgrades", "Spend Team Tokens.", true);
        sendHelpLine(p, "tokens", "/team tokens", "/team tokens", "View token balance.", true);
        sendHelpLine(p, "challenges", "/team challenges", "/team challenges", "Weekly goals for Team Tokens.", true);
        sendHelpLine(p, "contributions", "/team contributions", "/team contributions", "Who grinded the most Team Points this week.", true);
        sendHelpLine(p, "accolades", "/team accolades", "/team accolades", "View accolades.", true);
        sendHelpLine(p, "perms", "/team perms", "/team perms", "Edit rank permissions.", true);
        sendHelpLine(p, "promote", "/team promote <player>", "/team promote ", "Promote a member.", false);
        sendHelpLine(p, "demote", "/team demote <player>", "/team demote ", "Demote a captain.", false);
        sendHelpLine(p, "leader", "/team leader <player>", "/team leader ", "Transfer leadership.", false);
        sendHelpLine(p, "ff", "/team ff", "/team ff", "Toggle friendly fire.", true);
        sendHelpLine(p, "disband", "/team disband", "/team disband", "Disband the team.", true);

        if (p.hasPermission("apex.admin")) {
            sendHelpLine(p, "admin", "/team admin", "/team admin", "Open the admin panel.", true);
        }
        p.sendMessage("");
    }

    private void sendHelpLine(Player p, String label, String usage, String fill, String desc, boolean run) {
        TextComponent cmd = new TextComponent("  /team " + label);
        cmd.setColor(ChatColor.YELLOW.asBungee());
        cmd.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ChatUtil.color("&e" + usage))
                        .append("\n")
                        .append(ChatUtil.color("&7" + desc))
                        .create()));
        cmd.setClickEvent(new ClickEvent(
                run ? ClickEvent.Action.RUN_COMMAND : ClickEvent.Action.SUGGEST_COMMAND,
                fill));

        TextComponent line = new TextComponent("");
        line.addExtra(cmd);
        line.addExtra(new TextComponent(ChatColor.DARK_GRAY + " » " + ChatColor.GRAY + desc));
        p.spigot().sendMessage(line);
    }


    private boolean checkClan(Player p, Clan clan) {
        if (clan == null) { p.sendMessage(ERROR_PREFIX + "You are not in a team."); return false; }
        return true;
    }

    /** {@code /team tokens} — balance + earn/spend breakdown; {@code history [page]} for the raw log. */
    private void handleTokens(Player p, Clan clan, String[] args) {
        if (!checkClan(p, clan)) return;

        TeamTokenManager tokens = plugin.getTeamTokenManager();
        if (tokens == null) { p.sendMessage(ERROR_PREFIX + "Team Tokens are unavailable."); return; }

        if (args.length >= 2 && (args[1].equalsIgnoreCase("history") || args[1].equalsIgnoreCase("log"))) {
            int page = 1;
            if (args.length >= 3) {
                try { page = Math.max(1, Integer.parseInt(args[2])); } catch (NumberFormatException ignored) {}
            }
            int pageSize = 10;
            int pageCount = tokens.getTokenHistoryPageCount(clan, pageSize);
            page = Math.min(page, pageCount);
            List<String> lines = tokens.getTokenHistoryPage(clan, page, pageSize);

            p.sendMessage(LINE);
            p.sendMessage("         " + PRIMARY + ChatColor.BOLD + "TEAM TOKEN HISTORY");
            p.sendMessage("");
            if (lines.isEmpty()) {
                p.sendMessage(TEXT + "  No token activity yet.");
            } else {
                for (String line : lines) p.sendMessage("  " + line);
            }
            p.sendMessage("");
            p.sendMessage(TEXT + "  Page " + VALUE + page + TEXT + "/" + VALUE + pageCount
                    + TEXT + "  ·  " + ACCENT + "/team tokens history <page>");
            p.sendMessage(LINE);
            return;
        }

        Map<String, Integer> summary = tokens.summarizeTokenHistory(clan);
        int earned = 0, spent = 0;
        for (int amount : summary.values()) {
            if (amount >= 0) earned += amount; else spent += amount;
        }

        p.sendMessage(LINE);
        p.sendMessage("         " + PRIMARY + ChatColor.BOLD + "TEAM TOKENS");
        p.sendMessage("");
        p.sendMessage(TEXT + "  Balance: " + ChatColor.AQUA + ChatColor.BOLD + clan.getTeamTokens());
        p.sendMessage(TEXT + "  Earned this map: " + ChatColor.GREEN + "+" + earned
                + TEXT + "   Spent: " + ChatColor.RED + spent);
        p.sendMessage("");

        if (summary.isEmpty()) {
            p.sendMessage(TEXT + "  Earn via KoTH, Hardpoint, events, challenges, votes, or 100+ streaks.");
        } else {
            p.sendMessage(TEXT + "  " + ChatColor.BOLD + "BY SOURCE");
            for (Map.Entry<String, Integer> e : summary.entrySet()) {
                int amount = e.getValue();
                p.sendMessage(TEXT + "   | " + VALUE + e.getKey() + TEXT + ": "
                        + (amount >= 0 ? ChatColor.GREEN + "+" : ChatColor.RED.toString()) + amount);
            }
        }
        p.sendMessage("");
        p.sendMessage(TEXT + "  Team Points = Top Team score. Tokens buy upgrades.");
        p.sendMessage(ACCENT + "  /team tokens history" + TEXT + "  ·  " + ACCENT + "/team upgrades"
                + TEXT + "  ·  " + ACCENT + "/team challenges");
        p.sendMessage(LINE);
    }

    /** {@code /team accolades [team]} — list earned accolades for this map. */
    private void handleAccolades(Player p, String targetName, Clan selfClan) {
        Clan clan;
        if (targetName != null) {
            clan = clanManager.getClanByName(targetName);
            if (clan == null) {
                p.sendMessage(ERROR_PREFIX + "Team not found.");
                return;
            }
        } else {
            if (!checkClan(p, selfClan)) return;
            clan = selfClan;
        }

        p.sendMessage(LINE);
        p.sendMessage("         " + PRIMARY + ChatColor.BOLD + "TEAM ACCOLADES");
        p.sendMessage(TEXT + "  " + clan.getName());
        p.sendMessage("");

        if (clan.getAccolades().isEmpty()) {
            p.sendMessage(TEXT + "  No accolades yet this map.");
        } else {
            for (String id : clan.getAccolades()) {
                gg.theapex.core.clans.Accolade accolade = gg.theapex.core.clans.Accolade.fromId(id);
                if (accolade != null) {
                    p.sendMessage(ACCENT + "  ✦ " + VALUE + accolade.getDisplayName()
                            + TEXT + " — " + ChatColor.GRAY + accolade.getDescription());
                } else {
                    p.sendMessage(ACCENT + "  ✦ " + VALUE + id);
                }
            }
        }
        p.sendMessage(LINE);
    }

    private String getInfoMemberName(Clan clan, UUID id) {
        String cached = clan.getCachedMemberName(id);
        return cached != null && !cached.isEmpty() ? cached : "Unknown";
    }

    private String resolveClanRank(Clan clan) {
        List<Clan> sorted = clanManager.getAllClansSortedByPoints();
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getId().equals(clan.getId())) {
                return String.valueOf(i + 1);
            }
        }
        return "?";
    }

    private String resolveClanWeeklyRank(Clan clan) {
        List<Clan> sorted = clanManager.getAllClansSortedByWeeklyPoints();
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getId().equals(clan.getId())) {
                return String.valueOf(i + 1);
            }
        }
        return "?";
    }

    private UUID getMemberByName(Clan clan, String name) {
        for (UUID id : clan.getMembers().keySet()) {
            Player online = Bukkit.getPlayer(id);
            if (online != null && online.getName().equalsIgnoreCase(name)) return id;

            // Safely fetch from cache instead of blocking the main thread with Bukkit.getOfflinePlayer()
            String cachedName = clan.getCachedMemberName(id);
            if (cachedName != null && cachedName.equalsIgnoreCase(name)) return id;
        }
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(Arrays.asList(
                    "create", "disband", "invite", "join", "leave", "kick",
                    "bank", "deposit", "d", "withdraw", "w", "info", "who",
                    "vault", "v", "perms", "permissions", "vaultperms",
                    "upgrade", "upgrades", "tokens", "token",
                    "challenges", "challenge", "contributions", "contribution", "contrib",
                    "accolades", "accolade",
                    "ff", "friendlyfire", "promote", "demote", "leader", "transfer",
                    "chat", "c", "top", "list", "show", "wager", "ranked", "admin"));
            return filter(args[0], subs);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("invite") || sub.equals("kick") || sub.equals("promote") || sub.equals("demote")
                    || sub.equals("leader") || sub.equals("transfer")) {
                return matchPlayers(args[1]);
            }
            if (sub.equals("info") || sub.equals("who") || sub.equals("show")) {
                List<String> out = new ArrayList<String>();
                String p = args[1].toLowerCase();
                for (Clan c : clanManager.getAllClans()) {
                    if (c.getName().toLowerCase().startsWith(p)) out.add(c.getName());
                }
                for (Player pl : Bukkit.getOnlinePlayers()) {
                    if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
                }
                return out;
            }
            if (sub.equals("wager") || sub.equals("ranked")) {
                List<String> w = new ArrayList<String>(Arrays.asList(
                        "queue", "leave", "ready", "challenge", "accept", "deny", "top", "status"));
                if (sender.hasPermission("apex.admin")) {
                    w.add("setspawn");
                    w.add("setarena");
                    w.add("setnpc");
                    w.add("arenainfo");
                    w.add("cancel");
                    w.add("reverse");
                }
                return filter(args[1], w);
            }
            if (sub.equals("admin") && sender.hasPermission("apex.admin")) {
                return filter(args[1], Arrays.asList("inspect", "list", "history", "summary",
                        "strike", "removestrike", "clearstrikes", "strikeinfo", "unlock",
                        "forcejoin", "forcekick", "disband", "points", "tokens"));
            }
        }
        if (args.length == 3 && (args[0].equalsIgnoreCase("wager") || args[0].equalsIgnoreCase("ranked"))) {
            String wsub = args[1].toLowerCase();
            if (wsub.equals("challenge")) {
                List<String> out = new ArrayList<String>();
                String p = args[2].toLowerCase();
                for (Clan c : clanManager.getAllClans()) {
                    if (c.getName().toLowerCase().startsWith(p)) out.add(c.getName());
                    if (c.getTag() != null && !c.getTag().isEmpty() && c.getTag().toLowerCase().startsWith(p)) {
                        out.add(c.getTag());
                    }
                }
                return out;
            }
            if (wsub.equals("setspawn") && sender.hasPermission("apex.admin")) {
                return filter(args[2], Arrays.asList("a", "b", "spec"));
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("admin") && sender.hasPermission("apex.admin")) {
            String action = args[1].toLowerCase();
            if (action.equals("inspect") || action.equals("summary") || action.equals("history")) {
                List<String> out = new ArrayList<String>();
                String p = args[2].toLowerCase();
                for (Clan c : clanManager.getAllClans()) {
                    if (c.getName().toLowerCase().startsWith(p)) out.add(c.getName());
                }
                return out;
            }
            if (action.equals("unlock") || action.equals("forcekick") || action.equals("forcejoin")) {
                return matchPlayers(args[2]);
            }
        }
        return Collections.emptyList();
    }

    private List<String> filter(String prefix, List<String> options) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (String o : options) {
            if (o.toLowerCase().startsWith(p)) out.add(o);
        }
        return out;
    }

    private List<String> matchPlayers(String prefix) {
        List<String> out = new ArrayList<String>();
        String p = prefix == null ? "" : prefix.toLowerCase();
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
        }
        return out;
    }

}