/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import java.util.ArrayDeque;
import java.util.Deque;
import org.lwjgl.input.Keyboard;

@SideOnly(Side.CLIENT)
public final class ViewState {

    public static final ViewState INSTANCE = new ViewState();

    private ViewState() {}

    public boolean showSelection = true;
    public boolean outlineOnly;
    public boolean showKeyPresses = DimensiumConfig.showPressedKeys;
    public boolean flipCanvas = false;

    // Key press log for the "Show Key Presses" overlay.
    private static final int MAX_LOG = 8;
    public static final long FADE_MS = 2500;

    public static final class KeyPressEntry {

        public final String label;
        public long timeMs;
        public int count = 1;

        KeyPressEntry(String label, long timeMs) {
            this.label = label;
            this.timeMs = timeMs;
        }
    }

    private final Deque<KeyPressEntry> keyLog = new ArrayDeque<>();

    private int pendingMods;

    public void logInput(int key, boolean down, int mods) {
        int modifier =
                switch (key) {
                    case Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL -> Dimensium.MOD_CTRL;
                    case Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT -> Dimensium.MOD_SHIFT;
                    case Keyboard.KEY_LMENU, Keyboard.KEY_RMENU -> Dimensium.MOD_ALT;
                    default -> 0;
                };
        if (modifier != 0) {
            if (down) pendingMods = mods | modifier;
            else if ((pendingMods & modifier) != 0) logKey(chord(pendingMods, ""));
        } else if (down) logKey(chord(mods, Keyboard.getKeyName(key)));
    }

    public static String chord(int mods, String key) {
        var label = new java.util.StringJoiner("+");
        if ((mods & Dimensium.MOD_CTRL) != 0) label.add("Ctrl");
        if ((mods & Dimensium.MOD_SHIFT) != 0) label.add("Shift");
        if ((mods & Dimensium.MOD_ALT) != 0) label.add("Alt");
        if (key != null && !key.isEmpty()) label.add(key);
        return label.toString();
    }

    public void logKey(String label) {
        pendingMods = 0;
        KeyPressEntry previous = keyLog.peekLast();
        long now = System.currentTimeMillis();
        if (previous != null && label.equals(previous.label) && now - previous.timeMs < 800) {
            previous.count++;
            previous.timeMs = now;
            return;
        }
        if (keyLog.size() >= MAX_LOG) keyLog.pollFirst();
        keyLog.addLast(new KeyPressEntry(label, System.currentTimeMillis()));
    }

    public Deque<KeyPressEntry> keyLog() {
        return keyLog;
    }
}
