package net.trycore;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Stellen, die sich zwischen den Minecraft-Versionen unterscheiden (ab 26.4). */
final class Compat {
    private Compat() {}

    interface Drawer {
        void draw(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY);
    }

    static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v,
                     int w, int h, int textureWidth, int textureHeight) {
        g.blit(PIPELINE, texture, x, y, u, v, w, h, textureWidth, textureHeight);
    }

    static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v,
                     int w, int h, int textureWidth, int textureHeight, int color) {
        g.blit(PIPELINE, texture, x, y, u, v, w, h, textureWidth, textureHeight, color);
    }

    private static final GuiPipeline PIPELINE = GuiPipeline.TEXTURED;

    static void hud(Identifier id, Consumer<GuiGraphicsExtractor> draw) {
        HudElementRegistry.addLast(id, draw::accept);
    }

    /** Liefert own false, wird das normale Fadenkreuz gezeichnet. */
    static void crosshair(Predicate<GuiGraphicsExtractor> own) {
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> new HudElement() {
            @Override
            public void update(DeltaTracker delta) {
                original.update(delta);
            }

            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics) {
                if (!own.test(graphics)) original.extractRenderState(graphics);
            }
        });
    }

    static void beforeExtract(Screen screen, Runnable action) {
        ScreenEvents.beforeExtract(screen).register((s, graphics) -> action.run());
    }

    static void afterExtract(Screen screen, Drawer drawer) {
        ScreenEvents.afterExtract(screen).register((s, graphics) -> {
            Minecraft client = Minecraft.getInstance();
            drawer.draw(s, graphics, (int) client.mouseHandler.getScaledXPos(client.getWindow()),
                    (int) client.mouseHandler.getScaledYPos(client.getWindow()));
        });
    }

    static void onSound(SoundManager sounds, Consumer<SoundInstance> action) {
        sounds.addListener((sound, events, range, flag) -> action.accept(sound));
    }

    static <T> void visit(FormattedText text, FormattedText.StyledContentConsumer<T> consumer) {
        text.visitUnbounded(consumer, Style.EMPTY);
    }
}
