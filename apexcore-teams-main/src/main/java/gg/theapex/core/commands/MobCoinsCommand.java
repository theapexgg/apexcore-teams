package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.MobCoinManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MobCoinsCommand implements CommandExecutor {

    private static final int BALTOP_PER_PAGE = 10;

    private final ApexCore plugin;
    private final Map<UUID, Integer> baltopLastPage = new ConcurrentHashMap<>();

    public MobCoinsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("baltop")) {
            if (!sender.hasPermission("apex.admin")) {
                msg(sender, "&6&lAPEX &8» &cYou don't have permission.");
                return true;
            }
            handleBaltop(sender, args);
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Only players can use this command.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            plugin.getMobCoinManager().sendBalanceMessage(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("shop")) {
            plugin.getMobCoinManager().openShop(player);
            return true;
        }

        if (!player.hasPermission("apex.admin")) {
            msg(player, "&6&lAPEX &8» &cUsage: &f/mobcoins [shop]");
            return true;
        }

        if (args.length >= 2 && args[0].equalsIgnoreCase("globalbooster")) {
            int seconds = parsePositiveInt(args[1]);
            if (seconds <= 0) {
                msg(player, "&6&lAPEX &8» &cUsage: &f/mobcoins globalbooster <seconds>");
                return true;
            }
            plugin.getMobCoinManager().activateGlobalBooster(seconds);
            msg(player, "&6&lAPEX &8» &aActivated global MobCoins booster.");
            return true;
        }

        if (args.length >= 3 && args[0].equalsIgnoreCase("personalbooster")) {
            Player target = plugin.getServer().getPlayer(args[1]);
            if (target == null || !target.isOnline()) {
                msg(player, "&6&lAPEX &8» &cPlayer not found.");
                return true;
            }
            int seconds = parsePositiveInt(args[2]);
            if (seconds <= 0) {
                msg(player, "&6&lAPEX &8» &cUsage: &f/mobcoins personalbooster <player> <seconds>");
                return true;
            }
            plugin.getMobCoinManager().activatePersonalBooster(target, seconds);
            msg(player, "&6&lAPEX &8» &aActivated personal booster for &f" + target.getName() + "&a.");
            return true;
        }

        if (args.length >= 3 && args[0].equalsIgnoreCase("give")) {
            Player target = plugin.getServer().getPlayer(args[1]);
            if (target == null || !target.isOnline()) {
                msg(player, "&6&lAPEX &8» &cPlayer not found.");
                return true;
            }
            int amount = parsePositiveInt(args[2]);
            if (amount <= 0) {
                msg(player, "&6&lAPEX &8» &cUsage: &f/mobcoins give <player> <amount>");
                return true;
            }
            plugin.getPlayerDataManager().addMobCoins(target.getUniqueId(), amount);
            msg(player, "&6&lAPEX &8» &aGave &6" + amount + " &eMobCoins &ato &f" + target.getName() + "&a.");
            msg(target, "&6&lAPEX &8» &7You received &6" + amount + " &eMobCoins&7!");
            return true;
        }

        msg(player, "&6&lAPEX &8» &cUsage: &f/mobcoins [shop|baltop|give|globalbooster|personalbooster]");
        return true;
    }

    private void handleBaltop(CommandSender sender, String[] args) {
        MobCoinManager mobCoins = plugin.getMobCoinManager();
        mobCoins.updateMobCoinsTop();

        int listed = mobCoins.getMobCoinsTopListedCount();
        int maxPage = Math.max(1, (listed + BALTOP_PER_PAGE - 1) / BALTOP_PER_PAGE);
        int page = resolveBaltopPage(sender, args, maxPage);
        if (page < 1) return;

        if (sender instanceof Player) {
            baltopLastPage.put(((Player) sender).getUniqueId(), page);
            sendBaltopPlayerView((Player) sender, mobCoins, page, maxPage, listed);
        } else {
            sendBaltopConsoleView(sender, mobCoins, page, maxPage, listed);
        }
    }

    private int resolveBaltopPage(CommandSender sender, String[] args, int maxPage) {
        if (args.length < 2) return 1;

        String arg = args[1].toLowerCase(Locale.ROOT);
        if (sender instanceof Player) {
            Player p = (Player) sender;
            int last = baltopLastPage.getOrDefault(p.getUniqueId(), 1);
            if ("next".equals(arg) || "n".equals(arg)) {
                return Math.min(maxPage, last + 1);
            }
            if ("prev".equals(arg) || "p".equals(arg) || "back".equals(arg)) {
                return Math.max(1, last - 1);
            }
        }

        try {
            int page = Integer.parseInt(args[1]);
            if (page < 1) {
                invalidBaltopPage(sender);
                return -1;
            }
            return Math.min(page, maxPage);
        } catch (NumberFormatException e) {
            invalidBaltopPage(sender);
            return -1;
        }
    }

    private void invalidBaltopPage(CommandSender sender) {
        if (sender instanceof Player) {
            ChatUtil.msg(sender, "&cInvalid page. &7Use &f/mobcoins baltop [page] &7or &fnext&7/&fprev&7.");
        } else {
            sender.sendMessage("[ApexCore] Invalid page. Use /mobcoins baltop [page]");
        }
    }

    private void sendBaltopPlayerView(Player player, MobCoinManager mobCoins, int page, int maxPage, int listed) {
        player.sendMessage(" ");
        player.sendMessage(ChatUtil.color("&8&m            &r &6&lMobCoins Top &7(Page &f" + page + "&7/&f" + maxPage + "&7) &r&8&m            "));
        if (listed == 0) {
            ChatUtil.msg(player, " &7Leaderboard is still loading or empty. &8Try again in a moment.");
        } else {
            int from = (page - 1) * BALTOP_PER_PAGE + 1;
            int end = page * BALTOP_PER_PAGE;
            for (int rank = from; rank <= end; rank++) {
                player.sendMessage(mobCoins.getMobCoinTopLine(rank));
            }
        }

        String rank = mobCoins.getMobCoinTopRank(player.getUniqueId());
        String bal = mobCoins.formatMobCoins(mobCoins.getMobCoinTopBalance(player.getUniqueId()));
        player.sendMessage(ChatUtil.color("&8&m------------------------------------"));
        ChatUtil.msg(player, " &eYour rank: &6" + rank + " &8| &7Balance: " + bal);

        if (maxPage > 1) {
            ChatUtil.msg(player, " &8| &7/mobcoins baltop &f<page> &8- &7/mobcoins baltop next &8- &7prev");
        }
        player.sendMessage(" ");
    }

    private void sendBaltopConsoleView(CommandSender sender, MobCoinManager mobCoins, int page, int maxPage, int listed) {
        sender.sendMessage("[ApexCore] MobCoins top page " + page + "/" + maxPage + " (" + listed + " listed):");
        if (listed == 0) {
            sender.sendMessage("[ApexCore] No entries yet.");
            return;
        }
        int from = (page - 1) * BALTOP_PER_PAGE + 1;
        int end = page * BALTOP_PER_PAGE;
        for (int rank = from; rank <= end; rank++) {
            String line = mobCoins.getMobCoinTopLine(rank);
            sender.sendMessage(line.replaceAll("(?i)§[0-9a-fk-orx]", ""));
        }
    }

    private void msg(CommandSender sender, String message) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', message));
    }

    private int parsePositiveInt(String input) {
        try {
            int n = Integer.parseInt(input);
            return n > 0 ? n : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
