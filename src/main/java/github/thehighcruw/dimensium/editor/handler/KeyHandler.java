/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.EditingModeScreen;
import github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.MenuBar;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.ActiveDragState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingToolState;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampBrushInput;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.TerrainClient;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.manipulating.slope.SlopeToolState;
import github.thehighcruw.dimensium.editor.tool.painting.gradient.GradientToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.selecting.box.BoxSelectToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.lasso.LassoBrushInput;
import github.thehighcruw.dimensium.editor.tool.selecting.lasso.LassoSelectToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.ColourControls;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.MagicSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.MirrorOrigin;
import github.thehighcruw.dimensium.editor.tool.state.TransformPivot;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.GuideManipulator;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolState;
import github.thehighcruw.dimensium.editor.window.ReelPanel;
import github.thehighcruw.dimensium.editor.window.ReelSupport;
import github.thehighcruw.dimensium.editor.window.SidebarAction;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.popup.BlueprintBrowserPopup;
import github.thehighcruw.dimensium.editor.window.popup.ConflictPopup;
import github.thehighcruw.dimensium.editor.window.popup.CreateBlueprintPopup;
import github.thehighcruw.dimensium.editor.window.popup.ImageImportPopup;
import github.thehighcruw.dimensium.editor.window.popup.PaletteBrowser;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.popup.SignPopup;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportPanel;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.BuilderTool;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import github.thehighcruw.dimensium.tool.BuilderToolState.Phase;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import github.thehighcruw.dimensium.world.handler.ReplaceModeState;
import github.thehighcruw.dimensium.world.tool.BuilderToolApplicator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.util.ChatComponentText;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

@SideOnly(Side.CLIENT)
public class KeyHandler {

    public static final KeyHandler INSTANCE = new KeyHandler();

    private static boolean focusDown, decimalDown;
    private static int heldShortcut;

    private static final MovementChord movement = new MovementChord();

    public static void resetChords() {
        movement.clear();
        heldShortcut = 0;
        lastFocusTime = 0;
        focusDown = false;
    }

    public static boolean reservedMotion(int key, int mods) {
        return mods == 0 && DimensiumConfig.reserveMovementKeys && movementKey(key);
    }

    private static boolean movementKey(int key) {
        if (key <= 0) return false;
        var settings = Minecraft.getMinecraft().gameSettings;
        return key == settings.keyBindForward.getKeyCode()
                || key == settings.keyBindBack.getKeyCode()
                || key == settings.keyBindLeft.getKeyCode()
                || key == settings.keyBindRight.getKeyCode()
                || key == settings.keyBindJump.getKeyCode()
                || key == InputState.descendKey(DimensiumConfig.blenderNavigation);
    }

    private static long lastFocusTime;

    private static void focusPressed() {
        long now = System.nanoTime();
        if (lastFocusTime != 0 && now - lastFocusTime < 350_000_000L) {
            CameraTarget.focusLatest();
            lastFocusTime = 0;
        } else {
            CameraTarget.focus();
            lastFocusTime = now;
        }
    }

    static boolean shortcutHeld() {
        if (heldShortcut > 0 && !Keyboard.isKeyDown(heldShortcut)) heldShortcut = 0;
        if (movement.movingFirst())
            return heldShortcut != 0
                    || StackPlacement.INSTANCE.typing()
                    || MoveToolState.INSTANCE.command.active()
                    || ClipboardPlacementState.INSTANCE.command.active();
        return heldShortcut != 0
                || (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.LASSO_SELECT
                        && LassoSelectToolState.INSTANCE.editing()
                        && SidebarAction.CLEAR.shortcutEnabled()
                        && SidebarAction.CLEAR.key() > 0
                        && Keyboard.isKeyDown(SidebarAction.CLEAR.key())
                        && currentMods() == SidebarAction.CLEAR.mods())
                || SidebarAction.held(currentMods())
                || (SidebarAction.CLEAR.key() > 0
                        && pathClearEnabled()
                        && Keyboard.isKeyDown(SidebarAction.CLEAR.key())
                        && currentMods() == SidebarAction.CLEAR.mods()
                        && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH
                        && !PathToolState.INSTANCE.points.isEmpty())
                || (EditorActions.canCopy()
                        && Dimensium.actionCopy.getKeyCode() > 0
                        && Dimensium.actionCopy.getKeyCode() < Keyboard.KEYBOARD_SIZE
                        && Keyboard.isKeyDown(Dimensium.actionCopy.getKeyCode())
                        && currentMods() == Dimensium.actionCopyMods)
                || StackPlacement.INSTANCE.typing()
                || MoveToolState.INSTANCE.command.active()
                || ClipboardPlacementState.INSTANCE.command.active();
    }

