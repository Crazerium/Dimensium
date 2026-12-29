/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketBuffer;
import org.junit.Test;

public class PacketEditProgressTest {

    @Test
    public void processorRejectionKeepsTheOriginalWireSize() {
        var buf = new PacketBuffer(Unpooled.buffer());
        try {
            var at = Vec3DInt.from(4, 56, -17);
            PacketEditProgress.craftingRejected(42, at).encode(buf);
            org.junit.Assert.assertEquals(25, buf.readableBytes());
            var packet = new PacketEditProgress();
            packet.decode(buf);
            org.junit.Assert.assertTrue(packet.craftingFailure());
            org.junit.Assert.assertEquals(at, packet.failurePosition());
        } finally {
            buf.release();
        }
    }

    @Test
    public void rejectionPositionIsOptionalAndPreservesSignedCoordinates() {
        Vec3DInt failure = Vec3DInt.from(-29999999, 255, 140);
        for (Vec3DInt expected : new Vec3DInt[] {null, failure}) {
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            try {
                PacketEditProgress.rejected(17, expected).encode(buf);
                org.junit.Assert.assertEquals(expected == null ? 13 : 25, buf.readableBytes());
                PacketEditProgress received = new PacketEditProgress();
                received.decode(buf);
                org.junit.Assert.assertEquals(expected, received.failurePosition());
                org.junit.Assert.assertFalse(buf.isReadable());
            } finally {
                buf.release();
            }
        }
    }

    @Test
    public void boundDeviceFailureUsesExistingRejectionPacket() {
        var buf = new PacketBuffer(Unpooled.buffer());
        try {
            var at = Vec3DInt.from(-29, 50, 13);
            PacketEditProgress.deviceRejected(77, at).encode(buf);
            org.junit.Assert.assertEquals(25, buf.readableBytes());
            var packet = new PacketEditProgress();
            packet.decode(buf);
            org.junit.Assert.assertEquals("dimensium.work.bound_device_at", packet.rejectionKey());
            org.junit.Assert.assertEquals(at, packet.failurePosition());
        } finally {
            buf.release();
        }
    }

    @Test
    public void missingSnapshotIsDistinctFromPermissionOrSourceFailure() {
        var at = Vec3DInt.from(8, 21, 0);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            PacketEditProgress.missing(23, at, 4321).encode(buf);
            org.junit.Assert.assertEquals(25, buf.readableBytes());
            var decoded = new PacketEditProgress();
            decoded.decode(buf);
            org.junit.Assert.assertEquals(4321, decoded.missingHandle());
            org.junit.Assert.assertEquals(at, decoded.failurePosition());
            org.junit.Assert.assertEquals(0, PacketEditProgress.rejected(23, at).missingHandle());
            org.junit.Assert.assertEquals(
                    0, PacketEditProgress.deviceRejected(23, at).missingHandle());
        } finally {
            buf.release();
        }
    }

    @Test
    public void postWriteLimitKeepsTheRollbackResultAndLocation() {
        var buf = new PacketBuffer(Unpooled.buffer());
        try {
            var at = Vec3DInt.from(-16, 8, 32);
            var received = new PacketEditProgress();
            PacketEditProgress.rollback(9, false, 0, 1024, at).encode(buf);
            received.decode(buf);
            org.junit.Assert.assertEquals(at, received.failurePosition());
            org.junit.Assert.assertEquals(0, received.missingHandle());
            PacketEditProgress.rollback(10, true, 11, 1024, at).encode(buf);
            received.decode(buf);
            org.junit.Assert.assertNull(received.failurePosition());
            org.junit.Assert.assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }

    @Test
    public void nbtLimitCannotTriggerSnapshotRetry() {
        var buf = new PacketBuffer(Unpooled.buffer());
        try {
            var at = Vec3DInt.from(-16, 8, 32);
            PacketEditProgress.nbtRejected(9, at).encode(buf);
            var received = new PacketEditProgress();
            received.decode(buf);
            org.junit.Assert.assertEquals(at, received.failurePosition());
            org.junit.Assert.assertEquals("dimensium.work.nbt_limit_at", received.rejectionKey());
            org.junit.Assert.assertFalse(received.craftingFailure());
        } finally {
            buf.release();
        }
    }
}
