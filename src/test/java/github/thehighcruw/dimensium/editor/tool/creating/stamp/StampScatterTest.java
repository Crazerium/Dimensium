/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushShape;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class StampScatterTest {

    @Test
    public void scatterUsesExactlyTheOriginalMiddleLayer() {
        var state = new BrushState();
        state.brushRadius = 4;
        for (var shape : BrushShape.values()) {
            state.brushShape = shape;
            for (boolean hollow : new boolean[] {true, false}) {
                state.hollow = hollow;
                var expected = new ArrayList<Vec3DInt>();
                var actual = new ArrayList<Vec3DInt>();
                BrushUtil.forBrush(state, offset -> {
                    if (offset.y() == 0) expected.add(offset);
                });
                StampScatter.forLayer(state, actual::add);
                assertEquals(shape.name(), expected, actual);
            }
        }
    }

    @Test
    public void singleStampIgnoresDensityAndKeepsTheInitialHit() {
        var state = new StampToolState();
        state.blueprints.add(new StampEntry(
                new Blueprint("test", Collections.emptyList(), Vec3DInt.from(1, 1, 1), Collections.emptyList(), null)));
        var points = Arrays.asList(Vec3DInt.from(-12, 63, 18), Vec3DInt.from(-11, 63, 18));
        state.baseChance = 0;
        assertTrue(StampScatter.scatter(points, state, 9).isEmpty());
        state.scatter = false;
        var placed = StampScatter.scatter(points, state, 9);
        assertEquals(1, placed.size());
        assertEquals(Vec3DInt.from(-12, 64, 18), placed.get(0).anchor);
        state.baseChance = 1;
        state.scatter = true;
        assertEquals(2, StampScatter.scatter(points, state, 9).size());
    }
}
