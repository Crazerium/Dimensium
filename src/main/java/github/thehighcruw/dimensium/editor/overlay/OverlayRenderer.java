/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.ToolRegistry;
import github.thehighcruw.dimensium.editor.tool.ToolRenderer;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithAxisTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithPlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithRotationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithScalingGizmo;
import github.thehighcruw.dimensium.editor.tool.manipulating.modify.ModifyToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.box.BoxSelectToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.lasso.LassoSelectToolRenderer;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.ColourControls;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.MagicSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import github.thehighcruw.dimensium.editor.tool.state.MirrorOrigin;
import github.thehighcruw.dimensium.editor.tool.state.TransformPivot;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.ProtractorOverlay;
import github.thehighcruw.dimensium.editor.window.AnalyzeWindow;
import github.thehighcruw.dimensium.editor.window.AutoshadeWindow;
import github.thehighcruw.dimensium.editor.window.BlockInfoWindow;
import github.thehighcruw.dimensium.editor.window.ClipboardWindow;
import github.thehighcruw.dimensium.editor.window.ColourFieldWindow;
import github.thehighcruw.dimensium.editor.window.DistortSelectionWindow;
import github.thehighcruw.dimensium.editor.window.FillSelectionWindow;
import github.thehighcruw.dimensium.editor.window.FilterSelectionWindow;
import github.thehighcruw.dimensium.editor.window.HistoryWindow;
import github.thehighcruw.dimensium.editor.window.LayoutPresetManageWindow;
import github.thehighcruw.dimensium.editor.window.OperationsWindow;
import github.thehighcruw.dimensium.editor.window.PaletteEditorWindow;
import github.thehighcruw.dimensium.editor.window.PaletteWindow;
import github.thehighcruw.dimensium.editor.window.PipelineEditorWindow;
import github.thehighcruw.dimensium.editor.window.PipelineManageWindow;
import github.thehighcruw.dimensium.editor.window.PipelinePreviewWindow;
import github.thehighcruw.dimensium.editor.window.ReelPanel;
import github.thehighcruw.dimensium.editor.window.ReelSupport;
import github.thehighcruw.dimensium.editor.window.ReplaceSelectionWindow;
import github.thehighcruw.dimensium.editor.window.SelectionWindow;
import github.thehighcruw.dimensium.editor.window.SmoothSelectionWindow;
import github.thehighcruw.dimensium.editor.window.ToolMaskEditorWindow;
import github.thehighcruw.dimensium.editor.window.ToolMaskListWindow;
import github.thehighcruw.dimensium.editor.window.ToolOptionsWindow;
import github.thehighcruw.dimensium.editor.window.ToolWindow;
import github.thehighcruw.dimensium.editor.window.TypeReplaceSelectionWindow;
import github.thehighcruw.dimensium.editor.window.WorldVisibility;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.panel.PanelDraw;
import github.thehighcruw.dimensium.editor.window.popup.BlockPickerPopup;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintShelf;
import github.thehighcruw.dimensium.editor.window.popup.ConflictPopup;
import github.thehighcruw.dimensium.editor.window.popup.CreateBlueprintPopup;
import github.thehighcruw.dimensium.editor.window.popup.HeightmapBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.ImageImportPopup;
import github.thehighcruw.dimensium.editor.window.popup.PaletteBrowser;
import github.thehighcruw.dimensium.editor.window.popup.PipelineLibraryPopup;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.popup.SignPopup;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportCapture;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportState;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.tool.BuilderTool;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import github.thehighcruw.dimensium.tool.BuilderToolState.Phase;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDockNodeFlags;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.RenderBlockOverlayEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import org.lwjgl.opengl.GL11;

@SideOnly(Side.CLIENT)
public class OverlayRenderer {

    private static boolean screenshot;

    public static void requestScreenshot() {
        screenshot = true;
    }

    public static void cancelScreenshot() {
        screenshot = false;
    }

    public static boolean hideForScreenshot() {
        return screenshot && DimensiumConfig.hideOnScreenshot;
    }

    private static void captureScreenshot(Minecraft mc) {
        screenshot = false;
        var message = net.minecraft.util.ScreenShotHelper.saveScreenshot(
                mc.mcDataDir, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        if (message != null) mc.ingameGUI.getChatGUI().printChatMessage(message);
    }

    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");

    public static final ToolWindow TOOL_WINDOW = new ToolWindow();
    public static final ToolOptionsWindow TOOL_OPTIONS_WINDOW = new ToolOptionsWindow(TOOL_WINDOW);
    public static final BlockPickerPopup picker = new BlockPickerPopup();

    private int savedCurrentItem = 0;

    public static boolean isNotCreative() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.thePlayer == null || !mc.thePlayer.capabilities.isCreativeMode;
    }

