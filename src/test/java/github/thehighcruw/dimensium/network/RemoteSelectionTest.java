/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class RemoteSelectionTest {

    @Test
    public void sparseChunkMaskAndSnapshotRangeRoundTrip() throws Exception {
        var cells = new java.util.BitSet();
        cells.set(0);
        cells.set(65535);
        var origin = Vec3DInt.from(-16, 0, 3200);
        var packet = PacketCaptureRequest.slice(-32, origin, cells, 51, 100, true);
        var buf = new net.minecraft.network.PacketBuffer(io.netty.buffer.Unpooled.buffer());
        try {
            packet.encode(buf);
            assertTrue(buf.readableBytes() < 9000);
            var decoded = new PacketCaptureRequest();
            decoded.decode(buf);
            assertEquals(cells, decoded.cells);
            assertEquals(origin, decoded.min);
            assertEquals(51, decoded.first);
            assertTrue(decoded.trusted);
            assertEquals(100, decoded.remaining);
        } finally {
            buf.release();
        }
    }

    @Test
    public void remoteLimits() {
        assertTrue(PacketCaptureRequest.validRegion(Vec3DInt.from(-16, 0, -16), Vec3DInt.from(15, 255, 15)));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.from(1, 1, 1), Vec3DInt.ZERO));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.ZERO, Vec3DInt.from(10000, 0, 0)));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.ZERO, Vec3DInt.from(255, 255, 255)));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.ZERO, Vec3DInt.from(0, 256, 0)));
    }

    @Test
    public void maskSamplesOnlyUseAnEmptyUntrustedHandleRange() throws Exception {
        var cells = new java.util.BitSet();
        cells.set(65535);
        for (boolean trusted : new boolean[] {false, true}) {
            var packet = PacketCaptureRequest.slice(-90, Vec3DInt.ZERO, cells, 0, 0, trusted);
            var buf = new net.minecraft.network.PacketBuffer(io.netty.buffer.Unpooled.buffer());
            try {
                packet.encode(buf);
                var decoded = new PacketCaptureRequest();
                if (trusted) assertThrows(java.io.IOException.class, () -> decoded.decode(buf));
                else {
                    decoded.decode(buf);
                    assertTrue(decoded.sampling());
                    assertEquals(cells, decoded.cells);
                }
            } finally {
                buf.release();
            }
        }
    }

    @Test
    public void failedReadsCarryAbsoluteCoordinatesWithoutChangingTheWireFormat() throws Exception {
        var failure = Vec3DInt.from(-1982, 34, 990);
        var buf = new net.minecraft.network.PacketBuffer(io.netty.buffer.Unpooled.buffer());
        try {
            buf.writeInt(-5)
                    .writeBoolean(true)
                    .writeInt(failure.x())
                    .writeInt(failure.y())
                    .writeInt(failure.z());
            buf.writeInt(0).writeInt(1).writeInt(0).writeInt(0);
            var decoded = new PacketCaptureResponse();
            decoded.decode(buf);
            buf.clear();
            decoded.encode(buf);
            assertEquals(-5, buf.readInt());
            assertTrue(buf.readBoolean());
            assertEquals(failure, Vec3DInt.from(buf.readInt(), buf.readInt(), buf.readInt()));
            assertEquals(PacketCaptureResponse.FAILED_CELL, Vec3DInt.from(buf.readInt(), buf.readInt(), buf.readInt()));
            assertEquals(0, buf.readInt());
        } finally {
            buf.release();
        }
    }
}
