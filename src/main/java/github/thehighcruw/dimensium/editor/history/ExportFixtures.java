/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraftforge.common.util.ForgeDirection;

/** Export stable poses for renderers which draw with their own animation system. */
final class ExportFixtures {

    private ExportFixtures() {}

    static final String GARAGE = "net.malisis.doors.entity.GarageDoorTileEntity";

    // Malisis selects the top-panel texture on local X faces. Its UVs travel with the door.
    @com.github.bsideup.jabel.Desugar
    record Panel(int direction, boolean open) {

        int sourceSide(int worldSide) {
            var d = ForgeDirection.getOrientation(worldSide);
            int normal =
                    switch (direction) {
                        case 0 -> d.offsetX;
                        case 1 -> d.offsetZ;
                        case 2 -> -d.offsetX;
                        default -> -d.offsetZ;
                    };
            int across =
                    switch (direction) {
                        case 0 -> d.offsetZ;
                        case 1 -> -d.offsetX;
                        case 2 -> -d.offsetZ;
                        default -> d.offsetX;
                    };
            int x = open ? -d.offsetY : normal;
            int y = open ? normal : d.offsetY;
            if (x != 0) return x > 0 ? 5 : 4;
            if (y != 0) return y > 0 ? 1 : 0;
            return across > 0 ? 3 : 2;
        }

        LittleMesh.Vertex local(LittleMesh.Vertex p) {
            double normal =
                    switch (direction) {
                        case 0 -> p.x();
                        case 1 -> p.z();
                        case 2 -> 1 - p.x();
                        default -> 1 - p.z();
                    };
            double across =
                    switch (direction) {
                        case 0 -> p.z();
                        case 1 -> 1 - p.x();
                        case 2 -> 1 - p.z();
                        default -> p.x();
                    };
            return open
                    ? new LittleMesh.Vertex(1 - p.y(), normal, across)
                    : new LittleMesh.Vertex(normal, p.y(), across);
        }
    }

    static boolean nativeSignal(
            TileEntity tile, Vec3DInt at, Vec3DInt relative, ObjBlockRenderer renderer, ObjTextures textures) {
        String name = tile.getClass().getName();
        if (!name.startsWith("mods.railcraft.common.blocks.signals.TileSignal") || !name.endsWith("Signal"))
            return false;
        try {
            var facing = (ForgeDirection) tile.getClass().getMethod("getFacing").invoke(tile);
            int side = facing.ordinal();
            if (side < 2 || side > 5) return false;
            boolean dual = name.contains("DualHead");
            var top = aspect(
                    tile, dual ? "getTopAspect" : "getSignalAspect", "texturesLampTop", relative, side, textures);
            var bottom = dual ? aspect(tile, "getBottomAspect", "texturesLampBottom", relative, side, textures) : null;
            if (top == null || (dual && bottom == null)) return false;
            textures.light(0);
            if (!renderer.capture(tile.getBlockType(), at, relative, 0)) return false;
            textures.batch.polygons.add(top);
            if (bottom != null) textures.batch.polygons.add(bottom);
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
            return false;
        }
    }

    private static ObjBatch.Polygon aspect(
            TileEntity tile, String getter, String field, Vec3DInt at, int side, ObjTextures textures)
            throws ReflectiveOperationException {
        var aspect = tile.getClass().getMethod(getter).invoke(tile);
        var type = ((Enum<?>) aspect).getDeclaringClass();
        boolean lit = (boolean) type.getMethod("isLit").invoke(aspect);
        if (!lit) aspect = type.getField("OFF").get(null);
        int index = (int) type.getMethod("getTextureIndex").invoke(aspect);
        var signal = Class.forName("mods.railcraft.common.blocks.signals.BlockSignalRailcraft");
        var icons = (IIcon[]) signal.getField(field).get(null);
        int texture = textures.sprite(icons[index], 0xffffff);
        if (texture == 0) return null;
        return new ObjBatch.Polygon("blocks", textures.material(texture, lit ? 15 : 0), signalFace(at, side));
    }

    // Railcraft draws the lamp sprite on a separate plane one eighth of a block from the face.
    static float[] signalFace(Vec3DInt at, int side) {
        var normal = ForgeDirection.getOrientation(side);
        float[] data = new float[20];
        for (int i = 0; i < 4; i++) {
            int u = i == 1 || i == 2 ? 1 : 0;
            int v = i > 1 ? 1 : 0;
            data[i * 5] = at.x() + .5f + .375f * normal.offsetX + (u - .5f) * normal.offsetZ;
            data[i * 5 + 1] = at.y() + v;
            data[i * 5 + 2] = at.z() + .5f + .375f * normal.offsetZ - (u - .5f) * normal.offsetX;
            data[i * 5 + 3] = u;
            data[i * 5 + 4] = v;
        }
        return data;
    }

