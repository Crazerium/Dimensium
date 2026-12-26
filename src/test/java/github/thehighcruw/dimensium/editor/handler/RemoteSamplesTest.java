/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import static org.junit.Assert.*;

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
}