    private static boolean handleStackAndPartialCopy(int key, int mods, char ch) {
        boolean copyPartial = matches(key, mods, Dimensium.actionCopy, Dimensium.actionCopyMods | Dimensium.MOD_SHIFT);
        boolean cutPartial = matches(key, mods, Dimensium.actionCut, Dimensium.actionCutMods | Dimensium.MOD_SHIFT);
        var stack = StackPlacement.INSTANCE;
        if (stack.active()
                && stack.expanding()
                && (copyPartial || cutPartial || matches(key, mods, Dimensium.actionCopy, Dimensium.actionCopyMods))) {
            if (stack.count() != 0) {
                stack.confirm();
                if (stack.active() && stack.count() != 0) return true;
            }
            if (stack.active()) stack.cancel();
            if (!copyPartial && !cutPartial) {
                EditorActions.copy();
                return true;
            }
        }
        if ((copyPartial || cutPartial) && EditorActions.canCopy()) {
            if (EditorActions.prepareCopySelection() && !RemoteSelection.copyAvailable(cutPartial))
                StatusBar.INSTANCE.showMessage("dimensium.remote.failed");
            return true;
        }
        if (StackPlacement.INSTANCE.active()) {
            var stackAction = StackPlacement.INSTANCE.expanding() ? SidebarAction.EXTEND : SidebarAction.STACK;
            if (key == Keyboard.KEY_ESCAPE
                    || (DimensiumConfig.cancelOperatorShortcut
                            && !Keyboard.isRepeatEvent()
                            && key == stackAction.key()
                            && mods == stackAction.mods())) StackPlacement.INSTANCE.cancel();
            else if (matches(key, mods, Dimensium.actionConfirm, Dimensium.actionConfirmMods)
                    || key == Keyboard.KEY_NUMPADENTER) StackPlacement.INSTANCE.confirm();
            else if ((mods == 0 || mods == Dimensium.MOD_SHIFT)
                    && !Keyboard.isRepeatEvent()
                    && StackPlacement.INSTANCE.inputKey(key, ch)) heldShortcut = key;
            else if (!Keyboard.isRepeatEvent() && key != Keyboard.KEY_ESCAPE) SidebarAction.switchSelection(key, mods);
            return true;
        }

        return false;
    }

    private static boolean pathClearEnabled() {
        return (DimensiumConfig.clearPathShortcut
                || SidebarAction.CLEAR.key() != Keyboard.KEY_D
                || SidebarAction.CLEAR.mods() != Dimensium.MOD_CTRL);
    }

    private static boolean handleClear(Tool tool, int key, int mods) {
        SelectionState selectionNow = SelectionState.INSTANCE;
        boolean clearing = SidebarAction.CLEAR.shortcutEnabled()
                && key == SidebarAction.CLEAR.key()
                && mods == SidebarAction.CLEAR.mods();
        boolean deleteKey = key == Dimensium.actionErase.getKeyCode() && mods == Dimensium.actionEraseMods;
        boolean clearTool = mods == 0 && (key == Keyboard.KEY_X || key == Keyboard.KEY_ESCAPE);
        if (selectionNow.pendingPos1
                && Mouse.isButtonDown(KeyConstants.RMB)
                && (clearing
                        || clearTool
                        || deleteKey
                        || (key == Dimensium.actionCut.getKeyCode() && mods == Dimensium.actionCutMods))) return true;
        if (!ClipboardPlacementState.INSTANCE.active && !ShapePlacementState.INSTANCE.active) {
            if (clearing && tool == Tool.LASSO_SELECT && LassoSelectToolState.INSTANCE.editing()) {
                heldShortcut = key;
                LassoSelectToolState.INSTANCE.cancel();
                return true;
            }
            if (clearing && (selectionNow.hasSelection() || selectionNow.boxConfirmed)) {
                heldShortcut = key;
                if (Keyboard.isRepeatEvent() || SidebarAction.switchSelection(key, mods)) return true;
                selectionNow.boxConfirmed = false;
                selectionNow.clearSelection();
                return true;
            }
            boolean pathClear =
                    pathClearEnabled() && key == SidebarAction.CLEAR.key() && mods == SidebarAction.CLEAR.mods();
            if ((clearTool || pathClear) && tool == Tool.PATH && !PathToolState.INSTANCE.points.isEmpty()) {
                heldShortcut = key;
                PathToolState.INSTANCE.clearPoints();
                return true;
            }
            if ((clearTool || deleteKey)
                    && tool == Tool.MODELLING
                    && !ModellingToolState.INSTANCE.allPoints().isEmpty()) {
                heldShortcut = key;
                var model = ModellingToolState.INSTANCE;
                if (deleteKey && model.selectedPointObj() != null) model.removeSelectedPoint();
                else model.clearDraft();
                return true;
            }
        }

        return false;
    }

    private static boolean focusKey(int key) {
        int bound = Dimensium.actionFocus.getKeyCode();
        return bound > 0 && (key == bound || (bound == Keyboard.KEY_DECIMAL && key == Keyboard.KEY_NUMPADCOMMA));
    }

