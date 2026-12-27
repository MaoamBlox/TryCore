package net.trycore;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/**
 * Haustiere, Flügel und Auren als Vierecke. Keine Minecraft-Klassen: Welt und Menü-Vorschau
 * zeichnen dieselbe Form. Einheit ist 1/16 Block, die Figur steht im Ursprung und schaut nach +z.
 */
final class Cosmetics {
    private Cosmetics() {}

    interface Sink {
        /** p: 4 Ecken (x,y,z), gegen den Uhrzeigersinn von außen. glow = leuchtet im Dunkeln. */
        void quad(float[] p, float nx, float ny, float nz, int rgb, boolean glow);
    }

    private static final int FRONT = 0, BACK = 1, RIGHT = 2, LEFT = 3, TOP = 4, BOTTOM = 5;
    /** Eine Runde aller Bewegungen in Sekunden. */
    private static final double LOOP = 1.92, TAU = Math.PI * 2;

    private record Quad(int group, int dir, float[] box, int color, int blink) {}

    private record Pet(int species, int accessory, Quad[][] poses) {}

    static final String[] HUES = {"Rot", "Orange", "Gold", "Grün", "Türkis", "Blau", "Lila", "Pink"};
    private static final float[] HUE_VALUES = {0f, .08f, .13f, .33f, .48f, .6f, .76f, .9f};
    static final String[] PARTICLES = {"Herzen", "Sterne", "Noten", "Flocken", "Blasen", "Blitze", "Blüten", "Münzen",
            "Funken", "Kristalle", "Schmetterlinge", "Fledermäuse", "Blätter", "Seelen", "Schwerter", "Fragezeichen",
            "Kleeblätter", "Diamanten", "Glühwürmchen", "Konfetti"};
    private static final String[][] SHAPES = {
            {"12.11", "11111", ".111.", "..1.."}, {"..1..", "11111", ".121.", ".1.1."},
            {"..111", "..1.1", "..1..", "111..", "111.."}, {"1.1.1", ".111.", "11211", ".111.", "1.1.1"},
            {".111.", "12..1", "1...1", "1...1", ".111."}, {"..11", ".11.", "1111", "..1.", ".1.."},
            {".1.1.", "11211", ".121.", "11.11"}, {".111.", "11211", "11211", "11211", ".111."},
            {"..1..", "..1..", "11211", "..1..", "..1.."}, {"..2..", ".211.", ".211.", ".111.", "..1.."},
            {"11.11", "12121", ".121.", "11.11"}, {"1...1", "11211", "1.1.1"},
            {"...11", ".1121", ".121.", "121..", "2...."}, {".111.", "12121", "11111", "11111", "1.1.1"},
            {"....2", "...2.", "1.2..", ".1...", "1.1.."}, {".111.", "1...1", "...1.", "..1..", ".....", "..1.."},
            {".1.1.", "11111", ".121.", "11111", ".1.1."}, {".111.", "12111", ".111.", "..1.."},
            {"1.", "2."}, {"12"}};
    static final String[] PALETTES = {"Feuer", "Eis", "Gift", "Magie", "Gold", "Rosa", "Nacht"};
    static final int[][] PALETTE_COLORS = {{0xF84828, 0xFFD048}, {0x60C8F8, 0xF0FCFF}, {0x58E838, 0xE8FF90},
            {0xB050F0, 0xFFB0F8}, {0xF8C428, 0xFFF4B0}, {0xF868A8, 0xFFE0F0}, {0x4858C8, 0xC8D8FF}};
    private static final int[] RAINBOW = {0xE83C3C, 0xF89C28, 0xF8E438, 0x40C850, 0x3090F0, 0x9050E0};

    private static String[] species, accessories, names;
    private static Pet[] pets;
    private static String[] wingNames;
    private static byte[][] wingPixels;
    private static int[][] wingList;      // Form, Farbton (-1 = Original)
    private static int[][] auraList;      // Partikel, Farbe
    private static final Map<Integer, List<float[]>> WING_MESHES = new HashMap<>();
    private static boolean tried;

