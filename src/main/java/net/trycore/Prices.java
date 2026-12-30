package net.trycore;

import com.google.gson.Gson;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Die Shop-Verkaufspreise von der offiziellen TryCity-Schnittstelle. Jeder Spieler trägt dafür seinen eigenen
 * API-Schlüssel ein. Der liegt in einer eigenen Datei (nicht in den Einstellungen, die man teilen kann), geht
 * nur an api.trycity.net und wird nirgends angezeigt.
 *
 * Alle Preise kommen alle 30 Minuten mit einer Abfrage und werden gespeichert, auch der Verlauf wird dabei
 * mitgeschrieben. Nur was es dort nicht gibt (verkaufte Menge, Verlauf von früher), wird je Item geholt:
 * höchstens einmal pro Preisrunde. Neue Preisrunden gibt es um 0 und 12 Uhr deutscher Zeit.
 */
final class Prices {
    private Prices() {}

    record Price(double now, double previous) {}

    /** Preis einer Preisrunde (Zeit in Millisekunden). */
    record Point(long time, double price) {}

    /** Alles zu einem Item. detailAt: wann Menge und alter Verlauf geholt wurden, 0 = noch nie. */
    private record Item(Price price, List<Point> history, long sold, long detailAt) {}

    /** So steht es in der gespeicherten Datei. */
    private static final class Saved {
        long loadedAt;
        Map<String, Item> items = new HashMap<>();
    }

    enum State { MISSING, CHECKING, READY, WRONG, LOCKED, LIMIT, OFFLINE }

    private static final String API = "https://api.trycity.net/v1/items";
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private static final long EVERY = 30 * 60_000, HALF_DAY = 12 * 3_600_000L;
    private static final int KEEP = 14;            // 7 Tage, zwei Preisrunden am Tag

    private static volatile String key = readKey();
    private static volatile State state = key.isEmpty() ? State.MISSING : State.CHECKING;
    private static final Map<String, Item> items = new ConcurrentHashMap<>();
    private static volatile long loadedAt;
    private static volatile boolean loading;
    private static volatile long pauseUntil;       // so lange will TryCity keine Abfragen
    private static volatile long nextTry;
    private static volatile boolean unsaved;
    private static long savedAt;

