/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import static org.junit.Assert.assertEquals;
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

    @Test
    public void collisionPartsKeepMaterialAndOrder() {
        var half = net.minecraft.util.AxisAlignedBB.getBoundingBox(0, 0, 0, 1, .5, 1);
        var post = net.minecraft.util.AxisAlignedBB.getBoundingBox(.375, .5, .375, .625, 1, .625);
        var pieces = ArchitectureThumbnail.convert(java.util.Arrays.asList(post, half), "minecraft:stone", 3);
        assertEquals(2, pieces.size());
        assertEquals(8, pieces.get(0).maxY());
        assertEquals(6, pieces.get(1).x());
        assertEquals(3, pieces.get(1).meta());
    }
}
