/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import com.github.bsideup.jabel.Desugar;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.tool.manipulating.extrude.ExtrudeToolState;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

@SideOnly(Side.CLIENT)
public class ExtrudeHelper {

    public static final ExtrudeHelper INSTANCE = new ExtrudeHelper();

    private List<Vec3DInt> face;
    private Vec3DInt heldStart;

    public Vec3DInt hoverOrigin() {
        return holding() ? heldStart : lastExtrudePos;
    }

    public Vec3DInt hoverNormal() {
        return holding() ? direction : sideToOutwardDir(lastExtrudeSide);
    }

    public boolean outward() {
        return holding() ? expanding : ExtrudeToolState.INSTANCE.extrudeMode == ExtrudeToolState.ExtrudeMode.EXPAND;
    }

    private World heldWorld;
    private Block material;
    private int metadata;
    private Vec3DInt direction;
    private boolean expanding, displace;
    private int layers, ticks;
    private boolean releasePending;
    private String action;

    public boolean holding() {
        return face != null;
    }

    public int layers() {
        return layers;
    }

    /** Freeze both the connected face and its normal until the button is released. */
    public void beginHold(World world, Vec3DInt start, int side) {
        cancelHold();
        if (EditorWork.active()) return;
        ExtrudeToolState s = ExtrudeToolState.INSTANCE;
        material = WorldUtils.getBlock(world, start);
        if (material == null || material == Blocks.air) return;
        metadata = WorldUtils.getBlockMetadata(world, start);
        heldStart = start;
        direction = sideToOutwardDir(side);
        face = floodFillFace(world, start, direction, material, metadata, s.extrudeLimit, s.extrudeCorners);
        heldWorld = world;
        expanding = s.extrudeMode == ExtrudeToolState.ExtrudeMode.EXPAND;
        displace = s.extrudeDisplace;
        action = StatCollector.translateToLocal("dimensium.action.extrude") + " ("
                + StatCollector.translateToLocal(s.extrudeMode.label)
                + ")";
        ticks = 0;
        releasePending = false;
        layers = Math.max(1, s.extrudeCount);
        updateHoldPreview();
    }

    // Client tick START may see the button up before the GUI consumes its release event.
    public void checkRelease() {
        if (!holding()) return;
        if (releasePending) cancelHold();
        else releasePending = true;
    }

    public void tickHold() {
        releasePending = false;
        if (!holding()) return;
        if (heldWorld != Minecraft.getMinecraft().theWorld || KeyHandler.isKeyboardCaptured()) {
            cancelHold();
            return;
        }
        // Allow a normal click before growing the preview, then extend every three client ticks.
        if (atLimit()) return;
        if (++ticks < 8 || (ticks - 8) % 3 != 0) return;
        if (!face.isEmpty() && direction.y() != 0) {
            int next = face.get(0).y() + direction.y() * (expanding ? layers + 1 : -layers);
            if (next < 0 || next > 255) return;
        }
        layers++;
        updateHoldPreview();
    }

    public boolean atLimit() {
        return holding() && (long) face.size() * (layers + 1) > DimensiumConfig.maxExtrudeBlocks;
    }

    private void updateHoldPreview() {
        int maxPreview = DimensiumConfig.maxGhostBlocks;
        int limit = Math.min(face.size(), Math.max(1, maxPreview / layers));
        BuilderToolState.INSTANCE.extrudePreview = ChangeProposal.fromBlockList(buildExtrudeOps(
                heldWorld, expanding, layers, displace, face.subList(0, limit), direction, material, metadata));
    }

    public void release() {
        if (!holding()) return;
        try {
            if (heldWorld != Minecraft.getMinecraft().theWorld) return;
            Extrusion stroke = new Extrusion(
                    heldWorld, expanding, layers, displace, face, direction, Block.getIdFromBlock(material), metadata);
            EditorWork.place(stroke.size(), stroke::operation, action);
        } finally {
            cancelHold();
        }
    }

    public void cancelHold() {
        if (!holding()) return;
        face = null;
        heldWorld = null;
        BuilderToolState.INSTANCE.extrudePreview = null;
        resetExtrudeDedup();
    }