    /**
     * Prevent the local player entity from rendering while the editor is active.
     * setInvisible(true) reduces body opacity but renderEquippedItems (held item) ignores it.
     * Cancelling Pre entirely hides both the body and the held item from the freecam viewport.
     */
    @SubscribeEvent
    public void onBlockOverlay(RenderBlockOverlayEvent event) {
        if (event.overlayType == RenderBlockOverlayEvent.OverlayType.BLOCK
                && FreecamState.INSTANCE.active
                && DimensiumEditorMode.INSTANCE.isActive()) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        if (FreecamState.INSTANCE.active) event.setCanceled(true);
    }

    /**
     * Cancel all vanilla HUD elements while the Dimensium editor overlay is active.
     * The editor draws its own UI via ImGui; vanilla HUD would render on top of the viewport.
     */
    @SubscribeEvent
    public void onHudPre(RenderGameOverlayEvent.Pre event) {
        if (!DimensiumEditorMode.INSTANCE.isActive()) return;
        if (isNotCreative()) return;
        RenderGameOverlayEvent.ElementType t = event.type;
        if (t != RenderGameOverlayEvent.ElementType.ALL && t != RenderGameOverlayEvent.ElementType.TEXT) {
            event.setCanceled(true);
        }
    }

    /**
     * Before the vanilla hotbar renders: push currentItem to -100 so the
     * selected-slot highlight draws off-screen, leaving slot 8 un-highlighted.
     * Only applies in builder-tools mode (not freecam — HOTBAR is cancelled there by onHudPre).
     */
    @SubscribeEvent
    public void onHotbarPre(RenderGameOverlayEvent.Pre event) {
        if (areBuilderToolsInactive(event)) return;

        Minecraft mc = Minecraft.getMinecraft();
        savedCurrentItem = mc.thePlayer.inventory.currentItem;
        mc.thePlayer.inventory.currentItem = -100;
    }

    /** After the vanilla hotbar renders: restore currentItem. */
    @SubscribeEvent
    public void onHotbarPost(RenderGameOverlayEvent.Post event) {
        if (areBuilderToolsInactive(event)) return;

        Minecraft mc = Minecraft.getMinecraft();
        mc.thePlayer.inventory.currentItem = savedCurrentItem;
    }

    private boolean areBuilderToolsInactive(RenderGameOverlayEvent event) {
        if (event.type != RenderGameOverlayEvent.ElementType.HOTBAR) return true;
        if (DimensiumEditorMode.INSTANCE.isActive()) return true;
        if (!DimensiumEditorMode.INSTANCE.isBuilderToolsActive()) return true;

        Minecraft mc = Minecraft.getMinecraft();
        return mc.thePlayer == null || isNotCreative();
    }

