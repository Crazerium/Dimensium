/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.editor.tool.mask.RemoteMask;
import github.thehighcruw.dimensium.network.PacketCaptureRequest;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.BitSet;
import java.util.List;

/** Sparse block samples in a single 16 x 256 x 16 slice. No live tile handles are issued on this pass. */
final class RemoteSamples {

    private final char[] indices;
    private final long[] values;

    RemoteSamples(Vec3DInt origin, Vec3DInt dims, BitSet cells, List<int[]> rows) {
        if (rows.size() != cells.cardinality()) throw new IllegalArgumentException("Incomplete mask slice");
        indices = new char[rows.size()];
        values = new long[rows.size()];
        int next = cells.nextSetBit(0);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            var expected = origin.plus(Vec3DInt.fromIndex(next, dims));
            if (row.length != 6
                    || row[0] != expected.x()
                    || row[1] != expected.y()
                    || row[2] != expected.z()
                    || (row[3] >>> 16) != 0
                    || (row[4] >>> 16) != 0
                    || (row[5] >>> 3) != 0) throw new IllegalArgumentException("Invalid mask sample");
            indices[i] = (char) next;
            values[i] = ((long) row[3] << 19) | (row[4] << 3) | row[5];
            next = cells.nextSetBit(next + 1);
        }
    }

    RemoteMask.Cell read(int index) {
        int i = java.util.Arrays.binarySearch(indices, (char) index);
        if (i < 0) throw new IllegalArgumentException("Source mask changed during capture");
        long value = values[i];
        return new RemoteMask.Cell(
                (int) (value >>> 19),
                (int) ((value >>> 3) & 65535),
                (value & PacketCaptureRequest.AIR) != 0,
                (value & PacketCaptureRequest.LIQUID) != 0,
                (value & PacketCaptureRequest.SKY) != 0);
    }
}
