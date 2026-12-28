/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockPane;
import net.minecraft.block.BlockStairs;
import net.minecraftforge.common.util.ForgeDirection;

/** Shape queries must see neighbors from this preview, never the live blocks underneath it. */
public final class PreviewShapes {

    private PreviewShapes() {}

    public static List<TileVisuals.Box> parts(ChangeProposal proposal, Block block, int meta, Vec3DInt p) {
        if (block == null) return null;
        var world = new GhostBlockAccess(proposal.proposed);
        int x = p.x(), y = p.y(), z = p.z();
        var boxes = new ArrayList<TileVisuals.Box>();
        if (block instanceof BlockStairs) {
            boolean top = (meta & 4) != 0;
            boxes.add(box(0, top ? 8 : 0, 0, 16, top ? 16 : 8, 16));
            int face = meta & 3;
            int[] dx = {1, -1, 0, 0}, dz = {0, 0, 1, -1};
            int outer = -1, inner = -1;
            for (int sign : new int[] {1, -1}) {
                int a = x + dx[face] * sign, c = z + dz[face] * sign;
                if (!(world.getBlock(a, y, c) instanceof BlockStairs)) continue;
                int other = world.getBlockMetadata(a, y, c);
                if (((other ^ meta) & 6) != 2) continue;
                int side = other & 3;
                a = x - dx[side] * sign;
                c = z - dz[side] * sign;
                if (world.getBlock(a, y, c) instanceof BlockStairs && world.getBlockMetadata(a, y, c) == meta) continue;
                if (sign == 1) {
                    outer = side;
                    break;
                }
                inner = side;
            }
            for (int i = 0; i < 2; i++)
                for (int j = 0; j < 2; j++) {
                    boolean step = half(face, i, j);
                    if ((step && (outer < 0 || half(outer, i, j))) || inner >= 0 && half(inner, i, j))
                        boxes.add(box(i * 8, top ? 0 : 8, j * 8, i * 8 + 8, top ? 8 : 16, j * 8 + 8));
                }
        } else if (block instanceof BlockPane pane) {
            boolean[] joins = new boolean[6];
            boolean any = false;
            for (int i = 2; i < 6; i++) {
                var d = ForgeDirection.getOrientation(i);
                joins[i] = pane.canPaneConnectTo(world, x + d.offsetX, y, z + d.offsetZ, d.getOpposite());
                any |= joins[i];
            }
            if (!any || joins[4] || joins[5])
                boxes.add(box(!any || joins[4] ? 0 : 7, 0, 7, !any || joins[5] ? 16 : 9, 16, 9));
            if (!any || joins[2] || joins[3])
                boxes.add(box(7, 0, !any || joins[2] ? 0 : 7, 9, 16, !any || joins[3] ? 16 : 9));
        } else if (block instanceof BlockFence fence) {
            boxes.add(box(6, 0, 6, 10, 16, 10));
            for (int i = 2; i < 6; i++) {
                var d = ForgeDirection.getOrientation(i);
                if (!fence.canConnectFenceTo(world, x + d.offsetX, y, z + d.offsetZ)) continue;
                for (int h : new int[] {6, 12})
                    boxes.add(box(i == 4 ? 0 : 7, h, i == 2 ? 0 : 7, i == 5 ? 16 : 9, h + 3, i == 3 ? 16 : 9));
            }
        } else {
            if (block.isOpaqueCube() || block.hasTileEntity(meta)) return null;
            float ax = (float) block.getBlockBoundsMinX(),
                    ay = (float) block.getBlockBoundsMinY(),
                    az = (float) block.getBlockBoundsMinZ();
            float bx = (float) block.getBlockBoundsMaxX(),
                    by = (float) block.getBlockBoundsMaxY(),
                    bz = (float) block.getBlockBoundsMaxZ();
            try {
                block.setBlockBoundsBasedOnState(world, x, y, z);
                boxes.add(box(
                        min(block.getBlockBoundsMinX()),
                        min(block.getBlockBoundsMinY()),
                        min(block.getBlockBoundsMinZ()),
                        max(block.getBlockBoundsMaxX()),
                        max(block.getBlockBoundsMaxY()),
                        max(block.getBlockBoundsMaxZ())));
            } finally {
                block.setBlockBounds(ax, ay, az, bx, by, bz);
            }
        }
        return boxes;
    }

    private static boolean half(int face, int x, int z) {
        return (face < 2 ? x : z) == 1 - (face & 1);
    }

    private static int min(double value) {
        return (int) Math.floor(16 * value);
    }

    private static int max(double value) {
        return (int) Math.ceil(16 * value);
    }

    private static TileVisuals.Box box(int x, int y, int z, int a, int b, int c) {
        return new TileVisuals.Box(x, y, z, a, b, c, "", 0, -1);
    }
}
