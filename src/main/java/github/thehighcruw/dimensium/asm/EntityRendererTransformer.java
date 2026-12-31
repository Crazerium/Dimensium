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
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Injects {@link ViewportTileHook#afterProjectionSetup()} immediately after every
 * {@code Project.gluPerspective} call in {@code EntityRenderer.setupCameraTransform}.
 *
 * The hook stores the perspective for cursor rays and supports orthographic views.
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
    private static final String FREECAM = "github/thehighcruw/dimensium/editor/freecam/FreecamEntity";
    private static final String MOVE_MASK = "github/thehighcruw/dimensium/editor/tool/manipulating/move/MoveRenderMask";

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null) return null;
        if (transformedName.equals("net.minecraft.client.renderer.ActiveRenderInfo")) return cameraMedium(bytes);
        if (transformedName.equals("com.gtnewhorizons.angelica.rendering.celeritas.world.WorldSlice"))
            return maskSlice(bytes);
        if (transformedName.equals("net.minecraft.client.renderer.RenderBlocks")) return maskFaces(bytes);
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

    /** Only adjust the point used for block and fluid sampling, never the shared render projection. */
    private static byte[] cameraMedium(byte[] bytes) {
        var node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (var method : node.methods) {
            if ((method.access & Opcodes.ACC_STATIC) == 0) continue;
            boolean notch = method.name.equals("a") && method.desc.equals("(Lahb;Lsv;F)Laji;");
            boolean mapped = (method.name.equals("getBlockAtEntityViewpoint") || method.name.equals("func_151460_a"))
                    && method.desc.equals(
                            "(Lnet/minecraft/world/World;Lnet/minecraft/entity/EntityLivingBase;F)Lnet/minecraft/block/Block;");
            if (!notch && !mapped) continue;

            MethodInsnNode projection = null;
            for (var instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESTATIC) continue;
                if (call.owner.equals(FREECAM) && call.name.equals("mediumSample")) return bytes;
                if (!call.owner.equals(node.name)) continue;
                if (notch
                        ? call.name.equals("b") && call.desc.equals("(Lsv;D)Lazw;")
                        : (call.name.equals("projectViewFromEntity") || call.name.equals("func_74585_b"))
                                && call.desc.equals(
                                        "(Lnet/minecraft/entity/EntityLivingBase;D)Lnet/minecraft/util/Vec3;"))
                    projection = call;
            }
            if (projection == null) return bytes;
            // Both calls use three stack slots. Keep the original frames and the fluid height check.
            var hook = new InsnList();
            hook.add(new VarInsnNode(Opcodes.ALOAD, 1));
            hook.add(new VarInsnNode(Opcodes.FLOAD, 2));
            hook.add(new MethodInsnNode(
                    Opcodes.INVOKESTATIC,
                    FREECAM,
                    "mediumSample",
                    "(Ljava/lang/Object;Ljava/lang/Object;F)Ljava/lang/Object;",
                    false));
            hook.add(new TypeInsnNode(Opcodes.CHECKCAST, notch ? "azw" : "net/minecraft/util/Vec3"));
            method.instructions.insert(projection, hook);
            var writer = new ClassWriter(0);
            node.accept(writer);
            return writer.toByteArray();
        }
        return bytes;
    }

    /** Filter the mesher's result. LiquidLogged wraps the original ChunkCache.getBlock call. */
    // The mesher skips hidden cells, but the adjacent block still sees a solid neighbour
    // through its IBlockAccess. Override only the renderer's face decision, never world reads.
    private static byte[] maskFaces(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean patched = false;
        for (MethodNode method : node.methods) {
            int xyz = method.maxLocals;
            for (var instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKEVIRTUAL)
                    continue;
                // RenderBlocks invokes the top and bottom checks on BlockPane directly.
                boolean notch = (call.owner.equals("aji") || call.owner.equals("aoa"))
                        && call.name.equals("a")
                        && call.desc.equals("(Lahl;IIII)Z");
                boolean mapped = (call.owner.equals("net/minecraft/block/Block")
                                || call.owner.equals("net/minecraft/block/BlockPane"))
                        && (call.name.equals("shouldSideBeRendered") || call.name.equals("func_149646_a"))
                        && call.desc.equals("(Lnet/minecraft/world/IBlockAccess;IIII)Z");
                if ((!notch && !mapped) || alreadyFiltered(call)) continue;
                var before = new InsnList();
                var after = new InsnList();
                for (int i = 3; i >= 0; i--) before.add(new VarInsnNode(Opcodes.ISTORE, xyz + i));
                for (int i = 0; i < 4; i++) before.add(new VarInsnNode(Opcodes.ILOAD, xyz + i));
                for (int i = 0; i < 3; i++) after.add(new VarInsnNode(Opcodes.ILOAD, xyz + i));
                after.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MOVE_MASK, "visibleFace", "(ZIII)Z", false));
                method.maxLocals = xyz + 4;
                method.instructions.insertBefore(call, before);
                method.instructions.insert(call, after);
                patched = true;
            }
        }
        if (!patched) return bytes;
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    // Angelica also queries neighbours through the render-only slice for AO, glass and custom models.
    // Only getBlock uses absolute coordinates. Leave relative cache lookups and the real world untouched.
    private static byte[] maskSlice(byte[] bytes) {
        var node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (var method : node.methods) {
            if ((method.access & Opcodes.ACC_STATIC) != 0
                    || !method.desc.equals("(III)Lnet/minecraft/block/Block;")
                    || !(method.name.equals("func_147439_a") || method.name.equals("getBlock"))) continue;
            for (var instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(MOVE_MASK)) return bytes;
                if (instruction.getOpcode() != Opcodes.ARETURN) continue;
                var check = new InsnList();
                for (int i = 1; i <= 3; i++) check.add(new VarInsnNode(Opcodes.ILOAD, i));
                check.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC, MOVE_MASK, "filter", "(Ljava/lang/Object;III)Ljava/lang/Object;", false));
                check.add(new TypeInsnNode(Opcodes.CHECKCAST, "net/minecraft/block/Block"));
                method.instructions.insertBefore(instruction, check);
            }
            method.maxStack = Math.max(4, method.maxStack);
            var writer = new ClassWriter(0);
            node.accept(writer);
            return writer.toByteArray();
        }
        return bytes;
    }

    private static byte[] maskMesh(byte[] bytes, boolean angelica) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean patched = false;
        for (MethodNode method : node.methods) {
            if (!angelica
                    && !method.name.equals("updateRenderer")
                    && !method.name.equals("func_147892_a")
                    && !(method.name.equals("a") && method.desc.equals("(Lsv;)V"))) continue;
            int xyz = method.maxLocals;
            for (var instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode call)) continue;
                if (call.getOpcode() != Opcodes.INVOKEVIRTUAL && call.getOpcode() != Opcodes.INVOKEINTERFACE) continue;
                boolean notch = (call.owner.equals("ahr") || call.owner.equals("ahl"))
                        && call.name.equals("a")
                        && call.desc.equals("(III)Laji;");
                boolean mapped = (call.owner.equals("net/minecraft/world/ChunkCache")
                                || call.owner.equals("net/minecraft/world/IBlockAccess"))
                        && (call.name.equals("getBlock") || call.name.equals("func_147439_a"))
                        && call.desc.equals("(III)Lnet/minecraft/block/Block;");
                if ((!notch && !mapped) || alreadyFiltered(call)) continue;

                // Coordinates can be expressions in Angelica. Save their evaluated values once.
                // Both calls use four stack slots, so the original maxStack and frames still apply.
                method.maxLocals = xyz + 3;
                var before = new InsnList();
                for (int i = 2; i >= 0; i--) before.add(new VarInsnNode(Opcodes.ISTORE, xyz + i));
                var after = new InsnList();
                for (int i = 0; i < 3; i++) {
                    before.add(new VarInsnNode(Opcodes.ILOAD, xyz + i));
                    after.add(new VarInsnNode(Opcodes.ILOAD, xyz + i));
                }
                method.instructions.insertBefore(call, before);
                after.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC, MOVE_MASK, "filter", "(Ljava/lang/Object;III)Ljava/lang/Object;", false));
                after.add(new TypeInsnNode(Opcodes.CHECKCAST, notch ? "aji" : "net/minecraft/block/Block"));
                method.instructions.insert(call, after);
                patched = true;
            }
        }
        if (!patched) return bytes;
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static boolean alreadyFiltered(MethodInsnNode read) {
        AbstractInsnNode next = read.getNext();
        for (int i = 0; i < 3; i++) {
            if (next == null || next.getOpcode() != Opcodes.ILOAD) return false;
            next = next.getNext();
        }
        return next instanceof MethodInsnNode call
                && MOVE_MASK.equals(call.owner)
                && (call.name.equals("filter") || call.name.equals("visibleFace"));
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
                                tile ? MOVE_MASK : "github/thehighcruw/dimensium/editor/handler/CartRenderGuard",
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
