/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.gtnhlib.config.ConfigurationManager;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.handler.InputState;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.history.DebugGenerator;
import github.thehighcruw.dimensium.editor.history.MetallicBlocks;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.LayoutPresetRegistry;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.box.BoxSelectSection;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import github.thehighcruw.dimensium.editor.window.BrushLimits;
import github.thehighcruw.dimensium.editor.window.SidebarAction;
import github.thehighcruw.dimensium.editor.window.ToolMaskEditorWindow;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.util.UIUtils;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

@SideOnly(Side.CLIENT)
public class SettingsModal {

    public static final SettingsModal INSTANCE = new SettingsModal();

    private boolean open = false;
    private boolean pendingOpen = false;
    private boolean pendingClose = false;

    private int selectedCategory = 0;
    private final int[] mirrorSize = {5}, paletteHistory = {5}, thumbnailLimit = {100000};
    private final ImBoolean pending_exitAtCamera = new ImBoolean();
    private final ImBoolean pending_keepSettings = new ImBoolean();
    private final ImBoolean pending_commitSelectionDrag = new ImBoolean();
    private final ImBoolean clearPath = new ImBoolean();
    private final ImBoolean pending_clearSelectionShortcut = new ImBoolean();
    private final ImBoolean pending_selectionTransforms = new ImBoolean();
    private final ImBoolean pending_scaleOverridesMotion = new ImBoolean();
    private final ImBoolean pending_zoomToView = new ImBoolean();
    private final ImBoolean pending_hoveredMod = new ImBoolean();
    private final ImBoolean pending_showMirrorPlane = new ImBoolean();
    private final ImBoolean pending_fitMirrorPlane = new ImBoolean();
    private final ImBoolean pFollowCamera = new ImBoolean();
    private final ImBoolean pRememberTool = new ImBoolean();
    private final ImBoolean pCenterConflict = new ImBoolean();
    private final ImBoolean pShowPressedKeys = new ImBoolean();
    private final float[] pGizmoNear = {1f};
    private final float[] pGizmoFar = {1f};
    private final float[] pGizmoHit = {1f};
    private final ImBoolean fineNumpadTurns = new ImBoolean();
    private final ImBoolean orbitExitsOrtho = new ImBoolean();
    private final float[] orthoNear = new float[1];
    private final int[] orthoFar = new int[1];
    private final int[] pDirectionalRadius = {20};
    private final ImBoolean pStackConfirmRelease = new ImBoolean();
    private final int[] pStackPreviewCopies = {32};
    private final float[] pStackDelay = {0.5f};
    private final ImBoolean pBlockCtrlSelect = new ImBoolean();
    private final ImBoolean pBlockCtrlSculpt = new ImBoolean();
    private final int[] pPathRadius = {20};
    private final ImBoolean pHotbarFirst = new ImBoolean();
    private final int[] pPickerColumns = {9};
    private final ImInt pendingAxis = new ImInt();
    private List<String> languages;
    private final ImInt pendingLanguage = new ImInt();
    private final float[] pendingScale = {1.0f};
    private final ImBoolean pendingKeepEditorOpen = new ImBoolean();
    private final ImBoolean pendingEscapeClose = new ImBoolean();
    private final ImBoolean pendingSelectionHistory = new ImBoolean();
    private final float[] pendingFastMovementSpeed = {5f};
    private final float[] pendingGizmoSize = {1f};
    private final ImBoolean pendingShowRotationDelta = new ImBoolean();
    private final ImBoolean pendingSelectOnPaste = new ImBoolean();
    private final ImBoolean pendingCompactSelection = new ImBoolean();
    private final ImBoolean pendingContrastSelection = new ImBoolean();
    private Tool initialTool;
    private final ImBoolean pendingStackAutoApply = new ImBoolean();
    private final ImBoolean pendingReserveMovementKeys = new ImBoolean();
    private String pendingUnrestricted = "";
    private final ImBoolean pendingLimitBrushToSelection = new ImBoolean();
    private final float[] pendingWorldScrollSpeed = {1.0f};
    private final float[] pendingUiScrollSpeed = {1.0f};
    private final float[] pendingRotationSnap = {1.0f};
    private final float[] pendingMovementSpeed = {1.0f};
    private final ImBoolean pendingOrbitUseCursor = new ImBoolean(true);
    private final float[] pendingShapeThreshold = {0.75f};
    private final int[] pendingTooltipDelay = {500};
    private final int[] pendingSearchDelay = {0};
    private final ImBoolean pendingBlender = new ImBoolean();
    private final ImBoolean pendingHideEntities = new ImBoolean();
    private final int[] pendingToolGridColumns = {9};

    // Tool keybind capture: which Tool is being re-bound, null = not capturing a tool bind.
    private Tool capturingTool = null;
    // Action keybind capture: index into ACTIONS, -1 = not capturing an action bind.
    private int capturingActionIndex = -1;

    @FunctionalInterface
    private interface ActionApplier {

        void apply(int key, int mods);
    }

    @Desugar
    private record ActionBind(String label, IntSupplier keyGetter, IntSupplier modsGetter, ActionApplier applier) {

        int getKey() {
            return keyGetter.getAsInt();
        }

        int getMods() {
            return modsGetter.getAsInt();
        }

        void apply(int key, int mods) {
            applier.apply(key, mods);
        }
    }

