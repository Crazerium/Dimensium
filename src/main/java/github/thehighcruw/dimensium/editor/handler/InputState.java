/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;

@SideOnly(Side.CLIENT)
public class InputState {

    private InputState() {}

    public static int descendKey(boolean blender) {
        int sneak = Minecraft.getMinecraft().gameSettings.keyBindSneak.getKeyCode();
        if (blender && (sneak == Keyboard.KEY_LSHIFT || sneak == Keyboard.KEY_RSHIFT))
            return DimensiumConfig.keyBlenderDescend;
        return sneak;
    }

    public static int currentMods() {
        int m = 0;
        if (Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL))
            m |= Dimensium.MOD_CTRL;
        if (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT))
            m |= Dimensium.MOD_SHIFT;
        if (Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)) m |= Dimensium.MOD_ALT;
        return m;
    }
}
