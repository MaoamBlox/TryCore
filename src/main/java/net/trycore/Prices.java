package net.trycore;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Die Shop-Verkaufspreise von der offiziellen TryCity-Schnittstelle. Jeder Spieler trägt dafür seinen eigenen
 * API-Schlüssel ein. Der liegt in einer eigenen Datei (nicht in den Einstellungen, die man teilen kann), geht
 * nur an api.trycity.net und wird nirgends angezeigt. Neue Preise gibt es um 0 und 12 Uhr deutscher Zeit.
 */
final class Prices {
    private Prices() {}

    record Price(double now, double previous) {}

    /** Preis einer Preisrunde (Zeit in Millisekunden). */
    record Point(long time, double price) {}

    private record Detail(long sold, List<Point> history, long loadedAt) {}

    enum State { MISSING, CHECKING, READY, WRONG, LOCKED, LIMIT, OFFLINE }

    private static final String API = "https://api.trycity.net/v1/items";
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private static volatile String key = readKey();
    private static volatile State state = key.isEmpty() ? State.MISSING : State.CHECKING;
    private static volatile Map<String, Price> prices = Map.of();
    private static volatile long loadedAt;
    private static volatile boolean loading;
    private static volatile long pauseUntil;       // so lange will TryCity keine Abfragen
    private static volatile long nextTry;

    private static final Map<String, Detail> details = new ConcurrentHashMap<>();
    private static final Map<String, Long> tried = new HashMap<>();
    private static volatile boolean loadingDetail;
    private static String waiting = "";
    private static long waitingSince;

    // ---------- Schlüssel ----------

    static State state() {
        return state;
    }

    static boolean hasKey() {
        return !key.isEmpty();
    }

    /** Speichert den Schlüssel und prüft ihn gleich. Falsch, wenn der Text kein Schlüssel sein kann. */
    static boolean setKey(String text) {
        String clean = text == null ? "" : text.strip();
        if (!clean.matches("[\\x21-\\x7E]{12,300}") || clean.contains("://")) return false;
        store(clean);
        state = State.CHECKING;
        refreshIfNeeded();
        return true;
    }

    static void removeKey() {
        store("");
        state = State.MISSING;
    }

    private static void store(String value) {
        key = value;
        prices = Map.of();
        details.clear();
        tried.clear();
        loadedAt = 0;
        nextTry = 0;
        pauseUntil = 0;
        loading = false;
        loadingDetail = false;
        try {
            if (value.isEmpty()) Files.deleteIfExists(keyFile());
            else Files.writeString(keyFile(), value);
        } catch (IOException e) {
            System.err.println("[TryCore] API-Schlüssel nicht gespeichert: " + e.getMessage());
        }
    }

    private static String readKey() {
        try {
            return Files.exists(keyFile()) ? Files.readString(keyFile()).strip() : "";
        } catch (IOException e) {
            System.err.println("[TryCore] API-Schlüssel nicht gelesen: " + e.getMessage());
            return "";
        }
    }