    @SubscribeEvent
    public void onLivingRender(RenderLivingEvent.Pre event) {
        if (!DimensiumConfig.hideEditorEntities || !DimensiumEditorMode.INSTANCE.isActive()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (event.entity.worldObj == mc.theWorld && mc.renderViewEntity == FreecamState.INSTANCE.cameraEntity) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent event) {
        if (event.isCancelable() || event.type != RenderGameOverlayEvent.ElementType.ALL) return;

        Minecraft mc = Minecraft.getMinecraft();
        // Restore hideGUI set in RenderTickEvent.START to suppress the first-person arm.
        // renderHand already fired at this point, so restoration is safe.
        if (FreecamState.INSTANCE.active) {
            mc.gameSettings.hideGUI = false;
            if (!(mc.currentScreen instanceof EditingModeScreen)) return;
        }
        EntityPlayer player = mc.thePlayer;
        if (player == null) return;

        if (isNotCreative()) return;

        ScaledResolution sr = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int sw = sr.getScaledWidth();
        int sh = sr.getScaledHeight();

        if (DimensiumEditorMode.INSTANCE.isActive()) {
            if (hideForScreenshot()) {
                captureScreenshot(mc);
                return;
            }
            int depth = EditorMatrices.mark();
            try {
                // Use software cursor position (tracked in TickHandler from mouse delta).
                FreecamState fs = FreecamState.INSTANCE;
                int mx = (int) fs.cursorX;
                int my = (int) fs.cursorY;

                ShapePlacementState ps = ShapePlacementState.INSTANCE;
                if (ps.active && !ps.isAnyGizmoDragging() && mc.renderViewEntity != null) {
                    Vec3DDouble psCenter = ps.center();
                    updateShapeGizmoHover(ps, mx, my, mc.renderViewEntity, psCenter);
                }

                ClipboardPlacementState cps = ClipboardPlacementState.INSTANCE;
                if (cps.active && !cps.isAnyGizmoDragging() && mc.renderViewEntity != null) {
                    EntityLivingBase cEye = mc.renderViewEntity;
                    Vec3DDouble cpsCenter = cps.center();
                    cps.viewPlaneGizmo.updateHover(mx, my, cEye, cpsCenter);
                    handleGizmoHoverWithScale(
                            cps,
                            mx,
                            my,
                            cEye,
                            cpsCenter,
                            cps.scalingAxes(),
                            cps.translationRotation(),
                            cps.rotationAxes());
                    cps.getAxisTranslationGizmo().resolveOverlap(cps.viewPlaneGizmo);
                    if (cps.command.handles()) {
                        int axis = cps.command.visibleAxis();
                        cps.getPlaneTranslationGizmo().hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                        cps.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
                        cps.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
                        cps.getAxisTranslationGizmo().hoveredAxis = TranslationGizmo.Axis.NONE;
                        if (cps.command.rotating || cps.command.scaling) {
                            cps.viewPlaneGizmo.hovered = false;
                            if (cps.command.rotating) {
                                cps.getRotationGizmo().updateHover(mx, my, cEye, cpsCenter, cps.rotationAxes());
                                cps.getRotationGizmo().filterHover(axis);
                            } else {
                                cps.getScalingGizmo().updateHover(mx, my, cEye, cpsCenter, cps.scalingAxes());
                                cps.getScalingGizmo().filterHover(axis);
                            }
                        } else
                            cps.getAxisTranslationGizmo()
                                    .updateHover(mx, my, cEye, cpsCenter, cps.translationRotation(), axis);
                    }
                }

                MoveToolState ms = MoveToolState.INSTANCE;
                if (!cps.active && ms.active && !ms.isAnyGizmoDragging() && mc.renderViewEntity != null) {
                    EntityLivingBase eye = mc.renderViewEntity;
                    Vec3DDouble gizmoPos = ms.gizmoPos();
                    if (ms.command.handles() && ms.command.rotating) {
                        ms.viewPlaneGizmo.hovered = false;
                        ms.getAxisTranslationGizmo().hoveredAxis = TranslationGizmo.Axis.NONE;
                        ms.getPlaneTranslationGizmo().hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                        ms.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
                        ms.getRotationGizmo().updateHover(mx, my, eye, gizmoPos, ms.rotationAxes());
                    } else if (ms.command.handles() && ms.command.scaling) {
                        ms.viewPlaneGizmo.hovered = false;
                        ms.getAxisTranslationGizmo().hoveredAxis = TranslationGizmo.Axis.NONE;
                        ms.getPlaneTranslationGizmo().hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                        ms.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
                        ms.getScalingGizmo().updateHover(mx, my, eye, gizmoPos, ms.scalingAxes());
                    } else {
                        ms.viewPlaneGizmo.updateHover(mx, my, eye, gizmoPos);
                        handleGizmoHoverWithScale(
                                ms,
                                mx,
                                my,
                                eye,
                                gizmoPos,
                                ms.scalingAxes(),
                                ms.translationRotation(),
                                ms.rotationAxes());
                        if (ms.command.handles()) {
                            ms.getPlaneTranslationGizmo().hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                            ms.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
                            ms.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
                        }
                        ms.getAxisTranslationGizmo().resolveOverlap(ms.viewPlaneGizmo);
                    }
                }

                if (ms.active && ms.command.handles()) {
                    int axis = ms.command.visibleAxis();
                    ms.getRotationGizmo().filterHover(axis);
                    ms.getScalingGizmo().filterHover(axis);
                    ms.getAxisTranslationGizmo().filterHover(axis);
                }
                var editingPivot = TransformPivot.editing();
                if (editingPivot != null && !editingPivot.arrows.isDragging() && mc.renderViewEntity != null)
                    editingPivot.arrows.updateHover(mx, my, mc.renderViewEntity, editingPivot.point(), Vec3DFloat.ZERO);
                MirrorOrigin editing = MirrorOrigin.editing();
                if (editing != null && !editing.arrows.isDragging() && mc.renderViewEntity != null)
                    editing.arrows.updateHover(mx, my, mc.renderViewEntity, editing.point(), Vec3DFloat.ZERO);
                StackPlacement stack = StackPlacement.INSTANCE;
                if (stack.active() && !stack.dragging() && mc.renderViewEntity != null)
                    stack.hover(mx, my, mc.renderViewEntity);

                MoveSelectionState mss = MoveSelectionState.INSTANCE;
                if (mss.active && !mss.isAnyGizmoDragging() && mc.renderViewEntity != null) {
                    EntityLivingBase mssEye = mc.renderViewEntity;
                    Vec3DDouble center = mss.centerWorldPos();
                    mss.centerViewPlane.updateHover(mx, my, mssEye, center);
                    mss.centerAxis.updateHover(mx, my, mssEye, center, Vec3DFloat.ZERO);
                    mss.centerAxis.resolveOverlap(mss.centerViewPlane);
                    mss.centerPlane.hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                    if (!mss.centerViewPlane.hovered && mss.centerAxis.hoveredAxis == TranslationGizmo.Axis.NONE)
                        mss.centerPlane.updateHover(mx, my, mssEye, center, Vec3DFloat.ZERO);
                    boolean centerHovered = mss.centerViewPlane.hovered
                            || mss.centerPlane.hoveredPlane != PlaneTranslationGizmo.Plane.NONE
                            || mss.centerAxis.hoveredAxis != TranslationGizmo.Axis.NONE;
                    mss.scaling.updateHover(mx, my, mssEye, center, mss.angles);
                    mss.rotation.updateHover(mx, my, mssEye, center, mss.angles);
                    if (centerHovered) mss.rotation.hoveredAxis = RotationGizmo.Axis.NONE;
                    centerHovered |= mss.rotation.hoveredAxis != RotationGizmo.Axis.NONE
                            || mss.scaling.hoveredAxis != ScalingGizmo.Axis.NONE;
                    if (mss.isCuboid && !mss.transformed() && mss.cornerVisible && !centerHovered) {
                        mss.configureMinGizmoFlips();
                        mss.configureMaxGizmoFlips();
                        Vec3DDouble minPos = mss.minWorldPos();
                        mss.minPlane.updateHover(mx, my, mssEye, minPos, Vec3DFloat.ZERO);
                        if (mss.minPlane.hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
                            mss.minAxis.hoveredAxis = TranslationGizmo.Axis.NONE;
                        } else {
                            mss.minAxis.updateHover(mx, my, mssEye, minPos, Vec3DFloat.ZERO);
                        }
                        boolean minHovered = mss.minPlane.hoveredPlane != PlaneTranslationGizmo.Plane.NONE
                                || mss.minAxis.hoveredAxis != TranslationGizmo.Axis.NONE;
                        if (!minHovered && !mss.autoEdit) {
                            Vec3DDouble maxPos = mss.maxWorldPos();
                            mss.maxPlane.updateHover(mx, my, mssEye, maxPos, Vec3DFloat.ZERO);
                            if (mss.maxPlane.hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
                                mss.maxAxis.hoveredAxis = TranslationGizmo.Axis.NONE;
                            } else {
                                mss.maxAxis.updateHover(mx, my, mssEye, maxPos, Vec3DFloat.ZERO);
                            }
                        } else {
                            mss.maxPlane.hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                            mss.maxAxis.hoveredAxis = TranslationGizmo.Axis.NONE;
                        }
                    } else {
                        mss.minPlane.hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                        mss.minAxis.hoveredAxis = TranslationGizmo.Axis.NONE;
                        mss.maxPlane.hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
                        mss.maxAxis.hoveredAxis = TranslationGizmo.Axis.NONE;
                    }
                }

                ModifyToolState mods = ModifyToolState.INSTANCE;
                if (mods.mode == ModifyToolState.ModifyMode.REVOLVE
                        && mods.revolveCenter != null
                        && !mods.getAxisTranslationGizmo().isDragging()
                        && !mods.getPlaneTranslationGizmo().isDragging()
                        && mc.renderViewEntity != null) {
                    Vec3DDouble centerWorld = mods.revolveCenter.toDouble().plus(0.5);
                    mods.getPlaneTranslationGizmo()
                            .updateHover(mx, my, mc.renderViewEntity, centerWorld, Vec3DFloat.ZERO);
                    if (mods.getPlaneTranslationGizmo().hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
                        mods.getAxisTranslationGizmo().hoveredAxis = TranslationGizmo.Axis.NONE;
                    } else {
                        mods.getAxisTranslationGizmo()
                                .updateHover(mx, my, mc.renderViewEntity, centerWorld, Vec3DFloat.ZERO);
                    }
                }

                // ── Box-select commit on tool change ─────────────────────────────
                SelectionState bxSel = SelectionState.INSTANCE;
                if (bxSel.boxConfirmed && DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.SELECT) {
                    GuiDimensiumOverlay.commitBoxSelection(bxSel, BoxSelectToolState.INSTANCE);
                }

                ViewportRegistry.INSTANCE.flushPendingDeletions();

                // Capture world render into the active viewport's texture before ImGui overdraw.
                // Inactive viewports keep their last captured frame — only the active tab renders.
                ViewportState activeVp = ViewportRegistry.INSTANCE.active();
                if (activeVp != null) {
                    MagicSelectToolState.INSTANCE.sample(activeVp, mc.displayWidth, mc.displayHeight);
                    ViewportCapture.capture(activeVp, mc.displayWidth, mc.displayHeight);
                }

                // ImGui display space = physical pixels. Panels sized in physical px.
                int sf = sr.getScaleFactor();
                ImGuiManager.INSTANCE.newFrame(mc.displayWidth, mc.displayHeight, sf, fs.cursorX, fs.cursorY);
                MenuBar.INSTANCE.render();
                renderDockSpace(mc.displayWidth, mc.displayHeight);
                ViewportPanel.INSTANCE.render(mc.displayWidth, mc.displayHeight);
                TOOL_WINDOW.render(mc.displayHeight);
                TOOL_OPTIONS_WINDOW.render(mc.displayHeight);
                picker.renderImGui();
                if (ReelSupport.AVAILABLE) ReelPanel.render();
                ConflictPopup.INSTANCE.renderImGui();
                CreateBlueprintPopup.INSTANCE.renderImGui();
                BlueprintBrowserPopup.INSTANCE.renderImGui();
                PaletteBrowser.INSTANCE.renderImGui();
                ColourControls.INSTANCE.render();
                ImageImportPopup.INSTANCE.render();
                SignPopup.INSTANCE.render();
                PipelineLibraryPopup.INSTANCE.renderImGui();
                HeightmapBrowserPopup.INSTANCE.renderImGui();
                SettingsModal.INSTANCE.renderImGui();
                FilterSelectionWindow.INSTANCE.renderImGui();
                DistortSelectionWindow.INSTANCE.renderImGui();
                SmoothSelectionWindow.INSTANCE.renderImGui();
                FillSelectionWindow.INSTANCE.renderImGui();
                ReplaceSelectionWindow.INSTANCE.renderImGui();
                TypeReplaceSelectionWindow.INSTANCE.renderImGui();
                ColourFieldWindow.INSTANCE.renderImGui();
                AnalyzeWindow.INSTANCE.renderImGui();
                AutoshadeWindow.INSTANCE.renderImGui();
                BlockInfoWindow.INSTANCE.renderImGui();
                SelectionWindow.INSTANCE.renderImGui();
                OperationsWindow.INSTANCE.renderImGui();
                ClipboardWindow.INSTANCE.renderImGui();
                ToolMaskListWindow.INSTANCE.renderImGui();
                ToolMaskEditorWindow.INSTANCE.renderImGui();
                PaletteWindow.INSTANCE.renderImGui();
                BlueprintShelf.INSTANCE.renderImGui();
                WorldVisibility.INSTANCE.renderImGui();
                PaletteEditorWindow.INSTANCE.renderImGui();
                PipelineManageWindow.INSTANCE.renderImGui();
                PipelineEditorWindow.INSTANCE.renderImGui();
                HistoryWindow.INSTANCE.renderImGui();
                LayoutPresetManageWindow.INSTANCE.renderImGui();
                MenuBar.INSTANCE.renderPopups();
                StatusBar.INSTANCE.render(mc.displayWidth, mc.displayHeight);
                ProtractorOverlay.render(fs.cursorX * sf, fs.cursorY * sf);
                renderKeyPressLog(mc.displayWidth, mc.displayHeight);
                if (stack.active() && !stack.input().isEmpty()) {
                    var p = stack.arrows.getProjection().project(stack.origin());
                    float x = (p == null ? fs.cursorX : (float) p.x()) * sf + 18;
                    float y = (p == null ? fs.cursorY : (float) p.y()) * sf + 18;
                    String label = stack.input() + " _";
                    ImGui.getForegroundDrawList()
                            .addText(
                                    Math.max(4, Math.min(x, mc.displayWidth - ImGui.calcTextSizeX(label) - 4)),
                                    Math.max(4, Math.min(y, mc.displayHeight - ImGui.getFontSize() - 4)),
                                    0xffffffff,
                                    label);
                }
                if (cps.active && cps.pivot.custom() || !cps.active && ms.active && ms.pivot.custom()) {
                    var origin = cps.active
                            ? cps.center().plus(cps.pivotOffset().toDouble())
                            : ms.gizmoPos().plus(ms.pivotOffset().toDouble());
                    var axis = cps.active ? cps.getAxisTranslationGizmo() : ms.getAxisTranslationGizmo();
                    var pixel = axis.getProjection().project(origin);
                    if (pixel != null) {
                        var draw = ImGui.getForegroundDrawList();
                        float x = (float) pixel.x() * sf, y = (float) pixel.y() * sf;
                        draw.addCircleFilled(x, y, 6, 0xff15202b);
                        draw.addCircleFilled(x, y, 4, 0xff3fe4ff);
                    }
                }
                var transform = cps.active ? cps.command : ms.command;
                if (transform.active())
                    ImGui.getForegroundDrawList()
                            .addText(
                                    fs.cursorX * sf + 18,
                                    fs.cursorY * sf + 18,
                                    0xffffffff,
                                    transform.label() + (cps.active ? cps.pivot.label() : ms.pivot.label()));
                if (DimensiumConfig.showRotationDelta) {
                    RotationGizmo rot = ClipboardPlacementState.INSTANCE.active
                            ? ClipboardPlacementState.INSTANCE.getRotationGizmo()
                            : MoveToolState.INSTANCE.active
                                    ? MoveToolState.INSTANCE.getRotationGizmo()
                                    : ShapePlacementState.INSTANCE.getRotationGizmo();
                    if (rot.isDragging())
                        ImGui.getForegroundDrawList()
                                .addText(
                                        fs.cursorX * sf + 18,
                                        fs.cursorY * sf + 18,
                                        0xffffffff,
                                        String.format(java.util.Locale.ROOT, "%+.2f°", rot.lastDegrees));
                }
                renderCursor(fs.cursorX * sf, fs.cursorY * sf, sf);
                if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.LASSO_SELECT)
                    LassoSelectToolRenderer.draw(sf);
                ImGuiManager.INSTANCE.endFrame();

                // Rebake clipboard FBO after ImGui has rendered — result used next frame.
                // Running before endFrame() risks corrupting GL state that renderDrawData() needs.
                ClipboardWindow.INSTANCE.prebake();
                PipelinePreviewWindow.INSTANCE.prebake();

                // ── Per-tool overlay (gizmos, 2D overlays) ────────────────────────
                // Rendered after ImGui so the overlay is not captured into the viewport texture.
                Tool activeTool = DimensiumEditorMode.INSTANCE.getSelectedTool();
                ToolRenderer toolRenderer = ToolRegistry.toolRenderer(activeTool);
                toolRenderer.renderOverlay(mc, mx, my, mx, my);
                if (screenshot) captureScreenshot(mc);
            } finally {
                EditorMatrices.restore(depth, "editor UI");
            }
        }

        // 10th slot is hidden while the editor overlay is active (viewport owns the screen).
        if (!DimensiumEditorMode.INSTANCE.isActive()) renderTenthSlot(mc, sw, sh);
    }

