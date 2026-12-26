/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.network.PacketCaptureRequest;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.network.PacketTileArchive;
import github.thehighcruw.dimensium.network.PacketTileCapture;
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
    private final int first = PacketTileCapture.reserve(TileArchive.MAX_TILES);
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
    }

    private boolean allowEmpty;

    public static boolean request(Consumer<Map<Long, SelectionState.BlockData>> receive) {
        return request(false, receive);
    }

    public static boolean request(boolean allowEmpty, Consumer<Map<Long, SelectionState.BlockData>> receive) {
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
        for (long key : sel.getSelectedBlocks()) {
            var p = SelectionState.unpack(key);
            var base = Vec3DInt.from(p.x() & ~15, 0, p.z() & ~15);
            if (!PacketCaptureRequest.validRegion(base, base.plus(Vec3DInt.from(15, 255, 15)))) return false;
            job.slices
                    .computeIfAbsent(base, k -> new java.util.BitSet())
                    .set(p.minus(base).toIndex(SIZE));
            if (job.slices.size() > 4096) return false;
        }
        pending = job;
        job.total = job.slices.size();
        job.next();
        return true;
    }

    private void next() {
        started = System.nanoTime();
        if (slices.isEmpty()) {
            if (blocks.isEmpty() && !allowEmpty) {
                fail("dimensium.clipboard.empty");
                return;
            }
            if (captured == 0) {
                finish(null);
                return;
            }
            waiting = true;
            PacketTileCapture.requestArchive(first, captured);
            return;
        }
        corner = slices.keySet().iterator().next();
        id = --sequence;
        PacketHandler.CHANNEL.sendToServer(PacketCaptureRequest.slice(
                id,
                corner,
                slices.remove(corner),
                first + captured,
                TileArchive.MAX_TILES - captured,
                DimensiumConfig.trustedTileNbt));
        StatusBar.INSTANCE.showMessage("dimensium.remote.progress", total - slices.size(), total);
    }

    private void fail(String message) {
        pending = null;
        StatusBar.INSTANCE.showMessage(message);
    }

    public static boolean archive(int first, int count, PacketTileArchive packet) {
        var job = pending;
        if (job == null || !job.waiting || job.first != first || job.captured != count) return false;
        var data = job.receiver.receive(packet);
        if (data != null) {
            if (data.length == 0) job.fail("dimensium.work.tile_archive");
            else job.finish(data);
        }
        return true;
    }

    private void finish(byte[] data) {
        pending = null;
        if (!current()) return;
        if (data != null) TileVisuals.INSTANCE.load(first, captured, data);
        if (copying) selection.beginArchive(captured == 0 ? 0 : first, captured, data);
        receive.accept(blocks);
    }

    private boolean copying;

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
                && selection.renderVersion == version;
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
        if (!origin.equals(request.corner) || !SIZE.equals(dims)) {
            request.fail("dimensium.remote.failed");
            return;
        }
        for (int[] row : rows) {
            var p = Vec3DInt.from(row[0], row[1], row[2]);
            Block block = Block.getBlockById(row[3]);
            int handle = row.length > 5 ? row[5] : 0;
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