    private static Path keyFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("trycore-api-key.txt");
    }

    // ---------- Preise ----------

    static Price get(String id) {
        return prices.get(id);
    }

    /**
     * Die Preise der letzten Preisrunden (zwei am Tag), der neueste steht hinten. Lädt den Verlauf nach, wenn
     * man kurz auf dem Item bleibt.
     */
    static List<Point> history(String id, int rounds) {
        load(id);
        Detail detail = details.get(id);
        List<Point> all;
        if (detail != null && !detail.history().isEmpty()) {
            all = detail.history();
        } else {
            Price price = prices.get(id);
            if (price == null) return List.of();
            long round = lastUpdateTime();
            all = List.of(new Point(round - 12 * 3_600_000L, price.previous()), new Point(round, price.now()));
        }
        return all.subList(Math.max(0, all.size() - rounds), all.size());
    }

    /** Verkaufte Menge im Server-Shop in den letzten 24 Stunden. */
    static String sold(String id) {
        load(id);
        Detail detail = details.get(id);
        if (detail != null) return String.format(TryCore.locale(), "%,d", detail.sold());
        return loadingDetail || !tried.containsKey(id) ? TryCore.t("lädt...", "loading...") : "–";
    }

    /** Wird nur vom Client-Thread aufgerufen. */
    static void refreshIfNeeded() {
        long now = System.currentTimeMillis();
        if (blocked(now) || loading || now < nextTry || loadedAt >= lastUpdateTime()) return;
        loading = true;
        nextTry = now + 15 * 60_000;
        ask("?prices=sell", json -> {
            Map<String, Price> result = new HashMap<>();
            for (JsonElement e : json.getAsJsonArray("items")) {
                JsonObject o = e.getAsJsonObject();
                if (!o.has("price") || o.get("price").isJsonNull()) continue;
                double price = o.get("price").getAsDouble();
                double previous = o.has("previous_price") && !o.get("previous_price").isJsonNull()
                        ? o.get("previous_price").getAsDouble() : price;
                result.put("minecraft:" + o.get("material").getAsString().toLowerCase(Locale.ROOT),
                        new Price(price, previous));
            }
            if (result.isEmpty()) throw new IllegalStateException("Keine Preise erhalten");
            // Noch die alten Preise: in 15 Minuten erneut fragen
            if (result.equals(prices)) return;
            prices = result;
            loadedAt = now;
        }, () -> loading = false);
    }

    private static void load(String id) {
        long now = System.currentTimeMillis();
        Detail detail = details.get(id);
        if (detail != null && detail.loadedAt() >= lastUpdateTime()) return;
        // Erst laden, wenn die Maus kurz auf dem Item bleibt
        if (!id.equals(waiting)) {
            waiting = id;
            waitingSince = now;
        }
        if (blocked(now) || loadingDetail || !prices.containsKey(id) || now - waitingSince < 300
                || now - tried.getOrDefault(id, 0L) < 5 * 60_000) return;
        loadingDetail = true;
        tried.put(id, now);
        ask("/" + id.substring("minecraft:".length()).toUpperCase(Locale.ROOT) + "?days=7", json -> {
            DateTimeFormatter format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            var history = json.getAsJsonArray("history");
            long sold = 0;
            List<Point> points = new ArrayList<>();
            for (int i = 0; i < history.size(); i++) {
                JsonObject round = history.get(i).getAsJsonObject();
                // Ein Eintrag je Preisrunde (12 h): die letzten zwei sind 24 Stunden
                if (i >= history.size() - 2 && !round.get("sold").isJsonNull()) sold += round.get("sold").getAsLong();
                points.add(new Point(LocalDateTime.parse(round.get("time").getAsString(), format)
                        .atZone(BERLIN).toInstant().toEpochMilli(), round.get("price").getAsDouble()));
            }
            details.put(id, new Detail(sold, List.copyOf(points), now));
        }, () -> loadingDetail = false);
    }

    // ---------- Abfrage ----------

    private static boolean blocked(long now) {
        return key.isEmpty() || state == State.WRONG || now < pauseUntil;
    }

    private static void ask(String path, Consumer<JsonObject> use, Runnable done) {
        String used = key;
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(API + path)).header("Authorization", "Bearer " + used)
                    .header("User-Agent", "TryCore (Minecraft-Mod)").timeout(Duration.ofSeconds(20)).build();
        } catch (IllegalArgumentException e) {
            state = State.WRONG;
            done.run();
            return;
        }
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            // Inzwischen wurde ein anderer Schlüssel eingetragen
            if (!used.equals(key)) return;
            try {
                if (error != null) {
                    failed(State.OFFLINE, 60, error.getMessage());
                } else if (response.statusCode() == 200) {
                    use.accept(JsonParser.parseString(response.body()).getAsJsonObject());
                    state = State.READY;
                } else {
                    refused(response);
                }
            } catch (RuntimeException e) {
                failed(State.OFFLINE, 60, e.getMessage());
            } finally {
                done.run();
            }
        });
    }

    private static void refused(HttpResponse<String> response) {
        String code = "";
        try {
            code = JsonParser.parseString(response.body()).getAsJsonObject().get("error").getAsString();
        } catch (RuntimeException ignored) {
            // Keine lesbare Antwort, dann zählt nur die Nummer
        }
        long wait = response.headers().firstValue("Retry-After").filter(s -> s.matches("\\d{1,7}"))
                .map(Long::parseLong).orElse(60L);
        String message = "HTTP " + response.statusCode() + " " + code;
        if (code.equals("not_found")) {
            System.err.println("[TryCore] Item nicht gefunden: " + message);
        } else if (code.equals("invalid_client") || response.statusCode() == 403) {
            failed(State.LOCKED, 15 * 60, message);
        } else if (code.equals("invalid_key") || response.statusCode() == 401) {
            failed(State.WRONG, 0, message);
        } else if (response.statusCode() == 429) {
            failed(State.LIMIT, wait, message);
        } else {
            failed(State.OFFLINE, Math.max(60, wait), message);
        }
    }

    private static void failed(State next, long seconds, String message) {
        state = next;
        pauseUntil = System.currentTimeMillis() + seconds * 1000;
        nextTry = Math.min(nextTry, pauseUntil);
        System.err.println("[TryCore] Preise nicht geladen: " + message);
    }

    /** Letzte Preisrunde, mit 2 Minuten Puffer für die Neuberechnung. */
    private static long lastUpdateTime() {
        ZonedDateTime t = ZonedDateTime.now(BERLIN).minusMinutes(2);
        return t.withHour(t.getHour() < 12 ? 0 : 12).withMinute(2).withSecond(0).withNano(0)
                .toInstant().toEpochMilli();
    }
}
