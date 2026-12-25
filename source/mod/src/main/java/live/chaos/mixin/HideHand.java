package live.chaos.mixin;

import live.chaos.HudState;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The player's hand does not belong in the nuke film. */
@Mixin(GameRenderer.class)
abstract class HideHand {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void tiktokchaos$hide(float partial, boolean sleeping, Matrix4f view, CallbackInfo ci) { if (HudState.cam != null) ci.cancel(); }
}
