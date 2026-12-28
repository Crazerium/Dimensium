/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;

/** Keep repeated drags independent of the number of blocks and of earlier frames. */
final class ShiftedOps extends java.util.AbstractList<int[]> {

    private final java.util.List<int[]> source;
    private final Vec3DInt delta;

    ShiftedOps(java.util.List<int[]> rows, Vec3DInt shift) {
        if (rows instanceof ShiftedOps previous) {
            source = previous.source;
            delta = previous.delta.plus(shift);
        } else {
            source = rows;
            delta = shift;
        }
    }

    @Override
    public int size() {
        return source.size();
    }

    @Override
    public int[] get(int index) {
        var row = source.get(index).clone();
        row[0] += delta.x();
        row[1] += delta.y();
        row[2] += delta.z();
        return row;
    }
}
