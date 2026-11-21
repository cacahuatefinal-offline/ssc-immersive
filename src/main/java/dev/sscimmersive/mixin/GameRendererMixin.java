package dev.sscimmersive.mixin;

import dev.sscimmersive.render.ColourVisionRenderer;
import dev.sscimmersive.sense.SenseState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    @Final
    MinecraftClient client;

    /**
     * Field of view: swap the player's FOV setting for the animal's, keeping every vanilla change
     * on top of it (sprinting, speed, spyglass, underwater). Only for the world view
     * ({@code changingFov}); the hand is drawn with a fixed FOV.
     */
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void sscImmersive$animalFov(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Double> cir) {
        if (!changingFov) {
            return;
        }
        double playerFov = client.options.getFov().getValue();
        double animalFov = SenseState.INSTANCE.fieldOfView(playerFov, tickDelta);
        if (animalFov != playerFov) {
            cir.setReturnValue(cir.getReturnValueD() * animalFov / playerFov);
        }
    }

    /**
     * Night sight for shader packs. Vanilla only asks for the night vision strength when the
     * player has the potion effect, but Iris asks every frame for its {@code nightVision} uniform,
     * which shader packs use instead of the light texture that LightmapTextureManagerMixin
     * brightens. Apoli's night vision powers hook this method the same way. Only for the local
     * player and only without the real effect (our night sight is already 0 when a power gives one).
     */
    @Inject(method = "getNightVisionStrength", at = @At("HEAD"), cancellable = true)
    private static void sscImmersive$nightSightStrength(LivingEntity entity, float tickDelta, CallbackInfoReturnable<Float> cir) {
        if (entity != MinecraftClient.getInstance().player || entity.hasStatusEffect(StatusEffects.NIGHT_VISION)) {
            return;
        }
        float night = SenseState.INSTANCE.nightSight(tickDelta);
        if (night > 0) {
            cir.setReturnValue(night);
        }
    }

    /** Colour vision filter: after the world and the hand are drawn, before the HUD. */
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/GameRenderer;renderWorld(FJLnet/minecraft/client/util/math/MatrixStack;)V",
            shift = At.Shift.AFTER))
    private void sscImmersive$colourVision(float tickDelta, long startTime, boolean tick, CallbackInfo ci) {
        ColourVisionRenderer.render(tickDelta);
    }
}
