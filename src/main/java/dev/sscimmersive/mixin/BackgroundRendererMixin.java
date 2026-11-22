package dev.sscimmersive.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.sscimmersive.sense.SenseState;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.CameraSubmersionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Water eyes: underwater, the fog reaches farther (never past the render distance). Shader packs
 * draw their own water fog, so with one this part may show less.
 */
@Mixin(BackgroundRenderer.class)
public abstract class BackgroundRendererMixin {
    @ModifyArg(method = "applyFog", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogEnd(F)V"))
    private static float sscImmersive$waterEyesFog(float fogEnd, @Local(argsOnly = true) Camera camera,
                                                   @Local(argsOnly = true, ordinal = 0) float viewDistance) {
        if (camera.getSubmersionType() != CameraSubmersionType.WATER) {
            return fogEnd;
        }
        float factor = SenseState.INSTANCE.waterFogFactor();
        return factor > 1 ? Math.min(fogEnd * factor, viewDistance) : fogEnd;
    }
}
