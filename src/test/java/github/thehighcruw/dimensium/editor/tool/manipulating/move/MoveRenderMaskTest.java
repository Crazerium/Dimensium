/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.move;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.asm.EntityRendererTransformer;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashSet;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

public class MoveRenderMaskTest {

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
            for (var method : patched.methods)
                for (var instruction : method.instructions.toArray()) {
                    if (instruction instanceof MethodInsnNode call && call.owner.endsWith("/MoveRenderMask")) {
                        assertEquals("updateRenderer", method.name);
                        hooks++;
                    }
                }
            assertTrue(hooks > 0);
            assertSame(changed, transformer.transform(type, type, changed));
        }
    }
}
