package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;

/**
 * Lunar Client (Apollo) HCF-style nametags for Lunar viewers:
 * <pre>
 *   [TEAM]     ← above (only when in a team)
 *   Name       ← no rank prefix; green teammates / red enemies / white solos
 * </pre>
 * Relation colours are per-viewer (Apollo recipients). Purchased team nametag
 * colours are ignored here so enemy tags always read red.
 * Apollo renders {@code lines.get(0)} nearest the entity (bottom), so lines
 * are added bottom → top. Non-Lunar players keep TAB / vanilla nametags.
 *
 * All Apollo API references live in the nested {@link Bridge} class so this
 * hook is a silent no-op when the Apollo-Bukkit plugin is not installed.
 */
public final class LunarNametagHook {

    /** null = not checked yet; TRUE/FALSE cached after first use. */
    private static Boolean apolloPresent;
    private static BukkitTask refreshTask;

    private LunarNametagHook() {}

    private static boolean isAvailable() {
        // Do not permanently cache a failed early lookup. During plugin
        // reloads Apollo can become available after ApexCore has started.
        if (!Boolean.TRUE.equals(apolloPresent)) {
            apolloPresent = Bukkit.getPluginManager().isPluginEnabled("Apollo-Bukkit");
        }
        return apolloPresent;
    }

    /** Re-check on reloads / late enables. */
    public static void invalidate() {
        apolloPresent = null;
        LunarStaffHook.invalidate();
    }

