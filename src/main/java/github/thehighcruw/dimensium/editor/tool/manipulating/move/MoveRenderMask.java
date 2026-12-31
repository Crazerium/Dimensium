/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;

/** Immutable after publication, including on Angelica mesh workers. No world writes. */
public final class MoveRenderMask {

    private static volatile MoveRenderMask current;
    private final Set<Long> blocks;
    private final Set<Long> sections = new HashSet<>();
    private final int minX, minY, minZ, maxX, maxY, maxZ;

    MoveRenderMask(Set<Long> source) {
        blocks = source;
        var bounds = SelectionState.computeBounds(source);
        minX = bounds.minimum().x();
        minY = bounds.minimum().y();
        minZ = bounds.minimum().z();
        maxX = bounds.maximum().x();
        maxY = bounds.maximum().y();
        maxZ = bounds.maximum().z();
        for (long key : source) {
            var p = SelectionState.unpack(key);
            sections.add(SelectionState.pack(Vec3DInt.from(p.x() & ~15, p.y() & ~15, p.z() & ~15)));
        }
    }

    boolean hidden(int x, int y, int z) {
        return x >= minX
                && x <= maxX
                && y >= minY
                && y <= maxY
                && z >= minZ
                && z <= maxZ
                && blocks.contains(SelectionState.pack(Vec3DInt.from(x, y, z)));
    }

    public static void render(Object renderer, Object value, double x, double y, double z, float partial) {
        var tile = (net.minecraft.tileentity.TileEntity) value;
        var mask = current;
        var world = tile.getWorldObj();
        if (mask != null
                && world != null
                && world == Minecraft.getMinecraft().theWorld
                && mask.hidden(tile.xCoord, tile.yCoord, tile.zCoord)
                && world.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile) return;
        ((net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer) renderer)
                .renderTileEntityAt(tile, x, y, z, partial);
    }

    public static Object filter(Object block, int x, int y, int z) {
        var mask = current;
        return mask != null && mask.hidden(x, y, z) ? Blocks.air : block;
    }

    public static boolean visibleFace(boolean visible, int x, int y, int z) {
        if (visible) return true;
        var mask = current;
        return mask != null && mask.hidden(x, y, z);
    }

    static void publish(Set<Long> source) {
        var before = current;
        if (before == null ? source == null : before.blocks == source) return;
        var after = source == null || source.isEmpty() ? null : new MoveRenderMask(source);
        current = after;
        if (before != null) before.refresh();
        if (after != null) after.refresh();
    }

    private void refresh() {
        var world = Minecraft.getMinecraft().theWorld;
        if (world == null) return;
        for (long section : sections) {
            var p = SelectionState.unpack(section);
            if (world.blockExists(p.x(), p.y(), p.z()))
                world.markBlockRangeForRenderUpdate(
                        p.x() - 1,
                        Math.max(0, p.y() - 1),
                        p.z() - 1,
                        p.x() + 16,
                        Math.min(255, p.y() + 16),
                        p.z() + 16);
        }
    }
}
