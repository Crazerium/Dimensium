/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.AbstractList;
import java.util.List;

/** Index the repeated non-air blocks without allocating the whole stack while dragging. */
final class StackCopies extends AbstractList<int[]> {

    private final List<int[]> source;
    private final Vec3DInt step;
    private final int nx, ny;
    private final int size;

    StackCopies(List<int[]> source, Vec3DInt dimensions, Vec3DInt counts) {
        this.source = source;
        this.step = dimensions.times(counts.signum());
        nx = Math.abs(counts.x()) + 1;
        ny = Math.abs(counts.y()) + 1;
        this.size = Math.multiplyExact(source.size(), Math.toIntExact(copies(counts)));
    }

    static long copies(Vec3DInt counts) {
        return (Math.abs((long) counts.x()) + 1) * (Math.abs((long) counts.y()) + 1) * (Math.abs((long) counts.z()) + 1)
                - 1;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public int[] get(int index) {
        if (index < 0 || index >= size) throw new IndexOutOfBoundsException();
        int n = 1 + index / source.size();
        int[] block = source.get(index % source.size());
        return new int[] {
            block[0] + step.x() * (n % nx),
            block[1] + step.y() * (n / nx % ny),
            block[2] + step.z() * (n / nx / ny),
            block[3],
            block[4]
        };
    }
}
