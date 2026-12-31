/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import java.io.StringWriter;
import org.junit.Test;

public class ExportMaterialsTest {

    @Test
    public void matchesThePackRegistryAndOnlySteelLaboratoryVariants() {
        for (String id : new String[] {
            "chisel:hexLargePlating",
            "chisel:technical3",
            "chisel:diamond_block",
            "chisel:rppblock",
            "chisel:tinblock",
            "OpenSecurity:securityDoor",
            "gregtech:gt.blockcasings5",
            "OpenComputers:case1"
        }) assertTrue(id, MetallicBlocks.preset(id, 0));
        for (int meta = 0; meta < 16; meta++)
            assertEquals(meta == 11 || meta == 12, MetallicBlocks.preset("chisel:laboratory", meta));
        assertFalse(MetallicBlocks.preset("chisel:technical2", 0));
        assertFalse(MetallicBlocks.preset("chisel:silverwood_planks", 0));
        assertFalse(MetallicBlocks.preset("minecraft:stone", 0));
    }

    @Test
    public void optimisedObjectsSharePositionsOnlyWithinOneSourceBlock() throws Exception {
        var out = new StringWriter();
        var c = new SelectionExport.Cursor();
        var at = new github.thehighcruw.dimensium.shared.math.Vec3DInt(1, 1, 0);
        c.begin(out, new ObjBatch.Host("blocks", "Wood", false, false, at), "blocks");
        int first = c.vertex(out, 1, 2, 3);
        c.begin(out, new ObjBatch.Host("blocks", "Steel", true, false, at), "blocks");
        assertEquals(first, c.vertex(out, 1, 2, 3));
        var next = new github.thehighcruw.dimensium.shared.math.Vec3DInt(1, 2, 0);
        c.begin(out, new ObjBatch.Host("blocks", "Steel", true, false, next), "blocks");
        assertNotEquals(first, c.vertex(out, 1, 2, 3));
    }

    @Test
    public void glassDoesNotOverrideExplicitMetalAndMaterialSplitsPreserveIndices() throws Exception {
        var out = new StringWriter();
        ObjTextures.surface(out, true, true);
        assertEquals("Pm 1\nPr 0.5\n", out.toString());
        out = new StringWriter();
        ObjTextures.surface(out, false, true);
        assertTrue(out.toString().contains("Ni 1.5"));
        var c = new SelectionExport.Cursor();
        c.begin(out, new ObjBatch.Host("block_1", "Color", false, true), "blocks");
        String glass = c.material(1);
        int v = c.vertex(out, 1, 2, 3);
        c.begin(out, new ObjBatch.Host("block_1", "Color", false, false), "blocks");
        assertNotEquals(glass, c.material(1));
        assertEquals(v, c.vertex(out, 1 + 1e-10, 2, 3));
        c.begin(out, new ObjBatch.Host("block_2", "Color", false, false), "blocks");
        assertNotEquals(v, c.vertex(out, 1, 2, 3));
    }
}
