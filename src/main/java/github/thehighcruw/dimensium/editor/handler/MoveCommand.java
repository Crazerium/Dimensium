/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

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
    public boolean rotating;
    public int axis = -1;
    private String input = "";
    private Vec3DFloat delta, rotation;
    private long due;

    public boolean active() {
        return active;
    }

    public String label() {
        return (rotating ? "R  " : "G  ")
                + (axis < 0 ? "X / Y / Z" : "XYZ".substring(axis, axis + 1) + "  " + input + " _");
    }

    public void reset() {
        active = false;
        input = "";
        axis = -1;
        due = 0;
    }

    /** Signed decimals and products/quotients. Invalid or incomplete input leaves the pose unchanged. */
    static float evaluate(String text) {
        if (text.isEmpty() || text.length() > 40) return Float.NaN;
        double result = 1;
        boolean divide = false;
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i < text.length() && text.charAt(i) != '*' && text.charAt(i) != '/') continue;
            String part = text.substring(start, i);
            if (!part.matches("[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)")) return Float.NaN;
            double n = Double.parseDouble(part);
            result = divide ? result / n : result * n;
            if (!Double.isFinite(result) || Math.abs(result) > 1000000) return Float.NaN;
            divide = i < text.length() && text.charAt(i) == '/';
            start = i + 1;
        }
        return (float) result;
    }

    public boolean key(MoveToolState move, int key, char ch, int mods) {
        if (!active) {
            if (mods != 0 || (key != Keyboard.KEY_G && key != Keyboard.KEY_R) || move.isAnyGizmoDragging())
                return false;
            active = true;
            rotating = key == Keyboard.KEY_R;
            rotation = move.rot;
            delta = move.delta;
            return true;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            move.delta = delta;
            move.rot = rotation;
            move.invalidateGhost();
            reset();
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            if (apply(move)) reset();
        } else {
            if (key == Keyboard.KEY_X || key == Keyboard.KEY_Y || key == Keyboard.KEY_Z)
                axis = key == Keyboard.KEY_X ? 0 : key == Keyboard.KEY_Y ? 1 : 2;
            else if (key == Keyboard.KEY_BACK && !input.isEmpty()) input = input.substring(0, input.length() - 1);
            else if (input.length() < 40 && "0123456789-+.,*/".indexOf(ch) >= 0) input += ch == ',' ? '.' : ch;
            else return true;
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
        move.delta = delta;
        move.rot = rotation;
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
