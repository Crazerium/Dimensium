/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackDirection;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.PasteHistory;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.lwjgl.input.Keyboard;

/** Numeric transforms shared by Move and clipboard previews. */
public final class MoveCommand {

    public interface Target {

        PasteHistory.Pose pose();

        void restorePose(PasteHistory.Pose pose);

        boolean isAnyGizmoDragging();

        boolean useWorldRotation();

        Vec3DFloat translationRotation();

        void resize(Vec3DFloat next);

        void rotate(Vec3DFloat next);

        void recordPose();
    }

    private boolean active;
    private boolean exclude;
    private Vec3DInt direction;
    public boolean rotating, scaling;
    public int axis = -1;
    private String input = "";
    private char directionLabel;
    private PasteHistory.Pose initial;
    private long due;

    public boolean active() {
        return active;
    }

    public String label() {
        return (rotating ? "R  " : scaling ? "S  " : "G  ")
                + (axis < 0
                        ? input + " _   X / Y / Z"
                        : (exclude ? "!" : "")
                                + (direction == null ? "XYZ".charAt(DimensiumConfig.mapAxis(axis)) : directionLabel)
                                + "  "
                                + input
                                + " _");
    }

    private int dragAxis = -1;
    private boolean inverse;
    private boolean handles;

    public boolean handles() {
        return active || handles;
    }

    public int visibleAxis() {
        return (exclude || inverse) && axis >= 0 ? -2 - axis : axis;
    }

    public void mouse() {
        int a = axis;
        boolean inv = exclude, r = rotating, s = scaling;
        reset();
        if (!r && !s) {
            dragAxis = a;
            inverse = inv;
        }
        if (DimensiumConfig.keepTransformHandles) {
            handles = true;
            rotating = r;
            scaling = s;
            axis = a;
            exclude = inv;
        }
    }

    public void endMouse() {
        if (!active) reset();
    }

    public Vec3DFloat constrain(Vec3DFloat current, Vec3DFloat desired, Vec3DFloat angles) {
        if (dragAxis < 0) return desired;
        var rotation = Mat3DFloat.fromEulerDeg(angles.x(), angles.y(), angles.z());
        var delta = rotation.mulTranspose(desired.minus(current));
        return current.plus(rotation.mul(delta.times(components(dragAxis, inverse, 1, 0))));
    }

    public void reset() {
        dragAxis = -1;
        inverse = false;
        handles = false;
        active = false;
        direction = null;
        initial = null;
        exclude = false;
        rotating = false;
        scaling = false;
        input = "";
        axis = -1;
        due = 0;
    }

    /** Signed decimals and products/quotients. Invalid or incomplete input leaves the pose unchanged. */
    static Vec3DFloat components(int axis, boolean exclude, float amount, float neutral) {
        return Vec3DFloat.from(
                axis < 0 || ((axis == 0) != exclude) ? amount : neutral,
                axis < 0 || ((axis == 1) != exclude) ? amount : neutral,
                axis < 0 || ((axis == 2) != exclude) ? amount : neutral);
    }

    static float evaluate(String text) {
        return NumericInput.evaluate(text);
    }

