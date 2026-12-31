/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.window.imgui.EditorThemes;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiConfigFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.internal.ImGuiContext;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Route an existing panel to exactly one host, retaining its editor state and main docking layout. */
public enum DetachedPanel {
    SELECTION(
            "ui.window.selection",
            DetachedWindow.SELECTION_CONTROLS,
            SelectionWindow.INSTANCE,
            SelectionWindow.INSTANCE::renderImGui,
            SelectionWindow.INSTANCE::setOpen),
    OPERATIONS(
            "ui.window.operations",
            DetachedWindow.OPERATIONS,
            OperationsWindow.INSTANCE,
            OperationsWindow.INSTANCE::renderImGui,
            OperationsWindow.INSTANCE::setOpen),
    CLIPBOARD(
            "ui.window.clipboard",
            DetachedWindow.CLIPBOARD,
            ClipboardWindow.INSTANCE,
            ClipboardWindow.INSTANCE::renderImGui,
            ClipboardWindow.INSTANCE::setOpen),
    HISTORY(
            "ui.window.history",
            DetachedWindow.HISTORY,
            HistoryWindow.INSTANCE,
            HistoryWindow.INSTANCE::renderImGui,
            HistoryWindow.INSTANCE::setOpen),
    TOOLS(
            "ui.panel.tools",
            DetachedWindow.TOOLS,
            OverlayRenderer.TOOL_WINDOW,
            () -> OverlayRenderer.TOOL_WINDOW.render(net.minecraft.client.Minecraft.getMinecraft().displayHeight),
            OverlayRenderer.TOOL_WINDOW::setOpen),
    OPTIONS(
            "ui.panel.tool_options",
            DetachedWindow.OPTIONS,
            OverlayRenderer.TOOL_OPTIONS_WINDOW,
            () -> OverlayRenderer.TOOL_OPTIONS_WINDOW.render(
                    net.minecraft.client.Minecraft.getMinecraft().displayHeight),
            OverlayRenderer.TOOL_OPTIONS_WINDOW::setOpen),
    PALETTE(
            "palette.window.title",
            DetachedWindow.PALETTE,
            PaletteWindow.INSTANCE,
            PaletteWindow.INSTANCE::renderImGui,
            PaletteWindow.INSTANCE::setOpen),
    PALETTE_EDITOR(
            "palette.editor.title",
            DetachedWindow.PALETTE_EDITOR,
            PaletteEditorWindow.INSTANCE,
            PaletteEditorWindow.INSTANCE::renderImGui,
            PaletteEditorWindow.INSTANCE::setOpen);

    private final String key;
    private final DetachedWindow slot;
    private final ToggleableWindow panel;
    private final Runnable render;
    private final java.util.function.Consumer<Boolean> setOpen;
    private boolean separate, drag, returnDrag;
    private DetachedScreen host;

    DetachedPanel(
            String name,
            DetachedWindow slot,
            ToggleableWindow panel,
            Runnable render,
            java.util.function.Consumer<Boolean> setOpen) {
        key = "dimensium." + name;
        this.slot = slot;
        this.panel = panel;
        this.render = render;
        this.setOpen = setOpen;
    }

    public static void menu() {
        if (!DetachedWindow.available() || !ImGui.beginMenu(I18n.format("dimensium.window.detach"))) return;
        try {
            for (var p : values()) if (ImGui.menuItem(I18n.format(p.key), "", p.slot.active())) p.toggle();
        } finally {
            ImGui.endMenu();
        }
    }

    private void toggle() {
        if (!panel.isOpen()) setOpen.accept(true);
        slot.toggle(() -> host = new DetachedScreen());
    }

    public void main() {
        if (!slot.active()) {
            if (host != null) {
                host.release();
                host = null;
                returnDrag = false;
            }
            render.run();
        } else {
            panel.clearBounds();
            if (!panel.isOpen()) slot.requestClose();
        }
    }

    int flags() {
        if (!separate) return ImGuiWindowFlags.None;
        var io = ImGui.getIO();
        ImGui.setNextWindowPos(0, 0, ImGuiCond.Always);
        ImGui.setNextWindowSize(io.getDisplaySizeX(), io.getDisplaySizeY(), ImGuiCond.Always);
        return ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoResize
                | ImGuiWindowFlags.NoCollapse
                | ImGuiWindowFlags.NoSavedSettings;
    }

