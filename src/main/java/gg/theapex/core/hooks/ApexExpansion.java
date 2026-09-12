package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.Outpost.OutpostRewardType;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.envoy.ApexEnvoy;
import gg.theapex.core.events.KothEvent;
import gg.theapex.core.hardpoint.HardpointEvent;
import gg.theapex.core.managers.BloodbathEventManager;
import gg.theapex.core.managers.BloodbathManager;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.managers.DTCManager;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.managers.FishingManager;
import gg.theapex.core.managers.GrindingMobManager;
import gg.theapex.core.managers.KothManager;
import gg.theapex.core.managers.LockedAirdropManager;
import gg.theapex.core.managers.TargetEventManager;
import gg.theapex.core.managers.KothHill;
import gg.theapex.core.managers.OutpostManager;
import gg.theapex.core.managers.StatsManager;
import gg.theapex.core.managers.TeamSprintManager;
import gg.theapex.core.quests.CompetitiveQuest;
import gg.theapex.core.quests.Quest;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

public class ApexExpansion extends PlaceholderExpansion {

    private final ApexCore plugin;
    private final DecimalFormat df    = new DecimalFormat("#,###");
    private final DecimalFormat dfKdr = new DecimalFormat("0.00");
    private static final int MAX_SANE_TOP_KILLS = 10_000;
    private static final int MAX_SANE_TOP_STREAK = 10_000;

    // Per-category top-list cache. Cleared every 5 seconds on next top_ request, and when
    // {@link gg.theapex.core.managers.LeaderboardManager} finishes a Mongo sync.
    private final Map<String, List<?>> topCache = new ConcurrentHashMap<>();
    private volatile long lastCacheClear = 0L;

    /** Called from {@link gg.theapex.core.ApexCore#invalidateApexLeaderboardPlaceholders()} after leaderboard sync. */
    public void invalidateLeaderboardTopCache() {
        topCache.clear();
        lastCacheClear = 0L;
    }

    /** TAB / scoreboard: sorted event ladder lines, rebuilt at most once per second. */
    private volatile List<String> eventsLadderCache = Collections.emptyList();
    private volatile long eventsLadderCacheAtMs = 0L;

    public ApexExpansion(ApexCore plugin) {
        this.plugin = plugin;
    }

    @Override public boolean persist()       { return true; }
    @Override public boolean canRegister()   { return true; }
    @Override public String  getIdentifier() { return "apex"; }
    @Override public String  getAuthor()     { return "ApexDev"; }
    @Override public String  getVersion()    { return "1.5-PROD"; }

    // -------------------------------------------------------------------------
    @Override
    public String onPlaceholderRequest(Player player, String params) {
        if (params == null) return null;
        params = params.trim();
        String lowerParams = params.toLowerCase();

        // TTL cache flush — only triggered by top_ requests
        if (lowerParams.startsWith("top_")) {
            long now = System.currentTimeMillis();
            if (now - lastCacheClear > 5000L) {
                topCache.clear();
                lastCacheClear = now;
            }
        }

        if (params.equalsIgnoreCase("ranked")) {
            Clan clan = safeGetClan(player);
            if (clan == null) return "---";
            return String.valueOf(clan.getWagerElo());
        }
        if (params.equalsIgnoreCase("ranked_record")) {
            Clan clan = safeGetClan(player);
            if (clan == null) return "---";
            return clan.getWagerRecord();
        }
        if (params.equalsIgnoreCase("ranked_place")) {
            Clan clan = safeGetClan(player);
            if (clan == null || plugin.getWagerManager() == null) return "-";
            int place = plugin.getWagerManager().getRankedPlace(clan);
            return place > 0 ? String.valueOf(place) : "-";
        }

        // ------------------------------------------------------------------ //
        //  prefix — name color only (rank labels are on chat hover)            //
        //  %apex_prefix%                                                       //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("prefix")
                || params.equalsIgnoreCase("rank_prefix")
                || params.equalsIgnoreCase("namecolor")) {
            if (player == null || plugin.getChatTagManager() == null) return "";
            String prefix = plugin.getChatTagManager().getVaultPrefix(player);
            return prefix != null ? prefix : "";
        }

        // ------------------------------------------------------------------ //
        //  tab_prefix / tab_suffix — tab list: Name [TAG]                      //
        //  nametag_prefix / nametag_suffix — same above head                   //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("tab_prefix")) {
            if (player == null) return "&7";
            return NametagHook.tabListPrefixLegacy(plugin, player, safeGetClan(player));
        }
        if (params.equalsIgnoreCase("tab_suffix")) {
            if (player == null) return "";
            return NametagHook.tabListSuffixLegacy(plugin, player, safeGetClan(player));
        }
        if (params.equalsIgnoreCase("nametag_prefix")) {
            if (player == null) return "&7";
            return NametagHook.nametagPrefixLegacy(plugin, player, safeGetClan(player));
        }
        if (params.equalsIgnoreCase("nametag_suffix")) {
            if (player == null) return "";
            return NametagHook.nametagSuffixLegacy(plugin, player, safeGetClan(player));
        }

        // ------------------------------------------------------------------ //
        //  jail_credits                                                        //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("jail_credits")) {
            if (player == null) return "0/0";
            int mined    = plugin.getJailManager().getBlocksMined(player.getUniqueId());
            int required = plugin.getJailManager().getRequiredCredits(player.getUniqueId());
            return mined + "/" + required;
        }

        if (params.equalsIgnoreCase("jail_credits_left")) {
            if (player == null) return "0";
            int mined    = plugin.getJailManager().getBlocksMined(player.getUniqueId());
            int required = plugin.getJailManager().getRequiredCredits(player.getUniqueId());
            return String.valueOf(Math.max(0, required - mined));
        }

        if (params.equalsIgnoreCase("jail_time_left")) {
            if (player == null) return "0s";
            Punishment active = plugin.getPunishmentManager()
                    .getActivePunishment(player.getUniqueId(), Punishment.Type.BAN);
            if (active == null) return "Expired";
            if (active.getExpiry() == -1L) return "Permanent";
            long ms = active.getExpiry() - System.currentTimeMillis();
            return ms > 0 ? plugin.getJailManager().formatDuration(ms) : "Expired";
        }

        if (params.equalsIgnoreCase("jail_jailed")) {
            if (player == null) return "false";
            return String.valueOf(plugin.getJailManager().isJailed(player));
        }

        // Purchasable Jail Credits balance (store currency to buy off a sentence)
        if (params.equalsIgnoreCase("jail_credits_balance")
                || params.equalsIgnoreCase("jailcredits")) {
            if (player == null) return "0";
            return String.valueOf(plugin.getPlayerDataManager().getJailCredits(player.getUniqueId()));
        }

        // ------------------------------------------------------------------ //
        //  season / map end countdown                                          //
        //  %apex_season_days_left%  %apex_map_days_left%  %apex_season_end_date% //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("season_days_left")
                || params.equalsIgnoreCase("map_days_left")
                || params.equalsIgnoreCase("days_until_season_end")
                || params.equalsIgnoreCase("days_until_map_end")) {
            return String.valueOf(getSeasonDaysLeft());
        }

        if (params.equalsIgnoreCase("season_end_date")
                || params.equalsIgnoreCase("map_end_date")) {
            return getSeasonEndDateLabel();
        }

        if (params.equalsIgnoreCase("season_ended")
                || params.equalsIgnoreCase("map_ended")) {
            return String.valueOf(getSeasonDaysLeft() <= 0);
        }

        // ------------------------------------------------------------------ //
        //  sprint_* — Season 3 weekly Team Top windows                         //
        //  %apex_sprint_week%  %apex_sprint_reset%  %apex_sprint_countdown%    //
        //  %apex_sprint_pay_1% … %apex_sprint_pay_4%  (struck / next > date)    //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("sprint_week")
                || params.equalsIgnoreCase("weekly_week")) {
            TeamSprintManager sprint = plugin.getTeamSprintManager();
            if (sprint == null) return "-";
            int week = sprint.getWeekNumber();
            return week > 0 ? String.valueOf(week) : "-";
        }
        if (params.equalsIgnoreCase("sprint_reset")
                || params.equalsIgnoreCase("weekly_reset")
                || params.equalsIgnoreCase("sprint_reset_remaining")) {
            if (plugin.getTeamSprintManager() == null) return "-";
            return plugin.getTeamSprintManager().formatResetRemaining();
        }
        if (params.equalsIgnoreCase("sprint_countdown")) {
            return formatSprintResetCountdown();
        }
        if (lowerParams.startsWith("sprint_pay_")) {
            TeamSprintManager sprint = plugin.getTeamSprintManager();
            if (sprint == null) return " ";
            try {
                int n = Integer.parseInt(lowerParams.substring("sprint_pay_".length()));
                return ChatColor.translateAlternateColorCodes('&', sprint.formatPayoutHoloLine(n));
            } catch (NumberFormatException e) {
                return " ";
            }
        }

        // ------------------------------------------------------------------ //
        //  series_* — the Series week board (S4)                              //
        //  %apex_series_top_name_N% %apex_series_top_value_N% (record)         //
        //  %apex_series_sunday% %apex_series_place% %apex_series_record%       //
        // ------------------------------------------------------------------ //
        if (lowerParams.startsWith("series_")) {
            gg.theapex.core.managers.SeriesManager series = plugin.getSeriesManager();
            if (series == null) return "-";
            if (lowerParams.equals("series_sunday")) {
                return ChatColor.translateAlternateColorCodes('&', series.formatSundayLabel());
            }
            if (lowerParams.equals("series_place")) {
                if (player == null) return "-";
                Clan clan = safeGetClan(player);
                int place = clan == null ? -1 : series.getStandingPlace(clan);
                return place > 0 ? "#" + place : "-";
            }
            if (lowerParams.equals("series_record")) {
                if (player == null) return "-";
                Clan clan = safeGetClan(player);
                return clan == null ? "-" : series.getWeekRecord(clan);
            }
            if (lowerParams.startsWith("series_top_name_") || lowerParams.startsWith("series_top_value_")) {
                boolean wantName = lowerParams.startsWith("series_top_name_");
                String rankRaw = lowerParams.substring(wantName
                        ? "series_top_name_".length() : "series_top_value_".length());
                try {
                    int rank = Integer.parseInt(rankRaw);
                    java.util.List<gg.theapex.core.managers.SeriesManager.Standing> standings = series.getStandings();
                    if (rank < 1 || rank > standings.size()) return "---";
                    gg.theapex.core.managers.SeriesManager.Standing s = standings.get(rank - 1);
                    if (wantName) return s.name;
                    return s.wins + "W-" + (s.counted - s.wins) + "L";
                } catch (NumberFormatException e) {
                    return "-";
                }
            }
            return "-";
        }

        // ------------------------------------------------------------------ //
        //  clan_*                                                              //
        // ------------------------------------------------------------------ //
        if (params.startsWith("clan_")) {
            if (player == null) return "";
            Clan clan = safeGetClan(player);
            if (clan == null) return "";
            String sub = params.substring(5).toLowerCase();
            switch (sub) {
                case "name":        return clan.getName();
                case "tag":         return clan.getDisplayTag();
                case "chat":
                case "chat_tag":    return clan.getChatPrefix();
                case "bracket":     return NametagHook.clanBracketLegacy(plugin, player, clan);
                case "points":      return df.format(boardPoints(clan));
                case "weekly":
                case "weekly_points":
                    return df.format(boardWeeklyPoints(clan));
                case "kills":       return String.valueOf(clan.getKills());
                case "kdr":         return dfKdr.format(clan.getKDR());
                case "members":     return String.valueOf(clan.getMembers().size());
                case "max_members": return String.valueOf(clan.getMaxMembers());
                default:            return null;
            }
        }

