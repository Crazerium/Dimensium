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

    @Test(expected = java.io.IOException.class)
    public void rejectsOversizeItems() throws Exception {
        var shape = new NBTTagCompound();
        shape.setByteArray("big", new byte[65537]);
        PaletteExchange.encodeTag(shape);
    }
}