    /** Also catch a physical keypad press when the GUI input queue only delivers its character. */
    static void pollFocus() {
        boolean raw = NumpadDecimal.pressed();
        boolean captured = raw && !decimalDown && SettingsModal.INSTANCE.captureKeybind(Keyboard.KEY_DECIMAL);
        decimalDown = raw;
        int key = Dimensium.actionFocus.getKeyCode();
        boolean down = key > 0
                && key < Keyboard.KEYBOARD_SIZE
                && (Keyboard.isKeyDown(key)
                        || (key == Keyboard.KEY_DECIMAL && (raw || Keyboard.isKeyDown(Keyboard.KEY_NUMPADCOMMA))));
        if (down && !focusDown && !captured && !isKeyboardCaptured() && currentMods() == Dimensium.actionFocusMods) {
            if (ViewState.INSTANCE.showKeyPresses && raw) ViewState.INSTANCE.logKey("Numpad .");
            focusPressed();
        }
        focusDown = down;
    }

    // The popup flags also cover the tick between open() and the next ImGui frame.
    private static boolean confirm(int key, int mods, Tool selected) {
        if (mods == Dimensium.MOD_CTRL && (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER)) {
            if (ClipboardPlacementState.INSTANCE.active) {
                GuiDimensiumOverlay.confirmClipboardPlacement(true);
                return true;
            }
            if (MoveToolState.INSTANCE.active) {
                GuiDimensiumOverlay.confirmMove(true);
                return true;
            }
            if (selected == Tool.PATH) {
                GuiDimensiumOverlay.applyPath(true);
                return true;
            }
            if (selected == Tool.MODIFY) {
                GuiDimensiumOverlay.confirmModify(true);
                return true;
            }
            if (selected == Tool.STAMP && StampBrushInput.INSTANCE.confirmStroke()) return true;
        }

        // Confirm — box selection gizmo phase, shape placement, clipboard paste, path, or modelling.
        if (matches(key, mods, Dimensium.actionConfirm, Dimensium.actionConfirmMods)
                || key == Keyboard.KEY_NUMPADENTER) {
            if (ClipboardPlacementState.INSTANCE.active) {
                GuiDimensiumOverlay.confirmClipboardPlacement();
                return true;
            }
            if (selected == Tool.RULER && !RulerToolState.INSTANCE.points.isEmpty()) {
                RulerToolState.INSTANCE.pin();
                return true;
            }
            if (MoveSelectionState.INSTANCE.active) {
                GuiDimensiumOverlay.confirmMoveSelection();
                return true;
            }
            SelectionState bxConfSel = SelectionState.INSTANCE;
            if (bxConfSel.boxConfirmed && selected == Tool.SELECT) {
                GuiDimensiumOverlay.commitBoxSelection(bxConfSel, BoxSelectToolState.INSTANCE);
                return true;
            }
            if (ShapePlacementState.INSTANCE.active) {
                GuiDimensiumOverlay.confirmPlacement();
                return true;
            }
            if (selected == Tool.PATH) {
                GuiDimensiumOverlay.applyPath();
                return true;
            }
            if (selected == Tool.MODELLING) {
                GuiDimensiumOverlay.applyModelling();
                return true;
            }
            if (selected == Tool.MODIFY) {
                GuiDimensiumOverlay.confirmModify();
                return true;
            }
            if (selected == Tool.MOVE) {
                GuiDimensiumOverlay.confirmMove();
                return true;
            }
        }
        return false;
    }

    static boolean isKeyboardCaptured() {
        return (ReelSupport.AVAILABLE && ReelPanel.transforming())
                || ImGuiManager.INSTANCE.editingText()
                || (ImGuiManager.INSTANCE.wantCaptureKeyboard()
                        && !ViewportPanel.INSTANCE.isHovered()
                        && !GuiDimensiumOverlay.anyGizmoDragging())
                || ImGuiManager.INSTANCE.anyModalOpen()
                || ConflictPopup.INSTANCE.isOpen()
                || SettingsModal.INSTANCE.isOpen()
                || ImageImportPopup.INSTANCE.isOpen()
                || SignPopup.INSTANCE.isOpen()
                || PaletteBrowser.INSTANCE.isOpen()
                || BlueprintBrowserPopup.INSTANCE.isOpen()
                || CreateBlueprintPopup.INSTANCE.isOpen()
                || OverlayRenderer.picker.isOpen();
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        if (!DimensiumEditorMode.INSTANCE.isActive()) handleKey();
    }

    private boolean reelKey(int key, int mods) {
        boolean repeat = Keyboard.isRepeatEvent();
        if (ReelPanel.key(key, mods, repeat)) return true;
        if (!ReelPanel.useHistory()) return false;
        boolean redo = matches(key, mods, Dimensium.actionRedo, Dimensium.actionRedoMods)
                || key == Keyboard.KEY_Z && mods == (Dimensium.MOD_CTRL | Dimensium.MOD_SHIFT);
        if (!redo && !matches(key, mods, Dimensium.actionUndo, Dimensium.actionUndoMods)) return false;
        return repeat || ReelPanel.history(redo);
    }

    private boolean handleGuideKey(int key, int mods) {
        if (StackPlacement.INSTANCE.active()) return false;
        var guides = RulerToolState.INSTANCE;
        boolean undo = matches(key, mods, Dimensium.actionUndo, Dimensium.actionUndoMods);
        boolean redo = matches(key, mods, Dimensium.actionRedo, Dimensium.actionRedoMods)
                || key == Keyboard.KEY_Z && mods == (Dimensium.MOD_CTRL | Dimensium.MOD_SHIFT);
        if ((undo || redo) && guides.step(redo)) return true;
        if (mods == 0 && GuideManipulator.key(key)) {
            heldShortcut = key;
            return true;
        }

        return false;
    }

