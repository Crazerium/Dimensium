/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.stamp;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathStampOptions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class StampToolState {

    public static final StampToolState INSTANCE = new StampToolState();

    public static final float BASE_CHANCE_MIN = 0.0f;
    public static final float BASE_CHANCE_MAX = 1.0f;
    public static final float MIN_SPACING_MIN = 0.0f;
    public final PathStampOptions options = new PathStampOptions();
    public static final float ENTRY_CHANCE_MIN = 0.0f;
    public static final float ENTRY_CHANCE_MAX = 1.0f;
    public static final int OFFSET_Y_MIN = -64;
    public static final int OFFSET_Y_MAX = 64;

    /** Persistent seed. Combined with each location's x/z to deterministically vary placements. */
    public long toolSeed = ThreadLocalRandom.current().nextInt();

    public boolean scatter = true;
    public float baseChance = 1.0f;
    /** Fraction of max(clipW, clipD) used as minimum distance between stamp anchors. */
    public float minSpacingPct = 1.0f;

    public boolean flipsEnabled = true;
    public boolean randomYaw = false;
    public boolean randomXFlip = false;
    public boolean randomYFlip = false;
    public boolean randomZFlip = false;
    public boolean allowPartial = DimensiumConfig.partialByDefault();
    public boolean keepExisting = false;

    public final List<StampEntry> blueprints = new ArrayList<>();

    StampToolState() {}

    void copyFrom(StampToolState original) {
        options.restore(original.options);
        toolSeed = original.toolSeed;
        scatter = original.scatter;
        baseChance = original.baseChance;
        minSpacingPct = original.minSpacingPct;
        flipsEnabled = original.flipsEnabled;
        randomYaw = original.randomYaw;
        randomXFlip = original.randomXFlip;
        randomYFlip = original.randomYFlip;
        randomZFlip = original.randomZFlip;
        allowPartial = original.allowPartial;
        keepExisting = original.keepExisting;
        blueprints.clear();
        for (var entry : original.blueprints) {
            var copy = entry.isPipeline() ? new StampEntry(entry.pipeline) : new StampEntry(entry.blueprint);
            copy.chance = entry.chance;
            copy.offsetY = entry.offsetY;
            copy.usageName = entry.usageName;
            blueprints.add(copy);
        }
    }
}
