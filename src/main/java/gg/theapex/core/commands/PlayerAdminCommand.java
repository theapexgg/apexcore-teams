package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.gui.GiftGUI;
import gg.theapex.core.managers.GiftManager.GiftEntry;
import gg.theapex.core.managers.PlayerWipeManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * TheArchon/InvadedLands-style admin player-manipulation command.
 * {@code /player <target> <action> [args...]}
 */
public class PlayerAdminCommand implements CommandExecutor, TabCompleter {

    private final ApexCore plugin;

    public PlayerAdminCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("apex.admin")) {
            sender.sendMessage(ChatUtil.color("&cNo permission."));
            return true;
        }

        if (args.length < 2) {
            sendHelp(sender);
            return true;
        }

        String targetName = args[0];
        String action = args[1].toLowerCase(Locale.ROOT);

        if (isStorageInspectAction(action) || isOfflineInfoAction(action) || isOfflineStatsAction(action)) {
            ResolvedTarget resolved = resolveTarget(targetName);
            if (resolved == null) {
                sender.sendMessage(ChatUtil.color("&cPlayer &f" + targetName + " &cwas not found."));
                return true;
            }
            if (isOfflineInfoAction(action)) {
                return handleInfo(sender, resolved);
            }
            if (isOfflineStatsAction(action)) {
                switch (action) {
                    case "setkills":
                        return handleSetKills(sender, resolved, args);
                    case "setdeaths":
                        return handleSetDeaths(sender, resolved, args);
                    case "setkillstreak":
                    case "setks":
                        return handleSetKillstreak(sender, resolved, args);
                    case "resetstats":
                        return handleResetStats(sender, resolved);
                    default:
                        break;
                }
            }
            switch (action) {
                case "gifts":
                case "giftinbox":
                    return handleInspectGifts(sender, resolved);
                case "cleargifts":
                case "cleargiftinbox":
                case "cleargift":
                    return handleClearGifts(sender, resolved);
                case "removegift":
                case "deletegift":
                    return handleRemoveGift(sender, resolved, args);
                case "ahbin":
                case "collectionbin":
                case "bin":
                    return handleInspectAhBin(sender, resolved);
                case "pending":
                case "storage":
                    return handleInspectPending(sender, resolved);
                case "clearall":
                case "cleareverything":
                case "wipe":
                case "clearstorage":
                    return handleClearAll(sender, resolved, args);
                default:
                    break;
            }
        }

        Player target = Bukkit.getPlayer(targetName);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(ChatUtil.color("&cPlayer &f" + targetName + " &cis not online."));
            return true;
        }

        switch (action) {
            case "setlevel":
            case "level":
                return handleSetLevel(sender, target, args);
            case "setbplevel":
            case "bplevel":
            case "setpasslevel":
            case "passlevel":
                return handleSetBpLevel(sender, target, args);
            case "setxp":
            case "xp":
                return handleSetXp(sender, target, args);
            case "setbalance":
            case "balance":
            case "setbal":
            case "bal":
                return handleSetBalance(sender, target, args);
            case "addmoney":
            case "give":
                return handleAddMoney(sender, target, args);
            case "takemoney":
            case "take":
                return handleTakeMoney(sender, target, args);
            case "clearinv":
            case "clearinventory":
                return handleClearInventory(sender, target);
            case "clearenderchest":
            case "clearec":
                return handleClearEnderChest(sender, target);
            case "heal":
                return handleHeal(sender, target);
            case "feed":
                return handleFeed(sender, target);
            case "kill":
                return handleKill(sender, target);
            case "setkills":
                return handleSetKills(sender, new ResolvedTarget(target.getUniqueId(), target.getName()), args);
            case "setdeaths":
                return handleSetDeaths(sender, new ResolvedTarget(target.getUniqueId(), target.getName()), args);
            case "setkillstreak":
            case "setks":
                return handleSetKillstreak(sender, new ResolvedTarget(target.getUniqueId(), target.getName()), args);
            case "resetstats":
                return handleResetStats(sender, new ResolvedTarget(target.getUniqueId(), target.getName()));
            case "info":
            case "stats":
                return handleInfo(sender, new ResolvedTarget(target.getUniqueId(), target.getName()));
            default:
                sender.sendMessage(ChatUtil.color("&cUnknown action: &f" + action));
                sendHelp(sender);
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lAPEX ADMIN &8» &fPlayer Management"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setlevel <amount> &7- Set profile level"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setbplevel <amount> &7- Set Battle Pass tier"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setxp <amount> &7- Set profile XP"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setbalance <amount> &7- Set economy balance"));
        sender.sendMessage(ChatUtil.color("&e/player <target> addmoney <amount> &7- Give money"));
        sender.sendMessage(ChatUtil.color("&e/player <target> takemoney <amount> &7- Take money"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setkills <amount> &7- Set kill count"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setdeaths <amount> &7- Set death count"));
        sender.sendMessage(ChatUtil.color("&e/player <target> setkillstreak <amount> &7- Set killstreak (setks)"));
        sender.sendMessage(ChatUtil.color("&e/player <target> resetstats &7- Reset PvP stats to 0"));
        sender.sendMessage(ChatUtil.color("&e/player <target> clearinv &7- Clear inventory"));
        sender.sendMessage(ChatUtil.color("&e/player <target> clearec &7- Clear ender chest"));
        sender.sendMessage(ChatUtil.color("&e/player <target> heal &7- Full health + hunger"));
        sender.sendMessage(ChatUtil.color("&e/player <target> feed &7- Full hunger"));
        sender.sendMessage(ChatUtil.color("&e/player <target> kill &7- Instantly kill"));
        sender.sendMessage(ChatUtil.color("&e/player <target> info &7- Show player stats (offline OK)"));
        sender.sendMessage(ChatUtil.color("&e/player <target> pending &7- Gifts + AH bin summary (offline OK)"));
        sender.sendMessage(ChatUtil.color("&e/player <target> gifts &7- Open gift inbox GUI (click to remove)"));
        sender.sendMessage(ChatUtil.color("&e/player <target> cleargifts &7- Clear all pending gifts (offline OK)"));
        sender.sendMessage(ChatUtil.color("&e/player <target> ahbin &7- View AH collection bin (offline OK)"));
        sender.sendMessage(ChatUtil.color("&e/player <target> clearall &7- Preview full wipe (offline OK)"));
        sender.sendMessage(ChatUtil.color("&e/player <target> clearall confirm &7- Wipe everything"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
    }

    private static boolean isStorageInspectAction(String action) {
        switch (action) {
            case "gifts":
            case "giftinbox":
            case "cleargifts":
            case "cleargiftinbox":
            case "cleargift":
            case "removegift":
            case "deletegift":
            case "ahbin":
            case "collectionbin":
            case "bin":
            case "pending":
            case "storage":
            case "clearall":
            case "cleareverything":
            case "wipe":
            case "clearstorage":
                return true;
            default:
                return false;
        }
    }

    private static boolean isOfflineInfoAction(String action) {
        return "info".equals(action) || "stats".equals(action);
    }

    private static boolean isOfflineStatsAction(String action) {
        return "setkills".equals(action) || "setdeaths".equals(action)
                || "setkillstreak".equals(action) || "setks".equals(action)
                || "resetstats".equals(action);
    }

    private static final class ResolvedTarget {
        final UUID uuid;
        final String name;

        ResolvedTarget(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }
    }

    private ResolvedTarget resolveTarget(String query) {
        Player online = Bukkit.getPlayer(query);
        if (online != null) {
            return new ResolvedTarget(online.getUniqueId(), online.getName());
        }
        UUID stored = plugin.getPlayerDataManager().resolveStoredUuidByName(query);
        if (stored == null) {
            return null;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(stored);
        String name = offline.getName() != null ? offline.getName() : query;
        return new ResolvedTarget(stored, name);
    }

    private boolean handleClearAll(CommandSender sender, ResolvedTarget target, String[] args) {
        PlayerWipeManager wipeManager = plugin.getPlayerWipeManager();
        if (wipeManager == null) {
            sender.sendMessage(ChatUtil.color("&cPlayer wipe manager is not available."));
            return true;
        }

        boolean confirmed = args.length >= 3 && "confirm".equalsIgnoreCase(args[2]);
        if (!confirmed) {
            PlayerWipeManager.WipeReport report = wipeManager.preview(target.uuid, target.name);
            wipeManager.sendPreview(sender, target.name, report);
            return true;
        }

        PlayerWipeManager.WipeReport report = wipeManager.wipe(target.uuid, target.name, sender);
        if (report == null) {
            sender.sendMessage(ChatUtil.color("&cNo profile found for &f" + target.name + "&c."));
            return true;
        }

        wipeManager.sendWipeResult(sender, target.name, report);
        return true;
    }

    private boolean handleClearGifts(CommandSender sender, ResolvedTarget target) {
        int removed = plugin.getGiftManager().clearGiftsForReceiver(target.uuid);
        if (removed == 0) {
            sender.sendMessage(ChatUtil.color("&7&f" + target.name + " &7has no pending gifts."));
            return true;
        }

        sender.sendMessage(ChatUtil.color("&cCleared &f" + removed + " &cpending gift(s) from &f" + target.name + "&c."));
        LogUtil.logAdminAction(sender.getName(), "GiftInboxClear", target.name + " count=" + removed);
        return true;
    }

    private boolean handleRemoveGift(CommandSender sender, ResolvedTarget target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> removegift <#>"));
            return true;
        }

        int displayIndex;
        try {
            displayIndex = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid gift number. Use &f/player " + target.name + " gifts &cto list entries."));
            return true;
        }

        List<GiftEntry> gifts = plugin.getGiftManager().listGifts(target.uuid);
        if (gifts.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&7&f" + target.name + " &7has no pending gifts."));
            return true;
        }
        if (displayIndex < 1 || displayIndex > gifts.size()) {
            sender.sendMessage(ChatUtil.color("&cInvalid gift #&f" + displayIndex + "&c. &f" + target.name
                    + " &chas &f" + gifts.size() + " &cpending gift(s)."));
            return true;
        }

        GiftEntry entry = gifts.get(displayIndex - 1);
        String summary = describeGiftBundle(entry);
        if (!plugin.getGiftManager().removeGiftAtYamlIndex(target.uuid, entry.getYamlLineIndex())) {
            sender.sendMessage(ChatUtil.color("&cGift &8#" + displayIndex + " &cwas already removed or changed. List again."));
            return true;
        }
        sender.sendMessage(ChatUtil.color("&cRemoved gift &8#" + displayIndex + " &cfrom &f" + target.name
                + "&c: &7" + summary));
        LogUtil.logAdminAction(sender.getName(), "GiftInboxRemove", target.name + " #" + displayIndex);
        return true;
    }

    private boolean handleInspectGifts(CommandSender sender, ResolvedTarget target) {
        List<GiftEntry> gifts = plugin.getGiftManager().listGifts(target.uuid);
        if (gifts.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&7&f" + target.name + " &7has no pending gifts."));
            if (sender instanceof Player) {
                GiftGUI.openStaffInbox((Player) sender, plugin, target.uuid, target.name);
            }
            return true;
        }

        sender.sendMessage(ChatUtil.color("&d&lGIFTS &8» &f" + target.name + " &7has &d" + gifts.size() + " &7pending gift(s):"));
        for (int i = 0; i < gifts.size(); i++) {
            sender.sendMessage(ChatUtil.color("  &8#" + (i + 1) + " &7" + describeGiftBundle(gifts.get(i))));
        }

        if (sender instanceof Player) {
            GiftGUI.openStaffInbox((Player) sender, plugin, target.uuid, target.name);
            sender.sendMessage(ChatUtil.color("&7Click gifts in the menu to &cremove &7them."));
            LogUtil.logAdminAction(sender.getName(), "GiftInboxInspect", target.name);
        } else {
            sender.sendMessage(ChatUtil.color("&8(An admin must be in-game to open the removal GUI.)"));
        }
        return true;
    }

    private boolean handleInspectAhBin(CommandSender sender, ResolvedTarget target) {
        List<ItemStack> bin = plugin.getAuctionManager().getCollectionBin(target.uuid);
        if (bin.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&7&f" + target.name + " &7has an empty AH collection bin."));
            return true;
        }

        sender.sendMessage(ChatUtil.color("&e&lAH BIN &8» &f" + target.name + " &7has &e" + bin.size() + " &7item(s):"));
        for (int i = 0; i < bin.size(); i++) {
            sender.sendMessage(ChatUtil.color("  &8#" + (i + 1) + " &7" + describeItem(bin.get(i))));
        }

        if (sender instanceof Player) {
            AuctionCommand.openStaffCollectionBin((Player) sender, plugin, target.uuid, target.name);
            LogUtil.logAdminAction(sender.getName(), "AhBinInspect", target.name);
        } else {
            sender.sendMessage(ChatUtil.color("&8(Join in-game to open the read-only GUI.)"));
        }
        return true;
    }

    private boolean handleInspectPending(CommandSender sender, ResolvedTarget target) {
        List<GiftEntry> gifts = plugin.getGiftManager().listGifts(target.uuid);
        List<ItemStack> bin = plugin.getAuctionManager().getCollectionBin(target.uuid);

        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lPENDING STORAGE &8» &f" + target.name));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));

        if (gifts.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&dGifts: &7none"));
        } else {
            sender.sendMessage(ChatUtil.color("&dGifts: &f" + gifts.size() + " &7pending"));
            for (int i = 0; i < gifts.size(); i++) {
                sender.sendMessage(ChatUtil.color("  &8#" + (i + 1) + " &7" + describeGiftBundle(gifts.get(i))));
            }
        }

        if (bin.isEmpty()) {
            sender.sendMessage(ChatUtil.color("&eAH Collection Bin: &7empty"));
        } else {
            sender.sendMessage(ChatUtil.color("&eAH Collection Bin: &f" + bin.size() + " &7item(s)"));
            for (int i = 0; i < bin.size(); i++) {
                sender.sendMessage(ChatUtil.color("  &8#" + (i + 1) + " &7" + describeItem(bin.get(i))));
            }
        }

        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&7GUI: &e/player " + target.name + " gifts &7— click entries to remove"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));

        if (sender instanceof Player) {
            LogUtil.logAdminAction(sender.getName(), "PendingStorageInspect", target.name);
        }
        return true;
    }

    private static String describeGiftBundle(GiftEntry entry) {
        List<String> parts = new ArrayList<>();
        for (ItemStack stack : entry.getContents()) {
            if (stack == null || stack.getType() == org.bukkit.Material.AIR) continue;
            parts.add(describeItem(stack));
        }
        String items;
        if (parts.isEmpty()) {
            items = "(empty bundle)";
        } else {
            items = String.join(", ", parts);
        }
        return "from " + entry.getSenderDisplayName() + " — " + items;
    }

    private static String describeItem(ItemStack stack) {
        if (stack == null || stack.getType() == org.bukkit.Material.AIR) {
            return "air";
        }
        String label;
        if (stack.hasItemMeta()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta.hasDisplayName()) {
                label = ChatColor.stripColor(meta.getDisplayName());
            } else {
                label = stack.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
            }
        } else {
            label = stack.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
        return stack.getAmount() + "x " + label;
    }

    private boolean handleSetLevel(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setlevel <amount>"));
            return true;
        }
        try {
            int level = Integer.parseInt(args[2]);
            if (level < 1) level = 1;
            if (level > 10000) level = 10000;

            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
                return true;
            }

            int targetXp = PlayerData.getTotalXpForLevel(level);
            data.setProfileXp(targetXp);
            plugin.getPlayerDataManager().applyPrestigeAttributes(target);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &alevel to &f" + level +
                    " &8(&f" + targetXp + " XP&8)"));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your profile level was set to &f" + level + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetBpLevel(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setbplevel <tier>"));
            return true;
        }
        try {
            int level = Integer.parseInt(args[2]);
            if (level < 1) level = 1;
            if (level > plugin.getPlayerDataManager().getMaxBattlePassLevel()) {
                level = plugin.getPlayerDataManager().getMaxBattlePassLevel();
            }

            if (plugin.getPlayerDataManager().getData(target) == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
                return true;
            }

            plugin.getPlayerDataManager().setApexLevel(target.getUniqueId(), level);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            int tier = plugin.getPlayerDataManager().getApexLevel(target.getUniqueId());
            int prog = plugin.getPlayerDataManager().getApexXP(target.getUniqueId());
            int req = plugin.getPlayerDataManager().getXPToNextLevel(tier);
            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &aBattle Pass to tier &f" + tier +
                    " &8(&f" + prog + "/" + req + " XP&8)"));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your Battle Pass tier was set to &f" + tier + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetXp(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setxp <amount>"));
            return true;
        }
        try {
            int xp = Integer.parseInt(args[2]);
            if (xp < 0) xp = 0;
            if (xp > 10_000_000) xp = 10_000_000;

            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.getName()));
                return true;
            }

            data.setProfileXp(xp);
            plugin.getPlayerDataManager().applyPrestigeAttributes(target);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            int level = data.getProfileLevel();
            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &aXP to &f" + xp +
                    " &8(&fLevel " + level + "&8)"));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your profile XP was set to &f" + xp + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetBalance(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setbalance <amount>"));
            return true;
        }
        try {
            double amount = Double.parseDouble(args[2]);
            if (amount < 0) amount = 0;

            double current = plugin.getEconomyManager().getBalance(target);
            if (amount > current) {
                plugin.getEconomyManager().deposit(target, amount - current);
            } else if (amount < current) {
                plugin.getEconomyManager().withdraw(target, current - amount);
            }

            sender.sendMessage(ChatUtil.color("&aSet &f" + target.getName() + "'s &abalance to &f$" +
                    String.format("%,.2f", amount)));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your balance was set to &a$" +
                    String.format("%,.2f", amount) + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleAddMoney(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> addmoney <amount>"));
            return true;
        }
        try {
            double amount = Double.parseDouble(args[2]);
            if (amount <= 0) {
                sender.sendMessage(ChatUtil.color("&cAmount must be positive."));
                return true;
            }

            plugin.getEconomyManager().deposit(target, amount);

            sender.sendMessage(ChatUtil.color("&aGave &f" + target.getName() + " &a$" +
                    String.format("%,.2f", amount)));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7You received &a$" +
                    String.format("%,.2f", amount) + "&7."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleTakeMoney(CommandSender sender, Player target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> takemoney <amount>"));
            return true;
        }
        try {
            double amount = Double.parseDouble(args[2]);
            if (amount <= 0) {
                sender.sendMessage(ChatUtil.color("&cAmount must be positive."));
                return true;
            }

            plugin.getEconomyManager().withdraw(target, amount);

            sender.sendMessage(ChatUtil.color("&aTook &f$" + String.format("%,.2f", amount) +
                    " &afrom &f" + target.getName()));
            target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYou lost &f$" +
                    String.format("%,.2f", amount) + "&c."));
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleClearInventory(CommandSender sender, Player target) {
        target.getInventory().clear();
        target.getInventory().setArmorContents(null);
        target.updateInventory();
        sender.sendMessage(ChatUtil.color("&aCleared &f" + target.getName() + "'s &ainventory."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYour inventory was cleared."));
        return true;
    }

    private boolean handleClearEnderChest(CommandSender sender, Player target) {
        PlayerData data = plugin.getPlayerDataManager().getData(target);
        if (data != null) {
            data.setEnderChestData(null);
            plugin.getPlayerDataManager().saveDataDirectly(data);
        }
        sender.sendMessage(ChatUtil.color("&aCleared &f" + target.getName() + "'s &aender chest."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYour ender chest was cleared."));
        return true;
    }

    private boolean handleHeal(CommandSender sender, Player target) {
        target.setHealth(target.getMaxHealth());
        target.setFoodLevel(20);
        target.setSaturation(20f);
        target.setFireTicks(0);
        for (org.bukkit.potion.PotionEffect effect : target.getActivePotionEffects()) {
            target.removePotionEffect(effect.getType());
        }
        if (plugin.getItemManager() != null) {
            plugin.getItemManager().clearStimulantState(target.getUniqueId());
        }
        sender.sendMessage(ChatUtil.color("&aHealed &f" + target.getName() + "&a."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &aYou were healed."));
        return true;
    }

    private boolean handleFeed(CommandSender sender, Player target) {
        target.setFoodLevel(20);
        target.setSaturation(20f);
        sender.sendMessage(ChatUtil.color("&aFed &f" + target.getName() + "&a."));
        target.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &aYou were fed."));
        return true;
    }

    private boolean handleKill(CommandSender sender, Player target) {
        target.setHealth(0);
        sender.sendMessage(ChatUtil.color("&aKilled &f" + target.getName() + "&a."));
        return true;
    }

    private boolean handleSetKills(CommandSender sender, ResolvedTarget target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setkills <amount>"));
            return true;
        }
        try {
            int amount = Math.max(0, Integer.parseInt(args[2]));
            PlayerData data = plugin.getPlayerDataManager().getOrLoadData(target.uuid, target.name);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.name));
                return true;
            }
            data.setKills(amount);
            plugin.getPlayerDataManager().saveDataDirectly(data);

            Player online = Bukkit.getPlayer(target.uuid);
            sender.sendMessage(ChatUtil.color("&aSet &f" + target.name + "'s &akills to &f" + amount));
            if (online != null && online.isOnline()) {
                online.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your kill count was set to &f" + amount + "&7."));
            }
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetDeaths(CommandSender sender, ResolvedTarget target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setdeaths <amount>"));
            return true;
        }
        try {
            int amount = Math.max(0, Integer.parseInt(args[2]));
            PlayerData data = plugin.getPlayerDataManager().getOrLoadData(target.uuid, target.name);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.name));
                return true;
            }
            data.setDeaths(amount);
            plugin.getPlayerDataManager().saveDataDirectly(data);

            Player online = Bukkit.getPlayer(target.uuid);
            sender.sendMessage(ChatUtil.color("&aSet &f" + target.name + "'s &adeaths to &f" + amount));
            if (online != null && online.isOnline()) {
                online.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your death count was set to &f" + amount + "&7."));
            }
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleSetKillstreak(CommandSender sender, ResolvedTarget target, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatUtil.color("&cUsage: /player <target> setkillstreak <amount>"));
            return true;
        }
        try {
            int amount = Math.max(0, Integer.parseInt(args[2]));
            PlayerData data = plugin.getPlayerDataManager().getOrLoadData(target.uuid, target.name);
            if (data == null) {
                sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.name));
                return true;
            }
            data.setCurrentStreak(amount);
            if (amount > data.getBestStreak()) {
                data.setBestStreak(amount);
            }
            plugin.getPlayerDataManager().saveDataDirectly(data);

            Player online = Bukkit.getPlayer(target.uuid);
            sender.sendMessage(ChatUtil.color("&aSet &f" + target.name + "'s &akillstreak to &f" + amount));
            if (online != null && online.isOnline()) {
                online.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &7Your killstreak was set to &f" + amount + "&7."));
            }
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatUtil.color("&cInvalid number."));
        }
        return true;
    }

    private boolean handleResetStats(CommandSender sender, ResolvedTarget target) {
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(target.uuid, target.name);
        if (data == null) {
            sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.name));
            return true;
        }

        data.setKills(0);
        data.setDeaths(0);
        data.setCurrentStreak(0);
        data.setBestStreak(0);
        plugin.getPlayerDataManager().saveDataDirectly(data);

        Player online = Bukkit.getPlayer(target.uuid);
        sender.sendMessage(ChatUtil.color("&aReset &f" + target.name + "'s &aPvP stats."));
        if (online != null && online.isOnline()) {
            online.sendMessage(ChatUtil.color("&8[&6ADMIN&8] &cYour PvP stats were reset."));
        }
        return true;
    }

    private boolean handleInfo(CommandSender sender, ResolvedTarget target) {
        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(target.uuid, target.name);
        if (data == null) {
            sender.sendMessage(ChatUtil.color("&cPlayerData not loaded for &f" + target.name));
            return true;
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(target.uuid);
        double balance = plugin.getEconomyManager().getBalance(offline);
        int profileXp = data.getProfileXp();
        int profileLevel = data.getProfileLevel();
        int kills = data.getKills();
        int deaths = data.getDeaths();
        int streak = data.getCurrentStreak();
        int bestStreak = data.getBestStreak();
        double kd = deaths == 0 ? kills : (double) kills / deaths;
        double dmgBonus = data.getPrestigeDamageBonus();
        double hpBonus = data.getPrestigeHealthBonusHearts();

        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&6&lPLAYER INFO &8» &f" + target.name));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        sender.sendMessage(ChatUtil.color("&7Balance: &a$" + String.format("%,.2f", balance)));
        sender.sendMessage(ChatUtil.color("&7Profile: &fLevel " + profileLevel + " &8(&f" + profileXp + " XP&8)"));
        int bpLevel = plugin.getPlayerDataManager().getApexLevel(target.uuid);
        int bpXp = plugin.getPlayerDataManager().getApexXP(target.uuid);
        int bpReq = plugin.getPlayerDataManager().getXPToNextLevel(bpLevel);
        sender.sendMessage(ChatUtil.color("&7Battle Pass: &6Tier " + bpLevel + " &8(&f" + bpXp + "/" + bpReq + " XP&8)"));
        sender.sendMessage(ChatUtil.color("&7Prestige: &e+" + formatPrestigeStat(dmgBonus) + "% dmg &8| &c+" +
                formatPrestigeStat(hpBonus) + " HP"));
        sender.sendMessage(ChatUtil.color("&7Stats: &c" + kills + " &7kills &8| &7" + deaths + " deaths &8| &e" +
                String.format("%.2f", kd) + " KD"));
        sender.sendMessage(ChatUtil.color("&7Streak: &6" + streak + " &8(&fbest: &6" + bestStreak + "&8)"));
        sender.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        return true;
    }

    private static String formatPrestigeStat(double value) {
        if (value == (long) value) return String.valueOf((long) value);
        return String.format(Locale.US, "%.1f", value);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            String p = args[0].toLowerCase();
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase().startsWith(p)) out.add(pl.getName());
            }
            return out;
        }
        if (args.length == 2) {
            List<String> actions = new ArrayList<String>(java.util.Arrays.asList(
                    "setlevel", "level", "setbplevel", "bplevel", "setpasslevel", "passlevel",
                    "setxp", "xp", "setbalance", "balance", "setbal", "bal",
                    "addmoney", "give", "takemoney", "take",
                    "setkills", "setdeaths", "setkillstreak", "setks", "resetstats",
                    "clearinv", "clearinventory", "clearenderchest", "clearec",
                    "heal", "feed", "kill",
                    "info", "stats",
                    "pending", "storage",
                    "gifts", "giftinbox", "cleargifts", "cleargiftinbox", "cleargift",
                    "removegift", "deletegift",
                    "ahbin", "collectionbin", "bin",
                    "clearall", "cleareverything", "wipe", "clearstorage"));
            String p = args[1].toLowerCase();
            List<String> out = new ArrayList<String>();
            for (String a : actions) {
                if (a.startsWith(p)) out.add(a);
            }
            return out;
        }
        if (args.length == 3) {
            String action = args[1].toLowerCase();
            if (action.equals("clearall") || action.equals("cleareverything") || action.equals("wipe") || action.equals("clearstorage")) {
                List<String> out = new ArrayList<String>();
                String p = args[2].toLowerCase();
                if ("confirm".startsWith(p)) out.add("confirm");
                return out;
            }
        }
        return Collections.emptyList();
    }
}
