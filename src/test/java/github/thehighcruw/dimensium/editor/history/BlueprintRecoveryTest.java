/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRecovery;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BlueprintRecoveryTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final Vec3DInt SIZE = Vec3DInt.from(3, 1, 1);

    private File oldFile() throws Exception {
        var bp = new Blueprint(
                "legacy",
                Collections.singletonList("factory"),
                SIZE,
                Arrays.asList(
                        new ClipboardBlock(Vec3DInt.from(2, 0, 0), "mod:tile", 4),
                        new ClipboardBlock(Vec3DInt.ZERO, "mod:tile", 3),
                        new ClipboardBlock(Vec3DInt.from(1, 0, 0), "minecraft:stone", 0)),
                null);
        BlueprintIO.save(bp, folder.getRoot());
        return new File(folder.getRoot(), "legacy.dblueprint");
    }

    private static SelectionState source(String id, int meta, int distance) throws Exception {
        SelectionState state = new SelectionState();
        state.clipDim = SIZE;
        state.clipboard = new HashMap<>();
        var root = new NBTTagCompound();
        var entries = new NBTTagList();
        for (int i = 0; i < 2; i++) {
            var tile = new NBTTagCompound();
            tile.setString("block", id);
            tile.setInteger("meta", meta + i);
            tile.setIntArray("offset", new int[] {i * distance, 0, 0});
            entries.appendTag(tile);
            state.clipboard.put(
                    SelectionState.clipboardKey(2 * i, 0, 0), new SelectionState.BlockData(null, meta + i, 61 + i));
        }
        root.setInteger("version", 1);
        root.setTag("tiles", entries);
        state.beginArchive(61, 2, TileArchive.seal(root, new byte[32]));
        return state;
    }

    @Test
    public void repairKeepsOriginalAndSignedIndexOrder() throws Exception {
        var old = oldFile();
        var before = Files.readAllBytes(old.toPath());
        var donor = source("mod:tile", 3, 2);
        var recovery = BlueprintRecovery.capture(donor);
        assertNotNull(recovery);
        assertEquals("legacy-repaired", recovery.saveCopy(old));
        assertEquals("legacy-repaired-1", recovery.saveCopy(old));
        assertArrayEquals(before, Files.readAllBytes(old.toPath()));
        var file = new File(folder.getRoot(), "legacy-repaired.dblueprint");
        var saved = BlueprintIO.load(file);
        assertEquals("factory", saved.tags().get(0));
        assertEquals(2, saved.offsets().get(0).snapshot());
        assertEquals(1, saved.offsets().get(1).snapshot());
        assertEquals(0, saved.offsets().get(2).snapshot());
        assertArrayEquals(donor.tileArchive, saved.tileArchive());
        assertEquals(
                2,
                TileArchive.open(saved.tileArchive(), new byte[32])
                        .getTagList("tiles", 10)
                        .tagCount());
        assertNull(recovery.saveCopy(file));
        assertEquals(61, donor.firstTile);
    }

    @Test
    public void mismatchesAndIncompleteReferencesNeverWriteFiles() throws Exception {
        var old = oldFile();
        assertNull(BlueprintRecovery.capture(source("mod:other", 3, 2)).saveCopy(old));
        assertNull(BlueprintRecovery.capture(source("mod:tile", 4, 2)).saveCopy(old));
        assertNull(BlueprintRecovery.capture(source("mod:tile", 3, 1)).saveCopy(old));
        var donor = source("mod:tile", 3, 2);
        donor.clipDim = Vec3DInt.ONE;
        assertNull(BlueprintRecovery.capture(donor).saveCopy(old));
        donor.clipboard.remove(0L);
        assertNull(BlueprintRecovery.capture(donor));
        assertEquals(1, BlueprintIO.scanBlueprints(folder.getRoot()).size());
    }

    @Test
    public void reportSeparatesDefaultFixturesFromUnavailableRowsAcrossMerges() {
        var report = new ClipboardReport();
        var extra = new ClipboardReport();
        report.add("example:lamp", 0, Vec3DInt.ZERO, ClipboardReport.Reason.DEFAULT);
        extra.add("example:lamp", 0, Vec3DInt.ONE, ClipboardReport.Reason.NO_DATA);
        report.merge(extra);
        assertEquals(1, report.missing());
        assertEquals(1, report.reset());
        assertEquals(2, report.reasons("example:lamp:0").size());
    }
}
