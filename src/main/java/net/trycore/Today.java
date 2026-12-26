package net.trycore;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

import java.util.HashMap;
import java.util.Map;

/** Zahlen von heute fürs Buch: Spielzeit und Kills auf TryCity. */
final class Today {
    private Today() {}

    /** Zuletzt geschlagene Spieler -> Zeitpunkt. */
    private static final Map<Player, Long> hit = new HashMap<>();
    private static int ticks;

    static void tick(Minecraft client) {
        if (client.player == null || client.level == null || !TryCore.onTryCity()) {
            hit.clear();
            return;
        }
        newDay();
        long now = System.currentTimeMillis();
        if (client.options.keyAttack.isDown() && client.hitResult instanceof EntityHitResult target
                && target.getEntity() instanceof Player other && other != client.player
                && !other.isDeadOrDying()) {
            hit.put(other, now);
        }
        // Stirbt jemand kurz nach dem eigenen Schlag, zählt das als Kill
        hit.entrySet().removeIf(entry -> {
            if (now - entry.getValue() > 8000) return true;
            if (!entry.getKey().isDeadOrDying()) return false;
            TryCore.settings.todayKills++;
            TryCore.settings.save();
            return true;
        });
        if (++ticks % 20 == 0) {
            TryCore.settings.todaySeconds++;
            if (TryCore.settings.todaySeconds % 60 == 0) TryCore.settings.save();
        }
    }

    private static void newDay() {
        String today = Extras.today().toString();
        if (today.equals(TryCore.settings.todayDate)) return;
        TryCore.settings.todayDate = today;
        TryCore.settings.todayKills = 0;
        TryCore.settings.todaySeconds = 0;
    }

    static int kills() {
        newDay();
        return TryCore.settings.todayKills;
    }

    static String playTime() {
        newDay();
        long minutes = TryCore.settings.todaySeconds / 60;
        return minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min";
    }
}
