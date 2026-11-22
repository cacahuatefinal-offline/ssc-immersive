package dev.sscimmersive.mixin;

import dev.sscimmersive.sense.HeatSense;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.registry.tag.DamageTypeTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Burns for heat pain. The server tells the client about every hit with its damage type
 * (ClientPlayNetworkHandler.onEntityDamage calls onDamaged), so the pain follows SSC's real heat
 * damage exactly: its first burn after 3 seconds near fire or lava, then one every 3 seconds.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "onDamaged", at = @At("HEAD"))
    private void sscImmersive$burns(DamageSource source, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.getWorld().isClient() && self == MinecraftClient.getInstance().player && source.isIn(DamageTypeTags.IS_FIRE)) {
            HeatSense.INSTANCE.burned();
        }
    }
}
