/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.NBTTagList;

/** Connected components of a capture. A partial operation must keep or omit each component as a unit. */
public final class TileGroups {

    private final int[] parent;
    private final Map<Vec3DInt, Integer> positions = new HashMap<>();
    private final Map<Long, Integer> frequencies = new HashMap<>();
    private final BitSet broken = new BitSet();
    private final NBTTagList entries;

    public TileGroups(NBTTagList entries) {
        this.entries = entries;
        parent = new int[entries.tagCount()];
        for (int i = 0; i < parent.length; i++) {
            parent[i] = i;
            try {
                var other = positions.put(position(i), i);
                if (other != null) {
                    join(i, other);
                    broken.set(i);
                }
            } catch (IllegalArgumentException e) {
                broken.set(i);
            }
        }
        for (int i = 0; i < parent.length; i++) {
            try {
                connect(i);
            } catch (IllegalArgumentException e) {
                broken.set(i);
            }
        }
    }

    private Vec3DInt position(int i) {
        int[] p = entries.getCompoundTagAt(i).getIntArray("offset");
        if (p.length != 3) throw new IllegalArgumentException("Invalid block offset");
        return Vec3DInt.from(p[0], p[1], p[2]);
    }

    public int group(int i) {
        while (i != parent[i]) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private void join(int i, int j) {
        int a = group(i), b = group(j);
        if (a != b) parent[Math.max(a, b)] = Math.min(a, b);
    }

    private void link(int i, Vec3DInt delta) {
        Integer other = positions.get(position(i).plus(delta));
        if (other == null) broken.set(i);
        else join(i, other);
    }

    private void connectDoor(int i) {
        var row = entries.getCompoundTagAt(i);
        int meta = row.getInteger("meta");
        boolean upper = (meta & 8) != 0;
        var here = position(i);
        int step = upper ? -1 : 1;
        var other = positions.get(here.plus(0, step, 0));
        if (!row.hasKey("meta", 3)
                || (meta & ~15) != 0
                || other == null
                || (long) here.y() + step != position(other).y()) {
            broken.set(i);
            return;
        }
        var mate = entries.getCompoundTagAt(other);
        // A non-door neighbour must remain eligible even when this half is damaged.
        if (!SecurityDevices.DOOR.equals(mate.getString("type"))
                || !row.getString("block").equals(mate.getString("block"))
                || ((meta ^ mate.getInteger("meta")) & 8) == 0) {
            broken.set(i);
            return;
        }
        join(i, other);
    }

    private void connect(int i) {
        var row = entries.getCompoundTagAt(i);
        var data = row.getCompoundTag("data");
        String type = row.getString("type");
        if (SecurityDevices.DOOR.equals(type)) {
            connectDoor(i);
        } else if (TileSnapshots.LITTLE.equals(type)) {
            int n = data.getInteger("tilesCount");
            if (n < 1 || n > 4096) throw new IllegalArgumentException("Invalid tile count");
            for (int p = 0; p < n; p++) {
                var part = data.getCompoundTag("t" + p);
                if (!part.getBoolean("isStructure")) continue;
                boolean root = part.getBoolean("main");
                int count = root ? part.getInteger("count") : 1;
                if (count < 1
                        || count > TileArchive.MAX_TILES
                        || count > part.func_150296_c().size())
                    throw new IllegalArgumentException("Invalid structure count");
                for (int j = 0; j < count; j++) {
                    String key = (root ? "i" + j : "") + "coord";
                    if (!part.hasKey(key + "X") || !part.hasKey(key + "Y") || !part.hasKey(key + "Z"))
                        throw new IllegalArgumentException("Incomplete link");
                    link(
                            i,
                            Vec3DInt.from(
                                    part.getInteger(key + "X"),
                                    part.getInteger(key + "Y"),
                                    part.getInteger(key + "Z")));
                }
            }
        } else if (type.startsWith(MachineSnapshot.PREFIX)) {
            String kind = type.substring(MachineSnapshot.PREFIX.length());
            if (GregTechParts.kind(kind) == GregTechParts.Kind.SLAVE && data.hasKey("master", 10))
                link(i, MachineLinks.read(data.getCompoundTag("master")));
            if (GridLinks.radio(kind)) for (var to : GridLinks.targets(data)) link(i, MachineLinks.read(to));
            if (GridSnapshot.CABLE.equals(kind))
                for (int j = 0; j <= 6; j++) {
                    long freq = data.getCompoundTag("extra:" + j).getLong("freq");
                    if (freq == 0) continue;
                    var other = frequencies.putIfAbsent(freq, i);
                    if (other != null) join(i, other);
                }
        }
    }

    public BitSet excluded(BitSet missing) {
        var rejected = new BitSet();
        for (int i = 0; i < parent.length; i++) if (broken.get(i) || missing.get(i)) rejected.set(group(i));
        var result = new BitSet();
        for (int i = 0; i < parent.length; i++) if (rejected.get(group(i))) result.set(i);
        return result;
    }

    /** When a destination was filtered out, omit its entire linked structure in that mirror copy. */
    public Index index(int first) {
        int[] ids = new int[parent.length];
        for (int i = 0; i < ids.length; i++) ids[i] = group(i);
        return new Index(first, ids, broken);
    }

    /** The preview retains only the group IDs, never the decoded archive. */
    public static final class Index {

        private final int first;
        private final int[] ids;
        private final int[] sizes;

        private Index(int first, int[] ids, BitSet broken) {
            this.first = first;
            this.ids = ids;
            sizes = new int[ids.length];
            for (int i : ids) sizes[i]++;
            // A malformed component cannot be made complete by placing all its surviving rows.
            for (int i = broken.nextSetBit(0); i >= 0; i = broken.nextSetBit(i + 1)) sizes[ids[i]] = 0;
        }

        private long key(int[] row, int offset) {
            if (row.length <= offset || row.length > offset + 1 && TileMaterial.generated(row[offset + 1])) return -1;
            int i = row[offset] - first;
            if (i < 0 || i >= ids.length) return -1;
            return ((long) (row.length == offset + 3 ? row[offset + 2] : 0) << 32) | ids[i];
        }

        /** Discard a clipped instance even if overlapping stamps replaced its rows before filtering. */
        public void keepComplete(List<int[]> rows) {
            var seen = new HashMap<Long, java.util.Set<Integer>>();
            for (int[] raw : rows) {
                int[] op = SourceGuard.placement(raw);
                long id = key(op, 5);
                if (id >= 0 && sizes[(int) id] != 1)
                    seen.computeIfAbsent(id, k -> new java.util.HashSet<>()).add(op[5]);
            }
            seen.entrySet()
                    .removeIf(e -> e.getValue().size() == sizes[e.getKey().intValue()]);
            if (!seen.isEmpty()) rows.removeIf(raw -> seen.containsKey(key(SourceGuard.placement(raw), 5)));
        }

        public void keepWhole(ChangeProposal original, ChangeProposal accepted) {
            var rejected = new java.util.HashSet<Long>();
            original.proposed.forEach((pos, data) -> {
                long id = key(data, 2);
                if (id >= 0 && (sizes[(int) id] == 0 || !accepted.proposed.containsKey(pos))) rejected.add(id);
            });
            if (!rejected.isEmpty()) accepted.proposed.values().removeIf(data -> rejected.contains(key(data, 2)));
        }

        public void keepWhole(List<int[]> original, List<int[]> accepted) {
            var included = new java.util.HashSet<Long>();
            for (var op : accepted) if (op.length >= 6) included.add(ChangeProposal.packKey(op[0], op[1], op[2]));
            var rejected = new java.util.HashSet<Long>();
            for (var op : original) {
                long id = key(SourceGuard.placement(op), 5);
                if (id >= 0
                        && (sizes[(int) id] == 0 || !included.contains(ChangeProposal.packKey(op[0], op[1], op[2]))))
                    rejected.add(id);
            }
            if (!rejected.isEmpty()) accepted.removeIf(row -> rejected.contains(key(SourceGuard.placement(row), 5)));
        }
    }

    /** Server only. Reuse the full validators so a malformed link cannot authorize a partial group. */
    BitSet retain(BitSet missing, int[] sizes, int budget) {
        var excluded = excluded(missing);
        var members = new LinkedHashMap<Integer, List<Integer>>();
        for (int i = 0; i < parent.length; i++)
            if (!excluded.get(i))
                members.computeIfAbsent(group(i), k -> new ArrayList<>()).add(i);
        var kept = new BitSet();
        for (var component : members.values()) {
            long bytes = 0;
            LittleTileLinks little = null;
            MachineLinks machines = null;
            try {
                for (int i : component) {
                    bytes += sizes[i];
                    if (bytes > budget) break;
                    var row = entries.getCompoundTagAt(i);
                    String type = row.getString("type");
                    var data = row.getCompoundTag("data");
                    if (TileSnapshots.LITTLE.equals(type)) {
                        if (little == null) little = new LittleTileLinks();
                        little.add(position(i), data, data, 0);
                    } else if (type.startsWith(MachineSnapshot.PREFIX)) {
                        if (machines == null) machines = new MachineLinks();
                        machines.include(type, position(i), data);
                    }
                }
                if (bytes > budget || little != null && !little.complete() || machines != null && !machines.complete())
                    continue;
                for (int i : component) kept.set(i);
                budget -= (int) bytes;
            } catch (IllegalArgumentException malformed) {
                /* Omit only this structure. */
            }
        }
        return kept;
    }

    /** Map an original zero-based index to its compact, one-based archive reference. */
    public static int[] references(byte[] data, int count) throws IOException {
        var body = TileArchive.readBody(data);
        int total = body.getTagList("tiles", 10).tagCount();
        int[] refs = new int[count], selected = body.getIntArray("retained");
        if (total < 1 || total > count || selected.length != (total == count ? 0 : total))
            throw new IOException("Invalid partial archive");
        for (int i = 0; i < total; i++) {
            int index = total == count ? i : selected[i];
            if (index < 0 || index >= count || refs[index] != 0) throw new IOException("Invalid tile reference");
            refs[index] = i + 1;
        }
        return refs;
    }
}
