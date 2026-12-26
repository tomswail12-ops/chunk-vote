package live.chaos.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import live.chaos.Fullbright;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

/** Fullbright: the light map is drawn as if the brightness slider went far past its end. The player's own setting is not touched. */
@Mixin(LightTexture.class)
abstract class Bright {
    @ModifyExpressionValue(method = "updateLightTexture",
            slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;gamma()Lnet/minecraft/client/OptionInstance;")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;", ordinal = 0))
    private Object chaos$bright(Object gamma) { return Fullbright.on ? (Object) 15.0 : gamma; }
}
