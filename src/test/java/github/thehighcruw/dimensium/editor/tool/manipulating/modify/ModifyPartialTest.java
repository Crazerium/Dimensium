/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.modify;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.Collections;
import org.junit.Test;

public class ModifyPartialTest {

    @Test
    public void neverTwistIntoSkippedSources() {
        var report = new ClipboardReport();
        var min = Vec3DInt.from(-12, 32, 17);
        report.add("test:block", 0, Vec3DInt.from(3, 2, 1), false);
        var a = Collections.singletonList(new int[] {-9, 34, 18, 1, 0});
        assertTrue(ModifyToolState.overlapsOmissions(report, min, a));
        assertFalse(ModifyToolState.overlapsOmissions(report, Vec3DInt.ZERO, a));
        assertFalse(ModifyToolState.overlapsOmissions(new ClipboardReport(), min, a));
    }
}
