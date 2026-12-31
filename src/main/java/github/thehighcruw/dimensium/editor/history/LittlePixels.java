/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;

/** Generated micro-pixels. Only fixed-size RGB grids travel over the wire, never client-supplied NBT. */
public final class LittlePixels {

    private LittlePixels() {}

    private static final int MAGIC = 0x444D5058;
    public static final int MAX_PIXELS = 65536;

    public static boolean matches(byte[] bytes) {
        return bytes != null && bytes.length >= 6 && ByteBuffer.wrap(bytes).getInt() == MAGIC;
    }

    public static byte[] encode(List<int[]> hosts, int density, boolean alongZ) {
        check(hosts.size(), density);
        var data = ByteBuffer.allocate(6 + 4 * hosts.size() * density * density);
        data.putInt(MAGIC).put((byte) density).put((byte) (alongZ ? 1 : 0));
        for (var cells : hosts) {
            if (cells.length != density * density) throw new IllegalArgumentException("Pixel count");
            for (int color : cells) data.putInt(color);
        }
        return data.array();
    }

    private static void check(int count, int density) {
        if ((density != 2 && density != 4 && density != 8 && density != 16)
                || count <= 0
                || count > MAX_PIXELS / (density * density)) throw new IllegalArgumentException("Pixel grid");
    }

    static void decode(byte[] bytes, int count, java.util.function.BiConsumer<Integer, NBTTagCompound> output) {
        if (!matches(bytes)) throw new IllegalArgumentException("Not pixel data");
        int density = bytes[4];
        check(count, density);
        if (bytes.length != 6 + 4 * count * density * density || (bytes[5] != 0 && bytes[5] != 1))
            throw new IllegalArgumentException("Grid size");
        boolean z = bytes[5] == 1;
        var buffer = ByteBuffer.wrap(bytes);
        buffer.position(6);
        int size = 16 / density;
        for (int i = 0; i < count; i++) {
            var data = new NBTTagCompound();
            int n = 0;
            for (int y = 0; y < density; y++)
                for (int u = 0; u < density; u++) {
                    int rgb = buffer.getInt();
                    if (rgb == -1) continue;
                    if ((rgb & 0xff000000) != 0) throw new IllegalArgumentException("Invalid color");
                    var tile = TileMaterial.colorTag(rgb).getCompoundTag("t0");
                    int x = z ? 0 : u * size, v = z ? u * size : 0;
                    bounds(tile, "X", "x", x, size);
                    bounds(tile, "Y", "y", y * size, size);
                    bounds(tile, "Z", "z", v, size);
                    data.setTag("t" + n++, tile);
                }
            if (n == 0) throw new IllegalArgumentException("Empty tile");
            data.setInteger("tilesCount", n);
            output.accept(i, data);
        }
    }

    private static void bounds(NBTTagCompound tile, String axis, String lower, int min, int size) {
        tile.setInteger("bBox0min" + axis, min);
        tile.setInteger("bBox0max" + axis, min + size);
        tile.setInteger("cVec" + lower, min);
    }
}
