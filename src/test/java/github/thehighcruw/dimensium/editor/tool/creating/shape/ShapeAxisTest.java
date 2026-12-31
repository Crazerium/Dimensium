/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.shape;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class ShapeAxisTest {

    @Test
    public void labelsStayDistinctForRotatedHandles() {
        var turned = Vec3DFloat.from(0, 0, 90);
        assertEquals(1, ShapeSection.worldAxis(0, turned));
        assertEquals(0, ShapeSection.worldAxis(1, turned));
        assertEquals(2, ShapeSection.worldAxis(2, turned));
        var oblique = Vec3DFloat.from(30, 45, 45);
        int axes = 0;
        for (int i = 0; i < 3; i++) axes |= 1 << ShapeSection.worldAxis(i, oblique);
        assertEquals(7, axes);
    }

    @Test
    public void firstAxisDragRetainsOtherDimensions() {
        var state = new ShapeToolState();
        state.shapeType = ShapeToolState.ShapeType.CUBOID;
        state.splitDimensions(Vec3DInt.from(7, 7, 7));
        state.shapeDepth = 11;
        assertEquals(
                Vec3DInt.from(7, 7, 11),
                state.effectiveDimensions(state.shapeWidth, state.shapeHeight, state.shapeDepth));
    }
}
