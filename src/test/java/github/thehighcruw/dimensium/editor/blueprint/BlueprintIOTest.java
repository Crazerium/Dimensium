/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.File;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.util.Collections;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BlueprintIOTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static Blueprint blueprint(String name, int meta) {
        return new Blueprint(
                name,
                Collections.singletonList("тег"),
                Vec3DInt.ONE,
                Collections.singletonList(new ClipboardBlock(Vec3DInt.ZERO, "minecraft:wool", meta)),
                new byte[] {(byte) meta});
    }

    @Test
    public void unicodeNamesDoNotCollide() throws Exception {
        File dir = folder.getRoot();
        for (String name : new String[] {"Дом", "Лес", "房子"}) {
            BlueprintIO.save(blueprint(name, 3), dir);
        }
        assertEquals(3, BlueprintIO.scanBlueprints(dir).size());
        for (String name : new String[] {"Дом", "Лес", "房子"}) {
            Blueprint bp = BlueprintIO.load(new File(dir, name + ".dblueprint"));
            assertEquals(name, bp.name());
            assertEquals("тег", bp.tags().get(0));
            assertEquals(3, bp.offsets().get(0).meta());
        }
    }

    @Test
    public void duplicateAndSanitizedCollisionLeaveFileAndThumbnailIntact() throws Exception {
        File dir = folder.getRoot();
        BlueprintIO.save(blueprint("A B", 4), dir);
        for (String name : new String[] {"A B", "A_B", "A/B"}) {
            assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.save(blueprint(name, 5), dir));
        }
        File file = new File(dir, "A_B.dblueprint");
        assertEquals(4, BlueprintIO.load(file).offsets().get(0).meta());
        assertArrayEquals(
                new byte[] {4}, Files.readAllBytes(BlueprintIO.sidecarFor(file).toPath()));
    }

    @Test
    public void neverOverwriteBlueprintWithoutThumbnail() throws Exception {
        File dir = folder.getRoot();
        File file = folder.newFile("Дом.dblueprint");
        Files.write(file.toPath(), new byte[] {11});
        assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.save(blueprint("Дом", 3), dir));
        assertArrayEquals(new byte[] {11}, Files.readAllBytes(file.toPath()));
        assertFalse(BlueprintIO.sidecarFor(file).exists());
    }
}
