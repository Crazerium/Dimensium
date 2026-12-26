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
}
