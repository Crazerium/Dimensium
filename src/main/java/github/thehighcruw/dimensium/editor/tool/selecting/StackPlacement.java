/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.handler.AnchorSnap;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.handler.NumericInput;
import github.thehighcruw.dimensium.editor.handler.RemoteSelection;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionTransforms;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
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
    public final TranslationGizmo arrows = new TranslationGizmo(false);
    public final RotationGizmo ring = new RotationGizmo();
    private Vec3DFloat angles = Vec3DFloat.ZERO, rotationStart = Vec3DFloat.ZERO;
    private int directionAxis, directionSign = 1;
    private boolean rotateCopies;
    private List<int[]> rotated, rotatedFrom;
    private Vec3DInt dragVector;

    public boolean dragging() {
        return arrows.isDragging() || ring.isDragging();
    }

    public Vec3DFloat angles() {
        return angles;
    }

    public boolean rotateCopies() {
        return rotateCopies;
    }

    public void rotateCopies(boolean value) {
        rotateCopies = value;
        checkedSource = null;
        refreshPreview();
    }

    private List<int[]> copySource() {
        if (!rotateCopies || vector == null || angles.equals(Vec3DFloat.ZERO)) return source;
        if (rotated == null || rotatedFrom != source) {
            rotated = StackCopies.rotated(source, new SelectionRotation(center, angles));
            rotatedFrom = source;
        }
        return rotated;
    }

    private Vec3DFloat direction(int a) {
        return Mat3DFloat.fromEulerDeg(angles.x(), angles.y(), angles.z())
                .mul(Vec3DInt.ZERO.withAxis(a, 1).toFloat());
    }

    private void orient(Vec3DFloat next) {
        if (angles.equals(next) || source == null || source.isEmpty()) return;
        angles = next;
        rotated = null;
        checkedSource = null;
        vector = StackCopies.projectedStep(copySource(), direction(directionAxis))
                .times(directionSign);
        refreshPreview();
    }

    private List<int[]> source;
    private List<int[]> snapshot;
    private Vec3DInt layerSigns;
    private String sourceMask;
    private boolean singleLayer;
    private long version;
    private long captureId;
    private Draft pendingDraft;
    private Vec3DDouble center;
    private Vec3DInt size;
    private int gap;
    private Vec3DInt vector;
    private long orientedVersion = -1;
    private final Vec3DFloat[] axes = new Vec3DFloat[3];

    public void rememberAxes(long selectionVersion, Mat3DFloat rotation, Vec3DFloat scale, boolean worldScale) {
        orientedVersion = selectionVersion;
        for (int i = 0; i < 3; i++) {
            var axis = Vec3DInt.ZERO.withAxis(i, 1).toFloat();
            var transformed = worldScale ? rotation.mul(axis).times(scale) : rotation.mul(axis.times(scale));
            axes[i] = transformed.lengthSq() < .000001f ? axis : transformed.normalize();
        }
    }

    public boolean hasSelectionAxes() {
        return orientedVersion == version;
    }

    public void alongAxis(int axis) {
        if (vector == null || !hasSelectionAxes() || source == null || source.isEmpty()) return;
        var direction = axes[axis];
        var value = StackCopies.projectedStep(source, direction);
        vector = Vec3DInt.from(
                Math.max(-4096, Math.min(4096, value.x())),
                Math.max(-4096, Math.min(4096, value.y())),
                Math.max(-4096, Math.min(4096, value.z())));
        refreshPreview();
    }

    public Vec3DInt vector() {
        return vector;
    }

    public int lineCount() {
        return counts.x();
    }

    public void customLine(boolean enabled) {
        if (singleLayer || expanding) return;
        resetDraft();
        if (enabled) vector = Vec3DInt.from(size.x(), 0, 0);
    }

    public void lineStep(int axis, int value) {
        if (vector == null) return;
        vector = vector.withAxis(axis, Math.max(-4096, Math.min(value, 4096)));
        refreshPreview();
    }

    public void lineCount(int amount) {
        if (vector == null) return;
        var next = Vec3DInt.from(Math.max(0, Math.min(4096, amount)), 0, 0);
        if (counts.equals(next)) return;
        remember(counts);
        counts = next;
        refreshPreview();
    }

    private StackCopies makeCopies() {
        return vector == null
                ? new StackCopies(source, stride(), counts)
                : new StackCopies(copySource(), vector, lineCount());
    }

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
        return singleLayer ? Vec3DInt.from(1 + gap, 1 + gap, 1 + gap) : size.plus(gap);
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
        cancel();
        expanding = expand;
        version = sel.renderVersion;
        size = Vec3DInt.from(sel.width(), sel.height(), sel.depth());
        center = sel.min().toDouble().plus(size.toDouble().times(0.5));
        if (expand) source = java.util.Collections.emptyList();
        else captureSource();
    }

    private static String sourceMaskName(ToolMask mask) {
        return mask != null && mask.getRole().appliesToSource() ? mask.toMaskString() : null;
    }

    private boolean captureSource() {
        long request = ++captureId;
        var world = Minecraft.getMinecraft().theWorld;
        var mask = ToolMaskRegistry.INSTANCE.getActiveMask();
        sourceMask = sourceMaskName(mask);
        var blocks = new ArrayList<int[]>();
        var result = SelectionState.INSTANCE.readStack(
                world,
                (pos, data) -> blocks.add(data.operation(pos, data.meta())),
                DimensiumConfig.stackIncludeAir,
                sourceMask == null ? null : pos -> mask.test(world, pos));
        if (result == SelectionState.CaptureResult.UNLOADED
                || DimensiumConfig.forceErase && result == SelectionState.CaptureResult.UNSUPPORTED) {
            var root = sourceMask == null ? null : mask.getRoot();
            boolean air = DimensiumConfig.stackIncludeAir;
            String name = sourceMask;
            source = snapshot = null;
            preview = null;
            boolean partial = DimensiumConfig.forceErase;
            if (RemoteSelection.forStack(air, root, data -> {
                if (captureId != request || !available()) return;
                if (air != DimensiumConfig.stackIncludeAir
                        || !java.util.Objects.equals(name, sourceMaskName(ToolMaskRegistry.INSTANCE.getActiveMask()))) {
                    StatusBar.INSTANCE.showMessage("dimensium.stack.mask_changed");
                    cancel();
                    return;
                }
                var rows = new ArrayList<int[]>();
                for (long key : SelectionState.INSTANCE.getSelectedBlocks()) {
                    var item = data.get(key);
                    if (item == null && (partial || !air || root != null)) continue;
                    if (item == null) item = SelectionState.BlockData.AIR;
                    var pos = SelectionState.unpack(key);
                    rows.add(item.operation(pos, item.meta()));
                }
                source = snapshot = rows;
                singleLayer = DimensiumConfig.stackSingleLayer;
                layerSigns = null;
                if (pendingDraft != null) restoreCounts(pendingDraft);
                pendingDraft = null;
                updateLayer();
                refreshPreview();
            })) return false;
        }
        if (result != SelectionState.CaptureResult.SUCCESS && result != SelectionState.CaptureResult.EMPTY) {
            EditorActions.reportCaptureFailure(result);
            cancel();
            return false;
        }
        source = snapshot = blocks;
        layerSigns = null;
        singleLayer = DimensiumConfig.stackSingleLayer;
        return true;
    }

    public void restartLayer() {
        resetDraft();
        singleLayer = DimensiumConfig.stackSingleLayer;
        layerSigns = null;
        source = snapshot;
    }

    public void refreshSource() {
        if (captureSource()) refreshPreview();
    }

    private void updateLayer() {
        if (!singleLayer) return;
        var signs = counts.signum();
        if (signs.equals(layerSigns)) return;
        layerSigns = signs;
        source = StackCopies.layer(snapshot, SelectionState.INSTANCE.min(), size, signs);
    }

    public BoxFace face;
    private BoxFace movingFace;

    public Vec3DInt lowerOffset() {
        if (!expanding || movingFace == null) return Vec3DInt.ZERO.min(offset());
        int a = movingFace.axis(), fixed = movingFace.sign() > 0 ? 0 : size.get(a);
        int target = size.get(a) - fixed + counts.get(a);
        return Vec3DInt.ZERO.withAxis(
                a, target == fixed && movingFace.sign() < 0 ? fixed - 1 : Math.min(fixed, target));
    }

    public Vec3DInt previewSize() {
        if (!expanding || movingFace == null) return size.plus(offset().abs());
        int a = movingFace.axis();
        return size.withAxis(a, Math.max(1, Math.abs(size.get(a) + counts.get(a) * movingFace.sign())));
    }

    public void hover(int x, int y, EntityLivingBase viewer) {
        if (!expanding) {
            arrows.updateHover(x, y, viewer, center(), angles);
            if (vector != null && arrows.hoveredAxis == TranslationGizmo.Axis.NONE)
                ring.updateHover(x, y, viewer, origin(), angles);
            else ring.hoveredAxis = RotationGizmo.Axis.NONE;
            return;
        }
        // Keep the handle reachable when it extends past the projected face.
        if (movingFace != null && count() > 0) {
            face = movingFace;
            arrows.updateHover(x, y, viewer, center(), Vec3DFloat.ZERO, face.axis());
            return;
        }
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
        return expanding ? counts : vector == null ? counts.times(stride()) : vector.times(lineCount());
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
        if (dragging() || vector != null) return false;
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
        Vec3DInt next =
                (expanding || singleLayer ? Vec3DInt.ZERO : counts).withAxis(dim, Math.round(value) * dir.get(dim));
        if (next.equals(counts)) return true;
        movingFace = null;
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
        if (!expanding && (source == null || source.isEmpty())) return;
        if (vector != null && ring.hoveredAxis != RotationGizmo.Axis.NONE) {
            rotationStart = angles;
            ring.startDrag(x, y, origin(), angles);
            return;
        }
        axis = switch (arrows.hoveredAxis) {
            case X -> 0;
            case Y -> 1;
            case Z -> 2;
            default -> -1;
        };
        if (axis < 0) return;
        dragVector = vector;
        digits = "";
        due = 0;
        directionEntered = false;
        prefix = "";
        if (expanding) movingFace = face;
        dragBase = counts;
        dragOrigin = center();
        arrows.startDrag(x, y, dragOrigin, dragOrigin, angles);
    }

    public void drag(int x, int y) {
        if (ring.isDragging()) {
            orient(AnchorSnap.applyRotGizmo(ring, rotationStart, x, y));
            return;
        }
        if (!arrows.isDragging()) return;
        Vec3DDouble pos = arrows.updateDrag(x, y);
        if (pos == null) return;
        var dir = direction(axis);
        double distance = pos.minus(dragOrigin).dot(dir.toDouble());
        if (vector != null) {
            double dot = dragVector.toFloat().dot(dir);
            boolean sameLine = Math.abs(dot) > .999 * dragVector.toFloat().length();
            var step = sameLine ? dragVector : StackCopies.projectedStep(copySource(), dir);
            double length = step.toFloat().dot(dir);
            if (Math.abs(length) < .01 || Math.abs(distance) < .1) return;
            int n = (sameLine ? dragBase.x() : 0) + (int) Math.round(distance / length);
            directionAxis = axis;
            directionSign = (n < 0 ? -1 : 1) * (length < 0 ? -1 : 1);
            var nextStep = n < 0 ? step.negate() : step;
            int newCount = Math.min(4096, Math.abs(n));
            if (newCount != lineCount() || !nextStep.equals(vector)) {
                vector = nextStep;
                counts = Vec3DInt.from(newCount, 0, 0);
                if (DimensiumConfig.liveStackPreview) refreshPreview();
                else preview = null;
            }
            return;
        }
        int delta = Math.abs(distance) < 0.1
                ? 0
                : (int) Math.copySign(
                        Math.min(999999, Math.ceil(Math.abs(distance) / (expanding ? 1 : stride().get(axis)))),
                        distance);
        int n = Math.max(-999999, Math.min(999999, dragBase.get(axis) + delta));
        Vec3DInt next = delta == 0 ? dragBase : (expanding || singleLayer ? Vec3DInt.ZERO : dragBase).withAxis(axis, n);
        if (next.equals(counts)) return;
        counts = next;
        updateLayer();
        if (DimensiumConfig.liveStackPreview) refreshPreview();
        else preview = null;
    }

    public void endDrag() {
        if (ring.isDragging()) {
            ring.endDrag();
            refreshPreview();
            return;
        }
        if (!arrows.isDragging()) return;
        arrows.endDrag();
        if (!counts.equals(dragBase)) {
            remember(dragBase);
            if (!DimensiumEditorMode.INSTANCE.isInputSuspended()
                    && (expanding ? DimensiumConfig.expandOnRelease : DimensiumConfig.stackConfirmRelease)) {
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
        if (typing() || dragging()) return !forward;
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
        if (ring.isDragging()) {
            ring.endDrag();
            orient(rotationStart);
            return;
        }
        if (arrows.isDragging()) {
            vector = dragVector;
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
        updateLayer();
        preview = null;
        if (expanding
                || count() == 0
                || error() != null
                || count() > DimensiumConfig.stackPreviewCopies
                || count() * source.size() > Math.min(8192, DimensiumConfig.maxGhostBlocks)) return;
        preview = ChangeProposal.fromBlockList(makeCopies());
    }

    private List<int[]> checkedSource;
    private Vec3DInt checkedVector;
    private int checkedCount;
    private boolean overlap;

    private boolean overlaps() {
        if (source != checkedSource || !vector.equals(checkedVector) || lineCount() != checkedCount) {
            checkedSource = source;
            checkedVector = vector;
            checkedCount = lineCount();
            var rows = copySource();
            overlap = rows == source
                    ? StackCopies.overlaps(source, vector, checkedCount)
                    : StackCopies.conflicts(source, rows, vector, checkedCount);
            if (rows != source && !overlap) {
                for (var row : rows) {
                    int bottom = row[1] + vector.y(), top = row[1] + offset().y();
                    if (Math.min(bottom, top) < 0
                            || Math.max(bottom, top) > 255
                            || Math.abs((long) row[0] + offset().x()) >= 30000000
                            || Math.abs((long) row[2] + offset().z()) >= 30000000) {
                        overlap = true;
                        break;
                    }
                }
            }
        }
        return overlap;
    }

    public String error() {
        if (!expanding && source != null && source.isEmpty()) return "dimensium.stack.empty";
        if (!expanding && vector == null)
            for (int a = 0; a < 3; a++)
                if (Math.abs((long) counts.get(a) * stride().get(a)) > 29999999) return "dimensium.stack.limit";
        if (!expanding && count() > DimensiumConfig.maxStackBlocks / Math.max(1, source.size()))
            return "dimensium.stack.limit";
        SelectionState sel = SelectionState.INSTANCE;
        if (vector != null) {
            var end = offset();
            if (Math.abs((long) sel.min().x() + end.x()) >= 30000000
                    || Math.abs((long) sel.max().x() + end.x()) >= 30000000
                    || Math.abs((long) sel.min().z() + end.z()) >= 30000000
                    || Math.abs((long) sel.max().z() + end.z()) >= 30000000) return "dimensium.stack.limit";
            if ((rotateCopies
                            || vector.abs().x() < size.x()
                                    && vector.abs().y() < size.y()
                                    && vector.abs().z() < size.z())
                    && overlaps()) return "dimensium.stack.overlap";
        }
        int bottom = sel.minY() + lowerOffset().y();
        if (bottom < 0 || bottom + previewSize().y() > 256) return "dimensium.clipboard.height";
        return null;
    }

    @com.github.bsideup.jabel.Desugar
    public record Draft(
            Vec3DInt min,
            Vec3DInt max,
            int selected,
            Vec3DInt copies,
            int gap,
            Vec3DInt vector,
            Vec3DFloat angles,
            int directionAxis,
            int directionSign,
            boolean rotateCopies,
            List<Vec3DInt> steps,
            boolean layer,
            boolean air) {}

    private Draft restored;

    public void restore(Draft draft) {
        var selection = SelectionState.INSTANCE;
        if (!available()
                || selection.getSelectedBlocks().size() != draft.selected()
                || !draft.min().equals(selection.min())
                || !draft.max().equals(selection.max())) return;
        start();
        if (!active()) {
            pendingDraft = draft;
            return;
        }
        restoreCounts(draft);
    }

    private void restoreCounts(Draft draft) {
        if (DimensiumConfig.stackUndoResets
                || draft.layer() != singleLayer
                || draft.air() != DimensiumConfig.stackIncludeAir) return;
        restored = draft;
        counts = draft.copies();
        gap = draft.gap();
        vector = draft.vector();
        angles = draft.angles();
        directionAxis = draft.directionAxis();
        directionSign = draft.directionSign();
        rotateCopies = draft.rotateCopies();
        undo.addAll(draft.steps());
        refreshPreview();
    }

    public boolean canReplay() {
        return !typing()
                && !dragging()
                && (count() == 0
                        || (restored != null
                                && counts.equals(restored.copies())
                                && gap == restored.gap()
                                && java.util.Objects.equals(vector, restored.vector())));
    }

    public void confirm() {
        confirm(null);
    }

    public void confirm(Runnable next) {
        if (!active() || count() == 0) return;
        due = 0;
        if (!validInput()) return;
        if (typing() && directionEntered) {
            gap(Math.round(NumericInput.evaluate(digits)));
            digits = "";
        }
        if (typing()) return;
        if (!expanding
                && !java.util.Objects.equals(sourceMask, sourceMaskName(ToolMaskRegistry.INSTANCE.getActiveMask()))) {
            refreshSource();
            if (active()) StatusBar.INSTANCE.showMessage("dimensium.stack.mask_changed");
            return;
        }
        if (error() != null) {
            StatusBar.INSTANCE.showMessage(error(), DimensiumConfig.maxStackBlocks);
            return;
        }
        if (EditorWork.active()) return;
        if (expanding) {
            SelectionState sel = SelectionState.INSTANCE;
            boolean resizing = movingFace != null;
            int a = resizing ? movingFace.axis() : 0;
            var extra = resizing
                    ? SelectionTransforms.resizeFace(
                            sel.getSelectedBlocks(),
                            a,
                            movingFace.sign(),
                            counts.get(a),
                            sel.min().get(a),
                            sel.max().get(a),
                            DimensiumConfig.maxStackBlocks)
                    : SelectionTransforms.extend(sel.getSelectedBlocks(), counts, DimensiumConfig.maxStackBlocks);
            if (extra == null) {
                StatusBar.INSTANCE.showMessage("dimensium.stack.limit", DimensiumConfig.maxStackBlocks);
                return;
            }
            cancel();
            sel.applyOp(extra, resizing ? BooleanOp.REPLACE : BooleanOp.ADD);
            if (next != null) next.run();
            else if (DimensiumConfig.keepExpanding && sel.hasSelection()) start(true);
            return;
        }
        StackCopies copies = makeCopies();
        String action = I18n.format("dimensium.op.stack");
        ToolMask mask = ToolMaskRegistry.INSTANCE.getActiveMask();
        var selection = SelectionState.INSTANCE;
        var draft = new Draft(
                selection.min(),
                selection.max(),
                selection.getSelectedBlocks().size(),
                counts,
                gap,
                vector,
                angles,
                directionAxis,
                directionSign,
                rotateCopies,
                new ArrayList<>(undo),
                singleLayer,
                DimensiumConfig.stackIncludeAir);
        long originalVersion = selection.renderVersion;
        boolean deselect = DimensiumConfig.deselectAfterStack;
        boolean keep = next == null && DimensiumConfig.stackKeep && !deselect;
        var onSelect = DimensiumConfig.selectOnStack ? BlockSender.selectAfter(true) : null;
        java.util.function.BiConsumer<Integer, List<int[]>> select = (tx, rows) -> {
            ClientEditHistory.INSTANCE.rememberStack(tx, draft);
            boolean restart = keep
                    && selection.renderVersion == originalVersion
                    && DimensiumEditorMode.INSTANCE.isActive()
                    && version == originalVersion
                    && source != null
                    && count() == 0
                    && !typing()
                    && !dragging();
            if (deselect) {
                if (selection.renderVersion == originalVersion) selection.clearSelection();
            } else if (onSelect != null) onSelect.accept(tx, rows);
            if (next != null
                    && DimensiumEditorMode.INSTANCE.isActive()
                    && selection.renderVersion == originalVersion
                    && !active()) next.run();
            if (restart && selection.renderVersion != originalVersion) {
                cancel();
                start();
            }
        };
        if (mask != null && mask.getRole().appliesToDestination()) {
            if (!BlockSender.sendFiltered(copies, false, action, select)) return;
        } else BlockSender.sendChunkedLazy(() -> new ArrayList<>(copies), action, select);
        if (keep) {
            resetDraft();
            updateLayer();
        } else cancel();
    }

    public void cancel() {
        captureId++;
        pendingDraft = null;
        source = snapshot = null;
        singleLayer = false;
        layerSigns = null;
        sourceMask = null;
        resetDraft();
    }

    private void resetDraft() {
        checkedSource = null;
        restored = null;
        due = 0;
        prefix = "";
        preview = null;
        counts = Vec3DInt.ZERO;
        digits = "";
        expanding = false;
        gap = 0;
        vector = null;
        directionEntered = false;
        undo.clear();
        redo.clear();
        ring.reset();
        rotated = rotatedFrom = null;
        angles = Vec3DFloat.ZERO;
        rotateCopies = false;
        directionAxis = 0;
        directionSign = 1;
        arrows.reset();
        movingFace = null;
        face = null;
        java.util.Arrays.fill(arrows.axisFlip, 1f);
    }
}
