package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.ClanRole;
import gg.theapex.core.clans.TeamPermission;
import gg.theapex.core.data.Clan;
import gg.theapex.core.gui.ClanAdminGUI;
import gg.theapex.core.gui.ClanPointHistoryGUI;
import gg.theapex.core.gui.ClanTopGUI;
import gg.theapex.core.gui.ClanUpgradeGUI;
import gg.theapex.core.gui.TeamPermissionsGUI;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.TeamTokenManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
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
            case "accolades":
            case "accolade":
                handleAccolades(p, args.length > 1 ? args[1] : null, clan);
                break;
            case "ff":
            case "friendlyfire": handleFriendlyFire(p, clan); break;
            case "promote": handlePromote(p, clan, args); break;
            case "demote": handleDemote(p, clan, args); break;
            case "chat":
            case "c": handleChat(p, clan, args); break;
            case "top":
            case "list":
                ClanTopGUI.open(p);
                break;
            case "admin":
                handleAdmin(p, args);
                break;

            default: sendHelp(p); break;
        }
        return true;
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
            p.sendMessage(SUCCESS_PREFIX + c.getName() + " points updated to " + c.getPoints());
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
            p.openInventory(c.getVault());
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

            ClanManager.StrikeIssueResult result = clanManager.issueStrike(p, c, reason);

            p.sendMessage(SUCCESS_PREFIX + "Issued strike to " + c.getName()
                    + ". They now have " + result.getCurrentStrikes() + " strikes.");

            if (result.isDisbanded()) {
                return;
            }

            if (result.getPenalty() > 0) {
                p.sendMessage(SUCCESS_PREFIX + "Strike " + result.getCurrentStrikes() + " Penalty: Deducted "
                        + String.format("%.0f", result.getPenalty()) + " points ("
                        + result.getPenaltyPercent() + "%).");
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

            p.sendMessage(SUCCESS_PREFIX + "Removed one strike from " + c.getName() + ". They now have " + c.getStrikes() + " strikes.");
            LogUtil.logAdminAction(p.getName(), "clan removestrike", c.getName());
            for (Player member : c.getOnlineMembers()) {
                member.sendMessage(ChatColor.GREEN + "+ A strike has been removed from your team by " + p.getName() + ".");
                member.sendMessage(ChatColor.GRAY + "Current Strikes: " + ChatColor.YELLOW + c.getStrikes() + "/3");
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

            p.sendMessage(SUCCESS_PREFIX + "Cleared all " + oldStrikes + " strikes from " + c.getName() + ".");
            LogUtil.logAdminAction(p.getName(), "clan clearstrikes", c.getName());
            for (Player member : c.getOnlineMembers()) {
                member.sendMessage(ChatColor.GREEN + "+ All strikes have been cleared from your team by " + p.getName() + ".");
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
            p.sendMessage(TEXT + "  Current Strikes: " + (c.getStrikes() >= 2 ? ChatColor.RED : ChatColor.YELLOW) + c.getStrikes() + "/3");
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

        String kdrStr = String.format("%.2f", clan.getKDR());

        String strikesColor = clan.getStrikes() >= 2 ? ChatColor.RED.toString()
                : (clan.getStrikes() == 1 ? ChatColor.YELLOW.toString() : ChatColor.GREEN.toString());
        int vaultSlots = clan.getVaultLevel() * 9;
        String ffStatus = clan.isFriendlyFire() ? ChatColor.RED + "Enabled" : ChatColor.GREEN + "Disabled";

        p.sendMessage(LINE);
        if (p.hasPermission("apex.admin") && plugin.getClanAdminGUI() != null) {
            TextComponent nameLine = new TextComponent(ChatColor.GREEN + clan.getName()
                    + TEXT + " [" + VALUE + clan.getMembers().size() + TEXT + "/"
                    + VALUE + clan.getMaxMembers() + TEXT + "] ");
            TextComponent inspectBtn = new TextComponent(
                    net.md_5.bungee.api.ChatColor.GOLD + "" + net.md_5.bungee.api.ChatColor.BOLD + "[Inspect]");
            inspectBtn.setClickEvent(new ClickEvent(
                    ClickEvent.Action.RUN_COMMAND, "/team admin inspect " + clan.getName()));
            inspectBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(net.md_5.bungee.api.ChatColor.GRAY + "Click to inspect " + clan.getName())
                            .create()));
            nameLine.addExtra(inspectBtn);
            p.spigot().sendMessage(nameLine);
        } else {
            p.sendMessage(ChatColor.GREEN + clan.getName()
                    + TEXT + " [" + VALUE + clan.getMembers().size() + TEXT + "/"
                    + VALUE + clan.getMaxMembers() + TEXT + "]");
        }
        p.sendMessage(ChatColor.YELLOW + "Leader: " + formatInfoMember(clan, clan.getLeader()));
        p.sendMessage(ChatColor.YELLOW + "Captains: " + formatInfoMembers(clan, ClanRole.CAPTAIN));
        p.sendMessage(ChatColor.YELLOW + "Members: " + formatInfoMembers(clan, ClanRole.MEMBER));
        p.sendMessage(ChatColor.YELLOW + "Balance: " + ChatColor.GOLD + "$" + String.format("%,.0f", clan.getBalance())
                + TEXT + "/" + ChatColor.GOLD + "$" + String.format("%,d", clanManager.getBankCapacity(clan)));
        p.sendMessage(ChatColor.YELLOW + "Points: " + ChatColor.GOLD + String.format("%.0f", clan.getPoints())
                + TEXT + " (#" + resolveClanRank(clan) + ")");
        p.sendMessage(ChatColor.YELLOW + "KOTH Captures: " + ChatColor.GOLD + clan.getKothWins());
        p.sendMessage(ChatColor.AQUA + "Team Tokens: " + VALUE + clan.getTeamTokens());
        p.sendMessage(ChatColor.YELLOW + "Vault: " + ACCENT + "Lv " + clan.getVaultLevel()
                + TEXT + " (" + VALUE + vaultSlots + TEXT + " slots)");
        if (clan.getNametagColorCode() != null) {
            p.sendMessage(ChatColor.LIGHT_PURPLE + "Nametag: " + clan.getNametagColorFormatted()
                    + "■ " + ChatColor.GREEN + "Unlocked");
        }
        if (!clan.getAccolades().isEmpty()) {
            p.sendMessage(ChatColor.LIGHT_PURPLE + "Accolades: " + VALUE + clan.getAccolades().size()
                    + ChatColor.DARK_GRAY + " (/team accolades)");
        }
        p.sendMessage(ChatColor.YELLOW + "State: " + VALUE + "Inviting Only"
                + TEXT + " / FF: " + ffStatus
                + TEXT + " / Strikes: " + strikesColor + clan.getStrikes() + "/3");
        p.sendMessage(ChatColor.GREEN + "Stats: " + VALUE + clan.getKills() + TEXT + " Kills / "
                + ChatColor.RED + clan.getDeaths() + TEXT + " Deaths / "
                + ChatColor.GOLD + kdrStr + TEXT + " KDR");
        p.sendMessage(LINE);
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

        String formattedMessage = ChatColor.DARK_AQUA + "[Team] " + ChatColor.AQUA + p.getName() + ChatColor.DARK_GRAY + " » " + ChatColor.WHITE + message.toString().trim();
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
            p.sendMessage(ERROR_PREFIX + "Disband the team instead.");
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
                        + TEXT + " — " + ChatColor.GOLD + ClanManager.formatClanPoints(c.getPoints()) + " CP"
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
        p.sendMessage(TEXT + " Current points: " + ChatColor.GOLD + ClanManager.formatClanPoints(c.getPoints()));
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
        p.openInventory(clan.getVault());
    }

    private void handlePerms(Player p, Clan clan) {
        if (!checkClan(p, clan)) return;
        if (!clan.isLeader(p.getUniqueId())) {
            p.sendMessage(ERROR_PREFIX + "Leader only.");
            return;
        }
        new TeamPermissionsGUI(plugin).open(p, clan);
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
        sendHelpLine(p, "chat", "/team chat <msg>", "/team chat ", "Message your roster.", false);
        sendHelpLine(p, "bank", "/team bank", "/team bank", "View the team bank.", true);
        sendHelpLine(p, "deposit", "/team deposit <amount>", "/team deposit ", "Deposit gold.", false);
        sendHelpLine(p, "withdraw", "/team withdraw <amount>", "/team withdraw ", "Withdraw gold.", false);
        sendHelpLine(p, "vault", "/team vault", "/team vault", "Open the team vault.", true);
        sendHelpLine(p, "upgrades", "/team upgrades", "/team upgrades", "Spend Team Tokens.", true);
        sendHelpLine(p, "tokens", "/team tokens", "/team tokens", "View token balance.", true);
        sendHelpLine(p, "challenges", "/team challenges", "/team challenges", "Weekly goals for tokens and Team Points.", true);
        sendHelpLine(p, "accolades", "/team accolades", "/team accolades", "View accolades.", true);
        sendHelpLine(p, "perms", "/team perms", "/team perms", "Edit rank permissions.", true);
        sendHelpLine(p, "promote", "/team promote <player>", "/team promote ", "Promote a member.", false);
        sendHelpLine(p, "demote", "/team demote <player>", "/team demote ", "Demote a captain.", false);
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

    private String formatInfoMembers(Clan clan, ClanRole role) {
        List<UUID> members = new ArrayList<>();
        for (UUID id : clan.getMembers().keySet()) {
            if (clan.getRole(id) == role) {
                members.add(id);
            }
        }

        members.sort((first, second) ->
                getInfoMemberName(clan, first).compareToIgnoreCase(getInfoMemberName(clan, second)));

        if (members.isEmpty()) {
            return TEXT + "None";
        }

        StringBuilder formatted = new StringBuilder();
        for (UUID id : members) {
            if (formatted.length() > 0) {
                formatted.append(ChatColor.DARK_GRAY).append(", ");
            }
            formatted.append(formatInfoMember(clan, id));
        }
        return formatted.toString();
    }

    private String formatInfoMember(Clan clan, UUID id) {
        if (id == null) {
            return TEXT + "Unknown";
        }

        Player online = Bukkit.getPlayer(id);
        String name = getInfoMemberName(clan, id);
        return (online != null && online.isOnline() ? ChatColor.GREEN : ChatColor.GRAY) + name;
    }

    private String getInfoMemberName(Clan clan, UUID id) {
        String cached = clan.getCachedMemberName(id);
        return cached != null && !cached.isEmpty() ? cached : "Unknown";
    }

    private String resolveLeaderName(Clan clan) {
        UUID leaderId = clan.getLeader();
        if (leaderId == null) return "Unknown";
        String cached = clan.getCachedMemberName(leaderId);
        if (cached != null && !cached.isEmpty()) return cached;
        String offline = Bukkit.getOfflinePlayer(leaderId).getName();
        return offline != null && !offline.isEmpty() ? offline : "Unknown";
    }

    private String resolveClanRank(Clan clan) {
        List<Clan> sorted = new ArrayList<>(clanManager.getAllClans());
        sorted.sort((a, b) -> Double.compare(b.getPoints(), a.getPoints()));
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
                    "challenges", "challenge", "accolades", "accolade",
                    "ff", "friendlyfire", "promote", "demote",
                    "chat", "c", "top", "list", "show", "admin"));
            return filter(args[0], subs);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("invite") || sub.equals("kick") || sub.equals("promote") || sub.equals("demote")) {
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
            if (sub.equals("admin") && sender.hasPermission("apex.admin")) {
                return filter(args[1], Arrays.asList("inspect", "list", "history", "summary"));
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