package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import gg.theapex.core.gui.RPSGameGUI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public class RPSManager {

    private final ApexCore plugin;
    // FIX: CopyOnWriteArrayList prevents synchronized blocks + safe for concurrent iteration
    // Games waiting in the menu
    private final List<RPSGame> activeGames = new java.util.concurrent.CopyOnWriteArrayList<>();
    // Games currently being played (GUI open)
    private final List<RPSGameGUI> runningGames = new java.util.concurrent.CopyOnWriteArrayList<>();

    public RPSManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    /* -------------------------------------------------------------------------
       SHUTDOWN LOGIC (CRITICAL FOR DATA SAFETY)
       ------------------------------------------------------------------------- */
    public void shutdown() {
        // 1. Refund all waiting games (CopyOnWriteArrayList is safe to iterate)
        for (RPSGame game : activeGames) {
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
        }
        activeGames.clear();

        // 2. Force refund all active games (CopyOnWriteArrayList snapshot prevents CME)
        for (RPSGameGUI gui : runningGames) {
            gui.forceRefund();
        }
        runningGames.clear();
    }

    /* -------------------------------------------------------------------------
       GAME MANAGEMENT
       ------------------------------------------------------------------------- */

    public List<RPSGame> getActiveGames() {
        return activeGames;
    }

    public void registerRunningGame(RPSGameGUI gui) {
        runningGames.add(gui);
    }

    public void unregisterRunningGame(RPSGameGUI gui) {
        runningGames.remove(gui);
    }

    public RPSGameGUI getRunningGameFor(Player player) {
        UUID id = player.getUniqueId();
        for (RPSGameGUI gui : runningGames) {
            if (gui.isParticipant(id)) return gui;
        }
        return null;
    }

    public void createGame(Player player, double amount) {
        if (!Double.isFinite(amount) || amount <= 0) {
            player.sendMessage(ChatColor.RED + "Invalid amount.");
            return;
        }

        for (RPSGame g : activeGames) {
            if (g.getCreator().equals(player.getUniqueId())) {
                player.sendMessage(ChatColor.RED + "You already have an active RPS game! Type /rps cancel.");
                return;
            }
        }

        if (!plugin.getEconomyManager().has(player, amount)) {
            player.sendMessage(ChatColor.RED + "Insufficient funds.");
            return;
        }

        plugin.getEconomyManager().withdraw(player, amount);
        activeGames.add(new RPSGame(player, amount));
        player.sendMessage(ChatColor.GREEN + "Created RPS Game for $" + String.format("%,.0f", amount));

        if (amount >= 5000) {
            Bukkit.broadcastMessage(ChatColor.translateAlternateColorCodes('&',
                    "&b&lRPS &8» &b" + player.getName() + " &7started a high-stakes game of &b$" + String.format("%,.0f", amount) + "&7!"));
        }
    }

    public void joinGame(Player challenger, RPSGame game) {
        // Self-cancel must run before remove, otherwise cancelGame cannot find the listing.
        if (game.getCreator().equals(challenger.getUniqueId())) {
            cancelGame(game);
            return;
        }

        if (!activeGames.remove(game)) {
            challenger.sendMessage(ChatColor.RED + "Game no longer exists (someone else took it or it was cancelled).");
            return;
        }

        Player creator = Bukkit.getPlayer(game.getCreator());
        if (creator == null || !creator.isOnline()) {
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
            challenger.sendMessage(ChatColor.RED + "Creator went offline. Game cancelled.");
            return;
        }

        if (!plugin.getEconomyManager().has(challenger, game.getAmount())) {
            challenger.sendMessage(ChatColor.RED + "Insufficient funds.");
            activeGames.add(game);
            return;
        }

        plugin.getEconomyManager().withdraw(challenger, game.getAmount());

        RPSGameGUI gui = new RPSGameGUI(plugin, game, challenger);
        gui.startGame();
    }

    public void cancelGame(Player player) {
        RPSGame target = null;
        for (RPSGame g : activeGames) {
            if (g.getCreator().equals(player.getUniqueId())) {
                target = g;
                break;
            }
        }

        if (target != null) {
            cancelGame(target);
        } else {
            player.sendMessage(ChatColor.RED + "No active game found.");
        }
    }

    public void cancelGame(RPSGame game) {
        if (!activeGames.remove(game)) return;

        plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());

        Player creator = Bukkit.getPlayer(game.getCreator());
        if (creator != null) {
            creator.sendMessage(ChatColor.GREEN + "RPS Cancelled. Money refunded.");
        }
    }
}
