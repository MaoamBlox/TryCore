package net.trycore;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Die Shop-Verkaufspreise. Sie kommen von der offiziellen TryCity-Schnittstelle: GitHub holt sie dort jede
 * Stunde ab (tools/prices.py) und legt sie als Datei bereit. So steckt der geheime Schlüssel nicht in der Mod.
 */
final class Prices {
    private Prices() {}

    record Price(double now, double previous) {}

    /** Preis einer Preisrunde (Zeit in Millisekunden). */
    record Point(long time, double price) {}

    private record Item(Price price, List<Point> history, long sold) {}

    private static final URI FILE = URI.create("https://raw.githubusercontent.com/MaoamBlox/TryCore/prices/prices.json");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final long PAUSE = 10 * 60_000;
    private static volatile Map<String, Item> items = Map.of();
    private static volatile boolean loading;
    private static volatile String version = "";
    private static long lastTry;

    static Price get(String id) {
        Item item = items.get(id);
        return item == null ? null : item.price();
    }

    /** Die Preise der letzten Tage, höchstens so viele Preisrunden (zwei am Tag). Der neueste steht hinten. */
    static List<Point> history(String id, int rounds) {
        Item item = items.get(id);
        if (item == null) return List.of();
        List<Point> all = item.history();
        return all.subList(Math.max(0, all.size() - rounds), all.size());
    }

    /** Verkaufte Menge im Server-Shop in den letzten 24 Stunden. */
    static String sold(String id) {
        Item item = items.get(id);
        if (item == null) return loading ? TryCore.t("lädt...", "loading...") : "–";
        return item.sold() < 0 ? "–" : String.format(TryCore.locale(), "%,d", item.sold());
    }

    /** Wird nur vom Client-Thread aufgerufen. Fragt höchstens alle 10 Minuten nach. */
    static void refreshIfNeeded() {
        long now = System.currentTimeMillis();
        if (loading || now - lastTry < PAUSE) return;
        loading = true;
        lastTry = now;
        HttpRequest.Builder request = HttpRequest.newBuilder(FILE).header("User-Agent", "TryCore (Minecraft-Mod)")
                .header("Accept-Encoding", "gzip").timeout(Duration.ofSeconds(30));
        // Hat sich nichts geändert, schickt GitHub die Datei nicht noch einmal
        if (!version.isEmpty()) request.header("If-None-Match", version);
        HTTP.sendAsync(request.build(), HttpResponse.BodyHandlers.ofByteArray())
                .thenAccept(response -> {
                    if (response.statusCode() == 304) return;
                    if (response.statusCode() != 200) {
                        throw new IllegalStateException("HTTP " + response.statusCode());
                    }
                    boolean packed = response.headers().firstValue("Content-Encoding").orElse("").equals("gzip");
                    Map<String, Item> result = parse(text(response.body(), packed));
                    if (result.isEmpty()) throw new IllegalStateException("Keine Preise erhalten");
                    items = result;
                    version = response.headers().firstValue("ETag").orElse("");
                })
                .whenComplete((ok, error) -> {
                    if (error != null) System.err.println("[TryCore] Preise nicht geladen: " + error.getMessage());
                    loading = false;
                });
    }

    private static String text(byte[] body, boolean packed) {
        try {
            if (packed) body = new GZIPInputStream(new ByteArrayInputStream(body)).readAllBytes();
            return new String(body, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Item> parse(String json) {
        Map<String, Item> result = new HashMap<>();
        for (var entry : JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("items").entrySet()) {
            JsonObject o = entry.getValue().getAsJsonObject();
            if (!o.has("p")) continue;
            double now = o.get("p").getAsDouble();
            double previous = o.has("v") && !o.get("v").isJsonNull() ? o.get("v").getAsDouble() : now;
            List<Point> history = new ArrayList<>();
            if (o.has("h")) {
                for (JsonElement round : o.getAsJsonArray("h")) {
                    JsonArray pair = round.getAsJsonArray();
                    history.add(new Point(pair.get(0).getAsLong() * 3_600_000L, pair.get(1).getAsDouble()));
                }
            }
            long sold = o.has("s") ? o.get("s").getAsLong() : -1;
            result.put("minecraft:" + entry.getKey().toLowerCase(Locale.ROOT),
                    new Item(new Price(now, previous), List.copyOf(history), sold));
        }
        return result;
    }
}