// ------------------------------------------------------------------ //
//  snow_koth_* / colosseum_koth_* / end_koth_* / dinosaur_koth_* / mesa_koth_*
// ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("snow_koth_progress_bar")
                || params.equalsIgnoreCase("colosseum_koth_progress_bar")) {
            return kothProgressBarForHill(KothHill.SNOW);
        }
        if (params.equalsIgnoreCase("end_koth_progress_bar")) {
            return kothProgressBarForHill(KothHill.END);
        }
        if (params.equalsIgnoreCase("snow_koth_next")
                || params.equalsIgnoreCase("colosseum_koth_next")) {
            return ChatColor.translateAlternateColorCodes('&',
                    plugin.getKothManager().getNextEventFormatted(KothEvent.KothType.STANDARD, KothHill.SNOW));
        }
        if (params.equalsIgnoreCase("end_koth_next")) {
            return ChatColor.translateAlternateColorCodes('&',
                    plugin.getKothManager().getNextEventFormatted(KothEvent.KothType.STANDARD, KothHill.END));
        }
        if (params.equalsIgnoreCase("dinosaur_koth_progress_bar")) {
            return kothProgressBarForHill(KothHill.DINOSAUR);
        }
        if (params.equalsIgnoreCase("dinosaur_koth_next")) {
            return ChatColor.translateAlternateColorCodes('&',
                    plugin.getKothManager().getNextEventFormatted(KothEvent.KothType.STANDARD, KothHill.DINOSAUR));
        }
        if (params.equalsIgnoreCase("mesa_koth_progress_bar")) {
            return kothProgressBarForHill(KothHill.MESA);
        }
        if (params.equalsIgnoreCase("mesa_koth_next")) {
            return ChatColor.translateAlternateColorCodes('&',
                    plugin.getKothManager().getNextEventFormatted(KothEvent.KothType.STANDARD, KothHill.MESA));
        }