    public static void applyExtrudeAt(World world, Vec3DInt target, int sideHit) {
        Vec3DInt dir = sideToOutwardDir(sideHit);

        Block targetBlock = WorldUtils.getBlock(world, target);
        int targetMeta = WorldUtils.getBlockMetadata(world, target);
        if (targetBlock == Blocks.air) return;

        ExtrudeToolState s = ExtrudeToolState.INSTANCE;
        boolean expand = s.extrudeMode == ExtrudeToolState.ExtrudeMode.EXPAND;
        int count = Math.max(1, s.extrudeCount);

        List<Vec3DInt> connected =
                floodFillFace(world, target, dir, targetBlock, targetMeta, s.extrudeLimit, s.extrudeCorners);

        List<int[]> ops =
                buildExtrudeOps(world, expand, count, s.extrudeDisplace, connected, dir, targetBlock, targetMeta);

        if (!ops.isEmpty())
            BlockSender.sendChunked(
                    ops,
                    StatCollector.translateToLocal("dimensium.action.extrude") + " ("
                            + StatCollector.translateToLocal(s.extrudeMode.label)
                            + ")");
    }

    public static List<Vec3DInt> floodFillFace(
            World world, Vec3DInt start, Vec3DInt outDir, Block matchBlock, int matchMeta, int limit, boolean corners) {
        Vec3DInt[] perp = perpAxes(outDir);

        Set<Long> visited = new HashSet<>();
        Queue<Vec3DInt> queue = new LinkedList<>();
        List<Vec3DInt> result = new ArrayList<>();

        queue.add(start);
        visited.add(extrudeKey(start));

        Vec3DInt[] steps = corners ? diagonalSteps(perp) : orthogonalSteps(perp);
        while (!queue.isEmpty() && result.size() < limit) {
            Vec3DInt cur = queue.poll();
            result.add(cur);

            for (Vec3DInt step : steps) {
                Vec3DInt next = cur.plus(step);
                long k = extrudeKey(next);
                if (visited.contains(k)) continue;
                visited.add(k);
                Vec3DInt nextFace = next.plus(outDir);
                if (WorldUtils.getBlock(world, next) == matchBlock
                        && WorldUtils.getBlockMetadata(world, next) == matchMeta
                        && WorldUtils.getBlock(world, nextFace) == Blocks.air) {
                    queue.add(next);
                }
            }
        }

        return result;
    }

    private static Vec3DInt[] orthogonalSteps(Vec3DInt[] perp) {
        return new Vec3DInt[] {perp[0], perp[0].negate(), perp[1], perp[1].negate()};
    }

    private static Vec3DInt[] diagonalSteps(Vec3DInt[] perp) {
        Vec3DInt[] ortho = orthogonalSteps(perp);
        return new Vec3DInt[] {
            ortho[0],
            ortho[1],
            ortho[2],
            ortho[3],
            perp[0].plus(perp[1]),
            perp[0].minus(perp[1]),
            perp[0].negate().plus(perp[1]),
            perp[0].negate().minus(perp[1])
        };
    }

    /** Returns ops as List of {x, y, z, blockId, meta}. blockId=0 means erase. */
    private static List<int[]> buildExtrudeOps(
            World world,
            boolean expand,
            int count,
            boolean displace,
            List<Vec3DInt> connected,
            Vec3DInt dir,
            Block targetBlock,
            int targetMeta) {
        Extrusion stroke = new Extrusion(
                world, expand, count, displace, connected, dir, Block.getIdFromBlock(targetBlock), targetMeta);
        List<int[]> ops = new ArrayList<>();
        for (int i = 0; i < stroke.size(); i++) {
            int[] op = stroke.operation(i);
            if (op != null) ops.add(op);
        }
        return ops;
    }

