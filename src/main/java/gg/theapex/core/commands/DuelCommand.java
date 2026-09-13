package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.duels.DuelArena;
import gg.theapex.core.duels.DuelState;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.MapUtils;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DuelCommand implements CommandExecutor, TabCompleter {
    private final ApexCore plugin;

    public DuelCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use duel commands.");
            return true;
        }

        DuelManager dm = plugin.getDuelManager();
        Player player = (Player) sender;

        // Direct aliases: /spec <player>, /spectate <player>, /spactate <player>.
        if (command.getName().equalsIgnoreCase("spectate")) {
            String[] routed = new String[args.length + 1];
            routed[0] = "spectate";
            System.arraycopy(args, 0, routed, 1, args.length);
            args = routed;
        }

        if (args.length == 0) { sendHelpMenu(player); return true; }

        String sub = args[0].toLowerCase();

        // ── ADMIN ──────────────────────────────────────────────────────────
        if (player.hasPermission("apex.admin")) {
            switch (sub) {

                case "createarena": {
                    if (args.length < 2) { player.sendMessage(cc("&cUsage: /duel createarena <name>")); return true; }
                    String name = args[1].toLowerCase();
                    if (plugin.getConfig().contains("duels.arenas." + name)) {
                        player.sendMessage(cc("&cArena '&e" + name + "&c' already exists!"));
                        return true;
                    }
                    plugin.getConfig().set("duels.arenas." + name + ".pos1", null);
                    plugin.getConfig().set("duels.arenas." + name + ".pos2", null);
                    plugin.saveConfig();
                    player.sendMessage(cc("&aCreated arena &e" + name + "&a. Now set spawns:"));
                    player.sendMessage(cc("  &7/duel setspawn &e" + name + " &71&8  and  &7/duel setspawn &e" + name + " &72"));
                    return true;
                }

                case "setspawn": {
                    if (args.length < 3) { player.sendMessage(cc("&cUsage: /duel setspawn <arena> <1|2>")); return true; }
                    String name = args[1].toLowerCase();
                    String pos  = args[2];
                    if (!pos.equals("1") && !pos.equals("2")) { player.sendMessage(cc("&cSpawn must be 1 or 2.")); return true; }
                    if (!plugin.getConfig().contains("duels.arenas." + name)) {
                        player.sendMessage(cc("&cArena '&e" + name + "&c' not found! Create it first."));
                        return true;
                    }
                    plugin.getConfig().set("duels.arenas." + name + ".pos" + pos, serializeLoc(player.getLocation()));
                    plugin.saveConfig();
                    dm.loadArenas();
                    player.sendMessage(cc("&a✔ Set spawn &e" + pos + " &afor arena &e" + name
                            + " &aat &7" + formatLoc(player.getLocation())));
                    return true;
                }

                case "deletearena": {
                    if (args.length < 2) { player.sendMessage(cc("&cUsage: /duel deletearena <name>")); return true; }
                    String name = args[1].toLowerCase();
                    if (!plugin.getConfig().contains("duels.arenas." + name)) {
                        player.sendMessage(cc("&cArena '&e" + name + "&c' not found."));
                        return true;
                    }
                    plugin.getConfig().set("duels.arenas." + name, null);
                    plugin.saveConfig();
                    dm.loadArenas();
                    player.sendMessage(cc("&a✔ Deleted arena &e" + name));
                    return true;
                }

                case "renamearena": {
                    if (args.length < 3) { player.sendMessage(cc("&cUsage: /duel renamearena <old> <new>")); return true; }
                    String oldName = args[1].toLowerCase(), newName = args[2].toLowerCase();
                    if (!plugin.getConfig().contains("duels.arenas." + oldName)) {
                        player.sendMessage(cc("&cArena '&e" + oldName + "&c' not found."));
                        return true;
                    }
                    String pos1 = plugin.getConfig().getString("duels.arenas." + oldName + ".pos1");
                    String pos2 = plugin.getConfig().getString("duels.arenas." + oldName + ".pos2");
                    plugin.getConfig().set("duels.arenas." + oldName, null);
                    plugin.getConfig().set("duels.arenas." + newName + ".pos1", pos1);
                    plugin.getConfig().set("duels.arenas." + newName + ".pos2", pos2);
                    plugin.saveConfig();
                    dm.loadArenas();
                    player.sendMessage(cc("&a✔ Renamed &e" + oldName + " &ato &e" + newName));
                    return true;
                }

                case "arenas": {
                    List<DuelArena.Available> arenas = dm.getAvailableArenas();
                    List<DuelArena> active = dm.getActiveArenas();
                    player.sendMessage(cc(""));
                    player.sendMessage(cc("&6&lDUEL ARENAS &8— &7" + (arenas.size() + active.size()) + " total"));
                    player.sendMessage(cc("  &aAvailable &8(" + arenas.size() + ")&7:"));
                    if (arenas.isEmpty()) player.sendMessage(cc("    &8None"));
                    for (DuelArena.Available a : arenas) {
                        Location p1 = a.getBaseLocations().getLeft();
                        Location p2 = a.getBaseLocations().getRight();
                        boolean ready = p1 != null && p2 != null;
                        player.sendMessage(cc("    &e" + a.getArenaName()
                                + (ready ? " &a✔" : " &c✖ (spawns not set)")
                                + " &8| &7Spawn1: " + (p1 != null ? formatLoc(p1) : "&cunset")
                                + " &8| &7Spawn2: " + (p2 != null ? formatLoc(p2) : "&cunset")));
                    }
                    player.sendMessage(cc("  &cIn Use &8(" + active.size() + ")&7:"));
                    if (active.isEmpty()) player.sendMessage(cc("    &8None"));
                    for (DuelArena a : active) {
                        String p1name = a.getFirstBase().getPlayers().isEmpty()  ? "?" : a.getFirstBase().getPlayers().get(0).getName();
                        String p2name = a.getSecondBase().getPlayers().isEmpty() ? "?" : a.getSecondBase().getPlayers().get(0).getName();
                        player.sendMessage(cc("    &c" + a.getArenaName()
                                + " &8| &f" + p1name + " &7vs &f" + p2name
                                + " &8| &7State: &e" + a.getState().name()
                                + " &8| &7Kit: &e" + plugin.getDuelKitManager().getDisplayName(a.getFirstBase().getKitId())));
                    }
                    player.sendMessage(cc(""));
                    return true;
                }

                case "forcestop": {
                    if (args.length < 2) { player.sendMessage(cc("&cUsage: /duel forcestop <player>")); return true; }
                    Player target = Bukkit.getPlayer(args[1]);
                    if (target == null) { player.sendMessage(cc("&cPlayer not found.")); return true; }
                    DuelArena arena = dm.getPlayerArena(target);
                    if (arena == null) { player.sendMessage(cc("&c" + target.getName() + " is not in a duel.")); return true; }
                    arena.stop();
                    player.sendMessage(cc("&a✔ Force-stopped duel for &e" + target.getName()));
                    return true;
                }

                case "teleport":
                case "tp": {
                    if (args.length < 2) { player.sendMessage(cc("&cUsage: /duel tp <player>")); return true; }
                    Player target = Bukkit.getPlayer(args[1]);
                    if (target == null) { player.sendMessage(cc("&cPlayer not found.")); return true; }
                    DuelArena arena = dm.getPlayerArena(target);
                    if (arena == null) { player.sendMessage(cc("&c" + target.getName() + " is not in a duel.")); return true; }
                    player.teleport(target.getLocation());
                    player.sendMessage(cc("&a✔ Teleported to &e" + target.getName() + "&a's duel."));
                    return true;
                }

                case "reload": {
                    dm.loadArenas();
                    player.sendMessage(cc("&a✔ Duel arenas reloaded. &7(" + dm.getAvailableArenas().size() + " loaded)"));
                    return true;
                }

                case "kiteditor":
                case "editor": {
                    plugin.getTournamentKitEditorGUIHandler().openList(player);
                    return true;
                }
            }
        }

        // ── PLAYER ─────────────────────────────────────────────────────────

        if (dm.isInDuel(player)) {
            player.sendMessage(cc("&cYou are already in a duel!"));
            return true;
        }

        switch (sub) {

            case "accept": {
                if (dm.getAvailableArenas().isEmpty()) {
                    player.sendMessage(cc("&cNo arenas available, try again later."));
                } else if (dm.acceptRequest(player)) {
                    player.sendMessage(cc("&a✔ Duel accepted! Preparing arena..."));
                } else if (!dm.isHaveRequest(player)) {
                    player.sendMessage(cc("&cNo pending duel requests!"));
                }
                // else: combat / wager / start failure — DuelManager already messaged those involved
                return true;
            }

            case "deny": {
                Player duelSender = MapUtils.getKeyByValue(dm.getDuelRequests(), player);
                if (dm.denyRequest(player)) {
                    if (duelSender != null && duelSender.isOnline())
                        duelSender.sendMessage(cc("&c✖ Your duel request was denied by &e" + player.getName()));
                    player.sendMessage(cc("&a✔ Duel request denied."));
                } else {
                    player.sendMessage(cc("&cNo pending duel requests!"));
                }
                return true;
            }

            case "spectate": {
                if (args.length >= 2) {
                    if (dm.isSpectating(player)) {
                        player.sendMessage(cc("&cYou are already spectating a duel! &7(/spec to leave)"));
                        return true;
                    }
                    if (dm.isDuelBusy(player)) {
                        player.sendMessage(cc("&cYou cannot spectate while in a duel!"));
                        return true;
                    }
                    Player target = Bukkit.getPlayer(args[1]);
                    if (target == null || !target.isOnline()) { player.sendMessage(cc("&cPlayer not found.")); return true; }
                    if (target.equals(player)) { player.sendMessage(cc("&cYou can't spectate yourself!")); return true; }
                    // Series fighters spec through the Series pad, not the duel arenas.
                    if (plugin.getSeriesManager() != null && plugin.getSeriesManager().isInSeries(target)) {
                        plugin.getSeriesManager().spec(player);
                        return true;
                    }
                    DuelArena arena = dm.getPlayerArena(target);
                    if (arena == null) { player.sendMessage(cc("&c" + target.getName() + " is not in a duel!")); return true; }
                    if (arena.getState() != DuelState.FIGHTING) {
                        player.sendMessage(cc("&cThat duel is not active right now."));
                        return true;
                    }
                    if (!arena.spectate(player)) {
                        player.sendMessage(cc("&cCould not start spectating. Try again in a moment."));
                        return true;
                    }
                    player.sendMessage(cc("  &aSpectating &e" + target.getName() + "&a...  &8[&c/spec&8 to leave]"));
                } else {
                    if (dm.isSpectating(player)) {
                        for (DuelArena arena : dm.getActiveArenas()) {
                            if (arena.isSpectator(player)) {
                                dm.releasePlayerFromDuel(player, arena, null);
                                break;
                            }
                        }
                        player.sendMessage(cc("&a✔ Left spectator mode."));
                    } else if (plugin.getSeriesManager() != null
                            && plugin.getSeriesManager().isOutsideSpec(player.getUniqueId())) {
                        plugin.getSeriesManager().unspec(player);
                    } else {
                        player.sendMessage(cc("&cUsage: /spec <player>"));
                    }
                }
                return true;
            }

            case "view": {
                if (args.length < 2) {
                    player.sendMessage(cc("&cUsage: /duel view <player>"));
                    return true;
                }
                plugin.getDuelManager().openResultSnapshot(player, args[1]);
                return true;
            }

            case "inv":
            case "invite": {
                if (args.length < 2) { sendHelpMenu(player); return true; }

                if (dm.isSentRequest(player)) {
                    player.sendMessage(cc("&cYou already sent a request! &7(/duel deny to cancel)"));
                    return true;
                }
                if (dm.isHaveRequest(player)) {
                    player.sendMessage(cc("&cYou have a pending request! &7(/duel deny to cancel)"));
                    return true;
                }

                Player target = Bukkit.getPlayer(args[1]);
                if (target == null || !target.isOnline()) {
                    player.sendMessage(cc("&cPlayer not found: " + args[1]));
                    return true;
                }
                if (target.equals(player)) {
                    player.sendMessage(cc("&cYou can't duel yourself!"));
                    return true;
                }
                if (dm.isInDuel(target)) {
                    player.sendMessage(cc("&c" + target.getName() + " is already in a duel!"));
                    return true;
                }

                // Optional wager: /duel invite <player> [amount]
                double wager = 0;
                if (args.length >= 3) {
                    try {
                        wager = Double.parseDouble(args[2]);
                        if (wager < 0) wager = 0;
                        if (wager > 0) {
                            double balance = plugin.getEconomyManager().getBalance(player);
                            if (balance < wager) {
                                player.sendMessage(cc("&cInsufficient balance for wager of $" + String.format("%.0f", wager)));
                                return true;
                            }
                        }
                    } catch (NumberFormatException ignored) {
                        player.sendMessage(cc("&cInvalid wager amount."));
                        return true;
                    }
                }

                // Store wager before opening kit GUI
                if (wager > 0) dm.setPendingWager(player, wager);

                // Open kit selector GUI
                plugin.getDuelKitSelectorGUI().open(player, target);
                return true;
            }

            case "rematch": {
                if (dm.isDuelBusy(player)) {
                    player.sendMessage(cc("&cWait for your current duel to finish clearing before rematching."));
                    return true;
                }
                // Send or accept a rematch request
                if (!dm.handleRematch(player)) {
                    player.sendMessage(cc("&cNo rematch available. Challenge with &e/duel invite <player>&c."));
                }
                return true;
            }


            case "kits": {
                player.sendMessage(cc(""));
                player.sendMessage(cc("  &6&lAVAILABLE KITS"));
                for (String kitId : plugin.getDuelKitManager().getSelectableKitIds()) {
                    player.sendMessage(cc("  &e" + plugin.getDuelKitManager().getDisplayName(kitId)
                            + " &8(&7" + kitId + "&8)"
                            + " &8| &7Use: &e/duel invite <player>"));
                }
                player.sendMessage(cc(""));
                return true;
            }

            default:
                sendHelpMenu(player);
        }

        return true;
    }

    private void sendHelpMenu(Player player) {
        player.sendMessage(cc(""));
        player.sendMessage(cc("  &6&lDUELS &8» &7Commands"));
        player.sendMessage(cc(""));
        sendHelp(player, "/duel invite <player> [wager]", "Challenge a player (opens kit GUI)");
        sendHelp(player, "/duel inv <player> [wager]",   "Alias for /duel invite");
        sendHelp(player, "/duel accept",                 "Accept a duel request");
        sendHelp(player, "/duel deny",                   "Deny / cancel a request");
        sendHelp(player, "/duel rematch",                "Request or accept a rematch");
        sendHelp(player, "/duel view <player>",          "View a recent duel inventory");
        sendHelp(player, "/duel kits",                   "List available kits");
        sendHelp(player, "/spec <player>",               "Spectate a duel");
        sendHelp(player, "/spec",                        "Leave spectator mode");

        if (player.hasPermission("apex.admin")) {
            player.sendMessage(cc("  &8&m                    "));
            sendHelp(player, "/duel createarena <name>",          "Create arena");
            sendHelp(player, "/duel setspawn <arena> <1|2>",      "Set arena spawn pos");
            sendHelp(player, "/duel deletearena <name>",          "Delete arena");
            sendHelp(player, "/duel renamearena <old> <new>",     "Rename arena");
            sendHelp(player, "/duel arenas",                      "List all arenas + status");
            sendHelp(player, "/duel forcestop <player>",          "Force-stop a duel");
            sendHelp(player, "/duel tp <player>",                 "Teleport to a duel");
            sendHelp(player, "/duel reload",                      "Reload arena config");
            sendHelp(player, "/duel kiteditor",                   "Open duel kit editor");
        }
        player.sendMessage(cc(""));
    }

    private void sendHelp(Player p, String cmd, String desc) {
        p.sendMessage(cc("  &8» &e" + cmd + " &8— &7" + desc));
    }

    private String serializeLoc(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getX() + ":" + loc.getY() + ":" + loc.getZ()
                + ":" + loc.getYaw() + ":" + loc.getPitch();
    }

    private String formatLoc(Location loc) {
        return String.format("%.0f,%.0f,%.0f", loc.getX(), loc.getY(), loc.getZ());
    }

    private String cc(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("spectate")) {
            if (args.length == 1) return matchPlayers(args[0]);
            return Collections.emptyList();
        }
        if (args.length == 1) {
            List<String> subs = new ArrayList<String>(Arrays.asList(
                    "accept", "deny", "spectate", "invite", "inv", "rematch", "view", "kits"));
            if (sender.hasPermission("apex.admin")) {
                subs.addAll(Arrays.asList(
                        "createarena", "setspawn", "deletearena", "renamearena",
                        "arenas", "forcestop", "tp", "teleport", "reload", "kiteditor", "editor"));
            }
            return filter(args[0], subs);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("invite") || sub.equals("inv") || sub.equals("spectate")
                    || sub.equals("forcestop") || sub.equals("tp") || sub.equals("teleport")) {
                return matchPlayers(args[1]);
            }
            if (sub.equals("view")) {
                List<String> names = new ArrayList<String>(plugin.getDuelManager().getResultSnapshotNames());
                return filter(args[1], names);
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("setspawn")) {
            return filter(args[2], Arrays.asList("1", "2"));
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
