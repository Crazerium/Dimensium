/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.history.SourceGuard;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingToolState;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampBrushInput;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.box.BoxSelectToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.lasso.LassoSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.ClipboardWindow;
import github.thehighcruw.dimensium.editor.window.PaletteWindow;
import github.thehighcruw.dimensium.editor.window.popup.ConflictPopup;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.world.World;

@SideOnly(Side.CLIENT)
public final class EditorActions {

    private EditorActions() {}

    private static boolean editingLasso() {
        return DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.LASSO_SELECT
                && LassoSelectToolState.INSTANCE.editing()
                && !ClipboardPlacementState.INSTANCE.active;
    }

    public static String stepName(boolean forward) {
        if (github.thehighcruw.dimensium.editor.window.ReelSupport.AVAILABLE
                && github.thehighcruw.dimensium.editor.window.ReelPanel.useHistory())
            return github.thehighcruw.dimensium.editor.window.ReelPanel.historyLabel(
                    github.thehighcruw.dimensium.editor.window.ReelPanel.historyIndex() + (forward ? 1 : 0));
        StackPlacement stack = StackPlacement.INSTANCE;
        if (stack.active() && (stack.hasStep(forward) || !stack.canReplay()))
            return stack.hasStep(forward)
                    ? I18n.format(stack.expanding() ? "dimensium.select.extend" : "dimensium.op.stack")
                    : null;
        ClipboardPlacementState preview = ClipboardPlacementState.INSTANCE;
        if (preview.active) return preview.stepName(preview.currentStep() + (forward ? 1 : 0));
        var shape = ShapePlacementState.INSTANCE;
        if (shape.active && !shape.replayGlobal(forward)) return shape.stepName(shape.index() + (forward ? 1 : 0));
        var move = MoveToolState.INSTANCE;
        if (move.active && move.history.steps() > 0) return move.stepName(move.history.current() + (forward ? 1 : 0));
        var stamp = StampBrushInput.INSTANCE.history;
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.STAMP && stamp.hasStep(forward))
            return stamp.stepName(stamp.index() + (forward ? 1 : 0));
        if (editingLasso())
            return LassoSelectToolState.INSTANCE.hasStep(forward) ? I18n.format("dimensium.tool.lasso_select") : null;
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH && PathToolState.INSTANCE.hasStep(forward))
            return I18n.format("dimensium.tool.path");
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.MODELLING
                && ModellingToolState.INSTANCE.steps(forward) > 0) return I18n.format("dimensium.tool.modelling");
        ClientEditHistory history = ClientEditHistory.INSTANCE;
        if (history.busy() || EditorWork.active()) return null;
        return forward ? history.peekRedoName() : history.peekUndoName();
    }

    public static void undo() {
        if (github.thehighcruw.dimensium.editor.window.ReelSupport.AVAILABLE
                && github.thehighcruw.dimensium.editor.window.ReelPanel.history(false)) return;
        if (StackPlacement.INSTANCE.active()) {
            if (StackPlacement.INSTANCE.hasStep(false)) {
                StackPlacement.INSTANCE.changeStep(false);
                return;
            }
            if (!StackPlacement.INSTANCE.canReplay()) return;
            StackPlacement.INSTANCE.cancel();
        }
        if (!ClipboardPlacementState.INSTANCE.active
                && ShapePlacementState.INSTANCE.active
                && !ShapePlacementState.INSTANCE.replayGlobal(false)) {
            ShapePlacementState.INSTANCE.step(false);
            return;
        }
        if (!ClipboardPlacementState.INSTANCE.active && MoveToolState.INSTANCE.step(false)) return;
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.STAMP
                && !ClipboardPlacementState.INSTANCE.active
                && StampBrushInput.INSTANCE.step(false)) return;
        if (editingLasso()) {
            LassoSelectToolState.INSTANCE.step(false);
            return;
        }
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH
                && !ClipboardPlacementState.INSTANCE.active
                && PathToolState.INSTANCE.changeStep(false)) return;
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.MODELLING
                && !ClipboardPlacementState.INSTANCE.active
                && ModellingToolState.INSTANCE.changeStep(false)) return;
        if (ClipboardPlacementState.INSTANCE.active) {
            ClipboardPlacementState.INSTANCE.changeStep(-1);
            return;
        }
        if (!EditorWork.active()) undoHistory();
    }

    public static void undoHistory() {
        ClientEditHistory history = ClientEditHistory.INSTANCE;
        if (history.busy() || history.stepSelection(false)) return;
        List<int[]> before = history.peekUndo();
        if (before == null) return;
        int[][] expected = history.peekUndoExpected();
        int mismatches = countMismatches(expected);
        if (mismatches > 0) {
            ConflictPopup.INSTANCE.show(
                    mismatches,
                    () -> {
                        BlockSender.sendChunkedSkipHistory(before, history.onReplay(false));
                    },
                    history::commitUndo);
        } else {
            BlockSender.sendChunkedSkipHistory(before, history.onReplay(false));
        }
    }

    public static void redo() {
        if (github.thehighcruw.dimensium.editor.window.ReelSupport.AVAILABLE
                && github.thehighcruw.dimensium.editor.window.ReelPanel.history(true)) return;
        if (StackPlacement.INSTANCE.active()) {
            if (StackPlacement.INSTANCE.hasStep(true)) {
                StackPlacement.INSTANCE.changeStep(true);
                return;
            }
            if (!StackPlacement.INSTANCE.canReplay()) return;
            StackPlacement.INSTANCE.cancel();
        }
        if (!ClipboardPlacementState.INSTANCE.active
                && ShapePlacementState.INSTANCE.active
                && !ShapePlacementState.INSTANCE.replayGlobal(true)) {
            ShapePlacementState.INSTANCE.step(true);
            return;
        }
        if (!ClipboardPlacementState.INSTANCE.active && MoveToolState.INSTANCE.step(true)) return;
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.STAMP
                && !ClipboardPlacementState.INSTANCE.active
                && StampBrushInput.INSTANCE.step(true)) return;
        if (editingLasso()) {
            LassoSelectToolState.INSTANCE.step(true);
            return;
        }
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH
                && !ClipboardPlacementState.INSTANCE.active
                && PathToolState.INSTANCE.changeStep(true)) return;
        if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.MODELLING
                && !ClipboardPlacementState.INSTANCE.active
                && ModellingToolState.INSTANCE.changeStep(true)) return;
        if (ClipboardPlacementState.INSTANCE.active) {
            ClipboardPlacementState.INSTANCE.changeStep(1);
            return;
        }
        ClientEditHistory history = ClientEditHistory.INSTANCE;
        if (EditorWork.active() || history.busy() || history.stepSelection(true)) return;
        List<int[]> after = history.peekRedo();
        if (after == null) return;
        int[][] expected = history.peekRedoExpected();
        int mismatches = countMismatches(expected);
        if (mismatches > 0) {
            ConflictPopup.INSTANCE.show(
                    mismatches,
                    () -> {
                        BlockSender.sendChunkedSkipHistory(after, history.onReplay(true));
                    },
                    history::commitRedo);
        } else {
            BlockSender.sendChunkedSkipHistory(after, history.onReplay(true));
        }
    }

    public static boolean canCopy() {
        SelectionState sel = SelectionState.INSTANCE;
        return !sel.pendingPos1 && (sel.boxConfirmed || sel.hasSelection());
    }

    public static boolean prepareCopySelection() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!canCopy()) return false;
        if (sel.boxConfirmed) {
            BoxSelectToolState box = BoxSelectToolState.INSTANCE;
            if (sel.pendingPos.y() < 0
                    || sel.pendingPos.y() > 255
                    || sel.pendingPos2.y() < 0
                    || sel.pendingPos2.y() > 255) {
                StatusBar.INSTANCE.showMessage("dimensium.clipboard.box_height");
                return false;
            }
            // Avoid materializing an oversized box just to reject it. Subtract and intersect
            // can still produce a small result from a large box.
            if ((box.booleanOp == BooleanOp.ADD || box.booleanOp == BooleanOp.REPLACE)
                    && !SelectionState.fitsCopyLimit(
                            sel.pendingPos.minus(sel.pendingPos2).abs().plus(1))) {
                StatusBar.INSTANCE.showMessage("dimensium.clipboard.too_large", DimensiumConfig.maxCopyVolume);
                return false;
            }
            GuiDimensiumOverlay.commitBoxSelection(sel, box);
        }
        return sel.hasSelection();
    }

    public static boolean copy() {
        return copy(false);
    }

    private static boolean copy(boolean cutting) {
        if (!prepareCopySelection()) return false;
        if (DimensiumConfig.forceErase) {
            if (!RemoteSelection.copyAvailable(cutting)) StatusBar.INSTANCE.showMessage("dimensium.remote.failed");
            return false;
        }
        SelectionState sel = SelectionState.INSTANCE;
        var result = sel.captureFromWorld(Minecraft.getMinecraft().theWorld);
        if (result != SelectionState.CaptureResult.SUCCESS) {
            if (result == SelectionState.CaptureResult.UNLOADED && RemoteSelection.requestCopy(cutting)) return false;
            reportCaptureFailure(result);
            return false;
        }
        RemoteSelection.cancel();
        ClipboardPlacementState.INSTANCE.cancel();
        StatusBar.INSTANCE.showMessage("dimensium.clipboard.copied", sel.clipboard.size());
        return true;
    }

    public static void reportCaptureFailure(SelectionState.CaptureResult result) {
        Vec3DInt pos = SelectionState.INSTANCE.captureFailure;
        String key =
                switch (result) {
                    case TOO_LARGE -> "dimensium.clipboard.too_large";
                    case UNSUPPORTED -> "dimensium.work.unsupported";
                    case UNLOADED -> "dimensium.clipboard.unloaded";
                    default -> "dimensium.clipboard.empty";
                };
        if (pos != null
                && (result == SelectionState.CaptureResult.UNSUPPORTED
                        || result == SelectionState.CaptureResult.UNLOADED))
            StatusBar.INSTANCE.showMessage(key + "_at", pos.x(), pos.y(), pos.z());
        else StatusBar.INSTANCE.showMessage(key, DimensiumConfig.maxCopyVolume);
    }

    public static void fillActive() {
        var sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        var active = SelectedBlockState.INSTANCE;
        if (active.selectedBlock == null && !active.selectedIsAir) {
            long version = sel.renderVersion;
            OverlayRenderer.picker.open(block -> {
                if (sel.renderVersion != version || block == null) return;
                PaletteWindow.INSTANCE.applyPickedBlock(block);
                fillActive();
            });
            return;
        }
        var material = active.material();
        if (material == null) return;
        List<int[]> ops = new ArrayList<>(sel.size());
        for (long key : sel.getSelectedBlocks()) ops.add(TileMaterial.operation(SelectionState.unpack(key), material));
        BlockSender.sendFiltered(ops, false, I18n.format("dimensium.action.fill"), null);
    }

    public static void erase() {
        erase(DimensiumConfig.forceErase);
    }

    public static void erase(boolean force) {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        long version = sel.renderVersion;
        BlockSender.sendFiltered(
                SelectionOps.selectionToAirOps(sel, force),
                false,
                I18n.format("dimensium.action.erase"),
                (tx, done) -> {
                    if (sel.renderVersion == version) sel.clearSelection();
                });
    }

    public static void cut() {
        if (!copy(true)) return;
        SelectionState sel = SelectionState.INSTANCE;
        if (sel.tileCount > 0) {
            if (sel.tileArchive == null) {
                long version = sel.renderVersion;
                sel.onArchive = () -> {
                    if (sel.renderVersion == version && DimensiumEditorMode.INSTANCE.isActive())
                        cutCaptured(sel, false);
                };
                StatusBar.INSTANCE.showMessage("dimensium.clipboard.cut_tile");
                return;
            }
            if (sel.tileArchive.length == 0) {
                StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
                return;
            }
        }
        cutCaptured(sel, false);
    }

    static void cutCaptured(SelectionState sel, boolean remote) {
        try {
            ClientEditHistory.INSTANCE.backupCut(sel);
        } catch (IOException e) {
            Dimensium.logger.warn("Cut cancelled because the recovery file could not be saved", e);
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.backup_failed");
            return;
        }
        // Never erase positions that weren't captured (including air on the client).
        Vec3DInt origin = sel.min();
        List<int[]> removals = new ArrayList<>(sel.clipboard.size());
        for (long key : sel.clipboard.keySet()) {
            Vec3DInt pos = origin.plus(SelectionState.decodeClipboardKey(key));
            int snapshot = sel.clipboard.get(key).snapshot();
            removals.add(
                    remote && snapshot == 0
                            ? SourceGuard.expect(pos.toBlockOp(0, 0), sel.clipboard.get(key))
                            : snapshot == 0
                                    ? pos.toBlockOp(0, 0)
                                    : new int[] {pos.x(), pos.y(), pos.z(), 0, 0, snapshot, 49});
        }
        long version = sel.renderVersion;
        BlockSender.sendFiltered(removals, false, I18n.format("dimensium.action.cut"), (tx, done) -> {
            if (sel.renderVersion == version) sel.clearSelection();
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.cut_saved");
        });
    }

    public static boolean loadBlueprint(Blueprint blueprint, boolean pasteNow) {
        var unavailable = new SelectionState();
        if (!blueprint.copyToClipboard(SelectionState.INSTANCE, unavailable)) {
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.empty");
            return false;
        }
        ClipboardPlacementState.INSTANCE.cancel();
        if (unavailable.clipboard != null) previewClipboard(unavailable);
        else if (pasteNow) paste();
        return true;
    }

    public static void previewClipboard(SelectionState sel) {
        var placement = ClipboardPlacementState.INSTANCE;
        placement.start(sel, CameraTarget.pastePosition(sel.clipDim), Minecraft.getMinecraft().theWorld);
        if (placement.missingTiles > 0)
            StatusBar.INSTANCE.showMessage(
                    placement.offsets.isEmpty()
                            ? "dimensium.clipboard.unavailable"
                            : "dimensium.clipboard.missingTiles",
                    placement.missingTiles);
        else StatusBar.INSTANCE.showMessage("dimensium.clipboard.place");
    }

    public static void paste() {
        ClipboardPlacementState placement = ClipboardPlacementState.INSTANCE;
        if (placement.active) {
            GuiDimensiumOverlay.confirmClipboardPlacement();
            return;
        }
        SelectionState sel = SelectionState.INSTANCE;
        if (sel.clipboard == null || sel.clipboard.isEmpty()) return;
        previewClipboard(sel);
    }

    public static void drain() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        World world = Minecraft.getMinecraft().theWorld;
        BlockSender.sendChunked(SelectionOps.drainOps(sel, world), I18n.format("dimensium.action.op.drain"));
    }

    public static void fillNearest() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        World world = Minecraft.getMinecraft().theWorld;
        BlockSender.sendChunked(
                SelectionOps.fillNearestOps(sel, world), I18n.format("dimensium.action.op.fill_nearest"));
    }

    public static void hollow() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        BlockSender.sendChunked(SelectionOps.hollowOps(sel), I18n.format("dimensium.action.op.hollow"));
    }

    public static void fillGaps() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        World world = Minecraft.getMinecraft().theWorld;
        SelectedBlockState sbs = SelectedBlockState.INSTANCE;
        BlockSender.sendChunked(
                SelectionOps.fillGapsOps(sel, world, sbs.material()), I18n.format("dimensium.action.op.fill_gaps"));
    }

    public static void simulateGravity() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        World world = Minecraft.getMinecraft().theWorld;
        BlockSender.sendChunked(
                SelectionOps.simulateGravityOps(sel, world), I18n.format("dimensium.action.op.simulate_gravity"));
    }

    public static void triggerUpdates() {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()) return;
        World world = Minecraft.getMinecraft().theWorld;
        BlockSender.sendChunked(
                SelectionOps.triggerUpdatesOps(sel, world), I18n.format("dimensium.action.op.trigger_updates"));
    }

    public static void generateColourField(int includeMask) {
        generateColourField(includeMask, null);
    }

    public static boolean generateColourField(int includeMask, Runnable after) {
        SelectionState sel = SelectionState.INSTANCE;
        return includeMask != 0
                && sel.hasSelection()
                && BlockSender.submitOperator(
                        SelectionOps.generateColourFieldOps(sel, includeMask),
                        I18n.format("dimensium.action.op.colour_field"),
                        after);
    }

    public static void saveBlueprint() {
        SelectionState sel = SelectionState.INSTANCE;
        if (sel.clipboard == null || sel.clipboard.isEmpty()) return;
        ClipboardWindow.INSTANCE.requestBlueprintOpen();
    }

    public static int countMismatches(int[][] expected) {
        if (expected == null) return 0;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) return 0;
        int count = 0;
        for (int[] b : expected) {
            int curId = Block.getIdFromBlock(mc.theWorld.getBlock(b[0], b[1], b[2]));
            int curMeta = mc.theWorld.getBlockMetadata(b[0], b[1], b[2]);
            if (curId != b[3] || curMeta != b[4]) count++;
        }
        return count;
    }
}
