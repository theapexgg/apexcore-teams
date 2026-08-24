package gg.theapex.core.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import org.bukkit.Bukkit;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Reflective NetworkCore punishment client (Java 8 safe).
 * NetworkCore owns staff /punish; Apex keeps jail gameplay and anticheat /acban.
 */
public final class NetworkCorePunishmentBridge {

    public interface RemoteHandler {
        void onRemote(String action, String sourceNode, Punishment punishment);
    }

    private final ApexCore plugin;
    private final boolean enabled;
    private final boolean legacyFallback;
    private Object punishments;
    private Object network;
    private Object subscription;
    private boolean resolved;
    private RemoteHandler remoteHandler;

    public NetworkCorePunishmentBridge(ApexCore plugin) {
        this.plugin = plugin;
        this.enabled = plugin.getConfig().getBoolean("punishments.networkcore.enabled", true);
        this.legacyFallback = plugin.getConfig().getBoolean("punishments.networkcore.legacy-fallback", true);
    }

    public boolean isUsingNetworkCore() {
        return this.enabled && resolve();
    }

    public boolean useLegacyStore() {
        return !isUsingNetworkCore() || this.legacyFallback && plugin.getConfig()
            .getBoolean("punishments.networkcore.apex-legacy-punish-store", false);
    }

    public boolean dualWriteLegacy() {
        return isUsingNetworkCore() && plugin.getConfig()
            .getBoolean("punishments.networkcore.apex-legacy-punish-store", false);
    }

