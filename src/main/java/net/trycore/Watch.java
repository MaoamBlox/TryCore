package net.trycore;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Stoppuhr und Timer. Läuft weiter, wenn das Menü zu ist. */
final class Watch {
    private Watch() {}

    static final int[] TIMES = {0, 30, 60, 120, 180, 300, 600, 900, 1200, 1800, 2700, 3600};
    private static final int W = 128, H = 52;

    static KeyMapping startKey, resetKey;
    private static boolean running, done;
    private static long since, collected, doneAt;
    private static int beeps;

    static void keys(KeyMapping.Category category) {
        startKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.trycore.watch", Keys.code("KEY_K"), category));
        resetKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.trycore.watch_reset", Keys.code("KEY_J"), category));
    }

    static boolean running() {
        return running;
    }

    private static long elapsed() {
        return collected + (running ? System.currentTimeMillis() - since : 0);
    }

    static void toggle() {
        if (done) reset();
        if (running) collected = elapsed();
        else since = System.currentTimeMillis();
        running = !running;
    }

    static void reset() {
        running = false;
        done = false;
        collected = 0;
    }

    /** Die nächste oder vorige Timer-Zeit. */
    static void step(int direction) {
        int at = 0;
        for (int i = 0; i < TIMES.length; i++) if (TIMES[i] <= TryCore.settings.timerSeconds) at = i;
        TryCore.settings.timerSeconds = TIMES[Math.max(0, Math.min(TIMES.length - 1, at + direction))];
        reset();
    }

    static String clock(long seconds) {
        return seconds >= 3600
                ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    /** Was die Uhr gerade zeigt: beim Timer die Restzeit, sonst die gelaufene Zeit. */
    private static long shown() {
        long total = TryCore.settings.timerSeconds * 1000L;
        return total == 0 ? elapsed() : Math.max(0, total - elapsed());
    }

    static void fill(Book.Data d) {
        long ms = shown();
        d.watchTime = clock(ms / 1000);
        d.watchTenth = "," + ms / 100 % 10;
        d.watchSec = ms / 1000.0 % 60;
        d.watchRunning = running;
        d.watchSize = TryCore.settings.watchSize;
        d.watchSound = TryCore.settings.watchSound;
        d.timerText = TryCore.settings.timerSeconds == 0 ? TryCore.t("Aus", "Off") : clock(TryCore.settings.timerSeconds);
        d.watchKeys = name(startKey) + " / " + name(resetKey);
    }

    private static String name(KeyMapping key) {
        return key.isUnbound() ? "-" : key.getTranslatedKeyMessage().getString();
    }

    static void tick(Minecraft client) {
        while (startKey.consumeClick()) toggle();
        while (resetKey.consumeClick()) reset();
        long total = TryCore.settings.timerSeconds * 1000L;
        if (running && total > 0 && elapsed() >= total) {
            running = false;
            collected = total;
            done = true;
            doneAt = System.currentTimeMillis();
            beeps = 0;
        }
        if (!done) return;
        long ago = System.currentTimeMillis() - doneAt;
        // Dreimal klingeln
        if (beeps < 3 && ago >= beeps * 700L) {
            beeps++;
            if (TryCore.settings.watchSound && client.player != null) TryCore.playTone(client.player,
                    TryCore.settings.watchTone);
        }
        if (ago > 10_000) reset();
    }

    private static float boxX, boxY, boxW, boxH;

    static void hud(GuiGraphicsExtractor g) {
        if (Minecraft.getInstance().player == null) return;
        if (TryCore.currentScreen() instanceof MoveScreen) return;
        if (running || done || collected > 0) draw(g);
    }

    private static void draw(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();
        float scale = TryCore.settings.watchSize / 100f;
        float x = TryCore.settings.watchX < 0 ? 8 : (float) (TryCore.settings.watchX * screenW);
        float y = TryCore.settings.watchY < 0 ? 30 : (float) (TryCore.settings.watchY * screenH);
        x = Math.max(0, Math.min(x, screenW - W * scale));
        y = Math.max(0, Math.min(y, screenH - H * scale));
        boxX = x;
        boxY = y;
        boxW = W * scale;
        boxH = H * scale;

        long ms = shown();
        long total = TryCore.settings.timerSeconds * 1000L;
        double part = total > 0 ? (double) ms / total : ms % 60_000 / 60_000.0;
        String label = done ? TryCore.t("Zeit ist um!", "Time is up!")
                : total > 0 ? "Timer" : TryCore.t("Stoppuhr", "Stopwatch");
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        Paint.book(g, -1, -1).hud(0, 0, label, clock(ms / 1000), done ? "" : "," + ms / 100 % 10, part, done);
        g.pose().popMatrix();
    }

    /** Die Uhr mit der Maus verschieben. */
    static final class MoveScreen extends Screen {
        private boolean wasDown = true, dragging;
        private float dragX, dragY;

        MoveScreen() {
            super(Component.literal(TryCore.t("Stoppuhr verschieben", "Move stopwatch")));
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(TryCore.t("Fertig", "Done")),
                    b -> TryCore.openMenu()).bounds(width / 2 - 100, 20, 96, 20).build());
            addRenderableWidget(Button.builder(Component.literal(TryCore.t("Zurücksetzen", "Reset")), b -> {
                TryCore.settings.watchX = -1;
                TryCore.settings.watchY = -1;
                TryCore.settings.save();
            }).bounds(width / 2 + 4, 20, 96, 20).build());
        }

        void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            Watch.draw(g);
            boolean down = Keys.leftMouse();
            if (down && !wasDown && mouseX >= boxX && mouseX < boxX + boxW && mouseY >= boxY && mouseY < boxY + boxH) {
                dragging = true;
                dragX = mouseX - boxX;
                dragY = mouseY - boxY;
            }
            if (dragging && down) {
                TryCore.settings.watchX = Math.max(0, mouseX - dragX) / width;
                TryCore.settings.watchY = Math.max(0, mouseY - dragY) / height;
            } else if (dragging) {
                dragging = false;
                TryCore.settings.save();
            }
            wasDown = down;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    /** Zwei Tasten festlegen: erst Start/Stopp, dann Auf 0. */
    static final class KeyScreen extends Screen {
        private int waiting;

        KeyScreen() {
            super(Component.literal(TryCore.t("Tasten der Stoppuhr", "Stopwatch keys")));
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(TryCore.t("Zurück", "Back")),
                    b -> TryCore.openMenu()).bounds(width / 2 - 50, height / 2 + 20, 100, 20).build());
        }

        void draw(GuiGraphicsExtractor g) {
            String ask = waiting == 0 ? TryCore.t("Drück die Taste für Start/Stopp", "Press the key for start/stop")
                    : TryCore.t("Drück die Taste für Auf 0", "Press the key for reset");
            String now = "Start: " + name(startKey) + "     " + TryCore.t("Auf 0: ", "Reset: ") + name(resetKey);
            g.text(font, ask, (width - font.width(ask)) / 2, height / 2 - 24, 0xFFFFD873);
            g.text(font, now, (width - font.width(now)) / 2, height / 2 - 6, 0xFFFFFFFF);
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            InputConstants.Key key = InputConstants.getKey(event);
            if (key.getValue() == Keys.ESCAPE) {
                TryCore.openMenu();
                return true;
            }
            (waiting == 0 ? startKey : resetKey).setKey(key);
            KeyMapping.resetMapping();
            Minecraft.getInstance().options.save();
            if (++waiting > 1) TryCore.openMenu();
            return true;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
