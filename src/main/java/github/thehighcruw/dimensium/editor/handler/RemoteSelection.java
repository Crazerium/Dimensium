/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileGroups;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.mask.MaskNode;
import github.thehighcruw.dimensium.editor.tool.mask.RemoteMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.network.PacketCaptureRequest;
import github.thehighcruw.dimensium.network.PacketCaptureResponse;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.network.PacketTileArchive;
import github.thehighcruw.dimensium.network.PacketTileCapture;
import github.thehighcruw.dimensium.network.SnapshotRecovery;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.world.World;

/** Negative capture IDs belong to the editor. Positive IDs remain reserved for builder captures. */
public final class RemoteSelection {

    private static int sequence;
    private static RemoteSelection pending;
    private int id;
    private static final Vec3DInt SIZE = Vec3DInt.from(16, 256, 16);
    private final Map<Vec3DInt, java.util.BitSet> slices = new java.util.LinkedHashMap<>();
    private final Map<Long, SelectionState.BlockData> blocks = new HashMap<>();
    private int first;
    private final PacketTileArchive.Receiver receiver = new PacketTileArchive.Receiver();
    private int captured, total;
    private Vec3DInt corner;
    private boolean waiting;
    private final World world = Minecraft.getMinecraft().theWorld;
    private final SelectionState selection = SelectionState.INSTANCE;
    private final long version = selection.renderVersion;
    private final Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
    private final Consumer<Map<Long, SelectionState.BlockData>> receive;
    private long started = System.nanoTime();

    private RemoteSelection(Consumer<Map<Long, SelectionState.BlockData>> receive) {
        this.receive = receive;
        first = receive == null ? 0 : PacketTileCapture.reserve(TileArchive.MAX_TILES);
    }

    private DestinationFilter destinations;
    private Consumer<List<int[]>> send;
    private String signature;
    private boolean scanning;

    private static String signature(ToolMask mask) {
        return mask == null ? "" : mask.getRole().name() + mask.toMaskString();
    }

    /** Keep missing client chunks distinct from real air. A mask-only read never captures NBT. */
    public static boolean filterDestinations(List<int[]> rows, boolean keep, Consumer<List<int[]>> send) {
        return filterDestinations(rows, keep, false, send);
    }

    public static boolean filterDestinations(
            List<int[]> rows, boolean keep, boolean protect, Consumer<List<int[]>> send) {
        return filterDestinations(rows, keep, protect, false, send);
    }

    public static boolean filterDestinations(
            List<int[]> rows, boolean keep, boolean protect, boolean clipboard, Consumer<List<int[]>> send) {
        if (rows.isEmpty()) return false;
        var active = ToolMaskRegistry.INSTANCE.getActiveMask();
        boolean incoming = clipboard && active != null && active.sourceNonAir();
        if (incoming) {
            rows = new java.util.ArrayList<>(rows);
            rows.removeIf(op -> op[3] == 0);
            if (rows.isEmpty()) {
                StatusBar.INSTANCE.showMessage("dimensium.work.filtered");
                return false;
            }
        }
        var destination = incoming ? active.pasteDestination() : active;
        var root = destination != null && destination.getRole().appliesToDestination() ? destination.getRoot() : null;
        if (root == null && !keep && !protect) {
            send.accept(rows);
            return true;
        }
        if (pending != null && pending.current()) {
            StatusBar.INSTANCE.showMessage("dimensium.remote.busy");
            return false;
        }
        var job = new RemoteSelection(null);
        job.destinations = new DestinationFilter(rows, keep, root, protect);
        job.send = send;
        job.signature = signature(active);
        job.sampling = true;
        job.scanning = true;
        pending = job;
        tick();
        return true;
    }

    private void scanDestinations() {
        if (!signature.equals(signature(ToolMaskRegistry.INSTANCE.getActiveMask()))) {
            fail("dimensium.stack.mask_changed");
            return;
        }
        started = System.nanoTime();
        try {
            if (!destinations.advance(started + 3_000_000L, world, this::plan, this::read, selection::contains)) return;
        } catch (IllegalArgumentException ex) {
            fail("dimensium.stack.remote_mask");
            return;
        }
        scanning = false;
        if (!slices.isEmpty()) {
            total = slices.size();
            next();
        } else {
            pending = null;
            send.accept(destinations.result());
        }
    }

