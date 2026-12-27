package net.trycore;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Selbst gemalte Bilder fürs Menü. Jeder Platz hat eine Textur, die nur bei Änderungen neu geladen wird. */
final class Pictures {
    private Pictures() {}

    private static final class Slot {
        DynamicTexture texture;
        Identifier id;
        int width, height, hash;
    }

    private static final Map<String, Slot> SLOTS = new HashMap<>();

    private static boolean broken;

    static void draw(GuiGraphicsExtractor g, String key, int[] argb, int pw, int ph, int x, int y, int w, int h) {
        if (broken) return;
        try {
            paint(g, key, argb, pw, ph, x, y, w, h);
        } catch (RuntimeException | LinkageError e) {
            // Lieber ohne Bildchen als ein Absturz im Menü
            broken = true;
            System.err.println("[TryCore] Vorschau-Bilder gehen nicht: " + e);
        }
    }

    private static void paint(GuiGraphicsExtractor g, String key, int[] argb, int pw, int ph, int x, int y, int w, int h) {
        Slot slot = SLOTS.computeIfAbsent(key, k -> new Slot());
        int hash = Arrays.hashCode(argb);
        if (slot.texture == null || slot.width != pw || slot.height != ph) {
            slot.id = Identifier.fromNamespaceAndPath("trycore", "dynamic/" + key);
            slot.texture = new DynamicTexture(() -> "TryCore " + key, new NativeImage(pw, ph, true));
            Minecraft.getInstance().getTextureManager().register(slot.id, slot.texture);
            slot.width = pw;
            slot.height = ph;
            slot.hash = hash - 1;
        }
        if (slot.hash != hash) {
            NativeImage image = slot.texture.getPixels();
            for (int row = 0; row < ph; row++) {
                for (int col = 0; col < pw; col++) image.setPixel(col, row, argb[row * pw + col]);
            }
            slot.texture.upload();
            slot.hash = hash;
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(w / (float) pw, h / (float) ph);
        Compat.blit(g, slot.id, 0, 0, 0f, 0f, pw, ph, pw, ph);
        g.pose().popMatrix();
    }
}
