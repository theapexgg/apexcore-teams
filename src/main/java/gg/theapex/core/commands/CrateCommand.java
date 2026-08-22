package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.gui.CrateAdminGUI;
import gg.theapex.core.managers.CrateManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public class CrateCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public CrateCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (label.equalsIgnoreCase("keys")) {
            handleKeys(sender, args.length >= 1 ? args[0] : null);
            return true;
        }

        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to execute this command.");
            return true;
        }

        if (args.length == 0) {
            sendHelpMenu(sender);
            return true;
        }

        String subCmd = args[0].toLowerCase();

        if (subCmd.equals("logs")) {
            handleLogs(sender, args);
            return true;
        }

        if (subCmd.equals("reload")) {
            plugin.getCrateManager().reload();
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATES &8» &aCrates reloaded successfully."));
            return true;
        }

        if (subCmd.equals("admin")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            CrateAdminGUI.openMainMenu((Player) sender);
            return true;
        }

        if (subCmd.equals("list")) {
            Map<Location, String> locs = plugin.getCrateManager().getCrateLocations();
            if (locs.isEmpty()) {
                sender.sendMessage(ChatColor.RED + "There are currently no crates placed in the world.");
                return true;
            }

            sender.sendMessage("");
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lPLACED CRATES:"));
            for (Map.Entry<Location, String> entry : locs.entrySet()) {
                Location loc = entry.getKey();
                sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        " &8» &a" + entry.getValue() + " &7at &f" + loc.getWorld().getName() + " &7(&f" + loc.getBlockX() + "&7, &f" + loc.getBlockY() + "&7, &f" + loc.getBlockZ() + "&7)"));
            }
            sender.sendMessage("");
            return true;
        }

        if (subCmd.equals("set")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player p = (Player) sender;

            if (args.length < 2) {
                p.sendMessage(ChatColor.RED + "Usage: /crate set <type>");
                return true;
            }

            Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);
            if (target == null || target.getType() == Material.AIR) {
                p.sendMessage(ChatColor.RED + "You must look at a block (e.g., Chest).");
                return true;
            }

            String id = args[1].toLowerCase();
            Crate crate = plugin.getCrateManager().getCrate(id);
            if (crate == null) {
                p.sendMessage(ChatColor.RED + "Crate '" + id + "' does not exist.");
                return true;
            }

            plugin.getCrateManager().addLocation(target.getLocation(), id);

            p.sendMessage("");
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATE SETUP &8» &aRegistered block as a &f" + crate.getDisplayName() + "&a crate!"));
            p.sendMessage("");
            return true;
        }

        if (subCmd.equals("remove")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player p = (Player) sender;
            Block target = p.getTargetBlock((java.util.Set<Material>) null, 5);

            if (target != null && plugin.getCrateManager().getCrateAt(target.getLocation()) != null) {
                plugin.getCrateManager().removeLocation(target.getLocation());
                p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATE SETUP &8» &cSuccessfully removed the crate."));
            } else {
                p.sendMessage(ChatColor.RED + "Block is not a registered crate.");
            }
            return true;
        }

        if (subCmd.equals("key")) {
            if (args.length < 4) {
                sender.sendMessage(ChatColor.RED + "Usage: /crate key <player> <type> <amount>");
                return true;
            }

            String playerName = args[1];
            String crateId = args[2].toLowerCase();
            if (plugin.getCrateManager().getCrate(crateId) == null) {
                sender.sendMessage(ChatColor.RED + "Crate '" + crateId + "' does not exist.");
                return true;
            }

            int amount;
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                sender.sendMessage(ChatColor.RED + "Invalid amount.");
                return true;
            }

            Player target = Bukkit.getPlayer(playerName);
            if (target != null && target.isOnline()) {
                plugin.getCrateManager().giveKey(target, crateId, amount);
                sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATES &8» &aGave &f" + amount + " " + crateId + " &akeys to &f" + target.getName() + "&a."));
                return true;
            }

            if (!plugin.getCrateManager().useVirtualKeys()) {
                sender.sendMessage(ChatColor.RED + "Player must be online when physical keys are enabled.");
                return true;
            }
            UUID targetId = plugin.getPlayerDataManager().resolveStoredUuidByName(playerName);
            if (targetId == null) {
                sender.sendMessage(ChatColor.RED + "Player not found in stored profiles: " + playerName);
                return true;
            }
            plugin.getPlayerDataManager().addVirtualCrateKeys(targetId, crateId, Math.max(1, amount));
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATES &8» &aGave &f" + amount + " virtual " + crateId + " &akey(s) to offline player &f" + playerName + "&a."));
            return true;
        }

        if (subCmd.equals("keys")) {
            handleKeys(sender, args.length >= 2 ? args[1] : null);
            return true;
        }

        if (subCmd.equals("convert")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only.");
                return true;
            }
            Player p = (Player) sender;
            int converted = 0;
            if (args.length >= 2) {
                Crate crate = plugin.getCrateManager().getCrate(args[1]);
                if (crate == null) {
                    p.sendMessage(ChatColor.RED + "Crate not found.");
                    return true;
                }
                converted += plugin.getCrateManager().convertPhysicalKeys(p, crate);
            } else {
                for (Crate crate : plugin.getCrateManager().getCrates()) {
                    converted += plugin.getCrateManager().convertPhysicalKeys(p, crate);
                }
            }
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', "&b&lCRATES &8» &aConverted &f" + converted + " &aphysical key(s)."));
            return true;
        }

        sendHelpMenu(sender);
        return true;
    }

    /** /keys and /crate keys — player-facing key balances. */
    private void handleKeys(CommandSender sender, String playerArg) {
        UUID targetId;
        String displayName;
        if (playerArg != null) {
            Player online = Bukkit.getPlayer(playerArg);
            if (online != null) {
                targetId = online.getUniqueId();
                displayName = online.getName();
            } else {
                targetId = plugin.getPlayerDataManager().resolveStoredUuidByName(playerArg);
                displayName = playerArg;
            }
        } else {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Usage: /keys <player>");
                return;
            }
            Player self = (Player) sender;
            targetId = self.getUniqueId();
            displayName = self.getName();
        }
        if (targetId == null) {
            sender.sendMessage(ChatColor.RED + "Player not found in stored profiles.");
            return;
        }
        boolean viewingSelf = sender instanceof Player && ((Player) sender).getUniqueId().equals(targetId);
        if (!viewingSelf && !sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatColor.RED + "You do not have permission to view other players' keys.");
            return;
        }
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(targetId, displayName);
        if (data == null) {
            sender.sendMessage(ChatColor.RED + "Could not load key balance for " + displayName);
            return;
        }
        String title = viewingSelf ? "&b&lMY KEYS" : "&b&lKEYS &8- &f" + data.getName();
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', title));
        boolean any = false;
        for (Crate c : plugin.getCrateManager().getCrates()) {
            int bal = data.getVirtualCrateKeys(c.getId());
            if (bal > 0) {
                any = true;
                sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        " &8» " + c.getDisplayName() + " &8x&f" + bal));
            }
        }
        if (!any) sender.sendMessage(ChatColor.GRAY + " No keys.");
    }

    private void handleLogs(CommandSender sender, String[] args) {
        CrateManager crateManager = plugin.getCrateManager();
        List<CrateManager.CrateOpenLogEntry> all = crateManager.getRecentOpens();

        String playerFilter = null;
        int page = 1;

        if (args.length >= 2) {
            if (isInteger(args[1])) {
                page = Math.max(1, Integer.parseInt(args[1]));
            } else {
                playerFilter = args[1];
                if (args.length >= 3 && isInteger(args[2])) {
                    page = Math.max(1, Integer.parseInt(args[2]));
                }
            }
        }

        List<CrateManager.CrateOpenLogEntry> filtered = new ArrayList<>();
        for (CrateManager.CrateOpenLogEntry entry : all) {
            if (playerFilter != null
                    && !entry.getPlayerName().equalsIgnoreCase(playerFilter)
                    && !entry.getPlayerUuid().toString().equalsIgnoreCase(playerFilter)) {
                continue;
            }
            filtered.add(entry);
        }

        int pageSize = crateManager.getOpenLogsPageSize();
        int totalPages = Math.max(1, (int) Math.ceil(filtered.size() / (double) pageSize));
        if (page > totalPages) page = totalPages;

        sender.sendMessage("");
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        String title = playerFilter == null
                ? "&b&lCRATE OPENS &7(page " + page + "/" + totalPages + ")"
                : "&b&lCRATE OPENS &8- &f" + playerFilter + " &7(page " + page + "/" + totalPages + ")";
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " " + title));

        if (filtered.isEmpty()) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    playerFilter == null ? " &7No crate opens recorded yet." : " &7No opens found for that player."));
        } else {
            int start = (page - 1) * pageSize;
            int end = Math.min(start + pageSize, filtered.size());
            for (int i = start; i < end; i++) {
                CrateManager.CrateOpenLogEntry entry = filtered.get(i);
                String rewards = CrateManager.summarizeRewards(entry.getRewardNames());
                sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                        " &7" + crateManager.formatOpenLogTime(entry.getTimestampMs())
                                + " &8» &f" + entry.getPlayerName()
                                + " &7» " + entry.getCrateDisplayName()
                                + " &8» &7" + rewards));
            }
        }

        sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                " &7/crate logs [page] &8| &7/crate logs <player> [page]"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        sender.sendMessage("");
    }

    private static boolean isInteger(String value) {
        if (value == null || value.isEmpty()) return false;
        try {
            Integer.parseInt(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private void sendHelpMenu(CommandSender sender) {
        sender.sendMessage("");
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b&lCRATE ADMIN &7- &fManage Server Crates"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate reload &8- &7Reload crates.yml and respawn holograms"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate admin &8- &7Open the advanced Editor GUI"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate list &8- &7View all placed crate coordinates"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate logs [page] &8- &7Recent crate opens (&7player filter optional&7)"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate set <type> &8- &7Set block you look at as crate"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate remove &8- &7Remove the crate block you look at"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate key <player> <type> <amount> &8- &7Give virtual keys"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate keys [player] &8- &7View key balances &8(&7/keys&8)"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', " &b/crate convert [type] &8- &7Convert physical keys into virtual keys"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8&m----------------------------------------"));
        sender.sendMessage("");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        List<String> completions = new ArrayList<>();
        if (label.equalsIgnoreCase("keys")) {
            if (args.length == 1 && sender.hasPermission("apex.admin")) {
                for (Player p : Bukkit.getOnlinePlayers()) completions.add(p.getName());
                String lastArg = args[0].toLowerCase();
                return completions.stream().filter(s -> s.toLowerCase().startsWith(lastArg)).collect(Collectors.toList());
            }
            return completions;
        }

        if (!sender.hasPermission("apex.admin")) return completions;

        if (args.length == 1) {
            completions.addAll(Arrays.asList("reload", "admin", "list", "logs", "set", "remove", "key", "keys", "convert"));
        } else if (args.length == 2) {
            if (args[0].equalsIgnoreCase("logs")) {
                completions.add("1");
                completions.add("2");
                completions.add("3");
                for (Player p : Bukkit.getOnlinePlayers()) completions.add(p.getName());
            } else if (args[0].equalsIgnoreCase("set")) {
                completions.addAll(plugin.getCrateManager().getCrates().stream().map(Crate::getId).collect(Collectors.toList()));
            } else if (args[0].equalsIgnoreCase("key") || args[0].equalsIgnoreCase("keys")) {
                for (Player p : Bukkit.getOnlinePlayers()) completions.add(p.getName());
            }
        } else if (args.length == 3) {
            if (args[0].equalsIgnoreCase("logs") && !isInteger(args[1])) {
                completions.addAll(Arrays.asList("1", "2", "3"));
            } else if (args[0].equalsIgnoreCase("key")) {
                completions.addAll(plugin.getCrateManager().getCrates().stream().map(Crate::getId).collect(Collectors.toList()));
            }
        } else if (args.length == 4) {
            if (args[0].equalsIgnoreCase("key")) {
                completions.addAll(Arrays.asList("1", "5", "10", "64"));
            }
        }

        String lastArg = args[args.length - 1].toLowerCase();
        return completions.stream().filter(s -> s.toLowerCase().startsWith(lastArg)).collect(Collectors.toList());
    }
}