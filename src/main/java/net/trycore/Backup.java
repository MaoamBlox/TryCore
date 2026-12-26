package net.trycore;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Sichert alle Einstellungen automatisch in einen Ordner außerhalb von Minecraft und holt sie zurück,
 * wenn die Datei im Spiel fehlt oder kaputt ist (Neuinstallation, neues Profil, Absturz).
 */
final class Backup {
    private Backup() {}

    static final Path FOLDER = Path.of(System.getProperty("user.home"), "TryCore-Sicherung");
    private static final List<String> FILES =
            List.of("trycore-settings.json", "trycore.json", "trycore-history.json");
    private static final int DAYS = 14;

    /** Beim Start, bevor etwas geladen wird. */
    static void start(Path config, Path backup, LocalDate today) {
        for (String name : FILES) {
            Path own = config.resolve(name), copy = backup.resolve(name);
            try {
                if (!valid(own) && valid(copy)) {
                    Files.createDirectories(config);
                    // Die kaputte Datei bleibt zum Nachsehen liegen
                    if (Files.exists(own)) {
                        Files.move(own, config.resolve(name + ".kaputt"), StandardCopyOption.REPLACE_EXISTING);
                    }
                    Files.copy(copy, own);
                    System.out.println("[TryCore] Aus der Sicherung geholt: " + name);
                }
            } catch (IOException e) {
                System.err.println("[TryCore] " + name + " nicht zurückgeholt: " + e.getMessage());
            }
            save(own, backup);
        }
        daily(config.resolve(FILES.getFirst()), backup.resolve("Tage"), today);
    }

    /** Nach jedem Speichern. Kaputte Dateien überschreiben die Sicherung nie. */
    static void save(Path file, Path backup) {
        if (!valid(file)) return;
        try {
            Files.createDirectories(backup);
            String name = file.getFileName().toString();
            Path temp = backup.resolve(name + ".neu");
            Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temp, backup.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[TryCore] Sicherung ging nicht: " + e.getMessage());
        }
    }

    /** Eine Kopie pro Tag, falls man etwas aus Versehen verstellt hat. */
    private static void daily(Path settings, Path folder, LocalDate today) {
        if (!valid(settings)) return;
        try {
            Files.createDirectories(folder);
            Path copy = folder.resolve("einstellungen-" + today + ".json");
            if (!Files.exists(copy)) Files.copy(settings, copy);
            List<Path> old = new ArrayList<>();
            try (DirectoryStream<Path> found = Files.newDirectoryStream(folder, "einstellungen-*.json")) {
                found.forEach(old::add);
            }
            Collections.sort(old);
            for (int i = 0; i < old.size() - DAYS; i++) Files.delete(old.get(i));
        } catch (IOException e) {
            System.err.println("[TryCore] Tages-Sicherung ging nicht: " + e.getMessage());
        }
    }

    private static boolean valid(Path file) {
        try {
            return Files.exists(file) && JsonParser.parseString(Files.readString(file)).isJsonObject();
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
