package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.JailManager;
import gg.theapex.core.managers.PlayerDataManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * /jailcredits (alias /jc)
 *
 * Player:
 *   /jailcredits                 → balance + what it buys for your sentence
 *   /jailcredits redeem [amt|all]→ spend credits to reduce / clear your ban
 *
 * Staff / store (apex.jailcredits.admin):
 *   /jailcredits give <player> <amount>
 *   /jailcredits take <player> <amount>
 *   /jailcredits set  <player> <amount>
 *   /jailcredits balance <player>
 */
public class JailCreditsCommand implements CommandExecutor {

    private static final String ADMIN_PERM = "apex.jailcredits.admin";

    private final ApexCore plugin;

    public JailCreditsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        JailManager jail = plugin.getJailManager();
        PlayerDataManager data = plugin.getPlayerDataManager();

        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatUtil.color("&cConsole usage: /jailcredits <give|take|set|balance> <player> [amount]"));
                return true;
            }
            jail.sendCreditInfo((Player) sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "redeem":
            case "buy":
            case "pay": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatUtil.color("&cOnly players can redeem a sentence."));
                    return true;
                }
                Player p = (Player) sender;
                int amount;
                if (args.length < 2 || args[1].equalsIgnoreCase("all") || args[1].equalsIgnoreCase("max")) {
                    amount = -1; // as many as needed / affordable
                } else {
                    amount = parseAmount(args[1]);
                    if (amount <= 0) {
                        p.sendMessage(ChatUtil.color("&cUsage: /jailcredits redeem <amount|all>"));
                        return true;
                    }
                }
                jail.redeemSentence(p, amount);
                return true;
            }

            case "balance":
            case "bal": {
                if (args.length >= 2) {
                    if (!sender.hasPermission(ADMIN_PERM)) {
                        sender.sendMessage(ChatUtil.color("&cNo permission."));
                        return true;
                    }
                    resolve(args[1], (name, uuid) -> {
                        int bal = data.getJailCredits(uuid);
                        sender.sendMessage(ChatUtil.color("&7" + name + " has &b" + bal + " &7Jail Credits."));
                    });
                    return true;
                }
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatUtil.color("&cUsage: /jailcredits balance <player>"));
                    return true;
                }
                jail.sendCreditInfo((Player) sender);
                return true;
            }

            case "give":
            case "add": {
                if (!sender.hasPermission(ADMIN_PERM)) { sender.sendMessage(ChatUtil.color("&cNo permission.")); return true; }
                if (args.length < 3) { sender.sendMessage(ChatUtil.color("&cUsage: /jailcredits give <player> <amount>")); return true; }
                int amt = parseAmount(args[2]);
                if (amt <= 0) { sender.sendMessage(ChatUtil.color("&cAmount must be a positive number.")); return true; }
                resolve(args[1], (name, uuid) -> {
                    data.addJailCredits(uuid, amt);
                    sender.sendMessage(ChatUtil.color("&aGave &b" + amt + " &aJail Credits to &f" + name + "&a."));
                    Player online = Bukkit.getPlayer(uuid);
                    if (online != null) {
                        online.sendMessage(ChatUtil.color("&b+" + amt + " Jail Credits &7received! &8(&7/jailcredits&8)"));
                    }
                });
                return true;
            }

            case "take":
            case "remove": {
                if (!sender.hasPermission(ADMIN_PERM)) { sender.sendMessage(ChatUtil.color("&cNo permission.")); return true; }
                if (args.length < 3) { sender.sendMessage(ChatUtil.color("&cUsage: /jailcredits take <player> <amount>")); return true; }
                int amt = parseAmount(args[2]);
                if (amt <= 0) { sender.sendMessage(ChatUtil.color("&cAmount must be a positive number.")); return true; }
                resolve(args[1], (name, uuid) -> {
                    // addJailCredits clamps to 0 for online players and $inc's for offline.
                    data.addJailCredits(uuid, -amt);
                    sender.sendMessage(ChatUtil.color("&cTook &b" + amt + " &cJail Credits from &f" + name + "&c."));
                });
                return true;
            }

            case "set": {
                if (!sender.hasPermission(ADMIN_PERM)) { sender.sendMessage(ChatUtil.color("&cNo permission.")); return true; }
                if (args.length < 3) { sender.sendMessage(ChatUtil.color("&cUsage: /jailcredits set <player> <amount>")); return true; }
                int amt = parseAmount(args[2]);
                if (amt < 0) { sender.sendMessage(ChatUtil.color("&cAmount cannot be negative.")); return true; }
                resolve(args[1], (name, uuid) -> {
                    data.setJailCredits(uuid, amt);
                    sender.sendMessage(ChatUtil.color("&aSet &f" + name + "&a's Jail Credits to &b" + amt + "&a."));
                });
                return true;
            }

            default:
                sendHelp(sender);
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&b&lJAIL CREDITS"));
        sender.sendMessage(ChatUtil.color("&f/jailcredits &7- view your balance & sentence"));
        sender.sendMessage(ChatUtil.color("&f/jailcredits redeem <amount|all> &7- buy off your sentence"));
        if (sender.hasPermission(ADMIN_PERM)) {
            sender.sendMessage(ChatUtil.color("&f/jailcredits give <player> <amount>"));
            sender.sendMessage(ChatUtil.color("&f/jailcredits take <player> <amount>"));
            sender.sendMessage(ChatUtil.color("&f/jailcredits set <player> <amount>"));
            sender.sendMessage(ChatUtil.color("&f/jailcredits balance <player>"));
        }
    }

    private int parseAmount(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void resolve(String targetName, ResolveAction action) {
        // Fast path: online player on the main thread.
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null) {
            action.run(online.getName(), online.getUniqueId());
            return;
        }
        // Offline: resolve UUID off-thread, then run back on the main thread.
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            UUID uuid = plugin.getPlayerDataManager().resolveStoredUuidByName(targetName);
            String name = targetName;
            if (uuid == null) {
                OfflinePlayer off = Bukkit.getOfflinePlayer(targetName);
                uuid = off.getUniqueId();
                if (off.getName() != null) name = off.getName();
            }
            final UUID resolved = uuid;
            final String resolvedName = name;
            plugin.getServer().getScheduler().runTask(plugin, () -> action.run(resolvedName, resolved));
        });
    }

    @FunctionalInterface
    private interface ResolveAction {
        void run(String name, UUID uuid);
    }
}
