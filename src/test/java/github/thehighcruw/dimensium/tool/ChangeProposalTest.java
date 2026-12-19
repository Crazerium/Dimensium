/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.tool;

import static org.junit.Assert.assertArrayEquals;

import java.util.Collections;
import org.junit.Test;

public class ChangeProposalTest {

    @Test
    public void previewPreservesSpecialBlockHandlesAndRotation() {
        int[] op = {-110, 255, 203, 554, 3, 179, 12};
        ChangeProposal preview = ChangeProposal.fromBlockList(Collections.singletonList(op));
        assertArrayEquals(op, preview.toOps().get(0));
    }

    @Test
    public void rewritingAProjectedPositionRemovesItsOldHandle() {
        int[] first = {12, 6, 40, 343, 15, 37, 8};
        int[] last = {12, 6, 40, 41, 0};
        ChangeProposal preview = ChangeProposal.fromBlockList(java.util.Arrays.asList(first, last));
        assertArrayEquals(last, preview.toOps().get(0));
    }
}
