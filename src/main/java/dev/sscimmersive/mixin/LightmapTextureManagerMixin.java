package dev.sscimmersive.mixin;

import dev.sscimmersive.sense.SenseState;
import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LightmapTextureManager.class)
public abstract class LightmapTextureManagerMixin {
    /**
     * Night sight: raise the night vision strength the lightmap uses (the 7th float local in
     * {@code update}, the same one Apoli's night vision power changes). Never lowers it, so a real
     * night vision effect or power always wins.
     */
    @ModifyVariable(method = "update", at = @At("STORE"), ordinal = 6)
    private float sscImmersive$nightSight(float nightVision, float delta) {
        return Math.max(nightVision, SenseState.INSTANCE.nightSight(delta));
    }
}
