package net.trycore;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Lädt die Shop-Verkaufspreise. Neue Preise gibt es um 0 und 12 Uhr (deutsche Zeit). Sie werden nirgends
 * angezeigt, sondern teilen nur das Geld auf, wenn bei /sell mehrere Sorten auf einmal weggehen.
 */
public final class Prices {
    public record Price(double now, double previous) {}

    private static final URI API = URI.create("https://trycity.net/api/items");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();
    private static volatile Map<String, Price> prices = Map.of();
    private static volatile long loadedAt = 0;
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
                .header("User-Agent", "TryCore (Minecraft-Mod)")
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
                })
                .whenComplete((ok, error) -> {
                    if (error != null) System.err.println("[TryCore] Preise nicht geladen: " + error.getMessage());
                    loading = false;
                });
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
