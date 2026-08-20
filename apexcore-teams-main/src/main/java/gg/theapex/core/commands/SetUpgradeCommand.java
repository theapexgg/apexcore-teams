package gg.theapex.core.commands;

import gg.theapex.core.gui.SetUpgradeGUI;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class SetUpgradeCommand implements CommandExecutor {

    private final SetUpgradeGUI gui;

    public SetUpgradeCommand(SetUpgradeGUI gui) {
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) return true;
        gui.open((Player) sender);
        return true;
    }
}
