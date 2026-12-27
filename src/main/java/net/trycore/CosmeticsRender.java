package net.trycore;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Zeichnet die eigene Kosmetik in die Welt. Reine Anzeige, nur auf dem eigenen Bildschirm. */
final class CosmeticsRender {
    private CosmeticsRender() {}

    private static final int BRIGHT = 0xF000F0;
    private static final Identifier WHITE = texture("white"), LOGO_C = texture("logo_icon_c"),
            LOGO_W = texture("logo_icon_w");

    private record Face(float[] p, float nx, float ny, float nz, int rgb, int light) {}

    // Wo das laufende Haustier gerade ist
    private static Vec3 petAt;
    private static Object petWorld;
    private static double petYaw, petSpeed;
    private static long last;
    private static boolean broken;

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("trycore", "textures/gui/" + name + ".png");
    }

    static void register() {
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            if (broken) return;
            try {
                draw(context);
            } catch (RuntimeException | LinkageError e) {
                // Lieber ohne Kosmetik weiterspielen als abstürzen
                broken = true;
                System.err.println("[TryCore] Kosmetik ausgeschaltet: " + e);
                e.printStackTrace();
            }
        });
    }

    private static void draw(LevelRenderContext context) {
        TryCore.Settings settings = TryCore.settings;
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (settings == null || player == null || client.level == null) {
            petAt = null;
            return;
        }
        boolean pet = settings.cosPet >= 0, wing = settings.cosWing >= 0, aura = settings.cosAura >= 0;
        if (!pet && !wing && !aura && !settings.cosLogo) return;
        if ((pet || wing || aura) && !Cosmetics.ready()) return;
        if (player.isInvisible() || player.isSpectator() || player.isSleeping()) return;

        float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        CameraRenderState camera = context.levelState().cameraRenderState;
        Vec3 eye = camera.pos;
        Vec3 at = player.getPosition(partial);
        double yaw = player.getPreciseBodyRotation(partial);
        int light = client.getEntityRenderDispatcher().getPackedLightCoords(player, partial);
        boolean first = client.options.getCameraType().isFirstPerson();
        boolean crouch = player.isCrouching();
        // Liegend (schwimmen, gleiten, kriechen) passen Flügel und Schulter nicht zum Körper
        boolean lying = player.isFallFlying() || player.isSwimming() || player.getBbHeight() < 1;
        long now = System.nanoTime();
        double time = now / 1e9 % 3600;
        double delta = Math.min(.1, (now - last) / 1e9);
        last = now;

        List<Face> faces = new ArrayList<>();
        Cosmetics.Sink body = Cosmetics.turned(into(faces, at.subtract(eye), light), yaw);
        if (wing && !first && !lying && !player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
            Cosmetics.wings(settings.cosWing, settings.cosWingHue, time,
                    crouch ? Cosmetics.moved(body, 1, 0, -3.5, -1.5) : body);
        }
        if (aura) {
            Vector3f right = camera.orientation.transform(new Vector3f(1, 0, 0));
            double cos = Math.cos(Math.toRadians(yaw)), sin = Math.sin(Math.toRadians(yaw));
            // Rechts vom Betrachter, zurückgedreht in die Blickrichtung der Figur
            double rx = right.x * cos + right.z * sin, rz = -right.x * sin + right.z * cos;
            double length = Math.max(1e-6, Math.sqrt(rx * rx + rz * rz));
            Cosmetics.aura(settings.cosAura, settings.cosAuraPalette, time, rx / length, rz / length, !first, body);
        }

        Vec3 petTag = null;
        double petTagScale = .025;
        if (pet && settings.cosShoulder) {
            petAt = null;
            if (!first && !lying) {
                double x = 6.2, y = crouch ? 20 : 24, z = crouch ? 1.5 : 0;
                Cosmetics.pet(settings.cosPet, true, time, false, Cosmetics.moved(body, .62, x, y, z));
                double cos = Math.cos(Math.toRadians(yaw)), sin = Math.sin(Math.toRadians(yaw));
                petTag = at.add((x * cos - z * sin) / 16, (y + 12) / 16, (x * sin + z * cos) / 16);
                petTagScale = .015;
            }
        } else if (pet) {
            boolean walking = follow(client, at, yaw, delta);
            int petLight = client.getEntityRenderDispatcher().getPackedLightCoords(player, partial);
            Cosmetics.pet(settings.cosPet, false, time, walking,
                    Cosmetics.turned(Cosmetics.moved(into(faces, petAt.subtract(eye), petLight), 1, 0, 0, 0), petYaw));
            petTag = petAt.add(0, 1.15, 0);
        }

        PoseStack pose = context.poseStack();
        if (!faces.isEmpty()) {
            context.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.entityCutout(WHITE),
                    (matrix, buffer) -> {
                        for (Face face : faces) {
                            for (int i = 0; i < 12; i += 3) {
                                vertex(buffer, matrix, face.p[i], face.p[i + 1], face.p[i + 2], face.rgb, .5f, .5f,
                                        face.light, face.nx, face.ny, face.nz);
                            }
                        }
                    });
        }
        if (petTag != null) {
            String name = settings.cosPetName(settings.cosPet);
            tag(context, pose, camera, petTag.subtract(eye), Component.literal(name), 0xFFFFD25A, petTagScale, false);
        }
        if (settings.cosLogo && !first) {
            Vec3 above = at.add(0, player.getBbHeight() + .5, 0);
            tag(context, pose, camera, above.subtract(eye), player.getDisplayName(), 0xFFFFFFFF, .025, true);
        }
    }

    /** Lässt das Haustier hinterherlaufen. true, solange es läuft. */
    private static boolean follow(Minecraft client, Vec3 player, double yaw, double delta) {
        double cos = Math.cos(Math.toRadians(yaw)), sin = Math.sin(Math.toRadians(yaw));
        double side = 1.1, back = -.8;
        Vec3 target = player.add(side * cos - back * sin, 0, side * sin + back * cos);
        if (petAt == null || petWorld != client.level || petAt.distanceTo(target) > 8) {
            petAt = target;
            petWorld = client.level;
            petYaw = yaw;
            petSpeed = 0;
            return false;
        }
        double ease = 1 - Math.exp(-delta * 4), lift = 1 - Math.exp(-delta * 12);
        double dx = (target.x - petAt.x) * ease, dz = (target.z - petAt.z) * ease;
        petAt = new Vec3(petAt.x + dx, petAt.y + (target.y - petAt.y) * lift, petAt.z + dz);
        if (delta > 0) petSpeed += (Math.sqrt(dx * dx + dz * dz) / delta - petSpeed) * Math.min(1, delta * 10);
        boolean walking = petSpeed > .35;
        double wanted = walking ? Math.toDegrees(Math.atan2(-dx, dz)) : yaw;
        double turn = ((wanted - petYaw) % 360 + 540) % 360 - 180;
        petYaw += turn * (1 - Math.exp(-delta * 8));
        return walking;
    }

    /** Von Modell-Einheiten (1/16 Block) in die Welt, gemessen von der Kamera aus. */
    private static Cosmetics.Sink into(List<Face> faces, Vec3 origin, int light) {
        return (p, nx, ny, nz, rgb, glow) -> {
            float[] q = new float[12];
            for (int i = 0; i < 12; i += 3) {
                q[i] = (float) (p[i] / 16.0 + origin.x);
                q[i + 1] = (float) (p[i + 1] / 16.0 + origin.y);
                q[i + 2] = (float) (p[i + 2] / 16.0 + origin.z);
            }
            faces.add(new Face(q, nx, ny, nz, rgb, glow ? BRIGHT : light));
        };
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose matrix, float x, float y, float z, int rgb,
                               float u, float v, int light, float nx, float ny, float nz) {
        // Alles in einem Aufruf, so wie Minecraft seine Figuren zeichnet. Das passt in jeder Version.
        Vector3f at = matrix.pose().transformPosition(x, y, z, new Vector3f());
        Vector3f normal = matrix.transformNormal(nx, ny, nz, new Vector3f());
        buffer.addVertex(at.x, at.y, at.z, 0xFF000000 | rgb, u, v, OverlayTexture.NO_OVERLAY, light,
                normal.x, normal.y, normal.z);
    }

    /** Ein Namensschild, das sich zur Kamera dreht. Mit logo steht links davon das TryCore-Zeichen. */
    private static void tag(LevelRenderContext context, PoseStack pose, CameraRenderState camera, Vec3 offset,
                            Component name, int color, double scale, boolean logo) {
        Font font = Minecraft.getInstance().font;
        FormattedCharSequence text = name.getVisualOrderText();
        float width = font.width(text);
        pose.pushPose();
        pose.translate(offset.x, offset.y, offset.z);
        pose.last().rotate(camera.orientation);
        pose.scale((float) scale, (float) -scale, (float) scale);
        context.submitNodeCollector().submitText(pose, -width / 2, 0, text, false, Font.DisplayMode.NORMAL, BRIGHT,
                color, 0x60000000, 0);
        if (logo) {
            // Höhe wie die Schrift, Farbe wie in den Einstellungen (etwas aufgehellt, damit man sie gut sieht)
            int tint = Extras.mix(0xFF000000 | TryCore.settings.accent, 0xFFFFFFFF, .18f);
            float right = -width / 2 - 3, left = right - 20, top = -2, bottom = 9.5f;
            icon(context, pose, LOGO_C, left, top, right, bottom, 0, tint);
            icon(context, pose, LOGO_W, left, top, right, bottom, .1f, 0xFFFFFF);
        }
        pose.popPose();
    }

    private static void icon(LevelRenderContext context, PoseStack pose, Identifier image, float left, float top,
                             float right, float bottom, float depth, int color) {
        context.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.entityCutout(image), (matrix, buffer) -> {
            // Von beiden Seiten, weil das gespiegelte Schild die Drehrichtung umkehrt
            float[][] corners = {{left, top, 0, 0}, {left, bottom, 0, 1}, {right, bottom, 1, 1}, {right, top, 1, 0}};
            for (int k = 0; k < 4; k++) {
                float[] c = corners[k];
                vertex(buffer, matrix, c[0], c[1], depth, color, c[2], c[3], BRIGHT, 0, -1, 0);
            }
            for (int k = 3; k >= 0; k--) {
                float[] c = corners[k];
                vertex(buffer, matrix, c[0], c[1], depth, color, c[2], c[3], BRIGHT, 0, -1, 0);
            }
        });
    }
}
