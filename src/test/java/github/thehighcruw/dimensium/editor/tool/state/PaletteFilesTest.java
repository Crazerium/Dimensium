/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.util.Arrays;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PaletteFilesTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void brokenPaletteIsIsolatedAndNestedItemDataSurvives() throws Exception {
        var dir = temp.newFolder().toPath();
        var a = new NBTTagCompound();
        a.setString("id", java.util.UUID.randomUUID().toString());
        a.setString("name", "Тест");
        var blocks = new NBTTagList();
        var stack = new NBTTagCompound();
        var item = new NBTTagCompound();
        item.setIntArray("parts", new int[] {12, 34});
        stack.setTag("itemTag", item);
        blocks.appendTag(stack);
        a.setTag("blocks", blocks);
        var b = (NBTTagCompound) a.copy();
        b.setString("id", java.util.UUID.randomUUID().toString());
        PaletteFiles.save(dir, Arrays.asList(a, b));
        Files.write(dir.resolve(a.getString("id") + ".dat"), new byte[] {7, 8});
        var read = PaletteFiles.load(dir);
        assertEquals(1, read.size());
        assertEquals(b, read.get(0));
        Files.delete(dir.resolve(b.getString("id") + ".dat"));
        assertTrue(PaletteFiles.load(dir).isEmpty());
    }
}
