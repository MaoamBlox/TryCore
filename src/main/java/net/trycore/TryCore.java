package net.trycore;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.Optional;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.lang.reflect.Field;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.registries.BuiltInRegistries;

public class TryCore implements ClientModInitializer {
    public static Config config;

    @Override
    public void onInitializeClient() {
        // Zuerst die Sicherung: holt fehlende Einstellungen zurück, bevor sie geladen werden
        Backup.start(FabricLoader.getInstance().getConfigDir(), Backup.FOLDER, java.time.LocalDate.now());
        config = Config.load();

        // Eigene Überschrift "TryCore" in der Tastenbelegung
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("trycore", "trycore"));

        KeyMapping open = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.trycore.messages", Keys.code("KEY_G"), category));

        Watch.keys(category);
        Fights.register();
        settings = Settings.load();
        // Tastencodes sind ab 26.3 andere: Schnellbefehl-Tasten aus der anderen Version leeren
        if (settings.sdlKeys != Keys.SDL) {
            settings.commands.forEach(command -> command.key = -1);
            settings.sdlKeys = Keys.SDL;
            settings.save();
        }
        // 162 ist auf deutschen Tastaturen die Taste < neben Y
        menuKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.trycore.settings", Keys.ANGLE, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (menuKey.consumeClick()) {
                if (currentScreen() == null) openScreen(new SettingsScreen());
            }
            if (onTryCity()) Prices.refreshIfNeeded();
            while (open.consumeClick()) {
                if (currentScreen() == null) openScreen(new MessengerScreen());
            }
        });

        // Nur Systemnachrichten, keine signierten Spielerchats (Schutz vor Fake-PNs)
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay) return true;
            String plain = message.getString().replaceAll("§.", "");
            msgName = null;
            msgOwn = false;
            if (onTryCity() && Extras.hidden(plain)) return false;
            boolean msg = onTryCity() && readServerMsg(plain);
            if (msg && !msgOwn && Extras.isIgnored(msgName)) return false;
            Extras.chat(plain, msg);
            if (msg && !msgOwn) Away.message(msgName, plain);
            if (onTryCity() && TPA_TO_ME.matcher(plain).find()) Away.request(plain);
            // Ton bei neuer MSG oder TPA-Anfrage
            if (settings.msgSound && onTryCity() && ((msg && !msgOwn) || TPA_TO_ME.matcher(plain).find())) {
                LocalPlayer me = Minecraft.getInstance().player;
                if (me != null) playTone(me);
            }
            if (!msg) Messages.handle(plain);
            // TPAs und private Nachrichten kommen in den extra Chat statt in den normalen
            if (settings.chatSplit && onTryCity() && (msg || isPrivate(plain) || !actions(message).isEmpty())) {
                addPrivate(message);
                return false;
            }
            return true;
        });
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> {
            String plain = message.getString().replaceAll("§.", "");
            if (onTryCity() && Extras.hidden(plain)) return false;
            Extras.chat(plain, false);
            return true;
        });
        PURPLE = Extras.accent();
        ClientTickEvents.END_CLIENT_TICK.register(Extras::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Today::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Away::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Sold::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Watch::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Fights::tick);
        ClientSendMessageEvents.ALLOW_COMMAND.register(Away::allowCommand);
        ClientTickEvents.END_CLIENT_TICK.register(client -> PURPLE = Extras.accent());
        Compat.crosshair(graphics -> {
            Minecraft client = Minecraft.getInstance();
            if (!settings.crosshair || !client.options.getCameraType().isFirstPerson()) return false;
            // Größe in echten Bildschirmpixeln, unabhängig von der GUI-Skalierung
            Extras.crosshair(graphics, client.getWindow().getGuiScaledWidth() / 2f,
                    client.getWindow().getGuiScaledHeight() / 2f,
                    settings.crossSize / (float) client.getWindow().getGuiScale());
            return true;
        });
        ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) ->
                overlay || !settings.chatTimes ? message
                        : Component.literal("§8[" + clockNow() + "] §r").append(message));

        // Merkt sich nur das Item unter der Maus, gezeichnet wird das Fenster unten
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> hovered = stack);

        ClientTickEvents.END_CLIENT_TICK.register(TryCore::alarmTick);
        CosmeticsRender.register();
        ClientTickEvents.END_CLIENT_TICK.register(TryCore::introTick);
        Compat.hud(Identifier.fromNamespaceAndPath("trycore", "hud"),
                graphics -> {
                    drawHud(graphics);
                    Extras.hud(graphics);
                    Away.hud(graphics);
                    Watch.hud(graphics);
                    drawIntro(graphics);
                    // Beim Verschieben zeichnet das Menü den Chat selbst
                    if (!(currentScreen() instanceof ChatMoveScreen)) drawPrivateChat(graphics, false);
                });

        // Drop-Schutz und Totem-Sperre: Tasten abfangen, bevor Minecraft sie verarbeitet
        ClientTickEvents.START_CLIENT_TICK.register(TryCore::guardKeys);

        // Totem-Pop Effekte
        ClientTickEvents.END_CLIENT_TICK.register(TryCore::popTick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Runnable action = pending;
            pending = null;
            if (action != null) action.run();
        });

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof AbstractContainerScreen<?> inventory) {
                guardInventory(inventory);
                Calc.attach(inventory);
            }
            if (screen instanceof ChatScreen) {
                ScreenMouseEvents.allowMouseClick(screen).register((s, event) ->
                        !(event.button() == Keys.LEFT && clickPrivate(event.x(), event.y())));
            }
            Compat.beforeExtract(screen, () -> hovered = null);
            Compat.afterExtract(screen, (s, graphics, mouseX, mouseY) -> {
                // Vorschau im Pop-Menü
                if (s instanceof PopScreen popScreen) {
                    popScreen.drawExtras(graphics, mouseX, mouseY);
                    return;
                }
                if (s instanceof ChatMoveScreen chatMove) {
                    chatMove.draw(graphics, mouseX, mouseY);
                    return;
                }
                if (s instanceof TotemMoveScreen totemMove) {
                    totemMove.draw(graphics, mouseX, mouseY);
                    return;
                }
                if (s instanceof EffectMoveScreen effectMove) {
                    effectMove.draw(graphics, mouseX, mouseY);
                    return;
                }
                if (s instanceof Extras.SalesMoveScreen salesMove) {
                    salesMove.draw(graphics, mouseX, mouseY);
                    return;
                }
                if (s instanceof Watch.MoveScreen watchMove) {
                    watchMove.draw(graphics, mouseX, mouseY);
                    return;
                }
                if (s instanceof Watch.KeyScreen watchKeys) {
                    watchKeys.draw(graphics);
                    return;
                }
                if (s instanceof Calc.CalcScreen calculator) {
                    calculator.draw(graphics, mouseX, mouseY);
                    return;
                }
                // TryCore-Menü
                if (s instanceof SettingsScreen menu) {
                    menu.drawMenu(graphics, mouseX, mouseY);
                    return;
                }
                if (s instanceof MoveScreen move) {
                    Prices.Price sample = Prices.get("minecraft:diamond");
                    if (sample == null) sample = new Prices.Price(40, 40);
                    drawPanel(graphics, s.width, s.height, mouseX, t("Vorschau: zieh mich", "Preview: drag me"),
                            "minecraft:diamond", sample, Prices.history("minecraft:diamond"));
                    drag(move, mouseX, mouseY);
                    return;
                }
                if (s instanceof AbstractContainerScreen<?> values) drawValues(graphics, values);
                if (!settings.enabled || settings.pvpMode) return;
                if (hovered == null || hovered.isEmpty() || !onTryCity()) return;
                // Nur Inventar und Kisten, keine Duell- oder Server-Menüs
                if (!(s instanceof AbstractContainerScreen<?> container)) return;
                if (isMenuButton(hovered, container.getMenu().slots.size(), s.height, mouseY)) return;
                String menu = s.getTitle().getString().toLowerCase(Locale.ROOT);
                if (menu.contains("duell") || menu.contains("duel")) return;
                String id = BuiltInRegistries.ITEM.getKey(hovered.getItem()).toString();
                Prices.Price price = Prices.get(id);
                if (price == null) return;
                drawPanel(graphics, s.width, s.height, mouseX, hovered.getHoverName().getString(),
                        id, price, Prices.history(id));
            });
        });
    }

    private static final long TOTEM_LOCK_MS = 3000;
    private static final long DOUBLE_DROP_MS = 1500;
    private static long totemSince = -1;
    private static String armedItem;
    private static long armedAt;
    private static boolean dropReleased;

    /** Jeden Tick: Totem-Zeit merken und im Spiel F bzw. Q abfangen. */
    private static void guardKeys(Minecraft client) {
        LocalPlayer player = client.player;
        updateTotem(player);
        if (player == null) return;
        if (!held(client.options.keyDrop)) dropReleased = true;
        if (currentScreen() != null || player.isSpectator()) return;

        if (totemLocked()) {
            while (client.options.keySwapOffhand.consumeClick()) totemMessage(player);
        }
        ItemStack hand = player.getMainHandItem();
        if (!needsDoubleDrop(hand)) return;
        while (client.options.keyDrop.consumeClick()) {
            if (confirmDrop(player, hand)) Keys.drop(client, player);
            // Item kann nach dem Droppen weg oder ein anderes sein
            hand = player.getMainHandItem();
            if (!needsDoubleDrop(hand)) break;
        }
    }

    /** Dasselbe im Inventar und in Kisten. */
    private static void guardInventory(AbstractContainerScreen<?> screen) {
        ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> {
            Minecraft client = Minecraft.getInstance();
            LocalPlayer player = client.player;
            if (player == null) return true;
            updateTotem(player);
            if (!held(client.options.keyDrop)) dropReleased = true;
            Slot slot = hoveredSlot(screen);
            boolean drop = client.options.keyDrop.matches(event);
            if (totemLocked()) {
                boolean hotbar = false;
                for (KeyMapping key : client.options.keyHotbarSlots) hotbar |= key.matches(event);
                if (client.options.keySwapOffhand.matches(event)
                        || ((drop || hotbar) && isOffhand(player, slot))) {
                    totemMessage(player);
                    return false;
                }
            }
            if (drop && slot != null && screen.getMenu().getCarried().isEmpty()
                    && needsDoubleDrop(slot.getItem())) {
                return confirmDrop(player, slot.getItem());
            }
            return true;
        });
        ScreenMouseEvents.allowMouseClick(screen).register((s, event) ->
                allowMouse(screen, client -> client.options.keySwapOffhand.matchesMouse(event)));
        ScreenMouseEvents.allowMouseRelease(screen).register((s, event) ->
                allowMouse(screen, client -> client.options.keySwapOffhand.matchesMouse(event)));
    }

    /** Maus darf das gesperrte Totem in der Off-Hand nicht anfassen. */
    private static boolean allowMouse(AbstractContainerScreen<?> screen, Predicate<Minecraft> isSwap) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null) return true;
        updateTotem(player);
        if (totemLocked() && (isSwap.test(client) || isOffhand(player, hoveredSlot(screen)))) {
            totemMessage(player);
            return false;
        }
        return true;
    }

    private static void updateTotem(LocalPlayer player) {
        if (player == null || !player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            totemSince = -1;
        } else if (totemSince < 0) {
            totemSince = System.currentTimeMillis();
        }
    }

    private static boolean totemLocked() {
        return settings.totemLock && totemSince >= 0
                && System.currentTimeMillis() - totemSince < TOTEM_LOCK_MS;
    }

    private static void totemMessage(LocalPlayer player) {
        long left = TOTEM_LOCK_MS - (System.currentTimeMillis() - totemSince);
        player.sendOverlayMessage(Component.literal(
                t("§6Totem gesperrt: noch ", "§6Totem locked: ") + Math.max(1, (left + 999) / 1000) + " s"));
    }

    private static boolean isOffhand(LocalPlayer player, Slot slot) {
        return slot != null && slot.getItem() == player.getOffhandItem();
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static boolean needsDoubleDrop(ItemStack stack) {
        return settings.dropGuardOn && !stack.isEmpty() && settings.doubleDrop.containsKey(itemId(stack));
    }

    /** true beim zweiten Drücken; dazwischen muss die Taste losgelassen werden. */
    private static boolean confirmDrop(LocalPlayer player, ItemStack stack) {
        long now = System.currentTimeMillis();
        String id = itemId(stack);
        if (id.equals(armedItem) && now - armedAt < DOUBLE_DROP_MS) {
            // Gedrückt halten zählt nicht als zweites Mal
            if (!dropReleased) return false;
            armedItem = null;
            return true;
        }
        armedItem = id;
        armedAt = now;
        dropReleased = false;
        player.sendOverlayMessage(Component.literal(t("§eNochmal drücken zum Droppen", "§ePress again to drop")));
        return false;
    }

    /** Ist die Taste gerade wirklich gedrückt? (geht auch im Inventar) */
    private static boolean held(KeyMapping mapping) {
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
        return Keys.down(key);
    }

    /** Das Feld ist in Minecraft geschützt, deshalb per Reflection. */
    private static Slot hoveredSlot(AbstractContainerScreen<?> screen) {
        try {
            Field field = AbstractContainerScreen.class.getDeclaredField("hoveredSlot");
            field.setAccessible(true);
            return (Slot) field.get(screen);
        } catch (ReflectiveOperationException e) {
            System.err.println("[TryCore] hoveredSlot nicht gefunden: " + e.getMessage());
            return null;
        }
    }

    // ---------- Totem-Pop Effekte ----------

    private static boolean soundListening;
    private static final List<Vec3> pops = new ArrayList<>();

    /** Körperteile als Kästen: x1, y1, z1, x2, y2, z2 (in Blöcken, ab den Füßen). */
    private static final double[][] FIGURE = {
            {-0.25, 1.40, -0.25, 0.25, 1.90, 0.25},    // Kopf
            {-0.25, 0.70, -0.125, 0.25, 1.40, 0.125},  // Körper
            {-0.50, 0.70, -0.125, -0.25, 1.40, 0.125}, // Arme
            {0.25, 0.70, -0.125, 0.50, 1.40, 0.125},
            {-0.25, 0.00, -0.125, 0.00, 0.70, 0.125},  // Beine
            {0.00, 0.00, -0.125, 0.25, 0.70, 0.125}};
    // Ecke: Bit 0 = x2, Bit 1 = y2, Bit 2 = z2
    private static final int[][] FACES = {
            {0, 1, 3, 2}, {4, 6, 7, 5}, {0, 2, 6, 4}, {1, 5, 7, 3}, {0, 4, 5, 1}, {2, 3, 7, 6}};
    private static final int[][] EDGES = {
            {0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    private static void popTick(Minecraft client) {
        // Ein Totem-Pop wird am Totem-Geräusch erkannt, das Minecraft an dem Spieler abspielt
        if (!soundListening) {
            soundListening = true;
            Compat.onSound(client.getSoundManager(), sound -> {
                if (sound.getIdentifier().equals(SoundEvents.TOTEM_USE.location())) {
                    pops.add(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
                }
            });
        }
        ringTick(client);
        if (pops.isEmpty()) return;
        List<Vec3> todo = new ArrayList<>(pops);
        pops.clear();
        if (client.level == null || client.player == null) return;
        for (Vec3 pos : todo) {
            Player popped = null;
            double best = 9; // höchstens 3 Blöcke entfernt
            for (Player player : client.level.players()) {
                double distance = player.position().distanceToSqr(pos);
                if (distance < best) {
                    best = distance;
                    popped = player;
                }
            }
            if (popped != null) Fights.pop(client, popped);
            if (popped != null && popped != client.player && settings.ringMode != 0 && ringAllowed(popped)) {
                addRing(popped.position());
            }
            if (popped == null || (popped == client.player && !settings.popSelf)) continue;
            if (settings.popChams) spawnChams(client, popped.position(), popped.yBodyRot);
        }
    }

    // ---------- Kreis ----------

    private static final long RING_PAUSE_MS = 2000;
    private static final Map<java.util.UUID, Long> lastRing = new HashMap<>();

    /** Poppt dieselbe Person innerhalb von 2 Sekunden öfter, gibt es den Kreis nur einmal. */
    private static boolean ringAllowed(Player player) {
        long now = System.currentTimeMillis();
        lastRing.values().removeIf(time -> now - time >= RING_PAUSE_MS);
        return lastRing.putIfAbsent(player.getUUID(), now) == null;
    }

    private record Ring(Vec3 center, long start, int style) {}

    private static final List<Ring> rings = new ArrayList<>();

    private static void addRing(Vec3 center) {
        rings.add(new Ring(center, System.currentTimeMillis(), settings.ringStyle()));
    }

    /** Zeichnet die Kreise, die gerade laufen. */
    private static void ringTick(Minecraft client) {
        if (client.level == null || client.player == null) {
            rings.clear();
            return;
        }
        if (rings.isEmpty()) return;
        long now = System.currentTimeMillis();
        double duration = settings.ringSeconds * 1000;
        rings.removeIf(ring -> now - ring.start() >= duration);
        try (var ignored = client.collectPerTickGizmos()) {
            for (Ring ring : rings) {
                double age = (now - ring.start()) / 1000.0;
                double progress = Math.max(0.05, (now - ring.start()) / duration);
                ringInWorld(ring.center().add(0, 0.15, 0), ring.style(), ringRadius(progress, settings.ringSize),
                        ringFade(progress), age);
            }
        }
    }

    private static double ringRadius(double progress, double size) {
        return size * (1 - Math.pow(1 - progress, 3));
    }

    private static float ringFade(double progress) {
        return (float) Math.min(1, (1 - progress) * 1.6);
    }

    private static void ringInWorld(Vec3 center, int style, double radius, float fade, double time) {
        int color = settings.ringColors[style];
        RingShapes.draw(style, time, (ax, ay, bx, by, cx, cy, dx, dy, alpha, white) -> {
            int a = (int) (255 * alpha * fade);
            if (a <= 2) return;
            int argb = withAlpha(Extras.mix(0xFF000000 | color, 0xFFFFFFFF, white), a);
            // hellere Teile minimal höher, damit nichts flackert
            double y = white * 0.004;
            Vec3 one = center.add(ax * radius, y, ay * radius), two = center.add(bx * radius, y, by * radius);
            Vec3 three = center.add(cx * radius, y, cy * radius), four = center.add(dx * radius, y, dy * radius);
            Gizmos.rect(one, two, three, four, GizmoStyle.fill(argb));
            Gizmos.rect(four, three, two, one, GizmoStyle.fill(argb));
        });
    }

    /** Für das Mixin: soll dieser Spieler seine Totems hochhalten? */
    public static boolean highTotems(int entityId) {
        LocalPlayer player = Minecraft.getInstance().player;
        return settings != null && settings.highTotems && player != null && player.getId() != entityId;
    }

    public static final int KEEP = -1, HIDE = -2;

    /**
     * Für das Mixin: Farbe für ein normales Totem-Partikel. KEEP = so lassen, HIDE = weglassen
     * (Regler "Menge"). Gilt für jeden Pop, auch den eigenen.
     */
    public static int totemColor() {
        if (settings == null || !settings.popParticles || !settings.popOwnColors) return KEEP;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (random.nextInt(100) >= settings.popAmount) return HIDE;
        return (random.nextBoolean() ? settings.popColor1 : settings.popColor2) & 0xFFFFFF;
    }

    /** Stehende Kasten-Figur an der Stelle des Pops. Sie ist hinter Wänden nicht zu sehen. */
    private static void spawnChams(Minecraft client, Vec3 pos, float yaw) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        int time = (int) (settings.popSeconds * 1000);
        int fill = withAlpha(settings.popFill, settings.popOpacity * 255 / 100);
        int line = withAlpha(settings.popOutline, 255);
        try (var ignored = client.collectPerTickGizmos()) {
            for (double[] box : FIGURE) {
                Vec3[] c = new Vec3[8];
                for (int i = 0; i < 8; i++) {
                    double x = box[(i & 1) != 0 ? 3 : 0];
                    double y = box[(i & 2) != 0 ? 4 : 1];
                    double z = box[(i & 4) != 0 ? 5 : 2];
                    c[i] = new Vec3(pos.x - cos * x - sin * z, pos.y + y, pos.z - sin * x + cos * z);
                }
                if (settings.popLook != 1) {
                    for (int[] f : FACES) {
                        // beide Seiten, damit die Fläche von überall sichtbar ist
                        Gizmos.rect(c[f[0]], c[f[1]], c[f[2]], c[f[3]], GizmoStyle.fill(fill))
                                .persistForMillis(time).fadeOut();
                        Gizmos.rect(c[f[3]], c[f[2]], c[f[1]], c[f[0]], GizmoStyle.fill(fill))
                                .persistForMillis(time).fadeOut();
                    }
                }
                if (settings.popLook != 0) {
                    for (int[] e : EDGES) {
                        Gizmos.line(c[e[0]], c[e[1]], line, settings.popWidth)
                                .persistForMillis(time).fadeOut();
                    }
                }
            }
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0xFFFFFF);
    }


    /** Eigenes Fenster für die Pop-Effekte, selbst gezeichnet. Alle Maße in 592 x 303. */
    private static class PopScreen extends Screen {
        private static final int PW = 592, PH = 303;
        private static int PANEL = 0xF5110D18, BOX = 0xFF1B1526, EDGE = 0xFF5A2A78,
                PURPLE_DARK = 0xFF7A2FA8, PINK = 0xFFD455EA;
        private static final int GREEN_ON = 0xFF35C46A, TEXT = 0xFFD8D3E0;

        private float angle = 30;
        private boolean turning = true;
        private long playAt = -1;
        private long lastFrame;
        private boolean wasDown = true;   // der Klick, der das Menü geöffnet hat, zählt nicht
        boolean down, clicked;
        double mx, my, lastTurnX = -1;
        private String dragging;          // welcher Regler gezogen wird
        private int editing = -1;         // welches Farbfeld getippt wird
        private String typed = "";
        private int picking = -1;         // für welche Farbe die Farbauswahl offen ist
        private float hue, sat, val;
        private int picked = -1;          // letzte Farbe, zu der Farbton und Sättigung passen
        private boolean pickerClick;
        private static final int PICK_X = 98, PICK_W = 228, PICK_H = 152;
        private static final int[] PRESETS = {0xFF3B3B, 0xFF9A1F, 0xFFD000, 0x35E04A, 0x7DF0C5,
                0x2FC8FF, 0x3A55FF, 0x9B4DFF, 0xDB00B7, 0xFFFFFF, 0x101010};

        PopScreen() {
            super(Component.literal(t("TryCore Pop-Effekte", "TryCore Pop Effects")));
        }

        private static final int[] HEX_KEYS = java.util.stream.Stream.of(
                "KEY_0", "KEY_1", "KEY_2", "KEY_3", "KEY_4",
                "KEY_5", "KEY_6", "KEY_7", "KEY_8", "KEY_9",
                "KEY_A", "KEY_B", "KEY_C", "KEY_D", "KEY_E",
                "KEY_F", "KEY_NUMPAD0", "KEY_NUMPAD1", "KEY_NUMPAD2", "KEY_NUMPAD3",
                "KEY_NUMPAD4", "KEY_NUMPAD5", "KEY_NUMPAD6", "KEY_NUMPAD7", "KEY_NUMPAD8",
                "KEY_NUMPAD9")
                .mapToInt(Keys::code).toArray();

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (editing < 0) {
                if (picking >= 0 && InputConstants.getKey(event).getValue() == Keys.ESCAPE) {          // Esc schließt nur die Farbauswahl
                    picking = -1;
                    return true;
                }
                return super.keyPressed(event);
            }
            int key = InputConstants.getKey(event).getValue();
            if (key == Keys.ESCAPE || key == Keys.RETURN
                    || key == Keys.NUMPAD_ENTER) {          // Esc oder Enter
                editing = -1;
            } else if (key == Keys.BACKSPACE && !typed.isEmpty()) {           // Löschen
                typed = typed.substring(0, typed.length() - 1);
            } else {
                char c = 0;
                for (int i = 0; i < HEX_KEYS.length; i++) {
                    if (key == HEX_KEYS[i]) c = "0123456789ABCDEF0123456789".charAt(i);
                }
                if (c != 0 && typed.length() < 6) typed += c;
                if (typed.length() == 6) {
                    setColor(editing, Integer.parseInt(typed, 16));
                    settings.save();
                    editing = -1;
                }
            }
            return true;
        }

        private int color(int i) {
            if (i == 4) return settings.ringColors[settings.ringStyle()];
            if (i == 5) return settings.outlineColor;
            if (i == 6) return settings.crossColor;
            if (i == 7) return settings.accent;
            return i == 0 ? settings.popColor1 : i == 1 ? settings.popColor2
                    : i == 2 ? settings.popFill : settings.popOutline;
        }

        private void setColor(int i, int value) {
            if (i == 4) settings.ringColors[settings.ringStyle()] = value;
            else if (i == 5) settings.outlineColor = value;
            else if (i == 6) settings.crossColor = value;
            else if (i == 7) settings.accent = value;
            else if (i == 0) settings.popColor1 = value;
            else if (i == 1) settings.popColor2 = value;
            else if (i == 2) settings.popFill = value;
            else settings.popOutline = value;
        }

        @Override
        public void removed() {
            settings.save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        void drawExtras(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            PINK = Extras.accent();
            PURPLE_DARK = Extras.mix(0xFF14121C, PINK, 0.65f);
            EDGE = Extras.mix(0xFF14121C, PINK, 0.42f);
            BOX = Extras.mix(0xFF12111A, PINK, 0.10f);
            PANEL = Extras.mix(0xF50A0A10, PINK, 0.05f);
            // Gewählte Fenstergröße, aber nie größer als der Bildschirm
            float scale = Math.min(settings.bookSize / 100f, Math.min((width - 8f) / PW, (height - 8f) / PH));
            float ox = (width - PW * scale) / 2, oy = (height - PH * scale) / 2;
            mx = (mouseX - ox) / scale;
            my = (mouseY - oy) / scale;
            down = Keys.leftMouse();
            clicked = down && !wasDown;
            wasDown = down;
            if (!down && dragging != null) {
                dragging = null;
                settings.save();
            }
            if (clicked) editing = -1;

            pickerClick = false;
            if (clicked && picking >= 0) {
                if (over(PICK_X, pickerY(), PICK_W, PICK_H)) {
                    pickerClick = true;
                    clicked = false;
                } else {
                    picking = -1;
                }
            }

            g.nextStratum();
            g.pose().pushMatrix();
            g.pose().translate(ox, oy);
            g.pose().scale(scale, scale);
            content(g);
            if (picking >= 0) {
                clicked = pickerClick;
                g.nextStratum();
                picker(g);
            }
            g.pose().popMatrix();
        }

        /** Inhalt des Fensters; "Kreis & Totems" zeichnet hier etwas anderes. */
        void content(GuiGraphicsExtractor g) {
            frame(g);
            particles(g);
            chams(g);
            preview(g);
        }

        void frame(GuiGraphicsExtractor g) {
            g.fill(0, 0, PW, PH, 0xFF08060C);
            box(g, 2, 2, PW - 4, PH - 4, PANEL, PURPLE_DARK);
            for (int cx : new int[]{0, PW - 12}) {
                for (int cy : new int[]{0, PH - 12}) {
                    g.fill(cx, cy == 0 ? 0 : PH - 4, cx + 12, cy == 0 ? 4 : PH, PINK);
                    g.fill(cx == 0 ? 0 : PW - 4, cy, cx == 0 ? 4 : PW, cy + 12, PINK);
                }
            }
            g.fill(338, 3, 339, PH - 3, PURPLE_DARK);
        }

        private void particles(GuiGraphicsExtractor g) {
            big(g, t("POP-PARTIKEL", "POP PARTICLES"), 12, 7);
            g.fill(8, 21, 332, 22, EDGE);
            totem(g, 12, 25);
            g.text(font, t("Pop-Partikel zeigen", "Show pop particles"), 34, 29, TEXT);
            if (toggle(g, 29, settings.popParticles)) {
                settings.popParticles = !settings.popParticles;
                settings.save();
            }
            g.text(font, t("Eigene Pop-Farben", "Own pop colours"), 12, 51, TEXT);
            if (toggle(g, 51, settings.popOwnColors)) {
                settings.popOwnColors = !settings.popOwnColors;
                settings.save();
            }
            colorRow(g, t("Farbe 1", "Colour 1"), 73, 0);
            colorRow(g, t("Farbe 2", "Colour 2"), 95, 1);
            g.text(font, t("Menge", "Amount"), 12, 118, TEXT);
            settings.popAmount = (int) slider(g, "amount", 118, 10, 100, 5, settings.popAmount);
            right(g, settings.popAmount + " %", 321, 118);
            g.fill(8, 135, 332, 136, PURPLE_DARK);
        }

        private void chams(GuiGraphicsExtractor g) {
            big(g, t("POP-CHAMS", "POP CHAMS"), 12, 141);
            g.fill(8, 155, 332, 156, EDGE);
            totem(g, 12, 159);
            g.text(font, t("Pop-Chams zeigen", "Show pop chams"), 34, 163, TEXT);
            if (toggle(g, 163, settings.popChams)) {
                settings.popChams = !settings.popChams;
                settings.save();
            }

            g.text(font, t("Aussehen", "Look"), 12, 185, TEXT);
            String[] looks = {t("Gefüllt", "Filled"), t("Umriss", "Outline"), t("Beides", "Both")};
            int[] xs = {192, 237, 282}, ws = {43, 43, 39};
            for (int i = 0; i < 3; i++) {
                if (button(g, looks[i], xs[i], 181, ws[i], settings.popLook == i, PINK)) {
                    settings.popLook = i;
                    settings.save();
                }
            }

            colorRow(g, t("Füllfarbe", "Fill colour"), 204, 2);
            g.text(font, t("Deckkraft", "Opacity"), 12, 224, TEXT);
            settings.popOpacity = (int) slider(g, "opacity", 224, 0, 100, 1, settings.popOpacity);
            right(g, settings.popOpacity + " %", 321, 224);
            colorRow(g, t("Umrissfarbe", "Outline colour"), 243, 3);
            g.text(font, t("Umrissdicke", "Outline width"), 12, 263, TEXT);
            settings.popWidth = (int) slider(g, "width", 263, 1, 5, 1, settings.popWidth);
            right(g, settings.popWidth + " px", 321, 263);
            g.text(font, t("Dauer", "Duration"), 12, 282, TEXT);
            settings.popSeconds = slider(g, "duration", 282, 0.2, 5, 0.1, settings.popSeconds);
            right(g, String.format(Locale.US, "%.1f s", settings.popSeconds), 321, 282);
        }

        private void preview(GuiGraphicsExtractor g) {
            big(g, t("LIVE-VORSCHAU", "LIVE PREVIEW"), 345, 6);
            int x = 346, y = 19, w = 238, h = 212;
            box(g, x - 1, y - 1, w + 2, h + 2, BOX, PINK);
            // Himmel mit Verlauf und Boden
            for (int i = 0; i < 134; i += 2) {
                float t = i / 134f;
                int color = 0xFF000000 | (int) (122 + 70 * t) << 16 | (int) (163 + 52 * t) << 8
                        | (int) (232 + 12 * t);
                g.fill(x, y + i, x + w, y + i + 2, color);
            }
            g.fill(x, 153, x + w, 204, 0xFF66686C);
            g.fill(x, 204, x + w, y + h, 0xFF2A2730);

            long now = System.currentTimeMillis();
            float alpha = 1, progress = -1;
            if (playAt >= 0) {
                progress = (float) ((now - playAt) / (settings.popSeconds * 1000));
                if (progress >= 1) {
                    playAt = -1;
                    progress = -1;
                } else {
                    alpha = 1 - progress;
                }
            }

            // Ziehen dreht die Figur
            if (down && (lastTurnX >= 0 || (clicked && over(x, y, w, 204 - y)))) {
                if (lastTurnX >= 0) angle += (float) (mx - lastTurnX) * 2;
                lastTurnX = mx;
            } else {
                lastTurnX = -1;
                if (turning && lastFrame > 0) angle += Math.min(100, now - lastFrame) * 0.03f;
            }
            lastFrame = now;
            if (settings.popChams) figure(g, x + w / 2.0, 194, 76, alpha);
            if (settings.popParticles && progress >= 0) dots(g, x, y, w, progress, alpha);

            box(g, 350, 24, 40, 16, 0xE0121018, 0xFF2A2730);
            g.text(font, "● LIVE", 355, 28, GREEN_ON);
            String follows = t("in deinen Farben", "follows your colors");
            box(g, x + w - font.width(follows) - 14, 24, font.width(follows) + 10, 16, 0xE0121018, 0xFF2A2730);
            g.text(font, follows, x + w - font.width(follows) - 9, 28, TEXT);

            if (button(g, t("▶ Test", "▶ Play pop"), 351, 209, 62, true, GREEN_ON)) playAt = now;
            if (button(g, t("Drehen", "Turn"), 417, 209, 42, turning, PINK)) turning = !turning;
            g.text(font, t("Partikel", "Particles"), 477, 213, TEXT);
            if (button(g, t("An", "On"), 528, 209, 22, settings.popParticles, GREEN_ON)) {
                settings.popParticles = true;
                settings.save();
            }
            if (button(g, t("Aus", "Off"), 554, 209, 26, !settings.popParticles, GREEN_ON)) {
                settings.popParticles = false;
                settings.save();
            }

            g.text(font, t("Gleiche Figur wie im Spiel.", "Same box figure as in the game."), 346, 238, 0xFF9A93A6);
            g.text(font, t("Zum Drehen ziehen.", "Drag to turn."), 346, 248, 0xFF9A93A6);
            if (button(g, "Reset", 346, 263, 42, false, PINK)) {
                settings.resetPop();
                settings.save();
            }
            if (button(g, t("Zurück", "Back"), 394, 263, 38, false, PINK)) {
                later(() -> openScreen(new SettingsScreen()));
            }
            g.text(font, t("Auch beim eigenen Pop", "Show on my own pop"), 346, 286, TEXT);
            if (pill(g, 556, 283, settings.popSelf)) {
                settings.popSelf = !settings.popSelf;
                settings.save();
            }
        }

        void figure(GuiGraphicsExtractor g, double cx, double feet, double size, float alpha) {
            double sin = Math.sin(Math.toRadians(angle)), cos = Math.cos(Math.toRadians(angle));
            int fill = withAlpha(settings.popFill, (int) (settings.popOpacity * 2.55f * alpha));
            int lineColor = withAlpha(settings.popOutline, (int) (255 * alpha));
            for (double[] part : FIGURE) {
                double[][] p = new double[8][2];
                for (int i = 0; i < 8; i++) {
                    double px = part[(i & 1) != 0 ? 3 : 0];
                    double py = part[(i & 2) != 0 ? 4 : 1];
                    double pz = part[(i & 4) != 0 ? 5 : 2];
                    double depth = pz * cos - px * sin;
                    p[i][0] = cx + (px * cos + pz * sin) * size;
                    p[i][1] = feet - py * size + depth * size * 0.2;
                }
                if (settings.popLook != 1) {
                    for (int[] f : FACES) {
                        polygon(g, new double[][]{p[f[0]], p[f[1]], p[f[2]], p[f[3]]}, fill);
                    }
                }
                if (settings.popLook != 0) {
                    for (int[] e : EDGES) line(g, p[e[0]], p[e[1]], lineColor, settings.popWidth);
                }
            }
        }

        private void dots(GuiGraphicsExtractor g, int x, int y, int w, float progress, float alpha) {
            for (int i = 0; i < settings.popAmount; i++) {
                double a = i * 2.4, d = (0.2 + (i % 7) / 8.0) * (0.3 + progress);
                int px = (int) (x + w / 2.0 + Math.cos(a) * d * w * 0.4);
                int py = (int) (120 + Math.sin(a) * d * 75);
                if (px < x || px > x + w - 3 || py < y || py > 200) continue;
                int color = settings.popOwnColors
                        ? (i % 2 == 0 ? settings.popColor1 : settings.popColor2)
                        : (i % 2 == 0 ? 0x6FCB2D : 0xE8D23A);
                g.fill(px, py, px + 3, py + 3, withAlpha(color, (int) (255 * alpha)));
            }
        }

        // ---------- Bausteine ----------

        boolean over(int x, int y, int w, int h) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int edge) {
            g.fill(x + 1, y, x + w - 1, y + 1, edge);
            g.fill(x + 1, y + h - 1, x + w - 1, y + h, edge);
            g.fill(x, y + 1, x + 1, y + h - 1, edge);
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, edge);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        }

        void big(GuiGraphicsExtractor g, String text, int x, int y) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(1.3f, 1.3f);
            g.text(font, text, 0, 0, PINK);
            g.pose().popMatrix();
        }

        void right(GuiGraphicsExtractor g, String text, int x, int y) {
            g.text(font, text, x - font.width(text), y, TEXT);
        }

        private void totem(GuiGraphicsExtractor g, int x, int y) {
            g.item(new ItemStack(Items.TOTEM_OF_UNDYING), x, y);
        }

        boolean button(GuiGraphicsExtractor g, String label, int x, int y, int w,
                               boolean active, int accent) {
            boolean hover = over(x, y, w, 17);
            box(g, x, y, w, 17, hover ? 0xFF2C2240 : BOX, active ? accent : EDGE);
            g.text(font, label, x + (w - font.width(label)) / 2, y + 5, active ? accent : TEXT);
            return clicked && hover;
        }

        /** Runder Schiebeschalter, gibt true beim Anklicken zurück. */
        boolean pill(GuiGraphicsExtractor g, int x, int y, boolean on) {
            pillShape(g, x, y, on);
            return clicked && over(x, y, 28, 14);
        }

        static void pillShape(GuiGraphicsExtractor g, int x, int y, boolean on) {
            int color = on ? GREEN_ON : 0xFF3A3448;
            g.fill(x + 3, y, x + 25, y + 14, color);
            g.fill(x + 1, y + 1, x + 27, y + 13, color);
            g.fill(x, y + 3, x + 28, y + 11, color);
            knob(g, on ? x + 21 : x + 7, y + 7);
        }

        private boolean toggle(GuiGraphicsExtractor g, int textY, boolean on) {
            right(g, on ? t("AN", "ON") : t("AUS", "OFF"), 284, textY);
            boolean hit = pill(g, 293, textY - 3, on);
            return hit;
        }

        private static void knob(GuiGraphicsExtractor g, int cx, int cy) {
            g.fill(cx - 3, cy - 5, cx + 3, cy + 5, 0xFFF4F4F4);
            g.fill(cx - 5, cy - 3, cx + 5, cy + 3, 0xFFF4F4F4);
            g.fill(cx - 4, cy - 4, cx + 4, cy + 4, 0xFFF4F4F4);
        }

        double slider(GuiGraphicsExtractor g, String name, int textY, double min, double max,
                              double step, double value) {
            int x = 193, w = 72, y = textY + 2;
            if (clicked && over(x - 5, y - 5, w + 10, 13)) dragging = name;
            if (name.equals(dragging)) {
                double part = Math.max(0, Math.min(1, (mx - x) / w));
                value = Math.round((min + part * (max - min)) / step) * step;
            }
            int knobX = x + (int) (Math.max(0, Math.min(1, (value - min) / (max - min))) * w);
            g.fill(x, y, x + w, y + 4, 0xFF3A3448);
            g.fill(x, y, knobX, y + 4, GREEN_ON);
            knob(g, knobX, y + 2);
            g.fill(knobX - 2, y, knobX + 2, y + 4, GREEN_ON);
            return value;
        }

        void colorRow(GuiGraphicsExtractor g, String label, int textY, int index) {
            g.text(font, label, 12, textY + 1, TEXT);
            g.fill(226, textY - 2, 239, textY + 11, withAlpha(color(index), 255));
            box(g, 242, textY - 4, 80, 17, BOX, picking == index ? PINK : EDGE);
            String value = String.format("#%06X", color(index) & 0xFFFFFF);
            g.text(font, value, 282 - font.width(value) / 2, textY + 1, TEXT);
            if (clicked && over(226, textY - 4, 96, 17)) {
                picking = index;
                picked = -1;
            }
        }

        // ---------- Farbauswahl ----------

        /** Oben stehende Farben bekommen die Auswahl darunter, untere darüber. */
        private int pickerY() {
            return picking == 7 ? 58 : picking == 4 ? 36 : picking == 5 ? 68 : picking == 6 ? 148 : picking < 2 ? 116 : 42;
        }

        private void picker(GuiGraphicsExtractor g) {
            int y = pickerY(), svX = PICK_X + 8, svY = y + 8, svW = 150, svH = 99;
            int hueX = svX + svW + 8, hueW = 14;
            box(g, PICK_X, y, PICK_W, PICK_H, 0xFF140F1C, PINK);

            if ((color(picking) & 0xFFFFFF) != picked) readColor(color(picking));
            if (clicked && over(svX, svY, svW, svH)) dragging = "pickSV";
            if (clicked && over(hueX - 2, svY, hueW + 4, svH)) dragging = "pickHue";
            if ("pickSV".equals(dragging)) {
                sat = (float) Math.max(0, Math.min(1, (mx - svX) / svW));
                val = 1 - (float) Math.max(0, Math.min(1, (my - svY) / svH));
                apply();
            } else if ("pickHue".equals(dragging)) {
                hue = (float) Math.max(0, Math.min(0.999, (my - svY) / svH));
                apply();
            }

            // Fläche: nach rechts kräftiger, nach unten dunkler
            for (int px = 0; px < svW; px += 3) {
                for (int py = 0; py < svH; py += 3) {
                    g.fill(svX + px, svY + py, svX + px + 3, svY + py + 3,
                            0xFF000000 | hsv(hue, px / (float) (svW - 3), 1 - py / (float) (svH - 3)));
                }
            }
            for (int py = 0; py < svH; py += 3) {
                g.fill(hueX, svY + py, hueX + hueW, svY + py + 3, 0xFF000000 | hsv(py / (float) svH, 1, 1));
            }
            int cx = svX + Math.round(sat * (svW - 1)), cy = svY + Math.round((1 - val) * (svH - 1));
            box(g, cx - 4, cy - 4, 9, 9, 0xFF000000 | color(picking), 0xFFFFFFFF);
            int hy = svY + Math.round(hue * svH);
            g.fill(hueX - 2, hy - 1, hueX + hueW + 2, hy + 2, 0xFFFFFFFF);

            // Rechts: aktuelle Farbe und Fertig
            int rx = hueX + hueW + 8, rw = PICK_X + PICK_W - rx - 6;
            g.fill(rx, svY, rx + rw, svY + 34, 0xFF000000 | color(picking));
            if (button(g, "OK", rx, svY + svH - 17, rw, true, GREEN_ON)) {
                picking = -1;
                editing = -1;
                settings.save();
                return;
            }

            // Fertige Farben
            for (int i = 0; i < PRESETS.length; i++) {
                int sx = svX + i * 19;
                box(g, sx, y + 112, 16, 14, 0xFF000000 | PRESETS[i], EDGE);
                if (clicked && over(sx, y + 112, 16, 14)) {
                    setColor(picking, PRESETS[i]);
                    settings.save();
                }
            }

            // Farbcode zum selbst Eintippen
            boolean active = editing == picking;
            box(g, svX, y + 131, 80, 16, BOX, active ? PINK : EDGE);
            String value = active ? "#" + typed + "_" : String.format("#%06X", color(picking) & 0xFFFFFF);
            g.text(font, value, svX + 40 - font.width(value) / 2, y + 135, TEXT);
            g.text(font, t("Code eintippen", "Type a code"), svX + 88, y + 135, 0xFF9A93A6);
            if (clicked && over(svX, y + 131, 80, 16)) {
                editing = picking;
                typed = "";
            }
        }

        private void apply() {
            picked = hsv(hue, sat, val);
            setColor(picking, picked);
        }

        private void readColor(int rgb) {
            float r = (rgb >> 16 & 255) / 255f, gr = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
            float max = Math.max(r, Math.max(gr, b)), d = max - Math.min(r, Math.min(gr, b));
            val = max;
            sat = max == 0 ? 0 : d / max;
            hue = 0;
            if (d > 0) {
                float h = max == r ? (gr - b) / d : max == gr ? (b - r) / d + 2 : (r - gr) / d + 4;
                hue = (h / 6 + 1) % 1;
            }
            picked = rgb & 0xFFFFFF;
        }

        private static int hsv(float h, float s, float v) {
            float sector = (h % 1) * 6;
            int i = (int) sector;
            float f = sector - i, p = v * (1 - s), q = v * (1 - s * f), u = v * (1 - s * (1 - f));
            float r = i == 0 || i == 5 ? v : i == 1 ? q : i == 4 ? u : p;
            float gr = i == 1 || i == 2 ? v : i == 0 ? u : i == 3 ? q : p;
            float b = i == 3 || i == 4 ? v : i == 2 ? u : i == 5 ? q : p;
            return Math.round(r * 255) << 16 | Math.round(gr * 255) << 8 | Math.round(b * 255);
        }

        /** Füllt ein Viereck Zeile für Zeile. */
        static void polygon(GuiGraphicsExtractor g, double[][] p, int color) {
            double min = Math.min(Math.min(p[0][1], p[1][1]), Math.min(p[2][1], p[3][1]));
            double max = Math.max(Math.max(p[0][1], p[1][1]), Math.max(p[2][1], p[3][1]));
            for (int y = (int) Math.round(min); y < (int) Math.round(max); y++) {
                double from = Double.MAX_VALUE, to = -Double.MAX_VALUE, center = y + 0.5;
                for (int i = 0; i < 4; i++) {
                    double[] a = p[i], b = p[(i + 1) % 4];
                    if ((a[1] <= center) == (b[1] <= center)) continue;
                    double x = a[0] + (center - a[1]) / (b[1] - a[1]) * (b[0] - a[0]);
                    from = Math.min(from, x);
                    to = Math.max(to, x);
                }
                int x1 = (int) Math.round(from), x2 = (int) Math.round(to);
                if (to >= from && x2 > x1) g.fill(x1, y, x2, y + 1, color);
            }
        }

        private static void line(GuiGraphicsExtractor g, double[] a, double[] b, int color, int width) {
            int steps = (int) Math.max(1, Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])));
            for (int i = 0; i <= steps; i++) {
                int x = (int) Math.round(a[0] + (b[0] - a[0]) * i / steps);
                int y = (int) Math.round(a[1] + (b[1] - a[1]) * i / steps);
                g.fill(x, y, x + width, y + width, color);
            }
        }
    }

    /** Einstellungen für den Kreis und die hochgehaltenen Totems. */
    private static final class RingScreen extends PopScreen {
        private final long opened = System.currentTimeMillis();

        @Override
        void content(GuiGraphicsExtractor g) {
            frame(g);
            big(g, t("KREIS", "RING"), 12, 7);
            g.fill(8, 21, 332, 22, PopScreen.EDGE);

            g.text(font, t("Kreis anzeigen", "Show ring"), 12, 30, 0xFFD8D3E0);
            String[] modes = {t("Aus", "Off"), t("Bei Totem-Pop", "On totem pop")};
            int[] xs = {104, 149}, ws = {42, 100};
            for (int i = 0; i < 2; i++) {
                if (button(g, modes[i], xs[i], 26, ws[i], (settings.ringMode != 0) == (i == 1), Extras.accent())) {
                    settings.ringMode = i * 2;
                    settings.save();
                }
            }

            // Alle Ringe untereinander; der gewählte bekommt Größe, Dauer und Farbe darunter
            int chosen = settings.ringStyle();
            for (int i = 0; i < RingShapes.COLORS.length; i++) {
                int y = 45 + i * 18;
                boolean on = i == chosen;
                box(g, 12, y, 312, 16, on ? Extras.mix(PopScreen.BOX, PopScreen.PINK, 0.3f) : PopScreen.BOX,
                        on ? PopScreen.PINK : PopScreen.EDGE);
                g.text(font, t(RingShapes.DE[i], RingShapes.EN[i]), 20, y + 4, on ? 0xFFFFFFFF : 0xFFD8D3E0);
                if (on) g.text(font, "✔", 286, y + 4, 0xFF35C46A);
                g.fill(302, y + 3, 318, y + 13, 0xFF000000 | settings.ringColors[i]);
                if (clicked && over(12, y, 312, 16)) {
                    settings.ringStyle = i;
                    settings.save();
                }
            }

            colorRow(g, t("Farbe: ", "Colour: ") + t(RingShapes.DE[chosen], RingShapes.EN[chosen]), 196, 4);
            g.text(font, t("Größe", "Size"), 12, 217, 0xFFD8D3E0);
            settings.ringSize = slider(g, "ringSize", 217, 1, 10, 0.5, settings.ringSize);
            right(g, String.format(Locale.US, "%.1f", settings.ringSize), 321, 217);
            g.text(font, t("Dauer", "Duration"), 12, 236, 0xFFD8D3E0);
            settings.ringSeconds = slider(g, "ringSeconds", 236, 0.5, 5, 0.1, settings.ringSeconds);
            right(g, String.format(Locale.US, "%.1f s", settings.ringSeconds), 321, 236);
            if (button(g, t("▶ Im Spiel testen", "▶ Test in game"), 12, 254, 110, true, 0xFF35C46A)) {
                later(() -> {
                    LocalPlayer player = Minecraft.getInstance().player;
                    openScreen(null);
                    // Ein Stück vor dir, damit man ihn gut sieht
                    if (player != null) addRing(player.position().add(player.getLookAngle().multiply(4, 0, 4)));
                });
            }

            big(g, t("VORSCHAU", "PREVIEW"), 345, 7);
            g.fill(342, 21, 584, 22, PopScreen.EDGE);
            ringPreview(g, 346, 26, 234, 206, settings.ringStyle());

            g.text(font, t("Gegner hält Totems hoch", "Enemies hold totems high"), 346, 242, 0xFFD8D3E0);
            if (pill(g, 556, 239, settings.highTotems)) {
                settings.highTotems = !settings.highTotems;
                settings.save();
            }
            g.text(font, t("Nur bei dir zu sehen.", "Only you can see this."), 346, 256, 0xFF9A93A6);

            if (button(g, t("Zurück", "Back"), 12, 275, 50, false, Extras.accent())) {
                later(() -> openScreen(new SettingsScreen()));
            }
        }

        /** Der Ring kommt immer wieder aus der Mitte, wird größer und verblasst. */
        private void ringPreview(GuiGraphicsExtractor g, int x, int y, int w, int h, int style) {
            box(g, x - 1, y - 1, w + 2, h + 2, 0xFF17171F, PopScreen.PINK);
            long duration = (long) (settings.ringSeconds * 1000);
            long age = (System.currentTimeMillis() - opened) % (duration + 250);
            double centerX = x + w / 2.0, centerY = y + h / 2.0;
            int color = settings.ringColors[style];
            if (age < duration) {
                double progress = Math.max(0.05, age / (double) duration);
                double radius = ringRadius(progress, h * 0.37);
                float fade = ringFade(progress);
                // doppelt so fein zeichnen, damit dünne Linien nicht abreißen
                g.pose().pushMatrix();
                g.pose().scale(0.5f, 0.5f);
                RingShapes.draw(style, age / 1000.0, (ax, ay, bx, by, cx, cy, dx, dy, alpha, white) -> {
                    int a = (int) (255 * alpha * fade);
                    if (a <= 2) return;
                    double[][] p = {{ax, ay}, {bx, by}, {cx, cy}, {dx, dy}};
                    for (double[] point : p) {
                        point[0] = (centerX + point[0] * radius) * 2;
                        point[1] = (centerY + point[1] * radius) * 2;
                    }
                    polygon(g, p, withAlpha(Extras.mix(0xFF000000 | color, 0xFFFFFFFF, white), a));
                });
                g.pose().popMatrix();
            }
        }
    }

    /** Die eigene Farbe für Menü, Fenster und Animation. */
    private static final class MenuColorScreen extends PopScreen {
        @Override
        void content(GuiGraphicsExtractor g) {
            frame(g);
            big(g, t("DEINE FARBE", "YOUR COLOUR"), 12, 7);
            g.fill(8, 21, 332, 22, PopScreen.EDGE);
            colorRow(g, t("Farbe (Feld anklicken)", "Colour (click the field)"), 38, 7);
            g.text(font, t("Gilt für Menü, Fenster und", "Used for menu, windows and"), 12, 228, 0xFFD8D3E0);
            g.text(font, t("die Animation beim Joinen.", "the join animation."), 12, 240, 0xFFD8D3E0);
            if (button(g, t("Blau", "Blue"), 12, 275, 50, false, Extras.accent())) {
                settings.accent = 0x2E86FF;
                settings.save();
            }
            if (button(g, t("Zurück", "Back"), 68, 275, 50, false, Extras.accent())) {
                later(TryCore::openMenu);
            }
            if (button(g, t("Animation ansehen", "Play animation"), 124, 275, 120, false, Extras.accent())) {
                settings.save();
                later(() -> {
                    openScreen(null);
                    startIntro();
                });
            }
            SettingsScreen.logo(g, 385, 85, 1f);
        }
    }

    /** Block-Umriss und das selbst gemalte Fadenkreuz. */
    private static final class LookScreen extends PopScreen {
        private static final int GX = 366, GY = 40, CELL = 13;
        private Character painting;     // beim Ziehen: malen oder löschen

        @Override
        void content(GuiGraphicsExtractor g) {
            frame(g);
            big(g, t("BLOCK-UMRISS", "BLOCK OUTLINE"), 12, 7);
            g.fill(8, 21, 332, 22, PopScreen.EDGE);
            g.text(font, t("Eigener Umriss", "Own outline"), 12, 31, 0xFFD8D3E0);
            if (pill(g, 293, 28, settings.blockOutline)) {
                settings.blockOutline = !settings.blockOutline;
                settings.save();
            }
            colorRow(g, t("Farbe", "Colour"), 51, 5);
            g.text(font, t("Dicke", "Width"), 12, 73, 0xFFD8D3E0);
            settings.outlineWidth = (int) slider(g, "outline", 73, 1, 8, 1, settings.outlineWidth);
            right(g, settings.outlineWidth + " px", 321, 73);

            big(g, t("FADENKREUZ", "CROSSHAIR"), 12, 93);
            g.fill(8, 107, 332, 108, PopScreen.EDGE);
            g.text(font, t("Eigenes Fadenkreuz", "Own crosshair"), 12, 117, 0xFFD8D3E0);
            if (pill(g, 293, 114, settings.crosshair)) {
                settings.crosshair = !settings.crosshair;
                settings.save();
            }
            colorRow(g, t("Farbe", "Colour"), 137, 6);
            g.text(font, t("Größe", "Size"), 12, 159, 0xFFD8D3E0);
            settings.crossSize = (int) slider(g, "cross", 159, 1, 8, 1, settings.crossSize);
            right(g, settings.crossSize + " px", 321, 159);
            g.text(font, t("Schwarzer Rand", "Black border"), 12, 181, 0xFFD8D3E0);
            if (pill(g, 293, 178, settings.crossOutline)) {
                settings.crossOutline = !settings.crossOutline;
                settings.save();
            }
            g.text(font, t("Vorlagen:", "Presets:"), 12, 204, 0xFFD8D3E0);
            String[] names = {"Plus", t("Punkt", "Dot"), t("Kreis", "Circle"), "T", "X", t("Leer", "Empty")};
            for (int i = 0; i < names.length; i++) {
                if (button(g, names[i], 12 + i * 53, 216, 50, false, Extras.accent())) {
                    settings.crossPixels = Extras.preset(i);
                    settings.save();
                }
            }
            if (button(g, t("Zurück", "Back"), 12, 275, 50, false, Extras.accent())) {
                later(TryCore::openMenu);
            }

            // Malfeld
            big(g, t("SELBST MALEN", "PAINT IT"), 366, 7);
            g.text(font, t("Klicken und ziehen", "Click and drag"), 366, 26, 0xFF9A93A6);
            if (settings.crossPixels == null || settings.crossPixels.length() != Extras.GRID * Extras.GRID) {
                settings.crossPixels = Extras.preset(0);
            }
            char[] pixels = settings.crossPixels.toCharArray();
            for (int y = 0; y < Extras.GRID; y++) {
                for (int x = 0; x < Extras.GRID; x++) {
                    int px = GX + x * CELL, py = GY + y * CELL, i = y * Extras.GRID + x;
                    boolean center = x == 7 || y == 7;
                    g.fill(px, py, px + CELL - 1, py + CELL - 1, pixels[i] == '#'
                            ? 0xFF000000 | settings.crossColor : center ? 0xFF342B48 : 0xFF221C30);
                }
            }
            if (!down) {
                if (painting != null) settings.save();
                painting = null;
            } else if (mx >= GX && my >= GY && mx < GX + Extras.GRID * CELL && my < GY + Extras.GRID * CELL) {
                int i = (int) (my - GY) / CELL * Extras.GRID + (int) (mx - GX) / CELL;
                if (clicked) painting = pixels[i] == '#' ? '.' : '#';
                if (painting != null) {
                    pixels[i] = painting;
                    settings.crossPixels = new String(pixels);
                }
            }
            // Vorschau
            PopScreen.box(g, 366, 240, 194, 54, 0xFF6E8FB8, PopScreen.EDGE);
            Extras.crosshair(g, 463, 267, 3);
        }
    }

    static void openMenu() {
        openScreen(new SettingsScreen());
    }

    static void replaceSettings(com.google.gson.JsonObject json) {
        settings = new Gson().fromJson(json, Settings.class);
        settings.save();
        PURPLE = Extras.accent();
    }

    private static Runnable pending;

    private static void later(Runnable action) {
        pending = action;
    }

    private static ItemStack hovered;
    private static KeyMapping menuKey;

    // Zuletzt gezeichnete Fläche des Fensters (für das Verschieben)
    private static float panelX, panelY, panelW, panelH;
    private static boolean dragging, mouseWasDown;
    private static float dragX, dragY;

    private static final int WHITE = 0xFFEEEEEE, GRAY = 0xFF9A9AA5, GOLD = 0xFFFFC233,
            GREEN = 0xFF55F555, RED = 0xFFFF6E64, AQUA = 0xFF45D8FF;
    private static int PURPLE = 0xFF9B5CF0;

    /** Eigenes Fenster, immer links. */
    private static void drawPanel(GuiGraphicsExtractor g, int screenW, int screenH, int mouseX, String name,
                                  String id, Prices.Price price, List<Prices.Point> points) {
        points = Sales.day(id, points);
        Font font = Minecraft.getInstance().font;
        int w = 200, h = (settings.history ? 200 : 162) + (settings.sold24 ? 12 : 0);
        // Platz links neben dem Inventar (176 breit), damit nichts verdeckt wird
        float base = Math.min(1f, Math.max(0.5f, ((screenW - 176) / 2f - 8f) / w));
        float scale = Math.min((screenH - 8f) / h, base * settings.size / 100f);
        // Gespeicherte Position (Anteil am Bildschirm), sonst links
        float x = settings.posX < 0 ? 4 : (float) (settings.posX * screenW);
        float y = settings.posY < 0 ? (screenH - h * scale) / 2 : (float) (settings.posY * screenH);
        x = Math.max(0, Math.min(x, screenW - w * scale));
        y = Math.max(0, Math.min(y, screenH - h * scale));
        panelX = x;
        panelY = y;
        panelW = w * scale;
        panelH = h * scale;

        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);

        // Rahmen mit lila Ecken
        g.fill(0, 0, w, h, 0xFF0B0B0F);
        g.fill(1, 1, w - 1, h - 1, 0xFF4A4A55);
        g.fill(3, 3, w - 3, h - 3, 0xFF141419);
        for (int cx : new int[]{0, w - 12}) {
            for (int cy : new int[]{0, h - 12}) {
                g.fill(cx, cy == 0 ? 0 : h - 3, cx + 12, cy == 0 ? 3 : h, PURPLE);
                g.fill(cx == 0 ? 0 : w - 3, cy, cx == 0 ? 3 : w, cy + 12, PURPLE);
            }
        }

        // Titel
        float title = Math.min(1.3f, (w - 20f) / Math.max(1, font.width(name)));
        g.pose().pushMatrix();
        g.pose().translate(10, 8);
        g.pose().scale(title, title);
        g.text(font, name, 0, 0, WHITE);
        g.pose().popMatrix();
        g.fill(8, 22, w - 8, 23, PURPLE);

        g.text(font, "◆ TryCore ◆", 10, 27, AQUA);
        g.text(font, "Sell:", 10, 39, WHITE);
        // Wert für den ganzen Stack
        int count = hovered == null ? 1 : hovered.getCount();
        g.text(font, stackValue(price.now(), count), 40, 39, GOLD);
        drawChange(g, font, price.previous(), price.now(), 138, 27);
        // Verkaufte Menge, darunter alles 12 Pixel tiefer
        g.pose().pushMatrix();
        if (settings.sold24) {
            g.text(font, t("Verkauft 24 h:", "Sold 24 h:"), 10, 50, WHITE);
            g.text(font, Sales.text(id), 92, 50, GOLD);
            g.pose().translate(0, 12);
            h -= 12;
        }
        divider(g, w, 50);

        // Überschrift mit Balken-Symbol
        g.fill(10, 59, 12, 63, PURPLE);
        g.fill(13, 56, 15, 63, PURPLE);
        g.fill(16, 54, 18, 63, PURPLE);
        g.text(font, t("Preisverlauf 24 h", "Price history 24 h"), 22, 55, WHITE);
        drawChart(g, 8, 66, w - 16, 58, points);

        if (!points.isEmpty()) {
            double min = points.stream().mapToDouble(Prices.Point::price).min().orElse(0);
            double max = points.stream().mapToDouble(Prices.Point::price).max().orElse(0);
            g.text(font, t("▲ Hoch $", "▲ High $") + compact(max), 10, 128, GREEN);
            String low = t("▼ Tief $", "▼ Low $") + compact(min);
            g.text(font, low, w - 10 - font.width(low), 128, RED);
        }
        divider(g, w, 140);

        DateTimeFormatter when = DateTimeFormatter.ofPattern("dd.MM. HH'h'")
                .withZone(ZoneId.of("Europe/Berlin"));
        int row = 145;
        for (int i = points.size() - 1; settings.history && i >= Math.max(1, points.size() - 3); i--) {
            Prices.Point point = points.get(i);
            g.text(font, when.format(Instant.ofEpochMilli(point.time())), 10, row, GRAY);
            // Preis und Prozent rechtsbündig in eigenen Spalten
            String value = "$" + compact(point.price());
            g.text(font, value, 132 - font.width(value), row, WHITE);
            drawChange(g, font, points.get(i - 1).price(), point.price(), 138, row);
            row += 11;
        }
        divider(g, w, h - 20);
        g.text(font, "TC", 10, h - 14, AQUA);
        g.pose().pushMatrix();
        g.pose().translate(28, h - 13);
        g.pose().scale(Math.min(0.8f, 162f / font.width(id)), 0.8f);
        g.text(font, id, 0, 0, GRAY);
        g.pose().popMatrix();
        g.pose().popMatrix(); // Ende der Verschiebung

        g.pose().popMatrix();
    }

    /** Große Zahlen kürzen, damit nichts überlappt: 143,62k, 1,25M. */
    private static String compact(double value) {
        if (value >= 1_000_000) return money(value / 1_000_000) + "M";
        if (value >= 10_000) return money(value / 1_000) + "k";
        return money(value);
    }

    /** Ab 2 Items: Gesamtwert und Einzelpreis, z. B. $4,8M (2x $2,4M). */
    private static String stackValue(double single, int count) {
        if (count <= 1) return "$" + compact(single);
        return "$" + compact(single * count) + " (" + count + "x $" + compact(single) + ")";
    }

    private static void divider(GuiGraphicsExtractor g, int w, int y) {
        g.fill(3, y, w - 3, y + 2, 0xFF4A4A55);
    }

    private static void drawChange(GuiGraphicsExtractor g, Font font, double before, double after, int x, int y) {
        double percent = before > 0 ? (after / before - 1) * 100 : 0;
        boolean same = Math.abs(percent) < 0.05;
        String value = same ? "● 0%" : String.format(locale(), "%s %+.1f%%",
                percent > 0 ? "▲" : "▼", percent);
        g.text(font, value, x, y, same ? GRAY : percent > 0 ? GREEN : RED);
    }

    /** Liniendiagramm: grün = gestiegen, rot = gefallen. */
    private static void drawChart(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                  List<Prices.Point> points) {
        g.fill(x, y, x + w, y + h, PURPLE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF101016);
        for (int gy = y + 12; gy < y + h - 4; gy += 14) {
            for (int gx = x + 3; gx < x + w - 3; gx += 4) g.fill(gx, gy, gx + 2, gy + 1, 0xFF33333D);
        }
        int n = points.size();
        if (n < 2) return;
        double min = points.stream().mapToDouble(Prices.Point::price).min().orElse(0);
        double max = points.stream().mapToDouble(Prices.Point::price).max().orElse(0);
        int[] px = new int[n], py = new int[n];
        for (int i = 0; i < n; i++) {
            px[i] = x + 7 + i * (w - 14) / (n - 1);
            double part = max > min ? (points.get(i).price() - min) / (max - min) : 0.5;
            py[i] = y + h - 10 - (int) Math.round(part * (h - 18));
        }
        // Erst die Flächen, dann die Linien, dann die Punkte
        for (int i = 1; i < n; i++) {
            int area = points.get(i).price() >= points.get(i - 1).price() ? 0x5533CC44 : 0x55CC3344;
            for (int cx = px[i - 1]; cx < px[i]; cx++) {
                int top = py[i - 1] + (py[i] - py[i - 1]) * (cx - px[i - 1]) / (px[i] - px[i - 1]);
                g.fill(cx, top, cx + 1, y + h - 3, area);
            }
        }
        for (int i = 1; i < n; i++) {
            int dx = px[i] - px[i - 1], dy = py[i] - py[i - 1];
            g.pose().pushMatrix();
            g.pose().translate(px[i - 1], py[i - 1]);
            g.pose().rotate((float) Math.atan2(dy, dx));
            g.fill(0, -1, (int) Math.ceil(Math.hypot(dx, dy)), 1,
                    points.get(i).price() >= points.get(i - 1).price() ? GREEN : RED);
            g.pose().popMatrix();
        }
        for (int i = 0; i < n; i++) {
            int color = i == 0 ? GRAY : points.get(i).price() >= points.get(i - 1).price() ? GREEN : RED;
            g.fill(px[i] - 2, py[i] - 3, px[i] + 2, py[i] + 3, WHITE);
            g.fill(px[i] - 3, py[i] - 2, px[i] + 3, py[i] + 2, WHITE);
            g.fill(px[i] - 2, py[i] - 2, px[i] + 2, py[i] + 2, color);
        }
    }

    /** Fenster im Menü mit gedrückter linker Maustaste verschieben. */
    private static void drag(Screen menu, int mouseX, int mouseY) {
        boolean down = Keys.leftMouse();
        if (down && !mouseWasDown && mouseX >= panelX && mouseX < panelX + panelW
                && mouseY >= panelY && mouseY < panelY + panelH) {
            dragging = true;
            dragX = mouseX - panelX;
            dragY = mouseY - panelY;
        }
        if (dragging && down) {
            settings.posX = Math.max(0, mouseX - dragX) / menu.width;
            settings.posY = Math.max(0, mouseY - dragY) / menu.height;
        } else if (dragging) {
            dragging = false;
            settings.save();
        }
        mouseWasDown = down;
    }

    /** Knöpfe in der untersten Kistenreihe (Sortierung, Art, ...) bekommen kein Fenster. */
    private static boolean isMenuButton(ItemStack stack, int slots, int screenHeight, int mouseY) {
        int chestSlots = slots - 36;
        if (chestSlots <= 0 || chestSlots % 9 != 0) return false;
        int rows = chestSlots / 9;
        int top = (screenHeight - (114 + rows * 18)) / 2;
        int rowY = top + 17 + (rows - 1) * 18;
        if (mouseY < rowY || mouseY >= rowY + 18) return false;

        // Nur umbenannte Items oder solche mit eigenem Aussehen sind Knöpfe
        Object model = stack.get(DataComponents.ITEM_MODEL);
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        boolean renamed = !stack.getHoverName().getString()
                .equals(new ItemStack(stack.getItem()).getHoverName().getString());
        return renamed || (model != null && !model.toString().equals(id));
    }

    static Settings settings;

    /** Einstellungen in config/trycore-settings.json. */
    static final class Settings {
        boolean enabled = true;
        boolean pvpMode = false;
        boolean sdlKeys = false;
        boolean history = true;
        int size = 100;
        double posX = -1;
        double posY = -1;
        int bookSize = 100;
        int dayGoal = 10_000;
        String todayDate = "";
        int todayKills = 0;
        long todaySeconds = 0;
        boolean inventoryValue = true;
        boolean alarmsOn = true;
        Map<String, Alarm> alarms = new HashMap<>();
        boolean fightReport = true;
        List<Book.Fight> fights = new ArrayList<>();
        int fightWins = 0;
        int fightLosses = 0;
        int timerSeconds = 0;
        int watchSize = 100;
        double watchX = -1;
        double watchY = -1;
        boolean watchSound = true;
        int watchTone = 1;
        boolean calcButton = true;
        int calcSize = 100;
        double calcX = -1;
        double calcY = -1;
        boolean totemCounter = true;
        double totemX = -1;
        double totemY = -1;
        boolean armorWarn = true;
        int armorPercent = 10;
        boolean chatSplit = true;
        boolean quickReply = true;
        boolean msgSound = true;
        int accent = 0x2E86FF;
        int cosPet = -1;
        boolean cosShoulder = false;
        Map<String, String> cosPetNames = new HashMap<>();
        int cosWing = -1;
        int cosWingHue = -1;
        int cosAura = -1;
        int cosAuraPalette = -1;
        boolean cosLogo = true;

        /** Der selbst vergebene Name, sonst ein Vorschlag. */
        String cosPetName(int pet) {
            if (pet < 0 || pet >= Cosmetics.petCount()) return "";
            String own = cosPetNames == null ? null : cosPetNames.get(String.valueOf(pet));
            return own == null || own.isBlank() ? Cosmetics.petDefaultName(pet) : own;
        }
        boolean sold24 = true;
        boolean toolWarn = true;
        boolean welcome = true;
        int awayMinutes = 5;
        boolean payConfirm = true;
        int payLimit = 500_000;
        boolean updateHint = true;
        List<Extras.Delivery> orders = new ArrayList<>();
        String ignored = "";
        Map<String, Map<String, Double>> stats = new HashMap<>();
        boolean nameAlarm = true;
        String nameWords = "";
        boolean salesTracker = true;
        String salesDay = "";
        double salesMoney = 0;
        long salesItems = 0;
        Map<String, double[]> salesList = new HashMap<>();
        double salesX = -1;
        double salesY = -1;
        String notes = "";
        List<Extras.QuickCommand> commands = new ArrayList<>();
        boolean blockOutline = false;
        int outlineColor = 0x45D8FF;
        int outlineWidth = 3;
        boolean crosshair = false;
        int crossColor = 0x00FF88;
        int crossSize = 3;
        boolean crossOutline = true;
        String crossPixels = "";
        boolean joinAnim = true;
        int msgTone = 0;
        boolean dropGuardOn = true;
        boolean effectTimer = true;
        double effectX = -1;
        double effectY = -1;
        int effectSize = 100;
        String msgBadge = "";
        boolean chatTimes = true;
        int chatSize = 100;
        double chatX = -1;
        double chatY = -1;
        boolean totemLock = true;
        boolean popParticles = true;
        boolean popSelf = false;
        boolean popOwnColors = true;
        int popColor1 = 0xFFD000;
        int popColor2 = 0x7DF0C6;
        int popAmount = 100;
        boolean popChams = true;
        int ringMode = 0;          // 0 aus, sonst bei Totem-Pop
        int ringColor = 0x6FA8FF;
        double ringSize = 4;
        double ringSeconds = 1.5;
        int ringStyle = 0;
        int[] ringColors = RingShapes.COLORS.clone();

        int ringStyle() {
            if (ringColors == null || ringColors.length != RingShapes.COLORS.length) ringColors = RingShapes.COLORS.clone();
            return Math.max(0, Math.min(RingShapes.COLORS.length - 1, ringStyle));
        }
        boolean highTotems = false;
        int popLook = 2;
        int popFill = 0xDB00B7;
        int popOpacity = 38;
        int popOutline = 0xDB00B7;
        int popWidth = 2;
        double popSeconds = 1.0;

        void resetPop() {
            Settings fresh = new Settings();
            popParticles = fresh.popParticles;
            popSelf = fresh.popSelf;
            popOwnColors = fresh.popOwnColors;
            popColor1 = fresh.popColor1;
            popColor2 = fresh.popColor2;
            popAmount = fresh.popAmount;
            popChams = fresh.popChams;
            popLook = fresh.popLook;
            popFill = fresh.popFill;
            popOpacity = fresh.popOpacity;
            popOutline = fresh.popOutline;
            popWidth = fresh.popWidth;
            popSeconds = fresh.popSeconds;
        }
        // Item-ID -> Name: diese Items muss man 2x droppen
        Map<String, String> doubleDrop = new HashMap<>();

        static Path file() {
            return FabricLoader.getInstance().getConfigDir().resolve("trycore-settings.json");
        }

        static Settings load() {
            try {
                if (Files.exists(file())) {
                    Settings saved = new Gson().fromJson(Files.readString(file()), Settings.class);
                    if (saved != null) {
                        saved.base = new Gson().toJsonTree(saved).getAsJsonObject();
                        return saved;
                    }
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[TryCore] Einstellungen nicht gelesen: " + e.getMessage());
            }
            Settings fresh = new Settings();
            fresh.base = new Gson().toJsonTree(fresh).getAsJsonObject();
            return fresh;
        }

        // Stand beim letzten Laden oder Speichern dieses Spiels
        private transient com.google.gson.JsonObject base;

        void save() {
            try {
                // Erst daneben schreiben: ein Absturz macht so nie die Datei kaputt
                Path temp = file().resolveSibling("trycore-settings.json." + ProcessHandle.current().pid() + ".neu");
                var mine = new Gson().toJsonTree(this).getAsJsonObject();
                Files.writeString(temp, new Gson().toJson(merge(base, mine, onDisk())));
                base = mine;
                Files.move(temp, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Backup.save(file(), Backup.FOLDER);
            } catch (IOException e) {
                System.err.println("[TryCore] Einstellungen nicht gespeichert: " + e.getMessage());
            }
        }

        private static com.google.gson.JsonObject onDisk() {
            try {
                return com.google.gson.JsonParser.parseString(Files.readString(file())).getAsJsonObject();
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }

        /**
         * Mehrere Spiele (z. B. AFK-Accounts) teilen sich die Datei. Darum schreibt jedes nur, was es selbst
         * geändert hat; alles andere bleibt so, wie es in der Datei steht.
         */
        private static com.google.gson.JsonObject merge(com.google.gson.JsonObject base,
                                                        com.google.gson.JsonObject mine,
                                                        com.google.gson.JsonObject disk) {
            if (base == null || disk == null) return mine;
            var out = mine.deepCopy();
            for (var entry : mine.entrySet()) {
                String key = entry.getKey();
                if (entry.getValue().equals(base.get(key)) && disk.has(key)) out.add(key, disk.get(key));
            }
            return out;
        }
    }

    /** Das Menü auf der Taste <. */
    private static int settingsTab = 0;
    private static final String DISCORD = "https://discord.gg/rZuEqJNBxz";

    /** Das Menü als Buch. Das Layout steht in Book, hier kommen Zeichnen, Werte und Klicks dazu. */
    private static final class SettingsScreen extends Screen implements Book.Canvas {
        private static int statDays = 1;
        private boolean wasDown = true;   // der Klick, der das Menü geöffnet hat, zählt nicht
        private GuiGraphicsExtractor g;
        private int orderPage, backupDays = -1;
        private static int cosSub, cosPage;
        private long confirmUntil, copiedUntil;
        private final Map<String, ItemStack> stacks = new HashMap<>();

        SettingsScreen() {
            super(Component.literal(t("TryCore Einstellungen", "TryCore Settings")));
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        void drawMenu(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            g = graphics;
            // Ein Buch-Pixel wird möglichst gleich viele Bildschirmpixel groß, damit nichts verzieht
            double gui = Minecraft.getInstance().getWindow().getGuiScale();
            double fit = Math.min(width * gui / 546, height * gui / 356);
            if (Math.abs(Math.round(fit) - fit) < 0.04) fit = Math.round(fit);
            double pixels = fit * settings.bookSize / 100.0;
            if (Math.abs(Math.round(pixels) - pixels) < 0.15 && Math.round(pixels) <= fit) pixels = Math.round(pixels);
            float scale = (float) (pixels / gui);
            float ox = (float) (Math.round((width / 2.0 - 352 * scale) * gui) / gui);
            float oy = (float) (Math.round((height / 2.0 - 181 * scale) * gui) / gui);
            int mx = (int) Math.floor((mouseX - ox) / scale), my = (int) Math.floor((mouseY - oy) / scale);

            Book.Data data = data();
            g.nextStratum();
            g.fill(0, 0, width, height, 0x70000000);
            g.pose().pushMatrix();
            g.pose().translate(ox, oy);
            g.pose().scale(scale, scale);
            Book book = new Book(this, data, mx, my);
            book.draw();
            g.pose().popMatrix();

            String[] tip = book.tip;
            if (book.hit != null && book.hit.startsWith("treasure:")) {
                tip = treasure(Book.TREASURES[Integer.parseInt(book.hit.substring(9))]);
            }
            if (tip != null) tooltip(tip, mouseX, mouseY);
            boolean down = Keys.leftMouse();
            if (down && !wasDown && book.hit != null) click(book.hit);
            wasDown = down;
        }

        /** Kleines Logo, in der gewählten Farbe (für das Farb-Menü). */
        static void logo(GuiGraphicsExtractor g, float x, float y, float scale) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(scale, scale);
            Compat.blit(g, introTexture("logo_c"), 0, 0, 0f, 0f, 160, 130, 160, 130, Extras.accent());
            Compat.blit(g, introTexture("logo_w"), 0, 0, 0f, 0f, 160, 130, 160, 130, 0xFFFFFFFF);
            g.pose().popMatrix();
        }

        // ---------- Zeichnen ----------

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            g.fill(x1, y1, x2, y2, color);
        }

        @Override
        public void text(String text, int x, int y, int color) {
            g.text(font, text, x, y, color, false);
        }

        @Override
        public int width(String text) {
            return font.width(text);
        }

        @Override
        public void texture(String path, int x, int y, int w, int h, int tint) {
            new Paint(g).texture(path, x, y, w, h, tint);
        }

        @Override
        public void background() {
            Compat.blit(g, Identifier.fromNamespaceAndPath("trycore", "textures/gui/book.png"),
                    0, 0, 0f, 0f, 640, 360, 640, 360);
        }

        @Override
        public void item(String name, int x, int y) {
            ItemStack stack = stacks.computeIfAbsent(name, SettingsScreen::find);
            if (!stack.isEmpty()) g.item(stack, x, y);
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

        /** Item nach ID ("minecraft:bone") oder nach dem Namen, den der Server nennt. */
        private static ItemStack find(String name) {
            // Das Buch nennt Items auch ohne "minecraft:" davor
            String full = name.matches("[a-z0-9_]+") ? "minecraft:" + name : name;
            for (var item : BuiltInRegistries.ITEM) {
                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                if (id.equals(full)) return new ItemStack(item);
            }
            for (var item : BuiltInRegistries.ITEM) {
                ItemStack stack = new ItemStack(item);
                String path = BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', ' ');
                if (!stack.isEmpty() && (stack.getHoverName().getString().equalsIgnoreCase(name)
                        || path.equalsIgnoreCase(name))) return stack;
            }
            return new ItemStack(Items.PAPER);
        }

        private String[] treasure(String name) {
            ItemStack stack = stacks.computeIfAbsent("minecraft:" + name, SettingsScreen::find);
            var price = Prices.get("minecraft:" + name);
            return new String[]{stack.getHoverName().getString(),
                    price == null ? t("Kein Preis", "No price") : "Sell: $" + compact(price.now())};
        }

        private void tooltip(String[] tip, int mouseX, int mouseY) {
            int w = 0;
            for (String line : tip) w = Math.max(w, font.width(line));
            w += 12;
            int h = tip.length * 11 + 8;
            int x = Math.max(2, Math.min(mouseX + 10, width - w - 2));
            int y = mouseY + 12 + h > height ? mouseY - h - 4 : mouseY + 12;
            g.nextStratum();
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF8A6420);
            g.fill(x, y, x + w, y + h, 0xFFFDF6E0);
            for (int i = 0; i < tip.length; i++) g.text(font, tip[i], x + 6, y + 5 + i * 11, 0xFF33241A, false);
        }

        // ---------- Werte ----------

        private static String dollars(double value) {
            return "$" + String.format(locale(), "%,.0f", value);
        }

        private static String limit(int value) {
            return value >= 1_000_000 ? value / 1_000_000 + "m" : value / 1000 + "k";
        }

        private Book.Data data() {
            Book.Data d = new Book.Data();
            Minecraft client = Minecraft.getInstance();
            LocalPlayer player = client.player;
            d.german = german();
            d.tab = settingsTab;
            d.days = statDays;
            d.player = player == null ? "Spieler" : player.getName().getString();
            d.priceWindow = settings.enabled;
            d.sold24 = settings.sold24;
            d.history = settings.history;
            d.priceSize = settings.size;
            d.inventoryValue = settings.inventoryValue;
            d.alarms = settings.alarmsOn;
            d.tracker = settings.salesTracker;
            d.payConfirm = settings.payConfirm;
            d.payLimit = limit(settings.payLimit);
            d.pvpMode = settings.pvpMode;
            d.totemLock = settings.totemLock;
            d.totemCounter = settings.totemCounter;
            d.ring = settings.ringMode != 0;
            d.pop = settings.popParticles || settings.popChams;
            d.armorWarn = settings.armorWarn;
            d.armorPercent = settings.armorPercent;
            d.toolWarn = settings.toolWarn;
            d.dropGuard = settings.dropGuardOn;
            d.effectTimer = settings.effectTimer;
            d.chatSplit = settings.chatSplit;
            d.timestamps = settings.chatTimes;
            d.msgSound = settings.msgSound;
            d.quickReply = settings.quickReply;
            d.chatSize = settings.chatSize;
            Tone tone = TONES[toneIndex()];
            d.tone = (toneIndex() + 1) + "/" + TONES.length + " " + t(tone.de(), tone.en());
            d.clock = clockNow();
            d.joinAnim = settings.joinAnim;
            d.colour = String.format("#%06X", settings.accent & 0xFFFFFF);
            d.shareStatus = Extras.status;
            d.updateHint = settings.updateHint;
            d.version = Away.VERSION;
            d.newest = Away.newest;
            d.bookSize = settings.bookSize;
            d.nameAlarm = settings.nameAlarm;
            d.crosshair = settings.crosshair;
            d.outline = settings.blockOutline;
            d.sure = System.currentTimeMillis() < confirmUntil;
            d.welcome = settings.welcome;
            d.awayMinutes = settings.awayMinutes;
            d.playTime = Today.playTime();
            d.kills = Today.kills();
            if (player != null) {
                d.health = player.getHealth() / player.getMaxHealth();
                inventory(d, player);
            }
            Watch.fill(d);
            d.fightReport = settings.fightReport;
            d.fights = new ArrayList<>(settings.fights);
            d.wins = settings.fightWins;
            d.losses = settings.fightLosses;
            d.copied = System.currentTimeMillis() < copiedUntil;
            Calc.fill(d);
            Tone alarm = TONES[Math.floorMod(settings.watchTone, TONES.length)];
            d.watchTone = t(alarm.de(), alarm.en());
            switch (settingsTab) {
                case 0 -> chart(d, player);
                case 1 -> trade(d);
                case 3 -> privateChat(d);
                case 4 -> d.backupDays = backupDays();
                case 5 -> notes(d);
                case 6 -> statistics(d);
                case 7 -> orders(d);
                case 8 -> {
                    d.hasReport = Away.hasReport();
                    if (d.hasReport) {
                        d.awayFor = Away.reportMinutes();
                        d.report = Away.reportLines();
                    }
                }
                case 13 -> {
                    d.cosSub = cosSub;
                    d.cosPage = cosPage;
                    d.cosPet = settings.cosPet;
                    d.cosShoulder = settings.cosShoulder;
                    d.cosName = settings.cosPetName(settings.cosPet);
                    d.cosWing = settings.cosWing;
                    d.cosWingHue = settings.cosWingHue;
                    d.cosAura = settings.cosAura;
                    d.cosAuraPalette = settings.cosAuraPalette;
                    d.cosLogo = settings.cosLogo;
                    d.time = System.nanoTime() / 1e9 % 3600;
                }
                default -> { }
            }
            return d;
        }

        private static void inventory(Book.Data d, LocalPlayer player) {
            int used = 0;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                if (stack.is(Items.TOTEM_OF_UNDYING)) d.totems += stack.getCount();
                if (i < 36 && !stack.isEmpty()) used++;
            }
            d.filled = (int) Math.round(used / 36.0 * 5);
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            String[] names = {t("Helm", "Helmet"), t("Brust", "Chestplate"), t("Hose", "Leggings"),
                    t("Schuhe", "Boots")};
            for (int i = 0; i < slots.length; i++) {
                ItemStack stack = player.getItemBySlot(slots[i]);
                double left = -1;
                if (!stack.isEmpty()) {
                    left = stack.isDamageableItem()
                            ? (stack.getMaxDamage() - stack.getDamageValue()) / (double) stack.getMaxDamage() : 1;
                }
                d.gear.add(new Book.Gear(itemId(stack), left));
                if (left >= 0 && left * 100 <= settings.armorPercent && d.repair.isEmpty()) {
                    d.repair = names[i] + t(" reparieren!", ": repair!");
                }
            }
        }

        /** Verlauf vom Item in der Hand, sonst vom Diamanten. */
        private void chart(Book.Data d, LocalPlayer player) {
            String id = "minecraft:diamond";
            if (player != null && !player.getMainHandItem().isEmpty()
                    && Prices.get(itemId(player.getMainHandItem())) != null) {
                id = itemId(player.getMainHandItem());
            }
            d.chartItem = id;
            d.chartName = stacks.computeIfAbsent(id, SettingsScreen::find).getHoverName().getString();
            var price = Prices.get(id);
            d.chartPrice = price == null ? "" : "$" + compact(price.now());
            Sales.text(id);   // lädt den Verlauf von der Webseite
            d.chart = Sales.all(id, Prices.history(id)).stream().mapToDouble(Prices.Point::price).toArray();
        }

        private void trade(Book.Data d) {
            Extras.newDay();
            var sorted = new ArrayList<>(settings.salesList.entrySet());
            sorted.sort((a, b) -> Double.compare(b.getValue()[1], a.getValue()[1]));
            for (var entry : sorted) {
                d.soldToday.add(new Book.Line(entry.getKey(), String.format(locale(), "%,.0fx ", entry.getValue()[0])
                        + entry.getKey(), dollars(entry.getValue()[1])));
            }
            d.soldSum = dollars(settings.salesMoney);
            settings.alarms.forEach((id, alarm) -> d.targets.add(new Book.Line(id,
                    alarm.name + t(" ab", " from"), "$" + compact(alarm.target))));
            double earned = Extras.total(1, Extras.EARNED);
            d.goalPart = earned / settings.dayGoal;
            d.goalText = dollars(earned) + " / " + dollars(settings.dayGoal);
        }

        private static void privateChat(Book.Data d) {
            for (int i = Math.max(0, privateLines.size() - 3); i < privateLines.size(); i++) {
                Line line = privateLines.get(i);
                d.privateLines.add("[" + line.clock() + "] "
                        + line.text().getString().replaceAll("§.|[\\uE000-\\uF8FF]", ""));
            }
            d.canAccept = acceptCommand() != null;
        }

        /** Befehl der neuesten TPA-Anfrage der letzten 60 Sekunden. */
        private static String acceptCommand() {
            for (int i = privateLines.size() - 1; i >= 0; i--) {
                Line line = privateLines.get(i);
                if (System.currentTimeMillis() - line.time() > 60_000) break;
                for (Action action : actions(line.text())) {
                    String command = action.command().toLowerCase(Locale.ROOT);
                    if (command.startsWith("tpaccept") || command.startsWith("tpyes")) return action.command();
                }
            }
            return null;
        }

        private int backupDays() {
            if (backupDays < 0) {
                try (var days = Files.list(Backup.FOLDER.resolve("Tage"))) {
                    backupDays = (int) days.count();
                } catch (IOException e) {
                    backupDays = 0;
                }
            }
            return backupDays;
        }

        private static void notes(Book.Data d) {
            for (String line : settings.notes.split("\n")) {
                if (!line.isBlank()) d.notes.add(line);
            }
            for (var command : settings.commands) {
                if (!command.text.isBlank()) d.commands.add(command.text.strip());
            }
            if (d.commands.isEmpty()) d.commands.add(t("+ Befehl", "+ Command"));
            String pixels = settings.crossPixels;
            d.crossPixels = pixels != null && pixels.length() == Extras.GRID * Extras.GRID ? pixels : Extras.preset(0);
            d.crossColor = settings.crossColor;
        }

        private static void statistics(Book.Data d) {
            double earned = Extras.total(statDays, Extras.EARNED), spent = Extras.total(statDays, Extras.SPENT);
            d.earned = dollars(earned);
            d.spent = dollars(spent);
            d.plus = earned >= spent;
            d.balance = (d.plus ? "+" : "-") + dollars(Math.abs(earned - spent));
            for (int i = 0; i < 7; i++) {
                var date = Extras.today().minusDays(6 - i);
                var values = settings.stats.getOrDefault(date.toString(), Map.of());
                for (String kind : Extras.EARNED) d.in[i] += values.getOrDefault(kind, 0.0);
                for (String kind : Extras.SPENT) d.out[i] += values.getOrDefault(kind, 0.0);
                d.dayLabels[i] = date.getDayOfMonth() + ".";
            }
            String[] in = {"+sell", "+order", "+pay"}, out = {"-shop", "-pay", "-claim", "-fee"};
            for (int i = 0; i < in.length; i++) d.income[i] = dollars(Extras.total(statDays, in[i]));
            for (int i = 0; i < out.length; i++) d.costs[i] = dollars(Extras.total(statDays, out[i]));
        }

        private void orders(Book.Data d) {
            long from = Extras.today().minusDays(statDays - 1).atStartOfDay(ZoneId.of("Europe/Berlin"))
                    .toInstant().toEpochMilli();
            Map<String, double[]> items = new HashMap<>();   // Name -> Anzahl, Geld
            long count = 0;
            double earned = 0;
            for (Extras.Delivery delivery : settings.orders) {
                if (delivery.time() < from) continue;
                double[] sum = items.computeIfAbsent(delivery.item(), name -> new double[2]);
                sum[0] += delivery.amount();
                sum[1] += delivery.money();
                count += delivery.amount();
                earned += delivery.money();
            }
            d.delivered = String.format(locale(), "%,d", count);
            d.received = dollars(earned);
            d.kinds = items.size();
            List<Map.Entry<String, double[]>> sorted = new ArrayList<>(items.entrySet());
            sorted.sort((a, b) -> Double.compare(b.getValue()[1], a.getValue()[1]));
            d.pages = Math.max(1, (sorted.size() + 4) / 5);
            orderPage = Math.max(0, Math.min(orderPage, d.pages - 1));
            d.page = orderPage;
            for (int i = orderPage * 5; i < Math.min(sorted.size(), orderPage * 5 + 5); i++) {
                var entry = sorted.get(i);
                d.orders.add(new Book.Line(entry.getKey(), String.format(locale(), "%,.0fx ", entry.getValue()[0])
                        + entry.getKey(), dollars(entry.getValue()[1])));
            }
        }

        @Override
        public void image(String key, int[] argb, int pw, int ph, int x, int y, int w, int h) {
            Pictures.draw(g, key, argb, pw, ph, x, y, w, h);
        }

        // ---------- Klicks ----------

        private void cosmetic(String id) {
            if (id.startsWith("tab:")) {
                cosSub = Integer.parseInt(id.substring(4));
                int chosen = cosSub == 0 ? settings.cosPet : cosSub == 1 ? settings.cosWing : settings.cosAura;
                cosPage = Math.max(0, chosen) / 9;
                return;
            }
            if (id.startsWith("page:")) {
                int count = cosSub == 0 ? Cosmetics.petCount() : cosSub == 1 ? Cosmetics.wingCount()
                        : Cosmetics.auraCount();
                int pages = Math.max(1, (count + 8) / 9), step = Keys.shift() ? 5 : 1;
                cosPage = Math.floorMod(cosPage + (id.endsWith("+") ? step : -step), pages);
                return;
            }
            if (id.startsWith("pick:")) {
                int index = Integer.parseInt(id.substring(5));
                if (cosSub == 0) {
                    settings.cosPet = settings.cosPet == index ? -1 : index;
                } else if (cosSub == 1) {
                    settings.cosWing = settings.cosWing == index ? -1 : index;
                    settings.cosWingHue = -1;
                } else {
                    settings.cosAura = settings.cosAura == index ? -1 : index;
                    settings.cosAuraPalette = -1;
                }
            } else if (id.startsWith("col:")) {
                int colour = Integer.parseInt(id.substring(4));
                if (cosSub == 1) settings.cosWingHue = colour;
                else settings.cosAuraPalette = colour;
            } else if (id.equals("follow")) {
                settings.cosShoulder = false;
            } else if (id.equals("shoulder")) {
                settings.cosShoulder = true;
            } else if (id.equals("logo")) {
                settings.cosLogo = !settings.cosLogo;
            } else if (id.equals("name")) {
                int pet = settings.cosPet;
                later(() -> openScreen(new PetNameScreen(pet)));
                return;
            }
            settings.save();
        }

        private void click(String id) {
            if (id.startsWith("tab:")) {
                settingsTab = Integer.parseInt(id.substring(4));
                confirmUntil = 0;
                return;
            }
            if (id.startsWith("days:")) {
                statDays = Integer.parseInt(id.substring(5));
                orderPage = 0;
                return;
            }
            if (id.startsWith("swatch:")) {
                settings.accent = Book.SWATCHES[Integer.parseInt(id.substring(7))];
                settings.save();
                return;
            }
            if (id.startsWith("calc:")) {
                Calc.press(id.substring(5));
                return;
            }
            if (id.startsWith("cos:")) {
                cosmetic(id.substring(4));
                return;
            }
            LocalPlayer player = Minecraft.getInstance().player;
            switch (id) {
                case "fightOn" -> settings.fightReport = !settings.fightReport;
                case "clearFights" -> {
                    if (System.currentTimeMillis() < confirmUntil) {
                        settings.fights.clear();
                        settings.fightWins = 0;
                        settings.fightLosses = 0;
                        confirmUntil = 0;
                    } else {
                        confirmUntil = System.currentTimeMillis() + 3000;
                    }
                }
                case "dcOpen" -> Compat.open(URI.create(DISCORD));
                case "dcCopy" -> {
                    Minecraft.getInstance().keyboardHandler.setClipboard(DISCORD);
                    copiedUntil = System.currentTimeMillis() + 2000;
                }
                case "watchStart" -> Watch.toggle();
                case "watchReset" -> Watch.reset();
                case "timer:+" -> Watch.step(1);
                case "timer:-" -> Watch.step(-1);
                case "watch:+" -> settings.watchSize = Math.min(200, settings.watchSize + 10);
                case "watch:-" -> settings.watchSize = Math.max(50, settings.watchSize - 10);
                case "moveWatch" -> later(() -> openScreen(new Watch.MoveScreen()));
                case "watchSound" -> settings.watchSound = !settings.watchSound;
                case "watchTone" -> {
                    settings.watchTone = Math.floorMod(settings.watchTone + 1, TONES.length);
                    if (player != null) playTone(player, settings.watchTone);
                }
                case "watchKeys" -> later(() -> openScreen(new Watch.KeyScreen()));
                case "calcButton" -> settings.calcButton = !settings.calcButton;
                case "calcSize:+" -> settings.calcSize = Math.min(150, settings.calcSize + 10);
                case "calcSize:-" -> settings.calcSize = Math.max(60, settings.calcSize - 10);
                case "moveCalc" -> later(() -> openScreen(new Calc.CalcScreen()));
                case "close" -> later(this::onClose);
                case "priceWindow" -> settings.enabled = !settings.enabled;
                case "sold24" -> settings.sold24 = !settings.sold24;
                case "history" -> settings.history = !settings.history;
                case "size:0" -> settings.size = 100;
                case "size:+" -> settings.size = Math.min(150, settings.size + 10);
                case "size:-" -> settings.size = Math.max(50, settings.size - 10);
                case "priceLeft" -> {
                    settings.posX = -1;
                    settings.posY = -1;
                }
                case "movePrice" -> later(() -> openScreen(new MoveScreen()));
                case "inventoryValue" -> settings.inventoryValue = !settings.inventoryValue;
                case "alarms" -> settings.alarmsOn = !settings.alarmsOn;
                case "openAlarms" -> later(() -> openScreen(new AlarmScreen()));
                case "tracker" -> settings.salesTracker = !settings.salesTracker;
                case "moveTracker" -> later(() -> openScreen(new Extras.SalesMoveScreen()));
                case "resetSales" -> {
                    settings.salesMoney = 0;
                    settings.salesItems = 0;
                    settings.salesList.clear();
                }
                case "payLimit" -> {
                    // 100k, 250k, 500k, 1m, 5m, aus
                    if (!settings.payConfirm) {
                        settings.payConfirm = true;
                        settings.payLimit = 100_000;
                    } else {
                        switch (settings.payLimit) {
                            case 100_000 -> settings.payLimit = 250_000;
                            case 250_000 -> settings.payLimit = 500_000;
                            case 500_000 -> settings.payLimit = 1_000_000;
                            case 1_000_000 -> settings.payLimit = 5_000_000;
                            default -> settings.payConfirm = false;
                        }
                    }
                }
                case "goal" -> settings.dayGoal = switch (settings.dayGoal) {
                    case 10_000 -> 50_000;
                    case 50_000 -> 100_000;
                    case 100_000 -> 500_000;
                    case 500_000 -> 1_000_000;
                    default -> 10_000;
                };
                case "pvpMode" -> settings.pvpMode = !settings.pvpMode;
                case "totemLock" -> settings.totemLock = !settings.totemLock;
                case "totemCounter" -> settings.totemCounter = !settings.totemCounter;
                case "moveTotems" -> later(() -> openScreen(new TotemMoveScreen()));
                case "ring" -> settings.ringMode = settings.ringMode == 0 ? 2 : 0;
                case "openRing" -> later(() -> openScreen(new RingScreen()));
                case "pop" -> {
                    boolean on = !(settings.popParticles || settings.popChams);
                    settings.popParticles = on;
                    settings.popChams = on;
                }
                case "openPop" -> later(() -> openScreen(new PopScreen()));
                case "armorWarn" -> settings.armorWarn = !settings.armorWarn;
                case "armorPercent" -> settings.armorPercent =
                        settings.armorPercent >= 30 ? 5 : settings.armorPercent + 5;
                case "toolWarn" -> settings.toolWarn = !settings.toolWarn;
                case "dropGuard" -> settings.dropGuardOn = !settings.dropGuardOn;
                case "openDrop" -> later(() -> openScreen(new DropScreen()));
                case "effectTimer" -> settings.effectTimer = !settings.effectTimer;
                case "moveEffects" -> later(() -> openScreen(new EffectMoveScreen()));
                case "chatSplit" -> settings.chatSplit = !settings.chatSplit;
                case "moveChat" -> later(() -> openScreen(new ChatMoveScreen()));
                case "chat:+" -> settings.chatSize = Math.min(150, settings.chatSize + 10);
                case "chat:-" -> settings.chatSize = Math.max(50, settings.chatSize - 10);
                case "timestamps" -> settings.chatTimes = !settings.chatTimes;
                case "msgSound" -> settings.msgSound = !settings.msgSound;
                case "nextTone" -> {
                    settings.msgTone = (toneIndex() + 1) % TONES.length;
                    if (player != null) playTone(player);
                }
                case "quickReply" -> settings.quickReply = !settings.quickReply;
                case "openIgnore" -> later(() -> openScreen(new Extras.IgnoreScreen()));
                case "accept" -> {
                    String command = acceptCommand();
                    if (command != null && player != null) player.connection.sendCommand(command);
                }
                case "openMessages" -> later(() -> openScreen(new MessengerScreen()));
                case "openColour" -> later(() -> openScreen(new MenuColorScreen()));
                case "joinAnim" -> settings.joinAnim = !settings.joinAnim;
                case "preview" -> later(() -> {
                    openScreen(null);
                    startIntro();
                });
                case "export" -> Extras.exportSettings();
                case "import" -> Extras.importSettings();
                case "updateHint" -> settings.updateHint = !settings.updateHint;
                case "book:0" -> settings.bookSize = 100;
                case "book:+" -> settings.bookSize = Math.min(100, settings.bookSize + 10);
                case "book:-" -> settings.bookSize = Math.max(50, settings.bookSize - 10);
                case "nameAlarm" -> settings.nameAlarm = !settings.nameAlarm;
                case "openWords" -> later(() -> openScreen(new Extras.WordsScreen()));
                case "openSearch" -> later(() -> openScreen(new Extras.SearchScreen()));
                case "openNotes" -> later(() -> openScreen(new Extras.NotesScreen()));
                case "openCommands" -> later(() -> openScreen(new Extras.CommandScreen()));
                case "crosshair" -> settings.crosshair = !settings.crosshair;
                case "openLook", "openLook2" -> later(() -> openScreen(new LookScreen()));
                case "outline" -> settings.blockOutline = !settings.blockOutline;
                case "page:-" -> orderPage--;
                case "page:+" -> orderPage++;
                case "clearStats", "clearOrders" -> {
                    if (System.currentTimeMillis() < confirmUntil) {
                        if (id.equals("clearStats")) settings.stats.clear();
                        else settings.orders.clear();
                        confirmUntil = 0;
                    } else {
                        confirmUntil = System.currentTimeMillis() + 3000;
                    }
                }
                case "welcome" -> settings.welcome = !settings.welcome;
                case "awayMinutes" -> settings.awayMinutes = switch (settings.awayMinutes) {
                    case 2 -> 5;
                    case 5 -> 10;
                    case 10 -> 30;
                    default -> 2;
                };
                case "openReport" -> later(() -> openScreen(new Away.ReportScreen()));
                default -> { }
            }
            // Import ersetzt das ganze Objekt und speichert selbst
            if (!id.equals("import")) settings.save();
        }
    }

    // ---------- Privater Chat ----------

    /** Private Nachrichten (MSG/PN) und TPA-Meldungen. Normale Chatnachrichten passen nicht. */
    private static final Pattern[] PRIVATE = {
            Pattern.compile("^.{0,12}»\\s*(Du hast [.*]?\\w{1,16}|[.*]?\\w{1,16} hat dir) eine TPA geschickt.*",
                    Pattern.DOTALL),
            Pattern.compile("^\\s*\\[[^\\]]{0,40}(->|→|➜)[^\\]]{0,40}\\].*"),
            Pattern.compile("^\\s*\\[?(MSG|PN|Nachricht)\\]?\\s*[|:»]?\\s.*", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(Von|An|From|To) [.*]?\\w{1,16}\\s*[:»].*"),
            Pattern.compile("^[.*]?\\w{1,16} (whispers to you|flüstert dir zu).*"),
            Pattern.compile("^(You whisper to|Du flüsterst) .*"),
            Pattern.compile("^\\W{0,4}TPA\\]?\\s*[|:»➜].*", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Pattern.compile(".*(/tpaccept|/tpdeny|/tpacancel|/tpyes|/tpno).*", Pattern.CASE_INSENSITIVE),
            Pattern.compile(".*(teleport(ations|ier)?[ -]?(anfrage|request)|tpa[ -]?(anfrage|request)).*",
                    Pattern.CASE_INSENSITIVE),
            Pattern.compile(".*(möchte sich zu dir teleportieren|möchte,? dass du dich zu|"
                    + "has requested (to teleport|that you teleport)).*", Pattern.CASE_INSENSITIVE)};

    // TryCity: "✉MSG an Name » Text" (gesendet), "✉MSG Name » Text" (erhalten), "TPA » ..."
    // Das MSG-Symbol kann ein Sonderzeichen aus dem Texturenpaket sein.
    private static final Pattern MSG_SENT = Pattern.compile(
            "^\\s*(?<badge>[^\\x00-\\x7F»]{1,8}|[^\\w\\s]{0,3}\\s*MSG)\\s*an (?<name>[.*]?\\w{1,16}) » (?<text>.*)$");
    private static final Pattern MSG_PLAIN = Pattern.compile(
            "^\\s*(?:\\x{C00CA}|[^\\w\\s]{0,3}\\s*MSG)\\s*(?<name>[.*]?\\w{1,16}) » (?<text>.*)$");

    private record Tone(String de, String en, java.util.function.Supplier<net.minecraft.sounds.SoundEvent> sound,
                        float pitch) {}

    private static final Tone[] TONES = {
            new Tone("Pling", "Pling", () -> SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f),
            new Tone("Glocke", "Bell", () -> SoundEvents.NOTE_BLOCK_BELL.value(), 1.2f),
            new Tone("Klangspiel", "Chime", () -> SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2f),
            new Tone("Harfe", "Harp", () -> SoundEvents.NOTE_BLOCK_HARP.value(), 1.4f),
            new Tone("Xylofon", "Xylophone", () -> SoundEvents.NOTE_BLOCK_XYLOPHONE.value(), 1.3f),
            new Tone("8-Bit", "8-bit", () -> SoundEvents.NOTE_BLOCK_BIT.value(), 1.4f),
            new Tone("Kristall", "Crystal", () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f),
            new Tone("Level up", "Level up", () -> SoundEvents.PLAYER_LEVELUP, 1.5f),
            new Tone("Treffer", "Hit", () -> SoundEvents.ARROW_HIT_PLAYER, 1.0f),
            new Tone("Dorfbewohner", "Villager", () -> SoundEvents.VILLAGER_YES, 1.1f)};

    private static int toneIndex() {
        return Math.floorMod(settings.msgTone, TONES.length);
    }

    private static void playTone(LocalPlayer player) {
        playTone(player, toneIndex());
    }

    static void playTone(LocalPlayer player, int index) {
        Tone tone = TONES[Math.floorMod(index, TONES.length)];
        player.playSound(tone.sound().get(), 1f, tone.pitch());
    }

    private static final Pattern TPA_TO_ME = Pattern.compile("^.{0,12}»\\s*[.*]?\\w{1,16} hat dir eine TPA geschickt");
    private static String msgName;    // Gegenüber der gerade gelesenen MSG
    private static boolean msgOwn;    // selbst geschickt?

    /** Erkennt MSGs im TryCity-Format und trägt sie auch ins Nachrichten-Fenster ein. */
    private static boolean readServerMsg(String line) {
        Matcher sent = MSG_SENT.matcher(line);
        if (sent.matches()) {
            // Aus gesendeten Nachrichten lernen, wie das MSG-Symbol aussieht
            String badge = sent.group("badge").trim();
            if (!badge.equals(settings.msgBadge)) {
                settings.msgBadge = badge;
                settings.save();
            }
            Messages.add(sent.group("name"), sent.group("text"), true);
            msgName = sent.group("name");
            msgOwn = true;
            return true;
        }
        Matcher received = MSG_PLAIN.matcher(line);
        if (!received.matches() && !settings.msgBadge.isEmpty()) {
            received = Pattern.compile("^\\s*" + Pattern.quote(settings.msgBadge)
                    + "\\s*(?<name>[.*]?\\w{1,16}) » (?<text>.*)$").matcher(line);
        }
        if (!received.matches()) return false;
        if (!Extras.isIgnored(received.group("name"))) {
            Messages.add(received.group("name"), received.group("text"), false);
        }
        msgName = received.group("name");
        return true;
    }

    /** Klickbarer Knopf aus einer Servernachricht, z. B. "Herholen". */
    private record Action(Component label, String command) {}

    /** Alle TPA-Knöpfe (Klick-Befehle, die mit /tp beginnen) einer Nachricht. */
    private static List<Action> actions(Component message) {
        List<Action> found = new ArrayList<>();
        Compat.visit(message, (style, part) -> {
            if (style.getClickEvent() instanceof ClickEvent.RunCommand run) {
                String command = run.command().startsWith("/") ? run.command().substring(1) : run.command();
                if (command.toLowerCase(Locale.ROOT).startsWith("tp") && !part.isBlank()
                        && found.stream().noneMatch(a -> a.command().equals(command))) {
                    found.add(new Action(Component.literal(part.trim()).setStyle(style), command));
                }
            }
            return Optional.empty();
        });
        return found;
    }

    /** Position eines gezeichneten Knopfs im extra Chat. */
    private record Hit(float x, float y, float w, float h, String command, String reply, boolean card) {
        Hit(float x, float y, float w, float h, String command, String reply) {
            this(x, y, w, h, command, reply, false);
        }
    }

    private static final List<Hit> hits = new ArrayList<>();

    /** Merkt sich, wo in einer Zeile Zeichen mit TPA-Befehl stehen. */
    private static void addHits(Font font, FormattedCharSequence row, float startX, float y, float scale) {
        int[] offset = {0};
        row.accept((index, style, codepoint) -> {
            int width = font.width(FormattedCharSequence.codepoint(codepoint, style));
            if (width > 0 && style.getClickEvent() instanceof ClickEvent.RunCommand run) {
                String command = run.command().startsWith("/") ? run.command().substring(1) : run.command();
                if (command.toLowerCase(Locale.ROOT).startsWith("tp")) {
                    hits.add(new Hit(startX + offset[0] * scale, y - scale, width * scale, 11 * scale, command, null));
                }
            }
            offset[0] += width;
            return true;
        });
    }

    /** Klick bei geöffnetem Chat: führt den Befehl des Knopfs aus. */
    private static boolean clickPrivate(double mouseX, double mouseY) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !settings.chatSplit) return false;
        for (Hit hit : hits) {
            if (mouseX >= hit.x() && mouseX < hit.x() + hit.w()
                    && mouseY >= hit.y() && mouseY < hit.y() + hit.h()) {
                if (hit.reply() == null) {
                    player.connection.sendCommand(hit.command());
                    // Beantwortet: die Karte verschwindet
                    if (hit.card()) {
                        tpaHandled = System.currentTimeMillis();
                    }
                }
                else reply(hit.reply());
                return true;
            }
        }
        return false;
    }

    /** Schreibt "/msg Name " in die offene Chat-Eingabe. Abschicken muss man selbst. */
    private static void reply(String name) {
        Screen screen = currentScreen();
        if (screen == null) return;
        for (Object child : screen.children()) {
            if (child instanceof EditBox input) {
                input.setValue("/" + config.sendCommand.replace("{name}", name).replace("{text}", ""));
                return;
            }
        }
    }

    private record Line(Component text, long time, String clock, String reply) {}

    private static final List<Line> privateLines = new ArrayList<>();
    private static float chatBoxX, chatBoxY, chatBoxW, chatBoxH;

    private static boolean isPrivate(String text) {
        for (Pattern pattern : PRIVATE) {
            if (pattern.matcher(text).matches()) return true;
        }
        return false;
    }

    private static String clockNow() {
        return ZonedDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    private static void addPrivate(Component message) {
        privateLines.add(new Line(message, System.currentTimeMillis(), clockNow(), msgName));
        if (privateLines.size() > 50) privateLines.remove(0);
    }

    /** Eine offene TPA-Anfrage mit ihren Knöpfen. */
    private record Request(String name, long time, String clock, int seconds, Action accept, Action deny,
                           Line buttons, Line notice) {}

    /** Eine gezeichnete Zeile im extra Chat. Uhrzeit und Marke nur in der ersten Zeile einer Nachricht. */
    private record Row(String clock, String badge, int badgeColor, int textX, FormattedCharSequence text,
                       String reply) {}

    private static long tpaHandled;
    private static final Pattern TPA_FROM = Pattern.compile("([.*]?\\w{1,16}) hat dir eine TPA");
    private static final Pattern TPA_DONE =
            Pattern.compile(
            "angenommen|abgelehnt|abgelaufen|keine offene|accepted|denied|expired", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECONDS = Pattern.compile("(\\d{1,3})\\s?s\\b");
    private static final int CHAT_WIDTH = 220;

    private static String plain(Component text) {
        return text.getString().replaceAll("§.|[\\uE000-\\uF8FF]", "");
    }

    private static Action find(Line line, boolean deny) {
        for (Action action : actions(line.text())) {
            String word = (action.command() + " " + action.label().getString()).toLowerCase(Locale.ROOT);
            boolean no = word.matches("(?s).*(deny|tpno|ablehn|cancel|decline).*");
            boolean yes = !no && word.matches("(?s).*(accept|tpyes|herholen|annehmen).*");
            if (deny ? no : yes) return action;
        }
        return null;
    }

    /** Die neueste noch offene TPA-Anfrage, sonst null. */
    private static Request openRequest(long now) {
        for (int i = privateLines.size() - 1; i >= 0; i--) {
            Line line = privateLines.get(i);
            if (now - line.time() > 180_000 || line.time() <= tpaHandled) break;
            Action accept = find(line, false), deny = find(line, true);
            // Eine spätere Meldung "angenommen/abgelehnt/abgelaufen" beendet die Anfrage
            if (accept == null) {
                if (line.reply() == null && TPA_DONE.matcher(plain(line.text())).find()) return null;
                continue;
            }
            Matcher left = SECONDS.matcher(plain(line.text()));
            int seconds = left.find() ? Integer.parseInt(left.group(1)) : 60;
            if (now - line.time() >= seconds * 1000L) return null;
            String name = null;
            Line notice = null;
            for (int j = i; j >= 0 && j >= i - 3; j--) {
                Matcher from = TPA_FROM.matcher(plain(privateLines.get(j).text()));
                if (from.find() && line.time() - privateLines.get(j).time() < 3000) {
                    name = from.group(1);
                    notice = privateLines.get(j);
                    break;
                }
            }
            return new Request(name == null ? t("Jemand", "Someone") : name, line.time(), line.clock(), seconds,
                    accept, deny, line, notice);
        }
        return null;
    }

    /** Macht aus einer Servernachricht Zeilen mit Marke "MSG" oder "TPA". */
    private static void addRows(Font font, Line line, List<Row> rows) {
        String raw = line.text().getString().replaceAll("§.", "");
        String clock = settings.chatTimes ? line.clock() : null;
        String badge = null;
        int color = 0;
        Component text = line.text();
        Matcher sent = MSG_SENT.matcher(raw);
        Matcher received = MSG_PLAIN.matcher(raw);
        if (!received.matches() && !settings.msgBadge.isEmpty()) {
            received = Pattern.compile("^\\s*" + Pattern.quote(settings.msgBadge)
                    + "\\s*(?<name>[.*]?\\w{1,16}) » (?<text>.*)$").matcher(raw);
        }
        if (sent.matches()) {
            badge = "MSG";
            color = 0xFF7A4A9A;
            text = Component.literal("§7" + t("an ", "to ") + "§6" + sent.group("name") + "§7: §f" + sent.group("text"));
        } else if (received.matches()) {
            badge = "MSG";
            color = 0xFF7A4A9A;
            text = Component.literal("§6" + received.group("name") + "§7: §f" + received.group("text"));
        } else if (actions(line.text()).isEmpty() && plain(line.text()).contains("TPA")) {
            badge = "TPA";
            color = 0xFF2F6FB5;
            String body = plain(line.text()).strip().replaceFirst("^.{0,12}»\\s*", "")
                    .replace("angenommen", "§aangenommen§f").replace("abgelehnt", "§cabgelehnt§f");
            text = Component.literal("§f" + body);
        }
        int textX = 4;
        if (clock != null) textX += font.width(clock) + 9;
        if (badge != null) textX += font.width(badge) + 9;
        boolean first = true;
        for (FormattedCharSequence part : font.split(text, CHAT_WIDTH - textX - 2)) {
            if (blank(part)) continue;
            rows.add(new Row(first ? clock : null, first ? badge : null, color, textX, part, line.reply()));
            first = false;
        }
    }

    private static boolean blank(FormattedCharSequence row) {
        return row.accept((index, style, codepoint) ->
                Character.isWhitespace(codepoint) || codepoint >= 0xE000 && codepoint <= 0xF8FF);
    }

    /** Fläche mit abgerundeten Ecken. */
    private static void pill(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 1, y, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    private static int badge(GuiGraphicsExtractor g, Font font, int x, int y, String text, int color) {
        int w = font.width(text) + 6;
        pill(g, x, y, w, 11, color);
        g.text(font, text, x + 3, y + 2, 0xFFFFFFFF);
        return w;
    }

    /** Das weinrote Band mit dem Titel. */
    private static void banner(GuiGraphicsExtractor g, Font font) {
        String title = t("Privat: MSG & TPA", "Private: MSG & TPA");
        int w = font.width(title) + 46, x = (CHAT_WIDTH - w) / 2;
        for (int i = 0; i < 14; i++) {
            int notch = Math.max(0, 4 - Math.abs(i - 7) * 2 / 3);
            g.fill(x - 10 + notch, 5 + i, x, 6 + i, 0xFF701019);
            g.fill(x + w, 5 + i, x + w + 10 - notch, 6 + i, 0xFF701019);
        }
        g.fill(x, 0, x + w, 17, 0xFF8E2B38);
        g.fill(x, 0, x + w, 1, 0xFFB8505A);
        g.fill(x, 16, x + w, 17, 0xFF4A1018);
        g.fill(x + 2, 2, x + w - 2, 3, 0xFFE6BD55);
        g.fill(x + 2, 14, x + w - 2, 15, 0xFFE6BD55);
        g.item(new ItemStack(Items.WRITABLE_BOOK), x + 3, 0);
        g.item(new ItemStack(Items.ENDER_PEARL), x + w - 19, 0);
        g.text(font, title, x + 23, 5, 0xFFFFE9B0);
    }

    /** Großer Knopf; bei offenem Chat anklickbar. */
    private static void tpaButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, String label,
                                  int dark, int mid, int light, ItemStack icon) {
        pill(g, x, y + 2, w, 17, dark);
        pill(g, x + 1, y + 1, w - 2, 15, mid);
        g.fill(x + 3, y + 1, x + w - 3, y + 2, light);
        int start = x + (w - font.width(label) - 19) / 2;
        g.item(icon, start, y + 1);
        g.text(font, label, start + 19, y + 5, 0xFFFFFFFF);
    }

    /** Das extra Chatfenster ohne Hintergrund. preview = beim Verschieben immer anzeigen. */
    private static void drawPrivateChat(GuiGraphicsExtractor g, boolean preview) {
        if (!settings.chatSplit && !preview) return;
        Minecraft client = Minecraft.getInstance();
        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();
        // Bei offenem Chat alles zeigen, sonst nur die letzten 60 Sekunden
        boolean open = preview || currentScreen() instanceof ChatScreen;
        long now = System.currentTimeMillis();

        // Rechts neben dem normalen Chat (der ist etwa 326 breit)
        float scale = settings.chatSize / 100f;
        int width = CHAT_WIDTH;
        if (settings.chatX < 0) scale = Math.min(scale, Math.max(0.5f, (screenW - 336f) / width));

        Font font = client.font;
        Request request = preview
                ? new Request("Alex", now - 12_000, clockNow(), 60,
                        new Action(Component.literal(t("Herholen", "Accept")), "tpaccept"),
                        new Action(Component.literal(t("Ablehnen", "Deny")), "tpdeny"), null, null)
                : openRequest(now);
        List<Row> rows = new ArrayList<>();
        for (Line line : privateLines) {
            // Ohne offenen Chat verschwinden Nachrichten nach 10 Sekunden; die TPA-Karte bleibt
            if (!open && now - line.time() > 10_000) continue;
            // Die Anfrage mit den Server-Knöpfen zeigt nur die Karte, auch nachdem sie vorbei ist
            if (find(line, false) != null || request != null && line == request.notice()) continue;
            addRows(font, line, rows);
        }
        if (preview && rows.isEmpty()) {
            addRows(font, new Line(Component.literal("✉MSG Steve » " + t("Hallo!", "Hi!")), now, clockNow(), "Steve"),
                    rows);
        }
        hits.clear();
        if (rows.isEmpty() && request == null) return;
        int max = open ? 14 : 6;
        if (rows.size() > max) rows = rows.subList(rows.size() - max, rows.size());

        boolean hint = request != null && !open;
        int height = 21 + (request == null ? 0 : hint ? 70 : 60) + rows.size() * 13;
        float w = width * scale, h = height * scale;
        float x = settings.chatX < 0 ? 332 : (float) (settings.chatX * screenW);
        // Die Position merkt sich die Unterkante, damit neue Zeilen nach oben wachsen
        float bottom = settings.chatY < 0 ? screenH - 40 : (float) (settings.chatY * screenH);
        x = Math.max(0, Math.min(x, screenW - w));
        float y = Math.max(0, Math.min(bottom, screenH) - h);
        chatBoxX = x;
        chatBoxY = y;
        chatBoxW = w;
        chatBoxH = h;

        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        banner(g, font);
        int rowY = 21;
        if (request != null) {
            pill(g, 4, rowY, 24, 24, 0xFF8A6420);
            pill(g, 5, rowY + 1, 22, 22, 0xFFF0D27A);
            g.item(new ItemStack(Items.ENDER_PEARL), 8, rowY + 4);
            badge(g, font, 32, rowY, "TPA", 0xFF2F6FB5);
            if (settings.chatTimes) {
                badge(g, font, width - 10 - font.width(request.clock()), rowY, request.clock(), 0xFF8A6420);
            }
            g.text(font, "§6" + request.name() + " §f" + t("schickt dir eine TPA", "sent you a TPA"),
                    32, rowY + 14, 0xFFFFFFFF);

            // Zeitbalken: so lange gilt die Anfrage noch
            long leftMillis = Math.max(0, request.seconds() * 1000L - (now - request.time()));
            int barW = width - 34, filled = (int) (barW * leftMillis / (request.seconds() * 1000L));
            g.fill(4, rowY + 28, 4 + barW, rowY + 32, 0xFF1D232E);
            g.fill(4, rowY + 28, 4 + filled, rowY + 32, 0xFF2F9D62);
            g.fill(4, rowY + 28, 4 + filled, rowY + 29, 0xFF6FD39B);
            g.text(font, (leftMillis + 999) / 1000 + "s", 8 + barW, rowY + 26, 0xFFCFD8E6);

            int buttonY = rowY + 36;
            int buttonW = request.deny() == null ? width - 8 : (width - 12) / 2;
            tpaButton(g, font, 4, buttonY, buttonW, t("Herholen", "Accept"),
                    0xFF14532D, 0xFF2F9D62, 0xFF7FE0AB, new ItemStack(Items.EMERALD));
            if (request.deny() != null) {
                tpaButton(g, font, 8 + buttonW, buttonY, buttonW,
                        t("Ablehnen", "Deny"),
                        0xFF4A0C0C, 0xFFB13A3A, 0xFFEE8A80, new ItemStack(Items.REDSTONE));
            }
            if (open && !preview) {
                hits.add(new Hit(x + 4 * scale, y + buttonY * scale, buttonW * scale, 19 * scale,
                        request.accept().command(), null, true));
                if (request.deny() != null) {
                    hits.add(new Hit(x + (8 + buttonW) * scale, y + buttonY * scale, buttonW * scale, 19 * scale,
                            request.deny().command(), null, true));
                }
            }
            rowY += 60;
            if (hint) {
                g.text(font, t("Chat öffnen (T), dann klicken", "Open chat (T), then click"), 4, rowY - 1,
                        0xFFCFD8E6);
                rowY += 10;
            }
        }
        for (Row row : rows) {
            int left = 4;
            if (row.clock() != null) left += badge(g, font, left, rowY, row.clock(), 0xFF8A6420) + 3;
            if (row.badge() != null) badge(g, font, left, rowY, row.badge(), row.badgeColor());
            g.text(font, row.text(), row.textX(), rowY + 2, 0xFFFFFFFF);
            // Knöpfe im Text des Servers bleiben anklickbar
            if (open && !preview) {
                addHits(font, row.text(), x + row.textX() * scale, y + (rowY + 2) * scale, scale);
                if (row.reply() != null && settings.quickReply) {
                    hits.add(new Hit(x, y + rowY * scale, w, 12 * scale, null, row.reply()));
                }
            }
            rowY += 13;
        }
        g.pose().popMatrix();
    }

    /** Den extra Chat mit der Maus verschieben. */
    private static final class ChatMoveScreen extends Screen {
        private boolean wasDown = true, dragging;
        private float dragX, dragY;

        ChatMoveScreen() {
            super(Component.literal(t("Chat verschieben", "Move chat")));
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(t("Fertig", "Done")),
                    b -> openScreen(new SettingsScreen())).bounds(width / 2 - 100, 20, 96, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Zurücksetzen", "Reset")), b -> {
                settings.chatSize = 100;
                settings.chatX = -1;
                settings.chatY = -1;
                settings.save();
            }).bounds(width / 2 + 4, 20, 96, 20).build());
        }

        void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            drawPrivateChat(g, true);
            boolean down = Keys.leftMouse();
            if (down && !wasDown && mouseX >= chatBoxX && mouseX < chatBoxX + chatBoxW
                    && mouseY >= chatBoxY && mouseY < chatBoxY + chatBoxH) {
                dragging = true;
                dragX = mouseX - chatBoxX;
                dragY = mouseY - (chatBoxY + chatBoxH);
            }
            if (dragging && down) {
                settings.chatX = Math.max(0, mouseX - dragX) / width;
                settings.chatY = Math.max(0, mouseY - dragY) / height;
            } else if (dragging) {
                dragging = false;
                settings.save();
            }
            wasDown = down;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    // ---------- Inventarwert, Totem-Zähler, Rüstungs-Warnung, Preisalarm ----------

    /** Sell-Wert oben im Inventar bzw. in Kisten. */
    private static void drawValues(GuiGraphicsExtractor g, AbstractContainerScreen<?> screen) {
        Minecraft client = Minecraft.getInstance();
        if (!settings.inventoryValue || settings.pvpMode || !onTryCity() || client.player == null) return;
        String title = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (title.contains("duell") || title.contains("duel")) return;
        double own = 0;
        for (int i = 0; i < client.player.getInventory().getContainerSize(); i++) {
            own += value(client.player.getInventory().getItem(i));
        }
        String text = t("Inventar: $", "Inventory: $") + compact(own);
        // Nur echte Kisten, Shulker und Enderkisten, keine Server-Menüs wie AH oder Order
        boolean storage = screen.getMenu() instanceof net.minecraft.world.inventory.ShulkerBoxMenu
                || title.startsWith("ender") || title.startsWith("shulker")
                || screen.getTitle().getContents() instanceof TranslatableContents words
                && words.getKey().startsWith("container.") && !words.getKey().equals("container.crafting");
        if (storage) {
            double chest = 0;
            for (Slot slot : screen.getMenu().slots) {
                if (slot.container != client.player.getInventory()) chest += value(slot.getItem());
            }
            if (chest > 0) text = t("Kiste: $", "Chest: $") + compact(chest) + "  |  " + text;
        }
        int width = client.font.width(text) + 10;
        int x = (screen.width - width) / 2;
        g.nextStratum();
        PopScreen.box(g, x, 3, width, 15, 0xE6121016, Extras.accent());
        g.text(client.font, text, x + 5, 7, GOLD);
    }

    private static double value(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Prices.Price price = Prices.get(itemId(stack));
        double sum = price == null ? 0 : price.now() * stack.getCount();
        // Shulker (auch in Kisten oder im Inventar): den Inhalt mitzählen
        var inside = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
        if (inside != null) {
            sum += inside.nonEmptyItemCopyStream().mapToDouble(TryCore::value).sum() * stack.getCount();
        }
        return sum;
    }

    // ---------- Begrüßung beim Joinen ----------

    private static final long INTRO_MILLIS = 4600;
    private static long introStart = -1;
    private static boolean introShown, introChimed;

    /** Startet die Animation einmal je Verbindung, sobald die Welt zu sehen ist. */
    private static void introTick(Minecraft client) {
        if (client.getConnection() == null) {
            introShown = false;
            introStart = -1;
            return;
        }
        // Zweiter Klang in dem Moment, in dem T und C zusammentreffen
        if (introStart >= 0 && !introChimed && System.currentTimeMillis() - introStart > 950
                && client.player != null) {
            introChimed = true;
            client.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1f, 0.8f);
        }
        if (introShown || !settings.joinAnim || !onTryCity() || client.player == null || client.level == null
                || currentScreen() != null) return;
        introShown = true;
        startIntro();
    }

    private static void startIntro() {
        introStart = System.currentTimeMillis();
        introChimed = false;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) player.playSound(SoundEvents.BEACON_ACTIVATE, 0.6f, 1.3f);
    }

    /** 0 bis 1 zwischen den Zeitpunkten from und to (Sekunden). */
    private static float phase(float time, float from, float to) {
        return Math.max(0, Math.min(1, (time - from) / (to - from)));
    }

    /** Weich auslaufende Bewegung. */
    private static float ease(float p) {
        return 1 - (1 - p) * (1 - p) * (1 - p);
    }

    private static Identifier introTexture(String name) {
        return Identifier.fromNamespaceAndPath("trycore", "textures/gui/intro/" + name + ".png");
    }

    /** Eine Ebene des Logos, mittig auf (cx, cy). */
    private static void layer(GuiGraphicsExtractor g, String name, float cx, float cy, int w, int h,
                              float scale, float alpha) {
        if (alpha < 0.02f) return;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(scale, scale);
        int opacity = (int) (255 * Math.min(1, alpha));
        Compat.blit(g, introTexture(name + "_c"), -w / 2, -h / 2, 0f, 0f, w, h, w, h,
                withAlpha(Extras.accent() & 0xFFFFFF, opacity));
        Compat.blit(g, introTexture(name + "_w"), -w / 2, -h / 2, 0f, 0f, w, h, w, h,
                withAlpha(0xFFFFFF, opacity));
        g.pose().popMatrix();
    }

    private static void drawIntro(GuiGraphicsExtractor g) {
        if (introStart < 0) return;
        long passed = System.currentTimeMillis() - introStart;
        if (passed >= INTRO_MILLIS) {
            introStart = -1;
            return;
        }
        Minecraft client = Minecraft.getInstance();
        Font font = client.font;
        int width = client.getWindow().getGuiScaledWidth();
        int height = client.getWindow().getGuiScaledHeight();
        float time = passed / 1000f;
        float out = 1 - phase(time, 3.9f, 4.6f);
        // Logo im Format 640 x 520
        int w = (int) Math.min(width * 0.5f, height * 0.64f * 640 / 520), h = w * 520 / 640;
        float cx = width / 2f, cy = height * 0.43f;
        float zoom = 1 + 0.03f * phase(time, 0, 4) + 0.06f * phase(time, 3.9f, 4.6f);
        float flash = Math.max(0, 1 - Math.abs(time - 1.0f) / 0.3f);

        g.nextStratum();
        g.fill(0, 0, width, height, withAlpha(0x04060E, (int) (215 * phase(time, 0, 0.45f) * out)));
        layer(g, "glow", cx, cy, w, w, 1.5f + 0.25f * flash, (0.42f * phase(time, 0, 0.9f) + 0.35f * flash) * out);

        // Schwebende Lichtpunkte
        float dots = phase(time, 0.3f, 1.2f) * out;
        for (int i = 0; i < 30; i++) {
            float seed = i * 0.618034f % 1, part = (time * (0.09f + i % 5 * 0.025f) + seed) % 1;
            float x = cx + (seed - 0.5f) * w * 1.9f, y = cy + h * 0.75f - part * h * 1.5f;
            int size = 3 + i % 4;
            layer(g, "dot", x, y, size, size, 1, (float) Math.sin(part * Math.PI) * 0.8f * dots);
        }

        // Ring hinten, dann T von links oben und C von rechts unten, dann Ring vorne
        float ring = ease(phase(time, 0.95f, 1.6f));
        float ringScale = zoom * (1.22f - 0.22f * ring);
        layer(g, "back", cx, cy, w, h, ringScale, ring * out);
        float t = ease(phase(time, 0.25f, 0.95f)), fade = phase(time, 0.25f, 0.65f) * out;
        layer(g, "t", cx - (1 - t) * w * 0.42f, cy - (1 - t) * h * 0.14f, w, h, zoom, fade);
        layer(g, "c", cx + (1 - t) * w * 0.42f, cy + (1 - t) * h * 0.14f, w, h, zoom, fade);
        layer(g, "front", cx, cy, w, h, ringScale, ring * out);
        float word = ease(phase(time, 1.15f, 1.85f));
        layer(g, "word", cx, cy + (1 - word) * h * 0.09f, w, h, zoom, word * out);
        layer(g, "shine", cx, cy, w, h, zoom, 0.6f * flash * out);

        // Schraeger Lichtstreifen, der ueber das Logo wandert
        float sweep = phase(time, 2.1f, 3.0f);
        if (sweep > 0 && sweep < 1) {
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().scale(zoom, zoom);
            int rows = 24, slices = 11, step = Math.max(1, w / 110);
            for (int row = 0; row < rows; row++) {
                int y0 = row * h / rows, y1 = (row + 1) * h / rows;
                int start = (int) (-w * 0.25f + sweep * w * 1.5f - row * w * 0.008f);
                for (int i = 0; i < slices; i++) {
                    int x = start + i * step;
                    if (x < 0 || x + step > w) continue;
                    float strength = 1 - Math.abs(i - slices / 2) / (slices / 2f + 1);
                    Compat.blit(g, introTexture("shine_c"), -w / 2 + x, -h / 2 + y0,
                            x, y0, step, y1 - y0, w, h,
                            withAlpha(Extras.accent() & 0xFFFFFF, (int) (150 * strength * out)));
                    Compat.blit(g, introTexture("shine_w"), -w / 2 + x, -h / 2 + y0,
                            x, y0, step, y1 - y0, w, h, withAlpha(0xFFFFFF, (int) (150 * strength * out)));
                }
            }
            g.pose().popMatrix();
        }

        // Begruessung mit weit gesetzten Buchstaben
        float hello = phase(time, 1.9f, 2.6f) * out;
        if (hello < 0.04f) return;
        String text = t("WILLKOMMEN AUF TRYCITY", "WELCOME TO TRYCITY");
        int total = font.width(text) + (text.length() - 1) * 2;
        int y = (int) (cy + h / 2f * 0.96f) + 8;
        float x = cx - total / 2f;
        for (int i = 0; i < text.length(); i++) {
            String letter = text.substring(i, i + 1);
            g.text(font, letter, (int) x, y, withAlpha(0xDCE6FA, (int) (255 * hello)));
            x += font.width(letter) + 2;
        }
        int line = (int) (46 * ease(phase(time, 2.0f, 2.8f)));
        int left = (int) (cx - total / 2f) - 8, right = (int) (cx + total / 2f) + 8;
        g.fill(left - line, y + 3, left, y + 4, withAlpha(Extras.accent() & 0xFFFFFF, (int) (255 * hello)));
        g.fill(right, y + 3, right + line, y + 4, withAlpha(Extras.accent() & 0xFFFFFF, (int) (255 * hello)));
    }

    private static void drawHud(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null || player.isSpectator()) return;
        int width = client.getWindow().getGuiScaledWidth();
        int height = client.getWindow().getGuiScaledHeight();

        if (settings.effectTimer && !(currentScreen() instanceof EffectMoveScreen)) drawEffects(g, false);

        // Beim Verschieben zeichnet das Menü den Zähler selbst
        if (settings.totemCounter && !(currentScreen() instanceof TotemMoveScreen)) drawTotems(g);

        // Klein am linken Rand: nur Symbol und Rest-Haltbarkeit
        int y = height / 2 - 40;
        if (settings.armorWarn) {
            for (EquipmentSlot slot : new EquipmentSlot[]{
                    EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                y = warnBroken(g, player.getItemBySlot(slot), y);
            }
        }
        if (settings.toolWarn) {
            // Werkzeuge und Waffen in der Hotbar und in der Off-Hand
            for (int i = 0; i < 10; i++) {
                ItemStack stack = i < 9 ? player.getInventory().getItem(i)
                        : player.getItemBySlot(EquipmentSlot.OFFHAND);
                var worn = stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
                if (worn != null && worn.slot().isArmor()) continue;
                y = warnBroken(g, stack, y);
            }
        }
    }

    /** Zeichnet die Warnung, wenn das Teil fast kaputt ist, und gibt die nächste Höhe zurück. */
    private static int warnBroken(GuiGraphicsExtractor g, ItemStack stack, int y) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return y;
        int left = stack.getMaxDamage() - stack.getDamageValue();
        if (left * 100 > stack.getMaxDamage() * settings.armorPercent) return y;
        g.item(stack, 3, y);
        g.text(Minecraft.getInstance().font, "⚠ " + left, 22, y + 4, 0xFFFF6E64);
        return y + 18;
    }

    private static float effectBoxX, effectBoxY, effectBoxW, effectBoxH;

    private record Effect(String name, String time, int color, boolean ending) {}

    /** Liste der aktiven Effekte mit Restzeit. preview = Beispiele zeigen, falls keiner aktiv ist. */
    private static void drawEffects(GuiGraphicsExtractor g, boolean preview) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null) return;
        List<Effect> list = new ArrayList<>();
        for (MobEffectInstance active : player.getActiveEffects()) {
            String name = active.getEffect().value().getDisplayName().getString();
            int level = active.getAmplifier() + 1;
            if (level > 1) name += " " + (level <= 5 ? new String[]{"II", "III", "IV", "V"}[level - 2] : level);
            int seconds = active.getDuration() / 20;
            String time = active.isInfiniteDuration() ? "∞"
                    : String.format("%d:%02d", seconds / 60, seconds % 60);
            list.add(new Effect(name, time, active.getEffect().value().getColor(),
                    !active.isInfiniteDuration() && seconds < 10));
        }
        if (list.isEmpty() && preview) {
            list.add(new Effect(t("Stärke II", "Strength II"), "1:30", 0xFFC700, false));
            list.add(new Effect(t("Schnelligkeit", "Speed"), "0:08", 0x33EBFF, true));
        }
        if (list.isEmpty()) return;

        Font font = client.font;
        int w = 60;
        for (Effect effect : list) w = Math.max(w, font.width(effect.name()) + font.width(effect.time()) + 18);
        int h = list.size() * 13;
        float scale = settings.effectSize / 100f;
        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();
        float x = settings.effectX < 0 ? 3 : (float) (settings.effectX * screenW);
        float y = settings.effectY < 0 ? screenH / 2f + 40 : (float) (settings.effectY * screenH);
        x = Math.max(0, Math.min(x, screenW - w * scale));
        y = Math.max(0, Math.min(y, screenH - h * scale));
        effectBoxX = x;
        effectBoxY = y;
        effectBoxW = w * scale;
        effectBoxH = h * scale;

        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        int rowY = 0;
        for (Effect effect : list) {
            g.fill(0, rowY, w, rowY + 12, 0x90000000);
            g.fill(0, rowY, 2, rowY + 12, 0xFF000000 | effect.color());
            g.text(font, effect.name(), 6, rowY + 2, 0xFFFFFFFF);
            g.text(font, effect.time(), w - 4 - font.width(effect.time()), rowY + 2,
                    effect.ending() ? 0xFFFF6E64 : 0xFFB8B8C4);
            rowY += 13;
        }
        g.pose().popMatrix();
    }

    /** Effekt-Timer verschieben und Größe ändern. */
    private static final class EffectMoveScreen extends Screen {
        private boolean wasDown = true, dragging;
        private float dragX, dragY;

        EffectMoveScreen() {
            super(Component.literal(t("Effekt-Timer anpassen", "Adjust effect timer")));
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(t("Kleiner", "Smaller")), b -> resize(-10))
                    .bounds(width / 2 - 130, 20, 62, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Größer", "Larger")), b -> resize(10))
                    .bounds(width / 2 - 64, 20, 62, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Zurücksetzen", "Reset")), b -> {
                settings.effectSize = 100;
                settings.effectX = -1;
                settings.effectY = -1;
                settings.save();
            }).bounds(width / 2 + 2, 20, 80, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Fertig", "Done")),
                    b -> openScreen(new SettingsScreen())).bounds(width / 2 + 86, 20, 44, 20).build());
        }

        private void resize(int step) {
            settings.effectSize = Math.max(50, Math.min(200, settings.effectSize + step));
            settings.save();
        }

        void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            drawEffects(g, true);
            String size = t("Größe: ", "Size: ") + settings.effectSize + " %";
            g.text(Minecraft.getInstance().font, size, (width - Minecraft.getInstance().font.width(size)) / 2,
                    46, 0xFFFFFFFF);
            boolean down = Keys.leftMouse();
            if (down && !wasDown && mouseX >= effectBoxX && mouseX < effectBoxX + effectBoxW
                    && mouseY >= effectBoxY && mouseY < effectBoxY + effectBoxH) {
                dragging = true;
                dragX = mouseX - effectBoxX;
                dragY = mouseY - effectBoxY;
            }
            if (dragging && down) {
                settings.effectX = Math.max(0, mouseX - dragX) / width;
                settings.effectY = Math.max(0, mouseY - dragY) / height;
            } else if (dragging) {
                dragging = false;
                settings.save();
            }
            wasDown = down;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    private static final int TOTEM_W = 36, TOTEM_H = 18;
    private static int totemX, totemY;

    private static void drawTotems(GuiGraphicsExtractor g) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null) return;
        int width = client.getWindow().getGuiScaledWidth();
        int height = client.getWindow().getGuiScaledHeight();
        int totems = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.TOTEM_OF_UNDYING)) totems += stack.getCount();
        }
        // Gespeicherte Position (Anteil am Bildschirm), sonst rechts neben der Hotbar
        int x = settings.totemX < 0 ? width / 2 + 120 : (int) (settings.totemX * width);
        int y = settings.totemY < 0 ? height - 19 : (int) (settings.totemY * height);
        totemX = Math.max(0, Math.min(x, width - TOTEM_W));
        totemY = Math.max(0, Math.min(y, height - TOTEM_H));
        g.item(new ItemStack(Items.TOTEM_OF_UNDYING), totemX, totemY);
        g.text(client.font, "x" + totems, totemX + 18, totemY + 5, totems == 0 ? 0xFFFF6E64 : 0xFFFFFFFF);
    }

    /** Den Totem-Zähler mit der Maus verschieben. */
    private static final class TotemMoveScreen extends Screen {
        private boolean wasDown = true, dragging;
        private int dragX, dragY;

        TotemMoveScreen() {
            super(Component.literal(t("Totem-Zähler verschieben", "Move totem counter")));
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(t("Fertig", "Done")),
                    b -> openScreen(new SettingsScreen())).bounds(width / 2 - 100, 20, 96, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Zurücksetzen", "Reset")), b -> {
                settings.totemX = -1;
                settings.totemY = -1;
                settings.save();
            }).bounds(width / 2 + 4, 20, 96, 20).build());
        }

        void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            drawTotems(g);
            PopScreen.box(g, totemX - 2, totemY - 2, TOTEM_W + 4, TOTEM_H + 4, 0, Extras.accent());
            boolean down = Keys.leftMouse();
            if (down && !wasDown && mouseX >= totemX - 2 && mouseX < totemX + TOTEM_W + 2
                    && mouseY >= totemY - 2 && mouseY < totemY + TOTEM_H + 2) {
                dragging = true;
                dragX = mouseX - totemX;
                dragY = mouseY - totemY;
            }
            if (dragging && down) {
                settings.totemX = Math.max(0, mouseX - dragX) / (double) width;
                settings.totemY = Math.max(0, mouseY - dragY) / (double) height;
            } else if (dragging) {
                dragging = false;
                settings.save();
            }
            wasDown = down;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    private static int alarmTicks;
    private static final java.util.Set<String> announced = new java.util.HashSet<>();

    /** Alle 5 Sekunden prüfen, ob ein Wunschpreis erreicht ist. */
    private static void alarmTick(Minecraft client) {
        if (++alarmTicks < 100) return;
        alarmTicks = 0;
        if (!settings.alarmsOn || client.player == null || !onTryCity()) return;
        settings.alarms.forEach((id, alarm) -> {
            Prices.Price price = Prices.get(id);
            if (price == null) return;
            if (price.now() < alarm.target) {
                announced.remove(id);
            } else if (announced.add(id)) {
                client.player.sendSystemMessage(Component.literal("§d[TryCore] §f" + alarm.name
                        + t(" kostet jetzt §a$", " is now §a$") + money(price.now())
                        + t(" §7(dein Ziel: $", " §7(your target: $") + money(alarm.target) + ")"));
            }
        });
    }

    private static final class Alarm {
        String name = "";
        double target;
    }

    /** Liste: Wunschpreis pro Item eintragen. */
    private static final class PetNameScreen extends Screen {
        private final int pet;

        PetNameScreen(int pet) {
            super(Component.literal(t("Haustier benennen", "Name your pet")));
            this.pet = pet;
        }

        @Override
        protected void init() {
            int w = 200, x = (width - w) / 2;
            EditBox box = new EditBox(font, x, height / 2 - 16, w, 20, Component.literal("Name"));
            box.setMaxLength(20);
            box.setValue(settings.cosPetName(pet));
            box.setResponder(text -> settings.cosPetNames.put(String.valueOf(pet), text.replace("§", "")));
            addRenderableWidget(box);
            setInitialFocus(box);
            addRenderableWidget(Button.builder(Component.literal(t("Fertig", "Done")),
                    b -> openScreen(new SettingsScreen())).bounds(x + 50, height / 2 + 14, 100, 20).build());
        }

        @Override
        public void removed() {
            settings.save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    private static final class AlarmScreen extends Screen {
        private int page;

        AlarmScreen() {
            super(Component.literal(t("TryCore Preisalarme", "TryCore Price Alerts")));
        }

        @Override
        protected void init() {
            Map<String, String> items = new TreeMap<>();
            if (minecraft.player != null) {
                for (int i = 0; i < minecraft.player.getInventory().getContainerSize(); i++) {
                    ItemStack stack = minecraft.player.getInventory().getItem(i);
                    if (stack.isEmpty()) continue;
                    items.put(itemId(stack), new ItemStack(stack.getItem()).getHoverName().getString());
                }
            }
            settings.alarms.forEach((id, alarm) -> items.put(id, alarm.name));

            List<String> ids = new ArrayList<>(items.keySet());
            int perPage = Math.max(1, (height - 70) / 22);
            int pages = Math.max(1, (ids.size() + perPage - 1) / perPage);
            page = Math.max(0, Math.min(page, pages - 1));
            int x = width / 2 - 150;
            int y = 24;
            for (int i = page * perPage; i < Math.min(ids.size(), (page + 1) * perPage); i++) {
                String id = ids.get(i);
                String name = items.get(id);
                Prices.Price price = Prices.get(id);
                String label = name + (price == null ? "" : " (Sell $" + compact(price.now()) + ")");
                // Klick auf den Namen löscht den Alarm
                addRenderableWidget(Button.builder(Component.literal(label), b -> {
                    settings.alarms.remove(id);
                    settings.save();
                    rebuildWidgets();
                }).bounds(x, y, 210, 20).build());
                EditBox box = new EditBox(font, x + 214, y, 86, 20, Component.literal(t("Ziel", "Target")));
                box.setMaxLength(10);
                Alarm existing = settings.alarms.get(id);
                if (existing != null) {
                    box.setValue(java.math.BigDecimal.valueOf(existing.target).stripTrailingZeros().toPlainString());
                }
                box.setResponder(text -> {
                    String number = text.trim().replace(',', '.');
                    if (number.matches("\\d+(\\.\\d+)?")) {
                        Alarm alarm = new Alarm();
                        alarm.name = name;
                        alarm.target = Double.parseDouble(number);
                        settings.alarms.put(id, alarm);
                    } else if (number.isEmpty()) {
                        settings.alarms.remove(id);
                    }
                    announced.remove(id);
                });
                addRenderableWidget(box);
                y += 22;
            }
            int bottom = height - 30;
            addRenderableWidget(Button.builder(Component.literal(t("< Seite", "< Page")), b -> {
                page--;
                rebuildWidgets();
            }).bounds(x, bottom, 60, 20).build());
            addRenderableWidget(Button.builder(
                    Component.literal(t("Zurück (Ziel rechts eintragen)", "Back (enter target on the right)")),
                    b -> openScreen(new SettingsScreen())).bounds(x + 64, bottom, 172, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Seite >", "Page >")), b -> {
                page++;
                rebuildWidgets();
            }).bounds(x + 240, bottom, 60, 20).build());
        }

        @Override
        public void removed() {
            settings.save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    /** Nur das Preisfenster zum Verschieben. */
    private static final class MoveScreen extends Screen {
        MoveScreen() {
            super(Component.literal(t("Fenster verschieben", "Move window")));
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal(t("Fertig", "Done")),
                    b -> openScreen(new SettingsScreen())).bounds(width / 2 - 60, height - 30, 120, 20).build());
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    /** Liste: für jedes Item "sofort" oder "2x drücken" wählen. */
    private static final class DropScreen extends Screen {
        private int page;

        DropScreen() {
            super(Component.literal(t("TryCore Drop-Schutz", "TryCore Drop Guard")));
        }

        @Override
        protected void init() {
            // Items aus dem Inventar plus alle schon geschützten
            Map<String, String> items = new TreeMap<>();
            if (minecraft.player != null) {
                for (int i = 0; i < minecraft.player.getInventory().getContainerSize(); i++) {
                    ItemStack stack = minecraft.player.getInventory().getItem(i);
                    if (stack.isEmpty()) continue;
                    items.put(itemId(stack), new ItemStack(stack.getItem()).getHoverName().getString());
                }
            }
            items.putAll(settings.doubleDrop);

            List<String> ids = new ArrayList<>(items.keySet());
            ids.sort((a, b) -> items.get(a).compareToIgnoreCase(items.get(b)));
            int perPage = Math.max(1, (height - 70) / 22);
            int pages = Math.max(1, (ids.size() + perPage - 1) / perPage);
            page = Math.max(0, Math.min(page, pages - 1));
            int x = width / 2 - 110;
            int y = 10;
            for (int i = page * perPage; i < Math.min(ids.size(), (page + 1) * perPage); i++) {
                String id = ids.get(i);
                String name = items.get(id);
                String mode = settings.doubleDrop.containsKey(id) ? t("§a2x drücken", "§apress twice") : t("§7sofort", "§7instant");
                addRenderableWidget(Button.builder(Component.literal(name + ": " + mode), b -> {
                    if (settings.doubleDrop.remove(id) == null) settings.doubleDrop.put(id, name);
                    settings.save();
                    rebuildWidgets();
                }).bounds(x, y, 220, 20).build());
                y += 22;
            }
            int bottom = height - 30;
            addRenderableWidget(Button.builder(Component.literal(t("< Seite", "< Page")), b -> {
                page--;
                rebuildWidgets();
            }).bounds(x, bottom, 60, 20).build());
            addRenderableWidget(Button.builder(
                    Component.literal(t("Zurück (", "Back (") + (page + 1) + "/" + pages + ")"),
                    b -> openScreen(new SettingsScreen())).bounds(x + 64, bottom, 92, 20).build());
            addRenderableWidget(Button.builder(Component.literal(t("Seite >", "Page >")), b -> {
                page++;
                rebuildWidgets();
            }).bounds(x + 160, bottom, 60, 20).build());
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    // Ab 26.2 liegt das offene Menü in "gui", davor direkt in Minecraft.
    // Per Reflection läuft derselbe Code auf allen Versionen.
    static Screen currentScreen() {
        Minecraft client = Minecraft.getInstance();
        try {
            try {
                return (Screen) client.gui.getClass().getMethod("screen").invoke(client.gui);
            } catch (NoSuchMethodException old) {
                return (Screen) Minecraft.class.getField("screen").get(client);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] Menü nicht gefunden", e);
        }
    }

    static void openScreen(Screen screen) {
        Minecraft client = Minecraft.getInstance();
        try {
            try {
                client.gui.getClass().getMethod("setScreen", Screen.class).invoke(client.gui, screen);
            } catch (NoSuchMethodException old) {
                Minecraft.class.getMethod("setScreen", Screen.class).invoke(client, screen);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[TryCore] Menü nicht geöffnet", e);
        }
    }

    /** Deutsch, wenn Minecraft auf Deutsch steht, sonst Englisch. */
    private static boolean german() {
        return Minecraft.getInstance().getLanguageManager().getSelected().startsWith("de");
    }

    public static String t(String de, String en) {
        return german() ? de : en;
    }

    static Locale locale() {
        return german() ? Locale.GERMANY : Locale.US;
    }

    static boolean onTryCity() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("trycity.net");
    }

    private static String money(double value) {
        NumberFormat f = NumberFormat.getNumberInstance(locale());
        f.setMaximumFractionDigits(value < 1 ? 4 : 2);
        return f.format(value);
    }

    /** Lädt die Shop-Verkaufspreise. Neue Preise gibt es um 0 und 12 Uhr (deutsche Zeit). */
    /** Verkaufte Menge im Server-Shop in den letzten 24 Stunden, je Item einzeln geladen. */
    private static final class Sales {
        private record Sold(long amount, List<Prices.Point> points, long loadedAt) {}

        private static final HttpClient HTTP = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10)).build();
        private static final Map<String, Sold> cache = new java.util.concurrent.ConcurrentHashMap<>();
        private static final Map<String, Long> tried = new HashMap<>();
        private static volatile boolean loading = false;
        private static String waiting = "";
        private static long waitingSince;

        static String text(String id) {
            Sold sold = cache.get(id);
            long now = System.currentTimeMillis();
            if (sold == null || sold.loadedAt() < Prices.lastUpdateTime()) load(id, now);
            if (sold != null) return String.format(locale(), "%,d", sold.amount());
            return !loading && tried.containsKey(id) ? "–" : t("lädt...", "loading...");
        }

        /** Längerer Verlauf für das Buch. */
        static List<Prices.Point> all(String id, List<Prices.Point> own) {
            Sold sold = cache.get(id);
            return sold != null ? sold.points() : own;
        }

        /** Preise der letzten 24 Stunden: drei Runden (vor 24 h, vor 12 h, jetzt). */
        static List<Prices.Point> day(String id, List<Prices.Point> own) {
            Sold sold = cache.get(id);
            // Bis die Webseite geantwortet hat: der selbst gemerkte Verlauf
            List<Prices.Point> all = sold != null ? sold.points() : own;
            return all.subList(Math.max(0, all.size() - 3), all.size());
        }

        private static void load(String id, long now) {
            // Erst laden, wenn die Maus kurz auf dem Item bleibt
            if (!id.equals(waiting)) {
                waiting = id;
                waitingSince = now;
            }
            if (loading || !id.startsWith("minecraft:") || now - waitingSince < 300
                    || now - tried.getOrDefault(id, 0L) < 5 * 60_000) return;
            loading = true;
            tried.put(id, now);
            String material = id.substring("minecraft:".length()).toUpperCase(Locale.ROOT);
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create("https://trycity.net/api/items/" + material + "?range=all"))
                    .header("User-Agent", "TryCore/0.44.0 (Minecraft-Mod)")
                    .timeout(Duration.ofSeconds(20)).build();
            HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            throw new IllegalStateException("HTTP " + response.statusCode());
                        }
                        // Ein Eintrag je Preisrunde (12 h): die letzten zwei sind 24 Stunden
                        var history = JsonParser.parseString(response.body()).getAsJsonObject()
                                .getAsJsonArray("history");
                        long sum = 0;
                        for (int i = Math.max(0, history.size() - 2); i < history.size(); i++) {
                            sum += history.get(i).getAsJsonObject().get("sold").getAsLong();
                        }
                        List<Prices.Point> points = new ArrayList<>();
                        DateTimeFormatter format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
                        for (int i = Math.max(0, history.size() - 9); i < history.size(); i++) {
                            JsonObject round = history.get(i).getAsJsonObject();
                            long time = java.time.LocalDateTime.parse(round.get("ts").getAsString(), format)
                                    .atZone(ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli();
                            points.add(new Prices.Point(time, round.get("price").getAsDouble()));
                        }
                        cache.put(id, new Sold(sum, List.copyOf(points), System.currentTimeMillis()));
                    })
                    .whenComplete((ok, error) -> {
                        if (error != null) System.err.println("[TryCore] Verkäufe nicht geladen: " + error.getMessage());
                        loading = false;
                    });
        }
    }

    public static final class Prices {
        public record Price(double now, double previous) {}
        /** Preis einer Preisrunde (Zeit in Millisekunden). */
        public record Point(long time, double price) {}

        public static List<Point> history(String id) {
            return history.getOrDefault(id, List.of());
        }

        private static final URI API = URI.create("https://trycity.net/api/items");
        private static final HttpClient HTTP = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10)).build();
        private static volatile Map<String, Price> prices = Map.of();
        private static volatile long loadedAt = 0;
        private static volatile Map<String, List<Point>> history = loadHistory();
        private static volatile boolean loading = false;
        private static long lastTry = 0;

        public static Price get(String id) {
            return prices.get(id);
        }

        /** Wird nur vom Client-Thread aufgerufen. */
        static void refreshIfNeeded() {
            long now = System.currentTimeMillis();
            // Höchstens ein Versuch alle 15 Minuten
            if (loading || now - lastTry < 15 * 60_000 || loadedAt >= lastUpdateTime()) return;
            loading = true;
            lastTry = now;
            HttpRequest request = HttpRequest.newBuilder(API)
                    .header("User-Agent", "TryCore/0.44.0 (Minecraft-Mod)")
                    .timeout(Duration.ofSeconds(20)).build();
            HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            throw new IllegalStateException("HTTP " + response.statusCode());
                        }
                        Map<String, Price> result = parse(response.body());
                        if (result.isEmpty()) throw new IllegalStateException("Keine Preise erhalten");
                        // Noch die alten Preise: in 15 Minuten erneut fragen
                        if (result.equals(prices)) return;
                        prices = result;
                        loadedAt = now;
                        record(result, lastUpdateTime());
                    })
                    .whenComplete((ok, error) -> {
                        if (error != null) System.err.println("[TryCore] Preise nicht geladen: " + error.getMessage());
                        loading = false;
                    });
        }

        /** Merkt sich die letzten 14 Preisrunden (7 Tage). */
        private static void record(Map<String, Price> result, long round) {
            Map<String, List<Point>> next = new HashMap<>(history);
            result.forEach((id, price) -> {
                List<Point> list = new ArrayList<>(next.getOrDefault(id, List.of()));
                list.removeIf(point -> point.time() >= round);
                if (list.isEmpty()) list.add(new Point(round - 12 * 3_600_000L, price.previous()));
                list.add(new Point(round, price.now()));
                while (list.size() > 14) list.removeFirst();
                next.put(id, List.copyOf(list));
            });
            history = next;
            try {
                Files.writeString(historyFile(), new Gson().toJson(next));
                Backup.save(historyFile(), Backup.FOLDER);
            } catch (IOException e) {
                System.err.println("[TryCore] Verlauf nicht gespeichert: " + e.getMessage());
            }
        }

        private static Path historyFile() {
            return FabricLoader.getInstance().getConfigDir().resolve("trycore-history.json");
        }

        private static Map<String, List<Point>> loadHistory() {
            try {
                if (Files.exists(historyFile())) {
                    Map<String, List<Point>> saved = new Gson().fromJson(Files.readString(historyFile()),
                            new TypeToken<Map<String, List<Point>>>() {}.getType());
                    if (saved != null) return saved;
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[TryCore] Verlauf nicht gelesen: " + e.getMessage());
            }
            return Map.of();
        }

        /** Letzte Preisrunde, mit 2 Minuten Puffer für die Neuberechnung. */
        private static long lastUpdateTime() {
            ZonedDateTime t = ZonedDateTime.now(ZoneId.of("Europe/Berlin")).minusMinutes(2);
            return t.withHour(t.getHour() < 12 ? 0 : 12).withMinute(2).withSecond(0).withNano(0)
                    .toInstant().toEpochMilli();
        }

        private static Map<String, Price> parse(String json) {
            Map<String, Price> result = new HashMap<>();
            for (JsonElement e : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("items")) {
                JsonObject o = e.getAsJsonObject();
                result.put("minecraft:" + o.get("material").getAsString().toLowerCase(Locale.ROOT),
                        new Price(o.get("price").getAsDouble(), o.get("previous").getAsDouble()));
            }
            return result;
        }
    }
}
