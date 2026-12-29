/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileSnapshots;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.MagicSelectToolState;
import github.thehighcruw.dimensium.network.PacketTileArchive;
import github.thehighcruw.dimensium.network.PacketTileCapture;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.world.World;
import net.minecraft.world.chunk.EmptyChunk;

public class SelectionState {

    public static final SelectionState INSTANCE = new SelectionState();

    // ── Block-set selection ───────────────────────────────────────────────────

    private final Set<Long> selectedBlocks = new HashSet<>();
    public Consumer<Delta> onChange;

    @Desugar
    public record Delta(long[] removed, long[] added) {

        public void apply(SelectionState state, boolean forward) {
            for (long key : forward ? removed : added) state.selectedBlocks.remove(key);
            for (long key : forward ? added : removed) state.selectedBlocks.add(key);
            state.boxConfirmed = false;
            state.pendingPos1 = false;
            state.boundsDirty = true;
            state.renderVersion++;
        }
    }

    private Set<Long> strokeAdded, strokeRemoved;
    private Set<Long> painted, flood;
    private long gestureVersion = -1;
    private boolean addedDuringDrag, removedDuringDrag;

    /** Keep live feedback, but make the modifier at release decide the whole stroke. */
    public void paintSelection(Set<Long> cells, boolean subtract) {
        if (painted != null && gestureVersion != renderVersion) endStroke();
        if (painted == null) painted = new HashSet<>();
        if (DimensiumConfig.groupFreehand) beginStroke();
        painted.addAll(cells);
        if (subtract) removedDuringDrag = true;
        else addedDuringDrag = true;
        applyOp(cells, subtract ? BooleanOp.SUBTRACT : BooleanOp.ADD);
        gestureVersion = renderVersion;
    }

    public void beginFlood(Set<Long> cells) {
        flood = cells;
        gestureVersion = renderVersion;
    }

    public void releaseStroke(boolean subtract, BooleanOp floodMode) {
        if (gestureVersion == renderVersion) {
            if (painted != null && (subtract ? addedDuringDrag : removedDuringDrag))
                applyOp(painted, subtract ? BooleanOp.SUBTRACT : BooleanOp.ADD);
            if (flood != null && floodMode != null) {
                applyOp(flood, floodMode);
                pendingPos1 = false;
            }
        }
        endStroke();
    }

    public void beginStroke() {
        if (strokeAdded != null || onChange == null || !DimensiumConfig.selectionHistory) return;
        strokeAdded = new HashSet<>();
        strokeRemoved = new HashSet<>();
    }

    public void endStroke() {
        painted = flood = null;
        addedDuringDrag = removedDuringDrag = false;
        gestureVersion = -1;
        if (strokeAdded == null) return;
        var added = strokeAdded;
        var removed = strokeRemoved;
        strokeAdded = strokeRemoved = null;
        if (onChange != null && (!added.isEmpty() || !removed.isEmpty()))
            onChange.accept(new Delta(
                    removed.stream().mapToLong(Long::longValue).toArray(),
                    added.stream().mapToLong(Long::longValue).toArray()));
    }

    private void recordChange(Set<Long> incoming, BooleanOp op) {
        if (onChange == null || !DimensiumConfig.selectionHistory) return;
        long[] added = op == BooleanOp.ADD || op == BooleanOp.REPLACE
                ? incoming.stream()
                        .filter(k -> !selectedBlocks.contains(k))
                        .mapToLong(Long::longValue)
                        .toArray()
                : new long[0];
        long[] removed =
                switch (op) {
                    case ADD -> new long[0];
                    case SUBTRACT ->
                        incoming.stream()
                                .filter(selectedBlocks::contains)
                                .mapToLong(Long::longValue)
                                .toArray();
                    default ->
                        selectedBlocks.stream()
                                .filter(k -> !incoming.contains(k))
                                .mapToLong(Long::longValue)
                                .toArray();
                };
        if (strokeAdded != null) {
            for (long key : added) if (!strokeRemoved.remove(key)) strokeAdded.add(key);
            for (long key : removed) if (!strokeAdded.remove(key)) strokeRemoved.add(key);
        } else if (added.length != 0 || removed.length != 0) onChange.accept(new Delta(removed, added));
    }

