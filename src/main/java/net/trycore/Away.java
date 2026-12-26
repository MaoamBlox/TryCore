package net.trycore;

import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Willkommen-zurück-Bericht, Zahl-Bestätigung und Update-Hinweis. */
final class Away {
    private Away() {}

    private static String t(String de, String en) {
        return TryCore.t(de, en);
    }

    private static String money(double value) {
        return "$" + String.format(TryCore.locale(), "%,.0f", value);
    }

    // ---------- Willkommen zurück ----------

    /** Was passiert ist, während niemand am PC war. */
    private static final class Report {
        double earned, spent, orderMoney;
        long orderItems;
        boolean inventoryFull;
        long minutes;
        final List<String> messages = new ArrayList<>();
        final List<String> requests = new ArrayList<>();
    }

    private static Report current = new Report();
    private static Report last;
    private static long lastInput = System.currentTimeMillis();
    private static long showUntil;
    private static int keys;

    private static boolean away() {
        return System.currentTimeMillis() - lastInput >= TryCore.settings.awayMinutes * 60_000L;
    }

    private static String clock() {
        return LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    static void message(String name, String plain) {
        if (away() && current.messages.size() < 50) {
            current.messages.add(clock() + "  " + plain.replaceAll("[\\uE000-\\uF8FF]", "").strip());
        }
    }

    static void request(String plain) {
        if (away() && current.requests.size() < 50) {
            current.requests.add(clock() + "  " + plain.replaceAll("[\\uE000-\\uF8FF]", "").strip());
        }
    }

    static void booked(String kind, double value) {
        if (!away()) return;
        if (kind.startsWith("+")) current.earned += value;
        else current.spent += value;
    }

    static void order(long items, double value) {
        if (!away()) return;
        current.orderItems += items;
        current.orderMoney += value;
    }

    static void tick(Minecraft client) {
        updateNotice(client);
        if (client.player == null) return;
        // Eine Eingabe ist: Maus bewegt oder eine Taste gedrückt bzw. losgelassen
        if (!client.isWindowActive()) return;
        int state = Keys.activity();
        boolean input = state != keys;
        keys = state;
        if (!input) return;
        if (away()) welcome(client.player);
        lastInput = System.currentTimeMillis();
    }

    private static void welcome(LocalPlayer player) {
        current.minutes = (System.currentTimeMillis() - lastInput) / 60_000;
        current.inventoryFull = player.getInventory().getFreeSlot() < 0;
        last = current;
        current = new Report();
        if (TryCore.settings.welcome && TryCore.onTryCity()) showUntil = System.currentTimeMillis() + 20_000;
    }

    private static List<String> summary(Report report) {
        List<String> lines = new ArrayList<>();
        lines.add(t("Weg für ", "Away for ") + report.minutes + " min");
        lines.add(t("Verdient: ", "Earned: ") + money(report.earned)
                + t("   Ausgegeben: ", "   Spent: ") + money(report.spent));
        lines.add(t("Orders: ", "Orders: ") + String.format(TryCore.locale(), "%,d", report.orderItems)
                + " Items, " + money(report.orderMoney));
        lines.add(t("Nachrichten: ", "Messages: ") + report.messages.size()
                + "   TPAs: " + report.requests.size());
        if (report.inventoryFull) lines.add(t("Dein Inventar ist voll!", "Your inventory is full!"));
        return lines;
    }

    /** Kasten oben in der Mitte; nimmt keine Eingaben weg. */
    static void hud(GuiGraphicsExtractor g) {
        if (last == null || System.currentTimeMillis() >= showUntil) return;
        Minecraft client = Minecraft.getInstance();
        Font font = client.font;
        List<String> lines = summary(last);
        lines.addFirst(t("Willkommen zurück!", "Welcome back!"));
        int w = 0;
        for (String line : lines) w = Math.max(w, font.width(line));
        w += 16;
        int x = (client.getWindow().getGuiScaledWidth() - w) / 2, y = 46;
        g.fill(x, y, x + w, y + lines.size() * 11 + 9, 0xD0101016);
        g.fill(x, y, x + w, y + 1, Extras.accent());
        for (int i = 0; i < lines.size(); i++) {
            g.text(font, lines.get(i), x + 8, y + 6 + i * 11, i == 0 ? Extras.accent() : 0xFFF0ECF6);
        }
    }

    static long reportMinutes() {
        return last.minutes;
    }

    static List<Book.Line> reportLines() {
        return List.of(
                new Book.Line("gold_ingot", t("Verdient", "Earned"), money(last.earned)),
                new Book.Line("paper", t("Neue MSGs", "New MSGs"), String.valueOf(last.messages.size())),
                new Book.Line("ender_pearl", t("TPA und Erwähnt", "TPA and mentions"),
                        String.valueOf(last.requests.size())),
                new Book.Line("bundle", t("Orders geliefert", "Orders delivered"), last.orderItems + "x"),
                new Book.Line("chest_minecart", t("Inventar", "Inventory"),
                        last.inventoryFull ? t("voll!", "full!") : t("frei", "has room")));
    }

    static boolean hasReport() {
        return last != null;
    }

    static final class ReportScreen extends Screen {
        ReportScreen() {
            super(Component.literal(t("Willkommen zurück", "Welcome back")));
        }

        @Override
        protected void init() {
            int w = Math.min(420, width - 20), x = (width - w) / 2, y = 20;
            List<String> lines = new ArrayList<>();
            if (last == null) {
                lines.add(t("Noch kein Bericht.", "No report yet."));
            } else {
                lines.addAll(summary(last));
                lines.add("");
                lines.addAll(last.requests);
                lines.addAll(last.messages);
            }
            int fit = Math.max(1, (height - 60) / 11);
            for (String line : lines.subList(0, Math.min(fit, lines.size()))) {
                addRenderableWidget(new StringWidget(x, y, w, 10,
                        Component.literal(font.plainSubstrByWidth(line, w)), font));
                y += 11;
            }
            addRenderableWidget(Button.builder(Component.literal(t("Zurück", "Back")), b -> TryCore.openMenu())
                    .bounds(width / 2 - 50, height - 26, 100, 20).build());
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    // ---------- Bestätigung bei hohen Zahlungen ----------

    private static final Pattern PAY = Pattern.compile(
            "^(?:\\w+:)?pay\\s+(\\S+)\\s+\\$?(\\d[\\d.,]*)\\s*(k|m|mio|b|mrd)?\\$?\\s*$", Pattern.CASE_INSENSITIVE);
    private static String waiting = "";
    private static long waitingSince;

    /** false = Befehl wird noch nicht gesendet. */
    static boolean allowCommand(String command) {
        if (!TryCore.settings.payConfirm || !TryCore.onTryCity()) return true;
        Matcher m = PAY.matcher(command.strip());
        if (!m.find()) return true;
        double value = Extras.number(m.group(2));
        String unit = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
        if (unit.equals("k")) value *= 1_000;
        if (unit.equals("m") || unit.equals("mio")) value *= 1_000_000;
        if (unit.equals("b") || unit.equals("mrd")) value *= 1_000_000_000;
        if (value < TryCore.settings.payLimit) return true;
        long now = System.currentTimeMillis();
        if (command.equals(waiting) && now - waitingSince < 15_000) {
            waiting = "";
            return true;
        }
        waiting = command;
        waitingSince = now;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendSystemMessage(Component.literal(t("§e[TryCore] Du willst §a" + money(value) + " §ean §f"
                            + m.group(1) + " §ezahlen. Noch nichts gesendet! Zum Bestätigen denselben Befehl "
                            + "innerhalb von 15 Sekunden nochmal abschicken.",
                    "§e[TryCore] You want to pay §a" + money(value) + " §eto §f" + m.group(1)
                            + "§e. Nothing sent yet! Send the same command again within 15 seconds.")));
        }
        return false;
    }

    // ---------- Update-Hinweis ----------

    static final String VERSION = FabricLoader.getInstance().getModContainer("trycore")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("0");
    private static final Pattern JAR = Pattern.compile("^TryCore-(\\d+(?:\\.\\d+)*)(?:-mc[\\d.-]+)?\\.jar$");
    static volatile String newest = "";
    private static boolean asked, told;

    private static void updateNotice(Minecraft client) {
        if (!TryCore.settings.updateHint || client.player == null || !TryCore.onTryCity()) return;
        if (!asked) {
            asked = true;
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create("https://api.github.com/repos/MaoamBlox/TryCore/contents?ref=builds"))
                    .header("User-Agent", "TryCore/" + VERSION + " (Minecraft-Mod)")
                    .timeout(Duration.ofSeconds(20)).build();
            HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) return;
                        for (var file : JsonParser.parseString(response.body()).getAsJsonArray()) {
                            Matcher m = JAR.matcher(file.getAsJsonObject().get("name").getAsString());
                            if (m.find() && newer(m.group(1), VERSION)) newest = m.group(1);
                        }
                    })
                    .exceptionally(error -> {
                        System.err.println("[TryCore] Update-Prüfung fehlgeschlagen: " + error.getMessage());
                        return null;
                    });
        }
        if (!told && !newest.isEmpty()) {
            told = true;
            client.player.sendSystemMessage(Component.literal(t(
                    "§b[TryCore] §fNeue Version §a" + newest + " §fist da! (Du hast " + VERSION + ")",
                    "§b[TryCore] §fNew version §a" + newest + " §fis out! (You have " + VERSION + ")")));
        }
    }

    private static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int left = i < x.length ? Integer.parseInt(x[i]) : 0;
            int right = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (left != right) return left > right;
        }
        return false;
    }
}
