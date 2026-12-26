/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.StringWriter;
import org.junit.Test;

public class SelectionExportTest {

    @Test
    public void preservesSubblocksAndReusesMaterials() throws Exception {
        var box = new TileVisuals.Box(0, 0, 0, 16, 8, 2, "", 0, 0xff0000);
        var obj = new StringWriter();
        var mtl = new StringWriter();
        SelectionExport.write(java.util.Arrays.asList(box, box), obj, mtl);
        assertEquals("newmtl c16711680\nKd 1.0 0.0 0.0\n", mtl.toString());
        assertTrue(obj.toString().contains("v 1.0 0.5 0.125\n"));
        assertTrue(obj.toString().contains("f 9 13 15 11\n"));
        assertEquals(12, obj.toString().split("\nf ").length - 1);
    }
}
