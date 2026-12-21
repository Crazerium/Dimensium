/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class BlueprintThumbnailsTest {

    @Test
    public void limitsByVolumeWithoutOverflow() {
        assertTrue(BlueprintThumbnails.fits(Vec3DInt.from(100, 100, 10), 100000));
        assertFalse(BlueprintThumbnails.fits(Vec3DInt.from(100, 100, 11), 100000));
        assertFalse(BlueprintThumbnails.fits(Vec3DInt.from(0, 100, 10), 100000));
        assertFalse(BlueprintThumbnails.fits(
                Vec3DInt.from(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE), 100000));
    }
}
