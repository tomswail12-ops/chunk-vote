package live.chaos.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import live.chaos.HudState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Minecraft leaves out your own body when the camera is not you. In the nuke film it has to be there. */
@Mixin(LevelRenderer.class)
abstract class ShowPlayer {
    @WrapOperation(method = "extractVisibleEntities", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;entity()Lnet/minecraft/world/entity/Entity;", ordinal = 3))
    private Entity tiktokchaos$show(Camera camera, Operation<Entity> original) {
        return HudState.cam != null ? Minecraft.getInstance().player : original.call(camera);
    }
}
