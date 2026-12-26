package net.trycore;

import java.util.Random;

/** Die Formen der Totem-Ringe. Radius 1 ist der äußere Rand; Spiel und Vorschau zeichnen dieselben Vierecke. */
final class RingShapes {
    private RingShapes() {}

    static final String[] DE = {"Totem Classic", "Schockwelle", "Feuer", "Blitz", "Ender", "Runen", "Doppelring", "Eis"};
    static final String[] EN = {"Totem Classic", "Shockwave", "Fire", "Lightning", "Ender", "Runes", "Double ring", "Ice"};
    static final int[] COLORS = {0x6FA8FF, 0x9FE8FF, 0xFF7A1F, 0xFFE24A, 0xB04DFF, 0x3FF0C0, 0xFF5AD0, 0x8FD4FF};

    /** Ein Viereck. white: 0 = eigene Farbe, 1 = weiß. */
    interface Sink {
        void quad(double ax, double ay, double bx, double by, double cx, double cy, double dx, double dy,
                  float alpha, float white);
    }

    private static final int SEGMENTS = 56;
    private static final String[] GLYPHS = {
            "111010010000010", "111100111001001", "001001011001010", "110010011001011", "100100111000101",
            "010111010010000", "101001111100001", "111001010100100"};

    static void draw(int style, double time, Sink s) {
        switch (style) {
            case 1 -> shockwave(s);
            case 2 -> fire(time, s);
            case 3 -> lightning(time, s);
            case 4 -> ender(time, s);
            case 5 -> runes(time, s);
            case 6 -> doubleRing(s);
            case 7 -> ice(s);
            default -> classic(time, s);
        }
    }

    private static void classic(double time, Sink s) {
        band(s, 0.89, 1.11, 0.16f, 0);
        band(s, 0.94, 1.06, 0.5f, 0.15f);
        band(s, 0.975, 1.025, 1f, 0.75f);
        sparks(s, time, 46, 0.82, 1.27, 11);
    }

    private static void shockwave(Sink s) {
        band(s, 0.86, 1.09, 0.18f, 0);
        band(s, 0.89, 1.04, 0.75f, 0.35f);
        band(s, 0.93, 1.0, 1f, 0.85f);
        band(s, 0.64, 0.77, 0.16f, 0);
        band(s, 0.67, 0.74, 0.65f, 0.15f);
        band(s, 0.44, 0.54, 0.12f, 0);
        band(s, 0.47, 0.515, 0.42f, 0);
    }

