/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import github.thehighcruw.dimensium.Dimensium;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraftforge.event.world.ChunkDataEvent;

/** Disk guard for 1.7.10 RegionFile. This is independent of the raw tile and transport budgets. */
public final class ChunkStorage {

    // RegionFile allocates floor((compressedBytes + 5) / 4096) + 1 sectors and refuses 256.
    static final int MAX_BYTES = 255 * 4096 - 6;
    private static final int HEADROOM = 32768;
    private static final Set<String> LEVEL_KEYS = new java.util.HashSet<>(java.util.Arrays.asList(
            "V",
            "xPos",
            "zPos",
            "LastUpdate",
            "HeightMap",
            "TerrainPopulated",
            "LightPopulated",
            "InhabitedTime",
            "Sections",
            "Biomes",
            "Entities",
            "TileEntities",
            "TileTicks"));
    private static final Map<Chunk, Integer> extensions =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    // Observe extra Forge data without firing save events or retaining worlds, entities or tags.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void observe(ChunkDataEvent event) {
        if (event.world.isRemote) return;
        try {
            int bytes = extraBytes(event.getData());
            if (bytes == 0) extensions.remove(event.getChunk());
            else extensions.put(event.getChunk(), bytes);
        } catch (RuntimeException | LinkageError failure) {
            extensions.put(event.getChunk(), MAX_BYTES);
            Dimensium.logger.warn("Could not measure chunk extension data", failure);
        }
    }

    static int extraBytes(NBTTagCompound root) {
        var extras = new NBTTagCompound();
        for (Object item : root.func_150296_c()) {
            String key = (String) item;
            if (!key.equals("Level")) extras.setTag(key, root.getTag(key));
        }
        var level = root.getCompoundTag("Level");
        for (Object item : level.func_150296_c()) {
            String key = (String) item;
            if (!LEVEL_KEYS.contains(key)) extras.setTag("Level/" + key, level.getTag(key));
        }
        return extras.hasNoTags() ? 0 : SnapshotStore.encodedSize(extras);
    }

    static int compressedSize(NBTTagCompound root) throws IOException {
        var compressor = new Deflater();
        try {
            var counter = new DataOutputStream(com.google.common.io.ByteStreams.nullOutputStream());
            try (var data = new DataOutputStream(new DeflaterOutputStream(counter, compressor))) {
                CompressedStreamTools.write(root, data);
            }
            return counter.size();
        } finally {
            compressor.end();
        }
    }

    private static final class Writer {

        // The private helper is the only void (Chunk,World,NBTTagCompound) method in both MCP and SRG.
        static final Method method = find();

        static Method find() {
            for (Method method : AnvilChunkLoader.class.getDeclaredMethods()) {
                if (method.getReturnType() == void.class
                        && java.util.Arrays.equals(
                                method.getParameterTypes(),
                                new Class<?>[] {Chunk.class, World.class, NBTTagCompound.class})) {
                    method.setAccessible(true);
                    return method;
                }
            }
            throw new IllegalStateException("Anvil chunk serialization method unavailable");
        }
    }

    private long allowance = -1;
    private long compressedHeadroom = -1;
    private int extra;

    private void measureBase(World world, Chunk chunk) {
        extra = extensions.getOrDefault(chunk, 0);
        // All 16 terrain sections including high block IDs, light, height map, biomes and tag headers.
        long bytes = 208L * 1024 + extra;
        for (var section : chunk.entityLists) {
            for (Object entry : section) {
                var tag = new NBTTagCompound();
                if (((Entity) entry).writeToNBTOptional(tag)) bytes += SnapshotStore.encodedSize(tag);
            }
        }
        var ticks = world.getPendingBlockUpdates(chunk, false);
        if (ticks != null) bytes += 64L * ticks.size();
        allowance = MAX_BYTES - HEADROOM - bytes;
    }

    boolean fits(World world, int[] op, long rawTiles, int bytesWritten) {
        if (!(world.getChunkProvider() instanceof ChunkProviderServer provider)
                || !(provider.currentChunkLoader instanceof AnvilChunkLoader loader)) return true;
        var chunk = world.getChunkFromBlockCoords(op[0], op[2]);
        if (allowance == -1) measureBase(world, chunk);
        if (rawTiles <= allowance) {
            compressedHeadroom = -1;
            return true;
        }
        // An equal-size replacement can be less compressible than the old payload. Charge
        // its full size against the last measured free space, not just the size difference.
        if (compressedHeadroom >= 0 && (compressedHeadroom -= bytesWritten + 128L) >= 0) return true;
        // Only dense chunks need a deflate pass. Do not enqueue a save or invoke other mods' save handlers.
        var level = new NBTTagCompound();
        var root = new NBTTagCompound();
        root.setTag("Level", level);
        boolean entities = chunk.hasEntities;
        try {
            Writer.method.invoke(loader, chunk, world, level);
            if (level.getTagList("TileEntities", 10).tagCount() != chunk.chunkTileEntityMap.size()) return false;
            int free = MAX_BYTES - HEADROOM - extra - compressedSize(root);
            if (free < 0) return false;
            compressedHeadroom = free / 2;
            return true;
        } catch (ReflectiveOperationException | IOException error) {
            throw new IllegalStateException("Cannot measure Anvil chunk", error);
        } finally {
            chunk.hasEntities = entities;
        }
    }
}
