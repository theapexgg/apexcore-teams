package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.StaffManager;
import gg.theapex.core.utils.StaffVisibilityUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Lunar Client (Apollo) staff-mode integration:
 * <ul>
 *   <li><b>Staff nametag</b> — LuckPerms rank line above staff members,
 *       visible only to other staff on Lunar Client. Shows a {@code *} prefix
 *       on the name when the staff member is vanished.</li>
 *   <li><b>Staff waypoint</b> — On-screen marker pointing to each staff member's
 *       location with their name, visible only to other staff on Lunar Client.
 *       Updates live as they move.</li>
 *   <li><b>Staff team</b> — Lunar Client Team View mod integration so staff
 *       can see each other on the team HUD with markers. Only active staff
 *       are added to the team.</li>
 *   <li><b>Invisible player nametags</b> — Forces all player nametags to be
 *       visible to staff on Lunar Client, even if the player has an
 *       invisibility potion effect.</li>
 *   <li><b>Freeze tag</b> — {@code [FROZEN]} nametag on frozen players,
 *       visible to all Lunar viewers.</li>
 * </ul>
 *
 * All Apollo API references live in the nested {@link Bridge} class so this
 * hook is a silent no-op when the Apollo-Bukkit plugin is not installed.
 * Follows the same isolation pattern as {@link LunarNametagHook} and
 * {@link LunarTargetHook}.
 */
public final class LunarStaffHook {

    private static Boolean apolloPresent;

    private LunarStaffHook() {}

    private static boolean isAvailable() {
        // A false result must be recoverable: on reloads Apollo may finish
        // enabling after ApexCore's first availability check.
        if (!Boolean.TRUE.equals(apolloPresent)) {
            apolloPresent = Bukkit.getPluginManager().isPluginEnabled("Apollo-Bukkit");
        }
        return apolloPresent;
    }

    public static void invalidate() {
        apolloPresent = null;
    }

    // ── Staff Mode Nametag ────────────────────────────────────────────────