    boolean inMain() {
        if (separate) {
            EditorThemes.background(panel);
            var input = ImGui.getIO();
            float mx = ImGui.getMousePosX(), my = ImGui.getMousePosY();
            if (ImGui.isMouseClicked(0)) returnDrag = ImGui.isWindowHovered() && my < ImGui.getFrameHeight();
            if (returnDrag
                    && ImGui.isMouseDragging(0)
                    && (mx <= 1 || my <= 1 || mx >= input.getDisplaySizeX() - 2 || my >= input.getDisplaySizeY() - 2)) {
                returnDrag = false;
                slot.requestClose();
            }
            if (!ImGui.isMouseDown(0)) returnDrag = false;
            return false;
        }
        if (!DetachedWindow.available()) return true;
        var io = ImGui.getIO();
        float x = ImGui.getMousePosX(), y = ImGui.getMousePosY();
        if (ImGui.isMouseClicked(0))
            drag = ImGui.isWindowHovered()
                    && y >= ImGui.getWindowPosY()
                    && y < ImGui.getWindowPosY() + ImGui.getFrameHeight();
        if (drag
                && ImGui.isMouseDragging(0)
                && (x <= 1 || y <= 1 || x >= io.getDisplaySizeX() - 2 || y >= io.getDisplaySizeY() - 2)) {
            drag = false;
            toggle();
        }
        if (!ImGui.isMouseDown(0)) drag = false;
        return true;
    }

    private final class DetachedScreen extends GuiScreen {

        private ImGuiContext context;
        private float wheel;
        private final java.util.ArrayDeque<int[]> events = new java.util.ArrayDeque<>();

        @Override
        public String toString() {
            return "Dimensium - " + I18n.format(key);
        }

        @Override
        public boolean doesGuiPauseGame() {
            return false;
        }

        @Override
        public void handleMouseInput() {
            wheel += Math.signum(Mouse.getEventDWheel());
        }

        @Override
        public void handleKeyboardInput() {
            int code = Keyboard.getEventKey();
            if (code == Keyboard.KEY_ESCAPE && Keyboard.getEventKeyState()) {
                slot.requestClose();
                return;
            }
            if (events.size() < 256)
                events.add(new int[] {code, Keyboard.getEventKeyState() ? 1 : 0, Keyboard.getEventCharacter()});
        }

        @Override
        public void drawScreen(int mx, int my, float partial) {
            var manager = ImGuiManager.INSTANCE;
            if (!manager.isInitialized() || !panel.isOpen() || width <= 0 || height <= 0) {
                slot.requestClose();
                return;
            }
            var previous = ImGui.getCurrentContext();
            try {
                if (context == null) context = ImGui.createContext(ImGui.getIO().getFonts());
                ImGui.setCurrentContext(context);
                var io = ImGui.getIO();
                io.setIniFilename(null);
                io.addConfigFlags(ImGuiConfigFlags.NoMouseCursorChange);
                io.setDisplaySize(mc.displayWidth, mc.displayHeight);
                io.setDisplayFramebufferScale(1, 1);
                io.setMousePos(mx * (float) mc.displayWidth / width, my * (float) mc.displayHeight / height);
                for (int i = 0; i < 3; i++) io.setMouseDown(i, Mouse.isButtonDown(i));
                io.setMouseWheel(wheel);
                wheel = 0;
                while (!events.isEmpty()) {
                    var e = events.remove();
                    int code = ImGuiManager.panelKey(e[0]);
                    if (code != imgui.flag.ImGuiKey.None) io.addKeyEvent(code, e[1] != 0);
                    if (e[1] != 0 && e[2] >= 32) io.addInputCharacter(e[2]);
                }
                io.addKeyEvent(imgui.flag.ImGuiKey.ImGuiMod_Ctrl, isCtrlKeyDown());
                io.addKeyEvent(imgui.flag.ImGuiKey.ImGuiMod_Shift, isShiftKeyDown());
                io.addKeyEvent(
                        imgui.flag.ImGuiKey.ImGuiMod_Alt,
                        (Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)));
                if (revision != manager.styleRevision()) {
                    revision = manager.styleRevision();
                    manager.applyPanelStyle();
                }
                ImGui.newFrame();
                separate = true;
                render.run();
                manager.endFrame();
                if (!panel.isOpen()) slot.requestClose();
            } finally {
                separate = false;
                ImGui.setCurrentContext(previous);
            }
        }

        private int revision = -1;

        void release() {
            if (context != null) {
                ImGui.destroyContext(context);
                context = null;
            }
        }

        @Override
        public void onGuiClosed() {
            release();
        }
    }
}
