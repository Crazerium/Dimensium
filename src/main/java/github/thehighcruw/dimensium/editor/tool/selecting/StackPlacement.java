/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.handler.NumericInput;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionTransforms;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.input.Keyboard;

/** Repeat a snapshot of the selection without replacing the clipboard or changing the original selection. */
public final class StackPlacement {

    public static final StackPlacement INSTANCE = new StackPlacement();
    public final TranslationGizmo arrows = new TranslationGizmo();
    private List<int[]> source;
    private long version;
    private Vec3DDouble center;
    private Vec3DInt size;
    private int gap;
    private boolean directionEntered;
    private Vec3DDouble dragOrigin;

    public int gap() {
        return gap;
    }

    public void gap(int amount) {
        gap = Math.max(0, Math.min(4096, amount));
        refreshPreview();
    }

    private Vec3DInt stride() {
        return size.plus(gap);
    }

    private Vec3DInt counts = Vec3DInt.ZERO;
    private Vec3DInt dragBase;
    private int axis;
    private boolean expanding;
    private String digits = "";
    private final Deque<Vec3DInt> undo = new ArrayDeque<>();
    private final Deque<Vec3DInt> redo = new ArrayDeque<>();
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
                && (!MoveSelectionState.INSTANCE.active || MoveSelectionState.INSTANCE.autoEdit)
                && !MoveToolState.INSTANCE.active
                && ChangeProposal.getActiveDrag() == null;
    }

    public void start() {
        start(false);
    }

    public void start(boolean expand) {
        if (!available() || !EditorActions.prepareCopySelection()) return;
        if (MoveSelectionState.INSTANCE.autoEdit) MoveSelectionState.INSTANCE.cancel();
        SelectionState sel = SelectionState.INSTANCE;
        List<int[]> snapshot = new ArrayList<>();
        if (!expand) {
            SelectionState.CaptureResult result = sel.readSelection(
                    Minecraft.getMinecraft().theWorld, (pos, data) -> snapshot.add(data.operation(pos, data.meta())));
            if (result != SelectionState.CaptureResult.SUCCESS) {
                switch (result) {
                    case UNSUPPORTED -> StatusBar.INSTANCE.showMessage("dimensium.work.unsupported");
                    case UNLOADED -> StatusBar.INSTANCE.showMessage("dimensium.clipboard.unloaded");
                    case TOO_LARGE ->
                        StatusBar.INSTANCE.showMessage("dimensium.clipboard.too_large", DimensiumConfig.maxCopyVolume);
                    default -> StatusBar.INSTANCE.showMessage("dimensium.clipboard.empty");
                }
                return;
            }
        }
        // Keep the tool selected. Stack owns input until confirmation or cancellation.
        cancel();
        expanding = expand;
        source = snapshot;
        version = sel.renderVersion;
        size = Vec3DInt.from(sel.width(), sel.height(), sel.depth());
        center = sel.min().toDouble().plus(size.toDouble().times(0.5));
    }

    public BoxFace face;

    public void hover(int x, int y, EntityLivingBase viewer) {
        if (!expanding) {
            arrows.updateHover(x, y, viewer, center(), Vec3DFloat.ZERO);
            return;
        }
        // Keep the handle reachable when it extends past the projected face.
        if (face != null) {
            arrows.updateHover(x, y, viewer, center(), Vec3DFloat.ZERO, face.axis());
            if (arrows.hoveredAxis != TranslationGizmo.Axis.NONE) return;
        }
        var ray = arrows.getProjection().unprojectRay(x, y);
        face = ray == null ? null : BoxFace.hit(ray.origin(), ray.dir(), SelectionState.INSTANCE.min(), size);
        arrows.hoveredAxis = TranslationGizmo.Axis.NONE;
        if (face != null) {
            arrows.axisFlip[face.axis()] = face.sign();
            arrows.hoveredAxis = switch (face.axis()) {
                case 0 -> TranslationGizmo.Axis.X;
                case 1 -> TranslationGizmo.Axis.Y;
                default -> TranslationGizmo.Axis.Z;
            };
        }
    }

    public Vec3DDouble center() {
        if (expanding && face != null) return face.center().plus(offset().toDouble());
        return center.plus(offset().toDouble());
    }

    public Vec3DInt offset() {
        return expanding ? counts : counts.times(stride());
    }

    public boolean expanding() {
        return expanding;
    }

    private String prefix = "";
    private long due;

    public Vec3DDouble origin() {
        return center;
    }

    public String input() {
        return prefix + digits;
    }

    public long count() {
        return StackCopies.copies(counts);
    }

    public boolean typing() {
        return !digits.isEmpty();
    }

    private void changed() {
        due = directionEntered && DimensiumConfig.stackAutoApply
                ? System.nanoTime() + (long) (1_000_000_000L * DimensiumConfig.stackDelay)
                : 0;
    }

    public void tick(boolean accepting) {
        if (!accepting) {
            due = 0;
            return;
        }
        if (due != 0 && System.nanoTime() >= due) {
            due = 0;
            confirm();
        }
    }

    public boolean validInput() {
        if (!typing()) return true;
        float value = NumericInput.evaluate(digits);
        return directionEntered && value >= 0 && value <= 4096;
    }

    public boolean inputKey(int key, char eventChar) {
        if (arrows.isDragging()) return false;
        if (key == Keyboard.KEY_BACK) {
            if (typing()) digits = digits.substring(0, digits.length() - 1);
            else if (directionEntered) {
                String original = prefix;
                changeStep(false);
                digits = original.substring(0, original.length() - 2);
                directionEntered = false;
                prefix = "";
            }
            changed();
            return true;
        }
        String name = Keyboard.getKeyName(key);
        if (name == null) return false;
        if (name.startsWith("NUMPAD")) name = name.substring(6);
        char c = name.length() == 1 ? Character.toLowerCase(name.charAt(0)) : 0;
        if ("0123456789-+.,*/".indexOf(eventChar) >= 0) c = eventChar;
        if ("0123456789-+.,*/".indexOf(c) >= 0) {
            if (digits.length() < 40) digits += c == ',' ? '.' : c;
            changed();
            return true;
        }
        if (!typing() || directionEntered || "udlrfbnswe".indexOf(c) < 0) return false;
        float value = NumericInput.evaluate(digits);
        if (!Float.isFinite(value) || Math.abs(value) > 999999 || Math.round(value) == 0) return true;
        var cam = FreecamState.INSTANCE.cameraEntity;
        if (cam == null) return false;
        Vec3DInt dir = StackDirection.resolve(c, cam.rotationYaw, cam.rotationPitch);
        if (dir == null) {
            StatusBar.INSTANCE.showMessage("dimensium.stack.ambiguous");
            return true;
        }
        int dim = dir.x() != 0 ? 0 : dir.y() != 0 ? 1 : 2;
        Vec3DInt next = (expanding ? Vec3DInt.ZERO : counts).withAxis(dim, Math.round(value) * dir.get(dim));
        if (next.equals(counts)) return true;
        prefix = expanding ? "" : digits + Character.toUpperCase(c) + " ";
        digits = "";
        remember(counts);
        counts = next;
        directionEntered = !expanding;
        refreshPreview();
        changed();
        return true;
    }

    public void beginDrag(int x, int y) {
        axis = switch (arrows.hoveredAxis) {
            case X -> 0;
            case Y -> 1;
            case Z -> 2;
            default -> -1;
        };
        if (axis < 0) return;
        digits = "";
        due = 0;
        directionEntered = false;
        prefix = "";
        dragBase = counts;
        dragOrigin = center();
        arrows.startDrag(x, y, dragOrigin, dragOrigin, Vec3DFloat.ZERO);
    }

    public void drag(int x, int y) {
        if (!arrows.isDragging()) return;
        Vec3DDouble pos = arrows.updateDrag(x, y);
        if (pos == null) return;
        double distance =
                pos.minus(dragOrigin).dot(Vec3DInt.ZERO.withAxis(axis, 1).toDouble());
        int delta = Math.abs(distance) < 0.1
                ? 0
                : (int) Math.copySign(
                        Math.min(999999, Math.ceil(Math.abs(distance) / (expanding ? 1 : stride().get(axis)))),
                        distance);
        int n = Math.max(-999999, Math.min(999999, dragBase.get(axis) + delta));
        Vec3DInt next = delta == 0 ? dragBase : (expanding ? Vec3DInt.ZERO : dragBase).withAxis(axis, n);
        if (next.equals(counts)) return;
        counts = next;
        if (DimensiumConfig.liveStackPreview) refreshPreview();
        else preview = null;
    }

    public void endDrag() {
        if (!arrows.isDragging()) return;
        arrows.endDrag();
        if (!counts.equals(dragBase)) {
            remember(dragBase);
            if (expanding ? DimensiumConfig.expandOnRelease : DimensiumConfig.stackConfirmRelease) {
                confirm();
                return;
            }
        }
        refreshPreview();
    }

    private void remember(Vec3DInt previous) {
        undo.push(previous);
        if (undo.size() > 64) undo.removeLast();
        redo.clear();
    }

    public int steps(boolean forward) {
        return (forward ? redo : undo).size();
    }

    public boolean hasStep(boolean forward) {
        if (typing() || arrows.isDragging()) return !forward;
        return !(forward ? redo : undo).isEmpty();
    }

    public void changeStep(boolean forward) {
        if (!hasStep(forward)) return;
        due = 0;
        if (typing()) {
            digits = "";
            return;
        }
        directionEntered = false;
        prefix = "";
        if (arrows.isDragging()) {
            arrows.endDrag();
            if (!counts.equals(dragBase)) {
                redo.clear();
                redo.push(counts);
            }
            counts = dragBase;
        } else {
            Deque<Vec3DInt> from = forward ? redo : undo;
            (forward ? undo : redo).push(counts);
            counts = from.pop();
        }
        refreshPreview();
    }

    private void refreshPreview() {
        preview = null;
        if (expanding
                || count() == 0
                || error() != null
                || count() > DimensiumConfig.stackPreviewCopies
                || count() * source.size() > Math.min(8192, DimensiumConfig.maxGhostBlocks)) return;
        preview = ChangeProposal.fromBlockList(new StackCopies(source, stride(), counts));
    }

    public String error() {
        if (!expanding)
            for (int a = 0; a < 3; a++)
                if (Math.abs((long) counts.get(a) * stride().get(a)) > 29999999) return "dimensium.stack.limit";
        if (!expanding && count() > DimensiumConfig.maxStackBlocks / Math.max(1, source.size()))
            return "dimensium.stack.limit";
        SelectionState sel = SelectionState.INSTANCE;
        int dy = offset().y();
        if (sel.minY() + dy < 0 || sel.maxY() + dy > 255) return "dimensium.clipboard.height";
        return null;
    }

    public void confirm() {
        if (!active() || count() == 0) return;
        due = 0;
        if (!validInput()) return;
        if (typing() && directionEntered) {
            gap(Math.round(NumericInput.evaluate(digits)));
            digits = "";
        }
        if (typing()) return;
        if (error() != null) {
            StatusBar.INSTANCE.showMessage(error(), DimensiumConfig.maxStackBlocks);
            return;
        }
        if (EditorWork.active()) return;
        if (expanding) {
            SelectionState sel = SelectionState.INSTANCE;
            var extra = SelectionTransforms.extend(sel.getSelectedBlocks(), counts, DimensiumConfig.maxStackBlocks);
            if (extra == null) {
                StatusBar.INSTANCE.showMessage("dimensium.stack.limit", DimensiumConfig.maxStackBlocks);
                return;
            }
            cancel();
            sel.applyOp(extra, BooleanOp.ADD);
            return;
        }
        StackCopies copies = new StackCopies(source, stride(), counts);
        String action = I18n.format("dimensium.op.stack");
        ToolMask mask = ToolMaskRegistry.INSTANCE.getActiveMask();
        var select = DimensiumConfig.selectOnStack ? BlockSender.selectAfter(true) : null;
        if (mask != null && mask.getRole().appliesToDestination())
            EditorWork.place(copies.size(), copies::get, action, select);
        else BlockSender.sendChunkedLazy(() -> new ArrayList<>(copies), action, select);
        cancel();
    }

    public void cancel() {
        source = null;
        due = 0;
        prefix = "";
        preview = null;
        counts = Vec3DInt.ZERO;
        digits = "";
        expanding = false;
        gap = 0;
        directionEntered = false;
        undo.clear();
        redo.clear();
        arrows.reset();
        face = null;
        java.util.Arrays.fill(arrows.axisFlip, 1f);
    }
}
