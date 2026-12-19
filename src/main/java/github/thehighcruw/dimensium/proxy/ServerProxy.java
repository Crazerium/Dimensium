/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.proxy;

import github.thehighcruw.dimensium.shared.util.BlockFamilyRegistry;

@SuppressWarnings("unused")
public class ServerProxy implements IProxy {

    @Override
    public void preInit() {}

    @Override
    public void init() {}

    @Override
    public void postInit() {
        BlockFamilyRegistry.scanAllStairs();
    }
}