    public void start(RemoteHandler handler) {
        this.remoteHandler = handler;
        if (!resolve() || this.network == null) {
            return;
        }
        try {
            ClassLoader loader = this.network.getClass().getClassLoader();
            Class<?> channelClass = Class.forName("ir.naiolix.networkcore.api.network.NetworkChannel", true, loader);
            Class<?> listenerClass = Class.forName("ir.naiolix.networkcore.api.network.NetworkMessageListener", true, loader);
            Object channel = Enum.valueOf(channelClass.asSubclass(Enum.class), "PUNISHMENT");
            Object listener = Proxy.newProxyInstance(
                loader,
                new Class<?>[] { listenerClass },
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        return invokeListener(proxy, method, args);
                    }
                }
            );
            Method subscribe = this.network.getClass().getMethod("subscribe", channelClass, listenerClass);
            this.subscription = subscribe.invoke(this.network, channel, listener);
            this.plugin.getLogger().info("Apex punish subscribed to NetworkCore for cross-server apply.");
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Could not subscribe to NetworkCore punishments.", throwable);
        }
    }

    public void stop() {
        Object current = this.subscription;
        this.subscription = null;
        this.remoteHandler = null;
        if (current == null) {
            return;
        }
        try {
            Method close = current.getClass().getMethod("close");
            close.invoke(current);
        } catch (Throwable ignored) {
        }
    }

    private boolean resolve() {
        if (this.resolved) {
            return this.punishments != null;
        }
        this.resolved = true;
        if (!this.enabled) {
            return false;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("NetworkCore")) {
            return false;
        }
        try {
            Class<?> api = Class.forName("ir.naiolix.networkcore.api.NetworkCoreAPI");
            Method find = api.getMethod("find");
            Object optional = find.invoke(null);
            if (!(optional instanceof Optional)) {
                return false;
            }
            Optional<?> servicesOpt = (Optional<?>) optional;
            if (!servicesOpt.isPresent()) {
                return false;
            }
            Object services = servicesOpt.get();
            Method punishmentsMethod = services.getClass().getMethod("punishments");
            this.punishments = punishmentsMethod.invoke(services);
            try {
                Method networkMethod = services.getClass().getMethod("network");
                this.network = networkMethod.invoke(services);
            } catch (Throwable ignored) {
                this.network = null;
            }
            this.plugin.getLogger().info("NetworkCore punishment bridge connected.");
            return true;
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "NetworkCore punishment bridge unavailable.", throwable);
            this.punishments = null;
            return false;
        }
    }

    public boolean create(
        Punishment.Type type,
        UUID targetId,
        String targetName,
        UUID issuerId,
        String issuerName,
        String reason,
        long durationMs,
        boolean countsTowardLadder
    ) {
        if (!resolve()) {
            return false;
        }
        try {
            Object request = buildCreateRequest(
                type, targetId, targetName, issuerId, issuerName, reason, durationMs, countsTowardLadder
            );
            if (request == null) {
                return false;
            }
            Method create = this.punishments.getClass().getMethod("create", request.getClass());
            Object result = await(create.invoke(this.punishments, request));
            return isSuccess(result, "CREATED", "TRANSPORT_UNAVAILABLE");
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.SEVERE, "Failed to create NetworkCore punishment.", throwable);
            return false;
        }
    }

    public boolean revoke(
        Punishment.Type type,
        UUID targetId,
        UUID issuerId,
        String issuerName,
        String reason
    ) {
        if (!resolve()) {
            return false;
        }
        try {
            ClassLoader loader = this.punishments.getClass().getClassLoader();
            Class<?> typeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentType", true, loader);
            Class<?> targetTypeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentTargetType", true, loader);
            Object ncType = Enum.valueOf(typeClass.asSubclass(Enum.class), type.name());
            Object targetType = Enum.valueOf(targetTypeClass.asSubclass(Enum.class), "PLAYER");
            Method revoke = this.punishments.getClass().getMethod(
                "revoke",
                typeClass,
                targetTypeClass,
                String.class,
                UUID.class,
                String.class,
                String.class
            );
            Object result = await(revoke.invoke(
                this.punishments,
                ncType,
                targetType,
                "player:" + targetId,
                issuerId,
                issuerName,
                reason
            ));
            return isSuccess(result, "REVOKED", "NOT_ACTIVE");
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.SEVERE, "Failed to revoke NetworkCore punishment.", throwable);
            return false;
        }
    }

    public Punishment getActive(UUID targetId, Punishment.Type type) {
        if (!resolve()) {
            return null;
        }
        try {
            ClassLoader loader = this.punishments.getClass().getClassLoader();
            Class<?> typeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentType", true, loader);
            Object ncType = Enum.valueOf(typeClass.asSubclass(Enum.class), type.name());
            Method active = this.punishments.getClass().getMethod("active", UUID.class, typeClass);
            Object optional = await(active.invoke(this.punishments, targetId, ncType));
            if (!(optional instanceof Optional) || !((Optional<?>) optional).isPresent()) {
                return null;
            }
            return toApex(((Optional<?>) optional).get(), type);
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to query NetworkCore active punishment.", throwable);
            return null;
        }
    }

    public boolean reduceDuration(UUID targetId, long reduceMs, String reason) {
        if (!resolve()) {
            return false;
        }
        try {
            ClassLoader loader = this.punishments.getClass().getClassLoader();
            Class<?> typeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentType", true, loader);
            Object ncType = Enum.valueOf(typeClass.asSubclass(Enum.class), "BAN");
            Method reduce = this.punishments.getClass().getMethod(
                "reduceDuration",
                UUID.class,
                typeClass,
                long.class,
                UUID.class,
                String.class,
                String.class
            );
            Object result = await(reduce.invoke(
                this.punishments,
                targetId,
                ncType,
                reduceMs,
                null,
                "JailSystem",
                reason == null ? "Jail credits/labor" : reason
            ));
            return isSuccess(result, "CREATED", "REVOKED", "NOT_ACTIVE");
        } catch (NoSuchMethodException missing) {
            return false;
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to reduce NetworkCore ban duration.", throwable);
            return false;
        }
    }

    public boolean updateExpiry(UUID targetId, long newExpiryMs, String reason) {
        if (!resolve()) {
            return false;
        }
        try {
            ClassLoader loader = this.punishments.getClass().getClassLoader();
            Class<?> typeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentType", true, loader);
            Object ncType = Enum.valueOf(typeClass.asSubclass(Enum.class), "BAN");
            Instant expiresAt = newExpiryMs < 0L ? null : Instant.ofEpochMilli(newExpiryMs);
            Method update = this.punishments.getClass().getMethod(
                "updateExpiry",
                UUID.class,
                typeClass,
                Instant.class,
                UUID.class,
                String.class,
                String.class
            );
            Object result = await(update.invoke(
                this.punishments,
                targetId,
                ncType,
                expiresAt,
                null,
                "JailSystem",
                reason == null ? "Jail update" : reason
            ));
            return isSuccess(result, "CREATED", "REVOKED", "NOT_ACTIVE");
        } catch (NoSuchMethodException missing) {
            return false;
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to update NetworkCore ban expiry.", throwable);
            return false;
        }
    }

    public List<Punishment> history(UUID targetId, int limit) {
        List<Punishment> out = new ArrayList<Punishment>();
        if (!resolve()) {
            return out;
        }
        try {
            Method history = this.punishments.getClass().getMethod("history", UUID.class, int.class);
            Object list = await(history.invoke(this.punishments, targetId, Integer.valueOf(limit)));
            addMapped(out, list, null);
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to load NetworkCore punishment history.", throwable);
        }
        return out;
    }

    public List<Punishment> staffHistory(UUID issuerId, int limit) {
        List<Punishment> out = new ArrayList<Punishment>();
        if (!resolve() || issuerId == null) {
            return out;
        }
        try {
            Method staffHistory = this.punishments.getClass().getMethod("staffHistory", UUID.class, int.class);
            Object list = await(staffHistory.invoke(this.punishments, issuerId, Integer.valueOf(limit)));
            addMapped(out, list, null);
        } catch (NoSuchMethodException ignored) {
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to load NetworkCore staff history.", throwable);
        }
        return out;
    }

    public List<Punishment> listActive(Punishment.Type type, int limit) {
        List<Punishment> out = new ArrayList<Punishment>();
        if (!resolve()) {
            return out;
        }
        try {
            ClassLoader loader = this.punishments.getClass().getClassLoader();
            Class<?> typeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentType", true, loader);
            Object ncType = type == null ? null : Enum.valueOf(typeClass.asSubclass(Enum.class), type.name());
            Method listActive = this.punishments.getClass().getMethod("listActive", typeClass, int.class);
            Object list = await(listActive.invoke(this.punishments, ncType, Integer.valueOf(limit)));
            addMapped(out, list, type);
        } catch (NoSuchMethodException ignored) {
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to list NetworkCore active punishments.", throwable);
        }
        return out;
    }

    private Object buildCreateRequest(
        Punishment.Type type,
        UUID targetId,
        String targetName,
        UUID issuerId,
        String issuerName,
        String reason,
        long durationMs,
        boolean countsTowardLadder
    ) throws Exception {
        ClassLoader loader = this.punishments.getClass().getClassLoader();
        Class<?> typeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentType", true, loader);
        Class<?> targetTypeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentTargetType", true, loader);
        Class<?> requestClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentCreateRequest", true, loader);

        Object ncType = Enum.valueOf(typeClass.asSubclass(Enum.class), type.name());
        Object targetType = Enum.valueOf(targetTypeClass.asSubclass(Enum.class), "PLAYER");
        String targetKey = "player:" + targetId;
        Instant expiresAt = durationMs < 0L ? null : Instant.ofEpochMilli(System.currentTimeMillis() + durationMs);
        Long original = durationMs < 0L ? Long.valueOf(-1L) : Long.valueOf(durationMs);

        try {
            Constructor<?> current = requestClass.getConstructor(
                typeClass,
                targetTypeClass,
                UUID.class,
                String.class,
                String.class,
                UUID.class,
                String.class,
                String.class,
                String.class,
                String.class,
                Instant.class
            );
            return current.newInstance(
                ncType,
                targetType,
                targetId,
                targetName,
                targetKey,
                issuerId,
                issuerName,
                reason,
                null,
                localNodeId(),
                expiresAt
            );
        } catch (NoSuchMethodException ignored) {
            Constructor<?> legacy = requestClass.getConstructor(
                typeClass,
                targetTypeClass,
                UUID.class,
                String.class,
                String.class,
                UUID.class,
                String.class,
                String.class,
                String.class,
                String.class,
                Instant.class,
                Long.class,
                boolean.class
            );
            return legacy.newInstance(
                ncType,
                targetType,
                targetId,
                targetName,
                targetKey,
                issuerId,
                issuerName,
                reason,
                null,
                localNodeId(),
                expiresAt,
                original,
                countsTowardLadder
            );
        }
    }

    private void addMapped(List<Punishment> out, Object list, Punishment.Type fallbackType) throws Exception {
        if (!(list instanceof List)) {
            return;
        }
        for (Object record : (List<?>) list) {
            Punishment mapped = toApex(record, fallbackType);
            if (mapped != null) {
                out.add(mapped);
            }
        }
    }

    private Punishment toApex(Object record, Punishment.Type fallbackType) throws Exception {
        Method type = record.getClass().getMethod("type");
        Method targetId = record.getClass().getMethod("targetId");
        Method targetName = record.getClass().getMethod("targetName");
        Method issuerName = record.getClass().getMethod("issuerName");
        Method reason = record.getClass().getMethod("reason");
        Method createdAt = record.getClass().getMethod("createdAt");
        Method expiresAt = record.getClass().getMethod("expiresAt");
        Method active = record.getClass().getMethod("active");
        Method id = record.getClass().getMethod("id");

        Object typeObj = type.invoke(record);
        Punishment.Type apexType;
        try {
            apexType = fallbackType != null ? fallbackType : Punishment.Type.valueOf(String.valueOf(typeObj));
        } catch (IllegalArgumentException ex) {
            return null;
        }
        Instant created = (Instant) createdAt.invoke(record);
        Instant expires = (Instant) expiresAt.invoke(record);
        long expiry = expires == null ? -1L : expires.toEpochMilli();
        UUID uuid = (UUID) targetId.invoke(record);
        if (uuid == null) {
            return null;
        }

        Punishment punishment = new Punishment(
            (UUID) id.invoke(record),
            apexType,
            uuid,
            String.valueOf(targetName.invoke(record)),
            String.valueOf(issuerName.invoke(record)),
            String.valueOf(reason.invoke(record)),
            created.toEpochMilli(),
            expiry,
            Boolean.TRUE.equals(active.invoke(record))
        );
        try {
            Object original = record.getClass().getMethod("originalDurationMs").invoke(record);
            if (original instanceof Long) {
                punishment.setOriginalDurationMs(((Long) original).longValue());
            }
        } catch (NoSuchMethodException ignored) {
        }
        try {
            Object counts = record.getClass().getMethod("countsTowardLadder").invoke(record);
            if (counts instanceof Boolean) {
                punishment.setCountsTowardLadder(((Boolean) counts).booleanValue());
            }
        } catch (NoSuchMethodException ignored) {
        }
        return punishment;
    }

    /**
     * JDK proxies dispatch Object.equals/hashCode/toString here. NetworkCore stores
     * listeners in a CopyOnWriteArraySet, so a null equals() result NPEs on subscribe.
     */
    private Object invokeListener(Object proxy, Method method, Object[] args) {
        String name = method.getName();
        int argc = method.getParameterCount();
        if ("equals".equals(name) && argc == 1) {
            Object other = args != null && args.length > 0 ? args[0] : null;
            return Boolean.valueOf(proxy == other);
        }
        if ("hashCode".equals(name) && argc == 0) {
            return Integer.valueOf(System.identityHashCode(proxy));
        }
        if ("toString".equals(name) && argc == 0) {
            return "NetworkCorePunishmentListener@" + Integer.toHexString(System.identityHashCode(proxy));
        }
        if ("onMessage".equals(name) && args != null && args.length == 1) {
            handleNetworkMessage(args[0]);
        }
        return null;
    }

    private void handleNetworkMessage(Object message) {
        if (this.remoteHandler == null || message == null) {
            return;
        }
        try {
            String payload = String.valueOf(message.getClass().getMethod("payload").invoke(message));
            String sourceNode = String.valueOf(message.getClass().getMethod("sourceNode").invoke(message));
            if (payload == null || payload.isEmpty() || "null".equals(payload)) {
                return;
            }
            JsonElement parsed = new JsonParser().parse(payload);
            if (parsed == null || !parsed.isJsonObject()) {
                return;
            }
            JsonObject json = parsed.getAsJsonObject();
            String kind = json.has("kind") ? json.get("kind").getAsString() : "";
            if (!"PUNISHMENT_UPDATE".equalsIgnoreCase(kind)) {
                return;
            }
            String action = json.has("action") ? json.get("action").getAsString() : "";
            String typeName = json.has("type") ? json.get("type").getAsString() : "";
            Punishment.Type type;
            try {
                type = Punishment.Type.valueOf(typeName);
            } catch (Exception ex) {
                return;
            }
            String targetIdRaw = json.has("targetId") && !json.get("targetId").isJsonNull()
                ? json.get("targetId").getAsString() : null;
            if (targetIdRaw == null || targetIdRaw.isEmpty()) {
                return;
            }
            UUID targetId = UUID.fromString(targetIdRaw);
            String punishmentIdRaw = json.has("punishmentId") ? json.get("punishmentId").getAsString() : UUID.randomUUID().toString();
            String targetName = json.has("targetName") && !json.get("targetName").isJsonNull()
                ? json.get("targetName").getAsString() : "Unknown";
            String issuerName = json.has("issuerName") && !json.get("issuerName").isJsonNull()
                ? json.get("issuerName").getAsString() : "Network";
            String reason = json.has("reason") && !json.get("reason").isJsonNull()
                ? json.get("reason").getAsString() : type.name();
            long created = parseInstantMillis(json, "createdAt", System.currentTimeMillis());
            long expiry = parseInstantMillis(json, "expiresAt", -1L);
            boolean active = json.has("active") && json.get("active").getAsBoolean();

            Punishment punishment = new Punishment(
                UUID.fromString(punishmentIdRaw),
                type,
                targetId,
                targetName,
                issuerName,
                reason,
                created,
                expiry,
                active
            );
            final String actionFinal = action;
            final String sourceFinal = sourceNode;
            Bukkit.getScheduler().runTask(this.plugin, new Runnable() {
                @Override
                public void run() {
                    RemoteHandler handler = remoteHandler;
                    if (handler != null) {
                        handler.onRemote(actionFinal, sourceFinal, punishment);
                    }
                }
            });
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to apply NetworkCore punishment event.", throwable);
        }
    }

    private long parseInstantMillis(JsonObject json, String field, long fallback) {
        if (!json.has(field) || json.get(field).isJsonNull()) {
            return fallback;
        }
        String raw = json.get(field).getAsString();
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        try {
            return Instant.parse(raw).toEpochMilli();
        } catch (Exception ex) {
            return fallback;
        }
    }

    private boolean isSuccess(Object result, String... accepted) {
        if (result == null) {
            return false;
        }
        String value = String.valueOf(result);
        for (String item : accepted) {
            if (item.equals(value)) {
                return true;
            }
        }
        return false;
    }

    private Object await(Object completionStage) throws Exception {
        Method toCompletableFuture = completionStage.getClass().getMethod("toCompletableFuture");
        Object future = toCompletableFuture.invoke(completionStage);
        Method get = future.getClass().getMethod("get", long.class, TimeUnit.class);
        return get.invoke(future, Long.valueOf(3L), TimeUnit.SECONDS);
    }

    public String localNodeId() {
        if (this.network != null) {
            try {
                Object local = this.network.getClass().getMethod("localServer").invoke(this.network);
                if (local != null) {
                    Object id = local.getClass().getMethod("nodeId").invoke(local);
                    if (id != null && !String.valueOf(id).trim().isEmpty()) {
                        return String.valueOf(id);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return serverId();
    }

    public String serverId() {
        String configured = plugin.getConfig().getString("punishments.networkcore.source-server", "");
        if (configured != null && !configured.trim().isEmpty()) {
            return configured.trim();
        }
        try {
            Method getServerName = Bukkit.class.getMethod("getServerName");
            Object name = getServerName.invoke(null);
            if (name != null && !String.valueOf(name).isEmpty()) {
                return String.valueOf(name);
            }
        } catch (Throwable ignored) {
        }
        return "colosseum";
    }
}