    /**
     * Starts the periodic Apollo name/clan refresh.
     * Safe to call more than once; replaces any previous task.
     */
    public static void start(ApexCore plugin) {
        if (plugin == null) return;
        stop();
        // Slow fallback only — clan/staff/join paths push tags immediately via
        // updateTeamTag. A 2s full O(n²) refresh floods Lunar clients.
        refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                // Apply regular HCF nametags FIRST so they're the baseline.
                // Staff/freeze tags must be applied AFTER to override them.
                if (isAvailable()) {
                    refreshAll();
                    refreshAllClanTeams();
                }
                // Staff tags, freeze tags, NMS reveal, and scoreboard
                // visibility are applied last so they override regular tags.
                LunarStaffHook.refreshAll();
            }
        }, 100L, 100L);
    }

    public static void stop() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    /**
     * Drops Apollo nametag overlay for a player who has left (or is leaving)
     * so Lunar cannot pin a ghost model with the old UUID.
     */
    public static void reset(UUID playerId) {
        if (playerId == null || !isAvailable()) return;
        try {
            Bridge.reset(playerId);
        } catch (NoClassDefFoundError | Exception ignored) {
            // Apollo missing or API mismatch — never break quit flow.
        }
    }

    /**
     * Pushes HCF-style lines for {@code player} to every Lunar Client viewer.
     * {@code clan} may be null (name only).
     */
    public static void updateTeamTag(Player player, Clan clan) {
        if (player == null || !isAvailable()) return;
        try {
            Bridge.apply(player, clan);
        } catch (NoClassDefFoundError | Exception ignored) {
            // Apollo missing or API mismatch — never break nametag flow.
        }
    }

    /** Re-broadcasts every online player's Apollo nametag. */
    public static void refreshAll() {
        if (!isAvailable()) return;
        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getClanManager() == null) return;
        gg.theapex.core.managers.StaffManager staffManager =
                plugin.getStaffManager();
        for (Player online : Bukkit.getOnlinePlayers()) {
            // Staff and frozen players have dedicated Apollo tags. Sending a
            // normal tag first and replacing it again in the same tick causes
            // a visible one-frame flash on Lunar Client.
            if (staffManager != null
                    && (staffManager.isInStaffMode(online)
                    || staffManager.isFrozen(online))) {
                continue;
            }
            updateTeamTag(online,
                    plugin.getClanManager().getClanByPlayer(online));
        }
    }


    /**
     * Builds the HCF-style nametag lines (name and clan/target tag) for
     * {@code player} as seen by {@code viewer}. Used by {@link LunarStaffHook}
     * to force invisible players' nametags visible to staff while preserving
     * the full HCF colour scheme.
     *
     * @param player the target whose nametag is being built
     * @param clan   the target's clan (may be {@code null})
     * @param viewer the player viewing the nametag
     * @return ordered list of Adventure components (bottom → top)
     */
    public static java.util.List<net.kyori.adventure.text.Component> buildHcfLines(
            Player player, Clan clan, Player viewer) {
        return Bridge.buildHcfLines(player, clan, viewer);
    }

    // ── Clan Team View (Lunar TeamModule) ──────────────────────────────────

    /**
     * Updates Team View for {@code player} on Lunar Client.
     * Clan members as green markers, or same-side TDM teammates during a match.
     */
    public static void updateClanTeam(Player player) {
        if (player == null || !isAvailable()) return;
        try {
            Bridge.updateClanTeamMembers(player);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /**
     * Resets (clears) the clan team view for {@code player} on Lunar Client.
     * Called when a player leaves or disbands their clan.
     */
    public static void resetClanTeam(Player player) {
        if (player == null || !isAvailable()) return;
        try {
            Bridge.resetClanTeamMembers(player);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /** Refreshes clan team views for all online players (called from periodic task). */
    public static void refreshAllClanTeams() {
        if (!isAvailable()) return;
        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getClanManager() == null) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            updateClanTeam(online);
        }
    }

    // ── Apollo API isolation ─────────────────────────────────────────────────

    private static final class Bridge {

        static void reset(UUID playerId) {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (module == null) return;
            com.lunarclient.apollo.recipients.Recipients everyone =
                    com.lunarclient.apollo.recipients.Recipients.ofEveryone();
            module.resetNametag(everyone, playerId);
        }

        static void apply(Player player, Clan clan) {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (module == null) return;

            // Clan relation colors are viewer-specific: green for members of
            // the viewer's clan, red for every other clan. The staff-mode
            // visibility hook runs afterward and keeps invisible tags visible.
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                        com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(viewer.getUniqueId());
                if (!apolloViewer.isPresent()) continue;

                java.util.List<net.kyori.adventure.text.Component> lines =
                        buildHcfLines(player, clan, viewer);
                module.overrideNametag(
                        apolloViewer.get(),
                        player.getUniqueId(),
                        com.lunarclient.apollo.module.nametag.Nametag.builder()
                                .lines(lines)
                                .build());
            }
        }
        /**
         * Builds the per-viewer HCF nametag lines (bottom → top):
         * coloured name (+bounty), clan/target tag.
         */
        static java.util.List<net.kyori.adventure.text.Component> buildHcfLines(
                Player player, Clan clan, Player viewer) {
            ApexCore plugin = ApexCore.getInstance();
            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer legacy =
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection();

            // Solo anonymous matches (FFA / Hunger Games): white IGN only for
            // non-staff viewers so clan colour / tags cannot mark teammates.
            if (hidesClanIdentity(plugin, player) && !isStaffViewer(plugin, viewer)) {
                java.util.List<net.kyori.adventure.text.Component> anon =
                        new java.util.ArrayList<net.kyori.adventure.text.Component>();
                anon.add(legacy.deserialize("\u00A7f" + player.getName()));
                return anon;
            }

            String bounty = NametagHook.getBountySuffix(player);
            String tdmSide = tdmSide(plugin, player);
            String viewerTdmSide = tdmSide(plugin, viewer);
            boolean tdmMatch = tdmSide != null && viewerTdmSide != null;
            boolean teammate = isTeammate(plugin, viewer, clan, player);
            boolean eventTarget = isEventTarget(plugin, player);
            boolean relicHolder = isRelicHolder(player);

            // Relationship colour is the fallback. Like Pool/FFA, an
            // equipped cosmetic tag and Vault rank colour take precedence.
            // During TDM the RED/BLUE relation always wins so a clanmate on
            // the other side is not green.
            String relColor;
            if (eventTarget) {
                relColor = "\u00A7c";
            } else if (teammate) {
                relColor = "\u00A7a";
            } else if (tdmMatch || clan != null) {
                relColor = "\u00A7c";
            } else {
                relColor = "\u00A7f";
            }

            String nameLine = relColor + player.getName() + bounty;
            if (!tdmMatch) {
                try {
                    if (plugin != null && plugin.getChatTagManager() != null) {
                        gg.theapex.core.managers.ChatTagManager tagManager = plugin.getChatTagManager();
                        StringBuilder decoratedName = new StringBuilder();
                        String activeTagId = tagManager.getActiveTagId(player);
                        if (activeTagId != null && !"default".equalsIgnoreCase(activeTagId)) {
                            String activeTag = tagManager.getActiveTagDisplay(player);
                            if (activeTag != null && !activeTag.trim().isEmpty()) {
                                decoratedName.append(activeTag.trim()).append(' ');
                            }
                        }
                        decoratedName.append(tagManager.getRankColoredName(player));
                        decoratedName.append(bounty);
                        nameLine = decoratedName.toString();
                    }
                } catch (Throwable ignored) {
                }
            }

            java.util.List<net.kyori.adventure.text.Component> lines =
                    new java.util.ArrayList<net.kyori.adventure.text.Component>();

            // Bottom -> top, matching Pool/FFA's name + faction stack.
            // Health is supplied separately by the Bukkit showhealth objective.
            lines.add(legacy.deserialize(nameLine));
            if (eventTarget) {
                lines.add(legacy.deserialize("\u00A74\u00A7l[TARGET]"));
            } else if (tdmSide != null) {
                String display = "red".equals(tdmSide) ? "RED" : "BLUE";
                lines.add(legacy.deserialize("\u00A78[" + relColor + display + "\u00A78]"));
            } else if (clan != null) {
                String tag = clan.getTag();
                String display = (tag != null && !tag.isEmpty()) ? tag.toUpperCase() : clan.getName();
                lines.add(legacy.deserialize("\u00A78[" + relColor + display + "\u00A78]"));
            }
            if (relicHolder) {
                lines.add(legacy.deserialize("\u00A76\u00A7l[RELIC]"));
            }
            return lines;
        }

        private static boolean hidesClanIdentity(ApexCore plugin, Player player) {
            return plugin != null
                    && plugin.getEventManager() != null
                    && plugin.getEventManager().hidesClanIdentity(player);
        }

        private static boolean isStaffViewer(ApexCore plugin, Player viewer) {
            return plugin != null
                    && plugin.getStaffManager() != null
                    && viewer != null
                    && plugin.getStaffManager().isInStaffMode(viewer);
        }

        private static boolean isEventTarget(ApexCore plugin, Player player) {
            return plugin != null
                    && plugin.getTargetEventManager() != null
                    && plugin.getTargetEventManager().isTarget(player);
        }

        private static boolean isRelicHolder(Player player) {
            return gg.theapex.core.events.RelicEvent.isHolder(player);
        }

        private static boolean isTeammate(ApexCore plugin, Player viewer, Clan targetClan, Player target) {
            gg.theapex.core.events.TDMEvent tdm = gg.theapex.core.events.TDMEvent.activeOf(plugin);
            if (tdm != null && viewer != null && target != null) {
                String viewerTeam = tdm.getTeam(viewer.getUniqueId());
                String targetTeam = tdm.getTeam(target.getUniqueId());
                if (viewerTeam != null && targetTeam != null) {
                    return viewerTeam.equals(targetTeam);
                }
                if (viewerTeam != null) {
                    return false;
                }
            }
            if (targetClan == null || plugin == null || plugin.getClanManager() == null) return false;
            Clan viewerClan = plugin.getClanManager().getClanByPlayer(viewer);
            return viewerClan != null
                    && viewerClan.getId() != null
                    && viewerClan.getId().equals(targetClan.getId());
        }

        private static String tdmSide(ApexCore plugin, Player player) {
            if (player == null) return null;
            gg.theapex.core.events.TDMEvent tdm = gg.theapex.core.events.TDMEvent.activeOf(plugin);
            return tdm == null ? null : tdm.getTeam(player.getUniqueId());
        }

        // ── Clan / TDM Team View ──────────────────────────────────────────

        private static final java.awt.Color CLAN_MARKER_COLOR = new java.awt.Color(0, 170, 0);
        private static final java.awt.Color TDM_RED_MARKER = new java.awt.Color(255, 45, 45);
        private static final java.awt.Color TDM_BLUE_MARKER = new java.awt.Color(45, 90, 255);

        /**
         * Sends clan members as green team markers to {@code player}'s Lunar
         * Team View, with live locations. During TDM this is the same-side
         * RED/BLUE roster instead. Mirrors FFA's
         * {@code FFANameTagHandler.setTeamMembers}.
         */
        static void updateClanTeamMembers(Player player) {
            com.lunarclient.apollo.module.team.TeamModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.team.TeamModule.class);
            if (module == null) return;

            ApexCore plugin = ApexCore.getInstance();
            if (plugin == null) return;

            gg.theapex.core.events.TDMEvent tdm = gg.theapex.core.events.TDMEvent.activeOf(plugin);
            if (tdm != null && plugin.getEventManager() != null
                    && plugin.getEventManager().isPlayerInEvent(player)) {
                updateTdmTeamMembers(player, tdm);
                return;
            }

            // Solo anonymous matches: no clan GPS for participants.
            if (hidesClanIdentity(plugin, player)) {
                resetClanTeamMembers(player);
                return;
            }

            if (plugin.getClanManager() == null) return;
            Clan clan = plugin.getClanManager().getClanByPlayer(player);
            if (clan == null) {
                resetClanTeamMembers(player);
                return;
            }

            java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloPlayer =
                    com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(player.getUniqueId());
            if (!apolloPlayer.isPresent()) return;

            java.util.List<Player> onlineMembers = clan.getOnlineMembers();
            java.util.List<com.lunarclient.apollo.module.team.TeamMember> members =
                    new java.util.ArrayList<>();

            for (Player member : onlineMembers) {
                if (member.equals(player)) continue;
                // Outsiders must not see match players as GPS pins.
                if (hidesClanIdentity(plugin, member)) continue;
                org.bukkit.Location loc = member.getLocation();
                members.add(com.lunarclient.apollo.module.team.TeamMember.builder()
                        .playerUuid(member.getUniqueId())
                        .displayName(net.kyori.adventure.text.Component.text()
                                .content(member.getName())
                                .decorate(net.kyori.adventure.text.format.TextDecoration.BOLD)
                                .color(net.kyori.adventure.text.format.NamedTextColor.DARK_GREEN)
                                .build())
                        .markerColor(CLAN_MARKER_COLOR)
                        .location(com.lunarclient.apollo.common.location.ApolloLocation.builder()
                                .world(loc.getWorld().getName())
                                .x(loc.getX())
                                .y(loc.getY())
                                .z(loc.getZ())
                                .build())
                        .build());
            }

            module.updateTeamMembers(apolloPlayer.get(), members);
        }

        /**
         * Same Apollo Team View as clans, but the roster is the viewer's TDM
         * side. Late-join spectators with no side get an empty roster so clan
         * markers do not leak through the match.
         */
        static void updateTdmTeamMembers(Player player, gg.theapex.core.events.TDMEvent tdm) {
            com.lunarclient.apollo.module.team.TeamModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.team.TeamModule.class);
            if (module == null) return;

            java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloPlayer =
                    com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(player.getUniqueId());
            if (!apolloPlayer.isPresent()) return;

            String team = tdm.getTeam(player.getUniqueId());
            if (team == null) {
                resetClanTeamMembers(player);
                return;
            }

            boolean red = "red".equals(team);
            java.awt.Color marker = red ? TDM_RED_MARKER : TDM_BLUE_MARKER;
            net.kyori.adventure.text.format.NamedTextColor nameColor = red
                    ? net.kyori.adventure.text.format.NamedTextColor.RED
                    : net.kyori.adventure.text.format.NamedTextColor.BLUE;

            java.util.List<com.lunarclient.apollo.module.team.TeamMember> members =
                    new java.util.ArrayList<>();
            for (Player member : tdm.getOnlineTeammates(player.getUniqueId())) {
                org.bukkit.Location loc = member.getLocation();
                members.add(com.lunarclient.apollo.module.team.TeamMember.builder()
                        .playerUuid(member.getUniqueId())
                        .displayName(net.kyori.adventure.text.Component.text()
                                .content(member.getName())
                                .decorate(net.kyori.adventure.text.format.TextDecoration.BOLD)
                                .color(nameColor)
                                .build())
                        .markerColor(marker)
                        .location(com.lunarclient.apollo.common.location.ApolloLocation.builder()
                                .world(loc.getWorld().getName())
                                .x(loc.getX())
                                .y(loc.getY())
                                .z(loc.getZ())
                                .build())
                        .build());
            }

            module.updateTeamMembers(apolloPlayer.get(), members);
        }

        /** Clears all clan team markers for {@code player} on Lunar Team View. */
        static void resetClanTeamMembers(Player player) {
            com.lunarclient.apollo.module.team.TeamModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.team.TeamModule.class);
            if (module == null) return;

            java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloPlayer =
                    com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(player.getUniqueId());
            if (!apolloPlayer.isPresent()) return;

            module.resetTeamMembers(apolloPlayer.get());
        }


    }
}
