/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class RulerToolStateTest {

    @Test
    public void labelsFollowWorldScaleAndOrthographicZoom() {
        var rotation = Mat3DFloat.fromEulerDeg(0, 0, 90);
        var halfEdge = Vec3DFloat.from(2, 0, 0);
        var scale = Vec3DFloat.from(2, 3, 1);
        assertEquals(3, RulerToolRenderer.edgeScale(rotation, scale, 0, true), .001);
        assertEquals(2, RulerToolRenderer.edgeScale(rotation, scale, 0, false), .001);
        assertEquals(-3, RulerToolRenderer.edgeScale(rotation, Vec3DFloat.from(2, -3, 1), 0, true), .001);
        assertEquals("X 6 ×-3.00", RulerToolRenderer.edgeLabel(0, 6, 0, -3f));
        assertEquals("Z 2.25", RulerToolRenderer.edgeLabel(2, 2.25, 0, null));
        assertEquals(
                4,
                RulerToolRenderer.transformedEdge(rotation, halfEdge, scale, false)
                        .length(),
                .001);
        assertEquals(
                6,
                RulerToolRenderer.transformedEdge(rotation, halfEdge, scale, true)
                        .length(),
                .001);
        assertEquals(RulerToolRenderer.labelScale(true, 16, 1), RulerToolRenderer.labelScale(true, 16, 100), 0);
        assertEquals(2 * RulerToolRenderer.labelScale(true, 8, 1), RulerToolRenderer.labelScale(true, 16, 1), .001);
    }

    @Test
    public void circlesAndProtractorsKeepTheirOwnGeometry() {
        var state = new RulerToolState();
        state.mode = RulerToolState.Mode.CIRCLE;
        state.addPoint(Vec3DInt.ZERO, false);
        state.addPoint(Vec3DInt.from(3, 0, 4), false);
        assertEquals(5, state.active.radii[0], .001);
        assertEquals(5, state.active.radii[1], .001);
        state.addPoint(Vec3DInt.ZERO, false);
        state.addPoint(Vec3DInt.from(6, 0, 8), true);
        assertEquals(6, state.active.radii[0], .001);
        assertEquals(8, state.active.radii[1], .001);
        state.mode = RulerToolState.Mode.PROTRACTOR;
        state.spawn(Vec3DInt.ZERO);
        assertTrue(state.active.points.isEmpty());
        assertEquals(3, state.pinned.size());
        state.remove(state.active);
        assertTrue(state.active == null);
    }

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
        assertEquals(12, RulerToolState.distance(ruler.pinned.get(0).points), 1e-8);
        ruler.clear();
        assertTrue(ruler.pinned.isEmpty());
    }
}
