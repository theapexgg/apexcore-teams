package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class PayCommand implements CommandExecutor, Listener, TabCompleter {

    private static final double MIN_PAY = 1.0;
    private static final double MAX_PAY = 10_000_000.0;
    private static final double STAFF_ALERT_THRESHOLD = 10_000.0;
    private static final long COOLDOWN_MS = 3_000L;

    private final ApexCore plugin;

    // UUID -> [targetName (String), amount (Double)]
    private final Map<UUID, Object[]> awaitingConfirm = new HashMap<>();
    private final Map<UUID, Long> lastPayTime = new HashMap<>();

    public PayCommand(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        Player p = (Player) sender;

        if (args.length < 2) {
            p.sendMessage(ChatUtil.color("&cUsage: /pay <player> <amount>"));
            return true;
        }

        if (plugin.getCombatManager().isTagged(p)) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cYou cannot pay while in combat."));
            return true;
        }

        long now = System.currentTimeMillis();
        Long lastPay = lastPayTime.get(p.getUniqueId());
        if (lastPay != null && (now - lastPay) < COOLDOWN_MS) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&7Please wait a moment before paying again."));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&c" + args[0] + " &7is not online."));
            return true;
        }

        if (target.equals(p)) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&7You cannot pay yourself."));
            return true;
        }

        double amount;
        try {
            amount = Double.parseDouble(args[1].replace(",", ""));
        } catch (NumberFormatException e) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cInvalid amount. Usage: /pay <player> <amount>"));
            return true;
        }

        if (!Double.isFinite(amount)) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cInvalid amount."));
            return true;
        }

        if (amount < MIN_PAY) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cMinimum payment is &f$1.00&c."));
            return true;
        }
        if (amount > MAX_PAY) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cMaximum payment is &f$" + String.format("%,.0f", MAX_PAY) + "&c."));
            return true;
        }

        double balance = plugin.getEconomyManager().getBalance(p);
        if (balance < amount) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cInsufficient funds. &7Balance: &a$" + String.format("%,.2f", balance)));
            return true;
        }

        awaitingConfirm.put(p.getUniqueId(), new Object[]{target.getName(), amount});

        String fmt = String.format("%,.2f", amount);
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        p.sendMessage(ChatUtil.color("  &6&lPAYMENT &7confirmation"));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("  &7Recipient &8» &f" + target.getName()));
        p.sendMessage(ChatUtil.color("  &7Amount    &8» &a$" + fmt));
        p.sendMessage(ChatUtil.color("  &7Balance   &8» &a$" + String.format("%,.2f", balance)));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("  &eType &fconfirm &eor &fcancel &ein chat."));
        p.sendMessage(ChatUtil.color("&8&m━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        return true;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        Object[] pending = awaitingConfirm.get(p.getUniqueId());
        if (pending == null) return;

        e.setCancelled(true);
        String input = e.getMessage().trim().toLowerCase();

        if (input.equals("cancel")) {
            awaitingConfirm.remove(p.getUniqueId());
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cPayment cancelled."));
            return;
        }

        if (!input.equals("confirm")) {
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&7Type &fconfirm &7or &fcancel&7."));
            return;
        }

        String targetName = (String) pending[0];
        double amount = (double) pending[1];
        awaitingConfirm.remove(p.getUniqueId());

        Bukkit.getScheduler().runTask(plugin, () -> {
            Player target = Bukkit.getPlayer(targetName);
            if (target == null) {
                p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&f" + targetName + " &7has gone offline."));
                return;
            }

            double balance = plugin.getEconomyManager().getBalance(p);
            if (balance < amount) {
                p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cInsufficient funds."));
                return;
            }

            // Only credit the recipient if the withdrawal actually succeeded — never
            // assume success from a balance check made moments earlier.
            if (!plugin.getEconomyManager().withdraw(p, amount)) {
                p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&cPayment failed. Please try again."));
                return;
            }
            plugin.getEconomyManager().deposit(target, amount, false);
            lastPayTime.put(p.getUniqueId(), System.currentTimeMillis());

            String fmt = String.format("%,.2f", amount);
            p.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&7You paid &f" + target.getName() + " &a$" + fmt + "&7."));
            target.sendMessage(ChatUtil.channel("PAY") + ChatUtil.color("&f" + p.getName() + " &7sent you &a$" + fmt + "&7."));
            target.playSound(target.getLocation(), Sound.NOTE_PLING, 0.8f, 1.4f);

            // Alert staff on large transfers
            if (amount >= STAFF_ALERT_THRESHOLD) {
                String alert = ChatUtil.channel("PAY") + ChatUtil.color("&cLarge transfer &8| &f" + p.getName()
                        + " &8→ &f" + target.getName()
                        + " &8| &a$" + fmt);
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.hasPermission("apex.staff")) {
                        online.sendMessage(alert);
                    }
                }
                Bukkit.getConsoleSender().sendMessage(alert);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        awaitingConfirm.remove(e.getPlayer().getUniqueId());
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
        return Collections.emptyList();
    }
}
