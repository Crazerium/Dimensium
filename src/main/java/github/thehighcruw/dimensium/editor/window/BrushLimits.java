/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.tool.Tool;

public final class BrushLimits {

    private BrushLimits() {}

    public static final java.util.Set<Tool> TOOLS = java.util.Collections.unmodifiableSet(java.util.EnumSet.of(
            Tool.FREEHAND_DRAW,
            Tool.SCULPT_DRAW,
            Tool.PAINTER,
            Tool.NOISE,
            Tool.ROCK,
            Tool.SMOOTH,
            Tool.GRADIENT,
            Tool.ROUGHEN,
            Tool.MELT,
            Tool.SHATTER,
            Tool.DISTORT,
            Tool.WELD,
            Tool.ELEVATION,
            Tool.SLOPE));

    public static boolean restricted() {
        if (!DimensiumConfig.limitBrushToSelection) return false;
        Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        return TOOLS.contains(tool) && !disabled(DimensiumConfig.unrestrictedBrushes, tool);
    }

    public static boolean disabled(String list, Tool tool) {
        return !list.isEmpty() && ("," + list + ",").contains("," + tool.name() + ",");
    }

    public static String toggle(String list, Tool tool) {
        java.util.StringJoiner result = new java.util.StringJoiner(",");
        for (Tool t : TOOLS) if (disabled(list, t) ^ (t == tool)) result.add(t.name());
        return result.toString();
    }
}
