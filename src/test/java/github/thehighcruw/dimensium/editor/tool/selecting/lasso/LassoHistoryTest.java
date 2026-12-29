/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.selecting.lasso;

public class LassoHistoryTest {

    @org.junit.Test
    public void addingAPointAfterUndoBranchesThePolygon() {
        var lasso = LassoSelectToolState.INSTANCE;
        lasso.polygon = true;
        try {
            lasso.addPoint(1, 2);
            lasso.step(false);
            org.junit.Assert.assertTrue(lasso.editing());
            lasso.step(true);
            org.junit.Assert.assertEquals(1, lasso.polygonPoints.size());
            lasso.step(false);
            lasso.addPoint(4, 5);
            org.junit.Assert.assertFalse(lasso.hasStep(true));
            lasso.cancel();
            org.junit.Assert.assertFalse(lasso.editing());
        } finally {
            lasso.cancel();
            lasso.polygon = false;
        }
    }

    @org.junit.Test
    public void freehandDraftSurvivesToolSwitchAndAllowsRedo() {
        var state = LassoSelectToolState.INSTANCE;
        try {
            state.addPoint(1, 1);
            state.addPoint(2, 2);
            state.dragging = false;
            state.resume();
            org.junit.Assert.assertTrue(state.waitForEnter());
            org.junit.Assert.assertTrue(state.editing());
            state.step(false);
            state.step(true);
            org.junit.Assert.assertEquals(2, state.polygonPoints.size());
        } finally {
            state.cancel();
        }
        org.junit.Assert.assertFalse(state.waitForEnter());
    }
}
