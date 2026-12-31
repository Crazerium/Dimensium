/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.imgui;

import static org.junit.Assert.*;

import org.junit.Test;

public class EditorThemesTest {

    @Test
    public void acceptsRgbAndRgbaAndRejectsMalformedOverrides() {
        assertEquals(0xe011abff, EditorThemes.rgba("#e011AB"));
        assertEquals(0x0102ff33, EditorThemes.rgba("0102ff33"));
        assertThrows(IllegalArgumentException.class, () -> EditorThemes.rgba("abc"));
        assertThrows(IllegalArgumentException.class, () -> EditorThemes.rgba("zz334477"));
    }
}
