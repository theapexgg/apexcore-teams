package gg.theapex.core.tournament;

import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

public final class TournamentInventoryUtil {

    private TournamentInventoryUtil() {}

    public static String serialize(ItemStack[] contents) {
        if (contents == null) return null;
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             BukkitObjectOutputStream oos = new BukkitObjectOutputStream(baos)) {
            oos.writeInt(contents.length);
            for (ItemStack item : contents) {
                oos.writeObject(item);
            }
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    public static ItemStack[] deserialize(String data) {
        if (data == null || data.isEmpty()) return null;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(Base64.getDecoder().decode(data));
             BukkitObjectInputStream ois = new BukkitObjectInputStream(bais)) {
            int size = ois.readInt();
            ItemStack[] contents = new ItemStack[size];
            for (int i = 0; i < size; i++) {
                contents[i] = (ItemStack) ois.readObject();
            }
            return contents;
        } catch (Exception e) {
            return null;
        }
    }

    public static ItemStack[] cloneItems(ItemStack[] src) {
        if (src == null) return null;
        ItemStack[] clone = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            clone[i] = src[i] == null ? null : src[i].clone();
        }
        return clone;
    }
}
