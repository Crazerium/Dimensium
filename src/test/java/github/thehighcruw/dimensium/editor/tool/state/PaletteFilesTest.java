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
    public void oversizedSaveKeepsThePreviousPalette() throws Exception {
        var dir = temp.newFolder().toPath();
        var palette = new NBTTagCompound();
        palette.setString("id", java.util.UUID.randomUUID().toString());
        palette.setString("name", "Original");
        var blocks = new NBTTagList();
        palette.setTag("blocks", blocks);
        PaletteFiles.save(dir, java.util.Collections.singletonList(palette));
        var entry = new NBTTagCompound();
        entry.setByteArray("itemTag", new byte[1024 * 1024]);
        for (int i = 0; i < 97; i++) blocks.appendTag(entry);
        try {
            PaletteFiles.save(dir, java.util.Collections.singletonList(palette));
            org.junit.Assert.fail("Oversize palette should have been rejected");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("96 MiB"));
        }
        assertEquals(0, PaletteFiles.load(dir).get(0).getTagList("blocks", 10).tagCount());
    }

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

    @Test
    public void inventoryLinkMatchesNativeItemAndSurvivesFreshReads() throws Exception {
        var folder = temp.newFolder().toPath();
        byte[] data = new byte[65537];
        new java.util.Random(89).nextBytes(data);
        var tag = new NBTTagCompound();
        tag.setString("shape", "roof");
        String key = InventoryMaterial.save(folder, "arch:shape", 32, tag, data);
        assertEquals(64, key.length());
        assertArrayEquals(data, InventoryMaterial.load(folder, key, "arch:shape", 32, (NBTTagCompound) tag.copy()));
        assertNull(InventoryMaterial.load(folder, key, "arch:shape", 31, tag));
        assertNull(InventoryMaterial.load(folder, key, "another:shape", 32, tag));
        assertNull(InventoryMaterial.load(folder, key, "arch:shape", 32, null));
        assertNull(InventoryMaterial.load(folder, "../" + key, "arch:shape", 32, tag));
        assertNull(InventoryMaterial.load(temp.newFolder().toPath(), key, "arch:shape", 32, tag));
        Files.write(folder.resolve(key + ".dat"), new byte[] {0});
        assertNull(InventoryMaterial.load(folder, key, "arch:shape", 32, tag));
    }
}
