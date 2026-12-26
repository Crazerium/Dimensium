/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class TagQuery {

    private TagQuery() {}

    static List<String> parse(String text) {
        List<String> terms = new ArrayList<>();
        for (String part : text.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) terms.add(trimmed.toLowerCase(Locale.ROOT));
        }
        return terms;
    }

    static boolean matches(List<String> terms, Iterable<String> tags) {
        outer:
        for (String term : terms) {
            for (String tag : tags) if (tag.toLowerCase(Locale.ROOT).contains(term)) continue outer;
            return false;
        }
        return true;
    }

    static String toggle(String text, String tag, boolean multi) {
        var terms = parse(text);
        boolean removed = terms.removeIf(tag::equalsIgnoreCase);
        if (!multi) terms.clear();
        if (!removed) terms.add(tag);
        return String.join(", ", terms);
    }
}
