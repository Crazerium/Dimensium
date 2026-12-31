/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import github.thehighcruw.dimensium.editor.history.TileVisuals;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;

/** Collect native faces on the client thread. Fall back to collision geometry without a live world. */
public final class ArchitectureThumbnail {

    private ArchitectureThumbnail() {}

    public static List<TileVisuals.Box> boxes(NBTTagCompound tag) {
        String base = tag.getString("BaseName");
        int meta = tag.getInteger("BaseData");
        try {
            var shapeType = Class.forName("gcewing.architecture.common.shape.Shape");
            Object shape = shapeType.getMethod("forId", int.class).invoke(null, tag.getInteger("Shape"));
            if (shape != null) {
                var field = shapeType.getField("kind");
                var kind = field.get(shape);
                var tileType = Class.forName("gcewing.architecture.common.tile.TileShape");
                Object tile = tileType.getConstructor().newInstance();
                tileType.getField("shape").set(tile, shape);
                try {
                    tileType.getMethod("readFromItemStackNBT", NBTTagCompound.class)
                            .invoke(tile, tag.copy());
                    tileType.getField("side").setByte(tile, tag.getByte("side"));
                    tileType.getField("turn").setByte(tile, tag.getByte("turn"));
                } catch (ReflectiveOperationException | RuntimeException olderVersion) {
                    // The shape-only renderer still works on older versions.
                }
                var matrix = Class.forName("gcewing.architecture.compat.Trans3");
                var transform = matrix.getMethod("blockCenterSideTurn", int.class, int.class)
                        .invoke(null, (int) tag.getByte("side"), (int) tag.getByte("turn"));
                transform = matrix.getMethod("translate", double.class, double.class, double.class)
                        .invoke(transform, tag.getByte("offsetX") / 16d, 0d, 0d);
                var geometry = ArchitectureGeometry.render(kind, tile, transform, tag);
                if (geometry != null) {
                    var parts = new ArrayList<TileVisuals.Box>(2);
                    var primary = geometry.finish();
                    if (primary != null) parts.add(new TileVisuals.Box(0, 0, 0, 16, 16, 16, base, meta, -1, primary));
                    var inlay = geometry.secondary();
                    if (inlay != null)
                        parts.add(new TileVisuals.Box(
                                0, 0, 0, 16, 16, 16, tag.getString("Name2"), tag.getInteger("Data2"), -1, inlay));
                    if (!parts.isEmpty()) return parts;
                }
                var bounds = new ArrayList<AxisAlignedBB>();
                field.getType()
                        .getMethod(
                                "addCollisionBoxesToList",
                                tileType,
                                net.minecraft.world.IBlockAccess.class,
                                Class.forName("gcewing.architecture.compat.BlockPos"),
                                Class.forName("gcewing.architecture.compat.IBlockState"),
                                net.minecraft.entity.Entity.class,
                                matrix,
                                List.class)
                        .invoke(kind, tile, null, null, null, null, transform, bounds);
                var parts = convert(bounds, base, meta);
                if (!parts.isEmpty()) return parts;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Older versions and neighbor-dependent shapes need a world. Keep the material preview.
        }
        return java.util.Collections.singletonList(new TileVisuals.Box(0, 0, 0, 16, 16, 16, base, meta, -1));
    }

    private static int pixel(double value) {
        return (int) Math.round(16 * value);
    }

    static List<TileVisuals.Box> convert(List<AxisAlignedBB> bounds, String name, int meta) {
        var parts = new ArrayList<TileVisuals.Box>();
        if (bounds.size() > 128) return parts;
        for (var box : bounds) {
            int x = pixel(box.minX), y = pixel(box.minY), z = pixel(box.minZ);
            int u = pixel(box.maxX), v = pixel(box.maxY), w = pixel(box.maxZ);
            if (x < u && y < v && z < w) parts.add(new TileVisuals.Box(x, y, z, u, v, w, name, meta, -1));
        }
        parts.sort(Comparator.comparingInt(b -> b.x() + b.y() + b.z() + b.maxX() + b.maxY() + b.maxZ()));
        return parts;
    }
}
