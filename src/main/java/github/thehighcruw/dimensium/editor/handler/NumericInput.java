/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

/** Arithmetic for editor text commands. There are no variables or function calls. */
public final class NumericInput {

    private final String text;
    private int pos;

    private NumericInput(String text) {
        this.text = text;
    }

    public static float evaluate(String text) {
        if (text.equals("-")) return -1;
        if (text.isEmpty() || text.length() > 40) return Float.NaN;
        NumericInput input = new NumericInput(text);
        double value = input.sum();
        return input.pos == text.length() ? (float) checked(value) : Float.NaN;
    }

    private static double checked(double value) {
        return Math.abs(value) <= 1_000_000 ? value : Double.NaN;
    }

    private boolean eat(char ch) {
        if (pos >= text.length() || text.charAt(pos) != ch) return false;
        pos++;
        return true;
    }

    private double sum() {
        double a = product();
        while (true) {
            if (eat('+')) a = checked(a + product());
            else if (eat('-')) a = checked(a - product());
            else return a;
        }
    }

    private double product() {
        double a = number();
        while (true) {
            if (eat('*')) a = checked(a * number());
            else if (eat('/')) a = checked(a / number());
            else return a;
        }
    }

    private double number() {
        int start = pos;
        if (!eat('-')) eat('+');
        int first = pos;
        while (digit()) pos++;
        boolean whole = pos != first;
        if (eat('.')) {
            int fraction = pos;
            while (digit()) pos++;
            if (!whole && pos == fraction) return Double.NaN;
        } else if (!whole) return Double.NaN;
        return checked(Double.parseDouble(text.substring(start, pos)));
    }

    private boolean digit() {
        return pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9';
    }
}