    public void handleKey() {
        int key = Keyboard.getEventKey();
        boolean down = Keyboard.getEventKeyState();
        char ch = Keyboard.getEventCharacter();
        if (key == heldShortcut && !down) heldShortcut = 0;
        boolean toggleKey = down
                && key == Dimensium.toggleDimensium.getKeyCode()
                && !(key == Keyboard.KEY_RSHIFT && (currentMods() & Dimensium.MOD_CTRL) != 0);
        DimensiumEditorMode editor = DimensiumEditorMode.INSTANCE;

        // ImGui only advances while the editor is open. Its last frame may still claim
        // the keyboard after focus loss or disconnect, blocking the key that reopens it.
        if (editor.isActive()) {
            if (Keyboard.isRepeatEvent() && key == Keyboard.KEY_ESCAPE) return;
            if (MagicSelectToolState.INSTANCE.picking && key == Keyboard.KEY_ESCAPE && down) {
                MagicSelectToolState.INSTANCE.finish(false);
                return;
            }
            if (ColourControls.INSTANCE.isOpen() && down && key == Keyboard.KEY_ESCAPE) {
                ColourControls.INSTANCE.close();
                return;
            }
            if (ColourControls.INSTANCE.isOpen()
                    && (key == Keyboard.KEY_Z || key == Keyboard.KEY_Y)
                    && InputHandler.isCtrlDown()) return;
            if (OverlayRenderer.picker.pickingWorld() && key == Keyboard.KEY_ESCAPE && down) {
                OverlayRenderer.picker.finishPick(false);
                return;
            }
            if (focusKey(key) && !down) focusDown = false;
            if (!Keyboard.isRepeatEvent())
                movement.key(key, down, movementKey(key), key == Keyboard.KEY_LCONTROL || key == Keyboard.KEY_RCONTROL);
            ImGuiManager.INSTANCE.addKeyEvent(key, down);
            if (key == Keyboard.KEY_ESCAPE && down && MenuBar.INSTANCE.menuOpen) {
                MenuBar.INSTANCE.closeRequested = true;
                return;
            }
            // Some input methods commit a character without a physical key press.
            if ((down || key == Keyboard.KEY_NONE) && ch >= 32 && ch != 127) {
                ImGuiManager.INSTANCE.addChar(ch);
            }
            if (down && key != Keyboard.KEY_NONE && SettingsModal.INSTANCE.captureKeybind(key)) {
                if (toggleKey) editor.logFocus("Toggle consumed by keybind capture");
                return;
            }
            if (down
                    && key > 0
                    && key
                            == Minecraft.getMinecraft()
                                    .gameSettings
                                    .keyBindScreenshot
                                    .getKeyCode()
                    && !Keyboard.isRepeatEvent()) {
                OverlayRenderer.requestScreenshot();
                return;
            }
            if (down
                    && ReelSupport.AVAILABLE
                    && !ImGuiManager.INSTANCE.editingText()
                    && !ImGuiManager.INSTANCE.anyModalOpen()
                    && reelKey(key, currentMods())) {
                movement.clear();
                return;
            }
            if (isKeyboardCaptured()) {
                movement.clear();
                if (toggleKey && !Keyboard.isRepeatEvent()) editor.logFocus("Toggle consumed by ImGui");
                return;
            }
        }

        // Character-only events (including the keypad decimal separator) have no physical key.
        if (key == Keyboard.KEY_NONE) return;
        if (editor.isActive() && ViewState.INSTANCE.showKeyPresses && !Keyboard.isRepeatEvent()) {
            ViewState.INSTANCE.logInput(key, down, currentMods());
        }
        if (!down) return;

        Minecraft mc = Minecraft.getMinecraft();

        // ── Toggle overlay (RShift) — requires creative mode ─────────────────
        // Block toggle-off while editor-owned popups are open; never block re-entry.
        if (toggleKey) {
            if (OverlayRenderer.isNotCreative()) {
                editor.logFocus("Toggle requires a creative player");
                return;
            }
            OverlayRenderer.picker.close();
            if (editor.isActive()) {
                editor.deactivate();
                mc.displayGuiScreen(null);
                editor.logFocus("Closed via shortcut");
            } else {
                editor.toggle();
                FreecamState.INSTANCE.activate();
                if (mc.thePlayer != null) mc.thePlayer.setInvisible(true);
                mc.displayGuiScreen(new EditingModeScreen());
                ImGuiManager.INSTANCE.beginEditorSession();
                editor.logFocus("Opened via shortcut");
            }
            return;
        }

        // ── Toggle replace mode — requires creative mode, only outside editor ──
        if (key == Dimensium.toggleReplaceMode.getKeyCode() && !DimensiumEditorMode.INSTANCE.isActive()) {
            if (!OverlayRenderer.isNotCreative()) {
                ReplaceModeState.INSTANCE.active = !ReplaceModeState.INSTANCE.active;
                String msgKey = ReplaceModeState.INSTANCE.active
                        ? "dimensium.replace_mode.enabled"
                        : "dimensium.replace_mode.disabled";
                mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText(I18n.format(msgKey)));
            }
            return;
        }

