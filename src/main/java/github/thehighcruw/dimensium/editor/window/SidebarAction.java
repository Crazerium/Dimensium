/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.handler.KeyHandler;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.ViewState;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.BooleanOp;
import github.thehighcruw.dimensium.editor.tool.selecting.MoveSelectionState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionTransforms;
import imgui.ImGui;
import java.util.StringJoiner;
import org.lwjgl.input.Keyboard;

/** Stable names for configurable sidebar commands, shared by buttons and keyboard dispatch. */
public enum SidebarAction {
    STACK("dimensium.op.stack"),
    FORCE_DELETE("dimensium.settings.keybind.forceDelete"),
    FILL_DIALOG("dimensium.op.fill"),
    NEAREST("dimensium.op.fill_nearest"),
    REPLACE("dimensium.op.replace"),
    TYPE_REPLACE("dimensium.op.type_replace"),
    AUTOSHADE("dimensium.op.autoshade"),
    DRAIN("dimensium.op.drain"),
    GRAVITY("dimensium.op.simulate_gravity"),
    UPDATES("dimensium.op.trigger_updates"),
    HOLLOW("dimensium.op.hollow"),
    GAPS("dimensium.op.fill_gaps"),
    COLOUR("dimensium.op.generate_colour_field"),
    ANALYZE("dimensium.op.analyze"),
    PATH_REMOVE("dimensium.ui.path.remove_point"),
    PATH_SPLIT("dimensium.ui.path.split"),
    CLEAR("dimensium.select.clear"),
    MOVE("dimensium.select.move"),
    FILTER("dimensium.select.filter"),
    EXTEND("dimensium.select.extend"),
    EXPAND("dimensium.select.expand"),
    SHRINK("dimensium.select.shrink"),
    DISTORT("dimensium.select.distort"),
    SMOOTH("dimensium.select.smooth"),
    BOUNDS("dimensium.select.bounding_box"),
    HULL("dimensium.select.convex_hull"),
    LOAD_CUT("dimensium.clipboard.load_cut"),
    CANCEL("dimensium.preview.cancel"),
    CANCEL_WORK("dimensium.work.cancel"),
    CLEAR_HISTORY("dimensium.ui.history.clear"),
    SHOW_SELECTION("dimensium.menu.view.show_selection"),
    SHOW_KEYS("dimensium.menu.view.show_key_presses"),
    FLIP_CANVAS("dimensium.menu.view.flip_canvas");

    public final String label;
    private int key, mods;
    private static String loaded;

    SidebarAction(String label) {
        this.label = label;
    }

    private boolean available() {
        SelectionState sel = SelectionState.INSTANCE;
        return switch (this) {
            case PATH_REMOVE, PATH_SPLIT ->
                DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.PATH
                        && PathToolState.INSTANCE.selectedPoint() != null
                        && !ClipboardPlacementState.INSTANCE.active;
            case STACK, EXTEND -> StackPlacement.INSTANCE.available();
            case FORCE_DELETE ->
                sel.hasSelection()
                        && !StackPlacement.INSTANCE.active()
                        && !ClipboardPlacementState.INSTANCE.active
                        && !ShapePlacementState.INSTANCE.active
                        && !MoveToolState.INSTANCE.active
                        && (!MoveSelectionState.INSTANCE.active || MoveSelectionState.INSTANCE.autoEdit);
            case CLEAR ->
                !StackPlacement.INSTANCE.active() && !sel.pendingPos1 && (sel.hasSelection() || sel.boxConfirmed);
            case LOAD_CUT -> ClientEditHistory.INSTANCE.hasLastCut();
            case CANCEL -> ClipboardPlacementState.INSTANCE.active;
            case CANCEL_WORK -> EditorWork.active() || ClientEditHistory.INSTANCE.canCancel();
            case CLEAR_HISTORY ->
                !ClientEditHistory.INSTANCE.busy()
                        && (ClientEditHistory.INSTANCE.peekUndoName() != null
                                || ClientEditHistory.INSTANCE.peekRedoName() != null);
            case SHOW_SELECTION, SHOW_KEYS, FLIP_CANVAS -> true;
            default -> sel.hasSelection() && !StackPlacement.INSTANCE.active();
        };
    }