    private boolean allowEmpty;
    private MaskNode mask;
    private final Map<Vec3DInt, RemoteSamples> samples = new HashMap<>();
    private boolean sampling;
    private java.util.BitSet requested;
    private java.util.Iterator<Long> cursor;
    private int reads, distinct;
    private static final RemoteMask.Cell OUTSIDE = new RemoteMask.Cell(0, 0, true, false, true);

    private RemoteMask.Cell plan(Vec3DInt p) {
        if (++reads > 33554432) throw new IllegalArgumentException("Too many mask reads");
        if (p.y() < 0 || p.y() > 255) return OUTSIDE;
        var base = Vec3DInt.from(p.x() & ~15, 0, p.z() & ~15);
        var cells = slices.get(base);
        if (cells == null) {
            if (slices.size() >= 4096 || !PacketCaptureRequest.validRegion(base, base.plus(Vec3DInt.from(15, 255, 15))))
                throw new IllegalArgumentException("Invalid capture slice");
            cells = new java.util.BitSet();
            slices.put(base, cells);
        }
        int index = p.minus(base).toIndex(SIZE);
        if (!cells.get(index) && ++distinct > 4194304) throw new IllegalArgumentException("Mask too large");
        cells.set(index);
        return OUTSIDE;
    }

    private RemoteMask.Cell read(Vec3DInt p) {
        if (p.y() < 0 || p.y() > 255) return OUTSIDE;
        var base = Vec3DInt.from(p.x() & ~15, 0, p.z() & ~15);
        var slice = samples.get(base);
        if (slice == null) throw new IllegalArgumentException("Missing mask slice");
        return slice.read(p.minus(base).toIndex(SIZE));
    }

    private void filter(long key, Vec3DInt pos) {
        var cell = read(pos);
        if (cell.id() == 0 && !allowEmpty || !RemoteMask.matches(mask, pos, this::read, selection::contains)) return;
        var block = Block.getBlockById(cell.id());
        if (block == null) throw new IllegalArgumentException("Unknown source block");
        if (block.hasTileEntity(cell.meta())) plan(pos);
        else blocks.put(key, new SelectionState.BlockData(block, cell.meta()));
    }

    // Limit both expanding the mask's footprint and evaluating it on very large selections.
    static void tick() {
        var job = pending;
        if (job == null) return;
        if (!job.current()) {
            pending = null;
            return;
        }
        if (job.scanning) {
            job.scanDestinations();
            return;
        }
        if (job.cursor == null) {
            if (System.nanoTime() - job.started >= 60_000_000_000L) job.fail("dimensium.remote.failed");
            return;
        }
        job.started = System.nanoTime();
        long deadline = job.started + 3000000L;
        try {
            while (job.cursor.hasNext()) {
                long key = job.cursor.next();
                var pos = SelectionState.unpack(key);
                if (job.sampling) {
                    job.plan(pos);
                    RemoteMask.matches(job.mask, pos, job::plan, job.selection::contains);
                } else job.filter(key, pos);
                if (System.nanoTime() >= deadline) return;
            }
        } catch (IllegalArgumentException ex) {
            job.fail("dimensium.stack.remote_mask");
            return;
        }
        job.cursor = null;
        job.total = job.slices.size();
        job.next();
    }

    public static boolean request(Consumer<Map<Long, SelectionState.BlockData>> receive) {
        return request(false, receive);
    }

    public static boolean request(boolean allowEmpty, Consumer<Map<Long, SelectionState.BlockData>> receive) {
        return request(allowEmpty, null, receive);
    }

    public static boolean request(
            boolean allowEmpty, MaskNode mask, Consumer<Map<Long, SelectionState.BlockData>> receive) {
        return request(allowEmpty, mask, receive, null);
    }

