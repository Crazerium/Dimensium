/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.asm.EntityRendererTransformer;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.IBlockAccess;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

public class MoveRenderMaskTest {

    @Test
    public void useWorldModelsOnlyForAnUnmodifiedMoveAtTheSource() {
        assertTrue(MoveToolState.atSource(true, false, Vec3DFloat.ZERO));
        assertTrue(MoveToolState.atSource(true, false, Vec3DFloat.from(.4f, -.3f, 0)));
        assertFalse(MoveToolState.atSource(true, false, Vec3DFloat.from(0, 0, -1)));
        assertFalse(MoveToolState.atSource(false, false, Vec3DFloat.ZERO));
        assertFalse(MoveToolState.atSource(true, true, Vec3DFloat.ZERO));
    }

    @Test
    public void hidesOnlyTheActualCells() {
        var cells = new HashSet<Long>();
        cells.add(SelectionState.pack(Vec3DInt.from(-17, 0, 9)));
        cells.add(SelectionState.pack(Vec3DInt.from(2, 255, 9)));
        var mask = new MoveRenderMask(cells);
        assertTrue(mask.hidden(-17, 0, 9));
        assertTrue(mask.hidden(2, 255, 9));
        assertFalse(mask.hidden(-17, 1, 9));
        assertFalse(mask.hidden(2, 255, 10));
    }

    @Test
    public void wrapsOnlyWorldEntityAndTileCalls() throws Exception {
        var transformer = new EntityRendererTransformer();
        for (String suffix : new String[] {"entity.RenderManager", "tileentity.TileEntityRendererDispatcher"}) {
            String name = "net.minecraft.client.renderer." + suffix;
            try (var in = getClass().getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
                byte[] original = org.apache.commons.io.IOUtils.toByteArray(in);
                byte[] bytes = transformer.transform(name, name, original);
                assertNotSame(original, bytes);
                assertSame(bytes, transformer.transform(name, name, bytes));
                ClassNode result = new ClassNode();
                new ClassReader(bytes).accept(result, 0);
                int calls = 0;
                for (var method : result.methods)
                    for (var instruction : method.instructions.toArray()) {
                        if (instruction instanceof MethodInsnNode call
                                && call.owner.startsWith("github/thehighcruw/dimensium/")) {
                            assertEquals(
                                    suffix.startsWith("entity") ? "renderEntityStatic" : "renderTileEntityAt",
                                    method.name);
                            calls++;
                        }
                    }
                assertEquals(1, calls);
            }
        }
    }

    @Test
    public void exposesNeighbourFacesWithoutDuplicatingHooks() throws Exception {
        var transformer = new EntityRendererTransformer();
        String type = "net.minecraft.client.renderer.RenderBlocks";
        try (var stream = getClass().getResourceAsStream("/" + type.replace('.', '/') + ".class")) {
            byte[] original = org.apache.commons.io.IOUtils.toByteArray(stream);
            var patched = transformer.transform(type, type, original);
            assertNotSame(original, patched);
            assertSame(patched, transformer.transform(type, type, patched));
            var result = new ClassNode();
            new ClassReader(patched).accept(result, 0);
            int panels = 0, faces = 0, hooks = 0;
            for (var method : result.methods)
                for (var instruction : method.instructions.toArray()) {
                    if (!(instruction instanceof MethodInsnNode call)) continue;
                    if (call.name.equals("shouldSideBeRendered")) {
                        faces++;
                        if (call.owner.endsWith("/BlockPane")) panels++;
                    }
                    if (call.owner.endsWith("/MoveRenderMask") && call.name.equals("visibleFace")) hooks++;
                }
            assertTrue(panels >= 2);
            assertEquals(faces, hooks);
            assertFalse(MoveRenderMask.visibleFace(false, 1, 1, 1));
            assertTrue(MoveRenderMask.visibleFace(true, 1, 1, 1));
        }
    }

    @Test
    public void hooksTheCameraProjection() throws Exception {
        var transformer = new EntityRendererTransformer();
        String type = "net.minecraft.client.renderer.EntityRenderer";
        try (var stream = getClass().getResourceAsStream("/" + type.replace('.', '/') + ".class")) {
            assertNotNull(stream);
            byte[] original = org.apache.commons.io.IOUtils.toByteArray(stream);
            var patched = new ClassNode();
            new ClassReader(transformer.transform(type, type, original)).accept(patched, 0);
            int hooks = 0;
            for (var method : patched.methods)
                for (var instruction : method.instructions.toArray()) {
                    if (instruction instanceof MethodInsnNode call && call.owner.endsWith("/ViewportTileHook")) {
                        assertEquals("setupCameraTransform", method.name);
                        hooks++;
                    }
                }
            assertEquals(1, hooks);
        }
    }

