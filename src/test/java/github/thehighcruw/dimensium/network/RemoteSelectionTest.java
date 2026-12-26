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
    public void remoteLimits() {
        assertTrue(PacketCaptureRequest.validRegion(Vec3DInt.from(-16, 0, -16), Vec3DInt.from(15, 255, 15)));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.from(1, 1, 1), Vec3DInt.ZERO));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.ZERO, Vec3DInt.from(10000, 0, 0)));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.ZERO, Vec3DInt.from(255, 255, 255)));
        assertFalse(PacketCaptureRequest.validRegion(Vec3DInt.ZERO, Vec3DInt.from(0, 256, 0)));
    }
}