        // ── Overlay-only bindings ─────────────────────────────────────────────
        if (DimensiumEditorMode.INSTANCE.isActive()) {
            int mods = currentMods();
            if (key == Keyboard.KEY_ESCAPE && TransformPivot.editing() != null) {
                TransformPivot.editing().stopPicking();
                return;
            }
            var mirror = MirrorOrigin.editing();
            if (mirror != null) {
                if (key == Keyboard.KEY_ESCAPE) mirror.cancel();
                else if (key == Keyboard.KEY_NUMPADENTER
                        || matches(key, mods, Dimensium.actionConfirm, Dimensium.actionConfirmMods)) mirror.confirm();
                return;
            }
            var paste = ClipboardPlacementState.INSTANCE;
            if (editor.getSelectedTool() == Tool.RULER && !paste.active && handleGuideKey(key, mods)) return;
            if (paste.active && paste.command.key(paste, key, ch, mods)) return;
            MoveToolState moveCommandTarget = MoveToolState.INSTANCE;
            if (DimensiumConfig.selectionTransforms
                    && mods == 0
                    && !moveCommandTarget.active
                    && (key == Keyboard.KEY_G
                            || key == Keyboard.KEY_R
                            || key == Keyboard.KEY_S && DimensiumConfig.scaleOverridesMotion)
                    && (SelectionState.INSTANCE.hasSelection() || SelectionState.INSTANCE.boxConfirmed)
                    && !SelectionState.INSTANCE.pendingPos1
                    && !StackPlacement.INSTANCE.active()
                    && !ClipboardPlacementState.INSTANCE.active
                    && (editor.getSelectedTool() == Tool.SELECT
                            || editor.getSelectedTool() == Tool.FREEHAND_SELECT
                            || editor.getSelectedTool() == Tool.MAGIC_SELECT
                            || editor.getSelectedTool() == Tool.LASSO_SELECT)) {
                var selection = SelectionState.INSTANCE;
                if (selection.boxConfirmed) {
                    var size = selection
                            .pendingPos
                            .minus(selection.pendingPos2)
                            .abs()
                            .plus(1);
                    if (!SelectionState.fitsCopyLimit(size) || (long) size.x() * size.y() * size.z() > 1_048_576L) {
                        StatusBar.INSTANCE.showMessage(
                                "dimensium.selection.bounds", DimensiumConfig.maxCopyVolume, 1_048_576);
                        return;
                    }
                    GuiDimensiumOverlay.commitBoxSelection(selection, BoxSelectToolState.INSTANCE);
                } else if (MoveSelectionState.INSTANCE.active) GuiDimensiumOverlay.confirmMoveSelection();
                MoveSelectionState.INSTANCE.cancel();
                if (selection.hasSelection()) {
                    editor.selectTool(Tool.MOVE);
                    moveCommandTarget.activate(selection, mc.theWorld, key);
                }
                return;
            }
            if (moveCommandTarget.active
                    && !ClipboardPlacementState.INSTANCE.active
                    && !StackPlacement.INSTANCE.active()
                    && moveCommandTarget.command.key(moveCommandTarget, key, ch, mods)) return;

            if (DimensiumConfig.blenderNavigation
                    && !StackPlacement.INSTANCE.active()
                    && (mods == 0 || mods == Dimensium.MOD_CTRL)
                    && !focusKey(key)
                    && CameraTarget.fixedView(key, mods != 0)) return;

            if (focusKey(key) && mods == Dimensium.actionFocusMods) {
                heldShortcut = key;
                if (!focusDown) focusPressed();
                focusDown = true;
                return;
            }

            if (matches(key, mods, Dimensium.actionUndo, Dimensium.actionUndoMods)) {
                EditorActions.undo();
                return;
            }
            if (matches(key, mods, Dimensium.actionRedo, Dimensium.actionRedoMods)
                    || (key == Keyboard.KEY_Z && mods == (Dimensium.MOD_CTRL | Dimensium.MOD_SHIFT))) {
                EditorActions.redo();
                return;
            }
            if (handleStackAndPartialCopy(key, mods, ch)) return;
            if (reservedMotion(key, mods)) return;
            if (movement.movingFirst() && movementKey(key) && (mods & Dimensium.MOD_CTRL) != 0) return;
            if (Keyboard.isRepeatEvent() && mods != 0) return;
            if (handleClear(editor.getSelectedTool(), key, mods)) return;
            if (editor.getSelectedTool() == Tool.LASSO_SELECT
                    && !ClipboardPlacementState.INSTANCE.active
                    && LassoBrushInput.INSTANCE.key(
                            key,
                            key == Keyboard.KEY_NUMPADENTER
                                    || (key == Dimensium.actionConfirm.getKeyCode()
                                            && (mods & ~(Dimensium.MOD_SHIFT | Dimensium.MOD_CTRL))
                                                    == Dimensium.actionConfirmMods))) return;

            if (confirm(key, mods, editor.getSelectedTool())) return;

            // An auto-repeating Escape must not close the editor after cancelling a preview.
            if (key == Keyboard.KEY_ESCAPE && Keyboard.isRepeatEvent()) return;
            if (key == Keyboard.KEY_ESCAPE && ExtrudeHelper.INSTANCE.holding()) {
                ExtrudeHelper.INSTANCE.cancelHold();
                return;
            }
            if (editor.getSelectedTool() == Tool.RULER && !RulerToolState.INSTANCE.points.isEmpty()) {
                if (key == Keyboard.KEY_ESCAPE) {
                    RulerToolState.INSTANCE.points.clear();
                    return;
                }
                if (mods == 0 && (key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE)) {
                    RulerToolState.INSTANCE.removeLast();
                    return;
                }
            }
            if (key == Keyboard.KEY_ESCAPE && RemoteSelection.cancel()) {
                StatusBar.INSTANCE.showMessage("dimensium.work.cancelled");
                return;
            }
            if (key == Keyboard.KEY_ESCAPE && TerrainClient.dismiss()) return;
            if (key == Keyboard.KEY_ESCAPE && EditorWork.active()) {
                EditorWork.cancel();
                return;
            }
            // Escape — cancel any active proposal, then placement (keep overlay open).
            if (key == Keyboard.KEY_ESCAPE) {
                if (ClipboardPlacementState.INSTANCE.active) {
                    SignPopup.INSTANCE.cancelPlacement();
                    ImageImportPopup.INSTANCE.cancelPlacement();
                    ClipboardPlacementState.INSTANCE.cancel();
                    return;
                }
                if (ActiveDragState.INSTANCE.activeDrag != null) {
                    ChangeProposal.cancel();
                    return;
                }
                if (BuilderToolState.INSTANCE.fillPreview != null) {
                    BuilderToolState.INSTANCE.fillPreview = null;
                    return;
                }
                if (StampBrushInput.INSTANCE.cancelRestored()) return;
                if (ShapePlacementState.INSTANCE.active) {
                    ShapePlacementState.INSTANCE.cancel();
                    return;
                }
                if (MoveSelectionState.INSTANCE.active) {
                    MoveSelectionState.INSTANCE.cancel();
                    return;
                }
                SelectionState selection = SelectionState.INSTANCE;
                if (selection.pendingPos1 || selection.boxConfirmed) {
                    selection.pendingPos1 = false;
                    selection.boxConfirmed = false;
                    return;
                }
                if (MoveToolState.INSTANCE.active) {
                    MoveToolState.INSTANCE.cancel();
                    editor.selectTool(DimensiumEditorMode.initialTool());
                    return;
                }
                if (editor.getSelectedTool() == Tool.PATH
                        && PathToolState.INSTANCE.fillMode == PathToolState.PathFillMode.STAMP) {
                    PathToolState.INSTANCE.fillMode = PathToolState.PathFillMode.BLOCKS;
                    PathToolState.INSTANCE.clearBlueprints();
                    PathToolState.INSTANCE.invalidatePath();
                    return;
                }
                if (editor.getSelectedTool() == Tool.SLOPE && SlopeToolState.INSTANCE.hasPos1) {
                    SlopeToolState.INSTANCE.hasPos1 = false;
                    SlopeToolState.INSTANCE.hasPos2 = false;
                    return;
                }
                if (editor.getSelectedTool() == Tool.GRADIENT && GradientToolState.INSTANCE.gradientHasPos1) {
                    GradientToolState.INSTANCE.clearAxis();
                    return;
                }
                Tool selected = editor.getSelectedTool();
                if (selection.hasSelection()
                        && (selected == Tool.SELECT
                                || selected == Tool.LASSO_SELECT
                                || selected == Tool.MAGIC_SELECT
                                || selected == Tool.FREEHAND_SELECT)) {
                    selection.clearSelection();
                    return;
                }
                if (DimensiumConfig.escapeClosesEditor) {
                    editor.deactivate();
                    mc.displayGuiScreen(null);
                }
                return;
            }

            if (key == Keyboard.KEY_H
                    && SelectionState.INSTANCE.hasSelection()
                    && SidebarAction.SHOW_SELECTION.key() == 0
                    && (mods == Dimensium.MOD_ALT || (mods == 0 && DimensiumConfig.keyToolRock == Keyboard.KEY_H))) {
                if (!Keyboard.isRepeatEvent()) ViewState.INSTANCE.showSelection = mods == Dimensium.MOD_ALT;
                return;
            }
            if (SidebarAction.dispatch(key, mods, Keyboard.isRepeatEvent())) {
                heldShortcut = key;
                return;
            }

            // Tool shortcuts.
            Tool switched = toolForKey(key, mods);
            if (switched != null) {
                heldShortcut = key;
                if (!Keyboard.isRepeatEvent())
                    editor.selectTool(
                            switched == editor.getSelectedTool() ? DimensiumEditorMode.initialTool() : switched);
                return;
            }

            SelectionState sel = SelectionState.INSTANCE;

            // Copy.
            if (EditorActions.canCopy() && matches(key, mods, Dimensium.actionCopy, Dimensium.actionCopyMods)) {
                heldShortcut = key;
                EditorActions.copy();
                return;
            }

            // Cut.
            if (matches(key, mods, Dimensium.actionCut, Dimensium.actionCutMods)) {
                EditorActions.cut();
                return;
            }

            // Force Delete is an independent shortcut in SidebarAction.
            if (matches(key, mods, Dimensium.actionErase, Dimensium.actionEraseMods)
                    || (mods == 0
                            && key == Keyboard.KEY_X
                            && sel.hasSelection()
                            && !ClipboardPlacementState.INSTANCE.active
                            && !ShapePlacementState.INSTANCE.active
                            && !MoveToolState.INSTANCE.active
                            && (!MoveSelectionState.INSTANCE.active || MoveSelectionState.INSTANCE.autoEdit)
                            && editor.getSelectedTool() != Tool.PATH
                            && editor.getSelectedTool() != Tool.MODELLING)) {
                PathToolState pts = PathToolState.INSTANCE;
                if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH
                        && pts.selectedIndex >= 0
                        && !pts.points.isEmpty()) {
                    pts.removeCurrentPoint();
                    return;
                }
                ModellingToolState mts = ModellingToolState.INSTANCE;
                if (DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.MODELLING
                        && mts.selectedPointObj() != null) {
                    mts.removeSelectedPoint();
                    return;
                }
                if (sel.hasSelection()) {
                    EditorActions.erase();
                }
                return;
            }

