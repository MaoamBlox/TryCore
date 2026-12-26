package net.trycore;

import java.util.Locale;

/** Rechnet Aufgaben wie "64 x 1,5k" aus. Ohne Minecraft, damit man es einzeln prüfen kann. */
final class Sum {
    private final String s;
    private int at;

    private Sum(String s) {
        this.s = s;
    }

    /** Ergebnis, oder NaN wenn die Aufgabe nicht geht. */
    static double of(String text) {
        Sum sum = new Sum(text.toLowerCase(Locale.ROOT).replace(" ", "").replace(',', '.'));
        if (sum.s.isEmpty() || sum.s.length() > 60) return Double.NaN;
        double value = sum.plus();
        return sum.at == sum.s.length() && !Double.isInfinite(value) ? value : Double.NaN;
    }

    private boolean eat(String any) {
        if (at >= s.length() || any.indexOf(s.charAt(at)) < 0) return false;
        at++;
        return true;
    }

    private double plus() {
        double value = times();
        while (true) {
            if (eat("+")) value += times();
            else if (eat("-")) value -= times();
            else return value;
        }
    }

    private double times() {
        double value = number();
        while (true) {
            if (eat("x*")) value *= number();
            else if (eat("/:")) value /= number();
            else return value;
        }
    }

    private double number() {
        if (eat("-")) return -number();
        double value;
        if (eat("(")) {
            value = plus();
            if (!eat(")") && at < s.length()) return Double.NaN;
        } else {
            int from = at;
            while (at < s.length() && (Character.isDigit(s.charAt(at)) || s.charAt(at) == '.')) at++;
            try {
                value = Double.parseDouble(s.substring(from, at));
            } catch (NumberFormatException e) {
                return Double.NaN;
            }
        }
        while (at < s.length() && (s.charAt(at) == 'k' || s.charAt(at) == 'm')) {
            value *= s.charAt(at++) == 'k' ? 1_000 : 1_000_000;
        }
        return value;
    }

    /** 96000 wird zu 96.000 (deutsch) oder 96,000 (englisch). */
    static String show(double value, Locale locale) {
        if (Double.isNaN(value)) return "?";
        String text = String.format(locale, "%,.3f", value);
        return text.replaceAll("[.,]?0+$", "");
    }
}