    private static void updateShapeGizmoHover(
            ShapePlacementState ps, int mx, int my, EntityLivingBase eye, Vec3DDouble pos) {
        ps.viewPlaneGizmo.updateHover(mx, my, eye, pos);
        ps.getAxisTranslationGizmo().updateHover(mx, my, eye, pos, ps.rot);
        ps.getAxisTranslationGizmo().resolveOverlap(ps.viewPlaneGizmo);
        if (ps.viewPlaneGizmo.hovered) {
            ps.getAxisTranslationGizmo().hoveredAxis = TranslationGizmo.Axis.NONE;
            ps.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
            ps.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
            ps.getPlaneTranslationGizmo().hoveredPlane = PlaneTranslationGizmo.Plane.NONE;
            return;
        }
        ps.getPlaneTranslationGizmo().updateHover(mx, my, eye, pos, ps.rot);
        if (ps.getPlaneTranslationGizmo().hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
            ps.getAxisTranslationGizmo().hoveredAxis = TranslationGizmo.Axis.NONE;
            ps.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
            ps.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
            return;
        }
        ps.getAxisTranslationGizmo().updateHover(mx, my, eye, pos, ps.rot);
        if (ps.getAxisTranslationGizmo().hoveredAxis != TranslationGizmo.Axis.NONE) {
            ps.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
            ps.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
            return;
        }
        ps.getScalingGizmo().updateHover(mx, my, eye, pos, ps.rot);
        if (ps.getScalingGizmo().hoveredAxis != ScalingGizmo.Axis.NONE) {
            ps.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
            return;
        }
        ps.getRotationGizmo().updateHover(mx, my, eye, pos, ps.rot);
    }

