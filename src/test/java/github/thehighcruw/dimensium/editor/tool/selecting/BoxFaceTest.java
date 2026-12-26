/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class BoxFaceTest {

    @Test
    public void selectsEntryFromOutsideAndExitFromInside() {
        var outside =
                BoxFace.hit(Vec3DDouble.from(-4, 1, 1), Vec3DDouble.from(1, 0, 0), Vec3DInt.ZERO, Vec3DInt.from(2));
        assertEquals(0, outside.axis());
        assertEquals(-1, outside.sign());
        assertEquals(Vec3DDouble.from(0, 1, 1), outside.center());
        var inside = BoxFace.hit(Vec3DDouble.from(1, 1, 1), Vec3DDouble.from(0, 0, 1), Vec3DInt.ZERO, Vec3DInt.from(2));
        assertEquals(2, inside.axis());
        assertEquals(1, inside.sign());
        assertNull(BoxFace.hit(Vec3DDouble.from(-2, 1, 1), Vec3DDouble.from(0, 0, 1), Vec3DInt.ZERO, Vec3DInt.from(2)));
        assertNull(
                BoxFace.hit(Vec3DDouble.from(-2, 1, 1), Vec3DDouble.from(-1, 0, 0), Vec3DInt.ZERO, Vec3DInt.from(2)));
    }

    @Test
    public void allCornersHaveOpposites() {
        var lo = Vec3DInt.from(-4, 3, -7);
        var hi = Vec3DInt.from(11, 10, 8);
        var seen = new java.util.HashSet<Vec3DInt>();
        for (int mask = 0; mask < 8; mask++) {
            var a = MoveSelectionState.corner(lo, hi, mask);
            var b = MoveSelectionState.corner(lo, hi, 7 - mask);
            assertTrue(seen.add(a));
            assertEquals(lo, a.min(b));
            assertEquals(hi, a.max(b));
        }
    }

    @Test
    public void editableFlatBoxesExposeBothDirectionsOnlyAlongThinAxes() {
        var base = Vec3DInt.from(8, 63, -32);
        for (int mask = 0; mask < 8; mask++) {
            var end = base.plus(Vec3DInt.from(mask & 1, mask & 2, mask & 4));
            assertEquals(7 ^ mask, MoveSelectionState.coincidentAxes(base, end));
            assertEquals(7 ^ mask, MoveSelectionState.coincidentAxes(end, base));
        }
    }
}
