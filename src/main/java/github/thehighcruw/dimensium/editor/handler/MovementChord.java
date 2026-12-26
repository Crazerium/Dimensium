/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

/** Tracks key order, which polling the current modifier mask alone cannot recover. */
final class MovementChord {

    private final java.util.BitSet movement = new java.util.BitSet();
    private boolean ctrl;
    private boolean movingFirst;

    void key(int key, boolean down, boolean movementKey, boolean controlKey) {
        if (controlKey) {
            if (down && !ctrl) movingFirst = !movement.isEmpty();
            ctrl = down;
            if (!down) movingFirst = false;
        }
        if (movementKey || !down) movement.set(key, down);
        if (movement.isEmpty()) movingFirst = false;
    }

    boolean movingFirst() {
        return movingFirst;
    }

    void clear() {
        ctrl = false;
        movingFirst = false;
        movement.clear();
    }
}