    /**
     * Cached bounding box; rebuilt lazily on first access after a mutation.
     */
    private Vec3DInt cachedMin = Vec3DInt.ZERO;

    private Vec3DInt cachedMax = Vec3DInt.ZERO;
    private boolean boundsDirty = true;

    /**
     * Incremented on every block-set mutation; renderers use this to cache wireframes.
     */
    public long renderVersion = 0L;
    /**
     * Incremented when the clipboard content changes; renderers use this to cache hologram wireframes.
     */
    public int clipboardVersion = 0;

    private String blueprintName;
    private int sourceVersion;
    private long sourceSelection;

    public void blueprintSource(String name) {
        blueprintName = name;
        sourceVersion = clipboardVersion;
        sourceSelection = renderVersion;
    }

    public String blueprintSource() {
        return clipboardVersion == sourceVersion && renderVersion == sourceSelection ? blueprintName : null;
    }

    private int incompleteVersion = -1;
    private ClipboardReport skipped = new ClipboardReport();

    public void markMissingBlocks(ClipboardReport report) {
        incompleteVersion = clipboardVersion;
        skipped = report;
    }

    public ClipboardReport clipboardReport() {
        if (clipboardVersion != incompleteVersion) {
            skipped = new ClipboardReport();
            incompleteVersion = clipboardVersion;
        }
        return skipped;
    }

    public int firstTile, tileCount;
    public byte[] tileArchive;
    public PacketTileArchive.Receiver tileReceiver = new PacketTileArchive.Receiver();
    public Runnable onArchive;

    public void beginArchive(int first, int count, byte[] archive) {
        firstTile = first;
        tileCount = count;
        tileArchive = archive;
        onArchive = null;
        tileReceiver = new PacketTileArchive.Receiver();
    }

    public void completeArchive(byte[] archive) {
        // An empty response can also be a rejected *upload*. Retain the local signed archive for retry.
        if (archive.length > 0 || tileArchive == null) tileArchive = archive;
        Runnable pending = onArchive;
        onArchive = null;
        if (archive.length > 0 && pending != null) pending.run();
    }

    // ── Box-select pending state ──────────────────────────────────────────────
    // Drag phase (pendingPos1=true): RMB held, pos1 anchored, preview follows cursor.
    // Gizmo phase (boxConfirmed=true): RMB released, pos2 locked, gizmos active; Enter commits.

    public boolean pendingPos1 = false;
    public boolean boxConfirmed = false;
    public Vec3DInt pendingPos = Vec3DInt.ZERO;
    public Vec3DInt pendingPos2 = Vec3DInt.ZERO;

    // ── Clipboard ─────────────────────────────────────────────────────────────

    /**
     * Sparse map: key = clipboardKey(x,y,z), value = non-air block. Air positions are absent.
     */
    public Map<Long, BlockData> clipboard = null;

    public Vec3DInt clipDim = Vec3DInt.ZERO;

    // ── Query ────────────────────────────────────────────────────────────────

    public boolean hasSelection() {
        return !selectedBlocks.isEmpty();
    }

    public boolean contains(Vec3DInt c) {
        return selectedBlocks.contains(pack(c));
    }

    public Set<Long> getSelectedBlocks() {
        return Collections.unmodifiableSet(selectedBlocks);
    }

    public int size() {
        return selectedBlocks.size();
    }

    // ── Bounding box (derived, cached) ────────────────────────────────────────

    private void rebuildBounds() {
        if (!boundsDirty) return;
        if (selectedBlocks.isEmpty()) {
            boundsDirty = false;
            return;
        }
        BoundingBox b = computeBounds(selectedBlocks);
        cachedMin = b.minimum();
        cachedMax = b.maximum();
        boundsDirty = false;
    }

    public int minX() {
        rebuildBounds();
        return cachedMin.x();
    }

    public int minY() {
        rebuildBounds();
        return cachedMin.y();
    }

    public int minZ() {
        rebuildBounds();
        return cachedMin.z();
    }

