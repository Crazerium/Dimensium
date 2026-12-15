/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool;

import static org.junit.Assert.*;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.junit.Test;

public class ToolDescriptionTest {

    @Test
    public void allToolsHaveLocalizedNamesAndDescriptions() throws Exception {
        for (String locale : new String[] {"en_US", "ru_RU"}) {
            Properties labels = new Properties();
            try (InputStream in = getClass().getResourceAsStream("/assets/dimensium/lang/" + locale + ".lang")) {
                assertNotNull(locale, in);
                labels.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
            for (Tool tool : Tool.values()) {
                String name = labels.getProperty(tool.label, "");
                String description = labels.getProperty(tool.label + ".description", "");
                assertFalse(locale + " " + tool, name.isEmpty());
                assertTrue(locale + " " + tool, description.length() > name.length());
            }
        }
    }
}
