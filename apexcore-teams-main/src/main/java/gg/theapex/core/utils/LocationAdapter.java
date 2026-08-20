package gg.theapex.core.utils;  // Or appropriate package

import com.google.gson.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;

import java.lang.reflect.Type;

public class LocationAdapter implements JsonSerializer<Location>, JsonDeserializer<Location> {
    public static final LocationAdapter INSTANCE = new LocationAdapter();

    @Override
    public JsonElement serialize(Location loc, Type type, JsonSerializationContext ctx) {
        if (loc == null || loc.getWorld() == null) return JsonNull.INSTANCE;
        JsonObject obj = new JsonObject();
        obj.addProperty("world", loc.getWorld().getName());
        obj.addProperty("x", loc.getX());
        obj.addProperty("y", loc.getY());
        obj.addProperty("z", loc.getZ());
        obj.addProperty("yaw", (float) loc.getYaw());
        obj.addProperty("pitch", (float) loc.getPitch());
        return obj;
    }

    @Override
    public Location deserialize(JsonElement json, Type type, JsonDeserializationContext ctx) throws JsonParseException {
        if (json.isJsonNull()) return null;
        JsonObject obj = json.getAsJsonObject();
        String worldName = obj.get("world").getAsString();
        org.bukkit.World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        return new Location(world,
                obj.get("x").getAsDouble(),
                obj.get("y").getAsDouble(),
                obj.get("z").getAsDouble(),
                obj.getAsJsonPrimitive("yaw").getAsFloat(),
                obj.getAsJsonPrimitive("pitch").getAsFloat());
    }
}
