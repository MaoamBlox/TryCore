package net.trycore;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/**
 * Kampf-Bericht. Zählt nur, was der eigene Client sieht. Ein Kampf beginnt mit dem ersten Treffer gegen oder
 * von einem Spieler und endet mit einem Tod oder nach 20 Sekunden Ruhe.
 */
final class Fights {
    private Fights() {}

    private static final long QUIET_MS = 20_000;

    private static UUID opponent;
    private static String name = "";
    private static long start, last, usedApple, heldPearl;
    private static int hits, taken, pops, ownPops, apples, pearls;
    private static int lastHurt, lastApples = -1, lastPearls = -1;
    private static double health;

    static void register() {
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            // Nur eigene Schläge auf Spieler, die gerade Schaden nehmen können
            if (level.isClientSide() && player == Minecraft.getInstance().player
                    && entity instanceof Player other && other.hurtTime == 0 && engage(other)) hits++;
            return InteractionResult.PASS;
        });
    }

    /** Startet den Kampf oder verlängert ihn. false = zählt nicht (aus, anderer Server, anderer Gegner). */
    private static boolean engage(Player other) {
        if (!TryCore.settings.fightReport || !TryCore.onTryCity()) return false;
        long now = System.currentTimeMillis();
        if (opponent == null) {
            opponent = other.getUUID();
            name = other.getName().getString();
            start = now;
            hits = taken = pops = ownPops = apples = pearls = 0;
            health = 1;
        } else if (!opponent.equals(other.getUUID())) {
            return false;
        }
        last = now;
        return true;
    }

    static void pop(Minecraft client, Player popped) {
        if (opponent == null || client.player == null) return;
        if (popped == client.player) ownPops++;
        else if (popped.getUUID().equals(opponent)) pops++;
        else return;
        last = System.currentTimeMillis();
    }

    static void tick(Minecraft client) {
        LocalPlayer me = client.player;
        if (me == null || client.level == null) {
            if (opponent != null) end(0);
            lastApples = lastPearls = -1;
            lastHurt = 0;
            return;
        }
        long now = System.currentTimeMillis();

        // Neuer Schaden durch einen Spieler
        if (me.hurtTime > lastHurt) {
            DamageSource source = me.getLastDamageSource();
            if (source != null && source.getEntity() instanceof Player other && other != me && engage(other)) taken++;
        }
        lastHurt = me.hurtTime;

        // Gegessene Äpfel und geworfene Perlen
        int gaps = count(me, false), balls = count(me, true);
        ItemStack using = me.isUsingItem() ? me.getUseItem() : ItemStack.EMPTY;
        if (using.is(Items.GOLDEN_APPLE) || using.is(Items.ENCHANTED_GOLDEN_APPLE)) usedApple = now;
        if (me.getMainHandItem().is(Items.ENDER_PEARL) || me.getOffhandItem().is(Items.ENDER_PEARL)) heldPearl = now;
        if (opponent != null && TryCore.currentScreen() == null) {
            if (gaps < lastApples && now - usedApple < 500) apples += lastApples - gaps;
            if (balls < lastPearls && now - heldPearl < 500) pearls += lastPearls - balls;
        }
        lastApples = gaps;
        lastPearls = balls;

        if (opponent == null) return;
        if (me.isDeadOrDying()) {
            health = 0;
            end(-1);
            return;
        }
        health = me.getHealth() / me.getMaxHealth();
        Player other = client.level.getPlayerByUUID(opponent);
        if (other != null && other.isDeadOrDying()) end(1);
        else if (now - last > QUIET_MS) end(0);
    }

    private static int count(LocalPlayer me, boolean pearl) {
        int count = 0;
        for (int i = 0; i < me.getInventory().getContainerSize(); i++) {
            ItemStack stack = me.getInventory().getItem(i);
            boolean match = pearl ? stack.is(Items.ENDER_PEARL)
                    : stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
            if (match) count += stack.getCount();
        }
        return count;
    }

    private static void end(int result) {
        opponent = null;
        // Ein einzelner Schubser ohne Ende ist kein Kampf
        if (result == 0 && hits + taken < 5) return;
        var settings = TryCore.settings;
        long until = result == 0 ? last : System.currentTimeMillis();
        settings.fights.add(0, new Book.Fight(name, (int) ((until - start) / 1000), result, hits, taken,
                pops, ownPops, apples, pearls, health));
        while (settings.fights.size() > 5) settings.fights.remove(settings.fights.size() - 1);
        if (result > 0) settings.fightWins++;
        if (result < 0) settings.fightLosses++;
        settings.save();
    }
}
