/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.lwjgl.input.Keyboard;

/** Axis-constrained numeric preview. Enter accepts the pose, not the world edit. */
public final class MoveCommand {

    private boolean active;
    public boolean rotating, scaling;
    public int axis = -1;
    private String input = "";
    private Vec3DFloat delta, rotation, scale;
    private long due;

    public boolean active() {
        return active;
    }

    public String label() {
        return (rotating ? "R  " : scaling ? "S  " : "G  ")
                + (axis < 0
                        ? input + " _   X / Y / Z"
                        : "XYZ".charAt(DimensiumConfig.mapAxis(axis)) + "  " + input + " _");
    }

    public void reset() {
        active = false;
        scaling = false;
        input = "";
        axis = -1;
        due = 0;
    }

    /** Signed decimals and products/quotients. Invalid or incomplete input leaves the pose unchanged. */
    static float evaluate(String text) {
        return NumericInput.evaluate(text);
    }

    private void restore(MoveToolState move) {
        move.delta = delta;
        move.rot = rotation;
        move.scale = scale;
        move.invalidateGhost();
    }

    public boolean key(MoveToolState move, int key, char ch, int mods) {
        if (!active) {
            if (mods != 0
                    || (key != Keyboard.KEY_G && key != Keyboard.KEY_R && key != Keyboard.KEY_S)
                    || (key == Keyboard.KEY_S && !DimensiumConfig.scaleOverridesMotion)
                    || move.isAnyGizmoDragging()) return false;
            active = true;
            rotating = key == Keyboard.KEY_R;
            scaling = key == Keyboard.KEY_S;
            scale = move.scale;
            rotation = move.rot;
            delta = move.delta;
            return true;
        }
        if (key == Keyboard.KEY_ESCAPE || (key == Keyboard.KEY_BACK && input.isEmpty() && axis < 0)) {
            restore(move);
            reset();
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            if (apply(move)) reset();
        } else {
            if (key == Keyboard.KEY_X || key == Keyboard.KEY_Y || key == Keyboard.KEY_Z)
                axis = DimensiumConfig.mapAxis(key == Keyboard.KEY_X ? 0 : key == Keyboard.KEY_Y ? 1 : 2);
            else if (key == Keyboard.KEY_BACK && input.isEmpty()) axis = -1;
            else if (key == Keyboard.KEY_BACK && !input.isEmpty()) input = input.substring(0, input.length() - 1);
            else if (input.length() < 40 && "0123456789-+.,*/".indexOf(ch) >= 0) input += ch == ',' ? '.' : ch;
            else return true;
            if (input.isEmpty()) restore(move);
            due = System.nanoTime() + (SelectionState.INSTANCE.size() > 5000 ? 1500000000L : 0L);
        }
        return true;
    }

    public void update(MoveToolState move) {
        if (active && due != 0 && System.nanoTime() >= due) {
            due = 0;
            apply(move);
        }
    }

    private boolean apply(MoveToolState move) {
        float amount = evaluate(input);
        if (axis < 0 || !Float.isFinite(amount)) return false;
        restore(move);
        if (scaling) {
            if (amount == 0) return false;
            Vec3DFloat next = Vec3DFloat.from(
                    scale.x() * (axis == 0 ? amount : 1),
                    scale.y() * (axis == 1 ? amount : 1),
                    scale.z() * (axis == 2 ? amount : 1));
            move.resize(next);
            return move.scale.equals(next);
        }
        if (rotating) {
            RotationGizmo.Axis a =
                    axis == 0 ? RotationGizmo.Axis.X : axis == 1 ? RotationGizmo.Axis.Y : RotationGizmo.Axis.Z;
            move.rotate(AnchorSnap.rotate(rotation, a, amount, move.worldRotation));
        } else {
            Vec3DFloat r = move.translationRotation();
            Vec3DFloat d = Vec3DInt.ZERO.withAxis(axis, 1).toFloat().times(amount);
            move.delta = delta.plus(Mat3DFloat.fromEulerDeg(r.x(), r.y(), r.z()).mul(d));
            move.invalidateGhost();
        }
        return true;
    }
}
