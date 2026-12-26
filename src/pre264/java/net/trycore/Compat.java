package net.trycore;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Stellen, die sich zwischen den Minecraft-Versionen unterscheiden (bis 26.3). */
final class Compat {
    private Compat() {}

    interface Drawer {
        void draw(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY);
    }

    static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v,
                     int w, int h, int textureWidth, int textureHeight) {
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, w, h, textureWidth, textureHeight);
    }

    static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v,
                     int w, int h, int textureWidth, int textureHeight, int color) {
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, w, h, textureWidth, textureHeight, color);
    }

    static void hud(Identifier id, Consumer<GuiGraphicsExtractor> draw) {
        HudElementRegistry.addLast(id, (graphics, delta) -> draw.accept(graphics));
    }

    /** Liefert own false, wird das normale Fadenkreuz gezeichnet. */
    static void crosshair(Predicate<GuiGraphicsExtractor> own) {
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> (graphics, delta) -> {
            if (!own.test(graphics)) original.extractRenderState(graphics, delta);
        });
    }

    static void beforeExtract(Screen screen, Runnable action) {
        ScreenEvents.beforeExtract(screen).register((s, graphics, mouseX, mouseY, tick) -> action.run());
    }

    static void afterExtract(Screen screen, Drawer drawer) {
        ScreenEvents.afterExtract(screen)
                .register((s, graphics, mouseX, mouseY, tick) -> drawer.draw(s, graphics, mouseX, mouseY));
    }

    static void onSound(SoundManager sounds, Consumer<SoundInstance> action) {
        sounds.addListener((sound, events, range) -> action.accept(sound));
    }

    static <T> void visit(FormattedText text, FormattedText.StyledContentConsumer<T> consumer) {
        text.visit(consumer, Style.EMPTY);
    }
}
