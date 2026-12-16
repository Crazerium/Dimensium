/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

/** Repeat a snapshot of the selection without replacing the clipboard or changing the original selection. */
public final class StackPlacement {

    public static final StackPlacement INSTANCE = new StackPlacement();
    public final TranslationGizmo arrows = new TranslationGizmo();
    private List<int[]> source;
    private long version;
    private Vec3DDouble center;
    private Vec3DInt size;
    private Vec3DInt step = Vec3DInt.ZERO;
    private Vec3DInt dragStep;
    private int count;
    private int initialCount;
    public ChangeProposal preview;

    private StackPlacement() {}

    public boolean active() {
        if (source != null && version != SelectionState.INSTANCE.renderVersion) cancel();
        return source != null;
    }

    public boolean available() {
        return !active()
                && !EditorWork.active()
                && EditorActions.canCopy()
                && !ClipboardPlacementState.INSTANCE.active
                && !ShapePlacementState.INSTANCE.active
                && !MoveSelectionState.INSTANCE.active
                && !MoveToolState.INSTANCE.active
                && ChangeProposal.getActiveDrag() == null;
    }

    public void start() {
        if (!available() || !EditorActions.prepareCopySelection()) return;
        SelectionState sel = SelectionState.INSTANCE;
        List<int[]> snapshot = new ArrayList<>();
        SelectionState.CaptureResult result = sel.readSelection(
                Minecraft.getMinecraft().theWorld,
                (pos, data) -> snapshot.add(pos.toBlockOp(Block.getIdFromBlock(data.block()), data.meta())));
        if (result != SelectionState.CaptureResult.SUCCESS) {
            switch (result) {
                case UNLOADED -> StatusBar.INSTANCE.showMessage("dimensium.clipboard.unloaded");
                case TOO_LARGE ->
                    StatusBar.INSTANCE.showMessage("dimensium.clipboard.too_large", DimensiumConfig.maxCopyVolume);
                default -> StatusBar.INSTANCE.showMessage("dimensium.clipboard.empty");
            }
            return;
        }
        DimensiumEditorMode.INSTANCE.selectTool(Tool.POINTER);
        cancel();
        source = snapshot;
        version = sel.renderVersion;
        size = Vec3DInt.from(sel.width(), sel.height(), sel.depth());
        center = sel.min().toDouble().plus(size.toDouble().times(0.5));
    }

    public Vec3DDouble center() {
        return center;
    }

    public Vec3DInt offset() {
        return step.times(count);
    }

    public int count() {
        return Math.abs(count);
    }

    public void beginDrag(int x, int y) {
        dragStep = switch (arrows.hoveredAxis) {
            case X -> Vec3DInt.from(size.x(), 0, 0);
            case Y -> Vec3DInt.from(0, size.y(), 0);
            case Z -> Vec3DInt.from(0, 0, size.z());
            default -> Vec3DInt.ZERO;
        };
        initialCount = dragStep.equals(step) ? count : 0;
        arrows.startDrag(x, y, center, center, Vec3DFloat.ZERO);
    }

    public void drag(int x, int y) {
        if (!arrows.isDragging()) return;
        Vec3DDouble pos = arrows.updateDrag(x, y);
        if (pos == null) return;
        Vec3DDouble axis = dragStep.toDouble();
        double distance = pos.minus(center).dot(axis) / axis.length();
        if (Math.abs(distance) < 0.1) {
            if (dragStep.equals(step)) update(dragStep, initialCount);
            return;
        }
        int copies = (int) Math.ceil(Math.abs(distance) / axis.length());
        update(dragStep, initialCount + (distance < 0 ? -copies : copies));
    }

    private void update(Vec3DInt stride, int copies) {
        if (step.equals(stride) && count == copies) return;
        step = stride;
        count = copies;
        preview = null;
        if (error() != null || count == 0 || (long) source.size() * count() > DimensiumConfig.maxGhostBlocks) return;
        preview = ChangeProposal.fromBlockList(new StackCopies(source, step, count));
    }

    public String error() {
        if ((long) source.size() * count() > DimensiumConfig.maxStackBlocks) return "dimensium.stack.limit";
        SelectionState sel = SelectionState.INSTANCE;
        int dy = offset().y();
        if (sel.minY() + dy < 0 || sel.maxY() + dy > 255) return "dimensium.clipboard.height";
        return null;
    }

    public void confirm() {
        if (!active() || count == 0) return;
        if (error() != null) {
            StatusBar.INSTANCE.showMessage(error(), DimensiumConfig.maxStackBlocks);
            return;
        }
        if (EditorWork.active()) return;
        StackCopies copies = new StackCopies(source, step, count);
        String action = I18n.format("dimensium.op.stack");
        ToolMask mask = ToolMaskRegistry.INSTANCE.getActiveMask();
        if (mask != null && mask.getRole().appliesToDestination()) EditorWork.place(copies.size(), copies::get, action);
        else BlockSender.sendChunkedLazy(() -> new ArrayList<>(copies), action);
        cancel();
    }

    public void cancel() {
        source = null;
        preview = null;
        step = Vec3DInt.ZERO;
        count = 0;
        arrows.reset();
    }
}