// ------------------------------------------------------------------ //
//  koth_* / citadel_*                                                  //
// ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("citadel_next")) {
            return ChatColor.translateAlternateColorCodes('&',
                    plugin.getKothManager().getNextEventFormatted(KothEvent.KothType.CITADEL));
        }
        if (params.equalsIgnoreCase("citadel_progress_bar")) {
            return citadelProgressBar();
        }
        if (params.equalsIgnoreCase("clash_next")) {
            return ChatColor.translateAlternateColorCodes('&', "&7The Well");
        }
        if (params.equalsIgnoreCase("clash_progress_bar")) {
            return ChatColor.translateAlternateColorCodes('&', "&8[----------]");
        }

        if (params.startsWith("koth_")) {
            if (params.equalsIgnoreCase("koth_progress_bar")) {
                return kothProgressBarForHill(null);
            }

            if (params.equalsIgnoreCase("koth_next")) {
                return ChatColor.translateAlternateColorCodes('&',
                        plugin.getKothManager().getNextEventFormatted(KothEvent.KothType.STANDARD));
            }
        }

        // ------------------------------------------------------------------ //
        //  hardpoint_*  (zone holos: %apex_hardpoint_zone_status_hp_ice%, etc.) //
        // ------------------------------------------------------------------ //
        if (lowerParams.startsWith("hardpoint_")) {
            if (params.equalsIgnoreCase("hardpoint_next")) {
                if (plugin.getHardpointManager() == null) return "&7Disabled";
                if (plugin.getHardpointManager().isActive()) return "&aACTIVE NOW";
                return formatEtaFromSeconds(getNextScheduleSeconds(plugin.getHardpointManager().getScheduledTimes()));
            }

            if (plugin.getHardpointManager() == null) {
                if (params.equalsIgnoreCase("hardpoint_active")) return "&cfalse";
                if (params.equalsIgnoreCase("hardpoint_name")) return "&7None";
                if (params.equalsIgnoreCase("hardpoint_state")) return "&7Inactive";
                if (params.equalsIgnoreCase("hardpoint_controller")) return "&7None";
                if (params.equalsIgnoreCase("hardpoint_event_time")) return "0:00";
                if (params.equalsIgnoreCase("hardpoint_zone_time")) return "0:00";
                if (lowerParams.startsWith("hardpoint_zone_")) return "&7Disabled";
                return "&7Disabled";
            }

            HardpointEvent hp = plugin.getHardpointManager().getActiveEvent();
            boolean active = hp != null && hp.isActive();

            if (params.equalsIgnoreCase("hardpoint_active")) {
                return active ? "&atrue" : "&cfalse";
            }
            if (params.equalsIgnoreCase("hardpoint_name")) {
                return active && hp != null ? "&6" + hp.getActiveZoneDisplayName() : "&7None";
            }
            if (params.equalsIgnoreCase("hardpoint_state")) {
                if (!active || hp == null) return "&7Inactive";
                if (hp.isContested()) return "&cContested";
                if (!hp.getControllingClanName().isEmpty()) return "&aControlled";
                return "&eOpen";
            }
            if (params.equalsIgnoreCase("hardpoint_controller")) {
                if (!active || hp == null) return "&7None";
                String clanName = hp.getControllingClanName();
                return clanName.isEmpty() ? "&7None" : "&6" + clanName;
            }
            if (params.equalsIgnoreCase("hardpoint_event_time")) {
                return active && hp != null ? formatClockMmSs(hp.getEventTimeRemainingSeconds()) : "0:00";
            }
            if (params.equalsIgnoreCase("hardpoint_zone_time")) {
                return active && hp != null ? formatClockMmSs(hp.getZoneTimeRemainingSeconds()) : "0:00";
            }
            if (params.equalsIgnoreCase("hardpoint_zone_id")) {
                return active && hp != null ? hp.getActiveZoneId() : "none";
            }

            if (lowerParams.startsWith("hardpoint_zone_name_")) {
                String zoneId = normalizeHardpointZoneKey(lowerParams.substring("hardpoint_zone_name_".length()));
                return plugin.getHardpointManager().getZoneDisplayName(zoneId);
            }
            if (lowerParams.startsWith("hardpoint_zone_active_")) {
                String zoneId = normalizeHardpointZoneKey(lowerParams.substring("hardpoint_zone_active_".length()));
                return active && hp != null && hp.isZoneActive(zoneId) ? "&atrue" : "&cfalse";
            }
            if (lowerParams.startsWith("hardpoint_zone_status_")) {
                String zoneId = normalizeHardpointZoneKey(lowerParams.substring("hardpoint_zone_status_".length()));
                if (active && hp != null && hp.isZoneActive(zoneId)) {
                    return "&a&lActive";
                }
                return "&7Inactive";
            }
            if (lowerParams.startsWith("hardpoint_zone_time_")) {
                String zoneId = normalizeHardpointZoneKey(lowerParams.substring("hardpoint_zone_time_".length()));
                if (active && hp != null && hp.isZoneActive(zoneId)) {
                    return formatClockMmSs(hp.getZoneTimeRemainingSeconds());
                }
                return "0:00";
            }
        }

        // ------------------------------------------------------------------ //
        //  dtc_*  (core holos: %apex_dtc_next%, %apex_dtc_progress_bar_1%, …)  //
        // ------------------------------------------------------------------ //
        if (lowerParams.startsWith("dtc_")) {
            return resolveDtcPlaceholder(lowerParams);
        }

        // ------------------------------------------------------------------ //
        //  repair_*  (anvil holos — pairs with &7Next fix: &l%apex_repair_status%) //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("repair_free_left")) {
            if (player == null || plugin.getRepairManager() == null) return "0";
            return String.valueOf(plugin.getRepairManager().getRemainingFreeRepairs(player));
        }
        if (params.equalsIgnoreCase("repair_free_total")) {
            if (player == null || plugin.getRepairManager() == null) return "0";
            return String.valueOf(plugin.getRepairManager().getMaxFreeRepairs(player));
        }
        if (params.equalsIgnoreCase("repair_next_cost")) {
            if (player == null || plugin.getRepairManager() == null) return "0";
            return String.valueOf(plugin.getRepairManager().getRepairCost(player));
        }
        if (params.equalsIgnoreCase("repair_status")) {
            return formatRepairStatus(player);
        }
        if (params.equalsIgnoreCase("repair_line")) {
            return "&7Next fix: &l" + formatRepairStatus(player);
        }

        // ------------------------------------------------------------------ //
        //  events_upcoming_<n>  — TAB ladder: next server events by time        //
        //  events_next_name / events_next_eta — first row only                 //
        // ------------------------------------------------------------------ //
        if (lowerParams.startsWith("events_upcoming_")) {
            try {
                int rank = Integer.parseInt(lowerParams.substring("events_upcoming_".length()));
                List<String> ladder = getCachedEventsLadderLines();
                if (rank < 1 || rank > ladder.size()) return "";
                return ChatColor.translateAlternateColorCodes('&', ladder.get(rank - 1));
            } catch (NumberFormatException e) {
                return "";
            }
        }
        if (params.equalsIgnoreCase("events_next_name")) {
            List<String> ladder = getCachedEventsLadderLines();
            if (ladder.isEmpty()) return "";
            String line = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', ladder.get(0)));
            // Strip legacy "Next up:" prefix if present, then take text before · / »
            int idx = line.indexOf("Next up:");
            if (idx >= 0) line = line.substring(idx + "Next up:".length()).trim();
            int dot = line.indexOf('·');
            if (dot > 0) line = line.substring(0, dot).trim();
            int chev = line.indexOf('»');
            if (chev > 0) line = line.substring(0, chev).trim();
            return line;
        }
        if (params.equalsIgnoreCase("events_next_eta")) {
            List<String> ladder = getCachedEventsLadderLines();
            if (ladder.isEmpty()) return "";
            String line = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', ladder.get(0)));
            int dot = line.indexOf('·');
            if (dot >= 0) return line.substring(dot + 1).trim();
            int chev = line.indexOf('»');
            if (chev < 0) return "";
            return line.substring(chev + 1).trim();
        }

        // ------------------------------------------------------------------ //
        //  boss_next                                                           //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("boss_next")) {
            if (plugin.getBossManager() == null) return "Not scheduled";
            if (plugin.getBossManager().isActive()) return "&4ACTIVE NOW";
            long sec = plugin.getBossManager().getNextScheduleSeconds();
            if (sec < 0) return "Not scheduled";
            return formatEtaFromSeconds(sec);
        }

        // ------------------------------------------------------------------ //
        //  target_*                                                            //
        // ------------------------------------------------------------------ //
        if (params.startsWith("target_")) {
            if (plugin.getTargetEventManager() == null) return "";
            if (params.equalsIgnoreCase("target_name")) {
                return plugin.getTargetEventManager().getCurrentTargetName();
            }
            if (params.equalsIgnoreCase("target_bounty")) {
                if (!plugin.getTargetEventManager().isActive()) return "0";
                return String.format("%,d", plugin.getTargetEventManager().getCurrentBounty());
            }
        }

        // ------------------------------------------------------------------ //
        //  outpost_*                                                           //
        // ------------------------------------------------------------------ //
        if (params.startsWith("outpost_")) {
            if (plugin.getOutpostManager() == null) return "Error";
            OutpostManager om = plugin.getOutpostManager();

            if (params.startsWith("outpost_line_")) {
                String id = om.resolveOutpostIdKey(params.substring(13));
                Outpost op = om.getOutpost(id);
                if (op == null) return "Error";
                return om.getOutpostLine(id, player);
            }

            if (params.startsWith("outpost_status_")) {
                String id = om.resolveOutpostIdKey(params.substring(15));
                return om.getStatus(id);
            }

            if (params.startsWith("outpost_owner_")) {
                String outpostId = om.resolveOutpostIdKey(params.substring(14));
                if (om.isPopulationClosed(outpostId)) return "&cClosed";
                Clan owner = om.getOutpostOwner(outpostId);
                if (owner == null) return "&aUncontrolled";
                return "&fControlled by " + owner.getName();
            }

            if (params.startsWith("outpost_progress_")) {
                String outpostId = om.resolveOutpostIdKey(params.substring(17));
                Outpost op = om.getOutpost(outpostId);
                if (op == null) return "None";
                return om.getPercentage(op) + "%";
            }

            // Retired lock placeholders — blank so live holograms collapse the line
            if (params.startsWith("outpost_locked_")) {
                return om.getHoloLockedLabel(params.substring(16));
            }
            if (params.startsWith("outpost_lock_time_")) {
                return om.getHoloLockTimer(params.substring(18));
            }
            if (params.startsWith("outpost_lock_line_")) {
                return om.getControlPointLockLine(params.substring(18));
            }

            // Earliest next reward (any type) — compact or verbose for holograms
            if (params.startsWith("outpost_next_verbose_")) {
                return om.getNextRewardCountdownVerboseColored(params.substring(21));
            }
            if (params.startsWith("outpost_next_")) {
                return om.getShortestNextRewardCompact(params.substring(13));
            }

            if (params.startsWith("outpost_points_next_")) {
                return om.getClanPointsDripNextAmountColored(params.substring(20));
            }

            if (params.startsWith("outpost_points_range_")) {
                return om.getClanPointsDripNextAmountColored(params.substring(21));
            }

            // DecentHolograms arena boards — %apex_outpost_holo_*%
            if (params.startsWith("outpost_holo_status_")) {
                return om.getHoloStatusLine(params.substring(20));
            }
            if (params.startsWith("outpost_holo_lock_")) {
                return om.getHoloLockLine(params.substring(18));
            }
            if (params.startsWith("outpost_holo_perks_")) {
                return om.getHoloPerksLine(params.substring(19));
            }
            if (params.startsWith("outpost_holo_reward_")) {
                String rest = params.substring(20);
                OutpostManager.TypedOutpostNextRequest req = om.parseTypedOutpostNextRequest(rest);
                if (req == null) return om.getHoloRewardLine(rest, null);
                return om.getHoloRewardLine(req.outpostId, req.rewardType);
            }
            if (params.startsWith("outpost_holo_points_")) {
                return om.getHoloClanPointsLine(params.substring(20));
            }
            if (params.startsWith("outpost_holo_buff_")) {
                return om.getHoloBuffLine(params.substring(18));
            }

            // One-line Drip / shrine holo (random points + random interval aware)
            if (params.equalsIgnoreCase("outpost_drip_line")) {
                return ChatColor.translateAlternateColorCodes('&', "&3The Well &8» &7/outpost");
            }
            if (params.equalsIgnoreCase("outpost_shrine_line")) {
                return om.getClanPointsDripHologramLine("shrine");
            }
        }


        // ------------------------------------------------------------------ //
        //  timer singletons                                                    //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("arsenal_next")) {
            return plugin.getOutpostManager() != null ? plugin.getOutpostManager().getTimeUntilDrop() : "Error";
        }
        if (params.equalsIgnoreCase("mint_next")) {
            return plugin.getOutpostManager() != null ? plugin.getOutpostManager().getTimeUntilMintDrop() : "Error";
        }
        if (params.equalsIgnoreCase("forge_next")) {
            return plugin.getOutpostManager() != null ? plugin.getOutpostManager().getTimeUntilForgeDrop() : "Error";
        }

        // ------------------------------------------------------------------ //
        //  quest_daily_name_<n>  — name + progress; strikethrough when done   //
        // ------------------------------------------------------------------ //
        if (params.startsWith("quest_daily_name_")) {
            if (player == null) return "";
            try {
                int index = Integer.parseInt(params.split("_")[3]) - 1;
                if (plugin.getCompetitiveQuestManager() == null) return "&7·";
                List<CompetitiveQuest> quests = plugin.getCompetitiveQuestManager().getDisplayQuests(player);
                if (index < 0 || index >= quests.size()) return "&7·";
                CompetitiveQuest q = quests.get(index);
                String label = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', q.getName()));
                if (q.isCompleted()) {
                    return "&8&m" + label;
                }
                return "&7" + label + " &f" + df.format(q.getProgress()) + "&7/&f" + df.format(q.getTarget());
            } catch (Exception e) { return "&7·"; }
        }

        //  quest_daily_bar_<n>     — compact meter for scoreboard / quest-addon UIs
        //  quest_daily_progress_<n> — e.g. &f12&7/&f10
        // ------------------------------------------------------------------ //
        if (params.startsWith("quest_daily_bar_")) {
            if (player == null) return "";
            try {
                int idx = Integer.parseInt(params.substring(16)) - 1;
                if (plugin.getCompetitiveQuestManager() == null) return "&8----";
                List<CompetitiveQuest> quests = plugin.getCompetitiveQuestManager().getDisplayQuests(player);
                if (idx < 0 || idx >= quests.size()) return "&8----";
                return quests.get(idx).getProgressBarCompact();
            } catch (Exception e) {
                return "&8----";
            }
        }
        if (params.startsWith("quest_daily_progress_")) {
            if (player == null) return "";
            try {
                int idx = Integer.parseInt(params.substring(21)) - 1;
                if (plugin.getCompetitiveQuestManager() == null) return "&7-";
                List<CompetitiveQuest> quests = plugin.getCompetitiveQuestManager().getDisplayQuests(player);
                if (idx < 0 || idx >= quests.size()) return "&7-";
                CompetitiveQuest q = quests.get(idx);
                return "&f" + df.format(q.getProgress()) + "&7/&f" + df.format(q.getTarget());
            } catch (Exception e) {
                return "&7-";
            }
        }

        //  quest_daily_reward_<n> — e.g. $2,500 | 150 Pass XP | 8x XP Bottle
        // ------------------------------------------------------------------ //
        if (params.startsWith("quest_daily_reward_")) {
            if (player == null) return "";
            try {
                int idx = Integer.parseInt(params.substring(19)) - 1;
                if (plugin.getCompetitiveQuestManager() == null) return "&7---";
                List<CompetitiveQuest> quests = plugin.getCompetitiveQuestManager().getDisplayQuests(player);
                if (idx < 0 || idx >= quests.size()) return "&7---";
                CompetitiveQuest q = quests.get(idx);
                double mult = plugin.getCompetitiveQuestManager().getStreakMultiplier(player);
                return q.getRewardSummary(mult);
            } catch (Exception e) {
                return "&7---";
            }
        }

        // ------------------------------------------------------------------ //
        //  quest_clan_name_<n>                                                //
        // ------------------------------------------------------------------ //
        if (params.startsWith("quest_clan_name_")) {
            if (player == null) return "";
            try {
                int index = Integer.parseInt(params.split("_")[3]) - 1;
                Clan clan = safeGetClan(player);
                if (clan == null) return "&cNo Team";
                if (clan.getActiveMissions().isEmpty()) plugin.getQuestManager().generateClanMissions(clan);
                List<Quest> quests = clan.getActiveMissions();
                if (index < 0 || index >= quests.size()) return "&7---";
                Quest q = quests.get(index);
                return q.isCompleted() ? "&a&m" + q.getType().getName() : "&f" + q.getType().getName();
            } catch (Exception e) { return "&7---"; }
        }

        // ------------------------------------------------------------------ //
        //  quest_daily / quest_clan                                           //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("quest_daily")) {
            return player == null ? "0" : String.valueOf(safeQuestCount(player, "daily"));
        }
        if (params.equalsIgnoreCase("quest_clan")) {
            return player == null ? "0" : String.valueOf(safeQuestCount(player, "clan"));
        }

        // ------------------------------------------------------------------ //
        //  stats_* — viewing player's stats (for holograms / DeluxeMenus, etc.) //
        //  %apex_stats_kills% %apex_stats_best_streak% %apex_stats_current_streak% %apex_stats_assists%
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("stats_kills")) {
            if (player == null) return "0";
            PlayerData d = safeGetData(player.getUniqueId());
            return d == null ? "0" : String.valueOf(d.getKills());
        }
        if (params.equalsIgnoreCase("stats_best_streak")) {
            if (player == null) return "0";
            PlayerData d = safeGetData(player.getUniqueId());
            return d == null ? "0" : String.valueOf(d.getBestStreak());
        }
        if (params.equalsIgnoreCase("stats_current_streak")) {
            if (player == null) return "0";
            PlayerData d = safeGetData(player.getUniqueId());
            return d == null ? "0" : String.valueOf(d.getCurrentStreak());
        }
        if (params.equalsIgnoreCase("stats_assists")) {
            if (player == null) return "0";
            PlayerData d = safeGetData(player.getUniqueId());
            return d == null ? "0" : String.valueOf(d.getAssists());
        }

        // ------------------------------------------------------------------ //
        //  crate_keys_* — viewing player's virtual crate keys (holograms)      //
        //  %apex_crate_keys_vote%  %apex_crate_keys_line_vote%                 //
        // ------------------------------------------------------------------ //
        if (lowerParams.startsWith("crate_keys_line_")) {
            String crateId = lowerParams.substring("crate_keys_line_".length());
            if (plugin.getCrateManager() == null) return "&7You have &f0 &7keys";
            return plugin.getCrateManager().formatVirtualKeyHologramLine(player, crateId);
        }
        if (lowerParams.startsWith("crate_keys_")) {
            String crateId = lowerParams.substring("crate_keys_".length());
            if (plugin.getCrateManager() == null) return "0";
            return String.valueOf(plugin.getCrateManager().getVirtualKeyBalance(player, crateId));
        }

        // ------------------------------------------------------------------ //
        //  vote_party — shared Teams+Clash meter (Mongo server_meta)           //
        //  %apex_vote_party%  %apex_vote_party_votes%  %apex_vote_party_goal%  //
        //  %apex_vote_party_line%                                              //
        // ------------------------------------------------------------------ //
        if (params.equalsIgnoreCase("vote_party")
                || params.equalsIgnoreCase("voteparty")) {
            return votePartyVotes() + "/" + votePartyGoal();
        }
        if (params.equalsIgnoreCase("vote_party_votes")
                || params.equalsIgnoreCase("voteparty_votes")) {
            return String.valueOf(votePartyVotes());
        }
        if (params.equalsIgnoreCase("vote_party_goal")
                || params.equalsIgnoreCase("voteparty_goal")) {
            return String.valueOf(votePartyGoal());
        }
        if (params.equalsIgnoreCase("vote_party_line")
                || params.equalsIgnoreCase("voteparty_line")) {
            return "&7VoteParty &8┃ &e" + votePartyVotes() + "&7/&e" + votePartyGoal();
        }

        // ------------------------------------------------------------------ //
        //  top_<category>_<type>_<rank>  — GLOBAL leaderboard rows           //
        //  e.g. %apex_top_kills_value_1% = #1 player's kills (not your kills) //
        //  %apex_top_clan_*% = this sprint week. Season: %apex_top_season_clan_*% //
        //  For kills/kdr/streak/target, online players use live memory (same  //
        //  as scoreboard); offline rows use LeaderboardManager (Mongo,       //
        //  published on the main thread after each async sync).              //
        //  Holo tip: do not put raw digits before %apex_top_*_value_*% or you //
        //  will concatenate (e.g. '1234' + '25' -> '123425'). Use spaces or   //
        //  separate lines. Use %apex_stats_kills% for the viewer's own kills.   //
        // ------------------------------------------------------------------ //
        if (lowerParams.startsWith("top_")) {
            // Supports categories with underscores by parsing from the tail:
            // top_<category...>_<type>_<rank>
            String[] args = lowerParams.split("_");
            if (args.length < 4) return "---";

            String type = args[args.length - 2].toLowerCase();
            int rank;
            try {
                rank = Integer.parseInt(args[args.length - 1]);
            } catch (NumberFormatException e) { return "---"; }

            StringBuilder categoryBuilder = new StringBuilder();
            for (int i = 1; i < args.length - 2; i++) {
                if (i > 1) categoryBuilder.append('_');
                categoryBuilder.append(args[i].toLowerCase());
            }
            String category = categoryBuilder.toString();

            List<?> list = getCachedTopList(category);
            list = sanitizeTopPlayerRows(category, list);
            if (list == null || rank < 1 || rank > list.size()) {
                if ("ranked_clan".equals(category) || "clan_ranked".equals(category)) {
                    if (type.equals("name") || type.equals("tag")) return "---";
                    if (type.equals("record")) return "0-0";
                    return "0";
                }
                return type.equals("name") ? "No Data" : "0";
            }

            Object entry = list.get(rank - 1);

            if (type.equals("name")) {
                if (entry instanceof Clan) return ((Clan) entry).getName();
                if (entry instanceof PlayerData) {
                    PlayerData row = (PlayerData) entry;
                    PlayerData live = safeGetData(row.getUuid());
                    return resolveName(live != null ? live : row);
                }
                if (entry instanceof StatsManager.TopStatEntry) return ((StatsManager.TopStatEntry) entry).getName();
                return "---";
            }

            if (type.equals("tag")) {
                if (entry instanceof Clan) {
                    Clan clan = (Clan) entry;
                    if (clan.getTag() != null && !clan.getTag().isEmpty()) return clan.getTag();
                    return clan.getName();
                }
                return "---";
            }

            if (type.equals("record")) {
                if (entry instanceof Clan) return ((Clan) entry).getWagerRecord();
                return "0-0";
            }

            if (type.equals("value")) {
                if (entry instanceof Clan) {
                    Clan clan = (Clan) entry;
                    switch (category) {
                        case "clan_kills":
                        case "clankills":
                            return String.valueOf(clan.getKills());
                        case "clan_kothwins":
                        case "clankothwins":
                            return String.valueOf(clan.getKothWins());
                        case "season_clan":
                        case "clan_season":
                            return df.format(boardPoints(clan));
                        case "clan":
                        case "weekly_clan":
                        case "clan_weekly":
                            return df.format(boardWeeklyPoints(clan));
                        case "ranked_clan":
                        case "clan_ranked":
                            return String.valueOf(clan.getWagerElo());
                        default:
                            return df.format(boardPoints(clan));
                    }
                }
                if (entry instanceof PlayerData) {
                    PlayerData row = (PlayerData) entry;
                    // Leaderboard list is built from Mongo snapshots (refreshed ~5m). Online players
                    // also have live rows in PlayerDataManager — use those so holos match scoreboard / reality.
                    PlayerData ref = safeGetData(row.getUuid());
                    if (ref == null) ref = row;
                    switch (category) {
                        case "kills":
                            return topNumericPlaceholder(
                                    pickSaneStat(row, ref, PlayerData::getKills, MAX_SANE_TOP_KILLS),
                                    MAX_SANE_TOP_KILLS);
                        case "kdr":
                            return ChatColor.RESET + dfKdr.format(ref.getKDR()) + ChatColor.RESET;
                        case "streak":
                            return topNumericPlaceholder(
                                    pickSaneStat(row, ref, PlayerData::getBestStreak, MAX_SANE_TOP_STREAK),
                                    MAX_SANE_TOP_STREAK);
                        case "target":
                            return topNumericPlaceholder(
                                    pickSaneStat(row, ref, PlayerData::getTargetKills, MAX_SANE_TOP_KILLS),
                                    MAX_SANE_TOP_KILLS);
                        default:
                            return ChatColor.RESET + "0" + ChatColor.RESET;
                    }
                }
                if (entry instanceof StatsManager.TopStatEntry) {
                    return String.valueOf(((StatsManager.TopStatEntry) entry).getValue());
                }
                return "0";
            }
        }

        return null;
    }

    // -------------------------------------------------------------------------
    //  Internal helpers
    // -------------------------------------------------------------------------

    private List<?> getCachedTopList(String category) {
        // Player PvP boards: always read the current LeaderboardManager snapshot (no 5s PAPI stickiness).
        if ("kills".equals(category) || "kdr".equals(category) || "streak".equals(category) || "target".equals(category)) {
            return fetchTopList(category);
        }
        if (!topCache.containsKey(category)) {
            List<?> fresh = fetchTopList(category);
            topCache.put(category, fresh);
        }
        return topCache.get(category);
    }

    private List<?> fetchTopList(String category) {
        try {
            switch (category) {
                case "clan":
                case "weekly_clan":
                case "clan_weekly":
                    // %apex_top_clan_*% is the Week N spawn/TAB board (this sprint, not season).
                    return topWeeklyClanRows();
                case "season_clan":
                case "clan_season":
                    return topSeasonClanRows();
                case "ranked_clan":
                case "clan_ranked":
                    if (plugin.getWagerManager() == null) return Collections.emptyList();
                    return new ArrayList<Clan>(plugin.getWagerManager().getRankedTop(10));
                case "clan_kills":
                case "clankills":
                    if (plugin.getClanManager() == null) return Collections.emptyList();
                    return new ArrayList<>(plugin.getClanManager().getAllClans()).stream()
                            .sorted(Comparator.comparingInt(Clan::getKills).reversed())
                            .limit(10)
                            .collect(java.util.stream.Collectors.toList());
                case "clan_kothwins":
                case "clankothwins":
                    if (plugin.getClanManager() == null) return Collections.emptyList();
                    return new ArrayList<>(plugin.getClanManager().getAllClans()).stream()
                            .sorted(Comparator.comparingInt(Clan::getKothWins).reversed())
                            .limit(10)
                            .collect(java.util.stream.Collectors.toList());
                case "silverfish":
                case "silverfish_kills":
                case "silvermite":
                case "silvermite_kills":
                    return plugin.getStatsManager() != null
                            ? plugin.getStatsManager().getTopStats("silverfish_kills", 10)
                            : Collections.emptyList();
                case "fish":
                case "fish_caught":
                case "fishing":
                case "fishing_catches":
                case "catches":
                    return plugin.getStatsManager() != null
                            ? plugin.getStatsManager().getTopStats("fish_caught", 10)
                            : Collections.emptyList();
                default:
                    if (plugin.getLeaderboardManager() == null) return Collections.emptyList();
                    switch (category) {
                        case "kills":  return plugin.getLeaderboardManager().getTopKills();
                        case "kdr":    return plugin.getLeaderboardManager().getTopKDR();
                        case "streak": return plugin.getLeaderboardManager().getTopStreak();
                        case "target": return plugin.getLeaderboardManager().getTopTargetKills();
                        default:       return Collections.emptyList();
                    }
            }
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /**
     * Defensive filter for corrupted historical rows (e.g. impossible kill/streak values).
     * Keeps placeholder output sane even if a bad row slips into leaderboard cache.
     */
    private List<?> sanitizeTopPlayerRows(String category, List<?> list) {
        if (list == null || list.isEmpty()) return list;
        if (!"kills".equals(category) && !"streak".equals(category)) return list;
        List<Object> clean = new ArrayList<>(list.size());
        for (Object entry : list) {
            if (!(entry instanceof PlayerData)) {
                clean.add(entry);
                continue;
            }
            PlayerData row = (PlayerData) entry;
            int value = "kills".equals(category) ? row.getKills() : row.getBestStreak();
            int max = "kills".equals(category) ? MAX_SANE_TOP_KILLS : MAX_SANE_TOP_STREAK;
            if (value >= 0 && value <= max) clean.add(row);
        }
        return clean;
    }

    /** Plain digits + reset wrapper; values above {@code max} become 0 (corrupt / shared-DB drift). */
    private static String topNumericPlaceholder(int raw, int max) {
        int v = raw;
        if (v < 0) v = 0;
        if (v > max) v = 0;
        return ChatColor.RESET + String.valueOf(v) + ChatColor.RESET;
    }

    /**
     * If live {@link PlayerData} in RAM is absurd but the leaderboard snapshot row is sane, trust the snapshot.
     * Happens when dev+prod share Mongo and one JVM holds a corrupted in-memory copy.
     */
    private static int pickSaneStat(PlayerData row, PlayerData ref, ToIntFunction<PlayerData> getter, int max) {
        int live = getter.applyAsInt(ref);
        int snap = getter.applyAsInt(row);
        if (live > max && snap <= max) return snap;
        if (live > max) return 0;
        return live;
    }

    private String resolveName(PlayerData data) {
        if (data.getName() != null && !data.getName().isEmpty()
                && !data.getName().equalsIgnoreCase("null")) {
            return data.getName();
        }
        if (data.getUuid() == null) return "Unknown";
        // Bukkit cache lookup — fast when loaded, slow only on first server start
        OfflinePlayer op = Bukkit.getOfflinePlayer(data.getUuid());
        return op.getName() != null ? op.getName() : "Unknown";
    }

    private PlayerData safeGetData(UUID uuid) {
        try {
            return plugin.getPlayerDataManager() != null
                    ? plugin.getPlayerDataManager().getData(uuid) : null;
        } catch (Exception e) { return null; }
    }

    private Clan safeGetClan(Player p) {
        try {
            return plugin.getClanManager() != null
                    ? plugin.getClanManager().getClanByPlayer(p) : null;
        } catch (Exception e) { return null; }
    }

    private int safeQuestCount(Player p, String type) {
        try {
            return plugin.getQuestManager() != null
                    ? plugin.getQuestManager().getAvailableCount(p, type) : 0;
        } catch (Exception e) { return 0; }
    }

    private String emptyKothBar() {
        return ChatColor.translateAlternateColorCodes('&', "&8[&7::::::::::::::::::::&8]");
    }

    /**
     * Destroy The Core hologram placeholders. Site suffix {@code _1} / {@code _2}
     * is for the board sitting on that core; no suffix is the live event.
     */
    private String resolveDtcPlaceholder(String lowerParams) {
        DTCManager dtc = plugin.getDTCManager();
        if (dtc == null || !dtc.isEnabled()) {
            if (lowerParams.contains("progress_bar")) return emptyKothBar();
            if (lowerParams.contains("lives") || lowerParams.contains("top")
                    || lowerParams.contains("site")) {
                return "&8---";
            }
            return "&7Disabled";
        }

        int site = dtcSiteSuffix(lowerParams);
        String key = site > 0
                ? lowerParams.substring(0, lowerParams.length() - 2)
                : lowerParams;

        if (key.equals("dtc_next")) return dtcNextLine(dtc, site);
        if (key.equals("dtc_status")) return dtcStatusLine(dtc, site);
        if (key.equals("dtc_lives")) return dtcLivesLine(dtc, site);
        if (key.equals("dtc_progress_bar")) return dtcProgressBar(dtc, site);
        if (key.equals("dtc_top")) return dtcTopLine(dtc, site);
        if (key.equals("dtc_site")) {
            if (!dtc.isActive() && !dtc.isPendingStart()) return "&8---";
            int id = dtc.getActiveSiteId();
            return id >= 1 ? String.valueOf(id) : "&8---";
        }
        return null;
    }

    /** {@code dtc_status_1} → 1, {@code dtc_next} → 0. */
    private static int dtcSiteSuffix(String lowerParams) {
        if (lowerParams.length() < 2) return 0;
        char last = lowerParams.charAt(lowerParams.length() - 1);
        if (last != '1' && last != '2') return 0;
        if (lowerParams.charAt(lowerParams.length() - 2) != '_') return 0;
        return last - '0';
    }

    private boolean dtcSiteIsFocus(DTCManager dtc, int site) {
        if (site <= 0) return true;
        int active = dtc.getActiveSiteId();
        if (active != site) return false;
        return dtc.isActive() || dtc.isPendingStart();
    }

    private String dtcNextLine(DTCManager dtc, int site) {
        if (site > 0) {
            if (dtc.isActive() && dtc.getActiveSiteId() == site) return "&aACTIVE NOW";
            if (dtc.isPendingStart() && dtc.getActiveSiteId() == site) {
                return formatEtaFromSeconds(dtc.getSecondsUntilNext());
            }
            if (dtc.isActive() || dtc.isPendingStart()) return "&7Dormant";
        } else if (dtc.isActive()) {
            return "&aACTIVE NOW";
        }
        return formatEtaFromSeconds(dtc.getSecondsUntilNext());
    }

    private String dtcStatusLine(DTCManager dtc, int site) {
        if (site > 0) {
            if (dtc.isActive() && dtc.getActiveSiteId() == site) return "&a&lActive";
            if (dtc.isPendingStart() && dtc.getActiveSiteId() == site) return "&eStarting";
            if (dtc.isActive() || dtc.isPendingStart()) return "&7Dormant";
            return "&7Inactive";
        }
        if (dtc.isActive()) return "&a&lLive";
        if (dtc.isPendingStart()) return "&eStarting";
        return "&7Inactive";
    }

    private String dtcLivesLine(DTCManager dtc, int site) {
        if (!dtc.isActive() || !dtcSiteIsFocus(dtc, site)) return "&8---";
        int max = Math.max(1, dtc.getMaxHealth());
        int health = Math.max(0, dtc.getHealth());
        return dtcHealthColor(health, max) + health + "&7/&f" + max;
    }

    private String dtcProgressBar(DTCManager dtc, int site) {
        if (!dtc.isActive() || !dtcSiteIsFocus(dtc, site)) return emptyKothBar();
        int max = Math.max(1, dtc.getMaxHealth());
        int health = Math.max(0, dtc.getHealth());
        int filled = Math.max(0, Math.min(20, (int) ((double) health / max * 20)));
        String color = dtcHealthColor(health, max);
        StringBuilder sb = new StringBuilder("&8[").append(color);
        for (int i = 0; i < filled; i++) sb.append(":");
        sb.append("&7");
        for (int i = filled; i < 20; i++) sb.append(":");
        sb.append("&8]");
        return ChatColor.translateAlternateColorCodes('&', sb.toString());
    }

    private String dtcTopLine(DTCManager dtc, int site) {
        if (!dtc.isActive() || !dtcSiteIsFocus(dtc, site)) return "&8---";
        List<Map.Entry<UUID, Integer>> top = dtc.getTopDamage(1);
        if (top.isEmpty()) return "&8---";
        OfflinePlayer op = Bukkit.getOfflinePlayer(top.get(0).getKey());
        String name = op.getName();
        if (name == null || name.isEmpty()) return "&8---";
        return "&6" + name + " &8- &d" + top.get(0).getValue();
    }

    private static String dtcHealthColor(int health, int max) {
        double ratio = max <= 0 ? 0D : (double) health / max;
        if (ratio <= 0.25D) return "&c";
        if (ratio <= 0.60D) return "&e";
        return "&a";
    }

    /**
     * Citadel hold bar with {@code ::} floor ticks at each milestone and the 12:00 win.
     * Idle holograms still show the ticks so the structure is readable off-event.
     */
    private String citadelProgressBar() {
        KothManager km = plugin.getKothManager();
        try {
            if (km == null || !km.isRunning()) {
                return emptyCitadelBar(km);
            }
            KothEvent koth = km.getActiveKoth();
            if (koth == null || koth.getType() != KothEvent.KothType.CITADEL) {
                return emptyCitadelBar(km);
            }
            int maxTime = Math.max(koth.getCitadelWinSeconds(), 60);
            int progress = citadelLeadingProgress(koth);
            boolean contested = koth.getKothStatus() == KothEvent.KothStatus.CONTESTED;
            return ChatColor.translateAlternateColorCodes('&',
                    "&8[" + buildCitadelMilestoneBar(progress, maxTime, koth.getCitadelMilestones(), contested) + "&8]");
        } catch (Exception e) {
            return emptyCitadelBar(km);
        }
    }

    private String emptyCitadelBar(KothManager km) {
        int win = km != null ? km.getCitadelWinSeconds() : 720;
        List<Integer> miles = km != null
                ? km.getCitadelMilestones()
                : Arrays.asList(180, 420);
        return ChatColor.translateAlternateColorCodes('&',
                "&8[" + buildCitadelMilestoneBar(0, win, miles, false) + "&8]");
    }

    /** Controller hold, or the best locked/bleeding progress when the zone is empty or contested. */
    private int citadelLeadingProgress(KothEvent koth) {
        String controller = koth.getCitadelControllerKey();
        if (controller != null) {
            Integer held = koth.getCitadelProgress().get(controller);
            if (held != null) return held;
        }
        int best = 0;
        for (Integer value : koth.getCitadelProgress().values()) {
            if (value != null && value > best) best = value;
        }
        return best;
    }

    /**
     * 20-dash track with {@code ::} notches after 3:00 / 7:00 (config milestones) and at 12:00.
     * Gold ticks are locked floors; purple ticks are still ahead.
     */
    private String buildCitadelMilestoneBar(int progress, int max, List<Integer> milestones, boolean contested) {
        if (max <= 0) max = 1;
        int barLen = 20;
        int filled = Math.max(0, Math.min(barLen, (int) ((progress / (double) max) * barLen)));

        int[] tickSeconds = new int[barLen + 1];
        if (milestones != null) {
            for (Integer milestone : milestones) {
                if (milestone == null || milestone <= 0 || milestone >= max) continue;
                int slot = (int) Math.round(milestone * (double) barLen / max);
                if (slot < 1) slot = 1;
                if (slot > barLen - 1) slot = barLen - 1;
                tickSeconds[slot] = milestone;
            }
        }
        tickSeconds[barLen] = max;

        String fill = contested ? "&c" : "&d";
        String empty = "&7";
        StringBuilder sb = new StringBuilder();
        String lastColor = null;
        for (int i = 1; i <= barLen; i++) {
            String color = i <= filled ? fill : empty;
            if (!color.equals(lastColor)) {
                sb.append(color);
                lastColor = color;
            }
            sb.append("-");
            if (tickSeconds[i] > 0) {
                sb.append(progress >= tickSeconds[i] ? "&6" : "&5").append("::");
                lastColor = null;
            }
        }
        return sb.toString();
    }

    private static final DateTimeFormatter SEASON_END_DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    /** Calendar days until {@code season.map-end-date}; 0 once the end date is reached or passed. */
    private int getSeasonDaysLeft() {
        LocalDate end = resolveSeasonEndDate();
        if (end == null) return 0;
        long days = ChronoUnit.DAYS.between(LocalDate.now(), end);
        return (int) Math.max(0L, days);
    }

    private String getSeasonEndDateLabel() {
        String label = plugin.getConfig().getString("season.map-end-label", "").trim();
        if (!label.isEmpty()) return label;
        LocalDate end = resolveSeasonEndDate();
        return end != null ? end.format(SEASON_END_DATE_FMT) : "Unknown";
    }

    private double currentWeeklyPoints(Clan clan) {
        TeamSprintManager sprint = plugin.getTeamSprintManager();
        if (sprint == null) return clan == null ? 0D : clan.getWeeklyPoints();
        return sprint.currentWeeklyPoints(clan);
    }

    private List<Clan> topWeeklyClanRows() {
        ClanManager cm = plugin.getClanManager();
        if (cm == null) return Collections.emptyList();
        return new ArrayList<Clan>(cm.getAllClans()).stream()
                .sorted(Comparator.comparingDouble(this::boardWeeklyPoints).reversed())
                .limit(10)
                .collect(java.util.stream.Collectors.toList());
    }

    private List<Clan> topSeasonClanRows() {
        ClanManager cm = plugin.getClanManager();
        if (cm == null) return Collections.emptyList();
        List<Clan> top = cm.getTopClans();
        return top != null ? top : Collections.emptyList();
    }

    private double boardPoints(Clan clan) {
        if (clan == null) return 0D;
        ClanManager cm = plugin.getClanManager();
        return cm != null ? cm.getEffectivePoints(clan) : clan.getPoints();
    }

    private double boardWeeklyPoints(Clan clan) {
        if (clan == null) return 0D;
        ClanManager cm = plugin.getClanManager();
        return cm != null ? cm.getEffectiveWeeklyPoints(clan) : currentWeeklyPoints(clan);
    }

    private String formatSprintResetCountdown() {
        TeamSprintManager sprint = plugin.getTeamSprintManager();
        if (sprint == null) return "&7--";
        long ms = sprint.getNextResetMs() - System.currentTimeMillis();
        if (ms <= 0L) return "&e<1m";
        long sec = ms / 1000L;
        long days = sec / 86400L;
        long hours = (sec % 86400L) / 3600L;
        long minutes = (sec % 3600L) / 60L;
        if (days > 0L) {
            if (hours > 0L) return "&e" + days + "d " + hours + "h";
            return "&e" + days + "d";
        }
        if (hours > 0L) return "&e" + hours + "h " + minutes + "m";
        if (minutes > 0L) return "&e" + minutes + "m";
        return "&e<1m";
    }

    private LocalDate resolveSeasonEndDate() {
        String raw = plugin.getConfig().getString("season.map-end-date", "").trim();
        if (raw.isEmpty()) return null;
        try {
            return LocalDate.parse(raw, SEASON_END_DATE_FMT);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    /**
     * Capture streak bar for a standard KoTH hill. {@code hillFilter == null} accepts any active standard KoTH.
     */
    private String kothProgressBarForHill(KothHill hillFilter) {
        try {
            KothManager km = plugin.getKothManager();
            if (km == null || !km.isRunning()) return emptyKothBar();
            KothEvent koth = km.getActiveKoth();
            if (koth == null || koth.getType() != KothEvent.KothType.STANDARD) return emptyKothBar();
            if (hillFilter != null && koth.getHill() != hillFilter) return emptyKothBar();
            int maxTime = Math.max(koth.getMaxTime(), 1);
            int timeHeld = koth.getCapStreakSeconds();
            if (timeHeld <= 0) return emptyKothBar();
            return ChatColor.translateAlternateColorCodes('&', "&8[" + buildBar(timeHeld, maxTime) + "&8]");
        } catch (Exception e) {
            return emptyKothBar();
        }
    }

    private String buildBar(int current, int max) {
        if (max <= 0) max = 1;
        int filled = Math.max(0, Math.min(20, (int) ((double) current / max * 20)));
        StringBuilder sb = new StringBuilder("&a");
        for (int i = 0; i < filled; i++)       sb.append(":");
        sb.append("&7");
        for (int i = filled; i < 20; i++)      sb.append(":");
        return sb.toString();
    }

    /**
     * Seconds until the next HH:mm in {@code schedule} (server local day wrap), or {@link Long#MAX_VALUE}.
     */
    private long getNextScheduleSeconds(List<String> schedule) {
        if (schedule == null || schedule.isEmpty()) return Long.MAX_VALUE;

        try {
            java.time.LocalTime now = java.time.LocalTime.now();
            long minDiff = Long.MAX_VALUE;

            for (String timeStr : schedule) {
                String[] parts = timeStr.split(":");
                if (parts.length != 2) continue;
                int hour = Integer.parseInt(parts[0].trim());
                int min  = Integer.parseInt(parts[1].trim());
                java.time.LocalTime scheduledTime = java.time.LocalTime.of(hour, min);

                long diff = java.time.Duration.between(now, scheduledTime).getSeconds();
                if (diff < 0) diff += 24 * 60 * 60;

                minDiff = Math.min(minDiff, diff);
            }

            return minDiff == Long.MAX_VALUE ? Long.MAX_VALUE : minDiff;
        } catch (Exception e) {
            return Long.MAX_VALUE;
        }
    }

    /**
     * Calculates time until next scheduled event from a list of HH:mm times.
     * Returns formatted string like "2h 15m" or "45m" or "5m".
     */
    private String getNextScheduledTime(List<String> schedule) {
        long sec = getNextScheduleSeconds(schedule);
        return formatEtaFromSeconds(sec);
    }

    private String formatEtaFromSeconds(long sec) {
        if (sec == Long.MAX_VALUE) return "&7Not scheduled";
        long hours   = sec / 3600;
        long minutes = (sec % 3600) / 60;
        if (hours > 0) return "&e" + hours + "h " + minutes + "m";
        if (minutes > 0) return "&e" + minutes + "m";
        return "&e<1m";
    }

    private String normalizeHardpointZoneKey(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase();
    }

    private String formatClockMmSs(int seconds) {
        int safe = Math.max(0, seconds);
        int min = safe / 60;
        int sec = safe % 60;
        return String.format("%d:%02d", min, sec);
    }

    /** Short value for holos: {@code &a&lFREE &8(&f3&8/&f6&7)} or {@code &6&l$450}. */
    private String formatRepairStatus(Player player) {
        if (player == null || plugin.getRepairManager() == null) return "&6&l$0";
        int freeLeft = plugin.getRepairManager().getRemainingFreeRepairs(player);
        int freeTotal = plugin.getRepairManager().getMaxFreeRepairs(player);
        if (freeLeft > 0) {
            return "&a&lFREE &8(&f" + freeLeft + "&8/&f" + freeTotal + "&8)";
        }
        return "&6&l$" + df.format(plugin.getRepairManager().getRepairCost(player));
    }

    private String formatEtaColoredForLadder(long sec) {
        if (sec <= 0L) return "&aLIVE";
        if (sec == Long.MAX_VALUE) return "&7--";
        long hours   = sec / 3600;
        long minutes = (sec % 3600) / 60;
        if (hours > 0) {
            if (minutes > 0) return "&e" + hours + "h &7" + minutes + "m";
            return "&e" + hours + "h";
        }
        if (minutes > 0) return "&e" + minutes + "m";
        return "&e<1m";
    }

    private List<String> getCachedEventsLadderLines() {
        long now = System.currentTimeMillis();
        if (!eventsLadderCache.isEmpty() && now - eventsLadderCacheAtMs < 1000L) {
            return eventsLadderCache;
        }
        List<String> built = buildEventsLadderLines();
        eventsLadderCache = built;
        eventsLadderCacheAtMs = now;
        return built;
    }

    private List<String> buildEventsLadderLines() {
        List<UpcomingEventRow> rows = new ArrayList<>();

        KothManager km = plugin.getKothManager();
        if (km != null) {
            rows.add(new UpcomingEventRow(0, "KoTH", km.getSecondsUntilNext(KothEvent.KothType.STANDARD)));
        }

        ApexEnvoy envoy = plugin.getEnvoyManager();
        if (envoy != null) {
            rows.add(new UpcomingEventRow(1, "Supply Drops", envoy.getSecondsUntilNextSupplyDropStart()));
        }

        if (plugin.getHardpointManager() != null) {
            long hpSec = plugin.getHardpointManager().isActive()
                    ? 0L
                    : getNextScheduleSeconds(plugin.getHardpointManager().getScheduledTimes());
            rows.add(new UpcomingEventRow(2, "Hardpoint", hpSec));
        }

        if (km != null) {
            rows.add(new UpcomingEventRow(3, "Citadel", km.getSecondsUntilNext(KothEvent.KothType.CITADEL)));
        }

        if (plugin.getBossManager() != null) {
            long bSec = plugin.getBossManager().isActive()
                    ? 0L
                    : plugin.getBossManager().getNextScheduleSeconds();
            if (bSec >= 0L) {
                rows.add(new UpcomingEventRow(4, "Boss", bSec));
            }
        }

        EventManager em = plugin.getEventManager();
        if (em != null) {
            long ms = em.getMillisUntilNextAutoMiniGame();
            long sec = ms == Long.MAX_VALUE ? Long.MAX_VALUE : (ms == 0L ? 0L : Math.max(0L, ms / 1000L));
            rows.add(new UpcomingEventRow(5, em.getScheduledMinigameDisplayName(), sec));
        }

        FishingManager fishing = plugin.getFishingManager();
        if (fishing != null) {
            long sec = fishing.getSecondsUntilNextContest();
            if (fishing.isContestActive() || sec != Long.MAX_VALUE) {
                rows.add(new UpcomingEventRow(6, "Fishing Contest", sec));
            }
        }

        GrindingMobManager grinding = plugin.getGrindingMobManager();
        if (grinding != null) {
            long sec = grinding.getSecondsUntilNextSilverfishContest();
            if (grinding.isSilverfishContestActive() || sec != Long.MAX_VALUE) {
                rows.add(new UpcomingEventRow(7, "Silverfish Contest", sec));
            }
        }

        addTargetBloodbathRow(rows);

        DTCManager dtc = plugin.getDTCManager();
        if (dtc != null && dtc.isEnabled()) {
            long sec = dtc.isActive() ? 0L : dtc.getSecondsUntilNext();
            if (dtc.isActive() || sec != Long.MAX_VALUE) {
                rows.add(new UpcomingEventRow(9, "Destroy The Core", sec));
            }
        }

        LockedAirdropManager lockedDrop = plugin.getLockedAirdropManager();
        if (lockedDrop != null) {
            long sec = lockedDrop.getSecondsUntilNextDrop();
            if (lockedDrop.isActive() || sec != Long.MAX_VALUE) {
                rows.add(new UpcomingEventRow(10, "Locked Drop", sec));
            }
        }

        Collections.sort(rows);

        List<String> lines = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            UpcomingEventRow r = rows.get(i);
            String eta = r.etaOverride != null ? r.etaOverride : formatEtaColoredForLadder(r.secondsUntil);
            if (r.secondsUntil <= 0L) {
                lines.add("&e" + r.label + " &7» " + eta);
            } else if (i == 0) {
                lines.add("&f" + r.label + " &7» " + eta);
            } else {
                lines.add("&7" + r.label + " &7» " + eta);
            }
        }
        return lines;
    }

    /**
     * Target and Bloodbath rotate on a shared cooldown, so they share one TAB row
     * labeled as whichever is live or next.
     */
    private void addTargetBloodbathRow(List<UpcomingEventRow> rows) {
        TargetEventManager target = plugin.getTargetEventManager();
        BloodbathManager bloodbath = plugin.getBloodbathManager();
        BloodbathEventManager bloodbathEvent = plugin.getBloodbathEventManager();

        boolean targetLive = target != null && target.isActive();
        boolean bloodbathLive = (bloodbath != null && bloodbath.isActive())
                || (bloodbathEvent != null && bloodbathEvent.isActive());

        if (targetLive) {
            rows.add(new UpcomingEventRow(8, "Target", 0L));
            return;
        }
        if (bloodbathLive) {
            rows.add(new UpcomingEventRow(8, "Bloodbath", 0L));
            return;
        }

        boolean bloodbathEnabled = bloodbath != null && bloodbath.isEnabled();
        boolean bloodbathNext = plugin.isBloodbathTurn()
                || (bloodbathEnabled && bloodbath.isBloodbathTurn());
        String label = bloodbathNext ? "Bloodbath" : "Target";

        // Shared warzone-event clock. Do not min Target + both Bloodbath
        // managers — the unused duplicate always reported 60s and pinned TAB.
        long sec;
        if (bloodbathEnabled) {
            sec = bloodbath.getSecondsUntilCanStart();
        } else if (bloodbathNext && bloodbathEvent != null) {
            sec = bloodbathEvent.getSecondsUntilCanStart();
        } else if (target != null) {
            sec = target.getSecondsUntilCanStart();
        } else {
            sec = 0L;
        }

        if (sec <= 0L) {
            rows.add(new UpcomingEventRow(8, label, 1L, "&eSoon"));
        } else {
            rows.add(new UpcomingEventRow(8, label, sec));
        }
    }

    private int votePartyVotes() {
        if (plugin.getVoteManager() == null) return 0;
        return plugin.getVoteManager().getPartyVotes();
    }

    private int votePartyGoal() {
        if (plugin.getVoteManager() == null) return gg.theapex.core.managers.VoteManager.PARTY_GOAL;
        return plugin.getVoteManager().getPartyGoal();
    }

    private static final class UpcomingEventRow implements Comparable<UpcomingEventRow> {
        private final int tieBreak;
        private final String label;
        private final long secondsUntil;
        private final String etaOverride;

        private UpcomingEventRow(int tieBreak, String label, long secondsUntil) {
            this(tieBreak, label, secondsUntil, null);
        }

        private UpcomingEventRow(int tieBreak, String label, long secondsUntil, String etaOverride) {
            this.tieBreak = tieBreak;
            this.label = label;
            this.secondsUntil = secondsUntil;
            this.etaOverride = etaOverride;
        }

        @Override
        public int compareTo(UpcomingEventRow o) {
            int c = Long.compare(this.secondsUntil, o.secondsUntil);
            return c != 0 ? c : Integer.compare(this.tieBreak, o.tieBreak);
        }
    }
}
