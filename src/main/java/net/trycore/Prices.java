package net.trycore;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

/**
 * Die Shop-Verkaufspreise von der offiziellen TryCity-Schnittstelle. Jeder Spieler trägt dafür seinen eigenen
 * API-Schlüssel ein. Der liegt in einer eigenen Datei (nicht in den Einstellungen, die man teilen kann), geht
 * nur an api.trycity.net und wird nirgends angezeigt.
 *
 * Alles kommt alle 30 Minuten mit einer einzigen Abfrage: Preise, Verlauf der letzten 7 Tage und verkaufte
 * Menge von allen Items. Danach steht es in einer Datei, damit es nach einem Neustart sofort wieder da ist.
 * Neue Preisrunden gibt es um 0 und 12 Uhr deutscher Zeit.
 */
final class Prices {
    private Prices() {}

    record Price(double now, double previous) {}

    /** Preis einer Preisrunde (Zeit in Millisekunden). */
    record Point(long time, double price) {}

    /** Alles zu einem Item. sold: verkauft in den letzten 24 Stunden, -1 = unbekannt. */
    private record Item(Price price, List<Point> history, long sold) {}

    /** So steht es in der gespeicherten Datei. */
    private static final class Saved {
        int format;
        long loadedAt;
        Map<String, Item> items = new HashMap<>();
    }

    enum State { MISSING, CHECKING, READY, WRONG, LOCKED, LIMIT, OFFLINE }

    private static final String API = "https://api.trycity.net/v1/items";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private static final long EVERY = 30 * 60_000;
    private static final int FORMAT = 2;           // Aufbau der gespeicherten Datei

    private static volatile String key = readKey();
    private static volatile State state = key.isEmpty() ? State.MISSING : State.CHECKING;
    private static volatile Map<String, Item> items = Map.of();
    private static volatile long loadedAt;
    private static volatile boolean loading;
    private static volatile long pauseUntil;       // so lange will TryCity keine Abfragen
    private static volatile long nextTry;

