/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintMaterials;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.pipeline.BlockMap;
import github.thehighcruw.dimensium.editor.pipeline.PipelineContext;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.creating.path.StampVoxels;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampScatter.StampInstance;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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

    public final StampHistory history = new StampHistory();
    private final java.util.LinkedHashSet<Vec3DInt> centers = new java.util.LinkedHashSet<>();
    private boolean committedWhileDown;
    private boolean restored;
    private long revision;

    public boolean hasStroke() {
        return restored || !strokePositions.isEmpty();
    }

    public long revision() {
        return revision;
    }

    public void leaveTool() {
        if (!cancelRestored()) {
            revision++;
            history.clear();
            centers.clear();
            strokePositions.clear();
            strokeSet.clear();
            dragPreview = null;
        }
        committedWhileDown = false;
    }

    void rememberOptions() {
        if (history.remember(StampToolState.INSTANCE, BrushState.INSTANCE) && restored) redraw();
    }

    public boolean step(boolean forward) {
        if (!history.step(forward, StampToolState.INSTANCE, BrushState.INSTANCE)) return false;
        if (restored) redraw();
        return true;
    }

    private void redraw() {
        strokeSet.clear();
        strokePositions.clear();
        dragPreview = null;
        if (centers.isEmpty()) return;
        if (!StampToolState.INSTANCE.scatter) {
            strokePositions.add(centers.iterator().next());
        } else {
            long diameter = 2L * BrushState.INSTANCE.brushRadius + 1;
            if (diameter * diameter * centers.size() > 4_000_000L) {
                StatusBar.INSTANCE.showMessage("dimensium.stamp.redraw_limit");
                return;
            }
            for (var point : centers) collectBrushPositions(point);
        }
        rebuildPreview();
    }

    public boolean cancelRestored() {
        if (!restored) return false;
        history.clear();
        centers.clear();
        revision++;
        strokeSet.clear();
        strokePositions.clear();
        dragPreview = null;
        restored = false;
        return true;
    }

    private Runnable restoreAction() {
        var positions = new ArrayList<>(strokePositions);
        history.remember(StampToolState.INSTANCE, BrushState.INSTANCE);
        var saved = history.copy();
        var path = new ArrayList<>(centers);
        return () -> {
            revision++;
            restored = true;
            committedWhileDown = false;
            history.restore(saved, StampToolState.INSTANCE, BrushState.INSTANCE);
            centers.clear();
            centers.addAll(path);
            strokeSet.clear();
            strokePositions.clear();
            strokePositions.addAll(positions);
            rebuildPreview();
        };
    }

    private StampBrushInput() {}

    @Override
    public boolean usesDragLoop() {
        return true;
    }

    @Override
    public void onBrushDragStart(Minecraft mc, MovingObjectPosition mop) {
        revision++;
        restored = false;
        committedWhileDown = false;
        strokeSet.clear();
        strokePositions.clear();
        history.remember(StampToolState.INSTANCE, BrushState.INSTANCE);
        centers.clear();
        var point = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        centers.add(point);
        collectBrushPositions(point);
        rebuildPreview();
    }

    @Override
    public boolean onBrushHeld(Minecraft mc, MovingObjectPosition mop) {
        if (committedWhileDown || !StampToolState.INSTANCE.scatter) return true;
        var point = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        if (!centers.add(point)) return true;
        int previous = strokePositions.size();
        collectBrushPositions(point);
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
        Runnable restore = restoreAction();
        history.clear();
        centers.clear();
        revision++;
        restored = false;
        dragPreview = null;
        StampToolState state = StampToolState.INSTANCE;
        List<StampInstance> instances = StampScatter.scatter(strokePositions, state, state.toolSeed);
        strokeSet.clear();
        strokePositions.clear();
        if (instances.isEmpty()) return true;
        var usage = new BlueprintUsage.Batch();
        List<int[]> ops = buildOps(instances, state, true, usage);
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
                var accepted = usage.accepted(rows, DimensiumConfig.countStampOnce);
                BlockSender.sendPlacement(rows, "Stamp", (tx, ok) -> {
                    if (ok)
                        github.thehighcruw.dimensium.editor.history.ClientEditHistory.INSTANCE.rememberDraft(
                                tx, restore, github.thehighcruw.dimensium.editor.tool.Tool.STAMP);
                    if (ok) accepted.run();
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
        dragPreview = ChangeProposal.fromBlockList(buildOps(instances, state, false, null));
    }

    static boolean mergeInstance(
            java.util.Map<Long, int[]> output,
            java.util.Map<Long, int[]> candidate,
            boolean separate,
            StampVoxels.Budget budget) {
        if (budget.conflicted()) return false;
        int added = candidate.size();
        for (var entry : candidate.entrySet()) {
            var old = output.get(entry.getKey());
            if (old == null) continue;
            if (separate || savedTile(old) || savedTile(entry.getValue())) return false;
            added--;
        }
        budget.commit(added);
        output.putAll(candidate);
        return true;
    }

    private static boolean savedTile(int[] row) {
        return row.length > 5 && (row.length == 6 || !TileMaterial.generated(row[6]));
    }

    private List<int[]> buildOps(
            List<StampInstance> instances, StampToolState state, boolean placing, BlueprintUsage.Batch usage) {
        var budget = new StampVoxels.Budget();
        var ops = new java.util.LinkedHashMap<Long, int[]>();
        int group = 0;
        var resolved = new java.util.IdentityHashMap<StampEntry, List<ClipboardBlock>>();
        try {
            for (var inst : instances) {
                var entry = state.blueprints.get(inst.entryIdx);
                int index = ++group;
                var options = inst.transform;
                var rotation = options.rotation();
                var scale = options.scale()
                        .times(Vec3DFloat.from(inst.flipX ? -1 : 1, inst.flipY ? -1 : 1, inst.flipZ ? -1 : 1));
                budget.beginInstance();
                var candidate = new java.util.LinkedHashMap<Long, int[]>();
                java.util.function.BiConsumer<Vec3DInt, int[]> emit = (pos, material) -> {
                    if (pos.y() < 0 || pos.y() > 255 || !ChangeProposal.withinSelection(pos)) return;
                    long key = ChangeProposal.packKey(pos);
                    var old = candidate.get(key);
                    if (budget.accepts(old != null && savedTile(old), StampVoxels.snapshot(material)))
                        candidate.put(key, TileMaterial.operation(pos, material));
                };
                if (entry.isPipeline()) {
                    var context = new PipelineContext(inst.anchor, inst.locationSeed, index);
                    var map = entry.pipeline.execute(context);
                    var copy = context.copyMaterials(null, 0);
                    int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                    if (inst.flipY)
                        for (long key : map.entries().keySet()) {
                            int y = BlockMap.unpackKey(key).y() - inst.anchor.y();
                            low = Math.min(low, y);
                            high = Math.max(high, y);
                        }
                    var delta = inst.flipY
                            ? rotation.mul(Vec3DFloat.from(
                                    0, (low + high) * options.scale().y(), 0))
                            : Vec3DFloat.ZERO;
                    var sampler = new StampVoxels(budget, inst.anchor, delta.plus(options.shift()), rotation, scale);
                    for (var item : map.entries().entrySet()) {
                        var local = BlockMap.unpackKey(item.getKey())
                                .minus(inst.anchor)
                                .toFloat();
                        var data = StampVoxels.orient(copy.apply(item.getValue()), rotation, scale);
                        sampler.cell(local, StampVoxels.snapshot(data), pos -> emit.accept(pos, data));
                    }
                    group = context.lastGroup();
                } else {
                    var offsets = resolved.computeIfAbsent(
                            entry, e -> BlueprintMaterials.resolve(e.blueprint.placementOffsets(), state.allowPartial));
                    if (offsets == null) {
                        if (placing) StatusBar.INSTANCE.showMessage("dimensium.stamp.missing");
                        return java.util.Collections.emptyList();
                    }
                    var center = entry.blueprint.clipDim().minus(1).toFloat().times(.5f);
                    var sampler = new StampVoxels(budget, inst.anchor, center.plus(options.shift()), rotation, scale);
                    for (var o : offsets) {
                        Block blk = Block.getBlockFromName(o.registryName());
                        if (blk == null) continue;
                        var material = StampVoxels.orient(o.blockData(Block.getIdFromBlock(blk)), rotation, scale);
                        boolean tile = o.handle() != 0;
                        var data = tile ? java.util.Arrays.copyOf(material, 5) : material;
                        if (tile) data[4] = index;
                        sampler.cell(o.offset().toFloat().minus(center), tile, pos -> emit.accept(pos, data));
                    }
                }
                if (!mergeInstance(ops, candidate, state.scatter && state.minSpacingPct >= 1f, budget)) continue;
                if (usage != null && !entry.isPipeline()) {
                    usage.begin(index, entry.usageName);
                    for (long key : candidate.keySet()) usage.mark(index, key);
                }
            }
            if (placing && budget.skipped() > 0)
                StatusBar.INSTANCE.showMessage("dimensium.stamp.overlap", budget.skipped());
        } catch (StampVoxels.Limit failure) {
            if (placing) StatusBar.INSTANCE.showMessage("dimensium.stamp.limit", DimensiumConfig.maxStampBlocks);
            return java.util.Collections.emptyList();
        }
        if (!placing && state.keepExisting) {
            ops.values().removeIf(op -> {
                Block existing = WorldUtils.getBlock(Vec3DInt.from(op[0], op[1], op[2]));
                return existing != null && existing != Blocks.air;
            });
        }
        return new ArrayList<>(ops.values());
    }
}
