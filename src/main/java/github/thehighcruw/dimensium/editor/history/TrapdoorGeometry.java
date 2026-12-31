/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.editor.history.LittleMesh.Triangle;
import github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex;
import java.util.ArrayList;
import net.minecraft.tileentity.TileEntity;

/** Capture the visible panel at the export instant, including intermediate poses beyond its block. */
final class TrapdoorGeometry {

    private static final String MOVEMENT = "net.malisis.doors.trapdoor.movement.";
    private static final double TRAVEL = 13.0 / 16;

    private TrapdoorGeometry() {}

    static LittleMesh read(TileEntity tile, Object movement, boolean top) {
        if (movement == null) return null;
        var type = movement.getClass().getName();
        boolean sliding = type.equals(MOVEMENT + "SlidingTrapDoorMovement");
        if (!sliding && !type.equals(MOVEMENT + "TrapDoorMovement")) return null;
        try {
            var door = tile.getClass();
            int facing = (int) door.getMethod("getDirection").invoke(tile);
            String state = ((Enum<?>) door.getMethod("getState").invoke(tile)).name();
            long elapsed = 0;
            int ticks = 1;
            if (state.equals("OPENING") || state.equals("CLOSING")) {
                var timer = door.getMethod("getTimer").invoke(tile);
                elapsed = (long) timer.getClass().getMethod("elapsedTime").invoke(timer);
                ticks = (int) door.getMethod("getOpeningTime").invoke(tile);
            }
            return panel(sliding, top, facing, openness(state, elapsed, ticks));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError olderVersion) {
            return null;
        }
    }

    static double openness(String state, long elapsedMs, int ticks) {
        double t = ticks <= 0 ? 1 : Math.min(1, Math.max(0, elapsedMs / (ticks * 50.0)));
        return switch (state) {
            case "OPENED" -> 1;
            case "CLOSED" -> 0;
            case "OPENING" -> t;
            case "CLOSING" -> 1 - t;
            default -> throw new IllegalArgumentException("Unknown trapdoor state");
        };
    }

    static LittleMesh panel(boolean sliding, boolean top, int facing, double phase) {
        double thickness = sliding ? 3.0 / 32 : 3.0 / 16;
        double angle = (top ? -1 : 1) * Math.PI * .5 * phase;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        var points = new Vertex[8];
        var local = new Vertex[8];
        for (int i = 0; i < 8; i++) {
            double x = i & 1, y = (i & 2) == 0 ? 0 : thickness, z = (i >> 2) & 1;
            local[i] = new Vertex(x, y, z);
            if (sliding) z += TRAVEL * phase;
            else {
                double dy = y - 3.0 / 32, dz = z - 29.0 / 32;
                y = 3.0 / 32 + dy * cos - dz * sin;
                z = 29.0 / 32 + dy * sin + dz * cos;
            }
            if (top) y += TRAVEL;
            points[i] = switch (facing & 3) {
                case 1 -> new Vertex(1 - x, y, 1 - z);
                case 2 -> new Vertex(z, y, 1 - x);
                case 3 -> new Vertex(1 - z, y, x);
                default -> new Vertex(x, y, z);
            };
        }
        var faces = new ArrayList<Triangle>(12);
        for (int i = 0; i < 6; i++) {
            int side = SelectionExport.SIDES[i];
            var corners = new Vertex[4];
            for (int n = 0; n < 4; n++) {
                int j = SelectionExport.FACES[i][n];
                var p = points[j];
                corners[n] = new Vertex(p.x(), p.y(), p.z(), local[j].u(side), local[j].v(side));
            }
            faces.add(new Triangle(corners[0], corners[1], corners[2], side));
            faces.add(new Triangle(corners[0], corners[2], corners[3], side));
        }
        return LittleMesh.surface(faces);
    }
}
