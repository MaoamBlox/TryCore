package net.trycore;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Tastatur, Maus und Droppen. Bis 26.2 nutzt Minecraft GLFW, ab 26.3 SDL.
 * Alles läuft über Reflection, damit dieselbe Datei auf beiden funktioniert.
 */
final class Keys {
    private Keys() {}

    static final boolean SDL = Arrays.stream(InputConstants.Type.values()).anyMatch(t -> t.name().equals("KEYBOARD"));

    static final InputConstants.Type KEYBOARD = InputConstants.Type.valueOf(SDL ? "KEYBOARD" : "KEYSYM");

    /** Tastencodes sind je nach Version verschieden, deshalb erst beim Start lesen. */
    static int code(String name) {
        try {
            return InputConstants.class.getField(name).getInt(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] Taste fehlt: " + name, e);
        }
    }

    /** Die Taste "<" (Standard für die Einstellungen), dafür gibt es keinen Namen in Minecraft. */
    static final int ANGLE = SDL ? 100 : 162;

    static final int LEFT = code("MOUSE_BUTTON_LEFT");
    static final int ESCAPE = code("KEY_ESCAPE");
    static final int RETURN = code("KEY_RETURN");
    static final int NUMPAD_ENTER = code("KEY_NUMPADENTER");
    static final int BACKSPACE = code("KEY_BACKSPACE");
    static final int DELETE = code("KEY_DELETE");
    private static final int LSHIFT = code("KEY_LSHIFT"), RSHIFT = code("KEY_RSHIFT");

    static boolean shift() {
        return keyDown(LSHIFT) || keyDown(RSHIFT);
    }

    private static Method method(String owner, String name, Class<?>... types) {
        try {
            return Class.forName(owner).getMethod(name, types);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] " + owner + "." + name + " fehlt", e);
        }
    }

    private static Object call(Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] " + method.getName() + " ging nicht", e);
        }
    }

    private static final class Glfw {
        static final String CLASS = "org.lwjgl.glfw.GLFW";
        static final Method MOUSE = method(CLASS, "glfwGetMouseButton", long.class, int.class);
        static final Method KEY = method(CLASS, "glfwGetKey", long.class, int.class);
        static final Method CURSOR = method(CLASS, "glfwGetCursorPos", long.class, double[].class, double[].class);
    }

    private static final class Sdl {
        static final Method MOUSE = method("org.lwjgl.sdl.SDLMouse", "SDL_GetMouseState",
                FloatBuffer.class, FloatBuffer.class);
        static final Method KEYBOARD = method("org.lwjgl.sdl.SDLKeyboard", "SDL_GetKeyboardState");
        static final Method KEY = method("com.mojang.blaze3d.platform.InputConstants", "isKeyDown", int.class);
    }

    private static long window() {
        return Minecraft.getInstance().getWindow().handle();
    }

    private static FloatBuffer floats() {
        return ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private static boolean button(int number) {
        if (number < 0) return false;
        if (!SDL) return (Integer) call(Glfw.MOUSE, null, window(), number) == 1;
        // SDL: Bits, Taste n ist Bit n-1
        return number > 0 && ((Integer) call(Sdl.MOUSE, null, floats(), floats()) & (1 << (number - 1))) != 0;
    }

    static boolean leftMouse() {
        return button(LEFT);
    }

    static boolean down(InputConstants.Key key) {
        if (key.getValue() < 0) return false;
        if (key.getType() == InputConstants.Type.MOUSE) return button(key.getValue());
        return keyDown(key.getValue());
    }

    static boolean keyDown(int value) {
        if (SDL) return (Boolean) call(Sdl.KEY, null, value);
        return (Integer) call(Glfw.KEY, null, window(), value) == 1;
    }

    /** Ändert sich, sobald jemand Maus oder Tastatur benutzt. */
    static int activity() {
        if (!SDL) {
            double[] x = new double[1], y = new double[1];
            call(Glfw.CURSOR, null, window(), x, y);
            boolean[] down = new boolean[352];
            for (int key = 32; key <= 348; key++) down[key] = keyDown(key);
            for (int number = 0; number < 3; number++) down[349 + number] = button(number);
            return Arrays.hashCode(new double[]{x[0], y[0], Arrays.hashCode(down)});
        }
        FloatBuffer x = floats(), y = floats();
        int mouse = (Integer) call(Sdl.MOUSE, null, x, y);
        Object keyboard = call(Sdl.KEYBOARD, null);
        LocalPlayer player = Minecraft.getInstance().player;
        // Im Spiel steht der Mauszeiger fest, deshalb zählt auch die Blickrichtung
        return Arrays.hashCode(new float[]{x.get(0), y.get(0), mouse, keyboard == null ? 0 : keyboard.hashCode(),
                player == null ? 0 : player.getYRot(), player == null ? 0 : player.getXRot()});
    }

    static void drop(Minecraft client, LocalPlayer player) {
        boolean all = client.hasControlDown();
        try {
            if (SDL) {
                client.gameMode.getClass().getMethod("dropItem", LocalPlayer.class, boolean.class)
                        .invoke(client.gameMode, player, all);
            } else if ((Boolean) LocalPlayer.class.getMethod("drop", boolean.class).invoke(player, all)) {
                LocalPlayer.class.getMethod("swing", InteractionHand.class)
                        .invoke(player, InteractionHand.MAIN_HAND);
            }
        } catch (ReflectiveOperationException e) {
            System.err.println("[TryCore] Droppen ging nicht: " + e);
        }
    }
}