    private void run() {
        SelectionState sel = SelectionState.INSTANCE;
        switch (this) {
            case PATH_REMOVE -> PathToolState.INSTANCE.removeCurrentPoint();
            case PATH_SPLIT -> PathToolState.INSTANCE.splitPoint();
            case STACK -> StackPlacement.INSTANCE.start();
            case EXTEND -> StackPlacement.INSTANCE.start(true);
            case FORCE_DELETE -> EditorActions.erase(true);
            case FILL_DIALOG -> FillSelectionWindow.INSTANCE.open();
            case NEAREST -> EditorActions.fillNearest();
            case REPLACE -> ReplaceSelectionWindow.INSTANCE.open();
            case TYPE_REPLACE -> TypeReplaceSelectionWindow.INSTANCE.open();
            case AUTOSHADE -> AutoshadeWindow.INSTANCE.open();
            case DRAIN -> EditorActions.drain();
            case GRAVITY -> EditorActions.simulateGravity();
            case UPDATES -> EditorActions.triggerUpdates();
            case HOLLOW -> EditorActions.hollow();
            case GAPS -> EditorActions.fillGaps();
            case COLOUR -> ColourFieldWindow.INSTANCE.open();
            case ANALYZE -> AnalyzeWindow.INSTANCE.open();
            case CLEAR -> sel.clearSelection();
            case MOVE -> MoveSelectionState.INSTANCE.activate(sel);
            case FILTER -> FilterSelectionWindow.INSTANCE.open();
            case EXPAND -> sel.applyOp(SelectionTransforms.expand(sel.getSelectedBlocks(), 1), BooleanOp.REPLACE);
            case SHRINK -> sel.applyOp(SelectionTransforms.shrink(sel.getSelectedBlocks(), 1), BooleanOp.REPLACE);
            case DISTORT -> DistortSelectionWindow.INSTANCE.open();
            case SMOOTH -> SmoothSelectionWindow.INSTANCE.open();
            case BOUNDS -> sel.applyOp(SelectionState.aabbBlocks(sel.min(), sel.max()), BooleanOp.REPLACE);
            case HULL -> sel.applyOp(SelectionTransforms.convexHull(sel.getSelectedBlocks()), BooleanOp.REPLACE);
            case LOAD_CUT -> ClientEditHistory.INSTANCE.loadLastCut();
            case CANCEL -> ClipboardPlacementState.INSTANCE.cancel();
            case CANCEL_WORK -> {
                if (EditorWork.active()) EditorWork.cancel();
                else ClientEditHistory.INSTANCE.requestCancel();
            }
            case CLEAR_HISTORY -> ClientEditHistory.INSTANCE.clear();
            case SHOW_SELECTION -> ViewState.INSTANCE.showSelection = !ViewState.INSTANCE.showSelection;
            case SHOW_KEYS -> {
                DimensiumConfig.showPressedKeys =
                        ViewState.INSTANCE.showKeyPresses = !ViewState.INSTANCE.showKeyPresses;
                DimensiumConfig.save();
            }
            case FLIP_CANVAS -> ViewState.INSTANCE.flipCanvas = !ViewState.INSTANCE.flipCanvas;
        }
    }

