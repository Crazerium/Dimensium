/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import static org.junit.Assert.*;

import java.util.LinkedHashMap;
import java.util.function.Supplier;
import org.junit.Test;

public class DetachedWindowTest {

    public static final class TestWindow {

        boolean focused;
        boolean open = true;
        static TestWindow last;

        public static TestWindow open(Supplier<?> factory) {
            factory.get();
            return last = new TestWindow();
        }

        public static void close(TestWindow window) {
            window.open = false;
        }

        public static boolean isOpen(TestWindow window) {
            return window.open;
        }

        public boolean isFocused() {
            return focused;
        }
    }

    @Test
    public void defersOpenAndCloseAndReleasesOnlyOwnedWindows() throws Exception {
        var original = new LinkedHashMap<java.lang.reflect.Field, Object>();
        try {
            for (var key : new String[] {"checked", "open", "close", "isOpen", "isFocused", "lastFocus"}) {
                var f = DetachedWindow.class.getDeclaredField(key);
                f.setAccessible(true);
                original.put(f, f.get(null));
                if ("checked".equals(key)) f.set(null, true);
                else if ("lastFocus".equals(key)) f.set(null, 0L);
                else if ("isFocused".equals(key)) f.set(null, TestWindow.class.getMethod(key));
                else
                    f.set(
                            null,
                            TestWindow.class.getMethod(key, "open".equals(key) ? Supplier.class : TestWindow.class));
            }
            var a = DetachedWindow.TIMELINE;
            var b = DetachedWindow.SELECTION;
            var foreign = new TestWindow();
            assertFalse(DetachedWindow.ownsFocus(false));
            a.toggle(() -> {
                throw new AssertionError();
            });
            a.requestClose();
            DetachedWindow.pump();
            assertFalse(a.active());
            a.toggle(Object::new);
            assertTrue(a.active());
            assertNull(TestWindow.last);
            DetachedWindow.pump();
            var first = TestWindow.last;
            first.focused = true;
            assertTrue(DetachedWindow.ownsFocus(false));
            b.toggle(Object::new);
            DetachedWindow.pump();
            var second = TestWindow.last;
            assertNotSame(first, second);
            a.requestClose();
            assertTrue(first.open);
            DetachedWindow.pump();
            assertFalse(first.open);
            assertTrue(second.open);
            second.open = false;
            DetachedWindow.pump();
            assertFalse(b.active());
            b.toggle(Object::new);
            DetachedWindow.pump();
            DetachedWindow.closeEditorWindows();
            assertFalse(TestWindow.last.open);
            assertTrue(foreign.open);
            assertFalse(DetachedWindow.ownsFocus(false));
        } finally {
            DetachedWindow.closeEditorWindows();
            for (var entry : original.entrySet()) entry.getKey().set(null, entry.getValue());
            TestWindow.last = null;
        }
    }
}
