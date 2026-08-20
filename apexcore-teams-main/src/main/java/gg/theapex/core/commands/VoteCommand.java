package gg.theapex.core.commands;

import gg.theapex.core.ApexCore;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;

public class VoteCommand implements CommandExecutor {

    private final ApexCore plugin;
    private final BaseComponent[] cachedVoteMenu;

    public VoteCommand(ApexCore plugin) {
        this.plugin = plugin;
        this.cachedVoteMenu = buildVoteMenu();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        Player player = (Player) sender;

        if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',
                    "&b&lVOTE &8» &cYou cannot open the vote menu while in combat!"));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("links")) {
            // Fallback text menu for players who prefer clickable chat rows.
            player.spigot().sendMessage(cachedVoteMenu);
            return true;
        }

        plugin.getVoteGUI().open(player);
        return true;
    }

    /**
     * Constructs the interactive Chat-GUI utilizing TextComponent base aggregation
     * to ensure strict 1.8.8 BungeeChat API compatibility.
     */
    private BaseComponent[] buildVoteMenu() {
        TextComponent root = new TextComponent("");

        root.addExtra(new TextComponent("\n"));

        // Header
        for (BaseComponent comp : TextComponent.fromLegacyText(center("&7&lVoting links"))) {
            root.addExtra(comp);
        }
        root.addExtra(new TextComponent("\n\n"));

        // Interactive Links
        int index = 1;
        for (String link : plugin.getVoteManager().getVoteLinks()) {
            root.addExtra(createVoteLink("Vote #" + index, link));
            root.addExtra(new TextComponent("\n"));
            index++;
        }
        root.addExtra(new TextComponent("\n"));

        // Monthly Goal Indicator
        for (BaseComponent comp : TextComponent.fromLegacyText(center("&6&lMonthly rewards"))) {
            root.addExtra(comp);
        }
        root.addExtra(new TextComponent("\n"));
        for (BaseComponent comp : TextComponent.fromLegacyText(center("&7Top 3 voters this month receives &a&l$10 Store Credit&7!"))) {
            root.addExtra(comp);
        }
        root.addExtra(new TextComponent("\n"));

        return new BaseComponent[]{ root };
    }

    /**
     * Generates a single clickable row, applying events to all segments to
     * prevent dead clicking zones caused by color-code splits.
     */
    private TextComponent createVoteLink(String siteName, String url) {
        TextComponent row = new TextComponent("");

        String text = ChatColor.translateAlternateColorCodes('&', "      &8» &e" + siteName + " &7(Click to open)");
        BaseComponent[] parts = TextComponent.fromLegacyText(text);

        ClickEvent clickEvent = new ClickEvent(ClickEvent.Action.OPEN_URL, url);
        HoverEvent hoverEvent = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                TextComponent.fromLegacyText(ChatColor.GREEN + "Click to vote on " + siteName + "\n"
                        + ChatColor.GRAY + url));

        for (BaseComponent part : parts) {
            part.setClickEvent(clickEvent);
            part.setHoverEvent(hoverEvent);
            row.addExtra(part);
        }

        return row;
    }

    /**
     * Centers text utilizing optimized JDK 8 intrinsics.
     */
    private String center(String message) {
        message = ChatColor.translateAlternateColorCodes('&', message);
        int maxWidth = 64;
        int stringLength = ChatColor.stripColor(message).length();
        int spaces = Math.max(0, (maxWidth - stringLength) / 2);

        if (spaces == 0) return message;

        char[] spaceChars = new char[spaces];
        Arrays.fill(spaceChars, ' ');

        return new String(spaceChars) + message;
    }
}
