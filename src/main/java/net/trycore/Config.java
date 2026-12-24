package net.trycore;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class Config {
    // Muster an die Chatzeilen von Tryciti.net anpassen
    public List<String> incoming = List.of(
            "^\\[(?:MSG|PN|Nachricht)\\] (?<name>[.*]?\\w{1,16}) -> (?:Du|dir|me): (?<text>.+)$",
            "^(?<name>[.*]?\\w{1,16}) whispers to you: (?<text>.+)$");
    public List<String> outgoing = List.of(
            "^\\[(?:MSG|PN|Nachricht)\\] (?:Du|me) -> (?<name>[.*]?\\w{1,16}): (?<text>.+)$",
            "^You whisper to (?<name>[.*]?\\w{1,16}): (?<text>.+)$");
    public String sendCommand = "msg {name} {text}";

    static Config load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("trycore.json");
        Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        try {
            if (Files.exists(file)) {
                Config c = gson.fromJson(Files.readString(file), Config.class);
                if (c != null) return c;
            }
        } catch (IOException | RuntimeException e) {
            // Fehlerhafte Datei nicht überschreiben
            System.err.println("[TryCore] Config fehlerhaft: " + e.getMessage());
            return new Config();
        }
        Config c = new Config();
        try {
            Files.writeString(file, gson.toJson(c));
        } catch (IOException e) {
            System.err.println("[TryCore] Config nicht gespeichert: " + e.getMessage());
        }
        return c;
    }
}
