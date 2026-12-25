package net.trycore.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.item.Items;
import net.trycore.TryCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hebt bei anderen Spielern den Arm, der ein Totem hält. Reine Anzeige. */
@Mixin(HumanoidModel.class)
public class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
            at = @At("TAIL"), require = 0)
    private void trycore$raiseTotems(HumanoidRenderState state, CallbackInfo info) {
        if (!(state instanceof AvatarRenderState avatar) || !TryCore.highTotems(avatar.id)) return;
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        if (state.rightHandItemStack.is(Items.TOTEM_OF_UNDYING)) {
            model.rightArm.xRot = -1.75f;
            model.rightArm.yRot = 0.15f;
            model.rightArm.zRot = 0.1f;
        }
        if (state.leftHandItemStack.is(Items.TOTEM_OF_UNDYING)) {
            model.leftArm.xRot = -1.75f;
            model.leftArm.yRot = -0.15f;
            model.leftArm.zRot = -0.1f;
        }
    }
}
