package gg.theapex.core.tournament;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class TournamentTeam {
    private final UUID leader;
    private final List<UUID> members;
    private final Map<UUID, String> memberNames;
    private String displayName;
    private boolean alive = true;
    private int championTeamIndex = -1;

    public TournamentTeam(UUID leader) {
        this.leader = leader;
        this.members = new ArrayList<>();
        this.memberNames = new LinkedHashMap<>();
        this.members.add(leader);
        this.memberNames.put(leader, resolveName(leader));
    }

    public TournamentTeam(String displayName, List<String> igns) {
        if (igns == null || igns.isEmpty()) {
            throw new IllegalArgumentException("Tournament team requires at least one member");
        }
        UUID first = uuidFromName(igns.get(0));
        this.leader = first;
        this.members = new ArrayList<>();
        this.memberNames = new LinkedHashMap<>();
        this.displayName = displayName;
        for (String ign : igns) {
            addMember(ign);
        }
        if (!this.members.contains(first)) {
            this.members.add(0, first);
            this.memberNames.put(first, cleanName(igns.get(0)));
        }
    }

    public UUID getLeader() { return leader; }
    public List<UUID> getMembers() { return members; }

    public int getChampionTeamIndex() { return championTeamIndex; }

    public void setChampionTeamIndex(int championTeamIndex) {
        this.championTeamIndex = championTeamIndex;
    }

    public boolean isChampionTeam() { return championTeamIndex > 0; }

    public void replaceMembersByName(List<String> igns) {
        this.members.clear();
        this.memberNames.clear();
        if (igns == null) return;
        for (String ign : igns) {
            addMember(ign);
        }
    }

    public void addMember(UUID uuid) {
        if (!members.contains(uuid)) members.add(uuid);
        if (!memberNames.containsKey(uuid)) memberNames.put(uuid, resolveName(uuid));
    }

    public void addMember(String ign) {
        String clean = cleanName(ign);
        if (clean.isEmpty()) return;
        UUID uuid = uuidFromName(clean);
        if (!members.contains(uuid)) members.add(uuid);
        memberNames.put(uuid, clean);
    }

    public boolean isFull(int teamSize) { return members.size() >= teamSize; }

    public boolean contains(Player p) {
        return p != null && members.contains(p.getUniqueId());
    }

    public boolean contains(UUID uuid) {
        return members.contains(uuid);
    }

    public boolean isAlive() { return alive; }
    public void setAlive(boolean alive) { this.alive = alive; }

    public String getDisplayName() { return displayName; }

    public void setDisplayName(String displayName) {
        if (displayName != null && !displayName.trim().isEmpty()) {
            this.displayName = displayName.trim();
        }
    }

    public String getName() {
        if (displayName != null && !displayName.trim().isEmpty()) return displayName;
        String leaderName = memberNames.get(leader);
        if (leaderName == null || leaderName.trim().isEmpty()) leaderName = resolveName(leader);
        return leaderName + (members.size() > 1 ? "'s Team" : "");
    }

    public List<String> getMemberNames() {
        List<String> names = new ArrayList<>();
        for (UUID uuid : members) {
            String name = memberNames.get(uuid);
            if (name == null || name.trim().isEmpty()) name = resolveName(uuid);
            names.add(name);
        }
        return names;
    }

    public String getRosterLine() {
        StringBuilder sb = new StringBuilder();
        List<String> names = getMemberNames();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(names.get(i));
        }
        return sb.toString();
    }

    public void sendMessage(String msg) {
        for (UUID uuid : members) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendMessage(msg);
        }
    }

    private static UUID uuidFromName(String name) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(cleanName(name));
        return offline.getUniqueId();
    }

    private static String resolveName(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        String name = offline != null ? offline.getName() : null;
        return name != null ? name : uuid.toString().substring(0, 8);
    }

    private static String cleanName(String name) {
        return name == null ? "" : name.trim();
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        TournamentTeam other = (TournamentTeam) obj;
        return leader.equals(other.leader);
    }

    @Override
    public int hashCode() {
        return leader.hashCode();
    }
}
