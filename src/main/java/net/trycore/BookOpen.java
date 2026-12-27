package net.trycore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Die Animation beim Öffnen: Das Buch fällt herein, das Schloss springt auf, der Deckel klappt auf,
 * eine Seite blättert um. Alle Maße in Buch-Pixeln (640 x 360).
 */
final class BookOpen {
    private static final double OPEN = 1.05, OPEN_LEN = .85, FLIP = 1.62, FLIP_LEN = .55;
    private static final double LANDED = FLIP + FLIP_LEN;
    static final double END = LANDED + 13 * .035 + .32;
    private static final float SPINE = 330, CLOSED = 620 / 3f;
    private static final int PW = 247, PH = 360, CH = 344;
    private static final float CY = 22 / 3f;   // Deckel sitzt etwas tiefer als die Seiten

    private static final Identifier COVER = id("cover"), CLASP = id("clasp"),
            BLANK_L = id("blank_l"), BLANK_R = id("blank_r");

    private final GuiGraphicsExtractor g;
    private final double t;
    private final float spine, angle;
    private final double open;

    BookOpen(GuiGraphicsExtractor graphics, double seconds) {
        g = graphics;
        t = seconds;
        spine = (float) (CLOSED + (SPINE - CLOSED) * back((t - OPEN) / .95, 1.2));
        open = soft((t - OPEN) / OPEN_LEN);
        angle = (float) (Math.PI * open);
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("trycore", "textures/gui/open/" + name + ".png");
    }

    /** Ab hier liegt das echte Menü offen da. */
    boolean opened() {
        return t >= OPEN + OPEN_LEN;
    }

    /** Zeit für die Lesezeichen, die nacheinander herausspringen. */
    double tabTime() {
        return Math.max(0, t - LANDED);
    }

    private static double clip(double v) {
        return Math.max(0, Math.min(1, v));
    }

    static double back(double v, double k) {
        double u = clip(v) - 1;
        return 1 + u * u * ((k + 1) * u + k);
    }

    private static double soft(double v) {
        return .5 - .5 * Math.cos(Math.PI * clip(v));
    }

    /** Hereinfallen, federn, wackeln: gilt für das ganze Buch. Danach popPose() aufrufen. */
    void pushPose() {
        double k = back(t / .5, 2.4);
        double scale = .55 + .45 * k;
        double turn = (1 - k) * 14;
        double dy = (1 - back(t / .42, 1.6)) * -260 / 3;
        if (t > OPEN) {
            double q = t - OPEN;
            turn -= 2.6 * Math.sin(q * 6.5) * Math.exp(-q * 2.6);
            scale *= 1 + .045 * Math.sin(Math.min(1, q / OPEN_LEN) * Math.PI);
        }
        double land = t - (OPEN + OPEN_LEN);
        if (land > 0) dy += 20.0 / 3 * Math.sin(land * 17) * Math.exp(-land * 7);
        double jerk = t - .82;
        if (jerk > 0) scale *= 1 + .05 * Math.sin(jerk * 24) * Math.exp(-jerk * 9);
        float cx = (float) (spine + 370 / 3.0 * (1 - soft((t - OPEN) / .6)));
        g.pose().pushMatrix();
        g.pose().translate(cx, (float) (180 + dy));
        g.pose().rotate((float) Math.toRadians(turn));
        g.pose().scale((float) scale, (float) scale);
        g.pose().translate(-cx, -180);
    }

    void popPose() {
        g.pose().popMatrix();
    }

    /** Solange der Deckel noch zu ist oder gerade aufklappt. */
    void cover() {
        shadow(spine - (float) (PW * open), spine + PW + 4);
        page(BLANK_R, spine + 2, 0, -1);
        g.nextStratum();
        if (open <= 0) {
            g.pose().pushMatrix();
            g.pose().translate(spine, CY);
            Compat.blit(g, COVER, 0, 0, 0f, 0f, PW, CH, PW, CH);
            g.pose().popMatrix();
            g.nextStratum();
            shine(.34, 70 / 3f, 120);
            shine(.46, 22 / 3f, 90);
        } else if (open < .5) {
            bend(COVER, CY, CH, angle, .28f);
        } else {
            bend(BLANK_L, 0, PH, angle, .28f);
        }
        g.nextStratum();
        clasp();
    }

