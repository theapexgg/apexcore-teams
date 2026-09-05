package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.AwardedBalanceEntry;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * /ac  (/apexcoins / /gc / /payout)
 *
 * Player: opens informational GUI
 * Admin (apex.admin.ac):
 *   /ac set <player> <amount>
 *   /ac add <player> <amount>
 *   /ac grant-voucher <player> <label> <usd> <source>
 *   /ac give-payout-token <player> <usd>  — adds an award row in /ac + Paper token in inventory
 */
public class ApexCoinsCommand implements CommandExecutor, Listener, TabCompleter {

    private static final String TITLE = "§6§lApex Coins  §8— §e/ac";
    private final ApexCore plugin;

    public ApexCoinsCommand(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            if (args.length >= 3 && sender.hasPermission("apex.admin.ac")) {
                return handleAdmin(sender, args);
            }
            sender.sendMessage(ChatUtil.color("&cPlayers only, or use admin sub-commands."));
            return true;
        }

        Player p = (Player) sender;

        if (args.length > 0 && p.hasPermission("apex.admin.ac")) {
            return handleAdmin(sender, args);
        }

        openGUI(p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("apex.admin.ac")) return Collections.emptyList();
        if (args.length == 1) {
            return filter(args[0], Arrays.asList("set", "add", "grant-voucher", "give-payout-token"));
        }
        if (args.length == 2) {
            return matchPlayers(args[1]);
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

    // ── Admin sub-commands ──────────────────────────────────────────────────

    private boolean handleAdmin(CommandSender sender, String[] args) {
        String sub = args[0].toLowerCase();

        if (sub.equals("set") || sub.equals("add")) {
            if (args.length < 3) {
                sender.sendMessage(ChatUtil.color("&cUsage: /ac " + sub + " <player> <amount>"));
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { sender.sendMessage(ChatUtil.color("&cPlayer not found.")); return true; }
            int amount;
            try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException e) {
                sender.sendMessage(ChatUtil.color("&cInvalid number.")); return true;
            }
            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) { sender.sendMessage(ChatUtil.color("&cPlayer data unavailable.")); return true; }
            if (sub.equals("set")) data.setApexCoins(amount);
            else data.addApexCoins(amount);
            plugin.getPlayerDataManager().saveData(target.getUniqueId());
            sender.sendMessage(ChatUtil.color("&a" + target.getName() + "'s AC balance is now &6" + data.getApexCoins() + " AC"));
            target.sendMessage(ChatUtil.color("&6&lAPEX COINS &8» &7Your balance was updated to &6" + data.getApexCoins() + " AC&7 by staff."));
            return true;
        }

        if (sub.equals("grant-voucher")) {
            if (args.length < 5) {
                sender.sendMessage(ChatUtil.color("&cUsage: /ac grant-voucher <player> <label> <usd> <source>"));
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { sender.sendMessage(ChatUtil.color("&cPlayer not found.")); return true; }
            String label  = args[2];
            double usd;
            try { usd = Double.parseDouble(args[3]); } catch (NumberFormatException e) {
                sender.sendMessage(ChatUtil.color("&cInvalid USD amount.")); return true;
            }
            String source = args.length > 4 ? args[4] : "staff";
            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) { sender.sendMessage(ChatUtil.color("&cPlayer data unavailable.")); return true; }
            data.addAwardedBalance(new AwardedBalanceEntry(label, usd, System.currentTimeMillis(), source));
            plugin.getPlayerDataManager().saveData(target.getUniqueId());
            sender.sendMessage(ChatUtil.color("&aGranted &6$" + (int) usd + " &a(" + label + ") &ato " + target.getName()));
            target.sendMessage(ChatUtil.color("&6&lAPEX COINS &8» &7A &6$" + (int) usd + " &7award (" + label + ") has been added to your balance!"));
            return true;
        }

        if (sub.equals("give-payout-token")) {
            if (args.length < 3) {
                sender.sendMessage(ChatUtil.color("&cUsage: /ac give-payout-token <player> <usd>"));
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { sender.sendMessage(ChatUtil.color("&cPlayer not found.")); return true; }
            int usd;
            try { usd = Integer.parseInt(args[2]); } catch (NumberFormatException e) {
                sender.sendMessage(ChatUtil.color("&cInvalid USD amount.")); return true;
            }
            PlayerData data = plugin.getPlayerDataManager().getData(target);
            if (data == null) { sender.sendMessage(ChatUtil.color("&cPlayer data unavailable.")); return true; }
            String label = "Payout Token (" + usd + " USD)";
            data.addAwardedBalance(new AwardedBalanceEntry(label, usd, System.currentTimeMillis(), "staff-payout-token"));
            plugin.getPlayerDataManager().saveData(target.getUniqueId());

            ItemStack token = buildPayoutToken(usd);
            Map<Integer, ItemStack> overflow = target.getInventory().addItem(token);
            for (ItemStack drop : overflow.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), drop);
            }

            sender.sendMessage(ChatUtil.color("&aRecorded &6" + label + " &afor &f" + target.getName()
                    + " &8(&7/ac menu + inventory paper&8)"));
            if (!overflow.isEmpty()) {
                sender.sendMessage(ChatUtil.color("&eTheir inventory was full; excess dropped at their feet."));
            }
            target.sendMessage(ChatUtil.color("&6&lAPEX COINS &8» &7" + label + " &7was added to your &f/ac &7award list."));
            target.sendMessage(ChatUtil.color("&7Check your &finventory &7for the &6Payout Token &7paper &8(if space available)&7."));
            return true;
        }

