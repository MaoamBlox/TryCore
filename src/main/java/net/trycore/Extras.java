package net.trycore;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Namens-Alarm, Verkaufs-Tracker, Chat-Suche, Notizblock, Schnellbefehle, Themen, Umriss, Fadenkreuz. */
final class Extras {
    private Extras() {}

    private static String t(String de, String en) {
        return TryCore.t(de, en);
    }

    // ---------- Eigene Farbe ----------

    static int accent() {
        return 0xFF000000 | TryCore.settings.accent;
    }

    /** Mischt die Farbe in einen Grundton. Die Deckkraft kommt vom Grundton. */
    static int mix(int base, int color, float part) {
        int out = base & 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = base >> shift & 0xFF, b = color >> shift & 0xFF;
            out |= Math.round(a + (b - a) * part) << shift;
        }
        return out;
    }

    // ---------- Chat: Verlauf, Namens-Alarm, Verkäufe ----------

    record Entry(String time, String text) {}

    static final List<Entry> history = new ArrayList<>();
    private static long alarmUntil;

    private static final Pattern SALE = Pattern.compile(
            "^\\W*SMP » Du hast (\\d[\\d.,]*) Items? für [^0-9]{0,6}(\\d[\\d.,]*)\\s*([kKmM])?[^:]*verkauft");

    /** Bekommt jede Chatzeile (ohne Farbcodes), bevor sie angezeigt wird. */
    static void chat(String plain, boolean privateMessage) {
        history.add(new Entry(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), plain));
        if (history.size() > 1000) history.removeFirst();
        if (!TryCore.onTryCity()) return;
        sale(plain);
        money(plain);
        if (TryCore.settings.nameAlarm && !privateMessage) nameAlarm(plain);
    }

    private static void sale(String plain) {
        Matcher m = SALE.matcher(plain);
        if (!m.find()) return;
        newDay();
        double money = number(m.group(2));
        String unit = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
        if (unit.equals("k")) money *= 1_000;
        if (unit.equals("m")) money *= 1_000_000;
        TryCore.settings.salesMoney += money;
        TryCore.settings.salesItems += (long) number(m.group(1));
        Sold.sale((long) number(m.group(1)), money);
        TryCore.settings.save();
    }

    // ---------- Statistik: was rein kommt und was raus geht ----------

    static final String[] EARNED = {"+sell", "+order", "+pay"};
    static final String[] SPENT = {"-shop", "-claim", "-pay", "-fee"};

    private static final String SUM = "[^0-9-]{0,6}(-?\\d[\\d.,]*)\\s*([kKmM])?";
    // Alle Muster beginnen am Zeilenanfang, damit Spieler im Chat nichts vortäuschen können
    private static final Pattern BOUGHT = Pattern.compile("^\\W*SMP » Du hast .+? für " + SUM + " gekauft");
    private static final Pattern SOLD = Pattern.compile("^\\W*SMP » Du hast .+? für " + SUM + " verkauft");
    private static final Pattern ORDER = Pattern.compile(
            "^\\W*(?:\\w+ » )?Du hast ([\\d.,]+)x (.+?) geliefert und " + SUM + " erhalten");
    private static final Pattern TRANSFER = Pattern.compile("^\\W*Geld » " + SUM);
    private static final Pattern CLAIM = Pattern.compile("^\\W*Claim » Chunk gekauft für " + SUM);
    private static final Pattern FEE = Pattern.compile("^\\W*Bank » Tagesgebühr " + SUM);

    private static void money(String plain) {
        // Unsichtbare Abstandszeichen der Server-Schrift entfernen
        String line = plain.replaceAll("[\\uE000-\\uF8FF]", "").strip();
        double value;
        if ((value = amount(SOLD, line)) != 0) book("+sell", value);
        else if ((value = amount(BOUGHT, line)) != 0) book("-shop", value);
        else if (delivery(line)) return;
        else if ((value = amount(TRANSFER, line)) != 0) book(value < 0 ? "-pay" : "+pay", value);
        else if ((value = amount(CLAIM, line)) != 0) book("-claim", value);
        else if ((value = amount(FEE, line)) != 0) book("-fee", value);
    }

    record Delivery(long time, String item, long amount, double money) {}

    private static boolean delivery(String line) {
        Matcher m = ORDER.matcher(line);
        if (!m.find()) return false;
        long count = (long) number(m.group(1));
        double value = number(m.group(3).replace("-", ""));
        String unit = m.group(4) == null ? "" : m.group(4).toLowerCase(Locale.ROOT);
        if (unit.equals("k")) value *= 1_000;
        if (unit.equals("m")) value *= 1_000_000;
        var list = TryCore.settings.orders;
        list.add(new Delivery(System.currentTimeMillis(), m.group(2).strip(), count, value));
        long oldest = System.currentTimeMillis() - 31L * 24 * 3_600_000;
        list.removeIf(entry -> entry.time() < oldest);
        while (list.size() > 2000) list.removeFirst();
        Away.order(count, value);
        book("+order", value);
        return true;
    }

    /** Betrag mit Vorzeichen, 0 wenn die Zeile nicht passt. */
    private static double amount(Pattern pattern, String line) {
        Matcher m = pattern.matcher(line);
        if (!m.find()) return 0;
        String raw = m.group(1);
        double value = number(raw.startsWith("-") ? raw.substring(1) : raw);
        String unit = m.group(2) == null ? "" : m.group(2).toLowerCase(Locale.ROOT);
        if (unit.equals("k")) value *= 1_000;
        if (unit.equals("m")) value *= 1_000_000;
        return raw.startsWith("-") ? -value : value;
    }

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Europe/Berlin"));
    }

    private static void book(String kind, double value) {
        Away.booked(kind, Math.abs(value));
        var days = TryCore.settings.stats;
        days.computeIfAbsent(today().toString(), d -> new HashMap<>()).merge(kind, Math.abs(value), Double::sum);
        // Älter als 31 Tage wird gelöscht
        String oldest = today().minusDays(31).toString();
        days.keySet().removeIf(day -> day.compareTo(oldest) < 0);
        TryCore.settings.save();
    }

    /** Summe einer Art über die letzten Tage (1 = nur heute). */
    static double total(int days, String... kinds) {
        double sum = 0;
        for (int i = 0; i < days; i++) {
            var day = TryCore.settings.stats.get(today().minusDays(i).toString());
            if (day == null) continue;
            for (String kind : kinds) sum += day.getOrDefault(kind, 0.0);
        }
        return sum;
    }

    // ---------- Ignorier-Liste ----------

    private static final Pattern TPA_FROM = Pattern.compile("^\\W*TPA » ([.*]?\\w{1,16}) hat dir");

    static boolean isIgnored(String name) {
        for (String word : TryCore.settings.ignored.split("[,; ]+")) {
            if (!word.isEmpty() && word.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    /** Spielerchat oder TPA-Anfrage von jemandem auf der Liste? Private MSGs prüft readServerMsg. */
    static boolean hidden(String plain) {
        if (TryCore.settings.ignored.isBlank()) return false;
        String line = plain.replaceAll("[\\uE000-\\uF8FF]", "").strip();
        Matcher tpa = TPA_FROM.matcher(line);
        if (tpa.find()) return isIgnored(tpa.group(1));
        int colon = line.indexOf(':');
        if (colon < 0) return false;
        String sender = line.substring(0, colon);
        if (sender.contains("»")) return false;       // Servermeldung
        sender = sender.replaceAll("\\[[^\\]]*\\]", " ");    // Clan-Kürzel nicht mitzählen
        for (String part : sender.split("[^A-Za-z0-9_.*]+")) {
            if (!part.isEmpty() && isIgnored(part)) return true;
        }
        return false;
    }

    static final class IgnoreScreen extends Screen {
        IgnoreScreen() {
            super(Component.literal(t("Ignorier-Liste", "Ignore list")));
        }

        @Override
        protected void init() {
            int w = Math.min(360, width - 20), x = (width - w) / 2;
            addRenderableWidget(new StringWidget(x, height / 2 - 46, w, 12, Component.literal(
                    t("Spielernamen mit Komma trennen.", "Player names, comma separated.")), font));
            addRenderableWidget(new StringWidget(x, height / 2 - 34, w, 12, Component.literal(
                    t("Du siehst ihren Chat, MSGs und TPAs nicht mehr.",
                            "Their chat, MSGs and TPAs are hidden.")), font));
            EditBox box = new EditBox(font, x, height / 2 - 16, w, 20, Component.literal(t("Namen", "Names")));
            box.setMaxLength(1000);
            box.setValue(TryCore.settings.ignored);
            box.setResponder(text -> TryCore.settings.ignored = text);
            addRenderableWidget(box);
            addRenderableWidget(Button.builder(Component.literal(t("Zurück", "Back")), b -> TryCore.openMenu())
                    .bounds(x + w / 2 - 50, height / 2 + 14, 100, 20).build());
        }

        @Override
        public void removed() {
            TryCore.settings.save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    /** Versteht 192, 1.234, 1,234, 1.234,56 und 1,234.56. */
    static double number(String text) {
        String s = text.replaceAll("[.,]+$", "");
        int dot = s.lastIndexOf('.'), comma = s.lastIndexOf(',');
        int last = Math.max(dot, comma);
        boolean decimal = last >= 0 && (dot >= 0 && comma >= 0
                || s.length() - last - 1 != 3 && s.indexOf(s.charAt(last)) == last);
        String digits = decimal
                ? s.substring(0, last).replaceAll("[.,]", "") + "." + s.substring(last + 1)
                : s.replaceAll("[.,]", "");
        try {
            return Double.parseDouble(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void newDay() {
        String today = LocalDate.now(ZoneId.of("Europe/Berlin")).toString();
        if (today.equals(TryCore.settings.salesDay)) return;
        TryCore.settings.salesDay = today;
        TryCore.settings.salesMoney = 0;
        TryCore.settings.salesItems = 0;
        TryCore.settings.salesList.clear();
    }

    private static void nameAlarm(String plain) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        // Nur Spielerchat "Rang Name [Clan]: Text"; Servermeldungen und eigene Zeilen zählen nicht
        int colon = plain.indexOf(':');
        if (colon < 0) return;
        String own = player.getName().getString().toLowerCase(Locale.ROOT);
        if (plain.substring(0, colon).toLowerCase(Locale.ROOT).contains(own)) return;
        String text = plain.substring(colon + 1).toLowerCase(Locale.ROOT);
        boolean hit = text.contains(own);
        for (String word : TryCore.settings.nameWords.split(",")) {
            String w = word.trim().toLowerCase(Locale.ROOT);
            if (w.length() >= 2 && text.contains(w)) hit = true;
        }
        if (!hit) return;
        Away.request(plain);
        alarmUntil = System.currentTimeMillis() + 3000;
        player.playSound(SoundEvents.NOTE_BLOCK_BELL.value(), 1f, 1.6f);
    }

    // ---------- Anzeigen auf dem Bildschirm ----------

    private static float salesBoxX, salesBoxY, salesBoxW, salesBoxH;

    static void hud(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        if (System.currentTimeMillis() < alarmUntil) {
            String text = t("Jemand hat dich erwähnt!", "Someone mentioned you!");
            int x = (client.getWindow().getGuiScaledWidth() - client.font.width(text)) / 2;
            g.fill(x - 6, 26, x + client.font.width(text) + 6, 40, 0xC0101016);
            g.fill(x - 6, 40, x + client.font.width(text) + 6, 41, accent());
            g.text(client.font, text, x, 29, 0xFFFFFFFF);
        }
        if (TryCore.settings.salesTracker && TryCore.onTryCity()
                && !(TryCore.currentScreen() instanceof SalesMoveScreen)) {
            sales(g);
        }
    }

    private static void sales(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
        Font font = client.font;
        newDay();
        String head = t("Heute verkauft", "Sold today");
        // Jede Sorte einzeln, die mit dem meisten Geld oben
        var sorted = new ArrayList<>(TryCore.settings.salesList.entrySet());
        sorted.sort((x, y) -> Double.compare(y.getValue()[1], x.getValue()[1]));
        List<String> names = new ArrayList<>(), values = new ArrayList<>();
        for (var entry : sorted.subList(0, Math.min(8, sorted.size()))) {
            names.add(String.format(TryCore.locale(), "%,.0fx ", entry.getValue()[0]) + entry.getKey());
            values.add("$" + String.format(TryCore.locale(), "%,.0f", entry.getValue()[1]));
        }
        String more = sorted.size() > 8 ? "+ " + (sorted.size() - 8) + t(" weitere", " more")
                : sorted.isEmpty() ? t("Noch nichts", "Nothing yet") : "";
        int w = Math.max(font.width(head), font.width(more)) + 12;
        for (int i = 0; i < names.size(); i++) w = Math.max(w, font.width(names.get(i)) + font.width(values.get(i)) + 22);
        int h = 14 + names.size() * 11 + (more.isEmpty() ? 0 : 11);
        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();
        float x = TryCore.settings.salesX < 0 ? 3 : (float) (TryCore.settings.salesX * screenW);
        float y = TryCore.settings.salesY < 0 ? 3 : (float) (TryCore.settings.salesY * screenH);
        x = Math.max(0, Math.min(x, screenW - w));
        y = Math.max(0, Math.min(y, screenH - h));
        salesBoxX = x;
        salesBoxY = y;
        salesBoxW = w;
        salesBoxH = h;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.fill(0, 0, w, h, 0x90000000);
        g.fill(0, 0, 2, h, accent());
        g.text(font, head, 7, 3, accent());
        for (int i = 0; i < names.size(); i++) {
            g.text(font, names.get(i), 7, 14 + i * 11, 0xFFFFFFFF);
            g.text(font, values.get(i), w - 5 - font.width(values.get(i)), 14 + i * 11, 0xFFFFC233);
        }
        if (!more.isEmpty()) g.text(font, more, 7, 14 + names.size() * 11, 0xFFB8B8C4);
        g.pose().popMatrix();
    }

    static final class SalesMoveScreen extends Screen {
        private boolean wasDown = true, dragging;
        private float dragX, dragY;

        SalesMoveScreen() {
            super(Component.literal(t("Verkaufs-Tracker verschieben", "Move sales tracker")));
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(t("Fertig", "Done")), b -> TryCore.openMenu())
                    .bounds(width / 2 - 100, 20, 96, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Zurücksetzen", "Reset")), b -> {
                TryCore.settings.salesX = -1;
                TryCore.settings.salesY = -1;
                TryCore.settings.save();
            }).bounds(width / 2 + 4, 20, 96, 20).build());
        }

        void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            sales(g);
            boolean down = mouseDown();
            if (down && !wasDown && mouseX >= salesBoxX && mouseX < salesBoxX + salesBoxW
                    && mouseY >= salesBoxY && mouseY < salesBoxY + salesBoxH) {
                dragging = true;
                dragX = mouseX - salesBoxX;
                dragY = mouseY - salesBoxY;
            }
            if (dragging && down) {
                TryCore.settings.salesX = Math.max(0, mouseX - dragX) / width;
                TryCore.settings.salesY = Math.max(0, mouseY - dragY) / height;
            } else if (dragging) {
                dragging = false;
                TryCore.settings.save();
            }
            wasDown = down;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    private static boolean mouseDown() {
        return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(),
                GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    // ---------- Chat-Suche ----------

    static final class SearchScreen extends Screen {
        private String query = "";
        private int page;
        private final List<StringWidget> rows = new ArrayList<>();
        private StringWidget status;

        SearchScreen() {
            super(Component.literal(t("Chat-Suche", "Chat search")));
        }

        @Override
        protected void init() {
            int w = Math.min(420, width - 20), x = (width - w) / 2;
            EditBox box = new EditBox(font, x, 10, w, 18, Component.literal(t("Suchen", "Search")));
            box.setMaxLength(60);
            box.setValue(query);
            box.setResponder(text -> {
                query = text;
                page = 0;
                update();
            });
            addRenderableWidget(box);
            rows.clear();
            for (int y = 36; y < height - 48; y += 11) {
                StringWidget row = new StringWidget(x, y, w, 10, Component.empty(), font);
                rows.add(row);
                addRenderableWidget(row);
            }
            status = new StringWidget(x, height - 44, w, 10, Component.empty(), font);
            addRenderableWidget(status);
            addRenderableWidget(Button.builder(Component.literal(t("< Älter", "< Older")), b -> {
                page++;
                update();
            }).bounds(x, height - 30, 80, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Zurück", "Back")), b -> TryCore.openMenu())
                    .bounds(x + w / 2 - 40, height - 30, 80, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Neuer >", "Newer >")), b -> {
                page--;
                update();
            }).bounds(x + w - 80, height - 30, 80, 20).build());
            setInitialFocus(box);
            update();
        }

        private void update() {
            String needle = query.toLowerCase(Locale.ROOT);
            List<String> found = new ArrayList<>();
            int w = Math.min(420, width - 20);
            for (Entry entry : history) {
                if (!entry.text().toLowerCase(Locale.ROOT).contains(needle)) continue;
                String line = "[" + entry.time() + "] " + entry.text();
                // Lange Nachrichten auf mehrere Zeilen verteilen
                while (!line.isEmpty()) {
                    String part = font.plainSubstrByWidth(line, w);
                    if (part.isEmpty()) break;
                    found.add(part);
                    line = line.substring(part.length());
                }
            }
            int perPage = Math.max(1, rows.size());
            int pages = Math.max(1, (found.size() + perPage - 1) / perPage);
            page = Math.max(0, Math.min(page, pages - 1));
            int end = found.size() - page * perPage, start = Math.max(0, end - perPage);
            for (int i = 0; i < rows.size(); i++) {
                rows.get(i).setMessage(Component.literal(start + i < end ? found.get(start + i) : ""));
            }
            status.setMessage(Component.literal(found.isEmpty()
                    ? t("Nichts gefunden (seit dem Start von Minecraft)", "Nothing found (since Minecraft started)")
                    : t("Seite ", "Page ") + (page + 1) + "/" + pages));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    // ---------- Notizblock ----------

    private static final int NOTE_LINES = 12;

    static final class NotesScreen extends Screen {
        NotesScreen() {
            super(Component.literal(t("Notizblock", "Notepad")));
        }

        @Override
        protected void init() {
            String[] lines = TryCore.settings.notes.split("\n", -1);
            String[] current = new String[NOTE_LINES];
            int w = Math.min(360, width - 20), x = (width - w) / 2;
            int step = Math.max(14, Math.min(20, (height - 62) / NOTE_LINES));
            addRenderableWidget(new StringWidget(x, 8, w, 12,
                    Component.literal(t("Notizblock (wird automatisch gespeichert)", "Notepad (saved automatically)")),
                    font));
            for (int i = 0; i < NOTE_LINES; i++) {
                current[i] = i < lines.length ? lines[i] : "";
                final int index = i;
                EditBox box = new EditBox(font, x, 22 + i * step, w, step - 2, Component.literal("" + (i + 1)));
                box.setMaxLength(120);
                box.setValue(current[i]);
                box.setResponder(text -> {
                    current[index] = text;
                    TryCore.settings.notes = String.join("\n", current);
                });
                addRenderableWidget(box);
            }
            addRenderableWidget(Button.builder(Component.literal(t("Zurück", "Back")), b -> TryCore.openMenu())
                    .bounds(x + w / 2 - 50, height - 28, 100, 20).build());
        }

        @Override
        public void removed() {
            TryCore.settings.save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    // ---------- Eigene Wörter für den Namens-Alarm ----------

    static final class WordsScreen extends Screen {
        WordsScreen() {
            super(Component.literal(t("Alarm-Wörter", "Alert words")));
        }

        @Override
        protected void init() {
            int w = Math.min(360, width - 20), x = (width - w) / 2;
            addRenderableWidget(new StringWidget(x, height / 2 - 34, w, 12, Component.literal(
                    t("Dein Name zählt immer. Weitere Wörter mit Komma:",
                            "Your name always counts. More words, comma separated:")), font));
            EditBox box = new EditBox(font, x, height / 2 - 16, w, 20, Component.literal(t("Wörter", "Words")));
            box.setMaxLength(200);
            box.setValue(TryCore.settings.nameWords);
            box.setResponder(text -> TryCore.settings.nameWords = text);
            addRenderableWidget(box);
            addRenderableWidget(Button.builder(Component.literal(t("Zurück", "Back")), b -> TryCore.openMenu())
                    .bounds(x + w / 2 - 50, height / 2 + 14, 100, 20).build());
        }

        @Override
        public void removed() {
            TryCore.settings.save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    // ---------- Schnellbefehle ----------

    static final int COMMANDS = 8;

    static final class QuickCommand {
        String text = "";
        int key = -1;
    }

    private static final boolean[] held = new boolean[COMMANDS];

    private static QuickCommand command(int i) {
        while (TryCore.settings.commands.size() <= i) TryCore.settings.commands.add(new QuickCommand());
        return TryCore.settings.commands.get(i);
    }

    /** Ein Tastendruck schickt den Befehl genau einmal. Gedrückt halten wiederholt nichts. */
    private static void commandKeys(Minecraft client) {
        long window = client.getWindow().handle();
        for (int i = 0; i < Math.min(COMMANDS, TryCore.settings.commands.size()); i++) {
            QuickCommand quick = TryCore.settings.commands.get(i);
            boolean down = quick.key > 0 && GLFW.glfwGetKey(window, quick.key) == GLFW.GLFW_PRESS;
            boolean pressed = down && !held[i];
            held[i] = down;
            if (!pressed || TryCore.currentScreen() != null || client.player == null) continue;
            String text = quick.text.strip();
            if (text.startsWith("/")) text = text.substring(1);
            if (!text.isEmpty()) client.player.connection.sendCommand(text);
        }
    }

    static final class CommandScreen extends Screen {
        private int waiting = -1;

        CommandScreen() {
            super(Component.literal(t("Schnellbefehle", "Quick commands")));
        }

        @Override
        protected void init() {
            int w = Math.min(360, width - 20), x = (width - w) / 2;
            int step = Math.max(18, Math.min(22, (height - 62) / COMMANDS));
            addRenderableWidget(new StringWidget(x, 8, w, 12, Component.literal(
                    t("Befehl eintippen, dann Taste wählen (Entf = keine)",
                            "Type a command, then pick a key (Del = none)")), font));
            for (int i = 0; i < COMMANDS; i++) {
                QuickCommand quick = command(i);
                EditBox box = new EditBox(font, x, 22 + i * step, w - 104, step - 2,
                        Component.literal(t("Befehl", "Command")));
                box.setMaxLength(200);
                box.setValue(quick.text);
                box.setResponder(text -> quick.text = text);
                addRenderableWidget(box);
                final int index = i;
                String key = waiting == i ? t("> Taste <", "> key <")
                        : quick.key <= 0 ? t("Keine Taste", "No key")
                        : InputConstants.Type.KEYSYM.getOrCreate(quick.key).getDisplayName().getString();
                addRenderableWidget(Button.builder(Component.literal(key), b -> {
                    waiting = index;
                    rebuildWidgets();
                }).bounds(x + w - 100, 22 + i * step, 100, step - 2).build());
            }
            addRenderableWidget(Button.builder(Component.literal(t("Zurück", "Back")), b -> TryCore.openMenu())
                    .bounds(x + w / 2 - 50, height - 28, 100, 20).build());
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (waiting < 0) return super.keyPressed(event);
            int key = event.key();
            // Esc bricht ab, Entf und Rücktaste löschen die Taste
            if (key == 261 || key == 259) command(waiting).key = -1;
            else if (key != 256) command(waiting).key = key;
            held[waiting] = true;
            waiting = -1;
            rebuildWidgets();
            return true;
        }

        @Override
        public void removed() {
            TryCore.settings.save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    // ---------- Block-Umriss und Fadenkreuz ----------

    static void tick(Minecraft client) {
        commandKeys(client);
        if (!TryCore.settings.blockOutline || client.level == null || client.player == null
                || TryCore.currentScreen() != null) return;
        if (!(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        var shape = client.level.getBlockState(pos).getShape(client.level, pos);
        if (shape.isEmpty()) return;
        AABB box = shape.bounds().move(pos).inflate(0.004);
        Vec3[] c = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            c[i] = new Vec3((i & 1) != 0 ? box.maxX : box.minX, (i & 2) != 0 ? box.maxY : box.minY,
                    (i & 4) != 0 ? box.maxZ : box.minZ);
        }
        int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        try (var ignored = client.collectPerTickGizmos()) {
            for (int[] e : edges) {
                Gizmos.line(c[e[0]], c[e[1]], 0xFF000000 | TryCore.settings.outlineColor,
                        TryCore.settings.outlineWidth);
            }
        }
    }

    static final int GRID = 15;

    /** Fertige Vorlagen für das Fadenkreuz, 15 x 15 Zeichen am Stück. */
    static String preset(int which) {
        StringBuilder s = new StringBuilder(GRID * GRID);
        for (int y = 0; y < GRID; y++) {
            for (int x = 0; x < GRID; x++) {
                int dx = x - 7, dy = y - 7, ax = Math.abs(dx), ay = Math.abs(dy);
                boolean on = switch (which) {
                    case 0 -> (dx == 0 && ay >= 2 && ay <= 5) || (dy == 0 && ax >= 2 && ax <= 5);   // Plus
                    case 1 -> ax <= 1 && ay <= 1;                                                   // Punkt
                    case 2 -> Math.round(Math.sqrt(dx * dx + dy * dy)) == 5 || (dx == 0 && dy == 0); // Kreis
                    case 3 -> (dy == 0 && ax <= 5) || (dx == 0 && dy > 0 && dy <= 5);               // T
                    case 4 -> ax == ay && ax >= 2 && ax <= 5;                                       // X
                    default -> false;
                };
                s.append(on ? '#' : '.');
            }
        }
        return s.toString();
    }

    /** Zeichnet das eigene Fadenkreuz. unit = Größe eines Kästchens in GUI-Einheiten. */
    static void crosshair(GuiGraphicsExtractor g, float cx, float cy, float unit) {
        String pixels = TryCore.settings.crossPixels;
        if (pixels == null || pixels.length() != GRID * GRID) pixels = preset(0);
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(unit / 4, unit / 4);      // ein Kästchen = 4 x 4
        if (TryCore.settings.crossOutline) {
            for (int i = 0; i < GRID * GRID; i++) {
                if (pixels.charAt(i) != '#') continue;
                int x = (i % GRID) * 4 - 30, y = (i / GRID) * 4 - 30;
                g.fill(x - 2, y - 2, x + 6, y + 6, 0xFF000000);
            }
        }
        for (int i = 0; i < GRID * GRID; i++) {
            if (pixels.charAt(i) != '#') continue;
            int x = (i % GRID) * 4 - 30, y = (i / GRID) * 4 - 30;
            g.fill(x, y, x + 4, y + 4, 0xFF000000 | TryCore.settings.crossColor);
        }
        g.pose().popMatrix();
    }

    // ---------- Einstellungen weitergeben ----------

    static String status = "";

    /** Notizen, Schnellbefehle und Verkaufszahlen bleiben privat und werden nie übernommen. */
    private static final List<String> PRIVATE_KEYS =
            List.of("notes", "commands", "salesDay", "salesMoney", "salesItems", "stats", "ignored",
                    "orders", "salesList");

    static void exportSettings() {
        JsonObject json = new Gson().toJsonTree(TryCore.settings).getAsJsonObject();
        PRIVATE_KEYS.forEach(json::remove);
        json.addProperty("trycore", 1);
        Minecraft.getInstance().keyboardHandler.setClipboard(new Gson().toJson(json));
        status = t("Kopiert! Mit Strg+V verschicken", "Copied! Send with Ctrl+V");
    }

    static void importSettings() {
        try {
            JsonObject incoming = JsonParser.parseString(Minecraft.getInstance().keyboardHandler.getClipboard())
                    .getAsJsonObject();
            if (!incoming.has("trycore")) throw new IllegalArgumentException("keine TryCore-Einstellungen");
            Gson gson = new Gson();
            JsonObject merged = gson.toJsonTree(TryCore.settings).getAsJsonObject();
            for (var entry : incoming.entrySet()) {
                JsonElement value = entry.getValue();
                if (PRIVATE_KEYS.contains(entry.getKey()) || !merged.has(entry.getKey()) || value.isJsonNull()) {
                    continue;
                }
                merged.add(entry.getKey(), value);
            }
            TryCore.replaceSettings(merged);
            status = t("Übernommen!", "Imported!");
        } catch (RuntimeException e) {
            status = t("Nichts Gültiges kopiert", "Nothing valid copied");
        }
    }

    static String money(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