    private static <
                    T extends
                            WithAxisTranslationGizmo & WithPlaneTranslationGizmo & WithRotationGizmo & WithScalingGizmo>
            void handleGizmoHoverWithScale(
                    T ms,
                    int mx,
                    int my,
                    EntityLivingBase eye,
                    Vec3DDouble pos,
                    Vec3DFloat rot,
                    Vec3DFloat translationRot,
                    Vec3DFloat rotationAxes) {
        ms.getPlaneTranslationGizmo().updateHover(mx, my, eye, pos, translationRot);
        if (ms.getPlaneTranslationGizmo().hoveredPlane != PlaneTranslationGizmo.Plane.NONE) {
            ms.getAxisTranslationGizmo().hoveredAxis = TranslationGizmo.Axis.NONE;
            ms.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
            ms.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
            return;
        }
        ms.getAxisTranslationGizmo().updateHover(mx, my, eye, pos, translationRot);
        if (ms.getAxisTranslationGizmo().hoveredAxis != TranslationGizmo.Axis.NONE) {
            ms.getScalingGizmo().hoveredAxis = ScalingGizmo.Axis.NONE;
            ms.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
            return;
        }
        ms.getScalingGizmo().updateHover(mx, my, eye, pos, rot);
        if (ms.getScalingGizmo().hoveredAxis != ScalingGizmo.Axis.NONE) {
            ms.getRotationGizmo().hoveredAxis = RotationGizmo.Axis.NONE;
            return;
        }
        ms.getRotationGizmo().updateHover(mx, my, eye, pos, rotationAxes);
    }

