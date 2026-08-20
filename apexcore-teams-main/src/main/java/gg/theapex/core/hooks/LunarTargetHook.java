package gg.theapex.core.hooks;

import gg.theapex.core.ApexCore;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Lunar Client (Apollo) Target-event highlight: red glow on the marked player
 * so Lunar users can spot them through walls / in a crowd.
 *
 * Nametag {@code [TARGET]} line is handled in {@link LunarNametagHook}.
 * Apollo API references stay in {@link Bridge} so this is a no-op without Apollo-Bukkit.
 */
public final class LunarTargetHook {

    private static Boolean apolloPresent;

    private LunarTargetHook() {}

    private static boolean isAvailable() {
        if (apolloPresent == null) {
            apolloPresent = Bukkit.getPluginManager().isPluginEnabled("Apollo-Bukkit");
        }
        return apolloPresent;
    }

    public static void invalidate() {
        apolloPresent = null;
    }

    /** Apply red Apollo glow for every Lunar viewer. */
    public static void apply(Player target) {
        if (target == null || !isAvailable()) return;
        try {
            Bridge.setGlow(target.getUniqueId(), true);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /** Clear glow when the Target event ends (or the player leaves it). */
    public static void clear(Player target) {
        if (target == null) return;
        clear(target.getUniqueId());
    }

    public static void clear(UUID playerId) {
        if (playerId == null || !isAvailable()) return;
        try {
            Bridge.setGlow(playerId, false);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    /**
     * Re-broadcast glow for the active Target (late-joining Lunar clients).
     * Safe to call when no event is running.
     */
    public static void refreshCurrent() {
        if (!isAvailable()) return;
        ApexCore plugin = ApexCore.getInstance();
        if (plugin == null || plugin.getTargetEventManager() == null) return;
        if (!plugin.getTargetEventManager().isActive()) return;
        UUID id = plugin.getTargetEventManager().getCurrentTarget();
        if (id == null) return;
        Player target = Bukkit.getPlayer(id);
        if (target == null || !target.isOnline()) return;
        try {
            Bridge.setGlow(id, true);
        } catch (NoClassDefFoundError | Exception ignored) {
        }
    }

    private static final class Bridge {

        static void setGlow(UUID playerId, boolean enabled) {
            com.lunarclient.apollo.module.glow.GlowModule module =
                    com.lunarclient.apollo.Apollo.getModuleManager()
                            .getModule(com.lunarclient.apollo.module.glow.GlowModule.class);
            if (module == null) return;

            com.lunarclient.apollo.recipients.Recipients everyone =
                    com.lunarclient.apollo.recipients.Recipients.ofEveryone();

            if (enabled) {
                // Bright red — readable in warzone / End.
                module.overrideGlow(everyone, playerId, new java.awt.Color(255, 45, 45));
            } else {
                module.resetGlow(everyone, playerId);
            }
        }
    }
}
