/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.imgui;

import static org.junit.Assert.*;

import org.junit.Test;

public class CjkFontTest {

    @Test
    public void latinAndCyrillicNeedNoExtraFont() {
        CjkFont font = new CjkFont();
        font.request("Factory 2 — Сборочный цех");
        assertFalse(font.needsRebuild());
    }

    @Test
    public void rangesAreSortedMergedAndZeroTerminatedIncludingHighCodepoints() {
        CjkFont font = new CjkFont();
        font.request("龍一丁一");
        font.request("龍");
        assertTrue(font.needsRebuild());
        assertArrayEquals(new short[] {0x4e00, 0x4e01, (short) 0x9f8d, (short) 0x9f8d, 0}, font.ranges());
    }
}
