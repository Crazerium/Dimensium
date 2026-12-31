/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import org.junit.Test;

public class WorldTransformTest {

    @Test
    public void obliquePlacementKeepsWorldMirrorsInTileData() {
        var rotation = Mat3DFloat.fromEulerDeg(13, 35, 27);
        for (int mask = 0; mask < 8; mask++) {
            var signs = Vec3DFloat.from((mask & 1) == 0 ? 1 : -1, (mask & 2) == 0 ? 1 : -1, (mask & 4) == 0 ? 1 : -1);
            var matrix = TileTransform.orientation(rotation, signs, true);
            int code = TileTransform.placement(matrix, Vec3DFloat.ONE);
            for (var axis :
                    new Vec3DFloat[] {Vec3DFloat.from(1, 0, 0), Vec3DFloat.from(0, 1, 0), Vec3DFloat.from(0, 0, 1)}) {
                var expected = rotation.mul(axis).times(signs);
                var actual = TileTransform.rotation(code).mul(axis.times(TileTransform.mirrors(code)));
                assertEquals("mirror " + mask, 0, actual.minus(expected).length(), .02);
            }
        }
    }
}
