/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.network.PacketCaptureRequest;
import github.thehighcruw.dimensium.network.PacketHandler;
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
    private final int id = --sequence;
    private final World world = Minecraft.getMinecraft().theWorld;
    private final SelectionState selection = SelectionState.INSTANCE;
    private final long version = selection.renderVersion;
    private final Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
    private final Consumer<Map<Long, SelectionState.BlockData>> receive;
    private final long started = System.nanoTime();

    private RemoteSelection(Consumer<Map<Long, SelectionState.BlockData>> receive) {
        this.receive = receive;
    }

    public static boolean request(Consumer<Map<Long, SelectionState.BlockData>> receive) {
        var sel = SelectionState.INSTANCE;
        if (!sel.hasSelection() || !PacketCaptureRequest.validRegion(sel.min(), sel.max())) return false;
        if (pending != null && pending.current() && System.nanoTime() - pending.started < 60_000_000_000L) {
            StatusBar.INSTANCE.showMessage("dimensium.remote.busy");
            return true;
        }
        pending = new RemoteSelection(receive);
        PacketHandler.CHANNEL.sendToServer(new PacketCaptureRequest(pending.id, sel.min(), sel.max()));
        StatusBar.INSTANCE.showMessage("dimensium.remote.busy");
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
        pending = null;
        if (!request.current() || System.nanoTime() - request.started >= 60_000_000_000L) return;
        if (!origin.equals(request.selection.min())
                || !dims.equals(request.selection.max().minus(origin).plus(1))) {
            StatusBar.INSTANCE.showMessage("dimensium.remote.failed");
            return;
        }
        Map<Long, SelectionState.BlockData> blocks = new HashMap<>();
        for (int[] row : rows) {
            var p = Vec3DInt.from(row[0], row[1], row[2]);
            if (!request.selection.contains(p)) continue;
            Block block = Block.getBlockById(row[3]);
            if (block == null || block.hasTileEntity(row[4]) || row[3] > 65535) {
                StatusBar.INSTANCE.showMessage("dimensium.remote.tile", p.x(), p.y(), p.z());
                return;
            }
            blocks.put(SelectionState.pack(p), new SelectionState.BlockData(block, row[4]));
        }
        if (blocks.isEmpty()) {
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.empty");
            return;
        }
        request.receive.accept(blocks);
    }

    static void copy(boolean cut, Map<Long, SelectionState.BlockData> blocks) {
        SelectionState sel = SelectionState.INSTANCE;
        var origin = sel.min();
        Map<Long, SelectionState.BlockData> copy = new HashMap<>();
        blocks.forEach((key, data) ->
                copy.put(SelectionState.clipboardKey(SelectionState.unpack(key).minus(origin)), data));
        sel.beginArchive(0, 0, null);
        sel.clipDim = sel.max().minus(origin).plus(1);
        sel.clipboard = copy;
        sel.clipboardVersion++;
        ClipboardPlacementState.INSTANCE.cancel();
        StatusBar.INSTANCE.showMessage("dimensium.clipboard.copied", copy.size());
        if (cut) EditorActions.cutCaptured(sel, true);
    }
}
