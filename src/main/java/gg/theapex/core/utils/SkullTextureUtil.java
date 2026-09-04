package gg.theapex.core.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bakes player skins onto 1.8 skull items. {@code SkullMeta.setOwner} fills the
 * GameProfile asynchronously, so items cloned into a GUI before Mojang replies
 * stay Steve.
 */
public final class SkullTextureUtil {

    private static final Map<UUID, Skin> CACHE = new ConcurrentHashMap<UUID, Skin>();

    private SkullTextureUtil() {}

    public static final class Skin {
        public final String texture;
        public final String signature;
        public final String name;

        public Skin(String texture, String signature, String name) {
            this.texture = texture;
            this.signature = signature;
            this.name = name;
        }

        public boolean hasTexture() {
            return texture != null && !texture.isEmpty();
        }

        public boolean hasSignedTexture() {
            return hasTexture() && signature != null && !signature.isEmpty();
        }
    }

    /**
     * Resolve a baked skin. Safe to call off the main thread (may hit Mojang).
     * Online players are copied locally; otherwise UUID sessionserver, then name.
     */
    public static Skin resolve(UUID uuid, String name) {
        if (uuid != null) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) {
                Skin live = fromOnline(online);
                if (live != null && live.hasTexture()) {
                    CACHE.put(uuid, live);
                    return live;
                }
            }
            Skin cached = CACHE.get(uuid);
            if (cached != null && cached.hasTexture()) return cached;

