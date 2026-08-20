package gg.theapex.core.tournament;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TournamentPrizePreset {

    private final String key;
    private String displayName;
    private final List<String> first = new ArrayList<>();
    private final List<String> second = new ArrayList<>();
    private final List<String> third = new ArrayList<>();
    private final List<String> legacyLines = new ArrayList<>();

    public TournamentPrizePreset(String key) {
        this.key = key;
        this.displayName = key;
    }

    public String getKey() { return key; }

    public String getDisplayName() { return displayName; }

    public void setDisplayName(String displayName) {
        if (displayName != null && !displayName.trim().isEmpty()) {
            this.displayName = displayName.trim();
        }
    }

    public List<String> getFirst() { return Collections.unmodifiableList(first); }

    public List<String> getSecond() { return Collections.unmodifiableList(second); }

    public List<String> getThird() { return Collections.unmodifiableList(third); }

    public List<String> getLegacyLines() { return Collections.unmodifiableList(legacyLines); }

    public void setFirst(List<String> lines) {
        first.clear();
        if (lines != null) first.addAll(lines);
    }

    public void setSecond(List<String> lines) {
        second.clear();
        if (lines != null) second.addAll(lines);
    }

    public void setThird(List<String> lines) {
        third.clear();
        if (lines != null) third.addAll(lines);
    }

    public void setLegacyLines(List<String> lines) {
        legacyLines.clear();
        if (lines != null) legacyLines.addAll(lines);
    }

    public boolean hasStructuredTiers() {
        return !first.isEmpty() || !second.isEmpty() || !third.isEmpty();
    }
}