        sender.sendMessage(ChatUtil.color("&cUnknown sub-command. Available: set, add, grant-voucher, give-payout-token"));
        return true;
    }

    // ── GUI ─────────────────────────────────────────────────────────────────

    public void openGUI(Player p) {
        PlayerData data = plugin.getPlayerDataManager().getData(p);
        if (data == null) {
            p.sendMessage(ChatUtil.color("&cYour player data could not be loaded."));
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 36, TITLE);

        // Fill border
        ItemStack glass = buildGlass((short) 7);
        for (int i = 0; i < 36; i++) inv.setItem(i, glass);

        // Header: balance info (slot 4)
        int coins = data.getApexCoins();
        ItemStack balanceIcon = buildItem(Material.GOLD_INGOT, "&6&lYour Apex Coins", Arrays.asList(
                "",
                "&7Balance: &6&l" + coins + " AC",
                "&8(1 AC = 1 USD)",
                "",
                "&7Open a Discord ticket to request",
                "&7a payout when ready.",
                "",
                "&8Awards below are your &fprize history&8;",
                "&8physical tokens are &fPaper &8in your bag."
        ));
        inv.setItem(4, balanceIcon);

        // Rate info (slot 13)
        ItemStack rateIcon = buildItem(Material.PAPER, "&e&l1 AC = 1 USD", Arrays.asList(
                "",
                "&7Apex Coins represent real-money",
                "&7prizes awarded by staff.",
                "",
                "&7Prizes include gift cards,",
                "&7store credit, and vouchers."
        ));
        inv.setItem(13, rateIcon);

        // Awarded balances list (slots 19–25)
        List<AwardedBalanceEntry> awards = data.getAwardedBalances();
        int maxShow = 7;
        for (int i = 0; i < Math.min(maxShow, awards.size()); i++) {
            AwardedBalanceEntry entry = awards.get(awards.size() - 1 - i); // newest first
            String date = new SimpleDateFormat("MMM dd, yyyy").format(new Date(entry.getGrantedAt()));
            ItemStack icon = buildItem(Material.MAP, "&a" + entry.getLabel(), Arrays.asList(
                    "",
                    "&7Value: &6$" + String.format("%.0f", entry.getUsdValue()),
                    "&7Source: &f" + entry.getSource(),
                    "&7Date: &e" + date
            ));
            inv.setItem(19 + i, icon);
        }
        if (awards.isEmpty()) {
            ItemStack none = buildItem(Material.BARRIER, "&7No Awarded Balances", Arrays.asList(
                    "",
                    "&7You haven't received any",
                    "&7prizes yet."
            ));
            inv.setItem(22, none);
        } else if (awards.size() > maxShow) {
            ItemStack more = buildItem(Material.BOOK, "&7+" + (awards.size() - maxShow) + " more", Arrays.asList(
                    "&8Contact staff for full history."
            ));
            inv.setItem(26, more);
        }

        // Payout instructions (slot 31)
        ItemStack payoutInfo = buildItem(Material.SIGN, "&b&lHow to Payout", Arrays.asList(
                "",
                "&71. Open a Discord ticket.",
                "&72. Show this &f/ac &7screen &8+ &7any &6Payout Token",
                "&7   &8(&7gold-name &fPaper &7in your inventory&8)",
                "&73. Staff will verify & process.",
                "",
                "&7Minimum payout: &61 AC"
        ));
        inv.setItem(31, payoutInfo);

        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTitle().equals(TITLE)) {
            e.setCancelled(true);
        }
    }

    // ── Item builders ───────────────────────────────────────────────────────

    private ItemStack buildItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> coloredLore = new ArrayList<>();
        for (String l : lore) coloredLore.add(ChatUtil.color(l));
        meta.setLore(coloredLore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildGlass(short data) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        return glass;
    }

    public static ItemStack buildPayoutToken(int usdAmount) {
        ItemStack token = new ItemStack(Material.PAPER);
        ItemMeta meta = token.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Payout Token (" + usdAmount + " USD)");
        meta.setLore(Arrays.asList(
                "",
                ChatColor.GRAY + "This token represents a $" + usdAmount,
                ChatColor.GRAY + "USD payout from Apex.",
                "",
                ChatColor.YELLOW + "Open a Discord ticket to redeem.",
                "",
                ChatColor.DARK_GRAY + "Staff-issued — non-tradeable."
        ));
        token.setItemMeta(meta);
        return token;
    }
}
