/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.tool.BrushInputRegistry;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.ToolRenderer;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushShape;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.HashMap;
import java.util.HashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

@SideOnly(Side.CLIENT)
public class BrushPreviewRenderer {

    public static final BrushPreviewRenderer INSTANCE = new BrushPreviewRenderer();

    private static final int BRUSH_VOXEL_MAX = 100_000;

    private BrushShape cachedBrushShape = null;
    private Vec3DInt cachedBrushSize = Vec3DInt.from(-1);
    private float cachedThreshold = -1f;
    private HashMap<Long, Integer> cachedBrushEdgeMask = null;
    private HashSet<Long> cachedBrushSet = null;

    public void render(ToolRenderer renderer, Minecraft mc, Vec3DDouble camPos) {
        MovingObjectPosition mop = RenderUtils.raycastAtCursor();
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;

        Vec3DInt cursor = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        Tool activeTool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        boolean subtract = activeTool == Tool.FREEHAND_SELECT && InputHandler.isCtrlDown();
        BrushState bs = BrushState.INSTANCE;
        int sx = bs.brushRadius;
        int sy = bs.brushShape.hasHeight ? bs.brushHeight : bs.brushRadius;
        BrushShape shape = bs.brushShape;
        Vec3DInt brushSize = Vec3DInt.from(sx, sy, sx);

        if (renderer.renderHover(mop, camPos)) return;

        boolean buttonHeld = BrushInputRegistry.usesDragLoop(activeTool) && Mouse.isButtonDown(KeyConstants.RMB);

        if (buttonHeld && activeTool == Tool.SMOOTH) return; // Smooth renders its actual proposal instead.
        if (buttonHeld) {
            // Pulsating fill and silhouette outline using relative coordinates.
            HashSet<Long> affectedSet = new HashSet<>();
            Vec3DInt.forEachInclusive(brushSize.negate(), brushSize, offset -> {
                if (!BrushUtil.inShape(shape, offset, brushSize)) return;
                Vec3DInt worldPos = cursor.plus(offset);
                if (!renderer.isBlockAffected(mc, worldPos)) return;
                if (!ChangeProposal.testDestination(mc.theWorld, worldPos)) return;
                affectedSet.add(SelectionRenderer.lPack(offset.plus(brushSize)));
            });

            if (!affectedSet.isEmpty()) {
                float pulse = 0.22f + 0.13f * (float) Math.sin(System.currentTimeMillis() / 180.0);
                GL11.glPushMatrix();
                GL11.glTranslated(-camPos.x(), -camPos.y(), -camPos.z());
                if (subtract) GL11.glColor4f(1f, 0.39f, 0.03f, pulse);
                else GL11.glColor4f(0.35f, 0.75f, 1.0f, pulse);
                Tessellator t = Tessellator.instance;
                t.startDrawingQuads();
                int batched = 0;
                for (long pk : affectedSet) {
                    Vec3DInt local = SelectionRenderer.lUnpack(pk);
                    Vec3DInt world = cursor.plus(local.minus(brushSize));
                    for (int face = 0; face < 6; face++) {
                        long nk = SelectionRenderer.lPack(
                                local.plus(GhostRenderer.NX[face], GhostRenderer.NY[face], GhostRenderer.NZ[face]));
                        if (!affectedSet.contains(nk)) {
                            GhostRenderer.addSingleFace(t, world, face);
                            if (++batched % 2048 == 0) {
                                t.draw();
                                t.startDrawingQuads();
                            }
                        }
                    }
                }
                t.draw();
                GL11.glPopMatrix();

                HashMap<Long, Integer> affectedEdgeMask = outlineWireframeFromSet(affectedSet);
                if (affectedEdgeMask != null && !affectedEdgeMask.isEmpty()) {
                    if (subtract) GL11.glColor4f(1f, 0.39f, 0.03f, 0.9f);
                    else GL11.glColor4f(1.0f, 1.0f, 0.0f, 0.9f);
                    GL11.glPushMatrix();
                    Vec3DDouble brushTrans =
                            cursor.toDouble().minus(brushSize.toDouble()).minus(camPos);
                    GL11.glTranslated(brushTrans.x(), brushTrans.y(), brushTrans.z());
                    WorldLines.setEyeForTranslation(brushTrans);
                    WorldLines.drawWireframeCache(
                            Tessellator.instance,
                            GhostRenderer.buildSilhouetteVerts(affectedEdgeMask, WorldLines.eye),
                            WorldLines.W_SILHOUETTE,
                            !subtract);
                    GL11.glPopMatrix();
                }
            }
        } else {
            // Static brush-shape preview: transparent white faces + yellow outline edges
            HashMap<Long, Integer> brushEdgeMask = getBrushWireframe(shape, brushSize);
            GL11.glPushMatrix();
            Vec3DDouble shapeTrans =
                    cursor.toDouble().minus(brushSize.toDouble()).minus(camPos);
            GL11.glTranslated(shapeTrans.x(), shapeTrans.y(), shapeTrans.z());
            WorldLines.setEyeForTranslation(shapeTrans);

            // Outer faces — view-shaded transparent white.
            // Depth write enabled so overlapping faces don't accumulate (fixes corner glow).
            if (cachedBrushSet != null && !cachedBrushSet.isEmpty()) {
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glDepthMask(true);

                // View direction from brush center → normalized
                Vec3DDouble viewDir = camPos.minus(cursor.toDouble());
                if (viewDir.length() > 0.001) viewDir = viewDir.normalize();

                Tessellator tf = Tessellator.instance;
                for (int faceDir = 0; faceDir < 6; faceDir++) {
                    // dot(faceNormal, eyeDir): faces toward player are bright, away are dim
                    float dot = (float) viewDir.dot(Vec3DDouble.from(
                            GhostRenderer.NX[faceDir], GhostRenderer.NY[faceDir], GhostRenderer.NZ[faceDir]));
                    float brightness = 0.25f + 0.75f * Math.max(0f, dot);
                    if (subtract) GL11.glColor4f(1f, 0.39f, 0.03f, 0.24f);
                    else GL11.glColor4f(brightness, brightness, brightness, 0.12f);
                    tf.startDrawingQuads();
                    int batched = 0;
                    for (long pk : cachedBrushSet) {
                        Vec3DInt local = SelectionRenderer.lUnpack(pk);
                        long nk = SelectionRenderer.lPack(local.plus(
                                GhostRenderer.NX[faceDir], GhostRenderer.NY[faceDir], GhostRenderer.NZ[faceDir]));
                        if (!cachedBrushSet.contains(nk)) {
                            GhostRenderer.addSingleFace(tf, local, faceDir);
                            if (++batched % 2048 == 0) {
                                tf.draw();
                                tf.startDrawingQuads();
                            }
                        }
                    }
                    tf.draw();
                }

                GL11.glDepthMask(false);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
            }

            // Outline edges — yellow, depth-tested so inner contours hidden by the face pass are culled.
            if (subtract) GL11.glColor4f(1f, 0.39f, 0.03f, 0.92f);
            else GL11.glColor4f(1.0f, 1.0f, 0.0f, 0.35f);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(-1.0f, -1.0f);
            if (brushEdgeMask != null && !brushEdgeMask.isEmpty()) {
                WorldLines.drawWireframeCache(
                        Tessellator.instance,
                        GhostRenderer.buildSilhouetteVerts(brushEdgeMask, WorldLines.eye),
                        WorldLines.W_SILHOUETTE,
                        !subtract);
            } else {
                WorldLines.drawBox(0, 0, 0, sx * 2 + 1, sy * 2 + 1, sx * 2 + 1, WorldLines.W_SEL, !subtract);
            }
            GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(0.0f, 0.0f);
            GL11.glDepthFunc(GL11.GL_LESS);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glPopMatrix();
        }
    }

