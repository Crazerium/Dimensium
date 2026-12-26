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
}