            // Paste.
            if (matches(key, mods, Dimensium.actionPaste, Dimensium.actionPasteMods)) {
                if (editor.getSelectedTool() == Tool.PATH
                        && !ClipboardPlacementState.INSTANCE.active
                        && sel.clipboard != null
                        && !sel.clipboard.isEmpty()) {
                    var path = PathToolState.INSTANCE;
                    path.fillMode = PathToolState.PathFillMode.STAMP;
                    path.clearBlueprints();
                    path.invalidatePath();
                    return;
                }
                EditorActions.paste();
                return;
            }

            // Save blueprint.
            if (matches(key, mods, Dimensium.actionSaveBlueprint, Dimensium.actionSaveBlueprintMods)) {
                EditorActions.saveBlueprint();
                return;
            }

            // Blueprint browser.
            if (matches(key, mods, Dimensium.actionBlueprintBrowser, Dimensium.actionBlueprintBrowserMods)) {
                BlueprintBrowserPopup.INSTANCE.open();
                return;
            }

            // Open settings.
            if (matches(key, mods, Dimensium.actionSettings, Dimensium.actionSettingsMods)) {
                SettingsModal.INSTANCE.toggle();
                return;
            }

            // Gizmo nudge.
            if (handleGizmoNudge(key, mods)) return;