    // Malisis sliding doors can extend almost a full block outside their owning cell.
    static TileVisuals.Box trapdoorBox(String name, int meta, net.minecraft.util.AxisAlignedBB bounds) {
        if (bounds == null
                || !(bounds.minX < bounds.maxX && bounds.minY < bounds.maxY && bounds.minZ < bounds.maxZ)
                || !(Math.min(bounds.minX, Math.min(bounds.minY, bounds.minZ)) >= -1
                        && Math.max(bounds.maxX, Math.max(bounds.maxY, bounds.maxZ)) <= 2)) return null;
        return new TileVisuals.Box(
                (int) Math.round(16 * bounds.minX),
                (int) Math.round(16 * bounds.minY),
                (int) Math.round(16 * bounds.minZ),
                (int) Math.round(16 * bounds.maxX),
                (int) Math.round(16 * bounds.maxY),
                (int) Math.round(16 * bounds.maxZ),
                name,
                meta,
                -1);
    }

    // ElectricLight is only .05 blocks thick. Rounding both bounds to whole
    // sixteenths distorts the profile, especially for lamps mounted on walls.
    static LittleMesh electricLight(int mount) {
        if (mount < 0 || mount > 5) throw new IllegalArgumentException("Unknown lamp mount");
        int axis = mount < 2 ? 1 : mount < 4 ? 2 : 0;
        double[] low = {.35, .35, .35}, high = {.65, .65, .65};
        low[axis] = (mount & 1) == 0 ? 0 : .95;
        high[axis] = (mount & 1) == 0 ? .05 : 1;
        var faces = new java.util.ArrayList<LittleMesh.Triangle>(12);
        for (int side = 0; side < 6; side++) {
            int normal = side < 2 ? 1 : side < 4 ? 2 : 0;
            int u = (normal + 1) % 3, v = (normal + 2) % 3;
            var corners = new LittleMesh.Vertex[4];
            for (int i = 0; i < 4; i++) {
                var point = low.clone();
                if ((side & 1) != 0) point[normal] = high[normal];
                if ((i & 1) != 0) point[u] = high[u];
                if ((i & 2) != 0) point[v] = high[v];
                corners[i] = new LittleMesh.Vertex(point[0], point[1], point[2], i & 1, 1 - (i >> 1));
            }
            int a = (side & 1) == 0 ? 2 : 1;
            faces.add(LittleMesh.Triangle.of(corners[0], corners[a], corners[3]));
            faces.add(LittleMesh.Triangle.of(corners[0], corners[3], corners[3 - a]));
        }
        return LittleMesh.surface(faces);
    }

