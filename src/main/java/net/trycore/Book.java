package net.trycore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Das Menü als aufgeschlagenes Buch. Reines Zeichnen ohne Minecraft-Klassen: was gezeichnet wird,
 * geht an einen Canvas, Werte kommen aus Data, Klicks werden als Name zurückgemeldet.
 * Alle Maße sind "Buch-Pixel" auf einer Fläche von 640 x 360.
 */
final class Book {
    interface Canvas {
        void fill(int x1, int y1, int x2, int y2, int color);
        void text(String text, int x, int y, int color);
        int width(String text);
        /** Bild aus Minecraft (z. B. "item/bell"), w x h Buch-Pixel groß, mit Tönung. */
        void texture(String path, int x, int y, int w, int h, int tint);
        /** Das Buch selbst. */
        void background();
        /** Echtes Item nach ID oder angezeigtem Namen. */
        void item(String name, int x, int y);
        /** Selbst gemaltes Bild (argb, pw x ph Pixel), gezeigt als w x h Buch-Pixel. Je key ein Speicherplatz. */
        void image(String key, int[] argb, int pw, int ph, int x, int y, int w, int h);
        void push(float x, float y, float degrees, float scale);
        void pop();
    }

    record Line(String icon, String name, String value) {}

    /** Ein Kampf. result: 1 Sieg, -1 Tod, 0 offen. */
    record Fight(String opponent, int seconds, int result, int hits, int taken, int pops, int ownPops,
                 int apples, int pearls, double health) {}

    record Gear(String icon, double left) {}      // left < 0: leerer Platz

    static final class Data {
        boolean german = true;
        int tab;
        String player = "Spieler";
        // Preise
        boolean priceWindow, sold24, history;
        int priceSize = 100;
        String chartItem = "", chartName = "", chartPrice = "";
        double[] chart = new double[0];
        // Handel
        boolean inventoryValue, alarms, tracker, payConfirm;
        String payLimit = "500k";
        List<Line> soldToday = new ArrayList<>();
        String soldSum = "$0";
        List<Line> targets = new ArrayList<>();
        double goalPart;
        String goalText = "";
        // PvP
        boolean pvpMode, totemLock, totemCounter, ring, pop, armorWarn, toolWarn, dropGuard, effectTimer;
        int armorPercent = 10;
        List<Gear> gear = new ArrayList<>();
        String repair = "";
        int totems, kills;
        double health = 1;
        // Chat
        boolean chatSplit, timestamps, msgSound, quickReply;
        double watchSec;
        List<Fight> fights = new ArrayList<>();
        boolean fightReport;
        int wins, losses;
        String watchTime = "00:00", watchTenth = ",0", timerText = "", watchTone = "", watchKeys = "";
        boolean watchRunning, watchSound, calcButton, copied;
        int watchSize = 100, calcSize = 100;
        String calcTop = "", calcResult = "0";
        int chatSize = 100;
        String tone = "", clock = "19:48";
        List<String> privateLines = new ArrayList<>();
        boolean canAccept;
        // Allgemein
        String colour = "#2E86FF", shareStatus = "", version = "", newest = "";
        boolean joinAnim, updateHint;
        int bookSize = 100, backupDays;
        // Extras
        boolean nameAlarm, crosshair, outline;
        List<String> notes = new ArrayList<>(), commands = new ArrayList<>();
        String crossPixels = "";
        int crossColor = 0x00FF88;
        // Statistik und Orders
        int days = 1;
        String earned = "$0", spent = "$0", balance = "+$0";
        boolean plus = true;
        double[] in = new double[7], out = new double[7];
        String[] dayLabels = new String[7];
        String[] income = {"$0", "$0", "$0"}, costs = {"$0", "$0", "$0", "$0"};
        String delivered = "0", received = "$0";
        int kinds, page, pages = 1, filled;
        List<Line> orders = new ArrayList<>();
        boolean sure;
        // Kosmetik
        int cosSub, cosPage, cosPet = -1, cosWing = -1, cosWingHue = -1, cosAura = -1, cosAuraPalette = -1;
        boolean cosShoulder, cosLogo = true;
        String cosName = "";
        double time;
        // Willkommen zurück
        boolean welcome, hasReport;
        int awayMinutes = 5;
        List<Line> report = new ArrayList<>();
        long awayFor;
        String playTime = "0 min";
    }

    static final int[] SWATCHES = {0x2E86FF, 0x8C2A35, 0x2F9D55, 0xA855F7, 0xE6A23C, 0xE0559A, 0x35C4C4};
    static final String[] TREASURES = {"diamond", "emerald", "gold_ingot", "iron_ingot", "redstone", "lapis_lazuli"};
    private static final int BX = 84, BY = 8, BW = 492, PX = 96, PY = 18, PW = 468, PH = 322;
    private static final int MID = PX + PW / 2, LX = PX + 18, RX = MID + 18, CW = PW / 2 - 36;
    private static final int LC = PX + PW / 4, RC = MID + PW / 4;
    private static final int INK = 0xFF33241A, SOFT = 0xFF8B7355, RED = 0xFF9C2F2A, LINE = 0xFFD3BD8E,
            CREAM = 0xFFFBEECB, SAND = 0xFFF0D9A0, GOOD = 0xFF8FF5B8, BAD = 0xFFFF8A7A, GOLD = 0xFFE6BD55,
            WINE = 0xFF4A1822, DARKGREEN = 0xFF2F7D4F, BROWN = 0xFF8A6420, TAG = 0xFFFFF6DC;
    private static final String[] TAB_ICONS = {"name_tag", "emerald", "diamond_sword", "writable_book", "comparator",
            "nether_star", "filled_map", "bundle", "oak_door", "clock_00", "calc", "writable_book", "cup", "golden_helmet"};
    private static final int[] TAB_COLOURS = {0xFF7D8F5A, 0xFF3F7D63, 0xFF9C2F2A, 0xFF4A6A8F, 0xFF7A6A55,
            0xFF6E5187, 0xFFB08A3E, 0xFF8C5A36, 0xFF5D6B6B, 0xFF8A5E2C, 0xFF2F6E68, 0xFF5B63C4, 0xFF7A2E2E, 0xFFA8486C};

    /** Reihenfolge der Lesezeichen: Geld, Kampf, Chat, Werkzeuge, Sonstiges. Die Zahlen sind die Seiten-Nummern. */
    private static final int[] ORDER = {0, 1, 7, 6, 2, 12, 13, 3, 8, 10, 9, 5, 4, 11};

    private final Canvas c;
    private final Data d;
    private final int mx, my;
    /** Was unter der Maus liegt (null = nichts) und dessen Erklärung. */
    String hit;
    String[] tip;

    Book(Canvas canvas, Data data, int mouseX, int mouseY) {
        c = canvas;
        d = data;
        mx = mouseX;
        my = mouseY;
    }

    private String t(String de, String en) {
        return d.german ? de : en;
    }

    void draw() {
        c.background();
        tabs();
        switch (d.tab) {
            case 1 -> trade();
            case 2 -> pvp();
            case 3 -> chat();
            case 4 -> general();
            case 5 -> extras();
            case 6 -> statistics();
            case 7 -> orders();
            case 8 -> comeback();
            case 9 -> watch();
            case 10 -> calc();
            case 11 -> discord();
            case 12 -> fights();
            case 13 -> cosmetics();
            default -> prices();
        }
        int page = 0;
        while (page < ORDER.length - 1 && ORDER[page] != d.tab) page++;
        center(LC, PY + PH - 13, String.valueOf(page * 2 + 1), SOFT);
        center(RC, PY + PH - 13, String.valueOf(page * 2 + 2), SOFT);
        c.texture("item/feather", PX + PW - 31, PY + 5, 32, 32, 0x6E000000);
        c.texture("item/feather", PX + PW - 34, PY + 1, 32, 32, -1);
        // Lesezeichen zum Schließen, oben links über dem Buch
        boolean close = over(BX + 6, BY - 8, 14, 12, "close", t("Buch schließen", "Close the book"));
        cut(BX + 6, BY - 8, 14, 12, close ? 0xFFC4564A : RED, 2);
        text("x", BX + 10, BY - 6, CREAM);
    }

    private void tabs() {
        String[] names = {t("Preise", "Prices"), t("Handel", "Trading"), "PvP", "Chat", t("Allgemein", "General"),
                "Extras", t("Statistik", "Statistics"), "Orders", t("Willkommen zurück", "Welcome back"),
                t("Stoppuhr", "Stopwatch"), t("Rechner", "Calculator"), "Discord", t("Kampf-Bericht", "Fight report"),
                t("Kosmetik", "Cosmetics")};
        for (int k = 0; k < ORDER.length; k++) {
            int i = ORDER[k];
            int y = BY + 13 + k * 23, w = i == d.tab ? 34 : 24, x = BX + BW;
            boolean hover = over(x, y, w, 21, "tab:" + i, names[i]);
            if (hover && i != d.tab) w = 28;
            fill(x, y + 2, w - 2, 21, 0x6E000000);
            fill(x, y, w - 3, 21, TAB_COLOURS[i]);
            fill(x + w - 3, y + 1, 1, 19, TAB_COLOURS[i]);
            fill(x + w - 2, y + 2, 1, 17, TAB_COLOURS[i]);
            fill(x + w - 1, y + 3, 1, 15, TAB_COLOURS[i]);
            fill(x, y + 1, w - 4, 1, 0x50FFFFFF);
            if (TAB_ICONS[i].equals("calc")) calcIcon(x + w - 23, y);
            else if (TAB_ICONS[i].equals("cup")) cup(x + w - 21, y + 2);
            else item(TAB_ICONS[i], x + w - 22, y + 2);
        }
    }

    // ---------- Seiten ----------

