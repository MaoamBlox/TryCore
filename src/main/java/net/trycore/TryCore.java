package net.trycore;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.registries.BuiltInRegistries;

public class TryCore implements ClientModInitializer {
    public static Config config;

    @Override
    public void onInitializeClient() {
        config = Config.load();

        KeyMapping open = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.trycore.messages", InputConstants.KEY_G, KeyMapping.Category.MISC));

        settings = Settings.load();
        // 162 ist auf deutschen Tastaturen die Taste < neben Y
        KeyMapping menuKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("TryCore: Einstellungen", 162, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (menuKey.consumeClick()) {
                if (client.gui.screen() == null) client.gui.setScreen(new SettingsScreen());
            }
            if (onTryCity()) Prices.refreshIfNeeded();
            while (open.consumeClick()) {
                if (client.gui.screen() == null) client.gui.setScreen(new MessengerScreen());
            }
        });

        // Nur Systemnachrichten, keine signierten Spielerchats (Schutz vor Fake-PNs)
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) Messages.handle(message.getString());
        });

        // Merkt sich nur das Item unter der Maus, gezeichnet wird das Fenster unten
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> hovered = stack);

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            ScreenEvents.beforeExtract(screen).register((s, graphics, mouseX, mouseY, tick) -> hovered = null);
            ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, tick) -> {
                // Vorschau im TryCore-Menü
                if (s instanceof SettingsScreen) {
                    Prices.Price sample = Prices.get("minecraft:diamond");
                    if (sample != null && settings.enabled) {
                        drawPanel(graphics, s.width, s.height, mouseX, "Diamant (Vorschau)",
                                "minecraft:diamond", sample, Prices.history("minecraft:diamond"));
                    }
                    return;
                }
                if (!settings.enabled) return;
                if (hovered == null || hovered.isEmpty() || !onTryCity()) return;
                // Nur Inventar und Kisten, keine Duell- oder Server-Menüs
                if (!(s instanceof AbstractContainerScreen<?> container)) return;
                if (isMenuButton(hovered, container.getMenu().slots.size(), s.height, mouseY)) return;
                String menu = s.getTitle().getString().toLowerCase(Locale.ROOT);
                if (menu.contains("duell") || menu.contains("duel")) return;
                String id = BuiltInRegistries.ITEM.getKey(hovered.getItem()).toString();
                Prices.Price price = Prices.get(id);
                if (price == null) return;
                drawPanel(graphics, s.width, s.height, mouseX, hovered.getHoverName().getString(),
                        id, price, Prices.history(id));
            });
        });
    }

    private static ItemStack hovered;

    private static final int WHITE = 0xFFEEEEEE, GRAY = 0xFF9A9AA5, GOLD = 0xFFFFC233,
            GREEN = 0xFF55F555, RED = 0xFFFF5555, AQUA = 0xFF45D8FF, PURPLE = 0xFF9B4DDB;

    /** Eigenes Fenster, immer links. */
    private static void drawPanel(GuiGraphicsExtractor g, int screenW, int screenH, int mouseX, String name,
                                  String id, Prices.Price price, List<Prices.Point> points) {
        Font font = Minecraft.getInstance().font;
        int w = 200, h = settings.history ? 200 : 162;
        // Platz links neben dem Inventar (176 breit), damit nichts verdeckt wird
        float base = Math.min(1f, Math.max(0.5f, ((screenW - 176) / 2f - 8f) / w));
        float scale = Math.min((screenH - 8f) / h, base * settings.size / 100f);
        float x = 4;
        float y = Math.max(4, (screenH - h * scale) / 2);

        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);

        // Rahmen mit lila Ecken
        g.fill(0, 0, w, h, 0xFF0B0B0F);
        g.fill(1, 1, w - 1, h - 1, 0xFF4A4A55);
        g.fill(3, 3, w - 3, h - 3, 0xFF141419);
        for (int cx : new int[]{0, w - 12}) {
            for (int cy : new int[]{0, h - 12}) {
                g.fill(cx, cy == 0 ? 0 : h - 3, cx + 12, cy == 0 ? 3 : h, PURPLE);
                g.fill(cx == 0 ? 0 : w - 3, cy, cx == 0 ? 3 : w, cy + 12, PURPLE);
            }
        }

        // Titel
        float title = Math.min(1.3f, (w - 20f) / Math.max(1, font.width(name)));
        g.pose().pushMatrix();
        g.pose().translate(10, 8);
        g.pose().scale(title, title);
        g.text(font, name, 0, 0, WHITE);
        g.pose().popMatrix();
        g.fill(8, 22, w - 8, 23, PURPLE);

        g.text(font, "◆ TryCore ◆", 10, 27, AQUA);
        g.text(font, "Sell:", 10, 39, WHITE);
        g.text(font, "$" + compact(price.now()), 40, 39, GOLD);
        drawChange(g, font, price.previous(), price.now(), 46 + font.width("$" + compact(price.now())), 39);
        divider(g, w, 50);

        // Überschrift mit Balken-Symbol
        g.fill(10, 59, 12, 63, PURPLE);
        g.fill(13, 56, 15, 63, PURPLE);
        g.fill(16, 54, 18, 63, PURPLE);
        g.text(font, "Preisverlauf", 22, 55, WHITE);
        drawChart(g, 8, 66, w - 16, 58, points);

        if (!points.isEmpty()) {
            double min = points.stream().mapToDouble(Prices.Point::price).min().orElse(0);
            double max = points.stream().mapToDouble(Prices.Point::price).max().orElse(0);
            g.text(font, "▲ Hoch $" + compact(max), 10, 128, GREEN);
            String low = "▼ Tief $" + compact(min);
            g.text(font, low, w - 10 - font.width(low), 128, RED);
        }
        divider(g, w, 140);

        DateTimeFormatter when = DateTimeFormatter.ofPattern("dd.MM. HH'h'")
                .withZone(ZoneId.of("Europe/Berlin"));
        int row = 145;
        for (int i = points.size() - 1; settings.history && i >= Math.max(1, points.size() - 3); i--) {
            Prices.Point point = points.get(i);
            g.text(font, when.format(Instant.ofEpochMilli(point.time())), 10, row, GRAY);
            // Preis und Prozent rechtsbündig in eigenen Spalten
            String value = "$" + compact(point.price());
            g.text(font, value, 132 - font.width(value), row, WHITE);
            drawChange(g, font, points.get(i - 1).price(), point.price(), 138, row);
            row += 11;
        }
        divider(g, w, h - 20);
        g.text(font, "TC", 10, h - 14, AQUA);
        g.pose().pushMatrix();
        g.pose().translate(28, h - 13);
        g.pose().scale(Math.min(0.8f, 162f / font.width(id)), 0.8f);
        g.text(font, id, 0, 0, GRAY);
        g.pose().popMatrix();

        g.pose().popMatrix();
    }

    /** Große Zahlen kürzen, damit nichts überlappt: 143,62k, 1,25M. */
    private static String compact(double value) {
        if (value >= 1_000_000) return money(value / 1_000_000) + "M";
        if (value >= 10_000) return money(value / 1_000) + "k";
        return money(value);
    }

    private static void divider(GuiGraphicsExtractor g, int w, int y) {
        g.fill(3, y, w - 3, y + 2, 0xFF4A4A55);
    }

    private static void drawChange(GuiGraphicsExtractor g, Font font, double before, double after, int x, int y) {
        double percent = before > 0 ? (after / before - 1) * 100 : 0;
        boolean same = Math.abs(percent) < 0.05;
        String value = same ? "● 0%" : String.format(Locale.GERMANY, "%s %+.1f%%",
                percent > 0 ? "▲" : "▼", percent);
        g.text(font, value, x, y, same ? GRAY : percent > 0 ? GREEN : RED);
    }

    /** Liniendiagramm: grün = gestiegen, rot = gefallen. */
    private static void drawChart(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                  List<Prices.Point> points) {
        g.fill(x, y, x + w, y + h, PURPLE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF101016);
        for (int gy = y + 12; gy < y + h - 4; gy += 14) {
            for (int gx = x + 3; gx < x + w - 3; gx += 4) g.fill(gx, gy, gx + 2, gy + 1, 0xFF33333D);
        }
        int n = points.size();
        if (n < 2) return;
        double min = points.stream().mapToDouble(Prices.Point::price).min().orElse(0);
        double max = points.stream().mapToDouble(Prices.Point::price).max().orElse(0);
        int[] px = new int[n], py = new int[n];
        for (int i = 0; i < n; i++) {
            px[i] = x + 7 + i * (w - 14) / (n - 1);
            double part = max > min ? (points.get(i).price() - min) / (max - min) : 0.5;
            py[i] = y + h - 10 - (int) Math.round(part * (h - 18));
        }
        // Erst die Flächen, dann die Linien, dann die Punkte
        for (int i = 1; i < n; i++) {
            int area = points.get(i).price() >= points.get(i - 1).price() ? 0x5533CC44 : 0x55CC3344;
            for (int cx = px[i - 1]; cx < px[i]; cx++) {
                int top = py[i - 1] + (py[i] - py[i - 1]) * (cx - px[i - 1]) / (px[i] - px[i - 1]);
                g.fill(cx, top, cx + 1, y + h - 3, area);
            }
        }
        for (int i = 1; i < n; i++) {
            int dx = px[i] - px[i - 1], dy = py[i] - py[i - 1];
            g.pose().pushMatrix();
            g.pose().translate(px[i - 1], py[i - 1]);
            g.pose().rotate((float) Math.atan2(dy, dx));
            g.fill(0, -1, (int) Math.ceil(Math.hypot(dx, dy)), 1,
                    points.get(i).price() >= points.get(i - 1).price() ? GREEN : RED);
            g.pose().popMatrix();
        }
        for (int i = 0; i < n; i++) {
            int color = i == 0 ? GRAY : points.get(i).price() >= points.get(i - 1).price() ? GREEN : RED;
            g.fill(px[i] - 2, py[i] - 3, px[i] + 2, py[i] + 3, WHITE);
            g.fill(px[i] - 3, py[i] - 2, px[i] + 3, py[i] + 2, WHITE);
            g.fill(px[i] - 2, py[i] - 2, px[i] + 2, py[i] + 2, color);
        }
    }

    /** Knöpfe in der untersten Kistenreihe (Sortierung, Art, ...) bekommen kein Fenster. */
    private static boolean isMenuButton(ItemStack stack, int slots, int screenHeight, int mouseY) {
        int chestSlots = slots - 36;
        if (chestSlots <= 0 || chestSlots % 9 != 0) return false;
        int rows = chestSlots / 9;
        int top = (screenHeight - (114 + rows * 18)) / 2;
        int rowY = top + 17 + (rows - 1) * 18;
        if (mouseY < rowY || mouseY >= rowY + 18) return false;

        // Nur umbenannte Items oder solche mit eigenem Aussehen sind Knöpfe
        Object model = stack.get(DataComponents.ITEM_MODEL);
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        boolean renamed = !stack.getHoverName().getString()
                .equals(new ItemStack(stack.getItem()).getHoverName().getString());
        return renamed || (model != null && !model.toString().equals(id));
    }

    private static Settings settings;

    /** Einstellungen in config/trycore-settings.json. */
    private static final class Settings {
        boolean enabled = true;
        boolean history = true;
        int size = 100;

        static Path file() {
            return FabricLoader.getInstance().getConfigDir().resolve("trycore-settings.json");
        }

        static Settings load() {
            try {
                if (Files.exists(file())) {
                    Settings saved = new Gson().fromJson(Files.readString(file()), Settings.class);
                    if (saved != null) return saved;
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[TryCore] Einstellungen nicht gelesen: " + e.getMessage());
            }
            return new Settings();
        }

        void save() {
            try {
                Files.writeString(file(), new Gson().toJson(this));
            } catch (IOException e) {
                System.err.println("[TryCore] Einstellungen nicht gespeichert: " + e.getMessage());
            }
        }
    }

    /** Das Menü auf der Taste <. */
    private static final class SettingsScreen extends Screen {
        SettingsScreen() {
            super(Component.literal("TryCore Einstellungen"));
        }

        @Override
        protected void init() {
            int x = width - 170;
            int y = Math.max(20, height / 2 - 60);
            button(x, y, 160, "Preisfenster: " + (settings.enabled ? "AN" : "AUS"),
                    () -> settings.enabled = !settings.enabled);
            button(x, y + 24, 78, "Kleiner", () -> settings.size = Math.max(50, settings.size - 10));
            button(x + 82, y + 24, 78, "Größer", () -> settings.size = Math.min(150, settings.size + 10));
            button(x, y + 48, 160, "Größe: " + settings.size + " % (zurücksetzen)",
                    () -> settings.size = 100);
            button(x, y + 72, 160, "Letzte Preise: " + (settings.history ? "AN" : "AUS"),
                    () -> settings.history = !settings.history);
            addRenderableWidget(Button.builder(Component.literal("Fertig"), b -> onClose())
                    .bounds(x, y + 104, 160, 20).build());
        }

        private void button(int x, int y, int w, String label, Runnable action) {
            addRenderableWidget(Button.builder(Component.literal(label), b -> {
                action.run();
                settings.save();
                rebuildWidgets();
            }).bounds(x, y, w, 20).build());
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    private static boolean onTryCity() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("trycity.net");
    }

    private static String money(double value) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.GERMANY);
        f.setMaximumFractionDigits(value < 1 ? 4 : 2);
        return f.format(value);
    }

    /** Lädt die Shop-Verkaufspreise. Neue Preise gibt es um 0 und 12 Uhr (deutsche Zeit). */
    public static final class Prices {
        public record Price(double now, double previous) {}
        /** Preis einer Preisrunde (Zeit in Millisekunden). */
        public record Point(long time, double price) {}

        public static List<Point> history(String id) {
            return history.getOrDefault(id, List.of());
        }

        private static final URI API = URI.create("https://trycity.net/api/items");
        private static final HttpClient HTTP = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10)).build();
        private static volatile Map<String, Price> prices = Map.of();
        private static volatile long loadedAt = 0;
        private static volatile Map<String, List<Point>> history = loadHistory();
        private static volatile boolean loading = false;
        private static long lastTry = 0;

        public static Price get(String id) {
            return prices.get(id);
        }

        /** Wird nur vom Client-Thread aufgerufen. */
        static void refreshIfNeeded() {
            long now = System.currentTimeMillis();
            // Höchstens ein Versuch alle 15 Minuten
            if (loading || now - lastTry < 15 * 60_000 || loadedAt >= lastUpdateTime()) return;
            loading = true;
            lastTry = now;
            HttpRequest request = HttpRequest.newBuilder(API)
                    .header("User-Agent", "TryCore/0.5.1 (Minecraft-Mod)")
                    .timeout(Duration.ofSeconds(20)).build();
            HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            throw new IllegalStateException("HTTP " + response.statusCode());
                        }
                        Map<String, Price> result = parse(response.body());
                        if (result.isEmpty()) throw new IllegalStateException("Keine Preise erhalten");
                        // Noch die alten Preise: in 15 Minuten erneut fragen
                        if (result.equals(prices)) return;
                        prices = result;
                        loadedAt = now;
                        record(result, lastUpdateTime());
                    })
                    .whenComplete((ok, error) -> {
                        if (error != null) System.err.println("[TryCore] Preise nicht geladen: " + error.getMessage());
                        loading = false;
                    });
        }

        /** Merkt sich die letzten 14 Preisrunden (7 Tage). */
        private static void record(Map<String, Price> result, long round) {
            Map<String, List<Point>> next = new HashMap<>(history);
            result.forEach((id, price) -> {
                List<Point> list = new ArrayList<>(next.getOrDefault(id, List.of()));
                list.removeIf(point -> point.time() >= round);
                if (list.isEmpty()) list.add(new Point(round - 12 * 3_600_000L, price.previous()));
                list.add(new Point(round, price.now()));
                while (list.size() > 14) list.removeFirst();
                next.put(id, List.copyOf(list));
            });
            history = next;
            try {
                Files.writeString(historyFile(), new Gson().toJson(next));
            } catch (IOException e) {
                System.err.println("[TryCore] Verlauf nicht gespeichert: " + e.getMessage());
            }
        }

        private static Path historyFile() {
            return FabricLoader.getInstance().getConfigDir().resolve("trycore-history.json");
        }

        private static Map<String, List<Point>> loadHistory() {
            try {
                if (Files.exists(historyFile())) {
                    Map<String, List<Point>> saved = new Gson().fromJson(Files.readString(historyFile()),
                            new TypeToken<Map<String, List<Point>>>() {}.getType());
                    if (saved != null) return saved;
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[TryCore] Verlauf nicht gelesen: " + e.getMessage());
            }
            return Map.of();
        }

        /** Letzte Preisrunde, mit 2 Minuten Puffer für die Neuberechnung. */
        private static long lastUpdateTime() {
            ZonedDateTime t = ZonedDateTime.now(ZoneId.of("Europe/Berlin")).minusMinutes(2);
            return t.withHour(t.getHour() < 12 ? 0 : 12).withMinute(2).withSecond(0).withNano(0)
                    .toInstant().toEpochMilli();
        }

        private static Map<String, Price> parse(String json) {
            Map<String, Price> result = new HashMap<>();
            for (JsonElement e : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("items")) {
                JsonObject o = e.getAsJsonObject();
                result.put("minecraft:" + o.get("material").getAsString().toLowerCase(Locale.ROOT),
                        new Price(o.get("price").getAsDouble(), o.get("previous").getAsDouble()));
            }
            return result;
        }
    }
}
