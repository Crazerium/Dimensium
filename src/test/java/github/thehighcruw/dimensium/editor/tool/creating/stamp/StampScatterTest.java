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
import github.thehighcruw.dimensium.editor.tool.creating.path.PathStampOptions;
import github.thehighcruw.dimensium.editor.tool.creating.path.StampVoxels;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class StampScatterTest {

    @Test
    public void internalCollisionsDiscardOnlyOneCandidateAndKeepTheScanLimit() {
        var budget = new StampVoxels.Budget();
        var out = new java.util.HashMap<Long, int[]>();
        out.put(1L, new int[6]);
        var candidate = java.util.Collections.singletonMap(2L, new int[6]);
        budget.beginInstance();
        budget.emit();
        assertFalse(budget.accepts(true, false));
        assertFalse(budget.conflicted());
        assertFalse(budget.accepts(true, true));
        assertFalse(budget.accepts(true, true));
        assertEquals(1, budget.skipped());
        assertFalse(StampBrushInput.mergeInstance(out, candidate, false, budget));
        assertEquals(1, out.size());
        budget.beginInstance();
        budget.emit();
        assertTrue(budget.accepts(false, true));
        assertTrue(StampBrushInput.mergeInstance(out, candidate, false, budget));
        assertEquals(2, out.size());
        assertEquals(1, budget.skipped());
    }

    @Test
    public void collisionSkipsEntireStampAndAllowsNextOne() {
        var out = new java.util.HashMap<Long, int[]>();
        var part = new java.util.HashMap<Long, int[]>();
        var budget = new StampVoxels.Budget();
        out.put(1L, new int[5]);
        part.put(1L, new int[5]);
        part.put(2L, new int[5]);
        budget.beginInstance();
        budget.emit();
        budget.emit();
        assertFalse(StampBrushInput.mergeInstance(out, part, true, budget));
        assertEquals(1, out.size());
        part.put(1L, new int[6]);
        assertFalse(StampBrushInput.mergeInstance(out, part, false, budget));
        assertEquals(1, out.size());
        part.put(3L, part.remove(1L));
        budget.beginInstance();
        budget.emit();
        budget.emit();
        assertTrue(StampBrushInput.mergeInstance(out, part, true, budget));
        assertEquals(3, out.size());
    }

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

    @Test
    public void minimumSpacingUsesBothTransformedFootprintsAndOffsets() {
        var size = Vec3DInt.from(2, 1, 2);
        var large = new PathStampOptions.Transform(Mat3DFloat.IDENTITY, Vec3DFloat.from(3, 1, 1), Vec3DFloat.ZERO);
        var small = new PathStampOptions.Transform(Mat3DFloat.IDENTITY, Vec3DFloat.ONE, Vec3DFloat.from(-1, 0, 0));
        var origin = new StampScatter.StampInstance(0, Vec3DInt.ZERO, 0, false, false, false, 1, large, size, 1, false);
        var near = new StampScatter.StampInstance(
                1, Vec3DInt.from(4, 0, 0), 0, false, false, false, 1, small, size, 1, false);
        var far = new StampScatter.StampInstance(
                1, Vec3DInt.from(5, 0, 0), 0, false, false, false, 1, small, size, 1, false);
        assertTrue(StampScatter.isTooClose(Collections.singletonList(origin), near));
        assertTrue(StampScatter.isTooClose(Collections.singletonList(near), origin));
        assertFalse(StampScatter.isTooClose(Collections.singletonList(origin), far));
    }

    @Test
    public void indexedSpacingMatchesLinearSearchAcrossNegativeCellsAndChangingSizes() {
        var rng = new java.util.Random(123);
        var placed = new ArrayList<StampScatter.StampInstance>();
        var spacing = new StampScatter.Spacing();
        for (int i = 0; i < 500; i++) {
            int size = 1 + rng.nextInt(1 + i / 30);
            var t = new PathStampOptions.Transform(
                    Mat3DFloat.IDENTITY, Vec3DFloat.ONE, Vec3DFloat.from(rng.nextFloat(), 0, rng.nextFloat()));
            var pos = Vec3DInt.from(rng.nextInt(64) - 32, 0, rng.nextInt(64) - 32);
            var stamp = new StampScatter.StampInstance(
                    0, pos, 0, false, false, false, i, t, Vec3DInt.from(size, 1, 1), 1, false);
            boolean expected = !StampScatter.isTooClose(placed, stamp);
            assertEquals(expected, spacing.accept(placed, stamp));
            if (expected) placed.add(stamp);
        }
    }
}
