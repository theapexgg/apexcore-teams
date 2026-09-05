package gg.theapex.core.tournament;

import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

public final class TournamentMessages {

    public static final String PREFIX = "&6&lTOURNAMENT &8» ";

    private TournamentMessages() {}

    public static String prefix(String body) {
        return ChatUtil.color(PREFIX + body);
    }

    public static void send(Player p, String body) {
        p.sendMessage(prefix(body));
    }

    public static void send(CommandSender sender, String body) {
        sender.sendMessage(prefix(body));
    }

    public static void error(Player p, String body) {
        p.sendMessage(ChatUtil.color("&c&l! &7" + body));
    }

    public static void announceHost(String modeStr, String kitName, int maxTeams,
                                    List<String> prizeBodyLines, boolean teamMode) {
        ApexTheme.announceTournamentRegistration(modeStr, kitName, maxTeams, prizeBodyLines, teamMode);
    }

    public static void announceChampion(String teamName, List<String> prizeBodyLines) {
        ApexTheme.announceTournamentChampion(teamName, prizeBodyLines);
    }
}
