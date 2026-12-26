/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.SelectionState;
import java.util.Arrays;
import net.minecraft.block.Block;

/** An ordinary placement with an expected source block. Never a tile snapshot. */
public final class SourceGuard {

    private static final int CHECK_SOURCE = 52;

    private SourceGuard() {}

    public static int[] expect(int[] op, SelectionState.BlockData data) {
        if (op.length != 5 || data.snapshot() != 0) throw new IllegalArgumentException("Expected a plain block");
        int[] guarded = Arrays.copyOf(op, 7);
        guarded[5] = packed(Block.getIdFromBlock(data.block()), data.meta());
        guarded[6] = CHECK_SOURCE;
        return guarded;
    }

    static int packed(int id, int meta) {
        return (id << 16) | (meta & 65535);
    }

    public static boolean guarded(int[] op) {
        return op.length == 7 && op[6] == CHECK_SOURCE;
    }

    public static int[] placement(int[] op) {
        return guarded(op) ? Arrays.copyOf(op, 5) : op;
    }
}
