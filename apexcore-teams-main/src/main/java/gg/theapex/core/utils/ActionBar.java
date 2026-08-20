package gg.theapex.core.utils;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public class ActionBar {

    public static void send(Player player, String message) {
        if (!player.isOnline()) return;

        message = ChatUtil.color(message);

        try {
            String version = Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3];

            Class<?> packetPlayOutChatClass = Class.forName("net.minecraft.server." + version + ".PacketPlayOutChat");
            Class<?> iChatBaseComponentClass = Class.forName("net.minecraft.server." + version + ".IChatBaseComponent");
            Class<?> chatSerializerClass = Class.forName("net.minecraft.server." + version + ".IChatBaseComponent$ChatSerializer");

            // Fixed memory bug / client disconnects resulting from unescaped quotes in 1.8 packets
            String escapedMsg = message.replace("\"", "\\\"");
            Object chatComponent = chatSerializerClass.getMethod("a", String.class).invoke(null, "{\"text\": \"" + escapedMsg + "\"}");

            Constructor<?> constructor = packetPlayOutChatClass.getConstructor(iChatBaseComponentClass, byte.class);
            Object packet = constructor.newInstance(chatComponent, (byte) 2);

            Object craftPlayer = Class.forName("org.bukkit.craftbukkit." + version + ".entity.CraftPlayer").cast(player);
            Object handle = craftPlayer.getClass().getMethod("getHandle").invoke(craftPlayer);
            Object playerConnection = handle.getClass().getField("playerConnection").get(handle);

            playerConnection.getClass().getMethod("sendPacket", Class.forName("net.minecraft.server." + version + ".Packet")).invoke(playerConnection, packet);

        } catch (Exception e) {
            player.sendMessage(message);
        }
    }
}