    static {
        if (!key.isEmpty() && read() && System.currentTimeMillis() - loadedAt < EVERY) state = State.READY;
    }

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
        refresh();         // gleich prüfen, ob er geht
        return true;
    }

    static void removeKey() {
        store("");
        state = State.MISSING;
        items = Map.of();
        loadedAt = 0;
        try {
            Files.deleteIfExists(cacheFile());
        } catch (IOException e) {
            System.err.println("[TryCore] Gespeicherte Preise nicht gelöscht: " + e.getMessage());
        }
    }

    private static void store(String value) {
        key = value;
        nextTry = 0;
        pauseUntil = 0;
        loading = false;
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
        Item item = items.get(id);
        return item == null ? null : item.price();
    }

    /** Die Preise der letzten Preisrunden (zwei am Tag), der neueste steht hinten. */
    static List<Point> history(String id, int rounds) {
        Item item = items.get(id);
        if (item == null) return List.of();
        List<Point> all = item.history();
        return all.subList(Math.max(0, all.size() - rounds), all.size());
    }

    /** Verkaufte Menge im Server-Shop in den letzten 24 Stunden. */
    static String sold(String id) {
        Item item = items.get(id);
        return item == null || item.sold() < 0 ? "–" : String.format(TryCore.locale(), "%,d", item.sold());
    }

    /** Wird nur vom Client-Thread aufgerufen. */
    static void refreshIfNeeded() {
        long now = System.currentTimeMillis();
        if (key.isEmpty() || state == State.WRONG || loading || now < pauseUntil || now < nextTry) return;
        if (fresh(now)) return;
        // Läuft Minecraft mehrmals, hat vielleicht ein anderes Fenster die Preise schon geholt
        if (read() && fresh(now)) return;
        refresh();
    }

    private static boolean fresh(long now) {
        return now - loadedAt < EVERY && loadedAt >= lastUpdateTime();
    }

    /** Alles mit einer Abfrage. */
    private static void refresh() {
        long now = System.currentTimeMillis();
        loading = true;
        nextTry = now + 5 * 60_000;
        ask("?prices=sell&history=7", json -> {
            Map<String, Item> result = new HashMap<>();
            for (JsonElement e : json.getAsJsonArray("items")) {
                JsonObject o = e.getAsJsonObject();
                if (empty(o, "price")) continue;
                double price = o.get("price").getAsDouble();
                double previous = empty(o, "previous_price") ? price : o.get("previous_price").getAsDouble();
                result.put("minecraft:" + o.get("material").getAsString().toLowerCase(Locale.ROOT),
                        rounds(new Price(price, previous), empty(o, "history") ? new JsonArray()
                                : o.getAsJsonArray("history")));
            }
            if (result.isEmpty()) throw new IllegalStateException("Keine Preise erhalten");
            items = result;
            loadedAt = now;
            write();
        });
    }

    private static Item rounds(Price price, JsonArray history) {
        List<Point> points = new ArrayList<>();
        long sold = history.isEmpty() ? -1 : 0;
        for (int i = 0; i < history.size(); i++) {
            JsonObject round = history.get(i).getAsJsonObject();
            // Ein Eintrag je Preisrunde (12 h): die letzten zwei sind 24 Stunden
            if (i >= history.size() - 2 && !empty(round, "sold")) sold += round.get("sold").getAsLong();
            if (empty(round, "price")) continue;
            points.add(new Point(LocalDateTime.parse(round.get("time").getAsString(), TIME)
                    .atZone(BERLIN).toInstant().toEpochMilli(), round.get("price").getAsDouble()));
        }
        return new Item(price, List.copyOf(points), sold);
    }

    private static boolean empty(JsonObject o, String name) {
        return !o.has(name) || o.get(name).isJsonNull();
    }

    // ---------- Speicher ----------

    private static Path cacheFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("trycore-prices.json");
    }

    /** Übernimmt die gespeicherten Preise, wenn sie neuer sind. */
    private static boolean read() {
        try {
            if (!Files.exists(cacheFile())) return false;
            Saved saved = new Gson().fromJson(Files.readString(cacheFile()), Saved.class);
            if (saved == null || saved.format != FORMAT || saved.items == null || saved.loadedAt <= loadedAt
                    || saved.loadedAt > System.currentTimeMillis()) return false;
            saved.items.values().removeIf(item -> item == null || item.price() == null || item.history() == null);
            items = saved.items;
            loadedAt = saved.loadedAt;
            return true;
        } catch (IOException | RuntimeException e) {
            System.err.println("[TryCore] Gespeicherte Preise nicht gelesen: " + e.getMessage());
            return false;
        }
    }

    private static synchronized void write() {
        if (key.isEmpty()) return;
        Saved saved = new Saved();
        saved.format = FORMAT;
        saved.loadedAt = loadedAt;
        saved.items = items;
        try {
            // Erst daneben schreiben, dann tauschen: so ist die Datei nie halb fertig
            Path part = cacheFile().resolveSibling("trycore-prices-" + ProcessHandle.current().pid() + ".tmp");
            Files.writeString(part, new Gson().toJson(saved));
            Files.move(part, cacheFile(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[TryCore] Preise nicht gespeichert: " + e.getMessage());
        }
    }

    // ---------- Abfrage ----------

    private static void ask(String path, Consumer<JsonObject> use) {
        String used = key;
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(API + path)).header("Authorization", "Bearer " + used)
                    .header("User-Agent", "TryCore (Minecraft-Mod)").header("Accept-Encoding", "gzip")
                    .timeout(Duration.ofSeconds(60)).build();
        } catch (IllegalArgumentException e) {
            state = State.WRONG;
            loading = false;
            return;
        }
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).whenComplete((response, error) -> {
            // Inzwischen wurde ein anderer Schlüssel eingetragen
            if (!used.equals(key)) return;
            try {
                if (error != null) {
                    failed(State.OFFLINE, 5 * 60, error.getMessage());
                } else if (response.statusCode() == 200) {
                    use.accept(JsonParser.parseString(text(response)).getAsJsonObject());
                    state = State.READY;
                } else {
                    refused(response);
                }
            } catch (RuntimeException e) {
                failed(State.OFFLINE, 5 * 60, e.getMessage());
            } finally {
                loading = false;
            }
        });
    }

    /** Die Antwort kommt gepackt, sonst wären es mehrere MB. */
    private static String text(HttpResponse<byte[]> response) {
        byte[] body = response.body();
        try {
            if (response.headers().firstValue("Content-Encoding").orElse("").equalsIgnoreCase("gzip")) {
                body = new GZIPInputStream(new ByteArrayInputStream(body)).readAllBytes();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    private static void refused(HttpResponse<byte[]> response) {
        String code = "";
        try {
            code = JsonParser.parseString(text(response)).getAsJsonObject().get("error").getAsString();
        } catch (RuntimeException ignored) {
            // Keine lesbare Antwort, dann zählt nur die Nummer
        }
        long wait = response.headers().firstValue("Retry-After").filter(s -> s.matches("\\d{1,7}"))
                .map(Long::parseLong).orElse(60L);
        String message = "HTTP " + response.statusCode() + " " + code;
        if (code.equals("invalid_client") || response.statusCode() == 403) {
            failed(State.LOCKED, 15 * 60, message);
        } else if (code.equals("invalid_key") || response.statusCode() == 401) {
            failed(State.WRONG, 0, message);
        } else if (response.statusCode() == 429) {
            failed(State.LIMIT, wait, message);
        } else {
            failed(State.OFFLINE, Math.max(5 * 60, wait), message);
        }
    }

    private static void failed(State next, long seconds, String message) {
        state = next;
        pauseUntil = System.currentTimeMillis() + seconds * 1000;
        System.err.println("[TryCore] Preise nicht geladen: " + message);
    }

    /** Letzte Preisrunde, mit 2 Minuten Puffer für die Neuberechnung. */
    private static long lastUpdateTime() {
        ZonedDateTime t = ZonedDateTime.now(BERLIN).minusMinutes(2);
        return t.withHour(t.getHour() < 12 ? 0 : 12).withMinute(2).withSecond(0).withNano(0)
                .toInstant().toEpochMilli();
    }
}
