package net.trycore;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Method;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Stellen, die sich zwischen den Minecraft-Versionen unterscheiden (bis 26.3). */
final class Compat {
    private Compat() {}

    interface Drawer {
        void draw(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY);
    }

    // Der Typ der Pipeline heißt in 26.3 anders, deshalb läuft das Zeichnen über Reflection
    private static final Object PIPELINE = pipeline();
    private static final Method BLIT = blitMethod(10);
    private static final Method BLIT_COLOR = blitMethod(11);

    private static Object pipeline() {
        try {
            return Class.forName("net.minecraft.client.renderer.RenderPipelines").getField("GUI_TEXTURED").get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] GUI_TEXTURED fehlt", e);
        }
    }

    private static Method blitMethod(int parameters) {
        for (Method method : GuiGraphicsExtractor.class.getMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (method.getName().equals("blit") && types.length == parameters && types[0].isInstance(PIPELINE)
                    && types[1] == Identifier.class) return method;
        }
        throw new IllegalStateException("[TryCore] blit fehlt");
    }

    private static void draw(Method method, GuiGraphicsExtractor g, Object... args) {
        try {
            method.invoke(g, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] blit ging nicht", e);
        }
    }

    static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v,
                     int w, int h, int textureWidth, int textureHeight) {
        draw(BLIT, g, PIPELINE, texture, x, y, u, v, w, h, textureWidth, textureHeight);
    }

    static void blit(GuiGraphicsExtractor g, Identifier texture, int x, int y, float u, float v,
                     int w, int h, int textureWidth, int textureHeight, int color) {
        draw(BLIT_COLOR, g, PIPELINE, texture, x, y, u, v, w, h, textureWidth, textureHeight, color);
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