    /** Liegt über dem echten Menü, bis die Seite umgeblättert ist. */
    void pages() {
        double p = (t - FLIP) / FLIP_LEN;
        g.nextStratum();
        if (p <= 0) {
            page(BLANK_L, spine - PW, 0, -1);
            page(BLANK_R, spine, 0, -1);
        } else if (p < 1) {
            page(BLANK_L, spine - PW, 0, -1);
            g.nextStratum();
            float a = (float) (Math.PI * soft(p));
            bend(a < Math.PI / 2 ? BLANK_R : BLANK_L, 0, PH, a, 1.15f);
        } else {
            // Die Schrift auf der linken Seite blendet weich ein
            int alpha = (int) (255 * clip(1 - (t - LANDED) / .18));
            if (alpha > 4) page(BLANK_L, spine - PW, 0, alpha << 24 | 0xFFFFFF);
        }
    }

    private void page(Identifier texture, float x, float y, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        Compat.blit(g, texture, 0, 0, 0f, 0f, PW, PH, PW, PH, color);
        g.pose().popMatrix();
    }

    private void shadow(float from, float to) {
        for (int k = 0; k < 6; k++) {
            g.fill((int) from - k * 2, 14 - k, (int) to + k * 2, PH - 6 + k * 2, 0x16000000);
        }
    }

    /**
     * Biegsame Seite in senkrechten Streifen: Sie dreht sich um den Buchrücken (0 = rechts flach,
     * PI = links flach), die Außenkante hängt dabei etwas hinterher.
     */
    private void bend(Identifier texture, float y, int height, float turn, float amount) {
        int strips = 38;
        float x0 = spine, lift0 = 0;
        for (int i = 0; i < strips; i++) {
            int u0 = i * PW / strips, u1 = (i + 1) * PW / strips, w = u1 - u0;
            double u = (u0 + u1) / 2.0 / PW;
            double th = Math.max(0, Math.min(Math.PI,
                    turn - amount * Math.sin(turn) * (Math.pow(u, 1.4) - .25)));
            float x1 = x0 + (float) (Math.cos(th) * w);
            float lift1 = lift0 + (float) (Math.sin(th) * w / PW * 22);
            double light = clip(1 - .38 * Math.sin(th) + .14 * Math.sin(2 * th));
            int gray = (int) (255 * light);
            int color = 0xFF000000 | gray << 16 | gray << 8 | gray;
            float left = Math.min(x0, x1), span = Math.abs(x1 - x0);
            if (span > .05f) {
                float lift = (lift0 + lift1) / 2;
                // Auf der Rückseite ist der Rand der Textur innen am Buchrücken
                int source = x1 >= x0 ? u0 : PW - u1;
                g.pose().pushMatrix();
                g.pose().translate(left, y - lift);
                g.pose().scale((span + .6f) / w, (height + 2 * lift) / height);
                Compat.blit(g, texture, 0, 0, (float) source, 0f, w, height, PW, height, color);
                g.pose().popMatrix();
            }
            x0 = x1;
            lift0 = lift1;
        }
    }

    /** Glanz, der schräg über den Deckel läuft. */
    private void shine(double start, float half, int strength) {
        double p = (t - start) / .5;
        if (p <= 0 || p >= 1) return;
        double middle = (-200 + p * 1700) / 3;
        for (int y = 0; y < CH; y += 2) {
            double centre = middle - (y + CY) * .55;
            for (int layer = 1; layer <= 2; layer++) {
                int from = (int) Math.max(0, centre - half / layer), to = (int) Math.min(PW, centre + half / layer);
                if (to <= from) continue;
                g.fill((int) spine + from, (int) CY + y, (int) spine + to, (int) CY + y + 2,
                        (int) (strength * .28) << 24 | 0xFFE6A6);
            }
        }
    }

    private void clasp() {
        double p = t - .82;
        float x = spine + 216, y = 430 / 3f;
        float turn = 0;
        if (p < 0) {
            if (t > .68) x += (float) (Math.sin(t * 95) * 5 / 3);
        } else {
            x += (float) (720 * p / 3);
            y += (float) ((-520 * p + 2300 * p * p) / 3);
            turn = (float) Math.toRadians(560 * p);
        }
        if (y > PH + 40) return;
        g.pose().pushMatrix();
        g.pose().translate(x + 26, y + 20);
        g.pose().rotate(turn);
        g.pose().translate(-26, -20);
        Compat.blit(g, CLASP, 0, 0, 0f, 0f, 52, 40, 52, 40);
        g.pose().popMatrix();
    }
}