    private static boolean request(
            boolean allowEmpty,
            MaskNode mask,
            Consumer<Map<Long, SelectionState.BlockData>> receive,
            ClipboardReport partial) {
        var sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()
                || sel.size() > 4194304
                || sel.min().y() < 0
                || sel.max().y() > 255) return false;
        if (pending != null && pending.current() && System.nanoTime() - pending.started < 60_000_000_000L) {
            StatusBar.INSTANCE.showMessage("dimensium.remote.busy");
            return true;
        }
        var job = new RemoteSelection(receive);
        job.allowEmpty = allowEmpty;
        job.partial = partial;
        job.copying = partial != null;
        if (mask != null) {
            job.mask = mask;
            job.sampling = true;
            job.cursor = sel.getSelectedBlocks().iterator();
            pending = job;
            return true;
        }
        try {
            for (long key : sel.getSelectedBlocks()) job.plan(SelectionState.unpack(key));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        pending = job;
        job.total = job.slices.size();
        job.next();
        return true;
    }

    private void next() {
        started = System.nanoTime();
        if (slices.isEmpty()) {
            if (destinations != null) {
                scanning = true;
                return;
            }
            if (sampling) {
                sampling = false;
                reads = distinct = 0;
                cursor = selection.getSelectedBlocks().iterator();
                return;
            }
            if (blocks.isEmpty() && !allowEmpty) {
                fail("dimensium.clipboard.empty");
                return;
            }
            if (captured == 0) {
                finish(null);
                return;
            }
            waiting = true;
            PacketTileCapture.requestArchive(first, captured, partial != null);
            return;
        }
        corner = slices.keySet().iterator().next();
        id = --sequence;
        requested = slices.remove(corner);
        var slice = PacketCaptureRequest.slice(
                id,
                corner,
                requested,
                sampling ? 0 : first + captured,
                sampling ? 0 : TileArchive.MAX_TILES - captured,
                !sampling && DimensiumConfig.trustedTileNbt);
        slice.partial = !sampling && partial != null;
        PacketHandler.CHANNEL.sendToServer(slice);
        StatusBar.INSTANCE.showMessage("dimensium.remote.progress", total - slices.size(), total);
    }

    private void fail(String message) {
        pending = null;
        StatusBar.INSTANCE.showMessage(message);
    }

    public static boolean archive(int first, int count, PacketTileArchive packet) {
        var job = pending;
        if (job == null || !job.waiting || job.first != first || job.captured != count) return false;
        var data = job.receiver.receive(packet, job.partial == null);
        if (data == null) return true;
        if (!job.current()) {
            pending = null;
            return true;
        }
        if (job.partial != null) {
            try {
                int[] refs = data.length == 0 ? new int[count] : TileGroups.references(data, count);
                int kept = 0;
                for (int ref : refs) if (ref > 0) kept++;
                int next = kept == count ? first : kept == 0 ? 0 : PacketTileCapture.reserve(kept);
                if (kept != count) {
                    remap(job.blocks, job.partial, job.selection.min(), refs, first, next, job.copyDefaults);
                    if (kept > 0) PacketTileArchive.upload(next, kept, data);
                    job.first = next;
                    job.captured = kept;
                } else SnapshotRecovery.remember(first, count, data);
                if (job.blocks.isEmpty()) job.fail("dimensium.work.tile_archive");
                else job.finish(kept == 0 ? null : data);
            } catch (java.io.IOException | IllegalArgumentException invalid) {
                job.fail("dimensium.work.tile_archive");
            }
        } else if (data.length == 0) job.fail("dimensium.work.tile_archive");
        else job.finish(data);
        return true;
    }