    /**
     * Renders the 10th hotbar slot using the vanilla widgets.png texture so it
     * matches the native slot appearance. GL scissor limits the draw to a single
     * 20×22 slot cell; when builder tools mode is active the 24×24 selected-slot
     * highlight is drawn on top, identical to how GuiIngame highlights slot 0-8.
     *
     * Vanilla hotbar layout (widgets.png, 256×256):
     * - Background strip: (0,0) 182×22
     * - Slot i left edge in texture: 1 + i*20
     * - Selected highlight: (0,22) 24×24, positioned at (barX + i*20 - 1, barY - 1)
     *
     * Our 10th slot sits 4px to the right of the vanilla bar. We reuse the texture
     * for slot 8 (last slot) — its left edge is at texture x=161 — by drawing the
     * full strip at drawX = (slotX - 161) and scissoring to the slot area.
     */
    private void renderTenthSlot(Minecraft mc, int sw, int sh) {
        boolean active = DimensiumEditorMode.INSTANCE.isBuilderToolsActive();
        BuilderToolState bts = BuilderToolState.INSTANCE;

        int barX = (sw - 182) / 2;
        int barY = sh - 22;

        // The slot is placed 4 scaled pixels to the right of the vanilla bar.
        // Composed from two texture regions:
        // - 1px left border: slot 0's outer left edge (texture x=0, w=1)
        // - 21px cell+right-border: slot 8 (texture x=161, w=21)
        // Total visual width: 22px. Cell starts at slotX+1.
        int slotX = barX + 182 + 4;

        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

        mc.renderEngine.bindTexture(WIDGETS);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1f, 1f, 1f, 1f);

