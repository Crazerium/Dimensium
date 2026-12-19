/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class TransformPivotTest {

    @Test
    public void mirroredAndScaledSamplesStayInBounds() {
        for (int i = 0; i < 8; i++) {
            int normal = TransformPivot.sourceIndex(i, 2, 4);
            assertEquals(i / 2, normal);
            assertEquals(3 - normal, TransformPivot.sourceIndex(i, -2, 4));
        }
        assertEquals(
                Vec3DFloat.from(4, 6, 1),
                TransformPivot.dimensions(Vec3DInt.from(4, 3, 1), Vec3DFloat.from(-1, 2, -1)));
    }
}
