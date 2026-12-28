/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintMaterials;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.pipeline.BlockMap;
import github.thehighcruw.dimensium.editor.pipeline.PipelineContext;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampScatter.StampInstance;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.InputHandler;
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

    private boolean committedWhileDown;

    private StampBrushInput() {}

    @Override
    public boolean usesDragLoop() {
        return true;
    }

    @Override
    public void onBrushDragStart(Minecraft mc, MovingObjectPosition mop) {
        committedWhileDown = false;
        strokeSet.clear();
        strokePositions.clear();
        collectBrushPositions(Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ));
        rebuildPreview();
    }

    @Override
    public boolean onBrushHeld(Minecraft mc, MovingObjectPosition mop) {
        if (committedWhileDown || !StampToolState.INSTANCE.scatter) return true;
        int previous = strokePositions.size();
        collectBrushPositions(Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ));
        if (previous != strokePositions.size()) rebuildPreview();
        return true;
    }

    @Override
    public void onBrushRelease(Minecraft mc) {
        if (!committedWhileDown) finish(InputHandler.isCtrlDown());
        committedWhileDown = false;
    }

    public boolean confirmStroke() {
        if (!finish(true)) return false;
        committedWhileDown = true;
        return true;
    }

    private boolean finish(boolean approximate) {
        if (strokePositions.isEmpty()) return false;
        dragPreview = null;
        StampToolState state = StampToolState.INSTANCE;
        List<StampInstance> instances = StampScatter.scatter(strokePositions, state, state.toolSeed);
        strokeSet.clear();
        strokePositions.clear();
        if (instances.isEmpty()) return true;
        List<int[]> ops = buildOps(instances, state, true);
        if (!approximate
                && !DimensiumConfig.approximateTiles
                && ops.stream().anyMatch(TileTransform::requiresApproval)) {
            StatusBar.INSTANCE.showMessage("dimensium.stamp.approximate");
        } else if (!ops.isEmpty()) {
            var all = ChangeProposal.fromBlockList(ops).toOps();
            var entries = new ArrayList<>(state.blueprints);
            boolean partial = state.allowPartial;
            RemoteSelection.filterDestinations(all, state.keepExisting, rows -> {
                if (partial)
                    try {
                        for (var entry : entries)
                            if (!entry.isPipeline()) {
                                var groups = entry.blueprint.placementGroups();
                                if (groups != null) groups.keepComplete(rows);
                            }
                    } catch (java.io.IOException | IllegalArgumentException invalid) {
                        StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
                        return;
                    }
                if (rows.isEmpty()) {
                    StatusBar.INSTANCE.showMessage("dimensium.work.filtered");
                    return;
                }
                BlockSender.sendPlacement(rows, "Stamp", ok -> {
                    if (!ok) StatusBar.INSTANCE.showMessage("dimensium.stamp.missing");
                });
            });
        }
        return true;
    }

    private void collectBrushPositions(Vec3DInt center) {
        if (!StampToolState.INSTANCE.scatter) {
            strokePositions.add(center);
            return;
        }
        StampScatter.forLayer(BrushState.INSTANCE, offset -> {
            Vec3DInt pos = center.plus(offset);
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
        dragPreview = ChangeProposal.fromBlockList(buildOps(instances, state, false));
    }

    private List<int[]> buildOps(List<StampInstance> instances, StampToolState state, boolean placing) {
        List<int[]> ops = new ArrayList<>();
        int group = 0;
        var resolved = new java.util.IdentityHashMap<StampEntry, List<ClipboardBlock>>();
        for (StampInstance inst : instances) {
            group++;
            StampEntry entry = state.blueprints.get(inst.entryIdx);

            if (entry.isPipeline()) {
                PipelineContext context = new PipelineContext(inst.anchor, inst.locationSeed, group);
                BlockMap blockMap = entry.pipeline.execute(context);
                int flip = (inst.flipX ? 1 : 0) | (inst.flipY ? 2 : 0) | (inst.flipZ ? 4 : 0);
                var copy = context.copyMaterials(null, flip);
                var turn = inst.yaw == 0 ? null : ShapeMath.buildRotationMatrix(0f, inst.yaw, 0f);
                var rotate = context.copyMaterials(turn, 0);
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
                    var delta = worldPos.minus(inst.anchor);
                    if (inst.flipX || inst.flipZ)
                        delta = Vec3DInt.from(
                                inst.flipX ? -delta.x() : delta.x(), delta.y(), inst.flipZ ? -delta.z() : delta.z());
                    worldPos = inst.anchor.plus(
                            turn == null ? delta : turn.mul(delta.toFloat()).round());
                    if (worldPos.y() < 0 || worldPos.y() > 255 || !ChangeProposal.withinSelection(worldPos)) continue;
                    if (e.getValue().length > 2) {
                        if (placing || !state.keepExisting || WorldUtils.getBlock(worldPos) == Blocks.air)
                            ops.add(TileMaterial.operation(
                                    worldPos,
                                    turn == null ? copy.apply(e.getValue()) : rotate.apply(copy.apply(e.getValue()))));
                        continue;
                    }
                    if (!placing && state.keepExisting) {
                        Block existing = WorldUtils.getBlock(worldPos);
                        if (existing != null && existing != Blocks.air) continue;
                    }
                    int id = e.getValue()[0], meta = e.getValue()[1];
                    var material = Block.getBlockById(id);
                    if (inst.flipX) meta = BlockMetaMirror.mirrorX(material, meta);
                    if (inst.flipY) meta = BlockMetaMirror.mirrorY(material, meta);
                    if (inst.flipZ) meta = BlockMetaMirror.mirrorZ(material, meta);
                    if (turn != null) meta = BlockMetaRotator.rotateOrKeep(material, meta, turn);
                    ops.add(worldPos.toBlockOp(id, meta));
                }
                group = context.lastGroup();
                continue;
            }

            List<ClipboardBlock> offsets = resolved.computeIfAbsent(
                    entry, e -> BlueprintMaterials.resolve(e.blueprint.placementOffsets(), state.allowPartial));
            if (offsets == null) {
                if (placing) StatusBar.INSTANCE.showMessage("dimensium.stamp.missing");
                return java.util.Collections.emptyList();
            }
            Vec3DInt dim = entry.blueprint.clipDim();

            boolean rotated = inst.yaw != 0f;
            Mat3DFloat R = rotated ? ShapeMath.buildRotationMatrix(0f, inst.yaw, 0f) : null;
            Vec3DFloat center = dim.toFloat().divide(2f);
            int transform = -1;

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

                if (worldPos.y() < 0 || worldPos.y() > 255 || !ChangeProposal.withinSelection(worldPos)) continue;
                if (!placing && state.keepExisting) {
                    Block existing = WorldUtils.getBlock(worldPos);
                    if (existing != null && existing != Blocks.air) continue;
                }

                Block blk = Block.getBlockFromName(o.registryName());
                if (blk == null) continue;
                if (o.handle() != 0 || o.kind() != 0) {
                    if (transform < 0)
                        transform = TileTransform.stamp(
                                R, Vec3DFloat.from(inst.flipX ? -1 : 1, inst.flipY ? -1 : 1, inst.flipZ ? -1 : 1));
                    if (o.kind() != 0) {
                        ops.add(TileMaterial.operation(
                                worldPos,
                                TileMaterial.orientFixture(o.blockData(Block.getIdFromBlock(blk)), transform, blk)));
                        continue;
                    }
                    ops.add(new int[] {
                        worldPos.x(),
                        worldPos.y(),
                        worldPos.z(),
                        Block.getIdFromBlock(blk),
                        o.meta(),
                        o.handle(),
                        transform,
                        group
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
