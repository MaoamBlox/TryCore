package net.trycore;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Field;

/** Der Taschenrechner: Knopf im Inventar, eigenes Fenster und die Seite im Buch. */
final class Calc {
    private Calc() {}

    private static final int W = 198, H = 228;

    private static String input = "", previous = "";
    private static boolean open, solved;
    private static float boxX, boxY, boxScale = 1;
    private static String hover;

    static void fill(Book.Data d) {
        d.calcTop = top();
        d.calcResult = result();
        d.calcButton = TryCore.settings.calcButton;
        d.calcSize = TryCore.settings.calcSize;
    }

    private static String top() {
        return solved ? previous : input;
    }

    private static String result() {
        if (input.isEmpty()) return "0";
        double value = Sum.of(input);
        // Halb getippte Aufgabe: noch nichts anzeigen
        if (Double.isNaN(value)) return solved ? "?" : "...";
        return Sum.show(value, TryCore.locale());
    }

    /** Eine Taste des Rechners, egal ob angeklickt oder getippt. */
    static void press(String key) {
        if (key.equals("C")) {
            input = "";
            solved = false;
        } else if (key.equals("<")) {
            if (!input.isEmpty()) input = input.substring(0, input.length() - 1);
            solved = false;
        } else if (key.equals("=")) {
            double value = Sum.of(input);
            if (Double.isNaN(value)) return;
            previous = input;
            // Mit dem Ergebnis kann man weiterrechnen
            input = java.math.BigDecimal.valueOf(Math.round(value * 1000) / 1000.0).stripTrailingZeros()
                    .toPlainString().replace('.', ',');
            solved = true;
        } else {
            // Nach "=" beginnt eine neue Zahl von vorn
            if (solved && (Character.isDigit(key.charAt(0)) || key.equals("(") || key.equals(","))) input = "";
            solved = false;
            if (input.length() < 40) input += key;
        }
    }

    /** Getippte Taste in eine Rechner-Taste übersetzen, null wenn sie nicht zum Rechnen gehört. */
    private static String typed(KeyEvent event) {
        InputConstants.Key key = InputConstants.getKey(event);
        if (key.getValue() == Keys.BACKSPACE) return "<";
        if (key.getValue() == Keys.DELETE) return "C";
        if (key.getValue() == Keys.RETURN || key.getValue() == Keys.NUMPAD_ENTER) return "=";
        String name = key.getName();
        if (name.startsWith("key.keyboard.keypad.")) {
            String end = name.substring(20);
            return switch (end) {
                case "add" -> "+";
                case "subtract" -> "-";
                case "multiply" -> "x";
                case "divide" -> "/";
                case "decimal", "comma" -> ",";
                case "enter", "equal" -> "=";
                default -> end.matches("\\d") ? end : null;
            };
        }
        String shown = key.getDisplayName().getString().toLowerCase(java.util.Locale.ROOT);
        if (shown.equals(".")) return ",";
        if (shown.equals("*")) return "x";
        return shown.length() == 1 && "0123456789+-/(),kmx".contains(shown) ? shown : null;
    }