    /** Lädt die Formen beim ersten Mal. false, wenn die Datei fehlt oder kaputt ist. */
    static synchronized boolean ready() {
        if (pets != null) return true;
        if (tried) return false;
        tried = true;
        try (InputStream raw = Cosmetics.class.getResourceAsStream("/assets/trycore/cosmetics.bin")) {
            if (raw == null) throw new IOException("cosmetics.bin fehlt");
            read(new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw))));
            return true;
        } catch (IOException | RuntimeException e) {
            pets = null;
            System.err.println("[TryCore] Kosmetik nicht geladen: " + e);
            return false;
        }
    }

    private static void read(DataInputStream in) throws IOException {
        if (in.readInt() != 0x54434B31) throw new IOException("falsches Format");
        species = strings(in, in.readUnsignedByte());
        accessories = strings(in, in.readUnsignedByte());
        names = strings(in, in.readUnsignedShort());
        Pet[] list = new Pet[in.readUnsignedShort()];
        for (int i = 0; i < list.length; i++) {
            int kind = in.readUnsignedByte();
            in.readUnsignedByte();   // Farbe, steckt schon in den Vierecken
            int accessory = in.readUnsignedByte();
            list[i] = new Pet(kind, accessory, new Quad[][]{quads(in), quads(in)});
        }
        int wings = in.readUnsignedByte();
        wingNames = new String[wings];
        wingPixels = new byte[wings][80 * 80 * 4];
        for (int i = 0; i < wings; i++) {
            wingNames[i] = in.readUTF();
            in.readFully(wingPixels[i]);
        }
        wingList = new int[in.readUnsignedShort()][];
        for (int i = 0; i < wingList.length; i++) wingList[i] = new int[]{in.readUnsignedByte(), in.readByte()};
        auraList = new int[in.readUnsignedShort()][];
        for (int i = 0; i < auraList.length; i++) {
            auraList[i] = new int[]{in.readUnsignedByte(), in.readUnsignedByte()};
        }
        pets = list;
    }

    private static String[] strings(DataInputStream in, int count) throws IOException {
        String[] out = new String[count];
        for (int i = 0; i < count; i++) out[i] = in.readUTF();
        return out;
    }

    private static Quad[] quads(DataInputStream in) throws IOException {
        Quad[] out = new Quad[in.readUnsignedShort()];
        for (int i = 0; i < out.length; i++) {
            int group = in.readUnsignedByte(), dir = in.readUnsignedByte();
            float[] box = new float[6];
            for (int k = 0; k < 6; k++) box[k] = in.readShort() / 64f;
            int color = rgb(in);
            out[i] = new Quad(group, dir, box, color, (group & 16) != 0 ? rgb(in) : color);
        }
        return out;
    }

    private static int rgb(DataInputStream in) throws IOException {
        return in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
    }

    // ---------- Namen ----------

    static int petCount() {
        return ready() ? pets.length : 0;
    }

    static int wingCount() {
        return ready() ? wingList.length : 0;
    }

    static int auraCount() {
        return ready() ? auraList.length : 0;
    }

    static String petKind(int i) {
        return species[pets[i].species];
    }

    static String petAccessory(int i) {
        return accessories[pets[i].accessory];
    }

    static String petDefaultName(int i) {
        return names[i * 7 % names.length];
    }

    static String wingLabel(int i) {
        int hue = wingList[i][1];
        return wingNames[wingList[i][0]] + (hue < 0 ? "" : " " + HUES[hue]);
    }

    static String wingShape(int i) {
        return wingNames[wingList[i][0]];
    }

    static String auraLabel(int i) {
        return PARTICLES[auraList[i][0]];
    }

    static String auraPalette(int i) {
        return PALETTES[auraList[i][1]];
    }

    /** Die Farbe zu einem Flügel-Farbton, für die Farbfelder im Menü. */
    static int hueColor(int hue) {
        return hsv(HUE_VALUES[hue], .72f, .95f);
    }

    // ---------- Umrechnen ----------

    /** Verkleinert und verschiebt alles, was danach gezeichnet wird. */
    static Sink moved(Sink to, double scale, double x, double y, double z) {
        return (p, nx, ny, nz, rgb, glow) -> {
            float[] q = new float[12];
            for (int i = 0; i < 12; i += 3) {
                q[i] = (float) (p[i] * scale + x);
                q[i + 1] = (float) (p[i + 1] * scale + y);
                q[i + 2] = (float) (p[i + 2] * scale + z);
            }
            to.quad(q, nx, ny, nz, rgb, glow);
        };
    }

    /** Dreht um die Hochachse. Winkel wie die Blickrichtung in Minecraft. */
    static Sink turned(Sink to, double degrees) {
        float cos = (float) Math.cos(Math.toRadians(degrees)), sin = (float) Math.sin(Math.toRadians(degrees));
        return (p, nx, ny, nz, rgb, glow) -> {
            float[] q = new float[12];
            for (int i = 0; i < 12; i += 3) {
                q[i] = p[i] * cos - p[i + 2] * sin;
                q[i + 1] = p[i + 1];
                q[i + 2] = p[i] * sin + p[i + 2] * cos;
            }
            to.quad(q, nx * cos - nz * sin, ny, nx * sin + nz * cos, rgb, glow);
        };
    }

    private static float[] side(int dir, float x0, float y0, float z0, float x1, float y1, float z1) {
        return switch (dir) {
            case FRONT -> new float[]{x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1};
            case BACK -> new float[]{x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0};
            case RIGHT -> new float[]{x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1};
            case LEFT -> new float[]{x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0};
            case TOP -> new float[]{x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0};
            default -> new float[]{x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1};
        };
    }

    private static void emit(Sink s, int dir, float[] p, int rgb, boolean glow) {
        float nx = dir == RIGHT ? 1 : dir == LEFT ? -1 : 0;
        float ny = dir == TOP ? 1 : dir == BOTTOM ? -1 : 0;
        float nz = dir == FRONT ? 1 : dir == BACK ? -1 : 0;
        s.quad(p, nx, ny, nz, rgb, glow);
    }

    static void box(Sink s, double x, double y, double z, double w, double h, double d, int rgb, boolean glow) {
        for (int dir = 0; dir < 6; dir++) {
            emit(s, dir, side(dir, (float) x, (float) y, (float) z, (float) (x + w), (float) (y + h),
                    (float) (z + d)), rgb, glow);
        }
    }

    // ---------- Haustiere ----------

    /** walking: Beine laufen. sit: Sitzhaltung für die Schulter. Die Füße stehen bei y = 0. */
    static void pet(int index, boolean sit, double time, boolean walking, Sink s) {
        if (!ready() || index < 0 || index >= pets.length) return;
        double phase = TAU * time * 1.6;
        boolean blink = (time + index * .37) % 3.2 < .14;
        double bob = walking ? .35 * Math.abs(Math.sin(phase)) : .15 * Math.sin(TAU * time / LOOP * 3);
        double wag = (walking ? .5 : 1.1) * Math.sin(TAU * time * (walking ? 1.6 : 1.04));
        for (Quad q : pets[index].poses[sit ? 1 : 0]) {
            int group = q.group & 15;
            double dx = 0, dy = bob, dz = 0;
            if (walking && (group == 1 || group == 2)) {
                int turn = group == 1 ? 1 : -1;
                dz = .9 * Math.sin(phase) * turn;
                dy = Math.max(0, .8 * Math.cos(phase) * turn);
            } else if (group == 1 || group == 2) {
                dy = 0;
            } else if (group == 3) {
                dx = wag * Math.max(.3, (q.box[1] - 4) / 3);
            }
            float[] b = q.box;
            emit(s, q.dir, side(q.dir, (float) (b[0] + dx), (float) (b[1] + dy), (float) (b[2] + dz),
                    (float) (b[3] + dx), (float) (b[4] + dy), (float) (b[5] + dz)), blink ? q.blink : q.color, false);
        }
    }

    // ---------- Flügel ----------

    /** hue: -1 = Farbe aus der Liste, sonst einer der acht Farbtöne. */
    static void wings(int index, int hue, double time, Sink s) {
        if (!ready() || index < 0 || index >= wingList.length) return;
        int shape = wingList[index][0];
        int tone = hue >= 0 ? hue : wingList[index][1];
        // Schlag: Mitte, Weite, Schläge pro Runde, je nach Art
        double middle, range, beats;
        if (shape < 20) {
            middle = .45; range = .5; beats = 2;
        } else if (shape < 30) {
            middle = .5; range = .6; beats = 1;
        } else if (shape < 38) {
            middle = .6; range = .7; beats = 2;
        } else if (shape < 44) {
            middle = .45; range = .55; beats = 6;
        } else if (shape < 52) {
            middle = .4; range = .3; beats = 1;
        } else {
            middle = .42; range = .36; beats = 2;
        }
        double flap = middle + range * Math.sin(TAU * time / LOOP * beats);
        double cos = Math.cos(flap), sin = Math.sin(flap), u = .36;
        List<float[]> mesh = mesh(shape, tone);
        for (int side = -1; side <= 1; side += 2) {
            for (float[] m : mesh) {
                // m: 4 Punkte (Spalte, Zeile, Dicke), Art, Farbe
                float[] p = new float[12];
                for (int k = 0; k < 4; k++) {
                    double dx = (m[k * 3] - 5.5) * u, thick = m[k * 3 + 2] * .16;
                    p[k * 3] = (float) (side * (1 + dx * cos + thick * sin));
                    p[k * 3 + 1] = (float) (21 - (m[k * 3 + 1] - 41) * u + dx * .12);
                    p[k * 3 + 2] = (float) (-2.7 - dx * sin + thick * cos);
                }
                double ax = p[3] - p[0], ay = p[4] - p[1], az = p[5] - p[2];
                double bx = p[6] - p[0], by = p[7] - p[1], bz = p[8] - p[2];
                double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
                double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (length < 1e-9) continue;
                // Die gespiegelte Seite läuft andersherum: Ecken tauschen. Die Normale spiegelt sich mit.
                if (side < 0) {
                    for (int k = 0; k < 3; k++) {
                        float swap = p[3 + k];
                        p[3 + k] = p[9 + k];
                        p[9 + k] = swap;
                    }
                    double cx = p[3] - p[0], cy = p[4] - p[1], cz = p[5] - p[2];
                    double ex = p[6] - p[0], ey = p[7] - p[1], ez = p[8] - p[2];
                    nx = cy * ez - cz * ey; ny = cz * ex - cx * ez; nz = cx * ey - cy * ex;
                }
                s.quad(p, (float) (nx / length), (float) (ny / length), (float) (nz / length), (int) m[12], false);
            }
        }
    }

    /** Fasst gleiche Farben zu Rechtecken zusammen. Wird je Form und Farbton nur einmal gerechnet. */
    private static List<float[]> mesh(int shape, int tone) {
        return WING_MESHES.computeIfAbsent(shape * 16 + tone + 1, key -> {
            int[][] grid = new int[80][80];
            byte[] px = wingPixels[shape];
            for (int j = 0; j < 80; j++) {
                for (int i = 0; i < 80; i++) {
                    int at = (j * 80 + i) * 4;
                    if ((px[at + 3] & 255) <= 100) {
                        grid[j][i] = -1;
                        continue;
                    }
                    int color = (px[at] & 255) << 16 | (px[at + 1] & 255) << 8 | px[at + 2] & 255;
                    if (tone >= 0) color = shifted(color, HUE_VALUES[tone]);
                    // Winzige Unterschiede gleich machen, das spart viele Vierecke
                    grid[j][i] = color & 0xF0F0F0 | 0x080808;
                }
            }
            List<float[]> out = new ArrayList<>();
            boolean[][] used = new boolean[80][80];
            for (int j = 0; j < 80; j++) {
                for (int i = 0; i < 80; i++) {
                    int c = grid[j][i];
                    if (c < 0 || used[j][i]) continue;
                    int i2 = i + 1;
                    while (i2 < 80 && grid[j][i2] == c && !used[j][i2]) i2++;
                    int j2 = j + 1;
                    rows:
                    while (j2 < 80) {
                        for (int a = i; a < i2; a++) {
                            if (grid[j2][a] != c || used[j2][a]) break rows;
                        }
                        j2++;
                    }
                    for (int b = j; b < j2; b++) {
                        for (int a = i; a < i2; a++) used[b][a] = true;
                    }
                    out.add(new float[]{i, j2, 1, i2, j2, 1, i2, j, 1, i, j, 1, c});
                    out.add(new float[]{i2, j2, -1, i, j2, -1, i, j, -1, i2, j, -1, c});
                }
            }
            // Kanten rundherum, damit die Flügel von der Seite nicht verschwinden
            for (int j = 0; j < 80; j++) {
                for (int i = 0; i < 80; i++) {
                    int c = grid[j][i];
                    if (c < 0) continue;
                    if (j == 0 || grid[j - 1][i] < 0) out.add(new float[]{i, j, 1, i + 1, j, 1, i + 1, j, -1, i, j, -1, c});
                    if (j == 79 || grid[j + 1][i] < 0) {
                        out.add(new float[]{i, j + 1, -1, i + 1, j + 1, -1, i + 1, j + 1, 1, i, j + 1, 1, c});
                    }
                    if (i == 0 || grid[j][i - 1] < 0) out.add(new float[]{i, j + 1, -1, i, j + 1, 1, i, j, 1, i, j, -1, c});
                    if (i == 79 || grid[j][i + 1] < 0) {
                        out.add(new float[]{i + 1, j + 1, 1, i + 1, j + 1, -1, i + 1, j, -1, i + 1, j, 1, c});
                    }
                }
            }
            return out;
        });
    }

    private static int shifted(int color, float hue) {
        int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float s = max == 0 ? 0 : (max - min) / (float) max;
        if (max > 40) s = Math.min(1, s * .5f + 120 / 255f);
        return hsv(hue, s, max / 255f);
    }

    private static int hsv(float h, float s, float v) {
        float sector = (h - (float) Math.floor(h)) * 6, part = sector - (int) sector;
        float p = v * (1 - s), q = v * (1 - s * part), t = v * (1 - s * (1 - part));
        float[] c = switch ((int) sector) {
            case 0 -> new float[]{v, t, p};
            case 1 -> new float[]{q, v, p};
            case 2 -> new float[]{p, v, t};
            case 3 -> new float[]{p, q, v};
            case 4 -> new float[]{t, p, v};
            default -> new float[]{v, p, q};
        };
        return Math.round(c[0] * 255) << 16 | Math.round(c[1] * 255) << 8 | Math.round(c[2] * 255);
    }

    // ---------- Auren ----------

    /**
     * palette: -1 = Farbe aus der Liste. (rx, rz) zeigt nach rechts vom Betrachter, damit die Bildchen
     * immer zu ihm gedreht sind.
     */
    static void aura(int index, int palette, double time, double rx, double rz, boolean particles, Sink s) {
        if (!ready() || index < 0 || index >= auraList.length) return;
        int shape = auraList[index][0];
        int tone = palette >= 0 ? palette : auraList[index][1];
        int first = PALETTE_COLORS[tone][0], second = PALETTE_COLORS[tone][1];
        boolean confetti = shape == 19, fireflies = shape == 18;
        double phase = TAU * time / LOOP * .5;
        if (particles) {
            Random random = new Random(shape * 17L + 3);
            int count = fireflies ? 22 : confetti ? 34 : 12;
            String[] rows = SHAPES[shape];
            for (int k = 0; k < count; k++) {
                double angle = k * 2.39996 + phase, radius = 10 + random.nextDouble() * 3;
                double y = 3 + (k + .5) / count * 31 + 1.3 * Math.sin(TAU * time / LOOP * 2 + k);
                double size = (fireflies ? 1.1 : confetti ? .9 : 1) * (1 + .1 * Math.sin(TAU * time / LOOP * 3 + k * 2));
                double cx = Math.sin(angle) * radius, cz = Math.cos(angle) * radius * .85;
                for (int j = 0; j < rows.length; j++) {
                    int length = rows[j].length();
                    for (int i = 0; i < length; i++) {
                        char ch = rows[j].charAt(i);
                        if (ch == '.') continue;
                        int color = confetti ? (ch == '1' ? RAINBOW[(k + tone) % 6] : second) : ch == '1' ? first : second;
                        double left = (i - length / 2.0) * size, top = y + (rows.length / 2.0 - j) * size;
                        square(s, cx + rx * left, top, cz + rz * left, rx * size, rz * size, size, color);
                    }
                }
            }
        }
        // Ring auf dem Boden
        for (int k = 0; k < 36; k++) {
            double angle = k / 36.0 * TAU + phase / 6;
            double x = Math.sin(angle) * 11, z = Math.cos(angle) * 11;
            box(s, x - .6, 0, z - .6, 1.2, .35, 1.2, k % 2 == 1 ? first : second, true);
        }
    }

    /** Ein senkrechtes Quadrat, von beiden Seiten sichtbar. */
    private static void square(Sink s, double x, double y, double z, double wx, double wz, double h, int color) {
        float x0 = (float) x, y0 = (float) y, z0 = (float) z;
        float x1 = (float) (x + wx), y1 = (float) (y + h), z1 = (float) (z + wz);
        double length = Math.sqrt(wx * wx + wz * wz);
        float nx = (float) (-wz / length), nz = (float) (wx / length);
        s.quad(new float[]{x0, y0, z0, x1, y0, z1, x1, y1, z1, x0, y1, z0}, nx, 0, nz, color, true);
        s.quad(new float[]{x1, y0, z1, x0, y0, z0, x0, y1, z0, x1, y1, z1}, -nx, 0, -nz, color, true);
    }

    // ---------- Figur für die Vorschau ----------

    static void figure(Sink s) {
        int skin = 0xB8865C, shirt = 0x2FA6A6, pants = 0x3C3C9C, hair = 0x4A3020, shoe = 0x6A6A6A;
        for (int x = -4; x < 4; x += 4) {
            box(s, x, 2, -2, 4, 10, 4, pants, false);
            box(s, x, 0, -2, 4, 2, 4, shoe, false);
        }
        box(s, -4, 12, -2, 8, 12, 4, shirt, false);
        for (int x = -8; x <= 4; x += 12) {
            box(s, x, 20, -2, 4, 4, 4, shirt, false);
            box(s, x, 12, -2, 4, 8, 4, skin, false);
        }
        box(s, -4, 24, -4, 8, 6, 8, skin, false);
        box(s, -4, 30, -4, 8, 2, 8, hair, false);
        box(s, -4.2, 26, -4.2, 8.4, 4.2, 3, hair, false);
        box(s, -3, 27, 4, 2, 1, .2, 0xFFFFFF, false);
        box(s, 1, 27, 4, 2, 1, .2, 0xFFFFFF, false);
        box(s, -2, 27, 4.1, 1, 1, .2, 0x4A3CA0, false);
        box(s, 1, 27, 4.1, 1, 1, .2, 0x4A3CA0, false);
    }

    // ---------- Bild fürs Menü ----------

    /** Ein waagerechter Strich gleicher Farbe. */
    interface Runs {
        void run(int x, int y, int length, int rgb);
    }

    /** Zeichnet die Vierecke in ein kleines Bild mit Tiefenprüfung und gibt es zeilenweise aus. */
    static final class Picture implements Sink {
        private record Flat(float[] p, int rgb) {}

        private final List<Flat> quads = new ArrayList<>();
        private final double cos, sin, cosPitch, sinPitch;

        Picture(double yaw, double pitch) {
            cos = Math.cos(Math.toRadians(yaw));
            sin = Math.sin(Math.toRadians(yaw));
            cosPitch = Math.cos(Math.toRadians(pitch));
            sinPitch = Math.sin(Math.toRadians(pitch));
        }

        @Override
        public void quad(float[] p, float nx, float ny, float nz, int rgb, boolean glow) {
            float[] q = new float[12];
            for (int i = 0; i < 12; i += 3) {
                double x = p[i] * cos + p[i + 2] * sin, z = -p[i] * sin + p[i + 2] * cos, y = p[i + 1];
                q[i] = (float) x;
                q[i + 1] = (float) (y * cosPitch - z * sinPitch);
                q[i + 2] = (float) (y * sinPitch + z * cosPitch);
            }
            double facing = ny * sinPitch + (-nx * sin + nz * cos) * cosPitch;
            if (facing <= 1e-4) return;
            double light = glow ? 1 : ny > .5 ? 1.12 : ny < -.5 ? .55 : .74 + .26 * Math.abs(nz);
            int r = (int) Math.min(255, (rgb >> 16 & 255) * light), g = (int) Math.min(255, (rgb >> 8 & 255) * light);
            int b = (int) Math.min(255, (rgb & 255) * light);
            quads.add(new Flat(q, r << 16 | g << 8 | b));
        }

        /**
         * Passt alles mittig in w x h Pixel, höchstens mit most Pixeln pro Einheit. fixed: fester
         * Maßstab und feste Mitte, damit bewegte Bilder nicht wackeln.
         */
        void draw(int w, int h, double most, double[] fixed, Runs out) {
            double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
            for (Flat flat : quads) {
                for (int i = 0; i < 12; i += 3) {
                    minX = Math.min(minX, flat.p[i]);
                    maxX = Math.max(maxX, flat.p[i]);
                    minY = Math.min(minY, flat.p[i + 1]);
                    maxY = Math.max(maxY, flat.p[i + 1]);
                }
            }
            if (quads.isEmpty()) return;
            double scale = fixed != null ? fixed[0]
                    : Math.min(most, Math.min((w - 2) / (maxX - minX), (h - 2) / (maxY - minY)));
            double cx = fixed != null ? fixed[1] : (minX + maxX) / 2, cy = fixed != null ? fixed[2] : (minY + maxY) / 2;
            int[] color = new int[w * h];
            float[] depth = new float[w * h];
            java.util.Arrays.fill(color, -1);
            java.util.Arrays.fill(depth, -1e9f);
            float[] x = new float[4], y = new float[4], z = new float[4];
            for (Flat flat : quads) {
                for (int i = 0; i < 4; i++) {
                    x[i] = (float) (w / 2.0 + (flat.p[i * 3] - cx) * scale);
                    y[i] = (float) (h / 2.0 - (flat.p[i * 3 + 1] - cy) * scale);
                    z[i] = flat.p[i * 3 + 2];
                }
                triangle(color, depth, w, h, x, y, z, 0, 1, 2, flat.rgb);
                triangle(color, depth, w, h, x, y, z, 0, 2, 3, flat.rgb);
            }
            for (int row = 0; row < h; row++) {
                for (int col = 0; col < w; ) {
                    int c = color[row * w + col], end = col + 1;
                    while (end < w && color[row * w + end] == c) end++;
                    if (c >= 0) out.run(col, row, end - col, c);
                    col = end;
                }
            }
        }

        private static void triangle(int[] color, float[] depth, int w, int h, float[] x, float[] y, float[] z,
                                     int a, int b, int c, int rgb) {
            float area = (x[b] - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (y[b] - y[a]);
            if (Math.abs(area) < 1e-6f) return;
            int left = Math.max(0, (int) Math.floor(Math.min(x[a], Math.min(x[b], x[c]))));
            int right = Math.min(w - 1, (int) Math.ceil(Math.max(x[a], Math.max(x[b], x[c]))));
            int top = Math.max(0, (int) Math.floor(Math.min(y[a], Math.min(y[b], y[c]))));
            int bottom = Math.min(h - 1, (int) Math.ceil(Math.max(y[a], Math.max(y[b], y[c]))));
            for (int row = top; row <= bottom; row++) {
                for (int col = left; col <= right; col++) {
                    float px = col + .5f, py = row + .5f;
                    float u = ((x[b] - px) * (y[c] - py) - (x[c] - px) * (y[b] - py)) / area;
                    float v = ((x[c] - px) * (y[a] - py) - (x[a] - px) * (y[c] - py)) / area;
                    float t = 1 - u - v;
                    if (u < -1e-3f || v < -1e-3f || t < -1e-3f) continue;
                    float d = u * z[a] + v * z[b] + t * z[c];
                    if (d > depth[row * w + col]) {
                        depth[row * w + col] = d;
                        color[row * w + col] = rgb;
                    }
                }
            }
        }
    }
}
