/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import com.github.bsideup.jabel.Desugar;
import java.lang.ref.WeakReference;
import java.util.TreeMap;

/** Client-side index of archives already shared with the current connection. Never replay an edit. */
public final class SnapshotRecovery {

    private SnapshotRecovery() {}

    @Desugar
    record Entry(int first, int count, WeakReference<byte[]> bytes) {}

    private static final TreeMap<Integer, Entry> ranges = new TreeMap<>();

    public static synchronized void clear() {
        ranges.clear();
    }

    public static synchronized void remember(int first, int count, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            ranges.remove(first);
            return;
        }
        ranges.put(first, new Entry(first, count, new WeakReference<>(bytes)));
        if (ranges.size() > 4096) {
            ranges.values().removeIf(entry -> entry.bytes().get() == null);
            if (ranges.size() > 4096) ranges.pollFirstEntry();
        }
    }

    static synchronized Entry take(int handle) {
        var match = ranges.floorEntry(handle);
        if (match == null || handle - match.getKey() >= match.getValue().count()) return null;
        return ranges.remove(match.getKey());
    }

    static boolean restore(int handle) {
        var entry = take(handle);
        if (entry == null) return false;
        byte[] bytes = entry.bytes().get();
        if (bytes == null) return false;
        PacketTileArchive.resend(entry.first(), entry.count(), bytes);
        return true;
    }
}
