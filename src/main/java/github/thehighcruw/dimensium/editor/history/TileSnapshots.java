/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.Dimensium;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

/** Server-owned, session-local tile data. Clients can request a copy of a loaded block, never supply NBT. */
public final class TileSnapshots {

    private static final String LITTLE = "com.creativemd.littletiles.common.tileentity.TileEntityLittleTiles";
    private static final String ARCH = "gcewing.architecture.common.tile.TileShape";
    private static final String FLOOD = "de.keridos.floodlights.tileentity.TileEntityElectricFloodlight";
    private static final String PIPE = "gregtech.api.metatileentity.BaseMetaPipeEntity";
    private static final Map<UUID, TileSnapshots> sessions = new HashMap<>();
    private final Map<Integer, State> saved = new HashMap<>();
    private int nextHistoryKey = -1;
    private int weight;

    public static TileSnapshots forPlayer(EntityPlayerMP player) {
        return sessions.computeIfAbsent(player.getUniqueID(), ignored -> new TileSnapshots());
    }

    public static void clear(UUID id) {
        sessions.remove(id);
    }

    public static boolean supported(TileEntity tile) {
        if (tile == null) return false;
        String name = tile.getClass().getName();
        if (!PIPE.equals(name)) return LITTLE.equals(name) || ARCH.equals(name) || FLOOD.equals(name);
        try {
            Object pipe = tile.getClass().getMethod("getMetaTileEntity").invoke(tile);
            return pipe != null
                    && pipe.getClass().getName().equals("gregtech.api.metatileentity.implementations.MTECable");
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    static boolean plainMicroblocks(NBTTagCompound tag) {
        int count = tag.getInteger("tilesCount");
        if (count < 1 || count > 4096) return false;
        for (int i = 0; i < count; i++) {
            NBTTagCompound part = tag.getCompoundTag("t" + i);
            String type = part.getString("tID");
            if (part.getBoolean("isStructure") || (!"BlockTileBlock".equals(type) && !"BlockTileColored".equals(type)))
                return false;
        }
        return true;
    }

    private static NBTTagCompound fields(NBTTagCompound tag, String... names) {
        NBTTagCompound out = new NBTTagCompound();
        for (String name : names)
            if (tag.hasKey(name)) out.setTag(name, tag.getTag(name).copy());
        return out;
    }

    private static NBTTagCompound extract(TileEntity tile, boolean replacing) {
        if (!supported(tile)) return null;
        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);
        switch (tile.getClass().getName()) {
            case LITTLE:
                if (!plainMicroblocks(tag)) return null;
                NBTTagCompound out = fields(tag, "tilesCount");
                for (int i = 0; i < tag.getInteger("tilesCount"); i++) out.setTag("t" + i, tag.getCompoundTag("t" + i));
                return out;
            case ARCH:
                return tag.hasKey("Shape") && tag.hasKey("BaseName")
                        ? fields(
                                tag,
                                "side",
                                "turn",
                                "offsetX",
                                "Shape",
                                "BaseName",
                                "BaseData",
                                "Disconnected",
                                "Name2",
                                "Data2")
                        : null;
            case FLOOD:
                // Only duplicate the fixture, never owner, inventory, stored energy or active light sources.
                return fixture(tag, replacing);
            case PIPE:
                if (tag.getInteger("mID") <= 0) return null;
                if (replacing) {
                    for (Object field : tag.func_150296_c())
                        if (field.toString().toLowerCase(java.util.Locale.ROOT).contains("cover")) return null;
                }
                return fields(tag, "mID", "mConnections", "mColor", "mWorks");
            default:
                return null;
        }
    }

    static NBTTagCompound fixture(NBTTagCompound tag, boolean replacing) {
        // FloodLights uses teMode for the live state byte and teState for the beam mode.
        if (!tag.hasKey("teDirection")
                || (replacing
                        && (tag.getTagList("Items", 10).tagCount() != 0
                                || tag.getDouble("storageEU") != 0
                                || tag.getDouble("Energy") != 0
                                || tag.getByte("teMode") != 0
                                || !tag.getString("owner").isEmpty()
                                || !tag.getString("CustomName").isEmpty()))) return null;
        return fields(tag, "teDirection", "teState", "inverted", "color");
    }

    private static final class State {

        final Block block;
        final int meta;
        final String type;
        final NBTTagCompound data;

        State(TileEntity tile, NBTTagCompound data) {
            block = tile.getBlockType();
            meta = tile.getBlockMetadata();
            type = tile.getClass().getName();
            this.data = data;
        }
    }

    public boolean capture(World world, int key, int x, int y, int z) {
        if (saved.containsKey(key)
                || saved.size() >= 16384
                || weight >= 16 * 1024 * 1024
                || !world.blockExists(x, y, z)) return false;
        try {
            TileEntity tile = world.getTileEntity(x, y, z);
            NBTTagCompound data = extract(tile, key < 0);
            if (data == null) return false;
            State state = new State(tile, data);
            int bytes = data.toString().length() * 2;
            if (bytes > 16 * 1024 * 1024 - weight) return false;
            saved.put(key, state);
            weight += bytes;
            return true;
        } catch (RuntimeException e) {
            Dimensium.logger.warn("Cannot capture tile at {}, {}, {}", x, y, z, e);
            return false;
        }
    }

    /** Validate the entire batch before clearing even one source position. */
    int[][] prepare(World world, java.util.List<int[]> ops) {
        int initialKey = nextHistoryKey;
        int initialWeight = weight;
        int[][] before = new int[ops.size()][];
        boolean ready = false;
        try {
            for (int i = 0; i < ops.size(); i++) {
                int[] op = ops.get(i);
                int x = op[0], y = op[1], z = op[2];
                if (y < 0
                        || y >= world.getHeight()
                        || x < -30000000
                        || x >= 30000000
                        || z < -30000000
                        || z >= 30000000
                        || op[3] < 0
                        || op[4] < 0
                        || op[4] > 65535) return null;
                Block target = Block.getBlockById(op[3]);
                if (target == null || Block.getIdFromBlock(target) != op[3]) return null;
                if (op.length > 5) {
                    State state = saved.get(op[5]);
                    if (state == null || state.block != target || state.meta != op[4]) return null;
                } else if (target.hasTileEntity(op[4] & 15)) {
                    return null;
                }
                Block old = world.getBlock(x, y, z);
                int meta = world.getBlockMetadata(x, y, z);
                int id = Block.getIdFromBlock(old);
                if (old.hasTileEntity(meta)) {
                    int key = nextHistoryKey--;
                    if (!capture(world, key, x, y, z)) return null;
                    before[i] = new int[] {x, y, z, id, meta, key};
                } else before[i] = new int[] {x, y, z, id, meta};
            }
            ready = true;
            return before;
        } catch (RuntimeException e) {
            Dimensium.logger.warn("Cannot validate edit before writing", e);
            return null;
        } finally {
            if (!ready) {
                while (nextHistoryKey < initialKey) saved.remove(++nextHistoryKey);
                weight = initialWeight;
            }
        }
    }

    /** Undo/redo needs a rollback copy only until the replay returns. */
    boolean replay(World world, java.util.List<int[]> ops) {
        int initialKey = nextHistoryKey, initialWeight = weight;
        try {
            int[][] before = prepare(world, ops);
            return before != null && ServerEditQueue.applyImmediately(world, this, ops, before);
        } finally {
            while (nextHistoryKey < initialKey) saved.remove(++nextHistoryKey);
            weight = initialWeight;
        }
    }

    void restore(World world, int[] op) {
        State state = saved.get(op[5]);
        TileEntity tile = world.getTileEntity(op[0], op[1], op[2]);
        if (tile == null || !state.type.equals(tile.getClass().getName())) {
            throw new IllegalStateException("Expected " + state.type + " at " + op[0] + "," + op[1] + "," + op[2]);
        }
        NBTTagCompound tag = (NBTTagCompound) state.data.copy();
        tag.setInteger("x", op[0]);
        tag.setInteger("y", op[1]);
        tag.setInteger("z", op[2]);
        tile.readFromNBT(tag);
        tile.markDirty();
        world.markBlockForUpdate(op[0], op[1], op[2]);
    }
}
