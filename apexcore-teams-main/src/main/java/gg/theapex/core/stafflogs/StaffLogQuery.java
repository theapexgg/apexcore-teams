package gg.theapex.core.stafflogs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class StaffLogQuery {

    private StaffLogType type;
    private UUID playerUuid;
    private int page = 1;
    private int pageSize = 28;
    private boolean includeSensitive = true;
    private List<StaffLogType> excludedTypes = Collections.emptyList();

    public StaffLogType getType() {
        return type;
    }

    public StaffLogQuery setType(StaffLogType type) {
        this.type = type;
        return this;
    }

    public UUID getPlayerUuid() {
        return playerUuid;
    }

    public StaffLogQuery setPlayerUuid(UUID playerUuid) {
        this.playerUuid = playerUuid;
        return this;
    }

    public int getPage() {
        return page;
    }

    public StaffLogQuery setPage(int page) {
        this.page = Math.max(1, page);
        return this;
    }

    public int getPageSize() {
        return pageSize;
    }

    public StaffLogQuery setPageSize(int pageSize) {
        this.pageSize = Math.max(1, pageSize);
        return this;
    }

    public boolean isIncludeSensitive() {
        return includeSensitive;
    }

    public StaffLogQuery setIncludeSensitive(boolean includeSensitive) {
        this.includeSensitive = includeSensitive;
        return this;
    }

    public List<StaffLogType> getExcludedTypes() {
        return excludedTypes;
    }

    public StaffLogQuery setExcludedTypes(List<StaffLogType> excludedTypes) {
        if (excludedTypes == null || excludedTypes.isEmpty()) {
            this.excludedTypes = Collections.emptyList();
        } else {
            this.excludedTypes = Collections.unmodifiableList(new ArrayList<StaffLogType>(excludedTypes));
        }
        return this;
    }

    public int getSkip() {
        return (page - 1) * pageSize;
    }
}