    private void prices() {
        banners(t("Preise", "Prices"), "emerald", t("Fenster", "Window"), "painting");
        big("diamond", LC - 48, PY + 60, 24);
        row(LX, 0, "oak_sign", t("Preisfenster", "Price window"), t("Neben dem Inventar", "Next to inventory"),
                "priceWindow", t("Sell-Preis, Verkäufe und Preisverlauf.", "Sell price, sales and history."));
        seal(LX, 0, d.priceWindow);
        row(LX, 1, "gold_ingot", t("Verkauft 24 h", "Sold 24 h"), t("Zeile im Fenster", "Line in window"),
                "sold24", t("Wie oft das Item verkauft wurde.", "How often the item was sold."));
        seal(LX, 1, d.sold24);
        tag(LX, 1, t("Verkauft 24 h", "Sold 24 h"), "24h", BROWN);
        row(LX, 2, "clock_00", t("Letzte Preise", "Recent prices"), t("Mit Datum anzeigen", "Show with date"),
                "history", t("Die drei letzten Preise mit Datum.", "The last three prices with date."));
        seal(LX, 2, d.history);

        row(RX, 0, "painting", t("Größe", "Size"), t("Preisfenster: ", "Window: ") + d.priceSize + " %",
                "size:0", t("Klick: wieder 100 %", "Click: back to 100 %"));
        int x = button(RX + CW, rowY(0) + 5, "+", "size:+", t("Größer", "Larger"));
        button(x - 3, rowY(0) + 5, "-", "size:-", t("Kleiner", "Smaller"));
        row(RX, 1, "compass_00", t("Position", "Position"), t("Fenster", "Window"),
                "movePrice", t("Wohin das Preisfenster soll.", "Where the price window goes."));
        x = button(RX + CW, rowY(1) + 5, t("Verschieben", "Move"), "movePrice", t("Fenster verschieben", "Move it"));
        button(x - 3, rowY(1) + 5, t("Links", "Left"), "priceLeft", t("Wieder nach links", "Back to the left"));

        panel(RX, PY + 128, 100, t("Preisverlauf", "Price history"), true);
        if (!d.chartItem.isEmpty()) c.item(d.chartItem, RX + 8, PY + 138);
        text(clip(d.chartName, 120), RX + 28, PY + 142, CREAM);
        textRight(d.chartPrice, RX + CW - 8, PY + 142, GOOD);
        for (int k = 0; k < 4; k++) fill(RX + 10, PY + 164 + k * 17, CW - 19, 1, 0xFF6E2C38);
        if (d.chart.length < 2) {
            center(RX + CW / 2, PY + 190, t("Noch keine Daten", "No data yet"), SAND);
        } else {
            double min = d.chart[0], max = d.chart[0];
            for (double v : d.chart) {
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
            int lastX = 0, lastY = 0;
            for (int i = 0; i < d.chart.length; i++) {
                int px = RX + 12 + i * (CW - 24) / (d.chart.length - 1);
                int py = max == min ? PY + 190 : (int) Math.round(PY + 216 - (d.chart[i] - min) / (max - min) * 48);
                if (i > 0) line(lastX, lastY, px, py, 0xFF4FD98A, 2);
                lastX = px;
                lastY = py;
            }
            for (int i = 0; i < d.chart.length; i++) {
                int px = RX + 12 + i * (CW - 24) / (d.chart.length - 1);
                int py = max == min ? PY + 190 : (int) Math.round(PY + 216 - (d.chart[i] - min) / (max - min) * 48);
                fill(px - 1, py - 1, 4, 4, GOLD);
            }
        }
        sticky(LC, PY + 170, t("Erst gucken,", "Look first,"), t("dann verkaufen!", "then sell!"));
        stamp(LX + 100, PY + 236, "TRYCITY");
        for (int k = 0; k < TREASURES.length; k++) {
            over(LX + 6 + k * 30, PY + 270, 24, 24, "treasure:" + k, (String[]) null);
            cut(LX + 6 + k * 30, PY + 270, 24, 24, 0xFFD9C494, 4);
            item(TREASURES[k], LX + 10 + k * 30, PY + 274);
        }
        text(t("meine Schätze", "my treasures"), LX + 40, PY + 297, SOFT);
        slip(RX + 20, PY + 252, t("Kurve hoch = gut!", "Line up = good!"), "emerald", 0xFFD9EFD2, 2.5f);
        flower("dandelion", "gold_nugget");
    }

    private void trade() {
        banners(t("Handel", "Trading"), "emerald", t("Heute", "Today"), "gold_ingot");
        big("emerald", LC - 48, PY + 70, 24);
        row(LX, 0, "emerald", t("Inventarwert", "Inventory value"), t("Inventar und Kisten", "Inventory, chests"),
                "inventoryValue", t("Zeigt, was alles beim Sell wert ist.", "Shows what everything is worth."));
        seal(LX, 0, d.inventoryValue);
        row(LX, 1, "bell", t("Preisalarm", "Price alert"), t("Bei Wunschpreis", "At target price"),
                "alarms", t("Meldet sich, wenn der Sell-Preis", "Tells you when the sell price"),
                t("dein Ziel erreicht.", "reaches your target."));
        seal(LX, 1, d.alarms);
        gear(LX, 1, "openAlarms");
        tag(LX, 1, t("Preisalarm", "Price alert"), "!", 0xFFB0302A);
        row(LX, 2, "name_tag", "Tracker", t("Heute mit /sell", "Today with /sell"),
                "tracker", t("Zeigt, was du heute verkauft hast.", "Shows what you sold today."));
        seal(LX, 2, d.tracker);
        button(LX + CW - 18, rowY(2) + 5, t("Verschieben", "Move"), "moveTracker", t("Tracker verschieben", "Move it"));
        row(LX, 3, "diamond", t("Zahl-Bestätigung", "Pay confirm"), t("Bei großen /pay", "For big /pay"),
                "payLimit", t("Ab diesem Betrag /pay zweimal.", "From this amount send /pay twice."),
                t("Klick zum Ändern.", "Click to change."));
        button(LX + CW, rowY(3) + 5, d.payConfirm ? d.payLimit : t("Aus", "Off"), "payLimit",
                t("Klick zum Ändern", "Click to change"));

        panel(RX, PY + 54, 108, t("Heute verkauft", "Sold today"), true);
        if (d.soldToday.isEmpty()) center(RX + CW / 2, PY + 90, t("Noch nichts", "Nothing yet"), SAND);
        for (int k = 0; k < Math.min(4, d.soldToday.size()); k++) {
            Line line = d.soldToday.get(k);
            c.item(line.icon(), RX + 8, PY + 64 + k * 20);
            text(clip(line.name(), CW - 44 - c.width(line.value())), RX + 28, PY + 68 + k * 20, CREAM);
            textRight(line.value(), RX + CW - 8, PY + 68 + k * 20, GOOD);
        }
        fill(RX + 10, PY + 145, CW - 19, 1, GOLD);
        entry(RX, PY + 149, t("Zusammen", "Total"), d.soldSum, GOLD, CREAM);
        button(RX + CW - 8, PY + 163, t("Auf 0", "Reset"), "resetSales",
                t("Zahlen von heute löschen", "Clear today's numbers"));

        panel(RX, PY + 186, 50, t("Wunschpreise", "Target prices"), false);
        over(RX, PY + 186, CW, 50, "openAlarms", t("Klick: Wunschpreise eintragen", "Click: enter prices"));
        if (d.targets.isEmpty()) center(RX + CW / 2, PY + 207, t("Hier klicken zum Eintragen", "Click to add"), SOFT);
        for (int k = 0; k < Math.min(2, d.targets.size()); k++) {
            Line line = d.targets.get(k);
            text(clip(line.name(), CW - 30 - c.width(line.value())), RX + 10, PY + 197 + k * 18, INK);
            textRight(line.value(), RX + CW - 10, PY + 197 + k * 18, DARKGREEN);
        }
        sticky(LC, PY + 196, t("Vor dem /pay:", "Before /pay:"), t("Name prüfen!", "Check the name!"));
        over(LX, PY + 244, CW, 20, "goal", t("Tagesziel: ", "Daily goal: ") + d.goalText,
                t("Klick zum Ändern", "Click to change"));
        text(t("Ziel heute:", "Goal today:"), LX + 4, PY + 250, INK);
        cut(LX + 70, PY + 248, 110, 11, BROWN, 2);
        cut(LX + 71, PY + 249, 108, 9, 0xFFF3E2B4, 2);
        int part = (int) Math.round(106 * Math.min(1, d.goalPart));
        if (part > 4) cut(LX + 72, PY + 250, part, 7, DARKGREEN, 2);
        for (int k = 0; k < 9; k++) item("gold_nugget", LX + 4 + k * 17, PY + 270);
        text(t("Jeder Coin zählt!", "Every coin counts!"), LX + 40, PY + 292, SOFT);
        stamp(RX + 112, PY + 244, t("BEZAHLT", "PAID"));
        slip(RX + 6, PY + 268, t("Nicht alles ausgeben!", "Don't spend it all!"), "gold_ingot", 0xFFF7D9C4, -2);
        flower("dandelion", "emerald");
    }

    private void pvp() {
        banners(t("Kampf", "Combat"), "diamond_sword", t("Schutz", "Safety"), "diamond_chestplate");
        big("golden_apple", RC - 48, PY + 70, 26);
        big("diamond_sword", LC - 48, PY + 80, 24);
        String mode = t("PvP-Modus", "PvP mode"), lock = t("Totem-Sperre", "Totem lock"),
                count = t("Totem-Zähler", "Totem count"), ring = t("Kreis & Totems", "Ring & totems"),
                pop = t("Pop-Effekte", "Pop effects"), armor = t("Rüstungs-Warnung", "Armor warning"),
                drop = t("Drop-Schutz", "Drop guard");
        row(LX, 0, "netherite_sword", mode, t("Preise ausblenden", "Hide prices"), "pvpMode",
                t("Blendet Preisfenster, Inventarwert", "Hides price window, value"),
                t("und Verkaufs-Tracker aus.", "and sales tracker."));
        seal(LX, 0, d.pvpMode);
        tag(LX, 0, mode, t("NEU", "NEW"), DARKGREEN);
        row(LX, 1, "totem_of_undying", lock, t("3 Sekunden fest", "Held for 3 s"), "totemLock",
                t("Totem in der Off-Hand erst nach", "Totem in off hand can only be"),
                t("3 Sekunden wieder herausnehmbar.", "removed after 3 seconds."));
        seal(LX, 1, d.totemLock);
        tag(LX, 1, lock, "3s", 0xFF8C2A35);
        row(LX, 2, "totem_of_undying", count, t("Anzahl anzeigen", "Show amount"), "moveTotems",
                t("Zeigt, wie viele Totems du hast.", "Shows your totems."),
                t("Klick auf den Namen: verschieben", "Click the name to move it"));
        seal(LX, 2, d.totemCounter, "totemCounter");
        gear(LX, 2, "moveTotems");
        tag(LX, 2, count, d.totems + "x", BROWN);
        row(LX, 3, "ender_eye", ring, t("Ring beim Pop", "Ring on pop"), "openRing",
                t("Klick auf den Namen: einstellen", "Click the name to set up"));
        seal(LX, 3, d.ring, "ring");
        gear(LX, 3, "openRing");
        tag(LX, 3, ring, "PvP", 0xFF6E4A8F);
        row(LX, 4, "firework_star", pop, t("Farben wählen", "Pick colours"), "openPop",
                t("Klick auf den Namen: Farben wählen", "Click the name for colours"));
        seal(LX, 4, d.pop, "pop");
        gear(LX, 4, "openPop");
        tag(LX, 4, pop, t("bunt", "fun"), 0xFF3D5F8C);

        row(RX, 0, "diamond_chestplate", armor, t("Unter ", "Below ") + d.armorPercent + " %", "armorPercent",
                t("Klick auf den Namen: Grenze ändern", "Click the name to change limit"));
        seal(RX, 0, d.armorWarn, "armorWarn");
        gear(RX, 0, "armorPercent");
        tag(RX, 0, armor, "!", 0xFFB0302A);
        row(RX, 1, "iron_pickaxe", t("Werkzeug-Warnung", "Tool warning"), t("Fast kaputt", "Almost broken"),
                "toolWarn", t("Hotbar und Off-Hand, gleiche Grenze.", "Hotbar and off hand, same limit."));
        seal(RX, 1, d.toolWarn);
        row(RX, 2, "hopper", drop, t("Zweimal drücken", "Press twice"), "openDrop",
                t("Klick auf den Namen: Items wählen", "Click the name to pick items"));
        seal(RX, 2, d.dropGuard, "dropGuard");
        gear(RX, 2, "openDrop");
        tag(RX, 2, drop, "2x", 0xFF3D5F8C);
        row(RX, 3, "experience_bottle", t("Effekt-Timer", "Effect timer"), t("Restzeit anzeigen", "Show time left"),
                "moveEffects", t("Klick auf den Namen: Ort und Größe", "Click the name: place and size"));
        seal(RX, 3, d.effectTimer, "effectTimer");
        gear(RX, 3, "moveEffects");

        sticky(LC - 22, PY + PH - 90, t("Vor dem Kampf:", "Before a fight:"), t("PvP-Modus an!", "PvP mode on!"));
        panel(RX, PY + 199, 61, t("Deine Ausrüstung", "Your gear"), true);
        int step = (CW - 12) / 5, worst = -1;
        for (int k = 0; k < 5; k++) {
            int x = RX + 6 + k * step + (step - 22) / 2, y = PY + 213;
            cut(x, y, 22, 22, 0xFFC9A045, 2);
            cut(x + 1, y + 1, 20, 20, 0xFFF3E2B4, 2);
            if (k == 4) {
                item("totem_of_undying", x + 3, y + 3);
                center(x + 11, y + 27, String.valueOf(d.totems), CREAM);
                continue;
            }
            Gear gear = k < d.gear.size() ? d.gear.get(k) : null;
            if (gear == null || gear.left() < 0) continue;
            c.item(gear.icon(), x + 3, y + 3);
            int colour = gear.left() > .5 ? 0xFF4FD98A : gear.left() * 100 > d.armorPercent ? GOLD : 0xFFFF5A4A;
            fill(x + 1, y + 27, 20, 4, 0xFF20080C);
            fill(x + 1, y + 27, Math.max(1, (int) Math.round(19 * gear.left())) + 1, 3, colour);
            center(x + 11, y + 36, Math.round(gear.left() * 100) + "%",
                    gear.left() * 100 > d.armorPercent ? SAND : BAD);
            if (gear.left() * 100 <= d.armorPercent && worst < 0) worst = k;
        }
        if (worst >= 0) {
            int x = RX + 6 + worst * step + (step - 22) / 2;
            oval(x + 11, PY + 229, 17, 20, 0xFFFF5A4A);
            text(d.repair, RX + 18, PY + 265, 0xFFB0302A);
        } else {
            text(t("Alles noch heil!", "All in one piece!"), RX + 18, PY + 265, DARKGREEN);
        }
        over(LX, PY + 275, 150, 16, "kills", t("Gezählt: Spieler, die kurz nach", "Counted: players who die shortly"),
                t("deinem Schlag sterben.", "after your hit."));
        String head = t("Kills heute:", "Kills today:");
        text(head, LX + 4, PY + 279, INK);
        int tx = LX + 8 + c.width(head);
        if (d.kills > 15) {
            text(String.valueOf(d.kills), tx, PY + 279, RED);
        } else {
            for (int group = 0; group * 5 < d.kills; group++) {
                int n = Math.min(5, d.kills - group * 5);
                for (int k = 0; k < Math.min(4, n); k++) {
                    line(tx + group * 20 + k * 3, PY + 279, tx + group * 20 + k * 3 - 1, PY + 286, INK, 1);
                }
                if (n == 5) line(tx + group * 20 - 2, PY + 285, tx + group * 20 + 11, PY + 280, 0xFFB0302A, 1);
            }
            if (d.kills == 0) text("0", tx, PY + 279, INK);
        }
        stamp(LX + 128, PY + PH - 68, "TRYCITY");
        hearts(LX + 4, PY + 294);
        text(t("bleib am Leben!", "stay alive!"), LX + 100, PY + 295, SOFT);
        slip(RX + 40, PY + 272, t("Gaps einpacken!", "Pack gaps!"), "golden_apple", 0xFFF7D9C4, 2.5f);
        flower("poppy", "ender_pearl");
    }

    private void chat() {
        banners("Chat", "writable_book", t("Post", "Mail"), "paper");
        row(LX, 0, "writable_book", t("Privater Chat", "Private chat"), t("MSG und TPA extra", "MSG and TPA apart"),
                "chatSplit", t("Sie verschwinden aus dem normalen Chat.", "They leave the normal chat."));
        seal(LX, 0, d.chatSplit);
        row(LX, 1, "compass_00", t("Platz", "Place"), d.chatSize + " %",
                "moveChat", t("Größe und Platz vom extra Chat.", "Size and place of the chat."));
        int x = button(LX + CW, rowY(1) + 5, t("Verschieben", "Move"), "moveChat", t("Verschieben", "Move"));
        x = button(x - 2, rowY(1) + 5, "+", "chat:+", t("Größer", "Larger"));
        button(x - 2, rowY(1) + 5, "-", "chat:-", t("Kleiner", "Smaller"));
        row(LX, 2, "clock_00", t("Zeitstempel", "Timestamps"), t("Uhrzeit anzeigen", "Show the time"),
                "timestamps", t("Zeigt die Uhrzeit vor Nachrichten.", "Shows the time before messages."));
        seal(LX, 2, d.timestamps);
        tag(LX, 2, t("Zeitstempel", "Timestamps"), d.clock, BROWN);

        row(RX, 0, "bell", t("MSG-Ton", "MSG sound"), d.tone, "nextTone",
                t("Klick auf den Namen: nächster Ton", "Click the name: next sound"));
        seal(RX, 0, d.msgSound, "msgSound");
        gear(RX, 0, "nextTone");
        row(RX, 1, "feather", t("Schnell antworten", "Quick reply"), t("MSG anklicken", "Click a MSG"),
                "quickReply", t("Chat öffnen und MSG anklicken.", "Open chat and click a MSG."));
        seal(RX, 1, d.quickReply);
        row(RX, 2, "barrier", t("Ignorier-Liste", "Ignore list"), t("Spieler ausblenden", "Hide players"),
                "openIgnore", t("Chat, MSGs und TPAs ausblenden.", "Hide chat, MSGs and TPAs."));
        button(RX + CW, rowY(2) + 5, t("Ändern", "Edit"), "openIgnore", t("Liste ändern", "Edit list"));

        panel(RX, PY + 164, 70, t("Privat", "Private"), true);
        if (d.privateLines.isEmpty()) {
            center(RX + CW / 2, PY + 195, t("Noch keine Nachrichten", "No messages yet"), SAND);
        }
        for (int k = 0; k < Math.min(3, d.privateLines.size()); k++) {
            text(clip(d.privateLines.get(k), CW - 16), RX + 8, PY + 175 + k * 13, k % 2 == 0 ? CREAM : SAND);
        }
        if (d.canAccept) {
            button(RX + CW - 8, PY + 212, t("Annehmen", "Accept"), "accept", t("TPA annehmen", "Accept TPA"));
        }
        sticky(LC, PY + 170, t("Nett bleiben,", "Be kind,"), t("auch im Chat!", "in chat too!"));
        String[][] things = {{"paper", t("Briefe", "Letters")}, {"ink_sac", t("Tinte", "Ink")},
                {"feather", t("Feder", "Quill")}};
        for (int k = 0; k < 3; k++) {
            item(things[k][0], LX + 10 + k * 62, PY + 240);
            center(LX + 18 + k * 62, PY + 258, things[k][1], SOFT);
        }
        stamp(LX + 110, PY + 276, t("ZUGESTELLT", "DELIVERED"));
        text(t("Grüße an Dee!", "Hi Dee!"), LX + 4, PY + 284, INK);
        slip(RX + 30, PY + 250, t("Antwort nicht vergessen!", "Don't forget to reply!"), "writable_book",
                0xFFD8E6F5, 2);
        flower("cornflower", "paper");
    }

    private void general() {
        banners(t("Allgemein", "General"), "comparator", t("Mehr", "More"), "nether_star");
        row(LX, 0, "paper", t("Nachrichten", "Messages"), t("Fenster für MSGs", "Window for MSGs"), "openMessages",
                t("Geht auch mit der Nachrichten-Taste.", "Also on the messages key."));
        button(LX + CW, rowY(0) + 5, t("Öffnen", "Open"), "openMessages", null);
        row(LX, 1, "brush", t("Deine Farbe", "Your colour"), d.colour, "openColour",
                t("Farbe für Anzeigen und Begrüßung.", "Colour for HUD and join animation."));
        int x = button(LX + CW, rowY(1) + 5, t("Ändern", "Change"), "openColour", null);
        fill(x - 18, rowY(1) + 5, 14, 14, BROWN);
        fill(x - 17, rowY(1) + 6, 12, 12, 0xFF000000 | Integer.parseInt(d.colour.substring(1), 16));
        row(LX, 2, "firework_rocket", t("Begrüßung", "Join animation"), t("Animation beim Joinen", "When joining"),
                "preview", t("Klick auf den Namen: ansehen", "Click the name to preview"));
        seal(LX, 2, d.joinAnim, "joinAnim");

        row(RX, 0, "map", t("Teilen", "Share"), d.shareStatus.isEmpty() ? t("Zwischenablage", "Clipboard")
                : d.shareStatus, "share", t("Ohne Notizen und Schnellbefehle.", "Without notes and commands."),
                t("Import: Text vorher kopieren.", "Import: copy the text first."));
        x = button(RX + CW, rowY(0) + 5, "Export", "export", null);
        button(x - 3, rowY(0) + 5, "Import", "import", null);
        row(RX, 1, "nether_star", t("Update-Hinweis", "Update notice"),
                d.newest.isEmpty() ? "Version " + d.version : t("Neu: ", "New: ") + d.newest, "updateHint",
                t("Sagt beim Joinen Bescheid.", "Tells you on join."));
        seal(RX, 1, d.updateHint);
        if (!d.newest.isEmpty()) tag(RX, 1, t("Update-Hinweis", "Update notice"), t("NEU", "NEW"), DARKGREEN);
        row(RX, 2, "painting", t("Buch-Größe", "Book size"), d.bookSize + " %", "book:0",
                t("Klick: wieder 100 %", "Click: back to 100 %"));
        x = button(RX + CW, rowY(2) + 5, "+", "book:+", t("Größer", "Larger"));
        button(x - 3, rowY(2) + 5, "-", "book:-", t("Kleiner", "Smaller"));

        panel(LX, PY + 164, 54, t("Lieblingsfarben", "Favourite colours"), false);
        for (int k = 0; k < SWATCHES.length; k++) {
            boolean hover = over(LX + 10 + k * 24, PY + 180, 19, 19, "swatch:" + k, (String[]) null);
            cut(LX + 10 + k * 24, PY + 180, 19, 19, hover ? GOLD : BROWN, 5);
            cut(LX + 12 + k * 24, PY + 182, 15, 15, 0xFF000000 | SWATCHES[k], 4);
        }
        panel(RX, PY + 164, 70, t("Sicherung", "Backup"), true);
        item("ender_eye", RX + 8, PY + 172);
        text(t("Läuft automatisch", "Runs by itself"), RX + 28, PY + 176, GOOD);
        entry(RX, PY + 192, t("Ordner", "Folder"), "TryCore-Sicherung", SAND, CREAM);
        entry(RX, PY + 205, t("Tageskopien", "Daily copies"), String.valueOf(d.backupDays), SAND, CREAM);
        entry(RX, PY + 218, t("Neuinstallation", "Reinstall"), t("kommt zurück", "restored"), SAND, CREAM);
        sticky(LC, PY + 234, t("Mach das Buch", "Make this book"), t("zu deinem!", "yours!"));
        String[] row = {"brush", "map", "paper", "clock_00", "compass_00"};
        for (int k = 0; k < 10; k++) item(row[k % 5], LX + 4 + k * 18, PY + 284);
        stamp(RX + 110, PY + 244, t("GESICHERT", "SAVED"));
        slip(RX + 8, PY + 268, t("Nichts geht verloren!", "Nothing gets lost!"), "book", 0xFFD9EFD2, -2);
        flower("poppy", "nether_star");
    }

    private void extras() {
        banners("Extras", "nether_star", t("Werkzeug", "Tools"), "spyglass");
        row(LX, 0, "bell", t("Namens-Alarm", "Name alert"), t("Ton bei deinem Namen", "Sound on your name"),
                "openWords", t("Klick auf den Namen: mehr Wörter", "Click the name for more words"));
        seal(LX, 0, d.nameAlarm, "nameAlarm");
        gear(LX, 0, "openWords");
        row(LX, 1, "spyglass", t("Chat-Suche", "Chat search"), t("Alte Nachrichten", "Old messages"),
                "openSearch", t("Sucht im Chat seit dem Start.", "Searches the chat since start."));
        button(LX + CW, rowY(1) + 5, t("Öffnen", "Open"), "openSearch", null);
        row(LX, 2, "book", t("Notizblock", "Notepad"), t("12 Zeilen", "12 lines"), "openNotes",
                t("Wird automatisch gespeichert.", "Saved automatically."));
        button(LX + CW, rowY(2) + 5, t("Öffnen", "Open"), "openNotes", null);
        row(RX, 0, "redstone", t("Schnellbefehle", "Quick commands"), t("8 eigene Tasten", "8 own keys"),
                "openCommands", t("Befehle auf Tasten legen.", "Put commands on keys."));
        button(RX + CW, rowY(0) + 5, t("Öffnen", "Open"), "openCommands", null);
        row(RX, 1, "arrow", t("Fadenkreuz", "Crosshair"), t("Selbst gemalt", "Painted by you"), "openLook",
                t("Klick auf den Namen: malen", "Click the name to paint"));
        seal(RX, 1, d.crosshair, "crosshair");
        gear(RX, 1, "openLook");
        row(RX, 2, "item_frame", t("Block-Umriss", "Block outline"), t("Farbiger Rahmen", "Coloured frame"),
                "openLook2", t("Klick auf den Namen: Farbe", "Click the name for colour"));
        seal(RX, 2, d.outline, "outline");
        gear(RX, 2, "openLook2");

        panel(LX, PY + 164, 72, t("Notizen", "Notes"), false);
        over(LX, PY + 164, CW, 72, "openNotes", (String[]) null);
        for (int k = 0; k < 3; k++) {
            String note = k < d.notes.size() ? d.notes.get(k) : "";
            text(clip(note, CW - 20), LX + 10, PY + 177 + k * 16, INK);
            fill(LX + 8, PY + 187 + k * 16, CW - 15, 1, LINE);
        }
        panel(RX, PY + 164, 72, t("Dein Fadenkreuz", "Your crosshair"), true);
        over(RX, PY + 164, CW, 72, "openLook", (String[]) null);
        int n = (int) Math.round(Math.sqrt(d.crossPixels.length()));
        int left = RX + CW / 2 - n * 3 / 2, top = PY + 201 - n * 3 / 2;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < d.crossPixels.length(); i++) {
                if (d.crossPixels.charAt(i) != '#') continue;
                int px = left + i % n * 3, py = top + i / n * 3;
                if (pass == 0) fill(px - 1, py - 1, 5, 5, 0xFF10200F);
                else fill(px, py, 3, 3, 0xFF000000 | d.crossColor);
            }
        }
        int x = LX + 4;
        for (int k = 0; k < Math.min(3, d.commands.size()); k++) {
            String command = clip(d.commands.get(k), 52);
            int w = c.width(command) + 10;
            over(x, PY + 252, w, 14, "openCommands", (String[]) null);
            cut(x, PY + 252, w, 14, BROWN, 3);
            text(command, x + 5, PY + 255, TAG);
            x += w + 6;
        }
        text(t("Taste drücken = Befehl", "Press key = command"), LX + 4, PY + 272, SOFT);
        stamp(LX + 130, PY + 278, "EXTRA");
        slip(RX + 24, PY + 256, t("Bau dir dein Kreuz!", "Build your cross!"), "arrow", 0xFFF7D9C4, 2);
        flower("allium", "redstone");
    }

    private void ranges() {
        String[] names = {t("Heute", "Today"), t("7 Tage", "7 days"), t("30 Tage", "30 days")};
        int[] days = {1, 7, 30};
        for (int k = 0; k < 3; k++) {
            int x = LX + k * 62;
            boolean hover = over(x, PY + 46, 58, 15, "days:" + days[k], (String[]) null);
            cut(x, PY + 46, 58, 15, BROWN, 3);
            cut(x + 1, PY + 47, 56, 13, d.days == days[k] ? GOLD : hover ? 0xFFFFF0B0 : 0xFFF3E2B4, 2);
            center(x + 29, PY + 50, names[k], 0xFF3A2414);
        }
    }

    private void cards(String[] heads, String[] values, int[] colours) {
        for (int k = 0; k < 3; k++) {
            int x = LX + k * 62;
            cut(x, PY + 68, 58, 32, BROWN, 3);
            cut(x + 1, PY + 69, 56, 30, WINE, 2);
            center(x + 29, PY + 74, heads[k], SAND);
            center(x + 29, PY + 87, clip(values[k], 56), colours[k]);
        }
    }

    private void statistics() {
        banners(t("Statistik", "Statistics"), "filled_map", t("Woher", "Money"), "gold_ingot");
        ranges();
        cards(new String[]{t("Verdient", "Earned"), t("Ausgaben", "Spent"), t("Gewinn", "Profit")},
                new String[]{d.earned, d.spent, d.balance}, new int[]{GOOD, BAD, d.plus ? GOOD : BAD});
        panel(LX, PY + 114, 112, t("7 Tage", "7 days"), false);
        double max = 1;
        for (int k = 0; k < 7; k++) max = Math.max(max, Math.max(d.in[k], d.out[k]));
        for (int k = 0; k < 7; k++) {
            int x = LX + 12 + k * 25, base = PY + 208;
            over(x - 3, PY + 126, 25, 92, "bar", d.dayLabels[k], t("Verdient: ", "Earned: ") + money(d.in[k]),
                    t("Ausgegeben: ", "Spent: ") + money(d.out[k]));
            int a = (int) Math.round(d.in[k] / max * 74), b = (int) Math.round(d.out[k] / max * 74);
            if (d.in[k] > 0) fill(x, base - Math.max(1, a), 9, Math.max(1, a) + 1, 0xFF2F9D55);
            if (d.out[k] > 0) fill(x + 10, base - Math.max(1, b), 9, Math.max(1, b) + 1, 0xFFB0302A);
            center(x + 9, base + 5, d.dayLabels[k] == null ? "" : d.dayLabels[k], SOFT);
        }
        fill(LX + 8, PY + 209, CW - 15, 1, BROWN);
        panel(RX, PY + 54, 70, t("Bekommen", "Received"), true);
        String[] in = {t("Verkauft (/sell)", "Sold (/sell)"), t("Orders beliefert", "Orders delivered"),
                t("Überweisungen", "Payments")};
        for (int k = 0; k < 3; k++) entry(RX, PY + 68 + k * 17, in[k], d.income[k], GOOD, CREAM);
        panel(RX, PY + 142, 88, t("Ausgegeben", "Spent"), true);
        String[] out = {t("Im Shop gekauft", "Bought in shop"), t("Überweisungen", "Payments"),
                t("Chunks gekauft", "Chunks bought"), t("Bank-Gebühren", "Bank fees")};
        for (int k = 0; k < 4; k++) entry(RX, PY + 156 + k * 17, out[k], d.costs[k], BAD, CREAM);
        sticky(LC, PY + 236, t("Weiter so,", "Keep going,"), d.player + "!");
        for (int k = 0; k < 12; k++) item(k % 3 == 0 ? "emerald" : "gold_nugget", LX + 2 + k * 15, PY + 282);
        button(RX + 66, PY + 240, d.sure ? t("Sicher?", "Sure?") : t("Löschen", "Clear"), "clearStats",
                t("Statistik löschen", "Clear statistics"));
        stamp(RX + 116, PY + 236, t("GEPRÜFT", "CHECKED"));
        slip(RX + 8, PY + 266, t("Auktionen zählen nicht", "Auctions not counted"), "paper", 0xFFD8E6F5, -1.5f);
        flower("dandelion", "gold_ingot");
    }

    private void orders() {
        banners("Orders", "bundle", t("Geliefert", "Delivered"), "chest_minecart");
        ranges();
        cards(new String[]{t("Abgegeben", "Delivered"), t("Bekommen", "Received"), t("Sorten", "Types")},
                new String[]{d.delivered, d.received, String.valueOf(d.kinds)}, new int[]{CREAM, GOOD, CREAM});
        big("bundle", LC - 48, PY + 110, 60);
        sticky(LC, PY + 140, t("Erst schauen,", "Check first"), t("wer mehr zahlt!", "who pays more!"));
        for (int k = 0; k < 5; k++) {
            cut(LX + 10 + k * 35, PY + 200, 26, 26, BROWN, 4);
            cut(LX + 11 + k * 35, PY + 201, 24, 24, 0xFFF3E2B4, 3);
            if (k < d.orders.size()) c.item(d.orders.get(k).icon(), LX + 15 + k * 35, PY + 205);
        }
        panel(RX, PY + 54, 176, t("Deine Lieferungen", "Your deliveries"), false);
        if (d.orders.isEmpty()) {
            center(RX + CW / 2, PY + 136, t("Noch nichts abgegeben", "Nothing delivered yet"), SOFT);
        }
        for (int k = 0; k < Math.min(5, d.orders.size()); k++) {
            Line line = d.orders.get(k);
            int y = PY + 68 + k * 31;
            c.item(line.icon(), RX + 8, y);
            text(clip(line.name(), CW - 48 - c.width(line.value())), RX + 30, y + 4, INK);
            textRight(line.value(), RX + CW - 10, y + 4, DARKGREEN);
            if (k < 4) dots(RX + 8, y + 22, CW - 16);
        }
        if (d.pages > 1) {
            button(RX + 24, PY + 236, "<", "page:-", null);
            text((d.page + 1) + "/" + d.pages, RX + 30, PY + 240, SOFT);
            button(RX + 70, PY + 236, ">", "page:+", null);
        }
        button(RX + CW, PY + 236, d.sure ? t("Sicher?", "Sure?") : t("Löschen", "Clear"), "clearOrders",
                t("Liste löschen", "Clear the list"));
        String full = t("Inventar:", "Inventory:");
        text(full, LX + 4, PY + 252, INK);
        for (int k = 0; k < 5; k++) {
            item(k < d.filled ? "chest_minecart" : "minecart", LX + 74 + k * 20, PY + 246);
        }
        stamp(LX + 56, PY + 276, t("GELIEFERT", "DELIVERED"));
        slip(RX + 30, PY + 260, t("Danke für die Order!", "Thanks for the order!"), "bundle", 0xFFF7D9C4, 2);
        flower("cornflower", "bone");
    }

    private void comeback() {
        banners(t("Zurück", "Back"), "oak_door", t("Bericht", "Report"), "written_book");
        row(LX, 0, "oak_door", t("Bericht", "Report"), t("Nach dem AFK-Stehen", "After being AFK"), "welcome",
                t("Zeigt Geld, MSGs, TPAs und Orders.", "Shows money, MSGs, TPAs, orders."));
        seal(LX, 0, d.welcome);
        row(LX, 1, "clock_00", t("AFK ab", "AFK after"), t("Ohne Maus, Tasten", "No mouse, keys"), "awayMinutes",
                t("So lange ohne Eingabe gilt als weg.", "This long without input means away."));
        button(LX + CW, rowY(1) + 5, d.awayMinutes + " min", "awayMinutes", t("Klick zum Ändern", "Change"));
        row(LX, 2, "written_book", t("Letzter Bericht", "Last report"), d.hasReport
                ? t("Alles nachlesen", "Read it all") : t("Noch keiner", "None yet"), "openReport",
                t("Mit allen Nachrichten.", "With all messages."));
        button(LX + CW, rowY(2) + 5, t("Ansehen", "View"), "openReport", null);
        big("oak_door", RC - 48, PY + 90, 20);
        panel(RX, PY + 54, 176, t("Willkommen zurück!", "Welcome back!"), true);
        if (!d.hasReport) {
            center(RX + CW / 2, PY + 130, t("Noch kein Bericht.", "No report yet."), SAND);
        } else {
            text(t("Du warst ", "You were away ") + d.awayFor + t(" min weg.", " min."), RX + 10, PY + 68, SAND);
            for (int k = 0; k < d.report.size(); k++) {
                Line line = d.report.get(k);
                int y = PY + 84 + k * 24;
                item(line.icon(), RX + 8, y);
                text(line.name(), RX + 30, y + 4, CREAM);
                textRight(line.value(), RX + CW - 10, y + 4, line.value().endsWith("!") ? BAD : GOOD);
            }
        }
        sticky(LC, PY + 170, t("Schön, dass du", "Good to have"), t("wieder da bist!", "you back!"));
        hearts(LX + 4, PY + 252);
        text(t("Spielzeit heute:  ", "Played today:  ") + d.playTime, LX + 4, PY + 268, INK);
        stamp(LX + 110, PY + 282, t("WILLKOMMEN", "WELCOME"));
        slip(RX + 30, PY + 252, t("Erst mal was essen!", "Eat something first!"), "bread", 0xFFD9EFD2, -2);
        flower("poppy", "clock_00");
    }

    private void watch() {
        banners(t("Stoppuhr", "Stopwatch"), "clock_00", t("Einstellen", "Settings"), "comparator");
        int mid = LX + CW / 2;
        panel(LX, PY + 54, 158, t("Deine Uhr", "Your watch"), true);
        dial(mid, PY + 125, 44, d.watchSec);
        huge(mid, PY + 180, d.watchTime + d.watchTenth, CREAM, 0xFF2A0C14);
        for (int k = 0; k < 4; k++) { disc(LX + 14, PY + 80 + k * 30, 2, GOLD); disc(LX + CW - 14, PY + 80 + k * 30, 2, GOLD); }
        button(LX + 92, PY + 219, d.watchRunning ? t("  Stopp  ", "  Stop  ") : "  Start  ", "watchStart", null);
        button(LX + CW - 34, PY + 219, t("  Auf 0  ", "  Reset  "), "watchReset", null);
        sticky(LC - 22, PY + 246, t("Bleibt da, auch", "Stays, even"), t("wenn das Buch zu ist!", "with the book closed!"));
        stamp(LX + 150, PY + 268, "TRYCITY");

        row(RX, 0, "clock_00", t("Timer-Zeit", "Timer"), d.timerText, "watchTimer",
                t("Aus: Stoppuhr zählt hoch.", "Off: stopwatch counts up."),
                t("Sonst zählt der Timer runter.", "Otherwise the timer counts down."));
        int x = button(RX + CW, rowY(0) + 5, "+", "timer:+", t("Länger", "Longer"));
        button(x - 2, rowY(0) + 5, "-", "timer:-", t("Kürzer", "Shorter"));
        row(RX, 1, "painting", t("Größe", "Size"), d.watchSize + " %", "watchSize");
        x = button(RX + CW, rowY(1) + 5, "+", "watch:+", t("Größer", "Larger"));
        button(x - 2, rowY(1) + 5, "-", "watch:-", t("Kleiner", "Smaller"));
        row(RX, 2, "compass_00", t("Platz", "Place"), t("Überall", "Anywhere"), "moveWatch");
        button(RX + CW, rowY(2) + 5, t("Verschieben", "Move"), "moveWatch", null);
        row(RX, 3, "bell", t("Ton", "Sound"), d.watchTone, "watchTone",
                t("Ton, wenn der Timer um ist.", "Sound when the timer ends."),
                t("Zahnrad: nächster Ton", "Cog: next sound"));
        gear(RX, 3, "watchTone");
        seal(RX, 3, d.watchSound, "watchSound");
        row(RX, 4, "feather", t("Tasten", "Keys"), d.watchKeys, "watchKeys",
                t("Start/Stopp und Auf 0", "Start/stop and reset"));
        button(RX + CW, rowY(4) + 5, t("Ändern", "Edit"), "watchKeys", null);
        for (int k = 0; k < 4; k++) dots(RX + 32, rowY(k) + 29, CW - 32);

        hud(RX + 36, PY + 232, t("Stoppuhr", "Stopwatch"), "02:47", ",3", .78, false);
        flower("cornflower", "clock_00");
    }

    /** Der Rechner, 198 x 220. Wird im Buch und im Inventar benutzt. */
    void calculator(int x, int y, String top, String result) {
        panel(x, y, 220, t("TryCore Rechner", "TryCore Calculator"), true);
        cut(x + 9, y + 15, CW - 18, 36, 0xFF8A5E1C, 3);
        cut(x + 11, y + 17, CW - 22, 32, 0xFFFFF4D8, 2);
        while (c.width(top) > CW - 34) top = top.substring(1);
        textRight(top, x + CW - 18, y + 21, SOFT);
        c.push(x + CW - 18 - (c.width(result) - 1) * 1.5f, y + 33, 0, 1.5f);
        c.text(result, 0, 0, INK);
        c.pop();
        item("emerald", x + 14, y + 28);
        String[] keys = {"C", "(", ")", "/", "7", "8", "9", "x", "4", "5", "6", "-", "1", "2", "3", "+",
                "0", ",", "k", "="};
        for (int i = 0; i < 20; i++) {
            int bx = x + 11 + (i % 4) * 46, by = y + 58 + (i / 4) * 31;
            boolean hover = over(bx, by, 38, 25, "calc:" + keys[i], (String[]) null);
            boolean op = i % 4 == 3 || i < 3;
            int rim = i == 19 ? 0xFF14693A : op ? 0xFF4E1420 : BROWN;
            int face = i == 19 ? (hover ? 0xFF46C47C : 0xFF2FA862) : op ? (hover ? 0xFFB8505C : 0xFF9C3440)
                    : (hover ? 0xFFFFE08A : GOLD);
            cut(bx, by + 2, 38, 25, 0x70000000, 6);
            cut(bx, by, 38, 25, rim, 6);
            cut(bx + 1, by + 1, 36, 22, face, 5);
            fill(bx + 8, by + 3, 22, 1, i == 19 ? 0xFF8FF5B8 : op ? 0xFFD06A72 : 0xFFFFF0B0);
            center(bx + 19, by + 9, keys[i], op || i == 19 ? CREAM : INK);
        }
    }

    private void calc() {
        banners(t("Rechner", "Calculator"), "comparator", t("So geht's", "How to"), "writable_book");
        calculator(LX, PY + 52, d.calcTop, d.calcResult);

        row(RX, 0, "comparator", t("Rechner", "Calculator"), t("Knopf im Inventar", "Inventory button"),
                "calcButton");
        seal(RX, 0, d.calcButton);
        row(RX, 1, "painting", t("Größe", "Size"), d.calcSize + " %", "calcSize");
        int x = button(RX + CW, rowY(1) + 5, "+", "calcSize:+", t("Größer", "Larger"));
        button(x - 2, rowY(1) + 5, "-", "calcSize:-", t("Kleiner", "Smaller"));
        row(RX, 2, "compass_00", t("Platz", "Place"), t("Überall", "Anywhere"), "moveCalc");
        button(RX + CW, rowY(2) + 5, t("Verschieben", "Move"), "moveCalc", null);
        for (int i = 0; i < 2; i++) dots(RX + 32, rowY(i) + 29, CW - 32);

        panel(RX, PY + 164, 70, t("Im Inventar", "In inventory"), true);
        String[] things = {"diamond", "gunpowder", "bone", "ender_pearl", "string", "gold_ingot"};
        for (int i = 0; i < 12; i++) {
            int sx = RX + 14 + (i % 6) * 22, sy = PY + 185 + (i / 6) * 22;
            cut(sx, sy, 20, 20, 0xFF8A5E1C, 2);
            cut(sx + 1, sy + 1, 18, 18, 0xFFF3E2B4, 2);
            if (i < 6) item(things[i], sx + 2, sy + 2);
        }
        int kx = RX + CW - 37, ky = PY + 194;
        oval(kx + 9, ky + 11, 17, 18, 0xFFFF6A5A);
        calcIcon(kx, ky);
        sticky(RC - 24, PY + 244, t("    k = Tausend    ", "    k = thousand    "),
                t("    m = Million    ", "    m = million    "));
        stamp(RX + 136, PY + 262, t("NEU", "NEW"));
        flower("cornflower", "emerald");
    }

    private void disc(int cx, int cy, int r, int colour) {
        for (int y = -r; y <= r; y++) { int w = (int) Math.sqrt(r * r + r - y * y); fill(cx - w, cy + y, 2 * w + 1, 1, colour); }
    }

    private void dial(int cx, int cy, int r, double sec) {
        fill(cx - 3, cy - r - 7, 7, 8, 0xFFB8862B); cut(cx - 7, cy - r - 11, 15, 6, GOLD, 2);
        disc(cx + 1, cy + 2, r, 0x50000000);
        disc(cx, cy, r, 0xFF8A5E1C); disc(cx, cy, r - 1, GOLD); disc(cx - 1, cy - 1, r - 3, 0xFFFFF0B0); disc(cx, cy, r - 4, 0xFFB8862B);
        disc(cx, cy, r - 5, 0xFFFFF7DE);
        for (int k = 0; k < 60; k++) {
            double a = Math.PI * 2 * k / 60; int in = k % 5 == 0 ? r - 11 : r - 8;
            line(cx + (int) Math.round(Math.sin(a) * in), cy - (int) Math.round(Math.cos(a) * in),
                 cx + (int) Math.round(Math.sin(a) * (r - 7)), cy - (int) Math.round(Math.cos(a) * (r - 7)), k % 5 == 0 ? 0xFF6E2430 : 0xFFC9AE84, 1);
        }
        double a = Math.PI * 2 * sec / 60;
        line(cx, cy, cx + (int) Math.round(Math.sin(a) * (r - 13)), cy - (int) Math.round(Math.cos(a) * (r - 13)), 0xFFB03038, 2);
        line(cx, cy, cx - (int) Math.round(Math.sin(a) * 9), cy + (int) Math.round(Math.cos(a) * 9), 0xFFB03038, 2);
        disc(cx, cy, 3, 0xFF5E1822); disc(cx, cy, 1, GOLD);
    }

    private void huge(int cx, int y, String s, int colour, int shadow) {
        c.push(cx - (c.width(s) - 1), y, 0, 2); c.text(s, 1, 1, shadow); c.text(s, 0, 0, colour); c.pop();
    }

    void hud(int x, int y, String label, String time, String tenth, double part, boolean alarm) {
        int w = 128;
        // Ledereinband mit Goldnaht wie beim Buch
        cut(x + 2, y + 10, w, 42, 0x60000000, 4);
        cut(x, y + 7, w, 42, 0xFF2A0C14, 4); cut(x + 1, y + 8, w - 2, 40, alarm ? 0xFFB02A34 : 0xFF5E1822, 3);
        for (int k = 6; k < w - 6; k += 5) { fill(x + k, y + 10, 3, 1, GOLD); fill(x + k, y + 45, 3, 1, GOLD); }
        for (int k = 14; k < 42; k += 5) { fill(x + 3, y + k, 1, 3, GOLD); fill(x + w - 4, y + k, 1, 3, GOLD); }
        // Pergamentseite
        cut(x + 5, y + 12, w - 10, 32, 0xFFD6C095, 2); cut(x + 6, y + 13, w - 12, 30, 0xFFF8EBCB, 2);
        for (int sx = 0; sx < 2; sx++) for (int sy = 0; sy < 2; sy++) {
            int px = sx == 0 ? x : x + w - 9, py = sy == 0 ? y + 7 : y + 40;
            fill(px, sy == 0 ? py : py + 6, 9, 3, 0xFF8A5E1C); fill(sx == 0 ? px : px + 6, py, 3, 9, 0xFF8A5E1C);
            fill(px + (sx == 0 ? 1 : 0), sy == 0 ? py + 1 : py + 7, 8, 1, GOLD); fill(sx == 0 ? px + 1 : px + 7, py + (sy == 0 ? 1 : 0), 1, 8, GOLD);
        }
        // Symbol-Kästchen wie in den Zeilen im Menü
        int ix = x + 10, iy = y + 17;
        cut(ix, iy + 1, 22, 22, 0xFFD6C095, 4); cut(ix, iy, 22, 22, BROWN, 4); cut(ix + 1, iy + 1, 20, 20, GOLD, 3);
        cut(ix + 3, iy + 3, 16, 16, 0xFFF3E2B4, 2); fill(ix + 4, iy + 1, 14, 1, 0xFFFFF0B0);
        item("clock_00", ix + 3, iy + 3);
        // Zeit in Tinte
        c.push(x + 38, y + 21, 0, 2); c.text(time, 1, 1, 0xFFD6C095); c.text(time, 0, 0, alarm ? 0xFFB02A34 : INK); c.pop();
        text(tenth, x + 39 + (c.width(time) - 1) * 2, y + 28, SOFT);
        // Fortschritt als goldener Balken
        fill(x + 38, y + 38, 78, 3, 0xFF8A5E1C); fill(x + 39, y + 39, 76, 1, 0xFFE9D6A6);
        fill(x + 39, y + 39, (int) Math.round(76 * part), 1, alarm ? 0xFFB02A34 : 0xFF1F9D55);
        // Schleife oben mit Namen, wie die Überschriften im Buch
        int half = Math.max(30, c.width(label) / 2 + 9), cx = x + w / 2;
        for (int side = -1; side <= 1; side += 2) for (int r = 0; r < 11; r++) {
            int notch = 5 - Math.abs(r - 5), e = cx + side * half, to = e + side * (10 - notch);
            fill(Math.min(e, to), y + 4 + r, Math.abs(to - e) + 1, 1, 0xFF5E1822);
        }
        fill(cx - half, y, half * 2 + 1, 13, 0xFF8C2A35); fill(cx - half, y, half * 2 + 1, 1, 0xFFB4505A);
        fill(cx - half, y + 1, half * 2 + 1, 1, GOLD); fill(cx - half, y + 11, half * 2 + 1, 1, GOLD);
        center(cx, y + 3, label, CREAM);
        // Smaragd wie bei den Schaltern
        diamond(x + w - 4, y + 9, 6, 0xFFB8862B); diamond(x + w - 4, y + 9, 5, 0xFFF0D27A); diamond(x + w - 4, y + 9, 3, alarm ? 0xFFFF5A4A : 0xFF1F9D55);
        fill(x + w - 5, y + 7, 1, 1, 0xFFFFFFFF);
        c.texture("block/poppy", x - 7, y + 34, 18, 18, -1);
    }

    /** Das Zeichen für den Rechner: ein kleiner Taschenrechner, 18 x 22. */
    void calcIcon(int x, int y) {
        cut(x + 1, y + 2, 18, 22, 0x60000000, 3);
        cut(x, y, 18, 22, 0xFF5A3A10, 3); cut(x + 1, y + 1, 16, 20, GOLD, 2); fill(x + 3, y + 2, 12, 1, 0xFFFFF0B0);
        fill(x + 2, y + 3, 14, 17, 0xFF5E1822);
        fill(x + 3, y + 4, 12, 5, 0xFF1C2B1E); fill(x + 4, y + 5, 10, 3, 0xFF2F4A33);
        for (int k = 0; k < 3; k++) fill(x + 7 + k * 3, y + 5, 2, 3, 0xFF8FF5B8);
        for (int r = 0; r < 3; r++) for (int k = 0; k < 4; k++) {
            int col = r == 2 && k == 3 ? 0xFF4FD98A : k == 3 ? 0xFFFF7A6A : 0xFFFFF4D8;
            fill(x + 3 + k * 3, y + 10 + r * 3, 2, 2, col);
        }
    }

    private static final String[] QR = {"#######..##.#.##..#######", "#.....#.#..#.###..#.....#", "#.###.#.###.#.##..#.###.#", "#.###.#..##.#..#..#.###.#", "#.###.#.#..#..###.#.###.#", "#.....#.##.....#..#.....#", "#######.#.#.#.#.#.#######", "........##.#..#..........", "##.#..##..#..####.###.##.", "#.#.....#.#.###..##.....#", "...#.###.##.#.#....##..##", "#..##..#...#.#####..#....", ".###.##.#...#...###..#.##", "...##...#######...##.##.#", "#...###.#..###..#####.#.#", ".###...####.##....#.#..#.", "##..#########...#######..", "........#.#.##..#...##..#", "#######.#...#..##.#.##.##", "#.....#..##...#.#...###..", "#.###.#...#.#.#.######...", "#.###.#.#..###..#..####..", "#.###.#..#...#.##..##.#.#", "#.....#.#.#..#.##....#...", "#######.#....#.###.#...##"};

    private void discord() {
        banners("Discord", "writable_book", t("Mitmachen", "Join in"), "bell");
        panel(LX, PY + 54, 176, t("Scan mich", "Scan me"), true);
        int n = QR.length, cell = 130 / n, size = n * cell, qx = LX + (CW - size) / 2, qy = PY + 72;
        cut(qx - 11, qy - 11, size + 22, size + 22, 0xFF8A5E1C, 4);
        cut(qx - 10, qy - 10, size + 20, size + 20, GOLD, 3);
        fill(qx - 8, qy - 8, size + 16, size + 16, 0xFFFFFFFF);
        for (int r = 0; r < n; r++) for (int k = 0; k < n; k++)
            if (QR[r].charAt(k) == '#') fill(qx + k * cell, qy + r * cell, cell, cell, 0xFF2A0C14);
        center(LX + CW / 2, PY + 214, t("Mit dem Handy scannen", "Scan with your phone"), SAND);
        sticky(LC - 16, PY + 250, t("    Komm vorbei!    ", "    Come over!    "), t("    Wir warten.    ", "    We're waiting.    "));
        stamp(LX + 150, PY + 270, "TRYCORE");

        row(RX, 0, "writable_book", "TryCore Discord", t("Der Server zur Mod", "The mod's server"), "dcName");
        row(RX, 1, "bell", t("Neuigkeiten", "News"), t("Neue Versionen", "New versions"), "dcNews");
        row(RX, 2, "paper", t("Ideen & Hilfe", "Ideas & help"), t("Schreib uns", "Write to us"), "dcHelp");
        for (int k = 0; k < 2; k++) dots(RX + 32, rowY(k) + 29, CW - 32);

        panel(RX, PY + 164, 62, t("Einladung", "Invite"), true);
        cut(RX + 9, PY + 176, CW - 18, 18, 0xFF8A5E1C, 3);
        cut(RX + 10, PY + 177, CW - 20, 16, 0xFFFFF4D8, 2);
        center(RX + CW / 2, PY + 181, "discord.gg/rZuEqJNBxz", INK);
        button(RX + 92, PY + 201, t(" Beitreten ", " Join "), "dcOpen", null);
        button(RX + CW - 10, PY + 201, d.copied ? t("Kopiert!", "Copied!") : t("Link kopieren", "Copy link"), "dcCopy", null);
        slip(RX + 30, PY + 250, t("Bring Freunde mit!", "Bring friends!"), "emerald", 0xFFD9EFD2, -2);
        flower("cornflower", "emerald");
    }

    private void duel(int y, String icon, String label, int me, int other) {
        int mid = LX + CW / 2, max = Math.max(1, Math.max(me, other));
        item(icon, mid - 8, y - 3);
        center(mid, y + 14, label, SAND);
        textRight(String.valueOf(me), mid - 16, y, CREAM);
        text(String.valueOf(other), mid + 16, y, CREAM);
        int a = 52 * me / max, b = 52 * other / max;
        fill(mid - 34 - 52, y + 2, 52, 5, 0xFF6A2A34); fill(mid - 34 - a, y + 2, a, 5, 0xFF4FD98A);
        fill(mid + 35, y + 2, 52, 5, 0xFF6A2A34); fill(mid + 35, y + 2, b, 5, 0xFFFF7A6A);
    }

    private static String length(int seconds) {
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    private String result(Fight f) {
        return f.result() > 0 ? t("Sieg", "Win") : f.result() < 0 ? t("Tod", "Death") : t("Offen", "Open");
    }

    private void fights() {
        banners(t("Bericht", "Report"), "diamond_sword", t("Verlauf", "History"), "writable_book");
        panel(LX, PY + 54, 190, t("Letzter Kampf", "Last fight"), true);
        if (d.fights.isEmpty()) {
            center(LX + CW / 2, PY + 130, t("Noch kein Kampf.", "No fight yet."), SAND);
            center(LX + CW / 2, PY + 146, t("Er erscheint hier danach.", "It shows up here after."), SAND);
        } else {
            Fight f = d.fights.get(0);
            center(LX + CW / 2, PY + 70, clip(t("Du  gegen  ", "You  vs  ") + f.opponent(), CW - 16), CREAM);
            fill(LX + 14, PY + 82, CW - 28, 1, GOLD);
            duel(PY + 92, "diamond_sword", t("Treffer", "Hits"), f.hits(), f.taken());
            duel(PY + 122, "totem_of_undying", t("Totem-Pops", "Totem pops"), f.pops(), f.ownPops());
            fill(LX + 14, PY + 148, CW - 28, 1, GOLD);
            String[][] own = {{"golden_apple", String.valueOf(f.apples()), t("Goldäpfel", "Gaps")},
                    {"ender_pearl", String.valueOf(f.pearls()), t("Perlen", "Pearls")},
                    {"clock_00", length(f.seconds()), t("Dauer", "Time")}};
            for (int k = 0; k < 3; k++) {
                int x = LX + 20 + k * 62;
                cut(x, PY + 156, 34, 26, 0xFF8A5E1C, 3);
                cut(x + 1, PY + 157, 32, 24, 0xFFF3E2B4, 2);
                item(own[k][0], x + 9, PY + 161);
                center(x + 17, PY + 186, own[k][1], CREAM);
                center(x + 17, PY + 198, own[k][2], SAND);
            }
            stamp(LX + 132, PY + 270, f.result() > 0 ? t("GEWONNEN!", "WON!")
                    : f.result() < 0 ? t("VERLOREN", "LOST") : t("OFFEN", "OPEN"));
            int full = (int) Math.ceil(Math.max(0, Math.min(1, f.health())) * 10);
            for (int k = 0; k < 10; k++) {
                c.texture("gui/sprites/hud/heart/container", LX + 4 + k * 9, PY + 281, 9, 9, -1);
                if (k < full) c.texture("gui/sprites/hud/heart/full", LX + 4 + k * 9, PY + 281, 9, 9, -1);
            }
        }

        panel(RX, PY + 54, 94, t("Letzte 5 Kämpfe", "Last 5 fights"), true);
        if (d.fights.isEmpty()) center(RX + CW / 2, PY + 100, t("Noch leer", "Empty"), SAND);
        for (int k = 0; k < Math.min(5, d.fights.size()); k++) {
            Fight f = d.fights.get(k);
            int y = PY + 68 + k * 15;
            int colour = f.result() > 0 ? GOOD : f.result() < 0 ? BAD : SAND;
            diamond(RX + 13, y + 4, 4, 0xFFF0D27A);
            diamond(RX + 13, y + 4, 2, f.result() > 0 ? 0xFF1F9D55 : f.result() < 0 ? 0xFFB02A34 : 0xFF8A6420);
            text(clip(f.opponent(), 84), RX + 24, y, CREAM);
            text(length(f.seconds()), RX + 112, y, SAND);
            textRight(result(f), RX + CW - 10, y, colour);
        }
        row(RX, 3, "paper", t("Kampf-Bericht", "Fight report"), t("An oder aus", "On or off"), "fightOn",
                t("Merkt sich deine Kämpfe.", "Remembers your fights."));
        seal(RX, 3, d.fightReport);
        button(RX + CW - 4, PY + 196, d.sure ? t("Sicher?", "Sure?") : t("Leeren", "Clear"), "clearFights", null);
        slip(RX + 16, PY + 236, d.wins + t(" Siege : ", " wins : ") + d.losses + t(" Tode", " deaths"),
                "golden_apple", 0xFFD9EFD2, -2);
        flower("poppy", "totem_of_undying");
    }

    private static final String[] CUP = {
            "...kkkkkkkkkk...", "kkkkyyyyyyyokkkk", "kgokywyyyyyokgok", "kg.kywyyyyyok.ok", "kg.kywyyyyyok.ok",
            "kgokywyyyyyokgok", ".kkkyyyyyyyokkk.", "....kyyyyyok....", ".....kyyyok.....", "......kyok......",
            "......kyok......", ".....kyyyok.....", "...kkkkkkkkkk...", "...krrrrrrrrk...", "...krrrrrrrrk...",
            "...kkkkkkkkkk..."};

    /** Das Zeichen für den Kampf-Bericht: ein goldener Pokal, 16 x 16. */
    void cup(int x, int y) {
        for (int r = 0; r < 16; r++) for (int k = 0; k < 16; k++) {
            int colour = switch (CUP[r].charAt(k)) {
                case 'k' -> 0xFF3A2410; case 'y' -> 0xFFFFD24A; case 'o' -> 0xFFC68A1E; case 'g' -> 0xFFF0B83A;
                case 'w' -> 0xFFFFF6C8; case 'r' -> 0xFF8C2A35; default -> 0;
            };
            if (colour != 0) fill(x + k, y + r, 1, 1, colour);
        }
    }

    // ---------- Kosmetik ----------

    /** Die kleinen Bilder in den Feldern ändern sich nicht, darum werden sie nur einmal gerechnet. */
    private static final java.util.Map<String, int[]> PICTURES = new java.util.LinkedHashMap<>(64, .75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, int[]> eldest) {
            return size() > 120;
        }
    };

    private void cosmetics() {
        banners(t("Kosmetik", "Cosmetics"), "golden_helmet", t("Vorschau", "Preview"), "nether_star");
        String[] subs = {t("Haustiere", "Pets"), t("Flügel", "Wings"), t("Auren", "Auras")};
        for (int k = 0; k < 3; k++) {
            int x = LX + k * 68;
            boolean on = d.cosSub == k;
            boolean hover = over(x, PY + 47, 64, 18, "cos:tab:" + k, (String[]) null);
            cut(x, PY + 47, 64, 18, GOLD, 3);
            cut(x + 1, PY + 48, 62, 16, on ? 0xFF8C2A35 : hover ? 0xFFFFF3D0 : 0xFFEBD6AA, 2);
            center(x + 32, PY + 52, subs[k], on ? CREAM : BROWN);
        }
        if (!Cosmetics.ready()) {
            center(LC, PY + 150, t("Kosmetik fehlt", "Cosmetics missing"), RED);
            return;
        }
        int count = d.cosSub == 0 ? Cosmetics.petCount() : d.cosSub == 1 ? Cosmetics.wingCount()
                : Cosmetics.auraCount();
        int chosen = d.cosSub == 0 ? d.cosPet : d.cosSub == 1 ? d.cosWing : d.cosAura;
        int pages = Math.max(1, (count + 8) / 9), page = Math.max(0, Math.min(d.cosPage, pages - 1));
        for (int n = 0; n < 9 && page * 9 + n < count; n++) {
            slot(page * 9 + n, LX + n % 3 * 68, PY + 70 + n / 3 * 69, chosen == page * 9 + n);
        }
        int y = PY + 278;
        arrow(LX + 8, y, "<", "cos:page:-", t("Zurück (mit Umschalt: 5 Seiten)", "Back (with shift: 5 pages)"));
        arrow(LX + 176, y, ">", "cos:page:+", t("Weiter (mit Umschalt: 5 Seiten)", "Next (with shift: 5 pages)"));
        center(LC, y + 5, t("Seite " + (page + 1) + " von " + pages, "Page " + (page + 1) + " of " + pages), SOFT);
        cosmeticsPreview();
    }

    private void arrow(int x, int y, String label, String id, String help) {
        boolean hover = over(x, y, 20, 17, id, help);
        cut(x, y, 20, 17, GOLD, 3);
        cut(x + 1, y + 1, 18, 15, hover ? 0xFFFFF3D0 : 0xFFEBD6AA, 2);
        center(x + 10, y + 5, label, INK);
    }

    private void slot(int index, int x, int y, boolean on) {
        String name = d.cosSub == 0 ? Cosmetics.petKind(index) : d.cosSub == 1 ? Cosmetics.wingShape(index)
                : Cosmetics.auraLabel(index);
        String full = d.cosSub == 0 ? name + (Cosmetics.petAccessory(index).isEmpty() ? ""
                : " - " + Cosmetics.petAccessory(index)) : d.cosSub == 1 ? Cosmetics.wingLabel(index)
                : name + " - " + Cosmetics.auraPalette(index);
        boolean hover = over(x, y, 64, 65, "cos:pick:" + index, full,
                on ? t("Klick: ablegen", "Click: take off") : t("Klick: anziehen", "Click: put on"));
        cut(x, y, 64, 65, on ? 0xFF2F9D55 : GOLD, 4);
        cut(x + (on ? 2 : 1), y + (on ? 2 : 1), on ? 60 : 62, on ? 61 : 63,
                on ? 0xFF5C222E : hover ? 0xFF85505A : 0xFF703E42, 3);
        String key = "slot:" + d.cosSub + ":" + index;
        int[] pixels = PICTURES.get(key);
        if (pixels == null) {
            pixels = slotPicture(d.cosSub, index);
            PICTURES.put(key, pixels);
        }
        c.image("slot" + (index % 9), pixels, 174, 141, x + 3, y + 3, 58, 47);
        fill(x + 3, y + 52, 58, 10, 0xFFFAEED0);
        if (c.width(name) <= 58) {
            center(x + 32, y + 53, name, INK);
        } else {
            // Lange Namen etwas kleiner, damit nichts abgeschnitten wird
            float scale = Math.max(.6f, 58f / c.width(name));
            c.push(x + 32 - c.width(name) * scale / 2, y + 53 + (8 - 8 * scale) / 2, 0, scale);
            c.text(name, 0, 0, INK);
            c.pop();
        }
        if (on) diamond(x + 56, y + 8, 5, 0xFF2F9D55);
    }

    private static int[] slotPicture(int sub, int index) {
        Cosmetics.Picture picture;
        if (sub == 0) {
            picture = new Cosmetics.Picture(32, 16);
            Cosmetics.pet(index, false, 1, false, picture);
        } else if (sub == 1) {
            picture = new Cosmetics.Picture(180, 6);
            Cosmetics.wings(index, -1, .25, picture);
        } else {
            picture = new Cosmetics.Picture(20, 14);
            Cosmetics.figure(picture);
            Cosmetics.aura(index, -1, .5, Math.cos(Math.toRadians(20)), Math.sin(Math.toRadians(20)), true, picture);
        }
        return render(picture, 174, 141, 99, null);
    }

    private static int[] render(Cosmetics.Picture picture, int w, int h, double most, double[] fixed) {
        int[] out = new int[w * h];
        picture.draw(w, h, most, fixed, (x, y, length, rgb) ->
                java.util.Arrays.fill(out, y * w + x, y * w + x + length, 0xFF000000 | rgb));
        return out;
    }

    private void cosmeticsPreview() {
        int fx = RX, fy = PY + 58;
        cut(fx, fy, CW, 172, GOLD, 4);
        cut(fx + 2, fy + 2, CW - 4, 168, 0xFF4C1828, 3);
        String head = t("So siehst du aus", "This is you");
        int hw = c.width(head) + 14;
        cut(RC - hw / 2, fy - 6, hw, 13, 0xFFE6BD55, 3);
        center(RC, fy - 3, head, INK);

        // Flügel sieht man von hinten, alles andere von vorn
        double yaw = d.cosSub == 1 ? 171 : 24;
        Cosmetics.Picture picture = new Cosmetics.Picture(yaw, 12);
        Cosmetics.figure(picture);
        if (d.cosWing >= 0) Cosmetics.wings(d.cosWing, d.cosWingHue, d.time, picture);
        if (d.cosAura >= 0) {
            Cosmetics.aura(d.cosAura, d.cosAuraPalette, d.time, Math.cos(Math.toRadians(yaw)),
                    Math.sin(Math.toRadians(yaw)), true, picture);
        }
        if (d.cosPet >= 0) {
            if (d.cosShoulder) {
                Cosmetics.pet(d.cosPet, true, d.time, false, Cosmetics.moved(picture, .62, 6.2, 24, 0));
            } else {
                Cosmetics.pet(d.cosPet, false, d.time, true,
                        Cosmetics.moved(picture, .95, d.cosSub == 1 ? -18 : 16, 0, d.cosSub == 1 ? -4 : 6));
            }
        }
        int w = (CW - 8) * 3, h = 164 * 3;
        // Feste Maße (Maßstab, Mitte), damit beim Bewegen nichts wackelt
        c.image("preview", render(picture, w, h, 0, new double[]{d.cosWing >= 0 ? 10.2 : 11.6, 0, 17.5}), w, h,
                fx + 4, fy + 4, CW - 8, 164);
        if (d.cosPet >= 0 && !d.cosName.isEmpty()) {
            int nw = c.width(d.cosName) + 6;
            fill(RC - nw / 2, fy + 12, nw, 12, 0x80000000);
            center(RC, fy + 14, d.cosName, 0xFFFFD25A);
        }

        int y = PY + 236;
        if (d.cosSub == 0) {
            if (d.cosPet >= 0) {
                text("Name", RX + 16, y + 4, INK);
                boolean hover = over(RX + 56, y, 126, 16, "cos:name", t("Klick: Name ändern", "Click to rename"));
                fill(RX + 56, y, 126, 16, GOLD);
                fill(RX + 57, y + 1, 124, 14, hover ? 0xFF3A2430 : 0xFF1A1014);
                text(clip(d.cosName, 116), RX + 62, y + 4, CREAM);
                mode(RX + 24, y + 21, t("Läuft nach", "Follows"), !d.cosShoulder, "cos:follow");
                mode(RX + 100, y + 21, t("Auf Schulter", "Shoulder"), d.cosShoulder, "cos:shoulder");
            } else {
                center(RC, y + 10, t("Links ein Haustier anklicken", "Pick a pet on the left"), SOFT);
            }
        } else {
            boolean wings = d.cosSub == 1;
            int colours = wings ? Cosmetics.HUES.length : Cosmetics.PALETTES.length;
            int picked = wings ? d.cosWingHue : d.cosAuraPalette;
            center(RC, y, t("Farbe", "Colour"), INK);
            int step = 19, left = RC - (colours + 1) * step / 2;
            for (int k = -1; k < colours; k++) {
                int x = left + (k + 1) * step;
                over(x, y + 12, 17, 17, "cos:col:" + k, k < 0 ? t("Original", "Original")
                        : wings ? Cosmetics.HUES[k] : Cosmetics.PALETTES[k]);
                cut(x, y + 12, 17, 17, k == picked ? 0xFF2F9D55 : BROWN, 3);
                int colour = k < 0 ? 0xFFF3E2B4 : 0xFF000000 | (wings ? Cosmetics.hueColor(k)
                        : Cosmetics.PALETTE_COLORS[k][0]);
                cut(x + 2, y + 14, 13, 13, colour, 2);
                if (k < 0) center(x + 9, y + 17, "O", INK);
            }
        }
        int ly = PY + 280;
        mode(RC - 70, ly, t("Logo am Namen: ", "Logo by name: ") + (d.cosLogo ? t("An", "On") : t("Aus", "Off")),
                d.cosLogo, "cos:logo", 140);
        center(RC, PY + 298, t("Andere sehen es noch nicht", "Others can't see it yet"), SOFT);
    }

    private void mode(int x, int y, String label, boolean on, String id) {
        mode(x, y, label, on, id, 74);
    }

    private void mode(int x, int y, String label, boolean on, String id, int w) {
        boolean hover = over(x, y, w, 15, id, (String[]) null);
        cut(x, y, w, 15, on ? 0xFF2F9D55 : GOLD, 3);
        cut(x + 1, y + 1, w - 2, 13, on ? 0xFF2F9D55 : hover ? 0xFFFFF3D0 : 0xFFEBD6AA, 2);
        center(x + w / 2, y + 4, label, on ? CREAM : INK);
    }

    // ---------- Bausteine ----------

    private boolean over(int x, int y, int w, int h, String id, String... help) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        if (hover) {
            hit = id;
            tip = help == null || help.length == 0 || help[0] == null ? null : help;
        }
        return hover;
    }

    private void fill(int x, int y, int w, int h, int colour) {
        c.fill(x, y, x + w, y + h, colour);
    }

    /** Rechteck mit abgeschrägten Ecken. */
    private void cut(int x, int y, int w, int h, int colour, int r) {
        for (int i = 0; i < h; i++) {
            int k = Math.max(0, Math.max(r - i, r - (h - 1 - i)));
            fill(x + k, y + i, w - 2 * k, 1, colour);
        }
    }

    private void line(int x1, int y1, int x2, int y2, int colour, int thick) {
        int steps = Math.max(1, Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1)));
        for (int i = 0; i <= steps; i++) {
            fill(x1 + Math.round((x2 - x1) * i / (float) steps), y1 + Math.round((y2 - y1) * i / (float) steps),
                    thick, thick, colour);
        }
    }

    private void oval(int cx, int cy, int rx, int ry, int colour) {
        for (int deg = 10; deg < 350; deg += 3) {
            double a = Math.toRadians(deg - 60);
            fill(cx + (int) Math.round(Math.cos(a) * rx), cy + (int) Math.round(Math.sin(a) * ry), 1, 1, colour);
        }
    }

    private void dots(int x, int y, int w) {
        for (int px = 0; px < w; px += 5) fill(x + px, y, 2, 1, LINE);
    }

    private void text(String s, int x, int y, int colour) {
        c.text(s, x, y, colour);
    }

    private void center(int x, int y, String s, int colour) {
        text(s, x - (c.width(s) - 1) / 2, y, colour);
    }

    private void textRight(String s, int right, int y, int colour) {
        text(s, right - c.width(s) + 1, y, colour);
    }

    private String clip(String s, int width) {
        while (!s.isEmpty() && c.width(s) > width) s = s.substring(0, s.length() - 1);
        return s;
    }

    private void item(String name, int x, int y) {
        if (name == null) return;
        // Das Totem als echtes Item: die reine Bilddatei zeigt bei manchen Texturenpaketen mehrere übereinander
        if (name.equals("totem_of_undying")) c.item(name, x, y);
        else c.texture("item/" + name, x, y, 16, 16, -1);
    }

    private void big(String name, int x, int y, int alpha) {
        c.texture("item/" + name, x, y, 96, 96, alpha << 24 | 0xFFFFFF);
    }

    private void flower(String flower, String deco) {
        c.push(PX + PW - 30, PY + PH - 36, 28, 1);
        c.texture("block/" + flower, -13, -12, 32, 32, 0x6E000000);
        c.texture("block/" + flower, -16, -16, 32, 32, -1);
        c.pop();
        c.texture("item/" + deco, MID + 30, PY + PH - 30, 16, 16, 0xBEFFFFFF);
    }

    private void hearts(int x, int y) {
        int full = (int) Math.ceil(Math.max(0, Math.min(1, d.health)) * 10);
        for (int k = 0; k < 10; k++) {
            c.texture("gui/sprites/hud/heart/container", x + k * 9, y, 9, 9, -1);
            if (k < full) c.texture("gui/sprites/hud/heart/full", x + k * 9, y, 9, 9, -1);
        }
    }

    private void banners(String left, String leftIcon, String right, String rightIcon) {
        banner(LC, left, leftIcon);
        banner(RC, right, rightIcon);
    }

    private void banner(int cx, String label, String icon) {
        int half = 68, y = PY + 13, h = 24;
        for (int sx = -1; sx <= 1; sx += 2) {
            int e = cx + sx * half;
            // Fahnenenden mit Kerbe
            for (int row = 0; row <= h; row++) {
                int notch = Math.round(8 * (1 - Math.abs(row - h / 2f) / (h / 2f)));
                int from = e - sx * 12, to = e + sx * (16 - notch);
                fill(Math.min(from, to), y + 5 + row, Math.abs(to - from) + 1, 1, 0xFF5E1822);
            }
            for (int i = 0; i <= 12; i++) {
                int len = 5 - i * 5 / 12;
                fill(e - sx * i, y + h, 1, len + 1, 0xFF3D1118);
            }
        }
        fill(cx - half, y, half * 2 + 1, h + 1, 0xFF8C2A35);
        fill(cx - half, y + 2, half * 2 + 1, 1, GOLD);
        fill(cx - half, y + h - 2, half * 2 + 1, 1, GOLD);
        fill(cx - half, y, half * 2 + 1, 1, 0xFFB4505A);
        int w = (c.width(label) - 1) * 2;
        c.push(cx - w / 2, y + (h - 14) / 2 + 1, 0, 2);
        c.text(label, 1, 1, 0xFF5E1822);
        c.text(label, 0, 0, CREAM);
        c.pop();
        int reach = Math.min(56, w / 2 + 20);
        item(icon, cx - reach - 8, PY + 17);
        item(icon, cx + reach - 8, PY + 17);
    }

    private static int rowY(int i) {
        return PY + 49 + i * 35;
    }

    private void row(int x, int i, String icon, String name, String sub, String id, String... help) {
        int y = rowY(i);
        over(x, y - 2, CW + 4, 30, id, help);
        boolean hover = id.equals(hit);
        cut(x, y + 1, 24, 24, 0xFFD6C095, 4);
        cut(x, y, 24, 24, BROWN, 4);
        cut(x + 1, y + 1, 22, 22, GOLD, 3);
        cut(x + 3, y + 3, 18, 18, hover ? 0xFFFFF8DC : 0xFFF3E2B4, 2);
        fill(x + 4, y + 1, 16, 1, 0xFFFFF0B0);
        item(icon, x + 4, y + 4);
        text(clip(name, CW - 48), x + 32, y + 3, hover ? RED : INK);
        text(clip(sub, CW - 32 - subLimit(id)), x + 32, y + 15, SOFT);
        if (i < (d.tab == 2 && x == LX ? 4 : d.tab == 2 || d.tab == 1 ? 3 : 2)) dots(x + 32, y + 29, CW - 32);
    }

    /** Platz, den die Knöpfe rechts neben der Beschreibung brauchen. */
    private int subLimit(String id) {
        return switch (id) {
            case "moveChat" -> 116;
            case "moveWatch", "moveCalc" -> 80;
            case "watchKeys" -> 46;
            case "watchTimer", "watchSize", "calcSize", "watchTone" -> 40;
            case "share" -> 88;
            case "movePrice" -> 118;
            case "openColour" -> 66;
            case "openMessages", "openSearch", "openNotes", "openCommands", "openIgnore", "openReport",
                    "tracker" -> 62;
            case "size:0", "book:0", "alarms", "moveTotems", "openRing", "openPop", "armorPercent", "openDrop",
                    "moveEffects", "nextTone", "openWords", "openLook", "openLook2" -> 40;
            case "awayMinutes", "payLimit" -> 38;
            default -> 18;
        };
    }

    private static final String[] COG = {"...###...", ".#.###.#.", ".#######.", "###...###", "###...###",
            "###...###", ".#######.", ".#.###.#.", "...###..."};

    /** Goldknopf mit Zahnrad für die Zeilen, bei denen es noch mehr einzustellen gibt. */
    private void gear(int x, int i, String id) {
        int left = x + CW - 36, y = rowY(i) + 5;
        boolean hover = over(left, y, 17, 15, id, t("Mehr einstellen", "More settings"));
        cut(left, y + 1, 17, 15, 0xFFCDB684, 3);
        cut(left, y, 17, 15, BROWN, 3);
        cut(left + 1, y + 1, 15, 13, hover ? 0xFFFFE08A : GOLD, 2);
        fill(left + 3, y + 2, 11, 1, 0xFFFFF0B0);
        for (int r = 0; r < 9; r++) {
            for (int c2 = 0; c2 < 9; c2++) {
                if (COG[r].charAt(c2) == '#') fill(left + 4 + c2, y + 3 + r, 1, 1, 0xFF3A2414);
            }
        }
    }

    /** Smaragd als Schalter. Ohne eigenen Namen schaltet ein Klick auf die ganze Zeile. */
    private void seal(int x, int i, boolean on) {
        seal(x, i, on, null);
    }

    private void seal(int x, int i, boolean on, String id) {
        int cx = x + CW - 7, cy = rowY(i) + 12;
        if (id != null) over(cx - 11, cy - 11, 22, 22, id, on ? t("An - Klick: aus", "On - click: off")
                : t("Aus - Klick: an", "Off - click: on"));
        diamond(cx, cy, 9, 0xFFB8862B);
        diamond(cx, cy, 8, 0xFFF0D27A);
        diamond(cx, cy, 6, 0xFF3A2A14);
        if (!on) return;
        diamond(cx, cy, 5, 0xFF1F9D55);
        for (int k = 0; k <= 5; k++) {
            fill(cx - (5 - k), cy - k, 5 - k, 1, 0xFF8FF5B8);
            fill(cx, cy - k, 6 - k, 1, 0xFF4FD98A);
        }
        fill(cx - 1, cy - 2, 1, 1, 0xFFFFFFFF);
    }

    private void diamond(int cx, int cy, int r, int colour) {
        for (int k = -r; k <= r; k++) fill(cx - (r - Math.abs(k)), cy + k, 2 * (r - Math.abs(k)) + 1, 1, colour);
    }

    private void tag(int x, int i, String name, String label, int colour) {
        int tx = x + 32 + c.width(name) + 4, w = c.width(label) + 7;
        if (tx + w > x + CW - 18) return;
        cut(tx, rowY(i) + 1, w, 11, colour, 2);
        text(label, tx + 4, rowY(i) + 3, TAG);
    }

    /** Kleiner Goldknopf, rechtsbündig. Gibt seine linke Kante zurück. */
    private int button(int right, int y, String label, String id, String help) {
        int w = c.width(label) + 9, x = right - w;
        boolean hover = over(x, y, w, 15, id, help);
        cut(x, y + 1, w, 15, 0xFFCDB684, 3);
        cut(x, y, w, 15, BROWN, 3);
        cut(x + 1, y + 1, w - 2, 13, hover ? 0xFFFFE08A : GOLD, 2);
        fill(x + 3, y + 2, w - 6, 1, 0xFFFFF0B0);
        text(label, x + 5, y + 4, 0xFF3A2414);
        return x;
    }

    private void panel(int x, int y, int h, String title, boolean dark) {
        cut(x, y + 2, CW, h, 0xFFCDB684, 4);
        cut(x, y, CW, h, BROWN, 4);
        cut(x + 1, y + 1, CW - 2, h - 2, GOLD, 3);
        cut(x + 3, y + 3, CW - 6, h - 6, dark ? WINE : 0xFFFDF6E0, 2);
        int w = c.width(title) + 9;
        cut(x + CW / 2 - w / 2, y - 5, w, 11, GOLD, 2);
        center(x + CW / 2, y - 3, title, 0xFF3A2414);
    }

    private void entry(int x, int y, String left, String right, int colour, int leftColour) {
        text(clip(left, CW - 22 - c.width(right)), x + 8, y, leftColour);
        textRight(right, x + CW - 8, y, colour);
    }

    /** Eingeklebter Zettel mit Büroklammer. */
    private void sticky(int cx, int y, String first, String second) {
        int w = Math.max(c.width(first), c.width(second)) + 29;
        c.push(cx, y + 18, -2.5f, 1);
        int x = -w / 2;
        fill(x + 2, -11, w, 25, 0x3C5A3C14);
        fill(x, -13, w, 25, 0xFFFBF0B8);
        center(0, -8, first, RED);
        center(0, 2, second, INK);
        fill(-19, -17, 39, 8, 0xAACDBE96);
        int kx = x + 6, ky = -21, grey = 0xFF8D949E;
        fill(kx, ky + 4, 1, 17, grey);
        fill(kx, ky + 20, 8, 1, grey);
        fill(kx + 7, ky, 1, 21, grey);
        fill(kx + 2, ky, 6, 1, grey);
        fill(kx + 2, ky, 1, 16, grey);
        fill(kx + 2, ky + 15, 4, 1, grey);
        fill(kx + 5, ky + 5, 1, 11, grey);
        c.pop();
    }

    private void slip(int x, int y, String message, String icon, int colour, float degrees) {
        int w = c.width(message) + 37;
        c.push(x + w / 2f, y + 13, degrees, 1);
        int left = -w / 2;
        fill(left + 2, -9, w - 2, 23, 0x3C5A3C14);
        fill(left, -11, w - 2, 23, colour);
        text(message, left + 8, -3, INK);
        item(icon, left + w - 23, -7);
        fill(-15, -13, 31, 6, 0xB4CDBE96);
        c.pop();
    }

    private void stamp(int x, int y, String label) {
        int w = c.width(label) + 17;
        c.push(x + w / 2f, y + 12, -11, 1);
        int left = -w / 2, red = 0xC8A02822;
        fill(left, -10, w, 2, red);
        fill(left, 8, w, 2, red);
        fill(left, -8, 2, 16, red);
        fill(left + w - 2, -8, 2, 16, red);
        text(label, left + 9, -3, 0xDCA02822);
        c.pop();
    }

    private String money(double value) {
        return "$" + String.format(d.german ? Locale.GERMANY : Locale.US, "%,.0f", value);
    }
}
