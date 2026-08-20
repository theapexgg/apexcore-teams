package gg.theapex.core.network;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Reflective NetworkCore punishment client (Java 8 safe).
 * When NetworkCore is present on the same JVM, Apex stores/reads punishments there.
 */
public final class NetworkCorePunishmentBridge {

    private final ApexCore plugin;
    private final boolean enabled;
    private final boolean legacyFallback;
    private Object punishments;
    private boolean resolved;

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
            ClassLoader loader = this.punishments.getClass().getClassLoader();
            Class<?> typeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentType", true, loader);
            Class<?> targetTypeClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentTargetType", true, loader);
            Class<?> requestClass = Class.forName("ir.naiolix.networkcore.api.punishment.PunishmentCreateRequest", true, loader);

            Object ncType = Enum.valueOf((Class<? extends Enum>) typeClass.asSubclass(Enum.class), type.name());
            Object targetType = Enum.valueOf((Class<? extends Enum>) targetTypeClass.asSubclass(Enum.class), "PLAYER");
            String targetKey = "player:" + targetId;
            Instant expiresAt = durationMs < 0L ? null : Instant.ofEpochMilli(System.currentTimeMillis() + durationMs);
            Long original = durationMs < 0L ? Long.valueOf(-1L) : Long.valueOf(durationMs);

            Object request = requestClass
                .getConstructor(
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
                )
                .newInstance(
                    ncType,
                    targetType,
                    targetId,
                    targetName,
                    targetKey,
                    issuerId,
                    issuerName,
                    reason,
                    null,
                    serverId(),
                    expiresAt,
                    original,
                    countsTowardLadder
                );

            Method create = this.punishments.getClass().getMethod("create", requestClass);
            Object stage = create.invoke(this.punishments, request);
            Object result = await(stage);
            return result != null && "CREATED".equals(String.valueOf(result));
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
            Object ncType = Enum.valueOf((Class<? extends Enum>) typeClass.asSubclass(Enum.class), type.name());
            Object targetType = Enum.valueOf((Class<? extends Enum>) targetTypeClass.asSubclass(Enum.class), "PLAYER");
            Method revoke = this.punishments.getClass().getMethod(
                "revoke",
                typeClass,
                targetTypeClass,
                String.class,
                UUID.class,
                String.class,
                String.class
            );
            Object stage = revoke.invoke(
                this.punishments,
                ncType,
                targetType,
                "player:" + targetId,
                issuerId,
                issuerName,
                reason
            );
            Object result = await(stage);
            return result != null && ("REVOKED".equals(String.valueOf(result)) || "NOT_ACTIVE".equals(String.valueOf(result)));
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
            Object ncType = Enum.valueOf((Class<? extends Enum>) typeClass.asSubclass(Enum.class), type.name());
            Method active = this.punishments.getClass().getMethod("active", UUID.class, typeClass);
            Object stage = active.invoke(this.punishments, targetId, ncType);
            Object optional = await(stage);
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
            Object ncType = Enum.valueOf((Class<? extends Enum>) typeClass.asSubclass(Enum.class), "BAN");
            Method reduce = this.punishments.getClass().getMethod(
                "reduceDuration",
                UUID.class,
                typeClass,
                long.class,
                UUID.class,
                String.class,
                String.class
            );
            Object stage = reduce.invoke(
                this.punishments,
                targetId,
                ncType,
                reduceMs,
                null,
                "JailSystem",
                reason == null ? "Jail labor/credits" : reason
            );
            Object result = await(stage);
            return result != null && (
                "CREATED".equals(String.valueOf(result))
                    || "REVOKED".equals(String.valueOf(result))
            );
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
            Object ncType = Enum.valueOf((Class<? extends Enum>) typeClass.asSubclass(Enum.class), "BAN");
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
            Object stage = update.invoke(
                this.punishments,
                targetId,
                ncType,
                expiresAt,
                null,
                "JailSystem",
                reason == null ? "Jail update" : reason
            );
            Object result = await(stage);
            return result != null && "CREATED".equals(String.valueOf(result));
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
            Object stage = history.invoke(this.punishments, targetId, Integer.valueOf(limit));
            Object list = await(stage);
            if (!(list instanceof List)) {
                return out;
            }
            for (Object record : (List<?>) list) {
                Punishment mapped = toApex(record, null);
                if (mapped != null) {
                    out.add(mapped);
                }
            }
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(Level.WARNING, "Failed to load NetworkCore punishment history.", throwable);
        }
        return out;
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
        Method originalDurationMs = record.getClass().getMethod("originalDurationMs");
        Method countsTowardLadder = record.getClass().getMethod("countsTowardLadder");

        Object typeObj = type.invoke(record);
        Punishment.Type apexType = fallbackType != null
            ? fallbackType
            : Punishment.Type.valueOf(String.valueOf(typeObj));
        Instant created = (Instant) createdAt.invoke(record);
        Instant expires = (Instant) expiresAt.invoke(record);
        long expiry = expires == null ? -1L : expires.toEpochMilli();

        Punishment punishment = new Punishment(
            (UUID) id.invoke(record),
            apexType,
            (UUID) targetId.invoke(record),
            String.valueOf(targetName.invoke(record)),
            String.valueOf(issuerName.invoke(record)),
            String.valueOf(reason.invoke(record)),
            created.toEpochMilli(),
            expiry,
            Boolean.TRUE.equals(active.invoke(record))
        );
        Object original = originalDurationMs.invoke(record);
        if (original instanceof Long) {
            punishment.setOriginalDurationMs(((Long) original).longValue());
        }
        Object counts = countsTowardLadder.invoke(record);
        if (counts instanceof Boolean) {
            punishment.setCountsTowardLadder(((Boolean) counts).booleanValue());
        }
        return punishment;
    }

    private Object await(Object completionStage) throws Exception {
        Method toCompletableFuture = completionStage.getClass().getMethod("toCompletableFuture");
        Object future = toCompletableFuture.invoke(completionStage);
        Method get = future.getClass().getMethod("get", long.class, TimeUnit.class);
        return get.invoke(future, Long.valueOf(3L), TimeUnit.SECONDS);
    }

    private String serverId() {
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
