/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.common.Loader;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import java.lang.reflect.Method;
import java.util.function.Supplier;

/** Optional Offscreen bridge. Never open or destroy a native window in the middle of an ImGui draw. */
public enum DetachedWindow {
    SELECTION,
    WORLD,
    TIMELINE,
    SELECTION_CONTROLS,
    OPERATIONS,
    CLIPBOARD,
    HISTORY,
    TOOLS,
    OPTIONS,
    PALETTE,
    PALETTE_EDITOR;

    private static final DetachedWindow[] slots = values();
    private static Method open, close, isOpen, isFocused;
    private static long lastFocus;
    private static boolean checked;
    private Object handle;
    private Supplier<?> pending;
    private boolean closing;

    public static boolean available() {
        if (!checked) {
            checked = true;
            if (!Loader.isModLoaded("offscreen")) return false;
            try {
                ClassLoader loader = DetachedWindow.class.getClassLoader();
                var api = Class.forName("com.sbancuz.offscreen.api.OffscreenAPI", false, loader);
                var window = Class.forName("com.sbancuz.offscreen.window.Window", false, loader);
                close = api.getMethod("close", window);
                isOpen = api.getMethod("isOpen", window);
                isFocused = window.getMethod("isFocused");
                open = api.getMethod("open", Supplier.class);
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                Dimensium.logger.warn("Offscreen API unavailable", unavailable);
            }
        }
        return open != null;
    }

    public boolean focused() {
        if (handle == null || closing) return false;
        try {
            return Boolean.TRUE.equals(isFocused.invoke(handle));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            requestClose();
            return false;
        }
    }

    public boolean active() {
        return handle != null || pending != null;
    }

    // Give SDL and LWJGL a few ticks to report a focus transfer between windows.
    public static boolean ownsFocus(boolean mainFocused) {
        long now = System.nanoTime();
        for (var slot : slots) {
            if (slot.handle == null) continue;
            try {
                if (mainFocused || Boolean.TRUE.equals(isFocused.invoke(slot.handle))) {
                    lastFocus = now;
                    return true;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                slot.closing = true;
            }
        }
        return lastFocus != 0 && now - lastFocus < 200_000_000L;
    }

    public void requestClose() {
        pending = null;
        closing = handle != null;
    }

    public void toggle(Supplier<?> create) {
        if (handle != null) closing = true;
        else if (pending != null) pending = null;
        else if (available()) pending = create;
    }

    private void update() {
        if (!active()) return;
        try {
            if (handle != null) {
                if (!Boolean.TRUE.equals(isOpen.invoke(null, handle))) handle = null;
                else if (closing) {
                    close.invoke(null, handle);
                    handle = null;
                }
            } else {
                var request = pending;
                pending = null;
                handle = open.invoke(null, request);
                if (handle != null) lastFocus = System.nanoTime();
                if (handle == null) StatusBar.INSTANCE.showMessage("dimensium.window.failed");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            Dimensium.logger.warn("Detached window operation failed for {}", name(), error);
            StatusBar.INSTANCE.showMessage("dimensium.window.failed");
            handle = null;
        } finally {
            closing = false;
        }
    }

    public static void pump() {
        for (var entry : slots) entry.update();
    }

    public static void closeEditorWindows() {
        lastFocus = 0;
        for (var entry : slots) {
            entry.pending = null;
            if (entry.handle != null) {
                entry.closing = true;
                entry.update();
            }
        }
    }
}
