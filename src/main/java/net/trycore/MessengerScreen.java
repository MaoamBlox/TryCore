package net.trycore;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public class MessengerScreen extends Screen {
    private String selected;
    private String draft = "";
    private int seen;
    private EditBox input;

    public MessengerScreen() {
        super(Component.literal(TryCore.t("TryCore Nachrichten", "TryCore Messages")));
    }

    @Override
    protected void init() {
        seen = Messages.version;
        List<String> names = new ArrayList<>(Messages.CHATS.keySet());
        if (selected == null && !names.isEmpty()) selected = names.getLast();

        int y = 30;
        for (String name : names.reversed()) {
            if (y > height - 30) break;
            addRenderableWidget(Button.builder(Component.literal(name), b -> {
                selected = name;
                draft = "";
                rebuildWidgets();
            }).bounds(10, y, 100, 20).build());
            y += 22;
        }

        int left = 120;
        int w = Math.max(100, width - left - 10);
        addRenderableWidget(new StringWidget(left, 10, w, 12,
                Component.literal(selected == null ? TryCore.t("Noch keine Nachrichten", "No messages yet")
                        : TryCore.t("Chat mit ", "Chat with ") + selected), font));
        if (selected == null) return;

        // Lange Nachrichten auf mehrere Zeilen verteilen
        List<String> rows = new ArrayList<>();
        for (String msg : Messages.CHATS.get(selected)) {
            while (!msg.isEmpty()) {
                String part = font.plainSubstrByWidth(msg, w);
                if (part.isEmpty()) break;
                rows.add(part);
                msg = msg.substring(part.length());
            }
        }
        int max = Math.max(1, (height - 70) / 11);
        int rowY = 30;
        for (String row : rows.subList(Math.max(0, rows.size() - max), rows.size())) {
            addRenderableWidget(new StringWidget(left, rowY, w, 10, Component.literal(row), font));
            rowY += 11;
        }

        input = new EditBox(font, left, height - 30, w - 65, 20, Component.literal(TryCore.t("Nachricht", "Message")));
        input.setMaxLength(200);
        input.setValue(draft);
        input.setResponder(s -> draft = s);
        addRenderableWidget(input);
        addRenderableWidget(Button.builder(Component.literal(TryCore.t("Senden", "Send")), b -> send())
                .bounds(left + w - 60, height - 30, 60, 20).build());
        setInitialFocus(input);
    }

    private void send() {
        String text = draft.strip();
        if (text.isEmpty() || minecraft.player == null) return;
        minecraft.player.connection.sendCommand(TryCore.config.sendCommand
                .replace("{name}", selected).replace("{text}", text));
        draft = "";
        input.setValue("");
    }

    @Override
    public void tick() {
        if (seen != Messages.version) rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