    private HashMap<Long, Integer> getBrushWireframe(BrushShape shape, Vec3DInt brushSize) {
        float thr = DimensiumConfig.shapeThreshold;
        if (shape == cachedBrushShape && brushSize.equals(cachedBrushSize) && thr == cachedThreshold)
            return cachedBrushEdgeMask;
        cachedBrushShape = shape;
        cachedBrushSize = brushSize;
        cachedThreshold = thr;
        cachedBrushSet = buildBrushSet(shape, brushSize);
        cachedBrushEdgeMask = cachedBrushSet != null ? outlineWireframeFromSet(cachedBrushSet) : null;
        return cachedBrushEdgeMask;
    }

    private static HashSet<Long> buildBrushSet(BrushShape shape, Vec3DInt brushSize) {
        HashSet<Long> set = new HashSet<>();
        Vec3DInt.forEachInclusive(brushSize.negate(), brushSize, offset -> {
            if (BrushUtil.inShape(shape, offset, brushSize)) set.add(SelectionRenderer.lPack(offset.plus(brushSize)));
        });
        return set.size() > BRUSH_VOXEL_MAX ? null : set;
    }

    private static HashMap<Long, Integer> outlineWireframeFromSet(HashSet<Long> set) {
        if (set.size() > BRUSH_VOXEL_MAX) return null;
        return GhostRenderer.outlineWireframeFromSet(set);
    }
}
