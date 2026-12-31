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

    private static SelectionState single(int x, int meta, String text) throws Exception {
        var state = new SelectionState();
        state.clipDim = SIZE;
        state.clipboard = new HashMap<>();
        state.clipboard.put(SelectionState.clipboardKey(x, 0, 0), new SelectionState.BlockData(null, meta, 61));
        var root = new NBTTagCompound();
        var tile = new NBTTagCompound();
        tile.setString("block", "mod:tile");
        tile.setInteger("meta", meta);
        tile.setString("type", "example:tile");
        tile.setIntArray("offset", new int[3]);
        tile.setString("text", text);
        var entries = new NBTTagList();
        entries.appendTag(tile);
        root.setTag("tiles", entries);
        root.setInteger("version", 1);
        state.beginArchive(61, 1, TileArchive.seal(root, new byte[32]));
        return state;
    }

    @Test
    public void independentRepairsKeepSignedRowsAndRejectDamagedComponents() throws Exception {
        File old = oldFile();
        String first = BlueprintRecovery.capture(single(2, 4, "first")).saveCopy(old);
        var one = new File(folder.getRoot(), first + ".dblueprint");
        String second = BlueprintRecovery.capture(single(0, 3, "second")).saveCopy(one);
        var two = new File(folder.getRoot(), second + ".dblueprint");
        var bp = BlueprintIO.load(two);
        assertEquals(2, bp.tileCount());
        var rows = TileArchiveSet.verified(bp.tileArchive(), 2, new byte[32]);
        assertEquals(
                "first",
                rows.getCompoundTagAt(bp.offsets().get(0).snapshot() - 1).getString("text"));
        assertEquals(
                "second",
                rows.getCompoundTagAt(bp.offsets().get(1).snapshot() - 1).getString("text"));
        var refresh = BlueprintRecovery.capture(single(2, 4, "updated")).saveCopy(two);
        var merged = BlueprintIO.load(new File(folder.getRoot(), refresh + ".dblueprint"));
        var after = TileArchiveSet.verified(merged.tileArchive(), 2, new byte[32]);
        assertEquals("updated", after.getCompoundTagAt(0).getString("text"));
        assertEquals("second", after.getCompoundTagAt(1).getString("text"));
        for (int pos : new int[] {24, bp.tileArchive().length - 1}) {
            byte[] bad = bp.tileArchive().clone();
            bad[pos] ^= 1;
            try {
                TileArchiveSet.verified(bad, 2, new byte[32]);
                fail("Accepted damaged component");
            } catch (java.io.IOException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test
    public void aCompleteDonorReplacesEvenAnUnreadablePayload() throws Exception {
        var blueprint = BlueprintIO.load(oldFile());
        var rows = new java.util.ArrayList<>(blueprint.offsets());
        rows.set(0, new ClipboardBlock(Vec3DInt.from(2, 0, 0), "mod:tile", 4, 1));
        BlueprintIO.save(new Blueprint("broken", blueprint.tags(), SIZE, rows, null, new byte[64]), folder.getRoot());
        var file = new File(folder.getRoot(), "broken.dblueprint");
        var copy = BlueprintRecovery.capture(source("mod:tile", 3, 2)).saveCopy(file);
        assertEquals(
                2,
                BlueprintIO.load(new File(folder.getRoot(), copy + ".dblueprint"))
                        .tileCount());
        assertArrayEquals(new byte[64], BlueprintIO.load(file).tileArchive());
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
    public void copyKeepsRepairCoordinatesWithoutGivingCutOrMoveAPhantomSource() {
        var report = new ClipboardReport();
        report.unavailable("example:pipe", 2, Vec3DInt.ZERO, true);
        report.unavailable("example:device", 1, Vec3DInt.ONE, false);
        assertEquals(2, report.missing());
        assertEquals(1, report.omittedTiles().size());
        var placeholder = report.omittedTiles().get(0);
        assertEquals("example:pipe", placeholder.registryName());
        assertEquals(2, placeholder.meta());
        assertEquals(Vec3DInt.ZERO, placeholder.offset());
        assertEquals(0, placeholder.snapshot());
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
