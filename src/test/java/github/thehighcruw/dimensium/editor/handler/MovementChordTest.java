/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

public class MovementChordTest {

    @org.junit.Test
    public void controlAfterMotionDoesNotBecomeClearWhenChangingDirection() {
        MovementChord chord = new MovementChord();
        chord.key(1, true, true, false);
        chord.key(2, true, false, true);
        org.junit.Assert.assertTrue(chord.movingFirst());
        chord.key(3, true, true, false);
        chord.key(1, false, true, false);
        org.junit.Assert.assertTrue(chord.movingFirst());
        chord.key(3, false, true, false);
        chord.key(3, true, true, false);
        org.junit.Assert.assertFalse(chord.movingFirst());
        chord.clear();
        chord.key(2, true, false, true);
        chord.key(3, true, true, false);
        org.junit.Assert.assertFalse(chord.movingFirst());
    }
}
