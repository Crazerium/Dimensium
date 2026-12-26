/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import org.junit.Test;

public class ConvexDraftTest {

    @Test
    public void planarAndSolid() {
        var hull = new ConvexDraft();
        hull.place(Vec3DInt.ZERO);
        hull.place(Vec3DInt.from(4, 0, 0));
        hull.place(Vec3DInt.from(0, 0, 4));
        assertTrue(hull.contains(2, 0, 2));
        assertFalse(hull.contains(3, 0, 3));
        assertFalse(hull.contains(1, 1, 1));
        hull.place(Vec3DInt.from(0, 4, 0));
        assertTrue(hull.contains(1, 1, 1));
        assertFalse(hull.contains(2, 2, 2));
        hull.editing = 3;
        hull.place(Vec3DInt.from(0, 1, 0));
        assertFalse(hull.contains(1, 1, 1));
        hull.step(false);
        assertTrue(hull.contains(1, 1, 1));
        hull.step(true);
        assertFalse(hull.contains(1, 1, 1));
    }
}
