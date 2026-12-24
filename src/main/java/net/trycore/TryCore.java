package net.trycore;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

import java.text.NumberFormat;
import java.util.Locale;

public class TryCore implements ClientModInitializer {
    public static Config config;

    @Override
    public void onInitializeClient() {
        config = Config.load();

        KeyMapping open = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.trycore.messages", InputConstants.KEY_G, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (onTryCity()) Prices.refreshIfNeeded();
            while (open.consumeClick()) {
                if (client.screen == null) client.setScreen(new MessengerScreen());
            }
        });

        // Nur Systemnachrichten, keine signierten Spielerchats (Schutz vor Fake-PNs)
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) Messages.handle(message.getString());
        });

        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (!onTryCity()) return;
            Prices.Price price = Prices.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            if (price == null) return;
            lines.add(Component.literal("Shop: $" + money(price.now())).withStyle(ChatFormatting.GOLD));
            if (stack.getCount() > 1) {
                lines.add(Component.literal("Stack (" + stack.getCount() + "x): $"
                        + money(price.now() * stack.getCount())).withStyle(ChatFormatting.YELLOW));
            }
            if (price.previous() > 0) {
                double change = (price.now() / price.previous() - 1) * 100;
                if (Math.abs(change) >= 0.05) {
                    lines.add(Component.literal(String.format(Locale.GERMANY, "%+.1f %%", change))
                            .withStyle(change > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
                }
            }
        });
    }

    private static boolean onTryCity() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("trycity.net");
    }

    private static String money(double value) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.GERMANY);
        f.setMaximumFractionDigits(value < 1 ? 4 : 2);
        return f.format(value);
    }
}
