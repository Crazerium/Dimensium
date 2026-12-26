/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.asm;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Injects {@link ViewportTileHook#afterProjectionSetup()} immediately after every
 * {@code Project.gluPerspective} call in {@code EntityRenderer.setupCameraTransform}.
 *
 * The hook captures the untiled projection tangents for raycasting and then replaces
 * the projection matrix with an off-axis tile transform so that the full framebuffer
 * covers only the viewport panel's angular extent — giving supersampled quality.
 */
public class EntityRendererTransformer implements IClassTransformer {

    private static final String ENTITY_RENDERER_CLASS = "net.minecraft.client.renderer.EntityRenderer";
    private static final String SETUP_CAMERA_TRANSFORM_MCP = "setupCameraTransform";
    private static final String SETUP_CAMERA_TRANSFORM_OBF = "a";
    private static final String SETUP_CAMERA_TRANSFORM_DESC = "(FI)V";

    private static final String GLU_PROJECT_OWNER = "org/lwjgl/util/glu/Project";
    private static final String GLU_PERSPECTIVE_NAME = "gluPerspective";
    private static final String GLU_PERSPECTIVE_DESC = "(FFFF)V";

    private static final String HOOK_OWNER = "github/thehighcruw/dimensium/asm/ViewportTileHook";
    private static final String HOOK_METHOD = "afterProjectionSetup";
    private static final String HOOK_DESC = "()V";

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null) return null;
        if (transformedName.equals("net.minecraft.client.renderer.WorldRenderer")) return maskMesh(bytes, false);
        if (transformedName.equals("com.gtnewhorizons.angelica.rendering.celeritas.AngelicaChunkBuilderMeshingTask"))
            return maskMesh(bytes, true);
        if (transformedName.equals("net.minecraft.client.renderer.entity.RenderManager")) return dispatch(bytes, false);
        if (transformedName.equals("net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher"))
            return dispatch(bytes, true);
        if (!transformedName.equals(ENTITY_RENDERER_CLASS)) return bytes;

        ClassNode classNode = new ClassNode();
        new ClassReader(bytes).accept(classNode, 0);

        boolean patched = false;
        for (MethodNode method : classNode.methods) {
            if (!method.desc.equals(SETUP_CAMERA_TRANSFORM_DESC)) continue;
            if (!method.name.equals(SETUP_CAMERA_TRANSFORM_MCP)
                    && !method.name.equals("func_78479_a")
                    && !method.name.equals(SETUP_CAMERA_TRANSFORM_OBF)) continue;

            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() != Opcodes.INVOKESTATIC) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if ((!call.owner.equals(GLU_PROJECT_OWNER) && !call.owner.equals("org/lwjgl/util/glu/GLU"))
                        || !call.name.equals(GLU_PERSPECTIVE_NAME)
                        || !call.desc.equals(GLU_PERSPECTIVE_DESC)) continue;

                method.instructions.insert(
                        insn, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK_OWNER, HOOK_METHOD, HOOK_DESC, false));
                patched = true;
                break;
            }

            if (patched) break;
        }

        if (!patched) return bytes;

        ClassWriter writer = new ClassWriter(0);
        classNode.accept(writer);
        return writer.toByteArray();
    }

    /** Redirect only the chunk mesher. World, pathfinding and editor raycasts still see real blocks. */
    private static byte[] maskMesh(byte[] bytes, boolean angelica) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean patched = false;
        for (MethodNode method : node.methods) {
            if (!angelica
                    && !method.name.equals("updateRenderer")
                    && !method.name.equals("func_147892_a")
                    && !(method.name.equals("a") && method.desc.equals("(Lsv;)V"))) continue;
            for (var instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode call)) continue;
                boolean notch = (call.owner.equals("ahr") || call.owner.equals("ahl"))
                        && call.name.equals("a")
                        && call.desc.equals("(III)Laji;");
                boolean mapped = (call.owner.equals("net/minecraft/world/ChunkCache")
                                || call.owner.equals("net/minecraft/world/IBlockAccess"))
                        && (call.name.equals("getBlock") || call.name.equals("func_147439_a"))
                        && call.desc.equals("(III)Lnet/minecraft/block/Block;");
                if (!notch && !mapped) continue;
                // Keep the original result type and frame layout before and after Forge remapping.
                method.instructions.insert(
                        call,
                        new org.objectweb.asm.tree.TypeInsnNode(
                                Opcodes.CHECKCAST, notch ? "aji" : "net/minecraft/block/Block"));
                method.instructions.set(
                        call,
                        new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                "github/thehighcruw/dimensium/editor/tool/manipulating/move/MoveRenderMask",
                                "read",
                                "(Ljava/lang/Object;III)Ljava/lang/Object;",
                                false));
                patched = true;
            }
        }
        if (!patched) return bytes;
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** Keep the original argument stack. Only wrap the world-space call, leaving inventory renderers alone. */
    private static byte[] dispatch(byte[] bytes, boolean tile) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        String mapped = tile ? "Lnet/minecraft/tileentity/TileEntity;" : "Lnet/minecraft/entity/Entity;";
        String raw = tile ? "Laor;" : "Lsa;";
        String source = tile ? "DDDF)V" : "FZ)Z";
        String args = tile ? "DDDF)V" : "DDDFFZ)Z";
        boolean patched = false;
        for (var method : node.methods) {
            if (!method.desc.equals("(" + mapped + source) && !method.desc.equals("(" + raw + source)) continue;
            for (var instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode call)
                        || call.getOpcode() != Opcodes.INVOKEVIRTUAL
                        || !(tile
                                ? call.owner.equals("bml")
                                        || call.owner.equals(
                                                "net/minecraft/client/renderer/tileentity/TileEntitySpecialRenderer")
                                : call.owner.equals(node.name))) continue;
                if (!call.desc.equals("(" + mapped + args) && !call.desc.equals("(" + raw + args)) continue;
                if (!call.name.equals("a")
                        && !call.name.equals(tile ? "func_147500_a" : "func_147939_a")
                        && !(tile && call.name.equals("renderTileEntityAt"))) continue;
                method.instructions.set(
                        call,
                        new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                tile
                                        ? "github/thehighcruw/dimensium/editor/tool/manipulating/move/MoveRenderMask"
                                        : "github/thehighcruw/dimensium/editor/handler/CartRenderGuard",
                                "render",
                                "(Ljava/lang/Object;Ljava/lang/Object;" + args,
                                false));
                patched = true;
            }
        }
        if (!patched) return bytes;
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }
}
