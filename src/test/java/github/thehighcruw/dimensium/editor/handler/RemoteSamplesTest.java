/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.SourceGuard;
import github.thehighcruw.dimensium.editor.tool.mask.AboveMask;
import github.thehighcruw.dimensium.editor.tool.mask.RemoteMask;
import github.thehighcruw.dimensium.network.PacketCaptureRequest;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Arrays;
import java.util.BitSet;
import org.junit.Test;

public class RemoteSamplesTest {

    @Test
    public void sparseRowsKeepAirLightingAndUnsignedIdsAtBothChunkEnds() {
        var pos = Vec3DInt.from(-16, 0, 96);
        var size = Vec3DInt.from(16, 256, 16);
        var cells = new BitSet();
        cells.set(0);
        cells.set(65535);
        int[] a = {-16, 0, 96, 0, 0, PacketCaptureRequest.AIR | PacketCaptureRequest.SKY};
        int[] b = {-1, 255, 111, 65535, 65534, PacketCaptureRequest.LIQUID};
        var slice = new RemoteSamples(pos, size, cells, Arrays.asList(a, b));
        assertTrue(slice.read(0).air());
        assertTrue(slice.read(0).sky());
        assertFalse(slice.read(65535).air());
        assertFalse(slice.read(65535).sky());
        assertTrue(slice.read(65535).liquid());
        assertEquals(65535, slice.read(65535).id());
        assertEquals(65534, slice.read(65535).meta());
        assertThrows(IllegalArgumentException.class, () -> slice.read(1));
        assertThrows(IllegalArgumentException.class, () -> new RemoteSamples(pos, size, cells, Arrays.asList(b, a)));
    }

    @Test
    public void emptyClientChunksAreNotTreatedAsAirAndOrderIsStable() {
        int[] blocked = {-16, 25, 100, 1, 1, 9, 0, 3}, far = {-15, 25, 100, 1, 1, 9, 0, 4}, near = {1, 25, 100, 0, 0};
        var rows = Arrays.asList(blocked, far, near);
        var filter = new DestinationFilter(rows, true, null);
        var reads = new java.util.ArrayList<Vec3DInt>();
        var air = new RemoteMask.Cell(0, 0, true, false, true);
        var solid = new RemoteMask.Cell(82, 0, false, false, false);
        for (int i = 0; i < rows.size(); i++)
            filter.local(i, p -> p.x() > 0, p -> true, p -> {
                reads.add(p);
                return air;
            });
        assertEquals(2, reads.size());
        for (int i = 0; i < 2; i++) filter.remote(i, p -> p.x() == -16 ? solid : air, p -> false);
        var result = filter.result();
        assertEquals(2, result.size());
        assertTrue(SourceGuard.guarded(result.get(0)));
        assertArrayEquals(far, SourceGuard.placement(result.get(0)));
        assertArrayEquals(near, SourceGuard.placement(result.get(1)));
    }

    @Test
    public void unloadedNeighbourDefersTheEntirePredicateEvenForALocalTarget() {
        int[] row = {4, 16, 5, 1, 0};
        var filter = new DestinationFilter(Arrays.asList(row), true, new AboveMask(17, 2));
        var reads = new java.util.ArrayList<Vec3DInt>();
        var air = new RemoteMask.Cell(0, 0, true, false, false);
        var log = new RemoteMask.Cell(17, 2, false, false, false);
        filter.local(
                0,
                p -> p.y() == 16,
                p -> {
                    fail();
                    return true;
                },
                p -> {
                    reads.add(p);
                    return log;
                });
        assertEquals(Arrays.asList(Vec3DInt.from(4, 16, 5), Vec3DInt.from(4, 17, 5)), reads);
        filter.remote(0, p -> p.y() == 16 ? air : log, p -> false);
        assertArrayEquals(row, SourceGuard.placement(filter.result().get(0)));
    }
}
