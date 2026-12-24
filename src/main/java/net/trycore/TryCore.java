package net.trycore;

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
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public class TryCore implements ClientModInitializer {
    public static Config config;

    @Override
    public void onInitializeClient() {
        config = Config.load();

        KeyMapping open = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.trycore.messages", InputConstants.KEY_G, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (onTryCity()) Prices.refreshIfNeeded();
            while (open.consumeClick()) {
                if (client.gui.screen() == null) client.gui.setScreen(new MessengerScreen());
            }
        });

        // Nur Systemnachrichten, keine signierten Spielerchats (Schutz vor Fake-PNs)
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) Messages.handle(message.getString());
        });

        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (!onTryCity()) return;
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            Prices.Price price = Prices.get(id);
            if (price == null) return;

            lines.add(text("─────── TryCore ───────", ChatFormatting.DARK_AQUA));
            lines.add(text("Sell: ", ChatFormatting.GRAY)
                    .append(text("$" + money(price.now()), ChatFormatting.GOLD))
                    .append(change(price.previous(), price.now())));
            if (stack.getCount() > 1) {
                lines.add(text("Stack (" + stack.getCount() + "x): ", ChatFormatting.GRAY)
                        .append(text("$" + money(price.now() * stack.getCount()), ChatFormatting.YELLOW)));
            }
            addChart(lines, Prices.history(id));
        });
    }

    /** Balkendiagramm: Höhe = Preis, grün = gestiegen, rot = gefallen. */
    private static void addChart(List<Component> lines, List<Prices.Point> points) {
        if (points.size() < 2) return;
        double min = points.stream().mapToDouble(Prices.Point::price).min().orElse(0);
        double max = points.stream().mapToDouble(Prices.Point::price).max().orElse(0);
        String bars = "▁▂▃▄▅▆▇█";

        MutableComponent chart = text("Verlauf: ", ChatFormatting.GRAY);
        double last = points.getFirst().price();
        for (Prices.Point point : points) {
            int level = max > min ? (int) Math.round((point.price() - min) / (max - min) * 7) : 3;
            ChatFormatting color = point.price() > last ? ChatFormatting.GREEN
                    : point.price() < last ? ChatFormatting.RED : ChatFormatting.GRAY;
            chart.append(text(String.valueOf(bars.charAt(level)), color));
            last = point.price();
        }
        lines.add(chart);

        DateTimeFormatter when = DateTimeFormatter.ofPattern("dd.MM. HH 'Uhr'")
                .withZone(ZoneId.of("Europe/Berlin"));
        for (int i = Math.max(1, points.size() - 3); i < points.size(); i++) {
            Prices.Point point = points.get(i);
            lines.add(text(when.format(Instant.ofEpochMilli(point.time())) + "  $" + money(point.price()),
                    ChatFormatting.DARK_GRAY).append(change(points.get(i - 1).price(), point.price())));
        }
        lines.add(text("Tief $" + money(min) + "  Hoch $" + money(max), ChatFormatting.GRAY));
    }

    private static MutableComponent change(double before, double after) {
        double percent = before > 0 ? (after / before - 1) * 100 : 0;
        if (Math.abs(percent) < 0.05) return text("  ● 0 %", ChatFormatting.GRAY);
        return text(String.format(Locale.GERMANY, "  %s %+.1f %%", percent > 0 ? "▲" : "▼", percent),
                percent > 0 ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private static MutableComponent text(String value, ChatFormatting color) {
        return Component.literal(value).withStyle(color);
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
                    .header("User-Agent", "TryCore/0.3.0 (Minecraft-Mod)")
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
