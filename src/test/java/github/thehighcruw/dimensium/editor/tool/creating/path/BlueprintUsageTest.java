/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.path;

import static org.junit.Assert.assertEquals;

import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.Arrays;
import org.junit.Test;

public class BlueprintUsageTest {

    @Test
    public void overlapAndFilteredInstancesCountOnlyRemainingCopies() {
        var batch = new BlueprintUsage.Batch();
        for (int i = 0; i < 5; i++) {
            batch.begin(i, i == 0 ? "first" : "other");
            batch.mark(i, ChangeProposal.packKey(i, 2, 3));
        }
        batch.mark(1, ChangeProposal.packKey(0, 2, 3));
        var placed = Arrays.asList(new int[] {0, 2, 3}, new int[] {1, 2, 3}, new int[] {3, 2, 3});
        assertEquals(java.util.Collections.singletonMap("other", 2L), batch.counts(placed, false));
        assertEquals(java.util.Collections.singletonMap("other", 1L), batch.counts(placed, true));
    }
}
