/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import org.junit.Test;

public class I18nTest {

    @org.junit.Rule
    public org.junit.rules.TemporaryFolder temp = new org.junit.rules.TemporaryFolder();

    @Test
    public void retryAfterRecoveringDataAndSkippedCopiesRemainWarnings() {
        assertTrue(StatusBar.isWarning("dimensium.work.tile_retry"));
        assertTrue(StatusBar.isWarning("dimensium.stamp.overlap"));
        assertFalse(StatusBar.isWarning("dimensium.work.finished"));
    }

    @Test
    public void collapsedViewportFallsBackToTheBarWithoutLosingWarnings() {
        assertTrue(StatusBar.useViewport(true, 800, 600));
        assertFalse(StatusBar.useViewport(false, 800, 600));
        assertFalse(StatusBar.useViewport(true, 0, 600));
        assertFalse(StatusBar.useViewport(true, 800, 0));
    }

    @Test
    public void templatesAreExportedOnceAndNeverOverwriteUserChanges() throws Exception {
        var dir = temp.newFolder().toPath().resolve("lang");
        I18n.exportDefaults(dir);
        var ru = dir.resolve("ru_RU.lang");
        org.junit.Assert.assertTrue(java.nio.file.Files.size(ru) > 0);
        org.junit.Assert.assertTrue(java.nio.file.Files.size(dir.resolve("en_US.lang")) > 0);
        java.nio.file.Files.write(ru, new byte[] {1, 2});
        I18n.exportDefaults(dir);
        assertEquals(2, java.nio.file.Files.size(ru));
    }

    @Test
    public void keysAreScopedAndOverrideOnlyDefinedTranslations() throws Exception {
        var labels = new HashMap<String, String>();
        labels.put("dimensium.other", "fallback");
        String source = "dimensium.language=Пример = 1\n# comment\nminecraft.test=bad\n";
        I18n.read(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), labels);
        assertEquals("Пример = 1", labels.get("dimensium.language"));
        assertEquals("fallback", labels.get("dimensium.other"));
        assertEquals(2, labels.size());
    }
}
