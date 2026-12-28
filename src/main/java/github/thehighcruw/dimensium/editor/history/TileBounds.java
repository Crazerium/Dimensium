/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;

/** Optional selection boxes in sixteenths, independent of the restorable tile payload. */
final class TileBounds {

    private static final int LIMIT = 128 * 6;
    private static final byte[] EMPTY = new byte[0];

    private TileBounds() {}

    static byte[] capture(TileEntity tile) {
        try {
            String name = GridSnapshot.tileClass(tile.getClass());
            if (name.startsWith("net.minecraft.")
                    || TileSnapshots.LITTLE.equals(name)
                    || TileSnapshots.ARCH.equals(name)
                    || GregTechParts.PIPE.equals(name)
                    || LampFixture.directional(name)) return EMPTY;
            if (GridSnapshot.CABLE.equals(name)) {
                Object bus = tile.getClass().getMethod("getCableBus").invoke(tile);
                var selected = bus.getClass()
                        .getMethod(
                                "getSelectedBoundingBoxesFromPool",
                                boolean.class,
                                boolean.class,
                                Entity.class,
                                boolean.class);
                return pack((Iterable<?>) selected.invoke(bus, false, true, null, true), 0, 0, 0);
            }
            if (MultipartTiles.isMultipart(tile.getClass())) {
                var boxes = new ArrayList<AxisAlignedBB>();
                boolean custom = false;
                for (Object part :
                        (Iterable<?>) tile.getClass().getMethod("jPartList").invoke(tile)) {
                    if (part.getClass().getName().contains("projectred")) custom = true;
                    for (Object box : (Iterable<?>)
                            part.getClass().getMethod("getSubParts").invoke(part)) {
                        if (boxes.size() >= LIMIT / 6) return EMPTY;
                        Object min = box.getClass().getField("min").get(box);
                        Object max = box.getClass().getField("max").get(box);
                        boxes.add(AxisAlignedBB.getBoundingBox(
                                coord(min, "x"),
                                coord(min, "y"),
                                coord(min, "z"),
                                coord(max, "x"),
                                coord(max, "y"),
                                coord(max, "z")));
                    }
                }
                return custom ? pack(boxes, 0, 0, 0) : EMPTY;
            }
            if (tile.getWorldObj() == null || tile.getBlockType().isNormalCube()) return EMPTY;
            int x = tile.xCoord, y = tile.yCoord, z = tile.zCoord;
            var boxes = new ArrayList<AxisAlignedBB>();
            tile.getBlockType()
                    .addCollisionBoxesToList(
                            tile.getWorldObj(),
                            x,
                            y,
                            z,
                            AxisAlignedBB.getBoundingBox(x, y, z, x + 1, y + 1, z + 1),
                            boxes,
                            null);
            return pack(boxes, x, y, z);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return EMPTY;
        }
    }

    private static double coord(Object vector, String axis) throws ReflectiveOperationException {
        return vector.getClass().getField(axis).getDouble(vector);
    }

    static byte[] pack(Iterable<?> boxes, int x, int y, int z) {
        byte[] data = new byte[LIMIT];
        int n = 0;
        for (Object raw : boxes) {
            if (n == LIMIT || !(raw instanceof AxisAlignedBB b)) return EMPTY;
            double[] v = {b.minX - x, b.minY - y, b.minZ - z, b.maxX - x, b.maxY - y, b.maxZ - z};
            for (int i = 0; i < 6; i++) {
                if (!Double.isFinite(v[i])) return EMPTY;
                int q = (int) Math.round(Math.min(1, Math.max(0, v[i])) * 16);
                if (i >= 3 && q <= data[n + i - 3]) return EMPTY;
                data[n + i] = (byte) q;
            }
            n += 6;
        }
        if (n == 0 || n == 6 && data[3] + data[4] + data[5] - data[0] - data[1] - data[2] == 48) return EMPTY;
        return Arrays.copyOf(data, n);
    }

    static boolean valid(byte[] data) {
        if (data.length == 0 || data.length > LIMIT || data.length % 6 != 0) return false;
        for (int i = 0; i < data.length; i += 6)
            for (int j = i; j < i + 3; j++) if (data[j] < 0 || data[j + 3] > 16 || data[j] >= data[j + 3]) return false;
        return true;
    }
}
