package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class CooldownManager {

    private final ApexCore plugin;

    private final Map<UUID, Long> pearlCooldowns = new HashMap<>();
    private final Map<UUID, Long> godAppleCooldowns = new HashMap<>();

    private final Set<UUID> godAppleCooldownBypass = new HashSet<>();
    private final Set<UUID> petCooldownBypass = new HashSet<>();

    private final Map<UUID, Map<String, Long>> genericCooldowns = new HashMap<>();

    public CooldownManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    public boolean isPearlOnCooldown(Player p) {
        if (!pearlCooldowns.containsKey(p.getUniqueId())) return false;
        return pearlCooldowns.get(p.getUniqueId()) > System.currentTimeMillis();
    }

    public double getPearlCooldown(Player p) {
        if (!isPearlOnCooldown(p)) return 0;
        return (pearlCooldowns.get(p.getUniqueId()) - System.currentTimeMillis()) / 1000.0;
    }

    public void applyPearlCooldown(Player p) {
        pearlCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + 15000);  // ↑ 15s exact

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline()) {
                    p.sendMessage("§e§lCOOLDOWN §8» §eYou can pearl again");
                }
                pearlCooldowns.remove(p.getUniqueId());
            }
        }.runTaskLater(plugin, 15 * 20L);  // ↑ 15s exact
    }

    public boolean isGodAppleOnCooldown(Player p) {
        if (hasGodAppleCooldownBypass(p)) return false;
        if (!godAppleCooldowns.containsKey(p.getUniqueId())) return false;
        return godAppleCooldowns.get(p.getUniqueId()) > System.currentTimeMillis();
    }

    public double getGodAppleCooldown(Player p) {
        if (!isGodAppleOnCooldown(p)) return 0;
        return (godAppleCooldowns.get(p.getUniqueId()) - System.currentTimeMillis()) / 1000.0;
    }

    private static final int DEFAULT_GOD_APPLE_COOLDOWN_SECONDS = 105;

    public void applyGodAppleCooldown(Player p) {
        if (hasGodAppleCooldownBypass(p)) return;

        long cooldownMs = getGodAppleCooldownMs();
        godAppleCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + cooldownMs);

        new BukkitRunnable() {
            @Override
            public void run() {
                godAppleCooldowns.remove(p.getUniqueId());
            }
        }.runTaskLater(plugin, Math.max(1L, cooldownMs / 50L));
    }

    private long getGodAppleCooldownMs() {
        int seconds = plugin.getConfig().getInt("combat.god-apple-cooldown-seconds", DEFAULT_GOD_APPLE_COOLDOWN_SECONDS);
        if (seconds < 0) seconds = DEFAULT_GOD_APPLE_COOLDOWN_SECONDS;
        return seconds * 1000L;
    }

    public void clearGodAppleCooldown(Player p) {
        if (p != null) godAppleCooldowns.remove(p.getUniqueId());
    }

    public void clearPearlCooldown(Player p) {
        if (p != null) pearlCooldowns.remove(p.getUniqueId());
    }

    public void setPearlCooldown(Player p, int seconds) {
        if (p == null || seconds <= 0) return;
        long durationMs = seconds * 1000L;
        pearlCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + durationMs);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (p.isOnline()) {
                    p.sendMessage("§e§lCOOLDOWN §8» §eYou can pearl again");
                }
                pearlCooldowns.remove(p.getUniqueId());
            }
        }.runTaskLater(plugin, seconds * 20L);
    }

    public void setGodAppleCooldown(Player p, int seconds) {
        if (p == null || seconds <= 0) return;
        long durationMs = seconds * 1000L;
        godAppleCooldowns.put(p.getUniqueId(), System.currentTimeMillis() + durationMs);

        new BukkitRunnable() {
            @Override
            public void run() {
                godAppleCooldowns.remove(p.getUniqueId());
            }
        }.runTaskLater(plugin, seconds * 20L);
    }

    public void applyCooldown(Player player, String identifier, int cooldownSeconds) {
        UUID uuid = player.getUniqueId();
        long expiryTime = System.currentTimeMillis() + (cooldownSeconds * 1000L);

        genericCooldowns.computeIfAbsent(uuid, k -> new HashMap<>());
        genericCooldowns.get(uuid).put(identifier, expiryTime);

        new BukkitRunnable() {
            @Override
            public void run() {
                Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
                if (playerCooldowns != null) {
                    playerCooldowns.remove(identifier);
                    if (playerCooldowns.isEmpty()) {
                        genericCooldowns.remove(uuid);
                    }
                }
            }
        }.runTaskLater(plugin, (long) (cooldownSeconds * 20L));
    }

    public boolean hasCooldown(Player player, String identifier) {
        UUID uuid = player.getUniqueId();
        Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
        if (playerCooldowns == null) return false;

        Long expiry = playerCooldowns.get(identifier);
        if (expiry == null) return false;

        boolean onCooldown = expiry > System.currentTimeMillis();
        if (!onCooldown) {
            playerCooldowns.remove(identifier);
            if (playerCooldowns.isEmpty()) {
                genericCooldowns.remove(uuid);
            }
        }
        return onCooldown;
    }

    public long getCooldownRemaining(Player player, String identifier) {
        UUID uuid = player.getUniqueId();
        Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
        if (playerCooldowns == null) return 0;

        Long expiry = playerCooldowns.get(identifier);
        if (expiry == null) return 0;

        long remaining = (expiry - System.currentTimeMillis()) / 1000L;
        return Math.max(0, remaining);
    }

    public void clearCooldown(Player player, String identifier) {
        UUID uuid = player.getUniqueId();
        Map<String, Long> playerCooldowns = genericCooldowns.get(uuid);
        if (playerCooldowns != null) {
            playerCooldowns.remove(identifier);
            if (playerCooldowns.isEmpty()) {
                genericCooldowns.remove(uuid);
            }
        }
    }


    public boolean hasGodAppleCooldownBypass(Player player) {
        return player != null && (
                player.hasPermission("apex.cooldownbypass.all")
                        || player.hasPermission("apex.cooldownbypass.egap")
                        || godAppleCooldownBypass.contains(player.getUniqueId())
        );
    }

    public boolean hasPetCooldownBypass(Player player) {
        return player != null && (
                player.hasPermission("apex.cooldownbypass.all")
                        || player.hasPermission("apex.cooldownbypass.pets")
                        || petCooldownBypass.contains(player.getUniqueId())
        );
    }

    public void setGodAppleCooldownBypass(UUID uuid, boolean enabled) {
        if (enabled) godAppleCooldownBypass.add(uuid);
        else godAppleCooldownBypass.remove(uuid);
    }

    public void setPetCooldownBypass(UUID uuid, boolean enabled) {
        if (enabled) petCooldownBypass.add(uuid);
        else petCooldownBypass.remove(uuid);
    }

    public boolean hasGodAppleCooldownBypass(UUID uuid) {
        return godAppleCooldownBypass.contains(uuid);
    }

    public boolean hasPetCooldownBypass(UUID uuid) {
        return petCooldownBypass.contains(uuid);
    }

    public void clearCooldownBypass(UUID uuid) {
        godAppleCooldownBypass.remove(uuid);
        petCooldownBypass.remove(uuid);
    }

    public void cleanupPlayer(UUID uuid) {
        pearlCooldowns.remove(uuid);
        godAppleCooldowns.remove(uuid);
        genericCooldowns.remove(uuid);
    }
}
