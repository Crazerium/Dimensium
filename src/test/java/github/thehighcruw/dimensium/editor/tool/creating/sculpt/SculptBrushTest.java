/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.sculpt;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class SculptBrushTest {

    @Test
    public void invertedDrawStartsAtSurfaceAndStopsAtWorldFloor() {
        Vec3DInt top = Vec3DInt.from(9, 1, 7);
        Vec3DFloat up = Vec3DFloat.from(0, 1, 0);
        List<Vec3DInt> carved = new ArrayList<>();
        SculptBrush.carve(top, up, 1, carved::add);
        assertEquals(Collections.singletonList(top), carved);
        carved.clear();
        SculptBrush.carve(top, up, 4, carved::add);
        assertEquals(Arrays.asList(top, top.plus(0, -1, 0)), carved);
    }
}
