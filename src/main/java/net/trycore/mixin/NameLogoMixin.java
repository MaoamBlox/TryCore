package net.trycore.mixin;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.trycore.TryCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Zeigt das TryCore-Zeichen links neben dem eigenen Namen. Reine Anzeige. */
@Mixin(AvatarRenderer.class)
public class NameLogoMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;"
            + "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"), require = 0)
    private void trycore$logo(Avatar avatar, AvatarRenderState state, float partial, CallbackInfo info) {
        if (state.nameTag != null) state.nameTag = TryCore.nameWithLogo(state.id, state.nameTag);
    }
}
