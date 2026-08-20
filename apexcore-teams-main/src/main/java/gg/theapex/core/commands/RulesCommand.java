package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import gg.theapex.core.gui.RulesGUI;
import gg.theapex.core.managers.RulesManager;
import gg.theapex.core.managers.RulesManager.RuleSection;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * /rules [section-id] — network rules hub or chat output for a section.
 */
public class RulesCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final RulesGUI rulesGUI;

    public RulesCommand(ApexCore plugin, RulesGUI rulesGUI) {
        this.plugin = plugin;
        this.rulesGUI = rulesGUI;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        RulesManager rules = plugin.getRulesManager();

        if (!(sender instanceof Player)) {
            if (args.length > 0) {
                printSectionChat(sender, rules, args[0]);
            } else {
                sender.sendMessage(ChatUtil.color("&cPlayers only for the GUI. Use &e/rules <section>&c from console."));
            }
            return true;
        }

        Player player = (Player) sender;
        if (args.length == 0) {
            rulesGUI.openHub(player);
            return true;
        }

        String sectionId = args[0].toLowerCase();
        RuleSection section = rules.getSection(sectionId);
        if (section == null) {
            player.sendMessage(ChatUtil.color("&cUnknown section &f" + args[0] + "&c."));
            player.sendMessage(ChatUtil.color("&7Use &e/rules &7without arguments for the menu."));
            return true;
        }

        if (args.length > 1 && "gui".equalsIgnoreCase(args[1])) {
            rulesGUI.openSection(player, sectionId, 0);
            return true;
        }

        printSectionChat(player, rules, sectionId);
        player.sendMessage(ChatUtil.color("&7Tip: &e/rules " + sectionId + " gui &7opens the in-game viewer."));
        return true;
    }

    private void printSectionChat(CommandSender sender, RulesManager rules, String sectionId) {
        RuleSection section = rules.getSection(sectionId);
        if (section == null) {
            sender.sendMessage(ChatUtil.color("&cUnknown rules section: &f" + sectionId));
            return;
        }

        sender.sendMessage(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        sender.sendMessage(ChatUtil.color(section.getTitle()));
        sender.sendMessage("");
        for (String line : section.getLines()) {
            if (line == null || line.trim().isEmpty()) {
                sender.sendMessage("");
            } else {
                sender.sendMessage(ChatUtil.color(line));
            }
        }
        sender.sendMessage(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
    }
}
