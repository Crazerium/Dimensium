/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.world.tool.strategy;

import github.thehighcruw.dimensium.editor.handler.SelectionOps;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.BuilderToolState;

public class MoveStrategy implements BuilderToolStrategy {

    @Override
    public boolean needsCapture() {
        return true;
    }

    @Override
    public void confirm(BuilderToolState bts, SelectionState sel) {
        Vec3DInt origin = sel.min().plus(bts.offset);

        // Snapshot air ops now — clearSelection() runs right after confirm() returns.
        var ops = SelectionOps.guardedMove(sel, SelectionOps.clipboardToPlacements(sel, origin));
        if (!ops.isEmpty()) BlockSender.sendChunked(ops, "Move");
    }
}
