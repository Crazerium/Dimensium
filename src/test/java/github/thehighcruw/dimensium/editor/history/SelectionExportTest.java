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

    @Test
    public void portableRegionRemapsExtendedIdsAndOmitsTileNbt() throws Exception {
        var temp = java.nio.file.Files.createTempDirectory("portable");
        try {
            var export = new MiExExport();
            var box = new TileVisuals.Box(0, 0, 0, 16, 8, 2, "", 0, 0xff0000);
            for (int i = 0; i < 2; i++)
                export.add(
                        i,
                        32,
                        0,
                        42123,
                        1337 + i,
                        "example:block",
                        java.util.Collections.singletonList(box),
                        0,
                        0,
                        0,
                        854,
                        "Test");
            export.write(temp);
            var region = new net.minecraft.world.chunk.storage.RegionFile(
                    temp.resolve("world/region/r.0.0.mca").toFile());
            try (var in = region.getChunkDataInputStream(0, 0)) {
                var level = net.minecraft.nbt.CompressedStreamTools.read(in).getCompoundTag("Level");
                var layer = level.getTagList("Sections", 10).getCompoundTagAt(0);
                assertEquals(2, layer.getByte("Y"));
                assertEquals(0x11, layer.getByteArray("Add")[0]);
                assertEquals(0x10, layer.getByteArray("Data")[0]);
                assertEquals(0, level.getTagList("TileEntities", 10).tagCount());
                assertEquals(1, level.getByteArray("Biomes")[0]);
            } finally {
                region.close();
            }
            assertTrue(java.nio.file.Files.exists(temp.resolve("world/level.dat")));
            assertTrue(java.nio.file.Files.exists(
                    temp.resolve("Dimensium-MiEx/assets/dimensium/models/block/part_1.json")));
            assertTrue(java.nio.file.Files.exists(
                    temp.resolve("Dimensium-MiEx/translation/minecraft/java/block_ids.json")));
            assertTrue(new String(
                            java.nio.file.Files.readAllBytes(temp.resolve("variants.json")),
                            java.nio.charset.StandardCharsets.UTF_8)
                    .contains("42123"));
        } finally {
            try (var paths = java.nio.file.Files.walk(temp)) {
                for (var path :
                        paths.sorted(java.util.Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                    java.nio.file.Files.deleteIfExists(path);
            }
        }
    }
}
