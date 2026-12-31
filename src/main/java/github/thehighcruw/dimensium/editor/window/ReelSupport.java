/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.common.Loader;

/** Keep optional Block Reel classes out of the class loading path of standalone clients. */
public final class ReelSupport {

    private ReelSupport() {}

    public static final boolean AVAILABLE = available();

    private static boolean available() {
        if (!Loader.isModLoaded("blockreel")) return false;
        try {
            Class.forName("io.github.crazerium.blockreel.ReelSession", false, ReelSupport.class.getClassLoader())
                    .getMethod("frameLabel", int.class);
            Class.forName(
                    "io.github.crazerium.blockreel.ReelSession$Recording", false, ReelSupport.class.getClassLoader());
            Class.forName("io.github.crazerium.blockreel.ReelMotion", false, ReelSupport.class.getClassLoader());
            Class.forName("io.github.crazerium.blockreel.ReelThumbnails", false, ReelSupport.class.getClassLoader());
            return true;
        } catch (ReflectiveOperationException | LinkageError oldVersion) {
            return false;
        }
    }
}
