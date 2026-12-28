/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

/** Roll back a committed prefix in reverse order. A failed restore leaves a contiguous undo entry. */
final class PlacementUndo {

    final int written;
    final int linked;
    int remaining;
    boolean conflict;

    PlacementUndo(int written, int linked, boolean restoredFailedCell) {
        this.written = remaining = written;
        this.linked = Math.min(written, linked);
        conflict = !restoredFailedCell;
    }

    boolean step(
            int limit,
            long deadline,
            java.util.function.IntPredicate restore,
            java.util.function.BooleanSupplier restoreLinked) {
        while (remaining > linked && limit-- > 0) {
            if (!restore.test(remaining - 1)) {
                conflict = true;
                return true;
            }
            --remaining;
            if (System.nanoTime() >= deadline && remaining > 0) return false;
        }
        if (remaining > linked) return false;
        if (linked > 0) {
            if (restoreLinked.getAsBoolean()) remaining = 0;
            else conflict = true;
        }
        return true;
    }
}
