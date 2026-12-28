package net.trycore;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Die Animation beim Öffnen: Das Buch fällt herein, der Deckel klappt auf,
 * eine Seite blättert um. Alle Maße in Buch-Pixeln (640 x 360).
 */
final class BookOpen extends BookPaper {
    private static final double OPEN = 1.05, OPEN_LEN = .85, FLIP = 1.62, FLIP_LEN = .55;
    private static final double LANDED = FLIP + FLIP_LEN;
    static final double END = LANDED + 13 * .035 + .32;
    private final float angle;
    private final double open;

    BookOpen(GuiGraphicsExtractor graphics, double seconds) {
        super(graphics, seconds);
        spine = (float) (CLOSED + (SPINE - CLOSED) * back((t - OPEN) / .95, 1.2));
        open = soft((t - OPEN) / OPEN_LEN);
        angle = (float) (Math.PI * open);
    }

    /** Ab hier liegt das echte Menü offen da. */
    boolean opened() {
        return t >= OPEN + OPEN_LEN;
    }

    /** Zeit für die Lesezeichen, die nacheinander herausspringen. */
    double tabTime() {
        return Math.max(0, t - LANDED);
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
        float cx = (float) (spine + 370 / 3.0 * (1 - soft((t - OPEN) / .6)));
        pose(cx, dy, turn, scale);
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
            shine(.34, .5, 70 / 3f, 120);
            shine(.46, .5, 22 / 3f, 90);
        } else if (open < .5) {
            bend(COVER, CY, CH, angle, .28f);
        } else {
            bend(BLANK_L, 0, PH, angle, .28f);
        }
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
}
