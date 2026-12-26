/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.SelectionState;
import java.util.Arrays;
import net.minecraft.block.Block;

/** Compare a remote source before writing, independently of destination tile metadata. */
public final class SourceGuard {

    private static final int CHECK_SOURCE = 52;

    private SourceGuard() {}

    public static int[] expect(int[] op, SelectionState.BlockData data) {
        // Keep the placement prefix intact when a reflected copy overlaps the move source.
        if (op.length == 8) {
            int[] guarded = Arrays.copyOf(op, 10);
            guarded[8] =
                    data.snapshot() != 0 ? data.snapshot() : packed(Block.getIdFromBlock(data.block()), data.meta());
            guarded[9] = data.snapshot() != 0 ? 1 : 0;
            return guarded;
        }
        if (op.length != 5 || data.snapshot() != 0) {
            int[] guarded = Arrays.copyOf(op, 9);
            guarded[7] =
                    data.snapshot() != 0 ? data.snapshot() : packed(Block.getIdFromBlock(data.block()), data.meta());
            guarded[8] = op.length + (data.snapshot() != 0 ? 8 : 0);
            return guarded;
        }
        int[] guarded = Arrays.copyOf(op, 7);
        guarded[5] = packed(Block.getIdFromBlock(data.block()), data.meta());
        guarded[6] = CHECK_SOURCE;
        return guarded;
    }

    static int packed(int id, int meta) {
        return (id << 16) | (meta & 65535);
    }

    public static boolean guarded(int[] op) {
        return op.length == 10 || op.length == 9 || op.length == 7 && op[6] == CHECK_SOURCE;
    }

    static boolean expectsTile(int[] op) {
        return op.length == 10 ? op[9] != 0 : op.length == 9 && op[8] >= 8;
    }

    static int expected(int[] op) {
        return op.length == 10 ? op[8] : op.length == 9 ? op[7] : op[5];
    }

    public static int[] placement(int[] op) {
        if (op.length == 10) return Arrays.copyOf(op, 8);
        return guarded(op) ? Arrays.copyOf(op, op.length == 9 ? op[8] & 7 : 5) : op;
    }
}