            // Fill.
            if (matches(key, mods, Dimensium.actionFill, Dimensium.actionFillMods)) {
                EditorActions.fillActive();
                return;
            }
        }

        if (!DimensiumEditorMode.INSTANCE.isBuilderToolsActive()) return;

        // ── Number keys 1-9: exit builder tools, switch slot ─────────────────
        if (key >= Keyboard.KEY_1 && key <= Keyboard.KEY_9) {
            DimensiumEditorMode.INSTANCE.exitBuilderTools();
            return;
        }

        // ── Confirm erase (DELETE / BACKSPACE) ───────────────────────────────
        if (key == Keyboard.KEY_DELETE || key == Keyboard.KEY_BACK) {
            BuilderToolState bts = BuilderToolState.INSTANCE;
            if (bts.phase == Phase.CONFIRMING) {
                SelectionState erSel = SelectionState.INSTANCE;
                if (erSel.hasSelection()) {
                    BuilderToolApplicator.confirm(BuilderTool.ERASE, bts, erSel);
                }
                bts.resetPhase();
                erSel.clearSelection();
                return;
            }
        }

        // ── Escape: cancel current phase or exit mode ─────────────────────────
        if (key == Keyboard.KEY_ESCAPE) {
            BuilderToolState bts = BuilderToolState.INSTANCE;
            if (bts.phase != Phase.IDLE) {
                bts.resetPhase();
                SelectionState.INSTANCE.clearSelection();
            } else {
                if (mc.thePlayer != null) mc.thePlayer.inventory.currentItem = 8;
                DimensiumEditorMode.INSTANCE.exitBuilderTools();
            }
        }
    }

    public static Tool toolForKey(int key, int mods) {
        for (Map.Entry<Tool, KeyBinding> entry : Dimensium.toolKeybinds.entrySet()) {
            int requiredMods = Dimensium.toolKeybindMods.getOrDefault(entry.getKey(), 0);
            if (matches(key, mods, entry.getValue(), requiredMods)) return entry.getKey();
        }
        return null;
    }

    private static int currentMods() {
        return InputState.currentMods();
    }

    private static boolean matches(int key, int mods, KeyBinding binding, int requiredMods) {
        if (key != binding.getKeyCode() || mods != requiredMods) return false;
        heldShortcut = key;
        return true;
    }

    /**
     * Nudges the active translation gizmo by 1 block if a nudge key is pressed.
     * Direction is relative to the freecam's horizontal facing for XZ nudges.
     * Returns true if a nudge key was consumed.
     */
    private boolean handleGizmoNudge(int key, int mods) {
        Vec3DInt delta = nudgeDelta(key, mods);
        if (delta == null) return false;

        Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();

        if (ClipboardPlacementState.INSTANCE.active) {
            ClipboardPlacementState.INSTANCE.move(delta, Minecraft.getMinecraft().theWorld);
            return true;
        }

        if (tool == Tool.SHAPE && ShapePlacementState.INSTANCE.active) {
            ShapePlacementState sps = ShapePlacementState.INSTANCE;
            sps.anchor = sps.anchor.plus(delta);
            sps.anchorF = sps.anchor.toFloat();
            sps.invalidateGhost();
            sps.rebuildIfNeeded();
            return true;
        }

        if (tool == Tool.MOVE && MoveToolState.INSTANCE.active) {
            MoveToolState mts = MoveToolState.INSTANCE;
            mts.delta = mts.delta.plus(delta.toFloat());
            mts.invalidateGhost();
            mts.rebuildIfNeeded();
            if (mts.snapToGround && delta.y() == 0) mts.dropToGround(Minecraft.getMinecraft().theWorld);
            mts.recordPose();
            return true;
        }

        if (tool == Tool.PATH) {
            PathToolState pts = PathToolState.INSTANCE;
            PathToolState.PathPoint pt = pts.selectedPoint();
            if (pt != null) {
                pts.remember();
                if (pts.movingStamp()) pts.stampOffset = pts.stampOffset.plus(delta);
                else pt.pos = pt.pos.plus(delta);
                pts.getAxisTranslationGizmo().reset();
                pts.invalidatePath();
                return true;
            }
        }

        if (tool == Tool.MODELLING) {
            ModellingToolState modts = ModellingToolState.INSTANCE;
            ModellingToolState.ModelPoint pt = modts.selectedPointObj();
            if (pt != null) {
                modts.rows
                        .get(modts.selectedRow)
                        .set(
                                modts.selectedPoint,
                                new ModellingToolState.ModelPoint(pt.pos().plus(delta)));
                modts.getAxisTranslationGizmo().reset();
                modts.invalidate();
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the nudge delta for the key, or null if key is not a nudge key.
     * XZ directions are snapped to the cardinal axis closest to the camera's horizontal facing.
     */
    private static Vec3DInt nudgeDelta(int key, int mods) {
        boolean fwd = matches(key, mods, Dimensium.gizmoNudgeForward, Dimensium.gizmoNudgeForwardMods);
        boolean bwd = matches(key, mods, Dimensium.gizmoNudgeBackward, Dimensium.gizmoNudgeBackwardMods);
        boolean rgt = matches(key, mods, Dimensium.gizmoNudgeRight, Dimensium.gizmoNudgeRightMods);
        boolean lft = matches(key, mods, Dimensium.gizmoNudgeLeft, Dimensium.gizmoNudgeLeftMods);
        boolean up = matches(key, mods, Dimensium.gizmoNudgeUp, Dimensium.gizmoNudgeUpMods);
        boolean dwn = matches(key, mods, Dimensium.gizmoNudgeDown, Dimensium.gizmoNudgeDownMods);

        if (!fwd && !bwd && !rgt && !lft && !up && !dwn) return null;

        if (up) return Vec3DInt.from(0, 1, 0);
        if (dwn) return Vec3DInt.from(0, -1, 0);

        Entity cam = FreecamState.INSTANCE.cameraEntity;
        float yaw = cam != null ? cam.rotationYaw : 0f;
        // Snap yaw to nearest 90°: 0=south(+Z), 1=west(-X), 2=north(-Z), 3=east(+X)
        int q = Math.round(yaw / 90f) & 3;
        // Cardinal forward vectors per quadrant
        int[] qfx = {0, -1, 0, 1};
        int[] qfz = {1, 0, -1, 0};
        // Cardinal right vectors: right = direction faced after turning right (yaw+90).
        // Formula: (-cos(yaw), -sin(yaw)) in (x,z). Per quadrant:
        // south→west, west→north, north→east, east→south
        int[] qrx = {-1, 0, 1, 0};
        int[] qrz = {0, -1, 0, 1};

        // Flip Canvas mirrors the horizontal screen axis, inverting the effective L/R direction.
        int lrSign = ViewState.INSTANCE.flipCanvas ? -1 : 1;

        if (fwd) return Vec3DInt.from(qfx[q], 0, qfz[q]);
        if (bwd) return Vec3DInt.from(-qfx[q], 0, -qfz[q]);
        if (rgt) return Vec3DInt.from(lrSign * qrx[q], 0, lrSign * qrz[q]);
        return Vec3DInt.from(-lrSign * qrx[q], 0, -lrSign * qrz[q]);
    }
}
