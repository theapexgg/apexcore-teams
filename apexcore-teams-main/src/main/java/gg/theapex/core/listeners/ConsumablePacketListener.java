package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ConsumableUseUtil;
import gg.theapex.core.utils.StackableItemUtil;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import net.minecraft.server.v1_8_R3.Entity;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.MinecraftServer;
import net.minecraft.server.v1_8_R3.PacketPlayInUseEntity;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Swallows use-entity packets only while holding a consumable with crosshair on another player.
 * Must not defer bow/pearl/sword use-entity packets — that cancels item use started by block-place
 * in the same click (bow draw, potion drink, etc.).
 */
public class ConsumablePacketListener implements Listener {

    private static final String PIPELINE_NAME = "apex_consumable_injector";

    private final ApexCore plugin;
    private final CooldownListener cooldownListener;

    public ConsumablePacketListener(ApexCore plugin, CooldownListener cooldownListener) {
        this.plugin = plugin;
        this.cooldownListener = cooldownListener;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                inject(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> inject(event.getPlayer()), 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        uninject(event.getPlayer());
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            uninject(player);
        }
    }

    private void inject(Player player) {
        if (!(player instanceof CraftPlayer)) return;

        try {
            ChannelPipeline pipeline = ((CraftPlayer) player).getHandle()
                    .playerConnection.networkManager.channel.pipeline();
            if (pipeline.get(PIPELINE_NAME) != null) return;

            pipeline.addBefore("packet_handler", PIPELINE_NAME, new ChannelDuplexHandler() {
                @Override
                public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                    if (msg instanceof PacketPlayInUseEntity) {
                        PacketPlayInUseEntity packet = (PacketPlayInUseEntity) msg;
                        ItemStack hand = player.getItemInHand();

                        // Bow, sword, pearls, etc. — pass through immediately so block-place item use
                        // in the same click is not cancelled by a delayed entity-interact packet.
                        if (!ConsumableUseUtil.isMainHandConsumable(hand)) {
                            super.channelRead(ctx, msg);
                            return;
                        }

                        runSync(() -> routeConsumableUseEntity(player, packet));
                        return;
                    }
                    super.channelRead(ctx, msg);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void uninject(Player player) {
        if (!(player instanceof CraftPlayer)) return;
        try {
            ChannelPipeline pipeline = ((CraftPlayer) player).getHandle()
                    .playerConnection.networkManager.channel.pipeline();
            if (pipeline.get(PIPELINE_NAME) != null) {
                pipeline.remove(PIPELINE_NAME);
            }
        } catch (Throwable ignored) {
        }
    }

    private void runSync(Runnable task) {
        MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
        if (server.isMainThread()) {
            task.run();
        } else {
            server.processQueue.add(task);
        }
    }

    private void routeConsumableUseEntity(Player player, PacketPlayInUseEntity packet) {
        if (!player.isOnline()) return;

        EntityPlayer handle = ((CraftPlayer) player).getHandle();
        if (!shouldRedirectConsumableUse(player, packet, handle)) {
            handle.playerConnection.a(packet);
            return;
        }

        ItemStack hand = player.getItemInHand();
        if (!ConsumableUseUtil.isMainHandConsumable(hand)) {
            handle.playerConnection.a(packet);
            return;
        }

        if (StackableItemUtil.isEnchantedGoldenApple(hand)
                && cooldownListener.handleCagedInstantGodApple(player)) {
            return;
        }

        if (StackableItemUtil.isEnchantedGoldenApple(hand)
                && plugin.getCooldownManager().isGodAppleOnCooldown(player)) {
            cooldownListener.blockGodAppleEntityInteract(player);
            return;
        }

        if (ConsumableUseUtil.tryStartUsing(player, cooldownListener.allowVanillaGodAppleEat(player))) {
            return;
        }

        // Could not start/resync (e.g. full hunger) — let vanilla handle the packet.
        handle.playerConnection.a(packet);
    }

    private boolean shouldRedirectConsumableUse(Player player, PacketPlayInUseEntity packet, EntityPlayer handle) {
        ItemStack hand = player.getItemInHand();
        if (!ConsumableUseUtil.isMainHandConsumable(hand)) return false;

        Entity target = packet.a(handle.world);
        if (!(target instanceof EntityPlayer) || target == handle) return false;

        PacketPlayInUseEntity.EnumEntityUseAction action = packet.a();
        if (action == PacketPlayInUseEntity.EnumEntityUseAction.INTERACT
                || action == PacketPlayInUseEntity.EnumEntityUseAction.INTERACT_AT) {
            return true;
        }
        return action == PacketPlayInUseEntity.EnumEntityUseAction.ATTACK
                && ConsumableUseUtil.isMidItemUse(player);
    }
}
