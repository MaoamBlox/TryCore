package net.trycore;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.lwjgl.BufferUtils;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLMouse;

import java.nio.FloatBuffer;
import java.util.Arrays;

/** Tastatur, Maus und Droppen ab Minecraft 26.3 (SDL). */
final class Keys {
    private Keys() {}

    static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYBOARD;

    /** Gedrückte Maustasten als Bits: Taste n ist Bit n-1. */
    private static int buttons(FloatBuffer x, FloatBuffer y) {
        return SDLMouse.SDL_GetMouseState(x, y);
    }

    private static boolean button(int number) {
        return number > 0 && (buttons(BufferUtils.createFloatBuffer(1), BufferUtils.createFloatBuffer(1)) & (1 << (number - 1))) != 0;
    }

    static boolean leftMouse() {
        return button(InputConstants.MOUSE_BUTTON_LEFT);
    }

    static boolean down(InputConstants.Key key) {
        if (key.getValue() < 0) return false;
        if (key.getType() == InputConstants.Type.MOUSE) return button(key.getValue());
        return keyDown(key.getValue());
    }

    static boolean keyDown(int value) {
        return InputConstants.isKeyDown(value);
    }

    /** Ändert sich, sobald jemand Maus oder Tastatur benutzt. */
    static int activity() {
        FloatBuffer x = BufferUtils.createFloatBuffer(1), y = BufferUtils.createFloatBuffer(1);
        int mouse = buttons(x, y);
        var keyboard = SDLKeyboard.SDL_GetKeyboardState();
        LocalPlayer player = Minecraft.getInstance().player;
        // Im Spiel steht der Mauszeiger fest, deshalb zählt auch die Blickrichtung
        return Arrays.hashCode(new float[]{x.get(0), y.get(0), mouse, keyboard == null ? 0 : keyboard.hashCode(),
                player == null ? 0 : player.getYRot(), player == null ? 0 : player.getXRot()});
    }

    static void drop(Minecraft client, LocalPlayer player) {
        client.gameMode.dropItem(player, client.hasControlDown());
    }
}
