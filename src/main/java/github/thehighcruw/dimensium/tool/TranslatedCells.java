/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.tool;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** A read-only view over a complete proposal. Always point at the first map, never the previous drag step. */
final class TranslatedCells extends AbstractMap<Long, int[]> {

    final Map<Long, int[]> source;
    final int dx, dy, dz;

    TranslatedCells(Map<Long, int[]> map, int x, int y, int z) {
        if (map instanceof TranslatedCells previous) {
            source = previous.source;
            dx = x + previous.dx;
            dy = y + previous.dy;
            dz = z + previous.dz;
        } else {
            source = map;
            dx = x;
            dy = y;
            dz = z;
        }
    }

    @Override
    public int size() {
        return source.size();
    }

    @Override
    public boolean containsKey(Object key) {
        return get(key) != null;
    }

    @Override
    public int[] get(Object key) {
        if (!(key instanceof Long k)) return null;
        int y = ChangeProposal.unpackY(k) - dy;
        if (y < 0 || y > 255) return null;
        return source.get(ChangeProposal.packKey(ChangeProposal.unpackX(k) - dx, y, ChangeProposal.unpackZ(k) - dz));
    }

    @Override
    public Set<Entry<Long, int[]>> entrySet() {
        return new AbstractSet<Entry<Long, int[]>>() {

            @Override
            public int size() {
                return source.size();
            }

            @Override
            public Iterator<Entry<Long, int[]>> iterator() {
                var entries = source.entrySet().iterator();
                return new Iterator<Entry<Long, int[]>>() {

                    @Override
                    public boolean hasNext() {
                        return entries.hasNext();
                    }

                    @Override
                    public Entry<Long, int[]> next() {
                        var row = entries.next();
                        long k = row.getKey();
                        long pos = ChangeProposal.packKey(
                                ChangeProposal.unpackX(k) + dx,
                                ChangeProposal.unpackY(k) + dy,
                                ChangeProposal.unpackZ(k) + dz);
                        return new SimpleImmutableEntry<>(pos, row.getValue());
                    }
                };
            }
        };
    }
}