        // 1px left border from slot 0's outer left edge
        drawTexRect(slotX, barY, 0, 0, 1, 22);
        // Slot 8 cell (20px) + bar's right border (1px) = 21px total
        drawTexRect(slotX + 1, barY, 161, 0, 21, 22);

        // Selected-slot highlight: 24×24 at (0,22) in widgets.png.
        // Cell is at slotX+1, so highlight starts at slotX (1px left overhang).
        if (active) {
            GL11.glColor4f(1f, 1f, 1f, 1f);
            drawTexRect(slotX, barY - 1, 0, 22, 24, 24);
        }

        // Tool icon inside the slot cell (cell starts at slotX+1, 20×22)
        ItemStack icon = iconForTool(bts.activeTool);
        PanelDraw.renderItemIcon(mc, icon, slotX + 3, barY + 3);
        GL11.glDisable(GL11.GL_LIGHTING);

        // Phase-keyed label below the selected highlight (or inside the slot when inactive)
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);

        if (active) {
            String phaseSuffix =
                    switch (bts.phase) {
                        case SELECTING -> " \2476+\247r";
                        case MANIPULATING -> " \247a>\247r";
                        case CONFIRMING -> " \247c✘?\247r";
                        default -> "";
                    };
            String extra = "";
            if (bts.phase == Phase.MANIPULATING && bts.activeTool.equals(BuilderTool.STACK)) {
                extra = " \247e" + bts.stack.x() + "," + bts.stack.y() + "," + bts.stack.z() + "\247r";
            }
            // Draw tool name + phase above the bar (4px above it)
            mc.fontRenderer.drawStringWithShadow(
                    bts.activeTool.label + phaseSuffix + extra, slotX + 1, barY - 11, 0xFFFFFF);
        } else {
            // Hint text above slot when inactive
            mc.fontRenderer.drawStringWithShadow("\2477>\247r", slotX + 6, barY - 10, 0x888888);
        }

        GL11.glPopAttrib();
    }

    /**
     * Draws a textured rectangle using the currently bound texture.
     * All coordinates are in scaled-pixel space.
     * The texture is assumed to be 256×256 (vanilla widgets.png).
     */
    private void drawTexRect(int x, int y, int u, int v, int w, int h) {
        float u0 = u / 256f, v0 = v / 256f;
        float u1 = (u + w) / 256f, v1 = (v + h) / 256f;
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + h, 0, u0, v1);
        t.addVertexWithUV(x + w, y + h, 0, u1, v1);
        t.addVertexWithUV(x + w, y, 0, u1, v0);
        t.addVertexWithUV(x, y, 0, u0, v0);
        t.draw();
    }

    private static ItemStack iconForTool(BuilderTool tool) {
        return switch (tool) {
            case MOVE -> new ItemStack(Items.compass);
            case CLONE -> new ItemStack(Items.paper);
            case STACK -> new ItemStack(Blocks.brick_block);
            case SMEAR -> new ItemStack(Items.feather);
            case EXTRUDE -> new ItemStack(Blocks.piston);
            case ERASE -> new ItemStack(Items.flint_and_steel);
            case SETUP_SYMMETRY -> new ItemStack(Items.ender_pearl);
        };
    }

    // Draw with ImGui's foreground layer, above popup dimming and independent of the last GL viewport or scissor.
    private void renderCursor(float cx, float cy, int scale) {
        ImDrawList draw = ImGui.getForegroundDrawList();
        int color = picker.pickingWorld() ? 0xff209aff : MagicSelectToolState.INSTANCE.picking ? 0xffffb024 : -1;
        float radius = 7f * scale;
        int shadow = ImGui.colorConvertFloat4ToU32(0, 0, 0, 0.75f);
        draw.addLine(cx - radius, cy, cx + radius, cy, shadow, 3f);
        draw.addLine(cx, cy - radius, cx, cy + radius, shadow, 3f);
        draw.addLine(cx - radius, cy, cx + radius, cy, color, 1.4f);
        draw.addLine(cx, cy - radius, cx, cy + radius, color, 1.4f);
        draw.addCircleFilled(cx, cy, 1.4f * scale, color);
    }

    private static boolean defaultLayoutApplied = false;
    static boolean resetLayoutRequested = false;

    public static void requestResetLayout() {
        OperationsWindow.INSTANCE.open();
        resetLayoutRequested = true;
    }

    private static void renderDockSpace(int sw, int sh) {
        float menuH = MenuBar.INSTANCE.height();
        float statusH = StatusBar.INSTANCE.height();
        ImGui.setNextWindowPos(0, menuH, ImGuiCond.Always);
        ImGui.setNextWindowSize(sw, sh - menuH - statusH + 1, ImGuiCond.Always);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, 0.13f, 0.13f, 0.13f, 1f);
        int dsFlags = ImGuiWindowFlags.NoTitleBar
                | ImGuiWindowFlags.NoResize
                | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoBringToFrontOnFocus
                | ImGuiWindowFlags.NoFocusOnAppearing
                | ImGuiWindowFlags.NoNavFocus
                | ImGuiWindowFlags.NoScrollbar;
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0f);
        ImGui.begin("##dockspace_host", dsFlags);
        int dockspaceId = ImGui.getID("##main_dockspace");
        ImGui.dockSpace(dockspaceId, 0f, 0f, ImGuiDockNodeFlags.None);

        if (!defaultLayoutApplied && !EditorFiles.layout().exists()) {
            defaultLayoutApplied = true;
            DockDefaultLayout.apply(dockspaceId, sw, sh - menuH - statusH);
        }

        if (resetLayoutRequested) {
            resetLayoutRequested = false;
            ImGui.loadIniSettingsFromMemory("");
            boolean ignored = EditorFiles.layout().delete(); // best-effort: ignored if missing
            DockDefaultLayout.apply(dockspaceId, sw, sh - menuH - statusH);
        }

        ImGui.end();
        ImGui.popStyleVar(2);
        ImGui.popStyleColor();
    }

    private static void renderKeyPressLog(int sw, int sh) {
        ViewState vs = ViewState.INSTANCE;
        if (!vs.showKeyPresses) return;

        Deque<ViewState.KeyPressEntry> log = vs.keyLog();
        if (log.isEmpty()) return;

        long now = System.currentTimeMillis();

        // Remove fully faded entries.
        while (!log.isEmpty() && now - log.peekFirst().timeMs > ViewState.FADE_MS) {
            log.pollFirst();
        }
        if (log.isEmpty()) return;

        float scale = ImGuiManager.INSTANCE.getUIScale();
        float pad = 6f * scale;
        float line = ImGui.getTextLineHeight() + pad;
        var view = ViewportRegistry.INSTANCE.active();
        float bottom = view == null ? sh : view.contentY + view.contentH;
        float edge = view == null ? sw : view.contentX + view.contentW;
        boolean top = DimensiumConfig.keyPressCorner >= 2;
        boolean alignLeft = DimensiumConfig.keyPressCorner % 2 == 1;
        float y = top ? (view == null ? 0 : view.contentY) + pad * 2 : bottom - pad * 2 - log.size() * line;
        var draw = ImGui.getForegroundDrawList();
        for (ViewState.KeyPressEntry entry : log) {
            String label = entry.label + (entry.count > 1 ? " ×" + entry.count : "");
            float age = (now - entry.timeMs) / (float) ViewState.FADE_MS;
            float alpha = Math.max(0, 1 - age * age);
            float right = alignLeft
                    ? Math.min(edge - pad, (view == null ? 0 : view.contentX) + 4 * pad + ImGui.calcTextSizeX(label))
                    : edge - pad * 2;
            if (y + line > bottom) break;
            if (view != null && y < view.contentY) {
                y += line;
                continue;
            }
            float left =
                    Math.max(view == null ? pad : view.contentX + pad, right - ImGui.calcTextSizeX(label) - 2 * pad);
            draw.addRectFilled(left, y, right, y + line, ImGui.colorConvertFloat4ToU32(.04f, .05f, .09f, .8f * alpha));
            draw.addText(left + pad, y + pad * .5f, ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, alpha), label);
            y += line;
        }
    }
}
