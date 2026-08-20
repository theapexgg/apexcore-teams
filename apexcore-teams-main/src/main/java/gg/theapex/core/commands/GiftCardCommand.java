package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.data.TebexGiftCard;
import gg.theapex.core.managers.TebexGiftCardManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /giftcard · /giftcards · /credit · /storecredit
 *
 * Player: list store-credit codes
 * Admin (apex.giftcard.admin): create / giveitem / void / view
 */
public class GiftCardCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public GiftCardCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        TebexGiftCardManager mgr = plugin.getTebexGiftCardManager();
        if (mgr == null) {
            sender.sendMessage(ChatUtil.color("&cStore credit is unavailable."));
            return true;
        }

        if (args.length > 0 && sender.hasPermission("apex.giftcard.admin")) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("create") || sub.equals("give") || sub.equals("issue")) {
                return handleCreate(sender, args, mgr);
            }
            if (sub.equals("giveitem") || sub.equals("item")) {
                return handleGiveItem(sender, args, mgr);
            }
            if (sub.equals("void") || sub.equals("delete")) {
                return handleVoid(sender, args, mgr);
            }
            if (sub.equals("view") || sub.equals("check")) {
                return handleViewOther(sender, args, mgr);
            }
            if (sub.equals("help")) {
                sendAdminHelp(sender);
                return true;
            }
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&cPlayers only, or use admin sub-commands."));
            sendAdminHelp(sender);
            return true;
        }

        Player player = (Player) sender;
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (data == null) {
            player.sendMessage(ChatUtil.color("&cYour data could not be loaded."));
            return true;
        }
        mgr.sendPlayerCards(player, data, true);

        // Best-effort remaining-balance refresh for active cards
        for (TebexGiftCard card : data.getTebexGiftCards()) {
            if (!card.isVoided()) {
                mgr.refreshRemainingAsync(player.getUniqueId(), card, null);
            }
        }
        return true;
    }

    private boolean handleCreate(CommandSender sender, String[] args, TebexGiftCardManager mgr) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /giftcard create <player> <amount> [note...]"));
            return true;
        }
        OfflinePlayer target = TebexGiftCardManager.resolveOffline(args[1]);
        if (target == null || (target.getUniqueId() == null)
                || (!target.hasPlayedBefore() && !target.isOnline() && target.getName() == null)) {
            // Still allow if UUID resolved from name on modern proxies; 1.8 OfflinePlayer always has UUID from name hash for unknown.
            if (target == null || target.getName() == null) {
                sender.sendMessage(ChatUtil.color("&cPlayer not found."));
                return true;
            }
        }
        UUID uuid = target.getUniqueId();
        String name = target.getName() != null ? target.getName() : args[1];

        double amount;
        try {
            amount = Double.parseDouble(args[2]);
        } catch (NumberFormatException ex) {
            sender.sendMessage(ChatUtil.color("&cInvalid amount."));
            return true;
        }

        StringBuilder note = new StringBuilder();
        for (int i = 3; i < args.length; i++) {
            if (note.length() > 0) note.append(' ');
            note.append(args[i]);
        }

        sender.sendMessage(ChatUtil.color("&7Creating Tebex gift card for &f" + name + "&7..."));
        mgr.createAsync(uuid, name, amount, note.toString(), sender.getName(),
                card -> sender.sendMessage(ChatUtil.color("&aCreated &6$"
                        + TebexGiftCardManager.formatAmount(card.getAmount())
                        + " &astore credit for &f" + name
                        + " &8(&7code &f" + card.getCode() + "&8)")),
                err -> sender.sendMessage(ChatUtil.color("&c" + err)));
        return true;
    }

    private boolean handleGiveItem(CommandSender sender, String[] args, TebexGiftCardManager mgr) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /giftcard giveitem <player> <index|code>"));
            return true;
        }
        Player target = plugin.getServer().getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer must be online."));
            return true;
        }
        PlayerData data = plugin.getPlayerDataManager().getData(target);
        if (data == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer data unavailable."));
            return true;
        }
        TebexGiftCard card = mgr.findCard(data, args[2]);
        if (card == null) {
            sender.sendMessage(ChatUtil.color("&cGift card not found."));
            return true;
        }
        mgr.givePaperItem(target, card);
        sender.sendMessage(ChatUtil.color("&aGave store-credit paper to &f" + target.getName()));
        target.sendMessage(ChatUtil.color("&6&lSTORE CREDIT &8» &7Paper item re-issued. Also see &f/giftcard"));
        return true;
    }

    private boolean handleVoid(CommandSender sender, String[] args, TebexGiftCardManager mgr) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /giftcard void <player> <index|id|code>"));
            return true;
        }
        OfflinePlayer target = TebexGiftCardManager.resolveOffline(args[1]);
        if (target == null || target.getUniqueId() == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found."));
            return true;
        }
        String name = target.getName() != null ? target.getName() : args[1];
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(target.getUniqueId(), name);
        if (data == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer data unavailable."));
            return true;
        }
        TebexGiftCard card = mgr.findCard(data, args[2]);
        if (card == null) {
            sender.sendMessage(ChatUtil.color("&cGift card not found."));
            return true;
        }
        if (card.isVoided()) {
            sender.sendMessage(ChatUtil.color("&cThat card is already voided."));
            return true;
        }
        sender.sendMessage(ChatUtil.color("&7Voiding gift card &f" + card.getCode() + "&7..."));
        mgr.voidAsync(target.getUniqueId(), card,
                c -> sender.sendMessage(ChatUtil.color("&aVoided gift card &f" + c.getCode())),
                err -> sender.sendMessage(ChatUtil.color("&c" + err)));
        return true;
    }

    private boolean handleViewOther(CommandSender sender, String[] args, TebexGiftCardManager mgr) {
        if (args.length < 2) {
            sender.sendMessage(ChatUtil.color("&cUsage: /giftcard view <player>"));
            return true;
        }
        OfflinePlayer target = TebexGiftCardManager.resolveOffline(args[1]);
        if (target == null || target.getUniqueId() == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer not found."));
            return true;
        }
        String name = target.getName() != null ? target.getName() : args[1];
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(target.getUniqueId(), name);
        if (data == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer data unavailable."));
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatUtil.color("&6Store credit for &f" + name + "&6:"));
            int i = 1;
            for (TebexGiftCard card : data.getTebexGiftCards()) {
                sender.sendMessage(ChatUtil.color("&e#" + i + " &f$" + TebexGiftCardManager.formatAmount(card.getAmount())
                        + " &7code=&f" + card.getCode()
                        + (card.isVoided() ? " &cVOID" : "")));
                i++;
            }
            return true;
        }
        sender.sendMessage(ChatUtil.color("&6&lSTORE CREDIT &8» &7Viewing &f" + name));
        mgr.sendPlayerCards((Player) sender, data, true);
        return true;
    }

    private void sendAdminHelp(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&6&lSTORE CREDIT &8» &7Admin:"));
        sender.sendMessage(ChatUtil.color("&e/giftcard create <player> <amount> [note]"));
        sender.sendMessage(ChatUtil.color("&e/giftcard giveitem <player> <index|code>"));
        sender.sendMessage(ChatUtil.color("&e/giftcard void <player> <index|id|code>"));
        sender.sendMessage(ChatUtil.color("&e/giftcard view <player>"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("apex.giftcard.admin")) return Collections.emptyList();
        if (args.length == 1) {
            return filter(Arrays.asList("create", "giveitem", "void", "view", "help"), args[0]);
        }
        if (args.length == 2) {
            List<String> names = new ArrayList<>();
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                names.add(p.getName());
            }
            return filter(names, args[1]);
        }
        return Collections.emptyList();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) {
            if (o.toLowerCase(Locale.ROOT).startsWith(p)) out.add(o);
        }
        return out;
    }
}
