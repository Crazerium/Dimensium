/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import org.junit.Test;

public class CornerStretchTest {

    @Test
    public void stretchOppositeSides() {
        var size = Vec3DFloat.from(4);
        var delta = Vec3DFloat.from(2, -5, 0);
        assertEquals(Vec3DFloat.from(6, 1, 4), CornerStretch.resize(size, delta, 7));
        assertEquals(Vec3DFloat.from(2, 9, 4), CornerStretch.resize(size, delta, 0));
    }
}
