package gg.theapex.core.utils;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.sets.SetBonus;
import org.bukkit.inventory.ItemStack;

/**
 * Gear+gear combine identity: a special set or synergy weapon must survive
 * regardless of which slot it was placed in.
 */
public final class GearCombineIdentity {

    public static final String TAG_SYNERGY = "apex_set_synergy";

    private GearCombineIdentity() {}

    public static final class Resolve {
        private final ItemStack base;
        private final ItemStack donor;
        private final String error;

        private Resolve(ItemStack base, ItemStack donor, String error) {
            this.base = base;
            this.donor = donor;
            this.error = error;
        }

        public ItemStack getBase() {
            return base;
        }

        public ItemStack getDonor() {
            return donor;
        }

        public String getError() {
            return error;
        }

        public boolean hasError() {
            return error != null;
        }
    }

    public static Resolve resolve(ItemStack left, ItemStack right) {
        if (left == null) {
            return new Resolve(right, left, null);
        }
        if (right == null) {
            return new Resolve(left, right, null);
        }

        String leftKey = identityKey(left);
        String rightKey = identityKey(right);
        boolean leftStarter = ItemSinkUtil.isStarterItem(left);
        boolean rightStarter = ItemSinkUtil.isStarterItem(right);

        if (leftKey != null && rightStarter && rightKey == null) {
            return conflict("Starter kit gear cannot be combined with a special set.");
        }
        if (rightKey != null && leftStarter && leftKey == null) {
            return conflict("Starter kit gear cannot be combined with a special set.");
        }

        if (leftKey != null && rightKey != null && !leftKey.equals(rightKey)) {
            return conflict("You cannot combine two different special sets.");
        }

        if (leftKey != null && rightKey == null) {
            return new Resolve(left, right, null);
        }
        if (rightKey != null && leftKey == null) {
            return new Resolve(right, left, null);
        }

        if (leftKey != null && readSetLevel(right) > readSetLevel(left)) {
            return new Resolve(right, left, null);
        }
        return new Resolve(left, right, null);
    }

    public static boolean hasSpecialIdentity(ItemStack item) {
        return identityKey(item) != null;
    }

    private static Resolve conflict(String error) {
        return new Resolve(null, null, error);
    }

    private static String identityKey(ItemStack item) {
        SetBonus set = SetBonus.detectSetFromSinglePiece(item);
        if (set != null) {
            return "set:" + set.name();
        }
        String synergy = readSynergyId(item);
        if (synergy != null) {
            return "synergy:" + synergy;
        }
        return null;
    }

    private static String readSynergyId(ItemStack item) {
        if (item == null) return null;
        try {
            NBTItem nbt = new NBTItem(item);
            if (!nbt.hasKey(TAG_SYNERGY)) return null;
            SetBonus byNbt = SetBonus.fromAlias(nbt.getString(TAG_SYNERGY));
            return byNbt != null ? byNbt.name() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readSetLevel(ItemStack item) {
        if (item == null) return 1;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(SetBonus.NBT_TAG_SET_LEVEL)) {
                int level = nbt.getInteger(SetBonus.NBT_TAG_SET_LEVEL);
                return level > 0 ? level : 1;
            }
        } catch (Throwable ignored) { }
        return 1;
    }
}
