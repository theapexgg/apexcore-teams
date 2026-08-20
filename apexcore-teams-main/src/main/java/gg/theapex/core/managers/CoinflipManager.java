package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.CoinflipGame;
import gg.theapex.core.gui.CoinflipGUI;
import gg.theapex.core.gui.CoinflipRollGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class CoinflipManager {

    private final ApexCore plugin;
    private final List<CoinflipGame> activeGames = new ArrayList<>();
    // Track active rolls to safely resolve them on server crash/restart
    private final Set<CoinflipRollGUI> activeRolls = ConcurrentHashMap.newKeySet();

    public CoinflipManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public List<CoinflipGame> getActiveGames() {
        return activeGames;
    }

    public void registerRoll(CoinflipRollGUI gui) { activeRolls.add(gui); }
    public void unregisterRoll(CoinflipRollGUI gui) { activeRolls.remove(gui); }

    public void disable() {
        // 1. Force-finish any currently spinning games to ensure payouts
        for (CoinflipRollGUI roll : activeRolls) {
            roll.forceFinish();
        }
        activeRolls.clear();

        // 2. Refund pending games
        if (activeGames.isEmpty()) return;
        plugin.getLogger().info("Refunding " + activeGames.size() + " active coinflips...");
        Iterator<CoinflipGame> it = activeGames.iterator();
        while (it.hasNext()) {
            CoinflipGame game = it.next();
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
            it.remove();
        }
    }

    public void createGame(Player player, double amount, boolean heads) {
        if (!Double.isFinite(amount) || amount <= 0 || amount > 10_000_000D) {
            player.sendMessage(ChatColor.RED + "Invalid amount.");
            return;
        }

        if (activeGames.stream().anyMatch(g -> g.getCreator().equals(player.getUniqueId()))) {
            player.sendMessage(ChatColor.RED + "You already have an active bet!");
            return;
        }

        if (!plugin.getEconomyManager().has(player, amount)) {
            player.sendMessage(ChatColor.RED + "Insufficient funds!");
            return;
        }

        plugin.getEconomyManager().withdraw(player, amount);
        CoinflipGame game = new CoinflipGame(player, amount, heads);
        activeGames.add(game);

        player.sendMessage(ChatColor.GREEN + "Coinflip created for $" + String.format("%,.0f", amount));

        if (amount >= 10000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&6&lHIGH ROLLER! &e" + player.getName() + " &7created a &a$" + String.format("%,.0f", amount) + " &7coinflip!"));
        }

        refreshAllGUIs();
    }

    public void joinGame(Player challenger, CoinflipGame game) {
        // Creator cancelling their own listing — must run BEFORE activeGames.remove,
        // otherwise cancelGame's remove fails and no refund happens.
        if (game.getCreator().equals(challenger.getUniqueId())) {
            cancelGame(game);
            return;
        }

        // ATOMIC LOCK: Remove first to prevent auto-clicker double-withdraws.
        if (!activeGames.remove(game)) return;

        if (!plugin.getEconomyManager().has(challenger, game.getAmount())) {
            challenger.sendMessage(ChatColor.RED + "Insufficient funds!");
            activeGames.add(game); // Rollback state
            return;
        }

        Player creator = Bukkit.getPlayer(game.getCreator());
        if (creator == null || !creator.isOnline()) {
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
            challenger.sendMessage(ChatColor.RED + "Creator went offline. Game cancelled.");
            return;
        }

        plugin.getEconomyManager().withdraw(challenger, game.getAmount());

        CoinflipRollGUI roll = new CoinflipRollGUI(plugin, game, challenger);
        registerRoll(roll);
        roll.start();

        refreshAllGUIs();
    }

    public void cancelGame(CoinflipGame game) {
        if (!activeGames.remove(game)) return;

        plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());

        Player p = Bukkit.getPlayer(game.getCreator());
        if (p != null) p.sendMessage(ChatColor.YELLOW + "Coinflip cancelled. Refunded $" + String.format("%,.0f", game.getAmount()));

        refreshAllGUIs();
    }

    private void refreshAllGUIs() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory() != null && p.getOpenInventory().getTopInventory() != null) {
                // EXPLOIT FIX: Check InventoryHolder instead of title (prevents renamed anvil exploit)
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof CoinflipGUI) {
                    CoinflipGUI holder = (CoinflipGUI) p.getOpenInventory().getTopInventory().getHolder();
                    holder.updateContents(p.getOpenInventory().getTopInventory(), p);
                }
            }
        }
    }
}
