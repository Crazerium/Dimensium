/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class PathToolStateTest {

    @Test
    public void splitAndPrepend() {
        var path = new PathToolState();
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ZERO, 4, null));
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.from(8, 0, 0), 4, null));
        path.splitPoint();
        assertEquals(3, path.points.size());
        assertEquals(7, path.points.get(1).pos.x());
        path.selectedIndex = 0;
        path.insertAfter = false;
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.from(-4, 0, 0), 4, null));
        assertEquals(-4, path.points.get(0).pos.x());
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.from(-8, 0, 0), 4, null));
        assertEquals(-8, path.points.get(0).pos.x());
        path.insertAfter = true;
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.from(-6, 0, 0), 4, null));
        assertEquals(-6, path.points.get(1).pos.x());
    }

    @Test
    public void appliedCurveRetainsEditablePointsAndParameters() {
        PathToolState path = new PathToolState();
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ZERO, 4, null));
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ONE, 6, null));
        path.looped = true;
        Runnable restore = path.restoreAction();
        path.finishPath();
        assertTrue(path.points.isEmpty());
        path.looped = false;
        restore.run();
        assertTrue(path.looped);
        assertEquals(6, path.selectedPoint().radius);
        assertEquals(2, path.points.size());
        assertTrue(path.changeStep(false));
        assertEquals(1, path.points.size());
        assertTrue(path.changeStep(true));
        assertEquals(2, path.points.size());
    }

    @Test
    public void undoRedoRestoresPointsAndBranchingDropsRedo() {
        PathToolState path = new PathToolState();
        assertFalse(path.changeStep(false));
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ZERO, 2, null));
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ONE, 4, null));
        assertTrue(path.changeStep(false));
        assertEquals(1, path.points.size());
        assertEquals(Vec3DInt.ZERO, path.selectedPoint().pos);
        assertTrue(path.changeStep(true));
        assertEquals(4, path.selectedPoint().radius);
        path.removeCurrentPoint();
        assertTrue(path.changeStep(false));
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.from(4), 3, null));
        assertFalse(path.changeStep(true));
        path.clear();
        assertFalse(path.hasStep(false));
    }

    @Test
    public void linkedSettingsApplyToExistingAndNewPointsAndCanBeUndone() {
        PathToolState path = new PathToolState();
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ZERO, 2, null));
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ONE, 4, null));
        path.linkRadii(true);
        assertEquals(4, path.points.get(0).radius);
        path.changeStep(false);
        assertEquals(2, path.points.get(0).radius);
        assertFalse(path.sameRadius);
        path.changeStep(true);
        path.linkMaterials(true);
        PaletteState palette = new PaletteState();
        path.setMaterial(path.selectedPoint(), null, palette);
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.from(2), 0, null));
        assertEquals(4, path.selectedPoint().radius);
        path.setRadius(path.selectedPoint(), 7);
        for (PathToolState.PathPoint point : path.points) {
            assertSame(palette, point.palette);
            assertEquals(7, point.radius);
        }
    }

    @Test
    public void stampIsCenteredAndOffsetsFollowTheCurve() {
        PathToolState path = new PathToolState();
        Vec3DInt start = Vec3DInt.from(8, 24, 13);
        path.addPoint(new PathToolState.PathPoint(start, 0, null));
        assertEquals(start.toDouble(), PathMath.buildFullSpline(path).get(0).pos());
        path.addPoint(new PathToolState.PathPoint(start.plus(5, 0, 0), 0, null));
        Mat3DFloat east = PathMath.tangentRotation(PathMath.buildFullSpline(path), 0, false);
        Vec3DInt size = Vec3DInt.from(5, 3, 7), center = Vec3DInt.from(2, 1, 3);
        assertEquals(Vec3DInt.ZERO, PathMath.centeredOffset(center, size, Vec3DInt.ZERO, east));
        assertEquals(Vec3DInt.from(2, 0, 0), PathMath.centeredOffset(center, size, Vec3DInt.from(0, 0, 2), east));
        assertEquals(
                Vec3DInt.from(-2, -1, -3),
                PathMath.centeredOffset(Vec3DInt.ZERO, size, Vec3DInt.ZERO, Mat3DFloat.IDENTITY));
    }

    @Test
    public void undoAndRestoreCopyRotationAndRandomRanges() throws Exception {
        var path = new PathToolState();
        path.addPoint(new PathToolState.PathPoint(Vec3DInt.ZERO, 4, null));
        var fields = PathStampOptions.class;
        var random = fields.getDeclaredField("random");
        random.setAccessible(true);
        ((boolean[]) random.get(path.options))[0] = true;
        String start = path.options.signature();
        path.remember();
        for (String name : new String[] {"angles", "low", "high"}) {
            var field = fields.getDeclaredField(name);
            field.setAccessible(true);
            ((float[]) field.get(path.options))[1] = 37;
        }
        ((boolean[]) random.get(path.options))[2] = true;
        path.stampSpacing = 15.5f;
        path.orientYaw = true;
        String changed = path.options.signature();
        assertNotEquals(start, changed);
        var restore = path.restoreAction();
        assertTrue(path.changeStep(false));
        assertEquals(start, path.options.signature());
        assertFalse(path.orientYaw);
        assertEquals(4f, path.stampSpacing, 0f);
        assertTrue(path.changeStep(true));
        assertEquals(changed, path.options.signature());
        assertTrue(path.orientYaw);
        assertEquals(15.5f, path.stampSpacing, 0f);
        path.finishPath();
        ((boolean[]) random.get(path.options))[0] = false;
        restore.run();
        assertEquals(changed, path.options.signature());
    }

    @Test
    public void radiusTwoHasDistinctRoundAndSquareCrossSections() {
        int round = 0, square = 0;
        for (int x = -2; x <= 2; x++)
            for (int y = -2; y <= 2; y++) {
                if (PathMath.inside(x, y, 0, 2, false)) round++;
                if (PathMath.inside(x, y, 0, 2, true)) square++;
            }
        assertEquals(13, round);
        assertEquals(25, square);
        assertFalse(PathMath.inside(1.5f, 1.5f, 0, 2, false));
    }
}
