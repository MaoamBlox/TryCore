package net.trycore;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;

/** Tastatur, Maus und Droppen für Minecraft bis 26.2 (GLFW). */
final class Keys {
    private Keys() {}

    static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYSYM;

    private static long window() {
        return Minecraft.getInstance().getWindow().handle();
    }

    static boolean leftMouse() {
        return GLFW.glfwGetMouseButton(window(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    static boolean down(InputConstants.Key key) {
        if (key.getValue() < 0) return false;
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window(), key.getValue()) == GLFW.GLFW_PRESS;
        }
        return keyDown(key.getValue());
    }

    static boolean keyDown(int value) {
        return GLFW.glfwGetKey(window(), value) == GLFW.GLFW_PRESS;
    }

    /** Ändert sich, sobald jemand Maus oder Tastatur benutzt. */
    static int activity() {
        long window = window();
        double[] x = new double[1], y = new double[1];
        GLFW.glfwGetCursorPos(window, x, y);
        boolean[] down = new boolean[GLFW.GLFW_KEY_LAST + 8];
        for (int key = GLFW.GLFW_KEY_SPACE; key <= GLFW.GLFW_KEY_LAST; key++) down[key] = keyDown(key);
        for (int button = 0; button < 3; button++) {
            down[GLFW.GLFW_KEY_LAST + 1 + button] = GLFW.glfwGetMouseButton(window, button) == GLFW.GLFW_PRESS;
        }
        return Arrays.hashCode(new double[]{x[0], y[0], Arrays.hashCode(down)});
    }

    static void drop(Minecraft client, LocalPlayer player) {
        if (player.drop(client.hasControlDown())) player.swing(InteractionHand.MAIN_HAND);
    }
}
