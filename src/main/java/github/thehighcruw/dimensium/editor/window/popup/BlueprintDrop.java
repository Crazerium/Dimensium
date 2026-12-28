/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import java.io.File;
import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.concurrent.ArrayBlockingQueue;

/** Observe drops on the active window backend. Keep the existing event loop and callbacks. */
final class BlueprintDrop {

    private static final ArrayBlockingQueue<File> dropped = new ArrayBlockingQueue<>(16);
    private static boolean tried;
    private static Object watch;
    private static Method type, path, previousInvoke;
    private static Object previous;
    private static int fileEvent;
    private static volatile long visibleUntil;

    private BlueprintDrop() {}

    static File poll() {
        if (!tried) {
            tried = true;
            try {
                try {
                    var display = Class.forName("org.lwjglx.opengl.Display");
                    try {
                        if (display.getField("sdlWindow").getLong(null) != 0) install();
                    } catch (NoSuchFieldException glfwBackend) {
                        long window = ((Number) display.getMethod("getWindow").invoke(null)).longValue();
                        if (window != 0) installGlfw(window);
                    }
                } catch (ClassNotFoundException legacy) {
                    var parent = org.lwjgl.opengl.Display.getParent();
                    if (parent != null) java.awt.EventQueue.invokeLater(() -> installCanvas(parent));
                }
            } catch (ReflectiveOperationException
                    | LinkageError
                    | RuntimeException
                    | java.lang.invoke.LambdaConversionException e) {
                Dimensium.logger.debug("Native blueprint file drops unavailable", e);
            }
        }
        visibleUntil = System.nanoTime() + 500000000L;
        return dropped.poll();
    }

    static boolean accepts(String file) {
        return file != null && (BlueprintIO.isBlueprint(file) || file.endsWith(".zip"));
    }

    private static boolean offer(java.awt.datatransfer.Transferable data)
            throws java.io.IOException, java.awt.datatransfer.UnsupportedFlavorException {
        var flavor = java.awt.datatransfer.DataFlavor.javaFileListFlavor;
        if (data == null || !data.isDataFlavorSupported(flavor)) return false;
        boolean any = false;
        for (var item : (java.util.List<?>) data.getTransferData(flavor))
            if (item instanceof File file && accepts(file.getName())) any |= dropped.offer(file);
        return any;
    }

    static boolean pasteFiles() {
        try {
            return offer(
                    java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null));
        } catch (java.io.IOException | java.awt.datatransfer.UnsupportedFlavorException | RuntimeException e) {
            Dimensium.logger.debug("Clipboard file list unavailable", e);
            return false;
        }
    }

    private static void installCanvas(java.awt.Canvas canvas) {
        if (canvas.getDropTarget() != null || java.awt.GraphicsEnvironment.isHeadless()) return;
        watch = new java.awt.dnd.DropTarget(
                canvas,
                java.awt.dnd.DnDConstants.ACTION_COPY,
                new java.awt.dnd.DropTargetAdapter() {

                    @Override
                    public void drop(java.awt.dnd.DropTargetDropEvent event) {
                        if (System.nanoTime() > visibleUntil
                                || !event.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor)) {
                            event.rejectDrop();
                            return;
                        }
                        event.acceptDrop(java.awt.dnd.DnDConstants.ACTION_COPY);
                        boolean accepted = false;
                        try {
                            accepted = offer(event.getTransferable());
                        } catch (java.io.IOException
                                | java.awt.datatransfer.UnsupportedFlavorException
                                | RuntimeException failure) {
                            Dimensium.logger.debug("Blueprint file drop unavailable", failure);
                        } finally {
                            event.dropComplete(accepted);
                        }
                    }
                },
                true);
    }

    private static void installGlfw(long window)
            throws ReflectiveOperationException, java.lang.invoke.LambdaConversionException {
        var callback = Class.forName("org.lwjgl.glfw.GLFWDropCallbackI");
        var wrapper = Class.forName("org.lwjgl.glfw.GLFWDropCallback");
        path = wrapper.getMethod("getName", long.class, int.class);
        previousInvoke = callback.getMethod("invoke", long.class, int.class, long.class);
        var lookup = MethodHandles.lookup();
        var signature = MethodType.methodType(void.class, long.class, int.class, long.class);
        var factory = LambdaMetafactory.metafactory(
                lookup,
                "invoke",
                MethodType.methodType(callback),
                signature,
                lookup.findStatic(BlueprintDrop.class, "glfwDrop", signature),
                signature);
        var supplier = MethodHandleProxies.asInterfaceInstance(java.util.function.Supplier.class, factory.getTarget());
        watch = wrapper.getMethod("create", callback).invoke(null, supplier.get());
        previous = Class.forName("org.lwjgl.glfw.GLFW")
                .getMethod("glfwSetDropCallback", long.class, callback)
                .invoke(null, window, watch);
    }

    private static void glfwDrop(long window, int count, long names) {
        try {
            if (previous != null) previousInvoke.invoke(previous, window, count, names);
            if (names == 0 || System.nanoTime() > visibleUntil) return;
            for (int i = 0; i < Math.min(16, count); i++) {
                String file = (String) path.invoke(null, names, i);
                if (accepts(file)) dropped.offer(new File(file));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Dimensium.logger.debug("Blueprint drop callback failed", failure);
        }
    }

    private static void install() throws ReflectiveOperationException, java.lang.invoke.LambdaConversionException {
        var events = Class.forName("org.lwjgl.sdl.SDLEvents");
        var callback = Class.forName("org.lwjgl.sdl.SDL_EventFilterI");
        var wrapper = Class.forName("org.lwjgl.sdl.SDL_EventFilter");
        var event = Class.forName("org.lwjgl.sdl.SDL_Event");
        var drop = Class.forName("org.lwjgl.sdl.SDL_DropEvent");
        type = event.getMethod("ntype", long.class);
        path = drop.getMethod("ndataString", long.class);
        fileEvent = events.getField("SDL_EVENT_DROP_FILE").getInt(null);
        var lookup = MethodHandles.lookup();
        var signature = MethodType.methodType(boolean.class, long.class, long.class);
        var factory = LambdaMetafactory.metafactory(
                lookup,
                "invoke",
                MethodType.methodType(callback),
                signature,
                lookup.findStatic(BlueprintDrop.class, "observe", signature),
                signature);
        var supplier = MethodHandleProxies.asInterfaceInstance(java.util.function.Supplier.class, factory.getTarget());
        watch = wrapper.getMethod("create", callback).invoke(null, supplier.get());
        events.getMethod("SDL_AddEventWatch", callback, long.class).invoke(null, watch, 0L);
    }

    private static boolean observe(long userdata, long address) {
        if (address == 0 || System.nanoTime() > visibleUntil) return true;
        try {
            if ((int) type.invoke(null, address) == fileEvent) {
                String file = (String) path.invoke(null, address);
                if (accepts(file)) dropped.offer(new File(file));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            visibleUntil = 0;
        }
        return true;
    }
}
