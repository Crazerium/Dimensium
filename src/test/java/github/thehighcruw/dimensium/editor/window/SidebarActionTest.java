/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import static org.junit.Assert.assertEquals;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import org.junit.Test;
import org.lwjgl.input.Keyboard;

public class SidebarActionTest {

    @Test
    public void oldSidebarSettingsGetAnIndependentForceDeleteBindingAndKeepExplicitUnbinds() {
        String old = DimensiumConfig.sidebarBindings;
        try {
            DimensiumConfig.sidebarBindings = "PATH_REMOVE:211:0";
            var action = SidebarAction.FORCE_DELETE;
            assertEquals(Keyboard.KEY_DELETE, action.key());
            assertEquals(Dimensium.MOD_CTRL | Dimensium.MOD_SHIFT, action.mods());
            action.bind(Keyboard.KEY_NONE, 0);
            String persisted = DimensiumConfig.sidebarBindings;
            DimensiumConfig.sidebarBindings = "";
            assertEquals(Keyboard.KEY_DELETE, action.key());
            DimensiumConfig.sidebarBindings = persisted;
            assertEquals(Keyboard.KEY_NONE, action.key());
            assertEquals(Keyboard.KEY_DELETE, SidebarAction.PATH_REMOVE.key());
        } finally {
            DimensiumConfig.sidebarBindings = old;
        }
    }
}
