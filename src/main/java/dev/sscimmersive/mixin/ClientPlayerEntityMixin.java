package dev.sscimmersive.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sscimmersive.sense.SenseState;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Water eyes: underwater, Minecraft makes the view foggy for the first seconds while the eyes
 * "adjust" (underwater visibility rises from 0 to 1 over 30 seconds). Eyes made for water see
 * clearly at once.
 */
@Mixin(ClientPlayerEntity.class)
public abstract class ClientPlayerEntityMixin {
    @ModifyReturnValue(method = "getUnderwaterVisibility", at = @At("RETURN"))
    private float sscImmersive$waterEyes(float visibility) {
        float eyes = SenseState.INSTANCE.waterEyes();
        if (eyes <= 0 || !((ClientPlayerEntity) (Object) this).isSubmergedInWater()) {
            return visibility;
        }
        return MathHelper.lerp(eyes, visibility, 1f);
    }
}
