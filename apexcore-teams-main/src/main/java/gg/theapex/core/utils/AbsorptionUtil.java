package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.EntityPlayer;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

/**
 * NMS helpers for player absorption hearts (1.8.9 has no Bukkit absorption API).
 */
public final class AbsorptionUtil {

    /** Vanilla regular golden apple: Absorption I = 4 HP (2 full golden hearts). */
    public static final float REGULAR_GAPPLE_ABSORPTION_HP = 4.0F;

    private AbsorptionUtil() {}

    public static float getAbsorptionHearts(Player player) {
        if (player == null || !player.isOnline()) return 0.0F;
        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            return handle.getAbsorptionHearts();
        } catch (Throwable ignored) {
            return 0.0F;
        }
    }

    public static void setAbsorptionHearts(Player player, float amount) {
        if (player == null || !player.isOnline()) return;
        try {
            EntityPlayer handle = ((CraftPlayer) player).getHandle();
            handle.setAbsorptionHearts(Math.max(0.0F, amount));
        } catch (Throwable ignored) {
            // NMS unavailable — callers must not fail player actions.
        }
    }

    /** Resets hidden absorption HP. Safe when the potion effect is already gone. */
    public static void clearAbsorptionHearts(Player player) {
        setAbsorptionHearts(player, 0.0F);
    }
}
