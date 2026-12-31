/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import java.util.AbstractList;
import java.util.List;
import net.minecraft.block.Block;

/** Index the repeated non-air blocks without allocating the whole stack while dragging. */
final class StackCopies extends AbstractList<int[]> {

    private final List<int[]> source;
    private final Vec3DInt step;
    private final int nx, ny;
    private final int size;

    private final boolean line;

    StackCopies(List<int[]> source, Vec3DInt vector, int copies) {
        this.source = source;
        line = true;
        step = vector;
        nx = ny = 1;
        size = Math.multiplyExact(source.size(), copies);
    }

    static Vec3DInt projectedStep(List<int[]> blocks, Vec3DFloat direction) {
        int[] first = blocks.get(0);
        float min = 0, max = 0;
        for (int[] p : blocks) {
            float t = (p[0] - first[0]) * direction.x()
                    + (p[1] - first[1]) * direction.y()
                    + (p[2] - first[2]) * direction.z();
            min = Math.min(min, t);
            max = Math.max(max, t);
        }
        return direction.times(max - min + 1).round();
    }

    static List<int[]> rotated(List<int[]> rows, SelectionRotation transformer) {
        List<int[]> result = new java.util.ArrayList<>(rows.size());
        int code = TileTransform.stamp(transformer.matrix, Vec3DFloat.ONE);
        for (var row : rows) {
            var pos = transformer.rotate(Vec3DInt.from(row[0], row[1], row[2]));
            int[] target = row.clone();
            target[0] = pos.x();
            target[1] = pos.y();
            target[2] = pos.z();
            if (row.length >= 6) target = TileTransform.operation(target, code);
            else target[4] = BlockMetaRotator.rotateOrKeep(Block.getBlockById(row[3]), row[4], transformer.matrix);
            result.add(target);
        }
        return result;
    }

    static boolean conflicts(List<int[]> initial, List<int[]> rotated, Vec3DInt step, int copies) {
        if (copies <= 0) return false;
        if (step.equals(Vec3DInt.ZERO)) return true;
        var original = new java.util.HashSet<Vec3DInt>();
        for (var row : initial) original.add(Vec3DInt.from(row[0], row[1], row[2]));
        var cells = new java.util.HashSet<Vec3DInt>();
        for (var row : rotated) cells.add(Vec3DInt.from(row[0], row[1], row[2]));
        for (var start : cells) {
            var next = start;
            for (int n = 1; n <= copies; n++) {
                next = next.plus(step);
                if (original.contains(next) || n < copies && cells.contains(next)) return true;
            }
        }
        return false;
    }

    static boolean overlaps(List<int[]> source, Vec3DInt step, int count) {
        if (count == 0) return false;
        if (step.equals(Vec3DInt.ZERO)) return true;
        var occupied = new java.util.HashSet<Vec3DInt>();
        for (var row : source) occupied.add(Vec3DInt.from(row[0], row[1], row[2]));
        for (var point : occupied) {
            var next = point;
            for (int i = 0; i < count; i++) {
                next = next.plus(step);
                if (occupied.contains(next)) return true;
            }
        }
        return false;
    }

    StackCopies(List<int[]> source, Vec3DInt dimensions, Vec3DInt counts) {
        line = false;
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
        int[] copy = block.length == 6 || block.length == 7 ? java.util.Arrays.copyOf(block, 8) : block.clone();
        if (copy.length == 8) copy[7] = n;
        copy[0] += step.x() * (line ? n : n % nx);
        copy[1] += step.y() * (line ? n : n / nx % ny);
        copy[2] += step.z() * (n / nx / ny);
        return copy;
    }
}
