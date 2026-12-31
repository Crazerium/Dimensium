/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import static org.junit.Assert.*;

import org.junit.Test;

public class ArchitectureProjectionTest {

    @Test
    public void honoursNormalAndBottomFix() {
        double[] u = {.25, .25, .75, .25, .875, .125};
        for (int i = 0; i < 6; i++) {
            var v = ArchitectureGeometry.projected(.25, .75, .125, i, false);
            assertEquals(u[i], v.textureU(), 0);
            assertEquals(i < 2 ? .125 : .25, v.textureV(), 0);
        }
        assertEquals(
                .75, ArchitectureGeometry.projected(.25, .75, .125, 0, true).textureU(), 0);
    }
}