    /**
     * Applies (or refreshes) the staff nametag override for {@code player}.
     * Shows {@code [STAFF]} to other staff on Lunar, or {@code [STAFF] [VANISH]}
     * if the player is also vanished.
     */
    public static void applyStaffTag(Player player) {
        if (player == null) return;
        try {
            // TAB prefix for non-Lunar viewers
            me.neznamy.tab.api.TabAPI tabApi = me.neznamy.tab.api.TabAPI.getInstance();
            if (tabApi != null) {
                me.neznamy.tab.api.TabPlayer tabPlayer = tabApi.getPlayer(player.getUniqueId());
                if (tabPlayer != null && tabApi.getNameTagManager() != null) {
                    tabApi.getNameTagManager().setPrefix(tabPlayer, "\u00A77[\u00A7dStaff\u00A77] ");
                }
            }
        } catch (NoClassDefFoundError | Exception ignored) {
        }
        if (!isAvailable()) return;
        try {
            Bridge.applyStaffNametag(player);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /** Clears the staff nametag override, waypoint, team, and invisible player tags. */
    public static void clearStaffTag(Player player) {
        if (player == null) return;

        // Clear TAB prefix for non-Lunar viewers
        try {
            me.neznamy.tab.api.TabAPI tabApi = me.neznamy.tab.api.TabAPI.getInstance();
            if (tabApi != null) {
                me.neznamy.tab.api.TabPlayer tabPlayer = tabApi.getPlayer(player.getUniqueId());
                if (tabPlayer != null && tabApi.getNameTagManager() != null) {
                    tabApi.getNameTagManager().setPrefix(tabPlayer, "");
                }
            }
        } catch (NoClassDefFoundError | Exception ignored) {
        }

        // Restore normal nametag via NametagHook
        try {
            ApexCore plugin = ApexCore.getInstance();
            if (plugin != null && plugin.getClanManager() != null) {
                gg.theapex.core.data.Clan clan = plugin.getClanManager().getClanByPlayer(player);
                NametagHook.update(player, clan);
            }
        } catch (Exception ignored) {
        }

        if (!isAvailable()) return;
        try {
            Bridge.clearStaffNametag(player);
            Bridge.clearStaffWaypoint(player);
            Bridge.resetStaffTeam(player);
            Bridge.clearInvisiblePlayerTags(player);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
        // The staff Team View temporarily replaces the clan team. Restore the
        // player's normal clan roster immediately instead of waiting 10 ticks.
        LunarNametagHook.updateClanTeam(player);
        // NMS: restore real metadata so invisible players are hidden again
        StaffVisibilityUtil.restoreAllTo(player);
    }

    // ── Freeze Glow + Nametag ─────────────────────────────────────────────

    /** Applies {@code [FROZEN]} nametag for all Lunar viewers. */
    public static void applyFreeze(Player target) {
        if (target == null || !isAvailable()) return;
        try {
            Bridge.applyFreeze(target);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /** Clears freeze nametag, restoring the normal view. */
    public static void clearFreeze(Player target) {
        if (target == null) return;
        clearFreeze(target.getUniqueId());
    }

    public static void clearFreeze(UUID playerId) {
        if (playerId == null || !isAvailable()) return;
        try {
            Bridge.clearFreeze(playerId);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    // ── Refresh ───────────────────────────────────────────────────────────

    /**
     * Re-broadcasts staff and freeze tags for all online players.
     * Called on join and during periodic refresh.
     */
    public static void refreshAll() {
        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getStaffManager() == null) return;
        StaffManager sm = plugin.getStaffManager();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (sm.isInStaffMode(online)) {
                applyStaffTag(online);
                // NMS: make invisible players visible to this staff member
                StaffVisibilityUtil.revealAllTo(online);
                // Scoreboard: refresh team visibility (canSeeFriendlyInvisibles +
                // NameTagVisibility.ALWAYS) — TAB may have created new teams
                StaffVisibilityUtil.refreshStaffScoreboard(online);
            }
            if (sm.isFrozen(online)) {
                applyFreeze(online);
            }
        }
        // Refresh forced nametags for staff viewers (Apollo only)
        if (!isAvailable()) return;
        try {
            Bridge.refreshInvisiblePlayerTags();
        } catch (NoClassDefFoundError | Exception ignored) {
        }
        try {
            // Team updates run after clan teams so active staff viewers get
            // the staff roster as their final Apollo Team View state.
            Bridge.refreshStaffTeam();
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    // ── Apollo API isolation ──────────────────────────────────────────────

    private static final class Bridge {

        private static final java.awt.Color TEAM_MARKER_COLOR = new java.awt.Color(170, 0, 170);
        private static final java.util.Map<UUID, Boolean> TEAMVIEW_ENABLED_BEFORE_STAFF =
                new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.util.Map<UUID, Boolean> APOLLO_TEAMS_BEFORE_STAFF =
                new java.util.concurrent.ConcurrentHashMap<>();

        static void refreshInvisiblePlayerTags() {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (module == null) return;

            ApexCore plugin = ApexCore.getInstance();
            if (plugin == null || plugin.getStaffManager() == null) return;
            StaffManager sm = plugin.getStaffManager();

            // For each staff viewer in staff mode, force all non-staff players'
            // nametags visible via Apollo — this bypasses vanilla invisibility
            // so staff can always see everyone's names. The full HCF nametag
            // (team colours, clan tag, bounty) is preserved.
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!sm.isInStaffMode(viewer)) continue;

                java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                        com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(viewer.getUniqueId());
                if (!apolloViewer.isPresent()) continue;

                // Apollo exposes separate switches for the Nametag mod, its
                // renderer, the in-game toggle and the Lunar logo. Pool/FFA
                // relies on these being active; staff mode forces all four so
                // the API override also renders for invisible entities.
                com.lunarclient.apollo.module.modsetting.ModSettingModule modSettings =
                        com.lunarclient.apollo.Apollo.getModuleManager().getModule(
                                com.lunarclient.apollo.module.modsetting.ModSettingModule.class);
                if (modSettings != null) {
                    modSettings.getOptions().set(apolloViewer.get(),
                            com.lunarclient.apollo.mods.impl.ModNametag.ENABLED, true);
                    modSettings.getOptions().set(apolloViewer.get(),
                            com.lunarclient.apollo.mods.impl.ModNametag.NAMETAG, true);
                    modSettings.getOptions().set(apolloViewer.get(),
                            com.lunarclient.apollo.mods.impl.ModNametag.TOGGLE_NAMETAGS, true);
                    modSettings.getOptions().set(apolloViewer.get(),
                            com.lunarclient.apollo.mods.impl.ModNametag.NAMETAG_LOGO, true);
                }

                for (Player target : Bukkit.getOnlinePlayers()) {
                    if (target.equals(viewer)) continue;
                    // Skip staff in staff mode — they already have staff nametags
                    if (sm.isInStaffMode(target)) continue;
                    // Skip frozen players — they have [FROZEN] nametags
                    if (sm.isFrozen(target)) continue;

                    gg.theapex.core.data.Clan clan = plugin.getClanManager() != null
                            ? plugin.getClanManager().getClanByPlayer(target) : null;
                    java.util.List<net.kyori.adventure.text.Component> lines =
                            LunarNametagHook.buildHcfLines(target, clan, viewer);

                    module.overrideNametag(
                            apolloViewer.get(),
                            target.getUniqueId(),
                            com.lunarclient.apollo.module.nametag.Nametag.builder()
                                    .lines(lines)
                                    .build());
                }
            }
        }

        static void clearInvisiblePlayerTags(Player staffPlayer) {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (module == null) return;

            java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                    com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(staffPlayer.getUniqueId());
            if (!apolloViewer.isPresent()) return;

            // Reset all nametag overrides this staff viewer had for non-staff players
            ApexCore plugin = ApexCore.getInstance();
            if (plugin == null || plugin.getStaffManager() == null) return;
            StaffManager sm = plugin.getStaffManager();

            for (Player target : Bukkit.getOnlinePlayers()) {
                if (target.equals(staffPlayer)) continue;
                if (sm.isInStaffMode(target)) continue;
                if (sm.isFrozen(target)) continue;

                module.resetNametag(apolloViewer.get(), target.getUniqueId());

                // Restore normal HCF nametag for this viewer
                if (plugin.getClanManager() != null) {
                    gg.theapex.core.data.Clan clan = plugin.getClanManager().getClanByPlayer(target);
                    LunarNametagHook.updateTeamTag(target, clan);
                }
            }
        }

        static void refreshStaffTeam() {
            com.lunarclient.apollo.module.team.TeamModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.team.TeamModule.class);
            if (module == null) return;

            ApexCore plugin = ApexCore.getInstance();
            if (plugin == null || plugin.getStaffManager() == null) return;
            StaffManager sm = plugin.getStaffManager();

            java.util.List<Player> staffOnline = new java.util.ArrayList<>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (sm.isInStaffMode(online)) {
                    staffOnline.add(online);
                }
            }

            com.lunarclient.apollo.module.modsetting.ModSettingModule modSettings =
                    com.lunarclient.apollo.Apollo.getModuleManager().getModule(
                            com.lunarclient.apollo.module.modsetting.ModSettingModule.class);

            // Each active staff member receives every other active staff member
            // as their Apollo team. Lunar renders these members above heads,
            // on the minimap and in Direction HUD.
            for (Player viewer : staffOnline) {
                java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                        com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(viewer.getUniqueId());
                if (!apolloViewer.isPresent()) continue;

                if (modSettings != null) {
                    UUID viewerId = viewer.getUniqueId();
                    TEAMVIEW_ENABLED_BEFORE_STAFF.putIfAbsent(viewerId, Boolean.TRUE.equals(
                            modSettings.getStatus(apolloViewer.get(),
                                    com.lunarclient.apollo.mods.impl.ModTeamView.ENABLED)));
                    APOLLO_TEAMS_BEFORE_STAFF.putIfAbsent(viewerId, Boolean.TRUE.equals(
                            modSettings.getStatus(apolloViewer.get(),
                                    com.lunarclient.apollo.mods.impl.ModTeamView.APOLLO_TEAMS)));
                    modSettings.getOptions().set(
                            apolloViewer.get(), com.lunarclient.apollo.mods.impl.ModTeamView.ENABLED, true);
                    modSettings.getOptions().set(
                            apolloViewer.get(), com.lunarclient.apollo.mods.impl.ModTeamView.APOLLO_TEAMS, true);
                }

                java.util.List<com.lunarclient.apollo.module.team.TeamMember> members =
                        new java.util.ArrayList<>();

                for (Player member : staffOnline) {
                    if (member.equals(viewer)) continue;
                    if (!viewer.getWorld().getName().equals(member.getWorld().getName())) continue;

                    boolean trackedByClient = viewer.canSee(member)
                            && isWithinPlayerTrackingRange(viewer, member);
                    com.lunarclient.apollo.module.team.TeamMember.TeamMemberBuilder builder =
                            com.lunarclient.apollo.module.team.TeamMember.builder()
                                    .playerUuid(member.getUniqueId())
                                    .markerColor(TEAM_MARKER_COLOR);

                    // When the entity is vanished or outside tracking range,
                    // Lunar needs an explicit location and display name.
                    if (!trackedByClient) {
                        org.bukkit.Location location = member.getLocation();
                        builder.location(com.lunarclient.apollo.common.location.ApolloLocation.builder()
                                        .world(location.getWorld().getName())
                                        .x(location.getX())
                                        .y(location.getY())
                                        .z(location.getZ())
                                        .build())
                                .displayName(net.kyori.adventure.text.Component.text()
                                        .content(member.getName())
                                        .color(net.kyori.adventure.text.format.NamedTextColor.LIGHT_PURPLE)
                                        .build());
                    }

                    members.add(builder.build());
                }

                module.updateTeamMembers(apolloViewer.get(), members);
            }
        }

        private static boolean isWithinPlayerTrackingRange(Player viewer, Player member) {
            double dx = viewer.getLocation().getX() - member.getLocation().getX();
            double dz = viewer.getLocation().getZ() - member.getLocation().getZ();
            return (dx * dx + dz * dz) <= (48.0D * 48.0D);
        }

        static void resetStaffTeam(Player player) {
            com.lunarclient.apollo.module.team.TeamModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.team.TeamModule.class);

            java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                    com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(player.getUniqueId());
            if (module != null && apolloViewer.isPresent()) {
                module.resetTeamMembers(apolloViewer.get());
            }

            Boolean previousEnabled = TEAMVIEW_ENABLED_BEFORE_STAFF.remove(player.getUniqueId());
            Boolean previousApolloTeams = APOLLO_TEAMS_BEFORE_STAFF.remove(player.getUniqueId());
            if (apolloViewer.isPresent() && (previousEnabled != null || previousApolloTeams != null)) {
                com.lunarclient.apollo.module.modsetting.ModSettingModule modSettings =
                        com.lunarclient.apollo.Apollo.getModuleManager().getModule(
                                com.lunarclient.apollo.module.modsetting.ModSettingModule.class);
                if (modSettings != null) {
                    if (previousEnabled != null) {
                        modSettings.getOptions().set(apolloViewer.get(),
                                com.lunarclient.apollo.mods.impl.ModTeamView.ENABLED, previousEnabled);
                    }
                    if (previousApolloTeams != null) {
                        modSettings.getOptions().set(apolloViewer.get(),
                                com.lunarclient.apollo.mods.impl.ModTeamView.APOLLO_TEAMS,
                                previousApolloTeams);
                    }
                }
            }

            // Rebuild every remaining staff viewer immediately without the
            // player who just left staff mode.
            refreshStaffTeam();
        }
        static void applyStaffNametag(Player player) {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);

            ApexCore plugin = ApexCore.getInstance();
            if (plugin == null) return;
            StaffManager sm = plugin.getStaffManager();
            if (sm == null) return;

            boolean vanished = sm.isVanished(player);
            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer legacy =
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection();

            // Collect staff Apollo viewers for nametag
            java.util.List<com.lunarclient.apollo.player.ApolloPlayer> staffViewers =
                    new java.util.ArrayList<com.lunarclient.apollo.player.ApolloPlayer>();

            for (Player viewer : Bukkit.getOnlinePlayers()) {
                java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                        com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(viewer.getUniqueId());
                if (!apolloViewer.isPresent()) continue;

                boolean isStaff = viewer.hasPermission("apex.staff.see");

                if (isStaff) {
                    staffViewers.add(apolloViewer.get());
                }

                if (module != null) {
                    java.util.List<net.kyori.adventure.text.Component> lines =
                            new java.util.ArrayList<net.kyori.adventure.text.Component>();

                    // Bottom → top (Apollo index 0 is nearest the entity).
                    // Health is rendered by the Bukkit showhealth objective.
                    if (isStaff) {
                        // The player sees their own staff-mode name in yellow;
                        // other staff retain the purple staff relation colour.
                        String namePrefix = vanished ? "\u00A7f*" : "";
                        String nameColor = viewer.equals(player) ? "\u00A7e" : "\u00A7d";
                        lines.add(legacy.deserialize(namePrefix + nameColor + player.getName()));
                    } else {
                        // Non-staff viewers see the public staff name colour.
                        lines.add(legacy.deserialize("\u00A7d" + player.getName()));
                    }
                    lines.add(legacy.deserialize(buildStaffRankLine(player, plugin)));

                    module.overrideNametag(
                            apolloViewer.get(),
                            player.getUniqueId(),
                            com.lunarclient.apollo.module.nametag.Nametag.builder()
                                    .lines(lines)
                                    .build());
                }
            }

            // Waypoint removed — it appeared as a pink block under the player.
        }

        private static String buildStaffRankLine(Player player, ApexCore plugin) {
            String group = null;
            try {
                if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                    String highest = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(
                            player, "%luckperms_highest_group_by_weight%");
                    if (highest != null && !highest.trim().isEmpty() && !highest.contains("%")) {
                        group = highest.trim();
                    }
                }
            } catch (Throwable ignored) {
            }

            if (group == null) {
                try {
                    org.bukkit.plugin.RegisteredServiceProvider<net.milkbowl.vault.permission.Permission> rsp =
                            Bukkit.getServicesManager().getRegistration(net.milkbowl.vault.permission.Permission.class);
                    if (rsp != null && rsp.getProvider() != null) {
                        group = rsp.getProvider().getPrimaryGroup(player);
                    }
                } catch (Throwable ignored) {
                }
            }

            if (group == null || group.trim().isEmpty()) group = "staff";
            String color = findRankColor(player, plugin);
            if (color == null) color = fallbackRankColor(group);
            return "\u00A77[" + color + formatGroupName(group) + "\u00A77]";
        }

        private static String findRankColor(Player player, ApexCore plugin) {
            try {
                if (plugin.getChatTagManager() == null) return null;
                String prefix = plugin.getChatTagManager().getVaultPrefix(player);
                if (prefix == null) return null;
                String activeColor = null;
                for (int i = 0; i < prefix.length(); i++) {
                    char current = prefix.charAt(i);
                    if (current == '\u00A7' && i + 1 < prefix.length()) {
                        char code = Character.toLowerCase(prefix.charAt(++i));
                        if ("0123456789abcdef".indexOf(code) >= 0) activeColor = "\u00A7" + code;
                        else if (code == 'r') activeColor = "\u00A7f";
                    } else if (Character.isLetterOrDigit(current) && activeColor != null) {
                        return activeColor;
                    }
                }
                return activeColor;
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static String fallbackRankColor(String group) {
            String lower = group.toLowerCase(java.util.Locale.ENGLISH);
            if ("owner".equals(lower)) return "\u00A74";
            if ("admin".equals(lower)) return "\u00A7c";
            if ("mod".equals(lower) || "moderator".equals(lower)) return "\u00A73";
            if ("apex".equals(lower)) return "\u00A76";
            if ("serpent".equals(lower)) return "\u00A7a";
            if ("vanguard".equals(lower)) return "\u00A7d";
            if ("warrior".equals(lower)) return "\u00A7b";
            if ("famous".equals(lower)) return "\u00A7e";
            if ("partner".equals(lower)) return "\u00A75";
            if ("admmin".equals(lower) || "operator".equals(lower)) return "\u00A76";
            if ("toxicrank".equals(lower)) return "\u00A72";
            return "\u00A77";
        }

        private static String formatGroupName(String group) {
            String normalized = group.trim().replace('_', ' ').replace('-', ' ');
            if ("mod".equalsIgnoreCase(normalized)) return "Moderator";
            if ("admmin".equalsIgnoreCase(normalized) || "operator".equalsIgnoreCase(normalized)) return "Operator";
            if ("partner".equalsIgnoreCase(normalized)) return "Media";
            if ("toxicrank".equalsIgnoreCase(normalized)) return "Toxic";
            StringBuilder result = new StringBuilder();
            for (String part : normalized.split("\\s+")) {
                if (part.isEmpty()) continue;
                if (result.length() > 0) result.append(' ');
                result.append(Character.toUpperCase(part.charAt(0)));
                if (part.length() > 1) result.append(part.substring(1).toLowerCase(java.util.Locale.ENGLISH));
            }
            return result.length() == 0 ? "Staff" : result.toString();
        }

        static void clearStaffNametag(Player player) {
            com.lunarclient.apollo.module.nametag.NametagModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);

            // Reset the nametag override for all Lunar viewers, then re-apply
            // the normal HCF nametag via LunarNametagHook.
            com.lunarclient.apollo.recipients.Recipients everyone =
                    com.lunarclient.apollo.recipients.Recipients.ofEveryone();

            if (module != null) {
                module.resetNametag(everyone, player.getUniqueId());
            }

            // Reset any stale staff glow from previous builds
            com.lunarclient.apollo.module.glow.GlowModule glowModule =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.glow.GlowModule.class);
            if (glowModule != null) {
                glowModule.resetGlow(everyone, player.getUniqueId());
            }

            // Restore normal nametag
            ApexCore plugin = ApexCore.getInstance();
            if (plugin == null || plugin.getClanManager() == null) return;
            gg.theapex.core.data.Clan clan = plugin.getClanManager().getClanByPlayer(player);
            LunarNametagHook.updateTeamTag(player, clan);
        }

        private static final java.awt.Color WAYPOINT_COLOR = new java.awt.Color(170, 0, 170);

        static void applyStaffWaypoint(Player player,
                                        java.util.List<com.lunarclient.apollo.player.ApolloPlayer> staffViewers) {
            com.lunarclient.apollo.module.waypoint.WaypointModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.waypoint.WaypointModule.class);
            if (module == null) return;

            org.bukkit.Location loc = player.getLocation();
            String wpName = "\u00A7d" + player.getName();

            com.lunarclient.apollo.common.location.ApolloBlockLocation apolloLoc =
                    com.lunarclient.apollo.common.location.ApolloBlockLocation.builder()
                            .world(loc.getWorld().getName())
                            .x(loc.getBlockX())
                            .y(loc.getBlockY())
                            .z(loc.getBlockZ())
                            .build();

            com.lunarclient.apollo.module.waypoint.Waypoint waypoint =
                    com.lunarclient.apollo.module.waypoint.Waypoint.builder()
                            .name(wpName)
                            .location(apolloLoc)
                            .color(WAYPOINT_COLOR)
                            .preventRemoval(true)
                            .hidden(false)
                            .build();

            for (com.lunarclient.apollo.player.ApolloPlayer viewer : staffViewers) {
                module.displayWaypoint(viewer, waypoint);
            }
        }