    public int maxX() {
        rebuildBounds();
        return cachedMax.x();
    }

    public int maxY() {
        rebuildBounds();
        return cachedMax.y();
    }

    public int maxZ() {
        rebuildBounds();
        return cachedMax.z();
    }

    public Vec3DInt min() {
        rebuildBounds();
        return cachedMin;
    }

    public Vec3DInt max() {
        rebuildBounds();
        return cachedMax;
    }

    public int width() {
        return hasSelection() ? maxX() - minX() + 1 : 0;
    }

    public int height() {
        return hasSelection() ? maxY() - minY() + 1 : 0;
    }

    public int depth() {
        return hasSelection() ? maxZ() - minZ() + 1 : 0;
    }

    // ── Mutation ─────────────────────────────────────────────────────────────

    public void clearSelection() {
        recordChange(Collections.emptySet(), BooleanOp.REPLACE);
        selectedBlocks.clear();
        pendingPos1 = false;
        boxConfirmed = false;
        boundsDirty = true;
        renderVersion++;
    }

    /**
     * Clears only the committed block set; leaves pendingPos1 intact.
     */
    public void clearBlocks() {
        recordChange(Collections.emptySet(), BooleanOp.REPLACE);
        selectedBlocks.clear();
        boundsDirty = true;
        renderVersion++;
    }

    /**
     * Merge an incoming block set into the current selection using the given
     * boolean operation. This is the single mutation point for all selection tools.
     */
    public void applyOp(Set<Long> incoming, BooleanOp op) {
        recordChange(incoming, op);
        switch (op) {
            case ADD:
                selectedBlocks.addAll(incoming);
                break;
            case SUBTRACT:
                selectedBlocks.removeAll(incoming);
                break;
            case REPLACE:
                selectedBlocks.clear();
                selectedBlocks.addAll(incoming);
                break;
            case INTERSECT:
                selectedBlocks.retainAll(incoming);
                break;
        }
        boundsDirty = true;
        renderVersion++;
    }

    // ── AABB builder (used by box select before calling applyOp) ─────────────

    public static Set<Long> floodFill(
            World world,
            Vec3DInt start,
            int limit,
            int range,
            boolean surfaceOnly,
            int side,
            boolean corners,
            MagicSelectToolState.MagicCompareType compareType,
            MagicSelectToolState.MagicDirection direction) {
        Block targetBlock = WorldUtils.getBlock(world, start);
        int targetMeta = WorldUtils.getBlockMetadata(world, start);
        if (targetBlock == Blocks.air
                || (compareType == MagicSelectToolState.MagicCompareType.COLOR
                        && !MagicSelectToolState.INSTANCE.matches(targetBlock, targetMeta))) return new HashSet<>();

        Vec3DInt[] allDirs = corners ? BlockUtils.NEIGHBOURS_26_OFFSETS : BlockUtils.NEIGHBOUR_OFFSETS;

        Set<Long> visited = new HashSet<>();
        Queue<Vec3DInt> queue = new LinkedList<>();
        Set<Long> result = new HashSet<>();

        visited.add(pack(start));
        queue.add(start);

        while (!queue.isEmpty() && result.size() < limit) {
            Vec3DInt cur = queue.poll();

            if (surfaceOnly && !isExposedToAir(world, cur)) continue;

            result.add(pack(cur));

            for (int r = 1; r <= range; r++) {
                for (Vec3DInt d : allDirs) {
                    // direction filter
                    if (surfaceOnly && !inFacePlane(d, side)) continue;
                    if (direction == MagicSelectToolState.MagicDirection.UP_ONLY && d.y() < 0) continue;
                    if (direction == MagicSelectToolState.MagicDirection.DOWN_ONLY && d.y() > 0) continue;

                    Vec3DInt nb = cur.plus(d.times(r));
                    if (nb.y() < 0 || nb.y() > 255) continue;
                    long nk = pack(nb);
                    if (visited.contains(nk)) continue;
                    visited.add(nk);
                    if (matches(world, nb, targetBlock, targetMeta, compareType)) {
                        queue.add(nb);
                    }
                }
            }
        }
        return result;
    }

