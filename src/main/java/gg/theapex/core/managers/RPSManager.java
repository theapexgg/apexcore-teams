package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.RPSGame;
import gg.theapex.core.gui.RPSGameGUI;
import gg.theapex.core.gui.RPSMenuGUI;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public class RPSManager {

    private final ApexCore plugin;
    // CopyOnWriteArrayList: safe concurrent iteration without synchronized blocks
    private final List<RPSGame> activeGames = new java.util.concurrent.CopyOnWriteArrayList<RPSGame>();
    private final List<RPSGameGUI> runningGames = new java.util.concurrent.CopyOnWriteArrayList<RPSGameGUI>();

    public RPSManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        for (RPSGame game : activeGames) {
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
        }
        activeGames.clear();

        for (RPSGameGUI gui : runningGames) {
            gui.forceRefund();
        }
        runningGames.clear();
    }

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
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cInvalid amount."));
            return;
        }

        for (RPSGame g : activeGames) {
            if (g.getCreator().equals(player.getUniqueId())) {
                player.sendMessage(ChatUtil.channel("RPS")
                        + ChatUtil.color("&cYou already have an open wager. Cancel it or &f/rps cancel&c."));
                return;
            }
        }

        if (!plugin.getEconomyManager().has(player, amount)) {
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cInsufficient funds."));
            return;
        }

        plugin.getEconomyManager().withdraw(player, amount);
        activeGames.add(new RPSGame(player, amount));
        player.sendMessage(ChatUtil.channel("RPS")
                + ChatUtil.color("&7Created wager for &a$" + String.format("%,.0f", amount) + "&7."));

        if (amount >= 5000) {
            Bukkit.broadcastMessage(ChatUtil.color(
                    "&d&lRPS &8» &b" + player.getName()
                            + " &7started a high-stakes game of &b$"
                            + String.format("%,.0f", amount) + "&7!"));
        }

        refreshAllGUIs();
    }

    public void joinGame(Player challenger, RPSGame game) {
        if (game.getCreator().equals(challenger.getUniqueId())) {
            cancelGame(game);
            return;
        }

        if (!activeGames.remove(game)) {
            challenger.sendMessage(ChatUtil.channel("RPS")
                    + ChatUtil.color("&cThat game is gone (taken or cancelled)."));
            return;
        }

        Player creator = Bukkit.getPlayer(game.getCreator());
        if (creator == null || !creator.isOnline()) {
            plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());
            challenger.sendMessage(ChatUtil.channel("RPS")
                    + ChatUtil.color("&cCreator went offline. Game cancelled."));
            refreshAllGUIs();
            return;
        }

        if (!plugin.getEconomyManager().has(challenger, game.getAmount())) {
            challenger.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cInsufficient funds."));
            activeGames.add(game);
            return;
        }

        plugin.getEconomyManager().withdraw(challenger, game.getAmount());

        RPSGameGUI gui = new RPSGameGUI(plugin, game, challenger);
        gui.startGame();
        refreshAllGUIs();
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
            player.sendMessage(ChatUtil.channel("RPS") + ChatUtil.color("&cNo open wager found."));
        }
    }

    public void cancelGame(RPSGame game) {
        if (!activeGames.remove(game)) return;

        plugin.getEconomyManager().deposit(Bukkit.getOfflinePlayer(game.getCreator()), game.getAmount());

        Player creator = Bukkit.getPlayer(game.getCreator());
        if (creator != null) {
            creator.sendMessage(ChatUtil.channel("RPS")
                    + ChatUtil.color("&7Wager cancelled. &a$"
                    + String.format("%,.0f", game.getAmount()) + " &7refunded."));
        }

        refreshAllGUIs();
    }

    public void refreshAllGUIs() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory() == null || p.getOpenInventory().getTopInventory() == null) continue;
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof RPSMenuGUI) {
                RPSMenuGUI holder = (RPSMenuGUI) p.getOpenInventory().getTopInventory().getHolder();
                holder.updateContents(p.getOpenInventory().getTopInventory(), p);
            }
        }
    }
}
