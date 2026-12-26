/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

public class PaletteTagTest {

    @Test
    public void preservesShapeMaterialAndNestedData() throws Exception {
        var shape = new NBTTagCompound();
        shape.setString("BaseName", "minecraft:stone");
        shape.setInteger("Shape", 34);
        shape.setTag("custom", new NBTTagCompound());
        assertEquals(shape, PaletteExchange.decodeTag(PaletteExchange.encodeTag(shape)));
    }

    @Test
    public void transfersLargeSnapshotInPalette() throws Exception {
        var tag = new NBTTagCompound();
        tag.setByteArray("archive", new byte[1024 * 1024]);
        assertEquals(tag, PaletteExchange.decodeTag(PaletteExchange.encodeTag(tag)));
    }

    @Test(expected = java.io.IOException.class)
    public void rejectsOversizeItems() throws Exception {
        var shape = new NBTTagCompound();
        shape.setByteArray("big", new byte[PaletteExchange.MAX_TAG]);
        PaletteExchange.encodeTag(shape);
    }
}
