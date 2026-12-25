package live.chaos.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import live.chaos.Fx;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the big effects over the finished world, before the hand and the HUD, and shakes the view. The game runs on without them if this does not fit. */
@Mixin(GameRenderer.class)
abstract class Effects {
    @WrapOperation(method = "renderLevel", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V"))
    private void tiktokchaos$draw(LevelRenderer r, GraphicsResourceAllocator allocator, DeltaTracker time, boolean outline, Camera camera, Matrix4f view, Matrix4f projection, Matrix4f culling, GpuBufferSlice fog, Vector4f fogColor, boolean sky, Operation<Void> original) {
        original.call(r, allocator, time, outline, camera, view, projection, culling, fog, fogColor, sky);
        Fx.render(camera, view, projection, time.getGameTimeDeltaPartialTick(false));
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), require = 0)
    private void tiktokchaos$shake(PoseStack pose, float partial, CallbackInfo ci) { Fx.shake(pose, partial); }
}
