/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class RulerToolStateTest {

    @Test
    public void pinKeepsIndependentPolylineWithCumulativeDistance() {
        RulerToolState ruler = new RulerToolState();
        ruler.points.add(Vec3DInt.ZERO);
        ruler.points.add(Vec3DInt.from(3, 4, 0));
        ruler.points.add(Vec3DInt.from(3, 4, 7));
        ruler.pin();
        ruler.points.add(Vec3DInt.ONE);
        ruler.removeLast();
        ruler.pin();
        assertEquals(1, ruler.pinned.size());
        assertEquals(12, RulerToolState.distance(ruler.pinned.get(0)), 1e-8);
        ruler.clear();
        assertTrue(ruler.pinned.isEmpty());
    }
}
