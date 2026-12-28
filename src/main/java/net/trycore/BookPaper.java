package net.trycore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Seiten, Deckel, Schatten und Glanz für das Auf- und Zuklappen. Alle Maße in Buch-Pixeln (640 x 360). */
abstract class BookPaper {
    static final float SPINE = 330, CLOSED = 620 / 3f;
    static final int PW = 247, PH = 360, CH = 344;
    static final float CY = 22 / 3f;   // Deckel sitzt etwas tiefer als die Seiten

    static final Identifier COVER = id("cover"), BLANK_L = id("blank_l"), BLANK_R = id("blank_r");

    final GuiGraphicsExtractor g;
    final double t;
    float spine;

    BookPaper(GuiGraphicsExtractor graphics, double seconds) {
        g = graphics;
        t = seconds;
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("trycore", "textures/gui/open/" + name + ".png");
    }

    static double clip(double v) {
        return Math.max(0, Math.min(1, v));
    }

    static double back(double v, double k) {
        double u = clip(v) - 1;
        return 1 + u * u * ((k + 1) * u + k);
    }

    static double soft(double v) {
        return .5 - .5 * Math.cos(Math.PI * clip(v));
    }

    /** Dreht und skaliert das ganze Buch um (cx, Mitte). Danach popPose() aufrufen. */
    final void pose(float cx, double dy, double degrees, double scale) {
        g.pose().pushMatrix();
        g.pose().translate(cx, (float) (180 + dy));
        g.pose().rotate((float) Math.toRadians(degrees));
        g.pose().scale((float) scale, (float) scale);
        g.pose().translate(-cx, -180);
    }

    final void popPose() {
        g.pose().popMatrix();
    }

    /** Neigung der Seite an der Stelle u (0 = Buchrücken, 1 = Außenkante). */
    static double lean(double u, double turn, double amount) {
        return Math.max(0, Math.min(Math.PI, turn - amount * Math.sin(turn) * (Math.pow(u, 1.4) - .25)));
    }

    static double light(double lean) {
        return clip(1 - .38 * Math.sin(lean) + .14 * Math.sin(2 * lean));
    }

    final void page(Identifier texture, float x, float y, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        Compat.blit(g, texture, 0, 0, 0f, 0f, PW, PH, PW, PH, color);
        g.pose().popMatrix();
    }

    final void shadow(float from, float to) {
        for (int k = 0; k < 6; k++) {
            g.fill((int) from - k * 2, 14 - k, (int) to + k * 2, PH - 6 + k * 2, 0x16000000);
        }
    }

    /**
     * Biegsame Seite in senkrechten Streifen: Sie dreht sich um den Buchrücken (0 = rechts flach,
     * PI = links flach), die Außenkante hängt dabei etwas hinterher.
     */
    final void bend(Identifier texture, float y, int height, float turn, float amount) {
        int strips = 38;
        float x0 = spine, lift0 = 0;
        for (int i = 0; i < strips; i++) {
            int u0 = i * PW / strips, u1 = (i + 1) * PW / strips, w = u1 - u0;
            double th = lean((u0 + u1) / 2.0 / PW, turn, amount);
            float x1 = x0 + (float) (Math.cos(th) * w);
            float lift1 = lift0 + (float) (Math.sin(th) * w / PW * 22);
            int gray = (int) (255 * light(th));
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
    final void shine(double start, double length, float half, int strength) {
        double p = (t - start) / length;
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
}