    static boolean inFacePlane(Vec3DInt delta, int side) {
        return switch (side) {
            case 0, 1 -> delta.y() == 0;
            case 2, 3 -> delta.z() == 0;
            case 4, 5 -> delta.x() == 0;
            default -> false;
        };
    }

    private static boolean matches(
            World world,
            Vec3DInt c,
            Block targetBlock,
            int targetMeta,
            MagicSelectToolState.MagicCompareType compareType) {
        Block b = WorldUtils.getBlock(world, c);
        return switch (compareType) {
            case COLOR ->
                b != Blocks.air && MagicSelectToolState.INSTANCE.matches(b, WorldUtils.getBlockMetadata(world, c));
            case BLOCK_STATE -> b == targetBlock && WorldUtils.getBlockMetadata(world, c) == targetMeta;
            case BLOCK -> b == targetBlock;
            case SOLID -> b.isOpaqueCube();
            case ANY -> b != Blocks.air;
        };
    }

    private static boolean isExposedToAir(World world, Vec3DInt c) {
        for (Vec3DInt d : BlockUtils.NEIGHBOUR_OFFSETS) {
            Vec3DInt n = c.plus(d);
            if (n.y() < 0 || n.y() > 255) continue;
            if (WorldUtils.getBlock(world, n) == Blocks.air) return true;
        }
        return false;
    }

    /**
     * Flood-fill air blocks starting from an air block, optionally directional.
     */
    public static Set<Long> floodFillAir(World world, Vec3DInt start, int limit, boolean goDown, boolean corners) {
        if (WorldUtils.getBlock(world, start) != Blocks.air) return new HashSet<>();

        Vec3DInt[] dirs = corners ? BlockUtils.NEIGHBOURS_26_OFFSETS : BlockUtils.NEIGHBOUR_OFFSETS;

        Set<Long> visited = new HashSet<>();
        Queue<Vec3DInt> queue = new LinkedList<>();
        Set<Long> result = new HashSet<>();

        visited.add(pack(start));
        queue.add(start);

        while (!queue.isEmpty() && result.size() < limit) {
            Vec3DInt cur = queue.poll();
            result.add(pack(cur));
            for (Vec3DInt d : dirs) {
                Vec3DInt nb = cur.plus(d);
                if (nb.y() < 0 || nb.y() > 255) continue;
                if (goDown && nb.y() > cur.y()) continue;
                if (!goDown && nb.y() < cur.y()) continue;
                long nk = pack(nb);
                if (visited.contains(nk)) continue;
                visited.add(nk);
                if (WorldUtils.getBlock(world, nb) == Blocks.air) {
                    queue.add(nb);
                }
            }
        }
        return result;
    }

    public static Vec3DInt clampCorner(Vec3DInt pos) {
        return pos.withAxis(1, Math.max(0, Math.min(255, pos.y())));
    }

    public static Vec3DInt clampTranslation(Vec3DInt a, Vec3DInt b, Vec3DInt delta) {
        int dy = Math.max(-Math.min(a.y(), b.y()), Math.min(255 - Math.max(a.y(), b.y()), delta.y()));
        return delta.withAxis(1, dy);
    }

    public static Set<Long> aabbBlocks(Vec3DInt p1, Vec3DInt p2) {
        Set<Long> set = new HashSet<>();
        Vec3DInt lo = p1.min(p2), hi = p1.max(p2);
        // Y occupies eight bits in packed selections. Out-of-range bits would corrupt X.
        if (hi.y() < 0 || lo.y() > 255) return set;
        Vec3DInt.forEachInclusive(clampCorner(lo), clampCorner(hi), coord -> set.add(pack(coord)));
        return set;
    }

    // ── Clipboard ─────────────────────────────────────────────────────────────

    public static long clipboardKey(int x, int y, int z) {
        return ((long) x << 20)
                | ((long) (y & 1023) << 10)
                | (z & 1023)
                | ((long) ((z >>> 10) & 1023) << 40)
                | ((long) (y >>> 10) << 50);
    }

    public static long clipboardKey(Vec3DInt v) {
        return clipboardKey(v.x(), v.y(), v.z());
    }

