package gg.theapex.core.utils;

import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared APEX KitPvP messaging: clean indented blocks (no strikethrough rails)
 * and compact action-bar fragments.
 */
public final class ApexTheme {

    private ApexTheme() {}

    /**
     * Global broadcast: blank line, 2-space indented title + body, blank line.
     * Pass raw {@code &} color codes; lines are translated with {@link ChatUtil#color(String)}.
     */
    public static void announce(String titleLine, String... body) {
        Bukkit.broadcastMessage("");
        Bukkit.broadcastMessage(ChatUtil.color("  " + titleLine));
        if (body != null) {
            for (String line : body) {
                if (line == null) {
                    Bukkit.broadcastMessage("");
                } else if (!line.isEmpty()) {
                    Bukkit.broadcastMessage(ChatUtil.color("  " + line));
                }
            }
        }
        Bukkit.broadcastMessage("");
    }

    /** One indented chat line (no extra blank lines). */
    public static void line(String rawAmpersandLine) {
        Bukkit.broadcastMessage(ChatUtil.color("  " + rawAmpersandLine));
    }

    /** Boss fight HUD — {@code BOSS »} channel style. */
    public static String barBoss(String detailWithAmpersands) {
        return ChatUtil.channel("BOSS") + ChatUtil.color(detailWithAmpersands);
    }

    // ── Season 2 broadcast helpers ────────────────────────────────────────────

    /** {@code &6&l» } prefix + translated body — prefer {@link #channel(String)} for new code. */
    public static String prefix(String body) {
        return ChatUtil.color("&6&l" + ApexTypography.SEP_CHANNEL.trim() + " &r" + body);
    }

    /** Broadcast a single {@code &6&l» } prefixed line. */
    public static void broadcast(String body) {
        Bukkit.broadcastMessage(prefix(body));
    }

    /** Boss rarity / name HUD — {@code WARLORD »} channel style. */
    public static String barBossTier(String tierName, String detail) {
        String tag = tierName != null && !tierName.trim().isEmpty() ? tierName : "BOSS";
        return ChatUtil.channel(tag) + ChatUtil.color(detail);
    }

    /** Outpost capture / contest HUD — {@code OUTPOST »} channel style. */
    public static String barOutpost(String outpostName, String verb, int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        return ChatUtil.channel("OUTPOST") + ChatUtil.color(outpostVerbColor(verb) + verb
                + " &f" + outpostName + " &8· &e" + clamped + "%");
    }

    /** Post-capture lock bar — {@code OUTPOST »} channel style. */
    public static String barOutpostLock(String outpostName, boolean owner, String timeLeft) {
        if (owner) {
            return ChatUtil.channel("OUTPOST") + ChatUtil.color("&aHold &f" + outpostName + " &8· &a" + timeLeft);
        }
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&f" + outpostName + " &8· &c&lLocked &7" + timeLeft);
    }

