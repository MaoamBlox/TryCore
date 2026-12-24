# TryCore 0.2.0 (Fabric, Minecraft 26.1.2)

## Bauen
1. JDK 25 und Gradle 9.8 installieren.
2. In diesem Ordner `gradle build` ausführen.
3. Die JAR aus `build/libs/` zusammen mit Fabric API in den `mods`-Ordner legen.

Ohne Installation: Inhalt dieses Ordners (inkl. `.github`) in ein GitHub-Repository laden,
dann unter "Actions" das Ergebnis "TryCore" herunterladen.

## Benutzen
- Taste **G**: Nachrichten-Fenster.
- Auf trycity.net zeigen Item-Tooltips den Shop-Preis. Die Mod lädt ihn von `https://trycity.net/api/items`
  (nach 0 und 12 Uhr neu).
- `config/trycore.json`: Chat-Muster und Sende-Befehl. Nach Änderungen Minecraft neu starten.

Der Chatverlauf wird nur bis zum Beenden des Spiels gemerkt. Die Mod hat keinen eigenen Server; sie ruft nur die Preisliste von trycity.net ab.