    static void remap(
            Map<Long, SelectionState.BlockData> blocks,
            ClipboardReport report,
            Vec3DInt min,
            int[] refs,
            int first,
            int next,
            boolean copyDefaults) {
        var it = blocks.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var b = entry.getValue();
            if (b.snapshot() == 0) continue;
            int i = b.snapshot() - first;
            if (i < 0 || i >= refs.length) throw new IllegalArgumentException("Invalid capture reference");
            if (refs[i] == 0) {
                if (copyDefaults && TileMaterial.recoverable(b.block(), b.meta())) {
                    entry.setValue(new SelectionState.BlockData(b.block(), b.meta(), 0));
                    continue;
                }
                report.unavailable(
                        Block.blockRegistry.getNameForObject(b.block()),
                        b.meta(),
                        SelectionState.unpack(entry.getKey()).minus(min),
                        copyDefaults && b.block().hasTileEntity(b.meta() & 15));
                it.remove();
            } else entry.setValue(new SelectionState.BlockData(b.block(), b.meta(), next + refs[i] - 1));
        }
    }

    private void finish(byte[] data) {
        pending = null;
        if (!current()) return;
        if (data != null) TileVisuals.INSTANCE.load(first, captured, data);
        if (copying) selection.beginArchive(captured == 0 ? 0 : first, captured, data);
        receive.accept(blocks);
    }

    private boolean copying, copyDefaults;
    private ClipboardReport partial;

    public static boolean copyAvailable() {
        return copyAvailable(false);
    }

    public static boolean forStack(boolean air, MaskNode mask, Consumer<Map<Long, SelectionState.BlockData>> ready) {
        if (!DimensiumConfig.forceErase) return request(air, mask, ready);
        var report = new ClipboardReport();
        var old = pending;
        boolean started = request(
                air,
                mask,
                data -> {
                    if (report.missing() > 0)
                        StatusBar.INSTANCE.showMessage("dimensium.stack.skipped", report.missing());
                    if (air && mask == null) {
                        var skipped = new java.util.HashSet<Long>();
                        var origin = SelectionState.INSTANCE.min();
                        for (var positions : report.groups(false).values())
                            for (var pos : positions) skipped.add(SelectionState.pack(origin.plus(pos)));
                        var selected = new HashMap<Long, SelectionState.BlockData>();
                        for (long key : SelectionState.INSTANCE.getSelectedBlocks())
                            if (!skipped.contains(key))
                                selected.put(key, data.getOrDefault(key, SelectionState.BlockData.AIR));
                        ready.accept(selected);
                    } else ready.accept(data);
                },
                report);
        if (started && pending != null && pending != old) pending.copying = false;
        return started;
    }

    public static boolean availableForMove(
            ClipboardReport report, Consumer<Map<Long, SelectionState.BlockData>> ready) {
        var previous = pending;
        if (!request(false, null, ready, report)) return false;
        if (pending != null && pending != previous) pending.copying = false;
        return true;
    }

    private java.util.function.BooleanSupplier stillWanted;

    public static boolean busy() {
        return pending != null && pending.current();
    }

    /** Modify may later twist the source. Never substitute a default fixture for an omitted cell. */
    public static boolean forModify(java.util.function.BooleanSupplier current, Runnable ready) {
        if (busy()) return false;
        var report = new ClipboardReport();
        if (!request(
                false,
                null,
                blocks -> {
                    copy(false, blocks);
                    SelectionState.INSTANCE.markMissingBlocks(report);
                    ready.run();
                    if (report.missing() > 0)
                        StatusBar.INSTANCE.showMessage("dimensium.move.skipped", report.missing());
                },
                report)) return false;
        if (pending != null) pending.stillWanted = current;
        return true;
    }

    public static boolean copyAvailable(boolean cut) {
        var report = new ClipboardReport();
        var old = pending;
        boolean started = request(
                false,
                null,
                blocks -> {
                    copy(false, blocks);
                    SelectionState.INSTANCE.markMissingBlocks(report);
                    if (cut) {
                        EditorActions.cutCaptured(SelectionState.INSTANCE, true);
                        return;
                    }
                    StatusBar.INSTANCE.showMessage(
                            "dimensium.clipboard.available_result", blocks.size(), report.missing());
                },
                report);
        if (started && pending != null && pending != old) pending.copyDefaults = !cut;
        return started;
    }

    public static boolean requestCopy(boolean cut) {
        var previous = pending;
        if (!request(data -> copy(cut, data))) return false;
        if (pending != null && previous != pending) pending.copying = true;
        return true;
    }

    private boolean current() {
        var editor = DimensiumEditorMode.INSTANCE;
        return editor.isActive()
                && editor.getSelectedTool() == tool
                && world == Minecraft.getMinecraft().theWorld
                && selection.renderVersion == version
                && (stillWanted == null || stillWanted.getAsBoolean());
    }

    public static boolean cancel() {
        boolean active = pending != null && pending.current();
        pending = null;
        return active;
    }

    public static void complete(int id, Vec3DInt origin, Vec3DInt dims, List<int[]> rows) {
        var request = pending;
        if (request == null || request.id != id) return;
        if (!request.current() || System.nanoTime() - request.started >= 60_000_000_000L) {
            pending = null;
            return;
        }
        if (PacketCaptureResponse.FAILED_CELL.equals(dims)) {
            pending = null;
            StatusBar.INSTANCE.showMessage("dimensium.work.unsupported_at", origin.x(), origin.y(), origin.z());
            return;
        }
        if (!origin.equals(request.corner) || !SIZE.equals(dims)) {
            request.fail("dimensium.remote.failed");
            return;
        }
        if (request.sampling) {
            try {
                request.samples.put(origin, new RemoteSamples(origin, dims, request.requested, rows));
            } catch (IllegalArgumentException invalid) {
                request.fail("dimensium.remote.failed");
                return;
            }
            request.next();
            return;
        }
        if (request.mask != null && rows.size() != request.requested.cardinality()) {
            request.fail("dimensium.remote.failed");
            return;
        }
        for (int[] row : rows) {
            var p = Vec3DInt.from(row[0], row[1], row[2]);
            Block block = Block.getBlockById(row[3]);
            int handle = row.length > 5 ? row[5] : 0;
            if (request.partial != null) {
                var local = p.minus(origin);
                if ((local.x() | local.z()) >>> 4 != 0
                        || local.y() >>> 8 != 0
                        || block == null
                        || !request.requested.get(local.toIndex(SIZE))) {
                    request.fail("dimensium.remote.failed");
                    return;
                }
                if (request.mask == null) request.requested.clear(local.toIndex(SIZE));
                if (TileMaterial.auxiliaryLight(Block.blockRegistry.getNameForObject(block)) && handle <= 0) {
                    if (request.allowEmpty)
                        request.partial.add(
                                Block.blockRegistry.getNameForObject(block),
                                row[4],
                                p.minus(request.selection.min()),
                                false);
                    continue;
                }
                if (handle == -1) {
                    if (request.copyDefaults && TileMaterial.recoverable(block, row[4])) {
                        request.blocks.put(SelectionState.pack(p), new SelectionState.BlockData(block, row[4], 0));
                        continue;
                    }
                    request.partial.unavailable(
                            Block.blockRegistry.getNameForObject(block),
                            row[4],
                            p.minus(request.selection.min()),
                            request.copyDefaults && block.hasTileEntity(row[4] & 15));
                    continue;
                }
            }
            if (request.mask != null) {
                var local = p.minus(origin);
                if ((local.x() | local.z()) >>> 4 != 0
                        || local.y() >>> 8 != 0
                        || !request.requested.get(local.toIndex(SIZE))) {
                    request.fail("dimensium.remote.failed");
                    return;
                }
                request.requested.clear(local.toIndex(SIZE));
                var cell = request.read(p);
                if (handle == 0 || cell.id() != row[3] || cell.meta() != row[4]) {
                    request.fail("dimensium.remote.failed");
                    return;
                }
            }
            if (!request.selection.contains(p)
                    || block == null
                    || row[3] > 65535
                    || block.hasTileEntity(row[4]) != (handle != 0)
                    || (handle != 0 && handle != request.first + request.captured)) {
                request.fail("dimensium.remote.failed");
                return;
            }
            if (handle != 0) request.captured++;
            request.blocks.put(SelectionState.pack(p), new SelectionState.BlockData(block, row[4], handle));
        }
        request.next();
    }

    static void copy(boolean cut, Map<Long, SelectionState.BlockData> blocks) {
        SelectionState sel = SelectionState.INSTANCE;
        var origin = sel.min();
        Map<Long, SelectionState.BlockData> copy = new HashMap<>();
        blocks.forEach((key, data) ->
                copy.put(SelectionState.clipboardKey(SelectionState.unpack(key).minus(origin)), data));
        sel.clipDim = sel.max().minus(origin).plus(1);
        sel.clipboard = copy;
        sel.clipboardVersion++;
        ClipboardPlacementState.INSTANCE.cancel();
        StatusBar.INSTANCE.showMessage("dimensium.clipboard.copied", copy.size());
        if (cut) EditorActions.cutCaptured(sel, true);
    }
}