    public static Vec3DInt decodeClipboardKey(long key) {
        return Vec3DInt.from(
                (int) (key >> 20) & 0xFFFFF,
                ((int) (key >> 10) & 0x3FF) | (int) (key >>> 50) << 10,
                ((int) key & 0x3FF) | ((int) (key >>> 40) & 0x3FF) << 10);
    }

    /**
     * Returns the block at clipboard-local (x,y,z), or AIR if absent or out of bounds.
     */
    public BlockData clipboardGet(Vec3DInt c) {
        if (clipboard == null) return BlockData.AIR;
        BlockData bd = clipboard.get(clipboardKey(c));
        return bd != null ? bd : BlockData.AIR;
    }

    public enum CaptureResult {
        SUCCESS,
        EMPTY,
        TOO_LARGE,
        UNSUPPORTED,
        UNLOADED
    }

    public static boolean fitsCopyLimit(Vec3DInt size) {
        int limit = DimensiumConfig.maxCopyVolume;
        return size.min() > 0 && size.x() <= limit && size.y() <= limit && size.z() <= limit;
    }

    /** Publish the new clipboard only after all selected blocks have been read successfully. */
    public CaptureResult captureFromWorld(World world) {
        Map<Long, BlockData> map = new HashMap<>();
        Vec3DInt origin = min();
        CaptureResult result =
                readSelection(world, (pos, data) -> map.put(clipboardKey(pos.minus(origin)), data), true, false, null);
        if (result != CaptureResult.SUCCESS) return result;
        clipDim = Vec3DInt.from(width(), height(), depth());
        clipboard = map;
        clipboardVersion++;
        return result;
    }

    /** Readonly snapshot for clipboard and stack. Callers discard partial results on failure. */
    public CaptureResult readSelection(World world, java.util.function.BiConsumer<Vec3DInt, BlockData> sink) {
        return readSelection(world, sink, false, false, null);
    }

    public Vec3DInt captureFailure;

    public CaptureResult readStack(
            World world,
            java.util.function.BiConsumer<Vec3DInt, BlockData> sink,
            boolean includeAir,
            java.util.function.Predicate<Vec3DInt> filter) {
        return readSelection(world, sink, false, includeAir, filter);
    }

    private CaptureResult readSelection(
            World world,
            java.util.function.BiConsumer<Vec3DInt, BlockData> sink,
            boolean archive,
            boolean includeAir,
            java.util.function.Predicate<Vec3DInt> filter) {
        captureFailure = null;
        if (!hasSelection()) return CaptureResult.EMPTY;
        Vec3DInt size = Vec3DInt.from(width(), height(), depth());
        if (!fitsCopyLimit(size)) return CaptureResult.TOO_LARGE;
        if (world == null) return CaptureResult.UNLOADED;
        boolean empty = true;
        PacketTileCapture captures = new PacketTileCapture();
        for (long key : selectedBlocks) {
            Vec3DInt pos = unpack(key);
            // ChunkProviderClient.chunkExists always returns true, even for its blank placeholder.
            if (world.getChunkFromBlockCoords(pos.x(), pos.z()) instanceof EmptyChunk) {
                captureFailure = pos;
                return CaptureResult.UNLOADED;
            }
            Block block = WorldUtils.getBlock(world, pos);
            if (block == null) {
                captureFailure = pos;
                return CaptureResult.UNLOADED;
            }
            if (filter != null && !filter.test(pos)) continue;
            if (TileMaterial.auxiliaryLight(Block.blockRegistry.getNameForObject(block))) continue;
            if (block == Blocks.air && includeAir) {
                sink.accept(pos, BlockData.AIR);
                empty = false;
            } else if (block != Blocks.air) {
                int meta = WorldUtils.getBlockMetadata(world, pos);
                int snapshot = 0;
                if (block.hasTileEntity(meta)) {
                    var tile = world.getTileEntity(pos.x(), pos.y(), pos.z());
                    if (!TileSnapshots.supported(tile) && !(tile != null && DimensiumConfig.trustedTileNbt)) {
                        Dimensium.logger.warn(
                                "Cannot copy {} meta {} at {} with tile {}",
                                Block.blockRegistry.getNameForObject(block),
                                meta,
                                pos,
                                tile == null ? "missing" : tile.getClass().getName());
                        captureFailure = pos;
                        return CaptureResult.UNSUPPORTED;
                    }
                    if (captures.size() >= TileArchive.MAX_TILES) return CaptureResult.TOO_LARGE;
                    snapshot = captures.add(pos);
                    TileVisuals.INSTANCE.capture(snapshot, tile);
                }
                sink.accept(pos, new BlockData(block, meta, snapshot));
                empty = false;
            }
        }
        if (archive && !empty) beginArchive(captures.first(), captures.size(), null);
        captures.send(archive);
        return empty ? CaptureResult.EMPTY : CaptureResult.SUCCESS;
    }