        static void clearStaffWaypoint(Player player) {
            com.lunarclient.apollo.module.waypoint.WaypointModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.waypoint.WaypointModule.class);
            if (module == null) return;

            String wpName = "\u00A7d" + player.getName();
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                        com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(viewer.getUniqueId());
                if (!apolloViewer.isPresent()) continue;
                module.removeWaypoint(apolloViewer.get(), wpName);
            }
        }

        static void applyFreeze(Player target) {
            // Nametag — [FROZEN] line above the player for all Lunar viewers
            com.lunarclient.apollo.module.nametag.NametagModule nametagModule =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (nametagModule == null) return;

            net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer legacy =
                    net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection();

            for (Player viewer : Bukkit.getOnlinePlayers()) {
                java.util.Optional<com.lunarclient.apollo.player.ApolloPlayer> apolloViewer =
                        com.lunarclient.apollo.Apollo.getPlayerManager().getPlayer(viewer.getUniqueId());
                if (!apolloViewer.isPresent()) continue;

                java.util.List<net.kyori.adventure.text.Component> lines =
                        new java.util.ArrayList<net.kyori.adventure.text.Component>();

                // Bottom → top; health is rendered by the Bukkit objective.
                lines.add(legacy.deserialize("\u00A7c" + target.getName()));
                lines.add(legacy.deserialize("\u00A79\u00A7l[FROZEN]"));

                nametagModule.overrideNametag(
                        apolloViewer.get(),
                        target.getUniqueId(),
                        com.lunarclient.apollo.module.nametag.Nametag.builder()
                                .lines(lines)
                                .build());
            }
        }

        static void clearFreeze(UUID playerId) {
            // Reset nametag and restore normal HCF nametag
            com.lunarclient.apollo.module.nametag.NametagModule nametagModule =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.nametag.NametagModule.class);
            if (nametagModule == null) return;

            com.lunarclient.apollo.recipients.Recipients everyone =
                    com.lunarclient.apollo.recipients.Recipients.ofEveryone();
            nametagModule.resetNametag(everyone, playerId);

            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                ApexCore plugin = ApexCore.getInstance();
                if (plugin == null || plugin.getClanManager() == null) return;
                gg.theapex.core.data.Clan clan = plugin.getClanManager().getClanByPlayer(player);
                LunarNametagHook.updateTeamTag(player, clan);
            }
        }


    }
}
