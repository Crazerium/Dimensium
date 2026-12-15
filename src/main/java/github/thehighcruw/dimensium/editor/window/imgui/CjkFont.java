/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.imgui;

import github.thehighcruw.dimensium.Dimensium;
import imgui.ImFontAtlas;
import imgui.ImFontConfig;
import java.io.File;
import java.util.Arrays;
import java.util.BitSet;

/** Supplement Nunito with a local font only when the editor encounters East Asian text. */
final class CjkFont {

    private final BitSet glyphs = new BitSet();
    private File font;
    private boolean unavailable;
    private boolean dirty;

    void request(String text) {
        if (unavailable) return;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 0x2E80 && c <= 0x9FFF) || (c >= 0xF900 && c <= 0xFAFF) || (c >= 0xFF00 && c <= 0xFFEF)) {
                if (!glyphs.get(c)) {
                    glyphs.set(c);
                    dirty = true;
                }
            }
        }
    }

    boolean needsRebuild() {
        return dirty;
    }

    void merge(ImFontAtlas atlas, float size) {
        dirty = false;
        if (glyphs.isEmpty() || unavailable) return;
        if (font == null) {
            font = findFont();
            if (font == null) {
                unavailable = true;
                Dimensium.logger.warn("No system font for Chinese blueprint text found");
                return;
            }
            // Preload common characters once. Extend the atlas for rarer characters as they occur.
            short[] common = atlas.getGlyphRangesChineseSimplifiedCommon();
            for (int i = 0; i + 1 < common.length && common[i] != 0; i += 2) {
                int start = common[i] & 0xFFFF;
                if (start >= 0x2E80) glyphs.set(start, (common[i + 1] & 0xFFFF) + 1);
            }
        }
        ImFontConfig config = new ImFontConfig();
        try {
            config.setMergeMode(true);
            config.setPixelSnapH(true);
            config.setOversampleH(1);
            config.setOversampleV(1);
            atlas.addFontFromFileTTF(font.getAbsolutePath(), size, config, ranges());
        } finally {
            config.destroy();
        }
    }

    short[] ranges() {
        short[] pairs = new short[glyphs.cardinality() * 2 + 1];
        int n = 0;
        for (int start = glyphs.nextSetBit(0); start >= 0; ) {
            int end = glyphs.nextClearBit(start);
            pairs[n++] = (short) start;
            pairs[n++] = (short) (end - 1);
            start = glyphs.nextSetBit(end);
        }
        return Arrays.copyOf(pairs, n + 1);
    }

    private static File findFont() {
        String windir = System.getenv("WINDIR");
        String[] candidates = {
            (windir != null ? windir : "C:/Windows") + "/Fonts/msyh.ttc",
            (windir != null ? windir : "C:/Windows") + "/Fonts/simsun.ttc",
            "/System/Library/Fonts/PingFang.ttc",
            "/System/Library/Fonts/STHeiti Medium.ttc",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/opentype/noto/NotoSansCJKsc-Regular.otf",
            "/usr/share/fonts/noto/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/noto-cjk/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/google-noto-cjk/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"
        };
        for (String path : candidates) {
            File candidate = new File(path);
            if (candidate.isFile() && candidate.canRead()) return candidate;
        }
        return null;
    }
}