    // @formatter:off
    private static final List<ActionBind> ACTIONS = new ArrayList<>(Arrays.asList(
            new ActionBind(
                    "dimensium.settings.keybind.undo",
                    Dimensium.actionUndo::getKeyCode,
                    () -> Dimensium.actionUndoMods,
                    (k, m) -> {
                        Dimensium.actionUndo.setKeyCode(k);
                        Dimensium.actionUndoMods = m;
                        DimensiumConfig.keyActionUndo = k;
                        DimensiumConfig.modsActionUndo = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.redo",
                    Dimensium.actionRedo::getKeyCode,
                    () -> Dimensium.actionRedoMods,
                    (k, m) -> {
                        Dimensium.actionRedo.setKeyCode(k);
                        Dimensium.actionRedoMods = m;
                        DimensiumConfig.keyActionRedo = k;
                        DimensiumConfig.modsActionRedo = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.copy",
                    Dimensium.actionCopy::getKeyCode,
                    () -> Dimensium.actionCopyMods,
                    (k, m) -> {
                        Dimensium.actionCopy.setKeyCode(k);
                        Dimensium.actionCopyMods = m;
                        DimensiumConfig.keyActionCopy = k;
                        DimensiumConfig.modsActionCopy = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.cut",
                    Dimensium.actionCut::getKeyCode,
                    () -> Dimensium.actionCutMods,
                    (k, m) -> {
                        Dimensium.actionCut.setKeyCode(k);
                        Dimensium.actionCutMods = m;
                        DimensiumConfig.keyActionCut = k;
                        DimensiumConfig.modsActionCut = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.paste",
                    Dimensium.actionPaste::getKeyCode,
                    () -> Dimensium.actionPasteMods,
                    (k, m) -> {
                        Dimensium.actionPaste.setKeyCode(k);
                        Dimensium.actionPasteMods = m;
                        DimensiumConfig.keyActionPaste = k;
                        DimensiumConfig.modsActionPaste = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.focus",
                    Dimensium.actionFocus::getKeyCode,
                    () -> Dimensium.actionFocusMods,
                    (k, m) -> {
                        Dimensium.actionFocus.setKeyCode(k);
                        Dimensium.actionFocusMods = m;
                        DimensiumConfig.keyActionFocus = k;
                        DimensiumConfig.modsActionFocus = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.fill",
                    Dimensium.actionFill::getKeyCode,
                    () -> Dimensium.actionFillMods,
                    (k, m) -> {
                        Dimensium.actionFill.setKeyCode(k);
                        Dimensium.actionFillMods = m;
                        DimensiumConfig.keyActionFill = k;
                        DimensiumConfig.modsActionFill = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.erase",
                    Dimensium.actionErase::getKeyCode,
                    () -> Dimensium.actionEraseMods,
                    (k, m) -> {
                        Dimensium.actionErase.setKeyCode(k);
                        Dimensium.actionEraseMods = m;
                        DimensiumConfig.keyActionErase = k;
                        DimensiumConfig.modsActionErase = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.confirm",
                    Dimensium.actionConfirm::getKeyCode,
                    () -> Dimensium.actionConfirmMods,
                    (k, m) -> {
                        Dimensium.actionConfirm.setKeyCode(k);
                        Dimensium.actionConfirmMods = m;
                        DimensiumConfig.keyActionConfirm = k;
                        DimensiumConfig.modsActionConfirm = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.save_blueprint",
                    Dimensium.actionSaveBlueprint::getKeyCode,
                    () -> Dimensium.actionSaveBlueprintMods,
                    (k, m) -> {
                        Dimensium.actionSaveBlueprint.setKeyCode(k);
                        Dimensium.actionSaveBlueprintMods = m;
                        DimensiumConfig.keyActionSaveBlueprint = k;
                        DimensiumConfig.modsActionSaveBlueprint = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.blueprint_browser",
                    Dimensium.actionBlueprintBrowser::getKeyCode,
                    () -> Dimensium.actionBlueprintBrowserMods,
                    (k, m) -> {
                        Dimensium.actionBlueprintBrowser.setKeyCode(k);
                        Dimensium.actionBlueprintBrowserMods = m;
                        DimensiumConfig.keyActionBlueprintBrowser = k;
                        DimensiumConfig.modsActionBlueprintBrowser = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.settings",
                    Dimensium.actionSettings::getKeyCode,
                    () -> Dimensium.actionSettingsMods,
                    (k, m) -> {
                        Dimensium.actionSettings.setKeyCode(k);
                        Dimensium.actionSettingsMods = m;
                        DimensiumConfig.keyActionSettings = k;
                        DimensiumConfig.modsActionSettings = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.gizmo_nudge_forward",
                    Dimensium.gizmoNudgeForward::getKeyCode,
                    () -> Dimensium.gizmoNudgeForwardMods,
                    (k, m) -> {
                        Dimensium.gizmoNudgeForward.setKeyCode(k);
                        Dimensium.gizmoNudgeForwardMods = m;
                        DimensiumConfig.keyGizmoNudgeForward = k;
                        DimensiumConfig.modsGizmoNudgeForward = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.gizmo_nudge_backward",
                    Dimensium.gizmoNudgeBackward::getKeyCode,
                    () -> Dimensium.gizmoNudgeBackwardMods,
                    (k, m) -> {
                        Dimensium.gizmoNudgeBackward.setKeyCode(k);
                        Dimensium.gizmoNudgeBackwardMods = m;
                        DimensiumConfig.keyGizmoNudgeBackward = k;
                        DimensiumConfig.modsGizmoNudgeBackward = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.gizmo_nudge_right",
                    Dimensium.gizmoNudgeRight::getKeyCode,
                    () -> Dimensium.gizmoNudgeRightMods,
                    (k, m) -> {
                        Dimensium.gizmoNudgeRight.setKeyCode(k);
                        Dimensium.gizmoNudgeRightMods = m;
                        DimensiumConfig.keyGizmoNudgeRight = k;
                        DimensiumConfig.modsGizmoNudgeRight = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.gizmo_nudge_left",
                    Dimensium.gizmoNudgeLeft::getKeyCode,
                    () -> Dimensium.gizmoNudgeLeftMods,
                    (k, m) -> {
                        Dimensium.gizmoNudgeLeft.setKeyCode(k);
                        Dimensium.gizmoNudgeLeftMods = m;
                        DimensiumConfig.keyGizmoNudgeLeft = k;
                        DimensiumConfig.modsGizmoNudgeLeft = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.gizmo_nudge_up",
                    Dimensium.gizmoNudgeUp::getKeyCode,
                    () -> Dimensium.gizmoNudgeUpMods,
                    (k, m) -> {
                        Dimensium.gizmoNudgeUp.setKeyCode(k);
                        Dimensium.gizmoNudgeUpMods = m;
                        DimensiumConfig.keyGizmoNudgeUp = k;
                        DimensiumConfig.modsGizmoNudgeUp = m;
                    }),
            new ActionBind(
                    "dimensium.settings.keybind.gizmo_nudge_down",
                    Dimensium.gizmoNudgeDown::getKeyCode,
                    () -> Dimensium.gizmoNudgeDownMods,
                    (k, m) -> {
                        Dimensium.gizmoNudgeDown.setKeyCode(k);
                        Dimensium.gizmoNudgeDownMods = m;
                        DimensiumConfig.keyGizmoNudgeDown = k;
                        DimensiumConfig.modsGizmoNudgeDown = m;
                    })));
    // @formatter:on
    static {
        for (SidebarAction action : SidebarAction.values()) {
            ACTIONS.add(new ActionBind(action.label, action::key, action::mods, action::bind));
        }
    }

    private int searchMode;
    private boolean fromShortcut;
    private final ImString bindSearch = new ImString(192);

    public void bindTool(Tool tool) {
        if (!Dimensium.toolKeybinds.containsKey(tool)) return;
        openKeybinds();
        bindSearch.set(I18n.format(tool.label));
        fromShortcut = true;
        searchMode = 1;
        capturingTool = tool;
    }

    public void openKeybinds() {
        open();
        selectedCategory = 2;
    }

    public String buttonName(int key, int mods) {
        return key == Keyboard.KEY_NONE
                ? I18n.format("dimensium.menu.view.not_bound")
                : UIUtils.getKeyShortcutName(key, mods)
                        .replace("DECIMAL", "Numpad .")
                        .replace("NUMPADCOMMA", "Numpad ,");
    }

    public String shortcut(String label) {
        for (ActionBind action : ACTIONS) {
            if (action.label.equals(label)) return buttonName(action.getKey(), action.getMods());
        }
        return "";
    }

    public void bindingHint(String label) {
        if (!ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled)) return;
        String keys = shortcut(label);
        if (label.equals(SidebarAction.SHOW_SELECTION.label) && SidebarAction.SHOW_SELECTION.key() == 0)
            keys = "H / Alt+H";
        if (label.equals("dimensium.settings.keybind.erase")) keys += " / X";
        if (label.equals("dimensium.settings.keybind.redo")) keys += " / Ctrl+Shift+Z";
        String hint = I18n.format("dimensium.settings.keybind.hint", keys);
        if (label.equals("dimensium.select.extend")
                || (label.equals("dimensium.op.stack") && !MoveToolState.INSTANCE.active))
            hint += "\n" + I18n.format("dimensium.stack.directions");
        if (label.equals("dimensium.op.stack") && MoveToolState.INSTANCE.active)
            hint += "\n" + I18n.format("dimensium.stack.move");
        if (label.startsWith("dimensium.op.")) hint = I18n.format(label + "_hint") + "\n" + hint;
        ImGui.setTooltip(hint);
        if (!ImGui.isMouseClicked(1)) return;
        for (int i = 0; i < ACTIONS.size(); i++) {
            if (ACTIONS.get(i).label.equals(label)) {
                openKeybinds();
                bindSearch.set(I18n.format(label));
                fromShortcut = true;
                searchMode = 1;
                capturingActionIndex = i;
                return;
            }
        }
    }

    private boolean matchesSearch(String name, String id, int key, int mods) {
        String query = bindSearch.get().trim().toLowerCase(Locale.ROOT);
        boolean byName = name.toLowerCase(Locale.ROOT).contains(query)
                || id.substring(id.lastIndexOf('.') + 1).replace('_', ' ').contains(query);
        String keyName = buttonName(key, mods).toLowerCase(Locale.ROOT);
        boolean byKey =
                query.length() == 1 ? keyName.equals(query) || keyName.endsWith("+" + query) : keyName.contains(query);
        return query.isEmpty() || (searchMode != 2 && byName) || (searchMode != 1 && byKey);
    }

    public void open() {
        open = true;
        pendingOpen = true;
        bindSearch.set("");
        fromShortcut = false;
        searchMode = 0;
        ImGuiManager.INSTANCE.suppressEscapeOnce();
        languages = I18n.languages();
        pendingLanguage.set(Math.max(0, languages.indexOf(DimensiumConfig.editorLanguage)));
        pendingScale[0] = ImGuiManager.INSTANCE.getUIScale();
        pendingKeepEditorOpen.set(DimensiumConfig.keepEditorOpenOnFocusLoss);
        pendingEscapeClose.set(DimensiumConfig.escapeClosesEditor);
        pendingSelectionHistory.set(DimensiumConfig.selectionHistory);
        pendingFastMovementSpeed[0] = DimensiumConfig.fastMovementSpeed;
        pendingGizmoSize[0] = DimensiumConfig.gizmoSize;
        mirrorSize[0] = DimensiumConfig.mirrorSize;
        paletteHistory[0] = DimensiumConfig.paletteHistory;
        thumbnailLimit[0] = Math.min(DimensiumConfig.blueprintPreviewLimit, DimensiumConfig.blueprintPreviewMax);
        pending_exitAtCamera.set(DimensiumConfig.exitAtCamera);
        pending_keepSettings.set(DimensiumConfig.keepSettings);
        pending_commitSelectionDrag.set(DimensiumConfig.commitSelectionDrag);
        pending_clearSelectionShortcut.set(DimensiumConfig.clearSelectionShortcut);
        clearPath.set(DimensiumConfig.clearPathShortcut);
        pending_selectionTransforms.set(DimensiumConfig.selectionTransforms);
        pending_scaleOverridesMotion.set(DimensiumConfig.scaleOverridesMotion);
        pending_zoomToView.set(DimensiumConfig.zoomToView);
        pending_hoveredMod.set(DimensiumConfig.hoveredMod);
        pending_showMirrorPlane.set(DimensiumConfig.showMirrorPlane);
        pending_fitMirrorPlane.set(DimensiumConfig.fitMirrorPlane);
        pFollowCamera.set(DimensiumConfig.followCamera);
        pRememberTool.set(DimensiumConfig.rememberTool);
        pCenterConflict.set(DimensiumConfig.centerConflict);
        pShowPressedKeys.set(DimensiumConfig.showPressedKeys);
        pGizmoNear[0] = DimensiumConfig.gizmoNear;
        pGizmoFar[0] = DimensiumConfig.gizmoFar;
        pGizmoHit[0] = DimensiumConfig.gizmoHit;
        fineNumpadTurns.set(DimensiumConfig.fineNumpadTurns);
        orbitExitsOrtho.set(DimensiumConfig.orbitExitsOrtho);
        orthoNear[0] = DimensiumConfig.orthoNear;
        orthoFar[0] = DimensiumConfig.orthoFar;
        pDirectionalRadius[0] = DimensiumConfig.directionalRadius;
        pStackConfirmRelease.set(DimensiumConfig.stackConfirmRelease);
        pStackPreviewCopies[0] = DimensiumConfig.stackPreviewCopies;
        pStackDelay[0] = DimensiumConfig.stackDelay;
        pBlockCtrlSelect.set(DimensiumConfig.blockCtrlSelect);
        pBlockCtrlSculpt.set(DimensiumConfig.blockCtrlSculpt);
        pPathRadius[0] = DimensiumConfig.pathRadius;
        pHotbarFirst.set(DimensiumConfig.hotbarFirst);
        pPickerColumns[0] = DimensiumConfig.pickerColumns;
        pendingAxis.set(DimensiumConfig.axisConvention);
        pendingShowRotationDelta.set(DimensiumConfig.showRotationDelta);
        pendingSelectOnPaste.set(DimensiumConfig.selectOnPaste);
        pendingCompactSelection.set(DimensiumConfig.compactSelection);
        pendingContrastSelection.set(DimensiumConfig.contrastSelection);
        initialTool = DimensiumEditorMode.initialTool();
        pendingStackAutoApply.set(DimensiumConfig.stackAutoApply);
        pendingReserveMovementKeys.set(DimensiumConfig.reserveMovementKeys);
        pendingUnrestricted = DimensiumConfig.unrestrictedBrushes;
        pendingLimitBrushToSelection.set(DimensiumConfig.limitBrushToSelection);
        pendingWorldScrollSpeed[0] = DimensiumConfig.worldScrollSpeedModifier;
        pendingUiScrollSpeed[0] = DimensiumConfig.uiScrollSpeedModifier;
        pendingRotationSnap[0] = DimensiumConfig.rotationSnapDegrees;
        pendingMovementSpeed[0] = DimensiumConfig.movementSpeedMultiplier;
        pendingOrbitUseCursor.set(DimensiumConfig.orbitUseCursor);
        pendingTooltipDelay[0] = DimensiumConfig.toolDescriptionDelayMs;
        pendingSearchDelay[0] = DimensiumConfig.blockSearchDelayMs;
        pendingBlender.set(DimensiumConfig.blenderNavigation);
        pendingHideEntities.set(DimensiumConfig.hideEditorEntities);
        pendingShapeThreshold[0] = DimensiumConfig.shapeThreshold;
        pendingToolGridColumns[0] = DimensiumConfig.toolGridColumns;
        capturingTool = null;
        capturingActionIndex = -1;
    }

    private void doClose() {
        open = false;
        pendingOpen = false;
        pendingClose = false;
        capturingTool = null;
        capturingActionIndex = -1;
    }

    /** Close from outside ImGui frame — schedules closeCurrentPopup() for next render. */
    public void scheduleClose() {
        if (!open) return;
        pendingClose = true;
        pendingOpen = false;
        capturingTool = null;
        capturingActionIndex = -1;
    }

    public boolean compactSelection() {
        return open ? pendingCompactSelection.get() : DimensiumConfig.compactSelection;
    }

    public float gizmoSize() {
        return open ? pendingGizmoSize[0] : DimensiumConfig.gizmoSize;
    }

    public boolean isOpen() {
        return open && pickingMetals == null;
    }

    public void toggle() {
        if (open) scheduleClose();
        else open();
    }

    /**
     * Called from KeyHandler on key-down while the editor is open.
     * Returns true if the key was consumed by keybind capture.
     */
    public boolean captureKeybind(int key) {
        if (capturingTool == null && capturingActionIndex < 0) return false;
        // Escape cancels capture.
        if (key == Keyboard.KEY_ESCAPE) {
            ImGuiManager.INSTANCE.suppressEscapeOnce();
            capturingTool = null;
            capturingActionIndex = -1;
            return true;
        }
        // Modifier-only keys: wait for the actual key.
        if (isModifierKey(key) || key == Keyboard.KEY_NONE) return true;
        int mods = captureCurrentMods();
        if (pendingReserveMovementKeys.get()
                && mods == 0
                && switch (key) {
                    case Keyboard.KEY_W,
                            Keyboard.KEY_A,
                            Keyboard.KEY_S,
                            Keyboard.KEY_D,
                            Keyboard.KEY_SPACE,
                            Keyboard.KEY_UP,
                            Keyboard.KEY_DOWN,
                            Keyboard.KEY_LEFT,
                            Keyboard.KEY_RIGHT,
                            Keyboard.KEY_PRIOR,
                            Keyboard.KEY_NEXT -> true;
                    default -> false;
                }) {
            StatusBar.INSTANCE.showMessage("dimensium.settings.reserved");
            return true;
        }
        if (capturingTool != null) {
            applyToolKeybind(capturingTool, key, mods);
            capturingTool = null;
        } else {
            ACTIONS.get(capturingActionIndex).apply(key, mods);
            saveConfig();
            capturingActionIndex = -1;
        }
        return true;
    }

    private boolean isModifierKey(int key) {
        return key == Keyboard.KEY_LCONTROL
                || key == Keyboard.KEY_RCONTROL
                || key == Keyboard.KEY_LSHIFT
                || key == Keyboard.KEY_RSHIFT
                || key == Keyboard.KEY_LMENU
                || key == Keyboard.KEY_RMENU
                || key == Keyboard.KEY_LMETA
                || key == Keyboard.KEY_RMETA;
    }

    private int captureCurrentMods() {
        return InputState.currentMods();
    }

    @Desugar
    private record Binding(Tool tool, int action, int key, int mods) {

        Binding current() {
            if (tool != null)
                return new Binding(
                        tool,
                        -1,
                        Dimensium.toolKeybinds.get(tool).getKeyCode(),
                        Dimensium.toolKeybindMods.getOrDefault(tool, 0));
            ActionBind bind = ACTIONS.get(action);
            return new Binding(null, action, bind.getKey(), bind.getMods());
        }
    }

    private void applyBindings(List<Binding> bindings) {
        for (var bind : bindings) {
            if (bind.tool != null) {
                Dimensium.toolKeybinds.get(bind.tool).setKeyCode(bind.key);
                Dimensium.toolKeybindMods.put(bind.tool, bind.mods);
                saveToolKeybindToConfig(bind.tool, bind.key, bind.mods);
            } else ACTIONS.get(bind.action).apply(bind.key, bind.mods);
        }
        KeyBinding.resetKeyBindingArrayAndHash();
    }

    private void resetShown(boolean capturing, String label) {
        List<Binding> before = new ArrayList<>(), keep = new ArrayList<>(), after = new ArrayList<>();
        for (Tool tool : Tool.values()) {
            var old = new Binding(tool, -1, 0, 0).current();
            boolean reset = capturing
                    ? capturingTool == tool
                    : matchesSearch(I18n.format(tool.label), tool.label, old.key, old.mods);
            (reset ? before : keep).add(old);
        }
        for (int i = 0; i < ACTIONS.size(); i++) {
            var old = new Binding(null, i, 0, 0).current();
            var name = ACTIONS.get(i).label;
            boolean reset =
                    capturing ? capturingActionIndex == i : matchesSearch(I18n.format(name), name, old.key, old.mods);
            (reset ? before : keep).add(old);
        }
        if (before.isEmpty()) return;
        DimensiumConfig.defaultBindings();
        for (var bind : before) after.add(bind.current());
        applyBindings(keep);
        saveConfig();
        if (!before.equals(after))
            ClientEditHistory.INSTANCE.recordLocal(label, redo -> {
                applyBindings(redo ? after : before);
                saveConfig();
            });
    }

    private void applyToolKeybind(Tool tool, int key, int mods) {
        Dimensium.toolKeybinds.get(tool).setKeyCode(key);
        Dimensium.toolKeybindMods.put(tool, mods);
        saveToolKeybindToConfig(tool, key, mods);
        saveConfig();
    }

    private void saveToolKeybindToConfig(Tool tool, int key, int mods) {
        switch (tool) {
            case POINTER:
                DimensiumConfig.keyToolPointer = key;
                DimensiumConfig.modsToolPointer = mods;
                break;
            case SELECT:
                DimensiumConfig.keyToolSelect = key;
                DimensiumConfig.modsToolSelect = mods;
                break;
            case MAGIC_SELECT:
                DimensiumConfig.keyToolMagicSelect = key;
                DimensiumConfig.modsToolMagicSelect = mods;
                break;
            case FREEHAND_SELECT:
                DimensiumConfig.keyToolFreehandSelect = key;
                DimensiumConfig.modsToolFreehandSelect = mods;
                break;
            case LASSO_SELECT:
                DimensiumConfig.keyToolLassoSelect = key;
                DimensiumConfig.modsToolLassoSelect = mods;
                break;
            case FREEHAND_DRAW:
                DimensiumConfig.keyToolDraw = key;
                DimensiumConfig.modsToolDraw = mods;
                break;
            case SCULPT_DRAW:
                DimensiumConfig.keyToolSculptDraw = key;
                DimensiumConfig.modsToolSculptDraw = mods;
                break;
            case SHAPE:
                DimensiumConfig.keyToolShape = key;
                DimensiumConfig.modsToolShape = mods;
                break;
            case STAMP:
                DimensiumConfig.keyToolStamp = key;
                DimensiumConfig.modsToolStamp = mods;
                break;
            case FILL:
                DimensiumConfig.keyToolFill = key;
                DimensiumConfig.modsToolFill = mods;
                break;
            case PAINTER:
                DimensiumConfig.keyToolPainter = key;
                DimensiumConfig.modsToolPainter = mods;
                break;
            case NOISE:
                DimensiumConfig.keyToolNoise = key;
                DimensiumConfig.modsToolNoise = mods;
                break;
            case ROCK:
                DimensiumConfig.keyToolRock = key;
                DimensiumConfig.modsToolRock = mods;
                break;
            case GRADIENT:
                DimensiumConfig.keyToolGradient = key;
                DimensiumConfig.modsToolGradient = mods;
                break;
            case SMOOTH:
                DimensiumConfig.keyToolSmooth = key;
                DimensiumConfig.modsToolSmooth = mods;
                break;
            case EXTRUDE:
                DimensiumConfig.keyToolExtrude = key;
                DimensiumConfig.modsToolExtrude = mods;
                break;
            case MOVE:
                DimensiumConfig.keyToolMove = key;
                DimensiumConfig.modsToolMove = mods;
                break;
            case PATH:
                DimensiumConfig.keyToolPath = key;
                DimensiumConfig.modsToolPath = mods;
                break;
            case ELEVATION:
                DimensiumConfig.keyToolElevation = key;
                DimensiumConfig.modsToolElevation = mods;
                break;
            case DISTORT:
                DimensiumConfig.keyToolDistort = key;
                DimensiumConfig.modsToolDistort = mods;
                break;
            case WELD:
                DimensiumConfig.keyToolWeld = key;
                DimensiumConfig.modsToolWeld = mods;
                break;
            case MELT:
                DimensiumConfig.keyToolMelt = key;
                DimensiumConfig.modsToolMelt = mods;
                break;
            case ROUGHEN:
                DimensiumConfig.keyToolRoughen = key;
                DimensiumConfig.modsToolRoughen = mods;
                break;
            case SHATTER:
                DimensiumConfig.keyToolShatter = key;
                DimensiumConfig.modsToolShatter = mods;
                break;
            case RULER:
                DimensiumConfig.keyToolRuler = key;
                DimensiumConfig.modsToolRuler = mods;
                break;
            case MODIFY:
                DimensiumConfig.keyToolModify = key;
                DimensiumConfig.modsToolModify = mods;
                break;
            case MODELLING:
                DimensiumConfig.keyToolModelling = key;
                DimensiumConfig.modsToolModelling = mods;
                break;
            default:
                break;
        }
    }

    private void saveConfig() {
        try {
            ConfigurationManager.save(DimensiumConfig.class);
        } catch (Exception e) {
            Dimensium.logger.warn("Failed to save editor config", e);
        }
    }

    private java.util.Set<String> pickingMetals;
    private String debugGenerator;
    private boolean generatorChecked;

    private void renderMetallicBlocks() {
        if (!ImGui.treeNode(I18n.format("dimensium.settings.metallic"))) return;
        var values = MetallicBlocks.entries();
        ImGui.textWrapped(I18n.format("dimensium.settings.metallicHint"));
        if (ImGui.button(I18n.format("dimensium.settings.metalPreset"))) {
            MetallicBlocks.addPresets(values);
            DimensiumConfig.metallicBlocks = String.join(",", values);
            saveConfig();
        }
        if (ImGui.button(I18n.format("dimensium.settings.addMetals"))) {
            pickingMetals = values;
            OverlayRenderer.picker.openPalette(stack -> MetallicBlocks.add(values, stack));
        }
        if (!values.isEmpty()) {
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.library.export") + "##metals")) {
                try {
                    StatusBar.INSTANCE.showMessage("dimensium.settings.metalsSaved", MetallicBlocks.export(values));
                } catch (java.io.IOException ex) {
                    Dimensium.logger.warn("Cannot export metallic blocks", ex);
                    StatusBar.INSTANCE.showMessage("dimensium.obj.failed");
                }
            }
            for (String entry : values) {
                if (ImGui.smallButton("X##metal_" + entry)) {
                    values.remove(entry);
                    DimensiumConfig.metallicBlocks = String.join(",", values);
                    saveConfig();
                    break;
                }
                ImGui.sameLine();
                ImGui.textUnformatted(entry);
            }
        }
        ImGui.treePop();
    }

    private long nextLanguageScan;
    private static final String POPUP_ID = "settings_modal";

    public void renderImGui() {
        // The picker owns its own modal and can temporarily return to the world for eyedropper input.
        if (pickingMetals != null) {
            if (OverlayRenderer.picker.isOpen()) return;
            String updated = String.join(",", pickingMetals);
            pickingMetals = null;
            if (!updated.equals(DimensiumConfig.metallicBlocks)) {
                DimensiumConfig.metallicBlocks = updated;
                saveConfig();
            }
            if (pendingClose) {
                doClose();
                return;
            }
            pendingOpen = true;
        }
        if (pendingOpen) {
            ImGui.openPopup(POPUP_ID);
            pendingOpen = false;
        }

        if (!open && !pendingClose) return;

        float scale = ImGuiManager.INSTANCE.getUIScale();
        float modalW = 600f * scale;
        float modalH = 400f * scale;
        float vpW = ImGui.getIO().getDisplaySizeX();
        float vpH = ImGui.getIO().getDisplaySizeY();
        ImGui.setNextWindowPos(vpW * .5f, vpH * .5f, imgui.flag.ImGuiCond.Appearing, .5f, .5f);
        ImGui.setNextWindowSize(modalW, modalH, imgui.flag.ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSizeConstraints(Math.min(440 * scale, vpW), Math.min(280 * scale, vpH), vpW, vpH);

        ImBoolean pOpen = new ImBoolean(!pendingClose);
        if (ImGui.beginPopupModal(
                I18n.format("dimensium.settings.title") + "###" + POPUP_ID,
                pOpen,
                ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse)) {
            modalW = ImGui.getWindowWidth();

            if (ImGui.isKeyPressed(ImGuiKey.Escape)) {
                doClose();
                ImGui.closeCurrentPopup();
                ImGui.endPopup();
                return;
            }

            float sidebarW = 140f * scale;
            float contentW = Math.max(
                    1f,
                    ImGui.getContentRegionAvailX() - sidebarW - ImGui.getStyle().getItemSpacingX());
            float bottomBarH = ImGui.getFrameHeight() + 8f;
            float separatorH = 1f + ImGui.getStyle().getItemSpacingY() * 2f;
            float innerH = ImGui.getContentRegionAvailY() - bottomBarH - separatorH;

            // ── Left: category list ───────────────────────────────────────────
            ImGui.beginChild("##settings_cats", sidebarW, innerH, true);
            String[] categories = {
                I18n.format("dimensium.settings.category.general"),
                I18n.format("dimensium.settings.category.navigation"),
                I18n.format("dimensium.settings.category.keybinds"),
                I18n.format("dimensium.settings.category.tools"),
            };
            for (int i : new int[] {0, 3, 1, 2}) {
                if (ImGui.selectable(categories[i] + "##cat_" + i, selectedCategory == i)) {
                    selectedCategory = i;
                    capturingTool = null;
                    capturingActionIndex = -1;
                }
            }
            ImGui.endChild();

            ImGui.sameLine();

            // ── Right: settings panel ─────────────────────────────────────────
            ImGui.beginChild("##settings_content", contentW, innerH, false);
            if (selectedCategory == 0) {
                renderGeneralSettings(contentW);
            } else if (selectedCategory == 1) {
                renderNavigationSettings(contentW);
            } else if (selectedCategory == 2) {
                renderKeybindSettings(contentW);
            } else renderTools();
            ImGui.endChild();

            // ── Bottom bar — pinned to bottom ─────────────────────────────────
            ImGui.setCursorPosY(
                    ImGui.getWindowHeight() - bottomBarH - ImGui.getStyle().getWindowPaddingY());
            ImGui.separator();
            float applyW =
                    Math.max(80f * scale, ImGui.calcTextSizeX(I18n.format("dimensium.settings.apply")) + 16f * scale);
            float closeW =
                    Math.max(70f * scale, ImGui.calcTextSizeX(I18n.format("dimensium.settings.close")) + 16f * scale);
            float gap = 6f * scale;
            boolean hasChanges = thumbnailLimit[0] != DimensiumConfig.blueprintPreviewLimit
                    || mirrorSize[0] != DimensiumConfig.mirrorSize
                    || paletteHistory[0] != DimensiumConfig.paletteHistory
                    || pending_exitAtCamera.get() != DimensiumConfig.exitAtCamera
                    || pending_keepSettings.get() != DimensiumConfig.keepSettings
                    || pending_commitSelectionDrag.get() != DimensiumConfig.commitSelectionDrag
                    || clearPath.get() != DimensiumConfig.clearPathShortcut
                    || pending_clearSelectionShortcut.get() != DimensiumConfig.clearSelectionShortcut
                    || pending_selectionTransforms.get() != DimensiumConfig.selectionTransforms
                    || pending_scaleOverridesMotion.get() != DimensiumConfig.scaleOverridesMotion
                    || pending_zoomToView.get() != DimensiumConfig.zoomToView
                    || pending_hoveredMod.get() != DimensiumConfig.hoveredMod
                    || pending_showMirrorPlane.get() != DimensiumConfig.showMirrorPlane
                    || pending_fitMirrorPlane.get() != DimensiumConfig.fitMirrorPlane
                    || pFollowCamera.get() != DimensiumConfig.followCamera
                    || pRememberTool.get() != DimensiumConfig.rememberTool
                    || pCenterConflict.get() != DimensiumConfig.centerConflict
                    || pShowPressedKeys.get() != DimensiumConfig.showPressedKeys
                    || pGizmoNear[0] != DimensiumConfig.gizmoNear
                    || pGizmoFar[0] != DimensiumConfig.gizmoFar
                    || pGizmoHit[0] != DimensiumConfig.gizmoHit
                    || pDirectionalRadius[0] != DimensiumConfig.directionalRadius
                    || pStackConfirmRelease.get() != DimensiumConfig.stackConfirmRelease
                    || pStackPreviewCopies[0] != DimensiumConfig.stackPreviewCopies
                    || pStackDelay[0] != DimensiumConfig.stackDelay
                    || pBlockCtrlSelect.get() != DimensiumConfig.blockCtrlSelect
                    || pBlockCtrlSculpt.get() != DimensiumConfig.blockCtrlSculpt
                    || pPathRadius[0] != DimensiumConfig.pathRadius
                    || pHotbarFirst.get() != DimensiumConfig.hotbarFirst
                    || pPickerColumns[0] != DimensiumConfig.pickerColumns
                    || pendingAxis.get() != DimensiumConfig.axisConvention
                    || !languages.get(pendingLanguage.get()).equals(DimensiumConfig.editorLanguage)
                    || pendingScale[0] != ImGuiManager.INSTANCE.getUIScale()
                    || pendingWorldScrollSpeed[0] != DimensiumConfig.worldScrollSpeedModifier
                    || pendingUiScrollSpeed[0] != DimensiumConfig.uiScrollSpeedModifier
                    || pendingRotationSnap[0] != DimensiumConfig.rotationSnapDegrees
                    || pendingMovementSpeed[0] != DimensiumConfig.movementSpeedMultiplier
                    || pendingTooltipDelay[0] != DimensiumConfig.toolDescriptionDelayMs
                    || pendingSearchDelay[0] != DimensiumConfig.blockSearchDelayMs
                    || pendingEscapeClose.get() != DimensiumConfig.escapeClosesEditor
                    || pendingSelectionHistory.get() != DimensiumConfig.selectionHistory
                    || pendingFastMovementSpeed[0] != DimensiumConfig.fastMovementSpeed
                    || pendingGizmoSize[0] != DimensiumConfig.gizmoSize
                    || pendingShowRotationDelta.get() != DimensiumConfig.showRotationDelta
                    || pendingSelectOnPaste.get() != DimensiumConfig.selectOnPaste
                    || pendingCompactSelection.get() != DimensiumConfig.compactSelection
                    || pendingContrastSelection.get() != DimensiumConfig.contrastSelection
                    || initialTool != DimensiumEditorMode.initialTool()
                    || pendingStackAutoApply.get() != DimensiumConfig.stackAutoApply
                    || pendingReserveMovementKeys.get() != DimensiumConfig.reserveMovementKeys
                    || !pendingUnrestricted.equals(DimensiumConfig.unrestrictedBrushes)
                    || pendingLimitBrushToSelection.get() != DimensiumConfig.limitBrushToSelection
                    || pendingBlender.get() != DimensiumConfig.blenderNavigation
                    || pendingHideEntities.get() != DimensiumConfig.hideEditorEntities
                    || pendingOrbitUseCursor.get() != DimensiumConfig.orbitUseCursor
                    || pendingShapeThreshold[0] != DimensiumConfig.shapeThreshold
                    || pendingToolGridColumns[0] != DimensiumConfig.toolGridColumns;
            ImGui.setCursorPosX(modalW - applyW - closeW - gap - 16f * scale);
            if (hasChanges) {
                ImGui.pushStyleColor(ImGuiCol.Button, 0.18f, 0.42f, 0.90f, 1.00f);
                ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.26f, 0.52f, 1.00f, 1.00f);
                ImGui.pushStyleColor(ImGuiCol.ButtonActive, 0.14f, 0.34f, 0.76f, 1.00f);
            }
            if (ImGui.button(I18n.format("dimensium.settings.apply") + "##settings_apply", applyW, 0)) {
                ImGuiManager.INSTANCE.setUIScale(pendingScale[0]);
                DimensiumConfig.setWorldScrollSpeedModifier(pendingWorldScrollSpeed[0]);
                DimensiumConfig.setUiScrollSpeedModifier(pendingUiScrollSpeed[0]);
                DimensiumConfig.setRotationSnapDegrees(pendingRotationSnap[0]);
                DimensiumConfig.setMovementSpeedMultiplier(pendingMovementSpeed[0]);
                DimensiumConfig.toolDescriptionDelayMs = Math.max(0, Math.min(2000, pendingTooltipDelay[0]));
                DimensiumConfig.blockSearchDelayMs = Math.max(0, Math.min(1000, pendingSearchDelay[0]));
                DimensiumConfig.blenderNavigation = pendingBlender.get();
                if (DimensiumConfig.selectionHistory && !pendingSelectionHistory.get())
                    ClientEditHistory.INSTANCE.forgetSelections();
                DimensiumConfig.selectionHistory = pendingSelectionHistory.get();
                DimensiumConfig.fastMovementSpeed = pendingFastMovementSpeed[0];
                DimensiumConfig.editorLanguage = languages.get(pendingLanguage.get());
                DimensiumConfig.gizmoSize = pendingGizmoSize[0];
                DimensiumConfig.mirrorSize = mirrorSize[0];
                DimensiumConfig.paletteHistory = paletteHistory[0];
                DimensiumConfig.blueprintPreviewLimit = thumbnailLimit[0];
                DimensiumConfig.gizmoNear = pGizmoNear[0];
                DimensiumConfig.gizmoFar = pGizmoFar[0];
                DimensiumConfig.gizmoHit = pGizmoHit[0];
                DimensiumConfig.directionalRadius = pDirectionalRadius[0];
                DimensiumConfig.stackPreviewCopies = pStackPreviewCopies[0];
                DimensiumConfig.stackDelay = pStackDelay[0];
                DimensiumConfig.pathRadius = pPathRadius[0];
                DimensiumConfig.pickerColumns = pPickerColumns[0];
                DimensiumConfig.axisConvention = pendingAxis.get();
                ViewState.INSTANCE.showKeyPresses = DimensiumConfig.showPressedKeys;
                DimensiumConfig.defaultTool = initialTool.name();
                DimensiumConfig.limitBrushToSelection = pendingLimitBrushToSelection.get();
                DimensiumConfig.unrestrictedBrushes = pendingUnrestricted;
                DimensiumConfig.setOrbitUseCursor(pendingOrbitUseCursor.get());
                DimensiumConfig.setShapeThreshold(pendingShapeThreshold[0]);
                DimensiumConfig.setToolGridColumns(pendingToolGridColumns[0]);
                saveConfig();
                if (!DimensiumConfig.keepSettings) {
                    doClose();
                    ImGui.closeCurrentPopup();
                }
            }
            if (hasChanges) ImGui.popStyleColor(3);
            ImGui.sameLine(0, gap);
            if (ImGui.button(I18n.format("dimensium.settings.close") + "##settings_close", closeW, 0)) {
                doClose();
                ImGui.closeCurrentPopup();
            }

            if (pickingMetals != null) ImGui.closeCurrentPopup();
            ImGui.endPopup();
        }

        if (!pOpen.get()) {
            doClose();
        }
    }

    private String transferResult;

    private void renderGeneralSettings(float width) {
        if (ImGui.beginCombo(I18n.format("dimensium.settings.general.initial"), I18n.format(initialTool.label))) {
            for (Tool t : Tool.values()) if (ImGui.selectable(I18n.format(t.label), t == initialTool)) initialTool = t;
            ImGui.endCombo();
        }
        live("dimensium.settings.exitAtCamera", pending_exitAtCamera, value -> DimensiumConfig.exitAtCamera = value);
        live("dimensium.settings.keepSettings", pending_keepSettings, value -> DimensiumConfig.keepSettings = value);
        live("dimensium.settings.followCamera", pFollowCamera, value -> DimensiumConfig.followCamera = value);
        live("dimensium.settings.rememberTool", pRememberTool, value -> DimensiumConfig.rememberTool = value);
        live("dimensium.settings.centerConflict", pCenterConflict, value -> DimensiumConfig.centerConflict = value);
        live(
                "dimensium.settings.showPressedKeys",
                pShowPressedKeys,
                value -> ViewState.INSTANCE.showKeyPresses = DimensiumConfig.showPressedKeys = value);

        if (ImGui.checkbox(I18n.format("dimensium.settings.hideScreenshot"), DimensiumConfig.hideOnScreenshot)) {
            DimensiumConfig.hideOnScreenshot = !DimensiumConfig.hideOnScreenshot;
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.rmbPaste"), DimensiumConfig.rmbConfirmPaste)) {
            DimensiumConfig.rmbConfirmPaste = !DimensiumConfig.rmbConfirmPaste;
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.toggleOperator"), DimensiumConfig.cancelOperatorShortcut)) {
            DimensiumConfig.cancelOperatorShortcut = !DimensiumConfig.cancelOperatorShortcut;
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.chainOperators"), DimensiumConfig.chainOperators)) {
            DimensiumConfig.chainOperators = !DimensiumConfig.chainOperators;
            saveConfig();
        }
        if (DimensiumConfig.chainOperators
                && ImGui.checkbox(I18n.format("dimensium.settings.chainWorld"), DimensiumConfig.chainBlockOperators)) {
            DimensiumConfig.chainBlockOperators = !DimensiumConfig.chainBlockOperators;
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.forceErase"), DimensiumConfig.forceErase)) {
            DimensiumConfig.forceErase = !DimensiumConfig.forceErase;
            updatePartialDefaults();
            saveConfig();
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.settings.forceErase.hint"));
        if (ImGui.checkbox(I18n.format("dimensium.settings.partialBlueprints"), DimensiumConfig.partialBlueprints)) {
            DimensiumConfig.partialBlueprints = !DimensiumConfig.partialBlueprints;
            updatePartialDefaults();
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.immediatePreviews"), DimensiumConfig.immediatePreviews)) {
            DimensiumConfig.immediatePreviews = !DimensiumConfig.immediatePreviews;
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.viewportWarnings"), DimensiumConfig.viewportWarnings)) {
            DimensiumConfig.viewportWarnings = !DimensiumConfig.viewportWarnings;
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.stickyWarnings"), DimensiumConfig.stickyWarnings)) {
            DimensiumConfig.stickyWarnings = !DimensiumConfig.stickyWarnings;
            saveConfig();
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.settings.stickyWarnings.hint"));
        float[] seconds = {DimensiumConfig.statusSeconds};
        if (EditorSlider.sliderFloat(I18n.format("dimensium.settings.statusSeconds"), seconds, .5f, 30f, "%.1f")) {
            DimensiumConfig.statusSeconds = seconds[0];
            saveConfig();
        }
        if (ImGui.checkbox(I18n.format("dimensium.settings.enableMiEx"), DimensiumConfig.enableMiEx)) {
            DimensiumConfig.enableMiEx = !DimensiumConfig.enableMiEx;
            saveConfig();
        }
        if (DimensiumConfig.enableMiEx
                && ImGui.checkbox(I18n.format("dimensium.settings.miexIncludeObj"), DimensiumConfig.miexIncludeObj)) {
            DimensiumConfig.miexIncludeObj = !DimensiumConfig.miexIncludeObj;
            saveConfig();
        }
        if (pShowPressedKeys.get()) {
            String[] corners = {
                I18n.format("dimensium.keys.br"),
                I18n.format("dimensium.keys.bl"),
                I18n.format("dimensium.keys.tr"),
                I18n.format("dimensium.keys.tl")
            };
            ImInt corner = new ImInt(DimensiumConfig.keyPressCorner);
            if (ImGui.combo(I18n.format("dimensium.keys.corner"), corner, corners)) {
                DimensiumConfig.keyPressCorner = corner.get();
                saveConfig();
            }
        }
        live(
                "dimensium.settings.general.escape_close",
                pendingEscapeClose,
                value -> DimensiumConfig.escapeClosesEditor = value);
        live("dimensium.settings.general.selectionHistory", pendingSelectionHistory, value -> {
            if (!value) ClientEditHistory.INSTANCE.forgetSelections();
            DimensiumConfig.selectionHistory = value;
        });
        live(
                "dimensium.settings.general.contrastSelection",
                pendingContrastSelection,
                value -> DimensiumConfig.contrastSelection = value);
        live(
                "dimensium.settings.general.compactSelection",
                pendingCompactSelection,
                value -> DimensiumConfig.compactSelection = value);
        help("compact");
        live(
                "dimensium.settings.general.selectOnPaste",
                pendingSelectOnPaste,
                value -> DimensiumConfig.selectOnPaste = value);
        live(
                "dimensium.settings.general.showRotationDelta",
                pendingShowRotationDelta,
                value -> DimensiumConfig.showRotationDelta = value);
        live(
                "dimensium.settings.general.reserveMovementKeys",
                pendingReserveMovementKeys,
                value -> DimensiumConfig.reserveMovementKeys = value);
        // A focus change can close this dialog before Apply is clicked.
        if (ImGui.checkbox(I18n.format("dimensium.settings.general.keep_editor_open"), pendingKeepEditorOpen)) {
            DimensiumConfig.keepEditorOpenOnFocusLoss = pendingKeepEditorOpen.get();
            saveConfig();
        }
        live(
                "dimensium.settings.general.hide_entities",
                pendingHideEntities,
                value -> DimensiumConfig.hideEditorEntities = value);
        ImGui.spacing();

        ImGui.text(I18n.format("dimensium.settings.general.ui_scale"));
        ImGui.setNextItemWidth(width - 4f);
        EditorSlider.sliderFloat("##ui_scale_slider", pendingScale, 0.5f, 3.0f, "%.2f");

        ImGui.spacing();
        ImGui.text(I18n.format("dimensium.settings.general.ui_scroll_speed"));
        ImGui.setNextItemWidth(width - 4f);
        EditorSlider.sliderFloat("##ui_scroll_speed_slider", pendingUiScrollSpeed, 0.1f, 10.0f, "%.1f");

        ImGui.spacing();
        ImGui.text(I18n.format("dimensium.settings.general.rotation_snap"));
        ImGui.setNextItemWidth(width - 4f);
        EditorSlider.sliderFloat("##rotation_snap_slider", pendingRotationSnap, 0.0f, 45.0f, "%.1f°");

        ImGui.spacing();
        ImGui.text(I18n.format("dimensium.settings.general.shape_threshold"));
        ImGui.setNextItemWidth(width - 4f);
        EditorSlider.sliderFloat("##shape_threshold_slider", pendingShapeThreshold, 0.0f, 1.0f, "%.2f");

        ImGui.spacing();
        ImGui.text(I18n.format("dimensium.settings.general.tool_grid_columns"));
        ImGui.setNextItemWidth(width - 4f);
        EditorSlider.sliderInt(
                "##tool_grid_columns_slider", pendingToolGridColumns, 3, DimensiumConfig.toolGridColumnsMax, "%d");

        ImGui.spacing();
        ImGui.text(I18n.format("dimensium.settings.general.tooltip_delay"));
        EditorSlider.sliderInt("##tooltip_delay", pendingTooltipDelay, 0, 2000, "%d ms");
        ImGui.textWrapped(I18n.format("dimensium.settings.general.search_delay"));
        EditorSlider.sliderInt("##search_delay", pendingSearchDelay, 0, 1000, "%d ms");
        ImGui.separator();
        if (github.thehighcruw.dimensium.editor.window.imgui.EditorThemes.settings()) saveConfig();
        if (ImGui.collapsingHeader(I18n.format("dimensium.layout.share"))) {
            if (ImGui.button(I18n.format("dimensium.library.export")))
                transferResult = LayoutPresetRegistry.INSTANCE.transfer(false)
                        ? "dimensium.library.done"
                        : "dimensium.library.failed";
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.library.import")))
                transferResult = LayoutPresetRegistry.INSTANCE.transfer(true)
                        ? "dimensium.library.imported"
                        : "dimensium.library.failed";
            ImGui.textDisabled(".minecraft/dimensium/presets/{import,export}/*.ini");
            ImGui.sameLine();
            if (ImGui.smallButton(I18n.format("dimensium.palette.open_dir") + "##presets"))
                EditorFiles.openLocal("dimensium/presets", true);
            if (transferResult != null) ImGui.textWrapped(I18n.format(transferResult));
        }
        ImGui.separator();
        if (System.nanoTime() >= nextLanguageScan) {
            nextLanguageScan = System.nanoTime() + 2_000_000_000L;
            String selected = languages.get(pendingLanguage.get());
            languages = I18n.languages();
            pendingLanguage.set(Math.max(0, languages.indexOf(selected)));
        }
        String[] names = languages.toArray(new String[0]);
        for (int i = 0; i < names.length; i++)
            names[i] = switch (names[i]) {
                case "" -> I18n.format("dimensium.language.game");
                case "en_US" -> "English";
                case "ru_RU" -> "Русский";
                default -> names[i];
            };
        ImGui.combo(I18n.format("dimensium.language"), pendingLanguage, names);
        ImGui.textDisabled(".minecraft/config/dimensium/lang/*.lang");
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.palette.open_dir") + "##language"))
            EditorFiles.openLocal("config/dimensium/lang", true);
        ImGui.separator();
        if (ImGui.button(I18n.format("dimensium.menu.window.reset_layout"))) {
            LayoutPresetRegistry.INSTANCE.clearActive();
            LayoutPresetRegistry.INSTANCE.resetToDefaults();
            OverlayRenderer.requestResetLayout();
        }
    }

    private void live(String key, ImBoolean toggle, java.util.function.Consumer<Boolean> apply) {
        if (ImGui.checkbox(I18n.format(key), toggle)) {
            apply.accept(toggle.get());
            saveConfig();
        }
    }

    private void help(String key) {
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.settings." + key + ".hint"));
    }

    private final ImString toolSearch = new ImString(192);
    private String toolQuery = "";

    private boolean matchesTool(String key) {
        return I18n.format(key).toLowerCase(Locale.ROOT).contains(toolQuery);
    }

    private boolean toolSection(String title, String... settings) {
        if (!toolQuery.isEmpty()) {
            boolean match = matchesTool(title);
            for (String option : settings)
                if (matchesTool(option)) {
                    match = true;
                    break;
                }
            if (!match && title.equals("dimensium.settings.general.limitBrushToSelection")) {
                for (var tool : BrushLimits.TOOLS)
                    if (matchesTool(tool.label)) {
                        match = true;
                        break;
                    }
            }
            if (!match) return false;
            ImGui.textColored(.55f, .79f, 1f, 1f, I18n.format(title));
            return true;
        }
        return ImGui.collapsingHeader(I18n.format(title));
    }

    private void renderTools() {
        ImGui.setNextItemWidth(-1);
        if (ImGui.inputTextWithHint("##findToolSettings", I18n.format("dimensium.settings.search_tools"), toolSearch)) {
            toolQuery = toolSearch.get().trim().toLowerCase(Locale.ROOT);
            ImGuiManager.INSTANCE.requestGlyphs(toolSearch.get());
        }
        ImGui.textDisabled(I18n.format("dimensium.settings.shared"));
        if (toolSection("dimensium.settings.multipleBlueprints", "dimensium.settings.miniatures")) {
            BlueprintBrowserPopup.miniatureSetting();
        }
        if (toolSection(
                "dimensium.settings.transforms",
                "dimensium.settings.selectionTransforms",
                "dimensium.settings.scaleOverridesMotion",
                "dimensium.move.box",
                "dimensium.move.handles",
                "dimensium.settings.approximateTiles",
                "dimensium.settings.recoverTileArchives",
                "dimensium.settings.extraDecorations",
                "dimensium.settings.trustedTileNbt")) {
            live(
                    "dimensium.settings.selectionTransforms",
                    pending_selectionTransforms,
                    value -> DimensiumConfig.selectionTransforms = value);
            help("selectionTransforms");
            live(
                    "dimensium.settings.scaleOverridesMotion",
                    pending_scaleOverridesMotion,
                    value -> DimensiumConfig.scaleOverridesMotion = value);
            if (ImGui.checkbox(I18n.format("dimensium.move.box"), DimensiumConfig.moveBox)) {
                DimensiumConfig.moveBox = !DimensiumConfig.moveBox;
                saveConfig();
            }
            if (ImGui.checkbox(I18n.format("dimensium.move.handles"), DimensiumConfig.keepTransformHandles)) {
                DimensiumConfig.keepTransformHandles = !DimensiumConfig.keepTransformHandles;
                saveConfig();
            }
            if (ImGui.checkbox(I18n.format("dimensium.settings.approximateTiles"), DimensiumConfig.approximateTiles)) {
                DimensiumConfig.approximateTiles = !DimensiumConfig.approximateTiles;
                saveConfig();
            }
            help("approximateTiles");
            if (ImGui.checkbox(
                    I18n.format("dimensium.settings.recoverTileArchives"), DimensiumConfig.recoverTileArchives)) {
                DimensiumConfig.recoverTileArchives = !DimensiumConfig.recoverTileArchives;
                saveConfig();
            }
            help("recoverTileArchives");
            if (ImGui.checkbox(I18n.format("dimensium.settings.extraDecorations"), DimensiumConfig.extraDecorations)) {
                DimensiumConfig.extraDecorations = !DimensiumConfig.extraDecorations;
                saveConfig();
            }
            help("extraDecorations");
            if (ImGui.checkbox(I18n.format("dimensium.settings.trustedTileNbt"), DimensiumConfig.trustedTileNbt)) {
                DimensiumConfig.trustedTileNbt = !DimensiumConfig.trustedTileNbt;
                saveConfig();
            }
            help("trustedTileNbt");
            if (!generatorChecked) {
                debugGenerator = DebugGenerator.entry();
                generatorChecked = true;
            }
            if (debugGenerator != null) {
                if (DimensiumConfig.trustedTileNbt
                        && net.minecraft.client.Minecraft.getMinecraft().isSingleplayer()
                        && ImGui.checkbox(
                                I18n.format("dimensium.settings.debugGenerator"),
                                DebugGenerator.enabled(debugGenerator))) {
                    DebugGenerator.toggle(debugGenerator);
                    saveConfig();
                }
                ImGui.textWrapped(I18n.format("dimensium.settings.debugHelp", debugGenerator));
            }
        }
        if (toolSection(
                "dimensium.mirror.origin",
                "dimensium.settings.showMirrorPlane",
                "dimensium.settings.fitMirrorPlane",
                "dimensium.settings.mirrorSize")) {
            live(
                    "dimensium.settings.showMirrorPlane",
                    pending_showMirrorPlane,
                    value -> DimensiumConfig.showMirrorPlane = value);
            live(
                    "dimensium.settings.fitMirrorPlane",
                    pending_fitMirrorPlane,
                    value -> DimensiumConfig.fitMirrorPlane = value);
            if (!pending_fitMirrorPlane.get())
                if (EditorSlider.sliderInt(I18n.format("dimensium.settings.mirrorSize"), mirrorSize, 1, 100, "%d"))
                    DimensiumConfig.mirrorSize = mirrorSize[0];
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
        }
        if (toolSection("dimensium.settings.general.limitBrushToSelection")) {
            if (ImGui.checkbox(
                    I18n.format("dimensium.settings.general.limitBrushToSelection") + "##all",
                    pendingLimitBrushToSelection)) {
                DimensiumConfig.limitBrushToSelection = pendingLimitBrushToSelection.get();
                saveConfig();
            }
            ImGui.beginDisabled(!pendingLimitBrushToSelection.get());
            for (Tool t : BrushLimits.TOOLS) {
                if (ImGui.checkbox(
                        I18n.format(t.label) + "##restrict" + t.name(),
                        !BrushLimits.disabled(pendingUnrestricted, t))) {
                    pendingUnrestricted = BrushLimits.toggle(pendingUnrestricted, t);
                    DimensiumConfig.unrestrictedBrushes = pendingUnrestricted;
                    saveConfig();
                }
            }
            ImGui.endDisabled();
        }
        if (toolSection(
                "dimensium.settings.viewport",
                "dimensium.settings.arrowsFaceCamera",
                "dimensium.settings.general.gizmoSize",
                "dimensium.settings.gizmoNear",
                "dimensium.settings.gizmoFar",
                "dimensium.settings.gizmoHit",
                "dimensium.settings.hoveredMod")) {
            if (ImGui.checkbox(I18n.format("dimensium.settings.arrowsFaceCamera"), DimensiumConfig.arrowsFaceCamera)) {
                DimensiumConfig.arrowsFaceCamera = !DimensiumConfig.arrowsFaceCamera;
                saveConfig();
            }
            ImGui.text(I18n.format("dimensium.settings.general.gizmoSize"));
            if (EditorSlider.sliderFloat("##gizmoSize", pendingGizmoSize, .5f, 5f, "%.2fx"))
                DimensiumConfig.gizmoSize = pendingGizmoSize[0];
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
            ImGui.text(I18n.format("dimensium.settings.gizmoNear"));
            if (EditorSlider.sliderFloat("##gizmoNear", pGizmoNear, 0.1f, 5f, "%.2f"))
                DimensiumConfig.gizmoNear = pGizmoNear[0];
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
            ImGui.text(I18n.format("dimensium.settings.gizmoFar"));
            if (EditorSlider.sliderFloat("##gizmoFar", pGizmoFar, 0.1f, 5f, "%.2f"))
                DimensiumConfig.gizmoFar = pGizmoFar[0];
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
            ImGui.text(I18n.format("dimensium.settings.gizmoHit"));
            if (EditorSlider.sliderFloat("##gizmoHit", pGizmoHit, 1f, 5f, "%.2f"))
                DimensiumConfig.gizmoHit = pGizmoHit[0];
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
            live("dimensium.settings.hoveredMod", pending_hoveredMod, value -> DimensiumConfig.hoveredMod = value);
        }
        ImGui.separator();
        ImGui.textDisabled(I18n.format("dimensium.settings.category.tools"));
        if (toolSection(
                "dimensium.settings.stack",
                "dimensium.settings.stackConfirmRelease",
                "dimensium.settings.stackPreviewCopies",
                "dimensium.settings.stackDelay",
                "dimensium.settings.general.stackAutoApply")) {
            live(
                    "dimensium.settings.stackConfirmRelease",
                    pStackConfirmRelease,
                    value -> DimensiumConfig.stackConfirmRelease = value);
            ImGui.text(I18n.format("dimensium.settings.stackPreviewCopies"));
            EditorSlider.sliderInt("##stackPreviewCopies", pStackPreviewCopies, 1, 1024, "%d");
            ImGui.text(I18n.format("dimensium.settings.stackDelay"));
            EditorSlider.sliderFloat("##stackDelay", pStackDelay, 0.1f, 5f, "%.2f");
            live(
                    "dimensium.settings.general.stackAutoApply",
                    pendingStackAutoApply,
                    value -> DimensiumConfig.stackAutoApply = value);
        }
        if (toolSection(
                "dimensium.settings.select",
                "dimensium.settings.blockCtrlSelect",
                "dimensium.settings.general.autoConfirmBox",
                "dimensium.settings.general.editBoxOnRelease",
                "dimensium.box.post",
                "dimensium.settings.commitSelectionDrag",
                "dimensium.settings.clearSelectionShortcut")) {
            live(
                    "dimensium.settings.blockCtrlSelect",
                    pBlockCtrlSelect,
                    value -> DimensiumConfig.blockCtrlSelect = value);
            help("blockCtrlSelect");
            BoxSelectSection.drawReleaseOptions();
            ImGui.beginDisabled(!DimensiumConfig.editBoxOnRelease || !DimensiumConfig.autoConfirmBox);
            if (ImGui.checkbox(I18n.format("dimensium.box.post"), DimensiumConfig.postTypeSelectionEditing)) {
                DimensiumConfig.postTypeSelectionEditing = !DimensiumConfig.postTypeSelectionEditing;
                saveConfig();
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.box.post_hint"));
            ImGui.endDisabled();
            live(
                    "dimensium.settings.commitSelectionDrag",
                    pending_commitSelectionDrag,
                    value -> DimensiumConfig.commitSelectionDrag = value);
            live(
                    "dimensium.settings.clearSelectionShortcut",
                    pending_clearSelectionShortcut,
                    value -> DimensiumConfig.clearSelectionShortcut = value);
        }
        if (toolSection("dimensium.tool.freehand_select", "dimensium.settings.groupFreehand")) {
            if (ImGui.checkbox(I18n.format("dimensium.settings.groupFreehand"), DimensiumConfig.groupFreehand)) {
                SelectionState.INSTANCE.endStroke();
                DimensiumConfig.groupFreehand = !DimensiumConfig.groupFreehand;
                saveConfig();
            }
            help("groupFreehand");
        }
        if (toolSection("dimensium.mask.editor.title", "dimensium.settings.syncMask")) {
            if (ImGui.checkbox(I18n.format("dimensium.settings.syncMask"), DimensiumConfig.syncMaskEditor)) {
                DimensiumConfig.syncMaskEditor = !DimensiumConfig.syncMaskEditor;
                if (DimensiumConfig.syncMaskEditor)
                    ToolMaskEditorWindow.INSTANCE.selectMask(ToolMaskRegistry.INSTANCE.getActiveMask());
                saveConfig();
            }
        }
        if (toolSection("dimensium.settings.sculpt", "dimensium.settings.blockCtrlSculpt")) {
            live(
                    "dimensium.settings.blockCtrlSculpt",
                    pBlockCtrlSculpt,
                    value -> DimensiumConfig.blockCtrlSculpt = value);
            help("blockCtrlSculpt");
        }
        if (toolSection("dimensium.settings.path", "dimensium.settings.clearPath", "dimensium.settings.pathRadius")) {
            live("dimensium.settings.clearPath", clearPath, value -> DimensiumConfig.clearPathShortcut = value);
            ImGui.text(I18n.format("dimensium.settings.pathRadius"));
            EditorSlider.sliderInt("##pathRadius", pPathRadius, 1, 10000, "%d");
        }
        if (toolSection(
                "dimensium.settings.modelExport",
                "dimensium.settings.openAfterExport",
                "dimensium.settings.metallic",
                "dimensium.settings.coilEmission",
                "dimensium.settings.exportGlass",
                "dimensium.settings.effects",
                "dimensium.settings.optimisedExport",
                "dimensium.settings.exportWaterOpacity")) {
            if (ImGui.checkbox(I18n.format("dimensium.settings.openAfterExport"), DimensiumConfig.openAfterExport)) {
                DimensiumConfig.openAfterExport = !DimensiumConfig.openAfterExport;
                saveConfig();
            }
            renderMetallicBlocks();
            int[] light = {DimensiumConfig.coilEmission};
            if (EditorSlider.sliderInt(I18n.format("dimensium.settings.coilEmission"), light, 0, 15)) {
                DimensiumConfig.coilEmission = light[0];
                saveConfig();
            }
            if (ImGui.checkbox(I18n.format("dimensium.settings.simulate"), DimensiumConfig.exportRedstoneCircuit)) {
                DimensiumConfig.exportRedstoneCircuit = !DimensiumConfig.exportRedstoneCircuit;
                saveConfig();
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.settings.simulateHint"));
            int[] ticks = {DimensiumConfig.exportEffectTicks};
            if (EditorSlider.sliderInt(I18n.format("dimensium.settings.effects"), ticks, 0, 600))
                DimensiumConfig.exportEffectTicks = Math.min(600, Math.max(0, ticks[0]));
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.settings.effectsHint"));
            if (ImGui.checkbox(I18n.format("dimensium.settings.exportGlass"), DimensiumConfig.exportGlass)) {
                DimensiumConfig.exportGlass = !DimensiumConfig.exportGlass;
                saveConfig();
            }
            if (ImGui.checkbox(I18n.format("dimensium.settings.optimisedExport"), DimensiumConfig.optimisedExport)) {
                DimensiumConfig.optimisedExport = !DimensiumConfig.optimisedExport;
                saveConfig();
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.settings.optimisedExport.hint"));
            float[] opacity = {DimensiumConfig.exportWaterOpacity};
            if (EditorSlider.sliderFloat(I18n.format("dimensium.settings.exportWaterOpacity"), opacity, 0, 1, "%.2f")) {
                DimensiumConfig.exportWaterOpacity = opacity[0];
            }
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
        }
        if (toolSection(
                "dimensium.library.blueprints",
                "dimensium.library.maxPreview",
                "dimensium.library.usage",
                "dimensium.library.onceStamp",
                "dimensium.library.oncePath")) {
            if (github.thehighcruw.dimensium.editor.window.ReelSupport.AVAILABLE)
                github.thehighcruw.dimensium.editor.window.ReelPanel.playOption();
            ImGui.indent();
            if (ImGui.collapsingHeader(I18n.format("dimensium.library.usage"))) {
                if (ImGui.checkbox(I18n.format("dimensium.library.onceStamp"), DimensiumConfig.countStampOnce)) {
                    DimensiumConfig.countStampOnce = !DimensiumConfig.countStampOnce;
                    saveConfig();
                }
                if (ImGui.checkbox(I18n.format("dimensium.library.oncePath"), DimensiumConfig.countPathOnce)) {
                    DimensiumConfig.countPathOnce = !DimensiumConfig.countPathOnce;
                    saveConfig();
                }
            }

            ImGui.unindent();
            ImGui.textWrapped(I18n.format("dimensium.library.maxPreview"));
            EditorSlider.sliderInt("##bpLimit", thumbnailLimit, 5000, DimensiumConfig.blueprintPreviewMax, "%d");
        }
        if (toolSection(
                "dimensium.settings.palette",
                "dimensium.settings.hotbarFirst",
                "dimensium.settings.pickerColumns",
                "dimensium.library.drag",
                "dimensium.palette.history")) {
            live("dimensium.settings.hotbarFirst", pHotbarFirst, value -> DimensiumConfig.hotbarFirst = value);
            ImGui.text(I18n.format("dimensium.settings.pickerColumns"));
            EditorSlider.sliderInt("##pickerColumns", pPickerColumns, 1, DimensiumConfig.pickerColumnLimit, "%d");
            ImGui.spacing();
            ImGui.text(I18n.format("dimensium.palette.history"));
            EditorSlider.sliderInt("##paletteHistory", paletteHistory, 1, DimensiumConfig.paletteHistoryMax, "%d");
            int[] delay = {DimensiumConfig.paletteDragMs};
            if (EditorSlider.sliderInt(I18n.format("dimensium.library.drag"), delay, 0, 3000, "%d ms"))
                DimensiumConfig.paletteDragMs = delay[0];
            if (ImGui.isItemDeactivatedAfterEdit()) DimensiumConfig.save();
        }
    }

    private void renderNavigationSettings(float width) {
        if (ImGui.collapsingHeader(I18n.format("dimensium.settings.numpad"))) {
            ImGui.text(I18n.format("dimensium.settings.directionalRadius"));
            EditorSlider.sliderInt("##directionalRadius", pDirectionalRadius, 1, 10000, "%d");
            help("directionalRadius");
            live("dimensium.settings.zoomToView", pending_zoomToView, value -> DimensiumConfig.zoomToView = value);
            help("zoomToView");
            live(
                    "dimensium.settings.fineNumpadTurns",
                    fineNumpadTurns,
                    value -> DimensiumConfig.fineNumpadTurns = value);
            ImGui.textDisabled(I18n.format("dimensium.settings.orthographic"));
            live(
                    "dimensium.settings.orbitExitsOrtho",
                    orbitExitsOrtho,
                    value -> DimensiumConfig.orbitExitsOrtho = value);
            ImGui.text(I18n.format("dimensium.settings.orthoNear"));
            if (EditorSlider.sliderFloat("##orthoNear", orthoNear, -256f, 16f, "%.2f"))
                DimensiumConfig.orthoNear = orthoNear[0];
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
            ImGui.text(I18n.format("dimensium.settings.orthoFar"));
            if (EditorSlider.sliderInt("##orthoFar", orthoFar, 32, 4096, "%d")) DimensiumConfig.orthoFar = orthoFar[0];
            if (ImGui.isItemDeactivatedAfterEdit()) saveConfig();
            ImGui.separator();
        }
        ImGui.text(I18n.format("dimensium.settings.navigation.world_scroll_speed"));
        ImGui.setNextItemWidth(width - 4f);
        EditorSlider.sliderFloat("##world_scroll_speed_slider", pendingWorldScrollSpeed, 0.1f, 10.0f, "%.1f");

        ImGui.spacing();
        ImGui.text(I18n.format("dimensium.settings.navigation.movement_speed"));
        ImGui.setNextItemWidth(width - 4f);
        EditorSlider.sliderFloat("##movement_speed_slider", pendingMovementSpeed, 0.1f, 20.0f, "%.1fx");
        ImGui.text(I18n.format("dimensium.settings.general.fastMovementSpeed"));
        EditorSlider.sliderFloat("##fastMovementSpeed", pendingFastMovementSpeed, 1f, 20f, "%.2fx");

        ImGui.spacing();
        live(
                "dimensium.settings.navigation.orbit_use_cursor",
                pendingOrbitUseCursor,
                v -> DimensiumConfig.orbitUseCursor = v);
        ImGui.textDisabled(I18n.format("dimensium.settings.navigation.orbit_use_cursor.hint"));
        ImGui.spacing();
        if (ImGui.checkbox(I18n.format("dimensium.settings.navigation.blender"), pendingBlender)) {
            pendingAxis.set(pendingBlender.get() ? 1 : 0);
            DimensiumConfig.blenderNavigation = pendingBlender.get();
            DimensiumConfig.axisConvention = pendingAxis.get();
            saveConfig();
        }
        if (pendingBlender.get()) {
            if (ImGui.checkbox(I18n.format("dimensium.settings.swapCamera"), DimensiumConfig.swapCameraDrag)) {
                DimensiumConfig.swapCameraDrag = !DimensiumConfig.swapCameraDrag;
                saveConfig();
            }
            help("swapCamera");
        }
        ImGui.combo(I18n.format("dimensium.settings.axis"), pendingAxis, new String[] {
            "Y Up (Minecraft / Maya)", "Z Up (Blender)", "X Up"
        });
        ImGui.textWrapped(I18n.format(
                "dimensium.settings.navigation.blender.hint",
                UIUtils.getKeyShortcutName(InputState.descendKey(true), 0)));
    }

    private String sharedKey(int key, String ownLabel) {
        if (key == Keyboard.KEY_NONE) return "";
        StringBuilder others = new StringBuilder();
        for (Tool tool : Tool.values()) {
            if (!tool.label.equals(ownLabel) && Dimensium.toolKeybinds.get(tool).getKeyCode() == key) {
                others.append(I18n.format(tool.label))
                        .append("  ")
                        .append(buttonName(key, Dimensium.toolKeybindMods.getOrDefault(tool, 0)))
                        .append('\n');
            }
        }
        for (ActionBind action : ACTIONS) {
            if (!action.label.equals(ownLabel) && action.getKey() == key)
                others.append(I18n.format(action.label))
                        .append("  ")
                        .append(buttonName(key, action.getMods()))
                        .append('\n');
        }
        return others.toString().trim();
    }

    private void renderKeybindSettings(float width) {
        boolean capturing = capturingTool != null || capturingActionIndex >= 0;
        ImGui.setNextItemWidth(-1);
        ImGui.beginDisabled(capturing);
        boolean queryChanged =
                ImGui.inputTextWithHint("##bind_search", I18n.format("dimensium.settings.keybind.search"), bindSearch);
        if (queryChanged) ImGuiManager.INSTANCE.requestGlyphs(bindSearch.get());
        if (bindSearch.get().isEmpty() && fromShortcut) {
            fromShortcut = false;
            searchMode = 0;
        }
        if (!fromShortcut) {
            if (ImGui.radioButton(I18n.format("dimensium.bind.tool"), searchMode == 1)) {
                searchMode = searchMode == 1 ? 0 : 1;
                queryChanged = true;
            }
            ImGui.sameLine();
            if (ImGui.radioButton(I18n.format("dimensium.bind.key"), searchMode == 2)) {
                searchMode = searchMode == 2 ? 0 : 2;
                queryChanged = true;
            }
        }
        ImGui.endDisabled();
        ImGui.textWrapped(
                I18n.format(capturing ? "dimensium.settings.keybind.press_key" : "dimensium.settings.keybind.remove"));
        ImGui.spacing();

        float s = ImGuiManager.INSTANCE.getUIScale();
        float btnW = 140f * s;
        ImGui.beginChild("##bind_results", 0, 0, false);
        if (queryChanged || ImGui.isWindowAppearing()) ImGui.setScrollY(0);
        float labelW = Math.max(50, ImGui.getContentRegionAvailX() - btnW - 10f * s);

        // ── Tool keybinds ─────────────────────────────────────────────────────
        ImGui.separator();
        ImGui.text(I18n.format("dimensium.settings.category.tools"));
        ImGui.spacing();

        for (Tool tool : Tool.values()) {
            KeyBinding kb = Dimensium.toolKeybinds.get(tool);
            int mods = Dimensium.toolKeybindMods.getOrDefault(tool, 0);
            if (!matchesSearch(I18n.format(tool.label), tool.label, kb.getKeyCode(), mods)) continue;
            ImGui.pushTextWrapPos(ImGui.getCursorPosX() + labelW - 4);
            ImGui.textUnformatted(I18n.format(tool.label));
            ImGui.popTextWrapPos();
            ImGui.sameLine(labelW);

            boolean listening = capturingTool == tool;
            String shared = listening ? "" : sharedKey(kb.getKeyCode(), tool.label);
            if (!shared.isEmpty()) ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.83f, 0.35f, 1f);
            String btnLabel = (listening
                            ? I18n.format("dimensium.settings.keybind.press_key_short")
                            : buttonName(kb.getKeyCode(), mods))
                    + "##kbt_" + tool.name();

            if (listening) ImGui.pushStyleColor(ImGuiCol.Button, 0.6f, 0.2f, 0.2f, 1.0f);
            if (ImGui.button(btnLabel, btnW, 0)) {
                capturingTool = listening ? null : tool;
                capturingActionIndex = -1;
            }
            if (ImGui.isItemClicked(1)) {
                applyToolKeybind(tool, Keyboard.KEY_NONE, 0);
                capturingTool = null;
            }
            if (listening) ImGui.popStyleColor();
            if (!shared.isEmpty()) {
                ImGui.popStyleColor();
                if (ImGui.isItemHovered()) ImGui.setTooltip(shared);
            }
        }

        // ── Action keybinds ───────────────────────────────────────────────────
        ImGui.spacing();
        ImGui.separator();
        ImGui.text(I18n.format("dimensium.settings.category.actions"));
        ImGui.spacing();

        for (int i = 0; i < ACTIONS.size(); i++) {
            ActionBind action = ACTIONS.get(i);
            if (!matchesSearch(I18n.format(action.label), action.label, action.getKey(), action.getMods())) continue;
            ImGui.pushTextWrapPos(ImGui.getCursorPosX() + labelW - 4);
            ImGui.textUnformatted(I18n.format(action.label));
            ImGui.popTextWrapPos();
            ImGui.sameLine(labelW);

            boolean listening = capturingActionIndex == i;
            String shared = listening ? "" : sharedKey(action.getKey(), action.label);
            if (!shared.isEmpty()) ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.83f, 0.35f, 1f);
            String btnLabel = (listening
                            ? I18n.format("dimensium.settings.keybind.press_key_short")
                            : buttonName(action.getKey(), action.getMods()))
                    + "##kba_" + i;

            if (listening) ImGui.pushStyleColor(ImGuiCol.Button, 0.6f, 0.2f, 0.2f, 1.0f);
            if (ImGui.button(btnLabel, btnW, 0)) {
                capturingActionIndex = listening ? -1 : i;
                capturingTool = null;
            }
            if (ImGui.isItemClicked(1)) {
                action.apply(Keyboard.KEY_NONE, 0);
                saveConfig();
                capturingActionIndex = -1;
            }
            if (listening) ImGui.popStyleColor();
            if (!shared.isEmpty()) {
                ImGui.popStyleColor();
                if (ImGui.isItemHovered()) ImGui.setTooltip(shared);
            }
        }
        ImGui.spacing();
        ImGui.separator();
        String resetLabel = I18n.format(
                capturing
                        ? "dimensium.bind.single"
                        : bindSearch.get().trim().isEmpty() ? "dimensium.settings.reset" : "dimensium.bind.filtered");
        if (ImGui.button(resetLabel)) {
            resetShown(capturing, resetLabel);
            capturingTool = null;
            capturingActionIndex = -1;
        }
        ImGui.textDisabled(I18n.format("dimensium.settings.keyPath"));
        ImGui.sameLine();
        if (ImGui.smallButton(I18n.format("dimensium.settings.open_file")))
            EditorFiles.openLocal("config/dimensium.cfg", false);
        ImGui.endChild();
    }

    private static void updatePartialDefaults() {
        boolean partial = DimensiumConfig.partialByDefault();
        StampToolState.INSTANCE.allowPartial = partial;
        PathToolState.INSTANCE.allowPartial = partial;
        ClipboardPlacementState.INSTANCE.allowPartial = partial;
    }
}
