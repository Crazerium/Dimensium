/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

public class TagQueryTest {

    @org.junit.Test
    public void commaSeparatedTagsMustAllMatch() {
        var terms = TagQuery.parse(" Баш, , STONE, ");
        org.junit.Assert.assertTrue(TagQuery.matches(terms, java.util.Arrays.asList("Башня", "Stone")));
        org.junit.Assert.assertFalse(TagQuery.matches(terms, java.util.Arrays.asList("Башня")));
        org.junit.Assert.assertEquals("stone", TagQuery.toggle("Башня, stone", "башня", true));
        org.junit.Assert.assertEquals("stone", TagQuery.toggle("Башня", "stone", false));
    }
}
