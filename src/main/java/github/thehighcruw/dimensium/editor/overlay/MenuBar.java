/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.history.SelectionExport;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.mask.MaskEntry;
import github.thehighcruw.dimensium.editor.tool.mask.MaskFolder;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.AnalyzeWindow;
import github.thehighcruw.dimensium.editor.window.AutoshadeWindow;
import github.thehighcruw.dimensium.editor.window.BlockInfoWindow;
import github.thehighcruw.dimensium.editor.window.ClipboardWindow;
import github.thehighcruw.dimensium.editor.window.ColourFieldWindow;
import github.thehighcruw.dimensium.editor.window.DetachedWindow;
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
import github.thehighcruw.dimensium.editor.window.PipelineNodeDetailsWindow;
import github.thehighcruw.dimensium.editor.window.PipelinePreviewWindow;
import github.thehighcruw.dimensium.editor.window.ReelPanel;
import github.thehighcruw.dimensium.editor.window.ReelSupport;
import github.thehighcruw.dimensium.editor.window.ReplaceSelectionWindow;
import github.thehighcruw.dimensium.editor.window.SelectionWindow;
import github.thehighcruw.dimensium.editor.window.SidebarAction;
import github.thehighcruw.dimensium.editor.window.SmoothSelectionWindow;
import github.thehighcruw.dimensium.editor.window.ToolMaskEditorWindow;
import github.thehighcruw.dimensium.editor.window.ToolMaskListWindow;
import github.thehighcruw.dimensium.editor.window.TypeReplaceSelectionWindow;
import github.thehighcruw.dimensium.editor.window.WorldVisibility;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintShelf;
import github.thehighcruw.dimensium.editor.window.popup.ImageImportPopup;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.popup.SignPopup;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionTransforms;
import github.thehighcruw.dimensium.shared.util.UIUtils;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.util.List;

@SideOnly(Side.CLIENT)
public final class MenuBar {

    public static final MenuBar INSTANCE = new MenuBar();

    private float renderedHeight = 0f;
    private final float[] pendingViewScale = {1.0f};

    private static final String POPUP_SAVE_AS = "##preset_save_as_popup";
    private final ImString saveAsBuffer = new ImString(128);
    private String saveAsError = null;
    private boolean openSaveAsPopup = false;
    private boolean openChanges;
    private static final String[] CHANGE_SECTIONS = {
        "edition38",
        "edition37",
        "edition36",
        "edition35",
        "edition34",
        "edition33",
        "edition32",
        "edition31",
        "edition30",
        "edition29",
        "edition28",
        "edition27",
        "edition26",
        "edition25",
        "edition24",
        "edition23",
        "edition22",
        "edition21",
        "edition20",
        "edition19",
        "edition18",
        "edition17",
        "edition16",
        "edition15",
        "edition14",
        "edition13",
        "edition12",
        "edition11",
        "edition10",
        "issue10",
        "workflow",
        "image",
        "libraries",
        "navigation",
        "transforms",
        "safety",
        "selection",
        "path",
        "editing",
        "controls",
        "tools",
        "palettes",
        "clipboard",
        "blueprints"
    };

    public boolean containsMouse(float mx, float my, float screenW) {
        return my >= 0 && my < renderedHeight && mx >= 0 && mx < screenW;
    }

    private MenuBar() {}

    /** Height of the last rendered menu bar, in physical pixels. Zero before first frame. */
    public float height() {
        return renderedHeight;
    }

    public boolean menuOpen;
    public boolean closeRequested;

    private void endTopMenu() {
        if (closeRequested) ImGui.closeCurrentPopup();
        ImGui.endMenu();
    }

