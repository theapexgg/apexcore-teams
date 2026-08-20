package gg.theapex.core.commands;

import gg.theapex.core.managers.BalanceTopManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BalanceTopCommand implements CommandExecutor {

    private static final int PER_PAGE = 10;

    private final BalanceTopManager balanceTop;
    /** Last page viewed per player (for next/prev). */
    private final Map<UUID, Integer> lastPageByPlayer = new ConcurrentHashMap<>();

    public BalanceTopCommand(BalanceTopManager balanceTop) {
        this.balanceTop = balanceTop;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!balanceTop.isEconomyAvailable()) {
            if (sender instanceof Player) {
                ChatUtil.msg(sender, " &cEconomy is unavailable right now. &7Contact staff if this persists.");
            } else {
                sender.sendMessage("[ApexCore] Economy unavailable — balance top disabled.");
            }
            return true;
        }

        balanceTop.updateTop();

        int listed = balanceTop.getListedCount();
        int maxPage = Math.max(1, (listed + PER_PAGE - 1) / PER_PAGE);

        int page = resolvePage(sender, args, maxPage);
        if (page < 1) {
            return true;
        }

        if (sender instanceof Player) {
            lastPageByPlayer.put(((Player) sender).getUniqueId(), page);
        }

        if (sender instanceof Player) {
            sendPlayerView((Player) sender, page, maxPage, listed);
        } else {
            sendConsolePage(sender, page, maxPage, listed);
        }
        return true;
    }

    /**
     * @return page number, or -1 if args invalid (message already sent for players)
     */
    private int resolvePage(CommandSender sender, String[] args, int maxPage) {
        if (args.length == 0) {
            return 1;
        }

        String a = args[0].toLowerCase(Locale.ROOT);
        if (sender instanceof Player) {
            Player p = (Player) sender;
            int last = lastPageByPlayer.getOrDefault(p.getUniqueId(), 1);
            if ("next".equals(a) || "n".equals(a)) {
                return Math.min(maxPage, last + 1);
            }
            if ("prev".equals(a) || "p".equals(a) || "back".equals(a)) {
                return Math.max(1, last - 1);
            }
        }

        try {
            int p = Integer.parseInt(args[0]);
            if (p < 1) {
                if (sender instanceof Player) {
                    ChatUtil.msg(sender, "&cInvalid page. &7Use &f/baltop [page] &7or &f/baltop next&7/&fprev&7.");
                } else {
                    sender.sendMessage("[ApexCore] Page must be >= 1.");
                }
                return -1;
            }
            return Math.min(p, maxPage);
        } catch (NumberFormatException e) {
            if (sender instanceof Player) {
                ChatUtil.msg(sender, "&cInvalid page. &7Use &f/baltop [page] &7or &f/baltop next&7/&fprev&7.");
            } else {
                sender.sendMessage("[ApexCore] Invalid page number.");
            }
            return -1;
        }
    }

    private void sendPlayerView(Player player, int page, int maxPage, int listed) {
        player.sendMessage(" ");
        player.sendMessage(ChatUtil.color("&8&m            &r &6&lBalance Top &7(Page &f" + page + "&7/&f" + maxPage + "&7) &r&8&m            "));
        if (listed == 0) {
            ChatUtil.msg(player, " &7Leaderboard is still loading. &8Try again in a moment.");
        } else {
            int from = (page - 1) * PER_PAGE + 1;
            int end = page * PER_PAGE;
            for (int rank = from; rank <= end; rank++) {
                player.sendMessage(balanceTop.getTopLine(rank));
            }
        }

        String rank = balanceTop.getPlayerPosition(player.getUniqueId());
        String bal = balanceTop.formatBalance(balanceTop.getPlayerBalance(player.getUniqueId()));
        player.sendMessage(ChatUtil.color("&8&m------------------------------------"));
        ChatUtil.msg(player, " &eYour rank: &6" + rank + " &8| &7Balance: " + bal);

        if (maxPage > 1) {
            ChatUtil.msg(player, " &8| &7/baltop &f<page> &8- &7/baltop next &8- &7/baltop prev");
        }
        player.sendMessage(" ");
    }

    private void sendConsolePage(CommandSender sender, int page, int maxPage, int listed) {
        sender.sendMessage("[ApexCore] Balance top page " + page + "/" + maxPage + " (" + listed + " listed):");
        if (listed == 0) {
            sender.sendMessage("[ApexCore] No entries yet.");
            return;
        }
        int from = (page - 1) * PER_PAGE + 1;
        int end = page * PER_PAGE;
        for (int rank = from; rank <= end; rank++) {
            String line = balanceTop.getTopLine(rank);
            String plain = line.replaceAll("(?i)§[0-9a-fk-orx]", "");
            sender.sendMessage(plain);
        }
    }
}
