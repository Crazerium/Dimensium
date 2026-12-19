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