    private static int field(AbstractContainerScreen<?> screen, String name) {
        try {
            Field field = AbstractContainerScreen.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.getInt(screen);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] " + name + " fehlt", e);
        }
    }

    /** Wo der kleine Knopf sitzt: über der rechten Ecke, sonst daneben. */
    private static int[] button(AbstractContainerScreen<?> screen) {
        int left = field(screen, "leftPos"), top = field(screen, "topPos"), wide = field(screen, "imageWidth");
        return top >= 26 ? new int[]{left + wide - 20, top - 25} : new int[]{left + wide + 3, top};
    }

    private static boolean over(double x, double y, int[] at) {
        return x >= at[0] && x < at[0] + 18 && y >= at[1] && y < at[1] + 22;
    }

    private static boolean overBox(double x, double y) {
        return open && x >= boxX && x < boxX + W * boxScale && y >= boxY && y < boxY + H * boxScale;
    }

    /** Knopf und Fenster an ein Inventar oder eine Kiste hängen. */
    static void attach(AbstractContainerScreen<?> screen) {
        open = false;
        Window window = new Window();
        Compat.afterExtract(screen, (s, g, mouseX, mouseY) -> {
            if (!TryCore.settings.calcButton) return;
            int[] at = button(screen);
            g.nextStratum();
            Paint.book(g, -1, -1).calcIcon(at[0], at[1]);
            if (over(mouseX, mouseY, at)) g.fill(at[0] + 1, at[1] + 1, at[0] + 17, at[1] + 21, 0x40FFFFFF);
            if (open) window.draw(g, mouseX, mouseY, s.width, s.height, field(screen, "leftPos")
                    + field(screen, "imageWidth") + 4);
        });
        ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
            if (!TryCore.settings.calcButton) return true;
            if (overBox(event.x(), event.y())) {
                if (event.button() == Keys.LEFT) window.click(event.x(), event.y());
                return false;
            }
            if (event.button() == Keys.LEFT && over(event.x(), event.y(), button(screen))) {
                open = !open;
                return false;
            }
            return true;
        });
        ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> !overBox(event.x(), event.y()));
        ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> {
            if (!open || !TryCore.settings.calcButton) return true;
            if (InputConstants.getKey(event).getValue() == Keys.ESCAPE) {
                open = false;
                return false;
            }
            String key = typed(event);
            if (key == null) return true;
            press(key);
            return false;
        });
    }

    /** Das Rechner-Fenster; oben am Rand kann man es ziehen. */
    private static final class Window {
        private boolean wasDown = true, dragging;
        private float dragX, dragY;

        void draw(GuiGraphicsExtractor g, int mouseX, int mouseY, int width, int height, int preferred) {
            float scale = TryCore.settings.calcSize / 100f * 0.75f;
            scale = Math.min(scale, Math.min((height - 4f) / H, (width - 4f) / W));
            float x = TryCore.settings.calcX < 0 ? preferred : (float) (TryCore.settings.calcX * width);
            float y = TryCore.settings.calcY < 0 ? (height - H * scale) / 2 : (float) (TryCore.settings.calcY * height);
            x = Math.max(2, Math.min(x, width - W * scale - 2));
            y = Math.max(2, Math.min(y, height - H * scale - 2));
            boxX = x;
            boxY = y;
            boxScale = scale;

            boolean down = Keys.leftMouse();
            // Ziehen am oberen Rand
            if (down && !wasDown && overBox(mouseX, mouseY) && mouseY < y + 14 * scale
                    && mouseX < x + (W - 20) * scale) {
                dragging = true;
                dragX = mouseX - x;
                dragY = mouseY - y;
            }
            if (dragging && down) {
                TryCore.settings.calcX = Math.max(0, mouseX - dragX) / width;
                TryCore.settings.calcY = Math.max(0, mouseY - dragY) / height;
            } else if (dragging) {
                dragging = false;
                TryCore.settings.save();
            }
            wasDown = down;

            g.nextStratum();
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(scale, scale);
            Book book = Paint.book(g, (int) Math.floor((mouseX - x) / scale), (int) Math.floor((mouseY - y) / scale));
            // Das Fenster beginnt 8 Pixel tiefer, damit der Titel dazugehört
            book.calculator(0, 8, top(), result());
            hover = book.hit;
            g.text(Minecraft.getInstance().font, "x", W - 12, 11, 0xFFFBEECB, false);
            g.pose().popMatrix();
        }

        void click(double mouseX, double mouseY) {
            double x = (mouseX - boxX) / boxScale, y = (mouseY - boxY) / boxScale;
            if (x > W - 20 && y < 22) open = false;
            else if (hover != null && hover.startsWith("calc:")) press(hover.substring(5));
        }
    }

    /** Der Rechner allein, aus den Mod-Einstellungen. Hier legt man auch seinen Platz fest. */
    static final class CalcScreen extends Screen {
        private final Window window = new Window();

        CalcScreen() {
            super(Component.literal(TryCore.t("Rechner", "Calculator")));
            open = true;
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(TryCore.t("Fertig", "Done")),
                    b -> TryCore.openMenu()).bounds(10, height - 30, 96, 20).build());
            addRenderableWidget(Button.builder(Component.literal(TryCore.t("Platz zurücksetzen", "Reset place")), b -> {
                TryCore.settings.calcX = -1;
                TryCore.settings.calcY = -1;
                TryCore.settings.save();
            }).bounds(110, height - 30, 130, 20).build());
            ScreenMouseEvents.allowMouseClick(this).register((s, event) -> {
                if (!overBox(event.x(), event.y())) return true;
                if (event.button() == Keys.LEFT) window.click(event.x(), event.y());
                if (!open) TryCore.openMenu();
                return false;
            });
        }

        void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            window.draw(g, mouseX, mouseY, width, height, (int) ((width - W * 0.75f) / 2));
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            String key = typed(event);
            if (key == null) return super.keyPressed(event);
            press(key);
            return true;
        }

        @Override
        public void removed() {
            open = false;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
