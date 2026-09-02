package gg.theapex.core.utils;

import net.minecraft.server.v1_8_R3.Block;
import net.minecraft.server.v1_8_R3.BlockPosition;
import net.minecraft.server.v1_8_R3.Chunk;
import net.minecraft.server.v1_8_R3.IBlockData;
import net.minecraft.server.v1_8_R3.PacketPlayOutMapChunk;
import net.minecraft.server.v1_8_R3.WorldServer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_8_R3.util.CraftMagicNumbers;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;

/**
 * Bulk 1.8.8 floor edits without per-block client packets.
 *
 * <p>Writes go through {@code Chunk.a} (server collision updates, no physics, no
 * {@code PacketPlayOutBlockChange}). {@link #flush()} then sends one
 * {@link PacketPlayOutMapChunk} per dirty chunk so nearby clients rebuild the
 * section once — the difference between a Block Party color snap and an FPS death.
 */
public final class ChunkSectionUpdate {

    private final World world;
    private final WorldServer nmsWorld;
    private final int y;
    private final int sectionMask;
    private final Set<Long> dirtyChunks = new HashSet<>();

    public ChunkSectionUpdate(World world, int y) {
        this.world = world;
        this.nmsWorld = ((CraftWorld) world).getHandle();
        this.y = y;
        int section = y >> 4;
        this.sectionMask = (section < 0 || section > 15) ? 0 : (1 << section);
    }

    /**
     * Silently set the block at {@code (x, floorY, z)}. Lighting is refreshed only
     * when the block <em>type</em> changes (wool ↔ air). Color-only wool writes skip it.
     */
    public void set(int x, int z, Material type, byte data) {
        if (sectionMask == 0 || type == null) return;

        Block nmsBlock = CraftMagicNumbers.getBlock(type);
        if (nmsBlock == null) return;
        IBlockData next = nmsBlock.fromLegacyData(data & 15);

        BlockPosition pos = new BlockPosition(x, y, z);
        IBlockData old = nmsWorld.getType(pos);
        if (old == next || Block.getCombinedId(old) == Block.getCombinedId(next)) {
            return;
        }

        int cx = x >> 4;
        int cz = z >> 4;
        Chunk chunk = nmsWorld.getChunkAt(cx, cz);
        chunk.a(pos, next);
        // World.x == checkLight in v1_8_R3 (sky + block; skips sky in nether).
        if (old.getBlock() != next.getBlock()) {
            nmsWorld.x(pos);
        }
        dirtyChunks.add(chunkKey(cx, cz));
    }

    /**
     * Send one section MapChunk packet per dirty chunk to players who already have
     * that chunk (same world, within view distance). Does not broadcast the whole world.
     */
    public void flush() {
        if (dirtyChunks.isEmpty() || sectionMask == 0) {
            dirtyChunks.clear();
            return;
        }

        int view = Math.max(2, Bukkit.getViewDistance());
        for (Long key : dirtyChunks) {
            int cx = (int) (key >> 32);
            int cz = key.intValue();
            Chunk chunk = nmsWorld.getChunkAt(cx, cz);
            PacketPlayOutMapChunk packet = new PacketPlayOutMapChunk(chunk, false, sectionMask);
            for (Player player : world.getPlayers()) {
                if (!(player instanceof CraftPlayer)) continue;
                if (player.getWorld() != world) continue;
                int px = player.getLocation().getBlockX() >> 4;
                int pz = player.getLocation().getBlockZ() >> 4;
                if (Math.abs(px - cx) > view || Math.abs(pz - cz) > view) continue;
                ((CraftPlayer) player).getHandle().playerConnection.sendPacket(packet);
            }
        }
        dirtyChunks.clear();
    }

    private static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }
}
