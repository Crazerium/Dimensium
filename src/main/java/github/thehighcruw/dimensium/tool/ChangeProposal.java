/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.tool;

import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.tool.ActiveDragState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.window.BrushLimits;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.world.World;

/**
 * Accumulates block changes for a drag stroke before committing them to the server.
 *
 * While a drag is active ({@link #getActiveDrag()} != null), {@link #write} stores changes
 * here instead of writing to the world. The real world is never modified during the drag,
 * so every brush stroke within the same drag reads the original pre-drag world state.
 * On RMB release the caller flushes the proposal and sends it as a PacketBlockList.
 *
 * Server-side, activeDrag is always null, so write() falls through to world.setBlock().
 */
public class ChangeProposal {

    /** Position key → [blockId, meta]. Later writes to the same position overwrite earlier ones. */
    public final Map<Long, int[]> proposed;

    /** Mask snapshot taken at drag-start. Null means no mask is active. */
    private final ToolMask dragMask;

    private TileSources sources;

    private void requestTiles() {
        if (sources != null) sources.request();
    }

    public void copyFrom(World world, Vec3DInt target, Vec3DInt source, Block block, int meta) {
        if (!block.hasTileEntity(meta)) {
            stage(world, target, block, meta);
            return;
        }
        if (!allowsSource(world, source)) return;
        if (sources == null) sources = new TileSources();
        int[] material = sources.material(world, source, block, meta);
        if (material != null) stage(world, target, material);
    }

    private ChangeProposal(ToolMask mask) {
        this(mask, new HashMap<>());
    }

    private ChangeProposal(ToolMask mask, Map<Long, int[]> map) {
        this.dragMask = mask;
        proposed = map;
    }

    public ChangeProposal translated(Vec3DInt delta) {
        var moved = new ChangeProposal(dragMask, new TranslatedCells(proposed, delta.x(), delta.y(), delta.z()));
        if (wireCacheSize == proposed.size()) {
            moved.wireOrigin = wireOrigin.plus(delta);
            moved.cachedEdgeMask = cachedEdgeMask;
            moved.wireCacheSize = wireCacheSize;
        }
        return moved;
    }

    public Vec3DInt translationOffset() {
        return proposed instanceof TranslatedCells moved ? Vec3DInt.from(moved.dx, moved.dy, moved.dz) : Vec3DInt.ZERO;
    }

    public Object geometryKey() {
        return proposed instanceof TranslatedCells moved ? moved.source : proposed;
    }

    /** Silhouette edge mask cache. Recomputed when proposed.size() changes. */
    public HashMap<Long, Integer> cachedEdgeMask = null;

    public Vec3DInt wireOrigin = Vec3DInt.ZERO;
    public int wireCacheSize = -1;

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public static ChangeProposal getActiveDrag() {
        return ActiveDragState.INSTANCE.activeDrag;
    }

    public static void startDrag(ToolMask mask) {
        ActiveDragState.INSTANCE.activeDrag = new ChangeProposal(mask);
    }

    /** Create a proposal for preview/ghost rendering — no mask, never flushed to server. */
    public static ChangeProposal forPreview() {
        return new ChangeProposal(null);
    }

    public static ChangeProposal forPreview(ToolMask mask) {
        return new ChangeProposal(mask);
    }

    /** Build a preview proposal from [x,y,z,blockId,meta] rows. */
    public static ChangeProposal fromBlockList(List<int[]> blocks) {
        ChangeProposal p = forPreview();
        for (int[] b : blocks) {
            p.proposed.put(packKey(Vec3DInt.from(b[0], b[1], b[2])), java.util.Arrays.copyOfRange(b, 3, b.length));
        }
        return p;
    }

    public static void cancel() {
        ActiveDragState.INSTANCE.activeDrag = null;
    }

    /** Returns all entries in this proposal as [x, y, z, blockId, meta] rows. */
    public List<int[]> toOps() {
        return mapToOps(proposed);
    }

    /** Restore the coordinates without discarding the optional tile handle and transform. */
    public static int[] toOperation(long key, int[] data) {
        int[] op = new int[data.length + 3];
        op[0] = unpackX(key);
        op[1] = unpackY(key);
        op[2] = unpackZ(key);
        System.arraycopy(data, 0, op, 3, data.length);
        return op;
    }

    public static List<int[]> mapToOps(Map<Long, int[]> map) {
        List<int[]> ops = new ArrayList<>(map.size());
        for (Map.Entry<Long, int[]> e : map.entrySet()) {
            long key = e.getKey();
            ops.add(toOperation(key, e.getValue()));
        }
        return ops;
    }

