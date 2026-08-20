package gg.theapex.core.managers;

import org.bukkit.Location;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BackManager {

    private final Map<UUID, Location> lastLocations = new ConcurrentHashMap<>();

    public void setLastLocation(UUID uuid, Location loc) {
        if (loc != null && loc.getWorld() != null) {
            lastLocations.put(uuid, loc.clone());
        }
    }

    public Location getLastLocation(UUID uuid) {
        return lastLocations.get(uuid);
    }

    public void unload(UUID uuid) {
        lastLocations.remove(uuid);
    }
}
