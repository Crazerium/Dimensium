/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** A repair is a placement of intact, separately signed snapshots. No nested bundles or client-supplied tile NBT. */
public final class TileArchiveSet {

    private static final int MAGIC = 0x444D5231; // DMR1, distinct from gzip
    private static final int MAX_PARTS = 8;

    private TileArchiveSet() {}

    private static boolean bundle(byte[] data) {
        return data.length >= 8 && ByteBuffer.wrap(data).getInt() == MAGIC;
    }

    public static byte[] combine(byte[] old, Vec3DInt base, byte[] fresh, Vec3DInt origin) throws IOException {
        int size = 8 + (bundle(old) ? old.length - 8 : 16 + old.length) + 16 + fresh.length;
        if (size <= 0 || size > TileArchive.MAX_BYTES || bundle(fresh)) throw new IOException("Invalid repair size");
        var out = ByteBuffer.allocate(size);
        out.putInt(MAGIC);
        if (bundle(old)) {
            int count = ByteBuffer.wrap(old).getInt(4);
            if (count < 2 || count >= MAX_PARTS || !Vec3DInt.ZERO.equals(base))
                throw new IOException("Copy the complete region to refresh this archive");
            out.putInt(count + 1).put(old, 8, old.length - 8);
        } else {
            out.putInt(2);
            write(out, base, old);
        }
        write(out, origin, fresh);
        return out.array();
    }

    private static void write(ByteBuffer out, Vec3DInt origin, byte[] bytes) {
        out.putInt(origin.x())
                .putInt(origin.y())
                .putInt(origin.z())
                .putInt(bytes.length)
                .put(bytes);
    }

    static NBTTagList verified(byte[] bytes, int count, byte[] key) throws IOException {
        if (key == null) throw new IOException("Missing archive key");
        return read(bytes, count, key);
    }

    static NBTTagList preview(byte[] bytes, int count) throws IOException {
        return read(bytes, count, null);
    }

    private static NBTTagList decode(byte[] bytes, byte[] key, NBTSizeTracker budget) throws IOException {
        var body = key == null ? TileArchive.readBody(bytes, budget) : TileArchive.open(bytes, key, budget);
        var rows = body.getTagList("tiles", 10);
        if (body.getInteger("version") != 1 || rows.tagCount() == 0 || rows.tagCount() > TileArchive.MAX_TILES)
            throw new IOException("Invalid tile archive");
        return rows;
    }

    private static NBTTagList read(byte[] bytes, int count, byte[] key) throws IOException {
        if (bytes == null || bytes.length > TileArchive.MAX_BYTES || count <= 0 || count > TileArchive.MAX_TILES)
            throw new IOException("Invalid archive size");
        var budget = new NBTSizeTracker(TileArchive.READ_BUDGET);
        var rows = bundle(bytes) ? unpack(bytes, key, budget) : decode(bytes, key, budget);
        if (rows.tagCount() != count) throw new IOException("Invalid repair references");
        return rows;
    }

    private static NBTTagList unpack(byte[] bytes, byte[] key, NBTSizeTracker budget) throws IOException {
        var in = ByteBuffer.wrap(bytes);
        int parts = in.getInt(4);
        in.position(8);
        if (parts < 2 || parts > MAX_PARTS) throw new IOException("Invalid repair parts");
        var merged = new LinkedHashMap<Vec3DInt, NBTTagCompound>();
        for (int n = 0; n < parts; n++) {
            if (in.remaining() < 16) throw new IOException("Missing repair part");
            var base = Vec3DInt.from(in.getInt(), in.getInt(), in.getInt());
            int size = in.getInt();
            if (size <= 32 || size > in.remaining()) throw new IOException("Invalid repair part");
            byte[] source = new byte[size];
            in.get(source);
            var rows = decode(source, key, budget);
            merge(merged, rows, base);
        }
        if (in.hasRemaining()) throw new IOException("Trailing repair data");
        return list(merged);
    }

    private static NBTTagList list(Map<Vec3DInt, NBTTagCompound> values) {
        var rows = new NBTTagList();
        for (var row : values.values()) rows.appendTag(row);
        return rows;
    }

    private static void merge(Map<Vec3DInt, NBTTagCompound> merged, NBTTagList rows, Vec3DInt base) throws IOException {
        // Test links before translating. A different snapshot may never supply a missing half.
        if (!new TileGroups(rows).excluded(new BitSet()).isEmpty()) throw new IOException("Incomplete repair group");
        var previous = list(merged);
        var replaced = new BitSet();
        for (int i = 0; i < rows.tagCount(); i++) {
            var row = rows.getCompoundTagAt(i);
            int[] offset = row.getIntArray("offset");
            int[] position = new int[3];
            for (int axis = 0; axis < 3; axis++) {
                long value = (long) base.get(axis) + offset[axis];
                if (value < 0 || value > (axis == 1 ? 255 : 60000000)) throw new IOException("Invalid repair position");
                position[axis] = (int) value;
            }
            row.setIntArray("offset", position);
            var old = merged.put(Vec3DInt.from(position[0], position[1], position[2]), row);
            if (old != null
                    && (!old.getString("block").equals(row.getString("block"))
                            || old.getInteger("meta") != row.getInteger("meta")))
                throw new IOException("Repair block mismatch");
        }
        if (merged.size() > TileArchive.MAX_TILES) throw new IOException("Too many repaired tiles");
        int index = 0;
        for (var row : merged.values()) {
            if (index == previous.tagCount()) break;
            if (row != previous.getCompoundTagAt(index)) replaced.set(index);
            index++;
        }
        if (previous.tagCount() == 0) return;
        if (!replaced.isEmpty() && !new TileGroups(previous).excluded(replaced).equals(replaced))
            throw new IOException("Repair would split a linked group");
        // Two independent captures can reuse a wireless frequency. Merging them must
        // not silently connect a newly imported endpoint to an untouched network.
        replaced.set(previous.tagCount(), merged.size());
        if (!new TileGroups(list(merged)).excluded(replaced).equals(replaced))
            throw new IOException("Repair would join independent groups");
    }
}
