/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BlueprintIOTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static Blueprint blueprint(String name, int meta) {
        return new Blueprint(
                name,
                Collections.singletonList("тег"),
                Vec3DInt.ONE,
                Collections.singletonList(new ClipboardBlock(Vec3DInt.ZERO, "minecraft:wool", meta)),
                new byte[] {(byte) meta});
    }

    @Test
    public void tileArchiveSurvivesTagEditsAndKeepsIndexOrder() throws Exception {
        byte[] archive = {4, 2, 1};
        Blueprint original = new Blueprint(
                "Tiles",
                Collections.emptyList(),
                Vec3DInt.from(3, 1, 1),
                Arrays.asList(
                        new ClipboardBlock(Vec3DInt.ZERO, "mod:tile", 1, 2),
                        new ClipboardBlock(Vec3DInt.from(1, 0, 0), "minecraft:stone", 0),
                        new ClipboardBlock(Vec3DInt.from(2, 0, 0), "mod:tile", 2, 1)),
                null,
                archive);
        BlueprintIO.save(original, folder.getRoot());
        File file = new File(folder.getRoot(), "Tiles.dblueprint");
        BlueprintIO.updateTags(file, Collections.singletonList("перенос"));
        Blueprint loaded = BlueprintIO.load(file);
        assertArrayEquals(archive, loaded.tileArchive());
        assertEquals(original.offsets(), loaded.offsets());
        assertEquals(2, loaded.tileCount());
    }

    @Test(expected = java.io.IOException.class)
    public void refusingSessionHandleWithoutArchive() throws Exception {
        BlueprintIO.save(
                new Blueprint(
                        "Broken",
                        Collections.emptyList(),
                        Vec3DInt.ONE,
                        Collections.singletonList(new ClipboardBlock(Vec3DInt.ZERO, "mod:tile", 1, 77)),
                        null),
                folder.getRoot());
    }

    @Test
    public void editingAndClearingTagsOnlyChangesTheHeader() throws Exception {
        File dir = folder.getRoot();
        BlueprintIO.save(blueprint("Дом", 6), dir);
        File file = new File(dir, "Дом.dblueprint");
        byte[] body = compressedBody(file);
        BlueprintIO.updateTags(file, Arrays.asList("Дом", "房子"));
        assertEquals(Arrays.asList("Дом", "房子"), BlueprintIO.load(file).tags());
        BlueprintIO.updateTags(file, Collections.emptyList());
        Blueprint saved = BlueprintIO.load(file);
        assertTrue(saved.tags().isEmpty());
        assertEquals("Дом", saved.name());
        assertEquals(6, saved.offsets().get(0).meta());
        assertArrayEquals(body, compressedBody(file));
        assertArrayEquals(
                new byte[] {6}, Files.readAllBytes(BlueprintIO.sidecarFor(file).toPath()));
    }

    @Test
    public void unicodeNamesDoNotCollide() throws Exception {
        File dir = folder.getRoot();
        for (String name : new String[] {"Дом", "Лес", "房子"}) {
            BlueprintIO.save(blueprint(name, 3), dir);
        }
        assertEquals(3, BlueprintIO.scanBlueprints(dir).size());
        for (String name : new String[] {"Дом", "Лес", "房子"}) {
            Blueprint bp = BlueprintIO.load(new File(dir, name + ".dblueprint"));
            assertEquals(name, bp.name());
            assertEquals("тег", bp.tags().get(0));
            assertEquals(3, bp.offsets().get(0).meta());
        }
    }

    @Test
    public void duplicateAndSanitizedCollisionLeaveFileAndThumbnailIntact() throws Exception {
        File dir = folder.getRoot();
        BlueprintIO.save(blueprint("A B", 4), dir);
        for (String name : new String[] {"A B", "A_B", "A/B"}) {
            assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.save(blueprint(name, 5), dir));
        }
        File file = new File(dir, "A_B.dblueprint");
        assertEquals(4, BlueprintIO.load(file).offsets().get(0).meta());
        assertArrayEquals(
                new byte[] {4}, Files.readAllBytes(BlueprintIO.sidecarFor(file).toPath()));
    }

    @Test
    public void neverOverwriteBlueprintWithoutThumbnail() throws Exception {
        File dir = folder.getRoot();
        File file = folder.newFile("Дом.dblueprint");
        Files.write(file.toPath(), new byte[] {11});
        assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.save(blueprint("Дом", 3), dir));
        assertArrayEquals(new byte[] {11}, Files.readAllBytes(file.toPath()));
        assertFalse(BlueprintIO.sidecarFor(file).exists());
    }

    @Test
    public void renamePreservesTagsPayloadThumbnailAndFolder() throws Exception {
        File dir = folder.newFolder("structures");
        BlueprintIO.save(blueprint("Дом", 6), dir);
        File original = new File(dir, "Дом.dblueprint");
        byte[] body = compressedBody(original);

        File renamed = BlueprintIO.rename(original, "  大房子  ");
        assertEquals(new File(dir, "大房子.dblueprint"), renamed);
        assertFalse(original.exists());
        assertFalse(BlueprintIO.sidecarFor(original).exists());
        Blueprint bp = BlueprintIO.load(renamed);
        assertEquals("大房子", bp.name());
        assertEquals("тег", bp.tags().get(0));
        assertEquals(6, bp.offsets().get(0).meta());
        assertArrayEquals(body, compressedBody(renamed));
        assertArrayEquals(
                new byte[] {6},
                Files.readAllBytes(BlueprintIO.sidecarFor(renamed).toPath()));
    }

    @Test
    public void renameRejectsEmptyNamesAndExistingFilesOrThumbnails() throws Exception {
        File dir = folder.getRoot();
        BlueprintIO.save(blueprint("Дом", 1), dir);
        BlueprintIO.save(blueprint("Мой лес", 2), dir);
        File original = new File(dir, "Дом.dblueprint");
        File occupied = new File(dir, "Мой_лес.dblueprint");
        File orphan = folder.newFile("Test.dblueprint.png");
        byte[] before = Files.readAllBytes(original.toPath());
        assertThrows(IllegalArgumentException.class, () -> BlueprintIO.rename(original, "  "));
        assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.rename(original, "Мой/лес"));
        assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.rename(original, "Test"));
        assertArrayEquals(before, Files.readAllBytes(original.toPath()));
        assertEquals(2, BlueprintIO.load(occupied).offsets().get(0).meta());
        assertEquals(0, Files.size(orphan.toPath()));
        assertFalse(new File(dir, "Test.dblueprint").exists());
    }

    @Test
    public void renameCanChangeOnlyTheDisplayNameAndWorksWithoutThumbnail() throws Exception {
        File dir = folder.getRoot();
        Blueprint bp = blueprint("A B", 8);
        BlueprintIO.save(new Blueprint(bp.name(), bp.tags(), bp.clipDim(), bp.offsets(), null), dir);
        File original = new File(dir, "A_B.dblueprint");
        File renamed = BlueprintIO.rename(original, "A_B");
        assertEquals(original, renamed);
        assertEquals("A_B", BlueprintIO.loadHeader(original).name());
        File moved = BlueprintIO.rename(renamed, "Лес");
        assertEquals("Лес", BlueprintIO.loadHeader(moved).name());
        assertFalse(BlueprintIO.sidecarFor(moved).exists());
    }

    @Test
    public void movingFolderPreservesPayloadAndThumbnail() throws Exception {
        File dir = folder.newFolder("library");
        BlueprintIO.save(blueprint("Дом", 6), dir);
        File first = new File(dir, "Дом.dblueprint");
        byte[] body = compressedBody(first);
        File target = BlueprintIO.organize(first, dir, "City/街", Collections.singletonList("a"));
        assertFalse(first.exists());
        assertEquals(new File(dir, "City/街/Дом.dblueprint").getCanonicalFile(), target.getCanonicalFile());
        assertArrayEquals(body, compressedBody(target));
        assertEquals("a", BlueprintIO.loadHeader(target).tags().get(0));
        assertTrue(BlueprintIO.sidecarFor(target).isFile());
        try {
            BlueprintIO.organize(target, dir, "../unsafe", Collections.emptyList());
            org.junit.Assert.fail("Parent directory accepted");
        } catch (java.io.IOException expected) {
            assertTrue(target.exists());
        }
    }

    private static byte[] compressedBody(File file) throws Exception {
        byte[] bytes = Files.readAllBytes(file.toPath());
        int headerLength = ByteBuffer.wrap(bytes).getInt(4);
        return Arrays.copyOfRange(bytes, 8 + headerLength, bytes.length);
    }

    @Test
    public void singleFileDropKeepsRelativeFolderTagsAndSidecar() throws Exception {
        var dir = folder.newFolder("from");
        var other = folder.newFolder("to");
        BlueprintIO.save(blueprint("Дом", 6), dir);
        var file = BlueprintIO.organize(new File(dir, "Дом.dblueprint"), dir, "Town/街", Collections.singletonList("a"));
        var placed = BlueprintPack.importDrop(other.toPath(), file.toPath());
        assertTrue(placed.endsWith("Town/街/Дом.dblueprint"));
        assertTrue(placed.startsWith(other.toPath().toRealPath()));
        assertTrue(BlueprintIO.sidecarFor(placed.toFile()).exists());
        assertEquals("a", BlueprintIO.load(placed.toFile()).tags().get(0));
        var flat = BlueprintIO.organize(file, dir, "", Collections.emptyList());
        assertEquals("", BlueprintIO.storedFolder(flat));
    }

    @Test
    public void failedUploadCanBeRetriedWithoutLosingArchiveOrSwappingTiles() {
        var sel = new SelectionState();
        byte[] archive = {4, 8, 7};
        sel.beginArchive(31, 2, archive);
        sel.clipboard = new java.util.HashMap<>();
        sel.clipboard.put(0L, new SelectionState.BlockData(null, 4, 32));
        sel.clipboard.put(1L, new SelectionState.BlockData(null, 5, 0));
        sel.clipboard.put(2L, new SelectionState.BlockData(null, 6, 31));
        var old = sel.clipboard;
        sel.onArchive = () -> org.junit.Assert.fail("A failed transfer must not start Cut");
        sel.completeArchive(new byte[0]);
        org.junit.Assert.assertSame(archive, sel.tileArchive);
        org.junit.Assert.assertTrue(Blueprint.rebaseClipboard(sel, 1200));
        assertEquals(1201, sel.clipboard.get(0L).snapshot());
        assertEquals(0, sel.clipboard.get(1L).snapshot());
        assertEquals(1200, sel.clipboard.get(2L).snapshot());
        assertEquals(32, old.get(0L).snapshot());
        assertEquals(4, sel.clipboard.get(0L).meta());
        sel.clipboard.remove(0L);
        org.junit.Assert.assertFalse(Blueprint.rebaseClipboard(sel, 1300));
        assertEquals(1200, sel.firstTile);
        sel.beginArchive(1500, 1, null);
        sel.completeArchive(new byte[0]);
        assertEquals(0, sel.tileArchive.length);
    }

    @Test
    public void nativeArchitectureQuadsAreTriangulatedAndIncompleteFacesAreDiscarded() {
        var mesh = new ArchitectureGeometry();
        mesh.begin(4);
        mesh.vertex(new github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex(0, 0, 0));
        mesh.vertex(new github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex(1, 1, 0));
        mesh.vertex(new github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex(1, 1, 1));
        mesh.vertex(new github.thehighcruw.dimensium.editor.history.LittleMesh.Vertex(0, 0, 1));
        mesh.end();
        assertEquals(2, mesh.finish().triangles().size());
        mesh.begin(3);
        org.junit.Assert.assertNull(mesh.finish());
        org.junit.Assert.assertThrows(IllegalArgumentException.class, mesh::end);
    }

    @Test
    public void embeddedPreviewIsReadableAsPngAndSurvivesEditsAndBothImports() throws Exception {
        var root = folder.newFolder("library");
        var image = new java.awt.image.BufferedImage(3, 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
        image.setRGB(1, 1, 0xff123456);
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", bytes);
        var bp = new Blueprint(
                "Тест",
                Collections.emptyList(),
                Vec3DInt.ONE,
                Collections.singletonList(new ClipboardBlock(Vec3DInt.ZERO, "mod:tile", 0, 1)),
                bytes.toByteArray(),
                new byte[] {1, 2, 3});
        BlueprintIO.save(bp, root);
        File file = new File(root, "Тест.dbp.png");
        assertEquals(1, root.list().length);
        assertEquals(0xff123456, javax.imageio.ImageIO.read(file).getRGB(1, 1));
        assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.save(blueprint("Тест", 0), root));
        var legacy = new File(root, "old.dblueprint");
        BlueprintIO.save(blueprint("old", 0), root);
        assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.rename(legacy, "Тест"));
        assertThrows(FileAlreadyExistsException.class, () -> BlueprintIO.rename(file, "old"));
        assertTrue(BlueprintIO.sidecarFor(legacy).delete());
        assertTrue(legacy.delete());
        var renamed = BlueprintIO.rename(file, "Дом");
        var moved = BlueprintIO.organize(renamed, root, "Папка", Collections.singletonList("зелёный"));
        assertArrayEquals(bytes.toByteArray(), BlueprintIO.previewBytes(moved));
        assertEquals(Collections.singletonList(moved.getCanonicalFile()), BlueprintIO.scanBlueprints(root));
        assertEquals("Дом", BlueprintIO.loadHeader(moved).name());
        var copy = BlueprintPack.importDrop(root.toPath(), moved.toPath());
        var zip = BlueprintPack.export(root.toPath(), Collections.singletonList(moved));
        assertTrue(zip.endsWith("[1].zip"));
        var pack = BlueprintPack.importDrop(
                root.toPath(), root.toPath().resolve("export").resolve(zip));
        for (var path : Arrays.asList(copy, pack.resolve("Папка/Дом.dbp.png"))) {
            var result = BlueprintIO.load(path.toFile());
            assertEquals(Collections.singletonList("зелёный"), result.tags());
            assertArrayEquals(bp.tileArchive(), result.tileArchive());
            assertEquals(bp.offsets(), result.offsets());
        }
        byte[] damaged = Files.readAllBytes(copy);
        damaged[damaged.length - 16] ^= 1;
        Files.write(copy, damaged);
        assertThrows(java.io.IOException.class, () -> BlueprintIO.load(copy.toFile()));
    }

    @Test
    public void missingGroupKeepsTheCorrectHandlesWhenReconnecting() {
        var sel = new SelectionState();
        sel.beginArchive(300, 3, new byte[] {4, 8, 7});
        sel.clipboard = new java.util.HashMap<>();
        sel.clipboard.put(0L, new SelectionState.BlockData(null, 4, 302));
        var report = new ClipboardReport();
        report.omittedTiles().add(new ClipboardBlock(Vec3DInt.from(1, 0, 0), "missing:first", 0, 1));
        report.omittedTiles().add(new ClipboardBlock(Vec3DInt.from(2, 0, 0), "missing:second", 0, 2));
        sel.markMissingBlocks(report);
        org.junit.Assert.assertTrue(Blueprint.rebaseClipboard(sel, 600));
        assertEquals(602, sel.clipboard.get(0L).snapshot());
        assertEquals(2, sel.clipboardReport().omittedTiles().size());
    }
}
