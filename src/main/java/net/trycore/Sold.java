package net.trycore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Findet heraus, welche Items bei /sell verkauft wurden. Der Server nennt nur Anzahl und Geld,
 * deshalb wird gemerkt, was aus Inventar und offenem Fenster verschwindet.
 */
final class Sold {
    private Sold() {}

    private record Gone(long time, String id, String name, long amount) {}

    private record Sale(long time, long amount, double money) {}

    private static final List<Gone> gone = new ArrayList<>();
    private static final List<Sale> waiting = new ArrayList<>();
    private static Map<String, Long> before = new HashMap<>();
    private static final Map<String, String> names = new HashMap<>();
    private static LocalPlayer owner;

    /** Eine Verkaufs-Meldung vom Server. Zugeordnet wird kurz danach. */
    static void sale(long amount, double money) {
        waiting.add(new Sale(System.currentTimeMillis(), amount, money));
    }

    static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        long now = System.currentTimeMillis();
        if (player == null || player != owner) {
            owner = player;
            before = new HashMap<>();
            gone.clear();
        }
        if (player == null) return;

        Map<String, Long> count = new HashMap<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) add(count, player.getInventory().getItem(i));
        AbstractContainerMenu menu = player.containerMenu;
        if (menu != player.inventoryMenu) {
            for (Slot slot : menu.slots) {
                if (slot.container != player.getInventory()) add(count, slot.getItem());
            }
        }
        add(count, menu.getCarried());
        before.forEach((id, old) -> {
            long lost = old - count.getOrDefault(id, 0L);
            if (lost > 0) gone.add(new Gone(now, id, names.get(id), lost));
        });
        before = count;
        gone.removeIf(entry -> now - entry.time() > 6000);

        // Eine halbe Sekunde warten: das Inventar kann nach der Meldung aktualisiert werden
        while (!waiting.isEmpty() && now - waiting.getFirst().time() >= 500) book(waiting.removeFirst());
    }

    private static void add(Map<String, Long> count, ItemStack stack) {
        // Knöpfe in Server-Menüs haben eigene Namen und zählen nicht
        if (stack.isEmpty() || stack.has(DataComponents.CUSTOM_NAME)) return;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        names.put(id, stack.getHoverName().getString());
        count.merge(id, (long) stack.getCount(), Long::sum);
    }

    private static void book(Sale sale) {
        // Verschwundene Items rund um die Meldung, die neuesten zuerst
        Map<String, Long> found = new LinkedHashMap<>();
        Map<String, String> label = new HashMap<>();
        for (int i = gone.size() - 1; i >= 0; i--) {
            Gone entry = gone.get(i);
            if (Math.abs(sale.time() - entry.time()) > 3000) continue;
            found.merge(entry.id(), entry.amount(), Long::sum);
            label.put(entry.id(), entry.name());
        }
        // Passt eine Sorte genau zur Anzahl, war es nur diese
        for (var entry : found.entrySet()) {
            if (entry.getValue() == sale.amount()) {
                Map<String, Long> one = new LinkedHashMap<>();
                one.put(entry.getKey(), entry.getValue());
                found = one;
                break;
            }
        }
        Map<String, Long> sold = new LinkedHashMap<>();
        long left = sale.amount();
        for (var entry : found.entrySet()) {
            long take = Math.min(left, entry.getValue());
            if (take > 0) sold.put(entry.getKey(), take);
            left -= take;
        }
        // Zugeordnete Mengen nicht noch einmal verwenden
        gone.removeIf(entry -> sold.containsKey(entry.id()) && Math.abs(sale.time() - entry.time()) <= 3000);

        // Geld nach den aktuellen Sell-Preisen aufteilen (bei einer Sorte ist es genau)
        double worth = 0;
        for (var entry : sold.entrySet()) worth += price(entry.getKey()) * entry.getValue();
        long known = sale.amount() - left;
        double money = sale.amount() == 0 ? 0 : sale.money() * known / sale.amount();
        for (var entry : sold.entrySet()) {
            double share = worth > 0 ? price(entry.getKey()) * entry.getValue() / worth
                    : entry.getValue() / (double) known;
            put(label.get(entry.getKey()), entry.getValue(), money * share);
        }
        if (left > 0) put(TryCore.t("Unbekannt", "Unknown"), left, sale.money() - money);
        TryCore.settings.save();
    }

    private static double price(String id) {
        TryCore.Prices.Price price = TryCore.Prices.get(id);
        return price == null ? 0 : price.now();
    }

    private static void put(String name, long amount, double money) {
        double[] sum = TryCore.settings.salesList.computeIfAbsent(name, n -> new double[2]);
        sum[0] += amount;
        sum[1] += money;
    }
}