    @Test
    public void hooksTheRealVanillaMesherButNotWorldReads() throws Exception {
        var transformer = new EntityRendererTransformer();
        String type = "net.minecraft.client.renderer.WorldRenderer";
        try (var stream = getClass().getResourceAsStream("/" + type.replace('.', '/') + ".class")) {
            assertNotNull(stream);
            byte[] original = org.apache.commons.io.IOUtils.toByteArray(stream);
            assertSame(original, transformer.transform("unused", "net.minecraft.world.World", original));
            var changed = transformer.transform(type, type, original);
            assertNotSame(original, changed);
            ClassNode patched = new ClassNode();
            new ClassReader(changed).accept(patched, 0);
            int hooks = 0;
            int targets = 0;
            for (var method : patched.methods)
                for (var instruction : method.instructions.toArray()) {
                    if (!(instruction instanceof MethodInsnNode call)) continue;
                    // LiquidLogged 0.2.6 requires this exact @WrapOperation target to survive.
                    if (method.name.equals("updateRenderer")
                            && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                            && call.owner.equals("net/minecraft/world/ChunkCache")
                            && call.name.equals("getBlock")
                            && call.desc.equals("(III)Lnet/minecraft/block/Block;")) targets++;
                    if (call.owner.endsWith("/MoveRenderMask")) {
                        assertEquals("updateRenderer", method.name);
                        assertEquals("filter", call.name);
                        assertEquals(1, targets);
                        hooks++;
                    }
                }
            assertEquals(1, targets);
            assertEquals(1, hooks);
            assertSame(changed, transformer.transform(type, type, changed));
        }
    }

    public static final class TestSlice {

        public net.minecraft.block.Block getBlock(int x, int y, int z) {
            return null;
        }

        public net.minecraft.block.Block getBlockRelative(int x, int y, int z) {
            return null;
        }
    }

    @Test
    public void sliceFiltersAbsoluteReadsOnlyOnce() throws Exception {
        String target = "com.gtnewhorizons.angelica.rendering.celeritas.world.WorldSlice";
        var transformer = new EntityRendererTransformer();
        try (var stream = getClass().getResourceAsStream("MoveRenderMaskTest$TestSlice.class")) {
            byte[] original = org.apache.commons.io.IOUtils.toByteArray(stream);
            var changed = transformer.transform(target, target, original);
            var node = new ClassNode();
            new ClassReader(changed).accept(node, 0);
            int count = 0;
            for (var method : node.methods)
                for (var instruction : method.instructions.toArray())
                    if (instruction instanceof MethodInsnNode call && call.owner.endsWith("/MoveRenderMask")) {
                        assertEquals("getBlock", method.name);
                        assertEquals("filter", call.name);
                        count++;
                    }
            assertEquals(1, count);
            assertSame(changed, transformer.transform(target, target, changed));
        }
    }

    public static final class TestMesher {

        public static Object sample(IBlockAccess world, int x, int y, int z) {
            return world.getBlock(x + 1, y * 2, z - 1);
        }
    }

    @Test
    public void angelicaReadsComputedCoordinatesOnceAndKeepsTheOriginalResult() throws Exception {
        String target = "com.gtnewhorizons.angelica.rendering.celeritas.AngelicaChunkBuilderMeshingTask";
        var transformer = new EntityRendererTransformer();
        byte[] bytes;
        try (var stream = getClass().getResourceAsStream("MoveRenderMaskTest$TestMesher.class")) {
            byte[] original = org.apache.commons.io.IOUtils.toByteArray(stream);
            bytes = transformer.transform(target, target, original);
            assertNotSame(original, bytes);
            assertSame(bytes, transformer.transform(target, target, bytes));
        }
        var loader = new ClassLoader(getClass().getClassLoader()) {

            Class<?> loadMesher() {
                return defineClass(null, bytes, 0, bytes.length);
            }
        };
        var reads = new AtomicInteger();
        Object world = Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {IBlockAccess.class}, (proxy, method, args) -> {
                    assertEquals("getBlock", method.getName());
                    assertArrayEquals(new Object[] {-17, 72, 5}, args);
                    reads.incrementAndGet();
                    return null;
                });
        var sample = loader.loadMesher().getMethod("sample", IBlockAccess.class, int.class, int.class, int.class);
        assertNull(sample.invoke(null, world, -18, 36, 6));
        assertEquals(1, reads.get());
        Object result = new Object();
        assertSame(result, MoveRenderMask.filter(result, -17, 72, 5));
    }
}
