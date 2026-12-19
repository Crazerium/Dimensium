/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.box;

import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;

public class BoxSelectToolState {

    public static final BoxSelectToolState INSTANCE = new BoxSelectToolState();

    public boolean leftSubtract;
    public BooleanOp stroke;

    public BooleanOp effective(boolean ctrl, boolean shift) {
        if (ctrl) return booleanOp == BooleanOp.SUBTRACT ? BooleanOp.ADD : BooleanOp.SUBTRACT;
        if (shift) return BooleanOp.ADD;
        return booleanOp;
    }

    public BooleanOp booleanOp = BooleanOp.ADD;
}