    public void menuItem() {
        if (ImGui.menuItem(I18n.format(label), SettingsModal.INSTANCE.shortcut(label), false, available())) run();
        if (label.startsWith("dimensium.op.") && ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled))
            ImGui.setTooltip(I18n.format(label + "_hint"));
    }

    public void button(float width) {
        ImGui.beginDisabled(!available());
        boolean masked =
                switch (this) {
                    case STACK,
                            FILL_DIALOG,
                            NEAREST,
                            REPLACE,
                            TYPE_REPLACE,
                            AUTOSHADE,
                            DRAIN,
                            GRAVITY,
                            UPDATES,
                            HOLLOW,
                            GAPS,
                            COLOUR -> true;
                    default -> false;
                };
        if (ImGui.button((masked ? operator(label) : I18n.format(label)) + "##" + name(), width, 0)) run();
        ImGui.endDisabled();
        SettingsModal.INSTANCE.bindingHint(label);
    }

    public static String operator(String key) {
        return I18n.format(key)
                + (ToolMaskRegistry.INSTANCE.getActiveMask() == null ? "" : I18n.format("dimensium.op.masked"));
    }

    public boolean shortcutEnabled() {
        if (KeyHandler.reservedMotion(key, mods)) return false;
        return this != CLEAR
                || DimensiumConfig.clearSelectionShortcut
                || key != Keyboard.KEY_D
                || mods != Dimensium.MOD_CTRL;
    }

    public static boolean held(int mods) {
        load();
        for (SidebarAction a : values())
            if (a.shortcutEnabled()
                    && a.key > 0
                    && a.key < Keyboard.KEYBOARD_SIZE
                    && a.mods == mods
                    && Keyboard.isKeyDown(a.key)
                    && a.available()) return true;
        return false;
    }

    private static final SidebarAction[] DIALOGS = {
        FILTER, DISTORT, SMOOTH, FILL_DIALOG, REPLACE, TYPE_REPLACE, AUTOSHADE, COLOUR, ANALYZE
    };
    private static long switchId;

    public static void invalidateSwitch() {
        switchId++;
    }

    private boolean cancelOpenOperator() {
        if (!DimensiumConfig.cancelOperatorShortcut) return false;
        if (this == MOVE && MoveSelectionState.INSTANCE.active && !MoveSelectionState.INSTANCE.autoEdit) {
            MoveSelectionState.INSTANCE.cancel();
            return true;
        }
        var window = dialog();
        if (window == null || !window.isOpen()) return false;
        closeDialog();
        return true;
    }

    private ToggleableWindow dialog() {
        return switch (this) {
            case FILL_DIALOG -> FillSelectionWindow.INSTANCE;
            case REPLACE -> ReplaceSelectionWindow.INSTANCE;
            case TYPE_REPLACE -> TypeReplaceSelectionWindow.INSTANCE;
            case AUTOSHADE -> AutoshadeWindow.INSTANCE;
            case COLOUR -> ColourFieldWindow.INSTANCE;
            case ANALYZE -> AnalyzeWindow.INSTANCE;
            case FILTER -> FilterSelectionWindow.INSTANCE;
            case DISTORT -> DistortSelectionWindow.INSTANCE;
            case SMOOTH -> SmoothSelectionWindow.INSTANCE;
            default -> null;
        };
    }

    private void closeDialog() {
        switch (this) {
            case AUTOSHADE -> AutoshadeWindow.INSTANCE.setOpen(false);
            case ANALYZE -> AnalyzeWindow.INSTANCE.setOpen(false);
            default -> dialog().close();
        }
    }

    private static SidebarAction soleDialog() {
        SidebarAction single = null;
        for (var action : DIALOGS) {
            if (!action.dialog().isOpen()) continue;
            if (single != null) return null;
            single = action;
        }
        return single;
    }

    private boolean changesWorld() {
        return this == FILL_DIALOG || this == REPLACE || this == TYPE_REPLACE || this == AUTOSHADE || this == COLOUR;
    }

    private void submitAndSwitch(Runnable open) {
        if (ClientEditHistory.INSTANCE.busy()) return;
        long version = SelectionState.INSTANCE.renderVersion;
        long request = ++switchId;
        Runnable applied = () -> {
            if (request != switchId
                    || version != SelectionState.INSTANCE.renderVersion
                    || StackPlacement.INSTANCE.active()
                    || MoveToolState.INSTANCE.active
                    || ShapePlacementState.INSTANCE.active
                    || ClipboardPlacementState.INSTANCE.active
                    || MoveSelectionState.INSTANCE.active && !MoveSelectionState.INSTANCE.autoEdit) return;
            for (var action : DIALOGS) if (action.dialog().isOpen()) return;
            open.run();
        };
        boolean sent =
                switch (this) {
                    case FILL_DIALOG -> FillSelectionWindow.INSTANCE.applyFill(applied);
                    case REPLACE -> ReplaceSelectionWindow.INSTANCE.applyOp(applied);
                    case TYPE_REPLACE -> TypeReplaceSelectionWindow.INSTANCE.applyOp(applied);
                    case AUTOSHADE -> AutoshadeWindow.INSTANCE.applyAutoshade(applied);
                    case COLOUR -> ColourFieldWindow.INSTANCE.applyColour(applied);
                    default -> false;
                };
        if (sent) closeDialog();
    }

    boolean chainable() {
        return switch (this) {
            case STACK,
                    EXTEND,
                    MOVE,
                    FILTER,
                    DISTORT,
                    SMOOTH,
                    BOUNDS,
                    HULL,
                    EXPAND,
                    SHRINK,
                    FILL_DIALOG,
                    REPLACE,
                    TYPE_REPLACE,
                    AUTOSHADE,
                    COLOUR,
                    ANALYZE,
                    CLEAR -> true;
            case NEAREST, DRAIN, GRAVITY, UPDATES, HOLLOW, GAPS -> DimensiumConfig.chainBlockOperators;
            default -> false;
        };
    }

    // Called only after operator-local keys, text input and the current tool's shortcuts.
    public static boolean switchSelection(int key, int mods) {
        if (!DimensiumConfig.chainOperators
                || key == Keyboard.KEY_NONE
                || EditorWork.active()
                || ClipboardPlacementState.INSTANCE.active
                || ShapePlacementState.INSTANCE.active
                || MoveToolState.INSTANCE.active
                || !SelectionState.INSTANCE.hasSelection()) return false;
        load();
        var stack = StackPlacement.INSTANCE;
        var move = MoveSelectionState.INSTANCE;
        SidebarAction current = stack.active()
                ? (stack.expanding() ? EXTEND : STACK)
                : move.active && !move.autoEdit ? MOVE : soleDialog();
        if (current == null || current.key == key && current.mods == mods) return false;
        if (current.changesWorld() && !DimensiumConfig.chainBlockOperators) return false;
        for (var window : DIALOGS) if (window != current && window.dialog().isOpen()) return false;
        SidebarAction next = null;
        for (var item : values()) {
            if (item.key != key || item.mods != mods || !item.shortcutEnabled()) continue;
            if (next != null || !item.chainable()) return false;
            next = item;
        }
        var editor = DimensiumEditorMode.INSTANCE;
        Tool selected = editor.getSelectedTool();
        Tool tool = KeyHandler.toolForKey(key, mods);
        if (tool != null && (next != null || tool == selected || KeyHandler.reservedMotion(key, mods))) return false;
        if (next == null && tool == null) return false;
        final SidebarAction action = next;
        Runnable open = () -> {
            if (!editor.isActive() || editor.getSelectedTool() != selected || EditorWork.active()) return;
            if (action == null) editor.selectTool(tool);
            else if (action.available()) action.run();
        };
        if (stack.active()) {
            if (stack.dragging() || stack.typing() || !stack.validInput()) return true;
            if (stack.count() > 0) stack.confirm(open);
            else {
                stack.cancel();
                open.run();
            }
        } else if (current == MOVE) {
            if (!move.isAnyGizmoDragging()) {
                github.thehighcruw.dimensium.editor.overlay.GuiDimensiumOverlay.confirmMoveSelection();
                if (!move.active) open.run();
            }
        } else if (current.changesWorld()) {
            current.submitAndSwitch(open);
        } else if (current == ANALYZE) {
            current.closeDialog();
            open.run();
        } else if (current == FILTER) {
            if (FilterSelectionWindow.INSTANCE.applyFilter()) open.run();
        } else {
            AbstractSelectionOpWindow window =
                    current == DISTORT ? DistortSelectionWindow.INSTANCE : SmoothSelectionWindow.INSTANCE;
            window.applyOp(SelectionState.INSTANCE);
            window.close();
            EditorWork.afterSuccess(open);
        }
        return true;
    }

    public static boolean dispatch(int key, int mods, boolean repeat) {
        if (key == Keyboard.KEY_NONE) return false;
        load();
        if (!repeat && DimensiumConfig.cancelOperatorShortcut) {
            for (SidebarAction action : values()) {
                if (action.key == key
                        && action.mods == mods
                        && action.shortcutEnabled()
                        && action.cancelOpenOperator()) {
                    invalidateSwitch();
                    return true;
                }
            }
        }
        if (!repeat && switchSelection(key, mods)) return true;
        for (SidebarAction action : values()) {
            if (action.key == key && action.mods == mods && action.shortcutEnabled() && action.available()) {
                if (!repeat) {
                    invalidateSwitch();
                    action.run();
                }
                return true;
            }
        }
        return false;
    }

    public int key() {
        load();
        return key;
    }

    public int mods() {
        load();
        return mods;
    }

    // Only non-empty assignments are stored. Adding or reordering actions keeps existing bindings.
    private static void load() {
        String bindings = DimensiumConfig.sidebarBindings;
        if (bindings.equals(loaded)) return;
        for (SidebarAction action : values()) {
            action.key = 0;
            action.mods = 0;
        }
        FORCE_DELETE.key = Keyboard.KEY_DELETE;
        FORCE_DELETE.mods = Dimensium.MOD_CTRL | Dimensium.MOD_SHIFT;
        PATH_REMOVE.key = Keyboard.KEY_DELETE;
        CLEAR.key = Keyboard.KEY_D;
        CLEAR.mods = Dimensium.MOD_CTRL;
        STACK.key = Keyboard.KEY_S;
        STACK.mods = Dimensium.MOD_SHIFT;
        EXTEND.key = Keyboard.KEY_E;
        EXTEND.mods = Dimensium.MOD_CTRL;
        for (String token : bindings.split(",")) {
            String[] parts = token.split(":");
            if (parts.length != 3) continue;
            try {
                SidebarAction action = valueOf(parts[0]);
                int key = Integer.parseInt(parts[1]);
                int mods = Integer.parseInt(parts[2]);
                if (key >= 0 && key < Keyboard.KEYBOARD_SIZE && mods >= 0 && mods <= 7) {
                    action.key = key;
                    action.mods = mods;
                }
            } catch (IllegalArgumentException ignored) {
                // Older clients may read bindings for commands introduced later.
            }
        }
        loaded = bindings;
    }

    public void bind(int key, int mods) {
        load();
        this.key = key;
        this.mods = mods;
        StringJoiner joined = new StringJoiner(",");
        for (SidebarAction action : values()) {
            if (action.key != Keyboard.KEY_NONE
                    || action == FORCE_DELETE
                    || action == PATH_REMOVE
                    || action == CLEAR
                    || action == STACK
                    || action == EXTEND) joined.add(action.name() + ":" + action.key + ":" + action.mods);
        }
        DimensiumConfig.sidebarBindings = joined.toString();
        loaded = DimensiumConfig.sidebarBindings;
    }
}
