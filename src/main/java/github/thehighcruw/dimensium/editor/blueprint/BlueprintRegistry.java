/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps blueprint headers (name/tags/dims) for every file in the blueprints directory
 * loaded in memory at all times. Headers are loaded on a background thread at startup
 * and re-loaded whenever the directory modification time changes.
 */
@SideOnly(Side.CLIENT)
public class BlueprintRegistry {

    public static final BlueprintRegistry INSTANCE = new BlueprintRegistry();

    private final Map<File, Blueprint> headers = Collections.synchronizedMap(new LinkedHashMap<>());
    private volatile long lastDirMtime = -1;
    private volatile boolean loading = false;
    private boolean reloadRequested;
    private volatile long revision;
    private volatile int pendingFiles;

    public int pendingFiles() {
        return pendingFiles;
    }

    public long revision() {
        return revision;
    }

    private BlueprintRegistry() {}

    /** Called once from ClientProxy.postInit — kicks off background header load. */
    public void init() {
        scheduleReload(true);
    }

    /** Even a timestamp scan of nested libraries belongs on the worker thread. */
    public void refresh() {
        scheduleReload(false);
    }

    /** Snapshot of all loaded headers, in scan order. */
    public List<Map.Entry<File, Blueprint>> getAll() {
        synchronized (headers) {
            return new ArrayList<>(headers.entrySet());
        }
    }

    public boolean isLoading() {
        return loading;
    }

    /** Forces a background reload regardless of directory mtime. */
    public void forceReload() {
        scheduleReload(true);
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private synchronized void scheduleReload(boolean force) {
        if (loading) {
            reloadRequested |= force;
            return;
        }
        loading = true;
        Thread t = new Thread(() -> reload(force), "bp-registry-reload");
        t.setDaemon(true);
        t.start();
    }

    private void reload(boolean force) {
        try {
            File dir = BlueprintIO.getBlueprintsDir();
            long scanStart = dirMtime(dir);
            if (!force && scanStart == lastDirMtime) return;
            List<File> files = BlueprintIO.scanBlueprints(dir);
            Map<File, Blueprint> next = new LinkedHashMap<>();
            int added = 0;
            for (File f : files) {
                if (!force && lastDirMtime != -1 && !headers.containsKey(f)) {
                    added++;
                    continue;
                }
                try {
                    next.put(f, BlueprintIO.loadHeader(f));
                } catch (Exception e) {
                    Dimensium.logger.warn("Failed to load blueprint header: {}", f, e);
                }
            }
            synchronized (headers) {
                pendingFiles = added;
                headers.clear();
                headers.putAll(next);
                revision++;
            }
            lastDirMtime = scanStart;
        } finally {
            synchronized (this) {
                loading = false;
                if (reloadRequested) {
                    reloadRequested = false;
                    scheduleReload(true);
                }
            }
        }
    }

    private static long dirMtime(File dir) {
        File[] children = dir.listFiles();
        if (children == null) return dir.lastModified();
        long revision = dir.lastModified();
        for (File f : children) {
            if (java.nio.file.Files.isSymbolicLink(f.toPath()) || f.getName().startsWith(".unpack-")) continue;
            if (f.isDirectory()) revision += dirMtime(f);
            else if (BlueprintIO.isBlueprint(f.getName())) revision += 31 * f.lastModified() + f.length();
        }
        return revision;
    }
}
