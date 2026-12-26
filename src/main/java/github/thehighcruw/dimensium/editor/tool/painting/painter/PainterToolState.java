/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.painter;

public class PainterToolState {

    public static final PainterToolState INSTANCE = new PainterToolState();

    public boolean invert;
    public boolean usePalette, rgb, restrictColor;

    public void selectPalette(boolean active) {
        if (rgb && active) {
            restrictColor = true;
            return;
        }
        rgb = false;
        usePalette = active;
    }

    public boolean blend;
    public boolean singleBlend;
    public boolean blendNeighbours;
    public boolean restrictBlend;
    public boolean painterMaskSurface = false;
    public boolean painterTypeReplace = false;
}