    // ── Bounds utility ────────────────────────────────────────────────────────

    /**
     * Returns int[6] = {minX, minY, minZ, maxX, maxY, maxZ} for an arbitrary block set.
     * Caller must check that blocks is non-empty.
     */
    public static BoundingBox computeBounds(Iterable<Long> keys) {
        Vec3DInt minimum = Vec3DInt.MAX_VALUE, maximum = Vec3DInt.MIN_VALUE;
        for (long key : keys) {
            Vec3DInt coord = unpack(key);
            minimum = minimum.min(coord);
            maximum = maximum.max(coord);
        }
        return BoundingBox.from(minimum, maximum);
    }

    // ── Coordinate packing ────────────────────────────────────────────────────
    // Layout (60 bits total, safe in signed long):
    // bits 59-34: X + 30_000_000 (26 bits, values 0..60M)
    // bits 33-26: Y ( 8 bits, values 0..255)
    // bits 25- 0: Z + 30_000_000 (26 bits, values 0..60M)

    public static long pack(Vec3DInt coord) {
        return ((long) (coord.x() + 30_000_000)) << 34 | ((long) coord.y()) << 26 | (coord.z() + 30_000_000);
    }

    public static Vec3DInt unpack(long key) {
        return new Vec3DInt(unpackX(key), unpackY(key), unpackZ(key));
    }

    private static int unpackX(long key) {
        return (int) (key >> 34) - 30_000_000;
    }

    private static int unpackY(long key) {
        return (int) ((key >> 26) & 0xFF);
    }

    private static int unpackZ(long key) {
        return (int) (key & 0x3FFFFFF) - 30_000_000;
    }

    public static @Nullable BlockInfo unpackBlock(long key) {
        Vec3DInt coord = SelectionState.unpack(key);

        Block block = WorldUtils.getBlock(coord);
        if (block == null || block == Blocks.air) return null;

        Item item = Item.getItemFromBlock(block);
        if (item == null) return new BlockInfo(coord, block, null, -1);

        int meta = WorldUtils.getBlockMetadata(coord);
        return new BlockInfo(coord, block, item, meta);
    }

    @Desugar
    public record BlockInfo(
            @Nonnull Vec3DInt coord,
            @Nonnull Block block,
            @Nullable Item item,
            int meta) {}

    // ── Inner types ───────────────────────────────────────────────────────────

    @Desugar
    public record BlockData(Block block, int meta, int snapshot) {

        public BlockData(Block block, int meta) {
            this(block, meta, 0);
        }

        public int[] operation(Vec3DInt pos, int transformedMeta) {
            int id = Block.getIdFromBlock(block);
            return snapshot == 0
                    ? pos.toBlockOp(id, transformedMeta)
                    : new int[] {pos.x(), pos.y(), pos.z(), id, meta, snapshot};
        }

        public int[] copy(Vec3DInt dest, int targetMeta, Mat3DFloat rotation, int group) {
            var op = operation(dest, targetMeta);
            if (snapshot == 0) return op;
            int code = rotation == null ? 0 : TileTransform.stamp(rotation, Vec3DFloat.ONE);
            if (group <= 0) return TileTransform.operation(op, code);
            return new int[] {op[0], op[1], op[2], op[3], op[4], snapshot, code, group};
        }

        public static final BlockData AIR = new BlockData(Blocks.air, 0);
    }
}
