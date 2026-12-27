package net.trycore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Zeichnet die Teile aus dem Buch direkt ins Spiel (Stoppuhr, Rechner). */
final class Paint implements Book.Canvas {
    private final GuiGraphicsExtractor g;
    private static final Map<Identifier, Integer> FRAMES = new HashMap<>();

    Paint(GuiGraphicsExtractor graphics) {
        g = graphics;
    }

    /** Ein Buch nur zum Zeichnen einzelner Teile. */
    static Book book(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Book.Data data = new Book.Data();
        data.german = TryCore.t("de", "en").equals("de");
        return new Book(new Paint(g), data, mouseX, mouseY);
    }

    @Override
    public void fill(int x1, int y1, int x2, int y2, int color) {
        g.fill(x1, y1, x2, y2, color);
    }

    @Override
    public void text(String text, int x, int y, int color) {
        g.text(Minecraft.getInstance().font, text, x, y, color, false);
    }

    @Override
    public int width(String text) {
        return Minecraft.getInstance().font.width(text);
    }

    @Override
    public void image(String key, int[] argb, int pw, int ph, int x, int y, int w, int h) {
        Pictures.draw(g, key, argb, pw, ph, x, y, w, h);
    }

    @Override
    public void texture(String path, int x, int y, int w, int h, int tint) {
        Identifier id = Identifier.withDefaultNamespace("textures/" + path + ".png");
        // Animierte Bilder aus Texturenpaketen stehen untereinander: nur das erste zeigen
        Compat.blit(g, id, x, y, 0f, 0f, w, h, w, h * FRAMES.computeIfAbsent(id, Paint::frames), tint);
    }

    /** Wie viele Bilder untereinander in der Datei stehen. */
    private static int frames(Identifier id) {
        var resource = Minecraft.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) return 1;
        try (var stream = resource.get().open();
             var image = com.mojang.blaze3d.platform.NativeImage.read(stream)) {
            return Math.max(1, image.getHeight() / image.getWidth());
        } catch (IOException e) {
            return 1;
        }
    }

    @Override
    public void background() {}

    @Override
    public void item(String name, int x, int y) {
        texture("item/" + name, x, y, 16, 16, -1);
    }

    @Override
    public void push(float x, float y, float degrees, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) Math.toRadians(degrees));
        g.pose().scale(scale, scale);
    }

    @Override
    public void pop() {
        g.pose().popMatrix();
    }
}