    static TileVisuals.Visual describe(TileEntity tile) {
        String type = tile.getClass().getName();
        try {
            if (LampFixture.ELECTRIC.equals(type)) {
                var mount =
                        (ForgeDirection) tile.getClass().getMethod("getFace").invoke(tile);
                if (mount == null || mount == ForgeDirection.UNKNOWN) return null;
                String name = Block.blockRegistry.getNameForObject(tile.getBlockType());
                var part = new TileVisuals.Box(
                        0, 0, 0, 16, 16, 16, name, tile.getBlockMetadata(), -1, electricLight(mount.ordinal()));
                return new TileVisuals.Visual(name, java.util.Collections.singletonList(part), null);
            }
            if (type.equals("net.malisis.doors.trapdoor.tileentity.TrapDoorTileEntity")) {
                Class<?> door = Class.forName("net.malisis.doors.door.tileentity.DoorTileEntity");
                Class<?> mode = Class.forName("net.malisis.core.block.BoundingBoxType");
                Object movement = door.getMethod("getMovement").invoke(tile);
                boolean top = (Boolean) door.getMethod("isTopBlock", int.class, int.class, int.class)
                        .invoke(tile, tile.xCoord, tile.yCoord, tile.zCoord);
                String name = Block.blockRegistry.getNameForObject(tile.getBlockType());
                var mesh = TrapdoorGeometry.read(tile, movement, top);
                if (mesh != null) {
                    // Mesh vertices are relative to the owning cell, not the panel's moving bounds.
                    var part = new TileVisuals.Box(0, 0, 0, 16, 16, 16, name, tile.getBlockMetadata(), -1, mesh);
                    return new TileVisuals.Visual(name, java.util.Collections.singletonList(part), null);
                }
                if (movement == null) return null;
                var bounds = (net.minecraft.util.AxisAlignedBB) movement.getClass()
                        .getMethod("getBoundingBox", door, boolean.class, mode)
                        .invoke(movement, tile, top, mode.getField("RAYTRACE").get(null));
                var panel = trapdoorBox(name, tile.getBlockMetadata(), bounds);
                return panel == null
                        ? null
                        : new TileVisuals.Visual(name, java.util.Collections.singletonList(panel), null);
            }
            if (type.equals(GARAGE)) {
                var top = (TileEntity) tile.getClass().getMethod("getTopDoor").invoke(tile);
                if (top == null) top = tile;
                int distance = top.yCoord - tile.yCoord;
                if (distance < 0 || distance > 255) return null;
                boolean open =
                        Boolean.TRUE.equals(top.getClass().getMethod("isOpened").invoke(top));
                int direction =
                        (Integer) top.getClass().getMethod("getDirection").invoke(top);
                String name = Block.blockRegistry.getNameForObject(tile.getBlockType());
                int meta = (tile.getBlockMetadata() & 4) | (direction & 3);
                int remaining = 0;
                if (open) {
                    var column = new java.util.HashSet<TileEntity>();
                    top.getClass()
                            .getMethod("addChildDoors", java.util.Set.class)
                            .invoke(top, column);
                    remaining = column.size() - distance - 1;
                    if (remaining < 0 || remaining > 255) return null;
                }
                return new TileVisuals.Visual(
                        name,
                        java.util.Collections.singletonList(
                                door(name, distance == 0 ? meta | 8 : meta, distance, direction, open, remaining)),
                        null);
            }
            if (type.startsWith("mods.railcraft.common.blocks.signals.TileSignal") && type.endsWith("Signal")) {
                var facing =
                        (ForgeDirection) tile.getClass().getMethod("getFacing").invoke(tile);
                if (facing.ordinal() < 2 || facing.ordinal() > 5) return null;
                Object aspect = tile.getClass().getMethod("getSignalAspect").invoke(tile);
                String signal = ((Enum<?>) aspect).name();
                boolean lit =
                        Boolean.TRUE.equals(aspect.getClass().getMethod("isLit").invoke(aspect));
                return signal(
                        Block.blockRegistry.getNameForObject(tile.getBlockType()),
                        facing.ordinal(),
                        signal,
                        lit,
                        type.contains("DualHead"));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            // The standard block renderer remains available for other mod versions.
        }
        return null;
    }

    static TileVisuals.Box door(String block, int meta, int distance, int direction, boolean open, int remaining) {
        int side = direction & 3;
        int d = distance * 16;
        int lo = open ? (side < 2 ? remaining : -remaining) * 16 : side < 2 ? 13 : 0;
        int hi = lo + (open ? 16 : 3);
        int y = open ? d + 13 : 0;
        return (side & 1) == 0
                ? new TileVisuals.Box(lo, y, 0, hi, open ? y + 3 : 16, 16, block, meta, -1)
                : new TileVisuals.Box(0, y, lo, 16, open ? y + 3 : 16, hi, block, meta, -1);
    }

    private static TileVisuals.Box part(int face, int x, int y, int z, int a, int b, int c, String material, int rgb) {
        if ((face & 1) == 0) {
            int start = 16 - c;
            c = 16 - z;
            z = start;
        }
        return face < 4
                ? new TileVisuals.Box(x, y, z, a, b, c, material, 0, rgb)
                : new TileVisuals.Box(z, y, x, c, b, a, material, 0, rgb);
    }

    static TileVisuals.Visual signal(String block, int face, String aspect, boolean lit, boolean dual) {
        int color = !lit
                ? 0x333333
                : aspect.contains("RED")
                        ? 0xff251a
                        : aspect.contains("GREEN") ? 0x3bff36 : aspect.contains("YELLOW") ? 0xffc721 : 0xeeeeee;
        var parts = new java.util.ArrayList<TileVisuals.Box>();
        parts.add(part(face, 6, 0, 5, 10, 5, 9, "minecraft:iron_block", 0x555555));
        parts.add(part(face, 3, 3, 4, 13, 15, 11, "minecraft:iron_block", 0x424242));
        parts.add(part(face, 3, 14, 11, 13, 15, 15, "minecraft:iron_block", 0x323232));
        parts.add(part(face, 5, dual ? 9 : 6, 11, 11, dual ? 13 : 12, 12, "minecraft:quartz_block", color));
        if (dual) parts.add(part(face, 5, 4, 11, 11, 8, 12, "minecraft:quartz_block", 0x333333));
        return new TileVisuals.Visual(block, parts, null);
    }
}