    public void render() {
        menuOpen = false;
        renderedHeight = ImGui.getFrameHeight();
        if (!ImGui.beginMainMenuBar()) return;

        if (ImGui.beginMenu(I18n.format("dimensium.menu.edit"))) {
            menuOpen = true;
            renderEditMenu();
            endTopMenu();
        }
        if (ImGui.beginMenu(I18n.format("dimensium.menu.select"))) {
            menuOpen = true;
            renderSelectMenu();
            endTopMenu();
        }
        if (ImGui.beginMenu(I18n.format("dimensium.menu.view"))) {
            menuOpen = true;
            renderViewMenu();
            endTopMenu();
        }
        if (ImGui.beginMenu(I18n.format("dimensium.menu.operations"))) {
            menuOpen = true;
            renderOperationsMenu();
            endTopMenu();
        }
        if (ImGui.beginMenu(I18n.format("dimensium.menu.tool_masks"))) {
            menuOpen = true;
            renderToolMasksMenu();
            endTopMenu();
        }
        if (ImGui.beginMenu(I18n.format("dimensium.menu.window"))) {
            menuOpen = true;
            if (ImGui.beginMenu(I18n.format("dimensium.menu.window.panels"))) {
                if (ReelSupport.AVAILABLE) ReelPanel.menu();
                github.thehighcruw.dimensium.editor.window.DetachedPanel.menu();
                if (DetachedWindow.available()
                        && ImGui.menuItem(I18n.format("dimensium.window.world"), "", DetachedWindow.WORLD.active()))
                    DetachedWindow.WORLD.toggle(
                            github.thehighcruw.dimensium.editor.window.viewport.world.WorldViewScreen::new);
                if (DetachedWindow.available()
                        && ImGui.menuItem(
                                I18n.format("dimensium.window.selection"), "", DetachedWindow.SELECTION.active())) {
                    DetachedWindow.SELECTION.toggle(
                            github.thehighcruw.dimensium.editor.window.viewport.world.SelectionViewScreen::new);
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.viewport"), null, ViewportPanel.INSTANCE.isOpen())) {
                    ViewportPanel.INSTANCE.setOpen(!ViewportPanel.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.tool_panel"), null, OverlayRenderer.TOOL_WINDOW.isOpen())) {
                    OverlayRenderer.TOOL_WINDOW.setOpen(!OverlayRenderer.TOOL_WINDOW.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.ui.panel.tool_options"),
                        null,
                        OverlayRenderer.TOOL_OPTIONS_WINDOW.isOpen())) {
                    OverlayRenderer.TOOL_OPTIONS_WINDOW.setOpen(!OverlayRenderer.TOOL_OPTIONS_WINDOW.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.tool_mask_list"),
                        null,
                        ToolMaskListWindow.INSTANCE.isOpen())) {
                    ToolMaskListWindow.INSTANCE.setOpen(!ToolMaskListWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.tool_mask_editor"),
                        null,
                        ToolMaskEditorWindow.INSTANCE.isOpen())) {
                    ToolMaskEditorWindow.INSTANCE.setOpen(!ToolMaskEditorWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.history"), null, HistoryWindow.INSTANCE.isOpen())) {
                    HistoryWindow.INSTANCE.setOpen(!HistoryWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.pipeline_manage"),
                        null,
                        PipelineManageWindow.INSTANCE.isOpen())) {
                    PipelineManageWindow.INSTANCE.setOpen(!PipelineManageWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.pipeline_editor"),
                        null,
                        PipelineEditorWindow.INSTANCE.isOpen())) {
                    PipelineEditorWindow.INSTANCE.toggle();
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.pipeline_node_details"),
                        null,
                        PipelineNodeDetailsWindow.INSTANCE.isOpen())) {
                    PipelineNodeDetailsWindow.INSTANCE.setOpen(!PipelineNodeDetailsWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.pipeline_preview"),
                        null,
                        PipelinePreviewWindow.INSTANCE.isOpen())) {
                    PipelinePreviewWindow.INSTANCE.setOpen(!PipelinePreviewWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.palette"), null, PaletteWindow.INSTANCE.isOpen())) {
                    PaletteWindow.INSTANCE.setOpen(!PaletteWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(I18n.format("dimensium.shelf.title"), null, BlueprintShelf.INSTANCE.isOpen())) {
                    BlueprintShelf.INSTANCE.setOpen(!BlueprintShelf.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.visibility.title"), null, WorldVisibility.INSTANCE.isOpen())) {
                    WorldVisibility.INSTANCE.setOpen(!WorldVisibility.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.palette_editor"),
                        null,
                        PaletteEditorWindow.INSTANCE.isOpen())) {
                    PaletteEditorWindow.INSTANCE.setOpen(!PaletteEditorWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.block_info"), null, BlockInfoWindow.INSTANCE.isOpen())) {
                    BlockInfoWindow.INSTANCE.setOpen(!BlockInfoWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.selection"), null, SelectionWindow.INSTANCE.isOpen())) {
                    SelectionWindow.INSTANCE.setOpen(!SelectionWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.clipboard"), null, ClipboardWindow.INSTANCE.isOpen())) {
                    ClipboardWindow.INSTANCE.setOpen(!ClipboardWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.operations_panel"),
                        null,
                        OperationsWindow.INSTANCE.isOpen())) {
                    OperationsWindow.INSTANCE.setOpen(!OperationsWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.analyze"), null, AnalyzeWindow.INSTANCE.isOpen())) {
                    AnalyzeWindow.INSTANCE.setOpen(!AnalyzeWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.autoshade"), null, AutoshadeWindow.INSTANCE.isOpen())) {
                    AutoshadeWindow.INSTANCE.setOpen(!AutoshadeWindow.INSTANCE.isOpen());
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.fill"), null, FillSelectionWindow.INSTANCE.isOpen())) {
                    if (FillSelectionWindow.INSTANCE.isOpen()) FillSelectionWindow.INSTANCE.close();
                    else FillSelectionWindow.INSTANCE.open();
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.replace"), null, ReplaceSelectionWindow.INSTANCE.isOpen())) {
                    if (ReplaceSelectionWindow.INSTANCE.isOpen()) ReplaceSelectionWindow.INSTANCE.close();
                    else ReplaceSelectionWindow.INSTANCE.open();
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.type_replace"),
                        null,
                        TypeReplaceSelectionWindow.INSTANCE.isOpen())) {
                    if (TypeReplaceSelectionWindow.INSTANCE.isOpen()) TypeReplaceSelectionWindow.INSTANCE.close();
                    else TypeReplaceSelectionWindow.INSTANCE.open();
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.colour_field"), null, ColourFieldWindow.INSTANCE.isOpen())) {
                    if (ColourFieldWindow.INSTANCE.isOpen()) ColourFieldWindow.INSTANCE.close();
                    else ColourFieldWindow.INSTANCE.open();
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.filter"), null, FilterSelectionWindow.INSTANCE.isOpen())) {
                    if (FilterSelectionWindow.INSTANCE.isOpen()) FilterSelectionWindow.INSTANCE.close();
                    else FilterSelectionWindow.INSTANCE.open();
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.distort"), null, DistortSelectionWindow.INSTANCE.isOpen())) {
                    if (DistortSelectionWindow.INSTANCE.isOpen()) DistortSelectionWindow.INSTANCE.close();
                    else DistortSelectionWindow.INSTANCE.open();
                }
                if (ImGui.menuItem(
                        I18n.format("dimensium.menu.window.smooth"), null, SmoothSelectionWindow.INSTANCE.isOpen())) {
                    if (SmoothSelectionWindow.INSTANCE.isOpen()) SmoothSelectionWindow.INSTANCE.close();
                    else SmoothSelectionWindow.INSTANCE.open();
                }
                ImGui.endMenu();
            }
            ImGui.separator();
            renderPresetsSubmenu();
            ImGui.separator();
            if (ImGui.menuItem(I18n.format("dimensium.menu.window.reset_layout"))) {
                LayoutPresetRegistry.INSTANCE.clearActive();
                LayoutPresetRegistry.INSTANCE.resetToDefaults();
                OverlayRenderer.requestResetLayout();
            }
            endTopMenu();
        }
        if (ImGui.beginMenu(I18n.format("dimensium.menu.help"))) {
            menuOpen = true;
            if (ImGui.menuItem(I18n.format("dimensium.menu.help.changes"))) openChanges = true;
            if (ImGui.menuItem(I18n.format("dimensium.settings.category.keybinds")))
                SettingsModal.INSTANCE.openKeybinds();
            if (ImGui.menuItem(I18n.format("dimensium.menu.help.settings"))) {
                SettingsModal.INSTANCE.open();
            }
            endTopMenu();
        }

        closeRequested = false;
        ImGui.endMainMenuBar();
    }

    private void renderToolMasksMenu() {
        ToolMaskRegistry registry = ToolMaskRegistry.INSTANCE;
        ToolMask active = registry.getActiveMask();

        if (ImGui.menuItem(I18n.format("dimensium.mask.list.none"), null, active == null)) {
            registry.setActiveMask(null);
        }

        if (!registry.entries.isEmpty()) {
            ImGui.separator();
            renderMaskEntries(registry.entries, active);
        }
    }

    private void renderMaskEntries(List<MaskEntry> entries, ToolMask active) {
        for (MaskEntry entry : entries) {
            if (entry instanceof ToolMask mask) {
                if (ImGui.menuItem(mask.getName(), null, active == mask)) {
                    ToolMaskRegistry.INSTANCE.setActiveMask(active == mask ? null : mask);
                }
            } else if (entry instanceof MaskFolder folder) {
                if (ImGui.beginMenu(folder.getName())) {
                    renderMaskEntries(folder.entries, active);
                    ImGui.endMenu();
                }
            }
        }
    }

    private void renderOperationsMenu() {
        SidebarAction.STACK.menuItem();
        ImGui.separator();
        SidebarAction.FILL_DIALOG.menuItem();
        SidebarAction.NEAREST.menuItem();
        SidebarAction.REPLACE.menuItem();
        SidebarAction.TYPE_REPLACE.menuItem();
        ImGui.separator();
        SidebarAction.AUTOSHADE.menuItem();
        ImGui.separator();
        SidebarAction.DRAIN.menuItem();
        SidebarAction.GRAVITY.menuItem();
        SidebarAction.UPDATES.menuItem();
        ImGui.separator();
        SidebarAction.HOLLOW.menuItem();
        SidebarAction.GAPS.menuItem();
        ImGui.separator();
        SidebarAction.COLOUR.menuItem();
        ImGui.beginDisabled(StackPlacement.INSTANCE.active()
                || ClipboardPlacementState.INSTANCE.active
                || MoveToolState.INSTANCE.active
                || ShapePlacementState.INSTANCE.active);
        if (ImGui.menuItem(I18n.format("dimensium.image.title"))) ImageImportPopup.INSTANCE.open();
        if (ImGui.menuItem(I18n.format("dimensium.model.title"))) ImageImportPopup.INSTANCE.open(true);
        if (ImGui.menuItem(I18n.format("dimensium.obj.title"))) SelectionExport.start();
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.obj.progressHint"));
        if (DimensiumConfig.enableMiEx) {
            if (ImGui.menuItem(I18n.format("dimensium.miex.title"))) SelectionExport.start(true);
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.obj.progressHint"));
        }
        if (ImGui.menuItem(I18n.format("dimensium.sign.title"))) SignPopup.INSTANCE.open();
        ImGui.endDisabled();
        SidebarAction.ANALYZE.menuItem();
    }

    private void renderViewMenu() {
        if (ImGui.menuItem(I18n.format("dimensium.menu.view.new_view"))) {
            ViewportRegistry.INSTANCE.addViewport();
            ViewportPanel.INSTANCE.requestSelectIndex(ViewportRegistry.INSTANCE.viewports.size() - 1);
        }

        ImGui.separator();

        ViewState vs = ViewState.INSTANCE;
        if (ImGui.menuItem(
                I18n.format("dimensium.menu.view.show_selection"),
                SettingsModal.INSTANCE.shortcut("dimensium.menu.view.show_selection"),
                vs.showSelection)) {
            vs.showSelection = !vs.showSelection;
        }
        if (ImGui.menuItem(
                I18n.format("dimensium.menu.view.flip_canvas"),
                SettingsModal.INSTANCE.shortcut("dimensium.menu.view.flip_canvas"),
                vs.flipCanvas)) {
            vs.flipCanvas = !vs.flipCanvas;
        }

        ImGui.separator();

        ImGui.text(I18n.format("dimensium.menu.view.ui_scale"));
        ImGui.setNextItemWidth(160f * ImGuiManager.INSTANCE.getUIScale());
        EditorSlider.sliderFloat("##view_ui_scale", pendingViewScale, 0.5f, 3.0f, "%.2f");
        if (ImGui.isItemDeactivatedAfterEdit()) {
            ImGuiManager.INSTANCE.setUIScale(pendingViewScale[0]);
        } else if (!ImGui.isItemActive()) {
            // Not being dragged — keep in sync with actual current scale.
            pendingViewScale[0] = ImGuiManager.INSTANCE.getUIScale();
        }
    }

    private void renderEditMenu() {
        String undoName = EditorActions.stepName(false);
        String undoLabel = undoName != null
                ? I18n.format("dimensium.settings.keybind.undo") + " " + undoName
                : I18n.format("dimensium.settings.keybind.undo");
        if (ImGui.menuItem(
                undoLabel,
                UIUtils.getKeyShortcutName(Dimensium.actionUndo.getKeyCode(), Dimensium.actionUndoMods),
                false,
                undoName != null)) {
            EditorActions.undo();
        }

        String redoName = EditorActions.stepName(true);
        String redoLabel = redoName != null
                ? I18n.format("dimensium.settings.keybind.redo") + " " + redoName
                : I18n.format("dimensium.settings.keybind.redo");
        if (ImGui.menuItem(
                redoLabel,
                UIUtils.getKeyShortcutName(Dimensium.actionRedo.getKeyCode(), Dimensium.actionRedoMods),
                false,
                redoName != null)) {
            EditorActions.redo();
        }

        ImGui.separator();

        boolean hasSel = EditorActions.canCopy();

        if (ImGui.menuItem(
                I18n.format("dimensium.settings.keybind.cut"),
                UIUtils.getKeyShortcutName(Dimensium.actionCut.getKeyCode(), Dimensium.actionCutMods),
                false,
                hasSel)) {
            EditorActions.cut();
        }

        if (ImGui.menuItem(
                I18n.format("dimensium.settings.keybind.copy"),
                UIUtils.getKeyShortcutName(Dimensium.actionCopy.getKeyCode(), Dimensium.actionCopyMods),
                false,
                hasSel)) {
            EditorActions.copy();
        }

        ImGui.separator();

        SelectionState sel = SelectionState.INSTANCE;
        boolean hasClipboard = sel.clipboard != null && !sel.clipboard.isEmpty();
        if (ImGui.menuItem(
                I18n.format("dimensium.blueprint.save"),
                UIUtils.getKeyShortcutName(
                        Dimensium.actionSaveBlueprint.getKeyCode(), Dimensium.actionSaveBlueprintMods),
                false,
                hasClipboard)) {
            EditorActions.saveBlueprint();
        }
    }

    private void renderSelectMenu() {
        SelectionState sel = SelectionState.INSTANCE;
        boolean hasSel = sel.hasSelection();

        if (ImGui.menuItem(I18n.format("dimensium.select.clear"), null, false, hasSel)) {
            sel.clearSelection();
        }

        ImGui.separator();

        if (ImGui.menuItem(I18n.format("dimensium.select.move"), null, false, hasSel)) {
            DimensiumEditorMode.INSTANCE.selectTool(Tool.MOVE);
        }
        if (ImGui.menuItem(I18n.format("dimensium.select.filter"), null, false, hasSel)) {
            FilterSelectionWindow.INSTANCE.open();
        }

        ImGui.separator();

        if (ImGui.menuItem(I18n.format("dimensium.select.expand"), null, false, hasSel)) {
            sel.applyOp(SelectionTransforms.expand(sel.getSelectedBlocks(), 1), BooleanOp.REPLACE);
        }
        if (ImGui.menuItem(I18n.format("dimensium.select.shrink"), null, false, hasSel)) {
            sel.applyOp(SelectionTransforms.shrink(sel.getSelectedBlocks(), 1), BooleanOp.REPLACE);
        }

        ImGui.separator();

        if (ImGui.menuItem(I18n.format("dimensium.select.distort"), null, false, hasSel)) {
            DistortSelectionWindow.INSTANCE.open();
        }
        if (ImGui.menuItem(I18n.format("dimensium.select.smooth"), null, false, hasSel)) {
            SmoothSelectionWindow.INSTANCE.open();
        }

        ImGui.separator();

        if (ImGui.menuItem(I18n.format("dimensium.select.bounding_box"), null, false, hasSel)) {
            sel.applyOp(SelectionState.aabbBlocks(sel.min(), sel.max()), BooleanOp.REPLACE);
        }
        if (ImGui.menuItem(I18n.format("dimensium.select.convex_hull"), null, false, hasSel)) {
            sel.applyOp(SelectionTransforms.convexHull(sel.getSelectedBlocks()), BooleanOp.REPLACE);
        }
    }

    private void renderPresetsSubmenu() {
        LayoutPresetRegistry registry = LayoutPresetRegistry.INSTANCE;
        String active = registry.getActive();
        List<String> presets = registry.list();

        for (String name : presets) {
            if (ImGui.menuItem(name, null, name.equals(active))) {
                registry.load(name);
            }
        }

        ImGui.separator();
        if (ImGui.menuItem(I18n.format("dimensium.menu.window.presets.save_as"))) {
            saveAsBuffer.set(active != null ? active : "");
            saveAsError = null;
            openSaveAsPopup = true;
        }
        if (ImGui.menuItem(I18n.format("dimensium.menu.window.presets.manage"))) {
            LayoutPresetManageWindow.INSTANCE.open();
        }
    }

    private void renderChanges() {
        String title = I18n.format("dimensium.menu.help.changes") + "###dimensium_changes";
        if (openChanges) {
            ImGui.openPopup(title);
            openChanges = false;
        }
        if (!ImGui.isPopupOpen(title)) return;
        float unit = ImGui.getFontSize();
        ImGui.setNextWindowSize(
                Math.min(36 * unit, ImGui.getIO().getDisplaySizeX() - 12),
                Math.min(25 * unit, ImGui.getIO().getDisplaySizeY() - 12));
        if (!ImGui.beginPopupModal(title, ImGuiWindowFlags.NoResize)) return;
        ImGui.beginChild(
                "##changes", 0, -ImGui.getFrameHeightWithSpacing(), false, ImGuiWindowFlags.AlwaysVerticalScrollbar);
        for (String section : CHANGE_SECTIONS) {
            String key = "dimensium.changes." + section;
            ImGui.textColored(0.55f, 0.79f, 1f, 1f, I18n.format(key));
            String version = section.startsWith("edition")
                    ? "0." + section.substring(7) + ".0"
                    : switch (section) {
                        case "issue10" -> "0.9.0";
                        case "workflow", "image", "libraries", "navigation" -> "0.8.0";
                        case "transforms", "safety" -> "0.5.0";
                        case "selection", "path" -> "0.2.0";
                        default -> "0.1.0";
                    };
            ImGui.sameLine();
            ImGui.textDisabled("v" + version);
            ImGui.textWrapped(I18n.format(key + ".body"));
            ImGui.spacing();
            ImGui.separator();
        }
        ImGui.endChild();
        if (ImGui.button(I18n.format("dimensium.settings.close")) || ImGui.isKeyPressed(ImGuiKey.Escape))
            ImGui.closeCurrentPopup();
        ImGui.endPopup();
    }

    public void renderPopups() {
        renderChanges();
        if (openSaveAsPopup) {
            ImGui.openPopup(POPUP_SAVE_AS);
            openSaveAsPopup = false;
        }

        float scale = ImGuiManager.INSTANCE.getUIScale();
        ImGui.setNextWindowSize(300f * scale, 0f, ImGuiCond.Always);
        if (ImGui.beginPopupModal(POPUP_SAVE_AS, ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoTitleBar)) {
            ImGui.text(I18n.format("dimensium.layout.preset.save_as.label"));
            ImGui.setNextItemWidth(-1f);
            boolean confirmed = ImGui.inputText("##preset_name", saveAsBuffer, ImGuiInputTextFlags.EnterReturnsTrue);
            String saveAsCurrentText = saveAsBuffer.get();
            if (ImGui.isItemEdited()) saveAsError = null;
            if (saveAsError != null) {
                ImGui.textColored(1f, 0.3f, 0.3f, 1f, saveAsError);
            }
            float btnW = (ImGui.getContentRegionAvailX() - ImGui.getStyle().getItemSpacingX()) * 0.5f;
            if (ImGui.button(I18n.format("dimensium.layout.preset.save_as.confirm"), btnW, 0) || confirmed) {
                String name = saveAsCurrentText.trim();
                saveAsError = validatePresetName(name);
                if (saveAsError == null) {
                    LayoutPresetRegistry.INSTANCE.save(name);
                    ImGui.closeCurrentPopup();
                }
            }
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.layout.preset.save_as.cancel"), btnW, 0)) {
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
    }

    private static String validatePresetName(String name) {
        if (name.isEmpty()) return I18n.format("dimensium.layout.preset.save_as.error_empty");
        for (char c : name.toCharArray()) {
            if ("\\/:<>\"*?|".indexOf(c) >= 0) {
                return I18n.format("dimensium.layout.preset.save_as.error_invalid_chars");
            }
        }
        return null;
    }
}
