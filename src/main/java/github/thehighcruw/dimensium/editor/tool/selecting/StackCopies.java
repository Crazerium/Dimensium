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

    static List<int[]> layer(List<int[]> blocks, Vec3DInt min, Vec3DInt size, Vec3DInt signs) {
        List<int[]> face = new java.util.ArrayList<>();
        outer:
        for (int[] block : blocks) {
            for (int axis = 0; axis < 3; axis++) {
                int sign = signs.get(axis);
                if (sign == 0) continue;
                int edge = min.get(axis) + (sign > 0 ? size.get(axis) - 1 : 0);
                if (block[axis] != edge) continue outer;
            }
            face.add(block);
        }
        return face;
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
        int[] copy = block.length == 6 ? java.util.Arrays.copyOf(block, 8) : block.clone();
        if (copy.length == 8) copy[7] = n;
        copy[0] += step.x() * (n % nx);
        copy[1] += step.y() * (n / nx % ny);
        copy[2] += step.z() * (n / nx / ny);
        return copy;
    }
}
