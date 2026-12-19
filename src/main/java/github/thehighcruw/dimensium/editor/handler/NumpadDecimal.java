/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;

/**
 * lwjgl3ify 3.1.1 translates KEY_DECIMAL to SDL_KP_DECIMAL (220) instead of
 * the ordinary keypad period SDL_KP_PERIOD (99). The latter also has no translated key event.
 */
final class NumpadDecimal {

    private static Field sdlState = lookup();

    private NumpadDecimal() {}

    private static Field lookup() {
        try {
            return Class.forName("org.lwjglx.input.Keyboard", false, NumpadDecimal.class.getClassLoader())
                    .getField("sdlKeyPressedArray");
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    static boolean pressed() {
        if (sdlState == null) return false;
        try {
            return pressed((ByteBuffer) sdlState.get(null));
        } catch (IllegalAccessException | ClassCastException | LinkageError e) {
            sdlState = null;
            return false;
        }
    }

    static boolean pressed(ByteBuffer state) {
        return state != null && state.limit() > 99 && state.get(99) != 0;
    }
}
