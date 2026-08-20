package gg.theapex.core.stafflogs;

import org.bson.Document;

import java.util.Map;
import java.util.UUID;

public class StaffLogEntry {

    private final String id;
    private final long timestamp;
    private final StaffLogType type;
    private final UUID actorUuid;
    private final String actorName;
    private final UUID targetUuid;
    private final String targetName;
    private final String summary;
    private final Map<String, Object> details;

    public StaffLogEntry(String id, long timestamp, StaffLogType type,
                         UUID actorUuid, String actorName,
                         UUID targetUuid, String targetName,
                         String summary, Map<String, Object> details) {
        this.id = id;
        this.timestamp = timestamp;
        this.type = type;
        this.actorUuid = actorUuid;
        this.actorName = actorName;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        this.summary = summary;
        this.details = details;
    }

    public static StaffLogEntry fromDocument(Document doc) {
        if (doc == null) return null;
        String typeRaw = doc.getString("type");
        StaffLogType type = null;
        if (typeRaw != null) {
            try {
                type = StaffLogType.valueOf(typeRaw);
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (type == null) return null;

        UUID actorUuid = parseUuid(doc.getString("actorUuid"));
        UUID targetUuid = parseUuid(doc.getString("targetUuid"));

        Document detailsDoc = doc.get("details", Document.class);
        Map<String, Object> details = detailsDoc != null ? detailsDoc : null;

        Object idObj = doc.get("_id");
        String id = idObj != null ? idObj.toString() : null;

        return new StaffLogEntry(
                id,
                doc.getLong("timestamp") != null ? doc.getLong("timestamp") : 0L,
                type,
                actorUuid,
                doc.getString("actorName"),
                targetUuid,
                doc.getString("targetName"),
                doc.getString("summary"),
                details
        );
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public String getId() {
        return id;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public StaffLogType getType() {
        return type;
    }

    public UUID getActorUuid() {
        return actorUuid;
    }

    public String getActorName() {
        return actorName;
    }

    public UUID getTargetUuid() {
        return targetUuid;
    }

    public String getTargetName() {
        return targetName;
    }

    public String getSummary() {
        return summary;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}
