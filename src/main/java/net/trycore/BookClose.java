package net.trycore;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Die Animation beim Schließen: Die Lesezeichen rutschen hinein, eine Seite blättert zurück, der Deckel
 * schlägt zu und das Buch fällt nach unten weg. Läuft über dem Spiel, man kann dabei schon wieder laufen.
 */
final class BookClose extends BookPaper {
    private static final double FLIP = .16, FLIP_LEN = .42, SHUT = .50, SHUT_LEN = .52;
    private static final double SLAM = SHUT + SHUT_LEN, OUT = SLAM + .42, OUT_LEN = .42;
    static final double END = OUT + OUT_LEN;
    private static final float BEND = -1.15f;
    // Der beschriebene Teil der linken Seite
    private static final int LEFT = 96, RIGHT = 322, TOP = 19, BOTTOM = 339;

    private final double shut, flip;

    BookClose(GuiGraphicsExtractor graphics, double seconds) {
        super(graphics, seconds);
        spine = (float) (SPINE - (SPINE - CLOSED) * soft((t - SHUT + .05) / (SHUT_LEN + .12)));
        double q = clip((t - SHUT) / SHUT_LEN);
        shut = q >= 1 ? 1 : Math.pow(q, 1.9) * (1 - .12 * Math.sin(Math.PI * q));
        flip = (t - FLIP) / FLIP_LEN;
    }

    /** @param drop so weit muss das Buch fallen, bis es sicher aus dem Bild ist */
    void pushPose(double drop) {
        double q = clip((t - SHUT) / SHUT_LEN);
        double scale = 1 + .045 * Math.sin(q * Math.PI), turn = -1.8 * Math.sin(q * Math.PI), dy = 0;
        double s = t - SLAM;
        if (s > 0) {
            scale *= 1 - .055 * Math.sin(s * 20) * Math.exp(-s * 9);
            turn += 2.4 * Math.sin(s * 15) * Math.exp(-s * 7);
            dy += 16 / 3.0 * Math.sin(s * 20) * Math.exp(-s * 9);
        }
        double o = (t - OUT) / OUT_LEN;
        if (o > 0) {
            double far = Math.max(475, drop + 40);
            dy += -110 * o + (far + 110) * o * o;
            turn += 13 * o * o;
            scale *= 1 - .22 * o;
        }
        pose((float) (spine + 370 / 3.0 * soft(q)), dy, turn, scale);
    }

    /** @param menu zeichnet das ganze offene Buch mit der Seite, die gerade aufgeschlagen war */
    void draw(Runnable menu) {
        if (shut >= 1) {
            shadow(spine, spine + PW + 4);
            page(BLANK_R, spine + 2, 0, -1);
            g.nextStratum();
            g.pose().pushMatrix();
            g.pose().translate(spine, CY);
            Compat.blit(g, COVER, 0, 0, 0f, 0f, PW, CH, PW, CH);
            g.pose().popMatrix();
            g.nextStratum();
            shine(SLAM + .04, .42, 70 / 3f, 110);
            return;
        }
        if (flip < 1) {
            g.pose().pushMatrix();
            g.pose().translate(spine - SPINE, 0);
            menu.run();
            g.pose().popMatrix();
        } else {
            shadow(spine - (float) (PW * (1 - shut)), spine + PW + 4);
            page(BLANK_R, spine, 0, -1);
        }
        g.nextStratum();
        float angle = (float) (Math.PI * (1 - shut));
        if (shut <= 0) {
            if (flip > 0) page(BLANK_L, spine - PW, 0, -1);
        } else if (angle > Math.PI / 2) {
            bend(BLANK_L, 0, PH, angle, -.30f);
        } else {
            bend(COVER, CY, CH, angle, -.30f);
        }
        if (flip <= 0 || flip >= 1) return;
        g.nextStratum();
        float turn = (float) (Math.PI * (1 - soft(flip)));
        if (turn <= Math.PI / 2) {
            bend(BLANK_R, 0, PH, turn, BEND);
        } else {
            bend(BLANK_L, 0, PH, turn, BEND);
            writing(menu, turn);
        }
    }

    /** Die Schrift der linken Seite blättert mit: auf die Breite der gebogenen Seite zusammengeschoben. */
    private void writing(Runnable menu, float turn) {
        int steps = PW;
        double[] edge = new double[steps + 1];
        for (int i = 0; i < steps; i++) {
            edge[i + 1] = edge[i] - Math.cos(lean((i + .5) / steps, turn, BEND));
        }
        int from = (int) SPINE - RIGHT, to = (int) SPINE - LEFT;
        double near = spine - edge[from], far = spine - edge[to];
        double squeeze = (near - far) / (RIGHT - LEFT);
        if (squeeze < .06) return;
        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate((float) (far - LEFT * squeeze), 0);
        g.pose().scale((float) squeeze, 1);
        g.enableScissor(LEFT, TOP, RIGHT, BOTTOM);
        menu.run();
        g.disableScissor();
        g.pose().popMatrix();
        // Schatten der Biegung auch über der Schrift
        g.nextStratum();
        for (int i = from; i < to; i += 9) {
            int end = Math.min(to, i + 9);
            int dark = (int) (255 * (1 - light(lean((i + end) / 2.0 / steps, turn, BEND))));
            int x0 = (int) Math.round(spine - edge[end]), x1 = (int) Math.round(spine - edge[i]);
            if (x1 > x0 && dark > 0) g.fill(x0, TOP, x1, BOTTOM, dark << 24);
        }
    }
}
