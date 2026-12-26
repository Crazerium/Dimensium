/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.magic;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.util.Collections;
import org.junit.Test;

public class ColourLibraryTest {

    @Test
    public void namedPalettesRetainColorsAndTags() throws Exception {
        var file = Files.createTempFile("swatches", ".json");
        try {
            var entry = new ColourLibrary.Group("Свет", "Город", "улицы,灯");
            entry.colors.add(0x003366);
            entry.colors.add(0xffffff);
            ColourLibrary.write(file, Collections.singletonList(entry));
            var copy = ColourLibrary.read(file).get(0);
            assertTrue(copy.matches("город"));
            assertTrue(copy.matches("СВЕТ"));
            assertTrue(copy.matches("灯"));
            assertEquals(entry.colors, copy.colors);
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
