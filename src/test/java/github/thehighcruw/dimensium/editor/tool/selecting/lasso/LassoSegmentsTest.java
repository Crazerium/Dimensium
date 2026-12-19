/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class LassoSegmentsTest {

    @Test
    public void openLineDoesNotCloseTheLastSide() {
        var path = Arrays.asList(new float[] {0, 0}, new float[] {100, 0}, new float[] {100, 100});
        assertTrue(LassoComputer.nearLine(50, 1, path));
        assertTrue(LassoComputer.nearLine(99, 60, path));
        assertFalse(LassoComputer.nearLine(50, 50, path));
    }
}