    private static final Map<String, Long> tried = new HashMap<>();
    private static volatile boolean loadingDetail;
    private static String waiting = "";
    private static long waitingSince;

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
        items.clear();
        loadedAt = 0;
        unsaved = false;
        try {
            Files.deleteIfExists(cacheFile());
        } catch (IOException e) {
            System.err.println("[TryCore] Gespeicherte Preise nicht gelöscht: " + e.getMessage());
        }
    }

    private static void store(String value) {
        key = value;
        tried.clear();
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
        Item item = items.get(id);
        return item == null ? null : item.price();
    }

    /** Die Preise der letzten Preisrunden (zwei am Tag), der neueste steht hinten. */
    static List<Point> history(String id, int rounds) {
        Item item = items.get(id);
        if (item == null) return List.of();
        if (item.detailAt() == 0 || gap(item.history())) load(id);
        List<Point> all = item.history();
        return all.subList(Math.max(0, all.size() - rounds), all.size());
    }

    /** Verkaufte Menge im Server-Shop in den letzten 24 Stunden. */
    static String sold(String id) {
        Item item = items.get(id);
        if (item == null) return "–";
        if (item.detailAt() < lastUpdateTime()) load(id);
        if (item.detailAt() > 0) return String.format(TryCore.locale(), "%,d", item.sold());
        return loadingDetail || !tried.containsKey(id) ? TryCore.t("lädt...", "loading...") : "–";
    }

    /** Wird nur vom Client-Thread aufgerufen. */
    static void refreshIfNeeded() {
        long now = System.currentTimeMillis();
        if (unsaved && now - savedAt > 20_000) {
            savedAt = now;
            CompletableFuture.runAsync(Prices::write);
        }
        if (blocked(now) || loading || now < nextTry) return;
        if (now - loadedAt < EVERY && loadedAt >= lastUpdateTime()) return;
        // Läuft Minecraft mehrmals, hat vielleicht ein anderes Fenster die Preise schon geholt
        if (read() && now - loadedAt < EVERY && loadedAt >= lastUpdateTime()) return;
        refresh();
    }

    /** Alle Preise mit einer Abfrage. */
    private static void refresh() {
        long now = System.currentTimeMillis();
        loading = true;
        nextTry = now + 5 * 60_000;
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
            long round = round();
            items.keySet().retainAll(result.keySet());
            result.forEach((id, price) -> items.compute(id, (i, old) -> old == null
                    ? new Item(price, remember(List.of(), price, round), 0, 0)
                    : new Item(price, remember(old.history(), price, round), old.sold(), old.detailAt())));
            loadedAt = now;
            unsaved = false;
            write();
        }, () -> loading = false);
    }

    /** Hängt den Preis dieser Preisrunde an den Verlauf. */
    private static List<Point> remember(List<Point> history, Price price, long round) {
        List<Point> next = new ArrayList<>(history);
        next.removeIf(point -> point.time() >= round);
        if (next.isEmpty()) next.add(new Point(round - HALF_DAY, price.previous()));
        next.add(new Point(round, price.now()));
        while (next.size() > KEEP) next.removeFirst();
        return List.copyOf(next);
    }

    /** Fehlen Preisrunden, weil das Spiel länger aus war? (Bei der Zeitumstellung sind es 13 Stunden.) */
    private static boolean gap(List<Point> history) {
        for (int i = 1; i < history.size(); i++) {
            if (history.get(i).time() - history.get(i - 1).time() > HALF_DAY + 2 * 3_600_000L) return true;
        }
        return false;
    }

    /** Menge und älterer Verlauf von einem Item. */
    private static void load(String id) {
        long now = System.currentTimeMillis();
        // Erst laden, wenn die Maus kurz auf dem Item bleibt
        if (!id.equals(waiting)) {
            waiting = id;
            waitingSince = now;
        }
        if (blocked(now) || loadingDetail || now - waitingSince < 300
                || now - tried.getOrDefault(id, 0L) < 10 * 60_000) return;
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
            List<Point> last = List.copyOf(points.subList(Math.max(0, points.size() - KEEP), points.size()));
            long amount = sold;
            items.computeIfPresent(id, (i, old) ->
                    new Item(old.price(), last.isEmpty() ? old.history() : last, amount, now));
            unsaved = true;
        }, () -> loadingDetail = false);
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
            if (saved == null || saved.items == null || saved.loadedAt <= loadedAt
                    || saved.loadedAt > System.currentTimeMillis()) return false;
            items.keySet().retainAll(saved.items.keySet());
            saved.items.forEach((id, item) -> {
                if (item != null && item.price() != null && item.history() != null) items.put(id, item);
            });
            loadedAt = saved.loadedAt;
            return true;
        } catch (IOException | RuntimeException e) {
            System.err.println("[TryCore] Gespeicherte Preise nicht gelesen: " + e.getMessage());
            return false;
        }
    }

    private static synchronized void write() {
        if (key.isEmpty()) return;
        unsaved = false;
        Saved saved = new Saved();
        saved.loadedAt = loadedAt;
        saved.items.putAll(items);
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
                    failed(State.OFFLINE, 5 * 60, error.getMessage());
                } else if (response.statusCode() == 200) {
                    use.accept(JsonParser.parseString(response.body()).getAsJsonObject());
                    state = State.READY;
                } else {
                    refused(response);
                }
            } catch (RuntimeException e) {
                failed(State.OFFLINE, 5 * 60, e.getMessage());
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
            failed(State.OFFLINE, Math.max(5 * 60, wait), message);
        }
    }

    private static void failed(State next, long seconds, String message) {
        state = next;
        pauseUntil = System.currentTimeMillis() + seconds * 1000;
        System.err.println("[TryCore] Preise nicht geladen: " + message);
    }

    /** Beginn der Preisrunde, die gerade gilt: 0 oder 12 Uhr. */
    private static long round() {
        return lastUpdateTime() - 2 * 60_000;
    }

    /** Letzte Preisrunde, mit 2 Minuten Puffer für die Neuberechnung. */
    private static long lastUpdateTime() {
        ZonedDateTime t = ZonedDateTime.now(BERLIN).minusMinutes(2);
        return t.withHour(t.getHour() < 12 ? 0 : 12).withMinute(2).withSecond(0).withNano(0)
                .toInstant().toEpochMilli();
    }
}
