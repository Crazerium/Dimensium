/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.handler.EditorWork;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class ObjEffectsTest {

    @Test
    public void savesOnlyTransitionsIncludingAnInitiallyLitLamp() {
        var t = new ObjEffects.Track("DMLamp1_", null);
        boolean[] values = {true, true, false, false, true, true, true, false};
        for (int i = 0; i < values.length; i++) t.sample(i, values[i]);
        assertEquals(Arrays.asList(0, 2, 4, 7), t.toggles);
        assertTrue(ObjEffects.muffler("gregtech.api.metatileentity.implementations.MTEHatchMuffler"));
        assertFalse(ObjEffects.muffler("gregtech.api.metatileentity.implementations.MTEHatch"));
    }

    @Test
    public void clockGateRunsOncePerSampleAndCanBeCancelled() {
        var time = new AtomicInteger(1);
        var done = new AtomicInteger();
        var cancelled = new AtomicInteger();
        var count = new AtomicInteger();
        try {
            EditorWork.sample(
                    3,
                    () -> true,
                    () -> time.get() > count.get(),
                    i -> assertEquals(i, count.getAndIncrement()),
                    done::incrementAndGet,
                    cancelled::incrementAndGet);
            assertEquals(1, count.get());
            EditorWork.advance();
            assertEquals(1, count.get());
            time.incrementAndGet();
            EditorWork.advance();
            assertEquals(2, count.get());
            EditorWork.cancel();
            assertEquals(0, done.get());
            assertEquals(1, cancelled.get());
        } finally {
            EditorWork.cancel();
        }
    }
}