    public boolean key(Target move, int key, char ch, int mods) {
        if (!active) {
            if (mods != 0
                    || (key != Keyboard.KEY_G && key != Keyboard.KEY_R && key != Keyboard.KEY_S)
                    || (key == Keyboard.KEY_S && !DimensiumConfig.scaleOverridesMotion)
                    || move.isAnyGizmoDragging()) return false;
            reset();
            active = true;
            rotating = key == Keyboard.KEY_R;
            scaling = key == Keyboard.KEY_S;
            initial = move.pose();
            return true;
        }
        if (key == Keyboard.KEY_ESCAPE || (key == Keyboard.KEY_BACK && input.isEmpty() && axis < 0)) {
            move.restorePose(initial);
            reset();
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            if (input.isEmpty() || apply(move)) {
                boolean typed = !input.isEmpty();
                reset();
                if (typed) move.recordPose();
                boolean force = mods == Dimensium.MOD_CTRL;
                if (move instanceof MoveToolState state
                        && (force || (DimensiumConfig.moveAutoConfirm && (typed || state.history.current() > 0))))
                    GuiDimensiumOverlay.confirmMove(force);
                else if (force && move instanceof ClipboardPlacementState)
                    GuiDimensiumOverlay.confirmClipboardPlacement(true);
            }
        } else {
            if (key == Keyboard.KEY_X || key == Keyboard.KEY_Y || key == Keyboard.KEY_Z) {
                direction = null;
                exclude = (mods & Dimensium.MOD_SHIFT) != 0;
                axis = DimensiumConfig.mapAxis(key == Keyboard.KEY_X ? 0 : key == Keyboard.KEY_Y ? 1 : 2);
            } else if (key == Keyboard.KEY_BACK && input.isEmpty()) {
                direction = null;
                exclude = false;
                axis = -1;
            } else if (key == Keyboard.KEY_BACK && !input.isEmpty()) input = input.substring(0, input.length() - 1);
            else if (input.length() < 40 && "0123456789-+.,*/".indexOf(ch) >= 0) input += ch == ',' ? '.' : ch;
            else {
                String name = Keyboard.getKeyName(key);
                if (name == null || name.length() != 1 || "UDLRFBNSWE".indexOf(name.charAt(0)) < 0) return true;
                var cam = FreecamState.INSTANCE.cameraEntity;
                if (cam == null) return true;
                var dir = StackDirection.resolve(
                        Character.toLowerCase(name.charAt(0)), cam.rotationYaw, cam.rotationPitch);
                if (dir == null) {
                    StatusBar.INSTANCE.showMessage("dimensium.stack.ambiguous");
                    return true;
                }
                direction = dir;
                directionLabel = name.charAt(0);
                axis = dir.x() != 0 ? 0 : dir.y() != 0 ? 1 : 2;
                exclude = false;
            }
            if (input.isEmpty()) move.restorePose(initial);
            due = System.nanoTime() + (SelectionState.INSTANCE.size() > 5000 ? 1500000000L : 0L);
        }
        return true;
    }

    public void update(Target move) {
        if (active && due != 0 && System.nanoTime() >= due) {
            due = 0;
            apply(move);
        }
    }

    private boolean apply(Target move) {
        float amount = evaluate(input);
        if ((axis < 0 && !scaling) || !Float.isFinite(amount)) return false;
        var scale = initial.scale();
        var rotation = initial.rotation();
        move.restorePose(initial);
        if (scaling) {
            if (amount == 0) return false;
            Vec3DFloat next = scale.times(components(axis, exclude, amount, 1));
            move.resize(next);
            return move.pose().scale().equals(next);
        }
        if (rotating) {
            RotationGizmo.Axis a =
                    axis == 0 ? RotationGizmo.Axis.X : axis == 1 ? RotationGizmo.Axis.Y : RotationGizmo.Axis.Z;
            if (direction != null) amount *= direction.get(axis);
            if (exclude) {
                var result = rotation;
                for (var axisValue :
                        new RotationGizmo.Axis[] {RotationGizmo.Axis.X, RotationGizmo.Axis.Y, RotationGizmo.Axis.Z})
                    if (axisValue != a) result = AnchorSnap.rotate(result, axisValue, amount, move.useWorldRotation());
                move.rotate(result);
            } else move.rotate(AnchorSnap.rotate(rotation, a, amount, direction != null || move.useWorldRotation()));
        } else {
            Vec3DFloat r = move.translationRotation();
            Vec3DFloat d = direction == null
                    ? Mat3DFloat.fromEulerDeg(r.x(), r.y(), r.z()).mul(components(axis, exclude, amount, 0))
                    : direction.toFloat().times(amount);
            move.restorePose(new PasteHistory.Pose(
                    initial.position().plus(d), rotation, scale, initial.corners(), initial.worldScale()));
        }
        return true;
    }
}