    /** Personal cap lock after finishing a take. */
    public static String barPlayerCapLock(String outpostName, String timeLeft) {
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&cCap lock &f" + timeLeft
                + " &8· &7cannot start &f" + outpostName);
    }

    /** Solo player in a capture zone without a team. */
    public static String barOutpostSolo(String outpostName) {
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&7Need a team to cap &e" + outpostName);
    }

    /** Site closed until enough players are online (Drip low-pop gate). */
    public static String barOutpostClosed(String outpostName, int minOnline) {
        return ChatUtil.channel("OUTPOST") + ChatUtil.color("&f" + outpostName
                + " &8· &cClosed &7need " + Math.max(1, minOnline) + " online");
    }

    private static String outpostVerbColor(String verb) {
        if (verb == null) return "&7";
        switch (verb) {
            case "Defending":
            case "Securing":
                return "&a";
            case "Capturing":
                return "&e";
            case "Contesting":
            case "Attacking":
            case "Fighting for":
                return "&c";
            default:
                return "&7";
        }
    }

    // ── Outpost chat broadcasts (centered stack, killstreak style) ───────────

    /** Capture announce — lock / bonus details on hover. */
    public static void announceOutpostCaptured(String clanName, String outpostName, String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&a&lOUTPOST CAPTURED",
                hoverAmpersand,
                "&6" + clanName + " &7has captured &f" + outpostName + "&7."
        );
    }

    /** Neutralize announce — optional reason on hover. */
    public static void announceOutpostNeutralized(String outpostName, String previousOwnerName,
                                                  String hoverAmpersand) {
        String body;
        if (previousOwnerName != null && !previousOwnerName.isEmpty()) {
            body = "&f" + outpostName + " &7has been neutralized from &6" + previousOwnerName + "&7.";
        } else {
            body = "&f" + outpostName + " &7has been neutralized.";
        }
        BroadcastUtil.centeredStackHover(
                "&c&lOUTPOST NEUTRALIZED",
                hoverAmpersand,
                body
        );
    }

    /** Clan holds 3+ outposts. */
    public static void announceOutpostDominance(String clanName, int ownedCount) {
        BroadcastUtil.centeredStack(
                "&6&lOUTPOST DOMINANCE",
                "&6" + clanName + " &7controls &f" + ownedCount + " &7outposts."
        );
    }

    /** Contested site (throttled by caller). */
    public static void announceOutpostContested(String bodyLine) {
        BroadcastUtil.centeredStack(
                "&6&lOUTPOST CONTESTED",
                bodyLine
        );
    }

    /** Max-hold warning ~2 minutes before auto-neutralize. */
    public static void announceOutpostMaxHoldWarning(String outpostName, String holderName) {
        String hover = (holderName != null && !holderName.isEmpty())
                ? "&7Held by &6" + holderName
                : null;
        BroadcastUtil.centeredStackHover(
                "&e&lOUTPOST",
                hover,
                "&f" + outpostName + " &7goes &eneutral &7in about &c2 minutes&7."
        );
    }

    // ── Team strike broadcasts (centered stack, outpost style) ───────────────

    /** Public strike — reason and standing tax on hover. */
    public static void announceTeamStrike(String clanName, int strikes, int max,
                                          String reason, int penaltyPercent) {
        StringBuilder hover = new StringBuilder();
        if (reason != null && !reason.trim().isEmpty()) {
            hover.append(metaLine("Reason", reason.trim()));
        }
        if (penaltyPercent > 0) {
            if (hover.length() > 0) hover.append('\n');
            hover.append(metaLine("Standing", "&c-" + penaltyPercent + "% team points"));
        }
        BroadcastUtil.centeredStackHover(
                "&c&lTEAM STRIKE",
                hover.length() == 0 ? null : hover.toString(),
                "&6" + clanName + " &7has received a &cteam strike &8· &c" + strikes + "/" + max + "&7."
        );
    }

    /** Public force-disband after max strikes. */
    public static void announceTeamDisbanded(String clanName, int max, String reason) {
        String hover = (reason != null && !reason.trim().isEmpty())
                ? metaLine("Reason", reason.trim())
                : null;
        BroadcastUtil.centeredStackHover(
                "&c&lTEAM DISBANDED",
                hover,
                "&6" + clanName + " &7has been force-disbanded &8· &c" + max + " strikes&7."
        );
    }

    // ── Jail / ban broadcasts (centered stack, strike style) ─────────────────

    /**
     * Public jail/ban — {@code JAILED} header, mines in the sentence, offence on hover.
     * Karhu / {@code acban} always hover as Unfair Advantage; staff {@code /ban} uses the ladder category.
     */
    public static void announceMiningCamp(String playerName, String durationNatural,
                                          String category, boolean cheating) {
        String offence = cheating ? "Unfair Advantage" : miningCampOffence(category);
        BroadcastUtil.centeredStackHover(
                "&c&lJAILED",
                metaLine("Offence", offence),
                "&6" + playerName + " &7has been sent to the mines"
                        + miningCampDuration(durationNatural)
        );
    }

    private static String miningCampDuration(String durationNatural) {
        if (durationNatural == null || durationNatural.isEmpty()
                || "expired".equalsIgnoreCase(durationNatural.trim())) {
            return "&7.";
        }
        if ("permanent".equalsIgnoreCase(durationNatural.trim())) {
            return " &cpermanently&7.";
        }
        return " for &c" + durationNatural.trim() + "&7.";
    }

    private static String miningCampOffence(String category) {
        if (category == null || category.trim().isEmpty()) {
            return "Ban";
        }
        return category.trim();
    }

    // ── Team booster broadcasts (centered stack, outpost style) ───────────────

    /** Team Point Booster popped — who used it on hover. */
    public static void announceTeamPointBooster(String clanName, String playerName,
                                                int percent, int minutes) {
        BroadcastUtil.centeredStackHover(
                "&6&lTEAM POINT BOOSTER",
                teamBoosterHover(playerName),
                "&6" + clanName + " &7has activated &f+" + percent + "% team points"
                        + ApexTypography.SEP_META + "&e" + minutes + "m&7."
        );
    }

    /** Team Token Booster popped — who used it on hover. */
    public static void announceTeamTokenBooster(String clanName, String playerName,
                                                String multiplierLabel, int minutes) {
        BroadcastUtil.centeredStackHover(
                "&6&lTEAM TOKEN BOOSTER",
                teamBoosterHover(playerName),
                "&6" + clanName + " &7has activated &b" + multiplierLabel + "x team tokens"
                        + ApexTypography.SEP_META + "&e" + minutes + "m&7."
        );
    }

    private static String teamBoosterHover(String playerName) {
        if (playerName == null || playerName.trim().isEmpty()) return null;
        return metaLine("Used by", playerName.trim());
    }

    // ── Hardpoint chat broadcasts (centered stack, killstreak style) ─────────

    /** Pre-start warning — rotation and payouts on hover. */
    public static void announceHardpointUpcoming(int warnMinutes, String hoverAmpersand) {
        int minutes = Math.max(1, warnMinutes);
        BroadcastUtil.centeredStackHover(
                "&6&lHARDPOINT",
                hoverAmpersand,
                "&7Starts in &e" + minutes
                        + (minutes == 1 ? " minute" : " minutes") + "&7."
        );
    }

    /** Event live — first zone still announces separately. */
    public static void announceHardpointLive(String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&6&lHARDPOINT",
                hoverAmpersand,
                "&7Rotating zones are live."
        );
    }

    /** Zone rotate / first zone active. */
    public static void announceHardpointZoneActive(String zoneDisplayName, String rotateHover) {
        BroadcastUtil.centeredStackHover(
                "&6&lHARDPOINT",
                rotateHover,
                "&f" + zoneDisplayName + " &7is now active"
        );
    }

    /** Clan secured the active zone. */
    public static void announceHardpointSecured(String clanName, String zoneDisplayName) {
        BroadcastUtil.centeredStack(
                "&6&lHARDPOINT",
                "&f" + clanName + " &7secured &6" + zoneDisplayName
        );
    }

    /** Staff force-end. */
    public static void announceHardpointForceEnd(String reason) {
        BroadcastUtil.centeredStack(
                "&c&lHARDPOINT",
                "&7Force-ended &8· &f" + (reason != null && !reason.isEmpty() ? reason : "Ended by staff")
        );
    }

    /**
     * Winner sentence in chat; standings and payouts on hover.
     */
    public static void announceHardpointResults(String hoverAmpersand, String... bodyLines) {
        BroadcastUtil.centeredStackHover(
                "&6&lHARDPOINT",
                hoverAmpersand,
                bodyLines
        );
    }

    // ── Supply / Locked Drop chat (centered stack, killstreak style) ─────────

    /** Envoy start — caches landing in warzone. */
    public static void announceSupplyCachesStart(int count, int expireMinutes, String hoverAmpersand) {
        String caches = count == 1 ? "cache is" : "caches are";
        BroadcastUtil.centeredStackHover(
                "&6&lSUPPLY CACHES",
                hoverAmpersand,
                "&f" + count + " &7" + caches + " landing in &cWarzone&7."
        );
    }

    /** All envoy caches claimed. */
    public static void announceSupplyCachesCleared() {
        BroadcastUtil.centeredStack(
                "&6&lSUPPLY CACHES",
                "&7Every cache has been claimed."
        );
    }

    /** Envoy timer expired with leftovers. */
    public static void announceSupplyCachesExpired(int uncollected) {
        BroadcastUtil.centeredStack(
                "&6&lSUPPLY CACHES",
                "&f" + uncollected + " &7uncollected cache"
                        + (uncollected == 1 ? "" : "s") + " faded."
        );
    }

    /** Mid-event countdown (3 minutes / 1 minute). */
    public static void announceSupplyCachesWarning(int remaining, int minutesLeft) {
        String caches = remaining == 1 ? "cache" : "caches";
        String time = minutesLeft <= 1 ? "1 minute" : minutesLeft + " minutes";
        BroadcastUtil.centeredStack(
                "&6&lSUPPLY CACHES",
                "&f" + remaining + " &7" + caches + " left &8· &7expire in &f" + time + "&7."
        );
    }

    /** Player Supply Signal called. Intentionally silent — flares were chat-spam. */
    public static void announceSupplySignalCalled(String ownerName, String coords, int delaySeconds) {
    }

    /** Player Supply Signal landed. Intentionally silent — same as call-in. */
    public static void announceSupplySignalLanded(String ownerName, int ownerLockSeconds) {
    }

    /** Locked airdrop inbound warning. */
    public static void announceLockedDropInbound(String coords, String landsIn, String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&5&lLOCKED DROP",
                hoverAmpersand,
                "&7A sealed crate is inbound",
                "&7Warzone &f" + coords + " &8· &clands in " + landsIn
        );
    }

    /** Locked airdrop touched down. Silent — inbound still announces. */
    public static void announceLockedDropLanded(String coords, String lockDuration) {
    }

    /** Locked airdrop claimed — team points/tokens on hover. */
    public static void announceLockedDropClaimed(String playerName, String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&5&lLOCKED DROP",
                hoverAmpersand,
                "&f" + playerName + " &7took the sealed crate"
        );
    }

    /** Lock timer ended — first click wins. */
    public static void announceLockedDropUnsealed(String coords) {
        BroadcastUtil.centeredStack(
                "&5&lLOCKED DROP",
                "&aUnsealed &7at &f" + coords,
                "&7First click takes it"
        );
    }

    /** Despawned unclaimed. */
    public static void announceLockedDropFaded() {
        BroadcastUtil.centeredStack(
                "&5&lLOCKED DROP",
                "&7The crate faded — nobody claimed it"
        );
    }

    // ── KoTH role HUD (zone-only; hill name lives on scoreboard) ─────────────

    /** Viewer is the active capper. */
    public static String barKothYouCapping(int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&aYou are capping &8· " + kothTimerRaw(secondsRemaining));
    }

    /** Viewer's clan is capping. */
    public static String barKothClanCapping(String clanName, int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&a" + clanName + " is capping &8· " + kothTimerRaw(secondsRemaining));
    }

    /** Enemy faction is capping. */
    public static String barKothEnemyCapping(String enemyName, int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&c" + enemyName + " capping &8· "
                + kothTimerRaw(secondsRemaining) + " &8· &econtest!");
    }

    /** Neutral ticker for players near the hill but outside the cap zone. */
    public static String barKothNeutralCapping(String capperName, int secondsRemaining) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&f" + capperName + " capping &8· "
                + kothTimerRaw(secondsRemaining));
    }

    /** Two or more factions contesting the hill. */
    public static String barKothContested(String nameA, String nameB) {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&cContested &8· &f" + nameA + " &7vs &f" + nameB);
    }

    /** Hill is open — no active capper. */
    public static String barKothOpen() {
        return ChatUtil.channel("KOTH") + ChatUtil.color("&7Hill is open &8· &fstep on cap");
    }

    /** Hardpoint zone HUD — channel + metadata, same as KoTH. */
    public static String barHardpoint(String zoneName, String statusAmpersand, int rotateSeconds) {
        String zone = zoneName != null ? zoneName : "Zone";
        return ChatUtil.channel("HARDPOINT") + ChatUtil.color("&f" + zone
                + ApexTypography.SEP_META + statusAmpersand
                + ApexTypography.SEP_META + "&7Rotates &e" + formatOgClock(rotateSeconds));
    }

    /** Destroy The Core — nearby HUD, same channel style as KoTH. */
    public static String barDtc(int health, int maxHealth, String healthColorAmpersand) {
        return barDtc(health, maxHealth, healthColorAmpersand, null);
    }

    public static String barDtc(int health, int maxHealth, String healthColorAmpersand, String topName) {
        return barDtc(health, maxHealth, healthColorAmpersand, topName, 0);
    }

    public static String barDtc(int health, int maxHealth, String healthColorAmpersand, String topName, int regenInSeconds) {
        String color = healthColorAmpersand != null ? healthColorAmpersand : "&a";
        String lives = color + Math.max(0, health) + "&7/&f" + Math.max(1, maxHealth) + " lives";
        String extra;
        if (regenInSeconds > 0) {
            extra = "&7regen &e" + regenInSeconds + "s";
        } else if (topName != null && !topName.isEmpty()) {
            extra = "&7#1 &6" + topName;
        } else {
            extra = "&fmine the core";
        }
        return ChatUtil.channel("DTC") + ChatUtil.color(
                lives + ApexTypography.SEP_META + extra);
    }

    // ── Boss chat broadcasts (centered stack, killstreak / outpost style) ─────

    public static void announceBossIncoming(String displayName, String whenLabel) {
        BroadcastUtil.centeredStackHover(
                "&6&lBOSS",
                bossFightHover("&7Stay active and deal real damage"),
                "&f" + displayName + " &7arrives in &e" + whenLabel + "&7."
        );
    }

    public static void announceBossStart(String displayName) {
        BroadcastUtil.centeredStackHover(
                "&6&lBOSS",
                bossFightHover("&7Stay active and deal real damage"),
                "&f" + displayName + " &7is now live."
        );
    }

    public static void announceBossPhase(String displayName, String phaseLabel) {
        BroadcastUtil.centeredStack(
                "&6&lBOSS",
                "&f" + displayName + " &7entered &e" + prettyBossPhase(phaseLabel) + "&7."
        );
    }

    public static void announceBossEnraged(String displayName) {
        BroadcastUtil.centeredStack(
                "&c&lBOSS ENRAGED",
                "&f" + displayName + " &7hits harder. Finish the fight."
        );
    }

    public static void announceBossCritical(String displayName) {
        BroadcastUtil.centeredStack(
                "&c&lBOSS",
                "&f" + displayName + " &7is at &c10% HP&7. Finish it."
        );
    }

    public static void announceBossEnded(String displayName, String reason) {
        String detail = (reason != null && !reason.isEmpty()) ? reason : "Ended by staff";
        BroadcastUtil.centeredStack(
                "&c&lBOSS ENDED",
                "&f" + displayName + " &7ended &8· &f" + detail,
                "&7No placement rewards."
        );
    }

    public static void announceBossDefeated(String displayName, String[] resultLines) {
        List<String> hover = null;
        if (resultLines != null && resultLines.length > 0) {
            hover = new ArrayList<String>();
            for (int i = 0; i < resultLines.length; i++) {
                hover.add(resultLines[i]);
            }
        }
        BroadcastUtil.centeredStackHover(
                "&a&lBOSS DEFEATED",
                joinHoverLines(hover),
                "&f" + displayName + " &7has been slain."
        );
    }

    private static String bossFightHover(String flavorAmpersand) {
        StringBuilder hover = new StringBuilder();
        if (flavorAmpersand != null && !flavorAmpersand.isEmpty()) {
            hover.append(flavorAmpersand);
        }
        if (hover.length() > 0) hover.append('\n');
        hover.append(metaLine("Location", "&f/boss tp"));
        hover.append('\n').append(metaLine("Rewards", "Team Points + Tokens"));
        return hover.toString();
    }

    private static String prettyBossPhase(String phaseLabel) {
        if (phaseLabel == null || phaseLabel.isEmpty()) return "a new phase";
        String u = phaseLabel.trim().toUpperCase(Locale.ROOT);
        if ("ONE".equals(u) || "1".equals(u) || "P1".equals(u)) return "Phase 1";
        if ("TWO".equals(u) || "2".equals(u) || "P2".equals(u)) return "Phase 2";
        if ("THREE".equals(u) || "3".equals(u) || "P3".equals(u)) return "Phase 3";
        return phaseLabel;
    }

    // ── KoTH chat broadcasts (centered stack, killstreak style) ──────────────

    public static final String KOTH_PREFIX = "&6&lKOTH " + ApexTypography.SEP_CHANNEL;

    /** {@code &6&lCHANNEL &8» status} — standard warzone event title line. */
    public static String eventTitle(String channel, String statusAmpersand) {
        return "&6&l" + channel.toUpperCase(Locale.ROOT) + " "
                + ApexTypography.SEP_CHANNEL.trim() + " " + statusAmpersand;
    }

    /** Colored channel variant (e.g. {@code &4} for Bloodbath). */
    public static String eventTitleColored(String channelColor, String channel, String statusAmpersand) {
        return channelColor + "&l" + channel.toUpperCase(Locale.ROOT) + " "
                + ApexTypography.SEP_CHANNEL.trim() + " " + statusAmpersand;
    }

    /** Single-line channel broadcast — no blank lines. */
    public static void broadcastChannel(String channel, String bodyAmpersand) {
        Bukkit.broadcastMessage(ApexTypography.channelLine(channel, bodyAmpersand));
    }

    /** {@code &7Label &8· &fvalue} — use full words ({@code Coordinates}, not {@code Coords}). */
    public static String metaLine(String label, String valueAmpersand) {
        return ApexTypography.MUTED + label + ApexTypography.SEP_META
                + ApexTypography.VALUE + valueAmpersand;
    }

    public static String coordinatesLine(int x, int y, int z) {
        return metaLine("Coordinates", x + ", " + y + ", " + z);
    }

    /** Premium live-event status copy. */
    public static String statusNowLive() {
        return "&aNow Live";
    }

    public static String statusStartingIn(String whenAmpersand) {
        return "&eStarting in " + whenAmpersand;
    }

    /** Single-line KoTH status. */
    public static void broadcastKoth(String body) {
        Bukkit.broadcastMessage(ChatUtil.color(KOTH_PREFIX + body));
    }

    /**
     * Standard KoTH begin — centered stack; capture time and rewards on hover.
     * Coordinates are a visible body line so players know where to go.
     */
    public static void announceKothStart(String displayName, int captureSeconds, String coordsLine,
                                         String rewardsLine) {
        StringBuilder hover = new StringBuilder();
        hover.append("&7Hold the hill uninterrupted to capture it");
        hover.append("\n").append(metaLine("Capture time", formatOgClock(captureSeconds)));
        hover.append("\n").append(metaLine("Location", "&cWarzone"));
        if (rewardsLine != null && !rewardsLine.isEmpty()) {
            hover.append("\n\n").append(metaLine("Rewards", rewardsLine));
        }
        BroadcastUtil.centeredStackHover(
                "&6&lKOTH",
                hover.toString(),
                "&f" + displayName + " &7is now active.",
                coordsLine
        );
    }

    public static void announceClashStart(String displayName, int captureSeconds, String coordsLine,
                                          String rewardsLine) {
        StringBuilder hover = new StringBuilder();
        hover.append("&7Hold the plate uninterrupted to capture it");
        hover.append("\n").append(metaLine("Capture time", formatOgClock(captureSeconds)));
        hover.append("\n").append(metaLine("Location", "&cWarzone"));
        if (rewardsLine != null && !rewardsLine.isEmpty()) {
            hover.append("\n\n").append(metaLine("Rewards", rewardsLine));
        }
        BroadcastUtil.centeredStackHover(
                "&6&lCLASH",
                hover.toString(),
                "&f" + displayName + " &7is live.",
                coordsLine
        );
    }

    /** Back-compat when rewards are omitted. */
    public static void announceKothStart(String displayName, int captureSeconds, String coordsLine) {
        announceKothStart(displayName, captureSeconds, coordsLine, null);
    }

    public static void announceCitadelStart(String displayName, int holdSeconds, String floorLabel,
                                            int maxMinutes, String rewardsLine) {
        StringBuilder hover = new StringBuilder();
        hover.append("&7Hold the zone to lock progression floors");
        hover.append("\n").append(metaLine("Hold time", formatOgClock(holdSeconds) + " &7consecutive"));
        hover.append("\n").append(metaLine("Milestones", floorLabel));
        hover.append("\n").append(metaLine("Contested", "Timers pause until one team holds"));
        hover.append("\n").append(metaLine("Max duration",
                maxMinutes + (maxMinutes == 1 ? " minute" : " minutes")));
        if (rewardsLine != null && !rewardsLine.isEmpty()) {
            hover.append("\n\n").append(metaLine("Rewards", rewardsLine));
        }
        BroadcastUtil.centeredStackHover(
                "&6&lCITADEL",
                hover.toString(),
                "&f" + displayName + " &7is now active."
        );
    }

    public static void announceKothCapActive(String capperName, String displayName) {
        BroadcastUtil.centeredStackHover(
                "&6&lKOTH",
                "&7Contest the cap to stop them",
                "&f" + capperName + " &7is capturing &f" + displayName + "&7."
        );
    }

    public static void announceClashCapActive(String capperName, String displayName) {
        BroadcastUtil.centeredStackHover(
                "&6&lCLASH",
                "&7Contest the plate to stop them",
                "&f" + capperName + " &7is capturing &f" + displayName + "&7."
        );
    }

    public static void announceKothNoWinner(String displayName) {
        BroadcastUtil.centeredStack(
                "&c&lKOTH ENDED",
                "&f" + displayName + " &7was not captured."
        );
    }

    public static void announceKothCancelled(String displayName, int minutes) {
        BroadcastUtil.centeredStack(
                "&c&lKOTH ENDED",
                "&f" + displayName + " &7was cancelled - not captured in &e"
                        + minutes + " minutes&7."
        );
    }

    public static void announceClashCancelled(String displayName, int minutes) {
        BroadcastUtil.centeredStack(
                "&c&lCLASH ENDED",
                "&f" + displayName + " &7was cancelled - not captured in &e"
                        + minutes + " minutes&7."
        );
    }

    public static void announceCitadelNoProgress() {
        BroadcastUtil.centeredStack(
                "&c&lCITADEL ENDED",
                "&7Nobody made hold progress this round."
        );
    }

    public static void announceCitadelResult(String winnerName, boolean captured, List<String> hoverLines) {
        if (captured) {
            BroadcastUtil.centeredStackHover(
                    "&a&lCITADEL CAPTURED",
                    joinHoverLines(hoverLines),
                    "&6" + winnerName + " &7has captured the Citadel."
            );
        } else {
            BroadcastUtil.centeredStackHover(
                    "&6&lCITADEL ENDED",
                    joinHoverLines(hoverLines),
                    "&6" + winnerName + " &7leads as time expired."
            );
        }
    }

    private static final String[] KOTH_MEDALS = {"&6#1", "&e#2", "&f#3"};

    /**
     * KoTH capture result — centered stack; standings and rewards on hover.
     */
    public static void announceKothCaptured(String winnerName, String displayName, int winnerHoldSeconds,
                                            String[] standingNames, int[] standingSeconds,
                                            String winnerRewardLine) {
        announceKothCaptured(winnerName, displayName, winnerHoldSeconds,
                standingNames, standingSeconds, winnerRewardLine, null);
    }

    /** Capture announce; {@code standingRewards} (#2/#3) sit on hover with standings. */
    public static void announceKothCaptured(String winnerName, String displayName, int winnerHoldSeconds,
                                            String[] standingNames, int[] standingSeconds,
                                            String winnerRewardLine, String[] standingRewards) {
        BroadcastUtil.centeredStackHover(
                "&a&lKOTH CAPTURED",
                kothStandingsHover(true, winnerHoldSeconds, standingNames, standingSeconds,
                        winnerRewardLine, standingRewards),
                "&6" + winnerName + " &7has captured &f" + displayName + "&7."
        );
    }

    /** KoTH ended without a full capture — time rankings on hover. */
    public static void announceKothEndedRankings(String displayName,
                                                 String[] standingNames, int[] standingSeconds,
                                                 String rewardLine) {
        announceKothEndedRankings(displayName, standingNames, standingSeconds, rewardLine, null);
    }

    /** Timeout ending; placement payouts sit on hover. */
    public static void announceKothEndedRankings(String displayName,
                                                 String[] standingNames, int[] standingSeconds,
                                                 String rewardLine, String[] standingRewards) {
        BroadcastUtil.centeredStackHover(
                "&c&lKOTH ENDED",
                kothStandingsHover(false, 0, standingNames, standingSeconds, rewardLine, standingRewards),
                "&f" + displayName + " &7ended with no capture."
        );
    }

    private static String kothStandingsHover(boolean captured, int winnerHoldSeconds,
                                             String[] standingNames, int[] standingSeconds,
                                             String rewardLine, String[] standingRewards) {
        StringBuilder hover = new StringBuilder();
        if (captured && winnerHoldSeconds > 0) {
            hover.append("&7Held for &f").append(formatHumanDuration(winnerHoldSeconds));
        } else if (!captured) {
            hover.append("&7Time expired - no capture");
        }
        int count = Math.min(3, Math.min(
                standingNames != null ? standingNames.length : 0,
                standingSeconds != null ? standingSeconds.length : 0));
        for (int i = 0; i < count; i++) {
            if (hover.length() > 0) hover.append('\n');
            String reward = (standingRewards != null && i < standingRewards.length)
                    ? standingRewards[i] : null;
            if (i == 0 && captured) {
                hover.append(KOTH_MEDALS[i]).append(" &f").append(standingNames[i])
                        .append(ApexTypography.SEP_META).append("&6&lWINNER");
            } else if (reward != null && !reward.isEmpty() && i > 0) {
                hover.append(KOTH_MEDALS[i]).append(" &f").append(standingNames[i])
                        .append(ApexTypography.SEP_META).append(reward);
            } else {
                hover.append(KOTH_MEDALS[i]).append(" &f").append(standingNames[i])
                        .append(ApexTypography.SEP_META).append("&f")
                        .append(formatHumanDuration(standingSeconds[i]));
            }
        }
        if (count == 0 && hover.length() == 0) {
            hover.append("&7Nobody contested the hill");
        }
        if (rewardLine != null && !rewardLine.isEmpty()) {
            if (hover.length() > 0) hover.append("\n\n");
            hover.append(rewardLine);
        }
        return hover.length() == 0 ? null : hover.toString();
    }

    private static String joinHoverLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null) {
                if (sb.length() > 0) sb.append('\n');
                continue;
            }
            if (line.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** Plain English duration for result lines (e.g. {@code 4 minutes 40 seconds}). */
    public static String formatHumanDuration(int seconds) {
        int s = Math.max(0, seconds);
        int m = s / 60;
        int rem = s % 60;
        if (m <= 0) {
            return rem + (rem == 1 ? " second" : " seconds");
        }
        if (rem == 0) {
            return m + (m == 1 ? " minute" : " minutes");
        }
        return m + (m == 1 ? " minute " : " minutes ")
                + rem + (rem == 1 ? " second" : " seconds");
    }

    public static String formatKothRewardLine(double deposit, int keyCount, double clanPts) {
        StringBuilder sb = new StringBuilder(metaLine("Reward",
                "&a$" + String.format(Locale.US, "%,.0f", deposit)));
        if (keyCount > 0) {
            sb.append(" &8+ &e").append(keyCount).append(keyCount == 1 ? " Key" : " Keys");
        }
        if (clanPts > 0) {
            sb.append(" &8+ &6").append((int) clanPts).append(" Team Points");
        }
        return sb.toString();
    }

    /** Compact placement payout for standings lines (no {@code Reward »} prefix). */
    public static String formatKothRewardShort(double deposit, int keyCount, double clanPts) {
        StringBuilder sb = new StringBuilder("&a$" + String.format(Locale.US, "%,.0f", deposit));
        if (keyCount > 0) {
            sb.append(" &8+ &e").append(keyCount).append(keyCount == 1 ? " Key" : " Keys");
        }
        if (clanPts > 0) {
            sb.append(" &8+ &6").append((int) clanPts).append(" Pts");
        }
        return sb.toString();
    }

    /** Viewer's faction is holding Citadel. */
    public static String barCitadelHolding(String factionName, int progressSeconds) {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&a" + factionName + " holding &8· &e"
                + formatOgClock(progressSeconds));
    }

    /** Enemy faction is holding Citadel. */
    public static String barCitadelEnemyHolding(String enemyName, int progressSeconds) {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&c" + enemyName + " holding &8· &e"
                + formatOgClock(progressSeconds));
    }

    /** Citadel contested by multiple factions (timers paused). */
    public static String barCitadelContested(String nameA, String nameB) {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&cContested &8· &f" + nameA + " &7vs &f" + nameB);
    }

    /** Citadel zone open — no factions present. */
    public static String barCitadelOpen() {
        return ChatUtil.channel("CITADEL") + ChatUtil.color("&7Citadel open &8· &fclaim the zone");
    }

    /** Citadel milestone lock — centered stack. */
    public static void announceCitadelMilestone(String teamName, int milestoneIndex, int milestoneSeconds) {
        String roman = milestoneIndex == 1 ? "I" : (milestoneIndex == 2 ? "II" : String.valueOf(milestoneIndex));
        BroadcastUtil.centeredStackHover(
                "&6&lCITADEL",
                "&7Hold &8· &f" + formatOgClock(milestoneSeconds),
                "&6" + teamName + " &7locked &eMilestone " + roman + "&7."
        );
    }

    private static String kothTimerRaw(int secondsRemaining) {
        int sec = Math.max(0, secondsRemaining);
        String color = sec <= 60 ? "&c" : "&f";
        return color + formatOgClock(sec);
    }

    /** OG factions clock (e.g. 5:00, 0:42). */
    public static String formatOgClock(int seconds) {
        int sec = Math.max(0, seconds);
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    public static String barTargetMarked(String timeColored, String bountyFormatted, int clanPoints) {
        return ApexTypography.actionBar("TARGET",
                "&c&lMARKED",
                timeColored,
                "&a$" + bountyFormatted,
                "&6" + clanPoints + " TP");
    }

    /** Warzone Target — hunters in the same world. */
    public static String barTargetTrack(String targetName, int distanceMeters, String timeColored, String bountyFormatted) {
        String distColor = distanceMeters <= 30 ? "&c" : (distanceMeters <= 80 ? "&e" : "&f");
        return ApexTypography.actionBar("TARGET",
                "&c" + targetName,
                distColor + distanceMeters + "m",
                "&a$" + bountyFormatted,
                timeColored);
    }

    /** Warzone Target — hunters in another world. */
    public static String barTargetRemote(String targetName, String timeColored, String bountyFormatted) {
        return ApexTypography.actionBar("TARGET",
                "&c" + targetName,
                "&7Warzone",
                "&a$" + bountyFormatted,
                timeColored);
    }

    /** Lottery ticket buy / draw segment. */
    public static String lotteryLine(String detail) {
        return ChatUtil.channel("LOTTERY") + ChatUtil.color(detail);
    }

    // ── Lottery chat broadcasts (centered stack, outpost style) ──────────────

    /** Pot-status ping (15m / 10m / 5m / 1m). */
    public static void announceLotteryStatus(String potFormatted, String timeLeft, int entries) {
        String tickets = entries == 1 ? "entry" : "entries";
        BroadcastUtil.centeredStackHover(
                "&6&lLOTTERY",
                "&7Buy tickets with &e/lottery",
                "&a$" + potFormatted + " &7draws in &e" + timeLeft
                        + " &8· &f" + entries + " &7" + tickets + "."
        );
    }

    /** Final countdown (30s / 10s). */
    public static void announceLotteryCountdown(long secondsLeft, String potFormatted) {
        BroadcastUtil.centeredStack(
                "&6&lLOTTERY",
                "&7Draw in &c" + secondsLeft + "s &8· &a$" + potFormatted + "&7."
        );
    }

    /** Winner drawn. Chance / ticket split on hover. */
    public static void announceLotteryWinner(String winnerName, String prizeFormatted,
                                             String chancePercent, int winnerTickets, int totalTickets,
                                             String nextDraw) {
        String hover = "&7Won with &e" + chancePercent + "% &7chance\n"
                + "&f" + winnerTickets + "/" + totalTickets + " &7tickets\n"
                + "&7Next draw in &e" + nextDraw;
        BroadcastUtil.centeredStackHover(
                "&6&lLOTTERY",
                hover,
                "&f" + winnerName + " &7won &a$" + prizeFormatted + "&7."
        );
    }

    /** No entries — pot rolls into the next draw. */
    public static void announceLotteryRollover(String potFormatted, String nextDraw) {
        BroadcastUtil.centeredStack(
                "&6&lLOTTERY",
                "&7No entries — &a$" + potFormatted + " &7rolls over in &e" + nextDraw + "&7."
        );
    }

    // ── Tournament chat broadcasts ────────────────────────────────────────────

    private static final String[] TOURNAMENT_MEDALS = {"&6&l#1", "&e&l#2", "&f&l#3"};
    private static final String[] TOURNAMENT_TIERS = {"first", "second", "third"};

    public static void broadcastTournament(String body) {
        Bukkit.broadcastMessage(ChatUtil.color("  &6&lTOURNAMENT &8» &r" + body));
    }

    public static void announceTournamentRegistration(String modeStr, String kitName, int maxTeams,
                                                      List<String> prizeBodyLines, boolean teamMode) {
        List<String> body = new ArrayList<>();
        body.add("&aRegistration is open");
        body.add("&7" + modeStr + " &8· &f" + kitName + " kit &8· &f" + maxTeams + " &7team cap");
        if (prizeBodyLines != null && !prizeBodyLines.isEmpty()) {
            body.add(null);
            body.addAll(prizeBodyLines);
        }
        body.add(null);
        if (teamMode) {
            body.add("&7Captain &f/t join &8· &7Invite &f/t invite <player>");
            body.add("&7Invited players &f/t accept");
        } else {
            body.add("&7Register with &f/t join");
        }
        announce("&6&lTOURNAMENT &8» &aRegistration Open", body.toArray(new String[0]));
    }

    public static void announceTournamentStart(String modeStr, int teamCount) {
        announce(
                "&6&lTOURNAMENT &8» &aBrackets Live",
                "&7" + modeStr + " &8· &f" + teamCount + " &7teams",
                "&7Matches start in &e5 &7seconds"
        );
    }

    public static void announceTournamentRoundComplete(int teamsLeft) {
        announce(
                "&6&lTOURNAMENT &8» &eRound Complete",
                "&f" + teamsLeft + " &7teams remain"
        );
    }

    public static void announceTournamentMatchResult(String winnerName, String loserName) {
        announce(
                "&6&lTOURNAMENT &8» &aMatch Result",
                "&a" + winnerName + " &7defeated &c" + loserName
        );
    }

    public static void announceTournamentMatchTimeout() {
        announce(
                "&6&lTOURNAMENT &8» &eMatch Timeout",
                "&7Resolving by total team health"
        );
    }

    public static void announceTournamentForfeit(String playerName, String teamName, String reason) {
        announce(
                "&6&lTOURNAMENT &8» &cForfeit",
                "&c" + playerName + " &7" + reason,
                "&c" + teamName + " &7removed from the bracket"
        );
    }

    public static void announceTournamentCancelled(String reason) {
        announce(
                "&6&lTOURNAMENT &8» &cCancelled",
                reason != null && !reason.isEmpty() ? "&7" + reason : "&7Ended by staff"
        );
    }

    public static void announceTournamentRegistrationClosed() {
        announce(
                "&6&lTOURNAMENT &8» &eRegistration Closed",
                "&7Waiting for staff to start brackets",
                "&7Use &f/t start &7when ready"
        );
    }

    public static void announceTournamentRegistrationReminder(String modeStr, int teamCount, int maxTeams) {
        announce(
                "&6&lTOURNAMENT &8» &eStill Open",
                "&7" + modeStr + " &8· &f" + teamCount + "&7/&f" + maxTeams + " &7teams registered",
                "&7Captain &f/t join &8· &7Invite &f/t invite <player>"
        );
    }

    public static void announceTournamentChampion(String teamName, List<String> prizeBodyLines) {
        List<String> body = new ArrayList<>();
        body.add("&6&l" + teamName);
        if (prizeBodyLines != null && !prizeBodyLines.isEmpty()) {
            body.add(null);
            body.add("&7Prizes");
            body.addAll(prizeBodyLines);
        }
        announce("&6&lTOURNAMENT &8» &6Champions", body.toArray(new String[0]));
    }

    /** Build Hardpoint-style prize section from tier maps. */
    public static List<String> formatTournamentPrizeBody(
            List<String> first, List<String> second, List<String> third) {
        List<String> body = new ArrayList<>();
        appendTournamentTier(body, 0, first);
        appendTournamentTier(body, 1, second);
        appendTournamentTier(body, 2, third);
        return body;
    }

    private static void appendTournamentTier(List<String> body, int tierIndex, List<String> lines) {
        if (lines == null || lines.isEmpty()) return;
        if (!body.isEmpty() && body.get(body.size() - 1) != null) {
            body.add(null);
        }
        String header = tierIndex == 0 ? "&7Winning Team" : (tierIndex == 1 ? "&7Runner-Up" : "&73rd Place");
        body.add(TOURNAMENT_MEDALS[tierIndex] + " " + header);
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            String trimmed = line.trim();
            if (trimmed.startsWith("&8-") || trimmed.startsWith("§8-")) {
                body.add(trimmed.replace('§', '&'));
            } else {
                body.add("&8- " + trimmed.replace('§', '&'));
            }
        }
    }

    public static String tournamentTierKey(int rank) {
        if (rank >= 1 && rank <= 3) return TOURNAMENT_TIERS[rank - 1];
        return null;
    }

    // ── Fishing / Silverfish contests ─────────────────────────────────────────

    private static final String[] CONTEST_MEDALS = {"&6&l#1", "&e&l#2", "&f&l#3", "&7#4", "&7#5"};

    /**
     * Contest begin — activity + duration. Payouts sit on hover.
     */
    public static void announceFishingStart(int durationSeconds, double[] cashRewards, double[] clanPointRewards) {
        announceContestStart(
                "&a&lFISHING CONTEST",
                "&7Head to a lake and start catching fish.",
                durationSeconds, cashRewards, clanPointRewards);
    }

    public static void announceSilverfishStart(int durationSeconds, double[] cashRewards, double[] clanPointRewards) {
        announceContestStart(
                "&7&lSILVERFISH CONTEST",
                "&7Head to the pit and start slaying silvermites.",
                durationSeconds, cashRewards, clanPointRewards);
    }

    private static void announceContestStart(String header, String activityLine, int durationSeconds,
                                             double[] cashRewards, double[] clanPointRewards) {
        BroadcastUtil.centeredStackHover(
                header,
                buildContestStartHover(activityLine, cashRewards, clanPointRewards),
                activityLine,
                "&7The contest runs for &f" + formatHumanDuration(durationSeconds) + "&7."
        );
    }

    private static String buildContestStartHover(String activityLine, double[] cashRewards, double[] clanPointRewards) {
        StringBuilder hover = new StringBuilder();
        if (activityLine != null && !activityLine.isEmpty()) {
            hover.append(activityLine).append("\n\n");
        }
        int count = contestPrizeCount(cashRewards, clanPointRewards);
        if (count == 0) {
            hover.append("&7Top five pay &a$ &7and &6Team Points");
            return hover.toString();
        }
        for (int i = 0; i < count; i++) {
            String row = formatContestPlacementPrize(i, cashRewards, clanPointRewards);
            if (row != null) {
                hover.append(row).append("\n");
            }
        }
        return hover.toString();
    }

    private static int contestPrizeCount(double[] cashRewards, double[] clanPointRewards) {
        int n = 0;
        if (cashRewards != null) n = Math.max(n, cashRewards.length);
        if (clanPointRewards != null) n = Math.max(n, clanPointRewards.length);
        return Math.min(n, CONTEST_MEDALS.length);
    }

    /** e.g. {@code » 1st Place: $2,500 and 200 Team Points} */
    private static String formatContestPlacementPrize(int index, double[] cashRewards, double[] clanPointRewards) {
        boolean hasCash = cashRewards != null && index < cashRewards.length && cashRewards[index] > 0;
        boolean hasPts = clanPointRewards != null && index < clanPointRewards.length && clanPointRewards[index] > 0;
        if (!hasCash && !hasPts) return null;
        StringBuilder sb = new StringBuilder("&8» &7");
        sb.append(contestOrdinal(index)).append(" Place: ");
        if (hasCash) {
            sb.append("&a$").append(formatContestMoney(cashRewards[index]));
        }
        if (hasPts) {
            if (hasCash) sb.append(" &7and ");
            sb.append("&6").append(formatContestMoney(clanPointRewards[index])).append(" Team Points");
        }
        return sb.toString();
    }

    private static String contestOrdinal(int index) {
        switch (index) {
            case 0:
                return "1st";
            case 1:
                return "2nd";
            case 2:
                return "3rd";
            default:
                return (index + 1) + "th";
        }
    }

    private static String formatContestMoney(double amount) {
        return String.format(Locale.US, "%,.0f", amount);
    }

    public static void broadcastFishing(String body) {
        Bukkit.broadcastMessage(ChatUtil.color("&a&lFISHING " + ApexTypography.SEP_CHANNEL + body));
    }

    public static void broadcastSilverfish(String body) {
        Bukkit.broadcastMessage(ChatUtil.color("&7&lSILVERFISH " + ApexTypography.SEP_CHANNEL + body));
    }

    /**
     * Contest results — winner sentence in chat, podium and payouts on hover.
     */
    public static void announceContestResults(String header, String unitLabel, String[] names, int[] scores,
                                              String[] rewardHints) {
        if (names == null || names.length == 0 || names[0] == null) {
            BroadcastUtil.centeredStack(header, "&7Nobody scored this round.");
            return;
        }

        StringBuilder hover = new StringBuilder();
        hover.append("&7Standings");
        int count = Math.min(names.length, CONTEST_MEDALS.length);
        for (int i = 0; i < count; i++) {
            if (names[i] == null) continue;
            hover.append("\n").append(CONTEST_MEDALS[i]).append(" &f").append(names[i]);
            if (scores != null && i < scores.length) {
                hover.append(" &8· &e").append(scores[i]).append(" &7").append(unitLabel);
            }
            if (rewardHints != null && i < rewardHints.length
                    && rewardHints[i] != null && !rewardHints[i].isEmpty()) {
                hover.append(" &8· ").append(rewardHints[i]);
            }
        }

        int winnerScore = (scores != null && scores.length > 0) ? scores[0] : 0;
        BroadcastUtil.centeredStackHover(
                header,
                hover.toString(),
                "&f" + names[0] + " &7won with &e" + winnerScore + " &7" + unitLabel + "."
        );
    }

    public static void announceKotlStart(String duration, String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&6&lKING OF THE LADDER",
                hoverAmpersand,
                "&7Climb and hold the &firon peak&7.",
                "&7Ends in &e" + duration + "&7."
        );
    }

    public static void announceKotlWinner(String winnerName, int secondsHeld, String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&6&lKING OF THE LADDER",
                hoverAmpersand,
                "&f" + winnerName + " &7held the peak for &e" + secondsHeld + "s&7."
        );
    }

    public static void announceKotlEnded(String bodyAmpersand) {
        BroadcastUtil.centeredStack("&6&lKING OF THE LADDER", bodyAmpersand);
    }

    // ── Warzone rotations (Target, Bloodbath, Supply) ───────────────────────

    public static void announceTargetStart(String targetName, String duration, String rewardMoney, int teamPoints) {
        StringBuilder hover = new StringBuilder();
        hover.append("&7Survive the timer or claim the bounty");
        hover.append("\n").append(metaLine("Time limit", duration));
        hover.append("\n").append(metaLine("Bounty", "&a" + rewardMoney + " &7+ &6" + teamPoints + " Team Points"));
        BroadcastUtil.centeredStackHover(
                "&c&lTARGET",
                hover.toString(),
                "&c" + targetName + " &7is marked in &cWarzone&7."
        );
    }

    public static void broadcastTarget(String bodyAmpersand) {
        broadcastChannel("TARGET", bodyAmpersand);
    }

    public static void announceBloodbathStart() {
        announceBloodbathStart(10,
                "&4&lBloodbath\n\n&7Top 3 earn cash, Team Points, and Tokens.");
    }

    public static void announceBloodbathStart(int durationMinutes, String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&4&lBLOODBATH",
                hoverAmpersand,
                "&7Deal the most player damage in &cWarzone &8· &f"
                        + durationMinutes + " minute" + (durationMinutes == 1 ? "" : "s") + "&7."
        );
    }

    public static void announceBloodbathWarn() {
        announceBloodbathWarn("&eOne minute left&7.");
    }

    public static void announceBloodbathWarn(String bodyLine) {
        BroadcastUtil.centeredStack("&4&lBLOODBATH", bodyLine);
    }

    public static void announceBloodbathEnd(String... body) {
        BroadcastUtil.centeredStack("&4&lBLOODBATH", body);
    }

    public static void announceBloodbathResults(String hoverAmpersand, String... body) {
        BroadcastUtil.centeredStackHover("&4&lBLOODBATH", hoverAmpersand, body);
    }

    public static void announceBloodbathCancelled() {
        BroadcastUtil.centeredStack("&4&lBLOODBATH", "&7Called off — no payouts.");
    }

    public static void announceTargetOneMinute() {
        BroadcastUtil.centeredStack(
                "&c&lTARGET",
                "&7The Target must survive &c1 more minute&7."
        );
    }

    public static void announceTargetSurvived(String targetName, String rewardMoney) {
        BroadcastUtil.centeredStackHover(
                "&c&lTARGET",
                metaLine("Bounty", "&a" + rewardMoney),
                "&f" + targetName + " &7survived the hunt."
        );
    }

    public static void announceTargetClaimed(String targetName, String killerName, String rewardMoney) {
        BroadcastUtil.centeredStackHover(
                "&c&lTARGET",
                metaLine("Bounty", "&a" + rewardMoney),
                "&c" + targetName + " &7was eliminated by &f" + killerName + "&7."
        );
    }

    public static void announceSupplyCaches(int count, int minutes) {
        announceSupplyCachesStart(count, minutes,
                "&6&lSupply Caches\n\n&7Expire in &f" + minutes
                        + " minute" + (minutes == 1 ? "" : "s")
                        + "\n&7First come, first loot.");
    }

    public static void announceSupplyWarn(int minutesLeft) {
        String time = minutesLeft <= 1 ? "1 minute" : minutesLeft + " minutes";
        BroadcastUtil.centeredStack(
                "&6&lSUPPLY CACHES",
                "&7Expire in &f" + time + "&7."
        );
    }

    public static void announceSupplyEnd(String detailAmpersand) {
        BroadcastUtil.centeredStack("&6&lSUPPLY CACHES", detailAmpersand);
    }

    public static void announceSupplyClaimedAll() {
        announceSupplyCachesCleared();
    }

    public static void broadcastSupply(String bodyAmpersand) {
        broadcastChannel("SUPPLY", bodyAmpersand);
    }

    // ── Destroy The Core (walk-in world event) ──────────────────────────────

    /**
     * Walk-up warning — same stack as KoTH start; coords on a body line.
     */
    public static void announceDtcUpcoming(int warnMinutes, int lives, String coordsLine,
                                           String rewardsLine) {
        int minutes = Math.max(1, warnMinutes);
        BroadcastUtil.centeredStackHover(
                "&6&lDTC",
                dtcEventHover(lives, rewardsLine),
                "&fDestroy The Core &7starts in &e" + minutes
                        + (minutes == 1 ? " minute" : " minutes") + "&7.",
                coordsLine
        );
    }

    /**
     * DTC begin — centered stack like KoTH / Outpost; coords on a body line.
     */
    public static void announceDtcStart(int lives, String coordsLine, String rewardsLine) {
        BroadcastUtil.centeredStackHover(
                "&6&lDTC",
                dtcEventHover(lives, rewardsLine),
                "&fDestroy The Core &7is now active.",
                coordsLine
        );
    }

    /** Last break — one sentence like Outpost captured; standings on hover. */
    public static void announceDtcComplete(String winnerName, String hoverAmpersand) {
        BroadcastUtil.centeredStackHover(
                "&a&lCORE DESTROYED",
                hoverAmpersand,
                "&6" + winnerName + " &7has destroyed the core."
        );
    }

    public static void announceDtcCancelled() {
        BroadcastUtil.centeredStack(
                "&c&lDTC ENDED",
                "&7Called off — no payouts.");
    }

    private static String dtcEventHover(int lives, String rewardsLine) {
        StringBuilder hover = new StringBuilder();
        hover.append("&7Fully break the core to remove each life");
        hover.append("\n").append(metaLine("Lives", String.valueOf(Math.max(1, lives))));
        hover.append("\n").append(metaLine("Location", "&cWarzone"));
        if (rewardsLine != null && !rewardsLine.isEmpty()) {
            hover.append("\n\n").append(metaLine("Rewards", rewardsLine));
        }
        return hover.toString();
    }
}