    private static void fire(double time, Sink s) {
        int n = 108;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            double fa = flame(a, time), fb = flame(b, time);
            sector(s, a, b, 0.74, 0.74, 0.84 + fa * 0.28, 0.84 + fb * 0.28, 0.38f, 0.1f);
            sector(s, a, b, 0.74, 0.74, 0.80 + fa * 0.18, 0.80 + fb * 0.18, 0.6f, 0.3f);
        }
        band(s, 0.65, 0.69, 0.55f, 0);
        band(s, 0.69, 0.80, 1f, 0.8f);
        sparks(s, time, 28, 1.02, 1.3, 23);
    }

    private static double flame(double angle, double time) {
        double one = 1 - Math.abs(Math.sin(angle * 9 + time * 3));
        double two = 0.5 + 0.5 * Math.sin(angle * 5 - time * 7);
        return Math.max(0, Math.min(1, one * 0.75 + two * 0.3));
    }

    private static void lightning(double time, Sink s) {
        long frame = (long) (time * 9);
        for (int strand = 0; strand < 3; strand++) {
            Random random = new Random(frame * 31 + strand);
            int n = 26;
            double[] x = new double[n], y = new double[n];
            for (int i = 0; i < n; i++) {
                double a = (i + random.nextDouble() * 0.6) * Math.PI * 2 / n;
                double r = 0.76 + random.nextDouble() * 0.28;
                x[i] = Math.cos(a) * r;
                y[i] = Math.sin(a) * r;
            }
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                line(s, x[i], y[i], x[j], y[j], 0.085, 0.2f, 0);
                line(s, x[i], y[i], x[j], y[j], 0.028, 1f, 0.8f);
            }
        }
        sparks(s, time, 26, 1.05, 1.3, 37);
    }

    private static void ender(double time, Sink s) {
        // Radius, Start, Länge, Dicke, Deckkraft, Tempo
        double[][] arcs = {
                {0.97, 0.2, 3.4, 0.11, 1.0, 2.2}, {0.95, 3.6, 2.6, 0.06, 0.7, 2.2},
                {0.84, 2.1, 3.9, 0.10, 0.9, 3.0}, {0.82, 5.8, 1.9, 0.05, 0.5, 3.0},
                {0.66, 4.3, 3.1, 0.12, 1.0, 3.8}, {0.64, 1.1, 2.4, 0.05, 0.55, 3.8},
                {0.55, 0.0, 4.6, 0.04, 0.4, 4.6}, {1.02, 1.7, 4.0, 0.03, 0.45, 1.6}};
        for (double[] arc : arcs) {
            int n = 30;
            for (int i = 0; i < n; i++) {
                double p = i / (double) n, q = (i + 1) / (double) n;
                double a = arc[1] + time * arc[5] + p * arc[2], b = arc[1] + time * arc[5] + q * arc[2];
                // dick in der Mitte, spitz an den Enden, leicht nach innen gebogen
                double wa = arc[3] * Math.sin(Math.PI * Math.max(0.04, p)), wb = arc[3] * Math.sin(Math.PI * Math.min(0.96, q));
                double ra = arc[0] - 0.08 * p, rb = arc[0] - 0.08 * q;
                sector(s, a, b, ra - wa / 2, rb - wb / 2, ra + wa / 2, rb + wb / 2,
                        (float) arc[4], arc[4] > 0.8 ? 0.55f : 0);
            }
        }
        sparks(s, time, 30, 0.45, 1.15, 41);
    }

    private static void runes(double time, Sink s) {
        band(s, 0.98, 1.02, 0.95f, 0.5f);
        band(s, 0.655, 0.685, 0.85f, 0.3f);
        double spin = time * 0.5;
        for (int square = 0; square < 2; square++) {
            double start = spin + Math.PI / 4 * square + Math.PI / 4;
            for (int i = 0; i < 4; i++) {
                double a = start + i * Math.PI / 2, b = a + Math.PI / 2;
                line(s, Math.cos(a) * 0.655, Math.sin(a) * 0.655, Math.cos(b) * 0.655, Math.sin(b) * 0.655,
                        0.028, 0.9f, 0.3f);
            }
        }
        double cell = 0.038;
        for (int g = 0; g < 12; g++) {
            double a = g * Math.PI / 6 - spin * 0.7;
            double ox = Math.cos(a) * 0.835, oy = Math.sin(a) * 0.835;
            double ux = -Math.sin(a), uy = Math.cos(a), vx = -Math.cos(a), vy = -Math.sin(a);
            String bits = GLYPHS[g % GLYPHS.length];
            for (int i = 0; i < 15; i++) {
                if (bits.charAt(i) != '1') continue;
                double u = (i % 3 - 1.5) * cell, v = (i / 3 - 2.5) * cell;
                s.quad(ox + ux * u + vx * v, oy + uy * u + vy * v,
                        ox + ux * (u + cell) + vx * v, oy + uy * (u + cell) + vy * v,
                        ox + ux * (u + cell) + vx * (v + cell), oy + uy * (u + cell) + vy * (v + cell),
                        ox + ux * u + vx * (v + cell), oy + uy * u + vy * (v + cell), 1f, 0.55f);
            }
        }
    }

    private static void doubleRing(Sink s) {
        band(s, 0.80, 1.14, 0.13f, 0);
        band(s, 0.85, 1.08, 0.2f, 0);
        band(s, 0.90, 1.03, 0.55f, 0.25f);
        band(s, 0.955, 0.99, 1f, 0.9f);
        band(s, 0.60, 0.635, 0.55f, 0.1f);
    }

    private static void ice(Sink s) {
        int spikes = 18;
        for (int i = 0; i < spikes; i++) {
            double a = i * Math.PI * 2 / spikes, half = Math.PI / spikes;
            double tip = i % 2 == 0 ? 1.17 : 0.95;
            double tx = Math.cos(a) * tip, ty = Math.sin(a) * tip;
            double mx = Math.cos(a) * 0.68, my = Math.sin(a) * 0.68;
            // zwei Hälften in verschiedenen Tönen, wie ein Kristall
            for (int side = -1; side <= 1; side += 2) {
                double bx = Math.cos(a + side * half) * 0.70, by = Math.sin(a + side * half) * 0.70;
                s.quad(mx, my, bx, by, tx, ty, tx, ty, side < 0 ? 1f : 0.8f, side < 0 ? 0.85f : 0.45f);
            }
        }
        band(s, 0.62, 0.72, 1f, 0.8f);
        band(s, 0.53, 0.56, 0.6f, 0.2f);
        Random random = new Random(53);
        for (int i = 0; i < 18; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 0.25 + random.nextDouble() * 0.26;
            square(s, Math.cos(a) * r, Math.sin(a) * r, 0.022 + random.nextDouble() * 0.02, 0.85f, 0.7f);
        }
    }

    private static void sparks(Sink s, double time, int count, double from, double to, int seed) {
        Random random = new Random(seed);
        for (int i = 0; i < count; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = from + random.nextDouble() * (to - from);
            double size = 0.022 + random.nextDouble() * 0.04, phase = random.nextDouble() * 6.3;
            float alpha = (float) (0.55 + 0.45 * Math.sin(time * 9 + phase));
            square(s, Math.cos(a) * r, Math.sin(a) * r, size, alpha, 0.5f);
        }
    }

    private static void square(Sink s, double x, double y, double size, float alpha, float white) {
        double h = size / 2;
        s.quad(x - h, y - h, x + h, y - h, x + h, y + h, x - h, y + h, alpha, white);
    }

    private static void band(Sink s, double inner, double outer, float alpha, float white) {
        for (int i = 0; i < SEGMENTS; i++) {
            double a = i * Math.PI * 2 / SEGMENTS, b = (i + 1) * Math.PI * 2 / SEGMENTS;
            sector(s, a, b, inner, inner, outer, outer, alpha, white);
        }
    }

    private static void sector(Sink s, double a, double b, double innerA, double innerB, double outerA,
                               double outerB, float alpha, float white) {
        double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b);
        s.quad(ca * innerA, sa * innerA, ca * outerA, sa * outerA, cb * outerB, sb * outerB, cb * innerB, sb * innerB,
                alpha, white);
    }

    private static void line(Sink s, double ax, double ay, double bx, double by, double width, float alpha,
                             float white) {
        double dx = bx - ax, dy = by - ay, length = Math.max(1e-6, Math.hypot(dx, dy));
        double nx = -dy / length * width / 2, ny = dx / length * width / 2;
        s.quad(ax + nx, ay + ny, bx + nx, by + ny, bx - nx, by - ny, ax - nx, ay - ny, alpha, white);
    }
}
