/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.Dimensium;
import java.io.File;
import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.concurrent.ArrayBlockingQueue;

/** Optional lwjgl3ify SDL3 hook. Observe file drops without taking over the game's event loop. */
final class BlueprintDrop {

    private static final ArrayBlockingQueue<File> dropped = new ArrayBlockingQueue<>(16);
    private static boolean tried;
    private static Object watch;
    private static Method type, path;
    private static int fileEvent;
    private static volatile long visibleUntil;

    private BlueprintDrop() {}

    static File poll() {
        if (!tried) {
            tried = true;
            try {
                if (Class.forName("org.lwjglx.opengl.Display")
                                .getField("sdlWindow")
                                .getLong(null)
                        != 0) install();
            } catch (ReflectiveOperationException
                    | LinkageError
                    | RuntimeException
                    | java.lang.invoke.LambdaConversionException e) {
                Dimensium.logger.debug("SDL file drops unavailable", e);
            }
        }
        visibleUntil = System.nanoTime() + 500000000L;
        return dropped.poll();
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
                if (file != null && (file.endsWith(".dblueprint") || file.endsWith(".zip")))
                    dropped.offer(new File(file));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            visibleUntil = 0;
        }
        return true;
    }
}
