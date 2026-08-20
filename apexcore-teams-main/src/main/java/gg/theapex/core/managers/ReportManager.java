package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class ReportManager {

    private final ApexCore plugin;

    private final Map<String, Report> reports = new ConcurrentHashMap<>();
    private final Map<UUID, Long> reportCooldowns = new ConcurrentHashMap<>();

    private static final long COOLDOWN_MS      = 60_000L;
    private static final long DUPLICATE_WINDOW = 300_000L;
    private static final long CLEANUP_AGE_MS   = 24 * 60 * 60 * 1000L;
    private static final String PERM_STAFF     = "apex.staff";
    public  static final String PREFIX         = ChatUtil.color("&6&lAPEX &8» &7");

    private final AtomicInteger idCounter = new AtomicInteger(1000);

    public ReportManager(ApexCore plugin) {
        this.plugin = plugin;
        // Auto-cleanup every 30 minutes async
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::cleanup, 36_000L, 36_000L);
    }

    // ─────────────────────────────────────────────
    // SUBMIT
    // ─────────────────────────────────────────────

    public enum SubmitResult {
        SUCCESS, SELF_REPORT, STAFF_TARGET, ON_COOLDOWN, DUPLICATE
    }

    public SubmitResult submitReport(Player reporter, Player target,
                                     ReportType type, String reason) {
        if (reporter.equals(target))           return SubmitResult.SELF_REPORT;
        if (target.hasPermission(PERM_STAFF))  return SubmitResult.STAFF_TARGET;

        long now = System.currentTimeMillis();
        long last = reportCooldowns.getOrDefault(reporter.getUniqueId(), 0L);
        if ((now - last) < COOLDOWN_MS)        return SubmitResult.ON_COOLDOWN;

        for (Report r : reports.values()) {
            if (r.getReporterUUID().equals(reporter.getUniqueId())
                    && r.getTargetUUID().equals(target.getUniqueId())
                    && r.getStatus() == ReportStatus.OPEN
                    && (now - r.getTimestamp()) < DUPLICATE_WINDOW) {
                return SubmitResult.DUPLICATE;
            }
        }

        reportCooldowns.put(reporter.getUniqueId(), now);
        String id = String.valueOf(idCounter.getAndIncrement());
        Report report = new Report(id, reporter.getUniqueId(), reporter.getName(),
                target.getUniqueId(), target.getName(), type, reason);
        reports.put(id, report);

        sendReportConfirmation(reporter, target, type, reason);
        alertStaff(reporter, target, type, reason, id, report);

        return SubmitResult.SUCCESS;
    }

    private void sendReportConfirmation(Player reporter, Player target,
                                        ReportType type, String reason) {
        reporter.sendMessage("");
        reporter.sendMessage(ChatUtil.color("&8&m─────────────────────────────────"));
        reporter.sendMessage(ChatUtil.color("  &6&lAPEX &8• &a&lREPORT SUBMITTED"));
        reporter.sendMessage(ChatUtil.color(""));
        reporter.sendMessage(ChatUtil.color("  &7Player   &8» &c" + target.getName()));
        reporter.sendMessage(ChatUtil.color("  &7Type     &8» &e" + type.getDisplay()));
        reporter.sendMessage(ChatUtil.color("  &7Details  &8» &f" + reason));
        reporter.sendMessage(ChatUtil.color(""));
        reporter.sendMessage(ChatUtil.color("  &7Our staff team has been &aalerted&7."));
        reporter.sendMessage(ChatUtil.color("  &7Thank you for keeping APEX clean!"));
        reporter.sendMessage(ChatUtil.color("&8&m─────────────────────────────────"));
        reporter.sendMessage("");
        reporter.playSound(reporter.getLocation(), Sound.NOTE_PLING, 1f, 1.4f);
    }

    private void alertStaff(Player reporter, Player target, ReportType type,
                            String reason, String id, Report report) {
        String alert = ChatUtil.color(
                "\n&8&m───────────────────────────────────────\n" +
                        "  &6&l⚠ &c&lAPEX REPORT &8[&f#" + id + "&8]\n" +
                        "\n" +
                        "  &7Reporter &8» &f" + reporter.getName() + "\n" +
                        "  &7Target   &8» &c&n" + target.getName() + "\n" +
                        "  &7Category &8» &e" + type.getDisplay() + "\n" +
                        "  &7Details  &8» &f" + reason + "\n" +
                        "\n" +
                        "  &6&l➤ &7Use &f/reports &7to open the report panel\n" +
                        "&8&m───────────────────────────────────────"
        );

        int alerted = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission(PERM_STAFF)) {
                p.sendMessage(alert);
                p.playSound(p.getLocation(), Sound.NOTE_PLING, 1f, 1.8f);
                alerted++;
            }
        }

        if (alerted == 0) report.addNote("No staff online at submission time.");

        Bukkit.getConsoleSender().sendMessage(ChatUtil.color(
                "&6[APEX REPORT] &f#" + id + " &8| &f" + reporter.getName() + " &7reported &c"
                        + target.getName() + " &8| &e" + type.getDisplay() + "&8: &7" + reason
        ));
    }

    // ─────────────────────────────────────────────
    // HANDLE / RESOLVE / DISMISS
    // ─────────────────────────────────────────────

    public boolean handleReport(Player staff, String reportId) {
        Report report = reports.get(reportId);
        if (report == null) {
            staff.sendMessage(PREFIX + "&cReport &f#" + reportId + " &cdoes not exist.");
            return false;
        }
        if (report.getStatus() != ReportStatus.OPEN) {
            staff.sendMessage(PREFIX + "&cThis report is already &e"
                    + report.getStatus().name().toLowerCase().replace("_", " ") + "&c.");
            return false;
        }

        report.setStatus(ReportStatus.IN_PROGRESS);
        report.setHandlerName(staff.getName());
        report.setHandlerUUID(staff.getUniqueId());

        staff.sendMessage(PREFIX + "&aYou are now handling report &f#" + reportId
                + " &7(&c" + report.getTargetName() + "&7)");

        Player target = Bukkit.getPlayer(report.getTargetUUID());
        if (target != null) {
            staff.sendMessage(PREFIX + "&7Target is &aONLINE &8• &e/tp " + target.getName());
        } else {
            staff.sendMessage(PREFIX + "&7Target is &cOFFLINE&7.");
        }

        notifyOtherStaff(staff, ChatUtil.color(PREFIX + "&e" + staff.getName()
                + " &7is now handling &f#" + reportId + " &8(&c" + report.getTargetName() + "&8)"));
        return true;
    }

    public boolean resolveReport(Player staff, String reportId, String resolution) {
        Report report = reports.get(reportId);
        if (report == null) {
            staff.sendMessage(PREFIX + "&cReport &f#" + reportId + " &cdoes not exist.");
            return false;
        }
        if (report.getStatus() == ReportStatus.RESOLVED) {
            staff.sendMessage(PREFIX + "&cThis report was already resolved.");
            return false;
        }

        report.setStatus(ReportStatus.RESOLVED);
        report.setResolution(resolution);
        report.setHandlerName(staff.getName());
        report.setHandlerUUID(staff.getUniqueId());

        staff.sendMessage(PREFIX + "&aReport &f#" + reportId + " &ahas been resolved.");

        Player reporter = Bukkit.getPlayer(report.getReporterUUID());
        if (reporter != null) {
            reporter.sendMessage("");
            reporter.sendMessage(ChatUtil.color("&8&m─────────────────────────────────"));
            reporter.sendMessage(ChatUtil.color("  &6&lAPEX &8• &a&lREPORT UPDATE"));
            reporter.sendMessage(ChatUtil.color(""));
            reporter.sendMessage(ChatUtil.color("  &7Your report against &c" + report.getTargetName()));
            reporter.sendMessage(ChatUtil.color("  &7has been &aRESOLVED &7by our staff."));
            reporter.sendMessage(ChatUtil.color(""));
            reporter.sendMessage(ChatUtil.color("  &7Handler  &8» &e" + staff.getName()));
            reporter.sendMessage(ChatUtil.color("  &7Outcome  &8» &f" + resolution));
            reporter.sendMessage(ChatUtil.color(""));
            reporter.sendMessage(ChatUtil.color("  &7Thank you for keeping APEX fair!"));
            reporter.sendMessage(ChatUtil.color("&8&m─────────────────────────────────"));
            reporter.sendMessage("");
            reporter.playSound(reporter.getLocation(), Sound.NOTE_PLING, 1f, 1.6f);
        }

        notifyOtherStaff(staff, ChatUtil.color(PREFIX + "&aReport &f#" + reportId
                + " &7resolved by &e" + staff.getName()));
        return true;
    }

    public boolean dismissReport(Player staff, String reportId, String reason) {
        Report report = reports.get(reportId);
        if (report == null) {
            staff.sendMessage(PREFIX + "&cReport &f#" + reportId + " &cdoes not exist.");
            return false;
        }
        if (report.getStatus() == ReportStatus.DISMISSED
                || report.getStatus() == ReportStatus.RESOLVED) {
            staff.sendMessage(PREFIX + "&cThis report is already closed.");
            return false;
        }

        report.setStatus(ReportStatus.DISMISSED);
        report.setResolution("Dismissed: " + reason);
        report.setHandlerName(staff.getName());
        report.setHandlerUUID(staff.getUniqueId());

        staff.sendMessage(PREFIX + "&7Report &f#" + reportId + " &7has been &cdismissed&7.");
        notifyOtherStaff(staff, ChatUtil.color(PREFIX + "&7Report &f#" + reportId
                + " &7dismissed by &e" + staff.getName()));
        return true;
    }

    private void notifyOtherStaff(Player exclude, String message) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission(PERM_STAFF) && !p.equals(exclude)) {
                p.sendMessage(message);
            }
        }
    }

    // ─────────────────────────────────────────────
    // QUERIES
    // ─────────────────────────────────────────────

    public List<Report> getOpenReports() {
        return reports.values().stream()
                .filter(r -> r.getStatus() == ReportStatus.OPEN)
                .collect(Collectors.toList());
    }

    public List<Report> getActiveReports() {
        return reports.values().stream()
                .filter(r -> r.getStatus() == ReportStatus.OPEN
                        || r.getStatus() == ReportStatus.IN_PROGRESS)
                .collect(Collectors.toList());
    }

    public List<Report> getAllReports() {
        return new ArrayList<>(reports.values());
    }

    public List<Report> getReportsByTarget(UUID uuid) {
        return reports.values().stream()
                .filter(r -> r.getTargetUUID().equals(uuid))
                .collect(Collectors.toList());
    }

    public Report getReport(String id) {
        return reports.get(id);
    }

    public long getRemainingCooldown(UUID uuid) {
        long last = reportCooldowns.getOrDefault(uuid, 0L);
        long remaining = COOLDOWN_MS - (System.currentTimeMillis() - last);
        return Math.max(0, remaining / 1000);
    }

    public void cleanup() {
        long cutoff = System.currentTimeMillis() - CLEANUP_AGE_MS;
        reports.entrySet().removeIf(e ->
                (e.getValue().getStatus() == ReportStatus.RESOLVED
                        || e.getValue().getStatus() == ReportStatus.DISMISSED)
                        && e.getValue().getTimestamp() < cutoff
        );
    }

    // ─────────────────────────────────────────────
    // ENUMS
    // ─────────────────────────────────────────────

    public enum ReportType {
        HACKING("Hacking / Cheating"),
        CHAT_ABUSE("Chat Abuse / Toxicity"),
        BUG_ABUSE("Bug / Exploit Abuse"),
        TEAMING("Illegal Teaming"),
        SPAM("Spam / Flooding"),
        OTHER("Other");

        private final String display;
        ReportType(String d) { this.display = d; }
        public String getDisplay() { return display; }
    }

    public enum ReportStatus {
        OPEN, IN_PROGRESS, RESOLVED, DISMISSED
    }

    // ─────────────────────────────────────────────
    // REPORT DATA CLASS
    // ─────────────────────────────────────────────

    public static class Report {
        private final String id;
        private final UUID reporterUUID;
        private final String reporterName;
        private final UUID targetUUID;
        private final String targetName;
        private final ReportType type;
        private final String reason;
        private final long timestamp;
        private final List<String> notes = new ArrayList<>();

        private ReportStatus status = ReportStatus.OPEN;
        private String handlerName;
        private UUID handlerUUID;
        private String resolution;

        public Report(String id, UUID reporterUUID, String reporterName,
                      UUID targetUUID, String targetName,
                      ReportType type, String reason) {
            this.id           = id;
            this.reporterUUID = reporterUUID;
            this.reporterName = reporterName;
            this.targetUUID   = targetUUID;
            this.targetName   = targetName;
            this.type         = type;
            this.reason       = reason;
            this.timestamp    = Instant.now().toEpochMilli();
        }

        public void addNote(String note) { notes.add(note); }

        public String getId()             { return id; }
        public UUID getReporterUUID()     { return reporterUUID; }
        public String getReporterName()   { return reporterName; }
        public UUID getTargetUUID()       { return targetUUID; }
        public String getTargetName()     { return targetName; }
        public ReportType getType()       { return type; }
        public String getReason()         { return reason; }
        public long getTimestamp()        { return timestamp; }
        public ReportStatus getStatus()   { return status; }
        public String getHandlerName()    { return handlerName; }
        public UUID getHandlerUUID()      { return handlerUUID; }
        public String getResolution()     { return resolution; }
        public List<String> getNotes()    { return notes; }

        public void setStatus(ReportStatus s)  { this.status = s; }
        public void setHandlerName(String n)   { this.handlerName = n; }
        public void setHandlerUUID(UUID u)     { this.handlerUUID = u; }
        public void setResolution(String r)    { this.resolution = r; }
    }
}