            Skin fetched = fetchByUuid(uuid);
            if (fetched != null && fetched.hasTexture()) {
                CACHE.put(uuid, fetched);
                return fetched;
            }
        }

        if (name != null && !name.isEmpty() && !"Unknown".equalsIgnoreCase(name)) {
            Skin fetched = fetchByName(name);
            if (fetched != null && fetched.hasTexture()) {
                if (uuid != null) CACHE.put(uuid, fetched);
                return fetched;
            }
        }
        return uuid != null ? CACHE.get(uuid) : null;
    }

    public static Skin fromOnline(Player player) {
        if (!(player instanceof CraftPlayer)) return null;
        try {
            GameProfile profile = ((CraftPlayer) player).getProfile();
            if (profile == null) return null;
            Collection<Property> textures = profile.getProperties().get("textures");
            if (textures == null || textures.isEmpty()) return null;
            Property prop = textures.iterator().next();
            if (prop == null || prop.getValue() == null || prop.getValue().isEmpty()) return null;
            String profileName = profile.getName() != null ? profile.getName() : player.getName();
            return new Skin(prop.getValue(), prop.getSignature(), profileName);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static Skin fetchByName(String username) {
        if (username == null || username.isEmpty()) return null;
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://api.mojang.com/users/profiles/minecraft/" + username);
            conn = open(url);
            if (conn.getResponseCode() != 200) return null;
            JsonObject json = new JsonParser().parse(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (!json.has("id")) return null;
            UUID uuid = parseMojangId(json.get("id").getAsString());
            Skin skin = fetchByUuid(uuid);
            if (skin != null && uuid != null) CACHE.put(uuid, skin);
            return skin;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static Skin fetchByUuid(UUID uuid) {
        if (uuid == null) return null;
        HttpURLConnection conn = null;
        try {
            String id = uuid.toString().replace("-", "");
            URL url = new URL("https://sessionserver.mojang.com/session/minecraft/profile/"
                    + id + "?unsigned=false");
            conn = open(url);
            if (conn.getResponseCode() != 200) return null;
            JsonObject json = new JsonParser().parse(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray properties = json.getAsJsonArray("properties");
            if (properties == null) return null;
            String texture = null;
            String signature = null;
            for (int i = 0; i < properties.size(); i++) {
                JsonObject property = properties.get(i).getAsJsonObject();
                if (!"textures".equals(property.get("name").getAsString())) continue;
                texture = property.get("value").getAsString();
                if (property.has("signature")) {
                    signature = property.get("signature").getAsString();
                }
                break;
            }
            if (texture == null || texture.isEmpty()) return null;
            String name = json.has("name") ? json.get("name").getAsString() : null;
            return new Skin(texture, signature, name);
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static void apply(SkullMeta meta, UUID uuid, String name, String texture) {
        if (meta == null) return;
        String profileName = sanitizeName(name);
        UUID profileId = uuid != null ? uuid : UUID.nameUUIDFromBytes(("ApexSkull:" + profileName).getBytes(StandardCharsets.UTF_8));
        GameProfile profile = new GameProfile(profileId, profileName);
        if (texture != null && !texture.isEmpty()) {
            profile.getProperties().put("textures", new Property("textures", texture));
        }
        if (injectProfile(meta, profile)) return;
        if (profileName != null && !"Unknown".equalsIgnoreCase(profileName)) {
            meta.setOwner(profileName);
        }
    }

    /** True when the skull already has a textures property (not waiting on {@code setOwner}). */
    public static boolean hasBakedTexture(SkullMeta meta) {
        GameProfile profile = readProfile(meta);
        if (profile == null) return false;
        Collection<Property> textures = profile.getProperties().get("textures");
        if (textures == null || textures.isEmpty()) return false;
        Property prop = textures.iterator().next();
        return prop != null && prop.getValue() != null && !prop.getValue().isEmpty();
    }

    /**
     * Copy a baked GameProfile from {@code source} onto {@code target}.
     * Needed after 1.8 {@code setItemMeta} strips skull textures when rewriting lore.
     */
    public static void copyProfile(SkullMeta source, SkullMeta target) {
        if (source == null || target == null) return;
        GameProfile profile = readProfile(source);
        if (profile == null) return;
        if (injectProfile(target, profile)) return;
        String owner = source.getOwner();
        if (owner != null && !owner.isEmpty()) {
            target.setOwner(owner);
        }
    }

    /**
     * After mutating display name/lore on a skull stack, re-apply the profile from
     * {@code profileSource} so the client still sees the baked skin.
     */
    public static void reapplyAfterMetaWrite(ItemStack item, ItemStack profileSource) {
        if (item == null || profileSource == null) return;
        if (item.getType() != Material.SKULL_ITEM) return;
        if (!(item.getItemMeta() instanceof SkullMeta)) return;
        if (!(profileSource.getItemMeta() instanceof SkullMeta)) return;
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        copyProfile((SkullMeta) profileSource.getItemMeta(), meta);
        item.setItemMeta(meta);
    }

    private static GameProfile readProfile(SkullMeta meta) {
        if (meta == null) return null;
        Class<?> clazz = meta.getClass();
        while (clazz != null) {
            Field[] fields = clazz.getDeclaredFields();
            for (int i = 0; i < fields.length; i++) {
                Field field = fields[i];
                if (!GameProfile.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                try {
                    Object value = field.get(meta);
                    if (value instanceof GameProfile) {
                        return (GameProfile) value;
                    }
                } catch (Exception ignored) {
                }
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    private static boolean injectProfile(SkullMeta meta, GameProfile profile) {
        Class<?> clazz = meta.getClass();
        while (clazz != null) {
            Field[] fields = clazz.getDeclaredFields();
            for (int i = 0; i < fields.length; i++) {
                Field field = fields[i];
                if (!GameProfile.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                try {
                    field.set(meta, profile);
                    return true;
                } catch (Exception ignored) {
                }
            }
            clazz = clazz.getSuperclass();
        }
        return false;
    }

    private static HttpURLConnection open(URL url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(3000);
        conn.setReadTimeout(3000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "ApexCore");
        return conn;
    }

    private static String sanitizeName(String name) {
        if (name == null || name.isEmpty() || "Unknown".equalsIgnoreCase(name)) {
            return "Steve";
        }
        return name.length() > 16 ? name.substring(0, 16) : name;
    }

    private static UUID parseMojangId(String id) {
        if (id == null || id.isEmpty()) return null;
        if (id.length() == 32) {
            return UUID.fromString(id.replaceFirst(
                    "(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{12})",
                    "$1-$2-$3-$4-$5"));
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
