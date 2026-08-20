package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ExperienceManager;
import gg.theapex.core.utils.XPBottleUtil;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Withdraw vanilla XP levels into tradeable bottles ({@link XPBottleUtil}).
 * Common KitPvP / factions flow: {@code /withdrawxp [levels|all]}.
 */
public class WithdrawXpCommand implements CommandExecutor {

    private final ApexCore plugin;

    public WithdrawXpCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only."));
            return true;
        }
        Player player = (Player) sender;

        if (!player.hasPermission("apex.withdrawxp")) {
            player.sendMessage(ChatUtil.color("&cYou don't have permission to withdraw XP."));
            return true;
        }

        if (!plugin.getConfig().getBoolean("xp-withdraw.enabled", true)) {
            player.sendMessage(ChatUtil.color("&cXP withdrawal is disabled."));
            return true;
        }

        if (plugin.getConfig().getBoolean("xp-withdraw.block-in-combat", true)
                && plugin.getCombatManager() != null
                && plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(ChatUtil.color("&cYou cannot withdraw XP while combat tagged."));
            return true;
        }

        int minLevels = plugin.getConfig().getInt("xp-withdraw.min-levels", 1);
        int maxPerBottle = plugin.getConfig().getInt("xp-withdraw.max-levels-per-bottle", 64);
        int maxPerCommand = plugin.getConfig().getInt("xp-withdraw.max-levels-per-command", 1000);

        int available = ExperienceManager.getAvailableLevels(player);
        if (available < minLevels) {
            player.sendMessage(ChatUtil.color("&cYou need at least &e" + minLevels
                    + " &cXP levels to withdraw &8(&7you have &f" + available + "&7)&c."));
            return true;
        }

        int toWithdraw;
        if (args.length == 0 || args[0].equalsIgnoreCase("all")) {
            toWithdraw = Math.min(available, maxPerCommand);
        } else {
            try {
                toWithdraw = Integer.parseInt(args[0]);
            } catch (NumberFormatException ex) {
                player.sendMessage(ChatUtil.color("&cUsage: /" + label + " [levels|all]"));
                return true;
            }
            if (toWithdraw < minLevels) {
                player.sendMessage(ChatUtil.color("&cMinimum withdrawal is &e" + minLevels + " &clevels."));
                return true;
            }
            if (toWithdraw > available) {
                player.sendMessage(ChatUtil.color("&cYou only have &e" + available + " &clevels available."));
                return true;
            }
            toWithdraw = Math.min(toWithdraw, maxPerCommand);
        }

        java.util.List<Integer> chunks = new java.util.ArrayList<>();
        int remaining = toWithdraw;
        while (remaining > 0) {
            int chunk = Math.min(remaining, maxPerBottle);
            if (XPBottleUtil.createXPBottle(chunk) == null) {
                player.sendMessage(ChatUtil.color("&cInvalid withdrawal amount."));
                return true;
            }
            chunks.add(chunk);
            remaining -= chunk;
        }

        if (!ExperienceManager.takeLevels(player, toWithdraw)) {
            player.sendMessage(ChatUtil.color("&cCould not withdraw XP. Try again."));
            return true;
        }

        int givenBottles = 0;
        for (int chunk : chunks) {
            ItemStack bottle = XPBottleUtil.createXPBottle(chunk);
            for (ItemStack leftover : player.getInventory().addItem(bottle).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
            givenBottles++;
        }

        player.sendMessage(ApexTheme.prefix("&7Withdrew &e" + toWithdraw + " &7XP level"
                + (toWithdraw == 1 ? "" : "s") + " &7into &f" + givenBottles
                + " &7bottle" + (givenBottles == 1 ? "" : "s") + "&7. &8(Right-click to redeem)"));
        player.playSound(player.getLocation(), Sound.ORB_PICKUP, 0.6f, 1.35f);
        return true;
    }
}
