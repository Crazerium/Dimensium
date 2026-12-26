/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;

public final class StackDirection {

    private StackDirection() {}

    public static Vec3DInt resolve(char key, float yaw, float pitch) {
        // Relative directions need an unambiguous horizontal camera heading.
        if ("udlrfbnswe".indexOf(key) < 0) return null;
        int heading = Math.round(yaw / 90f);
        if ("flrb".indexOf(key) >= 0 && (Math.abs(pitch) > 75 || Math.abs(yaw - heading * 90f) > 30)) return null;
        int direction =
                switch (key) {
                    case 's' -> 0;
                    case 'w' -> 1;
                    case 'n' -> 2;
                    case 'e' -> 3;
                    case 'f' -> heading;
                    case 'l' -> heading - 1;
                    case 'r' -> heading + 1;
                    case 'b' -> heading + 2;
                    default -> 0;
                };
        if (key == 'u' || key == 'd') return Vec3DInt.from(0, key == 'u' ? 1 : -1, 0);
        return switch (Math.floorMod(direction, 4)) {
            case 0 -> Vec3DInt.from(0, 0, 1);
            case 1 -> Vec3DInt.from(-1, 0, 0);
            case 2 -> Vec3DInt.from(0, 0, -1);
            default -> Vec3DInt.from(1, 0, 0);
        };
    }
}