    /** Clears activeDrag and returns all accumulated ops as [x, y, z, blockId, meta] rows. */
    public static boolean prepareLargeStroke(String action) {
        var drag = getActiveDrag();
        if (drag == null || drag.proposed.size() < 4096 || EditorWork.active()) return false;
        ActiveDragState.INSTANCE.activeDrag = null;
        drag.requestTiles();
        boolean restricted = BrushLimits.restricted() && SelectionState.INSTANCE.hasSelection();
        var selected = SelectionState.INSTANCE;
        var entries = drag.proposed.entrySet().iterator();
        long version = selected.renderVersion;
        EditorWork.place(
                drag.proposed.size(),
                ignored -> {
                    var entry = entries.next();
                    if (restricted
                            && (version != selected.renderVersion
                                    || !selected.getSelectedBlocks().contains(entry.getKey()))) return null;
                    return toOperation(entry.getKey(), entry.getValue());
                },
                action);
        return true;
    }

    public static List<int[]> flush() {
        ChangeProposal drag = ActiveDragState.INSTANCE.activeDrag;
        ActiveDragState.INSTANCE.activeDrag = null;
        if (drag == null) return new ArrayList<>();
        // Some tools add whole preview lists directly, bypassing stage().
        if (BrushLimits.restricted() && SelectionState.INSTANCE.hasSelection())
            drag.proposed.keySet().retainAll(SelectionState.INSTANCE.getSelectedBlocks());
        drag.requestTiles();
        return drag.toOps();
    }

    // ── Source mask ───────────────────────────────────────────────────────────

    /** Returns true if the coord passes the active drag's source mask, or if no source mask applies. */
    public static boolean testSource(World world, Vec3DInt coord) {
        ChangeProposal drag = ActiveDragState.INSTANCE.activeDrag;
        return drag == null || drag.allowsSource(world, coord);
    }

    public boolean allowsSource(World world, Vec3DInt coord) {
        return dragMask == null || !dragMask.getRole().appliesToSource() || dragMask.test(world, coord);
    }

    /** Returns true if the coord passes the active drag's destination mask, or if no destination mask applies. */
    public static boolean withinSelection(Vec3DInt coord) {
        SelectionState sel = SelectionState.INSTANCE;
        return !BrushLimits.restricted() || !sel.hasSelection() || sel.contains(coord);
    }

    public static boolean testDestination(World world, Vec3DInt coord) {
        if (!withinSelection(coord)) return false;
        ChangeProposal drag = ActiveDragState.INSTANCE.activeDrag;
        if (drag == null || drag.dragMask == null) return true;
        if (!drag.dragMask.getRole().appliesToDestination()) return true;
        return drag.dragMask.test(world, coord);
    }

    // ── Write interception ────────────────────────────────────────────────────

    /**
     * If a drag is active, records the change in the proposal (does NOT touch the world).
     * Otherwise, writes directly to the world (normal server-side path).
     */
    public static void write(World world, Vec3DInt coord, Block blk, int meta) {
        if (coord.y() < 0 || coord.y() >= world.getHeight()) return;
        ChangeProposal drag = ActiveDragState.INSTANCE.activeDrag;
        if (drag != null) {
            drag.stage(world, coord, blk, meta);
        } else if (withinSelection(coord)) {
            WorldUtils.setBlock(world, coord, blk, meta, 3);
        }
    }

    /** Always stage on this proposal, even if a drag was cancelled between work slices. */
    public void stage(World world, Vec3DInt coord, Block block, int meta) {
        stage(world, coord, new int[] {Block.getIdFromBlock(block), meta});
    }

    public void stage(World world, Vec3DInt coord, int[] material) {
        if (coord.y() < 0 || coord.y() >= world.getHeight()) return;
        if (!withinSelection(coord)) return;
        if (dragMask != null && dragMask.getRole().appliesToDestination() && !dragMask.test(world, coord)) return;
        proposed.put(packKey(coord), material);
    }

    // ── Position packing (same layout as ExtrudeHelper.extrudeKey) ───────────

    public static long packKey(int x, int y, int z) {
        return ((long) (x + 30000000)) << 34 | ((long) (y & 0xFF)) << 26 | (long) (z + 30000000);
    }

    public static long packKey(Vec3DInt v) {
        return packKey(v.x(), v.y(), v.z());
    }

    public static Vec3DInt unpackKey(long k) {
        return new Vec3DInt(unpackX(k), unpackY(k), unpackZ(k));
    }

    public static int unpackX(long k) {
        return (int) (k >> 34) - 30000000;
    }

    public static int unpackY(long k) {
        return (int) ((k >> 26) & 0xFF);
    }

    public static int unpackZ(long k) {
        return (int) (k & 0x3FFFFFFL) - 30000000;
    }
}
