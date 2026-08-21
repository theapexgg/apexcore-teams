package gg.theapex.core.quests;

import org.bukkit.ChatColor;

/**
 * Quest types for competitive KitPvP.
 * Each type tracks different player activities.
 */
public enum QuestType {
    // PvP Activities
    KILL_PLAYERS("Kill Players", "§cEliminate enemy players", "⚔"),
    /** @deprecated Use {@link #KILL_PLAYERS}; kept for Gson/Mongo compatibility. */
    @Deprecated
    KILL_PLAYER("Kill Players", "§cEliminate an enemy player", "⚔"),
    WIN_KILLSTREAKS("Killstreak Victories", "§6Achieve killstreaks", "🔥"),
    END_KILLSTREAK("End Killstreaks", "§eStop enemy killstreaks", "💥"),
    DEAL_DAMAGE("Deal Damage", "§cDeal damage to enemies", "❤"),
    DEAL_BOSS_DAMAGE("Boss Damage", "§cDeal damage to world bosses", "☠"),
    BOW_KILLS("Bow Eliminations", "§aKill with a bow", "🏹"),

    // Clan Activities
    CLAN_KILLS("Team Kills", "§6Get kills for your team", "⚔"),
    CLAN_ASSASSINATION("Team Assassinations", "§cEliminate rival team members", "☠"),
    CAPTURE_OUTPOSTS("Capture Outposts", "§eTake control of outposts", "⛳"),
    CLAN_POINTS("Earn Team Points", "§6Gain competitive points", "★"),

    // Economy & Grinding
    EARN_COINS("Earn Money", "§aCollect coins", "$"),
    CATCH_FISH("Catch Fish", "§bCatch fish", "🐟"),
    SELL_FISH("Sell Fish", "§aTrade fish for money", "💰"),
    KILL_GRINDING_MOBS("Kill Mobs", "§eEliminate grinding mobs", "👾"),
    KILL_SILVERMITES("Kill Silvermites", "§fKill silverfish in the pit", "🐟"),
    COLLECT_NETHERSTARS("Collect Stars", "§5Obtain nether stars", "✦"),

    // Events
    WIN_KOTH("Win KOTH", "§6Capture King of the Hill", "👑"),
    WIN_HARDPOINT("Win Hardpoint", "§6Win a Hardpoint event", "⚑"),
    PARTICIPATE_EVENTS("Join Events", "§eParticipate in server events", "🎯"),
    PLACE_TOP_3("Place Top 3", "§6Finish in top 3 of events", "🏆"),

    // Meta
    COMPLETE_QUESTS("Quest Milestones", "§dFinish competitive quests", "📋"),

    // Enchanting & Items
    APPLY_ENCHANTS("Apply Enchants", "§dEnchant your gear", "✨"),
    OPEN_CRATES("Open Crates", "§6Open reward crates", "📦"),
    USE_ABILITIES("Use Abilities", "§bActivate special abilities", "⚡"),

    // Misc
    PLAY_TIME("Play Time", "§7Spend time online", "⏰"),
    WALK_DISTANCE("Travel Distance", "§aMove around the map", "👟"),
    MINE_BLOCK("Mine Blocks", "§7Break blocks", "⛏"),
    VOTE_SERVER("Vote", "§aVote for the server", "✓");

    private final String displayName;
    private final String description;
    private final String icon;

    QuestType(String displayName, String description, String icon) {
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
    }

    public String getName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public String getIcon() {
        return icon;
    }

    /**
     * Gets formatted display with icon
     */
    public String getFormatted() {
        return ChatColor.GRAY + icon + " " + ChatColor.WHITE + displayName;
    }

    /**
     * Weekly Team Points (2k) only for contested events. Kill / grind / crate / vote
     * weeklies are alt-farmable and must not pad Top Team.
     */
    public boolean paysWeeklyTeamPoints() {
        switch (this) {
            case WIN_KOTH:
            case WIN_HARDPOINT:
            case PLACE_TOP_3:
            case PARTICIPATE_EVENTS:
            case DEAL_BOSS_DAMAGE:
                return true;
            default:
                return false;
        }
    }
}