    /** The preview and the cancellable release use the same layer and displacement rules. */
    @Desugar
    private record Extrusion(
            World world,
            boolean expand,
            int layers,
            boolean displace,
            List<Vec3DInt> face,
            Vec3DInt normal,
            int id,
            int meta) {

        int size() {
            return face.size() * (layers + (!expand && displace ? 1 : 0));
        }

        int[] operation(int index) {
            Vec3DInt source = face.get(index % face.size());
            int layer = index / face.size();
            Vec3DInt target = source.plus(normal.times(expand ? layer + 1 : -layer));
            if (target.y() < 0 || target.y() > 255) return null;
            boolean air = WorldUtils.getBlock(world, target) == Blocks.air;
            if (expand) return air ? target.toBlockOp(id, meta) : null;
            if (layer < layers) return air ? null : target.toBlockOp(0, 0);
            return air && WorldUtils.getBlock(world, target.plus(normal)) != Blocks.air
                    ? target.toBlockOp(id, meta)
                    : null;
        }
    }

    public static Vec3DInt sideToOutwardDir(int side) {
        return switch (side) {
            case 0 -> Vec3DInt.from(0, -1, 0);
            case 1 -> Vec3DInt.from(0, 1, 0);
            case 2 -> Vec3DInt.from(0, 0, -1);
            case 3 -> Vec3DInt.from(0, 0, 1);
            case 4 -> Vec3DInt.from(-1, 0, 0);
            case 5 -> Vec3DInt.from(1, 0, 0);
            default -> throw new RuntimeException("Unknown side: " + side);
        };
    }

    public static Vec3DInt[] perpAxes(Vec3DInt dir) {
        if (dir.y() != 0) return new Vec3DInt[] {Vec3DInt.from(1, 0, 0), Vec3DInt.from(0, 0, 1)};
        if (dir.z() != 0) return new Vec3DInt[] {Vec3DInt.from(1, 0, 0), Vec3DInt.from(0, 1, 0)};
        return new Vec3DInt[] {Vec3DInt.from(0, 1, 0), Vec3DInt.from(0, 0, 1)};
    }

    public static long extrudeKey(Vec3DInt v) {
        return ChangeProposal.packKey(v);
    }

    private Vec3DInt lastExtrudePos = null;
    private int lastExtrudeSide = -1;

    public void resetExtrudeDedup() {
        lastExtrudePos = null;
    }

    /** Builds the extrude preview proposal for the block under the cursor. Called each render frame. */
    public void buildExtrudeProposal(Minecraft mc) {
        if (holding()) return;
        MovingObjectPosition mop = RenderUtils.raycastAtCursor();

        BuilderToolState bts = BuilderToolState.INSTANCE;
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            bts.extrudePreview = null;
            lastExtrudePos = null;
            return;
        }

        Vec3DInt mopPos = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        if (mopPos.equals(lastExtrudePos) && mop.sideHit == lastExtrudeSide) return;
        lastExtrudePos = mopPos;
        lastExtrudeSide = mop.sideHit;

        Vec3DInt target = mopPos;
        Vec3DInt dir = sideToOutwardDir(mop.sideHit);
        Block targetBlock = WorldUtils.getBlock(mc.theWorld, target);
        if (targetBlock == Blocks.air) {
            bts.extrudePreview = null;
            return;
        }
        int targetMeta = WorldUtils.getBlockMetadata(mc.theWorld, target);

        ExtrudeToolState s = ExtrudeToolState.INSTANCE;
        int count = Math.max(1, s.extrudeCount);
        boolean expand = s.extrudeMode == ExtrudeToolState.ExtrudeMode.EXPAND;

        List<Vec3DInt> connected = floodFillFace(
                mc.theWorld, target, dir, targetBlock, targetMeta, Math.min(s.extrudeLimit, 4096), s.extrudeCorners);

        ChangeProposal p = ChangeProposal.forPreview();
        for (int[] op : buildExtrudeOps(
                mc.theWorld, expand, count, s.extrudeDisplace, connected, dir, targetBlock, targetMeta)) {
            Vec3DInt opPos = Vec3DInt.from(op[0], op[1], op[2]);
            if (op[3] == 0) {
                p.proposed.put(ChangeProposal.packKey(opPos), new int[] {0, 0});
            } else {
                p.proposed.put(ChangeProposal.packKey(opPos), new int[] {op[3], op[4]});
            }
        }

        bts.extrudePreview = p;
    }
}
