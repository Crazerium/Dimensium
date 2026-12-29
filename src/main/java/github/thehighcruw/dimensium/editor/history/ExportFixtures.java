/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;

/** Export stable poses for renderers which draw with their own animation system. */
final class ExportFixtures {

    private ExportFixtures() {}

    static TileVisuals.Visual describe(TileEntity tile) {
        String type = tile.getClass().getName();
        try {
            if (type.equals("net.malisis.doors.entity.GarageDoorTileEntity")) {
                var top = (TileEntity) tile.getClass().getMethod("getTopDoor").invoke(tile);
                if (top == null) top = tile;
                int distance = top.yCoord - tile.yCoord;
                if (distance < 0 || distance > 255) return null;
                boolean open =
                        Boolean.TRUE.equals(top.getClass().getMethod("isOpened").invoke(top));
                int direction =
                        (Integer) top.getClass().getMethod("getDirection").invoke(top);
                String name = Block.blockRegistry.getNameForObject(tile.getBlockType());
                int meta = tile.getBlockMetadata() & 7;
                return new TileVisuals.Visual(
                        name,
                        java.util.Collections.singletonList(
                                door(name, distance == 0 ? meta | 8 : meta, distance, direction, open)),
                        null);
            }
            if (type.startsWith("mods.railcraft.common.blocks.signals.TileSignal") && type.endsWith("Signal")) {
                var facing = (net.minecraftforge.common.util.ForgeDirection)
                        tile.getClass().getMethod("getFacing").invoke(tile);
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

    static TileVisuals.Box door(String block, int meta, int distance, int direction, boolean open) {
        int side = direction & 3;
        int d = distance * 16;
        int lo = open ? (side < 2 ? -d : d) : side < 2 ? 13 : 0;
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
