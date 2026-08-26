package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.Accolade;
import gg.theapex.core.clans.TeamUpgrade;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.ChatUtil;

/**
 * Tiny auto-award layer for team accolades. Display-only for now (chat +
 * {@code /team info}); later surfaces on the web.
 */
public class AccoladeManager {

    private final ApexCore plugin;

    public AccoladeManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean award(Clan clan, Accolade accolade) {
        if (clan == null || accolade == null) return false;
        if (!clan.addAccolade(accolade.getId())) return false;
        if (plugin.getClanManager() != null) {
            plugin.getClanManager().saveClan(clan);
        }
        if (plugin.getConfig().getBoolean("accolades.notify-on-earn", true)) {
            clan.broadcast(ChatUtil.color("&6&l✦ &7Accolade unlocked: &e" + accolade.getDisplayName()));
        }
        return true;
    }

    public void onUpgradePurchased(Clan clan, TeamUpgrade upgrade) {
        if (clan == null) return;
        award(clan, Accolade.TOKEN_SPENDER);

        boolean outpostDone = true;
        boolean teamDone = true;
        boolean yieldDone = true;
        for (TeamUpgrade u : TeamUpgrade.values()) {
            if (!clan.hasUpgrade(u)) {
                if (u.getBranch() == TeamUpgrade.Branch.OUTPOST) outpostDone = false;
                if (u.getBranch() == TeamUpgrade.Branch.TEAM) teamDone = false;
                if (u.getBranch() == TeamUpgrade.Branch.YIELD) yieldDone = false;
            }
        }
        if (outpostDone) award(clan, Accolade.OUTPOST_BRANCH);
        if (teamDone) award(clan, Accolade.TEAM_BRANCH);
        if (yieldDone) award(clan, Accolade.YIELD_BRANCH);
        if (outpostDone && teamDone && yieldDone) award(clan, Accolade.FULL_TREE);
    }

    public void onOutpostCaptured(Clan clan) {
        award(clan, Accolade.FIRST_OUTPOST);
    }

    public void onChallengeClaimed(Clan clan) {
        award(clan, Accolade.CHALLENGE_CLAIMER);
    }
}
