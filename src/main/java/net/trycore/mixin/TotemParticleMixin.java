package net.trycore.mixin;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.TotemParticle;
import net.trycore.TryCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gibt den normalen Totem-Partikeln die eigenen Farben statt Grün und Gelb. Reine Anzeige. */
@Mixin(TotemParticle.class)
public class TotemParticleMixin {
    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void trycore$ownColours(CallbackInfo info) {
        SingleQuadParticle particle = (SingleQuadParticle) (Object) this;
        int color = TryCore.totemColor();
        if (color == TryCore.KEEP) return;
        if (color == TryCore.HIDE) {
            particle.remove();
            return;
        }
        particle.setColor((color >> 16 & 0xFF) / 255f, (color >> 8 & 0xFF) / 255f, (color & 0xFF) / 255f);
    }
}
