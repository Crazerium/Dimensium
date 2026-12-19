/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.pipeline.BlockMap;
import github.thehighcruw.dimensium.editor.pipeline.PipelineContext;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampScatter.StampInstance;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaMirror;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;

@SideOnly(Side.CLIENT)
public final class StampBrushInput implements BrushInput {

    public static final StampBrushInput INSTANCE = new StampBrushInput();

    /** Live preview, updated during drag. Read by SelectionRenderer. */
    public ChangeProposal dragPreview = null;

    private final Set<Long> strokeSet = new HashSet<>();
    private final List<Vec3DInt> strokePositions = new ArrayList<>();

    private StampBrushInput() {}

    @Override
    public boolean usesDragLoop() {
        return true;
    }

    @Override
    public void onBrushDragStart(Minecraft mc, MovingObjectPosition mop) {
        strokeSet.clear();
        strokePositions.clear();
        collectBrushPositions(Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ));
        rebuildPreview();
    }

    @Override
    public boolean onBrushHeld(Minecraft mc, MovingObjectPosition mop) {
        collectBrushPositions(Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ));
        rebuildPreview();
        return true;
    }

    @Override
    public void onBrushRelease(Minecraft mc) {
        dragPreview = null;
        StampToolState state = StampToolState.INSTANCE;
        if (state.blueprints.isEmpty() || strokePositions.isEmpty()) {
            strokeSet.clear();
            strokePositions.clear();
            return;
        }
        List<StampInstance> instances = StampScatter.scatter(strokePositions, state, state.toolSeed);
        strokeSet.clear();
        strokePositions.clear();
        if (instances.isEmpty()) return;
        List<int[]> ops = buildOps(instances, state, true);
        if (!ops.isEmpty()) BlockSender.sendChunked(ops, "Stamp");
    }

    private void collectBrushPositions(Vec3DInt center) {
        BrushState bs = BrushState.INSTANCE;
        BrushUtil.forBrush(bs, offset -> {
            if (offset.y() != 0) return;
            Vec3DInt pos = center.plus(offset.x(), 0, offset.z());
            long key = ChangeProposal.packKey(pos.x(), 0, pos.z());
            if (strokeSet.add(key)) strokePositions.add(pos);
        });
    }

    private void rebuildPreview() {
        StampToolState state = StampToolState.INSTANCE;
        if (state.blueprints.isEmpty() || strokePositions.isEmpty()) {
            dragPreview = null;
            return;
        }
        List<StampInstance> instances = StampScatter.scatter(strokePositions, state, state.toolSeed);
        if (instances.isEmpty()) {
            dragPreview = null;
            return;
        }
        ChangeProposal p = ChangeProposal.forPreview();
        List<int[]> ops = buildOps(instances, state, false);
        for (int[] op : ops) {
            long key = ChangeProposal.packKey(Vec3DInt.from(op[0], op[1], op[2]));
            p.proposed.put(key, new int[] {op[3], op[4]});
        }
        dragPreview = p;
    }

    private List<int[]> buildOps(List<StampInstance> instances, StampToolState state, boolean placing) {
        List<int[]> ops = new ArrayList<>();
        for (StampInstance inst : instances) {
            StampEntry entry = state.blueprints.get(inst.entryIdx);

            if (entry.isPipeline()) {
                PipelineContext context = new PipelineContext(inst.anchor, inst.locationSeed);
                BlockMap blockMap = entry.pipeline.execute(context);
                int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
                if (inst.flipY) {
                    for (long key : blockMap.entries().keySet()) {
                        int y = BlockMap.unpackKey(key).y();
                        minY = Math.min(minY, y);
                        maxY = Math.max(maxY, y);
                    }
                }
                for (Map.Entry<Long, int[]> e : blockMap.entries().entrySet()) {
                    Vec3DInt worldPos = BlockMap.unpackKey(e.getKey());
                    if (inst.flipY) worldPos = Vec3DInt.from(worldPos.x(), minY + maxY - worldPos.y(), worldPos.z());
                    if (!ChangeProposal.withinSelection(worldPos)) continue;
                    if (state.keepExisting) {
                        Block existing = WorldUtils.getBlock(worldPos);
                        if (existing != null && existing != Blocks.air) continue;
                    }
                    int id = e.getValue()[0], meta = e.getValue()[1];
                    if (inst.flipY) meta = BlockMetaMirror.mirrorY(Block.getBlockById(id), meta);
                    ops.add(worldPos.toBlockOp(id, meta));
                }
                continue;
            }

            List<ClipboardBlock> offsets = entry.blueprint.offsets();
            Vec3DInt dim = entry.blueprint.clipDim();

            boolean rotated = inst.yaw != 0f;
            Mat3DFloat R = rotated ? ShapeMath.buildRotationMatrix(0f, inst.yaw, 0f) : null;
            Vec3DFloat center = dim.toFloat().divide(2f);
            int transform = -1;
            int first = 0;

            for (ClipboardBlock o : offsets) {
                int lx = o.offset().x(), ly = o.offset().y(), lz = o.offset().z();

                if (inst.flipX) lx = (dim.x() - 1) - lx;
                if (inst.flipY) ly = (dim.y() - 1) - ly;
                if (inst.flipZ) lz = (dim.z() - 1) - lz;

                Vec3DInt worldPos;
                if (rotated) {
                    Vec3DFloat local = Vec3DFloat.from(lx, ly, lz).plus(0.5f).minus(center);
                    worldPos = inst.anchor.plus(Vec3DInt.floor(R.mul(local).plus(center)));
                } else {
                    worldPos = inst.anchor.plus(lx, ly, lz);
                }

                if (!ChangeProposal.withinSelection(worldPos)) continue;
                if (state.keepExisting) {
                    Block existing = WorldUtils.getBlock(worldPos);
                    if (existing != null && existing != Blocks.air) continue;
                }

                Block blk = Block.getBlockFromName(o.registryName());
                if (blk == null) continue;
                if (o.snapshot() != 0) {
                    if (!placing) {
                        ops.add(worldPos.toBlockOp(Block.getIdFromBlock(blk), o.meta()));
                        continue;
                    }
                    if (transform < 0)
                        transform = TileTransform.encode(
                                R, Vec3DFloat.from(inst.flipX ? -1 : 1, inst.flipY ? -1 : 1, inst.flipZ ? -1 : 1));
                    if (transform >= 48) {
                        StatusBar.INSTANCE.showMessage("dimensium.clipboard.special_transform");
                        return java.util.Collections.emptyList();
                    }
                    if (first == 0) first = entry.blueprint.firstHandle();
                    if (first <= 0) {
                        StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
                        return java.util.Collections.emptyList();
                    }
                    ops.add(new int[] {
                        worldPos.x(),
                        worldPos.y(),
                        worldPos.z(),
                        Block.getIdFromBlock(blk),
                        o.meta(),
                        first + o.snapshot() - 1,
                        transform
                    });
                    continue;
                }
                int meta = o.meta();
                if (inst.flipX) meta = BlockMetaMirror.mirrorX(blk, meta);
                if (inst.flipY) meta = BlockMetaMirror.mirrorY(blk, meta);
                if (inst.flipZ) meta = BlockMetaMirror.mirrorZ(blk, meta);
                if (rotated) meta = BlockMetaRotator.rotate(blk, meta, R);
                ops.add(worldPos.toBlockOp(Block.getIdFromBlock(blk), meta));
            }
        }
        return ops;
    }
}
